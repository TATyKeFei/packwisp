package icu.tatyrealms.tatykefei.packwisp.state;

/**
 * Packwisp 管理的一个本地文件
 */
public final class InstalledFile {
    public String hashFormat = "";
    public String hash = "";
    public String metaPath = "";
    public boolean optional;
    public boolean enabled = true;
    public boolean preserve;
    public long size = -1;
    public String modifiedTime = "";

    public InstalledFile copy() {
        InstalledFile copy = new InstalledFile();
        copy.hashFormat = hashFormat;
        copy.hash = hash;
        copy.metaPath = metaPath;
        copy.optional = optional;
        copy.enabled = enabled;
        copy.preserve = preserve;
        copy.size = size;
        copy.modifiedTime = modifiedTime;
        return copy;
    }
}
