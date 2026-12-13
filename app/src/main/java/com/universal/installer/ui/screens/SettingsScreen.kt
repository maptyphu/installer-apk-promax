package com.universal.installer.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.installer.ui.MainViewModel
import com.universal.installer.ui.openDeveloperOptions

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onRequestInstallPermission: () -> Unit,
    onRequestStoragePermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appVersion = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    }
    val hasInstallPermission by viewModel.hasInstallPermission.collectAsState()
    val hasStoragePermission by viewModel.hasStoragePermission.collectAsState()
    val isShizukuRunning by viewModel.isShizukuRunning.collectAsState()
    val hasShizukuPermission by viewModel.hasShizukuPermission.collectAsState()
    val useShizuku by viewModel.useShizuku.collectAsState()

    // Auto-request permissions on first display
    LaunchedEffect(hasInstallPermission, hasStoragePermission) {
        if (!hasInstallPermission) onRequestInstallPermission()
    }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())
    ) {
        Text("Cài đặt & Quyền hạn", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Cấp đủ quyền để cài đặt ứng dụng mượt mà", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Spacer(modifier = Modifier.height(20.dp))

        Text("TÙY CHỌN NHÀ PHÁT TRIỂN", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Nếu cài đặt bị hủy (mã trạng thái 3) trên Xiaomi/MIUI/HyperOS: bật \"Cài đặt qua USB\" và tắt \"Tối ưu hóa MIUI/HyperOS\", sau đó khởi động lại máy.", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { openDeveloperOptions(context) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Mở Tùy chọn nhà phát triển")
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Text("QUYỀN HỆ THỐNG", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))

        PermissionCard(
            title = "Cài đặt ứng dụng không rõ nguồn",
            subtitle = if (hasInstallPermission) "Đã cấp quyền ✓" else "⚠️ Bắt buộc – chạm để cấp",
            isGranted = hasInstallPermission,
            icon = Icons.Default.Security,
            onClick = { if (!hasInstallPermission) onRequestInstallPermission() }
        )

        Spacer(modifier = Modifier.height(8.dp))

        PermissionCard(
            title = "Quản lý tất cả tệp & OBB",
            subtitle = if (hasStoragePermission) "Đã cấp quyền ✓" else "Cần để quét gói & sao chép OBB – chạm để cấp",
            isGranted = hasStoragePermission,
            icon = Icons.Default.SdStorage,
            onClick = { if (!hasStoragePermission) onRequestStoragePermission() }
        )

        Spacer(modifier = Modifier.height(24.dp))
        Text("CHẾ ĐỘ SHIZUKU (KHUYÊN DÙNG CHO iQOO / MIUI)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.AdminPanelSettings,
                        contentDescription = null,
                        tint = if (isShizukuRunning && hasShizukuPermission && useShizuku)
                            MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Cài đặt qua Shizuku", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        val statusText = when {
                            !isShizukuRunning -> "Shizuku chưa chạy (hãy bật Shizuku bằng Gỡ lỗi không dây)"
                            !hasShizukuPermission -> "Shizuku đang chạy – chạm 'Cấp quyền' để kích hoạt"
                            useShizuku -> "Đang bật ✓ (bỏ qua trình cài đặt gốc iQOO/MIUI)"
                            else -> "Đã cấp quyền (đang tắt thủ công)"
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isShizukuRunning && hasShizukuPermission && useShizuku)
                                MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = useShizuku,
                        onCheckedChange = { viewModel.setUseShizuku(it) }
                    )
                }

                if (isShizukuRunning && !hasShizukuPermission) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { viewModel.requestShizukuPermission() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Cấp quyền Shizuku")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // MIUI Fix Guide
        Text("HƯỚNG DẪN MIUI / HyperOS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Trình quản lý tệp MIUI tự bỏ qua lựa chọn ứng dụng và dùng trình cài đặt riêng.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text("Cách đặt Installer APK ProMax làm mặc định trên MIUI/HyperOS:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onTertiaryContainer, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                listOf(
                    "1️⃣ Dùng trình quản lý tệp khác (MiXplorer / ZArchiver / Files by Google).",
                    "2️⃣ Giữ lâu tệp .apk → chọn \"Mở bằng...\" → chọn Installer APK ProMax → Luôn luôn.",
                    "3️⃣ Hoặc: Cài đặt Hệ thống → Ứng dụng → Ứng dụng mặc định → Trình cài đặt → chọn ứng dụng này."
                ).forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.padding(vertical = 2.dp))
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        try {
                            val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            context.startActivity(intent)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Mở Cài đặt ứng dụng mặc định")
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Text("THÔNG TIN ỨNG DỤNG", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))

        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Android, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(text = "Installer APK ProMax", fontWeight = FontWeight.Bold)
                        Text(text = "Phiên bản $appVersion", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Divider(modifier = Modifier.padding(vertical = 12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/maptyphu/installer-apk-promax"))
                        context.startActivity(intent)
                    },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Code, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Mã nguồn GitHub", fontWeight = FontWeight.SemiBold)
                        Text(text = "github.com/maptyphu/installer-apk-promax", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun PermissionCard(title: String, subtitle: String, isGranted: Boolean, icon: ImageVector, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(imageVector = icon, contentDescription = null, tint = if (isGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, modifier = Modifier.size(32.dp))
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = if (isGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (isGranted) {
                Icon(imageVector = Icons.Default.CheckCircle, contentDescription = "Đã cấp", tint = MaterialTheme.colorScheme.primary)
            } else {
                FilledTonalButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), shape = RoundedCornerShape(8.dp)) {
                    Text("Cấp quyền", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
