package com.example.cookiebrowser.plugins;

import com.example.cookiebrowser.bridge.BridgeCallback;
import com.example.cookiebrowser.bridge.IBridgePlugin;
import com.example.cookiebrowser.core.NodeRuntimeManager;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import org.json.JSONObject;
import org.json.JSONArray;
import android.content.Context;
import java.io.File;

/**
 * 媒体发布与独立能力包原生桥接插件 (Media Publish Host Plugin)
 * 对齐 PC 客户端 media-publish/1 协议，承接多媒体发布、选项查询与本地媒体直通
 */
public class MediaPublishPlugin implements IBridgePlugin {
    private final Context context;

    public MediaPublishPlugin(Context context) {
        this.context = context.getApplicationContext();
    }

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
            case "allowLocalMedia":
                if ("allowLocalMedia".equals(action)) {
                    File root = new File(context.getExternalFilesDir(null), "media-assets").getCanonicalFile();
                    JSONArray paths = params.optJSONArray("paths");
                    if (paths == null || paths.length() > 500) {
                        callback.error(422, "本地素材路径无效，请重新选择。");
                        return;
                    }
                    JSONArray verified = new JSONArray();
                    for (int i = 0; i < paths.length(); i++) {
                        File file = new File(paths.getString(i)).getCanonicalFile();
                        if (!file.isFile() || !file.getPath().startsWith(root.getPath() + File.separator)) {
                            callback.error(422, "素材不在客户端素材目录中，请重新选择。");
                            return;
                        }
                        verified.put(file.getPath());
                    }
                    params = new JSONObject().put("paths", verified);
                }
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

            default:
                callback.error(404, "客户端不支持此发布操作。");
                break;
        }
    }
}
