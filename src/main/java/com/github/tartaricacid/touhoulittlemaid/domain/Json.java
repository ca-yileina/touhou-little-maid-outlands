package com.github.tartaricacid.touhoulittlemaid.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 极简 JSON 解析 / 序列化（纯 Java，零第三方依赖）。
 *
 * <p><b>为什么自己写而不是 shadow 一个库</b>：这一层只服务「资源转换」——
 * 把 26.1 的模型包 manifest、语言 JSON、配方数值读进来转成 1.12.2 的格式。
 * 数据规模小、结构固定，用 {@code sealed interface + record + 模式匹配 switch}
 * 就能表达清楚，还省掉一条 LGPL/Apache 依赖和它的传递依赖。
 *
 * <p><b>现代 Java 用法</b>：{@code sealed} 让值类型集合封闭；下面的
 * {@code switch (v)} 没有 {@code default}，编译器强制穷尽所有子类 ——
 * 以后加一种 JSON 值类型，忘了改序列化会直接编译报错。
 * 支持标准转义（含反斜杠-u 形式的 Unicode 转义）、负数、小数、指数；
 * 错误输入抛带位置的异常。
 *
 * <p>生产环境若已引入 Gson/Jackson，可直接替换本类，
 * {@link ModelPackMeta#fromJson(Obj)} / {@link MaidConfig#fromJson(Obj)}
 * 的调用方无需改动（把入参换成对应 JsonObject 即可）。
 */
public final class Json {

    public sealed interface Value permits Obj, Arr, Str, Num, Bool, Null {}

    /** JSON 对象；紧凑构造器做防御性拷贝并保留插入顺序（便于稳定输出）。 */
    public record Obj(Map<String, Value> members) implements Value {
        public Obj {
            members = members == null ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(members));
        }
        public Value get(String key) { return members.get(key); }

        public String str(String key, String fallback) {
            return members.get(key) instanceof Str s ? s.value() : fallback;
        }
        public int integer(String key, int fallback) {
            return members.get(key) instanceof Num n ? (int) n.value() : fallback;
        }
        public double number(String key, double fallback) {
            return members.get(key) instanceof Num n ? n.value() : fallback;
        }
        public boolean bool(String key, boolean fallback) {
            return members.get(key) instanceof Bool b ? b.value() : fallback;
        }
        public List<String> strings(String key) {
            return members.get(key) instanceof Arr a
                    ? a.elements().stream().filter(Str.class::isInstance)
                            .map(v -> ((Str) v).value()).toList()
                    : List.of();
        }
    }

    public record Arr(List<Value> elements) implements Value {
        public Arr {
            elements = elements == null ? List.of() : List.copyOf(elements);
        }
    }

    public record Str(String value) implements Value {}
    public record Num(double value) implements Value {}
    public record Bool(boolean value) implements Value {}
    public record Null() implements Value {}

    private Json() {}

    public static Value parse(String text) {
        var parser = new Parser(text);
        Value value = parser.parseValue();
        parser.skipWs();
        if (!parser.atEnd()) throw parser.error("根值之后存在多余内容");
        return value;
    }

    public static Obj parseObject(String text) {
        Value value = parse(text);
        if (value instanceof Obj obj) return obj;
        throw new IllegalArgumentException("期望 JSON 对象，实际为 "
                + value.getClass().getSimpleName());
    }

    public static String stringify(Value value) {
        var sb = new StringBuilder();
        write(value, sb);
        return sb.toString();
    }

    /** 穷尽 switch：sealed 的全部子类都在此列出，无 default。 */
    private static void write(Value value, StringBuilder sb) {
        switch (value) {
            case Null n -> sb.append("null");
            case Bool b -> sb.append(b.value());
            case Num n -> {
                double d = n.value();
                if (d == Math.rint(d) && !Double.isInfinite(d)) sb.append((long) d);
                else sb.append(d);
            }
            case Str s -> writeString(s.value(), sb);
            case Arr a -> {
                sb.append('[');
                for (int i = 0; i < a.elements().size(); i++) {
                    if (i > 0) sb.append(',');
                    write(a.elements().get(i), sb);
                }
                sb.append(']');
            }
            case Obj o -> {
                sb.append('{');
                boolean first = true;
                for (var entry : o.members().entrySet()) {
                    if (!first) sb.append(',');
                    first = false;
                    writeString(entry.getKey(), sb);
                    sb.append(':');
                    write(entry.getValue(), sb);
                }
                sb.append('}');
            }
        }
    }

    private static void writeString(String text, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"'  -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        sb.append('"');
    }

    /** 递归下降解析器；只依赖 JDK，便于在沙箱与 CI 里零依赖验证。 */
    private static final class Parser {
        private final String s;
        private int i;

        Parser(String text) { this.s = text; }

        void skipWs() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }

        boolean atEnd() { return i >= s.length(); }

        IllegalArgumentException error(String message) {
            return new IllegalArgumentException("JSON 解析错误 @ 位置 " + i + ": " + message);
        }

        Value parseValue() {
            skipWs();
            if (atEnd()) throw error("意外结束");
            char c = s.charAt(i);
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> new Str(parseString());
                case 't' -> { expect("true");  yield new Bool(true); }
                case 'f' -> { expect("false"); yield new Bool(false); }
                case 'n' -> { expect("null");  yield new Null(); }
                default -> {
                    if (c == '-' || Character.isDigit(c)) yield parseNumber();
                    throw error("非法字符 '" + c + "'");
                }
            };
        }

        void expect(String literal) {
            if (!s.startsWith(literal, i)) throw error("期望 '" + literal + "'");
            i += literal.length();
        }

        void expectChar(char expected) {
            if (atEnd() || s.charAt(i) != expected) throw error("期望 '" + expected + "'");
            i++;
        }

        Obj parseObject() {
            expectChar('{');
            var map = new LinkedHashMap<String, Value>();
            skipWs();
            if (!atEnd() && s.charAt(i) == '}') { i++; return new Obj(map); }
            while (true) {
                skipWs();
                if (atEnd() || s.charAt(i) != '"') throw error("对象键必须是字符串");
                String key = parseString();
                skipWs();
                expectChar(':');
                map.put(key, parseValue());
                skipWs();
                if (atEnd()) throw error("对象未闭合");
                char c = s.charAt(i++);
                if (c == '}') return new Obj(map);
                if (c != ',') throw error("对象成员之间缺少 ','");
            }
        }

        Arr parseArray() {
            expectChar('[');
            var list = new ArrayList<Value>();
            skipWs();
            if (!atEnd() && s.charAt(i) == ']') { i++; return new Arr(list); }
            while (true) {
                list.add(parseValue());
                skipWs();
                if (atEnd()) throw error("数组未闭合");
                char c = s.charAt(i++);
                if (c == ']') return new Arr(list);
                if (c != ',') throw error("数组元素之间缺少 ','");
            }
        }

        String parseString() {
            expectChar('"');
            var sb = new StringBuilder();
            while (!atEnd()) {
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (atEnd()) throw error("转义序列未完成");
                    char escape = s.charAt(i++);
                    switch (escape) {
                        case '"'  -> sb.append('"');
                        case '\\' -> sb.append('\\');
                        case '/'  -> sb.append('/');
                        case 'b'  -> sb.append('\b');
                        case 'f'  -> sb.append('\f');
                        case 'n'  -> sb.append('\n');
                        case 'r'  -> sb.append('\r');
                        case 't'  -> sb.append('\t');
                        case 'u'  -> {
                            if (i + 4 > s.length()) throw error("\\u 转义不完整");
                            try {
                                sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            } catch (NumberFormatException ex) {
                                throw error("\\u 转义不是合法十六进制");
                            }
                            i += 4;
                        }
                        default -> throw error("非法转义 '\\" + escape + "'");
                    }
                } else {
                    if (c < 0x20) throw error("字符串中出现未转义控制字符");
                    sb.append(c);
                }
            }
            throw error("字符串未闭合");
        }

        Num parseNumber() {
            int start = i;
            if (s.charAt(i) == '-') i++;
            while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            if (i < s.length() && s.charAt(i) == '.') {
                i++;
                while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            }
            if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                i++;
                if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
                while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            }
            try {
                return new Num(Double.parseDouble(s.substring(start, i)));
            } catch (NumberFormatException ex) {
                throw error("非法数字");
            }
        }
    }
}
