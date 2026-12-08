package icu.tatyrealms.tatykefei.packwisp.update;

import icu.tatyrealms.tatykefei.packwisp.pack.source.PackSource;
import icu.tatyrealms.tatykefei.packwisp.state.StateStore;
import icu.tatyrealms.tatykefei.packwisp.util.Cancellation;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;
import icu.tatyrealms.tatykefei.packwisp.util.HashSpec;
import icu.tatyrealms.tatykefei.packwisp.util.HashUtil;
import icu.tatyrealms.tatykefei.packwisp.util.IoUtil;
import icu.tatyrealms.tatykefei.packwisp.util.Log;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

final class MetadataCache {
    private final Path directory;
    private final PackSource packSource;
    private final int maxBytes;

    MetadataCache(Path gameDir, PackSource packSource, int maxBytes) {
        this.directory = StateStore.stateFile(gameDir).resolveSibling("metadata");
        this.packSource = packSource;
        this.maxBytes = maxBytes;
    }

    byte[] read(String path, HashSpec expected, Cancellation cancellation, boolean readOnly)
            throws IOException, PackwispException, CancelledException {
        if (expected.isEmpty()) {
            return packSource.readPackFile(path, maxBytes, cancellation);
        }
        String key = packSource.sourceKey() + '\0' + path;
        Path cached = directory.resolve(HashUtil.sha256(key.getBytes(StandardCharsets.UTF_8)) + ".toml");
        if (Files.isRegularFile(cached)) {
            try (InputStream input = Files.newInputStream(cached)) {
                byte[] bytes = IoUtil.readAll(input, maxBytes, cancellation);
                if (matches(expected, bytes)) {
                    return bytes;
                }
            } catch (IOException e) {
                Log.debug("无法读取模组元数据缓存 " + path + ": " + e.getMessage());
            }
        }
        byte[] bytes = packSource.readPackFile(path, maxBytes, cancellation);
        if (!matches(expected, bytes)) {
            throw new PackwispException("模组元数据哈希校验失败: " + path);
        }
        if (!readOnly) {
            try {
                Files.createDirectories(directory);
                Path temp = Files.createTempFile(directory, "metadata-", ".tmp");
                try {
                    Files.write(temp, bytes);
                    IoUtil.replace(temp, cached);
                } finally {
                    Files.deleteIfExists(temp);
                }
            } catch (IOException e) {
                Log.debug("无法写入模组元数据缓存 " + path + ": " + e.getMessage());
            }
        }
        return bytes;
    }

    private static boolean matches(HashSpec expected, byte[] bytes) {
        return expected.matches(HashUtil.computeBytes(bytes, expected.format()));
    }
}
