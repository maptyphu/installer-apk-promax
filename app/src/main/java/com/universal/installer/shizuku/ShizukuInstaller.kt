package com.universal.installer.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Environment
import android.os.IBinder
import android.os.ParcelFileDescriptor
import com.universal.installer.installer.InstallProgress
import com.universal.installer.model.PackageDetails
import com.universal.installer.model.PackageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ShizukuInstaller(private val context: Context) {

    companion object {
        private const val BUF = 256 * 1024

        fun isAvailable(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

        fun hasPermission(): Boolean = runCatching {
            if (!isAvailable()) false
            else if (Shizuku.isPreV11()) false
            else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        fun isReady(): Boolean = isAvailable() && hasPermission()
    }

    fun install(details: PackageDetails): Flow<InstallProgress> = flow {
        val stageDir = File(context.cacheDir, "shizuku_stage_${System.currentTimeMillis()}").apply { mkdirs() }
        var boundConn: ServiceConnection? = null
        var serviceArgs: Shizuku.UserServiceArgs? = null
        var sessionId = -1
        var service: IShizukuInstaller? = null

        try {
            emit(InstallProgress.Progress(0.05f, "Đang kết nối dịch vụ Shizuku..."))
            val (svc, conn, args) = bindUserService()
            service = svc
            boundConn = conn
            serviceArgs = args

            emit(InstallProgress.Progress(0.15f, "Đang chuẩn bị gói cài đặt..."))
            val apkFiles = stagePackages(details, stageDir)
            if (apkFiles.isEmpty()) {
                throw IllegalStateException("Không tìm thấy tệp APK hợp lệ trong gói")
            }

            val totalApkSize = apkFiles.sumOf { it.length() }
            emit(InstallProgress.Progress(0.3f, "Đang tạo phiên cài đặt Shizuku..."))
            sessionId = svc.createSession(totalApkSize)
            if (sessionId < 0) {
                throw IllegalStateException("Không thể tạo phiên cài đặt qua Shizuku")
            }
            emit(InstallProgress.SessionCreated(sessionId))

            apkFiles.forEachIndexed { index, apkFile ->
                val progress = 0.35f + 0.5f * (index.toFloat() / apkFiles.size.coerceAtLeast(1))
                emit(InstallProgress.Progress(progress, "Đang nạp ${apkFile.name}..."))
                val pfd = ParcelFileDescriptor.open(apkFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val ok = pfd.use { descriptor ->
                    svc.writeApk(sessionId, apkFile.name, apkFile.length(), descriptor)
                }
                if (!ok) {
                    throw IllegalStateException("Lỗi khi ghi tệp ${apkFile.name} vào phiên Shizuku")
                }
            }

            emit(InstallProgress.Progress(0.92f, "Đang cài đặt qua Shizuku..."))
            val commitResult = svc.commitSession(sessionId)
            if (commitResult == "SUCCESS") {
                sessionId = -1
                emit(InstallProgress.Completed(details.packageName))
            } else {
                throw IllegalStateException(formatCommitError(commitResult))
            }
        } catch (e: Exception) {
            if (sessionId >= 0) {
                runCatching { service?.abandonSession(sessionId) }
            }
            emit(InstallProgress.Error("Cài đặt Shizuku thất bại: ${e.localizedMessage ?: "Lỗi không xác định"}"))
        } finally {
            if (boundConn != null && serviceArgs != null) {
                runCatching { Shizuku.unbindUserService(serviceArgs, boundConn, true) }
            }
            runCatching { stageDir.deleteRecursively() }
        }
    }.flowOn(Dispatchers.IO)

    private fun stagePackages(details: PackageDetails, stageDir: File): List<File> {
        val stagedApks = mutableListOf<File>()
        if (details.type == PackageType.APK) {
            val outFile = File(stageDir, "base.apk")
            context.contentResolver.openInputStream(details.fileUri)?.use { input ->
                FileOutputStream(outFile).use { out -> input.copyTo(out, BUF) }
            } ?: throw IllegalStateException("Không thể đọc tệp APK gốc")
            stagedApks.add(outFile)
            return stagedApks
        }

        val inputStream = context.contentResolver.openInputStream(details.fileUri)
            ?: throw IllegalStateException("Không thể mở gói nén")

        val obbDir: File? = if (details.obbs.isNotEmpty() && details.packageName.isNotEmpty()) {
            File(Environment.getExternalStorageDirectory(), "Android/obb/${details.packageName}")
                .apply { if (!exists()) mkdirs() }
        } else null

        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (obbDir != null && name.endsWith(".obb", ignoreCase = true)) {
                    FileOutputStream(File(obbDir, File(name).name)).use { out -> zip.copyTo(out, BUF) }
                } else if (name.endsWith(".apk", ignoreCase = true)) {
                    val cleanName = File(name).name.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
                    val outFile = File(stageDir, cleanName)
                    FileOutputStream(outFile).use { out -> zip.copyTo(out, BUF) }
                    stagedApks.add(outFile)
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return stagedApks
    }

    private suspend fun bindUserService(): Triple<IShizukuInstaller, ServiceConnection, Shizuku.UserServiceArgs> {
        val versionCode = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionCode
        }.getOrDefault(1)

        val args = Shizuku.UserServiceArgs(
            ComponentName(context, ShizukuUserService::class.java)
        )
            .daemon(false)
            .processNameSuffix("shizuku_installer")
            .debuggable(false)
            .version(versionCode)

        return withTimeout(10_000L) {
            suspendCancellableCoroutine { cont ->
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        if (binder != null && binder.pingBinder()) {
                            val iface = IShizukuInstaller.Stub.asInterface(binder)
                            if (cont.isActive) cont.resume(Triple(iface, this, args))
                        } else if (cont.isActive) {
                            cont.resumeWithException(IllegalStateException("Shizuku binder không phản hồi"))
                        }
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        if (cont.isActive) {
                            cont.resumeWithException(IllegalStateException("Mất kết nối dịch vụ Shizuku"))
                        }
                    }
                }
                cont.invokeOnCancellation {
                    runCatching { Shizuku.unbindUserService(args, connection, true) }
                }
                Shizuku.bindUserService(args, connection)
            }
        }
    }

    private fun formatCommitError(raw: String): String {
        return when {
            raw.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", ignoreCase = true) ||
                raw.contains("INSTALL_FAILED_VERSION_DOWNGRADE", ignoreCase = true) ->
                "Xung đột chữ ký hoặc hạ phiên bản so với ứng dụng đã cài. Vui lòng gỡ bản cũ trước. ($raw)"
            raw.contains("INSTALL_FAILED_INSUFFICIENT_STORAGE", ignoreCase = true) ->
                "Không đủ dung lượng bộ nhớ để cài đặt. ($raw)"
            else -> raw
        }
    }
}
