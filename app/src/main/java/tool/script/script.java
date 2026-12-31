package tool.script;

import java.util.ArrayList;
import java.util.List;

import tool.commend.back;
import tool.commend.click;
import tool.commend.commend;
import tool.commend.getText;
import tool.commend.hasText;
import tool.commend.home;
import tool.commend.judge;
import tool.commend.recents;
import tool.commend.slide;
import tool.commend.startApp;
import tool.commend.waitTime;
import tool.logic.condition;
import tool.logic.loop;

/**
 * 行为脚本：把行为列表保存为类似 Java 代码的文本，或从文本还原行为列表。
 * 文本中每个动作直接以 void 方法调用语句的形式出现（如 click(500.0, 800.0);），
 * 循环用 for，条件执行用 if，不声明、也不构造任何具体 class。
 */
public class script {
    private static final String INDENT = "    ";

    // ==================== 行为 -> 文本 ====================

    public static String toText(List<commend> steps) {
        StringBuilder builder = new StringBuilder();
        appendSteps(builder, steps, 0);
        return builder.toString();
    }

    // 依次把行为列表写入文本，depth 为缩进层级
    private static void appendSteps(StringBuilder builder, List<commend> steps, int depth) {
        if (steps == null) {
            return;
        }
        for (commend step : steps) {
            if (step != null) {
                appendStep(builder, step, depth);
            }
        }
    }

    // 把单个行为写成脚本语句，循环与条件递归写入逻辑体
    private static void appendStep(StringBuilder builder, commend step, int depth) {
        indent(builder, depth);
        if (step instanceof click) {
            click c = (click) step;
            builder.append("click(")
                    .append(formatValue(c.getX(), c.getXOffset())).append(", ")
                    .append(formatValue(c.getY(), c.getYOffset())).append(");\n");
        } else if (step instanceof slide) {
            slide s = (slide) step;
            builder.append("slide(")
                    .append(formatValue(s.getStartX(), s.getStartXOffset())).append(", ")
                    .append(formatValue(s.getStartY(), s.getStartYOffset())).append(", ")
                    .append(formatValue(s.getEndX(), s.getEndXOffset())).append(", ")
                    .append(formatValue(s.getEndY(), s.getEndYOffset())).append(");\n");
        } else if (step instanceof waitTime) {
            waitTime w = (waitTime) step;
            builder.append("waitTime(")
                    .append(formatValue(w.getTime(), w.getTimeOffset())).append(");\n");
        } else if (step instanceof startApp) {
            startApp a = (startApp) step;
            builder.append("startApp(\"").append(escape(a.getPackageName())).append("\");\n");
        } else if (step instanceof back) {
            builder.append("back();\n");
        } else if (step instanceof home) {
            builder.append("home();\n");
        } else if (step instanceof recents) {
            builder.append("recents();\n");
        } else if (step instanceof loop) {
            loop l = (loop) step;
            // 嵌套层数越深，循环变量依次用 i、j、k……避免同名遮蔽
            char var = (char) ('i' + depth % 18);
            builder.append("for (int ").append(var).append(" = 0; ")
                    .append(var).append(" < ").append(l.getTimes())
                    .append("; ").append(var).append("++) {\n");
            appendSteps(builder, l.getSteps(), depth + 1);
            indent(builder, depth);
            builder.append("}\n");
        } else if (step instanceof condition) {
            condition c = (condition) step;
            // 条件只持有判断对象，具体怎么判断由判断对象自己负责
            judge j = c.getJudge();
            if (!(j instanceof hasText)) {
                throw new IllegalArgumentException("不支持的判断类型: "
                        + (j == null ? "null" : j.getClass().getName()));
            }
            hasText h = (hasText) j;
            getText region = h.getRegion();
            if (region == null) {
                throw new IllegalArgumentException("文字判断缺少读取区域");
            }
            builder.append("if (");
            if (c.isNegate()) {
                builder.append("!");
            }
            builder.append("hasText(\"")
                    .append(escape(h.getKey()))
                    .append("\", getText(")
                    .append(region.getStartX()).append(", ")
                    .append(region.getStartY()).append(", ")
                    .append(region.getEndX()).append(", ")
                    .append(region.getEndY())
                    .append("), ").append(matchModeName(h.getType()))
                    .append(")) {\n");
            appendSteps(builder, c.getSteps(), depth + 1);
            indent(builder, depth);
            builder.append("}\n");
        } else {
            throw new IllegalArgumentException("不支持的行为类型: " + step.getClass().getName());
        }
    }

    // 按层级补齐缩进
    private static void indent(StringBuilder builder, int depth) {
        for (int i = 0; i < depth; i++) {
            builder.append(INDENT);
        }
    }

    // 转义字符串中的反斜杠、引号与控制字符，保证写回文本后仍能解析
    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    // 带随机范围的参数保持 random(底数, 偏移量) 写法，避免格式化时把范围固化成一个值
    private static String formatValue(float base, float offset) {
        if (offset > 0f) {
            return "random(" + base + ", " + offset + ")";
        }
        return String.valueOf(base);
    }

    // 长整型参数带随机范围时保持 random(底数, 偏移量) 写法
    private static String formatValue(long base, long offset) {
        if (offset > 0) {
            return "random(" + base + ", " + offset + ")";
        }
        return String.valueOf(base);
    }

    // 把匹配模式常量转换为脚本中使用的名称
    private static String matchModeName(byte type) {
        if (type == hasText.MATCH_EXACT) {
            return "MATCH_EXACT";
        }
        if (type == hasText.MATCH_CONTAINS) {
            return "MATCH_CONTAINS";
        }
        return String.valueOf(type);
    }

    // ==================== 文本 -> 行为 ====================

    public static List<commend> toSteps(String text) {
        Parser parser = new Parser(text);
        List<commend> steps = parser.parseSteps();
        parser.skipSpace();
        if (!parser.eof()) {
            throw parser.error("脚本结尾存在多余内容");
        }
        return steps;
    }

    private static class Parser {
        private final String text;
        private int pos;

        // 以脚本文本构造解析器
        Parser(String text) {
            if (text == null) {
                throw new IllegalArgumentException("脚本内容不能为空");
            }
            this.text = text;
        }

        // 解析一段行为列表，直到文本结尾或遇到右花括号
        List<commend> parseSteps() {
            List<commend> steps = new ArrayList<>();
            skipSpace();
            while (!eof() && peek() != '}') {
                steps.add(parseStep());
                skipSpace();
            }
            return steps;
        }

        // 解析一步行为：先读行为名，再按名称解析参数或逻辑体
        private commend parseStep() {
            String name = parseIdentifier();
            expect('(');
            if ("for".equals(name)) {
                return parseFor();
            }
            if ("if".equals(name)) {
                return parseIf();
            }
            List<Object> args = parseArgs();
            expect(')');
            switch (name) {
                case "click": {
                    checkArgs(name, args, 2);
                    click c = new click(floatBase(name, args, 0), floatBase(name, args, 1),
                            floatOffset(args, 0), floatOffset(args, 1));
                    expect(';');
                    return c;
                }
                case "slide": {
                    // 只写起终点，屏幕尺寸在脚本执行时自动获取
                    checkArgs(name, args, 4);
                    slide s = new slide(floatBase(name, args, 0), floatBase(name, args, 1),
                            floatBase(name, args, 2), floatBase(name, args, 3),
                            floatOffset(args, 0), floatOffset(args, 1),
                            floatOffset(args, 2), floatOffset(args, 3));
                    expect(';');
                    return s;
                }
                case "waitTime": {
                    checkArgs(name, args, 1);
                    waitTime w = new waitTime(longBase(name, args, 0), longOffset(args, 0));
                    expect(';');
                    return w;
                }
                case "startApp": {
                    checkArgs(name, args, 1);
                    startApp a = new startApp(stringArg(name, args, 0));
                    expect(';');
                    return a;
                }
                case "back":
                    checkArgs(name, args, 0);
                    expect(';');
                    return new back();
                case "home":
                    checkArgs(name, args, 0);
                    expect(';');
                    return new home();
                case "recents":
                    checkArgs(name, args, 0);
                    expect(';');
                    return new recents();
                default:
                    throw error("未知行为: " + name);
            }
        }

        // 解析 for (int i = 0; i < n; i++) { ... }
        // 与原生 Java 一致：变量类型支持 int、long，起始值任意；
        // 条件支持 <、<=、>、>=；步进支持 ++（配合 <、<=）或 --（配合 >、>=）
        private loop parseFor() {
            // 已消费 '('
            String type = parseIdentifier();
            if (!"int".equals(type) && !"long".equals(type)) {
                throw error("for 语句的循环变量类型应为 int 或 long");
            }
            String counter = parseIdentifier();
            expect('=');
            skipSpace();
            long start = parseNumber().longValue();
            expect(';');
            String condVar = parseIdentifier();
            skipSpace();
            char op = peek();
            if (op != '<' && op != '>') {
                throw error("for 条件需要 <、<=、> 或 >=");
            }
            pos++;
            skipSpace();
            boolean inclusive = false;
            if (peek() == '=') {
                inclusive = true;
                pos++;
            }
            long bound = parseNumber().longValue();
            expect(';');
            String stepVar = parseIdentifier();
            skipSpace();
            boolean increment;
            if (pos + 1 < text.length() && text.charAt(pos) == '+'
                    && text.charAt(pos + 1) == '+') {
                increment = true;
                pos += 2;
            } else if (pos + 1 < text.length() && text.charAt(pos) == '-'
                    && text.charAt(pos + 1) == '-') {
                increment = false;
                pos += 2;
            } else {
                throw error("for 步进需要 ++ 或 --");
            }
            expect(')');
            if (!counter.equals(condVar) || !counter.equals(stepVar)) {
                throw error("for 语句的循环变量不一致");
            }
            // 根据起始值、边界与比较方式换算循环次数
            long times;
            if (op == '<') {
                if (!increment) {
                    throw error("条件为 < 或 <= 时步进应为 ++");
                }
                times = bound - start + (inclusive ? 1 : 0);
            } else {
                if (increment) {
                    throw error("条件为 > 或 >= 时步进应为 --");
                }
                times = start - bound + (inclusive ? 1 : 0);
            }
            // 与原生 for 一致：条件一开始就不成立时循环不执行
            if (times < 0) {
                times = 0;
            }
            if (times > Integer.MAX_VALUE) {
                throw error("循环次数超出范围");
            }
            loop l = new loop((int) times);
            for (commend step : parseBlock()) {
                l.add(step);
            }
            return l;
        }

        // 解析 if (hasText("key", getText(x1, y1, x2, y2), MATCH_EXACT)) { ... }
        // 反向条件写作 if (!hasText(...)) { ... }
        private condition parseIf() {
            // 已消费 '('
            boolean negate = false;
            skipSpace();
            if (peek() == '!') {
                negate = true;
                pos++;
            }
            if (!"hasText".equals(parseIdentifier())) {
                throw error("if 条件需要 hasText(...)");
            }
            expect('(');
            String key = parseString();
            expect(',');
            if (!"getText".equals(parseIdentifier())) {
                throw error("hasText 的第二个参数需要 getText(...)");
            }
            expect('(');
            List<Object> region = parseArgs();
            expect(')');
            expect(',');
            Object mode = parseValue();
            expect(')');
            expect(')');
            checkArgs("if", region, 4);
            // 条件只持有判断对象，文字判断的细节都在 hasText 里
            getText area = new getText(
                    floatArg("if", region, 0),
                    floatArg("if", region, 1),
                    floatArg("if", region, 2),
                    floatArg("if", region, 3));
            condition c = new condition(new hasText(area, key, matchModeValue("if", mode)));
            if (negate) {
                c.not();
            }
            for (commend step : parseBlock()) {
                c.add(step);
            }
            return c;
        }

        // 解析花括号包裹的逻辑体
        private List<commend> parseBlock() {
            expect('{');
            List<commend> body = parseSteps();
            skipSpace();
            expect('}');
            return body;
        }

        // 解析括号内的参数列表
        private List<Object> parseArgs() {
            List<Object> args = new ArrayList<>();
            skipSpace();
            if (peek() == ')') {
                return args;
            }
            while (true) {
                args.add(parseValue());
                skipSpace();
                if (peek() == ')') {
                    return args;
                }
                expect(',');
            }
        }

        // 解析一个参数值：字符串、数字、布尔值或 random(底数, 偏移量)
        private Object parseValue() {
            skipSpace();
            char c = peek();
            if (c == '"') {
                return parseString();
            }
            if (c == '-' || Character.isDigit(c)) {
                return parseNumber();
            }
            String ident = parseIdentifier();
            if ("true".equals(ident)) {
                return Boolean.TRUE;
            }
            if ("false".equals(ident)) {
                return Boolean.FALSE;
            }
            // random(底数, 偏移量)：保留范围，执行到该步骤时才取值
            if ("random".equals(ident)) {
                skipSpace();
                if (peek() == '(') {
                    pos++;
                    List<Object> args = parseArgs();
                    expect(')');
                    checkArgs("random", args, 2);
                    return new randomArg(numberArg("random", args, 0), numberArg("random", args, 1));
                }
            }
            return ident;
        }

        // 读取一个标识符（行为名或关键字）
        private String parseIdentifier() {
            skipSpace();
            if (eof() || !Character.isJavaIdentifierStart(peek())) {
                throw error("需要行为名称");
            }
            int start = pos;
            while (!eof() && Character.isJavaIdentifierPart(peek())) {
                pos++;
            }
            return text.substring(start, pos);
        }

        // 读取一个数字，支持负号与小数
        private Double parseNumber() {
            int start = pos;
            if (peek() == '-') {
                pos++;
            }
            boolean hasDigit = false;
            while (!eof() && Character.isDigit(peek())) {
                pos++;
                hasDigit = true;
            }
            if (!eof() && peek() == '.') {
                pos++;
                while (!eof() && Character.isDigit(peek())) {
                    pos++;
                    hasDigit = true;
                }
            }
            if (!hasDigit) {
                throw error("数字格式错误");
            }
            return Double.valueOf(text.substring(start, pos));
        }

        // 读取双引号字符串并处理转义
        private String parseString() {
            expect('"');
            StringBuilder builder = new StringBuilder();
            while (!eof()) {
                char c = text.charAt(pos++);
                if (c == '"') {
                    return builder.toString();
                }
                if (c == '\\') {
                    if (eof()) {
                        break;
                    }
                    char escaped = text.charAt(pos++);
                    switch (escaped) {
                        case 'n':
                            builder.append('\n');
                            break;
                        case 'r':
                            builder.append('\r');
                            break;
                        case 't':
                            builder.append('\t');
                            break;
                        case '"':
                            builder.append('"');
                            break;
                        case '\\':
                            builder.append('\\');
                            break;
                        default:
                            builder.append(escaped);
                            break;
                    }
                } else {
                    builder.append(c);
                }
            }
            throw error("字符串未闭合");
        }

        // 跳过空白后要求下一个字符为指定字符，否则抛出解析错误
        private void expect(char expected) {
            skipSpace();
            if (eof() || text.charAt(pos) != expected) {
                throw error("需要 '" + expected + "'");
            }
            pos++;
        }

        // 跳过空白、// 行注释和 /* */ 块注释
        void skipSpace() {
            while (!eof()) {
                char c = text.charAt(pos);
                if (Character.isWhitespace(c)) {
                    pos++;
                } else if (c == '/' && pos + 1 < text.length() && text.charAt(pos + 1) == '/') {
                    pos += 2;
                    while (!eof() && text.charAt(pos) != '\n') {
                        pos++;
                    }
                } else if (c == '/' && pos + 1 < text.length() && text.charAt(pos + 1) == '*') {
                    pos += 2;
                    while (pos + 1 < text.length() && !(text.charAt(pos) == '*' && text.charAt(pos + 1) == '/')) {
                        pos++;
                    }
                    if (pos + 1 >= text.length()) {
                        throw error("注释未闭合");
                    }
                    pos += 2;
                } else {
                    return;
                }
            }
        }

        // 是否已读到文本结尾
        boolean eof() {
            return pos >= text.length();
        }

        // 查看当前字符，已到结尾时返回空字符
        private char peek() {
            return eof() ? '\0' : text.charAt(pos);
        }

        // 生成带位置信息的解析错误
        IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + "（位置 " + pos + "）");
        }

        // 校验参数个数，不符时抛出错误
        private static void checkArgs(String name, List<Object> args, int count) {
            if (args.size() != count) {
                throw new IllegalArgumentException(name + " 参数个数应为 " + count + "，实际为 " + args.size());
            }
        }

        // 随机范围的参数：底数用于构造行为，偏移量保留到执行时求值
        private static class randomArg {
            final double base;
            final double offset;

            // 记录随机参数的底数与偏移量，执行到该步骤时才取值
            randomArg(double base, double offset) {
                this.base = base;
                this.offset = offset;
            }
        }

        // 取第 index 个参数并要求它是数字
        private static double numberArg(String name, List<Object> args, int index) {
            Object value = args.get(index);
            if (!(value instanceof Number)) {
                throw new IllegalArgumentException(name + " 第 " + (index + 1) + " 个参数应为数字");
            }
            return ((Number) value).doubleValue();
        }

        // 取第 index 个参数的浮点底数：random(底数, 偏移量) 取底数，普通数字取本身
        private static float floatBase(String name, List<Object> args, int index) {
            Object value = args.get(index);
            if (value instanceof randomArg) {
                return (float) ((randomArg) value).base;
            }
            return (float) numberArg(name, args, index);
        }

        // 取第 index 个参数的浮点随机偏移量，普通数字为 0
        private static float floatOffset(List<Object> args, int index) {
            Object value = args.get(index);
            return value instanceof randomArg ? (float) ((randomArg) value).offset : 0f;
        }

        // 取第 index 个参数的长整型底数
        private static long longBase(String name, List<Object> args, int index) {
            Object value = args.get(index);
            if (value instanceof randomArg) {
                return (long) ((randomArg) value).base;
            }
            return longArg(name, args, index);
        }

        // 取第 index 个参数的长整型随机偏移量，普通数字为 0
        private static long longOffset(List<Object> args, int index) {
            Object value = args.get(index);
            return value instanceof randomArg ? (long) ((randomArg) value).offset : 0L;
        }

        // 取第 index 个参数并要求它是数字，返回浮点数（区域坐标用）
        private static float floatArg(String name, List<Object> args, int index) {
            Object value = args.get(index);
            if (!(value instanceof Number)) {
                throw new IllegalArgumentException(name + " 第 " + (index + 1) + " 个参数应为数字");
            }
            return ((Number) value).floatValue();
        }

        // 取第 index 个参数并要求它是整数
        private static long longArg(String name, List<Object> args, int index) {
            Object value = args.get(index);
            if (!(value instanceof Number)) {
                throw new IllegalArgumentException(name + " 第 " + (index + 1) + " 个参数应为整数");
            }
            return ((Number) value).longValue();
        }

        // 取第 index 个参数并要求它是字符串
        private static String stringArg(String name, List<Object> args, int index) {
            Object value = args.get(index);
            if (!(value instanceof String)) {
                throw new IllegalArgumentException(name + " 第 " + (index + 1) + " 个参数应为字符串");
            }
            return (String) value;
        }

        // 把脚本里的匹配模式名称或数字转换为匹配模式常量
        private static byte matchModeValue(String name, Object value) {
            if (value instanceof Number) {
                return ((Number) value).byteValue();
            }
            String mode = String.valueOf(value);
            if ("MATCH_EXACT".equals(mode)) {
                return hasText.MATCH_EXACT;
            }
            if ("MATCH_CONTAINS".equals(mode)) {
                return hasText.MATCH_CONTAINS;
            }
            throw new IllegalArgumentException(name + " 的匹配模式应为 MATCH_EXACT 或 MATCH_CONTAINS");
        }
    }
}
