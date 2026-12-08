package icu.tatyrealms.tatykefei.packwisp.download;

import icu.tatyrealms.tatykefei.packwisp.util.Cancellation;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;

import java.io.IOException;
import java.io.InputStream;

public final class HttpResource extends Resource {
    private final String url;

    public HttpResource(String url) {
        this.url = url;
    }

    public String url() {
        return url;
    }

    @Override
    public InputStream open(HttpConfig config, Cancellation cancellation)
            throws IOException, CancelledException {
        return Http.open(url, config, cancellation);
    }

    @Override
    public Opened openFrom(HttpConfig config, Cancellation cancellation, long offset)
            throws IOException, CancelledException {
        return Http.openFrom(url, config, cancellation, offset);
    }

    @Override
    public String describe() {
        return url;
    }

    @Override
    public long length() {
        return -1;
    }

    @Override
    public boolean isRemote() {
        return true;
    }
}
