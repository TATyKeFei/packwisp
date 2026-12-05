package icu.tatyrealms.tatykefei.packwisp.util;

/**
 * 一个带格式的期望哈希值
 */
public final class HashSpec {
    private final HashFormat format;
    private final String value;

    public HashSpec(HashFormat format, String value) {
        this.format = format;
        this.value = value == null ? "" : value.trim();
    }

    public HashFormat format() {
        return format;
    }

    public String value() {
        return value;
    }

    public boolean isEmpty() {
        return value.isEmpty();
    }

    public boolean matches(String actual) {
        if (isEmpty()) {
            return true;
        }
        if (actual == null) {
            return false;
        }
        if (format == HashFormat.MURMUR2) {
            return normalizeMurmur2(value).equals(normalizeMurmur2(actual));
        }
        return value.equalsIgnoreCase(actual.trim());
    }

    public static String normalizeMurmur2(String value) {
        String trimmed = value == null ? "" : value.trim();
        try {
            long parsed = Long.parseLong(trimmed);
            return Long.toString(parsed & 0xffffffffL);
        } catch (NumberFormatException ignored) {
            return trimmed;
        }
    }

    @Override
    public String toString() {
        return format.id() + ":" + value;
    }
}
