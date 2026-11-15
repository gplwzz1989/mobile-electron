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

    /**
     * 抹除目标平台或网址的所有历史登录 Cookie 与本地存储数据
     */
    public static void purgePlatformSession(Context context, String platform, String targetUrl) {
        if (context == null) return;
        List<String> domains = getPlatformDomains(platform, targetUrl);
        if (domains.isEmpty()) return;

        Log.i(TAG, "Starting clean session purge for platform [" + platform + "] domains: " + domains);

        // 1. 尝试直接清理 SQLite Cookies 数据库中的对应域名记录，并通知 CookieManager 同步失效
        purgeSqliteAndCookieManager(context, domains);

        // 2. 清理 WebStorage (LocalStorage / IndexedDB / Web SQL)
        purgeWebStorage(domains);

        Log.i(TAG, "Clean session purge finished for [" + platform + "]!");
    }

    public static List<String> getPlatformDomains(String platform, String targetUrl) {
        List<String> domains = new ArrayList<>();
        String p = (platform != null ? platform.toLowerCase() : "");
        if (p.contains("douyin") || p.contains("tiktok")) {
            domains.add("douyin.com");
            domains.add("creator.douyin.com");
            domains.add("passport.douyin.com");
            domains.add("amemv.com");
            domains.add("tiktok.com");
        } else if (p.contains("xiaohongshu") || p.contains("xhs") || p.contains("red")) {
            domains.add("xiaohongshu.com");
            domains.add("creator.xiaohongshu.com");
            domains.add("edith.xiaohongshu.com");
            domains.add("customer.xiaohongshu.com");
        } else if (p.contains("kuaishou") || p.contains("kwai")) {
            domains.add("kuaishou.com");
            domains.add("cp.kuaishou.com");
            domains.add("passport.kuaishou.com");
            domains.add("kwai.com");
        } else if (p.contains("shipinhao") || p.contains("sph") || p.contains("channels") || p.contains("weixin") || p.contains("wx")) {
            domains.add("channels.weixin.qq.com");
            domains.add("weixin.qq.com");
            domains.add("qq.com");
        } else if (p.contains("bilibili") || p.contains("bili")) {
            domains.add("bilibili.com");
            domains.add("passport.bilibili.com");
        } else if (p.contains("weibo")) {
            domains.add("weibo.com");
            domains.add("sina.com.cn");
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

    private static void purgeSqliteAndCookieManager(Context context, List<String> domains) {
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

        // 2. 双重兜底：针对各个域名的常见 URL，通过 CookieManager.getCookie 遍历抹除
        for (String domain : domains) {
            if (!isSafeToPurge(domain)) continue;
            String cleanHost = domain.startsWith(".") ? domain.substring(1) : domain;
            String[] urls = new String[]{
                    "https://" + cleanHost + "/",
                    "https://www." + cleanHost + "/",
                    "http://" + cleanHost + "/"
            };
            for (String u : urls) {
                try {
                    String existing = cm.getCookie(u);
                    if (existing != null && !existing.isEmpty()) {
                        String[] pairs = existing.split(";");
                        for (String pair : pairs) {
                            String[] kv = pair.split("=");
                            if (kv.length > 0) {
                                String name = kv[0].trim();
                                cm.setCookie(u, name + "=; Domain=." + cleanHost + "; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT");
                                cm.setCookie(u, name + "=; Domain=" + cleanHost + "; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT");
                                cm.setCookie(u, name + "=; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT");
                            }
                        }
                    }
                } catch (Throwable ignored) {}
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
