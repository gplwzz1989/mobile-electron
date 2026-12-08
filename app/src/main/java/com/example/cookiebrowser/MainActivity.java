package com.example.cookiebrowser;

import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.widget.ScrollView;
import android.widget.HorizontalScrollView;


import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Looper;
import android.os.Bundle;
import android.os.Message;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.net.http.SslError;
import android.webkit.SslErrorHandler;
import android.view.ViewParent;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.cookiebrowser.bridge.JsBridgeEngine;
import com.example.cookiebrowser.core.AppConfig;
import com.example.cookiebrowser.core.AppConfigManager;
import com.example.cookiebrowser.core.HardwareConfig;
import com.example.cookiebrowser.core.PolyfillEngine;
import com.example.cookiebrowser.core.HotUpdateManager;
import com.example.cookiebrowser.core.WebViewPool;
import com.example.cookiebrowser.plugins.AppPlugin;
import com.example.cookiebrowser.plugins.BiometricsPlugin;
import com.example.cookiebrowser.plugins.CameraPlugin;
import com.example.cookiebrowser.plugins.CookiePlugin;
import com.example.cookiebrowser.plugins.DevicePlugin;
import com.example.cookiebrowser.plugins.HapticsPlugin;
import com.example.cookiebrowser.plugins.HotUpdatePlugin;
import com.example.cookiebrowser.plugins.NetworkPlugin;
import com.example.cookiebrowser.plugins.PagePlugin;
import com.example.cookiebrowser.plugins.SecureStoragePlugin;
import com.example.cookiebrowser.plugins.WindowPlugin;
import com.example.cookiebrowser.plugins.TabBarPlugin;
import com.example.cookiebrowser.plugins.DebugPlugin;
import com.example.cookiebrowser.plugins.SystemPlugin;
import com.example.cookiebrowser.plugins.EnvironmentPlugin;
import com.example.cookiebrowser.plugins.SessionPlugin;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import android.graphics.BitmapFactory;
import android.util.Base64;
import android.widget.RelativeLayout;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 商业级 Mobile Electron 容器主界面（支持多 WebView 前后台自由切换与全 Web 界面驱动）
 */
public class MainActivity extends AppCompatActivity {

    private LinearLayout layoutTopBar;
    private TextView tvAppBrandTitle;
    private TextView tvAppStatusChip;
    private ImageView ivSecurityLock;
    private ImageView btnRefresh;
    private ImageView btnTopConsole;
    private ProgressBar progressBar;

    private FrameLayout containerMainContent;
    private FrameLayout layoutHomeContainer;
    private WebView webView;
    private FrameLayout offscreenContainer;
    private android.webkit.ValueCallback<Uri[]> mFilePathCallback;
    private static final int REQUEST_FILE_CHOOSER = 10001;

    private ScrollView layoutCloudAuthContainer;
    private Button btnCloudCheckStatus;

        // 标签工作台 (多 Tab 左右滑动 + 对应页面 + 刷新)
    private LinearLayout layoutTabsWorkspaceContainer;
    private HorizontalScrollView scrollTabsBar;
    private LinearLayout layoutTabsItems;
    private ImageView btnWorkspaceTabConsole;
    private ImageView btnWorkspaceTabRefresh;
    private static String sCachedErudaScript = null;
    private ImageView btnWorkspaceTabsClearAll;
    private FrameLayout containerActiveTabWebview;
    private LinearLayout layoutWorkspaceEmptyTabs;
    private Button btnWorkspaceGoHome;

    private LinearLayout layoutBottomBar;
    private LinearLayout btnTabHome;
    private ImageView ivTabHome;
    private TextView tvTabHome;
    private LinearLayout btnTabCloud;
    private ImageView ivTabCloud;
    private TextView tvTabCloud;
    private LinearLayout btnTabTabs;
    private ImageView ivTabTabs;
    private TextView tvTabsBadge;
    private TextView tvTabTabs;

    private String activeSubTabId = null;
    private int currentBottomTabIndex = 0; // 0: Home, 1: Cloud, 2: Tabs

    // Compatibility fields
    private LinearLayout btnNavBack;
    private ImageView ivNavBack;
    private LinearLayout btnNavForward;
    private ImageView ivNavForward;
    private LinearLayout btnNavCookieHub;
    private TextView tvCookieBadge;
    private LinearLayout btnNavPages;
    private TextView tvPagesBadge;
    private LinearLayout btnNavSecurity;
    private EditText etUrl;
    private ImageView ivClearUrl;
    private FrameLayout webviewContainer;

    // 原生容器底座
    private WebViewPool webViewPool;
    private JsBridgeEngine bridgeEngine;
    private CameraPlugin cameraPlugin;
    private com.example.cookiebrowser.plugins.PlatformPlugin mainPlatformPlugin;

    // 动态原生 TabBar 组件与状态 (核心要求 1)
    private LinearLayout layoutNativeTabBar;
    private ImageView btnFloatingDebug;
    private Dialog frameworkDebugDialog;

        public static class TabBarItemModel {
        public String id;
        public String title;
        public String icon;
        public String selectedIcon;
        public String badge;
        public ImageView ivIcon;
        public TextView tvTitle;
        public TextView tvBadge;
        public LinearLayout container;
    }

    private final List<TabBarItemModel> tabBarItemModels = new ArrayList<>();
    private String currentSelectedTabId = "";
    private int currentSelectedTabIndex = 0;
    private String tabBarBgColor = "#FFFFFF";
    private String tabBarTextColor = "#64748B";
    private String tabBarSelectedColor = "#4F46E5";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // 1. 初始化框架应用配置与离线热更新管理器
        AppConfigManager.getInstance().init(this);
        HotUpdateManager.getInstance().init(this);
        com.example.cookiebrowser.core.PlatformCatalog.ensureLoaded(this);
        AppConfig config = AppConfigManager.getInstance().getConfig();

        // 2. 初始化视图与原生底座
        initViews();
        initContainerEngine();
        setupWebView();
        setupListeners();

        // 异步在后台预热启动 Node.js 独立运行时引擎
        com.example.cookiebrowser.core.NodeRuntimeManager.getInstance().start(this);

        // 3. 应用配置（状态栏沉浸、全屏模式与调试工具条）
        applyStatusBarSettings(config.getStatusBarColor(), config.isStatusBarDarkIcons(), config.isImmersiveStatusBar());
        setFullscreenMode(config.isFullscreen());
        setDebugToolbarVisible(config.isShowNativeDebugToolbar());

        // 4. 加载配置中指定的默认启动网页
        loadUrl(config.getDefaultUrl());
    }

    private void initViews() {
        layoutTopBar = findViewById(R.id.layout_top_bar);
        tvAppBrandTitle = findViewById(R.id.tv_app_brand_title);
        tvAppStatusChip = findViewById(R.id.tv_app_status_chip);
        ivSecurityLock = findViewById(R.id.iv_security_lock);
        btnRefresh = findViewById(R.id.btn_refresh);
        btnTopConsole = findViewById(R.id.btn_top_console);
        progressBar = findViewById(R.id.progress_bar);

        containerMainContent = findViewById(R.id.container_main_content);
        layoutHomeContainer = findViewById(R.id.layout_home_container);
        webviewContainer = layoutHomeContainer;
        webView = findViewById(R.id.web_view);
        offscreenContainer = findViewById(R.id.offscreen_container);

        layoutCloudAuthContainer = findViewById(R.id.layout_cloud_auth_container);
        btnCloudCheckStatus = findViewById(R.id.btn_cloud_check_status);

                layoutTabsWorkspaceContainer = findViewById(R.id.layout_tabs_workspace_container);
        scrollTabsBar = findViewById(R.id.scroll_tabs_bar);
        layoutTabsItems = findViewById(R.id.layout_tabs_items);
        btnWorkspaceTabConsole = findViewById(R.id.btn_workspace_tab_console);
        btnWorkspaceTabRefresh = findViewById(R.id.btn_workspace_tab_refresh);
        btnWorkspaceTabsClearAll = findViewById(R.id.btn_workspace_tabs_clear_all);
        containerActiveTabWebview = findViewById(R.id.container_active_tab_webview);
        layoutWorkspaceEmptyTabs = findViewById(R.id.layout_workspace_empty_tabs);
        btnWorkspaceGoHome = findViewById(R.id.btn_workspace_go_home);

        layoutBottomBar = findViewById(R.id.layout_bottom_bar);
        btnTabHome = findViewById(R.id.btn_tab_home);
        ivTabHome = findViewById(R.id.iv_tab_home);
        tvTabHome = findViewById(R.id.tv_tab_home);
        btnTabCloud = findViewById(R.id.btn_tab_cloud);
        ivTabCloud = findViewById(R.id.iv_tab_cloud);
        tvTabCloud = findViewById(R.id.tv_tab_cloud);
        btnTabTabs = findViewById(R.id.btn_tab_tabs);
        ivTabTabs = findViewById(R.id.iv_tab_tabs);
        tvTabsBadge = findViewById(R.id.tv_tabs_badge);
        tvTabTabs = findViewById(R.id.tv_tab_tabs);

        layoutNativeTabBar = findViewById(R.id.layout_native_tab_bar);
    }

    private void initContainerEngine() {
        // 核心：启动 Chromium 138 Native TLS 指纹与网络层拦截引擎
        com.example.cookiebrowser.net.TlsInterceptController.getInstance(this).init();
        AppConfig config = AppConfigManager.getInstance().getConfig();
        HardwareConfig hwConfig = HardwareConfig.fromPresetOrParams(config.getHardwarePreset(), null);

        webViewPool = new WebViewPool(this, offscreenContainer);
        webViewPool.setForegroundContainer(layoutHomeContainer);
        webViewPool.setOnPagesListChangedListener(() -> runOnUiThread(this::notifyTabsChanged));
        webViewPool.setOnPlatformAuthDetectedListener(page -> {
            Log.i("MainActivity", "Detected platform login credentials in page: " + page.pageId);
            runOnUiThread(() -> saveTabAuthorization(page, false));
        });
        webViewPool.setOnCreateWindowListener((parentPage, newSubPage) -> {
            runOnUiThread(() -> {
                Log.i("MainActivity", "Handling onCreateWindow for sub-page: " + newSubPage.pageId);
                updateTabsBadge();
                openSubTab(newSubPage.pageId);
            });
        });
        webViewPool.setOnCloseWindowListener(page -> {
            runOnUiThread(() -> {
                Log.i("MainActivity", "Handling onCloseWindow for sub-page: " + page.pageId);
                closeSubTab(page.pageId);
            });
        });
        webViewPool.registerMainPage("main", webView, config.getDefaultProfile(), hwConfig);

        this.cameraPlugin = new CameraPlugin(this);

        // 统一为池中所有 WebView（无论是主页面还是后续创建的独立 Profile 页面）绑定 JS Bridge
        webViewPool.setPageConfigurator((targetWebView, pageId, profileName) -> {
            JsBridgeEngine pageEngine = new JsBridgeEngine(targetWebView);
            pageEngine.registerPlugin(new CookiePlugin(webViewPool));
            pageEngine.registerPlugin(new PagePlugin(webViewPool, MainActivity.this));
            NetworkPlugin pageNetwork = new NetworkPlugin(MainActivity.this);
            pageNetwork.setBridgeEngine(pageEngine);
            pageEngine.registerPlugin(pageNetwork);
            pageEngine.registerPlugin(new DevicePlugin(MainActivity.this));
            pageEngine.registerPlugin(new WindowPlugin(MainActivity.this, webViewPool));
            pageEngine.registerPlugin(new AppPlugin(MainActivity.this));
            pageEngine.registerPlugin(new com.example.cookiebrowser.plugins.FilePlugin(MainActivity.this));
            pageEngine.registerPlugin(new com.example.cookiebrowser.plugins.StoragePlugin(MainActivity.this, webViewPool));
            pageEngine.registerPlugin(new SecureStoragePlugin(MainActivity.this));
            pageEngine.registerPlugin(cameraPlugin);
            pageEngine.registerPlugin(new com.example.cookiebrowser.plugins.DialogPlugin(MainActivity.this));
            pageEngine.registerPlugin(new TabBarPlugin(MainActivity.this));
            pageEngine.registerPlugin(new DebugPlugin(MainActivity.this));
            pageEngine.registerPlugin(new HapticsPlugin(MainActivity.this));
            pageEngine.registerPlugin(new BiometricsPlugin(MainActivity.this));
            pageEngine.registerPlugin(new com.example.cookiebrowser.plugins.ClipboardPlugin(MainActivity.this));
            pageEngine.registerPlugin(new com.example.cookiebrowser.plugins.NotificationPlugin(MainActivity.this));
            HotUpdatePlugin pageHotUpdate = new HotUpdatePlugin(MainActivity.this, targetWebView);
            pageHotUpdate.setBridgeEngine(pageEngine);
            pageEngine.registerPlugin(pageHotUpdate);
            pageEngine.registerPlugin(new com.example.cookiebrowser.plugins.IpcPlugin());
            pageEngine.registerPlugin(new com.example.cookiebrowser.plugins.StatusBarPlugin(MainActivity.this));
            pageEngine.registerPlugin(new com.example.cookiebrowser.plugins.ScreenPlugin(MainActivity.this));
            com.example.cookiebrowser.plugins.KeyboardPlugin pageKeyboard = new com.example.cookiebrowser.plugins.KeyboardPlugin(MainActivity.this);
            pageKeyboard.setBridgeEngine(pageEngine);
            pageEngine.registerPlugin(pageKeyboard);
            com.example.cookiebrowser.plugins.BatteryPlugin pageBattery = new com.example.cookiebrowser.plugins.BatteryPlugin(MainActivity.this);
            pageBattery.setBridgeEngine(pageEngine);
            pageEngine.registerPlugin(pageBattery);
            pageEngine.registerPlugin(new SystemPlugin(MainActivity.this));
            pageEngine.registerPlugin(new EnvironmentPlugin(webViewPool, MainActivity.this));
            pageEngine.registerPlugin(new SessionPlugin(webViewPool));
            pageEngine.registerPlugin(new com.example.cookiebrowser.plugins.NodePlugin(MainActivity.this));
            pageEngine.registerPlugin(new com.example.cookiebrowser.plugins.TabsPlugin(webViewPool, MainActivity.this, pageEngine));
            pageEngine.registerPlugin(new com.example.cookiebrowser.plugins.PlatformPlugin(webViewPool, MainActivity.this, pageEngine));
            targetWebView.addJavascriptInterface(pageEngine, "AndroidBridge");
        });

        // 监听前台活跃页面切换事件
        webViewPool.setOnActivePageChangedListener(newActivePage -> {
            if (newActivePage != null && newActivePage.webView != null) {
                String activeUrl = newActivePage.webView.getUrl();
                if (etUrl != null) etUrl.setText(activeUrl != null ? activeUrl : "");
                updateNavState();
                updateCookieBadge();
                updatePagesBadge();
                updateSecurityIndicator(activeUrl);
                updateTabsBadge();
            }
        });

        bridgeEngine = new JsBridgeEngine(webView);
        bridgeEngine.registerPlugin(new CookiePlugin(webViewPool));
        bridgeEngine.registerPlugin(new PagePlugin(webViewPool, this));
        NetworkPlugin mainNetwork = new NetworkPlugin(this);
        mainNetwork.setBridgeEngine(bridgeEngine);
        bridgeEngine.registerPlugin(mainNetwork);
        bridgeEngine.registerPlugin(new DevicePlugin(this));
        bridgeEngine.registerPlugin(new WindowPlugin(this, webViewPool));
        bridgeEngine.registerPlugin(new AppPlugin(this));
        bridgeEngine.registerPlugin(new com.example.cookiebrowser.plugins.FilePlugin(this));
        bridgeEngine.registerPlugin(new com.example.cookiebrowser.plugins.StoragePlugin(this, webViewPool));
        bridgeEngine.registerPlugin(new SecureStoragePlugin(this));
        bridgeEngine.registerPlugin(cameraPlugin);
        bridgeEngine.registerPlugin(new com.example.cookiebrowser.plugins.DialogPlugin(this));
        bridgeEngine.registerPlugin(new TabBarPlugin(this));
        bridgeEngine.registerPlugin(new DebugPlugin(this));
        bridgeEngine.registerPlugin(new HapticsPlugin(this));
        bridgeEngine.registerPlugin(new BiometricsPlugin(this));
        bridgeEngine.registerPlugin(new com.example.cookiebrowser.plugins.ClipboardPlugin(this));
        bridgeEngine.registerPlugin(new com.example.cookiebrowser.plugins.NotificationPlugin(this));
        HotUpdatePlugin mainHotUpdate = new HotUpdatePlugin(this, webView);
        mainHotUpdate.setBridgeEngine(bridgeEngine);
        bridgeEngine.registerPlugin(mainHotUpdate);
        bridgeEngine.registerPlugin(new com.example.cookiebrowser.plugins.IpcPlugin());
        bridgeEngine.registerPlugin(new com.example.cookiebrowser.plugins.StatusBarPlugin(this));
        bridgeEngine.registerPlugin(new com.example.cookiebrowser.plugins.ScreenPlugin(this));
        com.example.cookiebrowser.plugins.KeyboardPlugin mainKeyboard = new com.example.cookiebrowser.plugins.KeyboardPlugin(this);
        mainKeyboard.setBridgeEngine(bridgeEngine);
        bridgeEngine.registerPlugin(mainKeyboard);
        com.example.cookiebrowser.plugins.BatteryPlugin mainBattery = new com.example.cookiebrowser.plugins.BatteryPlugin(this);
        mainBattery.setBridgeEngine(bridgeEngine);
        bridgeEngine.registerPlugin(mainBattery);
        bridgeEngine.registerPlugin(new SystemPlugin(this));
        bridgeEngine.registerPlugin(new EnvironmentPlugin(webViewPool, this));
        bridgeEngine.registerPlugin(new SessionPlugin(webViewPool));
        bridgeEngine.registerPlugin(new com.example.cookiebrowser.plugins.TabsPlugin(webViewPool, this, bridgeEngine));
        mainPlatformPlugin = new com.example.cookiebrowser.plugins.PlatformPlugin(webViewPool, this, bridgeEngine);
        bridgeEngine.registerPlugin(mainPlatformPlugin);
        bridgeEngine.registerPlugin(new com.example.cookiebrowser.plugins.NodePlugin(this));
        bridgeEngine.registerPlugin(new com.example.cookiebrowser.plugins.DoubaoPlugin());
        bridgeEngine.enableMediaPublish(AppConfigManager.getInstance().getConfig().getDefaultUrl());

        com.example.cookiebrowser.core.IpcHub.getInstance().registerView("main", webView);
        com.example.cookiebrowser.core.IpcHub.getInstance().setWebViewPool(webViewPool);

        webView.addJavascriptInterface(bridgeEngine, "AndroidBridge");
    }

    private void setupWebView() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            WebView.setWebContentsDebuggingEnabled(true);
        }

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setUserAgentString(WebViewPool.DEFAULT_DESKTOP_USER_AGENT);
        com.example.cookiebrowser.net.TlsInterceptController.getInstance(this).setActiveUserAgent(WebViewPool.DEFAULT_DESKTOP_USER_AGENT);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        }
        CookieManager.getInstance().setAcceptCookie(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                Log.w("MainActivity", "main onReceivedSslError: " + (error != null ? error.toString() : "unknown"));
                handler.proceed(); // 解决老旧 Android 9 系统根证书过期导致的白屏
            }

            private WebResourceResponse interceptLocalMedia(Uri uri) {
                if (uri == null || !"local-media".equalsIgnoreCase(uri.getScheme())) return null;
                try {
                    String path = uri.getQueryParameter("path");
                    if (TextUtils.isEmpty(path)) return null;
                    java.io.File file = new java.io.File(path);
                    if (!file.exists() || !file.isFile() || !file.canRead()) return null;
                    String mimeType = "image/png";
                    String lower = file.getName().toLowerCase();
                    if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) mimeType = "image/jpeg";
                    else if (lower.endsWith(".webp")) mimeType = "image/webp";
                    else if (lower.endsWith(".gif")) mimeType = "image/gif";
                    else if (lower.endsWith(".mp3")) mimeType = "audio/mpeg";
                    else if (lower.endsWith(".mp4")) mimeType = "video/mp4";
                    java.io.InputStream stream = new java.io.FileInputStream(file);
                    java.util.Map<String, String> headers = new java.util.HashMap<>();
                    headers.put("Access-Control-Allow-Origin", "*");
                    headers.put("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS");
                    headers.put("Cross-Origin-Resource-Policy", "cross-origin");
                    String encoding = (mimeType.startsWith("text/") || mimeType.contains("json") || mimeType.contains("javascript") || mimeType.contains("svg")) ? "utf-8" : null;
                    return new WebResourceResponse(mimeType, encoding, 200, "OK", headers, stream);
                } catch (Exception e) {
                    Log.w("MainActivity", "interceptLocalMedia failed: " + e.getMessage());
                    return null;
                }
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    WebResourceResponse localMediaResp = interceptLocalMedia(request.getUrl());
                    if (localMediaResp != null) return localMediaResp;
                    WebResourceResponse sandboxResp = HotUpdateManager.getInstance().interceptSandboxResource(request.getUrl());
                    if (sandboxResp != null) return sandboxResp;
                }
                if (webViewPool != null && webViewPool.getAssetLoader() != null && request != null) {
                    WebResourceResponse response = webViewPool.getAssetLoader().shouldInterceptRequest(request.getUrl());
                    if (response != null) return response;
                }
                android.webkit.WebResourceResponse tlsResp = com.example.cookiebrowser.net.TlsInterceptController.getInstance(MainActivity.this).shouldInterceptRequest(view, request, AppConfigManager.getInstance().getConfig().getDefaultProfile());
                if (tlsResp != null) return tlsResp;
                return null;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, String url) {
                if (url != null) {
                    Uri uri = Uri.parse(url);
                    WebResourceResponse localMediaResp = interceptLocalMedia(uri);
                    if (localMediaResp != null) return localMediaResp;
                    WebResourceResponse sandboxResp = HotUpdateManager.getInstance().interceptSandboxResource(uri);
                    if (sandboxResp != null) return sandboxResp;
                }
                if (webViewPool != null && webViewPool.getAssetLoader() != null && url != null) {
                    WebResourceResponse response = webViewPool.getAssetLoader().shouldInterceptRequest(Uri.parse(url));
                    if (response != null) return response;
                }
                android.webkit.WebResourceResponse tlsResp = com.example.cookiebrowser.net.TlsInterceptController.getInstance(MainActivity.this).shouldInterceptRequest(view, url, AppConfigManager.getInstance().getConfig().getDefaultProfile());
                if (tlsResp != null) return tlsResp;
                return null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrlLoading(view, url);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    return handleUrlLoading(view, request.getUrl().toString());
                }
                return false;
            }

            private boolean handleUrlLoading(WebView view, String url) {
                if (url == null || url.trim().isEmpty()) {
                    return false;
                }
                String trimmed = url.trim();

                // 1. 标准网页协议 (http, https, file, data, about, javascript) 交由内置 WebView 正常加载
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")
                        || trimmed.startsWith("file://") || trimmed.startsWith("about:")
                        || trimmed.startsWith("data:") || trimmed.startsWith("javascript:")) {
                    return false; // 严禁手动 loadUrl 并 return true，交由 Chromium 渲染管线自主流式加载
                }

                // 2. 通用第三方 App 自定义 Scheme 或 intent:// 协议 (如 snssdk1128, tiktok, weixin, alipays, tel 等)
                try {
                    Intent intent;
                    if (trimmed.startsWith("intent://")) {
                        intent = Intent.parseUri(trimmed, Intent.URI_INTENT_SCHEME);
                    } else {
                        intent = new Intent(Intent.ACTION_VIEW, Uri.parse(trimmed));
                    }
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    return true;
                } catch (ActivityNotFoundException notFound) {
                    android.util.Log.w("MainActivity", "未安装处理该协议的应用: " + trimmed);
                    try {
                        if (trimmed.startsWith("intent://")) {
                            Intent parsed = Intent.parseUri(trimmed, Intent.URI_INTENT_SCHEME);
                            String fallbackUrl = parsed.getStringExtra("browser_fallback_url");
                            if (fallbackUrl != null && !fallbackUrl.isEmpty()) {
                                view.loadUrl(fallbackUrl);
                                return true;
                            }
                        }
                    } catch (Exception ignored) {}
                    return true; // 拦截阻止，避免 WebView 抛出 ERR_UNKNOWN_URL_SCHEME 导致白屏
                } catch (Exception e) {
                    android.util.Log.e("MainActivity", "处理自定义协议异常: " + e.getMessage());
                    return true;
                }
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                progressBar.setVisibility(View.VISIBLE);
                if (etUrl != null && !etUrl.hasFocus()) {
                    etUrl.setText(url);
                }
                updateNavState();
                // 解决红米Note7等老旧Android 9 WebView缺失现代ES2022+特性的白屏/崩溃问题
                view.evaluateJavascript(PolyfillEngine.generatePolyfillScript(), null);
                view.evaluateJavascript(HardwareConfig.createDesktop().generateInjectionScript(), null);
                if (com.example.cookiebrowser.security.DomainWhitelistManager.getInstance().isDesktopBridgeAllowed(url)) {
                    view.evaluateJavascript(JsBridgeEngine.generateDesktopBridgeScript(), null);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                progressBar.setVisibility(View.GONE);
                if (etUrl != null && !etUrl.hasFocus()) {
                    etUrl.setText(url);
                }
                updateNavState();
                updateCookieBadge();
                updatePagesBadge();
                updateSecurityIndicator(url);
                CookieManager.getInstance().flush();
                if (webViewPool != null) {
                    webViewPool.flushAllCookies();
                }
                if (com.example.cookiebrowser.security.DomainWhitelistManager.getInstance().isDesktopBridgeAllowed(url)) {
                    view.evaluateJavascript(JsBridgeEngine.generateDesktopBridgeScript(), null);
                }
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                Toast.makeText(MainActivity.this, "检测到渲染进程异常，已自动恢复", Toast.LENGTH_SHORT).show();
                view.loadUrl(AppConfigManager.getInstance().getConfig().getDefaultUrl());
                return true;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progressBar.setProgress(newProgress);
                if (newProgress >= 100) {
                    progressBar.setVisibility(View.GONE);
                } else {
                    progressBar.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                Log.i("MainActivity", "SaaS window.open intercepted for new window");
                String newTabId = "tab_" + System.currentTimeMillis();
                WebViewPool.ManagedPage newPage = webViewPool.createHeadlessPage(newTabId, "default", null, null);
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(newPage.webView);
                resultMsg.sendToTarget();

                updateTabsBadge();
                openSubTab(newPage.pageId);
                return true;
            }

            @Override
            public void onCloseWindow(WebView window) {
                Log.i("MainActivity", "onCloseWindow called");
                if (activeSubTabId != null) {
                    closeSubTab(activeSubTabId);
                }
            }

            @Override
            public boolean onShowFileChooser(WebView webView, android.webkit.ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
                if (mFilePathCallback != null) {
                    mFilePathCallback.onReceiveValue(null);
                    mFilePathCallback = null;
                }
                mFilePathCallback = filePathCallback;
                try {
                    Intent intent = fileChooserParams.createIntent();
                    startActivityForResult(intent, REQUEST_FILE_CHOOSER);
                } catch (Exception e) {
                    try {
                        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType("*/*");
                        startActivityForResult(Intent.createChooser(intent, "选择文件"), REQUEST_FILE_CHOOSER);
                    } catch (Exception ex) {
                        mFilePathCallback = null;
                        return false;
                    }
                }
                return true;
            }
        });
    }

    private void setupListeners() {
        btnRefresh.setOnClickListener(v -> {
            WebView active = getActiveWebView();
            if (active != null) active.reload();
        });

        btnTopConsole.setOnClickListener(v -> toggleFrameworkDebugDialog());
        if (btnFloatingDebug != null) {
            btnFloatingDebug.setOnClickListener(v -> toggleFrameworkDebugDialog());
        }
        ivSecurityLock.setOnClickListener(v -> showSecurityWhitelistDialog());

        // 底部三大原生导航 (首页 / 云授权 / 标签)
        btnTabHome.setOnClickListener(v -> switchBottomTab(0));
        btnTabCloud.setOnClickListener(v -> switchBottomTab(1));
        btnTabTabs.setOnClickListener(v -> switchBottomTab(2));

        // 云授权页面操作
        btnCloudCheckStatus.setOnClickListener(v -> {
            Toast.makeText(MainActivity.this, "云端协同通道状态：就绪\n等待 SaaS 云端调度服务分配任务", Toast.LENGTH_LONG).show();
        });

                // 标签工作台操作 (刷新与清空)
        if (btnWorkspaceTabConsole != null) {
            btnWorkspaceTabConsole.setOnClickListener(v -> {
                toggleDevToolsForPage(activeSubTabId);
                Toast.makeText(MainActivity.this, "已切换控制台状态", Toast.LENGTH_SHORT).show();
            });
            btnWorkspaceTabConsole.setOnLongClickListener(v -> {
                showFrameworkDebugDialog();
                return true;
            });
        }
        btnWorkspaceTabRefresh.setOnClickListener(v -> refreshActiveWorkspaceTab());
        btnWorkspaceTabsClearAll.setOnClickListener(v -> clearAllSubTabs());
        btnWorkspaceGoHome.setOnClickListener(v -> switchBottomTab(0));
    }

    // ==========================================
    // 底部三大导航与子标签管理实现
    // ==========================================

        public void switchBottomTab(int index) {
        currentBottomTabIndex = index;
        runOnUiThread(() -> {
            // 0: 首页 (SaaS 页面), 1: 云授权, 2: 标签工作台
            layoutHomeContainer.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
            layoutCloudAuthContainer.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
            if (layoutTabsWorkspaceContainer != null) {
                layoutTabsWorkspaceContainer.setVisibility(index == 2 ? View.VISIBLE : View.GONE);
            }

            // 首页和云授权保留顶部通用栏；标签工作台拥有横向 Tab 栏与刷新工具，隐藏首页顶部栏
            layoutTopBar.setVisibility(index == 2 ? View.GONE : View.VISIBLE);

            if (index == 0 && webView != null) {
                webView.onResume();
            }

            int activeColor = Color.parseColor("#4F46E5");
            int inactiveColor = Color.parseColor("#64748B");

            ivTabHome.setColorFilter(index == 0 ? activeColor : inactiveColor);
            tvTabHome.setTextColor(index == 0 ? activeColor : inactiveColor);
            tvTabHome.setTypeface(null, index == 0 ? Typeface.BOLD : Typeface.NORMAL);

            ivTabCloud.setColorFilter(index == 1 ? activeColor : inactiveColor);
            tvTabCloud.setTextColor(index == 1 ? activeColor : inactiveColor);
            tvTabCloud.setTypeface(null, index == 1 ? Typeface.BOLD : Typeface.NORMAL);

            ivTabTabs.setColorFilter(index == 2 ? activeColor : inactiveColor);
            tvTabTabs.setTextColor(index == 2 ? activeColor : inactiveColor);
            tvTabTabs.setTypeface(null, index == 2 ? Typeface.BOLD : Typeface.NORMAL);

            if (index == 2) {
                renderWorkspaceTabs();
            }
        });
    }

    public void openSubTab(String pageId) {
        if (pageId == null || "main".equalsIgnoreCase(pageId)) {
            switchBottomTab(0);
            return;
        }

        runOnUiThread(() -> {
            WebViewPool.ManagedPage page = webViewPool.getPage(pageId);
            if (page == null || page.webView == null) {
                Log.w("MainActivity", "openSubTab failed: page not found " + pageId);
                return;
            }

            this.activeSubTabId = pageId;
            mountActiveTabWebView(page);
            switchBottomTab(2);
            renderWorkspaceTabs();
            updateTabsBadge();
        });
    }

    private void mountActiveTabWebView(WebViewPool.ManagedPage page) {
        if (containerActiveTabWebview == null || page == null || page.webView == null) return;

        ViewParent parent = page.webView.getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).removeView(page.webView);
        }

        containerActiveTabWebview.removeAllViews();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        page.webView.setLayoutParams(lp);
        page.webView.setVisibility(View.VISIBLE);
        containerActiveTabWebview.addView(page.webView);
        page.webView.onResume();

        if (layoutWorkspaceEmptyTabs != null) {
            layoutWorkspaceEmptyTabs.setVisibility(View.GONE);
        }
    }

    public void renderWorkspaceTabs() {
        runOnUiThread(() -> {
            if (layoutTabsItems == null) return;
            layoutTabsItems.removeAllViews();

            List<WebViewPool.ManagedPage> all = webViewPool.getAllPages();
            List<WebViewPool.ManagedPage> subPages = new ArrayList<>();
            for (WebViewPool.ManagedPage p : all) {
                if (!"main".equals(p.pageId) && !p.isBackgroundHidden) {
                    subPages.add(p);
                }
            }

            if (subPages.isEmpty()) {
                activeSubTabId = null;
                if (containerActiveTabWebview != null) {
                    containerActiveTabWebview.removeAllViews();
                }
                if (layoutWorkspaceEmptyTabs != null) {
                    layoutWorkspaceEmptyTabs.setVisibility(View.VISIBLE);
                }
                return;
            }

            if (layoutWorkspaceEmptyTabs != null) {
                layoutWorkspaceEmptyTabs.setVisibility(View.GONE);
            }

            if (activeSubTabId == null || webViewPool.getPage(activeSubTabId) == null) {
                activeSubTabId = subPages.get(subPages.size() - 1).pageId;
                mountActiveTabWebView(webViewPool.getPage(activeSubTabId));
            }

            View selectedTabView = null;

            for (WebViewPool.ManagedPage p : subPages) {
                boolean isActive = p.pageId.equals(activeSubTabId);
                String displayTitle = p.getDisplayTitle();

                LinearLayout tabView = new LinearLayout(this);
                tabView.setOrientation(LinearLayout.HORIZONTAL);
                tabView.setGravity(Gravity.CENTER_VERTICAL);
                tabView.setBackgroundResource(isActive ? R.drawable.bg_tab_item_active : R.drawable.bg_tab_item_inactive);

                LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(32));
                tabLp.setMargins(dpToPx(4), 0, dpToPx(4), 0);
                tabView.setLayoutParams(tabLp);
                tabView.setPadding(dpToPx(10), 0, dpToPx(6), 0);

                TextView tvTitle = new TextView(this);
                tvTitle.setText(displayTitle);
                tvTitle.setTextSize(12);
                tvTitle.setTextColor(isActive ? Color.parseColor("#0F172A") : Color.parseColor("#64748B"));
                tvTitle.setTypeface(null, isActive ? Typeface.BOLD : Typeface.NORMAL);
                tvTitle.setSingleLine(true);
                tvTitle.setMaxWidth(dpToPx(130));
                tvTitle.setEllipsize(TextUtils.TruncateAt.END);
                tabView.addView(tvTitle);

                // 控制台按钮 (授权页面与工作台子标签)
                TextView tvConsole = new TextView(this);
                tvConsole.setText("控制台");
                tvConsole.setTextSize(10);
                tvConsole.setTextColor(Color.WHITE);
                tvConsole.setTypeface(null, Typeface.BOLD);
                tvConsole.setGravity(Gravity.CENTER);
                tvConsole.setBackgroundColor(Color.parseColor("#3B82F6"));
                tvConsole.setPadding(dpToPx(5), dpToPx(2), dpToPx(5), dpToPx(2));
                LinearLayout.LayoutParams consoleLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                consoleLp.setMargins(dpToPx(4), 0, dpToPx(2), 0);
                tvConsole.setLayoutParams(consoleLp);
                tvConsole.setOnClickListener(v -> {
                    toggleDevToolsForPage(p.pageId);
                    Toast.makeText(this, "正在呼出控制台...", Toast.LENGTH_SHORT).show();
                });
                tabView.addView(tvConsole);

                if (p.showSaveButton) {
                    TextView tvSave = new TextView(this);
                    boolean isPlatformAuth = "platform".equals(p.authType);
                    tvSave.setText(isPlatformAuth ? "完成授权" : "保存");
                    tvSave.setTextSize(10);
                    tvSave.setTextColor(Color.WHITE);
                    tvSave.setTypeface(null, Typeface.BOLD);
                    tvSave.setGravity(Gravity.CENTER);
                    tvSave.setBackgroundColor(Color.parseColor(isPlatformAuth ? "#059669" : "#10B981"));
                    tvSave.setPadding(dpToPx(5), dpToPx(2), dpToPx(5), dpToPx(2));
                    LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    saveLp.setMargins(dpToPx(4), 0, dpToPx(2), 0);
                    tvSave.setLayoutParams(saveLp);
                    tvSave.setOnClickListener(v -> saveTabAuthorization(p, true));
                    tabView.addView(tvSave);
                }

                ImageView ivClose = new ImageView(this);
                ivClose.setImageResource(R.drawable.ic_close);
                ivClose.setColorFilter(isActive ? Color.parseColor("#64748B") : Color.parseColor("#94A3B8"));
                int closeSize = dpToPx(20);
                LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(closeSize, closeSize);
                closeLp.setMargins(dpToPx(4), 0, 0, 0);
                ivClose.setLayoutParams(closeLp);
                ivClose.setPadding(dpToPx(3), dpToPx(3), dpToPx(3), dpToPx(3));
                ivClose.setBackgroundResource(android.R.drawable.list_selector_background);
                ivClose.setOnClickListener(v -> closeSubTab(p.pageId));
                tabView.addView(ivClose);

                tabView.setOnClickListener(v -> {
                    if (!p.pageId.equals(activeSubTabId)) {
                        activeSubTabId = p.pageId;
                        mountActiveTabWebView(p);
                        renderWorkspaceTabs();
                    }
                });

                layoutTabsItems.addView(tabView);

                if (isActive) {
                    selectedTabView = tabView;
                }
            }

            if (selectedTabView != null && scrollTabsBar != null) {
                final View target = selectedTabView;
                scrollTabsBar.post(() -> {
                    int scrollX = target.getLeft() - (scrollTabsBar.getWidth() - target.getWidth()) / 2;
                    scrollTabsBar.smoothScrollTo(Math.max(0, scrollX), 0);
                });
            }
        });
    }

    public void refreshActiveWorkspaceTab() {
        runOnUiThread(() -> {
            if (activeSubTabId != null) {
                WebViewPool.ManagedPage p = webViewPool.getPage(activeSubTabId);
                if (p != null && p.webView != null) {
                    p.webView.reload();
                    Toast.makeText(this, "正在刷新: " + p.getDisplayTitle(), Toast.LENGTH_SHORT).show();
                }
            } else {
                Toast.makeText(this, "暂无活动的标签页面", Toast.LENGTH_SHORT).show();
            }
        });
    }

    public void saveTabAuthorization(WebViewPool.ManagedPage page) {
        saveTabAuthorization(page, false);
    }

    public void saveTabAuthorization(WebViewPool.ManagedPage page, boolean manual) {
        saveTabAuthorization(page, manual, false);
    }

    public void saveTabAuthorization(WebViewPool.ManagedPage page, boolean manual, boolean forceSync) {
        if (page == null) return;
        runOnUiThread(() -> {
            try {
                if (!manual && !forceSync && page.hasPushedAuthUpdate) {
                    return;
                }
                String currentUrl = (page.webView != null && page.webView.getUrl() != null) ? page.webView.getUrl() : page.url;
                if ("platform".equals(page.authType) && !"website".equals(page.platform)) {
                    handlePlatformAuthSave(page, currentUrl, manual);
                    return;
                }
                android.webkit.CookieManager cm = webViewPool.getCookieManager(page.profileName);
                List<String> origins = CookieHelper.resolveRelatedOrigins(currentUrl, null);
                org.json.JSONArray cookiesArr = CookieHelper.captureAuthorizationCookies(this, cm, page.profileName, origins, currentUrl);

                Runnable dispatchPayload = () -> {
                    try {
                        if (cookiesArr.length() == 0 && !manual) return;
                        final org.json.JSONObject[] storageHolder = new org.json.JSONObject[]{new org.json.JSONObject()};
                        Runnable emit = () -> {
                            try {
                                String targetAccountId = !TextUtils.isEmpty(page.websiteAccountId) ? page.websiteAccountId : page.accountId;
                                org.json.JSONObject payload = new org.json.JSONObject();
                                payload.put("type", "custom".equals(page.authType) || "website".equals(page.platform) ? "custom" : "platform");
                                payload.put("manual", manual);
                                payload.put("websiteAccountId", targetAccountId);
                                payload.put("accountId", targetAccountId);
                                payload.put("tabId", page.pageId);
                                payload.put("name", !TextUtils.isEmpty(page.customName) ? page.customName : page.accountName);
                                payload.put("url", currentUrl);
                                payload.put("cookies", cookiesArr);
                                payload.put("storage", storageHolder[0]);
                                payload.put("timestamp", System.currentTimeMillis());

                                if (bridgeEngine != null) {
                                    bridgeEngine.broadcastEvent("authorization:saved", payload);
                                }
                                page.hasPushedAuthUpdate = true;
                                CookieHelper.bumpLocalSessionVersion(MainActivity.this, page.profileName);
                                if (manual) {
                                    android.widget.Toast.makeText(this, "网站登录信息已保存并同步！", android.widget.Toast.LENGTH_SHORT).show();
                                }
                            } catch (Exception e) {
                                Log.e("MainActivity", "组装网站授权结果异常: " + e.getMessage(), e);
                            }
                        };
                        if (page.webView != null) {
                            SessionPlugin.captureStorage(page.webView, origins, storageObj -> {
                                if (storageObj != null) storageHolder[0] = storageObj;
                                emit.run();
                            });
                        } else {
                            emit.run();
                        }
                    } catch (Exception e) {
                        Log.e("MainActivity", "保存标签授权凭据异常: " + e.getMessage(), e);
                    }
                };
                dispatchPayload.run();
            } catch (Exception e) {
                Log.e("MainActivity", "保存标签授权凭据异常: " + e.getMessage(), e);
            }
        });
    }

    private void handlePlatformAuthSave(WebViewPool.ManagedPage page, String currentUrl, boolean manual) {
        try {
            String platformKey = page.platform;
            if (TextUtils.isEmpty(platformKey) && page.authConfig != null) {
                platformKey = page.authConfig.optString("platformKey", page.authConfig.optString("platform", ""));
            }
            if (TextUtils.isEmpty(platformKey)) {
                platformKey = "kuaishou";
            }
            platformKey = platformKey.trim().toLowerCase();

            String taskId = "";
            String envId = "";
            String expectedUserId = "";
            if (page.authConfig != null) {
                taskId = page.authConfig.optString("id", page.authConfig.optString("taskId", ""));
                envId = page.authConfig.optString("environmentId", "");
                expectedUserId = page.authConfig.optString("expectedUserId", "");
            }
            if (TextUtils.isEmpty(taskId) && page.profileName != null && page.profileName.startsWith("auth_")) {
                taskId = page.profileName.substring("auth_".length());
            }
            if (TextUtils.isEmpty(taskId)) {
                taskId = "auth_" + System.currentTimeMillis();
            }

            final String finalTaskId = taskId;
            final String finalPlatformKey = platformKey;
            final String finalEnvId = envId;
            final String finalExpectedUserId = expectedUserId;

            com.example.cookiebrowser.core.PlatformCatalog.Entry entry =
                    com.example.cookiebrowser.core.PlatformCatalog.get(platformKey);

            List<String> origins = new ArrayList<>();
            if (entry != null && entry.origins != null) {
                origins.addAll(entry.origins);
            }
            if (origins.isEmpty() && !TextUtils.isEmpty(currentUrl)) {
                try {
                    java.net.URI u = java.net.URI.create(currentUrl);
                    origins.add(u.getScheme() + "://" + u.getHost());
                } catch (Exception ignored) {}
            }

            android.webkit.CookieManager cm = webViewPool.getCookieManager(page.profileName);
            org.json.JSONArray cookiesArr = CookieHelper.captureAuthorizationCookies(this, cm, page.profileName, origins, currentUrl);

            if (page.webView != null) {
                // 仅提取页面的 localStorage，不硬编码任何平台的 DOM 选择器
                SessionPlugin.captureStorage(page.webView, origins, storageObj -> {

                    // 委托 media-platform (内置 Node.js 运行时能力包) 统一完成平台授权判定与真实身份提取，严禁在 Java 原生层越权
                    org.json.JSONObject rpcParams = new org.json.JSONObject();
                    try {
                        rpcParams.put("platformKey", finalPlatformKey);
                        if (page.authConfig != null) rpcParams.put("authorizationEntry", page.authConfig.optString("authorizationEntry", ""));
                        rpcParams.put("cookies", cookiesArr);
                        rpcParams.put("storage", storageObj);
                        if (!TextUtils.isEmpty(currentUrl)) {
                            rpcParams.put("url", currentUrl);
                        }
                    } catch (Exception ignored) {}

                    com.example.cookiebrowser.core.NodeRuntimeManager.getInstance().invokeRpc("getAccountInfo", rpcParams, new com.example.cookiebrowser.core.NodeRuntimeManager.NodeRpcCallback() {
                        @Override
                        public void onSuccess(org.json.JSONObject rpcResult) {
                            boolean ok = rpcResult != null && rpcResult.optBoolean("ok", false);
                            org.json.JSONObject identityData = ok ? rpcResult.optJSONObject("identity") : null;
                            String uid = identityData != null ? identityData.optString("platformUserId", "") : "";
                            String nickName = identityData != null ? identityData.optString("name", "") : "";
                            String avatarUrl = identityData != null ? identityData.optString("avatar", "") : "";

                            runOnUiThread(() -> {
                                // 由能力包返回后续授权地址，原生层只负责在同一隔离窗口执行导航。
                                String nextUrl = rpcResult != null ? rpcResult.optString("navigateTo", "") : "";
                                if (!TextUtils.isEmpty(nextUrl) && entry != null && page.webView != null) {
                                    try {
                                        java.net.URI target = java.net.URI.create(nextUrl);
                                        String targetOrigin = target.getScheme() + "://" + target.getHost();
                                        if (entry.origins.contains(targetOrigin)) page.webView.loadUrl(nextUrl);
                                    } catch (IllegalArgumentException ignored) {}
                                    return;
                                }
                                // 强阻断红线：未取得平台官方真实身份标识，坚决按授权未完成阻断，绝不伪造假数据
                                if (TextUtils.isEmpty(uid)) {
                                    String errMsg = rpcResult != null ? rpcResult.optString("error", "") : "";
                                    Log.w("MainActivity", "平台授权未完成：未从 media-platform 取得平台真实用户ID [" + finalPlatformKey + "], 原因: " + errMsg);
                                    if (manual) {
                                        android.widget.Toast.makeText(MainActivity.this, "未能获取到" + com.example.cookiebrowser.core.PlatformCatalog.getName(finalPlatformKey) + "登录身份，请确认是否已完成扫码登录。", android.widget.Toast.LENGTH_LONG).show();
                                    }
                                    return;
                                }

                                // 身份防串号校验：若原账号指定了期望 UID，且提取到的真实 UID 与期望 UID 不一致，坚决阻断
                                if (!TextUtils.isEmpty(finalExpectedUserId) && !finalExpectedUserId.equalsIgnoreCase(uid)) {
                                    Log.w("MainActivity", "账号身份不匹配，原账号UID: " + finalExpectedUserId + ", 提取真实UID: " + uid + "，放弃同步以防串号");
                                    if (manual) {
                                        android.widget.Toast.makeText(MainActivity.this, "当前登录账号与原账号不一致，请使用原账号重新授权。", android.widget.Toast.LENGTH_LONG).show();
                                    }
                                    return;
                                }

                                try {
                                    org.json.JSONObject identity = new org.json.JSONObject();
                                    identity.put("platformUserId", uid);
                                    identity.put("name", !TextUtils.isEmpty(nickName) ? nickName : uid);
                                    identity.put("avatar", avatarUrl);

                                    org.json.JSONObject platformObj = new org.json.JSONObject();
                                    platformObj.put("key", finalPlatformKey);
                                    platformObj.put("url", entry != null ? entry.url : currentUrl);
                                    org.json.JSONArray originsArr = new org.json.JSONArray();
                                    for (String o : origins) originsArr.put(o);
                                    platformObj.put("origins", originsArr);

                                    org.json.JSONObject resultData = new org.json.JSONObject();
                                    resultData.put("operationId", finalTaskId);
                                    resultData.put("outcome", "valid");
                                    resultData.put("platform", platformObj);
                                    resultData.put("identity", identity);
                                    resultData.put("packageVersion", rpcResult.optString("packageVersion"));
                                    resultData.put("cookies", cookiesArr);
                                    resultData.put("storage", storageObj);

                                    String targetAccountId = !TextUtils.isEmpty(page.accountId) ? page.accountId : (page.authConfig != null ? page.authConfig.optString("accountId", "") : "");

                                    // 向 SaaS 主控制台广播 authorization:saved
                                    org.json.JSONObject authSavedPayload = new org.json.JSONObject();
                                    authSavedPayload.put("type", "platform");
                                    authSavedPayload.put("manual", manual);
                                    authSavedPayload.put("tabId", page.pageId);
                                    authSavedPayload.put("accountId", targetAccountId);
                                    authSavedPayload.put("name", identity.optString("name"));
                                    authSavedPayload.put("platformKey", finalPlatformKey);
                                    authSavedPayload.put("url", currentUrl);
                                    authSavedPayload.put("identity", identity);
                                    authSavedPayload.put("cookies", cookiesArr);
                                    authSavedPayload.put("storage", storageObj);
                                    authSavedPayload.put("timestamp", System.currentTimeMillis());

                                    if (bridgeEngine != null) {
                                        bridgeEngine.broadcastEvent("authorization:saved", authSavedPayload);
                                        Log.i("MainActivity", "Successfully broadcasted authorization:saved via media-platform for platform: " + finalPlatformKey + ", UID: " + uid);
                                    }
                                    page.hasPushedAuthUpdate = true;

                                    if (mainPlatformPlugin != null && mainPlatformPlugin.hasPendingTask(finalTaskId)) {
                                        mainPlatformPlugin.completePlatformTask(finalTaskId, resultData, page.pageId, finalEnvId);
                                        android.widget.Toast.makeText(MainActivity.this, "平台授权已完成，正在保存并同步账号…", android.widget.Toast.LENGTH_SHORT).show();
                                    } else if (manual) {
                                        android.widget.Toast.makeText(MainActivity.this, "账号信息已保存并同步！", android.widget.Toast.LENGTH_SHORT).show();
                                    }
                                } catch (Exception e) {
                                    Log.e("MainActivity", "构造平台授权结果失败: " + e.getMessage(), e);
                                }
                            });
                        }

                        @Override
                        public void onError(String error) {
                            Log.e("MainActivity", "调用 media-platform getAccountInfo 异常: " + error);
                            runOnUiThread(() -> {
                                if (manual) {
                                    android.widget.Toast.makeText(MainActivity.this, "未能获取到登录身份：" + error, android.widget.Toast.LENGTH_SHORT).show();
                                }
                            });
                        }
                    });
                });
            }
        } catch (Exception e) {
            Log.e("MainActivity", "handlePlatformAuthSave error: " + e.getMessage(), e);
        }
    }

    public void closeSubTab(String pageId) {
        if (pageId == null || "main".equalsIgnoreCase(pageId)) return;
        runOnUiThread(() -> {
            boolean wasActive = pageId.equals(activeSubTabId);

            // 安全防护：在销毁前，先从活动 Tab 容器中解绑该 WebView，防止 View 树引用与非法状态
            WebViewPool.ManagedPage closingPage = webViewPool.getPage(pageId);
            if (closingPage != null && ("custom".equals(closingPage.authType) || "website".equals(closingPage.platform))
                    && (!TextUtils.isEmpty(closingPage.websiteAccountId) || !TextUtils.isEmpty(closingPage.accountId))) {
                saveTabAuthorization(closingPage, false, true);
            }
            if (closingPage != null && closingPage.webView != null) {
                if (containerActiveTabWebview != null) {
                    containerActiveTabWebview.removeView(closingPage.webView);
                }
                android.view.ViewParent p = closingPage.webView.getParent();
                if (p instanceof ViewGroup) {
                    ((ViewGroup) p).removeView(closingPage.webView);
                }
            }

            webViewPool.destroyPage(pageId);
            updateTabsBadge();

            List<WebViewPool.ManagedPage> remaining = new ArrayList<>();
            for (WebViewPool.ManagedPage p : webViewPool.getAllPages()) {
                if (!"main".equals(p.pageId) && !p.isBackgroundHidden) remaining.add(p);
            }

            if (remaining.isEmpty()) {
                activeSubTabId = null;
                if (containerActiveTabWebview != null) {
                    containerActiveTabWebview.removeAllViews();
                }
                if (layoutWorkspaceEmptyTabs != null) {
                    layoutWorkspaceEmptyTabs.setVisibility(View.VISIBLE);
                }
                renderWorkspaceTabs();
            } else {
                if (wasActive) {
                    activeSubTabId = remaining.get(remaining.size() - 1).pageId;
                    mountActiveTabWebView(webViewPool.getPage(activeSubTabId));
                }
                renderWorkspaceTabs();
            }
        });
    }

    public void clearAllSubTabs() {
        runOnUiThread(() -> {
            if (activeSubTabId != null) {
                if (containerActiveTabWebview != null) containerActiveTabWebview.removeAllViews();
                activeSubTabId = null;
            }

            List<WebViewPool.ManagedPage> allPages = new ArrayList<>(webViewPool.getAllPages());
            for (WebViewPool.ManagedPage p : allPages) {
                if (!"main".equals(p.pageId)) {
                    webViewPool.destroyPage(p.pageId);
                }
            }

            updateTabsBadge();
            renderWorkspaceTabs();
            Toast.makeText(MainActivity.this, "已关闭所有标签页面", Toast.LENGTH_SHORT).show();
        });
    }

    /**
     * 静默关闭所有已打开的子标签页（单标签安全模式专用，不弹出 Toast）
     */
    public void closeAllSubTabsSilently() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread(this::closeAllSubTabsSilently);
            return;
        }
        if (activeSubTabId != null) {
            if (containerActiveTabWebview != null) {
                containerActiveTabWebview.removeAllViews();
            }
            activeSubTabId = null;
        }

        List<WebViewPool.ManagedPage> allPages = new ArrayList<>(webViewPool.getAllPages());
        for (WebViewPool.ManagedPage p : allPages) {
            if (!"main".equals(p.pageId)) {
                webViewPool.destroyPage(p.pageId);
            }
        }

        updateTabsBadge();
        renderWorkspaceTabs();
    }

    public int getSubTabCount() {
        int count = 0;
        for (WebViewPool.ManagedPage p : webViewPool.getAllPages()) {
            if (!"main".equals(p.pageId) && !p.isBackgroundHidden) {
                count++;
            }
        }
        return count;
    }

    public void updateTabsBadge() {
        runOnUiThread(() -> {
            int count = getSubTabCount();
            if (count > 0) {
                tvTabsBadge.setText(String.valueOf(count));
                tvTabsBadge.setVisibility(View.VISIBLE);
            } else {
                tvTabsBadge.setVisibility(View.GONE);
            }
        });
    }

    public void notifyTabsChanged() {
        runOnUiThread(() -> {
            updateTabsBadge();
            if (currentBottomTabIndex == 2) {
                renderWorkspaceTabs();
            }
        });
    }

    public WebView getActiveWebView() {
        if (currentBottomTabIndex == 2 && activeSubTabId != null && webViewPool != null) {
            WebViewPool.ManagedPage subPage = webViewPool.getPage(activeSubTabId);
            if (subPage != null && subPage.webView != null) {
                return subPage.webView;
            }
        }
        WebViewPool.ManagedPage activePage = webViewPool != null ? webViewPool.getActiveForegroundPage() : null;
        return activePage != null && activePage.webView != null ? activePage.webView : webView;
    }

    public String getActiveSubTabId() {
        return activeSubTabId;
    }

    private void navigateFromInput() {
        if (etUrl == null) return;
        String input = etUrl.getText().toString().trim();
        if (TextUtils.isEmpty(input)) return;

        hideKeyboard(etUrl);

        if (!input.startsWith("http://") && !input.startsWith("https://") && !input.startsWith("file://") && !input.startsWith("local://")) {
            input = "https://" + input;
        }
        loadUrl(input);
    }

    public void loadUrl(String url) {
        if (url == null) return;
        String resolvedUrl = WebViewPool.resolveLocalUrl(url);
        if (etUrl != null) {
            etUrl.setText(url);
        }
        WebView active = getActiveWebView();
        if (active != null) {
            active.loadUrl(resolvedUrl);
        }
    }

    public void setDebugToolbarVisible(boolean visible) {
        if (layoutTopBar != null) layoutTopBar.setVisibility(visible ? View.VISIBLE : View.GONE);
        // 底部三大导航 (首页/云授权/标签) 为核心常驻原生底栏，始终保持显示
        if (layoutBottomBar != null) layoutBottomBar.setVisibility(View.VISIBLE);
    }

    public void applyStatusBarSettings(String colorHex, boolean darkIcons, boolean immersive) {
        try {
            Window window = getWindow();
            if (window == null) return;

            WindowCompat.setDecorFitsSystemWindows(window, !immersive);

            if (colorHex != null && !colorHex.trim().isEmpty()) {
                window.setStatusBarColor(Color.parseColor(colorHex.trim()));
            }

            WindowInsetsControllerCompat insetsController = WindowCompat.getInsetsController(window, window.getDecorView());
            if (insetsController != null) {
                insetsController.setAppearanceLightStatusBars(darkIcons);
            }
        } catch (Exception ignored) {}
    }

    public void setFullscreenMode(boolean fullscreen) {
        try {
            Window window = getWindow();
            if (window == null) return;
            WindowInsetsControllerCompat insetsController = WindowCompat.getInsetsController(window, window.getDecorView());
            if (insetsController != null) {
                if (fullscreen) {
                    insetsController.hide(WindowInsetsCompat.Type.systemBars());
                    insetsController.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                } else {
                    insetsController.show(WindowInsetsCompat.Type.systemBars());
                }
            }
        } catch (Exception ignored) {}
    }

    // ==========================================
    // 动态原生 TabBar 核心实现 (核心要求 1)
    // ==========================================

    public void setTabBarItems(JSONArray items, JSONObject options) {
        if (layoutNativeTabBar == null) return;
        layoutNativeTabBar.removeAllViews();
        tabBarItemModels.clear();

        if (options != null) {
            tabBarBgColor = options.optString("backgroundColor", "#FFFFFF");
            tabBarTextColor = options.optString("color", "#64748B");
            tabBarSelectedColor = options.optString("selectedColor", "#4F46E5");
            currentSelectedTabId = options.optString("selectedId", "");
            if (options.has("visible")) {
                setTabBarVisible(options.optBoolean("visible", true));
            }
        }
        try {
            layoutNativeTabBar.setBackgroundColor(Color.parseColor(tabBarBgColor));
        } catch (Exception ignored) {}

        for (int i = 0; i < items.length(); i++) {
            JSONObject obj = items.optJSONObject(i);
            if (obj == null) continue;

            final int index = i;
            final TabBarItemModel model = new TabBarItemModel();
            model.id = obj.optString("id", "tab_" + i);
            model.title = obj.optString("title", "");
            model.icon = obj.optString("icon", "");
            model.selectedIcon = obj.optString("selectedIcon", "");
            model.badge = obj.optString("badge", "");

            if (TextUtils.isEmpty(currentSelectedTabId) && i == 0) {
                currentSelectedTabId = model.id;
            }

            LinearLayout itemLayout = new LinearLayout(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.0f);
            itemLayout.setLayoutParams(lp);
            itemLayout.setOrientation(LinearLayout.VERTICAL);
            itemLayout.setGravity(Gravity.CENTER);
            itemLayout.setClickable(true);
            itemLayout.setFocusable(true);

            int[] attrs = new int[]{android.R.attr.selectableItemBackground};
            android.content.res.TypedArray ta = obtainStyledAttributes(attrs);
            itemLayout.setBackground(ta.getDrawable(0));
            ta.recycle();

            RelativeLayout iconArea = new RelativeLayout(this);
            RelativeLayout.LayoutParams areaLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            iconArea.setLayoutParams(areaLp);

            ImageView iv = new ImageView(this);
            int iconPx = (int) (22 * getResources().getDisplayMetrics().density);
            RelativeLayout.LayoutParams ivLp = new RelativeLayout.LayoutParams(iconPx, iconPx);
            iv.setId(View.generateViewId());
            iv.setLayoutParams(ivLp);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            model.ivIcon = iv;

            bindTabIcon(model, model.id.equals(currentSelectedTabId));
            iconArea.addView(iv);

            TextView badgeTv = new TextView(this);
            RelativeLayout.LayoutParams badgeLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            badgeLp.addRule(RelativeLayout.ALIGN_TOP, iv.getId());
            badgeLp.addRule(RelativeLayout.ALIGN_RIGHT, iv.getId());
            badgeLp.setMargins((int) (10 * getResources().getDisplayMetrics().density), 0, 0, 0);
            badgeTv.setLayoutParams(badgeLp);
            badgeTv.setBackgroundResource(R.drawable.bg_tab_badge);
            badgeTv.setTextColor(Color.WHITE);
            badgeTv.setTextSize(9);
            badgeTv.setText(model.badge);
            badgeTv.setVisibility(!TextUtils.isEmpty(model.badge) ? View.VISIBLE : View.GONE);
            model.tvBadge = badgeTv;
            iconArea.addView(badgeTv);

            itemLayout.addView(iconArea);

            TextView tv = new TextView(this);
            LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tvLp.topMargin = (int) (2 * getResources().getDisplayMetrics().density);
            tv.setLayoutParams(tvLp);
            tv.setText(model.title);
            tv.setTextSize(10);
            model.tvTitle = tv;
            itemLayout.addView(tv);

            model.container = itemLayout;
            tabBarItemModels.add(model);

            itemLayout.setOnClickListener(v -> {
                currentSelectedTabId = model.id;
                currentSelectedTabIndex = index;
                updateTabBarSelection();

                try {
                    JSONObject evtData = new JSONObject();
                    evtData.put("id", model.id);
                    evtData.put("index", index);
                    evtData.put("title", model.title);
                    sendEventToActiveWebView("tabBar:click", evtData);
                } catch (Exception ignored) {}
            });

            layoutNativeTabBar.addView(itemLayout);
        }

        updateTabBarSelection();
    }

    private void bindTabIcon(TabBarItemModel model, boolean isSelected) {
        if (model.ivIcon == null) return;
        String iconName = isSelected && !TextUtils.isEmpty(model.selectedIcon) ? model.selectedIcon : model.icon;
        int tintColor;
        try {
            tintColor = Color.parseColor(isSelected ? tabBarSelectedColor : tabBarTextColor);
        } catch (Exception e) {
            tintColor = isSelected ? Color.parseColor("#4F46E5") : Color.parseColor("#64748B");
        }

        if (TextUtils.isEmpty(iconName)) {
            model.ivIcon.setImageResource(R.drawable.ic_tab_home);
            model.ivIcon.setColorFilter(tintColor);
            return;
        }

        if (iconName.startsWith("data:image/")) {
            try {
                int commaIdx = iconName.indexOf(",");
                String base64Str = commaIdx >= 0 ? iconName.substring(commaIdx + 1) : iconName;
                byte[] bytes = Base64.decode(base64Str, Base64.DEFAULT);
                Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                model.ivIcon.setImageBitmap(bmp);
                model.ivIcon.clearColorFilter();
                return;
            } catch (Exception ignored) {}
        }

        if (iconName.startsWith("http://") || iconName.startsWith("https://")) {
            loadRemoteTabIcon(model.ivIcon, iconName);
            return;
        }

        int resId = getBuiltinTabIconRes(iconName.toLowerCase());
        model.ivIcon.setImageResource(resId);
        model.ivIcon.setColorFilter(tintColor);
    }

    private void loadRemoteTabIcon(ImageView iv, String urlStr) {
        java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
            try {
                java.net.URL url = new java.net.URL(urlStr);
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.connect();
                InputStream is = conn.getInputStream();
                Bitmap bmp = BitmapFactory.decodeStream(is);
                is.close();
                conn.disconnect();
                if (bmp != null) {
                    runOnUiThread(() -> {
                        iv.setImageBitmap(bmp);
                        iv.clearColorFilter();
                    });
                }
            } catch (Exception ignored) {}
        });
    }

    private int getBuiltinTabIconRes(String name) {
        switch (name) {
            case "home": return R.drawable.ic_tab_home;
            case "search": return R.drawable.ic_tab_search;
            case "grid":
            case "category": return R.drawable.ic_tab_grid;
            case "user":
            case "profile":
            case "my": return R.drawable.ic_tab_user;
            case "settings": return R.drawable.ic_tab_settings;
            case "cart": return R.drawable.ic_tab_cart;
            case "bell":
            case "notice": return R.drawable.ic_tab_bell;
            case "cookie": return R.drawable.ic_cookie;
            case "bug":
            case "debug": return R.drawable.ic_bug;
            case "terminal":
            case "console": return R.drawable.ic_terminal;
            case "refresh": return R.drawable.ic_refresh;
            case "back": return R.drawable.ic_arrow_back;
            case "forward": return R.drawable.ic_arrow_forward;
            case "lock":
            case "shield": return R.drawable.ic_shield_check;
            default: return R.drawable.ic_tab_home;
        }
    }

    private void updateTabBarSelection() {
        for (int i = 0; i < tabBarItemModels.size(); i++) {
            TabBarItemModel m = tabBarItemModels.get(i);
            boolean isSelected = m.id.equals(currentSelectedTabId) || (currentSelectedTabId.isEmpty() && i == currentSelectedTabIndex);
            bindTabIcon(m, isSelected);
            if (m.tvTitle != null) {
                try {
                    m.tvTitle.setTextColor(Color.parseColor(isSelected ? tabBarSelectedColor : tabBarTextColor));
                } catch (Exception ignored) {}
            }
        }
    }

    public void setTabBarVisible(boolean visible) {
        if (layoutNativeTabBar != null) {
            layoutNativeTabBar.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    public boolean toggleTabBarVisible() {
        boolean now = layoutNativeTabBar != null && layoutNativeTabBar.getVisibility() == View.VISIBLE;
        setTabBarVisible(!now);
        return !now;
    }

    public boolean setTabBarSelected(String id, int index) {
        if (!TextUtils.isEmpty(id)) {
            currentSelectedTabId = id;
        } else if (index >= 0 && index < tabBarItemModels.size()) {
            currentSelectedTabIndex = index;
            currentSelectedTabId = tabBarItemModels.get(index).id;
        } else {
            return false;
        }
        updateTabBarSelection();
        return true;
    }

    public boolean setTabBarBadge(String id, int index, String badge) {
        for (int i = 0; i < tabBarItemModels.size(); i++) {
            TabBarItemModel m = tabBarItemModels.get(i);
            if ((!TextUtils.isEmpty(id) && id.equals(m.id)) || (i == index)) {
                m.badge = badge;
                if (m.tvBadge != null) {
                    m.tvBadge.setText(badge);
                    m.tvBadge.setVisibility(!TextUtils.isEmpty(badge) ? View.VISIBLE : View.GONE);
                }
                return true;
            }
        }
        return false;
    }

    public JSONObject getTabBarState() {
        JSONObject state = new JSONObject();
        try {
            state.put("visible", layoutNativeTabBar != null && layoutNativeTabBar.getVisibility() == View.VISIBLE);
            state.put("selectedId", currentSelectedTabId);
            state.put("selectedIndex", currentSelectedTabIndex);
            JSONArray itemsArr = new JSONArray();
            for (TabBarItemModel m : tabBarItemModels) {
                JSONObject itemObj = new JSONObject();
                itemObj.put("id", m.id);
                itemObj.put("title", m.title);
                itemObj.put("icon", m.icon);
                itemObj.put("selectedIcon", m.selectedIcon);
                itemObj.put("badge", m.badge);
                itemsArr.put(itemObj);
            }
            state.put("items", itemsArr);
        } catch (Exception ignored) {}
        return state;
    }

    // ==========================================
    // 框架调试界面与 DevTools 控制 (核心要求 2)
    // ==========================================

    public void showFrameworkDebugDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (frameworkDebugDialog != null && frameworkDebugDialog.isShowing()) {
            return;
        }

        frameworkDebugDialog = new Dialog(this);
        frameworkDebugDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        frameworkDebugDialog.setContentView(R.layout.dialog_framework_debug);

        Window window = frameworkDebugDialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.BOTTOM);
        }

        WebView active = getActiveWebView();
        String activeUrl = active != null ? active.getUrl() : "无";

        TextView tvUrl = frameworkDebugDialog.findViewById(R.id.tv_debug_active_url);
        if (tvUrl != null) {
            tvUrl.setText("活跃页面: " + (activeUrl != null ? activeUrl : ""));
        }

        TextView tvRuntime = frameworkDebugDialog.findViewById(R.id.tv_debug_runtime_info);
        if (tvRuntime != null) {
            long freeMb = Runtime.getRuntime().freeMemory() / (1024 * 1024);
            long totalMb = Runtime.getRuntime().totalMemory() / (1024 * 1024);
            tvRuntime.setText(String.format("平台: Android (API %d) | PID: %d | 堆内存: %dMB / %dMB",
                    Build.VERSION.SDK_INT, android.os.Process.myPid(), (totalMb - freeMb), totalMb));
        }

        TextView tvPages = frameworkDebugDialog.findViewById(R.id.tv_debug_pages_info);
        if (tvPages != null && webViewPool != null) {
            tvPages.setText(String.format("页面池: %d 个前台页面 | %d 个后台运行页面",
                    1, webViewPool.getHeadlessPageCount()));
        }

        ImageView ivClose = frameworkDebugDialog.findViewById(R.id.iv_close_debug_dialog);
        if (ivClose != null) {
            ivClose.setOnClickListener(v -> frameworkDebugDialog.dismiss());
        }

        Button btnOpenDevTools = frameworkDebugDialog.findViewById(R.id.btn_open_webview_devtools);
        if (btnOpenDevTools != null) {
            btnOpenDevTools.setOnClickListener(v -> {
                openDevToolsForActiveWebView();
                Toast.makeText(MainActivity.this, "已为当前 WebView 打开 DevTools", Toast.LENGTH_SHORT).show();
                frameworkDebugDialog.dismiss();
            });
        }

        Button btnCloseDevTools = frameworkDebugDialog.findViewById(R.id.btn_close_webview_devtools);
        if (btnCloseDevTools != null) {
            btnCloseDevTools.setOnClickListener(v -> {
                closeDevToolsForActiveWebView();
                Toast.makeText(MainActivity.this, "已关闭 DevTools", Toast.LENGTH_SHORT).show();
            });
        }

        Button btnCookieHub = frameworkDebugDialog.findViewById(R.id.btn_debug_cookie_hub);
        if (btnCookieHub != null) {
            btnCookieHub.setOnClickListener(v -> {
                frameworkDebugDialog.dismiss();
                showCookieHubDialog();
            });
        }

        Button btnPageManager = frameworkDebugDialog.findViewById(R.id.btn_debug_page_manager);
        if (btnPageManager != null) {
            btnPageManager.setOnClickListener(v -> {
                frameworkDebugDialog.dismiss();
                showPageManagerDialog();
            });
        }

        Button btnWhitelist = frameworkDebugDialog.findViewById(R.id.btn_debug_whitelist);
        if (btnWhitelist != null) {
            btnWhitelist.setOnClickListener(v -> {
                frameworkDebugDialog.dismiss();
                showSecurityWhitelistDialog();
            });
        }

        Button btnToggleTop = frameworkDebugDialog.findViewById(R.id.btn_debug_toggle_topbar);
        if (btnToggleTop != null) {
            btnToggleTop.setOnClickListener(v -> {
                boolean cur = layoutTopBar != null && layoutTopBar.getVisibility() == View.VISIBLE;
                if (layoutTopBar != null) layoutTopBar.setVisibility(cur ? View.GONE : View.VISIBLE);
            });
        }

        Button btnToggleTab = frameworkDebugDialog.findViewById(R.id.btn_debug_toggle_tabbar);
        if (btnToggleTab != null) {
            btnToggleTab.setOnClickListener(v -> toggleTabBarVisible());
        }

        Button btnReload = frameworkDebugDialog.findViewById(R.id.btn_debug_hard_reload);
        if (btnReload != null) {
            btnReload.setOnClickListener(v -> {
                if (active != null) {
                    active.clearCache(true);
                    active.reload();
                }
                frameworkDebugDialog.dismiss();
            });
        }

        frameworkDebugDialog.show();
    }

    public void dismissFrameworkDebugDialog() {
        if (frameworkDebugDialog != null && frameworkDebugDialog.isShowing()) {
            frameworkDebugDialog.dismiss();
        }
    }

    public boolean toggleFrameworkDebugDialog() {
        if (frameworkDebugDialog != null && frameworkDebugDialog.isShowing()) {
            frameworkDebugDialog.dismiss();
            return false;
        } else {
            showFrameworkDebugDialog();
            return true;
        }
    }

    public void setFloatingDebugButtonVisible(boolean visible) {
        if (btnFloatingDebug != null) {
            btnFloatingDebug.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    private synchronized String getErudaScript() {
        if (sCachedErudaScript == null) {
            sCachedErudaScript = loadAssetString("eruda.js");
        }
        return sCachedErudaScript;
    }

    public JSONObject openDevToolsForPage(String pageId) {
        WebView target = null;
        if (pageId != null && !pageId.isEmpty() && webViewPool != null) {
            WebViewPool.ManagedPage p = webViewPool.getPage(pageId);
            if (p != null && p.webView != null) {
                target = p.webView;
            }
        }
        if (target == null) {
            target = getActiveWebView();
        }
        return openDevToolsForWebView(target);
    }

    public JSONObject toggleDevToolsForPage(String pageId) {
        WebView target = null;
        if (pageId != null && !pageId.isEmpty() && webViewPool != null) {
            WebViewPool.ManagedPage p = webViewPool.getPage(pageId);
            if (p != null && p.webView != null) {
                target = p.webView;
            }
        }
        if (target == null) {
            target = getActiveWebView();
        }
        return toggleDevToolsForWebView(target);
    }

    public JSONObject openDevToolsForActiveWebView() {
        return openDevToolsForWebView(getActiveWebView());
    }

    public JSONObject closeDevToolsForActiveWebView() {
        return closeDevToolsForWebView(getActiveWebView());
    }

    public JSONObject toggleDevToolsForActiveWebView() {
        return toggleDevToolsForWebView(getActiveWebView());
    }

    public JSONObject openDevToolsForWebView(WebView active) {
        JSONObject res = new JSONObject();
        try {
            if (active == null) {
                res.put("success", false);
                res.put("message", "No active WebView found");
                return res;
            }

            // 1. 确保 Chromium 远程调试开启
            WebView.setWebContentsDebuggingEnabled(true);

            // 2. 注入并呼出 Eruda DevTools 控制台
            String erudaScript = getErudaScript();
            if (erudaScript != null && !erudaScript.isEmpty()) {
                String js = "(function(){\n" +
                    "  if(window.eruda){\n" +
                    "    if(!window.eruda._isInit){ window.eruda.init(); }\n" +
                    "    window.eruda.show();\n" +
                    "  } else {\n" +
                    "    try {\n" +
                    "      " + erudaScript + "\n" +
                    "      if(window.eruda){ window.eruda.init(); window.eruda.show(); }\n" +
                    "    } catch(e){\n" +
                    "      console.error('[DevTools] Eruda init failed:', e);\n" +
                    "    }\n" +
                    "  }\n" +
                    "})();";
                active.post(() -> active.evaluateJavascript(js, null));
            } else {
                String cdnJs = "(function(){\n" +
                    "  if(window.eruda){\n" +
                    "    window.eruda.show();\n" +
                    "  } else {\n" +
                    "    var s = document.createElement('script');\n" +
                    "    s.src = 'https://cdn.jsdelivr.net/npm/eruda';\n" +
                    "    s.onload = function(){ eruda.init(); eruda.show(); };\n" +
                    "    document.body.appendChild(s);\n" +
                    "  }\n" +
                    "})();";
                active.post(() -> active.evaluateJavascript(cdnJs, null));
            }

            res.put("success", true);
            res.put("devtoolsSupported", true);
            res.put("opened", true);
            res.put("activeUrl", active.getUrl());
            res.put("remoteDebugging", true);
            res.put("remotePort", 9222);
        } catch (Exception e) {
            try {
                res.put("success", false);
                res.put("message", e.getMessage());
            } catch (Exception ignored) {}
        }
        return res;
    }

    public JSONObject closeDevToolsForWebView(WebView active) {
        JSONObject res = new JSONObject();
        try {
            if (active != null) {
                String js = "(function(){ if(window.eruda){ window.eruda.hide(); } })();";
                active.post(() -> active.evaluateJavascript(js, null));
            }
            res.put("success", true);
            res.put("opened", false);
        } catch (Exception e) {
            try {
                res.put("success", false);
                res.put("message", e.getMessage());
            } catch (Exception ignored) {}
        }
        return res;
    }

    public JSONObject toggleDevToolsForWebView(WebView active) {
        JSONObject res = new JSONObject();
        try {
            if (active == null) {
                res.put("success", false);
                return res;
            }
            String js = "(function(){\n" +
                "  if(!window.eruda){\n" +
                "    return 'not_loaded';\n" +
                "  }\n" +
                "  if(!window.eruda._isInit){\n" +
                "    window.eruda.init();\n" +
                "    window.eruda.show();\n" +
                "    return 'shown';\n" +
                "  }\n" +
                "  if(window.eruda._devTools && window.eruda._devTools._isShow){\n" +
                "    window.eruda.hide();\n" +
                "    return 'hidden';\n" +
                "  } else {\n" +
                "    window.eruda.show();\n" +
                "    return 'shown';\n" +
                "  }\n" +
                "})();";
            active.post(() -> active.evaluateJavascript(js, (val) -> {
                if ("\"not_loaded\"".equals(val) || "null".equals(val)) {
                    openDevToolsForWebView(active);
                }
            }));
            res.put("success", true);
        } catch (Exception e) {
            try {
                res.put("success", false);
                res.put("message", e.getMessage());
            } catch (Exception ignored) {}
        }
        return res;
    }

    public JSONObject getFrameworkDebugInfo() {
        JSONObject info = new JSONObject();
        try {
            info.put("platform", "android");
            info.put("sdkVersion", Build.VERSION.SDK_INT);
            info.put("pid", android.os.Process.myPid());
            WebView active = getActiveWebView();
            info.put("activeUrl", active != null ? active.getUrl() : "");
            info.put("headlessCount", webViewPool != null ? webViewPool.getHeadlessPageCount() : 0);
            info.put("tabBarVisible", layoutNativeTabBar != null && layoutNativeTabBar.getVisibility() == View.VISIBLE);
            info.put("devtoolsPort", 9222);
        } catch (Exception ignored) {}
        return info;
    }

    public void sendEventToActiveWebView(String eventName, JSONObject data) {
        WebView active = getActiveWebView();
        if (active != null) {
            String jsonStr = data != null ? data.toString() : "{}";
            String eventEnvelope = "{\"event\":\"" + eventName + "\",\"data\":" + jsonStr + "}";
            String js = "window.__onNativeRpcEvent && window.__onNativeRpcEvent(" + eventEnvelope + ");";
            active.post(() -> active.evaluateJavascript(js, null));
        }
    }

    private String loadAssetString(String filename) {
        try (InputStream is = getAssets().open(filename);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int len;
            while ((len = is.read(buffer)) != -1) {
                baos.write(buffer, 0, len);
            }
            return baos.toString("UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    private void hideKeyboard(View view) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && view != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private void updateNavState() {
        WebView active = getActiveWebView();
        boolean canBack = active != null && active.canGoBack();
        boolean canForward = active != null && active.canGoForward();

        if (ivNavBack != null) ivNavBack.setAlpha(canBack ? 1.0f : 0.35f);
        if (ivNavForward != null) ivNavForward.setAlpha(canForward ? 1.0f : 0.35f);
    }

    private void updateCookieBadge() {
        if (tvCookieBadge == null) return;
        WebView active = getActiveWebView();
        String currentUrl = active != null ? active.getUrl() : "";
        if (TextUtils.isEmpty(currentUrl)) {
            tvCookieBadge.setVisibility(View.GONE);
            return;
        }

        WebViewPool.ManagedPage activePage = webViewPool.getActiveForegroundPage();
        CookieManager cm = activePage != null ? webViewPool.getCookieManager(activePage.profileName) : CookieManager.getInstance();
        String cookies = cm.getCookie(currentUrl);
        if (TextUtils.isEmpty(cookies)) {
            tvCookieBadge.setVisibility(View.GONE);
            return;
        }

        String[] pairs = cookies.split(";");
        int count = 0;
        for (String p : pairs) {
            if (!p.trim().isEmpty()) count++;
        }

        if (count > 0) {
            tvCookieBadge.setVisibility(View.VISIBLE);
            tvCookieBadge.setText(String.valueOf(count));
        } else {
            tvCookieBadge.setVisibility(View.GONE);
        }
    }

    private void updatePagesBadge() {
        updateTabsBadge();
    }

    private void updateSecurityIndicator(String url) {
        boolean isHttps = url != null && url.startsWith("https://");
        boolean isCoreWhitelisted = DomainWhitelistManager.getInstance().checkPermission(url, DomainWhitelistManager.TIER_2_CORE);

        if (isCoreWhitelisted) {
            ivSecurityLock.setImageResource(R.drawable.ic_shield_check);
        } else if (isHttps) {
            ivSecurityLock.setImageResource(R.drawable.ic_lock);
        } else {
            ivSecurityLock.setImageResource(R.drawable.ic_lock);
        }
    }

    /**
     * 弹出商业级多页面与后台任务调度中心 (可将后台运行的 WebView 切换到前台显示)
     */
    private void showPageManagerDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_page_manager);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
        }

        TextView tvSubtitle = dialog.findViewById(R.id.tv_page_manager_subtitle);
        TextView tvProfileEngineStatus = dialog.findViewById(R.id.tv_profile_engine_status);
        Button btnCreateSample = dialog.findViewById(R.id.btn_create_sample_headless);
        Button btnCreateProfile = dialog.findViewById(R.id.btn_create_profile_headless);
        Button btnStartDouyinQr = dialog.findViewById(R.id.btn_start_douyin_qr_login);
        LinearLayout layoutPageCards = dialog.findViewById(R.id.layout_page_cards);
        ImageView ivClose = dialog.findViewById(R.id.iv_close_page_manager);

        if (btnStartDouyinQr != null) {
            btnStartDouyinQr.setOnClickListener(v -> {
                dialog.dismiss();
                com.example.cookiebrowser.core.DouyinQrLoginManager.getInstance().start(MainActivity.this, webViewPool);
            });
        }

        boolean multiProfileSupported = WebViewPool.isMultiProfileSupported();
        if (multiProfileSupported) {
            tvProfileEngineStatus.setText("🛡️ Chromium Multi-Profile：原生硬件级物理隔离 (Cookie/缓存独立分区)");
            tvProfileEngineStatus.setTextColor(0xFF15803D);
        } else {
            tvProfileEngineStatus.setText("⚠️ Multi-Profile 模式：当前系统 WebView 不支持硬件隔离，降级为沙箱兼容模式");
            tvProfileEngineStatus.setTextColor(0xFFD97706);
        }

        final Runnable[] renderPagesRef = new Runnable[1];
        renderPagesRef[0] = () -> {
            layoutPageCards.removeAllViews();
            List<WebViewPool.ManagedPage> allPages = webViewPool.getAllPages();
            String activeId = webViewPool.getActiveForegroundPageId();

            int headlessCount = 0;
            for (WebViewPool.ManagedPage p : allPages) {
                if (!p.pageId.equals(activeId)) headlessCount++;
            }
            tvSubtitle.setText("共 " + allPages.size() + " 个活跃页面（1 个前台展示中，" + headlessCount + " 个后台运行中）");

            for (WebViewPool.ManagedPage page : allPages) {
                boolean isCurrent = page.pageId.equals(activeId);
                String url = page.webView != null ? page.webView.getUrl() : "";
                String title = page.webView != null ? page.webView.getTitle() : "";
                boolean isDefaultProfile = "default".equalsIgnoreCase(page.profileName);

                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackgroundResource(R.drawable.bg_card_cookie);
                card.setPadding(24, 18, 24, 18);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, 0, 14);
                card.setLayoutParams(lp);

                // 标题行
                LinearLayout rowTop = new LinearLayout(this);
                rowTop.setOrientation(LinearLayout.HORIZONTAL);
                rowTop.setGravity(Gravity.CENTER_VERTICAL);

                TextView tvTitle = new TextView(this);
                tvTitle.setText(page.pageId.equals("main") ? "主窗口 (Main)" : "任务 [" + page.pageId + "]");
                tvTitle.setTextColor(0xFF0F172A);
                tvTitle.setTextSize(14);
                tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                rowTop.addView(tvTitle, tLp);

                TextView tvStatusTag = new TextView(this);
                if (isCurrent) {
                    tvStatusTag.setText("● 前台展示中");
                    tvStatusTag.setTextColor(0xFF10B981);
                    tvStatusTag.setBackgroundColor(0xFFECFDF5);
                } else {
                    tvStatusTag.setText("● 后台静默运行");
                    tvStatusTag.setTextColor(0xFF6366F1);
                    tvStatusTag.setBackgroundColor(0xFFEEF2FF);
                }
                tvStatusTag.setTextSize(11);
                tvStatusTag.setPadding(12, 4, 12, 4);
                rowTop.addView(tvStatusTag);
                card.addView(rowTop);

                // Profile 数据隔离标识行
                LinearLayout rowProfile = new LinearLayout(this);
                rowProfile.setOrientation(LinearLayout.HORIZONTAL);
                rowProfile.setGravity(Gravity.CENTER_VERTICAL);
                rowProfile.setPadding(0, 4, 0, 2);

                TextView tvProfileTag = new TextView(this);
                if (isDefaultProfile) {
                    tvProfileTag.setText("📦 数据分区: Default (共享会话)");
                    tvProfileTag.setTextColor(0xFF64748B);
                    tvProfileTag.setBackgroundColor(0xFFF1F5F9);
                } else {
                    tvProfileTag.setText("🔒 独立 Profile 沙箱: " + page.profileName + " (Cookie/存储独立隔离)");
                    tvProfileTag.setTextColor(0xFF7C3AED);
                    tvProfileTag.setBackgroundColor(0xFFF5F3FF);
                }
                tvProfileTag.setTextSize(10);
                tvProfileTag.setPadding(10, 3, 10, 3);
                rowProfile.addView(tvProfileTag);
                card.addView(rowProfile);

                // 硬件参数标识行
                LinearLayout rowHardware = new LinearLayout(this);
                rowHardware.setOrientation(LinearLayout.HORIZONTAL);
                rowHardware.setGravity(Gravity.CENTER_VERTICAL);
                rowHardware.setPadding(0, 2, 0, 4);

                TextView tvHwTag = new TextView(this);
                com.example.cookiebrowser.core.HardwareConfig hw = page.hardwareConfig != null ? page.hardwareConfig : new com.example.cookiebrowser.core.HardwareConfig();
                tvHwTag.setText("💻 硬件伪装: " + hw.cpuCores + "核CPU · " + hw.deviceMemory + "G RAM · " + hw.glRenderer);
                tvHwTag.setTextColor(0xFF0284C7);
                tvHwTag.setBackgroundColor(0xFFF0F9FF);
                tvHwTag.setTextSize(10);
                tvHwTag.setPadding(10, 3, 10, 3);
                rowHardware.addView(tvHwTag);
                card.addView(rowHardware);

                // URL 行
                TextView tvUrl = new TextView(this);
                tvUrl.setText("URL: " + (TextUtils.isEmpty(url) ? "about:blank" : url));
                tvUrl.setTextColor(0xFF64748B);
                tvUrl.setTextSize(12);
                tvUrl.setMaxLines(1);
                tvUrl.setEllipsize(TextUtils.TruncateAt.END);
                tvUrl.setPadding(0, 4, 0, 10);
                card.addView(tvUrl);

                // 动作按钮栏
                LinearLayout rowActions = new LinearLayout(this);
                rowActions.setOrientation(LinearLayout.HORIZONTAL);

                if (!isCurrent) {
                    Button btnSwitchToFront = new Button(this);
                    btnSwitchToFront.setText("切换到前台显示 ↗");
                    btnSwitchToFront.setTextColor(Color.WHITE);
                    btnSwitchToFront.setTextSize(12);
                    btnSwitchToFront.setBackgroundResource(R.drawable.bg_button_export);
                    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, 78, 1f);
                    bLp.setMarginEnd(12);
                    btnSwitchToFront.setLayoutParams(bLp);
                    btnSwitchToFront.setOnClickListener(v -> {
                        webViewPool.switchToForeground(page.pageId);
                        dialog.dismiss();
                        Toast.makeText(this, "已将页面 " + page.pageId + " (" + page.profileName + ") 切换至前台！", Toast.LENGTH_SHORT).show();
                    });
                    rowActions.addView(btnSwitchToFront);

                    Button btnClose = new Button(this);
                    btnClose.setText("关闭任务");
                    btnClose.setTextColor(0xFFEF4444);
                    btnClose.setTextSize(12);
                    btnClose.setBackgroundResource(R.drawable.bg_address_bar);
                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 78);
                    btnClose.setLayoutParams(cLp);
                    btnClose.setOnClickListener(v -> {
                        webViewPool.destroyPage(page.pageId);
                        updatePagesBadge();
                        if (renderPagesRef[0] != null) renderPagesRef[0].run();
                        Toast.makeText(this, "任务已关闭", Toast.LENGTH_SHORT).show();
                    });
                    rowActions.addView(btnClose);
                } else {
                    TextView tvHint = new TextView(this);
                    tvHint.setText("当前正在全屏浏览该页面 (" + (isDefaultProfile ? "Default" : page.profileName) + ")");
                    tvHint.setTextColor(0xFF94A3B8);
                    tvHint.setTextSize(11);
                    rowActions.addView(tvHint);
                }

                card.addView(rowActions);
                layoutPageCards.addView(card);
            }
        };

        renderPagesRef[0].run();

        // 点击快速新建默认 Profile 任务
        btnCreateSample.setOnClickListener(v -> {
            WebViewPool.ManagedPage newPage = webViewPool.createHeadlessPage(null, "default");
            newPage.webView.loadUrl("https://m.baidu.com");
            updatePagesBadge();
            if (renderPagesRef[0] != null) renderPagesRef[0].run();
            Toast.makeText(this, "已启动默认会话后台任务: " + newPage.pageId, Toast.LENGTH_SHORT).show();
        });

        // 点击新建独立 Profile 沙箱任务 (支持自定义 CPU 核心数与内存大小)
        btnCreateProfile.setOnClickListener(v -> {
            int nextIdx = webViewPool.getPageCount();
            String defaultNewProfile = "sandbox_" + nextIdx;

            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle("新建独立 Profile 与硬件指纹任务");

            LinearLayout form = new LinearLayout(this);
            form.setOrientation(LinearLayout.VERTICAL);
            form.setPadding(48, 16, 48, 8);

            TextView tvProfileLbl = new TextView(this);
            tvProfileLbl.setText("Profile 分区名称:");
            tvProfileLbl.setTextSize(12);
            tvProfileLbl.setTextColor(0xFF475569);
            form.addView(tvProfileLbl);

            final EditText inputProfile = new EditText(this);
            inputProfile.setHint("如 " + defaultNewProfile);
            inputProfile.setText(defaultNewProfile);
            inputProfile.setSingleLine(true);
            form.addView(inputProfile);

            TextView tvCpuLbl = new TextView(this);
            tvCpuLbl.setText("CPU 核心数 (hardwareConcurrency):");
            tvCpuLbl.setTextSize(12);
            tvCpuLbl.setTextColor(0xFF475569);
            tvCpuLbl.setPadding(0, 16, 0, 0);
            form.addView(tvCpuLbl);

            final EditText inputCpu = new EditText(this);
            inputCpu.setHint("默认 8 核 (如 4, 8, 12, 16)");
            inputCpu.setText("8");
            inputCpu.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            inputCpu.setSingleLine(true);
            form.addView(inputCpu);

            TextView tvMemLbl = new TextView(this);
            tvMemLbl.setText("内存大小 GB (deviceMemory):");
            tvMemLbl.setTextSize(12);
            tvMemLbl.setTextColor(0xFF475569);
            tvMemLbl.setPadding(0, 16, 0, 0);
            form.addView(tvMemLbl);

            final EditText inputMem = new EditText(this);
            inputMem.setHint("默认 16 GB (如 4, 8, 16, 32)");
            inputMem.setText("16");
            inputMem.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            inputMem.setSingleLine(true);
            form.addView(inputMem);

            TextView tvUrlLbl = new TextView(this);
            tvUrlLbl.setText("初始网址 URL (支持自定义):");
            tvUrlLbl.setTextSize(12);
            tvUrlLbl.setTextColor(0xFF475569);
            tvUrlLbl.setPadding(0, 16, 0, 0);
            form.addView(tvUrlLbl);

            final EditText inputUrl = new EditText(this);
            inputUrl.setHint("如 https://creator.douyin.com 或 https://m.baidu.com");
            inputUrl.setText("https://m.baidu.com");
            inputUrl.setSingleLine(true);
            form.addView(inputUrl);

            builder.setView(form);

            builder.setPositiveButton("立即创建并注入", (d, w) -> {
                String name = inputProfile.getText().toString().trim();
                if (TextUtils.isEmpty(name)) name = defaultNewProfile;

                int cpu = 8;
                try {
                    cpu = Integer.parseInt(inputCpu.getText().toString().trim());
                } catch (Exception ignored) {}

                int mem = 16;
                try {
                    mem = Integer.parseInt(inputMem.getText().toString().trim());
                } catch (Exception ignored) {}

                String customUrl = inputUrl.getText().toString().trim();
                if (TextUtils.isEmpty(customUrl)) {
                    customUrl = "https://m.baidu.com";
                }

                com.example.cookiebrowser.core.HardwareConfig customHw = new com.example.cookiebrowser.core.HardwareConfig();
                customHw.cpuCores = cpu;
                customHw.deviceMemory = mem;

                WebViewPool.ManagedPage newPage = webViewPool.createHeadlessPage(null, name, customHw, customUrl);
                updatePagesBadge();
                if (renderPagesRef[0] != null) renderPagesRef[0].run();
                Toast.makeText(this, "已创建 [" + name + "] (加载: " + customUrl + " | " + cpu + "核/" + mem + "G)！", Toast.LENGTH_LONG).show();
            });
            builder.setNegativeButton("取消", null);
            builder.show();
        });

        ivClose.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    /**
     * 弹出 Cookie 管理中心
     */
    private void showCookieHubDialog() {
        WebView active = getActiveWebView();
        String currentUrl = active != null ? active.getUrl() : "";
        if (TextUtils.isEmpty(currentUrl)) {
            Toast.makeText(this, "当前无加载的网页", Toast.LENGTH_SHORT).show();
            return;
        }

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_cookie_hub);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
        }

        TextView tvSubtitle = dialog.findViewById(R.id.tv_hub_subtitle);
        TextView tvSummary = dialog.findViewById(R.id.tv_cookie_summary);
        ImageView ivClose = dialog.findViewById(R.id.iv_close_dialog);

        TextView tabInspect = dialog.findViewById(R.id.tab_inspect);
        TextView tabExport = dialog.findViewById(R.id.tab_export);
        TextView tabImport = dialog.findViewById(R.id.tab_import);

        LinearLayout viewInspect = dialog.findViewById(R.id.view_inspect_container);
        LinearLayout viewExport = dialog.findViewById(R.id.view_export_container);
        LinearLayout viewImport = dialog.findViewById(R.id.view_import_container);
        LinearLayout layoutCookieItems = dialog.findViewById(R.id.layout_cookie_items);

        Button btnFmtStandard = dialog.findViewById(R.id.btn_fmt_standard);
        Button btnFmtJson = dialog.findViewById(R.id.btn_fmt_json);
        EditText etExportCode = dialog.findViewById(R.id.et_export_code);
        Button btnCopyExport = dialog.findViewById(R.id.btn_copy_export);

        EditText etImportInput = dialog.findViewById(R.id.et_import_input);
        Button btnPaste = dialog.findViewById(R.id.btn_paste_from_clipboard);
        Button btnConfirmImport = dialog.findViewById(R.id.btn_confirm_import);
        TextView btnClearAll = dialog.findViewById(R.id.btn_clear_all_cookies);

        WebViewPool.ManagedPage activePage = webViewPool.getActiveForegroundPage();
        String currentProfile = activePage != null ? activePage.profileName : "default";
        CookieManager cm = activePage != null ? webViewPool.getCookieManager(activePage.profileName) : CookieManager.getInstance();

        String host = "";
        try {
            Uri uri = Uri.parse(currentUrl);
            host = uri.getHost();
        } catch (Exception ignored) {}
        tvSubtitle.setText("站点: " + (TextUtils.isEmpty(host) ? currentUrl : host) + "  |  Profile: " + currentProfile);

        String standardCookies = CookieHelper.exportCookiesAsStandardString(this, cm, currentProfile, currentUrl);
        String jsonCookies = CookieHelper.exportCookiesAsJson(this, cm, currentProfile, currentUrl);
        etExportCode.setText(standardCookies);

        List<CookieHelper.CookieItem> parsedCookies = CookieHelper.readCookiesWithDetails(this, cm, currentProfile, currentUrl, false);
        tvSummary.setText("共加载 " + parsedCookies.size() + " 项 Cookie (" + currentProfile + ")");

        layoutCookieItems.removeAllViews();
        if (parsedCookies.isEmpty()) {
            TextView tvEmpty = new TextView(this);
            tvEmpty.setText("当前页面暂无 Cookie 记录");
            tvEmpty.setTextColor(0xFF94A3B8);
            tvEmpty.setPadding(20, 40, 20, 40);
            tvEmpty.setGravity(Gravity.CENTER);
            layoutCookieItems.addView(tvEmpty);
        } else {
            for (CookieHelper.CookieItem item : parsedCookies) {
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackgroundResource(R.drawable.bg_card_cookie);
                card.setPadding(28, 20, 28, 20);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, 0, 16);
                card.setLayoutParams(lp);

                LinearLayout rowHeader = new LinearLayout(this);
                rowHeader.setOrientation(LinearLayout.HORIZONTAL);
                rowHeader.setGravity(Gravity.CENTER_VERTICAL);

                TextView tvName = new TextView(this);
                tvName.setText(item.name);
                tvName.setTextColor(0xFF4F46E5);
                tvName.setTextSize(14);
                tvName.setTypeface(null, android.graphics.Typeface.BOLD);
                rowHeader.addView(tvName);

                if (item.httpOnly) {
                    TextView tvHttpOnly = new TextView(this);
                    tvHttpOnly.setText(" HttpOnly ");
                    tvHttpOnly.setTextSize(10);
                    tvHttpOnly.setTextColor(0xFFFFFFFF);
                    tvHttpOnly.setBackgroundColor(0xFF0284C7);
                    LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    badgeLp.setMargins(16, 0, 0, 0);
                    tvHttpOnly.setLayoutParams(badgeLp);
                    rowHeader.addView(tvHttpOnly);
                }

                if (item.secure) {
                    TextView tvSecure = new TextView(this);
                    tvSecure.setText(" Secure ");
                    tvSecure.setTextSize(10);
                    tvSecure.setTextColor(0xFFFFFFFF);
                    tvSecure.setBackgroundColor(0xFF059669);
                    LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    badgeLp.setMargins(8, 0, 0, 0);
                    tvSecure.setLayoutParams(badgeLp);
                    rowHeader.addView(tvSecure);
                }

                card.addView(rowHeader);

                TextView tvDomain = new TextView(this);
                tvDomain.setText("Domain: " + item.domain + " | Path: " + item.path);
                tvDomain.setTextColor(0xFF64748B);
                tvDomain.setTextSize(11);
                tvDomain.setPadding(0, 4, 0, 2);
                card.addView(tvDomain);

                TextView tvVal = new TextView(this);
                tvVal.setText(item.value);
                tvVal.setTextColor(0xFF1E293B);
                tvVal.setTextSize(12);
                tvVal.setMaxLines(2);
                tvVal.setEllipsize(TextUtils.TruncateAt.END);
                tvVal.setPadding(0, 4, 0, 6);
                card.addView(tvVal);

                card.setOnClickListener(v -> {
                    copyToClipboard(item.name + "=" + item.value);
                    Toast.makeText(this, "已复制: " + item.name, Toast.LENGTH_SHORT).show();
                });

                layoutCookieItems.addView(card);
            }
        }

        View.OnClickListener tabSwitcher = v -> {
            tabInspect.setBackgroundColor(Color.TRANSPARENT);
            tabExport.setBackgroundColor(Color.TRANSPARENT);
            tabImport.setBackgroundColor(Color.TRANSPARENT);
            tabInspect.setTextColor(0xFF64748B);
            tabExport.setTextColor(0xFF64748B);
            tabImport.setTextColor(0xFF64748B);

            viewInspect.setVisibility(View.GONE);
            viewExport.setVisibility(View.GONE);
            viewImport.setVisibility(View.GONE);

            if (v == tabInspect) {
                tabInspect.setBackgroundColor(Color.WHITE);
                tabInspect.setTextColor(0xFF4F46E5);
                viewInspect.setVisibility(View.VISIBLE);
            } else if (v == tabExport) {
                tabExport.setBackgroundColor(Color.WHITE);
                tabExport.setTextColor(0xFF4F46E5);
                viewExport.setVisibility(View.VISIBLE);
            } else if (v == tabImport) {
                tabImport.setBackgroundColor(Color.WHITE);
                tabImport.setTextColor(0xFF4F46E5);
                viewImport.setVisibility(View.VISIBLE);
            }
        };

        tabInspect.setOnClickListener(tabSwitcher);
        tabExport.setOnClickListener(tabSwitcher);
        tabImport.setOnClickListener(tabSwitcher);

        btnFmtStandard.setOnClickListener(v -> {
            btnFmtStandard.setBackgroundResource(R.drawable.bg_button_export);
            btnFmtStandard.setTextColor(Color.WHITE);
            btnFmtJson.setBackgroundResource(R.drawable.bg_address_bar);
            btnFmtJson.setTextColor(0xFF0F172A);
            etExportCode.setText(standardCookies);
        });

        btnFmtJson.setOnClickListener(v -> {
            btnFmtJson.setBackgroundResource(R.drawable.bg_button_export);
            btnFmtJson.setTextColor(Color.WHITE);
            btnFmtStandard.setBackgroundResource(R.drawable.bg_address_bar);
            btnFmtStandard.setTextColor(0xFF0F172A);
            etExportCode.setText(jsonCookies);
        });

        btnCopyExport.setOnClickListener(v -> {
            String text = etExportCode.getText().toString();
            copyToClipboard(text);
            Toast.makeText(this, "已复制到剪贴板", Toast.LENGTH_SHORT).show();
        });

        btnPaste.setOnClickListener(v -> {
            String clip = getClipboardText();
            if (!TextUtils.isEmpty(clip)) {
                etImportInput.setText(clip);
                Toast.makeText(this, "已从剪贴板粘贴", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show();
            }
        });

        btnConfirmImport.setOnClickListener(v -> {
            String input = etImportInput.getText().toString().trim();
            if (TextUtils.isEmpty(input)) {
                Toast.makeText(this, "输入内容不能为空", Toast.LENGTH_SHORT).show();
                return;
            }
            int count = CookieHelper.importCookies(cm, currentUrl, input);
            if (count > 0) {
                dialog.dismiss();
                updateCookieBadge();
                new AlertDialog.Builder(this)
                        .setTitle("注入成功")
                        .setMessage("已成功写入 " + count + " 项 Cookie 到 Profile [" + currentProfile + "]！\n是否立即刷新页面以使其生效？")
                        .setPositiveButton("立即刷新", (d, w) -> {
                            WebView a = getActiveWebView();
                            if (a != null) a.reload();
                        })
                        .setNegativeButton("稍后", null)
                        .show();
            } else {
                Toast.makeText(this, "未识别到有效的 Cookie 数据格式", Toast.LENGTH_LONG).show();
            }
        });

        btnClearAll.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("确认清空")
                    .setMessage("确定要清空 Profile [" + currentProfile + "] 的所有 Cookie 吗？")
                    .setPositiveButton("清空", (d, w) -> {
                        cm.removeAllCookies(val -> {
                            cm.flush();
                            dialog.dismiss();
                            updateCookieBadge();
                            WebView a = getActiveWebView();
                            if (a != null) a.reload();
                            Toast.makeText(this, "Profile [" + currentProfile + "] Cookie 已清空", Toast.LENGTH_SHORT).show();
                        });
                    })
                    .setNegativeButton("取消", null)
                    .show();
        });

        ivClose.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    /**
     * 弹出安全沙箱与白名单管理面板
     */
    private void showSecurityWhitelistDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_security_whitelist);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
        }

        TextView tvCurrentOrigin = dialog.findViewById(R.id.tv_current_origin);
        TextView tvTierBadge = dialog.findViewById(R.id.tv_tier_badge);
        TextView tvTierDesc = dialog.findViewById(R.id.tv_tier_desc);
        EditText etNewDomain = dialog.findViewById(R.id.et_new_domain);
        Button btnAddDomain = dialog.findViewById(R.id.btn_add_domain);
        LinearLayout layoutWhitelistRules = dialog.findViewById(R.id.layout_whitelist_rules);
        ImageView ivClose = dialog.findViewById(R.id.iv_close_whitelist);

        WebView active = getActiveWebView();
        String currentUrl = active != null ? active.getUrl() : "";
        tvCurrentOrigin.setText("当前站点: " + (currentUrl != null ? currentUrl : "无"));

        boolean isCore = DomainWhitelistManager.getInstance().checkPermission(currentUrl, DomainWhitelistManager.TIER_2_CORE);
        boolean isBusiness = DomainWhitelistManager.getInstance().checkPermission(currentUrl, DomainWhitelistManager.TIER_1_BUSINESS);

        if (isCore) {
            tvTierBadge.setText("Tier 2 (核心特权)");
            tvTierBadge.setTextColor(0xFF047857);
            tvTierDesc.setText("当前站点属于核心受信白名单，已开放 Cookie、无头任务与网络穿透权限。");
        } else if (isBusiness) {
            tvTierBadge.setText("Tier 1 (业务受信)");
            tvTierBadge.setTextColor(0xFF2563EB);
            tvTierDesc.setText("当前站点属于业务白名单，已开放基础存储、DOM 读写与系统设备权限。");
        } else {
            tvTierBadge.setText("Tier 0 (公开沙箱)");
            tvTierBadge.setTextColor(0xFF9A3412);
            tvTierDesc.setText("当前站点未在白名单中，高危特权 API 均已被隔离拦截，保证终端安全。");
        }

        Runnable renderRules = () -> {
            layoutWhitelistRules.removeAllViews();
            Set<String> rules = DomainWhitelistManager.getInstance().getTier2Whitelist();
            for (String rule : rules) {
                TextView tvRule = new TextView(this);
                tvRule.setText("• " + rule);
                tvRule.setTextColor(0xFF334155);
                tvRule.setTextSize(13);
                tvRule.setPadding(12, 10, 12, 10);
                layoutWhitelistRules.addView(tvRule);
            }
        };
        renderRules.run();

        btnAddDomain.setOnClickListener(v -> {
            String newDomain = etNewDomain.getText().toString().trim();
            if (!TextUtils.isEmpty(newDomain)) {
                DomainWhitelistManager.getInstance().addTier2Domain(newDomain);
                DomainWhitelistManager.getInstance().addTier1Domain(newDomain);
                etNewDomain.setText("");
                renderRules.run();
                updateSecurityIndicator(getActiveWebView().getUrl());
                Toast.makeText(this, "成功添加白名单规则: " + newDomain, Toast.LENGTH_SHORT).show();
            }
        });

        ivClose.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void copyToClipboard(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            ClipData clip = ClipData.newPlainText("Cookie", text);
            cm.setPrimaryClip(clip);
        }
    }

    private String getClipboardText() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
            CharSequence text = cm.getPrimaryClip().getItemAt(0).getText();
            return text != null ? text.toString() : "";
        }
        return "";
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_FILE_CHOOSER) {
            if (mFilePathCallback != null) {
                Uri[] results = null;
                if (resultCode == RESULT_OK && data != null) {
                    if (data.getClipData() != null) {
                        int count = data.getClipData().getItemCount();
                        results = new Uri[count];
                        for (int i = 0; i < count; i++) {
                            results[i] = data.getClipData().getItemAt(i).getUri();
                        }
                    } else if (data.getData() != null) {
                        results = new Uri[]{ data.getData() };
                    }
                }
                mFilePathCallback.onReceiveValue(results);
                mFilePathCallback = null;
            }
            return;
        }
        if (cameraPlugin != null) {
            cameraPlugin.handleActivityResult(requestCode, resultCode, data);
        }
    }

    // ==========================================
    // 全景悬浮导航胶囊与多标签抽屉卡片实现 (核心对齐)
    // ==========================================

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public void onBackPressed() {
                if (currentBottomTabIndex == 2 && activeSubTabId != null) {
            WebViewPool.ManagedPage p = webViewPool.getPage(activeSubTabId);
            if (p != null && p.webView != null && p.webView.canGoBack()) {
                p.webView.goBack();
                return;
            }
            switchBottomTab(0);
            return;
        }

        if (currentBottomTabIndex != 0) {
            switchBottomTab(0);
            return;
        }

        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }

        moveTaskToBack(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (bridgeEngine != null) {
            try {
                JSONObject stateJson = new JSONObject();
                stateJson.put("state", "active");
                stateJson.put("timestamp", System.currentTimeMillis());
                bridgeEngine.sendEvent("app.onStateChange", stateJson);
            } catch (Exception ignored) {}
        }
        // 应用切回前台时静默自动检查差分热更并部署
        HotUpdateManager.getInstance().checkUpdateOnForeground(this, bridgeEngine);
    }

    @Override
    protected void onPause() {
        super.onPause();
        CookieManager.getInstance().flush();
        if (webViewPool != null) {
            webViewPool.flushAllCookies();
        }
        if (bridgeEngine != null) {
            try {
                JSONObject stateJson = new JSONObject();
                stateJson.put("state", "background");
                stateJson.put("timestamp", System.currentTimeMillis());
                bridgeEngine.sendEvent("app.onStateChange", stateJson);
            } catch (Exception ignored) {}
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        CookieManager.getInstance().flush();
        if (webViewPool != null) {
            webViewPool.flushAllCookies();
        }
    }

    @Override
    protected void onDestroy() {
        CookieManager.getInstance().flush();
        if (webViewPool != null) {
            webViewPool.flushAllCookies();
        }
        com.example.cookiebrowser.core.DouyinQrLoginManager.getInstance().stopMonitoring();
        if (bridgeEngine != null) {
            bridgeEngine.destroy();
        }
        if (webViewPool != null) {
            webViewPool.destroyAll();
        }
        com.example.cookiebrowser.core.FloatingWindowManager.getInstance().closeAll();
        com.example.cookiebrowser.core.IpcHub.getInstance().unregisterView("main");
        super.onDestroy();
    }
}
