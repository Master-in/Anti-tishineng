package com.google.android.datatransport;

import android.content.Context;

import java.util.Map;

/**
 * 与体适能 2.0.26 反编译结果完全一致的 JNI 声明类。
 * 原 APK 的 libtsnsecret.so 通过 JNI_OnLoad 动态注册这些 native 方法，
 * Java 侧只负责声明同名方法；静态块加载 libtsnsecret.so。
 */
public final class Transform {
    public static final Transform INSTANCE = new Transform();

    public final native String a(Context context);

    public final native boolean d(Context context);

    public final native int e(Context context);

    public final native String f(Context context);

    public final native String g(Context context);

    public final native String h(Context context);

    public final native String i(Context context);

    public final native String k(Context context, String str);

    public final native String n(byte[] bArr);

    public final native byte[] o(String str);

    public final native byte[] p(byte[] bArr, byte[] bArr2);

    public final native String r(Context context, String str, Map<String, String> map);

    public final native String[] s(Context context, String str, String str2, String str3);

    public final native String t(Context context, String str, String str2);

    public final native String u(Context context, String str, String str2, String str3);

    public final native String v(Context context, String str, String str2);

    public final native String w(Context context, String str, Map<String, String> map);

    public final native String x(Context context);

    public final native String y(Context context, String str);

    static {
        System.loadLibrary("tsnsecret");
    }

    private Transform() {
    }
}
