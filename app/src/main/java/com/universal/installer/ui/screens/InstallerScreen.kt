package com.universal.installer.ui.screens

import com.universal.installer.ui.openDeveloperOptions
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.universal.installer.model.InstallState
import com.universal.installer.model.PackageDetails
import com.universal.installer.model.PackageType
import com.universal.installer.ui.MainViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstallerScreen(
    viewModel: MainViewModel,
    onRequestInstallPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val installState by viewModel.installState.collectAsState()
    val hasInstallPermission by viewModel.hasInstallPermission.collectAsState()
    val deleteAfterInstall by viewModel.deleteAfterInstall.collectAsState()

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.handleSelectedUri(uri)
    }

    Box(
        modifier = modifier.fillMaxSize().padding(16.dp)
    ) {
        when (val state = installState) {
            is InstallState.Idle -> IdleView(
                onPickFile = {
                    filePickerLauncher.launch(
                        arrayOf(
                            "application/vnd.android.package-archive",
                            "application/zip",
                            "application/octet-stream",
                            "*/*"
                        )
                    )
                }
            )
            is InstallState.Parsing -> LoadingView(
                title = "Đang kiểm tra gói...",
                message = state.message,
                progress = state.progress
            )
            is InstallState.Parsed -> ParsedPackageView(
                details = state.details,
                hasInstallPermission = hasInstallPermission,
                deleteAfterInstall = deleteAfterInstall,
                onDeleteAfterInstallChange = { viewModel.setDeleteAfterInstall(it) },
                onInstall = {
                    if (hasInstallPermission) viewModel.installCurrentPackage()
                    else onRequestInstallPermission()
                },
                onCancel = { viewModel.resetState() }
            )
            is InstallState.Installing -> InstallingView(
                progress = state.progress,
                currentStep = state.currentStep
            )
            is InstallState.Success -> SuccessView(
                appName = state.appName,
                packageName = state.packageName,
                onOpenApp = { viewModel.openInstalledApp(state.packageName) },
                onDismiss = { viewModel.resetState() }
            )
            is InstallState.Error -> ErrorView(
                message = state.message,
                details = state.details,
                onRetry = { viewModel.resetState() },
                onUseSystemInstaller = if (state.canUseSystemInstaller) {
                    { viewModel.openWithSystemInstaller() }
                } else null
            )
        }
    }
}

@Composable
fun IdleView(onPickFile: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).clickable { onPickFile() },
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(96.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = "Chọn tệp",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
                Text(text = "Chọn gói ứng dụng", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Chạm để duyệt tệp cài đặt từ bộ nhớ máy",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(onClick = onPickFile, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Duyệt tệp cài đặt")
                }
            }
        }
        Spacer(modifier = Modifier.height(32.dp))
        Text(text = "Định dạng được hỗ trợ:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            listOf("APK", "XAPK", "APKS", "APKM", "ZIP").forEachIndexed { i, fmt ->
                if (i > 0) Spacer(modifier = Modifier.width(8.dp))
                FormatBadge(fmt)
            }
        }
    }
}

@Composable
fun FormatBadge(label: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp)) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

@Composable
fun ParsedPackageView(
    details: PackageDetails,
    hasInstallPermission: Boolean,
    deleteAfterInstall: Boolean,
    onDeleteAfterInstallChange: (Boolean) -> Unit,
    onInstall: () -> Unit,
    onCancel: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (details.icon != null) {
                        Image(
                            bitmap = details.icon.asImageBitmap(),
                            contentDescription = details.appName,
                            modifier = Modifier.size(68.dp).clip(RoundedCornerShape(16.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(68.dp).clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Android, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = details.appName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(text = details.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace)
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FormatBadge(details.type.name)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "v${details.versionName} (${details.versionCode})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                Divider(modifier = Modifier.padding(vertical = 16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    InfoColumn("Dung lượng", formatFileSize(details.totalSize))
                    InfoColumn("APK phân đoạn", "${details.splits.size} tệp")
                    InfoColumn("OBB dữ liệu", if (details.obbs.isNotEmpty()) "${details.obbs.size} tệp" else "Không có")
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Delete after install option
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable { onDeleteAfterInstallChange(!deleteAfterInstall) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = deleteAfterInstall, onCheckedChange = { onDeleteAfterInstallChange(it) })
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Xóa tệp sau khi cài thành công", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(text = "Tệp được giữ lại nếu cài đặt thất bại", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (details.splits.size > 1 || details.obbs.isNotEmpty()) {
            Text(text = "Danh sách phân đoạn APK:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(details.splits) { split ->
                    SplitItemCard(name = split.name, size = split.size, isBase = split.isBase)
                }
                if (details.obbs.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(text = "Tệp OBB:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    items(details.obbs) { obb ->
                        SplitItemCard(name = obb.name, size = obb.size, isBase = false, isObb = true)
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(14.dp)) {
                Text("Hủy")
            }
            Spacer(modifier = Modifier.width(12.dp))
            Button(
                onClick = onInstall,
                modifier = Modifier.weight(2f).height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(if (hasInstallPermission) Icons.Default.Download else Icons.Default.Security, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (hasInstallPermission) "Cài đặt ngay" else "Cấp quyền cài đặt")
            }
        }
    }
}

@Composable
fun InfoColumn(label: String, value: String) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SplitItemCard(name: String, size: Long, isBase: Boolean, isObb: Boolean = false) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isObb) Icons.Default.FolderZip else if (isBase) Icons.Default.Star else Icons.Default.Extension,
                contentDescription = null,
                tint = if (isObb) MaterialTheme.colorScheme.tertiary else if (isBase) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(text = name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (size > 0) Text(text = formatFileSize(size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun InstallingView(progress: Float, currentStep: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(80.dp), strokeWidth = 6.dp)
        Spacer(modifier = Modifier.height(24.dp))
        Text(text = "Đang cài đặt", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = currentStep, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(16.dp))
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(0.7f).height(8.dp).clip(CircleShape))
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = "${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SuccessView(appName: String, packageName: String, onOpenApp: () -> Unit, onDismiss: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(modifier = Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(text = "Cài đặt thành công!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = "$appName đã sẵn sàng sử dụng", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(32.dp))
        Button(onClick = onOpenApp, modifier = Modifier.fillMaxWidth(0.8f).height(52.dp), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Default.Launch, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Mở ứng dụng ngay")
        }
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth(0.8f).height(52.dp), shape = RoundedCornerShape(14.dp)) {
            Text("Xong")
        }
    }
}

@Composable
fun ErrorView(
    message: String,
    details: String?,
    onRetry: () -> Unit,
    onUseSystemInstaller: (() -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(72.dp))
        Spacer(modifier = Modifier.height(20.dp))
        Text(text = "Cài đặt thất bại", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
        if (details != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
        }
        if (message.contains("MIUI")) {
            val ctx = LocalContext.current
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(onClick = { openDeveloperOptions(ctx)
            }, shape = RoundedCornerShape(14.dp)) {
                Text("Mở Tùy chọn nhà phát triển")
            }
        }
        if (onUseSystemInstaller != null) {
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(onClick = onUseSystemInstaller, shape = RoundedCornerShape(14.dp)) {
                Text("Mở bằng trình cài đặt của máy")
            }
        }
        Spacer(modifier = Modifier.height(32.dp))
        Button(onClick = onRetry, shape = RoundedCornerShape(14.dp)) {
            Text("Thử lại hoặc chọn gói khác")
        }
    }
}

@Composable
fun LoadingView(title: String, message: String, progress: Float) {
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(modifier = Modifier.size(56.dp))
        Spacer(modifier = Modifier.height(20.dp))
        Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt().coerceAtMost(units.size - 1)
    return String.format(Locale.US, "%.1f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
}
