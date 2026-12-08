package com.example.cookiebrowser;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;
import android.webkit.CookieManager;

import androidx.webkit.CookieManagerCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Pattern;

/**
 * 工业级 Cookie 读写辅助工具
 * 支持全量读取指定 WebView/Profile 底层 SQLite 数据库（含所有 HttpOnly、Secure、Domain、Path、Expires）
 * 支持任意格式 Cookie 导入与设置
 */
public class CookieHelper {

    private static final String TAG = "CookieHelper";
    private static final long CHROMIUM_EPOCH_OFFSET_MICROS = 11644473600000000L;
    private static final Pattern UNSAFE_COOKIE_ATTRIBUTE = Pattern.compile("[;\\x00-\\x1f\\x7f]");
    private static final String PREFS_SESSION_VERSION = "session_restore_versions";

    /** 解析目标地址及其关联认证域（如 ChatGPT 与 OpenAI 认证域），确保跨子域/关联域 Cookie 完整采集与恢复。 */
    public static List<String> resolveRelatedOrigins(String pageUrl, List<String> baseOrigins) {
        java.util.LinkedHashSet<String> result = new java.util.LinkedHashSet<>();
        if (baseOrigins != null) {
            for (String o : baseOrigins) {
                if (!TextUtils.isEmpty(o)) result.add(o);
            }
        }
        if (!TextUtils.isEmpty(pageUrl)) {
            try {
                Uri uri = Uri.parse(pageUrl);
                if (!TextUtils.isEmpty(uri.getScheme()) && !TextUtils.isEmpty(uri.getEncodedAuthority())) {
                    result.add(uri.getScheme() + "://" + uri.getEncodedAuthority());
                }
            } catch (Exception ignored) {}
        }
        for (String origin : new ArrayList<>(result)) {
            try {
                String host = Uri.parse(origin).getHost();
                if (host == null) continue;
                String lower = host.toLowerCase(Locale.ROOT);
                if (lower.equals("chatgpt.com") || lower.endsWith(".chatgpt.com")
                        || lower.equals("openai.com") || lower.endsWith(".openai.com")) {
                    result.add("https://chatgpt.com");
                    result.add("https://chat.openai.com");
                    result.add("https://openai.com");
                    result.add("https://auth.openai.com");
                    result.add("https://auth0.openai.com");
                }
            } catch (Exception ignored) {}
        }
        return new ArrayList<>(result);
    }

    /** 每次打开均恢复本次取得的云端会话，版本记录仅用于追踪，不跳过 Cookie 写入。 */
    public static boolean shouldRestoreSessionVersion(Context context, String profileName, long version) {
        return true;
    }

    /** 记录指定 Profile 已恢复或本机已保存的会话版本号。 */
    public static void markSessionVersion(Context context, String profileName, long version) {
        if (context == null || TextUtils.isEmpty(profileName) || version <= 0) return;
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS_SESSION_VERSION, Context.MODE_PRIVATE);
        long current = prefs.getLong(profileName, 0L);
        if (version > current) {
            prefs.edit().putLong(profileName, version).apply();
        }
    }

    /** 本机主动保存最新会话后递增本地版本记录，防止下次打开时被服务端同版本或旧版本快照覆盖。 */
    public static void bumpLocalSessionVersion(Context context, String profileName) {
        if (context == null || TextUtils.isEmpty(profileName)) return;
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS_SESSION_VERSION, Context.MODE_PRIVATE);
        long current = prefs.getLong(profileName, 0L);
        prefs.edit().putLong(profileName, current + 1L).apply();
    }

    /** 全量读取当前隔离会话的 Cookie，保留登录跳转到其他域时写入的真实凭据。 */
    public static JSONArray captureAuthorizationCookies(Context context, CookieManager manager, String profileName, List<String> origins, String pageUrl)
            throws JSONException {
        manager.flush();
        Map<String, JSONObject> captured = new LinkedHashMap<>();
        List<CookieItem> allCookies = readAllCookiesFromDatabase(context, profileName, null);
        java.util.LinkedHashSet<String> allUrls = new java.util.LinkedHashSet<>(origins);
        for (CookieItem item : allCookies) {
            if (TextUtils.isEmpty(item.name) || TextUtils.isEmpty(item.domain)) continue;
            JSONObject cookie = item.toJson();
            cookie.remove("expires");
            cookie.put("hostOnly", !item.domain.startsWith("."));
            if (item.expires > 0) cookie.put("expirationDate", item.expires);
            String sameSite = item.sameSite.toLowerCase(Locale.ROOT);
            cookie.put("sameSite", "none".equals(sameSite) ? "no_restriction" : sameSite);
            captured.put(item.domain + "\n" + item.path + "\n" + item.name, cookie);
            String host = item.domain.startsWith(".") ? item.domain.substring(1) : item.domain;
            allUrls.add("https://" + host + item.path);
        }
        boolean hasAttributes = WebViewFeature.isFeatureSupported(WebViewFeature.GET_COOKIE_INFO);
        List<String> urls = new ArrayList<>(allUrls);
        if (hasAttributes && !TextUtils.isEmpty(pageUrl)) {
            Uri page = Uri.parse(pageUrl);
            urls.add(page.buildUpon().clearQuery().fragment(null).build().toString());
        }
        for (String origin : urls) {
            Uri url = Uri.parse(origin);
            String host = url.getHost();
            if (!"https".equalsIgnoreCase(url.getScheme()) || TextUtils.isEmpty(host)) continue;
            if (hasAttributes) {
                for (String cookie : CookieManagerCompat.getCookieInfo(manager, origin)) {
                    addAuthorizationCookie(captured, host, cookie, true);
                }
            } else if (allCookies.isEmpty()) {
                // 旧版 WebView 无法提供属性时优先使用已落盘的真实域；数据库不可读时才按精确主机采集。
                String header = manager.getCookie(origin);
                if (header != null) for (String cookie : header.split(";")) {
                    addAuthorizationCookie(captured, host, cookie, false);
                }
            }
        }
        return new JSONArray(captured.values());
    }

    private static void addAuthorizationCookie(Map<String, JSONObject> captured, String host,
            String header, boolean hasAttributes) throws JSONException {
        String[] parts = header.split(";");
        int equals = parts[0].indexOf('=');
        if (equals <= 0) return;
        String name = parts[0].substring(0, equals).trim();
        if (name.isEmpty()) return;
        String domain = host;
        String path = "/";
        JSONObject cookie = new JSONObject()
                .put("name", name)
                .put("value", parts[0].substring(equals + 1).trim())
                .put("secure", !hasAttributes);
        for (int i = 1; i < parts.length; i++) {
            String[] attribute = parts[i].trim().split("=", 2);
            String key = attribute[0].toLowerCase(Locale.ROOT);
            String value = attribute.length == 2 ? attribute[1].trim() : "";
            switch (key) {
                case "domain": domain = value.toLowerCase(Locale.ROOT); break;
                case "path": if (value.startsWith("/")) path = value; break;
                case "secure": cookie.put("secure", true); break;
                case "httponly": cookie.put("httpOnly", true); break;
                case "samesite": cookie.put("sameSite", value.toLowerCase(Locale.ROOT)); break;
                case "partitioned": return;
                case "expires":
                    try {
                        long expires = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US)
                                .parse(value).getTime() / 1000L;
                        if (expires > 0) cookie.put("expirationDate", expires);
                    } catch (ParseException ignored) {}
                    break;
                default: break;
            }
        }
        String bareDomain = domain.startsWith(".") ? domain.substring(1) : domain;
        boolean hostOnly = !domain.startsWith(".");
        if (!host.equalsIgnoreCase(bareDomain) && (hostOnly || !host.endsWith("." + bareDomain))) return;
        cookie.put("domain", domain).put("path", path).put("hostOnly", hostOnly);
        captured.put(domain + "\n" + path + "\n" + name, cookie);
    }

    /** 全量恢复当前隔离会话的 Cookie，由原始 Domain 决定是否允许子域访问。 */
    public static void restoreAuthorizationCookies(CookieManager manager, JSONArray cookies,
            JSONArray origins, String entryUrl) {
        SimpleDateFormat expiresFormat = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);
        expiresFormat.setTimeZone(TimeZone.getTimeZone("GMT"));
        for (int i = 0; i < cookies.length(); i++) {
            JSONObject cookie = cookies.optJSONObject(i);
            if (cookie == null || !cookie.isNull("partitionKey")) continue;
            String name = cookie.optString("name", "");
            String value = cookie.optString("value", "");
            String domain = cookie.optString("domain", "").toLowerCase(Locale.ROOT);
            boolean shared = domain.startsWith(".") && !cookie.optBoolean("hostOnly", false);
            String host = domain.startsWith(".") ? domain.substring(1) : domain;
            String path = cookie.optString("path", "/");
            if (name.isEmpty() || name.matches(".*[\\s=,].*") || UNSAFE_COOKIE_ATTRIBUTE.matcher(name).find() ||
                    UNSAFE_COOKIE_ATTRIBUTE.matcher(value).find() || UNSAFE_COOKIE_ATTRIBUTE.matcher(path).find() ||
                    !host.matches("[a-z0-9-]+(?:\\.[a-z0-9-]+)*") || !path.startsWith("/")) continue;
            double expirationDate = cookie.optDouble("expirationDate", 0);
            if (expirationDate > 0 && expirationDate * 1000 <= System.currentTimeMillis()) continue;
            StringBuilder header = new StringBuilder(name).append('=').append(value).append("; Path=").append(path);
            if (shared) header.append("; Domain=").append(domain);
            if (cookie.optBoolean("secure")) header.append("; Secure");
            if (cookie.optBoolean("httpOnly")) header.append("; HttpOnly");
            if (expirationDate > 0 && !Double.isInfinite(expirationDate)) {
                header.append("; Expires=").append(expiresFormat.format(new Date((long) (expirationDate * 1000))));
            }
            String sameSite = cookie.optString("sameSite").toLowerCase(Locale.ROOT);
            if ("no_restriction".equals(sameSite)) sameSite = "none";
            if ("lax".equals(sameSite) || "strict".equals(sameSite) || "none".equals(sameSite)) {
                header.append("; SameSite=").append(sameSite);
            }
            manager.setCookie("https://" + host + "/", header.toString());
        }
        manager.flush();
    }

    public static class CookieItem {
        public String name;
        public String value;
        public String domain;
        public String path = "/";
        public boolean secure = false;
        public boolean httpOnly = false;
        public long expires = 0; // Unix 时间戳（秒）
        public String sameSite = "";

        public CookieItem(String name, String value) {
            this.name = name;
            this.value = value;
        }

        public CookieItem(String name, String value, String domain, String path, boolean secure, boolean httpOnly, long expires, String sameSite) {
            this.name = name;
            this.value = value;
            this.domain = domain;
            this.path = (path == null || path.isEmpty()) ? "/" : path;
            this.secure = secure;
            this.httpOnly = httpOnly;
            this.expires = expires;
            this.sameSite = sameSite != null ? sameSite : "";
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("name", name);
                obj.put("value", value);
                obj.put("domain", domain != null ? domain : "");
                obj.put("path", path != null ? path : "/");
                obj.put("secure", secure);
                obj.put("httpOnly", httpOnly);
                obj.put("expires", expires);
                if (!TextUtils.isEmpty(sameSite)) {
                    obj.put("sameSite", sameSite);
                }
            } catch (Exception ignored) {}
            return obj;
        }

        public static CookieItem fromJson(JSONObject obj) {
            if (obj == null) return null;
            String name = obj.optString("name", "");
            String value = obj.optString("value", "");
            if (TextUtils.isEmpty(name)) return null;

            CookieItem item = new CookieItem(name, value);
            item.domain = obj.optString("domain", "");
            item.path = obj.optString("path", "/");
            item.secure = obj.optBoolean("secure", false);
            item.httpOnly = obj.optBoolean("httpOnly", false);
            item.expires = obj.optLong("expires", 0);
            item.sameSite = obj.optString("sameSite", "");
            return item;
        }

        public String toCookieString() {
            StringBuilder sb = new StringBuilder();
            sb.append(name).append("=").append(value);
            if (!TextUtils.isEmpty(domain)) {
                sb.append("; Domain=").append(domain);
            }
            if (!TextUtils.isEmpty(path)) {
                sb.append("; Path=").append(path);
            }
            if (expires > 0) {
                long maxAge = expires - (System.currentTimeMillis() / 1000L);
                if (maxAge > 0) {
                    sb.append("; Max-Age=").append(maxAge);
                }
            }
            if (secure) {
                sb.append("; Secure");
            }
            if (httpOnly) {
                sb.append("; HttpOnly");
            }
            if (!TextUtils.isEmpty(sameSite)) {
                sb.append("; SameSite=").append(sameSite);
            }
            return sb.toString();
        }
    }

    /**
     * 判断域名是否匹配（支持子域名与根域名双向泛匹配）
     */
    public static boolean domainMatches(String cookieHost, String targetHost) {
        if (TextUtils.isEmpty(cookieHost) || TextUtils.isEmpty(targetHost)) {
            return true;
        }
        String c = cookieHost.toLowerCase().trim();
        String t = targetHost.toLowerCase().trim();
        if (c.startsWith(".")) c = c.substring(1);
        if (t.startsWith(".")) t = t.substring(1);

        if (c.equals(t)) return true;
        if (t.endsWith("." + c)) return true; // targetHost 是 cookieHost 的子域名
        if (c.endsWith("." + t)) return true; // cookieHost 是 targetHost 的子域名
        return false;
    }

    /**
     * 智能定位指定 Profile 的 Chromium Cookies SQLite 数据库文件
     */
    public static File findCookieDatabaseFile(Context context, String profileName) {
        if (context == null) return null;
        File dataDir = context.getDataDir();
        File appWebviewDir = new File(dataDir, "app_webview");
        if (!appWebviewDir.exists()) return null;

        boolean isDefault = profileName == null || profileName.trim().isEmpty() || profileName.equalsIgnoreCase("default");

        if (isDefault) {
            File[] candidates = new File[] {
                new File(appWebviewDir, "Default/Cookies"),
                new File(appWebviewDir, "Cookies"),
                new File(appWebviewDir, "Default/Network/Cookies")
            };
            for (File f : candidates) {
                if (f.exists() && f.isFile()) return f;
            }
        } else {
            String clean = profileName.trim();
            // Chromium 将真实分区目录记录在 pref_store 的 profile.list 中，目录名不等于业务名称。
            File preferences = new File(appWebviewDir, "pref_store");
            if (preferences.isFile() && preferences.length() <= 4 * 1024 * 1024) {
                try (InputStream input = new FileInputStream(preferences);
                     java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192]; int count;
                    while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
                    JSONObject profile = new JSONObject(bytes.toString("UTF-8")).optJSONObject("profile");
                    JSONArray entries = profile == null ? null : profile.optJSONArray("list");
                    for (int i = 0; entries != null && i < entries.length(); i++) {
                        JSONObject entry = entries.optJSONObject(i);
                        if (entry == null || !clean.equals(entry.optString("name"))) continue;
                        File directory = new File(appWebviewDir, entry.optString("path")).getCanonicalFile();
                        if (!appWebviewDir.getCanonicalFile().equals(directory.getParentFile())) continue;
                        for (String relative : new String[] { "Cookies", "Network/Cookies" }) {
                            File database = new File(directory, relative);
                            if (database.isFile()) return database;
                        }
                    }
                } catch (Exception ignored) { /* 配置未落盘时仅尝试当前分区的精确路径。 */ }
            }
            File[] candidates = new File[] {
                new File(appWebviewDir, "Profile_" + clean + "/Cookies"),
                new File(appWebviewDir, "Profile " + clean + "/Cookies"),
                new File(appWebviewDir, "profiles/" + clean + "/Cookies"),
                new File(appWebviewDir, clean + "/Cookies"),
                new File(appWebviewDir, "Profile_" + clean + "/Network/Cookies")
            };
            for (File f : candidates) {
                if (f.exists() && f.isFile()) return f;
            }

            // 命名分区只接受精确路径，禁止模糊匹配或回退到默认分区而串用其他账号。
        }

        return null;
    }

    private static void copyFileSafely(File src, File dst) {
        if (!src.exists()) return;
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
        } catch (Exception ignored) {}
    }

    /**
     * 直接从底层 SQLite 数据库提取所有 Cookie（100% 完整读取 HttpOnly、Secure、Path、Expires）
     * 为避免与 Chromium 进程产生数据库锁竞争，先瞬时复制镜像再行只读解析
     */
    public static List<CookieItem> readAllCookiesFromDatabase(Context context, String profileName, String domainFilter) {
        List<CookieItem> list = new ArrayList<>();
        File cookieDb = findCookieDatabaseFile(context, profileName);
        if (cookieDb == null || !cookieDb.exists()) {
            return list;
        }

        File cacheDir = context.getCacheDir();
        String tempName = "cookies_mirror_" + System.currentTimeMillis() + "_" + (int)(Math.random() * 10000);
        File tempDb = new File(cacheDir, tempName + ".db");
        File tempWal = new File(cacheDir, tempName + ".db-wal");
        File tempShm = new File(cacheDir, tempName + ".db-shm");
        File tempJournal = new File(cacheDir, tempName + ".db-journal");

        File origWal = new File(cookieDb.getParentFile(), cookieDb.getName() + "-wal");
        File origShm = new File(cookieDb.getParentFile(), cookieDb.getName() + "-shm");
        File origJournal = new File(cookieDb.getParentFile(), cookieDb.getName() + "-journal");

        try {
            copyFileSafely(cookieDb, tempDb);
            if (origWal.exists()) copyFileSafely(origWal, tempWal);
            if (origShm.exists()) copyFileSafely(origShm, tempShm);
            if (origJournal.exists()) copyFileSafely(origJournal, tempJournal);

            SQLiteDatabase db = SQLiteDatabase.openDatabase(
                    tempDb.getAbsolutePath(),
                    null,
                    SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS
            );

            try (Cursor cursor = db.rawQuery(
                    "SELECT host_key, name, value, path, expires_utc, is_secure, is_httponly, samesite FROM cookies",
                    null
            )) {
                while (cursor.moveToNext()) {
                    String hostKey = cursor.getString(0);
                    String name = cursor.getString(1);
                    String value = cursor.getString(2);
                    String path = cursor.getString(3);
                    long expiresUtc = cursor.getLong(4);
                    boolean isSecure = cursor.getInt(5) == 1;
                    boolean isHttpOnly = cursor.getInt(6) == 1;
                    int samesiteInt = cursor.getInt(7);

                    if (!TextUtils.isEmpty(domainFilter)) {
                        String cleanTarget = domainFilter;
                        if (cleanTarget.startsWith("http://") || cleanTarget.startsWith("https://")) {
                            try {
                                cleanTarget = Uri.parse(cleanTarget).getHost();
                            } catch (Exception ignored) {}
                        }
                        if (!domainMatches(hostKey, cleanTarget)) {
                            continue;
                        }
                    }

                    long expiresSec = 0;
                    if (expiresUtc > CHROMIUM_EPOCH_OFFSET_MICROS) {
                        expiresSec = (expiresUtc - CHROMIUM_EPOCH_OFFSET_MICROS) / 1000000L;
                    }

                    String sameSiteStr = "Unspecified";
                    if (samesiteInt == 0) sameSiteStr = "None";
                    else if (samesiteInt == 1) sameSiteStr = "Lax";
                    else if (samesiteInt == 2) sameSiteStr = "Strict";

                    CookieItem item = new CookieItem(name, value, hostKey, path, isSecure, isHttpOnly, expiresSec, sameSiteStr);
                    list.add(item);
                }
            } finally {
                try { db.close(); } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            Log.e(TAG, "Error reading SQLite cookies: " + e.getMessage());
        } finally {
            try { tempDb.delete(); } catch (Exception ignored) {}
            try { tempWal.delete(); } catch (Exception ignored) {}
            try { tempShm.delete(); } catch (Exception ignored) {}
            try { tempJournal.delete(); } catch (Exception ignored) {}
        }

        return list;
    }

    /**
     * 高级综合全量读取：融合 SQLite 深度持久化库与 CookieManager 内存实时态
     * 无论是否带有 HttpOnly 属性，均可 100% 完整提取且精准标明 httpOnly 标识
     *
     * @param context Android 上下文
     * @param customManager Profile 对应的 CookieManager
     * @param profileName Profile 分区名称
     * @param urlOrDomain 目标 URL 或 域名（为空则读取该 WebView 下的所有 Cookie）
     * @param includeAllDomains 是否强制忽略域名过滤，提取整个 Profile 库的所有 Cookie
     */
    public static List<CookieItem> readCookiesWithDetails(
            Context context,
            CookieManager customManager,
            String profileName,
            String urlOrDomain,
            boolean includeAllDomains
    ) {
        CookieManager cm = customManager != null ? customManager : CookieManager.getInstance();
        try {
            cm.flush();
        } catch (Exception ignored) {}

        String filterDomain = includeAllDomains ? null : urlOrDomain;
        List<CookieItem> list = new ArrayList<>();

        if (context != null) {
            list = readAllCookiesFromDatabase(context, profileName, filterDomain);
        }

        // 若传入了具体 URL，且从 CookieManager 读出内存未持久化 Cookie，进行智能合并对齐
        if (!TextUtils.isEmpty(urlOrDomain) && (urlOrDomain.startsWith("http://") || urlOrDomain.startsWith("https://"))) {
            String cmRaw = cm.getCookie(urlOrDomain);
            if (!TextUtils.isEmpty(cmRaw)) {
                String host = "";
                try {
                    host = Uri.parse(urlOrDomain).getHost();
                } catch (Exception ignored) {}

                String[] pairs = cmRaw.split(";");
                for (String pair : pairs) {
                    String trimmed = pair.trim();
                    if (trimmed.isEmpty()) continue;
                    int idx = trimmed.indexOf('=');
                    if (idx > 0) {
                        String name = trimmed.substring(0, idx).trim();
                        String val = trimmed.substring(idx + 1).trim();

                        // 检查是否已存在于 SQLite 读取结果中
                        boolean found = false;
                        for (CookieItem item : list) {
                            if (item.name.equals(name)) {
                                found = true;
                                if (TextUtils.isEmpty(item.value)) {
                                    item.value = val;
                                }
                                break;
                            }
                        }

                        // 若 SQLite 中暂未发现（例如纯内存会话 Cookie 尚未写入磁盘），补充进去
                        if (!found) {
                            CookieItem item = new CookieItem(name, val);
                            item.domain = host;
                            item.path = "/";
                            // 标记为来自 CookieManager 的 Cookie
                            list.add(item);
                        }
                    }
                }
            }
        }

        return list;
    }

    /**
     * 将当前 URL 的 Cookie 格式化为 a=b; b=c 字符串 (包含 HttpOnly)
     */
    public static String exportCookiesAsStandardString(String url) {
        return exportCookiesAsStandardString(null, null, null, url);
    }

    public static String exportCookiesAsStandardString(CookieManager customManager, String url) {
        return exportCookiesAsStandardString(null, customManager, null, url);
    }

    public static String exportCookiesAsStandardString(Context context, CookieManager customManager, String profileName, String url) {
        if (TextUtils.isEmpty(url)) {
            return "";
        }

        // 优先使用综合读取，确保 HttpOnly 完整纳入
        List<CookieItem> items = readCookiesWithDetails(context, customManager, profileName, url, false);
        if (!items.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (CookieItem item : items) {
                if (sb.length() > 0) {
                    sb.append("; ");
                }
                sb.append(item.name).append("=").append(item.value);
            }
            return sb.toString();
        }

        // 兜底原生 CookieManager
        CookieManager cookieManager = customManager != null ? customManager : CookieManager.getInstance();
        String rawCookies = cookieManager.getCookie(url);
        if (TextUtils.isEmpty(rawCookies)) {
            return "";
        }

        String[] pairs = rawCookies.split(";");
        StringBuilder sb = new StringBuilder();
        for (String pair : pairs) {
            String trimmed = pair.trim();
            if (!trimmed.isEmpty()) {
                if (sb.length() > 0) {
                    sb.append("; ");
                }
                sb.append(trimmed);
            }
        }
        return sb.toString();
    }

    /**
     * 将当前 URL 的 Cookie 导出为 JSON 数组字符串（EditThisCookie 格式）
     */
    public static String exportCookiesAsJson(String url) {
        return exportCookiesAsJson(null, null, null, url);
    }

    public static String exportCookiesAsJson(CookieManager customManager, String url) {
        return exportCookiesAsJson(null, customManager, null, url);
    }

    public static String exportCookiesAsJson(Context context, CookieManager customManager, String profileName, String url) {
        List<CookieItem> items = readCookiesWithDetails(context, customManager, profileName, url, false);
        JSONArray array = new JSONArray();
        for (CookieItem item : items) {
            array.put(item.toJson());
        }
        return array.toString();
    }

    /**
     * 解析多类型输入的 Cookie 并导入到 CookieManager (支持精确写入 HttpOnly / Secure / Domain)
     */
    public static int importCookies(String currentUrl, String input) {
        return importCookies(null, currentUrl, input);
    }

    public static int importCookies(CookieManager customManager, String currentUrl, String input) {
        if (TextUtils.isEmpty(input)) {
            return 0;
        }

        List<CookieItem> cookieList = parseCookiesFromInput(input, currentUrl);
        return importCookies(customManager, currentUrl, cookieList);
    }

    /**
     * 批量导入 CookieItem 集合到 CookieManager
     */
    public static int importCookies(CookieManager customManager, String currentUrl, List<CookieItem> cookieList) {
        if (cookieList == null || cookieList.isEmpty()) {
            return 0;
        }

        CookieManager cookieManager = customManager != null ? customManager : CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);

        String host = "";
        if (!TextUtils.isEmpty(currentUrl)) {
            try {
                Uri uri = Uri.parse(currentUrl);
                host = uri.getHost();
            } catch (Exception ignored) {}
        }

        int successCount = 0;
        for (CookieItem item : cookieList) {
            if (TextUtils.isEmpty(item.name)) continue;

            if (TextUtils.isEmpty(item.domain) && !TextUtils.isEmpty(host)) {
                item.domain = host;
            }

            String cookieHeader = item.toCookieString();

            if (!TextUtils.isEmpty(currentUrl)) {
                cookieManager.setCookie(currentUrl, cookieHeader);
            }

            if (!TextUtils.isEmpty(item.domain)) {
                String domain = item.domain.startsWith(".") ? item.domain.substring(1) : item.domain;
                cookieManager.setCookie("https://" + domain + (item.path != null ? item.path : "/"), cookieHeader);
                cookieManager.setCookie("http://" + domain + (item.path != null ? item.path : "/"), cookieHeader);
            }
            successCount++;
        }

        cookieManager.flush();
        return successCount;
    }

    /**
     * 解析任意格式的 Cookie 输入文本
     */
    public static List<CookieItem> parseCookiesFromInput(String rawInput, String fallbackUrl) {
        List<CookieItem> result = new ArrayList<>();
        if (rawInput == null) return result;
        String text = rawInput.trim();
        if (text.isEmpty()) return result;

        // 尝试解析 JSON 数组
        if (text.startsWith("[") && text.endsWith("]")) {
            try {
                JSONArray array = new JSONArray(text);
                for (int i = 0; i < array.length(); i++) {
                    JSONObject obj = array.getJSONObject(i);
                    CookieItem item = CookieItem.fromJson(obj);
                    if (item != null) {
                        result.add(item);
                    }
                }
                if (!result.isEmpty()) return result;
            } catch (Exception ignored) {}
        }

        // 尝试解析 JSON 对象
        if (text.startsWith("{") && text.endsWith("}")) {
            try {
                JSONObject obj = new JSONObject(text);
                Iterator<String> keys = obj.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    Object val = obj.get(key);
                    result.add(new CookieItem(key, String.valueOf(val)));
                }
                if (!result.isEmpty()) return result;
            } catch (Exception ignored) {}
        }

        // 尝试 Netscape / cURL 格式 (通常包含多行制表符分隔)
        if (text.contains("\t")) {
            String[] lines = text.split("\r?\n");
            boolean foundNetscape = false;
            for (String line : lines) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.split("\t");
                if (parts.length >= 7) {
                    foundNetscape = true;
                    CookieItem item = new CookieItem(parts[5].trim(), parts[6].trim());
                    item.domain = parts[0].trim();
                    item.path = parts[2].trim();
                    item.secure = "TRUE".equalsIgnoreCase(parts[3].trim());
                    if (item.domain.startsWith("#HttpOnly_")) {
                        item.domain = item.domain.substring("#HttpOnly_".length());
                        item.httpOnly = true;
                    }
                    result.add(item);
                }
            }
            if (foundNetscape && !result.isEmpty()) {
                return result;
            }
        }

        // 处理 Set-Cookie 头格式
        if (text.toLowerCase().contains("set-cookie:") || text.toLowerCase().contains("cookie:")) {
            String[] lines = text.split("\r?\n");
            for (String line : lines) {
                line = line.trim();
                if (line.toLowerCase().startsWith("set-cookie:")) {
                    line = line.substring("set-cookie:".length()).trim();
                } else if (line.toLowerCase().startsWith("cookie:")) {
                    line = line.substring("cookie:".length()).trim();
                }
                parseKeyValues(line, result);
            }
            if (!result.isEmpty()) return result;
        }

        // 按行或分号拆分通用键值对
        String[] lines = text.split("\r?\n");
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            parseKeyValues(line, result);
        }

        return result;
    }

    private static void parseKeyValues(String input, List<CookieItem> list) {
        if (TextUtils.isEmpty(input)) return;

        if (input.contains(";")) {
            String[] tokens = input.split(";");
            for (String token : tokens) {
                addSingleKeyValue(token, list);
            }
        } else if (input.contains("&") && !input.contains(" ")) {
            String[] tokens = input.split("&");
            for (String token : tokens) {
                addSingleKeyValue(token, list);
            }
        } else {
            addSingleKeyValue(input, list);
        }
    }

    private static void addSingleKeyValue(String token, List<CookieItem> list) {
        String trimmed = token.trim();
        if (trimmed.isEmpty()) return;

        int idx = trimmed.indexOf('=');
        if (idx > 0) {
            String name = trimmed.substring(0, idx).trim();
            String value = trimmed.substring(idx + 1).trim();

            String lower = name.toLowerCase();
            if (lower.equals("domain") || lower.equals("path") || lower.equals("expires")
                    || lower.equals("max-age") || lower.equals("samesite") || lower.equals("priority")) {
                if (!list.isEmpty()) {
                    CookieItem last = list.get(list.size() - 1);
                    if (lower.equals("domain")) last.domain = value;
                    if (lower.equals("path")) last.path = value;
                    if (lower.equals("samesite")) last.sameSite = value;
                }
                return;
            }

            list.add(new CookieItem(name, value));
        } else if (trimmed.equalsIgnoreCase("secure") || trimmed.equalsIgnoreCase("httponly")) {
            if (!list.isEmpty()) {
                CookieItem last = list.get(list.size() - 1);
                if (trimmed.equalsIgnoreCase("secure")) last.secure = true;
                if (trimmed.equalsIgnoreCase("httponly")) last.httpOnly = true;
            }
        }
    }
}
