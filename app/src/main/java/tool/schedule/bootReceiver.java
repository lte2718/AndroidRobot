package tool.schedule;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 开机与应用更新接收器：闹钟在重启后会被系统清空，需要重新注册全部定时任务。
 */
public class bootReceiver extends BroadcastReceiver {
    // 开机或应用更新后重新注册全部定时任务
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            timerScheduler.rescheduleAll(context.getApplicationContext());
        }
    }
}
