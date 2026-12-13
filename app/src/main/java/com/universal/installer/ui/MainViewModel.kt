package com.universal.installer.ui

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import androidx.core.content.FileProvider
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.universal.installer.installer.InstallProgress
import com.universal.installer.installer.SessionInstaller
import com.universal.installer.shizuku.ShizukuInstaller
import rikka.shizuku.Shizuku
import com.universal.installer.model.InstallState
import com.universal.installer.model.PackageDetails
import com.universal.installer.model.PackageType
import com.universal.installer.parser.PackageArchiveParser
import com.universal.installer.receiver.InstallEvent
import com.universal.installer.receiver.InstallResultReceiver
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ScannedFile(
    val file: File,
    val name: String,
    val size: Long,
    val type: PackageType,
    val lastModified: Long
)

/** Kết quả của từng lượt batch install */
data class BatchResult(
    val fileName: String,
    val success: Boolean,
    val message: String
)

/** Trạng thái toàn bộ quá trình batch install */
data class BatchState(
    val total: Int = 0,
    val current: Int = 0,
    val currentName: String = "",
    val results: List<BatchResult> = emptyList(),
    val isRunning: Boolean = false,
    val isDone: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val _installState = MutableStateFlow<InstallState>(InstallState.Idle)
    val installState: StateFlow<InstallState> = _installState.asStateFlow()

    private val _scannedFiles = MutableStateFlow<List<ScannedFile>>(emptyList())
    val scannedFiles: StateFlow<List<ScannedFile>> = _scannedFiles.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _hasInstallPermission = MutableStateFlow(false)
    val hasInstallPermission: StateFlow<Boolean> = _hasInstallPermission.asStateFlow()

    private val _hasStoragePermission = MutableStateFlow(false)
    val hasStoragePermission: StateFlow<Boolean> = _hasStoragePermission.asStateFlow()

    // Batch
    private val _selectedFiles = MutableStateFlow<Set<String>>(emptySet())
    val selectedFiles: StateFlow<Set<String>> = _selectedFiles.asStateFlow()

    private val _batchState = MutableStateFlow(BatchState())
    val batchState: StateFlow<BatchState> = _batchState.asStateFlow()

    // Delete after install option
    private val prefs = application.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
    private val _deleteAfterInstall = MutableStateFlow(prefs.getBoolean("delete_after_install", true))
    val deleteAfterInstall: StateFlow<Boolean> = _deleteAfterInstall.asStateFlow()

    // Shizuku status & preference
    private val _isShizukuRunning = MutableStateFlow(false)
    val isShizukuRunning: StateFlow<Boolean> = _isShizukuRunning.asStateFlow()

    private val _hasShizukuPermission = MutableStateFlow(false)
    val hasShizukuPermission: StateFlow<Boolean> = _hasShizukuPermission.asStateFlow()

    private val _useShizuku = MutableStateFlow(prefs.getBoolean("use_shizuku", true))
    val useShizuku: StateFlow<Boolean> = _useShizuku.asStateFlow()

    private val installer = SessionInstaller(application)
    private val shizukuInstaller = ShizukuInstaller(application)
    private var currentInstallFile: File? = null
    private var lastDetails: PackageDetails? = null
    private var lastCommitMs: Long = 0L
    private var retryStage = 0

    init {
        checkPermissions()
        checkShizukuStatus()
        observeInstallEvents()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(application.cacheDir, "apk_fallback").deleteRecursively() }
            runCatching {
                application.cacheDir.listFiles { f -> f.isDirectory && f.name.startsWith("shizuku_stage_") }
                    ?.forEach { it.deleteRecursively() }
            }
        }
    }

    fun checkShizukuStatus() {
        _isShizukuRunning.value = ShizukuInstaller.isAvailable()
        _hasShizukuPermission.value = ShizukuInstaller.hasPermission()
    }

    fun setUseShizuku(value: Boolean) {
        _useShizuku.value = value
        prefs.edit().putBoolean("use_shizuku", value).apply()
    }

    fun requestShizukuPermission() {
        if (!ShizukuInstaller.isAvailable()) return
        runCatching {
            if (!Shizuku.isPreV11()) {
                Shizuku.requestPermission(1001)
            }
        }
    }

    fun checkPermissions() {
        val app = getApplication<Application>()
        _hasInstallPermission.value = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            app.packageManager.canRequestPackageInstalls()
        } else true

        _hasStoragePermission.value = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            app.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun observeInstallEvents() {
        viewModelScope.launch {
            InstallResultReceiver.events.collect { event ->
                // Trong lúc cài hàng loạt, kết quả được xử lý riêng bởi hàng đợi batch
                if (_batchState.value.isRunning && event !is InstallEvent.UserActionRequired) return@collect
                when (event) {
                    is InstallEvent.Success -> {
                        val current = _installState.value
                        val appName = if (current is InstallState.Parsed) current.details.appName else event.packageName
                        _installState.value = InstallState.Success(
                            packageName = event.packageName,
                            appName = appName
                        )
                        // Auto-delete if option enabled
                        if (_deleteAfterInstall.value) {
                            currentInstallFile?.let { f -> if (f.exists()) f.delete() }
                            scanStorageFiles()
                        }
                    }
                    is InstallEvent.Failure -> {
                        val details = lastDetails
                        val quickAbort = event.status == android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED &&
                            details != null && lastCommitMs > 0 &&
                            System.currentTimeMillis() - lastCommitMs < 4000
                        if (quickAbort && retryStage == 0) {
                            // Bị hủy ngay lập tức (không có thao tác người dùng): thử lại với USER_ACTION_REQUIRED
                            retryStage = 1
                            runInstall(details!!, requireUserAction = true)
                        } else if (quickAbort && retryStage == 1 && details!!.type == PackageType.APK) {
                            // Trình cài đặt theo phiên bị ROM chặn: chuyển sang trình cài đặt hệ thống
                            retryStage = 2
                            launchSystemInstaller(details)
                        } else {
                            val hint = if (quickAbort) "\nROM (iQOO OriginOS / Xiaomi MIUI) đang chặn cài đặt theo phiên. Trên iQOO hãy bật Shizuku và cấp quyền trong Cài đặt; trên Xiaomi hãy bật 'Cài đặt qua USB' và tắt 'Tối ưu hóa MIUI/HyperOS'." else ""
                            _installState.value = InstallState.Error(
                                message = event.message + hint,
                                details = "Mã trạng thái: ${event.status}"
                            )
                        }
                    }
                    is InstallEvent.UserActionRequired -> { /* system prompt shown */ }
                }
            }
        }
    }

    fun setDeleteAfterInstall(value: Boolean) {
        _deleteAfterInstall.value = value
        prefs.edit().putBoolean("delete_after_install", value).apply()
    }

    fun handleSelectedUri(uri: Uri) {
        viewModelScope.launch {
            _installState.value = InstallState.Parsing(0.2f, "Đang phân tích định dạng tệp...")
            val result = PackageArchiveParser.parseUri(getApplication(), uri)
            result.onSuccess { details ->
                _installState.value = InstallState.Parsed(details)
            }.onFailure { error ->
                _installState.value = InstallState.Error(
                    message = "Không thể đọc gói cài đặt",
                    details = error.localizedMessage
                )
            }
        }
    }

    fun installCurrentPackage() {
        val currentState = _installState.value
        if (currentState !is InstallState.Parsed) return
        val details = currentState.details
        // Track file for auto-delete
        currentInstallFile = details.fileUri.takeIf { it.scheme == "file" }?.path?.let { File(it) }

        lastDetails = details
        retryStage = 0
        lastCommitMs = 0L
        runInstall(details, requireUserAction = false)
    }

    private fun runInstall(details: PackageDetails, requireUserAction: Boolean) {
        viewModelScope.launch {
            lastCommitMs = 0L
            _installState.value = InstallState.Installing(0.1f, "Đang khởi chạy phiên cài đặt...")
            val useShizukuNow = _useShizuku.value && ShizukuInstaller.isReady()
            val flow = if (useShizukuNow) {
                shizukuInstaller.install(details)
            } else {
                installer.install(details, requireUserAction)
            }
            flow.collect { progress ->
                when (progress) {
                    is InstallProgress.Progress -> {
                        if (progress.percentage >= 1.0f) lastCommitMs = System.currentTimeMillis()
                        _installState.value = InstallState.Installing(progress.percentage, progress.statusMessage)
                    }
                    is InstallProgress.SessionCreated -> { /* session started */ }
                    is InstallProgress.Completed -> {
                        val pkg = progress.packageName.ifEmpty { details.packageName }
                        _installState.value = InstallState.Success(
                            packageName = pkg,
                            appName = details.appName
                        )
                        if (_deleteAfterInstall.value) {
                            currentInstallFile?.let { f -> if (f.exists()) f.delete() }
                            scanStorageFiles()
                        }
                    }
                    is InstallProgress.Error ->
                        _installState.value = InstallState.Error(progress.message)
                }
            }
        }
    }

    private fun launchSystemInstaller(details: PackageDetails) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _installState.value = InstallState.Installing(0.95f, "Đang mở trình cài đặt hệ thống...")
            try {
                val uri = withContext(Dispatchers.IO) {
                    val dir = File(app.cacheDir, "apk_fallback").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                    val out = File(dir, "install.apk")
                    app.contentResolver.openInputStream(details.fileUri)?.use { input ->
                        out.outputStream().use { input.copyTo(it) }
                    } ?: throw IllegalStateException("Không thể đọc tệp APK")
                    FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", out)
                }
                val view = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                // Loại trừ chính app này để tránh mở lại vòng lặp
                val chooser = Intent.createChooser(view, "Cài đặt bằng").apply {
                    putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(
                        ComponentName(app, com.universal.installer.MainActivity::class.java)
                    ))
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                app.startActivity(chooser)
                _installState.value = InstallState.Idle
            } catch (e: Exception) {
                _installState.value = InstallState.Error("Không mở được trình cài đặt hệ thống", e.localizedMessage)
            }
        }
    }

    fun resetState() {
        _installState.value = InstallState.Idle
        currentInstallFile = null
    }

    // ─── Batch Install ───────────────────────────────────────────────

    fun toggleSelectFile(path: String) {
        val current = _selectedFiles.value.toMutableSet()
        if (current.contains(path)) current.remove(path) else current.add(path)
        _selectedFiles.value = current
    }

    fun selectAll() {
        _selectedFiles.value = _scannedFiles.value.map { it.file.absolutePath }.toSet()
    }

    fun clearSelection() {
        _selectedFiles.value = emptySet()
    }

    fun batchInstall() {
        val paths = _selectedFiles.value.toList()
        if (paths.isEmpty()) return

        viewModelScope.launch {
            val files = _scannedFiles.value.filter { paths.contains(it.file.absolutePath) }
            lastDetails = null
            _batchState.value = BatchState(total = files.size, isRunning = true)
            val results = mutableListOf<BatchResult>()

            for ((index, sf) in files.withIndex()) {
                _batchState.value = _batchState.value.copy(
                    current = index + 1, currentName = sf.name
                )
                try {
                    val uri = Uri.fromFile(sf.file)
                    val parseResult = PackageArchiveParser.parseUri(getApplication(), uri)
                    parseResult.onSuccess { details ->
                        // Install synchronously by collecting flow and waiting for receiver event
                        installSingleFileForBatch(details, sf, results)
                    }.onFailure { e ->
                        results.add(BatchResult(sf.name, false, "Không đọc được: ${e.localizedMessage}"))
                    }
                } catch (e: Exception) {
                    results.add(BatchResult(sf.name, false, e.localizedMessage ?: "Lỗi không xác định"))
                }
            }

            _batchState.value = BatchState(
                total = files.size,
                current = files.size,
                results = results,
                isRunning = false,
                isDone = true
            )
            clearSelection()
            scanStorageFiles()
        }
    }

    private suspend fun installSingleFileForBatch(
        details: PackageDetails,
        sf: ScannedFile,
        results: MutableList<BatchResult>
    ) = coroutineScope {
        if (_useShizuku.value && ShizukuInstaller.isReady()) {
            var completed = false
            var hasError = false
            try {
                shizukuInstaller.install(details).collect { progress ->
                    when (progress) {
                        is InstallProgress.Completed -> {
                            completed = true
                            results.add(BatchResult(sf.name, true, "Cài đặt thành công (Shizuku)"))
                            if (_deleteAfterInstall.value) {
                                withContext(Dispatchers.IO) { runCatching { sf.file.delete() } }
                            }
                        }
                        is InstallProgress.Error -> {
                            hasError = true
                            results.add(BatchResult(sf.name, false, progress.message))
                        }
                        else -> {}
                    }
                }
            } catch (e: Exception) {
                hasError = true
                results.add(BatchResult(sf.name, false, e.localizedMessage ?: "Lỗi"))
            }
            if (!completed && !hasError) {
                results.add(BatchResult(sf.name, false, "Không nhận được kết quả từ Shizuku"))
            }
            return@coroutineScope
        }

        // Đăng ký lắng nghe TRƯỚC khi commit để không bỏ lỡ kết quả
        val outcome = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(180_000L) {
                InstallResultReceiver.events.first { it is InstallEvent.Success || it is InstallEvent.Failure }
            }
        }
        var hasError = false
        try {
            installer.install(details).collect { progress ->
                if (progress is InstallProgress.Error) {
                    hasError = true
                    results.add(BatchResult(sf.name, false, progress.message))
                }
            }
        } catch (e: Exception) {
            hasError = true
            results.add(BatchResult(sf.name, false, e.localizedMessage ?: "Lỗi"))
        }
        if (hasError) {
            outcome.cancel()
            return@coroutineScope
        }
        when (val ev = outcome.await()) {
            is InstallEvent.Success -> {
                results.add(BatchResult(sf.name, true, "Cài đặt thành công"))
                if (_deleteAfterInstall.value) {
                    withContext(Dispatchers.IO) { runCatching { sf.file.delete() } }
                }
            }
            is InstallEvent.Failure -> results.add(BatchResult(sf.name, false, ev.message))
            else -> results.add(BatchResult(sf.name, false, "Hết thời gian chờ xác nhận"))
        }
    }

    fun batchDelete() {
        val paths = _selectedFiles.value.toList()
        viewModelScope.launch(Dispatchers.IO) {
            paths.forEach { path ->
                try { File(path).delete() } catch (_: Exception) {}
            }
            clearSelection()
            scanStorageFiles()
        }
    }

    fun deleteBatchDone() {
        _batchState.value = BatchState()
    }

    // ─── Storage Scanner ─────────────────────────────────────────────

    // ─── Duyệt thư mục ───────────────────────────────────────────────
    // browseDir == null: chế độ mặc định (quét Download). Khác null: đang duyệt thư mục đó.
    private val _browseDir = MutableStateFlow<File?>(restoreBrowseDir())
    val browseDir: StateFlow<File?> = _browseDir.asStateFlow()

    private val _subFolders = MutableStateFlow<List<File>>(emptyList())
    val subFolders: StateFlow<List<File>> = _subFolders.asStateFlow()

    // Nhớ thư mục đã duyệt lần trước (kể cả sau khi đóng app) để mở lại đúng chỗ đó
    private fun savedBrowsePath(): String? = prefs.getString("last_browse_dir", null)

    private fun restoreBrowseDir(): File? {
        if (!prefs.getBoolean("browse_mode", false)) return null
        return savedBrowsePath()?.let { File(it) }?.takeIf { it.isDirectory }
    }

    fun startBrowse() {
        val last = savedBrowsePath()?.let { File(it) }?.takeIf { it.isDirectory }
        openFolder(last ?: Environment.getExternalStorageDirectory())
    }

    fun openFolder(dir: File) {
        _selectedFiles.value = emptySet()
        _browseDir.value = dir
        prefs.edit().putBoolean("browse_mode", true).putString("last_browse_dir", dir.absolutePath).apply()
        scanStorageFiles()
    }

    fun browseUp() {
        val cur = _browseDir.value ?: return
        val root = Environment.getExternalStorageDirectory()
        val parent = cur.parentFile
        val atRoot = runCatching { cur.canonicalPath == root.canonicalPath }.getOrDefault(false)
        if (atRoot || parent == null) exitBrowse() else openFolder(parent)
    }

    fun exitBrowse() {
        prefs.edit().putBoolean("browse_mode", false).apply()
        _selectedFiles.value = emptySet()
        _browseDir.value = null
        _subFolders.value = emptyList()
        scanStorageFiles()
    }

    // ─── Storage Scanner ─────────────────────────────────────────────

    fun scanStorageFiles() {
        viewModelScope.launch {
            _isScanning.value = true
            val browse = _browseDir.value
            val (filesList, folders) = withContext(Dispatchers.IO) {
                val results = mutableListOf<ScannedFile>()
                var dirs: List<File> = emptyList()
                if (browse != null) {
                    dirs = (runCatching { browse.listFiles() }.getOrNull() ?: emptyArray())
                        .filter { it.isDirectory && !it.name.startsWith(".") }
                        .sortedBy { it.name.lowercase() }
                    runCatching { scanDirectory(browse, results, maxDepth = 0) }
                } else {
                    val rawDirs = listOfNotNull(
                        runCatching { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) }.getOrNull(),
                        runCatching { File(Environment.getExternalStorageDirectory(), "Download") }.getOrNull(),
                        runCatching { File(Environment.getExternalStorageDirectory(), "Telegram/Telegram Documents") }.getOrNull()
                    )
                    // Deduplicate directories (DIRECTORY_DOWNLOADS and "Download" are usually the same path)
                    val downloadDirs = rawDirs.distinctBy { dir ->
                        runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
                    }
                    for (dir in downloadDirs) {
                        try {
                            if (dir.exists() && dir.isDirectory) scanDirectory(dir, results, maxDepth = 2)
                        } catch (_: Exception) {}
                    }
                }
                val sorted = results
                    .distinctBy { item -> runCatching { item.file.canonicalPath }.getOrElse { item.file.absolutePath } }
                    .sortedByDescending { it.lastModified }
                sorted to dirs
            }
            _scannedFiles.value = filesList
            _subFolders.value = folders
            _isScanning.value = false
        }
    }

    private fun scanDirectory(dir: File, results: MutableList<ScannedFile>, maxDepth: Int) {
        if (maxDepth < 0) return
        val files = try { dir.listFiles() } catch (_: Exception) { null } ?: return
        for (file in files) {
            try {
                if (file.isDirectory) {
                    scanDirectory(file, results, maxDepth - 1)
                } else {
                    val name = file.name.lowercase()
                    val type = when {
                        name.endsWith(".xapk") -> PackageType.XAPK
                        name.endsWith(".apks") -> PackageType.APKS
                        name.endsWith(".apkm") -> PackageType.APKM
                        name.endsWith(".apk") -> PackageType.APK
                        else -> null
                    }
                    if (type != null) {
                        results.add(ScannedFile(file, file.name, file.length(), type, file.lastModified()))
                    }
                }
            } catch (_: Exception) {}
        }
    }

    fun openInstalledApp(packageName: String) {
        val app = getApplication<Application>()
        val pm = app.packageManager
        var intent = pm.getLaunchIntentForPackage(packageName)
        if (intent == null) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(packageName)
            val info = pm.queryIntentActivities(query, 0).firstOrNull()
            if (info != null) {
                intent = Intent(query).setClassName(info.activityInfo.packageName, info.activityInfo.name)
            }
        }
        try {
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                app.startActivity(intent)
            } else {
                android.widget.Toast.makeText(app, "Ứng dụng này không có màn hình để mở", android.widget.Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            android.widget.Toast.makeText(app, "Không mở được ứng dụng: ${e.localizedMessage}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
