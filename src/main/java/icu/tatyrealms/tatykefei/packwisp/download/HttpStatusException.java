package icu.tatyrealms.tatykefei.packwisp.download;

import java.io.IOException;

public final class HttpStatusException extends IOException {
    private final int statusCode;
    private final String url;

    public HttpStatusException(int statusCode, String url, String detail) {
        super("HTTP " + statusCode + ": " + url
                + (detail == null || detail.isEmpty() ? "" : " (" + detail + ")"));
        this.statusCode = statusCode;
        this.url = url;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getUrl() {
        return url;
    }
}
