package com.example.cookiebrowser.plugins;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import com.example.cookiebrowser.CookieHelper;
import com.example.cookiebrowser.MainActivity;
import com.example.cookiebrowser.bridge.BridgeCallback;
import com.example.cookiebrowser.bridge.IBridgePlugin;
import com.example.cookiebrowser.core.CryptoEngine;
import com.example.cookiebrowser.core.HardwareConfig;
import com.example.cookiebrowser.core.WebViewPool;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * 环境管理与加密启动插件 (对接 desktop.environments 与 desktop-launch-v1 信封)
 */
public class EnvironmentPlugin implements IBridgePlugin {

    private static final String TAG = "EnvironmentPlugin";

    private final WebViewPool webViewPool;
    private final WeakReference<MainActivity> activityRef;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public EnvironmentPlugin(WebViewPool webViewPool, MainActivity activity) {
        this.webViewPool = webViewPool;
        this.activityRef = new WeakReference<>(activity);
    }

    @Override
    public String getModuleName() {
        return "environments";
    }

    @Override
    public int getRequiredTier(String action) {
        return DomainWhitelistManager.TIER_1_BUSINESS;
    }

    @Override
    public void handleAction(String callingUrl, String action, JSONObject params, BridgeCallback callback) throws Exception {
        switch (action) {
            case "prepareLaunch": {
                String scope = params.optString("scope", "");
                String resourceId = params.optString("resourceId", "");
                if (TextUtils.isEmpty(scope) || TextUtils.isEmpty(resourceId)) {
                    callback.error(400, "参数错误: scope 与 resourceId 不能为空");
                    return;
                }

                try {
                    CryptoEngine.PendingLaunch launch = CryptoEngine.getInstance().prepareLaunch(scope, resourceId);
                    JSONObject res = new JSONObject();
                    res.put("ok", true);
                    res.put("requestId", launch.requestId);
                    res.put("protocol", CryptoEngine.PROTOCOL_FORMAT);
                    res.put("scope", launch.scope);
                    res.put("resourceId", launch.resourceId);
                    res.put("publicKey", launch.publicKeyPem);
                    res.put("nonce", launch.nonce);

                    JSONObject data = new JSONObject(res.toString());
                    res.put("data", data);
                    callback.success(res);
                } catch (Exception e) {
                    Log.e(TAG, "prepareLaunch error: " + e.getMessage(), e);
                    callback.error(500, "生成启动准备凭据失败: " + e.getMessage());
                }
                break;
            }

            case "launch":
            case "launchEncrypted": {
                String requestId = params.optString("requestId", "");
                JSONObject envelope = params.optJSONObject("envelope");
                if (TextUtils.isEmpty(requestId) || envelope == null) {
                    callback.error(400, "参数错误: requestId 与 envelope 不能为空");
                    return;
                }

                try {
                    // 1. 解密启动信封
                    JSONObject profile = CryptoEngine.getInstance().decryptLaunchEnvelope(requestId, envelope);
                    String resourceId = envelope.optString("resourceId");
                    String targetUrl = profile.optString("url", "about:blank");

                    // 2. 映射硬件指纹伪装
                    HardwareConfig hwConfig = HardwareConfig.createFlagship();
                    JSONObject fingerprint = profile.optJSONObject("fingerprint");
                    if (fingerprint != null) {
                        if (fingerprint.has("hardwareConcurrency")) {
                            hwConfig.cpuCores = fingerprint.optInt("hardwareConcurrency", hwConfig.cpuCores);
                        }
                        if (fingerprint.has("deviceMemory")) {
                            hwConfig.deviceMemory = fingerprint.optInt("deviceMemory", hwConfig.deviceMemory);
                        }
                        if (fingerprint.has("glVendor")) {
                            hwConfig.glVendor = fingerprint.optString("glVendor", hwConfig.glVendor);
                        }
                        if (fingerprint.has("glRenderer")) {
                            hwConfig.glRenderer = fingerprint.optString("glRenderer", hwConfig.glRenderer);
                        }
                    }

                    String customUA = profile.optString("userAgent", null);
                    boolean background = TabsPlugin.parseBackgroundFlag(params);
                    double autoCloseSeconds = TabsPlugin.parseAutoCloseSeconds(params, background);

                    // 3. 在主线程创建独立 Profile WebView 实例
                    mainHandler.post(() -> {
                        try {
                            MainActivity act = activityRef.get();
                            String profileName = "profile_" + resourceId;
                            String targetPlatform = profile.optString("platform", envelope.optString("platform", ""));

                            // 核心安全隔离：若底层设备不支持 MULTI_PROFILE 物理隔离，严禁多标签并发共存！
                            // 必须先优雅关闭并销毁已有全部子标签页，彻底清空旧平台的残留会话缓存，杜绝数据串号
                            if (!WebViewPool.isMultiProfileSupported()) {
                                if (act != null) {
                                    act.closeAllSubTabsSilently();
                                } else if (webViewPool != null) {
                                    webViewPool.closeAllSubPagesSilently();
                                }
                                android.content.Context ctx = act != null ? act : (webViewPool != null ? webViewPool.getContext() : null);
                                if (ctx != null) {
                                    com.example.cookiebrowser.core.CleanSessionManager.purgePlatformSession(ctx, targetPlatform, targetUrl);
                                }
                            }

                            WebViewPool.ManagedPage page = webViewPool.createHeadlessPage(customUA, profileName, hwConfig, targetUrl);
                            webViewPool.configureAutoClose(page, background, autoCloseSeconds);
                            page.platform = targetPlatform;
                            page.accountName = profile.optString("accountName", profile.optString("username", envelope.optString("accountName", "")));
                            page.customName = profile.optString("name", envelope.optString("name", ""));
                            page.title = WebViewPool.formatTabTitle(page.platform, page.accountName, page.customName, "账号环境");

                            // 关联账号身份与会话观察属性（对齐桌面端 session-observer 规范）
                            boolean isWebsite = "website".equalsIgnoreCase(targetPlatform) || targetUrl.contains("website");
                            page.authType = isWebsite ? "custom" : "platform";
                            page.accountId = resourceId;
                            page.websiteAccountId = isWebsite ? resourceId : "";
                            page.hasPushedAuthUpdate = false;

                            JSONObject authCfg = new JSONObject();
                            authCfg.put("type", page.authType);
                            authCfg.put("accountId", resourceId);
                            if (isWebsite) {
                                authCfg.put("websiteAccountId", resourceId);
                            }
                            authCfg.put("platformKey", targetPlatform);
                            authCfg.put("platform", targetPlatform);
                            authCfg.put("expectedUserId", profile.optString("platformUserId", profile.optString("uid", envelope.optString("platformUserId", ""))));
                            authCfg.put("accountName", page.accountName);
                            page.authConfig = authCfg;

                            // 4. 恢复并写入账号隔离 Cookie (若有，且未被本机更新版本覆盖)
                            JSONArray cookies = profile.optJSONArray("cookies");
                            JSONObject session = profile.optJSONObject("session");
                            if (cookies == null && session != null) {
                                cookies = session.optJSONArray("cookies");
                            }

                            long sessionVersion = session != null ? session.optLong("version", 0L) : 0L;
                            android.content.Context ctx = act != null ? act : (webViewPool != null ? webViewPool.getContext() : null);
                            if (cookies != null && cookies.length() > 0 && CookieHelper.shouldRestoreSessionVersion(ctx, profileName, sessionVersion)) {
                                JSONArray origins = session == null ? null : session.optJSONArray("origins");
                                List<String> baseOrigins = new java.util.ArrayList<>();
                                if (origins != null) {
                                    for (int i = 0; i < origins.length(); i++) {
                                        baseOrigins.add(origins.optString(i));
                                    }
                                }
                                JSONArray resolvedOrigins = new JSONArray(CookieHelper.resolveRelatedOrigins(targetUrl, baseOrigins));
                                CookieHelper.restoreAuthorizationCookies(webViewPool.getCookieManager(profileName), cookies, resolvedOrigins, targetUrl);
                                CookieHelper.markSessionVersion(ctx, profileName, sessionVersion);
                            }

                            // 5. 非后台模式自动切到前台展示该环境页面
                            if (!background) {
                                if (act != null) {
                                    act.openSubTab(page.pageId);
                                } else {
                                    webViewPool.switchToForeground(page.pageId);
                                }
                            } else if (act != null) {
                                act.notifyTabsChanged();
                            }

                            JSONObject res = new JSONObject();
                            res.put("ok", true);
                            res.put("tabId", page.pageId);
                            res.put("environmentId", resourceId);
                            res.put("background", background);

                            JSONObject data = new JSONObject();
                            data.put("tabId", page.pageId);
                            data.put("environmentId", resourceId);
                            data.put("background", background);
                            res.put("data", data);

                            callback.success(res);
                        } catch (Exception e) {
                            Log.e(TAG, "Failed to instantiate environment page: " + e.getMessage(), e);
                            callback.error(500, "启动独立 Profile 环境页面失败: " + e.getMessage());
                        }
                    });

                } catch (Exception e) {
                    Log.e(TAG, "launchEncrypted error: " + e.getMessage(), e);
                    callback.error(500, "解密启动配置信封失败: " + e.getMessage());
                }
                break;
            }

            case "list": {
                List<WebViewPool.ManagedPage> allPages = webViewPool.getAllPages();
                JSONArray list = new JSONArray();
                String activeId = webViewPool.getActiveForegroundPageId();

                for (WebViewPool.ManagedPage page : allPages) {
                    JSONObject item = new JSONObject();
                    item.put("id", page.pageId);
                    item.put("profileId", page.profileName);
                    item.put("active", page.pageId.equals(activeId));
                    item.put("isForeground", page.isForeground);
                    item.put("url", page.webView != null ? page.webView.getUrl() : "");
                    item.put("title", page.webView != null ? page.webView.getTitle() : page.pageId);

                    JSONObject extRef = new JSONObject();
                    extRef.put("resourceId", page.profileName);
                    extRef.put("scope", "default");
                    item.put("externalReference", extRef);
                    list.put(item);
                }

                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("tabs", list);
                res.put("environments", list);
                res.put("activeId", activeId);
                res.put("data", list);
                callback.success(res);
                break;
            }

            case "close": {
                String id = params.optString("id", params.optString("tabId"));
                if (!TextUtils.isEmpty(id)) {
                    mainHandler.post(() -> webViewPool.destroyPage(id));
                }
                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("success", true);
                callback.success(res);
                break;
            }

            case "remove": {
                String id = params.optString("id", params.optString("profileId"));
                if (!TextUtils.isEmpty(id)) {
                    mainHandler.post(() -> webViewPool.deleteProfile(id));
                }
                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("success", true);
                callback.success(res);
                break;
            }

            case "update": {
                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("success", true);
                callback.success(res);
                break;
            }

            default: {
                callback.error(404, "未知的环境管理动作: " + action);
                break;
            }
        }
    }
}
