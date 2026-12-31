package tool.overlay;

import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;

import tool.service.myAccessibilityService;
import tool.service.recorder;

/**
 * 全屏透明代理层：录制中拦截屏幕上的所有触摸，用 OnTouchListener 采集完整轨迹，
 * 生成行为步骤后注入等效手势到下层应用，实现任意位置的点击与滑动录制。
 * 非录制状态不可触摸，所有触摸直接落到下层应用。
 */
public class overlayTouchProxy {
    private static overlayTouchProxy current;

    private final myAccessibilityService service;
    private final WindowManager windowManager;
    private final recorder recorder = tool.service.recorder.getInstance();
    private final View touchView;

    private WindowManager.LayoutParams params;
    private float downX;
    private float downY;
    private float lastX;
    private float lastY;
    private long downTime;
    private float travel;
    private boolean tracking;
    private boolean capturing;
    // 注入手势进行中：期间到达代理层的触摸一律丢弃，避免自注入循环
    private boolean injecting;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int injectionGeneration;

    // 创建并挂上全屏代理层，已存在时直接返回
    public static void show(myAccessibilityService service) {
        if (current != null) {
            return;
        }
        if (service == null) {
            return;
        }
        try {
            overlayTouchProxy proxy = new overlayTouchProxy(service);
            proxy.attach();
            current = proxy;
        } catch (Throwable e) {
            Log.d("AE", "全屏代理层显示失败: " + e);
        }
    }

    // 关闭代理层并停止采集
    public static void hide() {
        if (current == null) {
            return;
        }
        current.applyCapture(false);
        current.detach();
        current = null;
    }

    // 录制中开启全屏触摸采集，平时让触摸完全穿透
    public static void setCaptureEnabled(boolean enabled) {
        if (current != null) {
            current.applyCapture(enabled);
        }
    }

    // 是否正在注入手势，界面据此提示用户不要操作
    public static boolean isInjecting() {
        return current != null && current.injecting;
    }

    // 创建全透明触摸视图并设置触摸监听
    private overlayTouchProxy(myAccessibilityService service) {
        this.service = service;
        windowManager = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        touchView = new View(service);
        touchView.setBackgroundColor(0x00000000);
        touchView.setOnTouchListener(this::onTouch);
    }

    // 把触摸视图加入窗口管理器，初始为不可触摸
    // 使用无障碍悬浮窗并允许锁屏显示：录制解锁脚本时才能在锁屏界面拦截触摸
    private void attach() {
        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        params.flags |= WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED;
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 0;
        params.y = 0;
        windowManager.addView(touchView, params);
    }

    // 移除触摸视图并清掉延迟任务
    private void detach() {
        handler.removeCallbacksAndMessages(null);
        try {
            windowManager.removeView(touchView);
        } catch (Exception e) {
            Log.d("AE", "全屏代理层移除失败: " + e);
        }
    }

    // 切换采集开关，并同步事件近似采集的让路标记
    private void applyCapture(boolean enabled) {
        if (capturing == enabled) {
            return;
        }
        capturing = enabled;
        applyTouchable(enabled);
        // 代理接管后事件近似采集让路，避免注入的操作被重复记录
        overlayInputRecorder.setProxyCapture(enabled);
    }

    // 只切换窗口是否接收触摸：注入手势期间临时关闭，让注入事件落到下层应用
    private void applyTouchable(boolean enabled) {
        if (params == null) {
            return;
        }
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (!enabled) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        if (params.flags == flags) {
            return;
        }
        params.flags = flags;
        params.flags |= WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED;
        try {
            windowManager.updateViewLayout(touchView, params);
        } catch (Exception e) {
            Log.d("AE", "全屏代理层更新失败: " + e);
        }
    }

    // 注入手势前先让触摸穿透，否则注入事件会再次命中本代理层导致下层应用无反应
    // timeout：手势理论时长 + 余量，部分 ROM 不回报完成回调，超时后必须恢复采集
    private void runInjected(Runnable inject, long timeout) {
        injecting = true;
        // 提示用户注入期间不要操作，用户触摸会取消正在注入的手势
        overlayRecorder.notifyInjecting(true);
        applyTouchable(false);
        int generation = ++injectionGeneration;
        // 等窗口标志生效后再注入，避免注入事件仍命中代理层
        handler.postDelayed(inject, 120);
        // 兜底：即使手势回调丢失（派发失败/被系统取消），超时也要恢复采集
        handler.postDelayed(() -> {
            if (generation == injectionGeneration) {
                resumeCapture();
            }
        }, timeout);
    }

    // 注入手势完成后恢复采集（录制已停止则不恢复）
    private void resumeCapture() {
        injecting = false;
        overlayRecorder.notifyInjecting(false);
        if (capturing) {
            applyTouchable(true);
        }
    }

    // 原生触摸监听：DOWN 落在代理层后，后续 MOVE/UP 都派发到这里，可拿到完整轨迹
    private boolean onTouch(View v, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // 注入期间意外到达代理层的触摸直接丢弃，不录制也不再次注入
                tracking = recorder.isRecording() && !injecting;
                downX = event.getRawX();
                downY = event.getRawY();
                lastX = downX;
                lastY = downY;
                downTime = event.getEventTime();
                travel = 0;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                // 多指手势无法用单条动作表达，本次手势不录制也不代理
                tracking = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (tracking) {
                    float x = event.getRawX();
                    float y = event.getRawY();
                    travel += (float) Math.hypot(x - lastX, y - lastY);
                    lastX = x;
                    lastY = y;
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (tracking) {
                    tracking = false;
                    finish(event);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                return true;
            default:
                return tracking;
        }
    }

    // 判定点击/长按/滑动，写入录制并把等效动作注入回下层应用
    private void finish(MotionEvent event) {
        float upX = event.getRawX();
        float upY = event.getRawY();
        int slop = ViewConfiguration.get(service).getScaledTouchSlop();
        float distance = (float) Math.hypot(upX - downX, upY - downY);
        long duration = event.getEventTime() - downTime;
        // 录制中回到本应用的操作只代理执行，不写入脚本
        boolean self = isSelfForeground();
        if (distance < slop && travel < slop * 2f) {
            if (!self) {
                recorder.add(new tool.commend.click(downX, downY));
            }
            if (duration >= ViewConfiguration.getLongPressTimeout()) {
                // 长按暂无独立行为，回放为短按，当前操作按长按注入
                runInjected(() -> injectLongPress(downX, downY), 1100);
                Log.d("AE", "代理录制长按:" + downX + "," + downY);
            } else {
                // 回注用精确坐标，保证点到用户实际按下的位置
                runInjected(() -> service.Click(downX, downY, this::resumeCapture), 600);
                Log.d("AE", "代理录制点击:" + downX + "," + downY);
            }
            return;
        }
        tool.commend.slide step = new tool.commend.slide(downX, downY, upX, upY);
        if (!self) {
            recorder.add(step);
        }
        runInjected(() -> service.Slide(step, this::resumeCapture), 600);
        Log.d("AE", "代理录制滑动:" + downX + "," + downY + " -> " + upX + "," + upY);
    }

    // 当前前台是否为本应用
    private boolean isSelfForeground() {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) {
            return false;
        }
        CharSequence packageName = root.getPackageName();
        boolean self = packageName != null && service.getPackageName().contentEquals(packageName);
        root.recycle();
        return self;
    }

    // 在按下位置注入一次 700ms 的定点按压，完成后恢复采集
    private void injectLongPress(float x, float y) {
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, 700);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(stroke)
                .build();
        service.dispatchGesture(gesture, new android.accessibilityservice.AccessibilityService.GestureResultCallback() {
            // 长按手势注入完成，恢复采集
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                resumeCapture();
            }

            // 长按手势被取消，同样恢复采集
            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                resumeCapture();
            }
        }, null);
    }
}
