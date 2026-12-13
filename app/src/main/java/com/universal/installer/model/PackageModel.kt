package com.universal.installer.model

import android.graphics.Bitmap
import android.net.Uri

enum class PackageType(val displayName: String, val extension: String) {
    APK("APK", "apk"),
    XAPK("XAPK (Split APK + OBB)", "xapk"),
    APKS("APKS (Bundletool Split)", "apks"),
    APKM("APKM (APKMirror Bundle)", "apkm"),
    ZIP("ZIP (APK Archive)", "zip"),
    UNKNOWN("Unknown Format", "")
}

data class SplitInfo(
    val name: String,
    val size: Long,
    val isBase: Boolean = false
)

data class ObbInfo(
    val name: String,
    val relativePath: String,
    val size: Long
)

data class PackageDetails(
    val fileName: String,
    val fileUri: Uri,
    val type: PackageType,
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val icon: Bitmap? = null,
    val totalSize: Long = 0L,
    val splits: List<SplitInfo> = emptyList(),
    val obbs: List<ObbInfo> = emptyList(),
    val minSdk: Int = 0,
    val targetSdk: Int = 0
)

sealed class InstallState {
    object Idle : InstallState()
    data class Parsing(val progress: Float = 0f, val message: String = "Đang kiểm tra gói...") : InstallState()
    data class Parsed(val details: PackageDetails) : InstallState()
    data class Installing(val progress: Float = 0f, val currentStep: String = "Đang cài đặt...") : InstallState()
    data class Success(val packageName: String, val appName: String) : InstallState()
    data class Error(
        val message: String,
        val details: String? = null,
        // true: phiên cài đặt bị ROM hủy, người dùng có thể tự chọn mở trình cài đặt hệ thống
        val canUseSystemInstaller: Boolean = false
    ) : InstallState()
}
