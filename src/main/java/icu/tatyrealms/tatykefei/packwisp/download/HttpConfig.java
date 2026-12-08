package icu.tatyrealms.tatykefei.packwisp.download;

import icu.tatyrealms.tatykefei.packwisp.util.Version;

public final class HttpConfig {
    private final int connectTimeoutMillis;
    private final int readTimeoutMillis;
    private final String userAgent;

    public HttpConfig(int timeoutSeconds) {
        int timeout = Math.max(1, timeoutSeconds) * 1000;
        this.connectTimeoutMillis = timeout;
        this.readTimeoutMillis = timeout;
        this.userAgent = Version.USER_AGENT;
    }

    public int connectTimeoutMillis() {
        return connectTimeoutMillis;
    }

    public int readTimeoutMillis() {
        return readTimeoutMillis;
    }

    public String userAgent() {
        return userAgent;
    }
}
