package icu.tatyrealms.tatykefei.packwisp.util;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * 写入 .packwisp/packwisp.log 的日志
 */
public final class Log {
    private static final long MAX_LOG_SIZE = 2L * 1024 * 1024;
    private static BufferedWriter writer;
    private static boolean verbose;
    private static final SimpleDateFormat TIME = new SimpleDateFormat("HH:mm:ss");

    private Log() {
    }

    public static synchronized void init(Path gameDir, boolean verboseLogging) {
        verbose = verboseLogging;
        closeQuietly();
        try {
            Path dir = gameDir.resolve(".packwisp");
            Files.createDirectories(dir);
            Path logFile = dir.resolve("packwisp.log");
            if (Files.exists(logFile) && Files.size(logFile) > MAX_LOG_SIZE) {
                Path old = dir.resolve("packwisp.log.old");
                Files.deleteIfExists(old);
                Files.move(logFile, old);
            }
            writer = Files.newBufferedWriter(logFile, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            String timestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
            writer.write("===== " + timestamp + " packwisp " + Version.VERSION + " =====");
            writer.newLine();
            writer.flush();
        } catch (IOException e) {
            writer = null;
            System.err.println("无法写入日志文件: " + e.getMessage());
        }
    }

    public static synchronized void info(String message) {
        write("INFO", message);
    }

    public static synchronized void warn(String message) {
        write("WARN", message);
    }

    public static synchronized void error(String message, Throwable error) {
        write("ERROR", message);
        if (error != null && verbose) {
            StringWriter buffer = new StringWriter();
            error.printStackTrace(new PrintWriter(buffer));
            write("ERROR", buffer.toString());
        }
    }

    public static synchronized void debug(String message) {
        if (verbose) {
            write("DEBUG", message);
        }
    }

    private static void write(String level, String message) {
        if (writer == null) {
            return;
        }
        try {
            writer.write("[" + TIME.format(new Date()) + "] [" + level + "] " + message);
            writer.newLine();
            writer.flush();
        } catch (IOException ignored) {
            // 日志失败不能影响更新
        }
    }

    public static synchronized void close() {
        closeQuietly();
    }

    private static void closeQuietly() {
        if (writer != null) {
            try {
                writer.close();
            } catch (IOException ignored) {
                // ignore
            }
            writer = null;
        }
    }
}
