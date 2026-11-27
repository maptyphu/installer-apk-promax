package com.universal.installer.parser

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.universal.installer.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

object PackageArchiveParser {

    suspend fun parseUri(context: Context, uri: Uri): Result<PackageDetails> = withContext(Dispatchers.IO) {
        try {
            val fileName = getFileName(context, uri) ?: "unknown_package"
            val fileType = detectPackageType(fileName)
            val fileSize = getFileSize(context, uri)

            if (fileType == PackageType.APK) {
                parseSingleApk(context, uri, fileName, fileSize)
            } else {
                parseZipArchive(context, uri, fileName, fileType, fileSize)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun detectPackageType(fileName: String): PackageType {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".apk") -> PackageType.APK
            lower.endsWith(".xapk") -> PackageType.XAPK
            lower.endsWith(".apks") -> PackageType.APKS
            lower.endsWith(".apkm") -> PackageType.APKM
            lower.endsWith(".zip") -> PackageType.ZIP
            else -> PackageType.UNKNOWN
        }
    }

    private fun parseSingleApk(
        context: Context,
        uri: Uri,
        fileName: String,
        fileSize: Long
    ): Result<PackageDetails> {
        val cacheDir = context.cacheDir
        val tempApk = File(cacheDir, "temp_parse_${System.currentTimeMillis()}.apk")

        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempApk).use { output ->
                    input.copyTo(output)
                }
            } ?: return Result.failure(Exception("Không thể đọc tệp APK"))

            val pm = context.packageManager
            val packageInfo = pm.getPackageArchiveInfo(tempApk.absolutePath, PackageManager.GET_META_DATA)
                ?: return Result.failure(Exception("Không thể giải mã cấu trúc tệp APK"))

            val appInfo = packageInfo.applicationInfo
                ?: return Result.failure(Exception("Không tìm thấy thông tin ứng dụng trong tệp APK"))
            appInfo.sourceDir = tempApk.absolutePath
            appInfo.publicSourceDir = tempApk.absolutePath

            val appName = try {
                appInfo.loadLabel(pm).toString()
            } catch (e: Exception) {
                packageInfo.packageName
            }

            val iconBitmap = try {
                drawableToBitmap(appInfo.loadIcon(pm))
            } catch (e: Exception) {
                null
            }

            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }

            val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                appInfo.minSdkVersion
            } else {
                0
            }

            val details = PackageDetails(
                fileName = fileName,
                fileUri = uri,
                type = PackageType.APK,
                packageName = packageInfo.packageName,
                appName = appName,
                versionName = packageInfo.versionName ?: "1.0",
                versionCode = versionCode,
                icon = iconBitmap,
                totalSize = fileSize,
                splits = listOf(SplitInfo(name = fileName, size = fileSize, isBase = true)),
                obbs = emptyList(),
                minSdk = minSdk,
                targetSdk = appInfo.targetSdkVersion
            )

            return Result.success(details)
        } finally {
            if (tempApk.exists()) {
                tempApk.delete()
            }
        }
    }

    private fun parseZipArchive(
        context: Context,
        uri: Uri,
        fileName: String,
        fileType: PackageType,
        fileSize: Long
    ): Result<PackageDetails> {
        val splits = mutableListOf<SplitInfo>()
        val obbs = mutableListOf<ObbInfo>()
        var manifestJsonString: String? = null
        var baseApkTempFile: File? = null

        val cacheDir = context.cacheDir
        val tempBaseApk = File(cacheDir, "temp_base_${System.currentTimeMillis()}.apk")

        try {
            context.contentResolver.openInputStream(uri)?.use { rawInput ->
                ZipInputStream(rawInput).use { zip ->
                    var entry: ZipEntry? = zip.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        val size = if (entry.size > 0) entry.size else 0L

                        when {
                            name.equals("manifest.json", ignoreCase = true) -> {
                                manifestJsonString = zip.bufferedReader().readText()
                            }
                            name.endsWith(".obb", ignoreCase = true) || name.contains("Android/obb/", ignoreCase = true) -> {
                                obbs.add(ObbInfo(name = File(name).name, relativePath = name, size = size))
                            }
                            name.endsWith(".apk", ignoreCase = true) -> {
                                val isBase = name.contains("base", ignoreCase = true) || splits.isEmpty()
                                splits.add(SplitInfo(name = name, size = size, isBase = isBase))

                                // If this looks like the base apk, dump it temporarily to read metadata
                                if (baseApkTempFile == null && (name.contains("base", ignoreCase = true) || splits.size == 1)) {
                                    FileOutputStream(tempBaseApk).use { out ->
                                        zip.copyTo(out)
                                    }
                                    baseApkTempFile = tempBaseApk
                                }
                            }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            } ?: return Result.failure(Exception("Không thể đọc tệp gói"))

            if (splits.isEmpty()) {
                return Result.failure(Exception("Không tìm thấy tệp APK nào bên trong gói nén"))
            }

            // Parse metadata from extracted base APK or manifest.json
            var packageName = ""
            var appName = ""
            var versionName = ""
            var versionCode = 0L
            var iconBitmap: Bitmap? = null
            var minSdk = 0
            var targetSdk = 0

            if (manifestJsonString != null) {
                try {
                    val json = JSONObject(manifestJsonString)
                    packageName = json.optString("package_name", "")
                    appName = json.optString("name", "")
                    versionName = json.optString("version_name", "")
                    versionCode = json.optLong("version_code", 0L)
                    minSdk = json.optInt("min_sdk_version", 0)
                    targetSdk = json.optInt("target_sdk_version", 0)
                } catch (e: Exception) {
                    // Fallback to apk inspection
                }
            }

            if (baseApkTempFile != null && baseApkTempFile.exists() && baseApkTempFile.length() > 0) {
                val pm = context.packageManager
                val packageInfo = pm.getPackageArchiveInfo(baseApkTempFile.absolutePath, PackageManager.GET_META_DATA)
                if (packageInfo != null) {
                    val appInfo = packageInfo.applicationInfo
                ?: return Result.failure(Exception("Không tìm thấy thông tin ứng dụng trong tệp APK"))
                    appInfo.sourceDir = baseApkTempFile.absolutePath
                    appInfo.publicSourceDir = baseApkTempFile.absolutePath

                    if (packageName.isEmpty()) packageName = packageInfo.packageName
                    if (appName.isEmpty()) {
                        appName = try {
                            appInfo.loadLabel(pm).toString()
                        } catch (e: Exception) {
                            packageInfo.packageName
                        }
                    }
                    if (versionName.isEmpty()) versionName = packageInfo.versionName ?: "1.0"
                    if (versionCode == 0L) {
                        versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            packageInfo.longVersionCode
                        } else {
                            @Suppress("DEPRECATION")
                            packageInfo.versionCode.toLong()
                        }
                    }
                    if (iconBitmap == null) {
                        iconBitmap = try {
                            drawableToBitmap(appInfo.loadIcon(pm))
                        } catch (e: Exception) {
                            null
                        }
                    }
                    if (minSdk == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        minSdk = appInfo.minSdkVersion
                    }
                    if (targetSdk == 0) {
                        targetSdk = appInfo.targetSdkVersion
                    }
                }
            }

            if (packageName.isEmpty()) {
                packageName = fileName.substringBeforeLast(".")
            }
            if (appName.isEmpty()) {
                appName = packageName
            }

            val details = PackageDetails(
                fileName = fileName,
                fileUri = uri,
                type = fileType,
                packageName = packageName,
                appName = appName,
                versionName = if (versionName.isNotEmpty()) versionName else "1.0",
                versionCode = versionCode,
                icon = iconBitmap,
                totalSize = fileSize,
                splits = splits,
                obbs = obbs,
                minSdk = minSdk,
                targetSdk = targetSdk
            )

            return Result.success(details)
        } finally {
            if (tempBaseApk.exists()) {
                tempBaseApk.delete()
            }
        }
    }

    fun getFileName(context: Context, uri: Uri): String? {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    return cursor.getString(nameIndex)
                }
            }
        }
        return uri.path?.let { File(it).name }
    }

    private fun getFileSize(context: Context, uri: Uri): Long {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex != -1 && cursor.moveToFirst()) {
                    return cursor.getLong(sizeIndex)
                }
            }
        }
        return uri.path?.let { File(it).length() } ?: 0L
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }

        val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else 96
        val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else 96

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
