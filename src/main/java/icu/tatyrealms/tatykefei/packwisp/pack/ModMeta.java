package icu.tatyrealms.tatykefei.packwisp.pack;

import icu.tatyrealms.tatykefei.packwisp.pack.toml.TomlTable;
import icu.tatyrealms.tatykefei.packwisp.util.HashFormat;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.PathUtil;

/**
 * .pw.toml 模组元数据
 */
public final class ModMeta {
    public String metaPath = "";
    public String name = "";
    public String filename = "";
    public String side = "both";
    public String downloadUrl = "";
    public HashFormat hashFormat = HashFormat.SHA256;
    public String hash = "";
    public String downloadMode = "url";
    public Long curseForgeFileId;
    public boolean optional;
    public boolean defaultEnabled;
    public String optionDescription = "";

    public static ModMeta parse(TomlTable table, String metaPath) throws PackwispException {
        ModMeta mod = new ModMeta();
        mod.metaPath = metaPath;

        String filename = table.getString("filename");
        if (filename == null || filename.trim().isEmpty()) {
            throw new PackwispException(metaPath + " 缺少 filename 字段");
        }
        mod.filename = filename;
        String name = table.getString("name");
        mod.name = name == null || name.trim().isEmpty() ? PathUtil.fileName(filename) : name.trim();

        String side = table.getString("side");
        if (side != null && !side.trim().isEmpty()) {
            String normalized = side.trim().toLowerCase();
            if (!"both".equals(normalized) && !"client".equals(normalized)
                    && !"server".equals(normalized)) {
                throw new PackwispException(metaPath + " 的 side 值无效: " + side);
            }
            mod.side = normalized;
        }

        TomlTable download = table.getTable("download");
        if (download == null) {
            throw new PackwispException(metaPath + " 缺少 [download] 表");
        }
        String url = download.getString("url");
        mod.downloadUrl = url == null ? "" : url.trim();
        String hashFormat = download.getString("hash-format");
        if (hashFormat != null && !hashFormat.trim().isEmpty()) {
            mod.hashFormat = HashFormat.fromId(hashFormat);
        }
        mod.hash = valueOrEmpty(download.getString("hash"));
        String mode = download.getString("mode");
        if (mode != null && !mode.trim().isEmpty()) {
            String normalizedMode = mode.trim();
            if (!"url".equals(normalizedMode) && !"metadata:curseforge".equals(normalizedMode)) {
                throw new PackwispException(metaPath + " 使用了不支持的下载模式: " + mode);
            }
            mod.downloadMode = normalizedMode;
        }

        TomlTable update = table.getTable("update");
        if (update != null) {
            TomlTable curseforge = update.getTable("curseforge");
            if (curseforge != null) {
                Long fileId = curseforge.getLong("file-id");
                if (fileId != null && fileId.longValue() > 0) {
                    mod.curseForgeFileId = fileId;
                }
            }
        }

        TomlTable option = table.getTable("option");
        if (option != null) {
            Boolean optional = option.getBoolean("optional");
            mod.optional = optional != null && optional.booleanValue();
            Boolean defaultValue = option.getBoolean("default");
            mod.defaultEnabled = defaultValue != null && defaultValue.booleanValue();
            String description = option.getString("description");
            mod.optionDescription = description == null ? "" : description;
        }

        if (!mod.optional) {
            mod.defaultEnabled = true;
        }
        return mod;
    }

    public boolean matchesSide(String requestedSide) {
        if ("both".equals(side) || "both".equals(requestedSide)) {
            return true;
        }
        return side.equals(requestedSide);
    }

    private static String valueOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
