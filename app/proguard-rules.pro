# ===== 体适能 native 加密库（libtsnsecret.so）=====
# JNI_OnLoad 里 RegisterNatives 绑定类名/方法名/签名，必须原样保留
-keep class com.google.android.datatransport.Transform { *; }
-keep class com.google.android.datatransport.** { *; }

# ===== 应用自身 =====
-keep class com.runcraft.app.** { *; }

# ===== 高德地图 SDK（反射 + JNI）=====
-keep class com.amap.api.** { *; }
-keep class com.autonavi.** { *; }
-keep class com.loc.** { *; }
-dontwarn com.amap.api.**
-dontwarn com.autonavi.**

# 保留注解、泛型签名、内部类等
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,Exceptions
