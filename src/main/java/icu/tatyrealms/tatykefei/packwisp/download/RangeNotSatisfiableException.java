package icu.tatyrealms.tatykefei.packwisp.download;

import java.io.IOException;

/**
 * 服务器返回 416, 说明断点偏移对当前文件无效（文件可能已变化）
 */
public final class RangeNotSatisfiableException extends IOException {
    public RangeNotSatisfiableException(String message) {
        super(message);
    }
}
