package com.runcraft.app;

import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.util.Base64;

import com.google.android.datatransport.Transform;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Cipher;

/**
 * 体适能 2.0.27 协议客户端。
 *
 * 全部加密/签名都走原版 libtsnsecret.so 的 Transform（JNI_OnLoad 动态注册）：
 *   Transform.s(ctx, token, timestamp, json) -> String[]{?, key, param}   // 加密业务参数
 *   Transform.t(ctx, data, param)           -> String                    // 解密响应 data
 *   Transform.u(ctx, appId, token, ts)      -> appId（动态）
 *   Transform.v(ctx, token, ts)             -> appSecret（动态）
 *   Transform.r(ctx, token, map)            -> sign（动态）
 *   Transform.o/p/n                         -> RSA 公钥解析 / 加密 / Base64
 *
 * 头：Authorization(Bearer + Basic)、school、Cookie: host=<schoolId>、uniqueCode、
 *     channel=Android、type、appVersion、timestamp、sign。
 */
public final class Api27 {

    private static final int TIMEOUT_MS = 30000;
    /** ug4 里 Basic 用的固定串（schoolId:固定串 后做 Base64）。 */
    private static final String BASIC_SECRET = "zp0tamWSX8N1ZiRiViQJJcyqnCfVIItL";

    private Api27() {
    }

    /* ============================ 数据类 ============================ */

    public static class Session {
        public String server = "";
        public String schoolId = "";
        public String schoolCode = "a";
        public String appId = "";
        public String token = "";
        public String userId = "";
        public String userNumber = "";
        public String refreshToken = "";
        public String deptId = "";
        public String username = "";
        public String userType = "student";
    }

    public static class HttpResult {
        public int code;
        public String body = "";
        public String error;

        public JSONObject json() {
            try {
                return new JSONObject(body);
            } catch (Exception e) {
                return null;
            }
        }
    }

    public static class LoginResult {
        public boolean ok;
        public String message = "";
        public String raw = "";
        public Session session = new Session();
        public boolean nativeOk;
        public String publicKey = "";
    }

    public static class SettingResult {
        public boolean ok;
        public String message = "";
        public String raw = "";
        public JSONObject data;
        public String identify = "";
        public String key = "";
        public String param = "";
    }

    public static class UploadResult {
        public boolean ok;
        public String message = "";
        public String raw = "";
        public JSONObject data;
    }

    /* ============================ 基础工具 ============================ */

    public static String normalizeServer(String s) {
        if (s == null || s.trim().isEmpty()) {
            return "https://m.boxkj.com/";
        }
        String v = s.trim();
        if (!v.startsWith("http://") && !v.startsWith("https://")) {
            v = "https://" + v;
        }
        if (!v.endsWith("/")) {
            v = v + "/";
        }
        return v;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (Exception e) {
            return s == null ? "" : s;
        }
    }

    private static Context appCtx(Context ctx) {
        Context c = ctx.getApplicationContext();
        return c == null ? ctx : c;
    }

    public static String uniqueCode(Context ctx) {
        try {
            String id = Settings.Secure.getString(appCtx(ctx).getContentResolver(), Settings.Secure.ANDROID_ID);
            if (id != null && !id.isEmpty()) {
                return md5Hex(id);
            }
        } catch (Throwable ignored) {
        }
        return "android";
    }

    private static String md5Hex(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b & 0xFF));
            }
            return sb.toString();
        } catch (Exception e) {
            return s;
        }
    }

    /** 原版 xh5.d()：Build.MANUFACTURER 首字母大写（searchSchool 的 model 参数）。 */
    private static String manufacturer() {
        String m = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        if (m.isEmpty()) {
            return m;
        }
        return Character.toUpperCase(m.charAt(0)) + m.substring(1);
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return "";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** 原版 xh5.e()：Build.MODEL 以 MANUFACTURER 开头时首字母大写，否则原样。 */
    private static String deviceModel() {
        String man = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        String model = Build.MODEL == null ? "" : Build.MODEL;
        return model.startsWith(man) ? capitalize(model) : model;
    }

    /** 原版 pp1.d()：HarmonyOS 检测（反射 com.huawei.system.BuildEx.getOsBrand 含 "Harmony"）。 */
    private static boolean isHarmonyOs() {
        try {
            Class<?> cls = Class.forName("com.huawei.system.BuildEx");
            Object v = cls.getMethod("getOsBrand").invoke(null);
            return v != null && v.toString().toLowerCase().contains("harmony");
        } catch (Throwable t) {
            return false;
        }
    }

    /** 原版 pp1.b()：HarmonyOS 版本号（系统属性 hw_sc.build.platform.version）。 */
    private static String harmonyVersion() {
        try {
            Class<?> cls = Class.forName("android.os.SystemProperties");
            Object v = cls.getDeclaredMethod("get", String.class).invoke(null, "hw_sc.build.platform.version");
            return v == null ? "" : v.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    /** 原版 xh5.f()：系统名（HarmonyOS / Android）。 */
    private static String deviceSystem() {
        return isHarmonyOs() ? "HarmonyOS" : "Android";
    }

    /** 原版 xh5.c()：系统版本（HarmonyOS 版本，否则 Build.VERSION.RELEASE）。 */
    private static String deviceSystemVersion() {
        if (isHarmonyOs()) {
            String hv = harmonyVersion();
            if (!hv.isEmpty()) return hv;
        }
        return Build.VERSION.RELEASE == null ? "" : Build.VERSION.RELEASE;
    }

    private static String nativeVersionName(Context ctx) {
        try {
            String v = Transform.INSTANCE.f(appCtx(ctx));
            if (v != null && !v.isEmpty()) {
                return v;
            }
        } catch (Throwable ignored) {
        }
        return "2.0.26";
    }

    private static int nativeVersionCode(Context ctx) {
        try {
            int v = Transform.INSTANCE.e(appCtx(ctx));
            if (v > 0) {
                return v;
            }
        } catch (Throwable ignored) {
        }
        return 20260;
    }

    private static String nativeSignatureMd5(Context ctx) {
        try {
            String v = Transform.INSTANCE.a(appCtx(ctx));
            if (v != null) {
                return v;
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    /** fe.a.a() 的公共参数，字段名/类型对齐原版 Gson 输出（versionCode 为数字）。 */
    public static LinkedHashMap<String, Object> commonParams(Context ctx) {
        LinkedHashMap<String, Object> m = new LinkedHashMap<>();
        m.put("appType", "Android");
        // 用已知常量（与原版 native 返回值一致），避免在 doFinish 主线程里再调 native
        m.put("versionCode", 20260);
        m.put("versionName", "2.0.26");
        m.put("signatureMD5", "7F:C0:22:E6:7C:7D:2A:CC:C3:C8:77:0A:46:13:8D:C3");
        // 设备信息取运行机器的真实值（对齐原版 fe.a.a() → xh5.d()/e()/f()/c()）
        m.put("brand", manufacturer());
        m.put("model", deviceModel());
        m.put("system", deviceSystem());
        m.put("version", deviceSystemVersion());
        m.put("uniqueCode", uniqueCode(ctx));
        return m;
    }

    /* ============================ HTTP ============================ */

    private static void addBaseHeaders(HttpURLConnection conn, Context ctx, Session s) {
        // 原版 ug4：school 头 / Cookie host / Basic 用户名 都是 vq2.J() = schoolCode
        // 原版 uh3.m() 默认 schoolCode = "a"（未选校时 ug4 的 school/Cookie/Basic 都用它）
        String school = (s.schoolCode != null && !s.schoolCode.isEmpty()) ? s.schoolCode : "a";
        String basic = Base64.encodeToString((school + ":" + BASIC_SECRET).getBytes(StandardCharsets.UTF_8),
                Base64.NO_WRAP);
        if (s.token != null && !s.token.isEmpty()) {
            conn.addRequestProperty("Authorization", "Bearer " + s.token);
        } else {
            // 原版 ug4：addHeader("Authorization", "Basic  " + base64(school:secret))，注意是两个空格
            conn.addRequestProperty("Authorization", "Basic  " + basic);
        }
        conn.setRequestProperty("school", school);
        conn.setRequestProperty("Cookie", "host=" + school);
        conn.setRequestProperty("uniqueCode", uniqueCode(ctx));
        conn.setRequestProperty("channel", "Android");
        conn.setRequestProperty("type", s.userType == null ? "student" : s.userType);
        conn.setRequestProperty("appVersion", "2.0.26");
        conn.setRequestProperty("User-Agent", "okhttp/4.9.0");
        conn.setRequestProperty("Connection", "Keep-Alive");
    }

    private static HttpResult read(HttpURLConnection conn) throws Exception {
        HttpResult r = new HttpResult();
        r.code = conn.getResponseCode();
        InputStream is = r.code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (is == null) {
            r.body = "";
            return r;
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        is.close();
        r.body = bos.toString("UTF-8");
        return r;
    }

    /** 带原生动态签名的 GET。query 已含 key/param 等业务字段。 */
    public static HttpResult signedGet(Context ctx, Session s, String path, LinkedHashMap<String, String> query,
                                       String timestamp) {
        HttpResult r = new HttpResult();
        HttpURLConnection conn = null;
        try {
            // 先触发 native 的包信息/版本读取，确保内部状态就绪
            try { Transform.INSTANCE.a(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.e(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.f(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.x(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.i(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.g(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.h(appCtx(ctx)); } catch (Throwable ignored) { }
            String ts = timestamp == null ? String.valueOf(System.currentTimeMillis()) : timestamp;
            String aId = "";
            String aSec = "";
            String sign = "";
            try {
                aId = Transform.INSTANCE.u(appCtx(ctx), s.appId, s.token, ts);
            } catch (Throwable ignored) {
            }
            try {
                aSec = Transform.INSTANCE.v(appCtx(ctx), s.token, ts);
            } catch (Throwable ignored) {
            }
            LinkedHashMap<String, String> sm = new LinkedHashMap<>(query);
            sm.put("appId", aId == null ? "" : aId);
            sm.put("appSecret", aSec == null ? "" : aSec);
            try {
                sign = Transform.INSTANCE.r(appCtx(ctx), s.token, sm);
            } catch (Throwable ignored) {
            }
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : query.entrySet()) {
                if (sb.length() > 0) {
                    sb.append('&');
                }
                sb.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
            }
            android.util.Log.d("RC3", "GET " + normalizeServer(s.server) + path + " q=" + sb
                    + " tokenLen=" + (s.token == null ? -1 : s.token.length())
                    + " school=[" + s.schoolId + "] code=[" + s.schoolCode + "] appIdCfg=[" + s.appId + "]"
                    + " aIdLen=" + (aId == null ? -1 : aId.length())
                    + " aSecLen=" + (aSec == null ? -1 : aSec.length())
                    + " signLen=" + (sign == null ? -1 : sign.length())
                    + " sign=" + sign + " ts=" + ts);
            String url = normalizeServer(s.server) + path + (sb.length() > 0 ? "?" + sb : "");
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Accept", "application/json");
            addBaseHeaders(conn, ctx, s);
            conn.setRequestProperty("timestamp", ts);
            if (sign != null && !sign.isEmpty()) {
                conn.setRequestProperty("sign", sign);
            }
            r = read(conn);
        } catch (Exception e) {
            r.error = e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return r;
    }

    /** 不带 timestamp/sign 的 GET（用于验证未登录的选校接口是否接受无签名请求）。 */
    public static HttpResult plainGet(Context ctx, Session s, String path, LinkedHashMap<String, String> query) {
        HttpResult r = new HttpResult();
        HttpURLConnection conn = null;
        try {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : query.entrySet()) {
                if (sb.length() > 0) {
                    sb.append('&');
                }
                sb.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
            }
            String url = normalizeServer(s.server) + path + (sb.length() > 0 ? "?" + sb : "");
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Accept", "application/json");
            addBaseHeaders(conn, ctx, s);
            r = read(conn);
        } catch (Exception e) {
            r.error = e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return r;
    }

    /** 带原生动态签名的 POST form。form 已含 key/param。 */
    public static HttpResult signedPostForm(Context ctx, Session s, String path, LinkedHashMap<String, String> form,
                                            String timestamp) {
        HttpResult r = new HttpResult();
        HttpURLConnection conn = null;
        try {
            try { Transform.INSTANCE.a(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.e(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.f(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.x(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.i(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.g(appCtx(ctx)); } catch (Throwable ignored) { }
            try { Transform.INSTANCE.h(appCtx(ctx)); } catch (Throwable ignored) { }
            String ts = timestamp == null ? String.valueOf(System.currentTimeMillis()) : timestamp;
            String aId = "";
            String aSec = "";
            String sign = "";
            try {
                aId = Transform.INSTANCE.u(appCtx(ctx), s.appId, s.token, ts);
            } catch (Throwable ignored) {
            }
            try {
                aSec = Transform.INSTANCE.v(appCtx(ctx), s.token, ts);
            } catch (Throwable ignored) {
            }
            // OkHttp FormBody.value(i) 返回的是 percent-encoded 值，原版签名 map 用的就是它
            LinkedHashMap<String, String> encodedForm = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : form.entrySet()) {
                encodedForm.put(enc(e.getKey()), enc(e.getValue()));
            }
            // 原版 ug4：签名 map 用 OkHttp FormBody.value(i)，即 @Field 传入的一次编码值（不是二次编码后的请求体值）
            LinkedHashMap<String, String> sm = new LinkedHashMap<>(form);
            sm.put("appId", aId == null ? "" : aId);
            sm.put("appSecret", aSec == null ? "" : aSec);
            try {
                sign = Transform.INSTANCE.r(appCtx(ctx), s.token, sm);
            } catch (Throwable ignored) {
            }
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : encodedForm.entrySet()) {
                if (sb.length() > 0) {
                    sb.append('&');
                }
                sb.append(e.getKey()).append('=').append(e.getValue());
            }
            byte[] data = sb.toString().getBytes(StandardCharsets.UTF_8);
            conn = (HttpURLConnection) new URL(normalizeServer(s.server) + path).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setDoInput(true);
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            addBaseHeaders(conn, ctx, s);
            conn.setRequestProperty("timestamp", ts);
            if (sign != null && !sign.isEmpty()) {
                conn.setRequestProperty("sign", sign);
            }
            OutputStream os = conn.getOutputStream();
            os.write(data);
            os.flush();
            os.close();
            r = read(conn);
        } catch (Exception e) {
            r.error = e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return r;
    }

    /* ============================ 登录 ============================ */

    private static String deepFindKey(Object o) {
        if (o == null) {
            return "";
        }
        if (o instanceof String) {
            String s = ((String) o).trim();
            if (s.isEmpty() || "null".equals(s)) {
                return "";
            }
            String compact = s.replace("\n", "").replace("\r", "").replace(" ", "");
            if (compact.contains("BEGIN PUBLIC KEY")) {
                return s;
            }
            if (compact.length() >= 80 && compact.startsWith("MI") && compact.matches("[A-Za-z0-9+/=]+")) {
                return s;
            }
            if (s.startsWith("{")) {
                try {
                    return deepFindKey(new JSONObject(s));
                } catch (Exception e) {
                    return "";
                }
            }
            return "";
        }
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            String[] keys = {"publicKey", "rsaPublicKey", "public_key", "rsa_public_key", "key", "value", "data", "result"};
            for (String k : keys) {
                if (j.has(k)) {
                    String r = deepFindKey(j.opt(k));
                    if (!r.isEmpty()) {
                        return r;
                    }
                }
            }
            java.util.Iterator<String> it = j.keys();
            while (it.hasNext()) {
                String r = deepFindKey(j.opt(it.next()));
                if (!r.isEmpty()) {
                    return r;
                }
            }
        }
        return "";
    }

    private static String nativeEncryptPassword(String password, String publicKey) throws Exception {
        Transform t = Transform.INSTANCE;
        byte[] keyBytes = t.o(publicKey);
        if (keyBytes == null || keyBytes.length == 0) {
            throw new IllegalStateException("Transform.o 返回空");
        }
        byte[] enc = t.p(password.getBytes(StandardCharsets.UTF_8), keyBytes);
        if (enc == null || enc.length == 0) {
            throw new IllegalStateException("Transform.p 返回空");
        }
        String s = t.n(enc);
        if (s == null || s.isEmpty()) {
            throw new IllegalStateException("Transform.n 返回空");
        }
        return s;
    }

    private static String javaRsaEncrypt(String password, String publicKey) throws Exception {
        String body = publicKey.trim();
        body = body.replace("-----BEGIN PUBLIC KEY-----", "");
        body = body.replace("-----END PUBLIC KEY-----", "");
        body = body.replace("\n", "").replace("\r", "").replace(" ", "");
        byte[] der = Base64.decode(body, Base64.DEFAULT);
        PublicKey pub = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.ENCRYPT_MODE, pub);
        byte[] enc = cipher.doFinal(password.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(enc, Base64.NO_WRAP);
    }

    private static String pick(String... vals) {
        for (String v : vals) {
            if (v != null && !v.isEmpty() && !"null".equals(v)) {
                return v;
            }
        }
        return "";
    }

    /**
     * 2.0.27 账号密码登录：
     *   GET rsa-public-key -> RSA 密码 -> POST app/login?username&password=RSA:..&grant_type=password&type=app&appType=stuApp
     */
    public static LoginResult login(Context ctx, String server, String schoolId, String schoolCode,
                                    String username, String password, String appId, String userType) {
        LoginResult lr = new LoginResult();
        lr.session.server = normalizeServer(server);
        lr.session.schoolId = schoolId == null ? "" : schoolId.trim();
        lr.session.schoolCode = schoolCode == null || schoolCode.trim().isEmpty() ? "a" : schoolCode.trim();
        lr.session.appId = appId == null ? "" : appId.trim();
        lr.session.userType = userType == null || userType.isEmpty() ? "student" : userType;
        lr.session.userNumber = username == null ? "" : username.trim();
        String base = lr.session.server;

        // 1) 公钥
        String rsaErr = "";
        HttpResult kr;
        try {
            Session tmp = new Session();
            tmp.server = base;
            tmp.schoolId = lr.session.schoolId;
            tmp.schoolCode = lr.session.schoolCode;
            tmp.appId = lr.session.appId;
            tmp.token = "";
            tmp.userType = lr.session.userType;
            kr = signedGet(ctx, tmp, "auth/rsa-public-key", new LinkedHashMap<String, String>(), null);
            if (kr.error != null) {
                rsaErr = "公钥接口网络错误：" + kr.error;
            } else if (kr.code != 200) {
                rsaErr = "rsa-public-key HTTP " + kr.code + "：" + truncate(kr.body);
            } else {
                JSONObject ko = kr.json();
                lr.publicKey = ko != null ? deepFindKey(ko) : "";
                if (lr.publicKey.isEmpty() && kr.body != null && kr.body.contains("BEGIN PUBLIC KEY")) {
                    lr.publicKey = kr.body.trim();
                }
                if (lr.publicKey.isEmpty()) {
                    rsaErr = "rsa-public-key 未解析出公钥：" + truncate(kr.body);
                }
            }
        } catch (Throwable t) {
            rsaErr = "公钥接口异常：" + t;
        }
        if (lr.publicKey.isEmpty()) {
            lr.message = "获取 RSA 公钥失败。\n" + rsaErr;
            android.util.Log.d("RC3", "login early: " + lr.message);
            return lr;
        }
        android.util.Log.d("RC3", "rsa publicKey len=" + lr.publicKey.length());

        // 2) 加密密码
        String encNative = "";
        String encJava = "";
        String encErr = "";
        try {
            encNative = nativeEncryptPassword(password == null ? "" : password, lr.publicKey);
            lr.nativeOk = !encNative.isEmpty();
        } catch (Throwable t) {
            encErr = "native: " + t;
        }
        if (encNative.isEmpty()) {
            try {
                encJava = javaRsaEncrypt(password == null ? "" : password, lr.publicKey);
            } catch (Throwable t) {
                encErr = encErr + " | java: " + t;
            }
        }
        if (encNative.isEmpty() && encJava.isEmpty()) {
            lr.message = "RSA 加密失败：" + encErr;
            android.util.Log.d("RC3", "login early: " + lr.message);
            return lr;
        }

        // 3) 提交
        String cipher = encNative.isEmpty() ? encJava : encNative;
        HttpResult res = doLoginPost(ctx, lr.session, base, username, "RSA:" + cipher);
        lr.raw = res == null ? "" : res.body;
        if (res == null || res.error != null) {
            lr.message = "登录请求失败：" + (res == null ? "未知" : res.error);
            android.util.Log.d("RC3", "login early: " + lr.message);
            return lr;
        }
        JSONObject top = res.json();
        if (top == null) {
            lr.message = "登录响应不是 JSON（HTTP " + res.code + "）：" + truncate(res.body);
            android.util.Log.d("RC3", "login early: " + lr.message);
            return lr;
        }
        JSONObject d = top.optJSONObject("data");
        if (d == null) {
            d = top;
        }
        lr.session.token = pick(d.optString("access_token"), d.optString("token"), top.optString("access_token"),
                top.optString("token"));
        lr.session.userId = pick(d.optString("uid"), d.optString("userId"), d.optString("user_id"), d.optString("id"),
                top.optString("uid"), top.optString("userId"), top.optString("user_id"), top.optString("id"));
        lr.session.userNumber = pick(d.optString("username"), d.optString("userNum"), lr.session.userNumber);
        lr.session.refreshToken = pick(d.optString("refresh_token"), d.optString("refreshToken"));
        lr.session.deptId = pick(d.optString("dept_id"), d.optString("deptId"));
        lr.session.username = lr.session.userNumber;
        if (!lr.session.token.isEmpty() || !lr.session.userId.isEmpty()) {
            lr.ok = !lr.session.token.isEmpty();
            lr.message = lr.ok ? ("登录成功（" + (lr.nativeOk ? "RSA native" : "RSA java") + "）")
                    : "登录响应缺少 access_token：" + truncate(res.body);
        } else {
            String msg = pick(top.optString("msg"), top.optString("message"), top.optString("error_description"));
            lr.message = "登录失败（HTTP " + res.code + "）：" + (msg.isEmpty() ? truncate(res.body) : msg);
        }
        android.util.Log.d("RC3", "login ok=" + lr.ok + " tokenLen="
                + (lr.session.token == null ? -1 : lr.session.token.length())
                + " msg=" + lr.message + " raw=" + truncate(lr.raw));
        return lr;
    }

    private static HttpResult doLoginPost(Context ctx, Session s, String base, String username, String passwordValue) {
        HttpResult r = new HttpResult();
        HttpURLConnection conn = null;
        try {
            String url = base + "auth/oauth/token?username=" + enc(username) + "&password=" + enc(passwordValue)
                    + "&grant_type=password&type=app&appType=stuApp";
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Accept", "application/json");
            addBaseHeaders(conn, ctx, s);
            // 原版 kc.m() → lc.T(@Header("model")) 的默认值：xh5.d() + "-" + xh5.e()
            conn.setRequestProperty("model", manufacturer() + "-" + deviceModel());
            conn.setFixedLengthStreamingMode(0);
            OutputStream os = conn.getOutputStream();
            os.flush();
            os.close();
            r = read(conn);
        } catch (Exception e) {
            r.error = e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return r;
    }

    /* ============================ 响应解密 ============================ */

    /** 用请求时的 param（b[2]）解密响应 data；失败则原样返回。 */
    public static String decryptResp(Context ctx, String data, String param) {
        if (data == null || data.isEmpty()) {
            return "";
        }
        try {
            String plain = Transform.INSTANCE.t(appCtx(ctx), data, param);
            if (plain != null && !plain.isEmpty()) {
                return plain;
            }
        } catch (Throwable ignored) {
        }
        return data;
    }

    /* ============================ 规则 ============================ */

    /**
     * GET app/exerciseSettingV2（Header timestamp；Query key/param），请求体为
     * fe 公共参数 + runType + longitude + latitude。
     */
    public static SettingResult fetchSetting(Context ctx, Session s, int runType, double lat, double lng) {
        SettingResult r = new SettingResult();
        try {
            JSONObject jo = new JSONObject();
            for (Map.Entry<String, Object> e : commonParams(ctx).entrySet()) {
                jo.put(e.getKey(), e.getValue());
            }
            jo.put("runType", runType);
            jo.put("longitude", lng);
            jo.put("latitude", lat);
            try {
                JSONObject env = new JSONObject();
                env.put("deviceId", uniqueCode(ctx));
                env.put("oppo", "");
                env.put("safe", "");
                jo.put("environment", env);
            } catch (Throwable ignored) {
            }
            String json = jo.toString();
            String ts = String.valueOf(System.currentTimeMillis());
            String[] b = Transform.INSTANCE.s(appCtx(ctx), s.token, ts, json);
            if (b == null || b.length < 3) {
                r.message = "Transform.s 返回异常（native 未就绪？）";
                return r;
            }
            r.key = b[1];
            r.param = b[2];
            LinkedHashMap<String, String> q = new LinkedHashMap<>();
            q.put("key", b[1]);
            q.put("param", b[2]);
            HttpResult hr = signedGet(ctx, s, "exercise/exerciseSetting/2a36d143/getSetting", q, ts);
            r.raw = hr.body == null ? "" : hr.body;
            if (hr.error != null) {
                r.message = "规则请求网络错误：" + hr.error;
                return r;
            }
            JSONObject top = hr.json();
            if (top == null) {
                r.message = "规则响应不是 JSON（HTTP " + hr.code + "）：" + truncate(hr.body);
                return r;
            }
            int bizCode = top.optInt("code", -1);
            String bizMsg = top.optString("msg", "");
            if (bizCode != 0) {
                r.message = (bizMsg == null || bizMsg.isEmpty()) ? ("服务器返回 code=" + bizCode) : bizMsg;
                return r;
            }
            String data = top.optString("data", "");
            if (data.isEmpty() && top.has("data") && top.optJSONObject("data") != null) {
                data = top.optJSONObject("data").toString();
            }
            String plain = decryptResp(ctx, data, b[0]);
            r.raw = plain;
            r.data = new JSONObject(plain);
            r.identify = r.data.optString("identify", "");
            if (r.identify.isEmpty()) {
                r.message = "规则缺少 identify：" + truncate(plain);
                return r;
            }
            r.ok = true;
            r.message = "已获取运动规则";
        } catch (Throwable t) {
            r.message = "规则请求失败：" + t;
        }
        return r;
    }

    /* ============================ 上传 ============================ */

    /** POST app/addExerciseRecord（Header timestamp；Field key/param，均为 Transform.s 的 b[1]/b[2]）。 */
    public static UploadResult addExerciseRecord(Context ctx, Session s, JSONObject payload) {
        UploadResult ur = new UploadResult();
        try {
            String json = payload.toString();
            String ts = String.valueOf(System.currentTimeMillis());
            String[] b = Transform.INSTANCE.s(appCtx(ctx), s.token, ts, json);
            if (b == null || b.length < 3) {
                ur.message = "Transform.s 返回异常（native 未就绪？）";
                return ur;
            }
            // 原版 n65 先 URLEncoder.encode(b[1]/b[2])，Retrofit @Field 再编码一次（二次编码）
            LinkedHashMap<String, String> form = new LinkedHashMap<>();
            form.put("key", enc(b[1]));
            form.put("param", enc(b[2]));
            HttpResult hr = signedPostForm(ctx, s, "exercise/exerciseRecord/2a36d143/addExerciseRecord", form, ts);
            ur.raw = hr.body == null ? "" : hr.body;
            if (hr.error != null) {
                ur.message = "上传网络错误：" + hr.error;
                return ur;
            }
            JSONObject top = hr.json();
            if (top == null) {
                ur.message = "上传响应不是 JSON（HTTP " + hr.code + "）：" + truncate(hr.body);
                return ur;
            }
            String data = top.optString("data", "");
            if (data.isEmpty() && top.optJSONObject("data") != null) {
                data = top.optJSONObject("data").toString();
            }
            String plain = decryptResp(ctx, data, b[0]);
            ur.raw = plain;
            JSONObject d;
            try {
                d = new JSONObject(plain);
            } catch (Exception e) {
                d = top;
            }
            ur.data = d;
            String id = pick(d.optString("exerciseRecordId"), top.optString("exerciseRecordId"));
            String msg = pick(d.optString("msg"), top.optString("msg"), d.optString("message"));
            int code = d.has("code") ? d.optInt("code", -1) : top.optInt("code", -1);
            boolean ok = !id.isEmpty() || (code == 200 || code == 0);
            if (!ok && !d.has("code") && !top.has("code") && hr.code >= 200 && hr.code < 300 && msg.isEmpty()) {
                ok = true;
            }
            ur.ok = ok;
            ur.message = (ok ? "上传成功" : "上传失败") + "（HTTP " + hr.code
                    + (code != -1 ? "，code=" + code : "") + "）" + (msg.isEmpty() ? "" : "：" + msg)
                    + (id.isEmpty() ? "" : "\nexerciseRecordId=" + id);
        } catch (Throwable t) {
            ur.message = "上传异常：" + t;
        }
        return ur;
    }

    /* ============================ 选校 / 统计 ============================ */

    /** 未选校时的默认服务器（lc.a.b() 的加密常量，用 native 解密）。 */
    public static String defaultBase(Context ctx) {
        try {
            String v = Transform.INSTANCE.k(appCtx(ctx), "05dbfd8c595b3687f8351745f27c449b");
            if (v != null && v.startsWith("http")) {
                return normalizeServer(v);
            }
        } catch (Throwable ignored) {
        }
        return "https://m.boxkj.com/";
    }

    public static class School {
        public String id = "";
        public String code = "";
        public String name = "";
        public String url = "";
        public String openId = "";
        public String isOpenEncry = "";
        public String sysType = "";
        public String province = "";
    }

    public static class SchoolSearch {
        public boolean ok;
        public String message = "";
        public String raw = "";
        public java.util.List<School> list = new java.util.ArrayList<>();
    }

    /** GET app/searchSchool?name=&model=（OldApiResult<List<Map>>，returnCode=200 成功）。 */
    public static SchoolSearch searchSchool(Context ctx, String keyword) {
        return searchSchool(ctx, keyword, null);
    }

    public static SchoolSearch searchSchool(Context ctx, String keyword, String server) {
        SchoolSearch r = new SchoolSearch();
        try {
            Session tmp = new Session();
            // 原版 vq2.M()：优先用已选学校的 server（prefs.schoolUrl），没有才回退默认地址
            tmp.server = (server != null && !server.isEmpty()) ? normalizeServer(server) : defaultBase(ctx);
            tmp.schoolId = "";
            tmp.appId = "";
            tmp.token = "";
            tmp.userType = "student";
            LinkedHashMap<String, String> q = new LinkedHashMap<>();
            q.put("name", keyword);
            q.put("model", manufacturer());
            HttpResult hr = signedGet(ctx, tmp, "app/searchSchool", q, null);
            r.raw = hr.body == null ? "" : hr.body;
            if (hr.error != null) {
                r.message = "网络错误：" + hr.error;
                return r;
            }
            JSONObject top = hr.json();
            if (top == null) {
                r.message = "HTTP " + hr.code + "：" + truncate(hr.body);
                return r;
            }
            int rc = top.optInt("returnCode", -1);
            String msg = pick(top.optString("returnMsg"), top.optString("msg"));
            org.json.JSONArray arr = top.optJSONArray("data");
            if (arr == null) {
                r.message = (msg.isEmpty() ? truncate(r.raw) : msg) + "（returnCode=" + rc + "）";
                return r;
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                School s = new School();
                s.id = pick(o.optString("school_id"), o.optString("schoolId"), o.optString("id"));
                s.code = pick(o.optString("schoolCode"), o.optString("school_code"));
                s.name = pick(o.optString("school_name"), o.optString("schoolName"), o.optString("name"));
                s.url = pick(o.optString("school_url"), o.optString("schoolUrl"), o.optString("lan_url"));
                s.openId = pick(o.optString("openId"), o.optString("open_id"));
                s.isOpenEncry = o.optString("isOpenEncry", "");
                s.sysType = o.optString("sysType", "");
                s.province = pick(o.optString("provinceName"), o.optString("province_name"));
                r.list.add(s);
            }
            r.ok = rc == 200 || rc == 0 || !r.list.isEmpty();
            r.message = r.list.isEmpty() ? (msg.isEmpty() ? "未找到学校" : msg) : ("找到 " + r.list.size() + " 所学校");
        } catch (Throwable t) {
            r.message = "搜索异常：" + t;
        }
        return r;
    }

    public static class Stats {
        public boolean ok;
        public String message = "";
        public String raw = "";
        public double runSportRange = 0;
        public String succeed = "0";
        public String sumTime = "0";
    }

    /** GET app/getExerciseRecord：主页统计（runSportRange 即有效距离，单位 km；code=0 成功）。 */
    public static Stats fetchStats(Context ctx, Session s) {
        Stats st = new Stats();
        try {
        HttpResult hr = signedGet(ctx, s, "exercise/exerciseRecord/sumExerciseRecord", new LinkedHashMap<String, String>(), null);
            st.raw = hr.body == null ? "" : hr.body;
            if (hr.error != null) {
                st.message = "网络错误：" + hr.error;
                return st;
            }
            JSONObject top = hr.json();
            if (top == null) {
                st.message = "HTTP " + hr.code + "：" + truncate(hr.body);
                return st;
            }
            int code = top.optInt("code", -1);
            JSONObject data = top.optJSONObject("data");
            if (data == null || (code != 0 && code != 200)) {
                st.message = pick(top.optString("msg"), top.optString("message"), truncate(hr.body));
                return st;
            }
            JSONObject sun = data.optJSONObject("sunRun");
            JSONObject src = sun != null ? sun : data;
            st.runSportRange = src.optDouble("runSportRange", 0);
            st.succeed = pick(src.optString("succeed"), "0");
            st.sumTime = pick(src.optString("sumTime"), "0");
            st.ok = true;
            st.message = "已获取统计";
        } catch (Throwable t) {
            st.message = "统计异常：" + t;
        }
        return st;
    }

    /** 今日已合格的跑步里程（km）；失败返回 -1。列表 status=1 的 records 按 addTime 取今天、累加 sportRange。 */
    public static double fetchTodayRange(Context ctx, Session s) {
        try {
            LinkedHashMap<String, String> q = new LinkedHashMap<>();
            q.put("status", "1");
            q.put("date", "");
            q.put("datePageIndex", "1");
            HttpResult hr = signedGet(ctx, s, "exercise/exerciseRecord/2a36d143/listExerciseRecord", q, null);
            JSONObject top = hr.json();
            if (top == null) return -1;
            JSONObject data = top.optJSONObject("data");
            if (data == null) return -1;
            JSONArray recs = data.optJSONArray("records");
            if (recs == null) return 0;
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0);
            cal.set(java.util.Calendar.MINUTE, 0);
            cal.set(java.util.Calendar.SECOND, 0);
            cal.set(java.util.Calendar.MILLISECOND, 0);
            long dayStart = cal.getTimeInMillis();
            double sum = 0;
            for (int i = 0; i < recs.length(); i++) {
                JSONObject r = recs.optJSONObject(i);
                if (r == null) continue;
                long ts = 0;
                try { ts = Long.parseLong(r.optString("startTime", "0")); } catch (Throwable ignored) { }
                if (ts < dayStart) continue;
                try { sum += Double.parseDouble(r.optString("sportRange", "0")); } catch (Throwable ignored) { }
            }
            return sum;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** GET upms/sysSchool/getAppid：返回 data 即 appId，之后签名要用它。 */
    public static String fetchAppId(Context ctx, Session s) {
        try {
            HttpResult hr = signedGet(ctx, s, "upms/sysSchool/getAppid", new LinkedHashMap<String, String>(), null);
            if (hr.error != null) {
                return "";
            }
            JSONObject top = hr.json();
            if (top == null) {
                return "";
            }
            String data = top.optString("data", "");
            if (data.isEmpty()) {
                JSONObject d = top.optJSONObject("data");
                if (d != null) {
                    data = d.optString("appId", "");
                }
            }
            if (!data.isEmpty()) {
                s.appId = data;
            }
            return data;
        } catch (Throwable t) {
            return "";
        }
    }

    public static String truncate(String s) {
        if (s == null) {
            return "";
        }
        s = s.replace('\n', ' ').trim();
        return s.length() > 500 ? s.substring(0, 500) + "…" : s;
    }
}
