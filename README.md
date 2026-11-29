# Universal Installer for Android 🚀

[![Build Android APK](https://github.com/maptyphu/installer-apk-promax/actions/workflows/build-apk.yml/badge.svg)](https://github.com/maptyphu/installer-apk-promax/actions/workflows/build-apk.yml)
[![Release](https://img.shields.io/github/v/release/maptyphu/installer-apk-promax?color=blue&logo=github)](https://github.com/maptyphu/installer-apk-promax/releases)
[![License](https://img.shields.io/badge/License-All_Rights_Reserved-red.svg)](LICENSE)
[![Tải APK](https://img.shields.io/github/v/release/maptyphu/installer-apk-promax?label=T%E1%BA%A3i%20APK&color=green&logo=android)](https://github.com/maptyphu/installer-apk-promax/releases/latest)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-green.svg?logo=android)](https://android.com)

**Universal Installer** là ứng dụng Android mạnh mẽ, cho phép cài đặt tất cả các định dạng gói ứng dụng Android phổ biến hiện nay (`.apk`, `.xapk`, `.apks`, `.apkm`, `.zip`) chỉ với 1 cú chạm.

---

## 🌟 Tính năng nổi bật

- 📦 **Hỗ trợ toàn bộ định dạng gói:**
  - **APK (.apk)**: Cài đặt tệp APK đơn tiêu chuẩn.
  - **XAPK (.xapk)**: Tự động trích xuất Split APKs (`base.apk` + kiến trúc CPU `arm64-v8a`, ngôn ngữ, mật độ màn hình) và sao chép dữ liệu OBB vào đúng thư mục game (`/Android/obb/<package>/`).
  - **APKS (.apks)**: Hỗ trợ tệp chia tách do *Bundletool* hoặc *SAI (Split APKs Installer)* xuất ra.
  - **APKM (.apkm)**: Hỗ trợ định dạng đóng gói Bundle từ *APKMirror*.
  - **ZIP (.zip)**: Tự động quét và gom toàn bộ các tệp APK bên trong kho nén để cài đặt đồng bộ.
- ⚡ **Chuẩn Android PackageInstaller Session API:**
  - Cài đặt an toàn thông qua API hệ thống Android chính thức (`android.content.pm.PackageInstaller`).
  - Hỗ trợ đầy đủ từ **Android 8.0 (API 26)** đến **Android 14, 15 (API 35)**.
- 🎨 **Giao diện hiện đại Material 3 & Jetpack Compose:**
  - Thiết kế sạch sẽ, trực quan, hỗ trợ chế độ Tối (Dark Mode) và Động (Dynamic Color / Material You).
  - Hiển thị đầy đủ thông tin trước khi cài đặt: Tên ứng dụng, icon, Package Name, Version Code & Name, dung lượng, danh sách phân đoạn Split, tình trạng OBB.
- 📂 **Trình quản lý & Quét tệp tích hợp:**
  - Tự động phát hiện các tệp APK, XAPK, APKS có sẵn trong thư mục `Download` của máy.
  - Cài đặt nhanh với 1 chạm ngay trong ứng dụng.
- 🔗 **Liên kết ứng dụng toàn hệ thống:**
  - Mở trực tiếp khi người dùng chạm vào tệp `.apk`, `.xapk`, `.apks` trong bất kỳ trình quản lý tệp nào (ZArchiver, MiXplorer, Files, Chrome, Telegram...).

---

## 📥 Tải xuống & Cài đặt

1. Truy cập mục [**Releases**](https://github.com/maptyphu/installer-apk-promax/releases).
2. Tải về tệp `Universal-Installer-v1.0.0.apk`.
3. Cài đặt vào điện thoại hoặc máy tính bảng Android của bạn.
4. Mở ứng dụng, cấp quyền **Cài đặt ứng dụng không rõ nguồn** và **Quản lý tệp** để sử dụng toàn bộ tính năng.

---

## 🛠️ Cấu trúc dự án

```text
installer-apk-promax/
├── .github/workflows/
│   └── build-apk.yml          # GitHub Actions tự động build APK và tạo Release
├── app/
│   ├── src/main/
│   │   ├── java/com/universal/installer/
│   │   │   ├── installer/     # Bộ xử lý PackageInstaller Session API & OBB
│   │   │   ├── model/         # PackageModel, PackageDetails, InstallState
│   │   │   ├── parser/        # PackageArchiveParser (giải mã APK, XAPK, APKS, APKM)
│   │   │   ├── receiver/      # InstallResultReceiver (nhận kết quả cài đặt hệ thống)
│   │   │   ├── ui/            # Jetpack Compose UI (Screens, ViewModel, Theme)
│   │   │   ├── MainActivity.kt
│   │   │   └── UniversalInstallerApp.kt
│   │   ├── res/               # Vector icons, colors, themes, strings
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts
├── gradle/
├── build.gradle.kts
└── settings.gradle.kts
```

---

## 🔨 Hướng dẫn tự Build dự án (Local)

### Yêu cầu:
- JDK 17+
- Android SDK (API 35, Build-tools 35.0.0)

### Lệnh build:
```bash
# Build bản Debug:
./gradlew assembleDebug

# Build bản Release:
./gradlew assembleRelease
```
Tệp APK kết quả sẽ nằm tại: `app/build/outputs/apk/release/app-release.apk`.

---

## 📄 Bản quyền (License)

Copyright © 2026 maptyphu. **Bảo lưu mọi quyền (All Rights Reserved).**

Mã nguồn và ứng dụng thuộc sở hữu độc quyền của tác giả. Không được sao chép, chỉnh sửa, phân phối lại hoặc sử dụng cho mục đích khác khi chưa có sự cho phép bằng văn bản của tác giả. Chi tiết xem tại [LICENSE](LICENSE).
