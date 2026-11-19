package com.example.cookiebrowser.plugins;

import com.example.cookiebrowser.MainActivity;
import com.example.cookiebrowser.bridge.BridgeCallback;
import com.example.cookiebrowser.bridge.IBridgePlugin;
import com.example.cookiebrowser.core.NodeRuntimeManager;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import org.json.JSONObject;

import java.lang.ref.WeakReference;

/**
 * Node.js 运行时原生桥接插件
 * 提供网页端与嵌入式 Node.js 独立运行时的双向通信能力
 * 仅允许受信任的 SaaS 业务页面或本地内嵌页面调用 (TIER_2_CORE)
 */
public class NodePlugin implements IBridgePlugin {

    private final WeakReference<MainActivity> activityRef;

    public NodePlugin(MainActivity activity) {
        this.activityRef = new WeakReference<>(activity);
    }

    @Override
    public String getModuleName() {
        return "node";
    }

    @Override
    public int getRequiredTier(String action) {
        // Node.js 运行时为特权能力，必须严格限制在白名单域名或本地控制台
        return DomainWhitelistManager.TIER_2_CORE;
    }

    @Override
    public void handleAction(String callingUrl, String action, JSONObject params, BridgeCallback callback) throws Exception {
        MainActivity activity = activityRef.get();
        if (activity == null) {
            callback.error(500, "Activity context is released");
            return;
        }

        NodeRuntimeManager manager = NodeRuntimeManager.getInstance();

        switch (action) {
            case "status": {
                JSONObject status = manager.getStatusInfo();
                callback.success(status);
                break;
            }

            case "start": {
                manager.start(activity);
                JSONObject status = manager.getStatusInfo();
                callback.success(status);
                break;
            }

            case "invoke": {
                if (params == null) {
                    callback.error(400, "Params cannot be null for node.invoke");
                    return;
                }
                String rpcAction = params.optString("action", "");
                if (rpcAction.startsWith("internal.")) {
                    callback.error(403, "此操作仅允许客户端内部调用。");
                    return;
                }
                if (rpcAction.isEmpty()) {
                    callback.error(400, "Missing required parameter 'action' for node.invoke");
                    return;
                }
                JSONObject rpcParams = params.optJSONObject("params");

                manager.invokeRpc(rpcAction, rpcParams, new NodeRuntimeManager.NodeRpcCallback() {
                    @Override
                    public void onSuccess(JSONObject result) {
                        callback.success(result);
                    }

                    @Override
                    public void onError(String error) {
                        callback.error(500, error);
                    }
                });
                break;
            }

            case "send": {
                if (params == null) {
                    callback.error(400, "Params cannot be null for node.send");
                    return;
                }
                String event = params.optString("event", "message");
                JSONObject payload = params.optJSONObject("payload");
                manager.sendEvent(event, payload);

                JSONObject res = new JSONObject();
                res.put("ok", true);
                callback.success(res);
                break;
            }

            default:
                callback.error(404, "Unknown action '" + action + "' for module 'node'");
                break;
        }
    }
}
