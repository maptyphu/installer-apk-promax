package com.universal.installer.ui.screens

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.universal.installer.ui.BatchState
import com.universal.installer.ui.MainViewModel
import com.universal.installer.ui.ScannedFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FileExplorerScreen(
    viewModel: MainViewModel,
    onSelectFile: () -> Unit,
    onRequestStoragePermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scannedFiles by viewModel.scannedFiles.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val selectedFiles by viewModel.selectedFiles.collectAsState()
    val batchState by viewModel.batchState.collectAsState()
    val deleteAfterInstall by viewModel.deleteAfterInstall.collectAsState()
    val hasStoragePermission by viewModel.hasStoragePermission.collectAsState()
    val browseDir by viewModel.browseDir.collectAsState()
    val subFolders by viewModel.subFolders.collectAsState()
    val rootPath = remember { android.os.Environment.getExternalStorageDirectory().absolutePath }

    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var fileToDelete by remember { mutableStateOf<ScannedFile?>(null) }

    LaunchedEffect(Unit) { viewModel.checkPermissions() }
    LaunchedEffect(hasStoragePermission) { if (hasStoragePermission) viewModel.scanStorageFiles() }

    // Batch result dialog
    if (batchState.isDone) {
        BatchResultDialog(batchState = batchState, onDismiss = { viewModel.deleteBatchDone() })
    }

    // Xác nhận xóa một tệp
    fileToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { fileToDelete = null },
            title = { Text("Xóa tệp này?") },
            text = { Text("${target.name}\n\nTệp sẽ bị xóa vĩnh viễn khỏi bộ nhớ máy.") },
            confirmButton = {
                TextButton(onClick = {
                    target.file.delete()
                    fileToDelete = null
                    viewModel.scanStorageFiles()
                }) { Text("Xóa", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { fileToDelete = null }) { Text("Hủy") } }
        )
    }

    // Batch delete confirm
    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("Xóa ${selectedFiles.size} tệp?") },
            text = { Text("Thao tác này sẽ xóa vĩnh viễn các tệp cài đặt đã chọn khỏi bộ nhớ máy.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.batchDelete()
                    showBatchDeleteConfirm = false
                }) { Text("Xóa", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("Hủy") }
            }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {

        // Top bar
        if (selectedFiles.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Gói trong máy", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "${scannedFiles.size} gói tìm thấy",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { viewModel.scanStorageFiles() }, enabled = !isScanning) {
                    Icon(Icons.Default.Refresh, contentDescription = "Quét lại")
                }
            }
        } else {
            // Selection action bar
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.clearSelection() }) {
                        Icon(Icons.Default.Close, contentDescription = "Bỏ chọn")
                    }
                    Text(
                        "${selectedFiles.size} đã chọn",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    // Select all
                    IconButton(onClick = { viewModel.selectAll() }) {
                        Icon(Icons.Default.SelectAll, contentDescription = "Chọn tất cả")
                    }
                    // Batch delete
                    IconButton(onClick = { showBatchDeleteConfirm = true }) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Xóa hàng loạt", tint = MaterialTheme.colorScheme.error)
                    }
                    // Batch install
                    IconButton(onClick = { viewModel.batchInstall() }) {
                        Icon(Icons.Default.InstallMobile, contentDescription = "Cài hàng loạt", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Chọn vị trí: Download (mặc định) hoặc duyệt thư mục bất kỳ
        if (hasStoragePermission) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = browseDir == null,
                    onClick = { viewModel.exitBrowse() },
                    label = { Text("Download") },
                    leadingIcon = { Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
                FilterChip(
                    selected = browseDir != null,
                    onClick = { if (browseDir == null) viewModel.startBrowse() },
                    label = { Text("Duyệt thư mục") },
                    leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(18.dp)) }
                )
            }
            browseDir?.let { dir ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.browseUp() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Lên thư mục cha")
                    }
                    Text(
                        text = "Bộ nhớ trong" + dir.absolutePath.removePrefix(rootPath),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Delete-after-install toggle (always visible)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable { viewModel.setDeleteAfterInstall(!deleteAfterInstall) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = deleteAfterInstall, onCheckedChange = { viewModel.setDeleteAfterInstall(it) })
            Text("Xóa tệp sau khi cài thành công", style = MaterialTheme.typography.bodySmall)
        }

        // Batch progress overlay
        if (batchState.isRunning) {
            LinearProgressIndicator(
                progress = { if (batchState.total > 0) batchState.current.toFloat() / batchState.total else 0f },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Đang cài: ${batchState.currentName} (${batchState.current}/${batchState.total})",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (!hasStoragePermission) {
            Box(modifier = Modifier.fillMaxSize().weight(1f).padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Chưa cấp quyền đọc tệp", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Cần quyền truy cập bộ nhớ để quét và hiển thị các tệp cài đặt (.apk, .xapk, .apks, .apkm).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(onClick = onRequestStoragePermission, shape = RoundedCornerShape(14.dp)) {
                        Text("Cấp quyền truy cập tệp")
                    }
                }
            }
        } else if (isScanning) {
            Box(modifier = Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Đang quét bộ nhớ...")
                }
            }
        } else if (scannedFiles.isEmpty() && subFolders.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.FolderOff, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(if (browseDir == null) "Không tìm thấy tệp cài đặt nào trong thư mục Download" else "Thư mục này trống hoặc không có gói cài đặt", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().weight(1f).padding(horizontal = 16.dp)) {
                items(subFolders, key = { "dir:" + it.absolutePath }) { dir ->
                    FolderItem(dir = dir, onClick = { viewModel.openFolder(dir) })
                }
                items(scannedFiles, key = { it.file.absolutePath }) { item ->
                    val isSelected = selectedFiles.contains(item.file.absolutePath)
                    ScannedFileItem(
                        item = item,
                        isSelected = isSelected,
                        isSelectionMode = selectedFiles.isNotEmpty(),
                        onClick = {
                            if (selectedFiles.isNotEmpty()) {
                                viewModel.toggleSelectFile(item.file.absolutePath)
                            } else {
                                viewModel.handleSelectedUri(Uri.fromFile(item.file))
                                onSelectFile()
                            }
                        },
                        onLongClick = { viewModel.toggleSelectFile(item.file.absolutePath) },
                        onInstallClick = {
                            viewModel.handleSelectedUri(Uri.fromFile(item.file))
                            onSelectFile()
                        },
                        onDeleteClick = { fileToDelete = item }
                    )
                }
            }
        }

        // Hint for long press
        if (scannedFiles.isNotEmpty() && selectedFiles.isEmpty()) {
            Text(
                text = "💡 Giữ lâu để chọn nhiều tệp cùng lúc",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScannedFileItem(
    item: ScannedFile,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onInstallClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("dd/MM/yy HH:mm", Locale.getDefault()) }
    var showMenu by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                Checkbox(checked = isSelected, onCheckedChange = { onClick() })
                Spacer(modifier = Modifier.width(8.dp))
            }

            Icon(
                imageVector = Icons.Default.InsertDriveFile,
                contentDescription = null,
                tint = when (item.type.name) {
                    "XAPK" -> MaterialTheme.colorScheme.tertiary
                    "APKS", "APKM" -> MaterialTheme.colorScheme.secondary
                    else -> MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(modifier = Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FormatBadge(item.type.name)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = formatFileSize(item.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = " · ${dateFormat.format(Date(item.lastModified))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (!isSelectionMode) {
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Thêm")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Cài đặt") },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                            onClick = { showMenu = false; onInstallClick() }
                        )
                        DropdownMenuItem(
                            text = { Text("Xóa tệp", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { showMenu = false; onDeleteClick() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BatchResultDialog(batchState: BatchState, onDismiss: () -> Unit) {
    val successCount = batchState.results.count { it.success }
    val failCount = batchState.results.count { !it.success }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (failCount == 0) Icons.Default.CheckCircle else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (failCount == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Kết quả cài đặt hàng loạt")
            }
        },
        text = {
            Column {
                Text("✅ Thành công: $successCount / ${batchState.total}")
                if (failCount > 0) {
                    Text("❌ Thất bại: $failCount", color = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.height(8.dp))
                    batchState.results.filter { !it.success }.forEach { r ->
                        Text("• ${r.fileName}: ${r.message}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Đóng") }
        }
    )
}

@Composable
fun FolderItem(dir: java.io.File, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(32.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text(text = dir.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
