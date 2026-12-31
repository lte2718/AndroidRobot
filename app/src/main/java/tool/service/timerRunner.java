package tool.service;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.widget.Toast;

import com.lte.androidrobot.R;

import java.util.List;

import tool.commend.commend;
import tool.overlay.overlayRecorder;
import tool.permission.accessibilityPermission;
import tool.script.script;
import tool.script.scriptStore;

/**
 * 定时任务的执行流程：检测锁屏 → 锁屏时点亮屏幕并执行解锁脚本 → 执行主脚本。
 * 流程在主线程编排，实际的脚本执行由 executor 在工作线程中完成。
 */
public class timerRunner {
    // 点亮屏幕后等待锁屏界面就绪的时间
    private static final long WAKE_DELAY_MS = 1500;
    // 唤醒锁的最长持有时间，脚本执行结束后立即释放
    private static final long WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L;
    // 闹钟拉起进程后，无障碍服务可能还没连上，最多等这么多轮
    private static final int SERVICE_WAIT_TRIES = 8;
    private static final long SERVICE_WAIT_INTERVAL_MS = 500;

    private static final Handler main = new Handler(Looper.getMainLooper());

    private final Context context;
    private PowerManager.WakeLock wakeLock;
    // 触发本次运行的定时任务 id
    private final int taskId;

    // 记录应用上下文与任务 id，唤醒锁在点亮屏幕时创建
    private timerRunner(Context context, int taskId) {
        this.context = context.getApplicationContext();
        this.taskId = taskId;
    }

    // 定时任务到点入口，由 tool.schedule.timerReceiver 调用
    public static void start(Context context, int taskId) {
        Log.d("AE", "定时任务触发: " + taskId);
        new timerRunner(context, taskId).waitForService(SERVICE_WAIT_TRIES);
    }

    // 无障碍服务未连接时稍等重试，避免闹钟刚拉起进程就放弃本次任务
    private void waitForService(int triesLeft) {
        if (accessibilityPermission.canUse()) {
            begin();
            return;
        }
        if (triesLeft <= 0) {
            toast(R.string.tip_need_service);
            return;
        }
        main.postDelayed(() -> waitForService(triesLeft - 1), SERVICE_WAIT_INTERVAL_MS);
    }

    // 检测锁屏状态：未锁屏且屏幕亮着直接执行主脚本，否则先点亮屏幕再按需解锁
    private void begin() {
        if (executor.getInstance().isRunning() || recorder.getInstance().isRecording()) {
            toast(R.string.timer_skip_busy);
            return;
        }
        KeyguardManager keyguard =
                (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        boolean locked = keyguard != null && keyguard.isKeyguardLocked();
        boolean interactive = power != null && power.isInteractive();
        if (!locked && interactive) {
            // 屏幕亮着且没有锁屏，直接执行主脚本
            runMain();
            return;
        }
        // 锁屏或屏幕已熄灭：先点亮屏幕，锁屏时再执行解锁脚本
        if (!wakeScreen(power)) {
            toast(R.string.timer_wake_failed);
        }
        main.postDelayed(() -> {
            if (locked) {
                runUnlock();
            } else {
                runMain();
            }
        }, WAKE_DELAY_MS);
    }

    // 解锁脚本执行完成后继续执行主脚本，出错也继续，避免卡在锁屏界面
    private void runUnlock() {
        List<commend> steps;
        try {
            steps = script.toSteps(scriptStore.loadUnlock(context));
        } catch (IllegalArgumentException e) {
            toast(context.getString(R.string.tip_script_error, e.getMessage()));
            runMain();
            return;
        }
        if (steps.isEmpty()) {
            toast(R.string.timer_unlock_empty);
            runMain();
            return;
        }
        toast(R.string.timer_unlock_started);
        executor.getInstance().start(steps, new executor.listener() {
            // 解锁脚本开始执行，无需额外处理
            @Override
            public void onStart() {
            }

            // 解锁脚本执行到某一步，悬浮窗同步显示
            @Override
            public void onStep(String description) {
                overlayRecorder.notifyRunStep(description);
            }

            // 解锁脚本执行结束，继续执行主脚本
            @Override
            public void onFinished(boolean cancelled) {
                overlayRecorder.notifyRunFinished();
                runMain();
            }

            // 解锁脚本出错，记录后仍继续执行主脚本
            @Override
            public void onError(Exception error) {
                Log.d("AE", "解锁脚本执行出错: " + error);
                overlayRecorder.notifyRunFinished();
                runMain();
            }
        });
    }

    // 执行定时任务绑定的脚本（未指定时执行当前脚本），结束或出错后释放唤醒锁
    private void runMain() {
        List<commend> steps;
        String boundScript = findTaskScriptName();
        String text;
        if (!boundScript.isEmpty() && scriptStore.existsScriptName(context, boundScript)) {
            text = scriptStore.loadScript(context, boundScript);
        } else {
            if (!boundScript.isEmpty()) {
                // 任务指定的脚本已被删除时回退到当前脚本并提示
                toast(context.getString(R.string.timer_script_missing, boundScript));
            }
            text = scriptStore.load(context);
        }
        try {
            steps = script.toSteps(text);
        } catch (IllegalArgumentException e) {
            toast(context.getString(R.string.tip_script_error, e.getMessage()));
            releaseWakeLock();
            return;
        }
        if (steps.isEmpty()) {
            toast(R.string.tip_script_empty);
            releaseWakeLock();
            return;
        }
        toast(R.string.timer_started);
        executor.getInstance().start(steps, new executor.listener() {
            // 主脚本开始执行，无需额外处理
            @Override
            public void onStart() {
            }

            // 主脚本执行到某一步，悬浮窗同步显示
            @Override
            public void onStep(String description) {
                overlayRecorder.notifyRunStep(description);
            }

            // 主脚本执行结束，释放唤醒锁
            @Override
            public void onFinished(boolean cancelled) {
                overlayRecorder.notifyRunFinished();
                releaseWakeLock();
            }

            // 主脚本出错，提示后释放唤醒锁
            @Override
            public void onError(Exception error) {
                Log.d("AE", "定时任务执行出错: " + error);
                toast(context.getString(R.string.state_error, String.valueOf(error.getMessage())));
                overlayRecorder.notifyRunFinished();
                releaseWakeLock();
            }
        });
    }

    // 查找本任务指定的脚本名，未指定或任务不存在时返回空字符串
    private String findTaskScriptName() {
        for (tool.schedule.timerTask task : tool.schedule.timerStore.load(context)) {
            if (task.id == taskId) {
                return task.scriptName == null ? "" : task.scriptName.trim();
            }
        }
        return "";
    }

    // 点亮屏幕：唤醒锁带“唤醒屏幕”标志，熄屏状态下也能把锁屏界面点亮
    @SuppressWarnings("deprecation")
    private boolean wakeScreen(PowerManager power) {
        if (power == null) {
            return false;
        }
        try {
            wakeLock = power.newWakeLock(
                    PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.SCREEN_BRIGHT_WAKE_LOCK,
                    "AndroidRobot:timer");
            wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS);
            return true;
        } catch (Exception e) {
            Log.d("AE", "点亮屏幕失败: " + e);
            wakeLock = null;
            return false;
        }
    }

    // 释放唤醒锁，脚本执行结束时调用
    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (Exception e) {
                Log.d("AE", "唤醒锁释放失败: " + e);
            }
        }
        wakeLock = null;
    }

    // 按资源 id 弹出提示
    private void toast(int resId) {
        Toast.makeText(context, resId, Toast.LENGTH_SHORT).show();
    }

    // 弹出文本提示
    private void toast(String text) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
    }
}
