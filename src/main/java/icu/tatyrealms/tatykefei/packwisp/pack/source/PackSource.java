package icu.tatyrealms.tatykefei.packwisp.pack.source;

import icu.tatyrealms.tatykefei.packwisp.download.HttpConfig;
import icu.tatyrealms.tatykefei.packwisp.download.Resource;
import icu.tatyrealms.tatykefei.packwisp.util.Cancellation;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;
import icu.tatyrealms.tatykefei.packwisp.util.IoUtil;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;

import java.io.IOException;
import java.io.InputStream;

/**
 * 整合包来源, 支持 HTTP 地址与本地目录
 */
public abstract class PackSource {
    protected final HttpConfig httpConfig;
    protected final String sourceKey;
    protected final String packTomlLocation;

    protected PackSource(HttpConfig httpConfig, String sourceKey, String packTomlLocation) {
        this.httpConfig = httpConfig;
        this.sourceKey = sourceKey;
        this.packTomlLocation = packTomlLocation;
    }

    public String sourceKey() {
        return sourceKey;
    }

    public String packTomlLocation() {
        return packTomlLocation;
    }

    public abstract Resource packTomlResource();

    public abstract Resource openPackFile(String relativePath) throws PackwispException;

    public abstract Resource resolveDownload(String rawUrl, String metaPath) throws PackwispException;

    public byte[] read(Resource resource, int maxBytes, Cancellation cancellation)
            throws IOException, CancelledException, PackwispException {
        InputStream input = resource.open(httpConfig, cancellation);
        try {
            return IoUtil.readAll(input, maxBytes, cancellation);
        } finally {
            input.close();
        }
    }

    public byte[] readPackFile(String relativePath, int maxBytes, Cancellation cancellation)
            throws IOException, CancelledException, PackwispException {
        return read(openPackFile(relativePath), maxBytes, cancellation);
    }

    public byte[] readPackToml(int maxBytes, Cancellation cancellation)
            throws IOException, CancelledException, PackwispException {
        return read(packTomlResource(), maxBytes, cancellation);
    }

    @Override
    public String toString() {
        return sourceKey;
    }
}
