package icu.tatyrealms.tatykefei.packwisp.util;

/**
 * 用于在耗时操作中检查用户是否取消
 */
public interface Cancellation {
    void check() throws CancelledException;
}
