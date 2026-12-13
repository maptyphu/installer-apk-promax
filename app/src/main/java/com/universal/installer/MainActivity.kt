package com.universal.installer

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import rikka.shizuku.Shizuku
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.universal.installer.receiver.InstallEvent
import com.universal.installer.receiver.InstallResultReceiver
import com.universal.installer.ui.MainViewModel
import com.universal.installer.ui.screens.FileExplorerScreen
import com.universal.installer.ui.screens.InstallerScreen
import com.universal.installer.ui.screens.SettingsScreen
import com.universal.installer.ui.theme.UniversalInstallerTheme

enum class Screen(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    INSTALLER("Cài đặt", Icons.Default.Download),
    FILES("Tệp tải về", Icons.Default.Folder),
    SETTINGS("Cài đặt & Quyền", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    // Launcher to request MANAGE_EXTERNAL_STORAGE on Android 11+
    private val manageStorageLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { viewModel.checkPermissions() }

    // Android 10 trở xuống: xin quyền đọc bộ nhớ
    private val legacyStorageLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.checkPermissions() }

    // Launcher to request unknown sources permission
    private val installSourceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { viewModel.checkPermissions() }

    private val shizukuBinderReceivedListener = Shizuku.OnBinderReceivedListener {
        viewModel.checkShizukuStatus()
    }

    private val shizukuBinderDeadListener = Shizuku.OnBinderDeadListener {
        viewModel.checkShizukuStatus()
    }

    private val shizukuPermissionResultListener =
        Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                viewModel.setUseShizuku(true)
            }
            viewModel.checkShizukuStatus()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Shizuku.addBinderReceivedListenerSticky(shizukuBinderReceivedListener)
        Shizuku.addBinderDeadListener(shizukuBinderDeadListener)
        Shizuku.addRequestPermissionResultListener(shizukuPermissionResultListener)

        handleIntent(intent)

        setContent {
            UniversalInstallerTheme {
                var currentScreen by remember { mutableStateOf(Screen.INSTALLER) }

                // Launch system install confirmation directly from the foreground Activity
                // to avoid Android 14+ / MIUI Background Activity Launch restrictions.
                LaunchedEffect(Unit) {
                    InstallResultReceiver.events.collect { event ->
                        if (event is InstallEvent.UserActionRequired) {
                            try {
                                startActivity(event.confirmIntent)
                            } catch (_: Exception) {
                                try {
                                    event.confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    startActivity(event.confirmIntent)
                                } catch (_: Exception) {}
                            }
                        }
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    bottomBar = {
                        NavigationBar {
                            Screen.values().forEach { screen ->
                                NavigationBarItem(
                                    selected = currentScreen == screen,
                                    onClick = { currentScreen = screen },
                                    icon = { Icon(screen.icon, contentDescription = screen.title) },
                                    label = { Text(screen.title) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    when (currentScreen) {
                        Screen.INSTALLER -> InstallerScreen(
                            viewModel = viewModel,
                            onRequestInstallPermission = { requestInstallPermission() },
                            modifier = Modifier.padding(innerPadding)
                        )
                        Screen.FILES -> FileExplorerScreen(
                            viewModel = viewModel,
                            onSelectFile = { currentScreen = Screen.INSTALLER },
                            onRequestStoragePermission = { requestStoragePermission() },
                            modifier = Modifier.padding(innerPadding)
                        )
                        Screen.SETTINGS -> SettingsScreen(
                            viewModel = viewModel,
                            onRequestInstallPermission = { requestInstallPermission() },
                            onRequestStoragePermission = { requestStoragePermission() },
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        InstallResultReceiver.isMainActivityActive = true
    }

    override fun onStop() {
        super.onStop()
        InstallResultReceiver.isMainActivityActive = false
    }

    override fun onResume() {
        super.onResume()
        viewModel.checkPermissions()
        viewModel.checkShizukuStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeBinderReceivedListener(shizukuBinderReceivedListener)
        Shizuku.removeBinderDeadListener(shizukuBinderDeadListener)
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionResultListener)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return

        val uri: Uri? = intent.data
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            ?: intent.clipData?.let { clip ->
                if (clip.itemCount > 0) clip.getItemAt(0).uri else null
            }

        if (uri != null) {
            viewModel.handleSelectedUri(uri)
        }
    }

    fun requestInstallPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:$packageName")
            }
            installSourceLauncher.launch(intent)
        }
    }

    fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            }
            manageStorageLauncher.launch(intent)
        } else {
            legacyStorageLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
}
