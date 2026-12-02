package com.example.cookiebrowser.bridge;

import android.os.Handler;
import android.os.Looper;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.example.cookiebrowser.core.NodeRuntimeManager;
import com.example.cookiebrowser.plugins.MediaPublishPlugin;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 商业级 JSON-RPC 2.0 桥接调度引擎与权限网关
 */
public class JsBridgeEngine {

    private static final String TAG = "JsBridgeEngine";
    private static final String MEDIA_PUBLISH_CHANNEL = "NativeMediaPublish";
    private static final String MEDIA_PUBLISH_EVENT = "media-publish:event";
    private static final String AI_CREATE_EVENT = "ai-create:event";
    private static final String AI_CREATE_CHATGPT_EVENT = "ai-create:chatgpt-event";

    private final WeakReference<WebView> webViewRef;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService threadPool = Executors.newCachedThreadPool();

    private final Map<String, IBridgePlugin> pluginMap = new ConcurrentHashMap<>();
    private NodeRuntimeManager.NodeEventListener mediaPublishListener;
    private JavaScriptReplyProxy mediaPublishPage;
    private NodeRuntimeManager.NodeEventListener aiCreateListener;
    private NodeRuntimeManager.NodeEventListener aiCreateChatGPTListener;

    public JsBridgeEngine(WebView webView) {
        this.webViewRef = new WeakReference<>(webView);
        // 豆包与 ChatGPT 创作事件走通用 RPC 事件通道（非 WebMessageListener），只需把 Node 事件转发给网页。
        this.aiCreateListener = (event, payload) -> sendEvent(event, payload);
        this.aiCreateChatGPTListener = (event, payload) -> sendEvent(event, payload);
        NodeRuntimeManager.getInstance().registerEventListener(AI_CREATE_EVENT, this.aiCreateListener);
        NodeRuntimeManager.getInstance().registerEventListener(AI_CREATE_CHATGPT_EVENT, this.aiCreateChatGPTListener);
    }

    public void registerPlugin(IBridgePlugin plugin) {
        if (plugin != null) {
            pluginMap.put(plugin.getModuleName().toLowerCase(), plugin);
        }
    }

    public void enableMediaPublish(String homeUrl) {
        WebView homeView = webViewRef.get();
        if (homeView == null || homeUrl == null || !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return;
        Uri home = Uri.parse(homeUrl);
        String host = home.getHost();
        String scheme = home.getScheme();
        if (host == null || (!"https".equals(scheme) && !"http".equals(scheme))) return;
        String origin = scheme + "://" + home.getEncodedAuthority();
        MediaPublishPlugin plugin = new MediaPublishPlugin(homeView.getContext());
        // WebMessageListener 提供真实来源与主框架标识，通用 AndroidBridge 不受理发布指令。
        WebViewCompat.addWebMessageListener(homeView, MEDIA_PUBLISH_CHANNEL, Collections.singleton(origin),
                (view, message, sourceOrigin, isMainFrame, reply) -> {
                    if (!isMainFrame || !isMediaPublishHome(home, view.getUrl()) ||
                            !DomainWhitelistManager.getInstance().checkPermission(view.getUrl(), plugin.getRequiredTier("capabilities"))) return;
                    String requestId = "";
                    try {
                        String payload = message.getData();
                        if (payload == null || payload.length() > 8 * 1024 * 1024) return;
                        JSONObject request = new JSONObject(payload);
                        requestId = request.getString("id");
                        String id = requestId;
                        String action = request.getString("action");
                        JSONObject input = request.getJSONObject("params");
                        mediaPublishPage = reply;
                        plugin.handleAction(view.getUrl(), action, input, new BridgeCallback() {
                            @Override
                            public void success(JSONObject result) {
                                sendMediaPublishReply(reply, id, 200, "操作成功", result);
                            }

                            @Override
                            public void error(int code, String message) {
                                sendMediaPublishReply(reply, id, code, message, new JSONObject());
                            }
                        });
                    } catch (Exception error) {
                        sendMediaPublishReply(reply, requestId, 400, "发布指令格式无效。", new JSONObject());
                    }
                });
        mediaPublishListener = (event, payload) -> {
            WebView view = webViewRef.get();
            if (view == null || mediaPublishPage == null || !isMediaPublishHome(home, view.getUrl())) return;
            try {
                mediaPublishPage.postMessage(new JSONObject().put("event", event).put("data", payload).toString());
            } catch (Exception error) {
                Log.w(TAG, "Media publish event delivery failed");
            }
        };
        NodeRuntimeManager.getInstance().registerEventListener(MEDIA_PUBLISH_EVENT, mediaPublishListener);
        NodeRuntimeManager.getInstance().registerEventListener("media-interaction:available", mediaPublishListener);
    }

    private boolean isMediaPublishHome(Uri home, String url) {
        if (url == null) return false;
        Uri page = Uri.parse(url);
        String path = page.getEncodedPath();
        String homePath = home.getEncodedPath();
        return TextUtils.equals(home.getScheme(), page.getScheme())
                && TextUtils.equals(home.getEncodedAuthority(), page.getEncodedAuthority())
                && TextUtils.equals(TextUtils.isEmpty(homePath) ? "/" : homePath, TextUtils.isEmpty(path) ? "/" : path)
                && TextUtils.equals(home.getEncodedQuery(), page.getEncodedQuery());
    }

    private void sendMediaPublishReply(JavaScriptReplyProxy reply, String id, int code, String message, JSONObject data) {
        try {
            reply.postMessage(new JSONObject().put("id", id).put("code", code).put("message", message).put("data", data).toString());
        } catch (Exception error) {
            Log.w(TAG, "Media publish reply delivery failed");
        }
    }

    /**
     * JS 统一调用的 RPC 入口
     */
    @JavascriptInterface
    public void dispatch(String jsonString) {
        if (TextUtils.isEmpty(jsonString)) {
            Log.e(TAG, "Empty RPC dispatch payload");
            return;
        }

        threadPool.execute(() -> processRpcRequest(jsonString));
    }

    private void processRpcRequest(String jsonString) {
        String reqId = "";
        try {
            JSONObject req = new JSONObject(jsonString);
            reqId = req.optString("id", "");
            String module = req.optString("module", "").toLowerCase();
            String action = req.optString("action", "");
            JSONObject params = req.optJSONObject("params");
            if (params == null) {
                params = new JSONObject();
            }

            final String finalReqId = reqId;

            // 1. 获取当前调用方的真实 URL
            WebView webView = webViewRef.get();
            if (webView == null) {
                return;
            }

            final String currentUrl = getWebViewUrlSynchronously(webView);

            // 2. 查找对应插件 (支持 desktop -> system 别名映射)
            IBridgePlugin plugin = pluginMap.get(module);
            if (plugin == null && "desktop".equals(module)) {
                plugin = pluginMap.get("system");
            }
            if (plugin == null && "environment".equals(module)) {
                plugin = pluginMap.get("environments");
            }
            if (plugin == null && "sessions".equals(module)) {
                plugin = pluginMap.get("session");
            }
            if (plugin == null && "tab".equals(module)) {
                plugin = pluginMap.get("tabs");
            }
            if (plugin == null && ("tasks".equals(module) || "task".equals(module))) {
                plugin = pluginMap.get("platform");
            }
            if (plugin == null) {
                sendErrorResponse(finalReqId, 404, "未找到原生插件模块: " + module);
                return;
            }

            // 3. 安全白名单与权限级别拦截
            int requiredTier = plugin.getRequiredTier(action);
            boolean authorized = DomainWhitelistManager.getInstance().checkPermission(currentUrl, requiredTier);

            if (!authorized) {
                Log.w(TAG, "Access Denied: URL [" + currentUrl + "] attempted to call [" + module + "." + action + "] (Tier " + requiredTier + ")");
                sendErrorResponse(finalReqId, 401, "权限不足: 域名未加入白名单授权级别 " + requiredTier);
                return;
            }

            // 4. 分发执行动作
            plugin.handleAction(currentUrl, action, params, new BridgeCallback() {
                @Override
                public void success(JSONObject data) {
                    sendSuccessResponse(finalReqId, data);
                }

                @Override
                public void error(int code, String message) {
                    sendErrorResponse(finalReqId, code, message);
                }
            });

        } catch (Exception e) {
            Log.e(TAG, "RPC Execution Error: " + e.getMessage(), e);
            sendErrorResponse(reqId, 500, "原生执行异常: " + (e.getMessage() != null ? e.getMessage() : "内部错误"));
        }
    }

    private String getWebViewUrlSynchronously(WebView webView) {
        final String[] urlHolder = new String[1];
        if (Looper.myLooper() == Looper.getMainLooper()) {
            urlHolder[0] = webView.getUrl();
        } else {
            final Object lock = new Object();
            mainHandler.post(() -> {
                synchronized (lock) {
                    urlHolder[0] = webView.getUrl();
                    lock.notify();
                }
            });
            synchronized (lock) {
                try {
                    lock.wait(500);
                } catch (InterruptedException ignored) {}
            }
        }
        return urlHolder[0] != null ? urlHolder[0] : "";
    }

    private void sendSuccessResponse(String reqId, JSONObject data) {
        try {
            JSONObject resp = new JSONObject();
            resp.put("id", reqId);
            resp.put("code", 200);
            resp.put("data", data != null ? data : new JSONObject());
            resp.put("message", "success");

            invokeJsFunction("__onNativeRpcResponse", resp.toString());
        } catch (Exception e) {
            Log.e(TAG, "Failed to build success response: " + e.getMessage());
        }
    }

    private void sendErrorResponse(String reqId, int code, String message) {
        try {
            JSONObject resp = new JSONObject();
            resp.put("id", reqId);
            resp.put("code", code);
            resp.put("data", new JSONObject());
            resp.put("message", message);

            invokeJsFunction("__onNativeRpcResponse", resp.toString());
        } catch (Exception e) {
            Log.e(TAG, "Failed to build error response: " + e.getMessage());
        }
    }

    /**
     * 向前端广播主动事件
     */
    public void broadcastEvent(String eventName, JSONObject data) {
        sendEvent(eventName, data);
    }

    public void sendEvent(String eventName, JSONObject data) {
        try {
            JSONObject event = new JSONObject();
            event.put("event", eventName);
            event.put("data", data != null ? data : new JSONObject());

            invokeJsFunction("__onNativeRpcEvent", event.toString());
        } catch (Exception e) {
            Log.e(TAG, "Failed to send event: " + e.getMessage());
        }
    }

    private void invokeJsFunction(String functionName, String jsonPayload) {
        mainHandler.post(() -> {
            WebView webView = webViewRef.get();
            if (webView != null) {
                // 安全转义 JSON 参数
                String js = "window." + functionName + " && window." + functionName + "(" + jsonPayload + ");";
                webView.evaluateJavascript(js, null);
            }
        });
    }

    public void destroy() {
        if (aiCreateListener != null) {
            NodeRuntimeManager.getInstance().unregisterEventListener(AI_CREATE_EVENT, aiCreateListener);
            aiCreateListener = null;
        }
        if (aiCreateChatGPTListener != null) {
            NodeRuntimeManager.getInstance().unregisterEventListener(AI_CREATE_CHATGPT_EVENT, aiCreateChatGPTListener);
            aiCreateChatGPTListener = null;
        }
        if (mediaPublishListener != null) {
            NodeRuntimeManager.getInstance().unregisterEventListener(MEDIA_PUBLISH_EVENT, mediaPublishListener);
            NodeRuntimeManager.getInstance().unregisterEventListener("media-interaction:available", mediaPublishListener);
            mediaPublishPage = null;
            WebView webView = webViewRef.get();
            if (webView != null) WebViewCompat.removeWebMessageListener(webView, MEDIA_PUBLISH_CHANNEL);
        }
        threadPool.shutdown();
        pluginMap.clear();
    }

    /**
     * 生成并返回在页面加载首阶段 (atDocumentStart) 注入的标准 window.desktopBridge 兼容门面脚本
     */
    public static String generateDesktopBridgeScript() {
        return "(function(window) {\n" +
                "    'use strict';\n" +
                "    if (!window || (window.desktopBridge && window.desktopBridge.__initialized)) return;\n" +
                "    var loc = window.location;\n" +
                "    if (loc && loc.hostname) {\n" +
                "        var h = loc.hostname.toLowerCase();\n" +
                "        if (/douyin\\.com|amemv\\.com|tiktok\\.com|weibo\\.com|bilibili\\.com|xiaohongshu\\.com|kuaishou\\.com/.test(h)) return;\n" +
                "    }\n" +
                "\n" +
                "    var pendingRequests = Object.create(null);\n" +
                "    var eventListeners = Object.create(null);\n" +
                "    var reqCounter = 0;\n" +
                "\n" +
                "    var oldRpcResp = window.__onNativeRpcResponse;\n" +
                "    window.__onNativeRpcResponse = function(responseJson) {\n" +
                "        if (typeof oldRpcResp === 'function') {\n" +
                "            try { oldRpcResp(responseJson); } catch (e) {}\n" +
                "        }\n" +
                "        try {\n" +
                "            var resp = typeof responseJson === 'string' ? JSON.parse(responseJson) : responseJson;\n" +
                "            if (!resp || !resp.id) return;\n" +
                "            var handler = pendingRequests[resp.id];\n" +
                "            if (handler) {\n" +
                "                delete pendingRequests[resp.id];\n" +
                "                clearTimeout(handler.timer);\n" +
                "                if (resp.code === 200) {\n" +
                "                    var data = resp.data || {};\n" +
                "                    var result = Object.assign({\n" +
                "                        ok: true,\n" +
                "                        code: 'SUCCESS',\n" +
                "                        message: resp.message || '操作成功'\n" +
                "                    }, data);\n" +
                "                    if (result.data === undefined) {\n" +
                "                        result.data = data;\n" +
                "                    }\n" +
                "                    handler.resolve(result);\n" +
                "                } else {\n" +
                "                    handler.resolve({\n" +
                "                        ok: false,\n" +
                "                        code: String(resp.code || 500),\n" +
                "                        error: resp.message || '原生执行异常'\n" +
                "                    });\n" +
                "                }\n" +
                "            }\n" +
                "        } catch (err) {\n" +
                "            console.error('[DesktopBridge] 处理 RPC 响应失败:', err);\n" +
                "        }\n" +
                "    };\n" +
                "\n" +
                "    var oldRpcEvent = window.__onNativeRpcEvent;\n" +
                "    window.__onNativeRpcEvent = function(eventJson) {\n" +
                "        if (typeof oldRpcEvent === 'function') {\n" +
                "            try { oldRpcEvent(eventJson); } catch (e) {}\n" +
                "        }\n" +
                "        try {\n" +
                "            var evt = typeof eventJson === 'string' ? JSON.parse(eventJson) : eventJson;\n" +
                "            if (!evt || !evt.event) return;\n" +
                "            var list = eventListeners[evt.event];\n" +
                "            if (list && list.length) {\n" +
                "                var copy = list.slice();\n" +
                "                for (var i = 0; i < copy.length; i++) {\n" +
                "                    try { copy[i](evt.data); } catch (e) { console.error(e); }\n" +
                "                }\n" +
                "            }\n" +
                "        } catch (err) {\n" +
                "            console.error('[DesktopBridge] 处理 RPC 事件失败:', err);\n" +
                "        }\n" +
                "    };\n" +
                "\n" +
                "    function detectPlatform() {\n" +
                "        if (window.AndroidBridge && typeof window.AndroidBridge.dispatch === 'function') return 'android';\n" +
                "        if (window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.NativeBridge) return 'ios';\n" +
                "        var ua = (typeof navigator !== 'undefined' ? navigator.userAgent : '') || '';\n" +
                "        return /iPad|iPhone|iPod/.test(ua) ? 'ios' : 'android';\n" +
                "    }\n" +
                "\n" +
                "    function invoke(module, action, params, timeoutMs) {\n" +
                "        return new Promise(function(resolve) {\n" +
                "            var reqId = 'db_' + Date.now() + '_' + (++reqCounter);\n" +
                "            var timeout = timeoutMs || 15000;\n" +
                "            var timer = setTimeout(function() {\n" +
                "                if (pendingRequests[reqId]) {\n" +
                "                    delete pendingRequests[reqId];\n" +
                "                    resolve({\n" +
                "                        ok: false,\n" +
                "                        code: 'TIMEOUT',\n" +
                "                        error: '调用原生操作超时 (' + module + '.' + action + ')'\n" +
                "                    });\n" +
                "                }\n" +
                "            }, timeout);\n" +
                "\n" +
                "            pendingRequests[reqId] = { resolve: resolve, timer: timer };\n" +
                "\n" +
                "            var payload = JSON.stringify({\n" +
                "                id: reqId,\n" +
                "                module: module,\n" +
                "                action: action,\n" +
                "                params: params || {},\n" +
                "                timestamp: Date.now()\n" +
                "            });\n" +
                "\n" +
                "            try {\n" +
                "                if (module === 'mediaPublish') {\n" +
                "                    var channel = window.NativeMediaPublish;\n" +
                "                    if (!channel) {\n" +
                "                        delete pendingRequests[reqId];\n" +
                "                        clearTimeout(timer);\n" +
                "                        resolve({ ok: false, code: 'CAPABILITY_UNAVAILABLE', error: '当前页面或系统组件不支持移动端发布。' });\n" +
                "                        return;\n" +
                "                    }\n" +
                "                    channel.onmessage = function(message) {\n" +
                "                        var response = JSON.parse(message.data);\n" +
                "                        if (response.event) window.__onNativeRpcEvent(response);\n" +
                "                        else window.__onNativeRpcResponse(response);\n" +
                "                    };\n" +
                "                    channel.postMessage(payload);\n" +
                "                } else if (window.AndroidBridge && typeof window.AndroidBridge.dispatch === 'function') {\n" +
                "                    window.AndroidBridge.dispatch(payload);\n" +
                "                } else if (window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.NativeBridge) {\n" +
                "                    window.webkit.messageHandlers.NativeBridge.postMessage(payload);\n" +
                "                } else {\n" +
                "                    delete pendingRequests[reqId];\n" +
                "                    clearTimeout(timer);\n" +
                "                    resolve({\n" +
                "                        ok: false,\n" +
                "                        code: 'NO_CONTAINER',\n" +
                "                        error: '移动端原生桥接对象尚未就绪'\n" +
                "                    });\n" +
                "                }\n" +
                "            } catch (err) {\n" +
                "                delete pendingRequests[reqId];\n" +
                "                clearTimeout(timer);\n" +
                "                resolve({\n" +
                "                    ok: false,\n" +
                "                    code: 'DISPATCH_ERROR',\n" +
                "                    error: (err && err.message) ? err.message : '向原生层发送消息失败'\n" +
                "                });\n" +
                "            }\n" +
                "        });\n" +
                "    }\n" +
                "\n" +
                "    function addListener(eventName, callback) {\n" +
                "        if (typeof callback !== 'function') return function() {};\n" +
                "        if (!eventListeners[eventName]) eventListeners[eventName] = [];\n" +
                "        eventListeners[eventName].push(callback);\n" +
                "        return function() {\n" +
                "            var list = eventListeners[eventName];\n" +
                "            if (!list) return;\n" +
                "            var idx = list.indexOf(callback);\n" +
                "            if (idx !== -1) list.splice(idx, 1);\n" +
                "        };\n" +
                "    }\n" +
                "\n" +
                "    var platform = detectPlatform();\n" +
                "    var capabilities = [\n" +
                "        'session-restore-v1',\n" +
                "        'mobile-runtime-v1',\n" +
                "        'biometrics',\n" +
                "        'floating-window',\n" +
                "        'platform-runtime-v3',\n" +
                "        'doubao-ai-create-v1'\n" +
                "    ];\n" +
                "\n" +
                "    var platformObj = {\n" +
                "        name: platform,\n" +
                "        toString: function() { return platform; },\n" +
                "        valueOf: function() { return platform; },\n" +
                "        getStatus: function(req) { return invoke('platform', 'getStatus', req || {}); },\n" +
                "        startAuth: function(req) { return invoke('platform', 'startAuth', req || {}); },\n" +
                "        cancelAuth: function(req) { return invoke('platform', 'cancelAuth', req || {}); },\n" +
                "        checkAlive: function(req) { return invoke('platform', 'checkAlive', req || {}); }\n" +
                "    };\n" +
                "\n" +
                "    var desktopBridge = {\n" +
                "        __initialized: true,\n" +
                "        protocolVersion: 1,\n" +
                "        shellVersion: 2,\n" +
                "        platform: platformObj,\n" +
                "        appName: 'MobileElectron',\n" +
                "        version: '2.0.0',\n" +
                "        capabilities: capabilities,\n" +
                "\n" +
                "        system: {\n" +
                "            getRuntime: function(req) {\n" +
                "                return invoke('system', 'getRuntime', req || {}).then(function(res) {\n" +
                "                    if (!res.ok) return res;\n" +
                "                    var meta = {\n" +
                "                        platform: res.platform || platform,\n" +
                "                        appName: res.appName || 'MobileElectron',\n" +
                "                        version: res.version || '2.0.0',\n" +
                "                        protocolVersion: 1,\n" +
                "                        shellVersion: 2,\n" +
                "                        capabilities: res.capabilities || capabilities\n" +
                "                    };\n" +
                "                    return Object.assign({\n" +
                "                        ok: true,\n" +
                "                        code: 'SUCCESS',\n" +
                "                        message: '获取系统运行时信息成功',\n" +
                "                        data: meta\n" +
                "                    }, meta);\n" +
                "                });\n" +
                "            },\n" +
                "            controlWindow: function(req) {\n" +
                "                return invoke('system', 'controlWindow', req || {});\n" +
                "            },\n" +
                "            getUpdateStatus: function(req) {\n" +
                "                return invoke('system', 'getUpdateStatus', req || {});\n" +
                "            },\n" +
                "            checkUpdates: function(req) {\n" +
                "                return invoke('system', 'checkUpdates', req || {});\n" +
                "            },\n" +
                "            installUpdate: function(req) {\n" +
                "                return invoke('system', 'installUpdate', req || {});\n" +
                "            }\n" +
                "        },\n" +
                "\n" +
                "        runtime: function() {\n" +
                "            return desktopBridge.system.getRuntime();\n" +
                "        },\n" +
                "        controlWindow: function(req) {\n" +
                "            return desktopBridge.system.controlWindow(req);\n" +
                "        },\n" +
                "        windowAction: function(action) {\n" +
                "            return desktopBridge.system.controlWindow({ action: action });\n" +
                "        },\n" +
                "        updateStatus: function() {\n" +
                "            return desktopBridge.system.getUpdateStatus();\n" +
                "        },\n" +
                "        checkUpdates: function() {\n" +
                "            return desktopBridge.system.checkUpdates();\n" +
                "        },\n" +
                "        installUpdate: function() {\n" +
                "            return desktopBridge.system.installUpdate();\n" +
                "        },\n" +
                "\n" +
                "        tabs: Object.assign(\n" +
                "            function(req) {\n" +
                "                return invoke('tabs', 'list', req || {});\n" +
                "            },\n" +
                "            {\n" +
                "                list: function(req) {\n" +
                "                    return invoke('tabs', 'list', req || {});\n" +
                "                },\n" +
                "                select: function(req) {\n" +
                "                    var payload = typeof req === 'string' ? { id: req } : (req || {});\n" +
                "                    return invoke('tabs', 'select', payload);\n" +
                "                },\n" +
                "                close: function(req) {\n" +
                "                    var payload = typeof req === 'string' ? { id: req } : (req || {});\n" +
                "                    return invoke('tabs', 'close', payload);\n" +
                "                },\n" +
                "                navigate: function(req) {\n" +
                "                    return invoke('tabs', 'navigate', req || {});\n" +
                "                },\n" +
                "                create: function(req) {\n" +
                "                    return invoke('tabs', 'create', req || {});\n" +
                "                },\n" +
                "                openDevTools: function(req) {\n" +
                "                    var payload = typeof req === 'string' ? { id: req } : (req || {});\n" +
                "                    return invoke('tabs', 'openDevTools', payload);\n" +
                "                },\n" +
                "                dashboard: function() {\n" +
                "                    return invoke('tabs', 'dashboard', {});\n" +
                "                },\n" +
                "                openAuthTab: function(payload) {\n" +
                "                    return invoke('tabs', 'openAuthTab', payload || {});\n" +
                "                },\n" +
                "                saveAuth: function(payload) {\n" +
                "                    return invoke('tabs', 'saveAuth', payload || {});\n" +
                "                }\n" +
                "            }\n" +
                "        ),\n" +
                "        selectTab: function(id) {\n" +
                "            return desktopBridge.tabs.select(id);\n" +
                "        },\n" +
                "        closeTab: function(id) {\n" +
                "            return desktopBridge.tabs.close(id);\n" +
                "        },\n" +
                "        openAuthTab: function(payload) {\n" +
                "            return invoke('tabs', 'openAuthTab', payload || {});\n" +
                "        },\n" +
                "        openDevToolsTab: function(id) {\n" +
                "            var payload = typeof id === 'string' ? { id: id } : (id || {});\n" +
                "            return invoke('tabs', 'openDevTools', payload);\n" +
                "        },\n" +
                "        openDevTools: function(req) {\n" +
                "            var payload = typeof req === 'string' ? { id: req } : (req || {});\n" +
                "            return invoke('tabs', 'openDevTools', payload);\n" +
                "        },\n" +
                "\n" +
                "        environments: {\n" +
                "            list: function(req) {\n" +
                "                return invoke('environments', 'list', req || {});\n" +
                "            },\n" +
                "            prepareLaunch: function(req) {\n" +
                "                return invoke('environments', 'prepareLaunch', req || {});\n" +
                "            },\n" +
                "            launch: function(req) {\n" +
                "                return invoke('environments', 'launch', req || {});\n" +
                "            },\n" +
                "            launchEncrypted: function(req) {\n" +
                "                return invoke('environments', 'launchEncrypted', req || {});\n" +
                "            },\n" +
                "            close: function(req) {\n" +
                "                var payload = typeof req === 'string' ? { id: req } : (req || {});\n" +
                "                return invoke('environments', 'close', payload);\n" +
                "            },\n" +
                "            remove: function(req) {\n" +
                "                var payload = typeof req === 'string' ? { id: req } : (req || {});\n" +
                "                return invoke('environments', 'remove', payload);\n" +
                "            },\n" +
                "            update: function(req) {\n" +
                "                return invoke('environments', 'update', req || {});\n" +
                "            }\n" +
                "        },\n" +
                "        prepareLaunch: function(req) {\n" +
                "            return desktopBridge.environments.prepareLaunch(req);\n" +
                "        },\n" +
                "        launchEncrypted: function(req) {\n" +
                "            return desktopBridge.environments.launchEncrypted(req);\n" +
                "        },\n" +
                "\n" +
                "        platformStatus: function() {\n" +
                "            return platformObj.getStatus();\n" +
                "        },\n" +
                "        startPlatformTask: function(payload) {\n" +
                "            return invoke('platform', 'startTask', payload || {});\n" +
                "        },\n" +
                "        pollPlatformTask: function(payload) {\n" +
                "            return invoke('platform', 'pollTask', payload || {});\n" +
                "        },\n" +
                "        cancelPlatformTask: function(payload) {\n" +
                "            return invoke('platform', 'cancelTask', payload || {});\n" +
                "        },\n" +
                "        checkAccountAlive: function(req) {\n" +
                "            return invoke('platform', 'checkAlive', req || {});\n" +
                "        },\n" +
                "        getFilePath: function(file) {\n" +
                "            return (file && typeof file.path === 'string') ? file.path : '';\n" +
                "        },\n" +
                "        allowLocalMedia: function(input) {\n" +
                "            return invoke('mediaPublish', 'allowLocalMedia', input || {});\n" +
                "        },\n" +
                "        downloadOnlineResource: function(input) {\n" +
                "            return invoke('file', 'downloadOnlineResource', input || {});\n" +
                "        },\n" +
                "        mediaInteraction: function(input) { return invoke('mediaPublish', 'interaction', input || {}); },\n" +
                "        onMediaInteraction: function(callback) { return desktopBridge.events.on('media-interaction:available', callback); },\n" +
                "        mediaPublishCapabilities: function(input) {\n" +
                "            return invoke('mediaPublish', 'capabilities', input || {});\n" +
                "        },\n" +
                "        submitMediaPublish: function(input) {\n" +
                "            return invoke('mediaPublish', 'submit', input || {});\n" +
                "        },\n" +
                "        queryMediaPublishOptions: function(input) {\n" +
                "            return invoke('mediaPublish', 'options', input || {});\n" +
                "        },\n" +
                "        readMediaPublish: function(input) {\n" +
                "            return invoke('mediaPublish', 'read', input || {});\n" +
                "        },\n" +
                "        cancelMediaPublish: function(input) {\n" +
                "            return invoke('mediaPublish', 'cancel', input || {});\n" +
                "        },\n" +
                "        resumeMediaPublish: function(input) {\n" +
                "            return invoke('mediaPublish', 'resume', input || {});\n" +
                "        },\n" +
                "        onMediaPublishEvent: function(input) {\n" +
                "            if (!input || typeof input.listener !== 'function') return function() {};\n" +
                "            return desktopBridge.events.on('media-publish:event', input.listener);\n" +
                "        },\n" +
                "        generateDoubao: function(input) {\n" +
                "            return invoke('aiCreate', 'generate', input || {}, 600000);\n" +
                "        },\n" +
                "        readDoubaoArticle: function(input) {\n" +
                "            return invoke('aiCreate', 'read-article', input || {}, 180000);\n" +
                "        },\n" +
                "        deleteDoubaoConversation: function(input) {\n" +
                "            return invoke('aiCreate', 'delete-conversation', input || {}, 60000);\n" +
                "        },\n" +
                "        onDoubaoEvent: function(input) {\n" +
                "            var fn = typeof input === 'function' ? input : (input && input.listener);\n" +
                "            if (typeof fn !== 'function') return function() {};\n" +
                "            return desktopBridge.events.on('ai-create:event', fn);\n" +
                "        },\n" +
                "        generateChatGPT: function(input) {\n" +
                "            return invoke('aiCreate', 'generate-chatgpt', input || {}, 600000);\n" +
                "        },\n" +
                "        generateChatGPTImage: function(input) {\n" +
                "            return invoke('aiCreate', 'generate-chatgpt-image', input || {}, 600000);\n" +
                "        },\n" +
                "        deleteChatGPTConversation: function(input) {\n" +
                "            return invoke('aiCreate', 'delete-chatgpt-conversation', input || {}, 60000);\n" +
                "        },\n" +
                "        onChatGPTEvent: function(input) {\n" +
                "            var fn = typeof input === 'function' ? input : (input && input.listener);\n" +
                "            if (typeof fn !== 'function') return function() {};\n" +
                "            return desktopBridge.events.on('ai-create:chatgpt-event', fn);\n" +
                "        },\n" +
                "        onChatGPTImageEvent: function(input) {\n" +
                "            var fn = typeof input === 'function' ? input : (input && input.listener);\n" +
                "            if (typeof fn !== 'function') return function() {};\n" +
                "            return desktopBridge.events.on('ai-create:chatgpt-event', fn);\n" +
                "        },\n" +
                "\n" +
                "        tasks: {\n" +
                "            execute: function(req) {\n" +
                "                return invoke('tasks', 'execute', req || {});\n" +
                "            },\n" +
                "            query: function(req) {\n" +
                "                return invoke('tasks', 'query', req || {});\n" +
                "            },\n" +
                "            cancel: function(req) {\n" +
                "                return invoke('tasks', 'cancel', req || {});\n" +
                "            }\n" +
                "        },\n" +
                "        executeTask: function(payload) {\n" +
                "            return desktopBridge.tasks.execute(payload);\n" +
                "        },\n" +
                "        queryTask: function(payload) {\n" +
                "            return desktopBridge.tasks.query(payload);\n" +
                "        },\n" +
                "        cancelTask: function(payload) {\n" +
                "            return desktopBridge.tasks.cancel(payload);\n" +
                "        },\n" +
                "\n" +                "        session: {\n" +
                "            observe: function(payload) { return invoke('session', 'observe', payload || {}); },\n" +
                "            read: function(payload) { return invoke('session', 'read', payload || {}); },\n" +
                "            capture: function(payload) { return invoke('session', 'capture', payload || {}); },\n" +
                "            close: function(payload) { return invoke('session', 'close', payload || {}); }\n" +
                "        },\n" +

                "        observeSession: function(payload) {\n" +
                "            return invoke('session', 'observe', payload || {});\n" +
                "        },\n" +
                "        readSession: function(payload) {\n" +
                "            return invoke('session', 'read', payload || {});\n" +
                "        },\n" +
                "        captureSession: function(payload) {\n" +
                "            return invoke('session', 'capture', payload || {});\n" +
                "        },\n" +
                "        closeSession: function(payload) {\n" +
                "            return invoke('session', 'close', payload || {});\n" +
                "        },\n" +
                "        dashboard: function() {\n" +
                "            return invoke('tabs', 'dashboard', {});\n" +
                "        },\n" +
                "        flushCookies: function() {\n" +
                "            return invoke('cookie', 'flush', {});\n" +
                "        },\n" +
                "\n" +
                "        events: {\n" +
                "            on: function(eventName, callback) {\n" +
                "                return addListener(eventName, callback);\n" +
                "            },\n" +
                "            once: function(eventName, callback) {\n" +
                "                if (typeof callback !== 'function') return function() {};\n" +
                "                var unsub = addListener(eventName, function(data) {\n" +
                "                    unsub();\n" +
                "                    callback(data);\n" +
                "                });\n" +
                "                return unsub;\n" +
                "            }\n" +
                "        },\n" +
                "        onTabsChanged: function(callback) {\n" +
                "            return desktopBridge.events.on('tabs:changed', callback);\n" +
                "        },\n" +
                "        onTaskCompleted: function(callback) {\n" +
                "            return desktopBridge.events.on('tasks:completed', callback);\n" +
                "        },\n" +
                "        onUpdateChanged: function(callback) {\n" +
                "            return desktopBridge.events.on('updates:changed', callback);\n" +
                "        },\n" +
                "        onAuthSaved: function(callback) {\n" +
                "            return desktopBridge.events.on('authorization:saved', callback);\n" +
                "        }\n" +
                "    };\n" +
                "\n" +
                "    window.desktopBridge = desktopBridge;\n" +
                "    console.log('[MobileElectron] Desktop bridge injected successfully (protocolVersion: 1, platform: ' + platform + ')');\n" +
                "})(typeof window !== 'undefined' ? window : this);";
    }
}
