package icu.tatyrealms.tatykefei.packwisp.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class IoUtil {
    private static final int BUFFER_SIZE = 32 * 1024;

    private IoUtil() {
    }

    public static void replace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static void copyReplacing(Path source, Path target) throws IOException {
        Path parent = target.getParent();
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, ".packwisp-", ".tmp");
        try {
            Files.copy(source, temp, LinkOption.NOFOLLOW_LINKS,
                    StandardCopyOption.COPY_ATTRIBUTES, StandardCopyOption.REPLACE_EXISTING);
            replace(temp, target);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static byte[] readAll(InputStream input, int maxBytes, Cancellation cancellation)
            throws IOException, CancelledException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(maxBytes, BUFFER_SIZE));
        byte[] buffer = new byte[BUFFER_SIZE];
        int total = 0;
        int read;
        while ((read = input.read(buffer)) >= 0) {
            if (read == 0) {
                continue;
            }
            total += read;
            if (total > maxBytes) {
                throw new IOException("文件超过 " + maxBytes + " 字节的限制");
            }
            if (cancellation != null) {
                cancellation.check();
            }
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    public static String humanBytes(long bytes) {
        if (bytes < 0) {
            return "未知大小";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        double value = bytes;
        String[] units = {"KB", "MB", "GB"};
        for (String unit : units) {
            value /= 1024.0;
            if (value < 1024.0 || "GB".equals(unit)) {
                return String.format(java.util.Locale.ROOT, "%.1f %s", value, unit);
            }
        }
        return bytes + " B";
    }
}
