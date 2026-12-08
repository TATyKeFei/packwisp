package icu.tatyrealms.tatykefei.packwisp.pack.source;

import icu.tatyrealms.tatykefei.packwisp.download.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.download.HttpUrls;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public final class PackSourceFactory {
    private PackSourceFactory() {
    }

    public static PackSource create(String argument, HttpConfig httpConfig) throws PackwispException {
        if (argument == null || argument.trim().isEmpty()) {
            throw new PackwispException("请指定整合包地址");
        }
        String value = expandUser(argument.trim());
        if (HttpUrls.isHttpUrl(value)) {
            return new RemotePackSource(HttpUrls.normalizePackUrl(value), httpConfig);
        }
        if (HttpUrls.isFileUrl(value)) {
            try {
                value = Paths.get(new URI(value)).toString();
            } catch (URISyntaxException | IllegalArgumentException e) {
                throw new PackwispException("file:// 地址格式不正确: " + argument, e);
            }
        }

        Path path = Paths.get(value).toAbsolutePath().normalize();
        if (Files.isDirectory(path)) {
            path = path.resolve("pack.toml");
        }
        if (!Files.exists(path)) {
            throw new PackwispException("找不到整合包文件: " + path);
        }
        if (!Files.isRegularFile(path)) {
            throw new PackwispException("整合包路径不是文件: " + path);
        }
        if (!"pack.toml".equalsIgnoreCase(path.getFileName().toString())) {
            // 仍然允许, pack.toml 可以改名后由用户显式指定
        }
        return new LocalPackSource(path, httpConfig);
    }

    private static String expandUser(String value) {
        if (value.equals("~")) {
            return System.getProperty("user.home", value);
        }
        if (value.startsWith("~/") || value.startsWith("~\\")) {
            return System.getProperty("user.home", "~") + value.substring(1);
        }
        return value;
    }
}
