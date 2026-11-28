package com.universal.installer.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed class InstallEvent {
    data class Success(val packageName: String) : InstallEvent()
    data class Failure(val message: String, val status: Int) : InstallEvent()
    data class UserActionRequired(val confirmIntent: Intent) : InstallEvent()
}

class InstallResultReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_INSTALL_STATUS = "com.universal.installer.ACTION_INSTALL_STATUS"
        private const val TAG = "InstallResultReceiver"

        @Volatile
        var isMainActivityActive: Boolean = false

        private val _events = MutableSharedFlow<InstallEvent>(extraBufferCapacity = 10)
        val events = _events.asSharedFlow()
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_STATUS) return

        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
        val packageName = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME) ?: ""

        Log.d(TAG, "Install status: $status, message: $message, package: $packageName")

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }

                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (isMainActivityActive) {
                        _events.tryEmit(InstallEvent.UserActionRequired(confirmIntent))
                    } else {
                        confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        try {
                            context.startActivity(confirmIntent)
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to launch confirmIntent from receiver", e)
                        }
                        _events.tryEmit(InstallEvent.UserActionRequired(confirmIntent))
                    }
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                _events.tryEmit(InstallEvent.Success(packageName))
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                _events.tryEmit(InstallEvent.Failure("Cài đặt bị hủy: bạn đã từ chối xác nhận, hộp thoại bị đóng hoặc phiên bị hết thời gian.", status))
            }

            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                _events.tryEmit(InstallEvent.Failure("Không đủ dung lượng bộ nhớ để cài đặt ứng dụng.", status))
            }

            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                _events.tryEmit(InstallEvent.Failure("Gói cài đặt không tương thích với phần cứng/phiên bản Android này.", status))
            }

            PackageInstaller.STATUS_FAILURE_INVALID -> {
                _events.tryEmit(InstallEvent.Failure("Tệp cài đặt bị lỗi, không hợp lệ hoặc chữ ký không đúng.", status))
            }

            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                _events.tryEmit(InstallEvent.Failure("Xung đột chữ ký với phiên bản ứng dụng đã cài đặt trên máy. Vui lòng gỡ bản cũ trước.", status))
            }

            PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                _events.tryEmit(InstallEvent.Failure("Quá trình cài đặt bị chặn bởi chính sách bảo mật thiết bị.", status))
            }

            else -> {
                val errorDetails = if (message.isNotEmpty()) message else "Mã lỗi: $status"
                _events.tryEmit(InstallEvent.Failure("Cài đặt thất bại: $errorDetails", status))
            }
        }
    }
}
