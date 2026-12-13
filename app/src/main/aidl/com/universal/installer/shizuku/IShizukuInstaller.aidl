package com.universal.installer.shizuku;

import android.os.ParcelFileDescriptor;

interface IShizukuInstaller {
    int createSession(long totalSize);
    boolean writeApk(int sessionId, String splitName, long sizeBytes, in ParcelFileDescriptor pfd);
    String commitSession(int sessionId);
    void abandonSession(int sessionId);
    void destroy();
}
