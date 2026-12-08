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
        String positional = options.positional == null ? null
                : ArgumentParser.expandUser(options.positional.trim());

        if (options.packArgument != null) {
            if (explicitGameDir != null && positional != null) {
                throw new PackwispException("同时指定了 --game-dir 和位置参数, 无法确定游戏目录");
            }
            PackSource source = PackSourceFactory.create(options.packArgument, httpConfig);
            Path gameDir;
            if (explicitGameDir != null) {
                gameDir = explicitGameDir;
            } else if (positional != null) {
                gameDir = toGameDir(positional);
            } else {
                gameDir = PathUtil.currentDirectory();
            }
            validateGameDir(gameDir);
            return new RunContext(source, gameDir);
        }

        if (positional == null) {
            Path gameDir = explicitGameDir != null ? explicitGameDir : PathUtil.currentDirectory();
            validateGameDir(gameDir);
            return fromSavedSource(gameDir, httpConfig);
        }

        if (HttpUrls.isHttpUrl(positional)) {
            Path gameDir = explicitGameDir != null ? explicitGameDir : PathUtil.currentDirectory();
            validateGameDir(gameDir);
            return new RunContext(PackSourceFactory.create(positional, httpConfig), gameDir);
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
                validateGameDir(local);
                return fromSavedSource(local, httpConfig);
            }
            if (hasPackToml) {
                Path gameDir = explicitGameDir != null ? explicitGameDir : PathUtil.currentDirectory();
                validateGameDir(gameDir);
                return new RunContext(PackSourceFactory.create(local.toString(), httpConfig), gameDir);
            }
            if (hasGameMarkers) {
                if (explicitGameDir != null) {
                    throw new PackwispException("同时指定了 --game-dir 和游戏目录位置参数");
                }
                validateGameDir(local);
                return fromSavedSource(local, httpConfig);
            }
            throw new PackwispException("目录中既没有 pack.toml 也不像游戏目录: " + local);
        }

        if (!Files.exists(local)) {
            throw new PackwispException("路径不存在: " + local);
        }

        Path gameDir = explicitGameDir != null ? explicitGameDir : PathUtil.currentDirectory();
        validateGameDir(gameDir);
        return new RunContext(PackSourceFactory.create(local.toString(), httpConfig), gameDir);
    }

    private static RunContext fromSavedSource(Path gameDir, HttpConfig httpConfig) throws PackwispException {
        State state = StateStore.load(gameDir);
        if (state.packSource == null || state.packSource.trim().isEmpty()) {
            throw new PackwispException("该游戏目录没有保存整合包来源, 请通过 --pack 指定整合包地址");
        }
        return new RunContext(PackSourceFactory.create(state.packSource, httpConfig), gameDir);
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

    private static Path toGameDir(String value) throws PackwispException {
        Path path = toLocalPath(value);
        validateGameDir(path);
        return path;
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
}
