package com.example.cookiebrowser.core;

import android.text.TextUtils;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 【已废弃】平台用户身份拉取器
 * 架构红线：授权状态判定与真实用户信息提取统一收拢在 media-platform 中，由 Node.js 运行时执行 authorization-runtime.js。
 * 严禁在 Java 原生层自行写接口拉取和判据。请使用 NodeRuntimeManager 调用 getAccountInfo。
 */
@Deprecated
public class PlatformIdentityFetcher {

    private static final String TAG = "PlatformIdentityFetcher";

    public static class IdentityResult {
        public final String platformUserId;
        public final String name;
        public final String avatar;

        public IdentityResult(String platformUserId, String name, String avatar) {
            this.platformUserId = platformUserId != null ? platformUserId.trim() : "";
            this.name = name != null ? name.trim() : "";
            this.avatar = avatar != null ? avatar.trim() : "";
        }

        public boolean isValid() {
            return !TextUtils.isEmpty(platformUserId);
        }
    }

    /**
     * 根据平台标识和当前会话 Cookie，调用平台官方标准身份接口拉取真实信息
     */
    public static IdentityResult fetchIdentity(String platformKey, String cookieHeader) {
        if (TextUtils.isEmpty(platformKey) || TextUtils.isEmpty(cookieHeader)) {
            return new IdentityResult("", "", "");
        }
        String key = platformKey.toLowerCase().trim();
        try {
            switch (key) {
                case "shipinhao":
                    return fetchShipinhao(cookieHeader);
                case "kuaishou":
                    return fetchKuaishou(cookieHeader);
                case "xiaohongshu":
                    return fetchXiaohongshu(cookieHeader);
                case "douyin":
                    return fetchDouyin(cookieHeader);
                case "wechat":
                    return fetchWechat(cookieHeader);
                case "bilibili":
                    return fetchBilibili(cookieHeader);
                case "baijiahao":
                    return fetchBaijiahao(cookieHeader);
                case "toutiaohao":
                    return fetchToutiaohao(cookieHeader);
                case "zhihu":
                    return fetchZhihu(cookieHeader);
                default:
                    return new IdentityResult("", "", "");
            }
        } catch (Exception e) {
            Log.e(TAG, "拉取平台身份异常 [" + platformKey + "]: " + e.getMessage(), e);
            return new IdentityResult("", "", "");
        }
    }

    // 1. 微信视频号
    // 接口：POST https://channels.weixin.qq.com/cgi-bin/mmfinderassistant-bin/auth/auth_data
    // 成功标志：errCode == 0 && finderUser != null
    // 身份提取：uniqId || finderUsername, nickname, headImgUrl
    private static IdentityResult fetchShipinhao(String cookies) {
        String url = "https://channels.weixin.qq.com/cgi-bin/mmfinderassistant-bin/auth/auth_data";
        String body = "{\"timestamp\":\"" + System.currentTimeMillis() + "\",\"_log_finder_uin\":\"\",\"_log_finder_id\":\"\",\"rawKeyBuff\":null,\"pluginSessionId\":null,\"scene\":7,\"reqScene\":7}";
        String response = postJson(url, body, cookies, "https://channels.weixin.qq.com/");
        if (TextUtils.isEmpty(response)) return new IdentityResult("", "", "");
        try {
            JSONObject json = new JSONObject(response);
            int errCode = json.optInt("errCode", -1);
            if (errCode == 0) {
                JSONObject data = json.optJSONObject("data");
                if (data != null) {
                    JSONObject user = data.optJSONObject("finderUser");
                    if (user != null) {
                        String uid = user.optString("uniqId", "");
                        if (TextUtils.isEmpty(uid)) uid = user.optString("finderUsername", "");
                        String nick = user.optString("nickname", "");
                        String avatar = user.optString("headImgUrl", "");
                        return new IdentityResult(uid, nick, avatar);
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "解析视频号响应失败: " + e.getMessage());
        }
        return new IdentityResult("", "", "");
    }

    // 2. 快手
    // 接口 1: POST https://cp.kuaishou.com/rest/v2/creator/pc/authority/account/current
    // 接口 2: POST https://cp.kuaishou.com/creator/pc/home/userInfo
    private static IdentityResult fetchKuaishou(String cookies) {
        String webapiId = "";
        if (!TextUtils.isEmpty(cookies)) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:^|;\\s*)kuaishou\\.web\\.cp\\.api_ph=([^;]+)").matcher(cookies);
            if (m.find()) webapiId = m.group(1).trim();
        }

        String url1 = "https://cp.kuaishou.com/rest/v2/creator/pc/authority/account/current";
        String body1 = "{\"kuaishou.web.cp.api_ph\":\"" + webapiId + "\"}";
        String response = postJson(url1, body1, cookies, "https://cp.kuaishou.com/profile");
        if (!TextUtils.isEmpty(response)) {
            IdentityResult res = parseKuaishouUser(response);
            if (res.isValid()) return res;
        }

        String url2 = "https://cp.kuaishou.com/creator/pc/home/userInfo";
        response = postJson(url2, "{}", cookies, "https://cp.kuaishou.com/");
        if (!TextUtils.isEmpty(response)) {
            IdentityResult res = parseKuaishouUser(response);
            if (res.isValid()) return res;
        }
        return new IdentityResult("", "", "");
    }

    private static IdentityResult parseKuaishouUser(String jsonStr) {
        try {
            JSONObject json = new JSONObject(jsonStr);
            if (json.optInt("result", -1) == 1) {
                JSONObject data = json.optJSONObject("data");
                if (data == null) data = json;
                JSONObject core = data.optJSONObject("coreUserInfo");

                String uid = "";
                if (core != null) uid = core.optString("userId", core.optString("user_id", ""));
                if (TextUtils.isEmpty(uid)) uid = data.optString("userId", data.optString("user_id", ""));
                if (TextUtils.isEmpty(uid)) uid = json.optString("userId", json.optString("user_id", ""));

                String name = "";
                if (core != null) name = core.optString("userName", core.optString("user_name", core.optString("nickname", "")));
                if (TextUtils.isEmpty(name)) name = data.optString("userName", data.optString("user_name", data.optString("nickname", "")));
                if (TextUtils.isEmpty(name)) name = json.optString("userName", json.optString("user_name", json.optString("nickname", "")));

                String avatar = "";
                if (core != null) avatar = core.optString("userAvatar", core.optString("avatar", ""));
                if (TextUtils.isEmpty(avatar)) avatar = data.optString("userAvatar", data.optString("avatar", ""));
                if (TextUtils.isEmpty(avatar)) avatar = json.optString("userAvatar", json.optString("avatar", ""));

                if (!TextUtils.isEmpty(uid)) {
                    return new IdentityResult(uid, !TextUtils.isEmpty(name) ? name : uid, avatar);
                }
            }
        } catch (Exception ignored) {}
        return new IdentityResult("", "", "");
    }

    // 3. 小红书
    // 接口：GET https://creator.xiaohongshu.com/api/galaxy/user/info
    private static IdentityResult fetchXiaohongshu(String cookies) {
        String url = "https://creator.xiaohongshu.com/api/galaxy/user/info";
        String response = getJson(url, cookies, "https://creator.xiaohongshu.com/");
        if (TextUtils.isEmpty(response)) return new IdentityResult("", "", "");
        try {
            JSONObject json = new JSONObject(response);
            if (json.optInt("result", -1) == 0 || json.optBoolean("success", false)) {
                JSONObject data = json.optJSONObject("data");
                if (data != null) {
                    String uid = data.optString("userId", data.optString("user_id", ""));
                    String name = data.optString("nickname", data.optString("userName", ""));
                    String avatar = data.optString("avatar", "");
                    if (!TextUtils.isEmpty(uid)) {
                        return new IdentityResult(uid, name, avatar);
                    }
                }
            }
        } catch (Exception ignored) {}
        return new IdentityResult("", "", "");
    }

    // 4. 抖音
    // 接口 1: GET https://creator.douyin.com/web/api/media/user/info
    // 接口 2: GET https://creator.douyin.com/media/user/info
    private static IdentityResult fetchDouyin(String cookies) {
        String url1 = "https://creator.douyin.com/web/api/media/user/info";
        String response = getJson(url1, cookies, "https://creator.douyin.com/creator-micro/home");
        if (!TextUtils.isEmpty(response)) {
            IdentityResult res = parseDouyinUser(response);
            if (res.isValid()) return res;
        }
        String url2 = "https://creator.douyin.com/media/user/info";
        response = getJson(url2, cookies, "https://creator.douyin.com/");
        if (!TextUtils.isEmpty(response)) {
            return parseDouyinUser(response);
        }
        return new IdentityResult("", "", "");
    }

    private static IdentityResult parseDouyinUser(String response) {
        try {
            JSONObject json = new JSONObject(response);
            if (json.optInt("status_code", -1) == 0) {
                JSONObject user = json.optJSONObject("user");
                if (user != null) {
                    String uid = user.optString("uid", user.optString("user_id", ""));
                    String name = user.optString("nickname", user.optString("name", ""));
                    String avatar = "";
                    JSONObject thumb = user.optJSONObject("avatar_thumb");
                    if (thumb != null && thumb.optJSONArray("url_list") != null && thumb.optJSONArray("url_list").length() > 0) {
                        avatar = thumb.optJSONArray("url_list").optString(0);
                    } else {
                        avatar = user.optString("avatar", "");
                    }
                    if (!TextUtils.isEmpty(uid)) {
                        return new IdentityResult(uid, name, avatar);
                    }
                }
            }
        } catch (Exception ignored) {}
        return new IdentityResult("", "", "");
    }

    // 5. 微信公众号
    // 接口：GET https://mp.weixin.qq.com/cgi-bin/home?t=home/index
    private static IdentityResult fetchWechat(String cookies) {
        String url = "https://mp.weixin.qq.com/cgi-bin/home?t=home/index";
        String response = getJson(url, cookies, "https://mp.weixin.qq.com/");
        if (TextUtils.isEmpty(response)) return new IdentityResult("", "", "");
        String uid = regexFind(response, "(?:[\"']?uin[\"']?)\\s*:\\s*([\"'])((?:\\\\.|(?!\\1)[^\\\\])*)\\1", 2);
        String name = regexFind(response, "(?:[\"']?nick_name[\"']?)\\s*:\\s*([\"'])((?:\\\\.|(?!\\1)[^\\\\])*)\\1", 2);
        String avatar = regexFind(response, "(?:[\"']?head_img[\"']?)\\s*:\\s*([\"'])((?:\\\\.|(?!\\1)[^\\\\])*)\\1", 2);
        if (!TextUtils.isEmpty(uid)) {
            return new IdentityResult(uid, !TextUtils.isEmpty(name) ? name : uid, avatar);
        }
        return new IdentityResult("", "", "");
    }

    // 6. 哔哩哔哩
    // 接口：GET https://api.bilibili.com/x/web-interface/nav
    private static IdentityResult fetchBilibili(String cookies) {
        String url = "https://api.bilibili.com/x/web-interface/nav";
        String response = getJson(url, cookies, "https://member.bilibili.com/");
        if (TextUtils.isEmpty(response)) return new IdentityResult("", "", "");
        try {
            JSONObject json = new JSONObject(response);
            if (json.optInt("code", -1) == 0) {
                JSONObject data = json.optJSONObject("data");
                if (data != null && data.optBoolean("isLogin", false)) {
                    String uid = data.optString("mid", "");
                    String name = data.optString("uname", "");
                    String avatar = data.optString("face", "");
                    if (!TextUtils.isEmpty(uid)) return new IdentityResult(uid, name, avatar);
                }
            }
        } catch (Exception ignored) {}
        return new IdentityResult("", "", "");
    }

    // 7. 百家号
    // 接口：GET https://baijiahao.baidu.com/builder/app/appinfo
    private static IdentityResult fetchBaijiahao(String cookies) {
        String url = "https://baijiahao.baidu.com/builder/app/appinfo";
        String response = getJson(url, cookies, "https://baijiahao.baidu.com/");
        if (TextUtils.isEmpty(response)) return new IdentityResult("", "", "");
        try {
            JSONObject json = new JSONObject(response);
            if (json.optInt("errno", -1) == 0) {
                JSONObject data = json.optJSONObject("data");
                if (data != null) {
                    JSONObject user = data.optJSONObject("user");
                    if (user == null) user = data;
                    String uid = user.optString("app_id", user.optString("id", ""));
                    String name = user.optString("name", user.optString("nick_name", ""));
                    String avatar = user.optString("avatar", "");
                    if (!TextUtils.isEmpty(uid)) return new IdentityResult(uid, name, avatar);
                }
            }
        } catch (Exception ignored) {}
        return new IdentityResult("", "", "");
    }

    // 8. 头条号
    // 接口：GET https://mp.toutiao.com/mp/agw/media/get_media_info
    private static IdentityResult fetchToutiaohao(String cookies) {
        String url = "https://mp.toutiao.com/mp/agw/media/get_media_info";
        String response = getJson(url, cookies, "https://mp.toutiao.com/");
        if (TextUtils.isEmpty(response)) return new IdentityResult("", "", "");
        try {
            JSONObject json = new JSONObject(response);
            if (json.optInt("code", -1) == 0) {
                JSONObject data = json.optJSONObject("data");
                if (data != null) {
                    JSONObject user = data.optJSONObject("user");
                    if (user == null) user = data;
                    String uid = user.optString("id", user.optString("user_id", ""));
                    String name = user.optString("screen_name", user.optString("name", ""));
                    String avatar = user.optString("avatar_url", user.optString("avatar", ""));
                    if (!TextUtils.isEmpty(uid)) return new IdentityResult(uid, name, avatar);
                }
            }
        } catch (Exception ignored) {}
        return new IdentityResult("", "", "");
    }

    // 9. 知乎
    // 接口：GET https://www.zhihu.com/api/v4/me
    private static IdentityResult fetchZhihu(String cookies) {
        String url = "https://www.zhihu.com/api/v4/me";
        String response = getJson(url, cookies, "https://www.zhihu.com/");
        if (TextUtils.isEmpty(response)) return new IdentityResult("", "", "");
        try {
            JSONObject json = new JSONObject(response);
            String uid = json.optString("id", json.optString("url_token", ""));
            String name = json.optString("name", "");
            String avatar = json.optString("avatar_url", "");
            if (!TextUtils.isEmpty(uid)) return new IdentityResult(uid, name, avatar);
        } catch (Exception ignored) {}
        return new IdentityResult("", "", "");
    }

    private static String postJson(String urlStr, String jsonBody, String cookies, String referer) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36");
            conn.setRequestProperty("X-Requested-With", "XMLHttpRequest");
            if (!TextUtils.isEmpty(referer)) {
                conn.setRequestProperty("Referer", referer);
                try {
                    java.net.URI u = java.net.URI.create(referer);
                    conn.setRequestProperty("Origin", u.getScheme() + "://" + u.getHost());
                } catch (Exception ignored) {}
            }
            if (!TextUtils.isEmpty(cookies)) conn.setRequestProperty("Cookie", cookies);
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
            int code = conn.getResponseCode();
            if (code >= 200 && code < 400) {
                return readStream(conn.getInputStream());
            }
        } catch (Exception e) {
            Log.w(TAG, "HTTP POST 失败 [" + urlStr + "]: " + e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static String getJson(String urlStr, String cookies, String referer) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36");
            conn.setRequestProperty("X-Requested-With", "XMLHttpRequest");
            if (!TextUtils.isEmpty(referer)) {
                conn.setRequestProperty("Referer", referer);
                try {
                    java.net.URI u = java.net.URI.create(referer);
                    conn.setRequestProperty("Origin", u.getScheme() + "://" + u.getHost());
                } catch (Exception ignored) {}
            }
            if (!TextUtils.isEmpty(cookies)) conn.setRequestProperty("Cookie", cookies);
            int code = conn.getResponseCode();
            if (code >= 200 && code < 400) {
                return readStream(conn.getInputStream());
            }
        } catch (Exception e) {
            Log.w(TAG, "HTTP GET 失败 [" + urlStr + "]: " + e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static String readStream(InputStream is) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            sb.append(line);
        }
        return sb.toString();
    }

    private static String regexFind(String text, String regex, int group) {
        try {
            java.util.regex.Pattern p = java.util.regex.Pattern.compile(regex);
            java.util.regex.Matcher m = p.matcher(text);
            if (m.find()) {
                return m.group(group).trim();
            }
        } catch (Exception ignored) {}
        return "";
    }
}
