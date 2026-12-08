package com.example.cookiebrowser.plugins;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebView;

import com.example.cookiebrowser.CookieHelper;
import com.example.cookiebrowser.bridge.BridgeCallback;
import com.example.cookiebrowser.bridge.IBridgePlugin;
import com.example.cookiebrowser.core.CryptoEngine;
import com.example.cookiebrowser.core.WebViewPool;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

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

    public static void captureStorage(WebView webView, List<String> origins, ValueCallback<JSONObject> callback) {
        String script = "(function() { try { var s = Object.create(null); " +
                "for(var i=0; i<localStorage.length; i++) { var k = localStorage.key(i); s[k] = localStorage.getItem(k); } " +
                "return { origin: location.origin, storage: s }; } catch(e) { return null; } })()";
        webView.evaluateJavascript(script, value -> {
            JSONObject result = new JSONObject();
            try {
                JSONObject snapshot = new JSONObject(value == null ? "{}" : value);
                String origin = snapshot.optString("origin");
                JSONObject storage = snapshot.optJSONObject("storage");
                if (origins.contains(origin) && storage != null) result.put(origin, storage);
            } catch (JSONException ignored) {}
            callback.onReceiveValue(result);
        });
    }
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
                if (page == null || page.webView == null) {
                    callback.error(404, "授权标签页已关闭，请重新发起授权。");
                    return;
                }
                String profileName = page.profileName;

                mainHandler.post(() -> {
                    try {
                        CookieManager cm = webViewPool.getCookieManager(profileName);
                        JSONArray cookiesArr = CookieHelper.captureAuthorizationCookies(webViewPool.getContext(), cm, page.profileName, job.origins, page.webView.getUrl());

                        // 如果目标 WebView 活跃，抓取当前 LocalStorage
                        captureStorage(page.webView, job.origins,
                                storageMap -> finishCapture(job, cookiesArr, storageMap, callback));

                    } catch (Exception e) {
                        Log.e(TAG, "captureSession error: " + e.getMessage(), e);
                        callback.error(500, "会话凭证采集失败，请重新授权。");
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
