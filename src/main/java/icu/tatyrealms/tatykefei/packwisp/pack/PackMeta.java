package icu.tatyrealms.tatykefei.packwisp.pack;

import icu.tatyrealms.tatykefei.packwisp.pack.toml.TomlTable;
import icu.tatyrealms.tatykefei.packwisp.util.HashFormat;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.PathUtil;

/**
 * pack.toml
 */
public final class PackMeta {
    public String name = "未命名整合包";
    public String version = "";
    public String author = "";
    public String description = "";
    public String packFormat = "packwiz:1.1.0";
    public String minecraftVersion = "";
    public String loader = "";
    public String indexFile = "index.toml";
    public HashFormat indexHashFormat = HashFormat.SHA256;
    public String indexHash = "";

    public static PackMeta parse(TomlTable table) throws PackwispException {
        PackMeta pack = new PackMeta();
        String name = table.getString("name");
        if (name != null && !name.trim().isEmpty()) {
            pack.name = name.trim();
        }
        pack.version = valueOrEmpty(table.getString("version"));
        pack.author = valueOrEmpty(table.getString("author"));
        pack.description = valueOrEmpty(table.getString("description"));
        pack.packFormat = valueOrEmpty(table.getString("pack-format"));
        if (pack.packFormat.isEmpty()) {
            pack.packFormat = "packwiz:1.1.0";
        }
        validatePackFormat(pack.packFormat);

        TomlTable versions = table.getTable("versions");
        if (versions != null) {
            pack.minecraftVersion = valueOrEmpty(versions.getString("minecraft"));
            pack.loader = detectLoader(versions);
        }

        TomlTable index = table.getTable("index");
        if (index != null) {
            String file = index.getString("file");
            if (file != null && !file.trim().isEmpty()) {
                pack.indexFile = PathUtil.normalize(file, "index.file");
            }
            String hashFormat = index.getString("hash-format");
            if (hashFormat != null && !hashFormat.trim().isEmpty()) {
                pack.indexHashFormat = HashFormat.fromId(hashFormat);
            }
            pack.indexHash = valueOrEmpty(index.getString("hash"));
        }
        return pack;
    }

    private static void validatePackFormat(String format) throws PackwispException {
        if (!format.startsWith("packwiz:")) {
            throw new PackwispException("不是 packwiz 整合包: pack-format = " + format);
        }
        String version = format.substring("packwiz:".length());
        int dot = version.indexOf('.');
        String majorText = dot < 0 ? version : version.substring(0, dot);
        try {
            int major = Integer.parseInt(majorText);
            if (major > 1) {
                throw new PackwispException("整合包格式版本过新: " + format + ", 请更新 Packwisp");
            }
            if (major < 1) {
                throw new PackwispException("不支持的整合包格式版本: " + format);
            }
        } catch (NumberFormatException e) {
            throw new PackwispException("pack-format 不是有效的版本号: " + format, e);
        }
    }

    private static String detectLoader(TomlTable versions) {
        String[] loaders = {"neoforge", "forge", "fabric", "quilt", "liteloader", "purpur", "paper"};
        for (String loader : loaders) {
            String version = versions.getString(loader);
            if (version != null && !version.trim().isEmpty()) {
                return loader + " " + version.trim();
            }
        }
        return "";
    }

    private static String valueOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
