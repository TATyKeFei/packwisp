package icu.tatyrealms.tatykefei.packwisp.state;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * .packwisp/state.properties 的内存表示
 */
public final class State {
    public static final int FORMAT = 1;

    public int format = FORMAT;
    public String packSource = "";
    public String packName = "";
    public String packTomlHash = "";
    public String indexHash = "";
    public String side = "";
    public boolean complete;
    public long updatedAt;
    public final Map<String, Boolean> options = new LinkedHashMap<String, Boolean>();
    public final Map<String, InstalledFile> files = new LinkedHashMap<String, InstalledFile>();

    public State copy() {
        State copy = new State();
        copy.format = format;
        copy.packSource = packSource;
        copy.packName = packName;
        copy.packTomlHash = packTomlHash;
        copy.indexHash = indexHash;
        copy.side = side;
        copy.complete = complete;
        copy.updatedAt = updatedAt;
        copy.options.putAll(options);
        for (Map.Entry<String, InstalledFile> entry : files.entrySet()) {
            copy.files.put(entry.getKey(), entry.getValue().copy());
        }
        return copy;
    }
}
