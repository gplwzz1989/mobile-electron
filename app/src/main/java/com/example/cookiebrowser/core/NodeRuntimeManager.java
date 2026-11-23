package com.example.cookiebrowser.core;

import android.content.Context;
import android.content.res.AssetManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Mobile Electron - Node.js 运行时生命周期与通信管理器
 * 负责应用级单例持有、Native 线程调度、资产同步以及与 Node 业务层的全双工消息通信
 */
public class NodeRuntimeManager {

    private static final String TAG = "NodeRuntimeManager";

    public enum State {
        IDLE,
        STARTING,
        RUNNING,
        STOPPED,
        ERROR
    }

    public interface NodeRpcCallback {
        void onSuccess(JSONObject result);
        void onError(String error);
    }

    public interface NodeEventListener {
        void onEvent(String event, JSONObject payload);
    }

    private static volatile NodeRuntimeManager sInstance;
    private static boolean sLibrariesLoaded = false;

    static {
        try {
            Log.i(TAG, "Loading native library libc++_shared.so...");
            try {
                System.loadLibrary("c++_shared");
                Log.i(TAG, "Successfully loaded libc++_shared.so");
            } catch (Throwable t) {
                Log.w(TAG, "libc++_shared.so load warning: " + t.getMessage());
            }

            Log.i(TAG, "Loading native library libnode.so...");
            System.loadLibrary("node");
            Log.i(TAG, "Successfully loaded libnode.so");

            Log.i(TAG, "Loading native library libnode-bridge.so...");
            System.loadLibrary("node-bridge");
            Log.i(TAG, "Successfully loaded libnode-bridge.so");

            sLibrariesLoaded = true;
        } catch (Throwable t) {
            sLibrariesLoaded = false;
            Log.e(TAG, "Failed to load native node libraries", t);
        }
    }

    private Context mAppContext;
    private volatile State mState = State.IDLE;
    private String mErrorMessage = "";
    private Thread mNodeThread;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    private final Map<String, NodeRpcCallback> mPendingRpcRequests = new ConcurrentHashMap<>();
    private final Map<String, CopyOnWriteArrayList<NodeEventListener>> mEventListeners = new ConcurrentHashMap<>();

    private JSONObject mNodeReadyInfo = null;

    public static NodeRuntimeManager getInstance() {
        if (sInstance == null) {
            synchronized (NodeRuntimeManager.class) {
                if (sInstance == null) {
                    sInstance = new NodeRuntimeManager();
                }
            }
        }
        return sInstance;
    }

    private NodeRuntimeManager() {}

    /**
     * 初始化并启动 Node.js 运行时
     */
    public synchronized void start(Context context) {
        if (mState == State.RUNNING || mState == State.STARTING) {
            Log.i(TAG, "NodeRuntime is already in state: " + mState);
            return;
        }

        if (!sLibrariesLoaded) {
            mState = State.ERROR;
            mErrorMessage = "Native libraries (libnode/libnode-bridge) are not available.";
            Log.e(TAG, mErrorMessage);
            return;
        }

        mAppContext = context.getApplicationContext();
        mState = State.STARTING;

        new Thread(() -> {
            try {
                // 1. 同步并解压 nodejs-project 资源到私有目录
                File targetDir = new File(mAppContext.getFilesDir(), "nodejs-project");
                syncAssetsDirectory("nodejs-project", targetDir);

                File mainJs = new File(targetDir, "main.js");
                File builtinModules = new File(targetDir, "builtin_modules");

                if (!mainJs.exists()) {
                    throw new IOException("Entry script not found: " + mainJs.getAbsolutePath());
                }

                // 2. 注册可写数据目录
                File dataDir = new File(mAppContext.getFilesDir(), "node-data");
                if (!dataDir.exists()) {
                    dataDir.mkdirs();
                }
                registerNodeDataDirPath(dataDir.getAbsolutePath());

                // 3. 启动独立工作线程运行 Node
                mNodeThread = new Thread(() -> {
                    try {
                        String[] args = new String[] {
                                "node",
                                mainJs.getAbsolutePath(),
                                AppConfigManager.getInstance().getConfig().getDefaultUrl(),
                                new File(mAppContext.getNoBackupFilesDir(), "media-publish").getAbsolutePath()
                        };
                        Log.i(TAG, "Starting Node.js main thread with entry: " + mainJs.getAbsolutePath());
                        mState = State.RUNNING;
                        int exitCode = startNodeWithArguments(args, builtinModules.getAbsolutePath(), true);
                        mState = State.STOPPED;
                        Log.i(TAG, "Node.js main thread exited with code: " + exitCode);
                    } catch (Throwable t) {
                        mState = State.ERROR;
                        mErrorMessage = t.getMessage();
                        Log.e(TAG, "Node.js execution failed: " + t.getMessage(), t);
                    }
                }, "MobileElectron-NodeWorker");

                mNodeThread.start();

            } catch (Exception e) {
                mState = State.ERROR;
                mErrorMessage = e.getMessage();
                Log.e(TAG, "Failed to start NodeRuntime: " + e.getMessage(), e);
            }
        }, "MobileElectron-NodeInit").start();
    }

    /**
     * 发送异步 RPC 请求到 Node.js 并等待返回（默认 30 秒超时）
     */
    public void invokeRpc(String action, JSONObject params, NodeRpcCallback callback) {
        invokeRpc(action, params, 30000L, callback);
    }

    /**
     * 发送异步 RPC 请求到 Node.js 并等待返回（指定自定义超时，单位毫秒）
     */
    public void invokeRpc(String action, JSONObject params, long timeoutMs, NodeRpcCallback callback) {
        if (mState != State.RUNNING && mState != State.STARTING) {
            if (callback != null) {
                callback.onError("Node.js runtime is not running (Current state: " + mState + ")");
            }
            return;
        }

        String requestId = UUID.randomUUID().toString();
        if (callback != null) {
            mPendingRpcRequests.put(requestId, callback);

            // 超时保护
            long actualTimeout = timeoutMs > 0 ? timeoutMs : 30000L;
            mMainHandler.postDelayed(() -> {
                NodeRpcCallback cb = mPendingRpcRequests.remove(requestId);
                if (cb != null) {
                    cb.onError("Node.js RPC request timed out: " + action);
                }
            }, actualTimeout);
        }

        try {
            JSONObject req = new JSONObject();
            req.put("id", requestId);
            req.put("action", action);
            req.put("params", params != null ? params : new JSONObject());
            sendMessageToNodeChannel("_RPC_", req.toString());
        } catch (JSONException e) {
            if (callback != null) {
                mPendingRpcRequests.remove(requestId);
                callback.onError("Failed to build RPC payload: " + e.getMessage());
            }
        }
    }

    /**
     * 发送普通事件到 Node.js 通道
     */
    public void sendEvent(String event, JSONObject payload) {
        try {
            JSONObject envelope = new JSONObject();
            envelope.put("event", event);
            envelope.put("payload", payload != null ? payload.toString() : "{}");
            sendMessageToNodeChannel("_EVENTS_", envelope.toString());
        } catch (JSONException e) {
            Log.e(TAG, "Failed to send event to Node: " + e.getMessage());
        }
    }

    /**
     * 注册 Node.js 事件监听器
     */
    public void registerEventListener(String event, NodeEventListener listener) {
        mEventListeners.computeIfAbsent(event, k -> new CopyOnWriteArrayList<>()).add(listener);
    }

    public void unregisterEventListener(String event, NodeEventListener listener) {
        CopyOnWriteArrayList<NodeEventListener> list = mEventListeners.get(event);
        if (list != null) {
            list.remove(listener);
        }
    }

    /**
     * 供 Native C++ 层的 rcv_message 回调
     */
    public static void onNodeMessageReceived(String channelName, String message) {
        NodeRuntimeManager manager = getInstance();
        if (manager != null) {
            manager.handleIncomingMessage(channelName, message);
        }
    }

    private void handleIncomingMessage(String channelName, String message) {
        if ("_RPC_".equals(channelName)) {
            handleRpcResponse(message);
        } else if ("_EVENTS_".equals(channelName)) {
            handleEventMessage(message);
        } else {
            Log.d(TAG, "Received raw message on channel [" + channelName + "]: " + message);
        }
    }

    private void handleRpcResponse(String message) {
        try {
            JSONObject res = new JSONObject(message);
            String id = res.optString("id");
            boolean ok = res.optBoolean("ok", false);

            NodeRpcCallback callback = mPendingRpcRequests.remove(id);
            if (callback != null) {
                mMainHandler.post(() -> {
                    if (ok) {
                        JSONObject data = res.optJSONObject("data");
                        callback.onSuccess(data != null ? data : new JSONObject());
                    } else {
                        String error = res.optString("error", "Unknown error in Node.js");
                        callback.onError(error);
                    }
                });
            }
        } catch (JSONException e) {
            Log.e(TAG, "Failed to parse RPC response: " + e.getMessage());
        }
    }

    private void handleEventMessage(String message) {
        try {
            JSONObject envelope = new JSONObject(message);
            String event = envelope.optString("event");
            String payloadStr = envelope.optString("payload");
            JSONObject payload = payloadStr.isEmpty() ? new JSONObject() : new JSONObject(payloadStr);

            if ("ready".equals(event)) {
                mNodeReadyInfo = payload;
                Log.i(TAG, "Node.js reported READY: " + payload.toString());
            }

            CopyOnWriteArrayList<NodeEventListener> listeners = mEventListeners.get(event);
            if (listeners != null) {
                mMainHandler.post(() -> {
                    for (NodeEventListener listener : listeners) {
                        listener.onEvent(event, payload);
                    }
                });
            }
        } catch (JSONException e) {
            Log.e(TAG, "Failed to parse event message: " + e.getMessage());
        }
    }

    public State getState() {
        return mState;
    }

    public boolean isRunning() {
        return mState == State.RUNNING;
    }

    public JSONObject getStatusInfo() {
        JSONObject status = new JSONObject();
        try {
            status.put("state", mState.name());
            status.put("abi", sLibrariesLoaded ? getCurrentABIName() : "unknown");
            status.put("error", mErrorMessage);
            if (mNodeReadyInfo != null) {
                status.put("nodeInfo", mNodeReadyInfo);
            }
        } catch (JSONException ignored) {}
        return status;
    }

    // ==================== 资产递归解压逻辑 ====================

    private void syncAssetsDirectory(String assetPath, File targetDir) throws IOException {
        AssetManager assetManager = mAppContext.getAssets();
        String[] assets = assetManager.list(assetPath);
        if (assets == null || assets.length == 0) {
            // 是单个文件，执行拷贝
            copyAssetFile(assetPath, targetDir);
        } else {
            // 是目录
            if (!targetDir.exists()) {
                targetDir.mkdirs();
            }
            for (String file : assets) {
                String subAssetPath = assetPath.isEmpty() ? file : assetPath + "/" + file;
                File subTarget = new File(targetDir, file);
                syncAssetsDirectory(subAssetPath, subTarget);
            }
        }
    }

    private void copyAssetFile(String assetPath, File targetFile) throws IOException {
        File parent = targetFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (InputStream in = mAppContext.getAssets().open(assetPath);
             OutputStream out = new FileOutputStream(targetFile)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
        }
    }

    // ==================== Native 方法声明 ====================

    public static native void sendMessageToNodeChannel(String channelName, String msg);
    public static native String getCurrentABIName();
    public static native void registerNodeDataDirPath(String dataDir);
    public static native int startNodeWithArguments(String[] arguments, String modulesPath, boolean redirectOutputToLogcat);
}
