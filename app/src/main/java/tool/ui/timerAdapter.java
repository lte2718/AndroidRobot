package tool.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.lte.androidrobot.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import tool.schedule.timerScheduler;
import tool.schedule.timerTask;
import tool.script.scriptStore;

/**
 * 定时任务列表：展示触发时间、重复方式与下一次触发时间，支持启用与删除
 */
public class timerAdapter extends RecyclerView.Adapter<timerAdapter.holder> {
    private static final String NEXT_PATTERN = "MM-dd HH:mm";

    public interface callback {
        // 任务启用状态被切换
        void onToggle(timerTask task, boolean enabled);

        // 任务被删除
        void onDelete(timerTask task);

        // 点击任务进入编辑
        void onEdit(timerTask task);
    }

    private final List<timerTask> tasks = new ArrayList<>();
    private final callback callback;
    private final SimpleDateFormat formatter = new SimpleDateFormat(NEXT_PATTERN, Locale.US);

    // 记录任务操作回调
    public timerAdapter(callback callback) {
        this.callback = callback;
    }

    // 替换全部数据并刷新
    public void submit(List<timerTask> data) {
        tasks.clear();
        if (data != null) {
            tasks.addAll(data);
        }
        notifyDataSetChanged();
    }

    // 创建一行任务的视图
    @NonNull
    @Override
    public holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_timer, parent, false);
        return new holder(view);
    }

    // 填充时间、重复方式、下次触发时间，并绑定启用与删除
    @Override
    public void onBindViewHolder(@NonNull holder h, int position) {
        final timerTask task = tasks.get(position);
        Context context = h.itemView.getContext();
        h.tvTime.setText(task.timeLabel());
        h.tvRepeat.setText(repeatLabel(context, task.repeat));
        h.tvScript.setText(context.getString(R.string.timer_script_label, scriptLabel(context, task)));
        h.tvNext.setText(task.enabled
                ? context.getString(R.string.timer_next,
                formatter.format(new Date(timerScheduler.nextTrigger(task))))
                : context.getString(R.string.timer_disabled));
        // 先清掉监听再设置状态，避免复用时误触发
        h.swEnabled.setOnCheckedChangeListener(null);
        h.swEnabled.setChecked(task.enabled);
        h.swEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> callback.onToggle(task, isChecked));
        h.btnDelete.setOnClickListener(v -> callback.onDelete(task));
        h.itemView.setOnClickListener(v -> callback.onEdit(task));
    }

    // 列表任务总数
    @Override
    public int getItemCount() {
        return tasks.size();
    }

    // 重复方式对应的文字
    private static String repeatLabel(Context context, int repeat) {
        if (repeat == timerTask.REPEAT_DAILY) {
            return context.getString(R.string.timer_repeat_daily);
        }
        if (repeat == timerTask.REPEAT_WORKDAY) {
            return context.getString(R.string.timer_repeat_workday);
        }
        return context.getString(R.string.timer_repeat_once);
    }

    // 任务绑定脚本的显示文本，未指定时显示跟随当前脚本
    private static String scriptLabel(Context context, timerTask task) {
        if (task.scriptName == null || task.scriptName.trim().isEmpty()) {
            return context.getString(R.string.timer_script_follow, scriptStore.currentScriptName(context));
        }
        return task.scriptName;
    }

    static class holder extends RecyclerView.ViewHolder {
        final TextView tvTime;
        final TextView tvRepeat;
        final TextView tvScript;
        final TextView tvNext;
        final MaterialSwitch swEnabled;
        final View btnDelete;

        // 绑定一行任务的控件
        holder(@NonNull View itemView) {
            super(itemView);
            tvTime = itemView.findViewById(R.id.tvTimerTime);
            tvRepeat = itemView.findViewById(R.id.tvTimerRepeat);
            tvScript = itemView.findViewById(R.id.tvTimerScript);
            tvNext = itemView.findViewById(R.id.tvTimerNext);
            swEnabled = itemView.findViewById(R.id.swTimerEnabled);
            btnDelete = itemView.findViewById(R.id.btnTimerDelete);
        }
    }
}
