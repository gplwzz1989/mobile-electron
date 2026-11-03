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
                boolean isHeadless = params.optBoolean("isHeadless", false);
                String mode = params.optString("mode", "normal");
                String preset = params.optString("preset", "");
                JSONObject hwJson = params.optJSONObject("hardware");
                HardwareConfig hwConfig = HardwareConfig.fromPresetOrParams(preset, hwJson);

                mainHandler.post(() -> {
                    try {
                        if ("floating".equalsIgnoreCase(mode) && mainActivity != null) {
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

                        // 普通标签创建
                        WebViewPool.ManagedPage newPage = webViewPool.createHeadlessPage("", profile, hwConfig, url);
                        newPage.platform = params.optString("platform", "");
                        newPage.accountName = params.optString("accountName", "");
                        newPage.customName = params.optString("name", params.optString("title", ""));
                        newPage.title = WebViewPool.formatTabTitle(newPage.platform, newPage.accountName, newPage.customName, "新标签页");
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
                String id = params.optString("id", webViewPool.getActiveForegroundPageId());
                mainHandler.post(() -> {
                    try {
                        WebViewPool.ManagedPage p = webViewPool.getPage(id);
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
                            callback.error(404, "未找到页面实例: " + id);
                        }
                    } catch (Exception e) {
                        callback.error(500, "开启调试器失败: " + e.getMessage());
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
