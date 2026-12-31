package tool.service;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import tool.commend.*;
import tool.logic.condition;
import tool.logic.loop;
import tool.script.stepText;

/**
 * 脚本执行器：在工作线程中按顺序执行行为列表，手势与文字读取切换到主线程完成。
 * 循环、条件按逻辑体递归执行，stop() 可在任意时刻打断剩余步骤。
 */
public class executor {
    // 全局共享的执行器，主界面与悬浮窗共用，避免同时运行两份脚本
    private static final executor instance = new executor();

    // 单次手势的最长等待时间
    private static final long GESTURE_TIMEOUT_MS = 5000;
    // 主线程单次调用的最长等待时间
    private static final long MAIN_CALL_TIMEOUT_MS = 3000;

    public static executor getInstance() {
        return instance;
    }

    public interface listener {
        // 脚本开始执行
        void onStart();

        // 执行到某一步时回调，description 为该步的中文描述
        void onStep(String description);

        // 脚本执行结束，cancelled 为 true 表示被 stop() 打断
        void onFinished(boolean cancelled);

        // 执行出错时回调
        void onError(Exception error);
    }

    // 在主线程派发一次手势，结束后回调 onEnd
    private interface gestureLauncher {
        void launch(Runnable onEnd);
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean stopped;
    private volatile boolean running;
    private volatile waitTime waiting;

    // 是否正在执行脚本
    public boolean isRunning() {
        return running;
    }

    // 开始执行；执行期间通过 listener 回调进度，回调都发生在主线程
    public void start(final List<commend> steps, final listener listener) {
        if (running || steps == null) {
            return;
        }
        stopped = false;
        running = true;
        Thread worker = new Thread(() -> {
            boolean success = false;
            try {
                final myAccessibilityService service = myAccessibilityService.getInstance();
                if (service == null) {
                    throw new IllegalStateException("无障碍服务未连接");
                }
                if (listener != null) {
                    mainHandler.post(listener::onStart);
                }
                // 执行前获取一次屏幕尺寸，本次执行的点击、滑动都使用它限制在屏幕内
                final int[] screen = mainCall(service::getScreen);
                runSteps(steps, listener, screen);
                success = true;
            } catch (final Exception e) {
                Log.d("AE", "executor:执行出错 " + e);
                if (listener != null) {
                    mainHandler.post(() -> listener.onError(e));
                }
            } finally {
                running = false;
                if (success && listener != null) {
                    final boolean cancelled = stopped;
                    mainHandler.post(() -> listener.onFinished(cancelled));
                }
            }
        }, "robot-executor");
        worker.start();
    }

    // 停止执行：打断正在等待的步骤，剩余步骤不再执行
    public void stop() {
        stopped = true;
        waitTime current = waiting;
        if (current != null) {
            current.breakWait();
        }
    }

    // 按顺序执行行为列表，已停止时提前返回
    private void runSteps(List<commend> steps, listener listener, int[] screen) throws Exception {
        for (commend step : steps) {
            if (stopped) {
                return;
            }
            execute(step, listener, screen);
        }
    }

    // 执行单个行为：循环与条件递归执行，手势与文字读取切到主线程
    private void execute(commend step, listener listener, int[] screen) throws Exception {
        if (step == null || stopped) {
            return;
        }
        final myAccessibilityService service = myAccessibilityService.getInstance();
        if (service == null) {
            throw new IllegalStateException("无障碍服务已断开");
        }
        if (step instanceof loop) {
            loop l = (loop) step;
            for (int i = 0; i < l.getTimes() && !stopped; i++) {
                runSteps(l.getSteps(), listener, screen);
            }
        } else if (step instanceof condition) {
            condition c = (condition) step;
            // 条件只关心判断结果，怎么判断由判断对象负责；读取屏幕内容需在主线程
            final judge j = c.getJudge();
            if (j == null) {
                throw new IllegalStateException("条件缺少判断对象");
            }
            boolean match = mainCall(() -> j.evaluate(service));
            if (c.isNegate()) {
                match = !match;
            }
            if (match) {
                runSteps(c.getSteps(), listener, screen);
            }
        } else if (step instanceof waitTime) {
            // 每圈执行时重新取随机时长
            waitTime w = ((waitTime) step).resolve();
            notifyStep(listener, w);
            waiting = w;
            w.toWait();
            waiting = null;
        } else if (step instanceof click) {
            // 每圈执行时重新取随机坐标，并按屏幕尺寸收拢到屏幕内
            final click c = ((click) step).resolve(screen[0], screen[1]);
            notifyStep(listener, c);
            runGesture(done -> service.Click(c, done));
        } else if (step instanceof slide) {
            // 每圈执行时重新取随机起终点，并按屏幕尺寸生成路径
            final slide s = ((slide) step).resolve(screen[0], screen[1]);
            notifyStep(listener, s);
            runGesture(done -> service.Slide(s, done));
        } else if (step instanceof startApp) {
            notifyStep(listener, step);
            final startApp a = (startApp) step;
            mainCall(() -> {
                service.startApp(a);
                return null;
            });
        } else if (step instanceof back) {
            notifyStep(listener, step);
            mainCall(() -> {
                service.Back();
                return null;
            });
        } else if (step instanceof home) {
            notifyStep(listener, step);
            mainCall(() -> {
                service.Home();
                return null;
            });
        } else if (step instanceof recents) {
            notifyStep(listener, step);
            mainCall(() -> {
                service.Recents();
                return null;
            });
        } else {
            throw new IllegalArgumentException("不支持的行为类型: " + step.getClass().getName());
        }
    }

    // 把当前步骤的中文描述回调给监听方，回调发生在主线程
    private void notifyStep(final listener listener, final commend step) {
        if (listener == null) {
            return;
        }
        final String description = stepText.describe(step);
        mainHandler.post(() -> listener.onStep(description));
    }

    // 派发手势并等待回调：手势结束马上返回，停止时不再空等，回调丢失才等到超时
    private void runGesture(gestureLauncher launcher) throws Exception {
        final FutureTask<Void> task = new FutureTask<>(() -> null);
        final Runnable done = task::run;
        mainHandler.post(() -> launcher.launch(done));
        final long deadline = SystemClock.uptimeMillis() + GESTURE_TIMEOUT_MS;
        try {
            // 分段等待，保证 stop() 能立即打断
            while (!task.isDone() && !stopped) {
                long left = deadline - SystemClock.uptimeMillis();
                if (left <= 0) {
                    throw new TimeoutException("等待手势结束超时");
                }
                try {
                    task.get(Math.min(left, 100), TimeUnit.MILLISECONDS);
                } catch (TimeoutException e) {
                    // 手势回调尚未到达，继续等下一段
                }
            }
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            Log.d("AE", "executor:等待手势结束失败 " + e.getMessage());
        }
    }

    // 在主线程执行调用并取回结果，保证无障碍接口的线程安全
    private <T> T mainCall(Callable<T> callable) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return callable.call();
        }
        FutureTask<T> task = new FutureTask<>(callable);
        mainHandler.post(task);
        return task.get(MAIN_CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS);
    }
}
