package com.universal.installer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import com.universal.installer.ui.MainViewModel
import com.universal.installer.ui.screens.FileExplorerScreen
import com.universal.installer.ui.screens.InstallerScreen
import com.universal.installer.ui.screens.SettingsScreen
import com.universal.installer.ui.theme.UniversalInstallerTheme

enum class Screen(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    INSTALLER("Trình cài đặt", Icons.Default.Download),
    FILES("Tệp tải về", Icons.Default.Folder),
    SETTINGS("Cài đặt", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        handleIntent(intent)

        setContent {
            UniversalInstallerTheme {
                var currentScreen by remember { mutableStateOf(Screen.INSTALLER) }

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
                            modifier = Modifier.padding(innerPadding)
                        )
                        Screen.FILES -> FileExplorerScreen(
                            viewModel = viewModel,
                            onSelectFile = { currentScreen = Screen.INSTALLER },
                            modifier = Modifier.padding(innerPadding)
                        )
                        Screen.SETTINGS -> SettingsScreen(
                            viewModel = viewModel,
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

    override fun onResume() {
        super.onResume()
        viewModel.checkPermissions()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return

        val uri: Uri? = intent.data
            ?: if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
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
}
