package icu.tatyrealms.tatykefei.packwisp.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

public final class IoUtil {
    private static final int BUFFER_SIZE = 32 * 1024;

    private IoUtil() {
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
