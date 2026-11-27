package com.universal.installer.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.universal.installer.installer.InstallProgress
import com.universal.installer.installer.SessionInstaller
import com.universal.installer.model.InstallState
import com.universal.installer.model.PackageDetails
import com.universal.installer.model.PackageType
import com.universal.installer.parser.PackageArchiveParser
import com.universal.installer.receiver.InstallEvent
import com.universal.installer.receiver.InstallResultReceiver
import kotlinx.coroutines.Dispatchers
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

    private val installer = SessionInstaller(application)

    init {
        checkPermissions()
        observeInstallEvents()
    }

    fun checkPermissions() {
        val app = getApplication<Application>()
        _hasInstallPermission.value = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            app.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

        _hasStoragePermission.value = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            app.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun observeInstallEvents() {
        viewModelScope.launch {
            InstallResultReceiver.events.collect { event ->
                when (event) {
                    is InstallEvent.Success -> {
                        val current = _installState.value
                        val appName = if (current is InstallState.Parsed) current.details.appName else event.packageName
                        _installState.value = InstallState.Success(
                            packageName = event.packageName,
                            appName = appName
                        )
                    }
                    is InstallEvent.Failure -> {
                        _installState.value = InstallState.Error(
                            message = event.message,
                            details = "Mã trạng thái: ${event.status}"
                        )
                    }
                    is InstallEvent.UserActionRequired -> {
                        // System installation prompt is open
                    }
                }
            }
        }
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
        viewModelScope.launch {
            _installState.value = InstallState.Installing(0.1f, "Đang khởi chạy phiên cài đặt...")
            installer.install(details).collect { progress ->
                when (progress) {
                    is InstallProgress.Progress -> {
                        _installState.value = InstallState.Installing(progress.percentage, progress.statusMessage)
                    }
                    is InstallProgress.SessionCreated -> {
                        // Session active
                    }
                    is InstallProgress.Error -> {
                        _installState.value = InstallState.Error(progress.message)
                    }
                }
            }
        }
    }

    fun resetState() {
        _installState.value = InstallState.Idle
    }

    fun scanStorageFiles() {
        viewModelScope.launch {
            _isScanning.value = true
            val filesList = withContext(Dispatchers.IO) {
                val results = mutableListOf<ScannedFile>()
                val downloadDirs = listOfNotNull(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    File(Environment.getExternalStorageDirectory(), "Download"),
                    File(Environment.getExternalStorageDirectory(), "Telegram/Telegram Documents")
                )

                for (dir in downloadDirs) {
                    if (dir.exists() && dir.isDirectory) {
                        scanDirectory(dir, results, maxDepth = 2)
                    }
                }
                results.sortedByDescending { it.lastModified }
            }
            _scannedFiles.value = filesList
            _isScanning.value = false
        }
    }

    private fun scanDirectory(dir: File, results: MutableList<ScannedFile>, maxDepth: Int) {
        if (maxDepth < 0) return
        val files = dir.listFiles() ?: return

        for (file in files) {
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
                    results.add(
                        ScannedFile(
                            file = file,
                            name = file.name,
                            size = file.length(),
                            type = type,
                            lastModified = file.lastModified()
                        )
                    )
                }
            }
        }
    }

    fun openInstalledApp(packageName: String) {
        val app = getApplication<Application>()
        val launchIntent = app.packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(launchIntent)
        }
    }
}
