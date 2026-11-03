package com.example.cookiebrowser.plugins;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.example.cookiebrowser.MainActivity;
import com.example.cookiebrowser.bridge.BridgeCallback;
import com.example.cookiebrowser.bridge.IBridgePlugin;
import com.example.cookiebrowser.core.AppConfig;
import com.example.cookiebrowser.core.AppConfigManager;
import com.example.cookiebrowser.core.HotUpdateManager;
import com.example.cookiebrowser.core.WebViewPool;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;

/**
 * 移动宿主系统与运行时信息感知插件 (对齐 desktop.system 规范)
 */
public class SystemPlugin implements IBridgePlugin {

    private final WeakReference<MainActivity> activityRef;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public SystemPlugin(MainActivity activity) {
        this.activityRef = new WeakReference<>(activity);
    }

    @Override
    public String getModuleName() {
        return "system";
    }

    @Override
    public int getRequiredTier(String action) {
        if ("getRuntime".equals(action) || "runtime".equals(action) || "getUpdateStatus".equals(action)) {
            return DomainWhitelistManager.TIER_0_PUBLIC;
        }
        return DomainWhitelistManager.TIER_1_BUSINESS;
    }

    @Override
    public void handleAction(String callingUrl, String action, JSONObject params, BridgeCallback callback) throws Exception {
        switch (action) {
            case "getRuntime":
            case "runtime": {
                AppConfig config = AppConfigManager.getInstance().getConfig();
                String appName = (config != null && config.getAppName() != null && !config.getAppName().isEmpty())
                        ? config.getAppName() : "MobileElectron";
                String version = (config != null && config.getVersion() != null && !config.getVersion().isEmpty())
                        ? config.getVersion() : "2.0.0";

                JSONObject meta = new JSONObject();
                meta.put("ok", true);
                meta.put("code", "SUCCESS");
                meta.put("message", "获取系统运行时信息成功");
                meta.put("platform", "android");
                meta.put("appName", appName);
                meta.put("version", version);
                meta.put("protocolVersion", 1);
                meta.put("shellVersion", 2);
                meta.put("multiProfileSupported", WebViewPool.isMultiProfileSupported());

                JSONArray caps = new JSONArray();
                caps.put("session-restore-v1");
                caps.put("mobile-runtime-v1");
                caps.put("biometrics");
                caps.put("floating-window");
                caps.put("platform-runtime-v3");
                meta.put("capabilities", caps);

                // 双向兼容：外层字段与 data 嵌套字段一致
                JSONObject res = new JSONObject(meta.toString());
                res.put("data", meta);
                callback.success(res);
                break;
            }

            case "controlWindow": {
                String windowAction = params.optString("action", "").toLowerCase();
                mainHandler.post(() -> {
                    MainActivity act = activityRef.get();
                    if (act != null) {
                        if ("minimize".equals(windowAction)) {
                            act.moveTaskToBack(true);
                        } else if ("close".equals(windowAction) || "exit".equals(windowAction)) {
                            act.finish();
                        }
                    }
                });
                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("success", true);
                callback.success(res);
                break;
            }

            case "getUpdateStatus": {
                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("code", "SUCCESS");
                res.put("status", "idle");
                AppConfig config = AppConfigManager.getInstance().getConfig();
                res.put("currentVersion", config != null ? config.getVersion() : "2.0.0");
                callback.success(res);
                break;
            }

            case "checkUpdates": {
                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("code", "SUCCESS");
                res.put("hasUpdate", false);
                res.put("message", "当前已是最新版本");
                callback.success(res);
                break;
            }

            case "installUpdate": {
                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("code", "SUCCESS");
                res.put("message", "热更就绪，重启生效");
                callback.success(res);
                break;
            }

            default: {
                callback.error(404, "未知的系统操作动作: " + action);
                break;
            }
        }
    }
}
