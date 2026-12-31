package com.lte.androidrobot;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.card.MaterialCardView;
import com.lte.androidrobot.databinding.ActivityHelpBinding;

import tool.help.helpContent;

/**
 * 脚本说明界面：代码模式逐个解释函数参数与作用，中文模式只做操作名与代码写法的对照。
 * 内容数据来自 tool.help.helpContent，两个页面共用一份，避免口径不一致。
 */
public class helpActivity extends AppCompatActivity {
    public static final String EXTRA_MODE = "mode";
    // 代码说明：函数、参数与作用
    public static final int MODE_CODE = 0;
    // 中文操作名：操作名与代码写法对照
    public static final int MODE_NAMES = 1;

    private ActivityHelpBinding binding;

    // 初始化页面，按模式设置标题与引导语并逐条生成卡片
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityHelpBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        boolean codeMode = getIntent().getIntExtra(EXTRA_MODE, MODE_CODE) == MODE_CODE;
        binding.toolbar.setTitle(codeMode ? R.string.help_code_title : R.string.help_names_title);
        binding.tvIntro.setText(codeMode ? R.string.help_code_intro : R.string.help_names_intro);
        for (helpContent.item item : helpContent.items()) {
            binding.content.addView(codeMode ? detailCard(item) : nameCard(item));
        }
    }

    // 代码说明卡片：中文名 + 代码写法 + 参数说明 + 示例
    private MaterialCardView detailCard(helpContent.item item) {
        MaterialCardView card = newCard();
        LinearLayout box = cardBody(card);
        box.addView(title(item.chinese));
        box.addView(code(item.code));
        box.addView(body(item.detail));
        if (item.example != null && item.example.length() > 0) {
            box.addView(label(getString(R.string.help_example)));
            box.addView(codeBlock(item.example));
        }
        return card;
    }

    // 中文操作名卡片：中文名 + 一句话作用 + 代码写法
    private MaterialCardView nameCard(helpContent.item item) {
        MaterialCardView card = newCard();
        LinearLayout box = cardBody(card);
        box.addView(title(item.chinese + "　" + item.summary));
        box.addView(code(item.code));
        return card;
    }

    // ==================== 视图构造 ====================

    // 新建一张带描边的卡片
    private MaterialCardView newCard() {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(10);
        card.setLayoutParams(params);
        card.setRadius(dp(12));
        card.setCardElevation(0);
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(themeColor(com.google.android.material.R.attr.colorOutlineVariant));
        return card;
    }

    // 卡片内部的竖向容器
    private LinearLayout cardBody(MaterialCardView card) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.addView(box);
        return box;
    }

    // 标题文字
    private TextView title(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleSmall);
        return view;
    }

    // 代码写法行：等宽字体，用主色区分普通正文
    private TextView code(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        view.setTypeface(Typeface.MONOSPACE);
        view.setTextColor(themeColor(com.google.android.material.R.attr.colorPrimary));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(4);
        view.setLayoutParams(params);
        return view;
    }

    // 正文文字
    private TextView body(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        view.setLayoutParams(params);
        return view;
    }

    // 次要说明文字
    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        view.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        view.setLayoutParams(params);
        return view;
    }

    // 示例块：等宽字体 + 底色，和正文区分
    private TextView codeBlock(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        view.setTypeface(Typeface.MONOSPACE);
        GradientDrawable background = new GradientDrawable();
        background.setColor(themeColor(com.google.android.material.R.attr.colorSurfaceVariant));
        background.setCornerRadius(dp(8));
        view.setBackground(background);
        view.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(4);
        view.setLayoutParams(params);
        return view;
    }

    // ==================== 辅助方法 ====================

    // dp 转像素
    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // 取主题里的颜色属性，缺失时退回黑色，避免个别机型主题不完整时崩溃
    private int themeColor(int attr) {
        TypedValue value = new TypedValue();
        getTheme().resolveAttribute(attr, value, true);
        return value.data;
    }
}
