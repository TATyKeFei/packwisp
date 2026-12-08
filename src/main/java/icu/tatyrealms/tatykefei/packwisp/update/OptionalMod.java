package icu.tatyrealms.tatykefei.packwisp.update;

/**
 * 供界面展示的可选模组
 */
public final class OptionalMod {
    public final String metaPath;
    public final String name;
    public final String description;
    public final boolean defaultEnabled;

    public OptionalMod(String metaPath, String name, String description, boolean defaultEnabled) {
        this.metaPath = metaPath;
        this.name = name;
        this.description = description == null ? "" : description;
        this.defaultEnabled = defaultEnabled;
    }
}
