package com.example.cookiebrowser.plugins;

import com.example.cookiebrowser.bridge.BridgeCallback;
import com.example.cookiebrowser.bridge.IBridgePlugin;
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
            case "capabilities":
            case "allowLocalMedia":
            case "submit":
            case "options":
            case "read":
            case "cancel":
            case "resume":
                // 对齐 media-platform 核心规范与各平台支持类型：由真实发布运行时提供。
                // 节点执行层未装载时，能力查询、素材授权和任务操作统一返回未就绪。
                callback.error(501, "移动端发布能力尚未接入，请使用桌面客户端发布。");
                break;

            default:
                callback.error(404, "MediaPublishPlugin 未知操作动作: " + action);
                break;
        }
    }
}
