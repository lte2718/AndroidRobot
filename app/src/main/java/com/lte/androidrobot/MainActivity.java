package com.lte.androidrobot;

import android.app.KeyguardManager;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.OpenableColumns;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.lte.androidrobot.databinding.ActivityMainBinding;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import tool.commend.commend;
import tool.permission.accessibilityPermission;
import tool.overlay.overlayRecorder;
import tool.schedule.timerScheduler;
import tool.schedule.timerStore;
import tool.schedule.timerTask;
import tool.script.script;
import tool.script.scriptStore;
import tool.script.stepText;
import tool.service.executor;
import tool.service.myAccessibilityService;
import tool.service.recorder;
import tool.ui.scriptAdapter;
import tool.ui.stepAdapter;
import tool.ui.timerAdapter;

/**
 * 主界面：脚本、录制步骤与定时任务三栏，负责任务的录制、运行、编辑与定时管理。
 */
public class MainActivity extends AppCompatActivity {
    // 服务未连接时刷新屏幕信息使用的兜底屏幕尺寸
    private static final int FALLBACK_WIDTH = 1080;
    private static final int FALLBACK_HEIGHT = 2340;
    // 录制目标：录制结束后写入主脚本还是解锁脚本
    private static final int TARGET_MAIN = scriptActivity.TARGET_MAIN;
    private static final int TARGET_UNLOCK = scriptActivity.TARGET_UNLOCK;
    // 自动锁屏后检查锁屏状态的间隔与次数，以及点亮屏幕时唤醒锁的持有时长
    private static final long LOCK_CHECK_INTERVAL_MS = 600;
    private static final int LOCK_CHECK_TRIES = 3;
    private static final long WAKE_LOCK_HOLD_MS = 2000;
    // 导入脚本文件大小上限
    private static final int MAX_IMPORT_BYTES = 1024 * 1024;

    private ActivityMainBinding binding;
    // 与悬浮窗共用同一个录制器、执行器实例
    private final recorder recorder = tool.service.recorder.getInstance();
    private final executor executor = tool.service.executor.getInstance();
    private final stepAdapter stepsAdapter = new stepAdapter();
    // 脚本库列表：点行设为当前脚本，点「操作」弹出管理菜单
    private final scriptAdapter scriptsAdapter = new scriptAdapter(new scriptAdapter.callback() {
        // 切换当前选中脚本
        @Override
        public void onSelect(String name) {
            scriptStore.setCurrentScriptName(MainActivity.this, name);
            refreshScriptSummary();
            refreshScriptList();
            updateButtons();
        }

        // 打开某个脚本的管理菜单
        @Override
        public void onAction(String name) {
            showScriptActions(name);
        }
    });
    // 定时任务列表：启用与删除都落到存储并同步闹钟
    private final timerAdapter timersAdapter = new timerAdapter(new timerAdapter.callback() {
        // 启用或停用任务：同步存储与闹钟
        @Override
        public void onToggle(timerTask task, boolean enabled) {
            task.enabled = enabled;
            timerStore.setEnabled(MainActivity.this, task.id, enabled);
            if (enabled) {
                if (!timerScheduler.canScheduleExact(MainActivity.this)) {
                    toast(R.string.timer_need_exact_alarm);
                }
                timerScheduler.schedule(MainActivity.this, task);
            } else {
                timerScheduler.cancel(MainActivity.this, task.id);
            }
            refreshTimers();
        }

        // 删除任务：取消闹钟并从存储移除
        @Override
        public void onDelete(timerTask task) {
            timerScheduler.cancel(MainActivity.this, task.id);
            timerStore.remove(MainActivity.this, task.id);
            refreshTimers();
            toast(R.string.timer_deleted);
        }

        // 点击任务进入编辑菜单
        @Override
        public void onEdit(timerTask task) {
            showTimerOptions(task);
        }
    });
    // 从文件管理器导入 .art 脚本
    private final ActivityResultLauncher<String[]> importScriptLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    importScriptFromUri(uri);
                }
            });
    // 导出脚本为 .art 文件
    private final ActivityResultLauncher<String> exportScriptLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/octet-stream"), uri -> {
                if (uri != null) {
                    exportScriptToUri(uri);
                }
            });
    // 正在导出的脚本名
    private String pendingExportName = "";
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    // 当前录制结束时写入的目标类型
    private int recordTarget = TARGET_MAIN;
    // 主脚本录制目标名称（不含后缀）；为空时使用当前选中脚本
    private String recordTargetName = "";
    private int renderedCount = -1;
    // 上一轮轮询时的录制状态，用于检测录制刚刚结束
    private boolean wasRecording;
    // 刷新开关状态时不回写悬浮窗
    private boolean syncingOverlay;

    // 录制过程中定时刷新步骤列表，并在录制结束后自动生成脚本
    private final Runnable stepsPoller = new Runnable() {
        // 每 600 毫秒轮询一次录制状态
        @Override
        public void run() {
            if (recorder.size() != renderedCount) {
                refreshSteps();
            }
            if (recorder.isRecording()) {
                // 录制中把已记录的行为实时预览到脚本框
                refreshScriptSummary();
            } else if (wasRecording && recorder.size() > 0) {
                // 录制刚结束（含在悬浮窗上停止），按录制目标自动保存脚本
                saveRecordedSteps();
            }
            wasRecording = recorder.isRecording();
            updateButtons();
            uiHandler.postDelayed(this, 600);
        }
    };

    // 执行器回调，均发生在主线程
    private final executor.listener runListener = new executor.listener() {
        // 脚本开始执行，更新运行状态
        @Override
        public void onStart() {
            binding.tvRunState.setText(R.string.state_started);
        }

        // 执行到某一步，主界面与悬浮窗同步显示
        @Override
        public void onStep(String description) {
            String shortText = shortStep(description);
            binding.tvRunState.setText(getString(R.string.state_running, shortText));
            // 悬浮窗同步显示当前操作
            overlayRecorder.notifyRunStep(shortText);
        }

        // 脚本执行结束，更新状态与按钮
        @Override
        public void onFinished(boolean cancelled) {
            binding.tvRunState.setText(cancelled ? R.string.state_stopped : R.string.state_finished);
            overlayRecorder.notifyRunFinished();
            updateButtons();
        }

        // 执行出错，提示错误信息并恢复状态
        @Override
        public void onError(Exception error) {
            String message = error.getMessage() == null
                    ? error.getClass().getSimpleName() : error.getMessage();
            binding.tvRunState.setText(getString(R.string.state_error, message));
            toast(getString(R.string.state_error, message));
            overlayRecorder.notifyRunFinished();
            updateButtons();
        }
    };

    // 运行状态与悬浮窗共用同一份简短操作描述
    private String shortStep(String description) {
        return description.length() > 24 ? description.substring(0, 24) + "…" : description;
    }

    // 初始化界面：列表、脚本摘要、定时任务与各按钮事件
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.rvSteps.setLayoutManager(new LinearLayoutManager(this));
        binding.rvSteps.setAdapter(stepsAdapter);
        binding.rvTimers.setLayoutManager(new LinearLayoutManager(this));
        binding.rvTimers.setAdapter(timersAdapter);
        binding.rvScripts.setLayoutManager(new LinearLayoutManager(this));
        binding.rvScripts.setAdapter(scriptsAdapter);

        // 首次打开时脚本库为空则写入默认示例脚本
        if (scriptStore.listScriptNames(this).isEmpty()) {
            String defaultName = scriptStore.uniqueName(this, scriptStore.DEFAULT_NAME);
            scriptStore.saveScript(this, defaultName, getString(R.string.sample_script));
            scriptStore.setCurrentScriptName(this, defaultName);
        }
        refreshScriptSummary();
        refreshScriptList();
        refreshUnlockSummary();
        // 启动时补注册一次闹钟，进程被杀或权限变更后也能恢复定时
        timerScheduler.rescheduleAll(this);
        refreshTimers();

        setupTabs();
        setupActions();
        setupTimerActions();
        setupHelpMenu();
        updateButtons();
    }

    // 回到前台时刷新各项状态，并补显示待开的悬浮窗
    @Override
    protected void onResume() {
        super.onResume();
        refreshServiceState();
        refreshScriptSummary();
        refreshScriptList();
        refreshUnlockSummary();
        refreshTimers();
        refreshSteps();
        syncRecordPolling();
        updateButtons();
    }

    // 界面销毁时停止轮询与正在执行的脚本
    @Override
    protected void onDestroy() {
        uiHandler.removeCallbacksAndMessages(null);
        executor.stop();
        super.onDestroy();
    }

    // ==================== 界面初始化 ====================

    // 绑定标签切换事件，默认显示脚本页
    private void setupTabs() {
        binding.tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            // 切换到某个标签时显示对应面板
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                showPanel(tab.getPosition());
            }

            // 标签取消选中，无需处理
            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            // 重复点击已选中的标签，无需处理
            @Override
            public void onTabReselected(TabLayout.Tab tab) {
            }
        });
        showPanel(0);
    }

    // 0 脚本页、1 录制步骤页、2 定时页；定时页有自己的录制与运行按钮，隐藏底部操作栏
    private void showPanel(int position) {
        binding.scriptPanel.setVisibility(position == 0 ? View.VISIBLE : View.GONE);
        binding.stepsPanel.setVisibility(position == 1 ? View.VISIBLE : View.GONE);
        binding.timerPanel.setVisibility(position == 2 ? View.VISIBLE : View.GONE);
        binding.bottomActionBar.setVisibility(position == 2 ? View.GONE : View.VISIBLE);
    }

    // 绑定主脚本页与步骤页的按钮事件
    private void setupActions() {
        binding.btnService.setOnClickListener(v -> openAccessibilitySettings());
        binding.btnRecord.setOnClickListener(v -> toggleRecord());
        binding.btnRun.setOnClickListener(v -> toggleRun());
        binding.btnEditScript.setOnClickListener(v -> openScriptEditor(scriptStore.currentScriptName(this)));
        binding.btnNewScript.setOnClickListener(v -> promptCreateScript());
        binding.btnRecordNew.setOnClickListener(v -> promptRecordNewScript());
        binding.btnImportScript.setOnClickListener(v -> importScriptLauncher.launch(new String[]{"*/*"}));
        binding.btnGenerate.setOnClickListener(v -> generateScriptFromSteps());
        binding.btnUndo.setOnClickListener(v -> undoStep());
        binding.btnClearSteps.setOnClickListener(v -> clearSteps());
        binding.switchOverlay.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (syncingOverlay) {
                return;
            }
            if (isChecked) {
                enableOverlay();
            } else {
                overlayRecorder.hide();
                refreshSteps();
                updateButtons();
            }
        });
    }

    // 绑定工具栏菜单：代码说明与中文操作名
    private void setupHelpMenu() {
        binding.toolbar.inflateMenu(R.menu.menu_main);
        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_code_help) {
                openHelp(helpActivity.MODE_CODE);
                return true;
            }
            if (item.getItemId() == R.id.action_action_names) {
                openHelp(helpActivity.MODE_NAMES);
                return true;
            }
            return false;
        });
    }

    // 打开帮助页：0 为代码说明，1 为中文操作名
    private void openHelp(int mode) {
        startActivity(new Intent(this, helpActivity.class)
                .putExtra(helpActivity.EXTRA_MODE, mode));
    }

    // 显示悬浮窗：使用无障碍悬浮窗类型，只需无障碍服务在线
    private void enableOverlay() {
        myAccessibilityService service = myAccessibilityService.getInstance();
        if (!accessibilityPermission.canUse() || service == null) {
            toast(R.string.tip_need_service);
            refreshOverlayState();
            openAccessibilitySettings();
            return;
        }
        if (!overlayRecorder.show(service)) {
            // 失败原因已由悬浮窗内部提示
            refreshOverlayState();
            return;
        }
        refreshOverlayState();
    }

    // 同步悬浮窗开关与可用状态
    private void refreshOverlayState() {
        syncingOverlay = true;
        binding.switchOverlay.setChecked(overlayRecorder.isShown());
        syncingOverlay = false;
        binding.switchOverlay.setEnabled(!executor.isRunning());
    }

    // ==================== 状态刷新 ====================

    // 刷新脚本框：录制中显示实时预览，否则显示已保存的脚本摘要
    private void refreshScriptSummary() {
        if (recorder.isRecording() && recorder.size() > 0) {
            String preview = script.toText(recorder.getSteps()).trim();
            binding.tvScriptPreview.setText(getString(R.string.script_recording_summary,
                    recorder.size(), preview));
            return;
        }
        binding.tvCurrentScriptName.setText(getString(R.string.current_script_title, scriptStore.currentScriptName(this)));
        String text = scriptStore.load(this).trim();
        if (text.isEmpty()) {
            binding.tvScriptPreview.setText(R.string.script_empty_summary);
            return;
        }
        int lines = text.split("\n").length;
        binding.tvScriptPreview.setText(getString(R.string.script_summary, lines, text));
    }

    // 打开独立的脚本编辑界面
    private void openScriptEditor(int target) {
        startActivity(new Intent(this, scriptActivity.class)
                .putExtra(scriptActivity.EXTRA_TARGET, target));
    }

    // 打开指定库脚本的编辑界面
    private void openScriptEditor(String scriptName) {
        startActivity(new Intent(this, scriptActivity.class)
                .putExtra(scriptActivity.EXTRA_SCRIPT_NAME, scriptName));
    }

    // 刷新服务在线状态与屏幕尺寸
    private void refreshServiceState() {
        myAccessibilityService service = myAccessibilityService.getInstance();
        boolean ready = service != null;
        binding.tvServiceState.setText(ready ? R.string.service_state_on : R.string.service_state_off);
        binding.btnService.setText(ready ? R.string.service_settings : R.string.service_open);
        if (ready) {
            int[] screen = currentScreen();
            binding.tvScreenInfo.setText(getString(R.string.screen_info, screen[0], screen[1]));
        } else {
            binding.tvScreenInfo.setText(R.string.screen_unknown);
        }
    }

    // 刷新录制步骤列表与步数统计
    private void refreshSteps() {
        List<stepText.row> rows = stepText.flatten(recorder.getSteps());
        stepsAdapter.submit(rows);
        renderedCount = recorder.size();
        int actions = 0;
        for (stepText.row row : rows) {
            if (row.index > 0) {
                actions++;
            }
        }
        binding.tvStepCount.setText(getString(R.string.step_count, actions));
        binding.tvStepsEmpty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // 刷新各按钮的可用状态与文字
    private void updateButtons() {
        boolean running = executor.isRunning();
        boolean recording = recorder.isRecording();
        boolean recordingUnlock = recording && recordTarget == TARGET_UNLOCK;
        // 录制解锁脚本期间主录制按钮不可用，避免两处录制目标混淆
        binding.btnRecord.setEnabled(!running && !recordingUnlock);
        binding.btnRecord.setText(recording && !recordingUnlock
                ? R.string.record_stop : R.string.record_start);
        // 运行中按钮保持可用，用于停止
        binding.btnRun.setEnabled(running || !recording);
        binding.btnRun.setText(running ? R.string.run_stop : R.string.run_start);

        boolean editable = !running && !recording;
        binding.btnGenerate.setEnabled(editable);
        binding.btnUndo.setEnabled(editable);
        binding.btnClearSteps.setEnabled(editable);
        binding.btnRecordUnlock.setEnabled(!running && !(recording && !recordingUnlock));
        binding.btnRecordUnlock.setText(recordingUnlock
                ? R.string.unlock_record_stop : R.string.unlock_record_start);
        // 解锁脚本测试运行：运行中可点击停止，未录制且无内容时禁用
        binding.btnRunUnlock.setEnabled(running || (!recording
                && !scriptStore.loadUnlock(this).trim().isEmpty()));
        binding.btnRunUnlock.setText(running ? R.string.run_stop : R.string.unlock_test_run);
        binding.btnRecordNew.setEnabled(!running && !recording);
        refreshOverlayState();
    }

    // 重新开始轮询录制状态
    private void syncRecordPolling() {
        uiHandler.removeCallbacks(stepsPoller);
        uiHandler.postDelayed(stepsPoller, 600);
    }

    // ==================== 录制与运行 ====================

    // 开始或停止录制主脚本：默认录制到当前选中脚本，非空脚本覆盖前需确认
    private void toggleRecord() {
        if (executor.isRunning()) {
            toast(R.string.tip_running);
            return;
        }
        if (recorder.isRecording()) {
            recorder.stop();
            toast(R.string.record_stopped);
            syncRecordPolling();
            refreshSteps();
            updateButtons();
            return;
        }
        startMainRecordWithCheck(scriptStore.currentScriptName(this));
    }

    // 指定脚本录制前检查是否覆盖已有内容，非空时弹确认框
    private void startMainRecordWithCheck(String targetName) {
        String existing = scriptStore.loadScript(this, targetName).trim();
        if (existing.isEmpty()) {
            beginMainRecord(targetName);
            return;
        }
        int lines = existing.split("\n").length;
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.script_record_overwrite_title)
                .setMessage(getString(R.string.script_record_overwrite_msg, targetName, lines))
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_confirm, (d, which) -> beginMainRecord(targetName))
                .show();
    }

    // 开始录制主脚本并把结果写入指定脚本名
    private void beginMainRecord(String targetName) {
        if (!prepareRecording()) {
            return;
        }
        scriptStore.setCurrentScriptName(this, targetName);
        recordTarget = TARGET_MAIN;
        recordTargetName = targetName;
        recorder.start();
        toast(R.string.record_started);
        syncRecordPolling();
        refreshSteps();
        refreshScriptSummary();
        refreshScriptList();
        updateButtons();
    }

    // 录制解锁脚本：录制方式与主脚本一致，结束后写入解锁脚本
    private void toggleUnlockRecord() {
        if (executor.isRunning()) {
            toast(R.string.tip_running);
            return;
        }
        if (recorder.isRecording()) {
            recorder.stop();
            toast(R.string.record_stopped);
        } else {
            if (!prepareRecording()) {
                return;
            }
            recordTarget = TARGET_UNLOCK;
            recorder.start();
            toast(R.string.unlock_record_started);
            // 开始录制解锁脚本后自动锁屏并点亮到锁屏界面，直接在锁屏上操作即可录制
            lockScreenForRecording();
        }
        syncRecordPolling();
        refreshSteps();
        updateButtons();
    }

    // 录制前的准备：确认无障碍服务在线，录制依赖悬浮窗的全屏代理层，未显示时自动打开
    private boolean prepareRecording() {
        myAccessibilityService service = myAccessibilityService.getInstance();
        if (!accessibilityPermission.canUse() || service == null) {
            toast(R.string.tip_need_service);
            openAccessibilitySettings();
            return false;
        }
        if (!overlayRecorder.isShown()) {
            if (!overlayRecorder.show(service)) {
                // 失败原因已由悬浮窗内部提示
                refreshOverlayState();
                return false;
            }
        }
        return true;
    }

    // 自动锁屏并点亮到锁屏界面，方便直接录制解锁操作
    private void lockScreenForRecording() {
        myAccessibilityService service = myAccessibilityService.getInstance();
        if (service == null) {
            return;
        }
        service.Lock();
        waitLockedAndWake(LOCK_CHECK_TRIES);
    }

    // 等系统真正进入锁屏后再点亮屏幕，避免锁屏未完成时提前点亮
    private void waitLockedAndWake(int triesLeft) {
        uiHandler.postDelayed(() -> {
            KeyguardManager keyguard = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            boolean locked = keyguard != null && keyguard.isKeyguardLocked();
            if (locked || triesLeft <= 1) {
                wakeScreen();
            } else {
                waitLockedAndWake(triesLeft - 1);
            }
        }, LOCK_CHECK_INTERVAL_MS);
    }

    // 点亮屏幕：短暂持有唤醒锁把屏幕唤醒，之后按系统超时正常息屏
    private void wakeScreen() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm == null) {
            return;
        }
        try {
            PowerManager.WakeLock wakeLock = pm.newWakeLock(
                    PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.SCREEN_BRIGHT_WAKE_LOCK,
                    "AndroidRobot:record");
            wakeLock.acquire(WAKE_LOCK_HOLD_MS * 2);
            uiHandler.postDelayed(() -> {
                try {
                    wakeLock.release();
                } catch (Exception e) {
                    Log.d("AE", "录制唤醒锁释放失败: " + e);
                }
            }, WAKE_LOCK_HOLD_MS);
        } catch (Exception e) {
            Log.d("AE", "录制时点亮屏幕失败: " + e);
        }
    }

    // 运行或停止主脚本
    private void toggleRun() {
        if (executor.isRunning()) {
            executor.stop();
            return;
        }
        if (recorder.isRecording()) {
            toast(R.string.tip_recording_running);
            return;
        }
        if (!accessibilityPermission.canUse()) {
            toast(R.string.tip_need_service);
            openAccessibilitySettings();
            return;
        }
        List<commend> steps;
        try {
            steps = script.toSteps(scriptStore.load(this));
        } catch (IllegalArgumentException e) {
            toast(getString(R.string.tip_script_error, e.getMessage()));
            return;
        }
        if (steps.isEmpty()) {
            toast(R.string.tip_script_empty);
            return;
        }
        // 运行期间在悬浮窗实时显示当前操作，未显示时自动打开
        if (!overlayRecorder.isShown()) {
            overlayRecorder.show(myAccessibilityService.getInstance());
        }
        executor.start(steps, runListener);
        updateButtons();
    }

    // 手动把已录制步骤生成当前脚本
    private void generateScriptFromSteps() {
        if (recorder.size() == 0) {
            toast(R.string.tip_no_steps);
            return;
        }
        String target = recordTargetName.isEmpty() ? scriptStore.currentScriptName(this) : recordTargetName;
        scriptStore.saveScript(this, target, script.toText(recorder.getSteps()));
        scriptStore.setCurrentScriptName(this, target);
        refreshScriptSummary();
        refreshScriptList();
        selectScriptTab();
        toast(R.string.generated);
    }

    // 录制结束后按录制目标保存：主脚本（指定脚本名）或解锁脚本
    private void saveRecordedSteps() {
        int target = recordTarget;
        String mainName = recordTargetName.isEmpty() ? scriptStore.currentScriptName(this) : recordTargetName;
        recordTarget = TARGET_MAIN;
        recordTargetName = "";
        if (recorder.size() == 0) {
            return;
        }
        String text = script.toText(recorder.getSteps());
        if (target == TARGET_UNLOCK) {
            scriptStore.saveUnlock(this, text);
            refreshUnlockSummary();
            toast(R.string.unlock_generated);
        } else {
            scriptStore.saveScript(this, mainName, text);
            scriptStore.setCurrentScriptName(this, mainName);
            refreshScriptSummary();
            refreshScriptList();
            selectScriptTab();
            toast(R.string.generated);
        }
    }

    // 切回脚本页
    private void selectScriptTab() {
        TabLayout.Tab scriptTab = binding.tabs.getTabAt(0);
        if (scriptTab != null) {
            scriptTab.select();
        }
    }

    // 撤销最后一步
    private void undoStep() {
        if (recorder.removeLast() == null) {
            toast(R.string.tip_no_steps);
            return;
        }
        refreshSteps();
    }

    // 清空全部已录制步骤
    private void clearSteps() {
        recorder.clear();
        refreshSteps();
    }

    // ==================== 多脚本库管理 ====================

    // 刷新脚本库列表、脚本数量与空提示
    private void refreshScriptList() {
        List<String> names = scriptStore.listScriptNames(this);
        String current = scriptStore.currentScriptName(this);
        List<scriptAdapter.item> rows = new ArrayList<>();
        for (String name : names) {
            String content = scriptStore.loadScript(this, name).trim();
            int lines = content.isEmpty() ? 0 : content.split("\n").length;
            rows.add(new scriptAdapter.item(name, lines, name.equals(current),
                    scriptStore.lastModified(this, name)));
        }
        scriptsAdapter.submit(rows);
        binding.tvScriptCount.setText(getString(R.string.script_list_count, names.size()));
        binding.tvScriptListEmpty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // 某个脚本的操作菜单：重命名、复制、导出、录制到此脚本、删除
    private void showScriptActions(String name) {
        CharSequence[] options = {
                getString(R.string.script_menu_rename),
                getString(R.string.script_menu_copy),
                getString(R.string.script_menu_export),
                getString(R.string.script_menu_record),
                getString(R.string.script_menu_delete)};
        new MaterialAlertDialogBuilder(this)
                .setTitle(name)
                .setItems(options, (dialog, which) -> {
                    dialog.dismiss();
                    switch (which) {
                        case 0:
                            promptRenameScript(name);
                            break;
                        case 1:
                            copyScriptWithUniqueName(name);
                            break;
                        case 2:
                            startExportScript(name);
                            break;
                        case 3:
                            recordIntoExistingScript(name);
                            break;
                        case 4:
                            confirmDeleteScript(name);
                            break;
                        default:
                            break;
                    }
                })
                .show();
    }

    // 弹出新建脚本对话框，确认名称后创建空脚本并设为当前
    private void promptCreateScript() {
        String suggestion = scriptStore.uniqueName(this, getString(R.string.default_script_name));
        showNameDialog(R.string.new_script_title, suggestion, raw -> {
            String error = validateScriptName(raw, null);
            if (error != null) {
                toast(error);
                return false;
            }
            String name = scriptStore.normalizeName(raw);
            scriptStore.saveScript(this, name, "");
            scriptStore.setCurrentScriptName(this, name);
            refreshScriptSummary();
            refreshScriptList();
            updateButtons();
            toast(getString(R.string.script_created, name));
            return true;
        });
    }

    // 「录制为新脚本」：输入名称创建新脚本后直接开始录制到该脚本
    private void promptRecordNewScript() {
        if (executor.isRunning()) {
            toast(R.string.tip_running);
            return;
        }
        if (recorder.isRecording()) {
            toast(R.string.tip_recording_running);
            return;
        }
        String suggestion = scriptStore.uniqueName(this, getString(R.string.default_script_name));
        showNameDialog(R.string.action_record_new, suggestion, raw -> {
            String error = validateScriptName(raw, null);
            if (error != null) {
                toast(error);
                return false;
            }
            String name = scriptStore.normalizeName(raw);
            scriptStore.saveScript(this, name, "");
            scriptStore.setCurrentScriptName(this, name);
            refreshScriptSummary();
            refreshScriptList();
            beginMainRecord(name);
            return true;
        });
    }

    // 重命名脚本：同步修改当前脚本记录与定时任务中的引用
    private void promptRenameScript(String oldName) {
        if (recorder.isRecording()) {
            toast(R.string.tip_recording_running);
            return;
        }
        showNameDialog(R.string.rename_script_title, oldName, raw -> {
            String error = validateScriptName(raw, oldName);
            if (error != null) {
                toast(error);
                return false;
            }
            String newName = scriptStore.normalizeName(raw);
            if (!scriptStore.renameScript(this, oldName, newName)) {
                toast(R.string.script_name_exists);
                return false;
            }
            List<timerTask> tasks = timerStore.load(this);
            boolean changed = false;
            for (timerTask task : tasks) {
                if (task.scriptName != null && task.scriptName.equalsIgnoreCase(oldName)) {
                    task.scriptName = newName;
                    changed = true;
                }
            }
            if (changed) {
                timerStore.save(this, tasks);
            }
            refreshScriptSummary();
            refreshScriptList();
            refreshTimers();
            updateButtons();
            toast(getString(R.string.script_renamed, newName));
            return true;
        });
    }

    // 复制脚本为自动生成的副本名称
    private void copyScriptWithUniqueName(String sourceName) {
        String newName = scriptStore.uniqueName(this, sourceName + getString(R.string.copy_suffix));
        if (scriptStore.copyScript(this, sourceName, newName)) {
            refreshScriptList();
            toast(getString(R.string.script_copied, newName));
        } else {
            toast(R.string.script_name_exists);
        }
    }

    // 删除脚本前确认；若有定时任务引用该脚本，提示删除后改为跟随当前脚本
    private void confirmDeleteScript(String name) {
        if (recorder.isRecording()) {
            toast(R.string.tip_recording_running);
            return;
        }
        int refCount = 0;
        List<timerTask> tasks = timerStore.load(this);
        for (timerTask task : tasks) {
            if (task.scriptName != null && task.scriptName.equalsIgnoreCase(name)) {
                refCount++;
            }
        }
        String message = refCount > 0
                ? getString(R.string.script_delete_with_timers, name, refCount)
                : getString(R.string.script_delete_confirm, name);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.script_delete_title)
                .setMessage(message)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_confirm, (d, which) -> {
                    scriptStore.deleteScript(this, name);
                    List<timerTask> latest = timerStore.load(this);
                    boolean changed = false;
                    for (timerTask task : latest) {
                        if (task.scriptName != null && task.scriptName.equalsIgnoreCase(name)) {
                            task.scriptName = "";
                            changed = true;
                        }
                    }
                    if (changed) {
                        timerStore.save(this, latest);
                    }
                    refreshScriptSummary();
                    refreshScriptList();
                    refreshTimers();
                    updateButtons();
                    toast(getString(R.string.script_deleted, name));
                })
                .show();
    }

    // 录制到库中已有脚本：走覆盖确认流程
    private void recordIntoExistingScript(String name) {
        if (executor.isRunning()) {
            toast(R.string.tip_running);
            return;
        }
        if (recorder.isRecording()) {
            toast(R.string.tip_recording_running);
            return;
        }
        startMainRecordWithCheck(name);
    }

    // 校验脚本名称：不能为空或保留名，不能与现有脚本重名；excludeName 为排除检查的旧名
    private String validateScriptName(String raw, String excludeName) {
        String name = scriptStore.normalizeName(raw);
        if (scriptStore.isReservedName(name)) {
            return getString(R.string.script_name_invalid);
        }
        if ((excludeName == null || !name.equalsIgnoreCase(excludeName))
                && scriptStore.existsScriptName(this, name)) {
            return getString(R.string.script_name_exists);
        }
        return null;
    }

    // 通用脚本名称输入对话框：回调返回 true 才关闭对话框，校验失败保留输入继续修改
    private void showNameDialog(int titleRes, String initial, NameConfirm confirm) {
        final EditText edit = new EditText(this);
        edit.setSingleLine(true);
        edit.setHint(R.string.script_name_hint);
        edit.setText(initial);
        edit.setSelection(0, initial.length());
        FrameLayout container = new FrameLayout(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        int margin = (int) (24 * getResources().getDisplayMetrics().density);
        lp.setMargins(margin, 0, margin, 0);
        container.addView(edit, lp);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(titleRes)
                .setView(container)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_confirm, null)
                .create();
        dialog.setOnShowListener(d -> {
            // 接管确定按钮，校验不通过时不关闭输入框
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (confirm.onConfirm(edit.getText().toString())) {
                    dialog.dismiss();
                }
            });
        });
        dialog.show();
    }

    // 从外部文件导入脚本内容，以原文件名（去后缀）存入脚本库并设为当前
    private void importScriptFromUri(Uri uri) {
        String text;
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) {
                toast(getString(R.string.tip_import_read_failed, "null stream"));
                return;
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int count;
            while ((count = input.read(chunk)) != -1) {
                buffer.write(chunk, 0, count);
                if (buffer.size() > MAX_IMPORT_BYTES) {
                    toast(R.string.tip_import_too_large);
                    return;
                }
            }
            text = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            toast(getString(R.string.tip_import_read_failed, String.valueOf(e.getMessage())));
            return;
        }
        String stem = scriptStore.normalizeName(displayNameOf(uri));
        String name = scriptStore.uniqueName(this, stem);
        scriptStore.saveScript(this, name, text);
        scriptStore.setCurrentScriptName(this, name);
        refreshScriptSummary();
        refreshScriptList();
        updateButtons();
        toast(getString(R.string.script_imported, name));
    }

    // 查询 URI 对应的显示文件名，查询失败时返回空字符串
    private String displayNameOf(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    String value = cursor.getString(index);
                    return value == null ? "" : value;
                }
            }
        } catch (Exception e) {
            Log.d("AE", "读取导入文件名失败: " + e);
        }
        return "";
    }

    // 导出指定脚本为 .art 文件
    private void startExportScript(String name) {
        pendingExportName = name;
        exportScriptLauncher.launch(scriptStore.toFileName(name));
    }

    // 把待导出脚本写入用户选择的保存位置
    private void exportScriptToUri(Uri uri) {
        try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
            if (output == null) {
                toast(getString(R.string.script_export_failed, "null stream"));
                return;
            }
            String text = scriptStore.loadScript(this, pendingExportName);
            output.write(text.getBytes(StandardCharsets.UTF_8));
            output.flush();
        } catch (Exception e) {
            toast(getString(R.string.script_export_failed, String.valueOf(e.getMessage())));
            return;
        }
        toast(R.string.export_done);
    }

    // 名称确认回调，返回 true 表示可以关闭对话框
    private interface NameConfirm {
        boolean onConfirm(String rawName);
    }

    // 脚本选择回调
    private interface ScriptPick {
        void onPicked(String scriptName);
    }

    // ==================== 定时任务与解锁脚本 ====================

    // 绑定定时页的解锁脚本与新增任务按钮
    private void setupTimerActions() {
        binding.btnRecordUnlock.setOnClickListener(v -> toggleUnlockRecord());
        binding.btnEditUnlock.setOnClickListener(v -> openScriptEditor(TARGET_UNLOCK));
        binding.btnClearUnlock.setOnClickListener(v -> clearUnlockScript());
        binding.btnRunUnlock.setOnClickListener(v -> toggleUnlockTest());
        binding.btnAddTimer.setOnClickListener(v -> pickTimerTime());
    }

    // 测试运行解锁脚本：直接在当前界面执行解锁脚本，用于验证解锁步骤；运行中再点一次停止
    private void toggleUnlockTest() {
        if (executor.isRunning()) {
            executor.stop();
            updateButtons();
            return;
        }
        if (recorder.isRecording()) {
            toast(R.string.tip_recording_running);
            return;
        }
        if (!accessibilityPermission.canUse()) {
            toast(R.string.tip_need_service);
            openAccessibilitySettings();
            return;
        }
        List<commend> steps;
        try {
            steps = script.toSteps(scriptStore.loadUnlock(this));
        } catch (IllegalArgumentException e) {
            toast(getString(R.string.tip_script_error, e.getMessage()));
            return;
        }
        if (steps.isEmpty()) {
            toast(R.string.unlock_test_empty);
            return;
        }
        if (!overlayRecorder.isShown() && myAccessibilityService.getInstance() != null) {
            overlayRecorder.show(myAccessibilityService.getInstance());
        }
        executor.start(steps, runListener);
        updateButtons();
    }

    // 刷新解锁脚本摘要
    private void refreshUnlockSummary() {
        String text = scriptStore.loadUnlock(this).trim();
        if (text.isEmpty()) {
            binding.tvUnlockSummary.setText(R.string.unlock_empty_summary);
            return;
        }
        int lines = text.split("\n").length;
        binding.tvUnlockSummary.setText(getString(R.string.script_summary, lines, text));
    }

    // 清空解锁脚本
    private void clearUnlockScript() {
        scriptStore.saveUnlock(this, "");
        refreshUnlockSummary();
        toast(R.string.unlock_cleared);
    }

    // 先选触发时间，再选重复方式与运行脚本
    private void pickTimerTime() {
        Calendar now = Calendar.getInstance();
        MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(now.get(Calendar.HOUR_OF_DAY))
                .setMinute(now.get(Calendar.MINUTE))
                .setTitleText(R.string.timer_pick_time)
                .build();
        picker.addOnPositiveButtonClickListener(v ->
                pickRepeatMode(picker.getHour(), picker.getMinute()));
        picker.show(getSupportFragmentManager(), "timer");
    }

    // 选择重复方式，选项顺序与 timerTask 的重复常量一致；选完进入运行脚本选择
    private void pickRepeatMode(int hour, int minute) {
        CharSequence[] modes = {
                getString(R.string.timer_repeat_once),
                getString(R.string.timer_repeat_daily),
                getString(R.string.timer_repeat_workday)};
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.timer_repeat_title)
                .setItems(modes, (dialog, which) -> {
                    dialog.dismiss();
                    pickScriptForTimer("", scriptName -> addTimer(hour, minute, which, scriptName));
                })
                .show();
    }

    // 弹出运行脚本选择：首项为跟随当前脚本，后面列出脚本库全部脚本
    private void pickScriptForTimer(String currentScript, ScriptPick pick) {
        String currentName = scriptStore.currentScriptName(this);
        List<String> names = scriptStore.listScriptNames(this);
        List<String> values = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        values.add("");
        labels.add(getString(R.string.timer_script_follow, currentName));
        for (String name : names) {
            values.add(name);
            labels.add(name);
        }
        String selected = currentScript == null ? "" : currentScript.trim();
        if (!selected.isEmpty()) {
            boolean exists = false;
            for (String name : names) {
                if (name.equalsIgnoreCase(selected)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                values.add(selected);
                labels.add(getString(R.string.timer_script_missing_item, selected));
            }
        }
        CharSequence[] items = new CharSequence[labels.size()];
        for (int i = 0; i < labels.size(); i++) {
            String label = labels.get(i);
            boolean isCurrent = values.get(i).equalsIgnoreCase(selected);
            items[i] = isCurrent ? "✓ " + label : label;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.timer_script_picker_title)
                .setItems(items, (dialog, which) -> {
                    dialog.dismiss();
                    pick.onPicked(values.get(which));
                })
                .show();
    }

    // 点击已有定时任务弹出的编辑菜单：可修改时间、重复方式与运行脚本
    private void showTimerOptions(timerTask task) {
        String scriptLabel = task.scriptName == null || task.scriptName.trim().isEmpty()
                ? getString(R.string.timer_script_follow, scriptStore.currentScriptName(this))
                : task.scriptName;
        CharSequence[] options = {
                getString(R.string.timer_opt_time, task.timeLabel()),
                getString(R.string.timer_opt_repeat, repeatLabelText(task.repeat)),
                getString(R.string.timer_opt_script, scriptLabel),
                getString(R.string.timer_opt_done)};
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.timer_edit_title)
                .setItems(options, (dialog, which) -> {
                    dialog.dismiss();
                    switch (which) {
                        case 0:
                            MaterialTimePicker picker = new MaterialTimePicker.Builder()
                                    .setTimeFormat(TimeFormat.CLOCK_24H)
                                    .setHour(task.hour)
                                    .setMinute(task.minute)
                                    .setTitleText(R.string.timer_pick_time)
                                    .build();
                            picker.addOnPositiveButtonClickListener(v -> {
                                task.hour = picker.getHour();
                                task.minute = picker.getMinute();
                                saveTimerUpdate(task);
                                showTimerOptions(task);
                            });
                            picker.show(getSupportFragmentManager(), "timer_edit_time");
                            break;
                        case 1:
                            CharSequence[] modes = {
                                    getString(R.string.timer_repeat_once),
                                    getString(R.string.timer_repeat_daily),
                                    getString(R.string.timer_repeat_workday)};
                            new MaterialAlertDialogBuilder(this)
                                    .setTitle(R.string.timer_repeat_title)
                                    .setItems(modes, (d, repeatIndex) -> {
                                        d.dismiss();
                                        task.repeat = repeatIndex;
                                        saveTimerUpdate(task);
                                        showTimerOptions(task);
                                    })
                                    .show();
                            break;
                        case 2:
                            pickScriptForTimer(task.scriptName, picked -> {
                                task.scriptName = picked;
                                saveTimerUpdate(task);
                                showTimerOptions(task);
                            });
                            break;
                        default:
                            break;
                    }
                })
                .show();
    }

    // 保存单个任务的修改并重新注册闹钟
    private void saveTimerUpdate(timerTask task) {
        List<timerTask> tasks = timerStore.load(this);
        for (int i = 0; i < tasks.size(); i++) {
            if (tasks.get(i).id == task.id) {
                tasks.set(i, task);
            }
        }
        timerStore.save(this, tasks);
        timerScheduler.schedule(this, task);
        refreshTimers();
    }

    // 重复方式对应的显示文字
    private String repeatLabelText(int repeat) {
        if (repeat == timerTask.REPEAT_DAILY) {
            return getString(R.string.timer_repeat_daily);
        }
        if (repeat == timerTask.REPEAT_WORKDAY) {
            return getString(R.string.timer_repeat_workday);
        }
        return getString(R.string.timer_repeat_once);
    }

    // 新增任务并注册闹钟；未获得精确闹钟权限时引导授权
    private void addTimer(int hour, int minute, int repeat, String scriptName) {
        List<timerTask> tasks = timerStore.load(this);
        timerTask task = new timerTask(timerStore.nextId(tasks), hour, minute, repeat, true, scriptName);
        tasks.add(task);
        timerStore.save(this, tasks);
        if (!timerScheduler.canScheduleExact(this)) {
            toast(R.string.timer_need_exact_alarm);
            try {
                startActivity(timerScheduler.requestExactPermissionIntent(this));
            } catch (Exception e) {
                toast(getString(R.string.tip_open_settings_failed, String.valueOf(e.getMessage())));
            }
        }
        timerScheduler.schedule(this, task);
        refreshTimers();
        toast(R.string.timer_added);
    }

    // 刷新定时任务列表与空提示
    private void refreshTimers() {
        List<timerTask> tasks = timerStore.load(this);
        timersAdapter.submit(tasks);
        binding.tvTimersEmpty.setVisibility(tasks.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // ==================== 辅助方法 ====================

    // 当前屏幕尺寸，服务未连接时用兜底尺寸
    private int[] currentScreen() {
        myAccessibilityService service = myAccessibilityService.getInstance();
        if (service != null) {
            int[] screen = service.getScreen();
            if (screen != null && screen.length == 2 && screen[0] > 0 && screen[1] > 0) {
                return screen;
            }
        }
        return new int[]{FALLBACK_WIDTH, FALLBACK_HEIGHT};
    }

    // 跳转系统无障碍设置页
    private void openAccessibilitySettings() {
        try {
            startActivity(accessibilityPermission.requestIntent());
            toast(R.string.tip_need_service_open);
        } catch (Exception e) {
            toast(getString(R.string.tip_open_settings_failed, String.valueOf(e.getMessage())));
        }
    }

    // 按资源 id 弹出短提示
    private void toast(int resId) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show();
    }

    // 按文本弹出短提示
    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
