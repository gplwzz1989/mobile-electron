package com.example.cookiebrowser.plugins;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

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
                supportedPlatforms.put("douyin");
                supportedPlatforms.put("weibo");
                supportedPlatforms.put("bilibili");
                supportedPlatforms.put("kuaishou");
                supportedPlatforms.put("xiaohongshu");
                res.put("supportedPlatforms", supportedPlatforms);

                res.put("taskPollingSupported", true);
                res.put("biometricsSupported", true);
                res.put("storageIsolationSupported", true);
                callback.success(res);
                break;
            }

            case "startTask":
            case "execute":
            case "startAuth": {
                String platformName = params.optString("platform", "general");
                String taskAction = params.optString("action", "auth");
                String profileId = params.optString("profileId", params.optString("id", "default"));
                String targetUrl = params.optString("url", "");
                long timeoutMs = params.optLong("timeoutMs", 120000);

                String taskId = "task_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
                TaskInfo task = new TaskInfo(taskId, platformName, taskAction, profileId, timeoutMs);
                taskRegistry.put(taskId, task);

                // 如果指定了登录目标 URL，调度 WebView 页面进行导航与前台展示
                if (!TextUtils.isEmpty(targetUrl) && webViewPool != null) {
                    mainHandler.post(() -> {
                        try {
                            WebViewPool.ManagedPage page = webViewPool.createHeadlessPage("", profileId, null, targetUrl);
                            webViewPool.switchToForeground(page.pageId);
                        } catch (Exception ignored) {}
                    });
                }

                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("code", "SUCCESS");
                res.put("taskId", taskId);
                res.put("status", "RUNNING");
                res.put("platform", platformName);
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

                TaskInfo task = taskRegistry.get(taskId);
                if (task == null) {
                    callback.error(404, "未找到目标任务或任务已过期: " + taskId);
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

            default:
                callback.error(404, "PlatformPlugin 未知操作动作: " + action);
                break;
        }
    }
}
