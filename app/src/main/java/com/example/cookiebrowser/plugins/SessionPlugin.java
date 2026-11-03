package com.example.cookiebrowser.plugins;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.webkit.CookieManager;

import com.example.cookiebrowser.CookieHelper;
import com.example.cookiebrowser.bridge.BridgeCallback;
import com.example.cookiebrowser.bridge.IBridgePlugin;
import com.example.cookiebrowser.core.CryptoEngine;
import com.example.cookiebrowser.core.WebViewPool;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话与凭证安全捕获插件 (对接 desktop.observeSession / captureSession 与端侧物理隔离 Cookie 库)
 */
public class SessionPlugin implements IBridgePlugin {

    private static final String TAG = "SessionPlugin";

    public static class SessionJob {
        public final String id;
        public final String tabId;
        public final List<String> origins;
        public final String publicKeyPem;
        public final String operationId;
        public final long expiresAt;

        public SessionJob(String id, String tabId, List<String> origins, String publicKeyPem, String operationId, long expiresAt) {
            this.id = id;
            this.tabId = tabId;
            this.origins = origins;
            this.publicKeyPem = publicKeyPem;
            this.operationId = operationId;
            this.expiresAt = expiresAt;
        }
    }

    private final WebViewPool webViewPool;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, SessionJob> jobs = new ConcurrentHashMap<>();

    public SessionPlugin(WebViewPool webViewPool) {
        this.webViewPool = webViewPool;
    }

    @Override
    public String getModuleName() {
        return "session";
    }

    @Override
    public int getRequiredTier(String action) {
        return DomainWhitelistManager.TIER_2_CORE;
    }

    @Override
    public void handleAction(String callingUrl, String action, JSONObject params, BridgeCallback callback) throws Exception {
        switch (action) {
            case "observe":
            case "open": {
                String tabId = params.optString("tabId", "");
                String operationId = params.optString("operationId", "");
                String publicKeyPem = params.optString("publicKey", "");
                JSONArray originsJson = params.optJSONArray("origins");

                if (TextUtils.isEmpty(operationId) || TextUtils.isEmpty(publicKeyPem)) {
                    callback.error(400, "参数错误: operationId 与 publicKey 不能为空");
                    return;
                }

                List<String> origins = new ArrayList<>();
                if (originsJson != null) {
                    for (int i = 0; i < originsJson.length(); i++) {
                        String o = originsJson.optString(i, "");
                        if (!TextUtils.isEmpty(o)) {
                            origins.add(o);
                        }
                    }
                }

                if (origins.isEmpty()) {
                    callback.error(400, "参数错误: origins 来源列表不能为空");
                    return;
                }

                // 若未指定 tabId，优先匹配前台活跃页面
                if (TextUtils.isEmpty(tabId)) {
                    tabId = webViewPool.getActiveForegroundPageId();
                }

                String jobId = UUID.randomUUID().toString();
                long expiresAt = System.currentTimeMillis() + 15 * 60 * 1000; // 15 分钟
                SessionJob job = new SessionJob(jobId, tabId, origins, publicKeyPem, operationId, expiresAt);
                jobs.put(jobId, job);

                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("id", jobId);

                JSONObject data = new JSONObject();
                data.put("id", jobId);
                res.put("data", data);
                callback.success(res);
                break;
            }

            case "read": {
                String id = params.optString("id", "");
                SessionJob job = jobs.get(id);
                if (job == null || System.currentTimeMillis() > job.expiresAt) {
                    callback.error(404, "会话观察任务不存在或已失效");
                    return;
                }

                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("id", id);
                res.put("storageKeys", new JSONObject());
                res.put("data", new JSONObject());
                callback.success(res);
                break;
            }

            case "capture": {
                String id = params.optString("id", "");
                SessionJob job = jobs.get(id);
                if (job == null || System.currentTimeMillis() > job.expiresAt) {
                    callback.error(404, "会话观察任务不存在或已失效");
                    return;
                }

                WebViewPool.ManagedPage page = webViewPool.getPage(job.tabId);
                String profileName = page != null ? page.profileName : "default";

                mainHandler.post(() -> {
                    try {
                        CookieManager cm = webViewPool.getCookieManager(profileName);
                        cm.flush();

                        JSONArray cookiesArr = new JSONArray();
                        for (String origin : job.origins) {
                            String cookieHeader = cm.getCookie(origin);
                            if (!TextUtils.isEmpty(cookieHeader)) {
                                String host = "";
                                try {
                                    host = URI.create(origin).getHost();
                                } catch (Exception ignored) {}

                                String[] parts = cookieHeader.split(";");
                                for (String part : parts) {
                                    String item = part.trim();
                                    int eqIdx = item.indexOf('=');
                                    if (eqIdx > 0) {
                                        String name = item.substring(0, eqIdx).trim();
                                        String val = item.substring(eqIdx + 1).trim();
                                        JSONObject c = new JSONObject();
                                        c.put("name", name);
                                        c.put("value", val);
                                        c.put("domain", host);
                                        c.put("path", "/");
                                        c.put("secure", true);
                                        c.put("httpOnly", true);
                                        cookiesArr.put(c);
                                    }
                                }
                            }
                        }

                        // 如果目标 WebView 活跃，抓取当前 LocalStorage
                        JSONObject storageMap = new JSONObject();
                        if (page != null && page.webView != null) {
                            page.webView.evaluateJavascript(
                                    "(function() { try { var s = {}; for(var i=0; i<localStorage.length; i++) { var k = localStorage.key(i); s[k] = localStorage.getItem(k); } return JSON.stringify(s); } catch(e) { return '{}'; } })()",
                                    lsJson -> {
                                        try {
                                            if (lsJson != null && !lsJson.equals("null")) {
                                                String cleaned = lsJson;
                                                if (cleaned.startsWith("\"") && cleaned.endsWith("\"")) {
                                                    cleaned = cleaned.substring(1, cleaned.length() - 1).replace("\\\"", "\"");
                                                }
                                                if (!job.origins.isEmpty()) {
                                                    storageMap.put(job.origins.get(0), new JSONObject(cleaned));
                                                }
                                            }
                                        } catch (Exception ignored) {}

                                        finishCapture(job, cookiesArr, storageMap, callback);
                                    }
                            );
                        } else {
                            finishCapture(job, cookiesArr, storageMap, callback);
                        }

                    } catch (Exception e) {
                        Log.e(TAG, "captureSession error: " + e.getMessage(), e);
                        callback.error(500, "会话凭证捕获失败: " + e.getMessage());
                    }
                });
                break;
            }

            case "close": {
                String id = params.optString("id", "");
                jobs.remove(id);
                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("success", true);
                callback.success(res);
                break;
            }

            default: {
                callback.error(404, "未知的会话操作: " + action);
                break;
            }
        }
    }

    private void finishCapture(SessionJob job, JSONArray cookiesArr, JSONObject storageMap, BridgeCallback callback) {
        try {
            JSONObject snapshot = new JSONObject();
            snapshot.put("operationId", job.operationId);
            snapshot.put("cookies", cookiesArr);
            snapshot.put("storage", storageMap);

            JSONObject encrypted = CryptoEngine.getInstance().encryptSessionSnapshot(job.operationId, job.publicKeyPem, snapshot);

            JSONObject res = new JSONObject();
            res.put("ok", true);
            res.put("wrappedKey", encrypted.optString("wrappedKey"));
            res.put("iv", encrypted.optString("iv"));
            res.put("ciphertext", encrypted.optString("ciphertext"));
            res.put("tag", encrypted.optString("tag"));

            JSONObject data = new JSONObject(res.toString());
            res.put("data", data);

            callback.success(res);
        } catch (Exception e) {
            Log.e(TAG, "finishCapture error: " + e.getMessage(), e);
            callback.error(500, "打包加密会话信封失败: " + e.getMessage());
        }
    }
}
