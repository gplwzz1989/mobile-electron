package com.example.cookiebrowser.net;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import androidx.webkit.ProxyConfig;
import androidx.webkit.ProxyController;
import androidx.webkit.WebViewFeature;

import com.example.cookiebrowser.core.WebViewPool;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 传输层 TLS 指纹全面网络拦截与会话分流控制器 (TlsInterceptController)
 * 核心职责：
 * 1. 启动轻量 Native TLS 核心引擎并在 127.0.0.1 开启本地协议调度代理；
 * 2. 结合 AndroidX ProxyController 与 shouldInterceptRequest 双重拦截机制；
 * 3. 将 WebView 发出的所有出站请求重定向至 Native TLS 核心客户端，彻底杜绝系统老旧 BoringSSL 握手泄露；
 * 4. 维护与 CookieManager 底层会话 Cookie 的秒级双向同步。
 */
public class TlsInterceptController {

    private static final String TAG = "TlsInterceptController";
    private static volatile TlsInterceptController instance;

    private final Context context;
    private WebViewPool webViewPool;
    private boolean isInitialized = false;
    private int localProxyPort = 0;
    private boolean isProxyOverrideActive = false;
    private volatile String activeUserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36";

    private TlsInterceptController(Context context) {
        this.context = context.getApplicationContext();
    }

    public void setWebViewPool(WebViewPool webViewPool) {
        this.webViewPool = webViewPool;
    }

    public CookieManager getProfileCookieManager(String profileName) {
        if (webViewPool != null) {
            return webViewPool.getCookieManager(profileName);
        }
        return CookieManager.getInstance();
    }

    public static TlsInterceptController getInstance(Context context) {
        if (instance == null) {
            synchronized (TlsInterceptController.class) {
                if (instance == null) {
                    instance = new TlsInterceptController(context);
                }
            }
        }
        return instance;
    }

    public static TlsInterceptController getInstance() {
        return instance;
    }

    /**
     * 初始化 Native TLS 引擎，启动本地回环代理并尝试挂载 ProxyOverride
     */
    public synchronized void init() {
        if (isInitialized) return;

        if (!TlsBridge.isAvailable()) {
            Log.w(TAG, "Native TLS bridge is not available. Skipping TLS interception.");
            return;
        }

        try {
            // 启动底层本地代理监听
            localProxyPort = TlsBridge.startProxy(0);
            if (localProxyPort > 0) {
                Log.i(TAG, "Native Chrome 138 TLS Engine initialized. Proxy port: " + localProxyPort
                        + ", Target JA4: " + TlsBridge.getJa4());

                // 挂载 ProxyOverride (对 Chromium 全局连接生效)
                applyProxyOverride(localProxyPort);
            } else {
                Log.e(TAG, "Failed to start native TLS proxy.");
            }
            isInitialized = true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to initialize TlsInterceptController: " + t.getMessage(), t);
        }
    }

    private void applyProxyOverride(int port) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            try {
                ProxyConfig.Builder builder = new ProxyConfig.Builder()
                        .addProxyRule("http://127.0.0.1:" + port)
                        .addBypassRule("localhost")
                        .addBypassRule("127.0.0.1")
                        .addBypassRule("*.androidplatform.net");

                // SaaS 官方业务与认证域名直通，绝不走本地代理，确保会话与 Cookie 原生持久化
                try {
                    List<String> saasDomains = com.example.cookiebrowser.core.AppConfigManager.getInstance().getConfig().getSaasDomains();
                    for (String d : saasDomains) {
                        if (d != null && !d.trim().isEmpty()) {
                            String trimmed = d.trim();
                            builder.addBypassRule(trimmed);
                            builder.addBypassRule("*." + trimmed);
                        }
                    }
                } catch (Exception ignored) {}
                builder.addBypassRule("*.xinmeitool.com");

                ProxyConfig proxyConfig = builder.build();

                ProxyController.getInstance().setProxyOverride(proxyConfig, Runnable::run, () -> {
                    isProxyOverrideActive = true;
                    Log.i(TAG, "ProxyOverride successfully hooked to Chromium WebView on 127.0.0.1:" + port);
                });
            } catch (Throwable t) {
                Log.w(TAG, "Failed to setProxyOverride: " + t.getMessage());
            }
        } else {
            Log.i(TAG, "Device WebView does not support PROXY_OVERRIDE. Running in shouldInterceptRequest flow.");
        }
    }

    /**
     * 判断指定 URL 是否应由 Chrome 138 Native TLS 引擎接管
     */
    public boolean shouldInterceptUrl(String url) {
        if (url == null || url.trim().isEmpty()) return false;
        String lower = url.trim().toLowerCase();

        // 排除本地资产与内部协议
        if (lower.startsWith("file://") || lower.startsWith("data:") || lower.startsWith("blob:")
                || lower.startsWith("javascript:") || lower.startsWith("about:")) {
            return false;
        }
        if (lower.contains("appassets.androidplatform.net") || lower.contains("localhost") || lower.contains("127.0.0.1")) {
            return false;
        }

        // 排除 SaaS 业务自身域名（直接由系统原生网络栈直连，保护会话与 Cookie 完整性）
        try {
            List<String> saasDomains = com.example.cookiebrowser.core.AppConfigManager.getInstance().getConfig().getSaasDomains();
            for (String domain : saasDomains) {
                if (domain != null && !domain.trim().isEmpty() && lower.contains(domain.trim().toLowerCase())) {
                    return false;
                }
            }
        } catch (Exception ignored) {}
        if (lower.contains("xinmeitool.com") || lower.contains("qijie")) {
            return false;
        }

        // 仅对 HTTPS 流量执行 Chrome 138 真实 TLS 握手接管
        return lower.startsWith("https://") || lower.startsWith("http://");
    }

    /**
     * 在 WebViewClient.shouldInterceptRequest 中执行精准流量拦截
     */
    public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request, String profileName) {
        if (!TlsBridge.isAvailable() || request == null || request.getUrl() == null) {
            return null;
        }

        // 当 AndroidX ProxyOverride 已成功接管 Chromium 网络层时，
        // 所有网络请求均已走本地代理隧道，并由 Chromium 原生网络引擎提供完美的 HTTP/2、流式渲染与连接复用支持，
        // 无需在 Java 层重复拦截，避免双重拦截或 HTTP/2 协议降级。
        if (isProxyOverrideActive) {
            return null;
        }

        String url = request.getUrl().toString();
        if (!shouldInterceptUrl(url)) {
            return null;
        }

        String method = request.getMethod() != null ? request.getMethod().toUpperCase() : "GET";
        // Android SDK 的 WebResourceRequest 无法获取 POST/PUT 等非 GET/HEAD 请求的请求体 (SDK 设计限制)。
        // 对携带 Body 的非 GET/HEAD 请求，必须直接返回 null 放行给 Chromium 原生网络栈。
        // 原生网络栈会自动走 AndroidX ProxyOverride (127.0.0.1:localProxyPort) 代理隧道，100% 完整保留 Body 载荷与 Headers。
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            return null;
        }
        Map<String, String> requestHeaders = new HashMap<>();
        if (request.getRequestHeaders() != null) {
            requestHeaders.putAll(request.getRequestHeaders());
        }

        // 注入活跃环境配置的 User-Agent (避免跨线程调用 view.getSettings 导致异常)
        if (!requestHeaders.containsKey("User-Agent") && !requestHeaders.containsKey("user-agent")) {
            requestHeaders.put("User-Agent", activeUserAgent);
        }

        return doExecuteIntercept(url, method, requestHeaders, null, profileName);
    }

    public WebResourceResponse shouldInterceptRequest(WebView view, String url, String profileName) {
        // 单参数 String url 缺失 HTTP 请求方法 (Method) 以及 Headers 与 Body 信息。
        // 避免将 POST/PUT 误识别为 GET 导致服务端路由 404 或载荷丢失，一律放行给 Chromium 原生网络栈。
        return null;
    }

    private WebResourceResponse doExecuteIntercept(
            String url, String method, Map<String, String> headers, byte[] body, String profileName
    ) {
        try {
            // 1. 同步当前 Profile 分区下的 Cookie
            CookieManager cm = getProfileCookieManager(profileName);
            String currentCookies = cm.getCookie(url);
            if (currentCookies != null && !currentCookies.trim().isEmpty() && !headers.containsKey("Cookie") && !headers.containsKey("cookie")) {
                headers.put("Cookie", currentCookies.trim());
            }

            // 2. 调用 Native TLS 核心库执行真实 Chrome 138 握手请求
            TlsBridge.Response resp = TlsBridge.executeRequest(url, method, headers, body);
            if (resp == null || resp.statusCode <= 0 || (resp.error != null && !resp.error.trim().isEmpty())) {
                Log.w(TAG, "Native TLS request returned error: " + (resp != null ? resp.error : "null") + ", bypassing to native Chromium stack.");
                return null;
            }

            // 3. 将服务器返回的 Set-Cookie 双向同步回 CookieManager
            List<String> setCookies = resp.getHeaders("set-cookie");
            if (setCookies != null && !setCookies.isEmpty()) {
                for (String cookieItem : setCookies) {
                    if (cookieItem != null && !cookieItem.trim().isEmpty()) {
                        cm.setCookie(url, cookieItem.trim());
                    }
                }
                cm.flush();
            }

            // 4. 构建 WebResourceResponse 返回给 Chromium 渲染管道
            Map<String, String> flatHeaders = resp.getFlatHeaders();
            ByteArrayInputStream bais = new ByteArrayInputStream(resp.body != null ? resp.body : new byte[0]);

            return new WebResourceResponse(
                    resp.getMimeType(),
                    resp.getEncoding(),
                    resp.statusCode,
                    resp.statusText != null ? resp.statusText : "OK",
                    flatHeaders,
                    bais
            );
        } catch (Throwable t) {
            Log.e(TAG, "Error intercepting request [" + url + "]: " + t.getMessage(), t);
            return null; // 优雅降级回退给系统 WebView 原生网络栈
        }
    }

    public int getLocalProxyPort() {
        return localProxyPort;
    }

    public boolean isProxyOverrideActive() {
        return isProxyOverrideActive;
    }

    public void setActiveUserAgent(String ua) {
        if (ua != null && !ua.trim().isEmpty()) {
            this.activeUserAgent = ua.trim();
            TlsBridge.setActiveUserAgent(this.activeUserAgent);
        }
    }

    public String getActiveUserAgent() {
        return activeUserAgent;
    }
}
