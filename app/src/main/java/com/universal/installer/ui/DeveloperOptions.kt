package com.universal.installer.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast

/** Chế độ nhà phát triển đã được bật trên máy hay chưa. */
fun isDeveloperModeEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
}.getOrDefault(false)

/**
 * Mở Tùy chọn nhà phát triển. Nếu chế độ này chưa được bật thì mở trang "Thông tin điện thoại"
 * để người dùng chạm 7 lần vào số phiên bản (ứng dụng không thể tự bật được).
 */
fun openDeveloperOptions(context: Context) {
    val flags = Intent.FLAG_ACTIVITY_NEW_TASK
    if (isDeveloperModeEnabled(context)) {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(flags))
            return
        } catch (_: Exception) { }
    }
    Toast.makeText(
        context,
        "Chưa bật chế độ nhà phát triển. Chạm 7 lần vào \"Phiên bản MIUI/HyperOS\" (hoặc \"Số bản dựng\") để bật.",
        Toast.LENGTH_LONG
    ).show()
    try {
        context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(flags))
        return
    } catch (_: Exception) { }
    try {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(flags))
    } catch (_: Exception) { }
}
