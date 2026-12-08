package icu.tatyrealms.tatykefei.packwisp.download;

import icu.tatyrealms.tatykefei.packwisp.download.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.download.HttpStatusException;
import icu.tatyrealms.tatykefei.packwisp.download.RangeNotSatisfiableException;
import icu.tatyrealms.tatykefei.packwisp.download.Resource;
import icu.tatyrealms.tatykefei.packwisp.util.Cancellation;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;
import icu.tatyrealms.tatykefei.packwisp.util.HashSpec;
import icu.tatyrealms.tatykefei.packwisp.util.HashUtil;
import icu.tatyrealms.tatykefei.packwisp.util.IoUtil;
import icu.tatyrealms.tatykefei.packwisp.util.Log;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;

import java.io.BufferedOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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

        // 确定性文件名, 中断后下次运行可从这里继续
        Path temp = parent.resolve("." + destination.getFileName().toString() + ".packwisp.part");
        String lastError = "";
        boolean hashMismatch = false;
        boolean allowResume = !expected.isEmpty();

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
                long existing = allowResume ? sizeOf(temp) : 0L;
                boolean willResume = existing > 0;
                try {
                    String note = willResume ? " (断点续传, 已有 " + IoUtil.humanBytes(existing) + ")"
                            : (attempt > 1 ? " (重试 " + attempt + ")" : "");
                    if (listener != null) {
                        listener.onLog("下载 " + displayName + " <- " + source.describe() + note);
                    }
                    Log.info("下载 " + displayName + " <- " + source.describe() + note);
                    return downloadAttempt(source, temp, destination, expected, displayName, willResume);
                } catch (HttpStatusException e) {
                    lastError = e.getMessage();
                    if (e.getStatusCode() < 500) {
                        // 4xx 说明该源无效, 断点数据也失去意义
                        deleteQuietly(temp);
                        break;
                    }
                    // 5xx 保留断点, 继续重试
                } catch (RangeNotSatisfiableException e) {
                    // 断点偏移超出文件范围, 丢弃后从头下载
                    lastError = e.getMessage();
                    deleteQuietly(temp);
                    allowResume = false;
                    if (attempt < attempts) {
                        continue;
                    }
                    break;
                } catch (HashMismatchException e) {
                    hashMismatch = true;
                    lastError = e.getMessage();
                    deleteQuietly(temp);
                    // 断点拼接可能已损坏, 丢弃后同源从头再试一次
                    allowResume = false;
                    if (attempt < attempts) {
                        continue;
                    }
                    break;
                } catch (IOException e) {
                    lastError = e.getMessage() == null ? e.toString() : e.getMessage();
                    // 网络中断保留 .part, 下次可续传
                    if (attempt < attempts) {
                        sleepBeforeRetry(attempt);
                    }
                }
            }
            // 换源时如果文件内容相同, 仍可复用已有断点
            allowResume = !expected.isEmpty();
        }

        String prefix = hashMismatch ? "文件哈希校验失败: " : "下载失败: ";
        throw new PackwispException(prefix + displayName + (lastError.isEmpty() ? "" : " (" + lastError + ")"));
    }

    private Result downloadAttempt(Resource source, Path temp, Path destination, HashSpec expected,
                                   String displayName, boolean resume)
            throws IOException, CancelledException, PackwispException {
        long expectedLength = source.length();
        long existing = resume ? sizeOf(temp) : 0L;
        long total = 0L;
        HashUtil.Hasher hasher = new HashUtil.Hasher(expected.format(), expectedLength);

        // 已有断点先读一遍补齐哈希, 保证最终校验覆盖完整文件
        if (existing > 0) {
            try {
                total = hashExisting(temp, hasher);
            } catch (IOException e) {
                // 断点文件不可读, 丢弃后从头开始
                deleteQuietly(temp);
                existing = 0L;
                total = 0L;
                hasher = new HashUtil.Hasher(expected.format(), expectedLength);
            }
        }
        if (listener != null) {
            listener.onProgress(total, expectedLength);
        }

        InputStream input = null;
        OutputStream output = null;
        try {
            Resource.Opened opened = source.openFrom(httpConfig, cancellation, existing);
            input = opened.input();
            boolean append = existing > 0 && opened.resumed();
            if (existing > 0 && !opened.resumed()) {
                // 服务器不支持 Range (200 完整内容), 清空断点从头写入
                deleteQuietly(temp);
                total = 0L;
                hasher = new HashUtil.Hasher(expected.format(), expectedLength);
            }
            output = new BufferedOutputStream(new FileOutputStream(temp.toFile(), append), BUFFER_SIZE);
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
            IoUtil.replace(temp, destination);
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

    /**
     * 把断点文件的现有内容喂给哈希器, 返回字节数
     */
    private long hashExisting(Path temp, HashUtil.Hasher hasher)
            throws IOException, CancelledException {
        InputStream input = Files.newInputStream(temp);
        long total = 0L;
        try {
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                if (cancellation != null) {
                    cancellation.check();
                }
                hasher.update(buffer, 0, read);
                total += read;
            }
        } finally {
            input.close();
        }
        return total;
    }

    private static long sizeOf(Path path) {
        try {
            return Files.isRegularFile(path) ? Files.size(path) : 0L;
        } catch (IOException e) {
            return 0L;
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
