package com.example.cookiebrowser.net;

import android.util.Base64;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Chromium 138 传输层 TLS 指纹 JNI 核心胶水桥接 (Native TLS Bridge)
 * 封装并加载由 uTLS 编译的 libnative_tls.so，提供与桌面端 100% 同构的 Chrome 138 ClientHello 抓取与本地代理。
 */
public class TlsBridge {

    private static final String TAG = "TlsBridge";
    private static boolean isLoaded = false;

    static {
        try {
            System.loadLibrary("native_tls");
            isLoaded = true;
            Log.i(TAG, "Native TLS library (libnative_tls.so) loaded successfully.");
        } catch (Throwable t) {
            Log.e(TAG, "Failed to load libnative_tls.so: " + t.getMessage(), t);
        }
    }

    public static boolean isAvailable() {
        return isLoaded;
    }

    public static class Response {
        public int statusCode = 200;
        public String statusText = "OK";
        public Map<String, List<String>> headers = new HashMap<>();
        public byte[] body = new byte[0];
        public String error = null;

        public String getHeader(String name) {
            if (headers == null || name == null) return null;
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (name.equalsIgnoreCase(entry.getKey())) {
                    List<String> list = entry.getValue();
                    if (list != null && !list.isEmpty()) {
                        return list.get(0);
                    }
                }
            }
            return null;
        }

        public List<String> getHeaders(String name) {
            if (headers == null || name == null) return new ArrayList<>();
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (name.equalsIgnoreCase(entry.getKey())) {
                    return entry.getValue() != null ? entry.getValue() : new ArrayList<>();
                }
            }
            return new ArrayList<>();
        }

        public Map<String, String> getFlatHeaders() {
            Map<String, String> map = new HashMap<>();
            if (headers != null) {
                for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                    if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                        map.put(entry.getKey(), entry.getValue().get(0));
                    }
                }
            }
            return map;
        }

        public String getMimeType() {
            String ct = getHeader("content-type");
            if (ct != null) {
                int semi = ct.indexOf(';');
                if (semi > 0) return ct.substring(0, semi).trim();
                return ct.trim();
            }
            return "text/html";
        }

        public String getEncoding() {
            String ct = getHeader("content-type");
            if (ct != null && ct.toLowerCase().contains("charset=")) {
                int idx = ct.toLowerCase().indexOf("charset=");
                String enc = ct.substring(idx + 8).trim();
                int semi = enc.indexOf(';');
                if (semi > 0) enc = enc.substring(0, semi).trim();
                return enc;
            }
            return "utf-8";
        }
    }

    public static native String nativeGetVersion(String ua);
    public static native String nativeGetJa4(String ua);
    public static native void nativeSetActiveUserAgent(String ua);
    public static native int nativeStartProxy(int requestedPort);
    public static native int nativeGetProxyPort();
    public static native void nativeStopProxy();
    public static native byte[] nativeExecuteRequest(String url, String method, String headersJson, byte[] body);

    public static String getVersion() {
        return getVersion(null);
    }

    public static String getVersion(String ua) {
        if (!isLoaded) return "unavailable";
        try {
            return nativeGetVersion(ua);
        } catch (Throwable t) {
            return "error: " + t.getMessage();
        }
    }

    public static String getJa4() {
        return getJa4(null);
    }

    public static String getJa4(String ua) {
        if (!isLoaded) return "unknown";
        try {
            return nativeGetJa4(ua);
        } catch (Throwable t) {
            return "error: " + t.getMessage();
        }
    }

    public static void setActiveUserAgent(String ua) {
        if (!isLoaded || ua == null) return;
        try {
            nativeSetActiveUserAgent(ua);
        } catch (Throwable ignored) {}
    }

    public static int startProxy(int port) {
        if (!isLoaded) return -1;
        try {
            return nativeStartProxy(port);
        } catch (Throwable t) {
            Log.e(TAG, "Error starting native proxy: " + t.getMessage());
            return -1;
        }
    }

    public static int getProxyPort() {
        if (!isLoaded) return 0;
        try {
            return nativeGetProxyPort();
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void stopProxy() {
        if (!isLoaded) return;
        try {
            nativeStopProxy();
        } catch (Throwable ignored) {}
    }

    public static Response executeRequest(String url, String method, Map<String, String> headers, byte[] body) {
        if (!isLoaded) {
            Response err = new Response();
            err.statusCode = 503;
            err.statusText = "Native TLS Unavailable";
            err.error = "Native library not loaded";
            return err;
        }

        try {
            JSONObject headersJson = new JSONObject();
            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    if (entry.getKey() != null && entry.getValue() != null) {
                        headersJson.put(entry.getKey(), entry.getValue());
                    }
                }
            }

            byte[] resBytes = nativeExecuteRequest(
                    url,
                    method != null ? method : "GET",
                    headersJson.toString(),
                    body != null ? body : new byte[0]
            );

            if (resBytes == null || resBytes.length == 0) {
                Response err = new Response();
                err.statusCode = 502;
                err.statusText = "Bad Gateway";
                err.error = "Empty response from native TLS engine";
                return err;
            }

            String jsonStr = new String(resBytes, StandardCharsets.UTF_8);
            JSONObject obj = new JSONObject(jsonStr);

            Response resp = new Response();
            resp.statusCode = obj.optInt("statusCode", 200);
            resp.statusText = obj.optString("statusText", "OK");
            resp.error = obj.optString("error", null);

            if (obj.has("headers")) {
                JSONObject hObj = obj.getJSONObject("headers");
                Iterator<String> keys = hObj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    JSONArray arr = hObj.optJSONArray(k);
                    List<String> list = new ArrayList<>();
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            list.add(arr.optString(i));
                        }
                    } else {
                        list.add(hObj.optString(k));
                    }
                    resp.headers.put(k, list);
                }
            }

            if (obj.has("body")) {
                String bodyBase64 = obj.optString("body");
                if (bodyBase64 != null && !bodyBase64.isEmpty()) {
                    resp.body = Base64.decode(bodyBase64, Base64.DEFAULT);
                }
            }

            return resp;
        } catch (Throwable t) {
            Log.e(TAG, "executeRequest exception: " + t.getMessage(), t);
            Response err = new Response();
            err.statusCode = 502;
            err.statusText = "Execution Error";
            err.error = t.getMessage();
            return err;
        }
    }
}
