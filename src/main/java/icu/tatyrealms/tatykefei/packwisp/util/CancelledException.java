package icu.tatyrealms.tatykefei.packwisp.util;

/**
 * 用户取消更新
 */
public final class CancelledException extends Exception {
    public CancelledException() {
        super("更新已取消");
    }
}
