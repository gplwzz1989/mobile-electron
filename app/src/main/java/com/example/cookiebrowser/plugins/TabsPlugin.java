package com.example.cookiebrowser.plugins;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.webkit.WebView;

import com.example.cookiebrowser.MainActivity;
import com.example.cookiebrowser.bridge.BridgeCallback;
import com.example.cookiebrowser.bridge.IBridgePlugin;
import com.example.cookiebrowser.bridge.JsBridgeEngine;
import com.example.cookiebrowser.core.FloatingWindowManager;
import com.example.cookiebrowser.core.HardwareConfig;
import com.example.cookiebrowser.core.WebViewPool;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * 商业级多标签/页面池管理插件 (Tabs Facade Plugin)
 * 与 SaaS 系统的 window.desktopBridge.tabs 规范完全一致，统一管控普通页面与画中画悬浮窗
 */
public class TabsPlugin implements IBridgePlugin {

    private final WebViewPool webViewPool;
    private final MainActivity mainActivity;
    private final JsBridgeEngine jsBridgeEngine;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public TabsPlugin(WebViewPool webViewPool, MainActivity mainActivity, JsBridgeEngine jsBridgeEngine) {
        this.webViewPool = webViewPool;
        this.mainActivity = mainActivity;
        this.jsBridgeEngine = jsBridgeEngine;
        if (this.webViewPool != null) {
            this.webViewPool.setOnPageAutoClosedListener(pageId -> mainHandler.post(this::broadcastTabsChanged));
        }
    }

    public static boolean parseBackgroundFlag(JSONObject params) {
        if (params == null) return false;
        return params.optBoolean("background", params.optBoolean("backgroud", false));
    }

    public static double parseAutoCloseSeconds(JSONObject params, boolean background) {
        if (!background || params == null) return 0d;
        double sec = params.optDouble("autoclose_time", Double.NaN);
        if (Double.isNaN(sec)) {
            sec = params.optDouble("auto_closetime", 0d);
        }
        return (!Double.isNaN(sec) && !Double.isInfinite(sec) && sec > 0d) ? sec : 0d;
    }

    @Override
    public String getModuleName() {
        return "tabs";
    }

    @Override
    public int getRequiredTier(String action) {
        return DomainWhitelistManager.TIER_2_CORE;
    }

    @Override
    public void handleAction(String callingUrl, String action, JSONObject params, BridgeCallback callback) throws Exception {
        switch (action) {
            case "list": {
                mainHandler.post(() -> {
                    try {
                        JSONArray tabsArr = buildTabsList();
                        JSONObject res = new JSONObject();
                        res.put("ok", true);
                        res.put("code", "SUCCESS");
                        res.put("tabs", tabsArr);
                        res.put("data", tabsArr);
                        res.put("activeTabId", webViewPool.getActiveForegroundPageId());
                        callback.success(res);
                    } catch (Exception e) {
                        callback.error(500, "获取标签列表失败: " + e.getMessage());
                    }
                });
                break;
            }

            case "select":
            case "activate": {
                String id = params.optString("id", params.optString("tabId", ""));
                if (TextUtils.isEmpty(id)) {
                    callback.error(400, "参数缺少页面或标签 ID (id/tabId)");
                    return;
                }

                mainHandler.post(() -> {
                    try {
                        // 1. 先检查是否是悬浮画中画窗口
                        JSONObject floatState = FloatingWindowManager.getInstance().getFloatingWindowState(id);
                        if (floatState != null) {
                            FloatingWindowManager.getInstance().setFloatingWindowVisible(id, true);
                            FloatingWindowManager.getInstance().minimizeFloatingWindow(id, false);
                            broadcastTabsChanged();
                            JSONObject res = new JSONObject();
                            res.put("ok", true);
                            res.put("code", "SUCCESS");
                            res.put("activeId", id);
                            res.put("isFloating", true);
                            callback.success(res);
                            return;
                        }

                        // 2. 检查普通多页面池
                        if (mainActivity != null) {
                            mainActivity.openSubTab(id);
                        } else {
                            webViewPool.switchToForeground(id);
                        }
                        boolean switched = true;
                        if (switched) {
                            broadcastTabsChanged();
                            JSONObject res = new JSONObject();
                            res.put("ok", true);
                            res.put("code", "SUCCESS");
                            res.put("activeId", id);
                            res.put("isFloating", false);
                            callback.success(res);
                        } else {
                            callback.error(404, "未找到目标标签页面或切换失败: " + id);
                        }
                    } catch (Exception e) {
                        callback.error(500, "激活标签异常: " + e.getMessage());
                    }
                });
                break;
            }

            case "close": {
                String id = params.optString("id", params.optString("tabId", ""));
                if (TextUtils.isEmpty(id)) {
                    callback.error(400, "参数缺少待关闭的页面或标签 ID");
                    return;
                }

                if ("main".equalsIgnoreCase(id)) {
                    callback.error(403, "禁止关闭移动端主容器页面");
                    return;
                }

                mainHandler.post(() -> {
                    try {
                        // 1. 若为画中画悬浮窗
                        boolean floatClosed = FloatingWindowManager.getInstance().closeFloatingWindow(id);
                        if (floatClosed) {
                            broadcastTabsChanged();
                            JSONObject res = new JSONObject();
                            res.put("ok", true);
                            res.put("code", "SUCCESS");
                            res.put("closedId", id);
                            callback.success(res);
                            return;
                        }

                        // 2. 普通页面池销毁
                        WebViewPool.ManagedPage page = webViewPool.getPage(id);
                        if (page != null) {
                            webViewPool.destroyPage(id);
                            if (mainActivity != null) {
                                mainActivity.notifyTabsChanged();
                            }
                            broadcastTabsChanged();
                            JSONObject res = new JSONObject();
                            res.put("ok", true);
                            res.put("code", "SUCCESS");
                            res.put("closedId", id);
                            callback.success(res);
                        } else {
                            callback.error(404, "未找到待关闭的标签页: " + id);
                        }
                    } catch (Exception e) {
                        callback.error(500, "关闭标签页失败: " + e.getMessage());
                    }
                });
                break;
            }

            case "create": {
                String url = params.optString("url", "");
                String profile = params.optString("profile", params.optString("partition", "default"));
                boolean background = parseBackgroundFlag(params);
                double autoCloseSeconds = parseAutoCloseSeconds(params, background);
                boolean isHeadless = background || params.optBoolean("isHeadless", false);
                String mode = params.optString("mode", "normal");
                String preset = params.optString("preset", "");
                JSONObject hwJson = params.optJSONObject("hardware");
                HardwareConfig hwConfig = HardwareConfig.fromPresetOrParams(preset, hwJson);

                mainHandler.post(() -> {
                    try {
                        if (!background && "floating".equalsIgnoreCase(mode) && mainActivity != null) {
                            FloatingWindowManager.getInstance().createFloatingWindow(
                                    mainActivity,
                                    params,
                                    new FloatingWindowManager.CreateWindowCallback() {
                                        @Override
                                        public void onSuccess(JSONObject result) {
                                            broadcastTabsChanged();
                                            try {
                                                result.put("ok", true);
                                                result.put("code", "SUCCESS");
                                            } catch (Exception ignored) {}
                                            callback.success(result);
                                        }

                                        @Override
                                        public void onError(int code, String error) {
                                            callback.error(code, error);
                                        }
                                    }
                            );
                            return;
                        }

                        // 普通标签创建：若底层不支持 MULTI_PROFILE，严禁多标签并存，先清理已有子标签页
                        if (!WebViewPool.isMultiProfileSupported()) {
                            if (mainActivity != null) {
                                mainActivity.closeAllSubTabsSilently();
                            } else if (webViewPool != null) {
                                webViewPool.closeAllSubPagesSilently();
                            }
                        }
                        WebViewPool.ManagedPage newPage = webViewPool.createHeadlessPage("", profile, hwConfig, url);
                        newPage.platform = params.optString("platform", "");
                        newPage.accountName = params.optString("accountName", "");
                        newPage.customName = params.optString("name", params.optString("title", ""));
                        newPage.title = WebViewPool.formatTabTitle(newPage.platform, newPage.accountName, newPage.customName, "新标签页");
                        webViewPool.configureAutoClose(newPage, background, autoCloseSeconds);
                        if (!isHeadless) {
                            if (mainActivity != null) {
                                mainActivity.openSubTab(newPage.pageId);
                            } else {
                                webViewPool.switchToForeground(newPage.pageId);
                            }
                        } else {
                            if (mainActivity != null) {
                                mainActivity.notifyTabsChanged();
                            }
                        }
                        broadcastTabsChanged();

                        JSONObject res = new JSONObject();
                        res.put("ok", true);
                        res.put("code", "SUCCESS");
                        res.put("tabId", newPage.pageId);
                        res.put("id", newPage.pageId);
                        res.put("profileId", newPage.profileName);
                        res.put("url", url);
                        res.put("isHeadless", isHeadless);
                        res.put("background", background);
                        callback.success(res);
                    } catch (Exception e) {
                        callback.error(500, "创建新标签页失败: " + e.getMessage());
                    }
                });
                break;
            }

            case "navigate": {
                String id = params.optString("id", params.optString("tabId", ""));
                String url = params.optString("url", "");
                if (TextUtils.isEmpty(url)) {
                    callback.error(400, "缺少导航目标 URL");
                    return;
                }

                mainHandler.post(() -> {
                    try {
                        WebView targetWv = null;
                        if (!TextUtils.isEmpty(id)) {
                            WebViewPool.ManagedPage p = webViewPool.getPage(id);
                            if (p != null) targetWv = p.webView;
                        }
                        if (targetWv == null) {
                            String activeId = webViewPool.getActiveForegroundPageId();
                            WebViewPool.ManagedPage activePage = webViewPool.getPage(activeId);
                            if (activePage != null) targetWv = activePage.webView;
                        }

                        if (targetWv != null) {
                            targetWv.loadUrl(url);
                            broadcastTabsChanged();
                            JSONObject res = new JSONObject();
                            res.put("ok", true);
                            res.put("code", "SUCCESS");
                            res.put("url", url);
                            callback.success(res);
                        } else {
                            callback.error(404, "未找到可导航的标签页实例");
                        }
                    } catch (Exception e) {
                        callback.error(500, "标签导航异常: " + e.getMessage());
                    }
                });
                break;
            }

            case "dashboard": {
                mainHandler.post(() -> {
                    try {
                        if (mainActivity != null) {
                            mainActivity.switchBottomTab(0);
                        } else {
                            webViewPool.switchToForeground("main");
                        }
                        boolean ok = true;
                        broadcastTabsChanged();
                        JSONObject res = new JSONObject();
                        res.put("ok", true);
                        res.put("code", "SUCCESS");
                        res.put("activeId", "main");
                        callback.success(res);
                    } catch (Exception e) {
                        callback.error(500, "返回主仪表盘失败: " + e.getMessage());
                    }
                });
                break;
            }

            case "openDevTools": {
                String id = params.optString("id", "");
                if (TextUtils.isEmpty(id) && mainActivity != null && mainActivity.getActiveSubTabId() != null) {
                    id = mainActivity.getActiveSubTabId();
                }
                if (TextUtils.isEmpty(id)) {
                    id = webViewPool.getActiveForegroundPageId();
                }
                final String targetId = id;
                mainHandler.post(() -> {
                    try {
                        if (mainActivity != null) {
                            JSONObject res = mainActivity.openDevToolsForPage(targetId);
                            callback.success(res);
                        } else {
                            WebViewPool.ManagedPage p = webViewPool.getPage(targetId);
                            if (p != null && p.webView != null) {
                                String erudaScript = "if (window.eruda) { window.eruda.show(); } else { " +
                                        "var script = document.createElement('script'); " +
                                        "script.src = 'https://cdn.jsdelivr.net/npm/eruda'; " +
                                        "document.body.appendChild(script); " +
                                        "script.onload = function () { eruda.init(); eruda.show(); }; }";
                                p.webView.evaluateJavascript(erudaScript, null);
                                JSONObject res = new JSONObject();
                                res.put("ok", true);
                                res.put("code", "SUCCESS");
                                res.put("opened", true);
                                callback.success(res);
                            } else {
                                callback.error(404, "未找到页面实例: " + targetId);
                            }
                        }
                    } catch (Exception e) {
                        callback.error(500, "开启调试器失败: " + e.getMessage());
                    }
                });
                break;
            }

            case "openAuthTab":
            case "open-auth": {
                String type = params.optString("type", "custom");
                String name = params.optString("name", "网站授权");
                String url = params.optString("url", "");
                String websiteAccountId = params.optString("websiteAccountId", "");
                String environmentId = params.optString("environmentId", "");
                boolean showSaveButton = params.optBoolean("showSaveButton", true);
                JSONObject envelope = params.optJSONObject("envelope");
                String requestId = params.optString("requestId", "");

                if (TextUtils.isEmpty(url)) {
                    callback.error(400, "缺少授权网址 URL");
                    return;
                }

                mainHandler.post(() -> {
                    try {
                        // 1. 确定物理隔离 Profile 分区 (禁止使用 default 避免串号)
                        String targetProfile;
                        if (!TextUtils.isEmpty(environmentId)) {
                            targetProfile = "profile_" + environmentId;
                        } else if (!TextUtils.isEmpty(websiteAccountId)) {
                            targetProfile = "profile_custom_" + websiteAccountId;
                        } else {
                            targetProfile = "profile_auth_" + java.util.UUID.randomUUID().toString().substring(0, 8);
                        }

                        // 2. 若携带加密信封，则解密恢复指纹与 Cookie
                        HardwareConfig hwConfig = HardwareConfig.createFlagship();
                        String customUA = null;
                        if (!TextUtils.isEmpty(requestId) && envelope != null) {
                            try {
                                JSONObject decrypted = com.example.cookiebrowser.core.CryptoEngine.getInstance().decryptLaunchEnvelope(requestId, envelope);
                                if (decrypted != null) {
                                    JSONObject fingerprint = decrypted.optJSONObject("fingerprint");
                                    if (fingerprint != null) {
                                        if (fingerprint.has("hardwareConcurrency")) hwConfig.cpuCores = fingerprint.optInt("hardwareConcurrency", hwConfig.cpuCores);
                                        if (fingerprint.has("deviceMemory")) hwConfig.deviceMemory = fingerprint.optInt("deviceMemory", hwConfig.deviceMemory);
                                        if (fingerprint.has("glVendor")) hwConfig.glVendor = fingerprint.optString("glVendor", hwConfig.glVendor);
                                        if (fingerprint.has("glRenderer")) hwConfig.glRenderer = fingerprint.optString("glRenderer", hwConfig.glRenderer);
                                    }
                                    customUA = decrypted.optString("userAgent", null);

                                    JSONArray cookies = decrypted.optJSONArray("cookies");
                                    JSONObject sessionObj = decrypted.optJSONObject("session");
                                    if (cookies == null && sessionObj != null) {
                                        cookies = sessionObj.optJSONArray("cookies");
                                    }
                                    if (cookies != null && cookies.length() > 0) {
                                        android.webkit.CookieManager cm = webViewPool.getCookieManager(targetProfile);
                                        List<String> baseOrigins = new java.util.ArrayList<>();
                                        JSONArray originsJson = sessionObj != null ? sessionObj.optJSONArray("origins") : null;
                                        if (originsJson != null) {
                                            for (int i = 0; i < originsJson.length(); i++) {
                                                baseOrigins.add(originsJson.optString(i));
                                            }
                                        }
                                        JSONArray resolvedOrigins = new JSONArray(com.example.cookiebrowser.CookieHelper.resolveRelatedOrigins(url, baseOrigins));
                                        com.example.cookiebrowser.CookieHelper.restoreAuthorizationCookies(cm, cookies, resolvedOrigins, url);
                                    }
                                }
                            } catch (Exception ex) {
                                android.util.Log.w("TabsPlugin", "解密授权环境信封异常: " + ex.getMessage());
                            }
                        }

                        // 3. 创建托管页面
                        WebViewPool.ManagedPage newPage = webViewPool.createHeadlessPage(customUA, targetProfile, hwConfig, url);
                        newPage.platform = "custom".equals(type) ? "website" : type;
                        newPage.accountName = name;
                        newPage.customName = name;
                        newPage.authType = type;
                        newPage.websiteAccountId = websiteAccountId;
                        newPage.showSaveButton = showSaveButton;
                        newPage.title = WebViewPool.formatTabTitle(newPage.platform, name, "", "网站");

                        if (mainActivity != null) {
                            mainActivity.openSubTab(newPage.pageId);
                        } else {
                            webViewPool.switchToForeground(newPage.pageId);
                        }
                        broadcastTabsChanged();

                        JSONObject res = new JSONObject();
                        res.put("ok", true);
                        res.put("code", "SUCCESS");
                        res.put("tabId", newPage.pageId);
                        res.put("id", newPage.pageId);
                        res.put("type", type);
                        res.put("profileId", targetProfile);
                        callback.success(res);
                    } catch (Exception e) {
                        callback.error(500, "打开授权标签页失败: " + e.getMessage());
                    }
                });
                break;
            }

            case "saveAuth":
            case "save-auth": {
                String id = params.optString("id", params.optString("tabId", ""));
                if (TextUtils.isEmpty(id)) {
                    id = webViewPool.getActiveForegroundPageId();
                }
                final String targetTabId = id;
                mainHandler.post(() -> {
                    try {
                        WebViewPool.ManagedPage p = webViewPool.getPage(targetTabId);
                        if (p == null) {
                            callback.error(404, "未找到目标标签: " + targetTabId);
                            return;
                        }
                        if (mainActivity != null) {
                            mainActivity.saveTabAuthorization(p);
                        }
                        JSONObject res = new JSONObject();
                        res.put("ok", true);
                        res.put("code", "SUCCESS");
                        res.put("tabId", targetTabId);
                        callback.success(res);
                    } catch (Exception e) {
                        callback.error(500, "保存授权失败: " + e.getMessage());
                    }
                });
                break;
            }

            default:
                callback.error(404, "TabsPlugin 未知操作动作: " + action);
                break;
        }
    }

    private JSONArray buildTabsList() {
        JSONArray tabsArr = new JSONArray();
        String activeForegroundId = webViewPool.getActiveForegroundPageId();

        // 1. 普通多页面池实例
        List<WebViewPool.ManagedPage> pages = webViewPool.getAllPages();
        for (WebViewPool.ManagedPage page : pages) {
            try {
                JSONObject tab = new JSONObject();
                tab.put("id", page.pageId);
                tab.put("tabId", page.pageId);
                tab.put("title", (page.webView != null && page.webView.getTitle() != null) ? page.webView.getTitle() : page.pageId);
                tab.put("url", (page.webView != null && page.webView.getUrl() != null) ? page.webView.getUrl() : "");
                tab.put("active", page.pageId.equals(activeForegroundId) && !page.isHeadless);
                tab.put("isHeadless", page.isHeadless);
                tab.put("background", page.isBackgroundHidden);
                tab.put("isFloating", false);
                tab.put("profileId", page.profileName);
                tab.put("createdAt", page.createdAt);
                tabsArr.put(tab);
            } catch (Exception ignored) {}
        }

        // 2. 悬浮画中画窗口实例
        List<JSONObject> floatWindows = FloatingWindowManager.getInstance().getAllFloatingWindowStates();
        for (JSONObject fw : floatWindows) {
            try {
                JSONObject tab = new JSONObject();
                String fId = fw.optString("id", "floating");
                tab.put("id", fId);
                tab.put("tabId", fId);
                tab.put("title", fw.optString("title", "悬浮画中画"));
                tab.put("url", fw.optString("url", ""));
                tab.put("active", false);
                tab.put("isHeadless", false);
                tab.put("isFloating", true);
                tab.put("profileId", "default");
                tab.put("createdAt", System.currentTimeMillis());
                tabsArr.put(tab);
            } catch (Exception ignored) {}
        }

        return tabsArr;
    }

    private void broadcastTabsChanged() {
        if (jsBridgeEngine != null) {
            try {
                JSONObject payload = new JSONObject();
                payload.put("tabs", buildTabsList());
                payload.put("activeId", webViewPool.getActiveForegroundPageId());
                payload.put("timestamp", System.currentTimeMillis());
                jsBridgeEngine.broadcastEvent("tabs:changed", payload);
            } catch (Exception ignored) {}
        }
    }
}
