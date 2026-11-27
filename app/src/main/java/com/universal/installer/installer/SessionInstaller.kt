package com.universal.installer.installer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Environment
import com.universal.installer.model.PackageDetails
import com.universal.installer.model.PackageType
import com.universal.installer.receiver.InstallResultReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

sealed class InstallProgress {
    data class Progress(val percentage: Float, val statusMessage: String) : InstallProgress()
    data class SessionCreated(val sessionId: Int) : InstallProgress()
    data class Error(val message: String) : InstallProgress()
}

class SessionInstaller(private val context: Context) {

    fun install(details: PackageDetails): Flow<InstallProgress> = flow {
        val packageInstaller = context.packageManager.packageInstaller

        try {
            emit(InstallProgress.Progress(0.05f, "Đang khởi tạo phiên cài đặt..."))

            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                if (details.packageName.isNotEmpty()) {
                    setAppPackageName(details.packageName)
                }
                if (details.totalSize > 0) {
                    setSize(details.totalSize)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }

            val sessionId = packageInstaller.createSession(params)
            val session = packageInstaller.openSession(sessionId)
            emit(InstallProgress.SessionCreated(sessionId))

            var success = false
            try {
                if (details.type == PackageType.APK) {
                    emit(InstallProgress.Progress(0.2f, "Đang đọc và truyền tệp APK..."))
                    writeSingleApkToSession(details, session)
                } else {
                    emit(InstallProgress.Progress(0.2f, "Đang giải nén và nạp các phân đoạn Split APK..."))
                    writeZipSplitsToSession(details, session) { progress, text ->
                        // emit progress inside flow
                    }

                    // Extract OBB if available
                    if (details.obbs.isNotEmpty()) {
                        emit(InstallProgress.Progress(0.75f, "Đang sao chép tệp OBB dữ liệu game..."))
                        extractObbFiles(details)
                    }
                }

                emit(InstallProgress.Progress(0.9f, "Đang gửi yêu cầu xác nhận cài đặt..."))

                val callbackIntent = Intent(context, InstallResultReceiver::class.java).apply {
                    action = InstallResultReceiver.ACTION_INSTALL_STATUS
                }

                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }

                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    flags
                )

                session.commit(pendingIntent.intentSender)
                success = true
                emit(InstallProgress.Progress(1.0f, "Đang chờ hệ điều hành hoàn tất..."))
            } finally {
                if (!success) {
                    try {
                        session.abandon()
                    } catch (ignored: Exception) {}
                }
                try {
                    session.close()
                } catch (ignored: Exception) {}
            }
        } catch (e: Exception) {
            emit(InstallProgress.Error("Lỗi quá trình cài đặt: ${e.localizedMessage}"))
        }
    }.flowOn(Dispatchers.IO)

    private fun writeSingleApkToSession(details: PackageDetails, session: PackageInstaller.Session) {
        context.contentResolver.openInputStream(details.fileUri)?.use { input ->
            val out = session.openWrite("base.apk", 0, details.totalSize)
            try {
                input.copyTo(out)
                session.fsync(out)
            } finally {
                out.close()
            }
        } ?: throw IllegalStateException("Không thể đọc tệp APK gốc")
    }

    private fun writeZipSplitsToSession(
        details: PackageDetails,
        session: PackageInstaller.Session,
        onProgress: (Float, String) -> Unit
    ) {
        val inputStream: InputStream = context.contentResolver.openInputStream(details.fileUri)
            ?: throw IllegalStateException("Không thể mở gói nén")

        ZipInputStream(inputStream).use { zip ->
            var entry: ZipEntry? = zip.nextEntry
            var index = 0

            while (entry != null) {
                val name = entry.name
                if (name.endsWith(".apk", ignoreCase = true)) {
                    val cleanName = File(name).name.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
                    val entrySize = if (entry.size > 0) entry.size else -1L

                    val out = session.openWrite(cleanName, 0, entrySize)
                    try {
                        zip.copyTo(out)
                        session.fsync(out)
                    } finally {
                        out.close()
                    }
                    index++
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }

            if (index == 0) {
                throw IllegalStateException("Không có phân đoạn APK nào được tìm thấy trong gói")
            }
        }
    }

    private fun extractObbFiles(details: PackageDetails) {
        val packageName = details.packageName
        if (packageName.isEmpty()) return

        val obbDir = File(Environment.getExternalStorageDirectory(), "Android/obb/$packageName")
        if (!obbDir.exists()) {
            obbDir.mkdirs()
        }

        context.contentResolver.openInputStream(details.fileUri)?.use { inputStream ->
            ZipInputStream(inputStream).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (name.endsWith(".obb", ignoreCase = true) || name.contains("Android/obb/", ignoreCase = true)) {
                        val obbFileName = File(name).name
                        val targetObbFile = File(obbDir, obbFileName)

                        FileOutputStream(targetObbFile).use { out ->
                            zip.copyTo(out)
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
    }
}
