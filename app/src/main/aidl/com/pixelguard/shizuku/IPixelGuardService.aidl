package com.pixelguard.shizuku;

interface IPixelGuardService {
    // Shizuku reserved transaction code to terminate remote UserService cleanly
    void destroy() = 16777114;

    int getUid() = 1;
    String forceStopPackage(String packageName, int userId) = 2;
    String setBackgroundRestricted(String packageName, int userId, boolean restricted) = 3;
    String setWakeLockRestricted(String packageName, int userId, boolean restricted) = 4;
    String getBackgroundRestrictionMode(String packageName, int userId) = 5;
    String setStandbyBucket(String packageName, int userId, String bucketName) = 6;
    String getStandbyBucket(String packageName, int userId) = 7;
    String setLowPowerMode(boolean enabled) = 8;
    String setPeakRefreshRate(float hz) = 9;
    String getPeakRefreshRate() = 10;
    String dumpProcesses() = 11;
    String dumpServices() = 12;
    String dumpAlarms() = 13;
    String dumpPower() = 14;
    String getTopResumedPackage() = 15;
    String killAllBackgroundProcesses() = 16;
    String sendTrimMemory(String packageName, String level) = 17;
    String readProcMemInfo() = 18;
    String forceStopAndLockPackage(String packageName, int userId) = 19;
    String dumpBattery() = 20;
    String readHyperOsPowerState() = 21;
    String setHyperOsPowerMode(String mode) = 22;
}
