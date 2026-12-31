package tool.schedule;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import java.util.Calendar;
import java.util.List;

/**
 * 定时任务调度：用 AlarmManager 为每个任务注册下一次触发，触发后由 timerReceiver 续期。
 * Android 12 起精确闹钟需要用户授权，未授权时退化为非精确闹钟（可能有几分钟误差）。
 */
public class timerScheduler {
    // 闹钟触发动作与任务 id 字段
    public static final String ACTION_FIRE = "com.lte.androidrobot.action.TIMER_FIRE";
    public static final String EXTRA_ID = "task_id";

    // 是否可以注册精确闹钟
    public static boolean canScheduleExact(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true;
        }
        AlarmManager manager = alarmManager(context);
        return manager != null && manager.canScheduleExactAlarms();
    }

    // 跳转系统的精确闹钟授权页
    public static Intent requestExactPermissionIntent(Context context) {
        return new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:" + context.getPackageName()));
    }

    // 为任务注册下一次触发
    public static void schedule(Context context, timerTask task) {
        if (task == null || !task.enabled) {
            return;
        }
        AlarmManager manager = alarmManager(context);
        if (manager == null) {
            return;
        }
        long triggerAt = nextTrigger(task);
        try {
            if (canScheduleExact(context)) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt,
                        pendingIntent(context, task.id));
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt,
                        pendingIntent(context, task.id));
            }
            Log.d("AE", "已注册定时任务 " + task.id + "，触发时间 " + triggerAt);
        } catch (Exception e) {
            Log.d("AE", "定时任务注册失败: " + e);
        }
    }

    // 取消任务已注册的闹钟
    public static void cancel(Context context, timerTask task) {
        if (task != null) {
            cancel(context, task.id);
        }
    }

    // 按任务 id 取消闹钟
    public static void cancel(Context context, int id) {
        AlarmManager manager = alarmManager(context);
        if (manager != null) {
            manager.cancel(pendingIntent(context, id));
        }
    }

    // 重新注册全部任务，用于开机恢复与应用启动时补注册
    public static void rescheduleAll(Context context) {
        for (timerTask task : timerStore.load(context)) {
            if (task.enabled) {
                schedule(context, task);
            } else {
                cancel(context, task.id);
            }
        }
    }

    // 触发后的续期：重复任务注册下一次，仅执行一次的任务自动停用
    public static void handleFired(Context context, int id) {
        List<timerTask> tasks = timerStore.load(context);
        for (timerTask task : tasks) {
            if (task.id != id) {
                continue;
            }
            if (task.repeat == timerTask.REPEAT_ONCE) {
                task.enabled = false;
                timerStore.save(context, tasks);
            } else {
                schedule(context, task);
            }
            return;
        }
    }

    // 任务下一次触发的时间戳：今天该时刻已过则顺延到明天，工作日任务跳过周末
    public static long nextTrigger(timerTask task) {
        Calendar now = Calendar.getInstance();
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, task.hour);
        next.set(Calendar.MINUTE, task.minute);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        if (!next.after(now)) {
            next.add(Calendar.DAY_OF_YEAR, 1);
        }
        if (task.repeat == timerTask.REPEAT_WORKDAY) {
            while (isWeekend(next)) {
                next.add(Calendar.DAY_OF_YEAR, 1);
            }
        }
        return next.getTimeInMillis();
    }

    // 是否为周末
    private static boolean isWeekend(Calendar calendar) {
        int day = calendar.get(Calendar.DAY_OF_WEEK);
        return day == Calendar.SATURDAY || day == Calendar.SUNDAY;
    }

    // 取闹钟管理器
    private static AlarmManager alarmManager(Context context) {
        return (AlarmManager) context.getApplicationContext()
                .getSystemService(Context.ALARM_SERVICE);
    }

    // 构造指向 timerReceiver 的待发意图，请求码为任务 id
    private static PendingIntent pendingIntent(Context context, int id) {
        Intent intent = new Intent(context.getApplicationContext(), timerReceiver.class)
                .setAction(ACTION_FIRE)
                .putExtra(EXTRA_ID, id);
        return PendingIntent.getBroadcast(context.getApplicationContext(), id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
