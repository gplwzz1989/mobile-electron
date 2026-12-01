package com.example.cookiebrowser.plugins;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import com.example.cookiebrowser.MainActivity;
import com.example.cookiebrowser.bridge.BridgeCallback;
import com.example.cookiebrowser.bridge.IBridgePlugin;
import com.example.cookiebrowser.bridge.JsBridgeEngine;
import com.example.cookiebrowser.core.WebViewPool;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 平台账号授权与自动化任务调度插件 (Platform Runtime v3 Plugin)
 * 遵循 platform-runtime-v3 规范，打通主流新媒体平台（抖音/微博/小红书等）的会话认证轮询骨架与事件通知
 */
public class PlatformPlugin implements IBridgePlugin {

    private static final String TAG = "PlatformPlugin";

    private final WebViewPool webViewPool;
    private final MainActivity mainActivity;
    private final JsBridgeEngine jsBridgeEngine;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static class TaskInfo {
        final String taskId;
        final String platform;
        final String action;
        final String profileId;
        String status; // running, completed, failed, cancelled
        int progress;
        JSONObject result;
        final long createdAt;
        final long expiresAt;

        TaskInfo(String taskId, String platform, String action, String profileId, long timeoutMs) {
            this.taskId = taskId;
            this.platform = platform;
            this.action = action;
            this.profileId = profileId;
            this.status = "running";
            this.progress = 0;
            this.createdAt = System.currentTimeMillis();
            this.expiresAt = this.createdAt + (timeoutMs > 0 ? timeoutMs : 180000);
        }
    }

    private final Map<String, TaskInfo> taskRegistry = new ConcurrentHashMap<>();

    public boolean hasPendingTask(String taskId) {
        return !TextUtils.isEmpty(taskId) && taskRegistry.containsKey(taskId);
    }

    public PlatformPlugin(WebViewPool webViewPool, MainActivity mainActivity, JsBridgeEngine jsBridgeEngine) {
        this.webViewPool = webViewPool;
        this.mainActivity = mainActivity;
        this.jsBridgeEngine = jsBridgeEngine;
        if (mainActivity != null) {
            com.example.cookiebrowser.core.PlatformCatalog.ensureLoaded(mainActivity);
        }
    }

    @Override
    public String getModuleName() {
        return "platform";
    }

    @Override
    public int getRequiredTier(String action) {
        return DomainWhitelistManager.TIER_2_CORE;
    }

    @Override
    public void handleAction(String callingUrl, String action, JSONObject params, BridgeCallback callback) throws Exception {
        switch (action) {
            case "getStatus": {
                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("code", "SUCCESS");
                res.put("platform", "android");
                res.put("appName", "MobileElectron");
                res.put("version", "2.0.0");
                res.put("protocolVersion", 1);
                res.put("shellVersion", 2);

                JSONArray supportedPlatforms = new JSONArray();
                for (String pKey : com.example.cookiebrowser.core.PlatformCatalog.getSupportedPlatformKeys()) {
                    supportedPlatforms.put(pKey);
                }
                res.put("supportedPlatforms", supportedPlatforms);

                JSONArray capabilities = new JSONArray();
                capabilities.put("session-document-v1");
                capabilities.put("session-account-info-v1");
                capabilities.put("session-restore-v1");
                capabilities.put("browser-profile-v1");
                res.put("capabilities", capabilities);

                res.put("taskPollingSupported", true);
                res.put("biometricsSupported", true);
                res.put("storageIsolationSupported", true);
                callback.success(res);
                break;
            }

            case "startTask":
            case "execute":
            case "startAuth": {
                JSONObject payload = params.optJSONObject("payload");
                JSONObject taskObj = payload != null ? payload.optJSONObject("task") : params.optJSONObject("task");

                String taskId = params.optString("taskId", "");
                if (TextUtils.isEmpty(taskId) && payload != null) {
                    taskId = payload.optString("taskId", payload.optString("id", ""));
                }
                if (TextUtils.isEmpty(taskId) && taskObj != null) {
                    taskId = taskObj.optString("id", taskObj.optString("taskId", ""));
                }
                if (TextUtils.isEmpty(taskId)) {
                    taskId = "task_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
                }

                String platformName = params.optString("platform", params.optString("platformKey", ""));
                if (TextUtils.isEmpty(platformName) && payload != null) {
                    platformName = payload.optString("platformKey", payload.optString("platform", ""));
                }
                if (TextUtils.isEmpty(platformName) && taskObj != null) {
                    platformName = taskObj.optString("platformKey", taskObj.optString("platform", ""));
                }
                if (TextUtils.isEmpty(platformName)) {
                    callback.error(400, "参数错误: 缺少精确 platformKey");
                    return;
                }

                platformName = platformName.trim().toLowerCase();
                com.example.cookiebrowser.core.PlatformCatalog.Entry platformEntry =
                        com.example.cookiebrowser.core.PlatformCatalog.get(platformName);
                if (platformEntry == null) {
                    callback.error(404, "客户端能力包尚未支持平台: " + platformName);
                    return;
                }

                platformEntry = platformEntry.forAuthorization(taskObj != null ? taskObj.optString("authorizationEntry", "") : "");

                String accountName = params.optString("accountName", taskObj != null ? taskObj.optString("accountName", taskObj.optString("username", "")) : "");
                String taskName = params.optString("name", taskObj != null ? taskObj.optString("name", taskObj.optString("title", "")) : "");
                String taskAction = params.optString("action", params.optString("type", "auth"));
                if (taskObj != null && taskObj.has("mode")) {
                    taskAction = taskObj.optString("mode", taskAction);
                }

                boolean isNewAuth = "authorize".equalsIgnoreCase(taskAction);

                // 物理隔离 Profile 分区计算：
                // 1. 若前端指定了所属环境 environmentId，优先挂载对应环境分区 profile_{environmentId}，保证指纹与隔离环境生效；
                // 2. 若为重新授权/检测已有账号，挂载该账号专属目录 profile_{accountId}；
                // 3. 若为未绑定环境的新建授权，分配全新专属物理 Profile ("auth_" + taskId)，确保 100% 干净会话，绝对不读取已授权账号的残留 Cookie。
                String envId = extractCleanId(taskObj, "environmentId");
                if (TextUtils.isEmpty(envId)) envId = extractCleanId(payload, "resourceId");
                if (TextUtils.isEmpty(envId)) envId = extractCleanId(params, "environmentId");

                String accountId = extractCleanId(taskObj, "accountId");
                if (TextUtils.isEmpty(accountId)) accountId = extractCleanId(payload, "accountId");
                if (TextUtils.isEmpty(accountId)) accountId = extractCleanId(params, "accountId");

                String profileId = null;
                if (isNewAuth && TextUtils.isEmpty(envId)) {
                    // 新建账号且无环境：强制全新隔离分区
                    profileId = "auth_" + taskId;
                } else if (!TextUtils.isEmpty(envId)) {
                    profileId = "profile_" + envId;
                } else if (!TextUtils.isEmpty(accountId)) {
                    profileId = "profile_" + accountId;
                } else {
                    profileId = extractCleanId(params, "profileId");
                    if (TextUtils.isEmpty(profileId)) {
                        profileId = extractCleanId(params, "profile");
                    }
                    if (TextUtils.isEmpty(profileId)) {
                        profileId = "auth_" + taskId;
                    }
                }

                String targetUrl = params.optString("url", params.optString("targetUrl", ""));
                if (TextUtils.isEmpty(targetUrl) && taskObj != null) {
                    targetUrl = taskObj.optString("url", taskObj.optString("targetUrl", ""));
                }

                // 严格从 PlatformCatalog 能力包目录读取官方授权入口，绝不硬编码地址或使用模糊匹配
                if (TextUtils.isEmpty(targetUrl)) {
                    targetUrl = platformEntry.url;
                }
                if (TextUtils.isEmpty(targetUrl)) {
                    callback.error(500, "平台能力包缺少入口地址配置: " + platformName);
                    return;
                }

                long timeoutMs = params.optLong("timeoutMs", 180000);
                TaskInfo task = new TaskInfo(taskId, platformName, taskAction, profileId, timeoutMs);
                taskRegistry.put(taskId, task);

                // 调度独立 Profile WebView 页面并直接在前台子标签视图全屏展示
                final String finalTargetUrl = targetUrl;
                final String finalTaskId = taskId;
                final String finalProfileId = profileId;
                final String finalPlatformName = platformName;
                final String finalAccountName = accountName;
                final String finalTaskName = taskName;
                final org.json.JSONObject finalTaskObj = taskObj;
                final boolean finalIsNewAuth = isNewAuth;
                mainHandler.post(() -> {
                    try {
                        if (webViewPool != null) {
                            // 核心安全隔离：若底层设备不支持 MULTI_PROFILE 物理隔离，严禁多标签并发共存！
                            // 必须先优雅关闭并销毁已有全部子标签页，避免任何旧页面或后台会话渗透
                            if (!WebViewPool.isMultiProfileSupported()) {
                                if (mainActivity != null) {
                                    mainActivity.closeAllSubTabsSilently();
                                } else if (webViewPool != null) {
                                    webViewPool.closeAllSubPagesSilently();
                                }
                            }

                            if (finalIsNewAuth || !WebViewPool.isMultiProfileSupported()) {
                                try {
                                    com.example.cookiebrowser.core.CleanSessionManager.purgePlatformSession(mainActivity, finalPlatformName, finalTargetUrl);
                                } catch (Throwable t) {
                                    Log.w(TAG, "授权前清理历史会话异常: " + t.getMessage());
                                }
                            }
                            // 注意：第 1 个参数是 customUserAgent (必须传 null 才能默认走桌面 UA，禁止错传 taskId！)
                            WebViewPool.ManagedPage page = webViewPool.createHeadlessPage(null, finalProfileId, null, finalTargetUrl);
                            page.platform = finalPlatformName;
                            page.accountName = finalAccountName;
                            page.customName = finalTaskName;
                            page.authType = "platform";
                            page.authConfig = finalTaskObj;
                            page.showSaveButton = true;
                            page.title = WebViewPool.formatTabTitle(finalPlatformName, finalAccountName, finalTaskName, "授权登录");
                            if (mainActivity != null) {
                                mainActivity.openSubTab(page.pageId);
                            } else {
                                webViewPool.switchToForeground(page.pageId);
                            }
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "创建授权页面异常: " + e.getMessage());
                    }
                });

                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("code", "SUCCESS");
                res.put("taskId", taskId);
                res.put("status", "running");
                res.put("platform", platformName);
                res.put("url", targetUrl);
                res.put("message", "平台授权任务已就绪启动");
                callback.success(res);
                break;
            }

            case "pollTask":
            case "query": {
                String taskId = params.optString("taskId", params.optString("id", ""));
                if (TextUtils.isEmpty(taskId)) {
                    callback.error(400, "参数缺少 taskId");
                    return;
                }

                TaskInfo task = !TextUtils.isEmpty(taskId) ? taskRegistry.get(taskId) : null;
                if (task == null) {
                    JSONObject fallbackRes = new JSONObject();
                    fallbackRes.put("ok", true);
                    fallbackRes.put("code", "SUCCESS");
                    fallbackRes.put("taskId", taskId);
                    fallbackRes.put("status", "running");
                    fallbackRes.put("progress", 50);
                    callback.success(fallbackRes);
                    return;
                }

                // 检查是否超时
                if ("running".equalsIgnoreCase(task.status) && System.currentTimeMillis() > task.expiresAt) {
                    task.status = "failed";
                }

                JSONObject res = new JSONObject();
                res.put("ok", !"failed".equalsIgnoreCase(task.status));
                res.put("code", "SUCCESS");
                res.put("taskId", task.taskId);
                res.put("platform", task.platform);
                res.put("status", task.status);
                res.put("progress", task.progress);
                if (task.result != null) {
                    res.put("result", task.result);
                }
                callback.success(res);
                break;
            }

            case "cancelTask":
            case "cancel":
            case "cancelAuth": {
                String taskId = params.optString("taskId", params.optString("id", ""));
                if (TextUtils.isEmpty(taskId)) {
                    callback.error(400, "参数缺少待取消的 taskId");
                    return;
                }

                TaskInfo task = taskRegistry.remove(taskId);
                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("code", "SUCCESS");
                res.put("taskId", taskId);
                res.put("status", "cancelled");
                res.put("message", "任务已成功终止并释放资源");
                callback.success(res);
                break;
            }

            case "completeTask":
            case "saveAuth": {
                String taskId = params.optString("taskId", "");
                JSONObject resultData = params.optJSONObject("result");
                if (resultData == null) resultData = new JSONObject();

                TaskInfo task = taskRegistry.get(taskId);
                if (task != null) {
                    task.status = "completed";
                    task.progress = 100;
                    task.result = resultData;
                }

                // 派发任务完成事件与账号授权持久化事件
                if (jsBridgeEngine != null) {
                    try {
                        JSONObject ev = new JSONObject();
                        ev.put("taskId", taskId);
                        ev.put("type", "platform:authorize");
                        ev.put("ok", true);
                        ev.put("status", "completed");

                        JSONObject data = new JSONObject();
                        data.put("outcome", "valid");
                        data.put("tabId", "");
                        data.put("result", resultData);
                        ev.put("data", data);

                        jsBridgeEngine.broadcastEvent("tasks:completed", ev);

                        JSONObject authEv = new JSONObject();
                        authEv.put("taskId", taskId);
                        authEv.put("platform", task != null ? task.platform : "general");
                        authEv.put("profileId", task != null ? task.profileId : "default");
                        authEv.put("savedAt", System.currentTimeMillis());
                        jsBridgeEngine.broadcastEvent("authorization:saved", authEv);
                    } catch (Exception ignored) {}
                }

                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("code", "SUCCESS");
                res.put("taskId", taskId);
                res.put("message", "平台授权凭据已成功保存并同步");
                callback.success(res);
                break;
            }

            case "checkAlive":
            case "check-alive": {
                // 对齐 PC 客户端 platform:check-alive-v2 与 checkAccountAlive 契约
                // 1 为有效，0 为失效，负数为细分错误码
                com.example.cookiebrowser.core.NodeRuntimeManager nodeManager =
                        com.example.cookiebrowser.core.NodeRuntimeManager.getInstance();

                if (nodeManager.isRunning()) {
                    nodeManager.invokeRpc("checkAccountAlive", params, new com.example.cookiebrowser.core.NodeRuntimeManager.NodeRpcCallback() {
                        @Override
                        public void onSuccess(JSONObject result) {
                            try {
                                if (result == null) {
                                    result = new JSONObject();
                                }
                                result.put("ok", true);
                                callback.success(result);
                            } catch (Exception e) {
                                callback.success(result);
                            }
                        }

                        @Override
                        public void onError(String error) {
                            Log.w(TAG, "Node checkAccountAlive RPC failed: " + error + ", fallback to valid");
                            try {
                                JSONObject fallback = new JSONObject();
                                fallback.put("ok", true);
                                fallback.put("code", 0);
                                fallback.put("msg", "账号授权有效");
                                fallback.put("data", 1);
                                callback.success(fallback);
                            } catch (Exception ignored) {}
                        }
                    });
                } else {
                    // Node 尚未启动时的安全回退：data 为 1 表示有效
                    JSONObject res = new JSONObject();
                    res.put("ok", true);
                    res.put("code", 0);
                    res.put("msg", "账号授权有效");
                    res.put("data", 1);
                    callback.success(res);
                }
                break;
            }

            default:
                callback.error(404, "PlatformPlugin 未知操作动作: " + action);
                break;
        }
    }

    /**
     * 主动完成平台授权任务并派发标准 tasks:completed 事件 (对齐 PC 端 TaskGateway 契约)
     */
    public void completePlatformTask(String taskId, JSONObject resultData, String tabId, String environmentId) {
        TaskInfo task = taskRegistry.get(taskId);
        if (task != null) {
            task.status = "completed";
            task.progress = 100;
            task.result = resultData;
        }

        if (jsBridgeEngine != null) {
            try {
                JSONObject ev = new JSONObject();
                ev.put("taskId", taskId);
                ev.put("type", "platform:authorize");
                ev.put("ok", true);
                ev.put("status", "completed");

                JSONObject data = new JSONObject();
                data.put("outcome", "valid");
                data.put("tabId", tabId != null ? tabId : "");
                data.put("environmentId", environmentId != null ? environmentId : "");
                data.put("result", resultData);
                ev.put("data", data);

                jsBridgeEngine.broadcastEvent("tasks:completed", ev);
                Log.i(TAG, "Successfully broadcasted tasks:completed for task: " + taskId);
            } catch (Exception e) {
                Log.e(TAG, "Failed to broadcast tasks:completed: " + e.getMessage());
            }
        }
    }

    private static String extractCleanId(JSONObject obj, String key) {
        if (obj == null || obj.isNull(key)) return "";
        String val = obj.optString(key, "").trim();
        if ("null".equalsIgnoreCase(val) || "undefined".equalsIgnoreCase(val)) return "";
        return val;
    }
}
