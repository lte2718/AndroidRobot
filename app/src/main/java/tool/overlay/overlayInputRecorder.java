package tool.overlay;

import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import tool.service.myAccessibilityService;
import tool.service.recorder;

/**
 * 悬浮窗录制的事件采集器：把无障碍事件转换为录制步骤。
 * 点击/长按记为 click，滚动停顿后按方向记为 slide，前台包名变化记为 startApp。
 */
public class overlayInputRecorder {
    // 全屏代理录制接管时，事件近似采集让路，避免代理注入的操作被重复记录
    private static volatile boolean proxyCapture;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final recorder recorder = tool.service.recorder.getInstance();
    private int pendingScrollDirection;
    private String lastForegroundPackage;
    private String launcherPackage;

    // 连续滚动结束后落库为一条滑动
    private final Runnable scrollCommit = new Runnable() {
        @Override
        public void run() {
            commitScroll();
        }
    };

    // 无障碍服务收到事件时调用
    public void handleEvent(myAccessibilityService service, AccessibilityEvent event) {
        if (event == null) {
            return;
        }
        recordClick(service, event);
        recordScrolling(service, event);
        recordWindowChange(service, event);
    }

    // 服务断开时清掉待提交的滚动
    public void release() {
        handler.removeCallbacks(scrollCommit);
        pendingScrollDirection = 0;
    }

    // 全屏代理是否已接管触摸录制
    public static void setProxyCapture(boolean enabled) {
        proxyCapture = enabled;
    }

    // 把用户在其他应用中的点击转换为节点中心坐标写入录制器
    private void recordClick(myAccessibilityService service, AccessibilityEvent event) {
        if (proxyCapture || !recorder.isRecording()) {
            return;
        }
        if (event.getEventType() != AccessibilityEvent.TYPE_VIEW_CLICKED
                && event.getEventType() != AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) {
            return;
        }
        // 忽略本应用界面的点击，避免把录制、停止等按钮也录进去
        CharSequence packageName = event.getPackageName();
        if (packageName != null && packageName.toString().equals(service.getPackageName())) {
            return;
        }
        AccessibilityNodeInfo source = event.getSource();
        if (source == null) {
            return;
        }
        Rect bounds = new Rect();
        source.getBoundsInScreen(bounds);
        if (bounds.isEmpty()) {
            return;
        }
        recorder.Click(bounds.exactCenterX(), bounds.exactCenterY());
        Log.d("AE", "录制点击:" + bounds.exactCenterX() + "," + bounds.exactCenterY());
    }

    // 录制滑动：滚动事件停止后按方向在屏幕中部生成一条滑动手势
    private void recordScrolling(myAccessibilityService service, AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            return;
        }
        if (proxyCapture || !recorder.isRecording()) {
            return;
        }
        // 忽略本应用界面的滚动
        CharSequence packageName = event.getPackageName();
        if (packageName != null && packageName.toString().equals(service.getPackageName())) {
            return;
        }
        int deltaY = event.getScrollDeltaY();
        int deltaX = event.getScrollDeltaX();
        if (deltaY == 0 && deltaX == 0) {
            return;
        }
        if (Math.abs(deltaY) >= Math.abs(deltaX)) {
            pendingScrollDirection = deltaY > 0 ? 1 : -1;
        } else {
            pendingScrollDirection = deltaX > 0 ? 2 : -2;
        }
        // 连续滚动不断刷新计时，停止滚动 400ms 后记录一次
        handler.removeCallbacks(scrollCommit);
        handler.postDelayed(scrollCommit, 400);
    }

    // 滚动停顿后把累积的方向落库为一条滑动
    private void commitScroll() {
        int direction = pendingScrollDirection;
        pendingScrollDirection = 0;
        if (direction == 0 || proxyCapture || !recorder.isRecording()) {
            return;
        }
        myAccessibilityService service = myAccessibilityService.getInstance();
        if (service == null) {
            return;
        }
        int[] screen = service.getScreen();
        float centerX = screen[0] / 2f;
        float centerY = screen[1] / 2f;
        float upperY = screen[1] * 0.35f;
        float lowerY = screen[1] * 0.65f;
        float leftX = screen[0] * 0.2f;
        float rightX = screen[0] * 0.8f;
        switch (direction) {
            case 1:
                // 内容向下滚动，手指向上滑
                recorder.Slide(centerX, lowerY, centerX, upperY);
                break;
            case -1:
                recorder.Slide(centerX, upperY, centerX, lowerY);
                break;
            case 2:
                // 内容向左滚动，手指向左滑
                recorder.Slide(rightX, centerY, leftX, centerY);
                break;
            case -2:
                recorder.Slide(leftX, centerY, rightX, centerY);
                break;
            default:
                break;
        }
        Log.d("AE", "录制滑动:方向" + direction);
    }

    // 录制应用切换：前台包名变化时写入 startApp
    private void recordWindowChange(myAccessibilityService service, AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return;
        }
        CharSequence packageName = event.getPackageName();
        if (packageName == null) {
            return;
        }
        String name = packageName.toString();
        String lower = name.toLowerCase();
        // 跳过系统界面、锁屏界面、输入法、权限弹窗、桌面与本应用自身
        if (name.equals(service.getPackageName())
                || name.equals("android")
                || lower.contains("systemui")
                || lower.contains("keyguard")
                || lower.contains("inputmethod")
                || lower.contains(".input")
                || lower.contains("keyboard")
                || lower.contains("permissioncontroller")
                || name.equals(getLauncherPackage(service))) {
            return;
        }
        if (name.equals(lastForegroundPackage)) {
            return;
        }
        lastForegroundPackage = name;
        if (recorder.isRecording()) {
            recorder.StartApp(name);
            Log.d("AE", "录制切换应用:" + name);
        }
    }

    // 系统桌面包名，避免把“回到桌面”额外录成打开应用
    private String getLauncherPackage(myAccessibilityService service) {
        if (launcherPackage == null) {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo info = service.getPackageManager().resolveActivity(intent, 0);
            if (info != null && info.activityInfo != null) {
                launcherPackage = info.activityInfo.packageName;
            }
        }
        return launcherPackage;
    }
}
