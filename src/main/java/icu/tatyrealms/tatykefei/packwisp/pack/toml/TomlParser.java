package icu.tatyrealms.tatykefei.packwisp.pack.toml;

import java.util.ArrayList;
import java.util.List;

/**
 * 面向 packwiz 文件的小型 TOML 解析器
 *
 * <p>支持 TOML 1.0 中 packwiz 会用到的常见语法, 包括表, 表数组,
 * 字符串, 多行字符串, 数组, 内联表, 整数, 浮点数和布尔值</p>
 */
public final class TomlParser {
    private final String text;
    private int pos;
    private int line = 1;
    private int column = 1;

    private TomlParser(String text) {
        this.text = text;
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            this.pos = 1;
        }
    }

    public static TomlTable parse(String text) throws TomlParseException {
        return new TomlParser(text).parseDocument();
    }

    private TomlTable parseDocument() throws TomlParseException {
        TomlTable root = new TomlTable();
        TomlTable current = root;

        skipAllWhitespaceAndComments();
        while (!eof()) {
            if (peek() == '[') {
                boolean arrayOfTables = peekNext() == '[';
                List<String> path = parseTableHeader();
                current = applyTableHeader(root, path, arrayOfTables);
            } else {
                parseAssignment(current);
            }
            finishStatement();
            skipAllWhitespaceAndComments();
        }
        return root;
    }

    private List<String> parseTableHeader() throws TomlParseException {
        expect('[');
        boolean arrayOfTables = false;
        if (peek() == '[') {
            advance();
            arrayOfTables = true;
        }
        skipInlineWhitespace();
        List<String> path = parseKeyPath();
        skipInlineWhitespace();
        expect(']');
        if (arrayOfTables) {
            expect(']');
        }
        return path;
    }

    private TomlTable applyTableHeader(TomlTable root, List<String> path, boolean arrayOfTables)
            throws TomlParseException {
        TomlTable current = root;
        for (int i = 0; i < path.size() - 1; i++) {
            String segment = path.get(i);
            Object value = current.get(segment);
            if (value == null) {
                TomlTable created = new TomlTable();
                current.put(segment, created);
                current = created;
            } else if (value instanceof TomlTable) {
                current = (TomlTable) value;
            } else if (value instanceof List) {
                List<?> list = (List<?>) value;
                if (list.isEmpty() || !(list.get(list.size() - 1) instanceof TomlTable)) {
                    throw error("表路径 " + segment + " 不是有效的表");
                }
                current = (TomlTable) list.get(list.size() - 1);
            } else {
                throw error("表路径 " + segment + " 与已有值冲突");
            }
        }

        String last = path.get(path.size() - 1);
        if (arrayOfTables) {
            Object value = current.get(last);
            List<TomlTable> list;
            if (value == null) {
                list = new ArrayList<TomlTable>();
                current.put(last, list);
            } else if (value instanceof List) {
                @SuppressWarnings("unchecked")
                List<TomlTable> existing = (List<TomlTable>) value;
                list = existing;
            } else {
                throw error("表数组 " + last + " 与已有值冲突");
            }
            TomlTable created = new TomlTable();
            list.add(created);
            return created;
        }

        Object value = current.get(last);
        if (value == null) {
            TomlTable created = new TomlTable();
            current.put(last, created);
            return created;
        }
        if (value instanceof TomlTable) {
            return (TomlTable) value;
        }
        throw error("表 " + last + " 与已有值冲突");
    }

    private void parseAssignment(TomlTable table) throws TomlParseException {
        List<String> path = parseKeyPath();
        skipInlineWhitespace();
        expect('=');
        skipInlineWhitespace();
        Object value = parseValue(false);

        TomlTable target = table;
        for (int i = 0; i < path.size() - 1; i++) {
            String segment = path.get(i);
            Object existing = target.get(segment);
            if (existing == null) {
                TomlTable created = new TomlTable();
                target.put(segment, created);
                target = created;
            } else if (existing instanceof TomlTable) {
                target = (TomlTable) existing;
            } else {
                throw error("键路径 " + segment + " 与已有值冲突");
            }
        }
        target.put(path.get(path.size() - 1), value);
    }

    private List<String> parseKeyPath() throws TomlParseException {
        List<String> parts = new ArrayList<String>();
        while (true) {
            skipInlineWhitespace();
            parts.add(parseKeySegment());
            skipInlineWhitespace();
            if (peek() == '.') {
                advance();
                continue;
            }
            break;
        }
        return parts;
    }

    private String parseKeySegment() throws TomlParseException {
        if (peek() == '"' || peek() == '\'') {
            if (peek() == '"' && peekNext() == '"' && peekNextNext() == '"') {
                throw error("键名不能使用多行字符串");
            }
            if (peek() == '\'' && peekNext() == '\'' && peekNextNext() == '\'') {
                throw error("键名不能使用多行字符串");
            }
            return parseString(true);
        }

        StringBuilder builder = new StringBuilder();
        while (!eof()) {
            char c = peek();
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                builder.append(c);
                advance();
            } else {
                break;
            }
        }
        if (builder.length() == 0) {
            throw error("缺少键名");
        }
        return builder.toString();
    }

    private Object parseValue(boolean inInlineTable) throws TomlParseException {
        skipInlineWhitespace();
        if (eof()) {
            throw error("缺少值");
        }
        char c = peek();
        if (c == '"' || c == '\'') {
            return parseString(false);
        }
        if (c == '[') {
            return parseArray();
        }
        if (c == '{') {
            return parseInlineTable();
        }
        return parseBareValue();
    }

    private String parseString(boolean key) throws TomlParseException {
        char quote = peek();
        boolean multiline = peekNext() == quote && peekNextNext() == quote;
        if (multiline) {
            if (key) {
                throw error("键名不能使用多行字符串");
            }
            advance();
            advance();
            advance();
            if (!eof() && peek() == '\r') {
                advance();
                if (!eof() && peek() == '\n') {
                    advance();
                }
            } else if (!eof() && peek() == '\n') {
                advance();
            }
            return quote == '"' ? parseMultilineBasicString() : parseMultilineLiteralString();
        }

        advance();
        if (quote == '\'') {
            return parseLiteralString();
        }
        return parseBasicString();
    }

    private String parseBasicString() throws TomlParseException {
        StringBuilder builder = new StringBuilder();
        while (!eof()) {
            char c = peek();
            if (c == '"') {
                advance();
                return builder.toString();
            }
            if (c == '\n' || c == '\r') {
                throw error("普通字符串不能换行");
            }
            if (c == '\\') {
                advance();
                appendEscape(builder, false);
            } else {
                builder.append(c);
                advance();
            }
        }
        throw error("字符串没有结束引号");
    }

    private String parseLiteralString() throws TomlParseException {
        StringBuilder builder = new StringBuilder();
        while (!eof()) {
            char c = peek();
            if (c == '\'') {
                advance();
                return builder.toString();
            }
            if (c == '\n' || c == '\r') {
                throw error("普通字符串不能换行");
            }
            builder.append(c);
            advance();
        }
        throw error("字符串没有结束引号");
    }

    private String parseMultilineBasicString() throws TomlParseException {
        StringBuilder builder = new StringBuilder();
        while (!eof()) {
            char c = peek();
            if (c == '"') {
                int quotes = countRun('"');
                if (quotes >= 3) {
                    for (int i = 3; i < quotes; i++) {
                        builder.append('"');
                    }
                    for (int i = 0; i < quotes; i++) {
                        advance();
                    }
                    return builder.toString();
                }
                builder.append(c);
                advance();
            } else if (c == '\\') {
                advance();
                appendEscape(builder, true);
            } else {
                builder.append(c);
                advance();
            }
        }
        throw error("多行字符串没有结束引号");
    }

    private String parseMultilineLiteralString() throws TomlParseException {
        StringBuilder builder = new StringBuilder();
        while (!eof()) {
            char c = peek();
            if (c == '\'') {
                int quotes = countRun('\'');
                if (quotes >= 3) {
                    for (int i = 3; i < quotes; i++) {
                        builder.append('\'');
                    }
                    for (int i = 0; i < quotes; i++) {
                        advance();
                    }
                    return builder.toString();
                }
                builder.append(c);
                advance();
            } else {
                builder.append(c);
                advance();
            }
        }
        throw error("多行字符串没有结束引号");
    }

    private void appendEscape(StringBuilder builder, boolean multiline) throws TomlParseException {
        if (eof()) {
            throw error("转义字符不完整");
        }
        char c = peek();
        switch (c) {
            case 'b':
                builder.append('\b');
                advance();
                return;
            case 't':
                builder.append('\t');
                advance();
                return;
            case 'n':
                builder.append('\n');
                advance();
                return;
            case 'f':
                builder.append('\f');
                advance();
                return;
            case 'r':
                builder.append('\r');
                advance();
                return;
            case '"':
                builder.append('"');
                advance();
                return;
            case '\\':
                builder.append('\\');
                advance();
                return;
            case 'u':
                advance();
                builder.appendCodePoint(readHexCodePoint(4));
                return;
            case 'U':
                advance();
                builder.appendCodePoint(readHexCodePoint(8));
                return;
            case ' ':
            case '\t':
            case '\r':
            case '\n':
                if (!multiline) {
                    throw error("普通字符串中不能使用换行转义");
                }
                skipInlineWhitespace();
                if (peek() == '\r') {
                    advance();
                    if (!eof() && peek() == '\n') {
                        advance();
                    }
                } else if (peek() == '\n') {
                    advance();
                } else {
                    throw error("反斜杠后需要换行");
                }
                while (!eof()) {
                    char next = peek();
                    if (next == ' ' || next == '\t' || next == '\r' || next == '\n') {
                        advance();
                    } else {
                        break;
                    }
                }
                return;
            default:
                throw error("不支持的转义字符 \\" + c);
        }
    }

    private int readHexCodePoint(int digits) throws TomlParseException {
        int value = 0;
        for (int i = 0; i < digits; i++) {
            if (eof()) {
                throw error("Unicode 转义不完整");
            }
            int digit = Character.digit(peek(), 16);
            if (digit < 0) {
                throw error("Unicode 转义包含无效字符");
            }
            value = (value << 4) | digit;
            advance();
        }
        if (!Character.isValidCodePoint(value)) {
            throw error("Unicode 码点无效");
        }
        return value;
    }

    private List<Object> parseArray() throws TomlParseException {
        expect('[');
        List<Object> result = new ArrayList<Object>();
        while (true) {
            skipAllWhitespaceAndComments();
            if (eof()) {
                throw error("数组没有结束括号");
            }
            if (peek() == ']') {
                advance();
                return result;
            }
            result.add(parseValue(false));
            skipAllWhitespaceAndComments();
            if (peek() == ',') {
                advance();
                continue;
            }
            if (peek() == ']') {
                advance();
                return result;
            }
            throw error("数组元素之间缺少逗号");
        }
    }

    private TomlTable parseInlineTable() throws TomlParseException {
        expect('{');
        TomlTable table = new TomlTable();
        while (true) {
            skipAllWhitespaceAndComments();
            if (eof()) {
                throw error("内联表没有结束括号");
            }
            if (peek() == '}') {
                advance();
                return table;
            }
            parseAssignment(table);
            skipAllWhitespaceAndComments();
            if (peek() == ',') {
                advance();
                continue;
            }
            if (peek() == '}') {
                advance();
                return table;
            }
            throw error("内联表字段之间缺少逗号");
        }
    }

    private Object parseBareValue() throws TomlParseException {
        int start = pos;
        while (!eof()) {
            char c = peek();
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n'
                    || c == ',' || c == ']' || c == '}' || c == '#') {
                break;
            }
            advance();
        }
        String raw = text.substring(start, pos);
        if (raw.isEmpty()) {
            throw error("缺少值");
        }
        if ("true".equals(raw)) {
            return Boolean.TRUE;
        }
        if ("false".equals(raw)) {
            return Boolean.FALSE;
        }
        if ("inf".equals(raw) || "+inf".equals(raw)) {
            return Double.valueOf(Double.POSITIVE_INFINITY);
        }
        if ("-inf".equals(raw)) {
            return Double.valueOf(Double.NEGATIVE_INFINITY);
        }
        if ("nan".equals(raw) || "+nan".equals(raw) || "-nan".equals(raw)) {
            return Double.valueOf(Double.NaN);
        }

        String normalized = raw.replace("_", "");
        try {
            return parseInteger(normalized);
        } catch (NumberFormatException ignored) {
            // 继续尝试浮点数
        }
        try {
            if (normalized.indexOf('.') >= 0 || normalized.indexOf('e') >= 0
                    || normalized.indexOf('E') >= 0) {
                return Double.valueOf(normalized);
            }
        } catch (NumberFormatException ignored) {
            // 继续尝试日期时间
        }
        if (isDateTime(raw)) {
            return raw;
        }
        throw error("不支持的值 " + raw);
    }

    private Long parseInteger(String raw) {
        boolean negative = false;
        int index = 0;
        if (raw.startsWith("+")) {
            index = 1;
        } else if (raw.startsWith("-")) {
            negative = true;
            index = 1;
        }
        if (index >= raw.length()) {
            throw new NumberFormatException();
        }
        String number = raw.substring(index);
        int radix = 10;
        if (number.length() > 2 && number.charAt(0) == '0') {
            char prefix = number.charAt(1);
            if (prefix == 'x' || prefix == 'X') {
                radix = 16;
                number = number.substring(2);
            } else if (prefix == 'o' || prefix == 'O') {
                radix = 8;
                number = number.substring(2);
            } else if (prefix == 'b' || prefix == 'B') {
                radix = 2;
                number = number.substring(2);
            }
        }
        if (number.isEmpty()) {
            throw new NumberFormatException();
        }
        long value = Long.parseLong(number, radix);
        return Long.valueOf(negative ? -value : value);
    }

    private boolean isDateTime(String raw) {
        if (raw.length() < 8) {
            return false;
        }
        char c0 = raw.charAt(0);
        char c1 = raw.charAt(1);
        char c2 = raw.charAt(2);
        char c3 = raw.charAt(3);
        return Character.isDigit(c0) && Character.isDigit(c1)
                && Character.isDigit(c2) && Character.isDigit(c3)
                && (raw.indexOf('-') >= 0 || raw.indexOf(':') >= 0);
    }

    private void finishStatement() throws TomlParseException {
        skipInlineWhitespace();
        if (!eof() && peek() == '#') {
            skipComment();
        }
        if (eof()) {
            return;
        }
        if (peek() == '\n') {
            advance();
            return;
        }
        if (peek() == '\r') {
            advance();
            if (!eof() && peek() == '\n') {
                advance();
            }
            return;
        }
        throw error("语句结束后需要换行");
    }

    private void skipAllWhitespaceAndComments() throws TomlParseException {
        while (!eof()) {
            char c = peek();
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                advance();
            } else if (c == '#') {
                skipComment();
            } else {
                break;
            }
        }
    }

    private void skipInlineWhitespace() {
        while (!eof()) {
            char c = peek();
            if (c == ' ' || c == '\t') {
                advance();
            } else {
                break;
            }
        }
    }

    private void skipComment() throws TomlParseException {
        expect('#');
        while (!eof()) {
            char c = peek();
            if (c == '\n') {
                return;
            }
            if (c == '\r') {
                return;
            }
            if (c == '\u0000') {
                throw error("注释中包含 NUL 字符");
            }
            advance();
        }
    }

    private int countRun(char target) {
        int count = 0;
        int index = pos;
        while (index < text.length() && text.charAt(index) == target) {
            count++;
            index++;
        }
        return count;
    }

    private void expect(char expected) throws TomlParseException {
        if (eof() || peek() != expected) {
            throw error("需要 '" + expected + "'");
        }
        advance();
    }

    private boolean eof() {
        return pos >= text.length();
    }

    private char peek() {
        return eof() ? '\0' : text.charAt(pos);
    }

    private char peekNext() {
        return pos + 1 >= text.length() ? '\0' : text.charAt(pos + 1);
    }

    private char peekNextNext() {
        return pos + 2 >= text.length() ? '\0' : text.charAt(pos + 2);
    }

    private void advance() {
        if (eof()) {
            return;
        }
        char c = text.charAt(pos++);
        if (c == '\n') {
            line++;
            column = 1;
        } else if (c != '\r') {
            column++;
        }
    }

    private TomlParseException error(String message) {
        return new TomlParseException(message, line, column);
    }
}
