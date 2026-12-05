package icu.tatyrealms.tatykefei.packwisp.net;

import icu.tatyrealms.tatykefei.packwisp.util.Cancellation;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;

import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 基于 HttpURLConnection 的最小 HTTP 客户端
 */
public final class Http {
    private static final int MAX_REDIRECTS = 6;

    private Http() {
    }

    public static byte[] getBytes(String url, HttpConfig config, int maxBytes,
                                  Cancellation cancellation)
            throws IOException, CancelledException {
        InputStream input = open(url, config, cancellation);
        try {
            return icu.tatyrealms.tatykefei.packwisp.util.IoUtil.readAll(input, maxBytes, cancellation);
        } finally {
            input.close();
        }
    }

    public static InputStream open(String url, HttpConfig config, Cancellation cancellation)
            throws IOException, CancelledException {
        String current = url;
        for (int redirect = 0; redirect <= MAX_REDIRECTS; redirect++) {
            if (cancellation != null) {
                cancellation.check();
            }
            HttpURLConnection connection = (HttpURLConnection) new URL(current).openConnection();
            connection.setConnectTimeout(config.connectTimeoutMillis());
            connection.setReadTimeout(config.readTimeoutMillis());
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("User-Agent", config.userAgent());
            connection.setRequestProperty("Accept", "*/*");
            connection.setRequestProperty("Accept-Encoding", "identity");

            int code = connection.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = connection.getHeaderField("Location");
                connection.disconnect();
                if (location == null || location.isEmpty()) {
                    throw new IOException("服务器返回重定向但没有 Location: " + current);
                }
                current = new URL(new URL(current), location).toString();
                continue;
            }
            if (code < 200 || code >= 300) {
                String detail = readErrorBody(connection);
                connection.disconnect();
                throw new HttpStatusException(code, current, detail);
            }
            InputStream raw = connection.getInputStream();
            return new ConnectionInputStream(raw, connection);
        }
        throw new IOException("重定向次数过多: " + url);
    }

    private static String readErrorBody(HttpURLConnection connection) {
        InputStream error = connection.getErrorStream();
        if (error == null) {
            return null;
        }
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int total = 0;
            int read;
            while ((read = error.read(buffer)) >= 0 && total < 4096) {
                output.write(buffer, 0, read);
                total += read;
            }
            String text = new String(output.toByteArray(), "UTF-8").replace('\n', ' ').replace('\r', ' ');
            text = text.trim();
            if (text.length() > 240) {
                text = text.substring(0, 240) + "...";
            }
            return text;
        } catch (IOException ignored) {
            return null;
        } finally {
            try {
                error.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    private static final class ConnectionInputStream extends FilterInputStream {
        private final HttpURLConnection connection;
        private boolean closed;

        private ConnectionInputStream(InputStream input, HttpURLConnection connection) {
            super(input);
            this.connection = connection;
        }

        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            closed = true;
            try {
                super.close();
            } finally {
                connection.disconnect();
            }
        }
    }
}
