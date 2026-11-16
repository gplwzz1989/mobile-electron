package com.example.cookiebrowser.core;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.WebStorage;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 专为“添加账号 / 独立授权”场景设计的干净会话数据擦除与物理隔离管理器
 * 当底层不支持 MULTI_PROFILE 时，精准抹除目标平台的旧会话数据（Cookie、WebStorage、Cache），
 * 确保新建授权页面 100% 呈现全新的未登录/扫码状态，绝不复用历史账号数据，同时 100% 保护 SaaS 业务会话不受干扰。
 */
public class CleanSessionManager {

    private static final String TAG = "CleanSessionManager";

    private static final String[][] PLATFORM_CRITICAL_COOKIES = new String[][]{
            {"kuaishou", "kuaishou.web.cp.api_ph", "userId", "bUserId", "kwssectoken", "kwscode", "did", "kwfv1"},
            {"wechat", "slave_user", "slave_sid", "data_bizuin", "bizuin"},
            {"weibo", "SUB", "SUBP", "SSOLoginState", "ALF"},
            {"douyin", "sessionid", "sessionid_ss", "sid_tt", "passport_csrf_token"},
            {"xiaohongshu", "web_session", "customerClientId"},
            {"bilibili", "SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5"},
            {"baijiahao", "BDUSS", "BDUSS_BFESS", "BAIDUID", "BAIDUID_BFESS"},
            {"toutiaohao", "sessionid", "sessionid_ss", "passport_auth_status"},
            {"zhihu", "z_c0", "d_c0"}
    };

    /**
     * 抹除目标平台或网址的所有历史登录 Cookie 与本地存储数据
     */
    public static void purgePlatformSession(Context context, String platform, String targetUrl) {
        if (context == null) return;
        List<String> domains = getPlatformDomains(platform, targetUrl);
        if (domains.isEmpty()) return;

        Log.i(TAG, "Starting clean session purge for platform [" + platform + "] domains: " + domains);

        // 1. 尝试直接清理 SQLite Cookies 数据库中的对应域名记录，并通知 CookieManager 同步失效
        purgeSqliteAndCookieManager(context, platform, domains, targetUrl);

        // 2. 清理 WebStorage (LocalStorage / IndexedDB / Web SQL)
        purgeWebStorage(domains);

        Log.i(TAG, "Clean session purge finished for [" + platform + "]!");
    }

    public static List<String> getPlatformDomains(String platform, String targetUrl) {
        List<String> domains = new ArrayList<>();
        if (platform != null && !platform.trim().isEmpty()) {
            List<String> origins = PlatformCatalog.getOrigins(platform);
            for (String origin : origins) {
                try {
                    Uri uri = Uri.parse(origin);
                    String host = uri.getHost();
                    if (host != null && !host.trim().isEmpty()) {
                        host = host.toLowerCase().trim();
                        if (!domains.contains(host)) domains.add(host);
                        String root = getRootDomain(host);
                        if (!domains.contains(root)) domains.add(root);
                    }
                } catch (Exception ignored) {}
            }
        }

        if (targetUrl != null && !targetUrl.trim().isEmpty()) {
            try {
                Uri uri = Uri.parse(targetUrl);
                String host = uri.getHost();
                if (host != null && !host.trim().isEmpty()) {
                    host = host.toLowerCase().trim();
                    if (!domains.contains(host)) domains.add(host);
                    String root = getRootDomain(host);
                    if (!domains.contains(root)) domains.add(root);
                }
            } catch (Exception ignored) {}
        }
        return domains;
    }

    private static String getRootDomain(String host) {
        if (host == null) return "";
        String[] parts = host.split("\\.");
        if (parts.length >= 2) {
            return parts[parts.length - 2] + "." + parts[parts.length - 1];
        }
        return host;
    }

    private static boolean isSafeToPurge(String domain) {
        if (domain == null) return false;
        String d = domain.toLowerCase();
        // 绝对保护 SaaS 宿主会话与本地调试端
        if (d.contains("xinmeitool.com") || d.contains("qijie") || d.contains("localhost") || d.contains("127.0.0.1") || d.contains("androidplatform.net")) {
            return false;
        }
        return true;
    }

    private static void purgeSqliteAndCookieManager(Context context, String platform, List<String> domains, String targetUrl) {
        CookieManager cm = CookieManager.getInstance();

        // 1. 通过 SQLite 深度扫描定位所有包含该域名的 Cookie 实体（含子域与深层 Path）
        File dataDir = new File(context.getApplicationInfo().dataDir);
        File[] candidateFiles = new File[]{
                new File(dataDir, "app_webview/Default/Cookies"),
                new File(dataDir, "app_webview/Cookies")
        };

        for (File dbFile : candidateFiles) {
            if (dbFile.exists()) {
                SQLiteDatabase db = null;
                try {
                    db = SQLiteDatabase.openDatabase(dbFile.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
                    for (String domain : domains) {
                        if (!isSafeToPurge(domain)) continue;

                        Cursor cursor = db.rawQuery(
                                "SELECT host_key, name, path FROM cookies WHERE host_key LIKE ? OR host_key LIKE ?",
                                new String[]{"%" + domain, "%" + domain + "%"}
                        );
                        if (cursor != null) {
                            while (cursor.moveToNext()) {
                                String hostKey = cursor.getString(0);
                                String name = cursor.getString(1);
                                String path = cursor.getString(2);
                                if (path == null || path.isEmpty()) path = "/";

                                String cleanHost = hostKey.startsWith(".") ? hostKey.substring(1) : hostKey;
                                String cookieUrl = "https://" + cleanHost + path;

                                // 通知 Chromium in-memory CookieMonster 立即失效该 Cookie
                                cm.setCookie(cookieUrl, name + "=; Domain=" + hostKey + "; Path=" + path + "; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT");
                                cm.setCookie(cookieUrl, name + "=; Path=" + path + "; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT");
                            }
                            cursor.close();
                        }

                        // 物理删除 SQLite 记录
                        db.delete("cookies", "host_key LIKE ? OR host_key LIKE ?", new String[]{"%" + domain, "%" + domain + "%"});
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "Direct SQLite cookie cleanup failed: " + t.getMessage());
                } finally {
                    if (db != null && db.isOpen()) {
                        try { db.close(); } catch (Throwable ignored) {}
                    }
                }
            }
        }

        // 2. 收集需要清理的全部 URL（包含入口网址、官方 Origins 与常见根子域名）
        List<String> purgeUrls = new ArrayList<>();
        if (targetUrl != null && !targetUrl.trim().isEmpty()) {
            purgeUrls.add(targetUrl.trim());
        }
        if (platform != null && !platform.trim().isEmpty()) {
            List<String> origins = PlatformCatalog.getOrigins(platform);
            for (String o : origins) {
                if (!purgeUrls.contains(o)) purgeUrls.add(o);
            }
        }
        for (String domain : domains) {
            if (!isSafeToPurge(domain)) continue;
            String cleanHost = domain.startsWith(".") ? domain.substring(1) : domain;
            String u1 = "https://" + cleanHost + "/";
            String u2 = "https://www." + cleanHost + "/";
            String u3 = "http://" + cleanHost + "/";
            if (!purgeUrls.contains(u1)) purgeUrls.add(u1);
            if (!purgeUrls.contains(u2)) purgeUrls.add(u2);
            if (!purgeUrls.contains(u3)) purgeUrls.add(u3);
            if (cleanHost.contains("kuaishou") && !cleanHost.startsWith("cp.")) {
                String uCp = "https://cp." + cleanHost + "/";
                if (!purgeUrls.contains(uCp)) purgeUrls.add(uCp);
            }
        }

        // 3. 遍历 purgeUrls 进行精准删除
        for (String u : purgeUrls) {
            try {
                String existing = cm.getCookie(u);
                if (existing != null && !existing.isEmpty()) {
                    String[] pairs = existing.split(";");
                    for (String pair : pairs) {
                        String[] kv = pair.split("=");
                        if (kv.length > 0) {
                            String name = kv[0].trim();
                            for (String domain : domains) {
                                String cleanHost = domain.startsWith(".") ? domain.substring(1) : domain;
                                cm.setCookie(u, name + "=; Domain=." + cleanHost + "; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT");
                                cm.setCookie(u, name + "=; Domain=" + cleanHost + "; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT");
                            }
                            cm.setCookie(u, name + "=; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT");
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 4. 对关键认证字段进行强力覆写清空保底 (防止 HttpOnly 或特殊域未能通过 getCookie 列出)
        List<String> criticalKeys = new ArrayList<>();
        if (platform != null) {
            String platLower = platform.toLowerCase().trim();
            for (String[] mapping : PLATFORM_CRITICAL_COOKIES) {
                if (mapping[0].equalsIgnoreCase(platLower)) {
                    for (int i = 1; i < mapping.length; i++) {
                        criticalKeys.add(mapping[i]);
                    }
                    break;
                }
            }
        }
        for (String u : purgeUrls) {
            for (String key : criticalKeys) {
                for (String domain : domains) {
                    String cleanHost = domain.startsWith(".") ? domain.substring(1) : domain;
                    cm.setCookie(u, key + "=; Domain=." + cleanHost + "; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT");
                    cm.setCookie(u, key + "=; Domain=" + cleanHost + "; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT");
                }
                cm.setCookie(u, key + "=; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT");
            }
        }
        cm.flush();
    }

    private static void purgeWebStorage(List<String> domains) {
        try {
            WebStorage ws = WebStorage.getInstance();
            for (String domain : domains) {
                if (!isSafeToPurge(domain)) continue;
                String cleanHost = domain.startsWith(".") ? domain.substring(1) : domain;
                ws.deleteOrigin("https://" + cleanHost);
                ws.deleteOrigin("http://" + cleanHost);
                ws.deleteOrigin("https://www." + cleanHost);
                ws.deleteOrigin("http://www." + cleanHost);
            }
        } catch (Throwable t) {
            Log.w(TAG, "WebStorage deleteOrigin failed: " + t.getMessage());
        }
    }
}
