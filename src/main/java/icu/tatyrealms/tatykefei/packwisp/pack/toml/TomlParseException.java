package icu.tatyrealms.tatykefei.packwisp.pack.toml;

/**
 * 解析 packwiz 使用的 TOML 文件时抛出的异常
 */
public final class TomlParseException extends Exception {
    private final int line;
    private final int column;

    public TomlParseException(String message, int line, int column) {
        super(message + " (第 " + line + " 行, 第 " + column + " 列)");
        this.line = line;
        this.column = column;
    }

    public int getLine() {
        return line;
    }

    public int getColumn() {
        return column;
    }
}
