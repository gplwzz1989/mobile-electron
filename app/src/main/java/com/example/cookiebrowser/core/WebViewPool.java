package com.example.cookiebrowser.core;

import com.example.cookiebrowser.core.PolyfillEngine;

import android.content.Context;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.os.Message;
import android.webkit.WebChromeClient;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.net.Uri;
import android.net.http.SslError;
import android.webkit.SslErrorHandler;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.Profile;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import com.example.cookiebrowser.bridge.JsBridgeEngine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 商业级多 WebView 实例池、独立 Profile 数据隔离、硬件参数指纹注入与前后台动态调度管理器
 */
public class WebViewPool {

    private static final String TAG = "WebViewPool";
    private static final int MAX_HEADLESS_INSTANCES = 8;
    public static final String DEFAULT_DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36";

    public interface OnPagesListChangedListener {
        void onPagesListChanged();
    }

    private OnPagesListChangedListener pagesListChangedListener;

    public void setOnPagesListChangedListener(OnPagesListChangedListener listener) {
        this.pagesListChangedListener = listener;
    }

    public interface OnPageAutoClosedListener {
        void onPageAutoClosed(String pageId);
    }

    private OnPageAutoClosedListener pageAutoClosedListener;

    public void setOnPageAutoClosedListener(OnPageAutoClosedListener listener) {
        this.pageAutoClosedListener = listener;
    }

    public interface OnPlatformAuthDetectedListener {
        void onPlatformAuthDetected(ManagedPage page);
    }

    private OnPlatformAuthDetectedListener platformAuthDetectedListener;

    public void setOnPlatformAuthDetectedListener(OnPlatformAuthDetectedListener listener) {
        this.platformAuthDetectedListener = listener;
    }

    public interface OnActivePageChangedListener {
        void onPageChanged(ManagedPage newActivePage);
    }

    public interface PageConfigurator {
        void configure(WebView webView, String pageId, String profileName);
    }

    public interface OnCreateWindowListener {
        void onCreateWindow(ManagedPage parentPage, ManagedPage newSubPage);
    }

    private OnCreateWindowListener createWindowListener;

    public void setOnCreateWindowListener(OnCreateWindowListener listener) {
        this.createWindowListener = listener;
    }

    public interface OnCloseWindowListener {
        void onCloseWindow(ManagedPage page);
    }

    private OnCloseWindowListener closeWindowListener;

    public void setOnCloseWindowListener(OnCloseWindowListener listener) {
        this.closeWindowListener = listener;
    }

    public static class ManagedPage {
        public final String pageId;
        public final WebView webView;
        public boolean isHeadless;
        public boolean isForeground;
        public boolean isBackgroundHidden = false;
        public long autoCloseDelayMs = 0L;
        public boolean autoCloseStarted = false;
        public Runnable autoCloseRunnable = null;
        public final String profileName;
        public final HardwareConfig hardwareConfig;
        public final long createdAt;
        public String title = "新标签页";
        public String url = "";
        public String platform = "";
        public String accountName = "";
        public String customName = "";
        public String authType = "";
        public String accountId = "";
        public String websiteAccountId = "";
        public boolean hasPushedAuthUpdate = false;
        public boolean showSaveButton = false;
        public org.json.JSONObject authConfig = null;

        public String getDisplayTitle() {
            return formatTabTitle(platform, accountName, customName, !TextUtils.isEmpty(title) ? title : (webView != null && webView.getTitle() != null ? webView.getTitle() : ""));
        }

        public ManagedPage(String pageId, WebView webView, boolean isHeadless, boolean isForeground, String profileName, HardwareConfig hardwareConfig) {
            this.pageId = pageId;
            this.webView = webView;
            this.isHeadless = isHeadless;
            this.isForeground = isForeground;
            this.profileName = (profileName == null || profileName.trim().isEmpty()) ? "default" : profileName.trim();
            this.hardwareConfig = hardwareConfig != null ? hardwareConfig : new HardwareConfig();
            this.createdAt = System.currentTimeMillis();
        }

        public ManagedPage(String pageId, WebView webView, boolean isHeadless, boolean isForeground, String profileName) {
            this(pageId, webView, isHeadless, isForeground, profileName, new HardwareConfig());
        }

        public ManagedPage(String pageId, WebView webView, boolean isHeadless, boolean isForeground) {
            this(pageId, webView, isHeadless, isForeground, "default", new HardwareConfig());
        }
    }

    private final Context context;
    private ViewGroup foregroundContainer;
    private final ViewGroup offscreenContainer;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Map<String, ManagedPage> pages = new ConcurrentHashMap<>();
    private final AtomicInteger idGenerator = new AtomicInteger(100);

    private String activeForegroundPageId = "main";
    private OnActivePageChangedListener pageChangedListener;
    private PageConfigurator pageConfigurator;
    private final WebViewAssetLoader assetLoader;

    public WebViewPool(Context context, ViewGroup offscreenContainer) {
        this.context = context;
        this.offscreenContainer = offscreenContainer;
        this.assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(context))
                .build();
        try {
            com.example.cookiebrowser.net.TlsInterceptController.getInstance(context).setWebViewPool(this);
        } catch (Throwable ignored) {}
    }

    public WebViewAssetLoader getAssetLoader() {
        return assetLoader;
    }

    public static String resolveLocalUrl(String url) {
        if (url == null) return null;
        String trimmed = url.trim();
        if (trimmed.startsWith("local://")) {
            return "https://appassets.androidplatform.net/assets/" + trimmed.substring("local://".length());
        } else if (trimmed.startsWith("file:///dist/")) {
            return "https://appassets.androidplatform.net/assets/dist/" + trimmed.substring("file:///dist/".length());
        } else if (trimmed.startsWith("file:///android_asset/")) {
            return "https://appassets.androidplatform.net/assets/" + trimmed.substring("file:///android_asset/".length());
        }
        return trimmed;
    }

    public void setForegroundContainer(ViewGroup foregroundContainer) {
        this.foregroundContainer = foregroundContainer;
    }

    public void setOnActivePageChangedListener(OnActivePageChangedListener listener) {
        this.pageChangedListener = listener;
    }

    public void setPageConfigurator(PageConfigurator configurator) {
        this.pageConfigurator = configurator;
    }

    public Context getContext() {
        return context;
    }

    /**
     * 检测设备底层 Chromium 是否支持 MULTI_PROFILE 多 Profile 物理隔离
     */
    public static boolean isMultiProfileSupported() {
        try {
            return WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 注册初始主页面 (支持硬件参数与 Stealth 防检测脚本 DocumentStart 注入)
     */
    public void registerMainPage(String pageId, WebView mainWebView) {
        registerMainPage(pageId, mainWebView, "default", HardwareConfig.createFlagship());
    }

    public void registerMainPage(String pageId, WebView mainWebView, String profileName) {
        registerMainPage(pageId, mainWebView, profileName, HardwareConfig.createFlagship());
    }

    public void registerMainPage(String pageId, WebView mainWebView, String profileName, HardwareConfig hardwareConfig) {
        this.activeForegroundPageId = pageId;
        HardwareConfig hw = hardwareConfig != null ? hardwareConfig : HardwareConfig.createDesktop();
        if (hw.userAgent == null) {
            hw.userAgent = DEFAULT_DESKTOP_USER_AGENT;
        }
        final String polyfillScript = PolyfillEngine.generatePolyfillScript();
        final String stealthScript = hw.generateInjectionScript();
        final String bridgeScript = JsBridgeEngine.generateDesktopBridgeScript();

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(mainWebView, polyfillScript, Collections.singleton("*"));
                WebViewCompat.addDocumentStartJavaScript(mainWebView, stealthScript, Collections.singleton("*"));
                WebViewCompat.addDocumentStartJavaScript(mainWebView, bridgeScript, Collections.singleton("*"));
                Log.i(TAG, "Document-start hardware script registered for main page [CPU: " + hw.cpuCores + " cores, GPU: " + hw.glRenderer + "]");
            } catch (Exception e) {
                Log.w(TAG, "Failed to addDocumentStartJavaScript on main page: " + e.getMessage());
            }
        }

        ManagedPage mainPage = new ManagedPage(pageId, mainWebView, false, true, profileName, hw);
        mainPage.title = "SaaS 控制台";
        if (mainWebView.getUrl() != null) {
            mainPage.url = mainWebView.getUrl();
        }
        pages.put(pageId, mainPage);
    }

    /**
     * 创建一个新的后台无头页面 (Headless WebView，使用默认 Profile)
     */
    public ManagedPage createHeadlessPage(String customUserAgent) {
        return createHeadlessPage(customUserAgent, "default", null, null);
    }

    public ManagedPage createHeadlessPage(String customUserAgent, String profileName) {
        return createHeadlessPage(customUserAgent, profileName, null, null);
    }

    public ManagedPage createHeadlessPage(String customUserAgent, String profileName, HardwareConfig hardwareConfig) {
        return createHeadlessPage(customUserAgent, profileName, hardwareConfig, null);
    }

    /**
     * 创建一个具备独立数据目录 (Profile)、自定义硬件参数与自定义初始地址的 WebView 实例
     * @param initialUrl 自定义初始地址 (如 https://creator.douyin.com)，传入即在创建后立即开始后台加载
     */
    public ManagedPage createHeadlessPage(String customUserAgent, String profileName, HardwareConfig hardwareConfig, String initialUrl) {
        if (pages.size() >= MAX_HEADLESS_INSTANCES + 1) {
            cleanOldestHeadlessPage();
        }

        final HardwareConfig hwConfig = hardwareConfig != null ? hardwareConfig : new HardwareConfig();
        String effectiveUA = (customUserAgent != null && !customUserAgent.trim().isEmpty())
                ? customUserAgent.trim()
                : DEFAULT_DESKTOP_USER_AGENT;
        if (hwConfig.userAgent == null) {
            hwConfig.userAgent = effectiveUA;
        }
        String targetProfile = (profileName == null || profileName.trim().isEmpty()) ? "default" : profileName.trim();
        String prefix = targetProfile.equalsIgnoreCase("default") ? "page_headless_" : ("page_" + targetProfile + "_");
        String pageId = prefix + idGenerator.incrementAndGet();

        WebView webView = new WebView(context);

        // 1. 核心：在加载任何网页或执行 JS 前，必须通过 WebViewCompat.setProfile 绑定独立数据分区
        if (isMultiProfileSupported() && !targetProfile.equalsIgnoreCase("default")) {
            try {
                ProfileStore profileStore = ProfileStore.getInstance();
                profileStore.getOrCreateProfile(targetProfile);
                WebViewCompat.setProfile(webView, targetProfile);
                Log.i(TAG, "Successfully isolated profile [" + targetProfile + "] bound to WebView [" + pageId + "]");
            } catch (Exception e) {
                Log.e(TAG, "Failed to bind isolated profile [" + targetProfile + "]: " + e.getMessage());
            }
        } else if (!isMultiProfileSupported() && !targetProfile.equalsIgnoreCase("default")) {
            Log.w(TAG, "Device system WebView does not support MULTI_PROFILE. Running in emulated session mode.");
            if (targetProfile.startsWith("auth_") && initialUrl != null && !initialUrl.trim().isEmpty()) {
                try {
                    CleanSessionManager.purgePlatformSession(context, null, initialUrl);
                } catch (Throwable t) {
                    Log.w(TAG, "Failed to purge emulated clean session: " + t.getMessage());
                }
            }
        }

        // 2. 硬件参数与设备指纹注入：在 DocumentStart 阶段预先注入 Stealth 伪装脚本
        final String polyfillScript = PolyfillEngine.generatePolyfillScript();
        final String stealthScript = hwConfig.generateInjectionScript();
        final String bridgeScript = JsBridgeEngine.generateDesktopBridgeScript();
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(webView, polyfillScript, Collections.singleton("*"));
                WebViewCompat.addDocumentStartJavaScript(webView, stealthScript, Collections.singleton("*"));
                if (targetProfile.startsWith("auth_")) {
                    WebViewCompat.addDocumentStartJavaScript(webView, "(function(){ try { sessionStorage.clear(); localStorage.clear(); } catch(e){} })();", Collections.singleton("*"));
                }
                java.util.Set<String> allowedOrigins = com.example.cookiebrowser.security.DomainWhitelistManager.getInstance().getDesktopBridgeAllowedOriginRules();
                WebViewCompat.addDocumentStartJavaScript(webView, bridgeScript, allowedOrigins);
                Log.i(TAG, "Document-start hardware script registered for [" + pageId + "] (CPU: "
                        + hwConfig.cpuCores + " cores, RAM: " + hwConfig.deviceMemory + "GB, GPU: " + hwConfig.glRenderer + ")");
            } catch (Exception e) {
                Log.w(TAG, "Failed to addDocumentStartJavaScript: " + e.getMessage());
            }
        }

        configureWebSettings(webView, customUserAgent, targetProfile);

        // 3. 渲染与页面监控 (含二次兜底注入与本地资产虚拟域名拦截)
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request != null) {
                    WebResourceResponse sandboxResp = HotUpdateManager.getInstance().interceptSandboxResource(request.getUrl());
                    if (sandboxResp != null) return sandboxResp;
                }
                if (assetLoader != null && request != null) {
                    WebResourceResponse response = assetLoader.shouldInterceptRequest(request.getUrl());
                    if (response != null) return response;
                }
                android.webkit.WebResourceResponse tlsResp = com.example.cookiebrowser.net.TlsInterceptController.getInstance(context).shouldInterceptRequest(view, request, targetProfile);
                if (tlsResp != null) return tlsResp;
                return null;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                if (url != null) {
                    WebResourceResponse sandboxResp = HotUpdateManager.getInstance().interceptSandboxResource(Uri.parse(url));
                    if (sandboxResp != null) return sandboxResp;
                }
                if (assetLoader != null && url != null) {
                    WebResourceResponse response = assetLoader.shouldInterceptRequest(Uri.parse(url));
                    if (response != null) return response;
                }
                android.webkit.WebResourceResponse tlsResp = com.example.cookiebrowser.net.TlsInterceptController.getInstance(context).shouldInterceptRequest(view, url, targetProfile);
                if (tlsResp != null) return tlsResp;
                return null;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                // 二级兜底注入，确保在任何老旧系统 WebView 上亦能绝对执行
                view.evaluateJavascript(polyfillScript, null);
                view.evaluateJavascript(stealthScript, null);
                if (com.example.cookiebrowser.security.DomainWhitelistManager.getInstance().isDesktopBridgeAllowed(url)) {
                    view.evaluateJavascript(bridgeScript, null);
                }
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                Log.e(TAG, "Headless WebView render process gone for " + pageId);
                destroyPage(pageId);
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrlScheme(view, url);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    return handleUrlScheme(view, request.getUrl().toString());
                }
                return false;
            }

            private boolean handleUrlScheme(WebView view, String url) {
                if (url == null || url.trim().isEmpty()) return false;
                String trimmed = url.trim();
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")
                        || trimmed.startsWith("file://") || trimmed.startsWith("about:")
                        || trimmed.startsWith("data:") || trimmed.startsWith("javascript:")) {
                    return false;
                }
                try {
                    Intent intent;
                    if (trimmed.startsWith("intent://")) {
                        intent = Intent.parseUri(trimmed, Intent.URI_INTENT_SCHEME);
                    } else {
                        intent = new Intent(Intent.ACTION_VIEW, Uri.parse(trimmed));
                    }
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(intent);
                    return true;
                } catch (Exception e) {
                    Log.w(TAG, "Unhandled custom url scheme in sub-page: " + trimmed);
                    return true;
                }
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                Log.w(TAG, "Sub-page onReceivedSslError: " + (error != null ? error.toString() : "unknown"));
                handler.proceed();
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                ManagedPage p = pages.get(pageId);
                if (p != null) {
                    p.url = url;
                    scheduleAutoCloseIfNeeded(p);
                }
                if (pagesListChangedListener != null) {
                    pagesListChangedListener.onPagesListChanged();
                }

                // 授权页面自动检测：若检测到登录凭据落盘，尝试触发自动授权完成通知
                if (p != null && "platform".equals(p.authType) && platformAuthDetectedListener != null) {
                    try {
                        CookieManager cm = getCookieManager(targetProfile);
                        String cookie = cm.getCookie(url);
                        if (isPlatformLoginDetected(p.platform, cookie, url)) {
                            platformAuthDetectedListener.onPlatformAuthDetected(p);
                        }
                    } catch (Throwable ignored) {}
                }

                // 账号环境生命周期自动更新观察器（与 PC 端 attachAccountSessionObserver 保持完全一致）
                // 页面加载完成后 1.5 秒延时，触发一次凭据提取与会话状态推送
                if (p != null && !p.hasPushedAuthUpdate && ("platform".equals(p.authType) || "custom".equals(p.authType))) {
                    view.postDelayed(() -> {
                        if (p.hasPushedAuthUpdate || p.webView == null) return;
                        if (platformAuthDetectedListener != null) {
                            platformAuthDetectedListener.onPlatformAuthDetected(p);
                        }
                    }, 1500);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onReceivedTitle(WebView view, String title) {
                super.onReceivedTitle(view, title);
                ManagedPage page = pages.get(pageId);
                if (page != null && title != null && !title.isEmpty()) {
                    page.title = title;
                }
                if (pagesListChangedListener != null) {
                    pagesListChangedListener.onPagesListChanged();
                }
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                // 移动端体验规范：子页面（各媒体平台/环境）所有跳转收拢在当前标签页内完成，绝不另开新标签页
                return false;
            }

            @Override
            public void onCloseWindow(WebView window) {
                Log.i(TAG, "Sub-page requested closeWindow: " + pageId);
                if (window != null && window.canGoBack()) {
                    window.goBack();
                }
            }
        });

        // 4. 统一桥接/配置回调（如注入 AndroidBridge JS 引擎）
        if (pageConfigurator != null) {
            pageConfigurator.configure(webView, pageId, targetProfile);
        }

        // 5. 挂载于后台离线容器（1dp 隐藏View，避免 Chromium 冻结定时器）
        if (offscreenContainer != null) {
            ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(1, 1);
            webView.setLayoutParams(lp);
            webView.setVisibility(View.INVISIBLE);
            offscreenContainer.addView(webView);
        }

        ManagedPage managedPage = new ManagedPage(pageId, webView, true, false, targetProfile, hwConfig);
        pages.put(pageId, managedPage);
        if (pagesListChangedListener != null) {
            pagesListChangedListener.onPagesListChanged();
        }

        // 如果指定了自定义初始地址，立即在后台启动加载
        if (initialUrl != null && !initialUrl.trim().isEmpty()) {
            String url = resolveLocalUrl(initialUrl.trim());
            if (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("file://") && !url.startsWith("about:")) {
                url = "https://" + url;
            }
            final String targetUrl = url;
            mainHandler.post(() -> webView.loadUrl(targetUrl));
        }

        return managedPage;
    }

    /**
     * 将硬件参数动态注入到现有 WebView 中
     */
    public void applyHardwareConfig(WebView targetWebView, HardwareConfig hwConfig) {
        if (targetWebView == null || hwConfig == null) return;
        final String polyfillScript = PolyfillEngine.generatePolyfillScript();
        final String stealthScript = hwConfig.generateInjectionScript();
        final String bridgeScript = JsBridgeEngine.generateDesktopBridgeScript();
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(targetWebView, polyfillScript, Collections.singleton("*"));
                WebViewCompat.addDocumentStartJavaScript(targetWebView, stealthScript, Collections.singleton("*"));
                WebViewCompat.addDocumentStartJavaScript(targetWebView, bridgeScript, Collections.singleton("*"));
            } catch (Exception ignored) {}
        }
        targetWebView.evaluateJavascript(polyfillScript, null);
        targetWebView.evaluateJavascript(stealthScript, null);
        targetWebView.evaluateJavascript(bridgeScript, null);
    }

    /**
     * 将指定页面（无论来自何种 Profile 或前后台状态）平滑切换至前台全屏展示
     */
    public synchronized boolean switchToForeground(String pageId) {
        if (foregroundContainer == null) {
            Log.e(TAG, "Cannot switch to foreground: foregroundContainer is null");
            return false;
        }

        final ManagedPage targetPage = pages.get(pageId);
        if (targetPage == null) {
            Log.w(TAG, "Target page not found: " + pageId);
            return false;
        }

        if (pageId.equals(activeForegroundPageId) && targetPage.isForeground) {
            return true; // 已经是前台活跃页面
        }

        final ManagedPage currentActive = pages.get(activeForegroundPageId);

        // 1. 将原本在前台的 WebView 移至后台离线容器，并保留其完整 DOM/JS 运行时状态
        if (currentActive != null && currentActive.webView != null) {
            foregroundContainer.removeView(currentActive.webView);
            if (offscreenContainer != null) {
                ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(1, 1);
                currentActive.webView.setLayoutParams(lp);
                currentActive.webView.setVisibility(View.INVISIBLE);
                offscreenContainer.addView(currentActive.webView);
            }
            currentActive.isForeground = false;
        }

        // 2. 将目标 WebView 从后台容器中取出，挂载至前台主容器全屏渲染
        if (targetPage.webView != null) {
            if (offscreenContainer != null) {
                offscreenContainer.removeView(targetPage.webView);
            }
            android.view.ViewParent currentParent = targetPage.webView.getParent();
            if (currentParent != null) {
                if (currentParent == foregroundContainer) {
                    // 已经在前台容器中，无需重复添加
                } else if (currentParent instanceof ViewGroup) {
                    ((ViewGroup) currentParent).removeView(targetPage.webView);
                    ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                    targetPage.webView.setLayoutParams(lp);
                    targetPage.webView.setVisibility(View.VISIBLE);
                    foregroundContainer.addView(targetPage.webView);
                }
            } else {
                ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                targetPage.webView.setLayoutParams(lp);
                targetPage.webView.setVisibility(View.VISIBLE);
                foregroundContainer.addView(targetPage.webView);
            }
            targetPage.webView.onResume();
            targetPage.isForeground = true;
        }

        this.activeForegroundPageId = pageId;

        if (pageChangedListener != null) {
            pageChangedListener.onPageChanged(targetPage);
        }

        Log.i(TAG, "Successfully switched page [" + pageId + "] (Profile: " + targetPage.profileName + ") to foreground!");
        return true;
    }

    /**
     * 获取指定 Profile 对应的数据 CookieManager（实现隔离读写）
     */
    public CookieManager getCookieManager(String profileName) {
        if (isMultiProfileSupported() && profileName != null && !profileName.equalsIgnoreCase("default")) {
            try {
                Profile profile = ProfileStore.getInstance().getProfile(profileName);
                if (profile != null) {
                    return profile.getCookieManager();
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to get profile CookieManager: " + e.getMessage());
            }
        }
        return CookieManager.getInstance();
    }

    /**
     * 获取指定 Profile 对应的 WebStorage（LocalStorage / IndexedDB 管理器）
     */
    public WebStorage getWebStorage(String profileName) {
        if (isMultiProfileSupported() && profileName != null && !profileName.equalsIgnoreCase("default")) {
            try {
                Profile profile = ProfileStore.getInstance().getProfile(profileName);
                if (profile != null) {
                    return profile.getWebStorage();
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to get profile WebStorage: " + e.getMessage());
            }
        }
        return WebStorage.getInstance();
    }

    /**
     * 全量持久化刷新所有 CookieManager（含默认 Profile 与全部隔离 Profile，确保会话即时落盘）
     */
    public void flushAllCookies() {
        try {
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {}

        if (isMultiProfileSupported()) {
            try {
                List<String> names = ProfileStore.getInstance().getAllProfileNames();
                for (String name : names) {
                    try {
                        Profile profile = ProfileStore.getInstance().getProfile(name);
                        if (profile != null) {
                            profile.getCookieManager().flush();
                        }
                    } catch (Exception ignored) {}
                }
            } catch (Exception ignored) {}
        }
    }

    /**
     * 获取所有现存的 Profile 数据目录名称列表
     */
    public List<String> getAllProfileNames() {
        List<String> list = new ArrayList<>();
        list.add("default");
        if (isMultiProfileSupported()) {
            try {
                List<String> names = ProfileStore.getInstance().getAllProfileNames();
                for (String n : names) {
                    if (!list.contains(n)) {
                        list.add(n);
                    }
                }
            } catch (Exception ignored) {}
        }
        return list;
    }

    /**
     * 安全删除指定 Profile 并清空该分区下的所有磁盘持久化数据
     */
    public boolean deleteProfile(String profileName) {
        if (isMultiProfileSupported() && profileName != null && !profileName.equalsIgnoreCase("default")) {
            try {
                return ProfileStore.getInstance().deleteProfile(profileName);
            } catch (Exception e) {
                Log.e(TAG, "Failed to delete profile: " + e.getMessage());
            }
        }
        return false;
    }

    private void configureWebSettings(WebView webView, String customUserAgent, String profileName) {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        // 移动端子页面单标签页机制：禁用多窗口弹出，所有链接与 window.open 均由当前 WebView 承载
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);

                String effectiveUA = (customUserAgent != null && !customUserAgent.trim().isEmpty())
                ? customUserAgent.trim()
                : DEFAULT_DESKTOP_USER_AGENT;
        settings.setUserAgentString(effectiveUA);
        com.example.cookiebrowser.net.TlsInterceptController.getInstance(context).setActiveUserAgent(effectiveUA);

        CookieManager cm = getCookieManager(profileName);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
            try {
                cm.setAcceptThirdPartyCookies(webView, true);
            } catch (Exception ignored) {}
        }
        try {
            cm.setAcceptCookie(true);
        } catch (Exception ignored) {}
    }

    public ManagedPage getPage(String pageId) {
        return pages.get(pageId);
    }

    public ManagedPage getActiveForegroundPage() {
        return pages.get(activeForegroundPageId);
    }

    public String getActiveForegroundPageId() {
        return activeForegroundPageId;
    }

    public List<ManagedPage> getAllPages() {
        return new ArrayList<>(pages.values());
    }

    public int getPageCount() {
        return pages.size();
    }

    public int getHeadlessPageCount() {
        int count = 0;
        for (ManagedPage page : pages.values()) {
            if (page.isHeadless) count++;
        }
        return count;
    }

    /**
     * 配置后台隐藏与页面加载完成后的自动关闭倒计时
     */
    public void configureAutoClose(ManagedPage page, boolean background, double autoCloseSeconds) {
        if (page == null) return;
        page.isBackgroundHidden = background;
        if (background) {
            page.isHeadless = true;
        }
        page.autoCloseDelayMs = (background && autoCloseSeconds > 0d && !Double.isNaN(autoCloseSeconds) && !Double.isInfinite(autoCloseSeconds))
                ? Math.round(autoCloseSeconds * 1000.0d)
                : 0L;
    }

    private void scheduleAutoCloseIfNeeded(ManagedPage page) {
        if (page == null || !page.isBackgroundHidden || page.autoCloseDelayMs <= 0L || page.autoCloseStarted) {
            return;
        }
        page.autoCloseStarted = true;
        final String targetPageId = page.pageId;
        Runnable task = () -> {
            if (!pages.containsKey(targetPageId)) return;
            destroyPage(targetPageId);
            if (pagesListChangedListener != null) {
                pagesListChangedListener.onPagesListChanged();
            }
            if (pageAutoClosedListener != null) {
                pageAutoClosedListener.onPageAutoClosed(targetPageId);
            }
        };
        page.autoCloseRunnable = task;
        mainHandler.postDelayed(task, page.autoCloseDelayMs);
    }

    /**
     * 安全销毁指定页面实例，防止内存泄漏
     */
    public synchronized void destroyPage(String pageId) {
        if (pageId == null) return;
        // 如果正在销毁的是当前前台页面，清理前台标记，避免调用可能产生 IllegalStateException 的 switchToForeground("main")
        if (pageId.equals(activeForegroundPageId)) {
            activeForegroundPageId = "main";
            ManagedPage mainPage = pages.get("main");
            if (mainPage != null) {
                mainPage.isForeground = true;
            }
        }

        ManagedPage page = pages.remove(pageId);
        if (page != null && page.autoCloseRunnable != null) {
            mainHandler.removeCallbacks(page.autoCloseRunnable);
            page.autoCloseRunnable = null;
        }
        if (page != null && page.webView != null) {
            WebView wv = page.webView;
            try {
                android.view.ViewParent currentParent = wv.getParent();
                if (currentParent instanceof ViewGroup) {
                    ((ViewGroup) currentParent).removeView(wv);
                }
                if (offscreenContainer != null) {
                    offscreenContainer.removeView(wv);
                }
                if (foregroundContainer != null) {
                    foregroundContainer.removeView(wv);
                }
                wv.stopLoading();
                wv.clearHistory();
                wv.loadUrl("about:blank");
                wv.onPause();
                wv.removeAllViews();
                wv.destroy();
                Log.d(TAG, "Page destroyed: " + pageId);
            } catch (Exception e) {
                Log.e(TAG, "Error destroying page: " + e.getMessage());
            }
        }
    }

    /**
     * 静默关闭并彻底销毁所有非 main 的子页面，确保单会话安全模式下不存在后台残留页面
     */
    public synchronized void closeAllSubPagesSilently() {
        for (ManagedPage page : new ArrayList<>(pages.values())) {
            if (!"main".equals(page.pageId)) {
                destroyPage(page.pageId);
            }
        }
    }

    private void cleanOldestHeadlessPage() {
        String oldestId = null;
        long oldestTime = Long.MAX_VALUE;

        for (ManagedPage page : pages.values()) {
            if (page.isHeadless && !page.isForeground && page.createdAt < oldestTime) {
                oldestTime = page.createdAt;
                oldestId = page.pageId;
            }
        }

        if (oldestId != null) {
            destroyPage(oldestId);
        }
    }

    public static String getPlatformChineseName(String key) {
        if (key == null || key.trim().isEmpty()) return "";
        String name = PlatformCatalog.getName(key);
        if (!TextUtils.isEmpty(name)) return name;
        return key.trim();
    }

    public static String formatTabTitle(String platform, String accountName, String name, String fallbackTitle) {
        String pName = getPlatformChineseName(platform);
        boolean hasAccount = !TextUtils.isEmpty(accountName) && !"null".equalsIgnoreCase(accountName.trim());
        boolean hasName = !TextUtils.isEmpty(name) && !"null".equalsIgnoreCase(name.trim());

                if (hasAccount) {
            String acc = accountName.trim();
            if (!TextUtils.isEmpty(pName)) {
                if (acc.startsWith(pName + "-") || acc.startsWith(pName + "·") || acc.startsWith(pName + "_")) {
                    acc = acc.substring(pName.length() + 1).trim();
                }
                return pName + " · " + acc;
            }
            return acc;
        }
        if (hasName) {
            String n = name.trim();
            if (!TextUtils.isEmpty(pName) && !n.contains(pName)) {
                return pName + " · " + n;
            }
            return n;
        }
        if (!TextUtils.isEmpty(pName)) {
            return pName + " · 授权登录";
        }
        if (!TextUtils.isEmpty(fallbackTitle) && !"新标签页".equals(fallbackTitle) && !"about:blank".equals(fallbackTitle)) {
            return fallbackTitle.trim();
        }
        return "新标签页";
    }

    public static boolean isPlatformLoginDetected(String platform, String cookie, String url) {
        if (TextUtils.isEmpty(cookie) || TextUtils.isEmpty(platform)) return false;
        String plat = platform.toLowerCase().trim();
        switch (plat) {
            case "shipinhao":
                return cookie.contains("sessionid=") || cookie.contains("wxuin=") || cookie.contains("channels.weixin.qq.com");
            case "kuaishou":
                return cookie.contains("kuaishou.web.cp.api_ph=") || cookie.contains("userId=");
            case "wechat":
                return cookie.contains("slave_user=") || cookie.contains("slave_sid=");
            case "weibo":
                return cookie.contains("SUB=") || cookie.contains("SUBP=");
            case "douyin":
                return cookie.contains("sessionid=") || cookie.contains("sessionid_ss=");
            case "xiaohongshu":
                return cookie.contains("web_session=");
            case "bilibili":
                return cookie.contains("SESSDATA=");
            case "baijiahao":
                return cookie.contains("BDUSS=") || cookie.contains("BAIDUID=");
            case "toutiaohao":
                return cookie.contains("sessionid=") || cookie.contains("passport_auth_status=");
            case "zhihu":
                return cookie.contains("z_c0=");
            case "qiehao":
                return cookie.contains("om_token=") || cookie.contains("uin=");
            case "souhuhao":
                return cookie.contains("SUV=") || cookie.contains("ppinf=");
            case "wangyihao":
                return cookie.contains("NTES_SESS=") || cookie.contains("P_INFO=");
            default:
                return false;
        }
    }

    public void destroyAll() {
        for (String id : pages.keySet()) {
            destroyPage(id);
        }
        pages.clear();
    }
}
