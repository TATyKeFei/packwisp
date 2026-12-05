package icu.tatyrealms.tatykefei.packwisp.cli;

import icu.tatyrealms.tatykefei.packwisp.util.PackwispException;

/**
 * 命令行参数错误
 */
public final class UsageException extends PackwispException {
    public UsageException(String message) {
        super(message);
    }
}
