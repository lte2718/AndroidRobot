package tool.permission;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

/**
 * 悬浮窗权限：判断是否已授权，并构造申请权限的跳转意图
 */
public class overlayPermission {
    // 是否已获得“显示在其他应用上层”权限
    public static boolean canDraw(Context context) {
        return Settings.canDrawOverlays(context);
    }

    // 跳转系统悬浮窗权限设置页
    public static Intent requestIntent(Context context) {
        return new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + context.getPackageName()));
    }
}
