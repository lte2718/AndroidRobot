package tool.schedule;

import java.util.Locale;

/**
 * 定时任务：到点后先检测设备是否锁屏，锁屏则点亮屏幕并执行解锁脚本，最后执行指定脚本（默认当前脚本）。
 */
public class timerTask {
    // 只执行一次，触发后自动停用
    public static final int REPEAT_ONCE = 0;
    // 每天同一时间执行
    public static final int REPEAT_DAILY = 1;
    // 仅工作日（周一至周五）执行
    public static final int REPEAT_WORKDAY = 2;

    // 任务 id，同时用作闹钟的请求码
    public final int id;
    public int hour;
    public int minute;
    public int repeat;
    public boolean enabled;
    // 要运行的脚本名（不含后缀）；为空字符串表示跟随当前选中的脚本
    public String scriptName = "";

    // 构造一个定时任务
    public timerTask(int id, int hour, int minute, int repeat, boolean enabled) {
        this(id, hour, minute, repeat, enabled, "");
    }

    // 构造一个指定运行脚本的定时任务
    public timerTask(int id, int hour, int minute, int repeat, boolean enabled, String scriptName) {
        this.id = id;
        this.hour = hour;
        this.minute = minute;
        this.repeat = repeat;
        this.enabled = enabled;
        this.scriptName = scriptName == null ? "" : scriptName;
    }

    // 展示用的时间文本，如 07:30
    public String timeLabel() {
        return String.format(Locale.US, "%02d:%02d", hour, minute);
    }
}
