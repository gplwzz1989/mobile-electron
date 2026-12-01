package com.example.cookiebrowser.core;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 平台能力元数据目录 (Single Source of Truth)
 * 数据源严格对齐 media-platform/src/catalog.json，绝不硬编码平台地址或使用模糊匹配
 */
public class PlatformCatalog {

    private static final String TAG = "PlatformCatalog";

    public static class Entry {
        public final String key;
        public final String code;
        public final String name;
        public final String url;
        public final JSONObject definition;
        public final JSONObject authorizationEntries;
        public final List<String> origins;
        public final List<String> responsePaths;
        public final List<String> documentPaths;
        public final List<String> storageKeys;
        public final boolean accountInfo;
        public final long settleMs;

        public Entry forAuthorization(String entryKey) {
            if (authorizationEntries == null || TextUtils.isEmpty(entryKey)) return this;
            JSONObject entry = authorizationEntries.optJSONObject(entryKey);
            if (entry == null) throw new IllegalArgumentException("授权入口无效，请重新选择。");
            try {
                JSONObject selected = new JSONObject(definition.toString());
                selected.put("url", entry.getString("url"));
                return new Entry(selected);
            } catch (org.json.JSONException error) {
                throw new IllegalArgumentException("平台授权入口配置无效。");
            }
        }

        public Entry(JSONObject json) {
            this.definition = json;
            this.authorizationEntries = json.optJSONObject("authorizationEntries");
            this.key = json.optString("key", "").trim();
            this.code = json.optString("code", "").trim();
            this.name = json.optString("name", "").trim();
            this.url = json.optString("url", "").trim();

            List<String> originsList = new ArrayList<>();
            JSONArray originsArr = json.optJSONArray("origins");
            if (originsArr != null) {
                for (int i = 0; i < originsArr.length(); i++) {
                    String o = originsArr.optString(i, "").trim();
                    if (!TextUtils.isEmpty(o)) originsList.add(o);
                }
            }
            this.origins = Collections.unmodifiableList(originsList);

            List<String> respPathsList = new ArrayList<>();
            JSONArray respPathsArr = json.optJSONArray("responsePaths");
            if (respPathsArr != null) {
                for (int i = 0; i < respPathsArr.length(); i++) {
                    String p = respPathsArr.optString(i, "").trim();
                    if (!TextUtils.isEmpty(p)) respPathsList.add(p);
                }
            } else if (json.has("responsePath")) {
                String p = json.optString("responsePath", "").trim();
                if (!TextUtils.isEmpty(p)) respPathsList.add(p);
            }
            this.responsePaths = Collections.unmodifiableList(respPathsList);

            List<String> docPathsList = new ArrayList<>();
            JSONArray docPathsArr = json.optJSONArray("documentPaths");
            if (docPathsArr != null) {
                for (int i = 0; i < docPathsArr.length(); i++) {
                    String p = docPathsArr.optString(i, "").trim();
                    if (!TextUtils.isEmpty(p)) docPathsList.add(p);
                }
            }
            this.documentPaths = Collections.unmodifiableList(docPathsList);

            List<String> storageKeysList = new ArrayList<>();
            JSONArray storageKeysArr = json.optJSONArray("storageKeys");
            if (storageKeysArr != null) {
                for (int i = 0; i < storageKeysArr.length(); i++) {
                    String k = storageKeysArr.optString(i, "").trim();
                    if (!TextUtils.isEmpty(k)) storageKeysList.add(k);
                }
            }
            this.storageKeys = Collections.unmodifiableList(storageKeysList);

            this.accountInfo = json.optBoolean("accountInfo", false);
            this.settleMs = json.optLong("settleMs", 0);
        }
    }

    private static final Map<String, Entry> sEntries = new LinkedHashMap<>();
    private static volatile boolean sLoaded = false;

    /**
     * 初始化加载 Assets 中的平台目录
     */
    public static synchronized void ensureLoaded(Context context) {
        if (sLoaded && !sEntries.isEmpty()) return;
        if (context == null) return;

        try {
            String jsonStr = null;
            try (InputStream is = context.getAssets().open("platform-catalog.json")) {
                byte[] buffer = new byte[is.available()];
                int read = is.read(buffer);
                if (read > 0) {
                    jsonStr = new String(buffer, 0, read, StandardCharsets.UTF_8);
                }
            }

            if (!TextUtils.isEmpty(jsonStr)) {
                loadFromJson(jsonStr);
                sLoaded = true;
                Log.i(TAG, "Successfully loaded " + sEntries.size() + " platforms from platform-catalog.json");
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to load platform-catalog.json from assets: " + e.getMessage(), e);
        }
    }

    /**
     * 从 JSON 文本解析目录
     */
    public static synchronized void loadFromJson(String jsonStr) {
        try {
            JSONArray arr = new JSONArray(jsonStr);
            sEntries.clear();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj != null) {
                    Entry entry = new Entry(obj);
                    if (!TextUtils.isEmpty(entry.key)) {
                        sEntries.put(entry.key.toLowerCase(), entry);
                    }
                }
            }
            sLoaded = true;
        } catch (Exception e) {
            Log.e(TAG, "Error parsing platform catalog JSON: " + e.getMessage(), e);
        }
    }

    /**
     * 按精确平台标识查询平台配置 (绝对禁止模糊匹配)
     */
    public static Entry get(String key) {
        if (TextUtils.isEmpty(key)) return null;
        return sEntries.get(key.trim().toLowerCase());
    }

    /**
     * 判断是否为受支持的平台代码
     */
    public static boolean isSupported(String key) {
        return get(key) != null;
    }

    /**
     * 获取指定平台的官方入口 URL
     */
    public static String getUrl(String key) {
        Entry entry = get(key);
        return entry != null ? entry.url : null;
    }

    /**
     * 获取指定平台的中文规范名称
     */
    public static String getName(String key) {
        Entry entry = get(key);
        if (entry != null && !TextUtils.isEmpty(entry.name)) {
            return entry.name;
        }
        return !TextUtils.isEmpty(key) ? key : "";
    }

    /**
     * 获取指定平台关联的安全域名 origins
     */
    public static List<String> getOrigins(String key) {
        Entry entry = get(key);
        return entry != null ? entry.origins : Collections.emptyList();
    }

    /**
     * 获取所有受支持的标准平台 key 列表
     */
    public static List<String> getSupportedPlatformKeys() {
        return new ArrayList<>(sEntries.keySet());
    }

    /**
     * 获取所有平台的配置 Entry 列表
     */
    public static List<Entry> getAll() {
        return new ArrayList<>(sEntries.values());
    }
}
