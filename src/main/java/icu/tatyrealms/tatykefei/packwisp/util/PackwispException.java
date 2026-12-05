package icu.tatyrealms.tatykefei.packwisp.util;

/**
 * 可以直接展示给用户的错误
 */
public class PackwispException extends Exception {
    public PackwispException(String message) {
        super(message);
    }

    public PackwispException(String message, Throwable cause) {
        super(message, cause);
    }
}
