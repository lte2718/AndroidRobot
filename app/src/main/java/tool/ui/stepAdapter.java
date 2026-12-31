package tool.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.lte.androidrobot.R;

import java.util.ArrayList;
import java.util.List;

import tool.script.stepText;

/**
 * 录制步骤列表：按缩进层级展示行为树
 */
public class stepAdapter extends RecyclerView.Adapter<stepAdapter.holder> {
    private final List<stepText.row> rows = new ArrayList<>();

    // 替换全部数据并刷新
    public void submit(List<stepText.row> data) {
        rows.clear();
        if (data != null) {
            rows.addAll(data);
        }
        notifyDataSetChanged();
    }

    // 创建一行步骤的视图
    @NonNull
    @Override
    public holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_step, parent, false);
        return new holder(view);
    }

    // 填充序号、描述与缩进层级
    @Override
    public void onBindViewHolder(@NonNull holder h, int position) {
        stepText.row row = rows.get(position);
        h.tvIndex.setText(row.index > 0 ? String.valueOf(row.index) : "");
        h.tvDesc.setText(row.text);
        // 按层级缩进，逻辑结束括号淡化显示
        float density = h.itemView.getResources().getDisplayMetrics().density;
        h.itemView.setPaddingRelative(
                (int) ((12 + row.depth * 16) * density),
                (int) (6 * density),
                (int) (12 * density),
                (int) (6 * density));
        h.tvDesc.setAlpha(row.closing ? 0.5f : 1f);
    }

    // 列表总行数
    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class holder extends RecyclerView.ViewHolder {
        final TextView tvIndex;
        final TextView tvDesc;

        // 绑定一行步骤的控件
        holder(@NonNull View itemView) {
            super(itemView);
            tvIndex = itemView.findViewById(R.id.tvStepIndex);
            tvDesc = itemView.findViewById(R.id.tvStepDesc);
        }
    }
}
