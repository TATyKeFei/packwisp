package icu.tatyrealms.tatykefei.packwisp.state;

import icu.tatyrealms.tatykefei.packwisp.util.IoUtil;
import icu.tatyrealms.tatykefei.packwisp.util.Log;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * 状态文件读写
 */
public final class StateStore {
    public static final String STATE_DIR = ".packwisp";
    public static final String STATE_FILE = "state.properties";

    private StateStore() {
    }

    public static Path stateFile(Path gameDir) {
        return gameDir.resolve(STATE_DIR).resolve(STATE_FILE);
    }

    public static State load(Path gameDir) {
        State state = new State();
        Path statePath = stateFile(gameDir);
        if (!Files.isRegularFile(statePath)) {
            return state;
        }
        Properties properties = new Properties();
        try {
            Reader reader = Files.newBufferedReader(statePath, StandardCharsets.UTF_8);
            try {
                properties.load(reader);
            } finally {
                reader.close();
            }
        } catch (IOException | IllegalArgumentException e) {
            Log.warn("读取状态文件失败, 将按首次安装处理: " + e.getMessage());
            state.complete = false;
            return state;
        }

        try {
            state.format = parseInt(properties.getProperty("state.format"), State.FORMAT);
        } catch (NumberFormatException ignored) {
            state.format = State.FORMAT;
        }
        if (state.format > State.FORMAT) {
            Log.warn("状态文件版本比当前 Packwisp 新: " + state.format);
        }
        state.complete = Boolean.parseBoolean(properties.getProperty("state.complete", "false"));
        state.updatedAt = parseLong(properties.getProperty("state.updatedAt"), 0L);
        state.packSource = properties.getProperty("pack.source", "");
        state.packName = properties.getProperty("pack.name", "");
        state.packTomlHash = properties.getProperty("pack.tomlHash", "");
        state.indexHash = properties.getProperty("pack.indexHash", "");
        state.side = properties.getProperty("pack.side", "");

        for (String key : properties.stringPropertyNames()) {
            if (key.startsWith("option.")) {
                String metaPath = key.substring("option.".length());
                state.options.put(metaPath, Boolean.parseBoolean(properties.getProperty(key)));
            }
        }

        Set<String> paths = new HashSet<String>();
        for (String key : properties.stringPropertyNames()) {
            if (!key.startsWith("file.")) {
                continue;
            }
            int dot = key.lastIndexOf('.');
            if (dot <= "file.".length()) {
                continue;
            }
            paths.add(key.substring("file.".length(), dot));
        }
        for (String path : paths) {
            InstalledFile file = new InstalledFile();
            file.hashFormat = properties.getProperty("file." + path + ".hashFormat", "");
            file.hash = properties.getProperty("file." + path + ".hash", "");
            file.metaPath = properties.getProperty("file." + path + ".meta", "");
            file.optional = Boolean.parseBoolean(properties.getProperty("file." + path + ".optional", "false"));
            file.enabled = Boolean.parseBoolean(properties.getProperty("file." + path + ".enabled", "true"));
            file.preserve = Boolean.parseBoolean(properties.getProperty("file." + path + ".preserve", "false"));
            file.size = parseLong(properties.getProperty("file." + path + ".size"), -1L);
            file.modifiedTime = properties.getProperty("file." + path + ".modifiedTime", "");
            state.files.put(path, file);
        }
        return state;
    }

    public static boolean sameContents(State previous, State current) {
        return toProperties(previous).equals(toProperties(current));
    }

    private static Properties toProperties(State state) {
        Properties properties = new Properties();
        properties.setProperty("state.format", Integer.toString(state.format));
        properties.setProperty("state.complete", Boolean.toString(state.complete));
        properties.setProperty("state.updatedAt", Long.toString(state.updatedAt));
        properties.setProperty("pack.source", nullToEmpty(state.packSource));
        properties.setProperty("pack.name", nullToEmpty(state.packName));
        properties.setProperty("pack.tomlHash", nullToEmpty(state.packTomlHash));
        properties.setProperty("pack.indexHash", nullToEmpty(state.indexHash));
        properties.setProperty("pack.side", nullToEmpty(state.side));

        for (Map.Entry<String, Boolean> entry : state.options.entrySet()) {
            properties.setProperty("option." + entry.getKey(), Boolean.toString(entry.getValue()));
        }
        for (Map.Entry<String, InstalledFile> entry : state.files.entrySet()) {
            String prefix = "file." + entry.getKey() + ".";
            InstalledFile file = entry.getValue();
            properties.setProperty(prefix + "hashFormat", nullToEmpty(file.hashFormat));
            properties.setProperty(prefix + "hash", nullToEmpty(file.hash));
            properties.setProperty(prefix + "meta", nullToEmpty(file.metaPath));
            properties.setProperty(prefix + "optional", Boolean.toString(file.optional));
            properties.setProperty(prefix + "enabled", Boolean.toString(file.enabled));
            properties.setProperty(prefix + "preserve", Boolean.toString(file.preserve));
            properties.setProperty(prefix + "size", Long.toString(file.size));
            properties.setProperty(prefix + "modifiedTime", nullToEmpty(file.modifiedTime));
        }
        return properties;
    }

    public static void save(Path gameDir, State state) throws PackwispException {
        Properties properties = toProperties(state);
        Path dir = gameDir.resolve(STATE_DIR);
        Path target = dir.resolve(STATE_FILE);
        Path temp = dir.resolve(STATE_FILE + ".tmp");
        try {
            Files.createDirectories(dir);
            Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8);
            try {
                properties.store(writer, "Packwisp state");
            } finally {
                writer.close();
            }
            IoUtil.replace(temp, target);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
                // ignore
            }
            throw new PackwispException("无法保存状态文件 " + target + ": " + e.getMessage(), e);
        }
    }

    private static int parseInt(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        return Integer.parseInt(value.trim());
    }

    private static long parseLong(String value, long fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
