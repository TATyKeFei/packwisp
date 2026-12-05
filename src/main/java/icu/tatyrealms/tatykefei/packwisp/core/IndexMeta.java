package icu.tatyrealms.tatykefei.packwisp.core;

import icu.tatyrealms.tatykefei.packwisp.util.HashFormat;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.PathUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * index.toml
 */
public final class IndexMeta {
    public HashFormat defaultHashFormat = HashFormat.SHA256;
    public final List<IndexEntry> files = new ArrayList<IndexEntry>();

    public static IndexMeta parse(icu.tatyrealms.tatykefei.packwisp.toml.TomlTable table)
            throws PackwispException {
        IndexMeta index = new IndexMeta();
        String hashFormat = table.getString("hash-format");
        if (hashFormat != null && !hashFormat.trim().isEmpty()) {
            index.defaultHashFormat = HashFormat.fromId(hashFormat);
        }

        List<icu.tatyrealms.tatykefei.packwisp.toml.TomlTable> files = table.getTableArray("files");
        if (files == null) {
            return index;
        }
        for (icu.tatyrealms.tatykefei.packwisp.toml.TomlTable fileTable : files) {
            IndexEntry entry = new IndexEntry();
            String file = fileTable.getString("file");
            if (file == null || file.trim().isEmpty()) {
                throw new PackwispException("index.toml 中存在缺少 file 字段的条目");
            }
            entry.file = PathUtil.normalize(file, "index 条目路径");
            entry.hash = valueOrEmpty(fileTable.getString("hash"));
            String entryFormat = fileTable.getString("hash-format");
            if (entryFormat != null && !entryFormat.trim().isEmpty()) {
                entry.hashFormat = HashFormat.fromId(entryFormat);
            } else {
                entry.hashFormat = index.defaultHashFormat;
            }
            String alias = fileTable.getString("alias");
            if (alias != null && !alias.trim().isEmpty()) {
                entry.alias = PathUtil.normalize(alias, "index alias");
            }
            Boolean metafile = fileTable.getBoolean("metafile");
            entry.metafile = metafile != null && metafile.booleanValue();
            Boolean preserve = fileTable.getBoolean("preserve");
            entry.preserve = preserve != null && preserve.booleanValue();
            index.files.add(entry);
        }
        return index;
    }

    private static String valueOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
