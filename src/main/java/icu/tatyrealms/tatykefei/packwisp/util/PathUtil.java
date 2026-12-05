package icu.tatyrealms.tatykefei.packwisp.util;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

/**
 * packwiz 路径安全处理
 */
public final class PathUtil {
    private static final String[] WINDOWS_RESERVED = {
            "con", "prn", "aux", "nul",
            "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
            "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9"
    };

    private PathUtil() {
    }

    public static String normalize(String raw, String what) throws PackwispException {
        return normalize(raw, what, true);
    }

    private static String normalize(String raw, String what, boolean rejectEmpty) throws PackwispException {
        if (raw == null) {
            throw new PackwispException(what + " 为空");
        }
        if (raw.indexOf('\0') >= 0) {
            throw new PackwispException(what + " 包含 NUL 字符");
        }
        String value = raw.replace('\\', '/');
        if (value.startsWith("/")) {
            value = value.substring(1);
        }

        Deque<String> stack = new ArrayDeque<String>();
        String[] parts = value.split("/", -1);
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part)) {
                continue;
            }
            if ("..".equals(part)) {
                if (stack.isEmpty()) {
                    throw new PackwispException(what + " 试图跳出整合包目录: " + raw);
                }
                stack.removeLast();
                continue;
            }
            validateComponent(part, what, raw);
            stack.addLast(part);
        }
        if (stack.isEmpty()) {
            if (rejectEmpty) {
                throw new PackwispException(what + " 不能为空");
            }
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (String part : stack) {
            if (builder.length() > 0) {
                builder.append('/');
            }
            builder.append(part);
        }
        return builder.toString();
    }

    public static String join(String baseDir, String relative, String what) throws PackwispException {
        if (relative == null) {
            throw new PackwispException(what + " 为空");
        }
        String rel = relative.replace('\\', '/');
        String base = baseDir == null ? "" : baseDir;
        if (rel.startsWith("/")) {
            base = "";
        }
        String combined = base.isEmpty() ? rel : base + "/" + rel;
        return normalize(combined, what);
    }

    public static String parent(String path) {
        if (path == null) {
            return "";
        }
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    public static String fileName(String path) {
        if (path == null) {
            return "";
        }
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    public static void validateDestination(String path) throws PackwispException {
        String first = path;
        int slash = first.indexOf('/');
        if (slash >= 0) {
            first = first.substring(0, slash);
        }
        boolean matches;
        if (isWindows()) {
            matches = ".packwisp".equalsIgnoreCase(first);
        } else {
            matches = ".packwisp".equals(first);
        }
        if (matches) {
            throw new PackwispException("整合包不能写入 Packwisp 的状态目录: " + path);
        }
    }

    public static Path resolveGamePath(Path gameDir, String relative) throws PackwispException {
        String normalized = normalize(relative, "文件路径");
        validateDestination(normalized);
        return resolveWithin(gameDir, normalized);
    }

    public static Path resolvePackPath(Path packRoot, String relative) throws PackwispException {
        String normalized = normalize(relative, "整合包文件路径");
        return resolveWithin(packRoot, normalized);
    }

    private static Path resolveWithin(Path root, String normalized) throws PackwispException {
        Path path = root.resolve(normalized.replace('/', File.separatorChar)).normalize();
        if (!path.startsWith(root.normalize())) {
            throw new PackwispException("路径超出了允许的目录: " + normalized);
        }
        return path;
    }

    private static void validateComponent(String part, String what, String raw) throws PackwispException {
        if (part.indexOf(':') >= 0) {
            throw new PackwispException(what + " 包含不允许的字符 ':': " + raw);
        }
        if (part.indexOf('\r') >= 0 || part.indexOf('\n') >= 0) {
            throw new PackwispException(what + " 包含换行符: " + raw);
        }
        if (isWindows()) {
            if (part.endsWith(".") || part.endsWith(" ")) {
                throw new PackwispException(what + " 包含 Windows 不允许的结尾字符: " + raw);
            }
            String base = part;
            int dot = base.indexOf('.');
            if (dot >= 0) {
                base = base.substring(0, dot);
            }
            String lower = base.toLowerCase(Locale.ROOT);
            for (String reserved : WINDOWS_RESERVED) {
                if (reserved.equals(lower)) {
                    throw new PackwispException(what + " 使用了 Windows 保留名称: " + raw);
                }
            }
        }
    }

    private static boolean isWindows() {
        return File.separatorChar == '\\';
    }

    public static Path currentDirectory() {
        return Paths.get("").toAbsolutePath().normalize();
    }
}
