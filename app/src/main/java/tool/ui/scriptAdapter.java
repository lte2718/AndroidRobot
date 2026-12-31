package tool.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.lte.androidrobot.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 脚本库列表：展示脚本名、行数与修改时间，标记当前脚本，支持点选切换与打开操作菜单
 */
public class scriptAdapter extends RecyclerView.Adapter<scriptAdapter.holder> {
    private static final String TIME_PATTERN = "MM-dd HH:mm";

    // 列表中的一行脚本数据
    public static class item {
        public final String name;
        public final int lines;
        public final boolean current;
        public final long modifiedAt;

        // 构造一行脚本展示数据
        public item(String name, int lines, boolean current, long modifiedAt) {
            this.name = name;
            this.lines = lines;
            this.current = current;
            this.modifiedAt = modifiedAt;
        }
    }

    public interface callback {
        // 点击脚本行，切换为当前脚本
        void onSelect(String name);

        // 点击「操作」按钮，弹出重命名/复制/导出等菜单
        void onAction(String name);
    }

    private final List<item> items = new ArrayList<>();
    private final callback callback;
    private final SimpleDateFormat formatter = new SimpleDateFormat(TIME_PATTERN, Locale.US);

    // 记录列表操作回调
    public scriptAdapter(callback callback) {
        this.callback = callback;
    }

    // 替换全部数据并刷新
    public void submit(List<item> data) {
        items.clear();
        if (data != null) {
            items.addAll(data);
        }
        notifyDataSetChanged();
    }

    // 创建一行脚本的视图
    @NonNull
    @Override
    public holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_script, parent, false);
        return new holder(view);
    }

    // 填充名称、当前标记、行数与时间并绑定点击事件
    @Override
    public void onBindViewHolder(@NonNull holder h, int position) {
        final item data = items.get(position);
        Context context = h.itemView.getContext();
        h.tvName.setText(data.name);
        h.tvName.setTypeface(data.current
                ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
        h.tvCurrentTag.setVisibility(data.current ? View.VISIBLE : View.GONE);
        h.tvMeta.setText(context.getString(R.string.script_item_meta,
                data.lines, data.modifiedAt > 0 ? formatter.format(new Date(data.modifiedAt)) : "-"));
        h.itemView.setOnClickListener(v -> callback.onSelect(data.name));
        h.btnAction.setOnClickListener(v -> callback.onAction(data.name));
    }

    // 列表脚本总数
    @Override
    public int getItemCount() {
        return items.size();
    }

    static class holder extends RecyclerView.ViewHolder {
        final TextView tvName;
        final TextView tvCurrentTag;
        final TextView tvMeta;
        final MaterialButton btnAction;

        // 绑定一行脚本的控件
        holder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvScriptName);
            tvCurrentTag = itemView.findViewById(R.id.tvCurrentTag);
            tvMeta = itemView.findViewById(R.id.tvScriptMeta);
            btnAction = itemView.findViewById(R.id.btnScriptAction);
        }
    }
}
