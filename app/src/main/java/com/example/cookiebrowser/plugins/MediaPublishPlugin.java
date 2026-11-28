package com.example.cookiebrowser.plugins;

import com.example.cookiebrowser.bridge.BridgeCallback;
import com.example.cookiebrowser.bridge.IBridgePlugin;
import com.example.cookiebrowser.core.NodeRuntimeManager;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import org.json.JSONObject;

/**
 * 媒体发布与独立能力包原生桥接插件 (Media Publish Host Plugin)
 * 对齐 PC 客户端 media-publish/1 协议，承接多媒体发布、选项查询与本地媒体直通
 */
public class MediaPublishPlugin implements IBridgePlugin {

    @Override
    public String getModuleName() {
        return "mediaPublish";
    }

    @Override
    public int getRequiredTier(String action) {
        return DomainWhitelistManager.TIER_2_CORE;
    }

    @Override
    public void handleAction(String callingUrl, String action, JSONObject params, BridgeCallback callback) throws Exception {
        switch (action) {
            case "interaction":
            case "capabilities":
            case "submit":
            case "options":
            case "read":
            case "cancel":
            case "resume":
                // 对齐 media-platform 核心规范与各平台支持类型：由真实发布运行时提供。
                // 节点执行层未装载时，由宿主返回能力未就绪。
                JSONObject rpc = new JSONObject().put("action", action).put("input", params);
                NodeRuntimeManager.getInstance().invokeRpc("internal.mediaPublish", rpc, new NodeRuntimeManager.NodeRpcCallback() {
                    @Override
                    public void onSuccess(JSONObject result) {
                        callback.success(result);
                    }

                    @Override
                    public void onError(String error) {
                        callback.error(503, "客户端发布操作尚未确认，请刷新任务状态。");
                    }
                });
                break;

            case "allowLocalMedia":
                callback.error(422, "移动端发布请使用已上传素材。");
                break;

            default:
                callback.error(404, "客户端不支持此发布操作。");
                break;
        }
    }
}
