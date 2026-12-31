package tool.logic;

import tool.commend.judge;

/**
 * 条件执行：判断成立时执行逻辑体，判断不成立时跳过。
 * 判断方式由 tool.commend 中的判断对象负责（如文字判断 hasText），本类只关心成立与否。
 */
public class condition extends logic {
    private final judge judge;       // 条件判断对象
    private boolean negate = false;  // true 表示条件不成立时才执行

    // 以判断对象构造条件，判断方式由判断对象自己负责
    public condition(judge judge) {
        this.judge = judge;
    }

    // 获取判断对象
    public judge getJudge() {
        return judge;
    }

    // 是否反向判断：true 表示条件不成立时才执行
    public boolean isNegate() {
        return negate;
    }

    // 反向判断：条件不成立时执行
    public condition not() {
        negate = !negate;
        return this;
    }
}
