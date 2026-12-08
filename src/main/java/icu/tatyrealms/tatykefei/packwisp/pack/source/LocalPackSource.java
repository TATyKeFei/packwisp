package icu.tatyrealms.tatykefei.packwisp.pack.source;

import icu.tatyrealms.tatykefei.packwisp.download.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.download.HttpResource;
import icu.tatyrealms.tatykefei.packwisp.download.HttpUrls;
import icu.tatyrealms.tatykefei.packwisp.download.LocalResource;
import icu.tatyrealms.tatykefei.packwisp.download.Resource;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.PathUtil;

import java.nio.file.Path;

public final class LocalPackSource extends PackSource {
    private final Path packRoot;
    private final Path packToml;

    public LocalPackSource(Path packToml, HttpConfig httpConfig) {
        super(httpConfig, packToml.toAbsolutePath().normalize().toString(),
                packToml.toAbsolutePath().normalize().toString());
        this.packToml = packToml.toAbsolutePath().normalize();
        this.packRoot = this.packToml.getParent();
    }

    @Override
    public Resource packTomlResource() {
        return new LocalResource(packToml);
    }

    @Override
    public Resource openPackFile(String relativePath) throws PackwispException {
        String normalized = PathUtil.normalize(relativePath, "整合包文件路径");
        return new LocalResource(PathUtil.resolvePackPath(packRoot, normalized));
    }

    @Override
    public Resource resolveDownload(String rawUrl, String metaPath) throws PackwispException {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            throw new PackwispException("模组元数据缺少下载地址");
        }
        String value = rawUrl.trim();
        if (HttpUrls.isHttpUrl(value)) {
            return new HttpResource(HttpUrls.safeAbsolute(value));
        }
        if (HttpUrls.isFileUrl(value)) {
            throw new PackwispException("不支持 file:// 下载地址: " + value);
        }
        String normalizedMeta = PathUtil.normalize(metaPath, "元数据路径");
        String dir = PathUtil.parent(normalizedMeta);
        String target = PathUtil.join(dir, value, "下载路径");
        return new LocalResource(PathUtil.resolvePackPath(packRoot, target));
    }
}
