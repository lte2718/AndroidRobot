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
 * 行为的界面展示：把单个行为转换为一行描述，或把行为列表展开为带缩进的树形行。
 */
public class stepText {
    // 展示的一行：depth 为缩进层级，index 为动作序号，closing 表示逻辑体的结束括号
    public static class row {
        public final int depth;
        public final String text;
        public final boolean closing;
        public final int index;

        row(int depth, String text, boolean closing, int index) {
            this.depth = depth;
            this.text = text;
            this.closing = closing;
            this.index = index;
        }
    }

    // 按执行顺序展开行为列表，循环与条件的逻辑体向内缩进，并追加结束括号行
    public static List<row> flatten(List<commend> steps) {
        List<row> rows = new ArrayList<>();
        append(rows, steps, 0, new int[]{0});
        return rows;
    }

    // 递归展开行为列表：逻辑体向内缩进，并追加结束括号行
    private static void append(List<row> rows, List<commend> steps, int depth, int[] counter) {
        if (steps == null) {
            return;
        }
        for (commend step : steps) {
            if (step == null) {
                continue;
            }
            if (step instanceof loop) {
                loop l = (loop) step;
                rows.add(new row(depth, "for 循环 " + l.getTimes() + " 次 {", false, 0));
                append(rows, l.getSteps(), depth + 1, counter);
                rows.add(new row(depth, "}", true, 0));
            } else if (step instanceof condition) {
                condition c = (condition) step;
                rows.add(new row(depth, describeCondition(c), false, 0));
                append(rows, c.getSteps(), depth + 1, counter);
                rows.add(new row(depth, "}", true, 0));
            } else {
                counter[0]++;
                rows.add(new row(depth, describe(step), false, counter[0]));
            }
        }
    }

    // 单个行为的简短描述
    public static String describe(commend step) {
        if (step instanceof click) {
            click c = (click) step;
            return "点击 (" + fmtValue(c.getX(), c.getXOffset()) + ", "
                    + fmtValue(c.getY(), c.getYOffset()) + ")";
        }
        if (step instanceof slide) {
            slide s = (slide) step;
            return "滑动 (" + fmtValue(s.getStartX(), s.getStartXOffset()) + ", "
                    + fmtValue(s.getStartY(), s.getStartYOffset()) + ") → ("
                    + fmtValue(s.getEndX(), s.getEndXOffset()) + ", "
                    + fmtValue(s.getEndY(), s.getEndYOffset()) + ")";
        }
        if (step instanceof waitTime) {
            waitTime w = (waitTime) step;
            return "等待 " + fmtValue(w.getTime(), w.getTimeOffset()) + " ms";
        }
        if (step instanceof startApp) {
            return "打开应用 " + ((startApp) step).getPackageName();
        }
        if (step instanceof back) {
            return "返回键";
        }
        if (step instanceof home) {
            return "桌面键";
        }
        if (step instanceof recents) {
            return "最近任务键";
        }
        if (step instanceof loop) {
            return "for 循环 " + ((loop) step).getTimes() + " 次 {";
        }
        if (step instanceof condition) {
            return describeCondition((condition) step);
        }
        return step.getClass().getSimpleName();
    }

    // 条件的一行描述：判断方式、读取区域与匹配模式
    private static String describeCondition(condition c) {
        judge j = c.getJudge();
        if (!(j instanceof hasText)) {
            return (c.isNegate() ? "if !" : "if ")
                    + (j == null ? "null" : j.getClass().getSimpleName()) + " {";
        }
        hasText h = (hasText) j;
        getText region = h.getRegion();
        String area = region == null ? String.valueOf(h.getInput())
                : "(" + fmt(region.getStartX()) + ", " + fmt(region.getStartY())
                + ") - (" + fmt(region.getEndX()) + ", " + fmt(region.getEndY()) + ")";
        return (c.isNegate() ? "if !hasText" : "if hasText")
                + "(\"" + h.getKey() + "\", " + area + ", " + matchMode(h.getType()) + ") {";
    }

    // 匹配模式对应的名称
    private static String matchMode(byte type) {
        if (type == hasText.MATCH_EXACT) {
            return "MATCH_EXACT";
        }
        if (type == hasText.MATCH_CONTAINS) {
            return "MATCH_CONTAINS";
        }
        return String.valueOf(type);
    }

    // 带随机范围的参数显示为“底数~上限”，便于看出取值区间
    private static String fmtValue(float base, float offset) {
        if (offset <= 0f) {
            return fmt(base);
        }
        return fmt(base) + "~" + fmt(base + offset);
    }

    // 带随机范围的长整型参数显示为“底数~上限”
    private static String fmtValue(long base, long offset) {
        if (offset <= 0) {
            return String.valueOf(base);
        }
        return base + "~" + (base + offset);
    }

    // 整数坐标去掉小数部分，便于阅读
    private static String fmt(float value) {
        if (value == Math.rint(value)) {
            return String.valueOf((int) value);
        }
        return String.valueOf(value);
    }
}
