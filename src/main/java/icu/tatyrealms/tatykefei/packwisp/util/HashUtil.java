package icu.tatyrealms.tatykefei.packwisp.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 哈希计算, 包括 packwiz 使用的 Murmur2 变体
 */
public final class HashUtil {
    private static final int BUFFER_SIZE = 64 * 1024;

    private HashUtil() {
    }

    public static String sha256(byte[] data) {
        return computeBytes(data, HashFormat.SHA256);
    }

    public static String computeBytes(byte[] data, HashFormat format) {
        Hasher hasher = new Hasher(format, data.length);
        hasher.update(data, 0, data.length);
        return hasher.finish();
    }

    public static String computeFile(Path file, HashFormat format, Cancellation cancellation)
            throws IOException, CancelledException {
        long size = Files.size(file);
        Hasher hasher = new Hasher(format, size);
        InputStream input = Files.newInputStream(file);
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
            }
        } finally {
            input.close();
        }
        return hasher.finish();
    }

    public static final class Hasher {
        private final HashFormat format;
        private final MessageDigest digest;
        private final ByteArrayOutputStream murmurBuffer;
        private long bytes;

        public Hasher(HashFormat format, long expectedSize) {
            this.format = format;
            if (format == HashFormat.MURMUR2) {
                int initial = expectedSize > 0 && expectedSize < Integer.MAX_VALUE
                        ? (int) Math.min(expectedSize, 16L * 1024 * 1024)
                        : BUFFER_SIZE;
                this.murmurBuffer = new ByteArrayOutputStream(Math.max(initial, 32));
                this.digest = null;
            } else {
                this.murmurBuffer = null;
                this.digest = createDigest(format);
            }
        }

        public void update(byte[] data, int offset, int length) {
            if (length <= 0) {
                return;
            }
            bytes += length;
            if (format == HashFormat.MURMUR2) {
                for (int i = offset; i < offset + length; i++) {
                    byte value = data[i];
                    if (value == 9 || value == 10 || value == 13 || value == 32) {
                        continue;
                    }
                    murmurBuffer.write(value);
                }
            } else {
                digest.update(data, offset, length);
            }
        }

        public long bytes() {
            return bytes;
        }

        public String finish() {
            if (format == HashFormat.MURMUR2) {
                byte[] normalized = murmurBuffer.toByteArray();
                int hash = murmur2Hash32(normalized, normalized.length, 1);
                return Long.toString(((long) hash) & 0xffffffffL);
            }
            return toHex(digest.digest());
        }

        private static MessageDigest createDigest(HashFormat format) {
            String name;
            switch (format) {
                case SHA1:
                    name = "SHA-1";
                    break;
                case SHA256:
                    name = "SHA-256";
                    break;
                case SHA512:
                    name = "SHA-512";
                    break;
                case MD5:
                    name = "MD5";
                    break;
                default:
                    throw new IllegalArgumentException("不支持的摘要算法: " + format);
            }
            try {
                return MessageDigest.getInstance(name);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("当前 Java 缺少摘要算法 " + name, e);
            }
        }
    }

    /**
     * MurmurHash2 32 位实现
     *
     * <p>与 packwiz 保持一致, 计算前会去掉空格, 制表符, 回车和换行,
     * 种子固定为 1</p>
     */
    public static int murmur2Hash32(byte[] data, int length, int seed) {
        final int m = 0x5bd1e995;
        final int r = 24;

        int h = seed ^ length;
        int len4 = length >> 2;
        for (int i = 0; i < len4; i++) {
            int i4 = i << 2;
            int k = (data[i4] & 0xff)
                    | ((data[i4 + 1] & 0xff) << 8)
                    | ((data[i4 + 2] & 0xff) << 16)
                    | ((data[i4 + 3] & 0xff) << 24);

            k *= m;
            k ^= k >>> r;
            k *= m;
            h *= m;
            h ^= k;
        }

        int lenM = len4 << 2;
        int left = length - lenM;
        if (left != 0) {
            if (left >= 3) {
                h ^= (data[length - (left - 2)] & 0xff) << 16;
            }
            if (left >= 2) {
                h ^= (data[length - (left - 1)] & 0xff) << 8;
            }
            if (left >= 1) {
                h ^= data[length - left] & 0xff;
            }
            h *= m;
        }

        h ^= h >>> 13;
        h *= m;
        h ^= h >>> 15;
        return h;
    }

    private static String toHex(byte[] bytes) {
        char[] digits = "0123456789abcdef".toCharArray();
        char[] output = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xff;
            output[i * 2] = digits[value >>> 4];
            output[i * 2 + 1] = digits[value & 0x0f];
        }
        return new String(output);
    }
}
