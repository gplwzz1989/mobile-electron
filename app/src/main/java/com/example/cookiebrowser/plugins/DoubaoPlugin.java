package com.example.cookiebrowser.plugins;

import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;

import com.example.cookiebrowser.bridge.BridgeCallback;
import com.example.cookiebrowser.bridge.IBridgePlugin;
import com.example.cookiebrowser.core.AppConfigManager;
import com.example.cookiebrowser.core.CryptoEngine;
import com.example.cookiebrowser.core.NodeRuntimeManager;
import com.example.cookiebrowser.security.DomainWhitelistManager;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 豆包 AI 创作桥接插件（ doubao AI create host plugin ）。
 *
 * 与 PC 基座 ai-create:* 对齐：网页通过启动请求签发的一次性加密信封调用豆包创作，
 * 客户端解封出真实 Cookie 后，传入受控 Node 运行时中执行平台 HTTP / SSE 接口，
 * 网页端绝不暴露明文 Cookie，本插件完成解密、受信校验与 RPC 转发。
 */
public class DoubaoPlugin implements IBridgePlugin {

    private static final String TAG = "DoubaoPlugin";

    @Override
    public String getModuleName() {
        return "aiCreate";
    }

    @Override
    public int getRequiredTier(String action) {
        return DomainWhitelistManager.TIER_2_CORE;
    }

    /** 仅允许固定的受信 SaaS 首页调用，禁止在第三方页面触发平台脚本。 */
    private boolean isTrustedHome(String callingUrl) {
        if (TextUtils.isEmpty(callingUrl)) return false;
        try {
            String home = AppConfigManager.getInstance().getConfig().getDefaultUrl();
            if (TextUtils.isEmpty(home)) return false;
            Uri expected = Uri.parse(home);
            Uri actual = Uri.parse(callingUrl);
            return TextUtils.equals(expected.getScheme(), actual.getScheme())
                    && TextUtils.equals(expected.getEncodedAuthority(), actual.getEncodedAuthority());
        } catch (Exception error) {
            return false;
        }
    }

    /**
     * 从前端入参中解封并提取有效的平台 Cookie 与可选 User-Agent。
     * 优先通过启动信封解密，若参数中已含明文 Cookie（如内部直接调用）则直接复用。
     */
    private static final class AccountContext {
        final String cookie;
        final String userAgent;
        AccountContext(String cookie, String userAgent) {
            this.cookie = cookie;
            this.userAgent = userAgent;
        }
    }

    private boolean matchesPlatformDomain(String rawDomain, boolean isChatGPT) {
        if (TextUtils.isEmpty(rawDomain)) return false;
        String d = rawDomain.toLowerCase();
        if (isChatGPT) {
            String normalized = d.startsWith(".") ? d.substring(1) : d;
            return "chatgpt.com".equals(normalized)
                    || "www.chatgpt.com".equals(normalized)
                    || "chat.openai.com".equals(normalized);
        }
        return d.contains("doubao.com");
    }

    private AccountContext resolveAccountContext(JSONObject params, boolean isChatGPT) {
        if (params == null) return null;
        String explicitUserAgent = params.optString("userAgent", "");

        // 1. 若 params 中已有明文 cookie，直接使用
        String explicitCookie = params.optString("cookie", null);
        if (!TextUtils.isEmpty(explicitCookie)) {
            return new AccountContext(explicitCookie, explicitUserAgent);
        }

        // 2. 若带有加密信封与 requestId，通过 CryptoEngine 解封出 profile
        String requestId = params.optString("requestId", null);
        JSONObject envelope = params.optJSONObject("envelope");
        if (!TextUtils.isEmpty(requestId) && envelope != null) {
            try {
                JSONObject profile = CryptoEngine.getInstance().decryptLaunchEnvelope(requestId, envelope);
                if (profile != null) {
                    if (TextUtils.isEmpty(explicitUserAgent)) {
                        JSONObject fp = profile.optJSONObject("fingerprint");
                        JSONObject browser = fp != null ? fp.optJSONObject("browser") : null;
                        if (browser != null) {
                            explicitUserAgent = browser.optString("userAgent", "");
                        }
                    }

                    JSONArray cookies = null;
                    JSONObject session = profile.optJSONObject("session");
                    if (session != null) {
                        cookies = session.optJSONArray("cookies");
                    }
                    if (cookies == null) {
                        cookies = profile.optJSONArray("cookies");
                    }

                    if (cookies != null && cookies.length() > 0) {
                        long nowSec = System.currentTimeMillis() / 1000;
                        StringBuilder cookieBuilder = new StringBuilder();
                        for (int i = 0; i < cookies.length(); i++) {
                            JSONObject c = cookies.optJSONObject(i);
                            if (c == null) continue;
                            String name = c.optString("name", "");
                            String value = c.optString("value", "");
                            String domain = c.optString("domain", "");
                            long exp = c.optLong("expirationDate", 0);
                            if (exp > 0 && exp <= nowSec) continue; // 已过期
                            if (TextUtils.isEmpty(name) || TextUtils.isEmpty(value)) continue;

                            if (matchesPlatformDomain(domain, isChatGPT)) {
                                if (cookieBuilder.length() > 0) {
                                    cookieBuilder.append("; ");
                                }
                                cookieBuilder.append(name).append("=").append(value);
                            }
                        }
                        String extracted = cookieBuilder.toString();
                        if (!TextUtils.isEmpty(extracted)) {
                            return new AccountContext(extracted, explicitUserAgent);
                        }
                    }
                }
            } catch (Exception ex) {
                Log.w(TAG, "解密启动信封提取 Cookie 失败: " + ex.getMessage());
            }
        }

        // 3. 兜底策略：尝试从系统 CookieManager 读取已登录 Cookie
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            String webCookie = cm.getCookie(isChatGPT ? "https://chatgpt.com" : "https://www.doubao.com");
            boolean hasAuth = isChatGPT
                    ? (!TextUtils.isEmpty(webCookie) && webCookie.contains("next-auth.session-token"))
                    : (!TextUtils.isEmpty(webCookie) && webCookie.contains("sessionid"));
            if (hasAuth) {
                return new AccountContext(webCookie, explicitUserAgent);
            }
        } catch (Exception ignored) {}

        return null;
    }

    @Override
    public void handleAction(String callingUrl, String action, JSONObject params, BridgeCallback callback) throws Exception {
        if (!isTrustedHome(callingUrl)) {
            callback.error(403, "只有固定的受信首页可以调用 AI 创作功能。");
            return;
        }
        switch (action) {
            case "generate":
            case "read-article":
            case "delete-conversation":
            case "generate-chatgpt":
            case "generate-chatgpt-image":
            case "delete-chatgpt-conversation":
                boolean isChatGPT = "generate-chatgpt".equals(action)
                        || "generate-chatgpt-image".equals(action)
                        || "delete-chatgpt-conversation".equals(action);
                JSONObject input = new JSONObject();
                if (params != null) {
                    // 复制原有入参（kind, prompt, stream, artifactId, conversationId 等）
                    JSONArray names = params.names();
                    if (names != null) {
                        for (int i = 0; i < names.length(); i++) {
                            String key = names.getString(i);
                            input.put(key, params.get(key));
                        }
                    }
                }

                // 提取并装配真实 Cookie 与可选 User-Agent
                AccountContext ctx = resolveAccountContext(params, isChatGPT);
                if (ctx == null || TextUtils.isEmpty(ctx.cookie)) {
                    callback.error(401, isChatGPT
                            ? "ChatGPT 登录状态为空或已失效，请重新登录并保存账号状态。"
                            : "豆包登录状态为空或已失效，请重新授权账号后重试。");
                    return;
                }
                input.put("cookie", ctx.cookie);
                if (!TextUtils.isEmpty(ctx.userAgent)) {
                    input.put("userAgent", ctx.userAgent);
                }

                JSONObject rpc = new JSONObject().put("action", action).put("input", input);
                // AI 创作与长文生成需要充裕时间，设置 10 分钟 (600,000ms) 超时与平台接口对齐
                NodeRuntimeManager.getInstance().invokeRpc("internal.aiCreate", rpc, 600000L, new NodeRuntimeManager.NodeRpcCallback() {
                    @Override
                    public void onSuccess(JSONObject result) {
                        callback.success(result);
                    }

                    @Override
                    public void onError(String error) {
                        String msg = !TextUtils.isEmpty(error) ? error : "AI 创作尚未确认，请检查客户端能力包后重试。";
                        callback.error(503, msg);
                    }
                });
                break;

            default:
                callback.error(404, "客户端不支持此 AI 创作操作。");
                break;
        }
    }
}
