package tool.schedule;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import tool.service.timerRunner;

/**
 * 定时闹钟接收器：触发后先续期下一次闹钟，再启动锁屏检测与脚本执行。
 */
public class timerReceiver extends BroadcastReceiver {
    // 闹钟触发：校验动作与任务 id，续期后启动执行
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null
                || !timerScheduler.ACTION_FIRE.equals(intent.getAction())) {
            return;
        }
        int id = intent.getIntExtra(timerScheduler.EXTRA_ID, -1);
        if (id < 0) {
            return;
        }
        Context app = context.getApplicationContext();
        timerScheduler.handleFired(app, id);
        timerRunner.start(app, id);
    }
}
