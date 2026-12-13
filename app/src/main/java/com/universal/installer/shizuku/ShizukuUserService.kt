package com.universal.installer.shizuku

import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged process (shell UID 2000 or root UID 0)
 * to execute `pm install-create` / `pm install-write` / `pm install-commit`,
 * bypassing OEM PackageInstaller UI/session restrictions (e.g. iQOO OriginOS, MIUI).
 */
class ShizukuUserService : IShizukuInstaller.Stub() {

    private companion object {
        const val TAG = "ShizukuUserService"
        const val BUF_SIZE = 256 * 1024
        val SESSION_ID_REGEX = Regex("\\[(\\d+)]")
    }

    override fun createSession(totalSize: Long): Int {
        return try {
            val cmd = mutableListOf("pm", "install-create", "-r")
            if (totalSize > 0) {
                cmd.add("-S")
                cmd.add(totalSize.toString())
            }
            val process = ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use(BufferedReader::readText)
            val exitCode = process.waitFor()
            if (exitCode != 0) {
                Log.e(TAG, "pm install-create failed ($exitCode): $output")
                return -1
            }
            val match = SESSION_ID_REGEX.find(output)
            match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: -1
        } catch (e: Exception) {
            Log.e(TAG, "createSession error", e)
            -1
        }
    }

    override fun writeApk(
        sessionId: Int,
        splitName: String,
        sizeBytes: Long,
        pfd: ParcelFileDescriptor?
    ): Boolean {
        if (pfd == null) return false
        return try {
            val cmd = mutableListOf("pm", "install-write")
            if (sizeBytes > 0) {
                cmd.add("-S")
                cmd.add(sizeBytes.toString())
            }
            cmd.add(sessionId.toString())
            cmd.add(splitName)
            cmd.add("-")

            val process = ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start()

            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                process.outputStream.use { out ->
                    val buffer = ByteArray(BUF_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }

            val output = process.inputStream.bufferedReader().use(BufferedReader::readText)
            val exitCode = process.waitFor()
            if (exitCode != 0) {
                Log.e(TAG, "pm install-write failed ($exitCode): $output")
            }
            exitCode == 0
        } catch (e: Exception) {
            Log.e(TAG, "writeApk error", e)
            runCatching { pfd.close() }
            false
        }
    }

    override fun commitSession(sessionId: Int): String {
        return try {
            val process = ProcessBuilder("pm", "install-commit", sessionId.toString())
                .redirectErrorStream(true)
                .start()
            val output = InputStreamReader(process.inputStream).buffered().use(BufferedReader::readText).trim()
            val exitCode = process.waitFor()
            if (exitCode == 0 && (output.isEmpty() || output.contains("Success", ignoreCase = true))) {
                "SUCCESS"
            } else {
                output.ifEmpty { "Mã lỗi thoát: $exitCode" }
            }
        } catch (e: Exception) {
            e.localizedMessage ?: "Lỗi commit phiên Shizuku"
        }
    }

    override fun abandonSession(sessionId: Int) {
        runCatching {
            ProcessBuilder("pm", "install-abandon", sessionId.toString())
                .redirectErrorStream(true)
                .start()
                .waitFor()
        }
    }

    override fun destroy() {
        exitProcess(0)
    }
}
