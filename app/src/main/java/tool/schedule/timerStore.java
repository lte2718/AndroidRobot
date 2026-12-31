package tool.schedule;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 定时任务持久化：任务列表以 JSON 存入 SharedPreferences，进程被杀或设备重启后仍可恢复。
 */
public class timerStore {
    private static final String PREF_NAME = "timer_tasks";
    private static final String KEY_TASKS = "tasks";
    private static final String FIELD_ID = "id";
    private static final String FIELD_HOUR = "hour";
    private static final String FIELD_MINUTE = "minute";
    private static final String FIELD_REPEAT = "repeat";
    private static final String FIELD_ENABLED = "enabled";
    private static final String FIELD_SCRIPT = "script";

    // 取应用级的偏好存储
    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    // 读取全部任务，内容损坏时返回空列表
    public static List<timerTask> load(Context context) {
        List<timerTask> tasks = new ArrayList<>();
        String text = prefs(context).getString(KEY_TASKS, "[]");
        try {
            JSONArray array = new JSONArray(text);
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                tasks.add(new timerTask(
                        item.optInt(FIELD_ID),
                        item.optInt(FIELD_HOUR),
                        item.optInt(FIELD_MINUTE),
                        item.optInt(FIELD_REPEAT, timerTask.REPEAT_ONCE),
                        item.optBoolean(FIELD_ENABLED, true),
                        item.optString(FIELD_SCRIPT, "")));
            }
        } catch (Exception e) {
            Log.d("AE", "定时任务读取失败: " + e);
        }
        return tasks;
    }

    // 覆盖保存全部任务
    public static void save(Context context, List<timerTask> tasks) {
        JSONArray array = new JSONArray();
        if (tasks != null) {
            for (timerTask task : tasks) {
                try {
                    JSONObject item = new JSONObject();
                    item.put(FIELD_ID, task.id);
                    item.put(FIELD_HOUR, task.hour);
                    item.put(FIELD_MINUTE, task.minute);
                    item.put(FIELD_REPEAT, task.repeat);
                    item.put(FIELD_ENABLED, task.enabled);
                    item.put(FIELD_SCRIPT, task.scriptName == null ? "" : task.scriptName);
                    array.put(item);
                } catch (Exception e) {
                    Log.d("AE", "定时任务序列化失败: " + e);
                }
            }
        }
        prefs(context).edit().putString(KEY_TASKS, array.toString()).apply();
    }

    // 新任务使用的 id：现有最大 id 加一
    public static int nextId(List<timerTask> tasks) {
        int max = 0;
        if (tasks != null) {
            for (timerTask task : tasks) {
                max = Math.max(max, task.id);
            }
        }
        return max + 1;
    }

    // 更新单个任务的启用状态
    public static void setEnabled(Context context, int id, boolean enabled) {
        List<timerTask> tasks = load(context);
        for (timerTask task : tasks) {
            if (task.id == id) {
                task.enabled = enabled;
            }
        }
        save(context, tasks);
    }

    // 删除单个任务
    public static void remove(Context context, int id) {
        List<timerTask> tasks = load(context);
        for (int i = tasks.size() - 1; i >= 0; i--) {
            if (tasks.get(i).id == id) {
                tasks.remove(i);
            }
        }
        save(context, tasks);
    }
}
