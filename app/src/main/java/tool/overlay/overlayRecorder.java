package tool.overlay;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.lte.androidrobot.R;

import java.util.List;

import tool.commend.back;
import tool.commend.click;
import tool.commend.commend;
import tool.commend.home;
import tool.commend.recents;
import tool.commend.slide;
import tool.commend.waitTime;
import tool.script.script;
import tool.script.scriptStore;
import tool.script.stepText;
import tool.service.executor;
import tool.service.myAccessibilityService;
import tool.service.recorder;

/**
 * 悬浮窗录制控制条：显示在所有应用上层，录制时无需切回本应用。
 * 点击、滑动、应用切换由无障碍服务采集（见 overlayInputRecorder），
 * 运行按钮直接执行当前脚本，功能面板提供点击、滑动、等待与返回/主页/最近指令。
 */
public class overlayRecorder {
    private static overlayRecorder current;
    // 脚本运行中的当前操作描述，null 表示当前未在运行
    private static String runStep;

    private final myAccessibilityService service;
    private final WindowManager windowManager;
    private final WindowManager.LayoutParams params;
    private final View root;
    private final recorder recorder = tool.service.recorder.getInstance();
    private final executor executor = tool.service.executor.getInstance();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final TextView tvOverlayCount;
    private final TextView tvOverlayStatus;
    private final TextView btnOverlayRecord;
    private final TextView btnOverlayRun;
    private final View functionPanel;
    // 收起后的小圆钮：显示步数、录制中变色，可拖动，点击展开面板
    private TextView ball;
    private WindowManager.LayoutParams ballParams;
    private boolean collapsed;

    // 悬浮窗内运行脚本的进度回调，均发生在主线程
    private final executor.listener runListener = new executor.listener() {
        // 脚本开始执行，刷新状态显示
        @Override
        public void onStart() {
            refresh();
        }

        // 执行到某一步，把简短描述显示到悬浮窗
        @Override
        public void onStep(String description) {
            notifyRunStep(shortStep(description));
        }

        // 脚本执行结束，恢复常规状态
        @Override
        public void onFinished(boolean cancelled) {
            notifyRunFinished();
            refresh();
        }

        // 执行出错，提示错误信息并恢复状态
        @Override
        public void onError(Exception error) {
            notifyRunFinished();
            String message = error.getMessage() == null
                    ? error.getClass().getSimpleName() : error.getMessage();
            toast(service.getString(R.string.state_error, message));
            refresh();
        }
    };

    // 定时刷新步数与录制状态
    private final Runnable ticker = new Runnable() {
        // 每半秒刷新一次并重新排期
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 500);
        }
    };

    // 悬浮控制条是否已显示
    public static boolean isShown() {
        return current != null;
    }

    // 注入手势开始/结束时刷新状态提示（不依赖定时刷新）
    public static void notifyInjecting(boolean injecting) {
        if (current != null) {
            current.refresh();
        }
    }

    // 运行脚本时把当前操作实时显示到悬浮窗
    public static void notifyRunStep(String description) {
        runStep = description;
        if (current != null) {
            current.refresh();
        }
    }

    // 脚本运行结束，恢复常规状态显示
    public static void notifyRunFinished() {
        runStep = null;
        if (current != null) {
            current.refresh();
        }
    }

    // 显示悬浮控制条：使用无障碍悬浮窗，不需要悬浮窗权限且可在锁屏界面显示
    public static boolean show(myAccessibilityService service) {
        if (current != null) {
            return true;
        }
        if (service == null) {
            return false;
        }
        try {
            // 先挂全屏代理层，后加控制条，保证控制条位于代理层之上可点击
            overlayTouchProxy.show(service);
            current = new overlayRecorder(service);
            return true;
        } catch (Exception e) {
            Log.d("AE", "悬浮窗显示失败: " + e);
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            Toast.makeText(service, service.getString(R.string.tip_overlay_failed) + "：" + detail,
                    Toast.LENGTH_LONG).show();
            current = null;
            return false;
        }
    }

    // 关闭悬浮控制条，关闭时停止录制，避免录制状态无处可停
    public static void hide() {
        if (current == null) {
            return;
        }
        if (tool.service.recorder.getInstance().isRecording()) {
            tool.service.recorder.getInstance().stop();
        }
        overlayRangePicker.hide();
        overlayTouchProxy.hide();
        current.hideBall();
        current.dismiss();
        current = null;
    }

    // 创建控制条窗口并绑定控件，完成后开始定时刷新
    private overlayRecorder(myAccessibilityService service) {
        this.service = service;
        windowManager = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        root = LayoutInflater.from(service).inflate(R.layout.overlay_recorder, null);
        tvOverlayCount = root.findViewById(R.id.tvOverlayCount);
        tvOverlayStatus = root.findViewById(R.id.tvOverlayStatus);
        btnOverlayRecord = root.findViewById(R.id.btnOverlayRecord);
        btnOverlayRun = root.findViewById(R.id.btnOverlayRun);
        functionPanel = root.findViewById(R.id.functionPanel);

        params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.flags |= WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED;
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 16;
        params.y = 240;

        bindViews();
        windowManager.addView(root, params);
        refresh();
        handler.postDelayed(ticker, 500);
    }

    // 绑定控制条上各按钮的点击与拖动手势
    private void bindViews() {
        btnOverlayRecord.setOnClickListener(v -> {
            if (blockWhileRunning()) {
                return;
            }
            if (recorder.isRecording()) {
                recorder.stop();
            } else {
                recorder.start();
            }
            refresh();
        });
        root.findViewById(R.id.btnOverlayUndo).setOnClickListener(v -> {
            if (blockWhileRunning()) {
                return;
            }
            if (recorder.removeLast() == null) {
                toast(R.string.overlay_undo_empty);
            }
            refresh();
        });
        btnOverlayRun.setOnClickListener(v -> toggleRun());
        // 功能按钮展开或收起全部指令按钮
        root.findViewById(R.id.btnOverlayFunctions).setOnClickListener(v ->
                setFunctionVisible(functionPanel.getVisibility() != View.VISIBLE));
        root.findViewById(R.id.btnOverlayClick).setOnClickListener(v -> startClickRangePick());
        root.findViewById(R.id.btnOverlaySlide).setOnClickListener(v -> startSlideRangePick());
        root.findViewById(R.id.btnOverlayWait).setOnClickListener(v -> showWaitInput());
        root.findViewById(R.id.btnOverlayBack).setOnClickListener(v -> {
            recordAndRun(service::Back, new back());
            setFunctionVisible(false);
        });
        root.findViewById(R.id.btnOverlayHome).setOnClickListener(v -> {
            recordAndRun(service::Home, new home());
            setFunctionVisible(false);
        });
        root.findViewById(R.id.btnOverlayRecents).setOnClickListener(v -> {
            recordAndRun(service::Recents, new recents());
            setFunctionVisible(false);
        });
        root.findViewById(R.id.btnOverlayClose).setOnClickListener(v -> hide());
        root.findViewById(R.id.btnOverlayCollapse).setOnClickListener(v -> collapse());
        setupDrag(root.findViewById(R.id.dragHandle));
    }

    // 悬浮窗内直接运行脚本，运行中再点一次为停止
    private void toggleRun() {
        if (executor.isRunning()) {
            executor.stop();
            refresh();
            return;
        }
        if (recorder.isRecording()) {
            toast(R.string.tip_recording_running);
            return;
        }
        List<commend> steps;
        try {
            steps = script.toSteps(scriptStore.load(service));
        } catch (IllegalArgumentException e) {
            toast(service.getString(R.string.tip_script_error, e.getMessage()));
            return;
        }
        if (steps.isEmpty()) {
            toast(R.string.tip_script_empty);
            return;
        }
        executor.start(steps, runListener);
        refresh();
    }

    // 展开或收起功能按钮面板
    private void setFunctionVisible(boolean visible) {
        functionPanel.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    // 引导框选点击范围，生成带 random 范围的点击指令写入录制
    private void startClickRangePick() {
        if (blockWhileRunning() || requireRecording()) {
            return;
        }
        setFunctionVisible(false);
        setPanelVisible(false);
        overlayRangePicker.pickClick(service, (x, y, width, height) -> {
            setPanelVisible(true);
            // 范围过小按精确点击生成，否则两个方向都使用随机范围
            commend step = width < 1f && height < 1f
                    ? new click(x, y)
                    : new click(x, y, width, height);
            recorder.add(step);
            toastAdded(step);
        }, () -> setPanelVisible(true));
    }

    // 引导滑动一次，以起终点为中心各取一个随机范围生成滑动指令
    private void startSlideRangePick() {
        if (blockWhileRunning() || requireRecording()) {
            return;
        }
        setFunctionVisible(false);
        setPanelVisible(false);
        overlayRangePicker.pickSlide(service, (startX, startY, endX, endY, radius) -> {
            setPanelVisible(true);
            commend step = new slide(startX - radius, startY - radius,
                    endX - radius, endY - radius,
                    radius * 2f, radius * 2f, radius * 2f, radius * 2f);
            recorder.add(step);
            toastAdded(step);
        }, () -> setPanelVisible(true));
    }

    // 弹出输入框填写等待时长，写入录制
    private void showWaitInput() {
        if (blockWhileRunning() || requireRecording()) {
            return;
        }
        setFunctionVisible(false);
        Context themed = new ContextThemeWrapper(service, android.R.style.Theme_Material_Light_Dialog_Alert);
        EditText input = new EditText(themed);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint(R.string.overlay_wait_hint);
        AlertDialog dialog = new AlertDialog.Builder(themed)
                .setTitle(R.string.overlay_wait_title)
                .setView(input)
                .setPositiveButton(R.string.overlay_wait_confirm, (d, which) -> {
                    String text = input.getText() == null ? "" : input.getText().toString().trim();
                    long time;
                    try {
                        time = Long.parseLong(text);
                    } catch (NumberFormatException e) {
                        toast(R.string.overlay_wait_invalid);
                        return;
                    }
                    if (time <= 0) {
                        toast(R.string.overlay_wait_invalid);
                        return;
                    }
                    commend step = new waitTime(time);
                    recorder.add(step);
                    toastAdded(step);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        // 服务没有 Activity 窗口，使用无障碍悬浮窗层级展示，锁屏时也能弹出
        dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        try {
            dialog.show();
        } catch (Exception e) {
            Log.d("AE", "等待输入框显示失败: " + e);
            toast(R.string.tip_overlay_failed);
        }
    }

    // 点击、滑动、等待只能写入录制，未开始录制时先提示
    private boolean requireRecording() {
        if (recorder.isRecording()) {
            return false;
        }
        toast(R.string.overlay_add_need_recording);
        return true;
    }

    // 范围选取期间隐藏控制条，避免挡住选取层与屏幕触摸
    private void setPanelVisible(boolean visible) {
        root.setVisibility(visible ? View.VISIBLE : View.GONE);
        try {
            windowManager.updateViewLayout(root, params);
        } catch (Exception e) {
            Log.d("AE", "悬浮窗可见性更新失败: " + e);
        }
    }

    // 提示刚添加的指令内容并刷新步数
    private void toastAdded(commend step) {
        toast(service.getString(R.string.overlay_pick_added, stepText.describe(step)));
        refresh();
    }

    // 收起面板，只保留一个可拖动的小圆钮
    private void collapse() {
        if (collapsed) {
            return;
        }
        collapsed = true;
        setFunctionVisible(false);
        try {
            windowManager.removeView(root);
        } catch (Exception e) {
            Log.d("AE", "悬浮面板移除失败: " + e);
        }
        showBall();
        refresh();
    }

    // 展开面板，恢复完整控制条并沿用小圆钮的位置
    private void expand() {
        if (!collapsed) {
            return;
        }
        collapsed = false;
        hideBall();
        if (ballParams != null) {
            params.x = ballParams.x;
            params.y = ballParams.y;
        }
        try {
            windowManager.addView(root, params);
        } catch (Exception e) {
            Log.d("AE", "悬浮面板显示失败: " + e);
        }
        refresh();
    }

    // 创建并显示小圆钮窗口
    private void showBall() {
        if (ball == null) {
            ball = new TextView(service);
            ball.setGravity(Gravity.CENTER);
            ball.setTextColor(0xFFFFFFFF);
            ball.setTextSize(12);
            ball.setBackgroundResource(R.drawable.bg_overlay_ball);
            ballParams = new WindowManager.LayoutParams(dp(48), dp(48),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            ballParams.flags |= WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED;
            ballParams.gravity = Gravity.TOP | Gravity.START;
            ballParams.x = params.x;
            ballParams.y = params.y;
            setupBallTouch();
        }
        try {
            windowManager.addView(ball, ballParams);
        } catch (Exception e) {
            Log.d("AE", "小圆钮显示失败: " + e);
        }
    }

    // 移除小圆钮窗口
    private void hideBall() {
        if (ball == null) {
            return;
        }
        try {
            windowManager.removeView(ball);
        } catch (Exception e) {
            Log.d("AE", "小圆钮移除失败: " + e);
        }
    }

    // 小圆钮：拖动改变位置，没有拖动时点击展开面板
    private void setupBallTouch() {
        final int slop = ViewConfiguration.get(service).getScaledTouchSlop();
        ball.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            private int startX;
            private int startY;
            private boolean moved;

            // 小圆钮的拖动与点击判定
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        startX = ballParams.x;
                        startY = ballParams.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int dx = (int) (event.getRawX() - downX);
                        int dy = (int) (event.getRawY() - downY);
                        if (!moved && Math.hypot(dx, dy) > slop) {
                            moved = true;
                        }
                        if (moved) {
                            ballParams.x = startX + dx;
                            ballParams.y = startY + dy;
                            try {
                                windowManager.updateViewLayout(ball, ballParams);
                            } catch (Exception e) {
                                Log.d("AE", "小圆钮移动失败: " + e);
                            }
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            expand();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    // dp 转像素
    private int dp(int value) {
        return (int) (value * service.getResources().getDisplayMetrics().density + 0.5f);
    }

    // 运行状态与主界面使用相同的简短操作描述
    private static String shortStep(String description) {
        return description.length() > 24 ? description.substring(0, 24) + "…" : description;
    }

    // 运行脚本期间禁用录制类按钮，避免与回放操作叠加
    private boolean blockWhileRunning() {
        if (!executor.isRunning() && runStep == null) {
            return false;
        }
        toast(R.string.tip_running);
        return true;
    }

    // 导航键：执行动作并写入录制，回放时与手动按下效果一致
    private void recordAndRun(Runnable action, commend step) {
        if (blockWhileRunning()) {
            return;
        }
        if (recorder.isRecording()) {
            recorder.add(step);
        }
        action.run();
        refresh();
    }

    // 拖动手柄：跟手移动整个控制条
    private void setupDrag(View handle) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            private int startX;
            private int startY;

            // 拖动手柄的触摸处理
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        startX = params.x;
                        startY = params.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = startX + (int) (event.getRawX() - downX);
                        params.y = startY + (int) (event.getRawY() - downY);
                        updatePosition();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    // 把最新位置同步给窗口管理器
    private void updatePosition() {
        try {
            windowManager.updateViewLayout(root, params);
        } catch (Exception e) {
            Log.d("AE", "悬浮窗移动失败: " + e);
        }
    }

    // 刷新步数、按钮文字、状态提示与小圆钮外观
    private void refresh() {
        tvOverlayCount.setText(service.getString(R.string.step_count, recorder.size()));
        boolean recording = recorder.isRecording();
        btnOverlayRecord.setText(recording ? R.string.overlay_record_stop : R.string.overlay_record_start);
        btnOverlayRun.setText(executor.isRunning() ? R.string.overlay_run_stop : R.string.overlay_run_start);
        if (recording && overlayTouchProxy.isInjecting()) {
            // 注入手势期间提示不要操作，用户触摸会取消注入
            tvOverlayStatus.setText(R.string.overlay_status_injecting);
        } else if (runStep != null) {
            // 运行脚本时实时显示当前正在执行的操作
            tvOverlayStatus.setText(service.getString(R.string.overlay_status_running, runStep));
        } else {
            tvOverlayStatus.setText(recording ? R.string.overlay_status_recording : R.string.overlay_status_idle);
        }
        // 录制中由全屏代理层接管触摸，平时完全穿透
        overlayTouchProxy.setCaptureEnabled(recording);
        // 收起状态下的小圆钮同步步数与录制颜色
        if (ball != null) {
            ball.setText(String.valueOf(recorder.size()));
            ball.setBackgroundResource(recording
                    ? R.drawable.bg_overlay_ball_recording : R.drawable.bg_overlay_ball);
        }
    }

    // 移除控制条窗口并停止定时刷新
    private void dismiss() {
        handler.removeCallbacksAndMessages(null);
        try {
            windowManager.removeView(root);
        } catch (Exception e) {
            Log.d("AE", "悬浮窗移除失败: " + e);
        }
    }

    // 按资源 id 弹出短提示
    private void toast(int resId) {
        Toast.makeText(service, resId, Toast.LENGTH_SHORT).show();
    }

    // 按文本弹出短提示
    private void toast(String text) {
        Toast.makeText(service, text, Toast.LENGTH_SHORT).show();
    }
}
