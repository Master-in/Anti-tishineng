# ===== 体适能 native 加密库（libtsnsecret.so）=====
# JNI_OnLoad 里 RegisterNatives 绑定类名/方法名/签名，必须原样保留
-keep class com.google.android.datatransport.Transform { *; }
-keep class com.google.android.datatransport.** { *; }

# ===== 应用自身 =====
-keep class com.runcraft.app.** { *; }

# ===== 高德 2D 地图（含反射使用的内部类）=====
-keep class com.amap.api.** { *; }
# map2d 6.0.0 会按类和 APSService 是否存在选择可选的独立定位桥接。
# 本应用只使用系统单次定位，不启用该桥接；不要隐藏其他缺类错误。
-dontwarn com.amap.api.location.AMapLocation
-dontwarn com.amap.api.location.AMapLocationClient
-dontwarn com.amap.api.location.AMapLocationClientOption
-dontwarn com.amap.api.location.AMapLocationClientOption$AMapLocationMode
-dontwarn com.amap.api.location.AMapLocationListener

# 保留注解、泛型签名、内部类等
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*,Exceptions
