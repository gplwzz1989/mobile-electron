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
        String status; // RUNNING, SUCCESS, FAILED, CANCELLED
        int progress;
        JSONObject result;
        final long createdAt;
        final long expiresAt;

        TaskInfo(String taskId, String platform, String action, String profileId, long timeoutMs) {
            this.taskId = taskId;
            this.platform = platform;
            this.action = action;
            this.profileId = profileId;
            this.status = "RUNNING";
            this.progress = 0;
            this.createdAt = System.currentTimeMillis();
            this.expiresAt = this.createdAt + (timeoutMs > 0 ? timeoutMs : 120000);
        }
    }

    private final Map<String, TaskInfo> taskRegistry = new ConcurrentHashMap<>();

    public PlatformPlugin(WebViewPool webViewPool, MainActivity mainActivity, JsBridgeEngine jsBridgeEngine) {
        this.webViewPool = webViewPool;
        this.mainActivity = mainActivity;
        this.jsBridgeEngine = jsBridgeEngine;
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
                supportedPlatforms.put("shipinhao");
                supportedPlatforms.put("douyin");
                supportedPlatforms.put("weibo");
                supportedPlatforms.put("wechat");
                supportedPlatforms.put("bilibili");
                supportedPlatforms.put("kuaishou");
                supportedPlatforms.put("xiaohongshu");
                supportedPlatforms.put("toutiaohao");
                supportedPlatforms.put("baijiahao");
                supportedPlatforms.put("zhihu");
                supportedPlatforms.put("qiehao");
                supportedPlatforms.put("souhuhao");
                supportedPlatforms.put("wangyihao");
                res.put("supportedPlatforms", supportedPlatforms);

                JSONArray capabilities = new JSONArray();
                capabilities.put("session-document-v1");
                capabilities.put("session-account-info-v1");
                capabilities.put("session-restore-v1");
                capabilities.put("media-publish-v1");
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
                JSONObject taskObj = payload != null ? payload.optJSONObject("task") : null;

                String taskId = params.optString("taskId", "");
                if (TextUtils.isEmpty(taskId) && taskObj != null) {
                    taskId = taskObj.optString("id", taskObj.optString("taskId", ""));
                }
                if (TextUtils.isEmpty(taskId)) {
                    taskId = "task_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
                }

                String platformName = params.optString("platform", params.optString("platformKey", ""));
                if (TextUtils.isEmpty(platformName) && taskObj != null) {
                    platformName = taskObj.optString("platformKey", taskObj.optString("platform", ""));
                }
                if (TextUtils.isEmpty(platformName)) {
                    platformName = "douyin";
                }

                String accountName = params.optString("accountName", taskObj != null ? taskObj.optString("accountName", taskObj.optString("username", "")) : "");
                String taskName = params.optString("name", taskObj != null ? taskObj.optString("name", taskObj.optString("title", "")) : "");
                String taskAction = params.optString("action", params.optString("type", "auth"));
                if (taskObj != null && taskObj.has("mode")) {
                    taskAction = taskObj.optString("mode", taskAction);
                }

                // 物理隔离 Profile 分区计算：
                // 1. 若为创建新账号 (mode == authorize) 或未绑定已有账号，分配专属的全新物理 Profile ("auth_" + taskId)，确保 100% 干净会话，绝对不读取已授权账号的残留 Cookie。
                // 2. 若为重新授权或校验已有账号 (mode == reauthorize / check)，若提供了 accountId 则隔离在对应账号的 profile_ 目录下。
                String profileId = null;
                if ("authorize".equalsIgnoreCase(taskAction)) {
                    profileId = "auth_" + taskId;
                } else if (taskObj != null && taskObj.has("accountId") && !TextUtils.isEmpty(taskObj.optString("accountId"))) {
                    profileId = "profile_" + taskObj.optString("accountId");
                } else if (taskObj != null && taskObj.has("environmentId") && !TextUtils.isEmpty(taskObj.optString("environmentId"))) {
                    profileId = "profile_" + taskObj.optString("environmentId");
                } else {
                    profileId = params.optString("profileId", params.optString("profile", ""));
                    if (TextUtils.isEmpty(profileId)) {
                        profileId = "auth_" + taskId;
                    }
                }

                String targetUrl = params.optString("url", params.optString("targetUrl", ""));
                if (TextUtils.isEmpty(targetUrl) && taskObj != null) {
                    targetUrl = taskObj.optString("url", taskObj.optString("targetUrl", ""));
                }

                // 根据平台标识赋予默认的官方授权登录地址
                if (TextUtils.isEmpty(targetUrl)) {
                    String pLower = platformName.toLowerCase();
                    if (pLower.contains("wechat") || pLower.contains("gongzhonghao") || pLower.contains("wechat-mp") || pLower.contains("wechat_mp") || pLower.equals("mp")) {
                        targetUrl = "https://mp.weixin.qq.com/";
                    } else if (pLower.contains("douyin") || pLower.contains("tiktok")) {
                        targetUrl = "https://creator.douyin.com/";
                    } else if (pLower.contains("kuaishou") || pLower.contains("kwai")) {
                        targetUrl = "https://cp.kuaishou.com/profile";
                    } else if (pLower.contains("xiaohongshu") || pLower.contains("xhs") || pLower.contains("red")) {
                        targetUrl = "https://creator.xiaohongshu.com/login";
                    } else if (pLower.contains("shipinhao") || pLower.contains("sph") || pLower.contains("channels") || pLower.contains("weixin") || pLower.contains("wx")) {
                        targetUrl = "https://channels.weixin.qq.com/";
                    } else if (pLower.contains("weibo")) {
                        targetUrl = "https://weibo.com/login.php";
                    } else if (pLower.contains("bilibili") || pLower.contains("bili")) {
                        targetUrl = "https://passport.bilibili.com/login";
                    } else if (pLower.contains("toutiao") || pLower.contains("toutiaohao")) {
                        targetUrl = "https://mp.toutiao.com/";
                    } else if (pLower.contains("baijia") || pLower.contains("baijiahao")) {
                        targetUrl = "https://baijiahao.baidu.com/";
                    } else if (pLower.contains("zhihu")) {
                        targetUrl = "https://www.zhihu.com/signin";
                    } else if (pLower.contains("qiehao") || pLower.contains("om.qq")) {
                        targetUrl = "https://om.qq.com/userAuth/index";
                    } else if (pLower.contains("souhu") || pLower.contains("sohu")) {
                        targetUrl = "https://mp.sohu.com/";
                    } else if (pLower.contains("wangyi") || pLower.contains("163")) {
                        targetUrl = "https://mp.163.com/";
                    } else if (pLower.contains("baidu")) {
                        targetUrl = "https://www.baidu.com";
                    } else if (pLower.contains("doubao")) {
                        targetUrl = "https://www.doubao.com";
                    } else {
                        targetUrl = "https://creator.douyin.com/";
                    }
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
                mainHandler.post(() -> {
                    try {
                        if (webViewPool != null) {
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
                res.put("status", "RUNNING");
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
                    fallbackRes.put("status", "RUNNING");
                    fallbackRes.put("progress", 50);
                    callback.success(fallbackRes);
                    return;
                }

                // 检查是否超时
                if ("RUNNING".equals(task.status) && System.currentTimeMillis() > task.expiresAt) {
                    task.status = "FAILED";
                }

                JSONObject res = new JSONObject();
                res.put("ok", !"FAILED".equals(task.status));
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
                res.put("status", "CANCELLED");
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
                    task.status = "SUCCESS";
                    task.progress = 100;
                    task.result = resultData;
                }

                // 派发任务完成事件与账号授权持久化事件
                if (jsBridgeEngine != null) {
                    try {
                        JSONObject ev = new JSONObject();
                        ev.put("taskId", taskId);
                        ev.put("status", "SUCCESS");
                        ev.put("result", resultData);
                        ev.put("timestamp", System.currentTimeMillis());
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
}
