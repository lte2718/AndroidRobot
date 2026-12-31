package com.lte.androidrobot;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.lte.androidrobot.databinding.ActivityScriptBinding;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import tool.commend.commend;
import tool.script.script;
import tool.script.scriptStore;
import tool.service.myAccessibilityService;

// 独立的脚本编辑界面：全屏编辑、快捷插入、导入导出；可编辑主脚本或解锁脚本
public class scriptActivity extends AppCompatActivity {
    // 编辑目标：主脚本（当前脚本）或解锁脚本
    public static final String EXTRA_TARGET = "target";
    // 指定脚本库中某个脚本名进行编辑（不含 .art 后缀），优先级高于 EXTRA_TARGET
    public static final String EXTRA_SCRIPT_NAME = "script_name";
    public static final int TARGET_MAIN = 0;
    public static final int TARGET_UNLOCK = 1;
    // 换行符，避免脚本片段依赖转义写法
    private static final char NL = (char) 10;
    // 服务未连接时插入模板使用的兜底屏幕尺寸
    private static final int FALLBACK_WIDTH = 1080;
    private static final int FALLBACK_HEIGHT = 2340;
    // 导入文件大小上限，避免超大文件卡顿
    private static final int MAX_IMPORT_BYTES = 1024 * 1024;

    private ActivityScriptBinding binding;
    private int target = TARGET_MAIN;
    // 正在编辑的库脚本名（不含后缀）；为空表示按 target 编辑
    private String scriptName = "";

    // 从文件导入脚本
    private final ActivityResultLauncher<String[]> importLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    importScript(uri);
                }
            });
    // 导出脚本到文件；用二进制类型避免系统把 .art 改成 .art.txt
    private final ActivityResultLauncher<String> exportLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/octet-stream"), uri -> {
                if (uri != null) {
                    exportScript(uri);
                }
            });

    // 初始化界面，按编辑目标设置标题并载入脚本内容
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityScriptBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        setupHelpMenu();

        target = getIntent() == null ? TARGET_MAIN
                : getIntent().getIntExtra(EXTRA_TARGET, TARGET_MAIN);
        scriptName = getIntent() == null ? ""
                : scriptStore.normalizeName(getIntent().getStringExtra(EXTRA_SCRIPT_NAME));
        if (!scriptName.isEmpty()) {
            binding.toolbar.setTitle(getString(R.string.script_editor_named, scriptName));
        } else {
            binding.toolbar.setTitle(target == TARGET_UNLOCK
                    ? R.string.unlock_editor_title : R.string.script_editor_title);
        }
        binding.etScript.setText(loadText());

        setupSnippets();
        setupActions();
    }

    // 离开界面时按编辑目标自动保存，避免修改丢失
    @Override
    protected void onPause() {
        // 离开界面时自动保存，避免修改丢失
        if (!scriptName.isEmpty()) {
            scriptStore.saveScript(this, scriptName, text());
        } else if (target == TARGET_UNLOCK) {
            scriptStore.saveUnlock(this, text());
        } else {
            scriptStore.save(this, text());
        }
        super.onPause();
    }

    // 读取当前编辑目标对应的脚本，解锁脚本没有示例内容
    private String loadText() {
        if (!scriptName.isEmpty()) {
            return scriptStore.loadScript(this, scriptName);
        }
        if (target == TARGET_UNLOCK) {
            return scriptStore.loadUnlock(this);
        }
        return scriptStore.exists(this) ? scriptStore.load(this) : getString(R.string.sample_script);
    }

    // ==================== 界面初始化 ====================

    // 绑定快捷插入的片段按钮
    private void setupSnippets() {
        binding.chipClick.setOnClickListener(v -> insertSnippet("click(500.0, 800.0);"));
        binding.chipSlide.setOnClickListener(v -> {
            int[] screen = currentScreen();
            int midX = screen[0] / 2;
            int startY = screen[1] * 7 / 10;
            int endY = screen[1] * 3 / 10;
            insertSnippet(String.format(Locale.US, "slide(%d.0, %d.0, %d.0, %d.0);",
                    midX, startY, midX, endY));
        });
        binding.chipWait.setOnClickListener(v -> insertSnippet("waitTime(1000);"));
        binding.chipApp.setOnClickListener(v -> insertSnippet("startApp(\"com.example.app\");"));
        binding.chipBack.setOnClickListener(v -> insertSnippet("back();"));
        binding.chipHome.setOnClickListener(v -> insertSnippet("home();"));
        binding.chipRecents.setOnClickListener(v -> insertSnippet("recents();"));
        binding.chipFor.setOnClickListener(v -> insertSnippet(
                "for (int i = 0; i < 3; i++) {" + NL + "    " + NL + "}"));
        binding.chipIf.setOnClickListener(v -> {
            int[] screen = currentScreen();
            int endY = screen[1] / 3;
            insertSnippet(String.format(Locale.US,
                    "if (hasText(\"关键字\", getText(0.0, 0.0, %d.0, %d.0), MATCH_EXACT)) {%s    %s}",
                    screen[0], endY, NL, NL));
        });
    }

    // 绑定导入、导出、格式化与清空按钮
    private void setupActions() {
        binding.btnImport.setOnClickListener(v -> importLauncher.launch(new String[]{"*/*"}));
        binding.btnExport.setOnClickListener(v -> exportLauncher.launch(exportFileName()));
        binding.btnFormat.setOnClickListener(v -> formatScript());
        binding.btnClearScript.setOnClickListener(v -> binding.etScript.setText(""));
    }

    // 编辑时随时可查语法与参数说明
    private void setupHelpMenu() {
        binding.toolbar.inflateMenu(R.menu.menu_script);
        binding.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_code_help) {
                startActivity(new Intent(this, helpActivity.class)
                        .putExtra(helpActivity.EXTRA_MODE, helpActivity.MODE_CODE));
                return true;
            }
            return false;
        });
    }

    // ==================== 编辑操作 ====================

    // 导出时使用的文件名，按脚本名导出并带 .art 后缀
    private String exportFileName() {
        if (!scriptName.isEmpty()) {
            return scriptName + ".art";
        }
        return target == TARGET_UNLOCK
                ? "unlock_script.art" : getString(R.string.export_file_name);
    }

    // 取编辑框当前的脚本内容
    private String text() {
        Editable editable = binding.etScript.getText();
        return editable == null ? "" : editable.toString();
    }

    // 在光标处插入脚本片段，自动补齐换行
    private void insertSnippet(String snippet) {
        Editable editable = binding.etScript.getText();
        if (editable == null) {
            return;
        }
        int start = Math.max(binding.etScript.getSelectionStart(), 0);
        int end = Math.max(binding.etScript.getSelectionEnd(), start);
        start = Math.min(start, editable.length());
        end = Math.min(end, editable.length());
        String newline = String.valueOf(NL);
        String insert = snippet;
        if (start > 0 && editable.charAt(start - 1) != NL) {
            insert = newline + insert;
        }
        if (end < editable.length() && editable.charAt(end) != NL) {
            insert = insert + newline;
        }
        editable.replace(start, end, insert);
        binding.etScript.setSelection(start + insert.length());
        binding.etScript.requestFocus();
    }

    // 把脚本文本规范化后写回编辑框
    private void formatScript() {
        try {
            List<commend> steps = script.toSteps(text());
            binding.etScript.setText(script.toText(steps));
            Editable editable = binding.etScript.getText();
            if (editable != null) {
                binding.etScript.setSelection(editable.length());
            }
            toast(R.string.format_done);
        } catch (IllegalArgumentException e) {
            toast(getString(R.string.tip_script_error, e.getMessage()));
        }
    }

    // ==================== 导入导出 ====================

    // 从选中的文件读取脚本内容并写入编辑框
    private void importScript(Uri uri) {
        String text;
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) {
                toast(R.string.import_failed);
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
            toast(getString(R.string.tip_import_failed, String.valueOf(e.getMessage())));
            return;
        }
        binding.etScript.setText(text);
        Editable editable = binding.etScript.getText();
        if (editable != null) {
            binding.etScript.setSelection(editable.length());
        }
        toast(R.string.import_done);
    }

    // 把编辑框内容写入选中的文件
    private void exportScript(Uri uri) {
        try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
            if (output == null) {
                toast(R.string.export_failed);
                return;
            }
            output.write(text().getBytes(StandardCharsets.UTF_8));
            output.flush();
        } catch (Exception e) {
            toast(getString(R.string.tip_export_failed, String.valueOf(e.getMessage())));
            return;
        }
        toast(R.string.export_done);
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

    // 按资源 id 弹出短提示
    private void toast(int resId) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show();
    }

    // 按文本弹出短提示
    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
