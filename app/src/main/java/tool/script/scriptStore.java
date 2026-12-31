package tool.script;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

// 脚本内容存储：默认保存在外置目录（应用专属外部文件目录的 scripts 子目录），
// 外部存储不可用时退回内部目录；普通脚本每个占一个 .art 文件组成脚本库，解锁脚本独立固定文件不进库
public class scriptStore {
    // 外置目录：Android/data/<包名>/files/scripts/robot_script.art
    private static final String DIR_NAME = "scripts";
    private static final String FILE_NAME = "robot_script.art";
    // 解锁脚本：定时任务触发且设备处于锁屏时先执行它
    private static final String UNLOCK_FILE_NAME = "unlock_script.art";
    // 解锁脚本名（不含后缀），为保留名不能用于普通脚本
    public static final String UNLOCK_NAME = "unlock_script";
    // 默认脚本名（不含后缀），与历史主脚本文件名一致
    public static final String DEFAULT_NAME = "robot_script";
    // 脚本名最大长度
    public static final int MAX_NAME_LENGTH = 60;
    // 当前选中脚本的偏好存储
    private static final String PREF_NAME = "script_library";
    private static final String KEY_CURRENT = "current_script";
    // 旧版本使用的后缀，读取时回退兼容，避免老脚本丢失
    private static final String LEGACY_SUFFIX = ".txt";
    private static final String ART_SUFFIX = ".art";

    // 主脚本文件位置
    public static File file(Context context) {
        return file(context, FILE_NAME);
    }

    // 指定文件名对应的脚本位置，外部存储不可用时使用内部目录
    public static File file(Context context, String name) {
        File base = context.getExternalFilesDir(null);
        File dir = base == null ? null : new File(base, DIR_NAME);
        if (dir == null || (!dir.exists() && !dir.mkdirs())) {
            // 外置目录不可用时退回内部目录，避免读写脚本时抛异常
            dir = new File(context.getFilesDir(), DIR_NAME);
            if (!dir.exists() && !dir.mkdirs()) {
                Log.d("AE", "脚本目录创建失败: " + dir);
            }
        }
        return new File(dir, name);
    }

    // 读取当前选中脚本内容，未保存过时返回空字符串
    public static String load(Context context) {
        return loadScript(context, currentScriptName(context));
    }

    // 读取指定文件名的脚本内容，未保存过时返回空字符串；.art 不存在时兼容读取旧的 .txt
    public static String load(Context context, String name) {
        File file = file(context, name);
        if (!file.exists()) {
            File legacy = legacyFile(context, name);
            if (legacy == null || !legacy.exists()) {
                return "";
            }
            file = legacy;
        }
        try (InputStream input = new FileInputStream(file)) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int count;
            while ((count = input.read(chunk)) != -1) {
                buffer.write(chunk, 0, count);
            }
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.d("AE", "脚本读取失败: " + e);
            return "";
        }
    }

    // 是否保存过当前脚本，用于区分“未初始化”和“用户清空”
    public static boolean exists(Context context) {
        return exists(context, toFileName(currentScriptName(context)));
    }

    // 指定文件名的脚本是否已保存过（包含可回退的旧 .txt 文件）
    public static boolean exists(Context context, String name) {
        File legacy = legacyFile(context, name);
        return file(context, name).exists() || (legacy != null && legacy.exists());
    }

    // 对应旧版 .txt 文件名，非 .art 名称时返回 null
    private static File legacyFile(Context context, String name) {
        if (name == null || !name.endsWith(ART_SUFFIX)) {
            return null;
        }
        return file(context, name.substring(0, name.length() - ART_SUFFIX.length()) + LEGACY_SUFFIX);
    }

    // 把脚本内容写入当前选中脚本
    public static void save(Context context, String text) {
        saveScript(context, currentScriptName(context), text);
    }

    // 把脚本内容写入指定文件名
    public static void save(Context context, String name, String text) {
        String content = text == null ? "" : text;
        try (OutputStream output = new FileOutputStream(file(context, name))) {
            output.write(content.getBytes(StandardCharsets.UTF_8));
            output.flush();
        } catch (Exception e) {
            Log.d("AE", "脚本保存失败: " + e);
        }
    }

    // ==================== 多脚本库 ====================

    // 当前选中脚本名（不含 .art 后缀）
    public static String currentScriptName(Context context) {
        String saved = prefs(context).getString(KEY_CURRENT, null);
        List<String> names = listScriptNames(context);
        if (saved != null) {
            for (String name : names) {
                if (name.equalsIgnoreCase(saved)) {
                    return name;
                }
            }
            if (exists(context, toFileName(saved))) {
                return saved;
            }
        }
        // 未设置或对应文件已删除：优先默认脚本，其次库中第一个脚本
        for (String name : names) {
            if (name.equalsIgnoreCase(DEFAULT_NAME)) {
                return name;
            }
        }
        if (!names.isEmpty()) {
            return names.get(0);
        }
        return saved == null ? DEFAULT_NAME : saved;
    }

    // 设置当前选中的脚本名
    public static void setCurrentScriptName(Context context, String name) {
        prefs(context).edit().putString(KEY_CURRENT, name == null ? DEFAULT_NAME : name).apply();
    }

    // 脚本名去掉首尾空白、.art 后缀与文件系统非法字符；结果为空时返回空字符串
    public static String normalizeName(String raw) {
        if (raw == null) {
            return "";
        }
        String name = raw.trim();
        if (name.toLowerCase(Locale.US).endsWith(ART_SUFFIX)) {
            name = name.substring(0, name.length() - ART_SUFFIX.length()).trim();
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '/' || c == '\\' || c == ':' || c == '*' || c == '?' || c == '"'
                    || c == '<' || c == '>' || c == '|' || c < 32) {
                builder.append('_');
            } else {
                builder.append(c);
            }
        }
        String cleaned = builder.toString().replaceAll("^[.\\s]+|[.\\s]+$", "");
        if (cleaned.length() > MAX_NAME_LENGTH) {
            cleaned = cleaned.substring(0, MAX_NAME_LENGTH).trim();
        }
        return cleaned;
    }

    // 脚本名转文件名（带 .art 后缀）
    public static String toFileName(String scriptName) {
        return normalizeName(scriptName) + ART_SUFFIX;
    }

    // 解锁脚本专用名称与空名称不能用作普通脚本名
    public static boolean isReservedName(String name) {
        String normalized = normalizeName(name);
        return normalized.isEmpty() || normalized.equalsIgnoreCase(UNLOCK_NAME);
    }

    // 列出脚本库全部脚本名（不含后缀、不含解锁脚本），按名称忽略大小写排序
    public static List<String> listScriptNames(Context context) {
        TreeMap<String, String> map = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        File sample = file(context, FILE_NAME);
        File dir = sample.getParentFile();
        File[] files = dir == null ? null : dir.listFiles();
        if (files != null) {
            for (File item : files) {
                if (item == null || !item.isFile()) {
                    continue;
                }
                String fn = item.getName();
                String stem = null;
                if (fn.endsWith(ART_SUFFIX)) {
                    stem = fn.substring(0, fn.length() - ART_SUFFIX.length());
                } else if (fn.endsWith(LEGACY_SUFFIX)) {
                    stem = fn.substring(0, fn.length() - LEGACY_SUFFIX.length());
                }
                if (stem != null && !stem.trim().isEmpty() && !isReservedName(stem)) {
                    // 同一名字同时存在 .art 与旧 .txt 时优先保留 .art
                    if (!map.containsKey(stem) || fn.endsWith(ART_SUFFIX)) {
                        map.put(stem, stem);
                    }
                }
            }
        }
        List<String> result = new ArrayList<>(map.values());
        Collections.sort(result, String.CASE_INSENSITIVE_ORDER);
        return result;
    }

    // 判断指定名称的脚本是否已存在（忽略大小写）
    public static boolean existsScriptName(Context context, String scriptName) {
        String target = normalizeName(scriptName);
        for (String name : listScriptNames(context)) {
            if (name.equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    // 取脚本文件的最后修改时间，不存在时返回 0
    public static long lastModified(Context context, String scriptName) {
        File target = file(context, toFileName(scriptName));
        if (target.exists()) {
            return target.lastModified();
        }
        File legacy = legacyFile(context, toFileName(scriptName));
        return legacy != null && legacy.exists() ? legacy.lastModified() : 0;
    }

    // 读取指定脚本内容
    public static String loadScript(Context context, String scriptName) {
        return load(context, toFileName(scriptName));
    }

    // 保存指定脚本内容
    public static void saveScript(Context context, String scriptName, String text) {
        save(context, toFileName(scriptName), text);
    }

    // 生成不冲突的新名称：优先原名称，冲突时追加 (2)、(3) 序号
    public static String uniqueName(Context context, String baseName) {
        String base = normalizeName(baseName);
        if (base.isEmpty()) {
            base = DEFAULT_NAME;
        }
        if (base.equalsIgnoreCase(UNLOCK_NAME)) {
            base = base + "_1";
        }
        String candidate = base;
        int index = 2;
        while (isReservedName(candidate) || existsScriptName(context, candidate)) {
            candidate = base + "(" + index + ")";
            index++;
        }
        return candidate;
    }

    // 重命名脚本：内容写入新文件并删除旧文件；同步更新当前脚本记录
    public static boolean renameScript(Context context, String oldName, String newName) {
        String target = normalizeName(newName);
        if (isReservedName(target) || (existsScriptName(context, target) && !oldName.equalsIgnoreCase(target))) {
            return false;
        }
        String currentBefore = currentScriptName(context);
        String text = loadScript(context, oldName);
        saveScript(context, target, text);
        deleteScriptFiles(context, oldName);
        if (currentBefore.equalsIgnoreCase(oldName)
                || prefs(context).getString(KEY_CURRENT, "").equalsIgnoreCase(oldName)) {
            setCurrentScriptName(context, target);
        }
        return true;
    }

    // 复制脚本为新名称
    public static boolean copyScript(Context context, String sourceName, String newName) {
        String target = normalizeName(newName);
        if (isReservedName(target) || existsScriptName(context, target)) {
            return false;
        }
        saveScript(context, target, loadScript(context, sourceName));
        return true;
    }

    // 删除脚本文件（含旧 .txt）并在删除当前脚本时清除当前记录
    public static void deleteScript(Context context, String scriptName) {
        String current = currentScriptName(context);
        deleteScriptFiles(context, scriptName);
        if (current.equalsIgnoreCase(normalizeName(scriptName))) {
            prefs(context).edit().remove(KEY_CURRENT).apply();
        }
    }

    // 仅删除文件，不改当前选中记录
    private static void deleteScriptFiles(Context context, String scriptName) {
        String fileName = toFileName(scriptName);
        File target = file(context, fileName);
        if (target.exists() && !target.delete()) {
            Log.d("AE", "删除脚本失败: " + target);
        }
        File legacy = legacyFile(context, fileName);
        if (legacy != null && legacy.exists() && !legacy.delete()) {
            Log.d("AE", "删除旧脚本失败: " + legacy);
        }
    }

    // 取脚本库偏好存储
    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    // ==================== 解锁脚本 ====================

    // 读取解锁脚本内容
    public static String loadUnlock(Context context) {
        return load(context, UNLOCK_FILE_NAME);
    }

    // 是否保存过解锁脚本
    public static boolean existsUnlock(Context context) {
        return exists(context, UNLOCK_FILE_NAME);
    }

    // 保存解锁脚本内容
    public static void saveUnlock(Context context, String text) {
        save(context, UNLOCK_FILE_NAME, text);
    }
}
