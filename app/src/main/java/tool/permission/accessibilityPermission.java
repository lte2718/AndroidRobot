package tool.permission;

import android.content.Intent;
import android.provider.Settings;

import tool.service.myAccessibilityService;

/**
 * 无障碍权限：判断服务是否已连接（系统已授权），并构造跳转系统设置页的意图
 */
public class accessibilityPermission {
    // 无障碍服务是否已连接，连接后才可以模拟手势与读取屏幕文字
    public static boolean canUse() {
        return myAccessibilityService.getInstance() != null;
    }

    // 跳转系统无障碍设置页，用于开启服务
    public static Intent requestIntent() {
        return new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
    }
}
