package icu.tatyrealms.tatykefei.packwisp.util;

/**
 * packwiz 支持的哈希格式
 */
public enum HashFormat {
    SHA1("sha1"),
    SHA256("sha256"),
    SHA512("sha512"),
    MD5("md5"),
    MURMUR2("murmur2");

    private final String id;

    HashFormat(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static HashFormat fromId(String id) throws PackwispException {
        if (id != null) {
            String normalized = id.trim().toLowerCase();
            for (HashFormat format : values()) {
                if (format.id.equals(normalized)) {
                    return format;
                }
            }
        }
        throw new PackwispException("不支持的哈希格式: " + id);
    }
}
