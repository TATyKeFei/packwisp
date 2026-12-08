package icu.tatyrealms.tatykefei.packwisp.download;

import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;

/**
 * packwiz 地址解析工具
 */
public final class HttpUrls {
    private static final String PATH_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~!$&'()*+,;=:@/";
    private static final String SEGMENT_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~!$&'()*+,;=:@";

    private HttpUrls() {
    }

    public static boolean isHttpUrl(String value) {
        if (value == null) {
            return false;
        }
        String lower = value.trim().toLowerCase();
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    public static boolean isFileUrl(String value) {
        return value != null && value.trim().toLowerCase().startsWith("file:");
    }

    /**
     * 把用户输入的整合包地址规范为 pack.toml 的完整地址
     */
    public static String normalizePackUrl(String raw) throws PackwispException {
        String value = raw == null ? "" : raw.trim();
        if (!isHttpUrl(value)) {
            throw new PackwispException("整合包地址必须以 http:// 或 https:// 开头: " + raw);
        }
        try {
            URI uri = new URI(value);
            if (uri.getHost() == null || uri.getHost().isEmpty()) {
                throw new PackwispException("整合包地址缺少主机名: " + raw);
            }
            String path = uri.getRawPath();
            if (path == null) {
                path = "";
            }
            String query = uri.getRawQuery();
            String newPath;
            if (path.isEmpty() || path.endsWith("/")) {
                newPath = path + "pack.toml";
                query = null;
            } else {
                String last = path.substring(path.lastIndexOf('/') + 1);
                if (last.toLowerCase().endsWith(".toml")) {
                    newPath = path;
                } else {
                    newPath = path + "/pack.toml";
                    query = null;
                }
            }
            String result = build(uri.getScheme(), uri.getRawAuthority(), newPath, query);
            validateAbsolute(result);
            return result;
        } catch (URISyntaxException e) {
            throw new PackwispException("整合包地址格式不正确: " + raw, e);
        }
    }

    /**
     * 把绝对下载地址整理成可请求的形式
     */
    public static String safeAbsolute(String raw) throws PackwispException {
        String value = raw == null ? "" : raw.trim();
        if (!isHttpUrl(value)) {
            throw new PackwispException("下载地址必须以 http:// 或 https:// 开头: " + raw);
        }
        try {
            URI uri = new URI(value);
            validateAbsolute(uri);
            return uri.toASCIIString();
        } catch (URISyntaxException first) {
            String escaped = value
                    .replace(" ", "%20")
                    .replace("[", "%5B")
                    .replace("]", "%5D")
                    .replace("{", "%7B")
                    .replace("}", "%7D")
                    .replace("|", "%7C")
                    .replace("\"", "%22")
                    .replace("<", "%3C")
                    .replace(">", "%3E")
                    .replace("\\", "%5C")
                    .replace("^", "%5E")
                    .replace("`", "%60");
            try {
                URI uri = new URI(escaped);
                validateAbsolute(uri);
                return uri.toASCIIString();
            } catch (URISyntaxException second) {
                throw new PackwispException("下载地址格式不正确: " + raw, second);
            }
        }
    }

    /**
     * 相对于一个文件地址解析路径, 例如 pack.toml 到 index.toml
     */
    public static String resolve(String baseFileUrl, String relativePath) throws PackwispException {
        String relative = relativePath == null ? "" : relativePath.trim().replace('\\', '/');
        if (relative.isEmpty()) {
            return baseFileUrl;
        }
        if (isHttpUrl(relative)) {
            return safeAbsolute(relative);
        }
        if (isFileUrl(relative)) {
            throw new PackwispException("不支持 file:// 下载地址");
        }
        try {
            URI base = new URI(baseFileUrl);
            validateAbsolute(base);
            String rawPath = base.getRawPath();
            if (rawPath == null) {
                rawPath = "";
            }
            String dir;
            if (relative.startsWith("/")) {
                dir = "";
            } else {
                int slash = rawPath.lastIndexOf('/');
                dir = slash >= 0 ? rawPath.substring(0, slash + 1) : "/";
            }
            String fullPath = dir + encodePath(relative.startsWith("/") ? relative.substring(1) : relative);
            URI resolved = URI.create(build(base.getScheme(), base.getRawAuthority(), fullPath, null)).normalize();
            validateAbsolute(resolved);
            return resolved.toASCIIString();
        } catch (URISyntaxException e) {
            throw new PackwispException("无法解析相对地址 " + relativePath, e);
        } catch (IllegalArgumentException e) {
            throw new PackwispException("无法解析相对地址 " + relativePath, e);
        }
    }

    public static String encodePath(String path) {
        return encode(path, PATH_CHARS);
    }

    public static String encodeSegment(String segment) {
        return encode(segment, SEGMENT_CHARS);
    }

    private static String encode(String value, String allowed) {
        StringBuilder builder = new StringBuilder(value.length() + 16);
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        for (byte raw : bytes) {
            int b = raw & 0xff;
            char c = (char) b;
            if (b < 0x80 && allowed.indexOf(c) >= 0) {
                builder.append(c);
            } else {
                builder.append('%');
                builder.append(Character.toUpperCase(Character.forDigit((b >>> 4) & 0x0f, 16)));
                builder.append(Character.toUpperCase(Character.forDigit(b & 0x0f, 16)));
            }
        }
        return builder.toString();
    }

    private static String build(String scheme, String authority, String path, String query) {
        StringBuilder builder = new StringBuilder();
        builder.append(scheme).append("://").append(authority);
        if (path == null || path.isEmpty()) {
            builder.append('/');
        } else if (!path.startsWith("/")) {
            builder.append('/').append(path);
        } else {
            builder.append(path);
        }
        if (query != null && !query.isEmpty()) {
            builder.append('?').append(query);
        }
        return builder.toString();
    }

    private static void validateAbsolute(String value) throws PackwispException {
        try {
            validateAbsolute(new URI(value));
        } catch (URISyntaxException e) {
            throw new PackwispException("地址格式不正确: " + value, e);
        }
    }

    private static void validateAbsolute(URI uri) throws PackwispException {
        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
            throw new PackwispException("只支持 HTTP/HTTPS 地址: " + uri);
        }
        if (uri.getHost() == null || uri.getHost().isEmpty()) {
            throw new PackwispException("地址缺少主机名: " + uri);
        }
    }
}
