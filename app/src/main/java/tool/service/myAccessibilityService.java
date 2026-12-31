package tool.service;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import tool.commend.random;
import tool.overlay.overlayInputRecorder;
import tool.overlay.overlayRecorder;

public class myAccessibilityService extends AccessibilityService {
    private static volatile myAccessibilityService instance;
    // 录制事件采集（点击/滑动/应用切换），细节见 tool.overlay.overlayInputRecorder
    private final overlayInputRecorder inputRecorder = new overlayInputRecorder();
    public myAccessibilityService(){}
    // 收到无障碍事件时交给录制采集器处理
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        inputRecorder.handleEvent(this, event);
    }
    // 服务连接成功：记录实例并校验无障碍能力
    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        Log.d("AE", "无障碍服务已连接");
        checkCapabilities();
    }
    // 校验无障碍配置是否被系统读到：缺少手势注入能力时 dispatchGesture 会静默失效
    private void checkCapabilities() {
        AccessibilityServiceInfo info = getServiceInfo();
        int capabilities = info == null ? 0 : info.getCapabilities();
        Log.d("AE", "无障碍能力值=" + capabilities);
        int required = AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES
                | AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT;
        if ((capabilities & required) != required) {
            Toast.makeText(this, com.lte.androidrobot.R.string.tip_accessibility_rebind,
                    Toast.LENGTH_LONG).show();
        }
    }
    // 服务断开：释放实例，停止录制并关闭悬浮窗
    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        inputRecorder.release();
        recorder shared = recorder.getInstance();
        if (shared.isRecording()) {
            shared.stop();
        }
        overlayRecorder.hide();
        Log.d("AE", "无障碍服务已断开");
        return super.onUnbind(intent);
    }
    // 服务被系统中断时的回调，无需额外处理
    @Override
    public void onInterrupt() {
    }
    // 已连接的服务实例，界面层通过它执行手势、读取文字
    public static myAccessibilityService getInstance() {
        return instance;
    }
    // 录制事件（点击/滑动/应用切换）已迁移至 tool.overlay.overlayInputRecorder
    public void Click(tool.commend.click click){
        Click(click, null);
    }
    // 执行点击行为，手势结束后回调 onEnd（可为 null）
    public void Click(tool.commend.click click, Runnable onEnd){
        Click(click.getX(), click.getY(), onEnd);
    }
    // 精确点击：不添加坐标抖动，供悬浮窗代理录制回注使用
    public void Click(float x, float y, Runnable onEnd) {
        dispatchClick(x, y, onEnd);
    }
    // 组装点击路径并派发，零长度路径补一个极小位移保证点击有效
    private void dispatchClick(float x, float y, Runnable onEnd) {
        // 1. 创建路径，点击只需一个点
        Path path = new Path();
        path.moveTo(x, y);
        // 零长度路径在部分系统上会被判定为无效手势，补一个极小位移保证点击有效
        path.lineTo(x, y + 1);
        // 2. 构建笔画并派发：参数为 (路径, 开始时间(ms), 持续时间(ms))
        dispatchTouch(path, onEnd);
    }
    // 模拟点击返回键
    public void Back(){
        performGlobalAction(GLOBAL_ACTION_BACK);
        Log.d("AE","已完成一次返回键点击");
    }
    // 执行返回键行为对象
    public void Back(tool.commend.back back){
        Back();
    }
    // 模拟点击桌面键
    public void Home(){
        performGlobalAction(GLOBAL_ACTION_HOME);
        Log.d("AE","已完成一次桌面键点击");
    }
    // 执行桌面键行为对象
    public void Home(tool.commend.home home){
        Home();
    }
    // 模拟点击最近任务键
    public void Recents(){
        performGlobalAction(GLOBAL_ACTION_RECENTS);
        Log.d("AE","已完成一次最近任务键点击");
    }
    // 执行最近任务键行为对象
    public void Recents(tool.commend.recents recents){
        Recents();
    }
    // 模拟按下电源键锁屏（锁屏并熄屏），供录制解锁脚本前自动锁屏使用
    public void Lock(){
        performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        Log.d("AE","已完成一次锁屏");
    }
    // 执行滑动行为对象，路径为空时按当前屏幕尺寸补生成
    public void Slide(tool.commend.slide slide){
        Slide(slide, null);
    }
    // 执行滑动行为，手势结束后回调 onEnd（可为 null）
    public void Slide(tool.commend.slide slide, Runnable onEnd){
        Path path = slide.getPath();
        // 未经执行器求值的滑动还没有路径，按当前屏幕尺寸补生成
        if (path == null) {
            int[] screen = getScreen();
            path = slide.resolve(screen[0], screen[1]).getPath();
        }
        dispatchTouch(path, onEnd);
    }
    // 构建手势并派发，手势结束或派发失败时都会回调 onEnd
    public void dispatchTouch(Path path, final Runnable onEnd) {
        // 开始时间与持续时间加入默认随机偏移，避免手势节奏完全一致
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path,
                        random.nextLong(0, random.OFFSET), random.nextLong(100, random.OFFSET));
        // 3. 构建手势
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(stroke)
                .build();
        // 4. 发送手势（在主线程调用）
        boolean dispatched = dispatchGesture(gesture, new GestureResultCallback() {
            // 手势注入完成时的回调
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                super.onCompleted(gestureDescription);
                Log.d("AE", "注入手势完成");
                // 手势完成的回调
                if (onEnd != null) {
                    onEnd.run();
                }
            }
            // 手势被系统取消时的回调
            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                super.onCancelled(gestureDescription);
                Log.d("AE", "注入手势被取消");
                // 手势被系统取消的回调
                if (onEnd != null) {
                    onEnd.run();
                }
            }}, null);
        Log.d("AE", "注入手势 dispatched=" + dispatched);
        // 手势未能派发（如已有手势在执行）时不会有回调，也要通知调用方避免状态卡死
        if (!dispatched && onEnd != null) {
            onEnd.run();
        }
        Log.d("AE","已完成一次模拟触摸");
    }
    // 生成带随机弯曲与抖动的滑动路径，坐标收拢在屏幕内
    public static Path createRandomSwipePath(float startX, float startY, float endX, float endY,int[] screen) {
        Path path = new Path();
        path.moveTo(startX, startY);
        // 1. 计算起点到终点的中点
        float midX = (startX + endX) / 2;
        float midY = (startY + endY) / 2;
        // 2. 随机生成控制点（让线条弯曲）
        // 弯曲幅度基于起终点距离，限制在 -20% 到 +20% 之间，避免弧度过大飞出屏幕
        float dx = endX - startX;
        float dy = endY - startY;
        float curveFactor = random.nextFloat(-0.2f, 0.4f); // -0.2 到 0.2
        // 控制点坐标（垂直于起终点连线的偏移）
        float controlX = midX - dy * curveFactor;
        float controlY = midY + dx * curveFactor;
        // 3. 使用二次贝塞尔曲线计算路径点
        int steps = 30; // 路径采样点数量，越多越平滑，通常20-40即可
        for (int i = 1; i <= steps; i++) {
            float t = (float) i / steps;
            // 二次贝塞尔公式: B(t) = (1-t)^2 * P0 + 2(1-t)t * P1 + t^2 * P2
            float x = (1 - t) * (1 - t) * startX + 2 * (1 - t) * t * controlX + t * t * endX;
            float y = (1 - t) * (1 - t) * startY + 2 * (1 - t) * t * controlY + t * t * endY;
            // 4. 加入微小的随机抖动 (模拟真人手指的轻微颤动)
            // 越靠近终点，抖动越小（人快完成滑动时会稳住）
            float jitterRange = 2.0f * (1.0f - t);
            float jitterX = random.nextFloat(-jitterRange / 2f, jitterRange);
            float jitterY = random.nextFloat(-jitterRange / 2f, jitterRange);
            float safeX = Math.max(0, Math.min(x + jitterX, screen[0] - 1));
            float safeY = Math.max(0, Math.min(y + jitterY, screen[1] - 1));
            path.lineTo(safeX, safeY);
        }
        return path;
    }
    // 获取当前屏幕宽高（像素）
    public int[] getScreen() {
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        int[] result;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            result =new int[]{wm.getCurrentWindowMetrics().getBounds().width(), wm.getCurrentWindowMetrics().getBounds().height()};
        } else {
            DisplayMetrics metrics = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(metrics);
             result= new int[]{metrics.widthPixels, metrics.heightPixels};
            Log.d("AE","getScreen:");
        }return result;
    }
    // 执行打开应用行为对象
    public void startApp(tool.commend.startApp app){
        startApp(app.getPackageName());
    }
    // 按包名启动应用，找不到启动入口时提示
    public void startApp(String packageName){
        Intent launchIntent = getPackageManager().getLaunchIntentForPackage(packageName);
        if (launchIntent != null) {
            // 2. 【关键】从 Service 启动 Activity 必须加这个 Flag
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launchIntent);
            Log.d("AE","startApp:已打开"+packageName);
        } else {
            Toast.makeText(this,packageName+"应用不存在",Toast.LENGTH_LONG).show();
            Log.d("AE","startApp:"+packageName+"应用不存在");
        }
    }
    /**
     * 获取指定矩形区域内的所有文字
     * 坐标为屏幕坐标，按行拼接返回（每行一个节点文本），未获取到返回空字符串
     */
    public String getText(tool.commend.getText  getText) {
        return getText(getText.getStartX(), getText.getStartY(), getText.getEndX(), getText.getEndY());
    }
    // 读取指定矩形区域内的文字，按行拼接返回，未获取到时返回空字符串
    public String getText(float startX, float startY, float endX, float endY) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            Log.d("AE", "getText:未获取到根节点");
            return "";
        }
        // 统一坐标顺序，避免传入的起止点颠倒
        Rect region = new Rect(
                Math.round(Math.min(startX, endX)),
                Math.round(Math.min(startY, endY)),
                Math.round(Math.max(startX, endX)),
                Math.round(Math.max(startY, endY)));
        StringBuilder builder = new StringBuilder();
        collectText(root, region, builder);
        return builder.toString().trim();
    }

    // 递归遍历节点树，收集与目标区域相交节点的文字
    private void collectText(AccessibilityNodeInfo node, Rect region, StringBuilder builder) {
        if (node == null) {
            return;
        }
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        // 节点区域与目标区域有交集时才算区域内文字
        if (Rect.intersects(bounds, region)) {
            CharSequence text = node.getText();
            if (text == null || text.length() == 0) {
                // 部分控件文字存放在 contentDescription 中
                text = node.getContentDescription();
            }
            if (text != null && text.length() > 0) {
                builder.append(text).append("\n");
            }
        }
        // 即使父节点不在区域内，子节点也可能在区域内，需继续向下遍历
        for (int i = 0; i < node.getChildCount(); i++) {
            collectText(node.getChild(i), region, builder);
        }
    }
    // 文字匹配模式与匹配逻辑已移至 tool.commend.hasText，无障碍服务只负责读取屏幕内容
}

