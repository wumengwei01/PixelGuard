# Keep Shizuku UserService, AIDL interfaces, ShizukuProvider, BinderContainer, and reflection targets intact under R8
-keep class com.pixelguard.shizuku.** { *; }
-keep class com.pixelguard.core.shizuku.PixelGuardUserService { *; }
-keepclasseswithmembers class * extends com.pixelguard.shizuku.IPixelGuardService$Stub {
    public <init>(...);
}
-keep class com.pixelguard.core.system.** { *; }
-keep class rikka.shizuku.** { *; }
-keep class rikka.sui.** { *; }
-keep class moe.shizuku.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Suppress R8 warnings for hidden Android framework APIs accessed reflectively via Shizuku
-dontwarn android.os.ServiceManager
-dontwarn android.app.ActivityManagerNative
-dontwarn android.app.IActivityManager
-dontwarn android.app.IActivityManager$Stub
-dontwarn android.app.usage.IUsageStatsManager
-dontwarn android.app.usage.IUsageStatsManager$Stub
-dontwarn rikka.shizuku.**
-dontwarn rikka.sui.**
-dontwarn moe.shizuku.**
-dontwarn org.lsposed.hiddenapibypass.**
