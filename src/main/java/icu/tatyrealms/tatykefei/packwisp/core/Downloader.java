package icu.tatyrealms.tatykefei.packwisp.core;

import icu.tatyrealms.tatykefei.packwisp.net.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.net.HttpStatusException;
import icu.tatyrealms.tatykefei.packwisp.net.Resource;
import icu.tatyrealms.tatykefei.packwisp.util.Cancellation;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;
import icu.tatyrealms.tatykefei.packwisp.util.HashSpec;
import icu.tatyrealms.tatykefei.packwisp.util.HashUtil;
import icu.tatyrealms.tatykefei.packwisp.util.IoUtil;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;

import java.io.BufferedOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.UUID;

/**
 * 下载并校验单个文件
 */
public final class Downloader {
    private static final int BUFFER_SIZE = 64 * 1024;

    public interface Listener {
        void onProgress(long downloaded, long expected);

        void onLog(String message);
    }

    private final HttpConfig httpConfig;
    private final Cancellation cancellation;
    private final Listener listener;

    public Downloader(HttpConfig httpConfig, Cancellation cancellation, Listener listener) {
        this.httpConfig = httpConfig;
        this.cancellation = cancellation;
        this.listener = listener;
    }

    public Result download(Path destination, List<Resource> sources, HashSpec expected, String displayName)
            throws PackwispException, CancelledException {
        if (sources.isEmpty()) {
            throw new PackwispException("没有可用的下载地址: " + displayName);
        }
        Path parent = destination.getParent();
        if (parent == null) {
            throw new PackwispException("无法确定下载目录: " + destination);
        }
        try {
            Files.createDirectories(parent);
        } catch (IOException e) {
            throw new PackwispException("无法创建目录 " + parent + ": " + e.getMessage(), e);
        }
        if (Files.isDirectory(destination)) {
            throw new PackwispException("目标路径是目录, 无法写入文件: " + destination);
        }

        Path temp = parent.resolve("." + destination.getFileName().toString()
                + "." + UUID.randomUUID().toString().substring(0, 8) + ".packwisp.part");
        String lastError = "";
        boolean hashMismatch = false;

        try {
            for (int sourceIndex = 0; sourceIndex < sources.size(); sourceIndex++) {
                Resource source = sources.get(sourceIndex);
                if (cancellation != null) {
                    cancellation.check();
                }
                int attempts = source.isRemote() ? 2 : 1;
                for (int attempt = 1; attempt <= attempts; attempt++) {
                    if (cancellation != null) {
                        cancellation.check();
                    }
                    try {
                        if (listener != null) {
                            listener.onLog("下载 " + displayName + " <- " + source.describe()
                                    + (attempt > 1 ? " (重试 " + attempt + ")" : ""));
                        }
                        return downloadAttempt(source, temp, destination, expected, displayName);
                    } catch (HttpStatusException e) {
                        lastError = e.getMessage();
                        if (e.getStatusCode() == 404 || e.getStatusCode() == 403
                                || e.getStatusCode() == 410 || e.getStatusCode() == 401) {
                            break;
                        }
                        if (e.getStatusCode() < 500) {
                            break;
                        }
                    } catch (HashMismatchException e) {
                        hashMismatch = true;
                        lastError = e.getMessage();
                        break;
                    } catch (IOException e) {
                        lastError = e.getMessage() == null ? e.toString() : e.getMessage();
                        if (attempt < attempts) {
                            sleepBeforeRetry(attempt);
                        }
                    } finally {
                        deleteQuietly(temp);
                    }
                }
            }
        } finally {
            deleteQuietly(temp);
        }

        String prefix = hashMismatch ? "文件哈希校验失败: " : "下载失败: ";
        throw new PackwispException(prefix + displayName + (lastError.isEmpty() ? "" : " (" + lastError + ")"));
    }

    private Result downloadAttempt(Resource source, Path temp, Path destination, HashSpec expected,
                                   String displayName) throws IOException, CancelledException, PackwispException {
        deleteQuietly(temp);
        long expectedLength = source.length();
        if (listener != null) {
            listener.onProgress(0, expectedLength);
        }
        InputStream input = null;
        OutputStream output = null;
        long total = 0;
        HashUtil.Hasher hasher = new HashUtil.Hasher(expected.format(), expectedLength);
        try {
            input = source.open(httpConfig, cancellation);
            output = new BufferedOutputStream(new FileOutputStream(temp.toFile()), BUFFER_SIZE);
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                if (cancellation != null) {
                    cancellation.check();
                }
                output.write(buffer, 0, read);
                hasher.update(buffer, 0, read);
                total += read;
                if (listener != null) {
                    listener.onProgress(total, expectedLength);
                }
            }
            output.close();
            output = null;
            input.close();
            input = null;

            String actual = hasher.finish();
            if (!expected.matches(actual)) {
                throw new HashMismatchException(displayName, expected, actual);
            }
            moveIntoPlace(temp, destination);
            return new Result(total, actual);
        } finally {
            if (output != null) {
                try {
                    output.close();
                } catch (IOException ignored) {
                    // ignore
                }
            }
            if (input != null) {
                try {
                    input.close();
                } catch (IOException ignored) {
                    // ignore
                }
            }
        }
    }

    private void moveIntoPlace(Path temp, Path destination) throws IOException {
        try {
            Files.move(temp, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void sleepBeforeRetry(int attempt) throws CancelledException {
        try {
            Thread.sleep(300L * attempt);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CancelledException();
        }
        if (cancellation != null) {
            cancellation.check();
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // ignore
        }
    }

    /**
     * 一次成功下载的结果
     */
    public static final class Result {
        private final long bytes;
        private final String hash;

        public Result(long bytes, String hash) {
            this.bytes = bytes;
            this.hash = hash;
        }

        public long bytes() {
            return bytes;
        }

        public String hash() {
            return hash;
        }
    }

    private static final class HashMismatchException extends IOException {
        private HashMismatchException(String name, HashSpec expected, String actual) {
            super("期望 " + expected + ", 实际 " + actual + " (" + name + ")");
        }
    }
}
