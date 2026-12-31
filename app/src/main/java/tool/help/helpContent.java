package tool.help;

import java.util.ArrayList;
import java.util.List;

/**
 * 脚本说明页的内容：中文操作名、代码写法、参数说明与示例。
 * 代码说明页与中文操作名页共用这份数据，页面见 com.lte.androidrobot.helpActivity。
 */
public class helpContent {
    // 一条行为的说明
    public static class item {
        public final String chinese;  // 中文操作名
        public final String code;     // 代码写法（函数签名或语句格式）
        public final String summary;  // 一句话作用
        public final String detail;   // 参数与作用的详细说明，多行
        public final String example;  // 示例，可为空

        // 构造一条说明，example 可为空
        item(String chinese, String code, String summary, String detail, String example) {
            this.chinese = chinese;
            this.code = code;
            this.summary = summary;
            this.detail = detail;
            this.example = example;
        }
    }

    // 返回全部行为的说明列表，供说明页展示
    public static List<item> items() {
        List<item> items = new ArrayList<>();
        items.add(new item("点击", "click(x, y)",
                "在指定坐标点按一次",
                "x, y：目标坐标（屏幕像素，以屏幕左上角为原点），可写成 random(底数, 偏移量) 在范围内随机取值；坐标会自动限制在屏幕内\n"
                        + "作用：注入一次点击手势，相当于手指按下再抬起；"
                        + "手势的起手时间与按压时长也会随机偏移（按压约 100 毫秒起），避免每次完全一致",
                "click(random(200, 3), 800.0);"));
        items.add(new item("滑动", "slide(startX, startY, endX, endY)",
                "从起点滑到终点",
                "startX, startY：滑动起点坐标，可写成 random(底数, 偏移量)\n"
                        + "endX, endY：滑动终点坐标，可写成 random(底数, 偏移量)\n"
                        + "作用：沿一条带轻微弧度与抖动的随机路径注入滑动，可用于翻页、下拉刷新；手势时间会自动随机偏移\n"
                        + "屏幕尺寸在脚本执行时自动获取，无需写入参数，超出屏幕的起终点会自动收拢到屏幕内",
                "slide(540.0, 1600.0, 540.0, 700.0);"));
        items.add(new item("等待", "waitTime(time)",
                "暂停一段时间再执行下一步",
                "time：等待时间（毫秒），可写成 random(底数, 偏移量) 在范围内随机\n"
                        + "作用：给页面加载或动画留出时间；实际等待会在此基础上随机增加几十毫秒，避免节奏过于机械；"
                        + "time 小于等于 0 时立即继续",
                "waitTime(1000);"));
        items.add(new item("打开应用", "startApp(\"包名\")",
                "启动指定包名的应用",
                "packageName：应用包名，例如微信是 com.tencent.mm\n"
                        + "作用：相当于点击桌面图标启动该应用；应用未安装时会提示“应用不存在”",
                "startApp(\"com.tencent.mm\");"));
        items.add(new item("返回键", "back()",
                "触发系统返回",
                "无参数\n作用：执行系统返回动作，多用于关闭当前页面或收起键盘",
                "back();"));
        items.add(new item("桌面键", "home()",
                "回到桌面",
                "无参数\n作用：回到桌面，不改变应用当前状态",
                "home();"));
        items.add(new item("最近任务键", "recents()",
                "打开最近任务列表",
                "无参数\n作用：调出系统最近任务界面",
                "recents();"));
        items.add(new item("读取区域文字", "getText(x1, y1, x2, y2)",
                "取出屏幕矩形区域内的文字",
                "x1, y1：区域左上角坐标；x2, y2：区域右下角坐标（起止颠倒会自动纠正）\n"
                        + "作用：读取该区域内所有无障碍节点的文字与描述，按行拼接成字符串返回；没有文字时返回空字符串\n"
                        + "注意：getText 不能单独作为一句，通常作为 hasText 的第一个参数使用",
                "getText(0.0, 0.0, 1080.0, 400.0)"));
        items.add(new item("文字判断", "hasText(key, input, 匹配模式)",
                "判断文字中是否存在关键字",
                "key：要查找的关键字\n"
                        + "input：待匹配的文字，一般直接写 getText(...)\n"
                        + "匹配模式：MATCH_EXACT 要求整段文字或任意一行与关键字完全相等；"
                        + "MATCH_CONTAINS 只要任意位置包含关键字即可\n"
                        + "作用：返回真或假，只用于 if 条件",
                "hasText(\"登录\", getText(0.0, 0.0, 1080.0, 400.0), MATCH_CONTAINS)"));
        items.add(new item("循环", "for (int i = 0; i < 次数; i++) { ... }",
                "重复执行逻辑体指定次数",
                "写法与原生 Java 一致：变量类型可为 int 或 long，起始值任意；条件支持 <、<=、>、>=，步进支持 ++ 或 --（递增配 <、<=，递减配 >、>=）\n"
                        + "作用：大括号内的步骤会被完整重复执行；循环可以嵌套，内层变量依次用 j、k\n"
                        + "注意：循环变量名在声明、条件、步进三处保持一致；条件一开始就不成立时循环不执行",
                "for (int i = 0; i < 3; i++) {\n    back();\n    waitTime(500);\n}"));
        items.add(new item("条件执行", "if (hasText(...)) { ... }",
                "条件成立时执行逻辑体",
                "条件：目前只支持 hasText(...)，写成 if (!hasText(...)) 表示条件不成立时执行\n"
                        + "作用：条件满足才执行大括号内的步骤",
                "if (hasText(\"成功\", getText(0.0, 0.0, 1080.0, 400.0), MATCH_CONTAINS)) {\n"
                        + "    click(540.0, 1200.0);\n}"));
        items.add(new item("随机参数", "random(底数, 偏移量)",
                "生成一个范围内的随机数",
                "底数：随机范围的起点；偏移量：范围宽度，结果大于等于底数、小于底数加偏移量\n"
                        + "作用：写在 click、slide、waitTime 的数字参数位置上，每次执行到该步骤时重新取值，"
                        + "循环中每一圈的落点或等待时长都不同；偏移量为 0 或负数时固定取底数",
                "click(random(200, 3), 800.0);"));
        items.add(new item("注释", "// 单行注释   /* 块注释 */",
                "给脚本加说明，不参与执行",
                "// 后面到行尾的内容、/* 与 */ 之间的内容都会被忽略\n"
                        + "作用：标注脚本用途与各步骤含义，方便日后修改",
                "// 打开微信并点击搜索框\nclick(540.0, 300.0);"));
        return items;
    }
}
