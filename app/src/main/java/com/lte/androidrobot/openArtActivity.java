package com.lte.androidrobot;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import tool.commend.commend;
import tool.script.script;
import tool.service.executor;
import tool.service.myAccessibilityService;
import tool.service.recorder;
import tool.overlay.overlayRecorder;

/**
 * .art 脚本文件打开入口：通过文件管理器或“打开方式”选择本应用时，直接读取并执行脚本。
 * 本界面无界面内容，处理完成后立即关闭，脚本在后台执行器与无障碍服务中运行。
 */
public class openArtActivity extends Activity {
    // 读取文件大小上限与等待无障碍服务连接的最大时长
    private static final int MAX_FILE_BYTES = 1024 * 1024;
    private static final long SERVICE_WAIT_INTERVAL_MS = 300;
    private static final int SERVICE_WAIT_TRIES = 17;

    private final Handler handler = new Handler(Looper.getMainLooper());
    // 已解析待执行的步骤，等待服务连接后执行
    private List<commend> pendingSteps;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handleIntent(getIntent());
    }

    // 接收新 intent 时同样按打开脚本处理
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    // 校验意图、解析脚本并准备执行；任何失败都只提示并关闭本界面
    private void handleIntent(Intent intent) {
        Uri uri = intent == null ? null : intent.getData();
        if (uri == null || !Intent.ACTION_VIEW.equals(intent.getAction())) {
            finish();
            return;
        }
        if (recorder.getInstance().isRecording()) {
            toast(getString(R.string.tip_recording_running));
            finish();
            return;
        }
        if (executor.getInstance().isRunning()) {
            toast(getString(R.string.tip_running));
            finish();
            return;
        }
        String text;
        try {
            text = readText(uri);
        } catch (Exception e) {
            Log.d("AE", "打开 .art 脚本失败: " + e);
            toast(getString(R.string.art_open_failed, String.valueOf(e.getMessage())));
            finish();
            return;
        }
        List<commend> steps;
        try {
            steps = script.toSteps(text);
        } catch (IllegalArgumentException e) {
            toast(getString(R.string.tip_script_error, e.getMessage()));
            finish();
            return;
        }
        if (steps.isEmpty()) {
            toast(R.string.tip_script_empty);
            finish();
            return;
        }
        pendingSteps = steps;
        waitForService(SERVICE_WAIT_TRIES);
    }

    // 读取 content:// 或 file:// 文本内容，超出大小上限时抛异常
    private String readText(Uri uri) throws Exception {
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) {
                throw new IllegalStateException("无法打开文件");
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int count;
            while ((count = input.read(chunk)) != -1) {
                buffer.write(chunk, 0, count);
                if (buffer.size() > MAX_FILE_BYTES) {
                    throw new IllegalStateException("文件过大，最多支持 1MB");
                }
            }
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    // 文件管理器拉起进程时服务可能尚未绑定完成，稍作等待再执行
    private void waitForService(int triesLeft) {
        final myAccessibilityService service = myAccessibilityService.getInstance();
        if (service != null) {
            runScript(service, pendingSteps);
            pendingSteps = null;
            finish();
            return;
        }
        if (triesLeft <= 0) {
            toast(R.string.tip_need_service);
            finish();
            return;
        }
        handler.postDelayed(() -> waitForService(triesLeft - 1), SERVICE_WAIT_INTERVAL_MS);
    }

    // 启动脚本执行，运行进度同步到悬浮窗，出错时提示
    private void runScript(myAccessibilityService service, List<commend> steps) {
        toast(R.string.state_started);
        if (!overlayRecorder.isShown()) {
            overlayRecorder.show(service);
        }
        executor.getInstance().start(steps, new executor.listener() {
            // 脚本开始执行
            @Override
            public void onStart() {
            }

            // 执行到某一步，同步到悬浮窗状态栏
            @Override
            public void onStep(String description) {
                overlayRecorder.notifyRunStep(description);
            }

            // 脚本执行结束，恢复悬浮窗状态
            @Override
            public void onFinished(boolean cancelled) {
                overlayRecorder.notifyRunFinished();
            }

            // 执行出错，提示错误并恢复悬浮窗状态
            @Override
            public void onError(Exception error) {
                overlayRecorder.notifyRunFinished();
                String message = error.getMessage() == null
                        ? error.getClass().getSimpleName() : error.getMessage();
                toast(getString(R.string.state_error, message));
            }
        });
    }

    // 弹出短提示，本界面关闭后仍可正常显示
    private void toast(int resId) {
        Toast.makeText(getApplicationContext(), resId, Toast.LENGTH_SHORT).show();
    }

    // 弹出带具体内容的短提示
    private void toast(String text) {
        Toast.makeText(getApplicationContext(), text, Toast.LENGTH_SHORT).show();
    }
}
