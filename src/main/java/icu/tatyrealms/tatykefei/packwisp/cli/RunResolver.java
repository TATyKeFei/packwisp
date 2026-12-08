package icu.tatyrealms.tatykefei.packwisp.cli;

import icu.tatyrealms.tatykefei.packwisp.download.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.download.HttpUrls;
import icu.tatyrealms.tatykefei.packwisp.pack.source.PackSource;
import icu.tatyrealms.tatykefei.packwisp.pack.source.PackSourceFactory;
import icu.tatyrealms.tatykefei.packwisp.state.State;
import icu.tatyrealms.tatykefei.packwisp.state.StateStore;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.PathUtil;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 把命令行参数解析成整合包来源和游戏目录
 */
public final class RunResolver {
    private RunResolver() {
    }

    public static RunContext resolve(Options options, HttpConfig httpConfig) throws PackwispException {
        Path explicitGameDir = options.gameDir == null ? null
                : options.gameDir.toAbsolutePath().normalize();
        Path fallbackGameDir = options.configuredGameDir == null
                ? PathUtil.currentDirectory() : options.configuredGameDir;
        Path gameDir = explicitGameDir == null ? fallbackGameDir : explicitGameDir;
        String positional = options.positional == null ? null
                : ArgumentParser.expandUser(options.positional.trim());

        if (options.packArgument != null) {
            if (explicitGameDir != null && positional != null) {
                throw new PackwispException("同时指定了 --game-dir 和位置参数, 无法确定游戏目录");
            }
            Path target = positional == null ? gameDir : toLocalPath(positional);
            return resolveSource(target, options.packArgument, httpConfig);
        }

        if (positional == null) {
            return resolveSource(gameDir, options.configuredPack, httpConfig);
        }

        if (HttpUrls.isHttpUrl(positional)) {
            return resolveSource(gameDir, positional, httpConfig);
        }

        Path local = toLocalPath(positional);
        if (Files.isDirectory(local)) {
            Path packToml = local.resolve("pack.toml");
            boolean hasState = Files.isRegularFile(StateStore.stateFile(local));
            boolean hasPackToml = Files.isRegularFile(packToml);
            boolean hasGameMarkers = looksLikeGameDir(local);

            if (hasState || (hasGameMarkers && !hasPackToml)) {
                if (explicitGameDir != null) {
                    throw new PackwispException("同时指定了 --game-dir 和游戏目录位置参数");
                }
                return resolveSource(local, options.configuredPack, httpConfig);
            }
            if (hasPackToml) {
                return resolveSource(gameDir, local.toString(), httpConfig);
            }
            throw new PackwispException("目录中既没有 pack.toml 也不像游戏目录: " + local);
        }

        if (!Files.exists(local)) {
            throw new PackwispException("路径不存在: " + local);
        }

        return resolveSource(gameDir, local.toString(), httpConfig);
    }

    public static Path rollbackGameDir(Options options) {
        if (options.gameDir != null) {
            return options.gameDir.toAbsolutePath().normalize();
        }
        if (options.positional != null && !HttpUrls.isHttpUrl(options.positional)) {
            try {
                Path path = toLocalPath(ArgumentParser.expandUser(options.positional.trim()));
                if (Files.isDirectory(path)) {
                    return path;
                }
            } catch (PackwispException ignored) {
            }
        }
        return options.configuredGameDir == null ? PathUtil.currentDirectory() : options.configuredGameDir;
    }

    private static RunContext resolveSource(Path gameDir, String source, HttpConfig httpConfig)
            throws PackwispException {
        validateGameDir(gameDir);
        if (source == null) {
            State state = StateStore.load(gameDir);
            source = state.packSource;
            if (source == null || source.trim().isEmpty()) {
                throw new MissingPackSourceException();
            }
        }
        PackSource pack = PackSourceFactory.create(source, httpConfig);
        return new RunContext(pack, gameDir);
    }

    private static Path toLocalPath(String value) throws PackwispException {
        if (HttpUrls.isFileUrl(value)) {
            try {
                return Paths.get(new URI(value)).toAbsolutePath().normalize();
            } catch (URISyntaxException | IllegalArgumentException e) {
                throw new PackwispException("file:// 地址格式不正确: " + value, e);
            }
        }
        try {
            return Paths.get(value).toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            throw new PackwispException("路径格式不正确: " + value, e);
        }
    }

    private static void validateGameDir(Path gameDir) throws PackwispException {
        if (Files.exists(gameDir) && !Files.isDirectory(gameDir)) {
            throw new PackwispException("游戏目录不是文件夹: " + gameDir);
        }
    }

    private static boolean looksLikeGameDir(Path directory) {
        return Files.isDirectory(directory.resolve("mods"))
                || Files.isDirectory(directory.resolve("saves"))
                || Files.isDirectory(directory.resolve("config"))
                || Files.isRegularFile(directory.resolve("options.txt"))
                || Files.isDirectory(directory.resolve(".minecraft"))
                || Files.isRegularFile(StateStore.stateFile(directory));
    }

    public static final class MissingPackSourceException extends PackwispException {
        private MissingPackSourceException() {
            super("该游戏目录没有保存整合包来源, 请在 packwisp.toml 中设置 pack 或通过 --pack 指定整合包地址");
        }
    }
}
