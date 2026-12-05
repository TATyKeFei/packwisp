package icu.tatyrealms.tatykefei.packwisp.net;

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

    public abstract String describe();

    public abstract long length();

    public abstract boolean isRemote();

    public boolean isLocalFile() {
        return false;
    }
}
