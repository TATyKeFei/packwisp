package icu.tatyrealms.tatykefei.packwisp.download;

import icu.tatyrealms.tatykefei.packwisp.util.Cancellation;
import icu.tatyrealms.tatykefei.packwisp.util.CancelledException;
import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;

import java.io.IOException;
import java.io.InputStream;

/**
 * 一个可读取的文件来源, 可能是 HTTP 地址或本地文件
 */
public abstract class Resource {
    public abstract InputStream open(HttpConfig config, Cancellation cancellation)
            throws IOException, CancelledException, PackwispException;

    /**
     * 从指定偏移量打开。默认不支持断点，从头返回；HTTP 源会发送 Range 请求。
     */
    public Opened openFrom(HttpConfig config, Cancellation cancellation, long offset)
            throws IOException, CancelledException, PackwispException {
        return new Opened(open(config, cancellation), false);
    }

    public abstract String describe();

    public abstract long length();

    public abstract boolean isRemote();

    public boolean isLocalFile() {
        return false;
    }

    /**
     * 打开结果, resumed 表示服务器确认从断点处继续（HTTP 206）
     */
    public static final class Opened {
        private final InputStream input;
        private final boolean resumed;
        private final String url;

        public Opened(InputStream input, boolean resumed) {
            this(input, resumed, null);
        }

        Opened(InputStream input, boolean resumed, String url) {
            this.input = input;
            this.resumed = resumed;
            this.url = url;
        }

        public InputStream input() {
            return input;
        }

        public boolean resumed() {
            return resumed;
        }

        public String url() {
            return url;
        }
    }
}
