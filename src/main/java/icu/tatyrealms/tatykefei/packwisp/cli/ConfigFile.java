package icu.tatyrealms.tatykefei.packwisp.cli;

import icu.tatyrealms.tatykefei.packwisp.download.Http;
import icu.tatyrealms.tatykefei.packwisp.download.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.download.HttpUrls;
import icu.tatyrealms.tatykefei.packwisp.download.Resource;
import icu.tatyrealms.tatykefei.packwisp.pack.toml.TomlParseException;
import icu.tatyrealms.tatykefei.packwisp.pack.toml.TomlParser;
import icu.tatyrealms.tatykefei.packwisp.update.UpdateConfig;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;
import icu.tatyrealms.tatykefei.packwisp.util.IoUtil;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.PathUtil;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Map;

public final class ConfigFile {
    private static final String DEFAULT_NAME = "packwisp.toml";
    private static final int MAX_BYTES = 1024 * 1024;

    private ConfigFile() {
    }

    public static Options load(String[] args, Options commandLine) throws UsageException, CancelledException {
        Path workingDir = PathUtil.currentDirectory();
        String specified = commandLine.configLocation;
        String location = specified == null ? workingDir.resolve(DEFAULT_NAME).toString() : specified.trim();
        try {
            if (HttpUrls.isHttpUrl(location)) {
                String url = HttpUrls.safeAbsolute(location);
                Resource.Opened opened = Http.openFrom(url, new HttpConfig(commandLine.timeoutSeconds), null, 0);
                try (InputStream input = opened.input()) {
                    Options defaults = parse(input, workingDir, URI.create(opened.url()));
                    return ArgumentParser.parse(args, defaults);
                }
            }

            Path path = resolveLocal(workingDir, location);
            location = path.toString();
            if (specified == null && Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
                if (commandLine.dryRun || commandLine.rollback) {
                    return commandLine;
                }
                if (generate(path)) {
                    System.out.println("已生成示例配置文件 " + path);
                    commandLine.configGenerated = true;
                    return commandLine;
                }
            }
            if (!Files.isRegularFile(path)) {
                throw new IOException("配置文件不存在或不是普通文件");
            }
            try (InputStream input = Files.newInputStream(path)) {
                return ArgumentParser.parse(args, parse(input, path.getParent(), null));
            }
        } catch (IOException | IllegalArgumentException | PackwispException | TomlParseException e) {
            throw new UsageException("配置文件 " + location + ": " + e.getMessage());
        }
    }

    private static boolean generate(Path path) throws IOException {
        try (InputStream template = ConfigFile.class.getResourceAsStream("/" + DEFAULT_NAME)) {
            if (template == null) {
                throw new IOException("JAR 中缺少示例配置");
            }
            Path temp = Files.createTempFile(path.getParent(), "packwisp-config-", ".tmp");
            try {
                Files.copy(template, temp, StandardCopyOption.REPLACE_EXISTING);
                Files.move(temp, path);
                return true;
            } catch (FileAlreadyExistsException e) {
                return false;
            } finally {
                Files.deleteIfExists(temp);
            }
        }
    }

    private static Options parse(InputStream input, Path localBase, URI remoteBase)
            throws IOException, PackwispException, TomlParseException, CancelledException {
        byte[] contents = IoUtil.readAll(input, MAX_BYTES, null);
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(contents)).toString();
        Options defaults = new Options();
        for (Map.Entry<String, Object> entry : TomlParser.parse(text).raw().entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            switch (key) {
                case "pack":
                    defaults.configuredPack = resolvePack(localBase, remoteBase, string(key, value));
                    break;
                case "game-dir":
                    defaults.configuredGameDir = resolveLocal(localBase, string(key, value));
                    break;
                case "side":
                    defaults.side = ArgumentParser.side(string(key, value));
                    break;
                case "threads":
                    defaults.threads = integer(key, value, UpdateConfig.MAX_THREADS);
                    break;
                case "timeout":
                    defaults.timeoutSeconds = integer(key, value, 3600);
                    break;
                case "keep-backups":
                    defaults.keepBackups = integer(key, value, 50);
                    break;
                case "no-gui":
                    defaults.noGui = bool(key, value);
                    break;
                case "yes":
                    defaults.yes = bool(key, value);
                    break;
                case "no-prune":
                    defaults.noPrune = bool(key, value);
                    break;
                case "no-backup":
                    defaults.noBackup = bool(key, value);
                    break;
                case "verbose":
                    defaults.verbose = bool(key, value);
                    break;
                default:
                    throw new UsageException("未知配置项 " + key);
            }
        }
        return defaults;
    }

    private static String resolvePack(Path localBase, URI remoteBase, String value)
            throws PackwispException {
        if (HttpUrls.isHttpUrl(value)) {
            return HttpUrls.normalizePackUrl(value);
        }
        if (remoteBase != null) {
            return HttpUrls.normalizePackUrl(remoteBase.resolve(value).toString());
        }
        if (HttpUrls.isFileUrl(value)) {
            return Paths.get(URI.create(value)).toString();
        }
        return resolveLocal(localBase, value).toString();
    }

    private static Path resolveLocal(Path base, String value) throws UsageException {
        if (value.isEmpty()) {
            throw new UsageException("路径不能为空");
        }
        return base.resolve(ArgumentParser.expandUser(value)).normalize();
    }

    private static String string(String key, Object value) throws UsageException {
        if (!(value instanceof String) || ((String) value).trim().isEmpty()) {
            throw new UsageException(key + " 需要非空字符串");
        }
        return ((String) value).trim();
    }

    private static int integer(String key, Object value, int max) throws UsageException {
        if (!(value instanceof Long)) {
            throw new UsageException(key + " 需要整数");
        }
        return ArgumentParser.boundedInteger(key, value.toString(), max);
    }

    private static boolean bool(String key, Object value) throws UsageException {
        if (!(value instanceof Boolean)) {
            throw new UsageException(key + " 需要布尔值 true 或 false");
        }
        return (Boolean) value;
    }
}
