package icu.tatyrealms.tatykefei.packwisp.pack.source;

import icu.tatyrealms.tatykefei.packwisp.download.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.download.HttpResource;
import icu.tatyrealms.tatykefei.packwisp.download.HttpUrls;
import icu.tatyrealms.tatykefei.packwisp.download.Resource;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;
import icu.tatyrealms.tatykefei.packwisp.util.PathUtil;

public final class RemotePackSource extends PackSource {
    private final String packTomlUrl;

    public RemotePackSource(String packTomlUrl, HttpConfig httpConfig) {
        super(httpConfig, packTomlUrl, packTomlUrl);
        this.packTomlUrl = packTomlUrl;
    }

    @Override
    public Resource packTomlResource() {
        return new HttpResource(packTomlUrl);
    }

    @Override
    public Resource openPackFile(String relativePath) throws PackwispException {
        String normalized = PathUtil.normalize(relativePath, "整合包文件路径");
        return new HttpResource(HttpUrls.resolve(packTomlUrl, normalized));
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
        String metaUrl = HttpUrls.resolve(packTomlUrl, normalizedMeta);
        return new HttpResource(HttpUrls.resolve(metaUrl, value));
    }
}
