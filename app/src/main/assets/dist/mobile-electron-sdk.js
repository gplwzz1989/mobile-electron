var MobileElectronFacade = (() => {
  var __defProp = Object.defineProperty;
  var __getOwnPropDesc = Object.getOwnPropertyDescriptor;
  var __getOwnPropNames = Object.getOwnPropertyNames;
  var __hasOwnProp = Object.prototype.hasOwnProperty;
  var __export = (target, all) => {
    for (var name in all)
      __defProp(target, name, { get: all[name], enumerable: true });
  };
  var __copyProps = (to, from, except, desc) => {
    if (from && typeof from === "object" || typeof from === "function") {
      for (let key of __getOwnPropNames(from))
        if (!__hasOwnProp.call(to, key) && key !== except)
          __defProp(to, key, { get: () => from[key], enumerable: !(desc = __getOwnPropDesc(from, key)) || desc.enumerable });
    }
    return to;
  };
  var __toCommonJS = (mod) => __copyProps(__defProp({}, "__esModule", { value: true }), mod);

  // src/index.ts
  var index_exports = {};
  __export(index_exports, {
    AppModule: () => AppModule,
    BatteryModule: () => BatteryModule,
    BiometricsModule: () => BiometricsModule,
    BrowserModule: () => BrowserModule,
    CameraModule: () => CameraModule,
    ClipboardModule: () => ClipboardModule,
    CookieModule: () => CookieModule,
    DebugModule: () => DebugModule,
    DeviceModule: () => DeviceModule,
    DialogModule: () => DialogModule,
    FileModule: () => FileModule,
    HapticsModule: () => HapticsModule,
    HotUpdateModule: () => HotUpdateModule,
    IpcModule: () => IpcModule,
    KeyboardModule: () => KeyboardModule,
    MobileElectron: () => MobileElectron,
    MobileElectronClient: () => MobileElectronClient,
    MockEngine: () => MockEngine,
    NetworkModule: () => NetworkModule,
    NodeModule: () => NodeModule,
    NotificationModule: () => NotificationModule,
    Page: () => Page,
    ScreenModule: () => ScreenModule,
    SecureStorageModule: () => SecureStorageModule,
    StatusBarModule: () => StatusBarModule,
    StorageModule: () => StorageModule,
    TabBarModule: () => TabBarModule,
    WindowModule: () => WindowModule,
    createDesktopBridge: () => createDesktopBridge,
    default: () => index_default,
    electron: () => electron,
    mobileElectron: () => mobileElectron
  });

  // src/mock.ts
  var _MockEngine = class _MockEngine {
    static addMockEventListener(handler) {
      _MockEngine.eventHandlers.add(handler);
      return () => _MockEngine.eventHandlers.delete(handler);
    }
    static emitMockEvent(eventName, data) {
      _MockEngine.eventHandlers.forEach((fn) => {
        try {
          fn(eventName, data);
        } catch (e) {
        }
      });
      if (typeof _MockEngine.onMockEvent === "function") {
        try {
          _MockEngine.onMockEvent(eventName, data);
        } catch (e) {
        }
      }
    }
    static parseAutoCloseMs(params = {}, background) {
      var _a;
      if (!background) return 0;
      const raw = (_a = params == null ? void 0 : params.autoclose_time) != null ? _a : params == null ? void 0 : params.auto_closetime;
      const sec = raw !== void 0 && raw !== null && raw !== "" ? Number(raw) : 0;
      return Number.isFinite(sec) && sec > 0 ? Math.round(sec * 1e3) : 0;
    }
    static scheduleMockAutoClose(tabId, delayMs) {
      if (!(delayMs > 0)) return;
      const prev = _MockEngine.mockAutoCloseTimers.get(tabId);
      if (prev) clearTimeout(prev);
      const timer = setTimeout(() => {
        _MockEngine.mockAutoCloseTimers.delete(tabId);
        if (!_MockEngine.mockTabs.has(tabId)) return;
        _MockEngine.mockTabs.delete(tabId);
        _MockEngine.emitMockEvent("tabs:changed", {
          tabs: Array.from(_MockEngine.mockTabs.values()),
          activeId: "main",
          timestamp: Date.now()
        });
      }, delayMs);
      if (typeof (timer == null ? void 0 : timer.unref) === "function") timer.unref();
      _MockEngine.mockAutoCloseTimers.set(tabId, timer);
    }
    static mockInvoke(module, action, params = {}) {
      var _a, _b, _c, _d, _e, _f, _g, _h, _i, _j, _k;
      console.warn(`[MobileElectron Mock] (${module}.${action}) called outside of native container. Returning mock fallback.`, params);
      switch (`${module}.${action}`) {
        case "system.getRuntime":
        case "system.runtime":
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            message: "\u83B7\u53D6\u7CFB\u7EDF\u8FD0\u884C\u65F6\u4FE1\u606F\u6210\u529F",
            platform: "web-mock",
            appName: "Mobile Electron Mock",
            version: "2.0.0",
            protocolVersion: 1,
            shellVersion: 2,
            capabilities: [
              "session-restore-v1",
              "mobile-runtime-v1",
              "biometrics",
              "floating-window",
              "platform-runtime-v3"
            ]
          });
        case "system.controlWindow":
          return Promise.resolve({ ok: true, success: true });
        case "system.getUpdateStatus":
          return Promise.resolve({ ok: true, code: "SUCCESS", status: "idle", currentVersion: "2.0.0" });
        case "system.checkUpdates":
          return Promise.resolve({ ok: true, code: "SUCCESS", hasUpdate: false, message: "\u5F53\u524D\u5DF2\u662F\u6700\u65B0\u7248\u672C" });
        case "system.installUpdate":
          return Promise.resolve({ ok: true, code: "SUCCESS", message: "\u70ED\u66F4\u5C31\u7EEA\uFF0C\u91CD\u542F\u751F\u6548" });
        case "environments.prepareLaunch":
        case "environment.prepareLaunch":
          return Promise.resolve({
            ok: true,
            requestId: "mock_req_" + Date.now(),
            protocol: "desktop-launch-v1",
            scope: (params == null ? void 0 : params.scope) || "default",
            resourceId: (params == null ? void 0 : params.resourceId) || "res_1",
            publicKey: "-----BEGIN PUBLIC KEY-----\nMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA0mockkey...\n-----END PUBLIC KEY-----\n",
            nonce: "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            data: {
              requestId: "mock_req_" + Date.now(),
              protocol: "desktop-launch-v1",
              scope: (params == null ? void 0 : params.scope) || "default",
              resourceId: (params == null ? void 0 : params.resourceId) || "res_1"
            }
          });
        case "environments.launch":
        case "environments.launchEncrypted":
        case "environment.launch":
        case "environment.launchEncrypted": {
          const newId = "tab_env_" + Date.now();
          const background = Boolean((_a = params == null ? void 0 : params.background) != null ? _a : params == null ? void 0 : params.backgroud);
          const autoCloseMs = _MockEngine.parseAutoCloseMs(params, background);
          _MockEngine.mockTabs.set(newId, {
            id: newId,
            tabId: newId,
            title: "\u73AF\u5883\u6807\u7B7E",
            url: "about:blank",
            active: !background,
            isHeadless: background,
            background,
            isFloating: false,
            profileId: `profile_${((_b = params == null ? void 0 : params.envelope) == null ? void 0 : _b.resourceId) || (params == null ? void 0 : params.resourceId) || "res_1"}`
          });
          _MockEngine.scheduleMockAutoClose(newId, autoCloseMs);
          return Promise.resolve({
            ok: true,
            tabId: newId,
            environmentId: ((_c = params == null ? void 0 : params.envelope) == null ? void 0 : _c.resourceId) || (params == null ? void 0 : params.resourceId) || "res_1",
            background,
            data: {
              tabId: newId,
              environmentId: ((_d = params == null ? void 0 : params.envelope) == null ? void 0 : _d.resourceId) || (params == null ? void 0 : params.resourceId) || "res_1",
              background
            }
          });
        }
        case "environments.list":
        case "environment.list":
          return Promise.resolve({
            ok: true,
            environments: [{ id: "main", profileId: "default", active: true }],
            tabs: [{ id: "main", profileId: "default", active: true }],
            data: [{ id: "main", profileId: "default", active: true }]
          });
        case "environments.close":
        case "environments.remove":
        case "environments.update":
        case "environment.close":
        case "environment.remove":
        case "environment.update":
          return Promise.resolve({ ok: true, success: true });
        case "session.observe":
        case "session.open":
        case "sessions.observe":
        case "sessions.open":
          return Promise.resolve({
            ok: true,
            id: "sess_job_" + Date.now(),
            data: { id: "sess_job_" + Date.now() }
          });
        case "session.read":
        case "sessions.read":
          return Promise.resolve({
            ok: true,
            id: (params == null ? void 0 : params.id) || "sess_job_1",
            storageKeys: {},
            data: { id: (params == null ? void 0 : params.id) || "sess_job_1" }
          });
        case "session.capture":
        case "sessions.capture":
          return Promise.resolve({
            ok: true,
            wrappedKey: "bW9ja193cmFwcGVkX2tleQ==",
            iv: "bW9ja19pdg==",
            ciphertext: "bW9ja19jaXBoZXJ0ZXh0",
            tag: "bW9ja190YWc=",
            data: {
              wrappedKey: "bW9ja193cmFwcGVkX2tleQ==",
              iv: "bW9ja19pdg==",
              ciphertext: "bW9ja19jaXBoZXJ0ZXh0",
              tag: "bW9ja190YWc="
            }
          });
        case "session.close":
        case "sessions.close":
          return Promise.resolve({ ok: true, success: true });
        // ================= 多标签 / 页面池 (Tabs) Mock =================
        case "tabs.list":
        case "tab.list": {
          const defaultTabs = [
            { id: "main", tabId: "main", title: "\u4E3B\u63A7\u5236\u53F0", url: "https://app.local", active: true, isHeadless: false, background: false, isFloating: false, profileId: "default" },
            { id: "tab_sub_1", tabId: "tab_sub_1", title: "\u6296\u97F3\u521B\u4F5C\u8005\u4E2D\u5FC3", url: "https://creator.douyin.com", active: false, isHeadless: false, background: false, isFloating: false, profileId: "profile_shop_1" }
          ];
          const allTabs = [...defaultTabs, ...Array.from(_MockEngine.mockTabs.values())];
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            tabs: allTabs,
            data: allTabs,
            activeTabId: "main"
          });
        }
        case "tabs.select":
        case "tabs.activate":
        case "tab.select":
        case "tab.activate": {
          const targetId = (params == null ? void 0 : params.id) || (params == null ? void 0 : params.tabId) || "main";
          _MockEngine.emitMockEvent("tabs:changed", {
            tabs: [{ id: targetId, tabId: targetId, active: true }],
            activeId: targetId,
            timestamp: Date.now()
          });
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            activeId: targetId,
            data: { activeId: targetId }
          });
        }
        case "tabs.close":
        case "tab.close": {
          const targetId = (params == null ? void 0 : params.id) || (params == null ? void 0 : params.tabId);
          if (!targetId) {
            return Promise.resolve({
              ok: false,
              code: "PARAM_INVALID",
              error: "\u53C2\u6570\u7F3A\u5C11\u5F85\u5173\u95ED\u7684\u9875\u9762\u6216\u6807\u7B7E ID"
            });
          }
          if (String(targetId).toLowerCase() === "main") {
            return Promise.resolve({
              ok: false,
              code: "FORBIDDEN",
              error: "\u7981\u6B62\u5173\u95ED\u79FB\u52A8\u7AEF\u4E3B\u5BB9\u5668\u9875\u9762"
            });
          }
          const pendingTimer = _MockEngine.mockAutoCloseTimers.get(targetId);
          if (pendingTimer) {
            clearTimeout(pendingTimer);
            _MockEngine.mockAutoCloseTimers.delete(targetId);
          }
          _MockEngine.mockTabs.delete(targetId);
          _MockEngine.emitMockEvent("tabs:changed", {
            tabs: [{ id: "main", tabId: "main", active: true }, ...Array.from(_MockEngine.mockTabs.values())],
            activeId: "main",
            timestamp: Date.now()
          });
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            closedId: targetId,
            data: { closedId: targetId }
          });
        }
        case "tabs.create":
        case "tab.create": {
          const newId = "tab_created_" + Date.now() + "_" + Math.random().toString(36).slice(2, 6);
          const background = Boolean((_e = params == null ? void 0 : params.background) != null ? _e : params == null ? void 0 : params.backgroud);
          const isHeadless = background || Boolean(params == null ? void 0 : params.isHeadless);
          const autoCloseMs = _MockEngine.parseAutoCloseMs(params, background);
          const createdTab = {
            id: newId,
            tabId: newId,
            title: (params == null ? void 0 : params.title) || (params == null ? void 0 : params.name) || "\u65B0\u6807\u7B7E\u9875",
            url: (params == null ? void 0 : params.url) || "",
            active: !isHeadless,
            isHeadless,
            background,
            isFloating: false,
            profileId: (params == null ? void 0 : params.profile) || (params == null ? void 0 : params.partition) || "default"
          };
          _MockEngine.mockTabs.set(newId, createdTab);
          _MockEngine.scheduleMockAutoClose(newId, autoCloseMs);
          _MockEngine.emitMockEvent("tabs:changed", {
            tabs: [...Array.from(_MockEngine.mockTabs.values())],
            activeId: isHeadless ? "main" : newId,
            timestamp: Date.now()
          });
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            tabId: newId,
            id: newId,
            url: (params == null ? void 0 : params.url) || "",
            isHeadless,
            background,
            data: { tabId: newId, id: newId, isHeadless, background }
          });
        }
        case "tabs.navigate":
        case "tab.navigate":
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            url: (params == null ? void 0 : params.url) || "",
            data: { url: (params == null ? void 0 : params.url) || "" }
          });
        case "tabs.dashboard":
        case "tab.dashboard":
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            activeId: "main",
            data: { activeId: "main" }
          });
        case "tabs.openDevTools":
        case "tab.openDevTools":
        case "tabs.openDevToolsTab":
        case "tab.openDevToolsTab":
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            opened: true,
            data: { opened: true }
          });
        case "tabs.openAuthTab":
        case "tab.openAuthTab":
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            tabId: "mock_tab_auth_" + Math.random().toString(36).substring(2, 8),
            id: "mock_tab_auth_123",
            type: (params == null ? void 0 : params.type) || "custom",
            data: { tabId: "mock_tab_auth_123", type: (params == null ? void 0 : params.type) || "custom" }
          });
        case "tabs.saveAuth":
        case "tab.saveAuth":
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            tabId: (params == null ? void 0 : params.tabId) || "mock_tab_auth_123",
            data: { tabId: (params == null ? void 0 : params.tabId) || "mock_tab_auth_123" }
          });
        // ================= 平台认证与任务调度 (Platform / Tasks) Mock =================
        case "platform.getStatus":
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            platform: "web-mock",
            appName: "Mobile Electron Mock",
            version: "2.0.0",
            protocolVersion: 1,
            shellVersion: 2,
            supportedPlatforms: ["shipinhao", "douyin", "weibo", "bilibili", "kuaishou", "xiaohongshu"],
            taskPollingSupported: true,
            biometricsSupported: true,
            storageIsolationSupported: true,
            data: {
              platform: "web-mock",
              supportedPlatforms: ["shipinhao", "douyin", "weibo", "bilibili", "kuaishou", "xiaohongshu"]
            }
          });
        case "platform.startTask":
        case "platform.startAuth":
        case "tasks.execute":
        case "task.execute": {
          const taskId = "task_mock_" + Date.now();
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            taskId,
            status: "RUNNING",
            platform: (params == null ? void 0 : params.platform) || "douyin",
            data: { taskId, status: "RUNNING" }
          });
        }
        case "platform.pollTask":
        case "tasks.query":
        case "task.query": {
          const taskId = (params == null ? void 0 : params.taskId) || (params == null ? void 0 : params.id) || "task_mock_1";
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            taskId,
            status: "SUCCESS",
            progress: 100,
            result: { authorized: true, profileId: (params == null ? void 0 : params.profileId) || "default" },
            data: { taskId, status: "SUCCESS" }
          });
        }
        case "platform.cancelTask":
        case "platform.cancelAuth":
        case "tasks.cancel":
        case "task.cancel": {
          const taskId = (params == null ? void 0 : params.taskId) || (params == null ? void 0 : params.id) || "task_mock_1";
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            taskId,
            status: "CANCELLED",
            data: { taskId, status: "CANCELLED" }
          });
        }
        case "platform.checkAlive":
          return Promise.resolve({
            ok: true,
            code: 0,
            msg: "\u8D26\u53F7\u6388\u6743\u6709\u6548",
            data: 1
          });
        // ================= 媒体发布 (Media Publish) Mock =================
        case "mediaPublish.capabilities":
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            protocol: "media-publish/1",
            platforms: [
              { platformKey: "douyin", supportedTypes: ["dynamic", "video", "article"] },
              { platformKey: "shipinhao", supportedTypes: ["dynamic", "video", "article"] },
              { platformKey: "kuaishou", supportedTypes: ["dynamic", "video", "article"] },
              { platformKey: "xiaohongshu", supportedTypes: ["dynamic", "video", "article"] },
              { platformKey: "bilibili", supportedTypes: ["dynamic", "video", "article"] },
              { platformKey: "toutiaohao", supportedTypes: ["dynamic", "video", "article"] },
              { platformKey: "baijiahao", supportedTypes: ["dynamic", "video", "article"] },
              { platformKey: "zhihu", supportedTypes: ["dynamic", "video", "article"] },
              { platformKey: "qiehao", supportedTypes: ["dynamic", "video", "article"] },
              { platformKey: "souhuhao", supportedTypes: ["dynamic", "video", "article"] },
              { platformKey: "wangyihao", supportedTypes: ["dynamic", "video", "article"] }
            ]
          });
        case "mediaPublish.allowLocalMedia":
        case "mediaPublish.submit":
        case "mediaPublish.options":
        case "mediaPublish.read":
        case "mediaPublish.cancel":
        case "mediaPublish.resume":
          return Promise.resolve({
            ok: true,
            code: "SUCCESS",
            message: "\u64CD\u4F5C\u6210\u529F",
            data: { admitted: true }
          });
        case "app.getInfo":
          return Promise.resolve({
            appName: "Mobile Electron Web App (Dev Mode)",
            appId: "com.example.mockapp",
            version: "2.0.0-mock",
            framework: "MobileElectron-WebFallback",
            frameworkVersion: "2.0.0",
            multiProfileSupported: false,
            defaultUrl: typeof window !== "undefined" ? window.location.href : "",
            config: {}
          });
        case "app.getConfig":
          return Promise.resolve({});
        case "app.getConfigStatus":
          return Promise.resolve({
            source: "builtin_asset",
            defaultUrl: typeof window !== "undefined" ? window.location.href : "",
            whitelistCount: 8,
            version: "2.0.0-mock"
          });
        case "app.fetchRemoteConfig":
          return Promise.resolve({
            success: true,
            source: "remote_cached",
            config: {
              app: { name: "Mobile Electron (Remote Mock)", version: "2.2.0" },
              security: { whitelist: ["*", "https://*.example.com"] },
              window: { defaultUrl: (params == null ? void 0 : params.url) || "" }
            }
          });
        case "app.applyRemoteConfig":
          return Promise.resolve({ success: true, applied: true });
        case "app.resetRemoteConfig":
          return Promise.resolve({ success: true, source: "builtin_asset" });
        case "app.exit":
          alert("[Mock App Exit] exit() called");
          return Promise.resolve({ success: true });
        case "app.canOpenUrl":
          return Promise.resolve({ canOpen: true });
        case "app.openUrl":
          console.info("[Mock App openUrl]", params == null ? void 0 : params.url, "fallback:", params == null ? void 0 : params.fallbackUrl);
          return Promise.resolve({ success: true });
        case "window.setStatusBar":
        case "window.setFullscreen":
        case "window.setDebugToolbarVisible":
          return Promise.resolve({ success: true });
        case "window.goBack":
          if (typeof window !== "undefined" && window.history) {
            window.history.back();
          }
          return Promise.resolve({ success: true });
        case "window.canGoBack":
          return Promise.resolve({ canGoBack: typeof window !== "undefined" && window.history.length > 1 });
        case "window.reload":
          if (typeof window !== "undefined") {
            window.location.reload();
          }
          return Promise.resolve({ success: true });
        case "window.loadUrl":
          if (typeof window !== "undefined" && params.url) {
            window.location.href = params.url;
          }
          return Promise.resolve({ success: true, url: params.url });
        case "window.createFloatingWindow": {
          const fId = params.id || "mock_float_" + Math.random().toString(36).substring(2, 8);
          const winObj = {
            id: fId,
            url: params.url || "",
            title: params.title || "\u60AC\u6D6E\u753B\u4E2D\u753B",
            width: params.width || 280,
            height: params.height || 200,
            x: params.x !== void 0 ? params.x : 100,
            y: params.y !== void 0 ? params.y : 80,
            isMinimized: false,
            isVisible: true
          };
          _MockEngine.mockFloatingWindows.set(fId, winObj);
          return Promise.resolve({
            success: true,
            id: fId,
            width: winObj.width,
            height: winObj.height,
            x: winObj.x,
            y: winObj.y
          });
        }
        case "window.closeFloatingWindow": {
          const targetId = params.id || _MockEngine.mockFloatingWindows.keys().next().value;
          let deleted = false;
          if (targetId && _MockEngine.mockFloatingWindows.has(targetId)) {
            deleted = _MockEngine.mockFloatingWindows.delete(targetId);
          }
          return Promise.resolve({ success: deleted });
        }
        case "window.setFloatingWindowVisible": {
          const target = _MockEngine.mockFloatingWindows.get(params.id);
          if (target) {
            target.isVisible = params.visible !== false;
            return Promise.resolve({ success: true });
          }
          return Promise.resolve({ success: false });
        }
        case "window.minimizeFloatingWindow": {
          const target = _MockEngine.mockFloatingWindows.get(params.id);
          if (target) {
            target.isMinimized = params.minimized !== false;
            return Promise.resolve({ success: true });
          }
          return Promise.resolve({ success: false });
        }
        case "window.updateFloatingWindow": {
          const target = _MockEngine.mockFloatingWindows.get(params.id);
          if (target) {
            if (params.width !== void 0) target.width = params.width;
            if (params.height !== void 0) target.height = params.height;
            if (params.x !== void 0) target.x = params.x;
            if (params.y !== void 0) target.y = params.y;
            return Promise.resolve({ success: true });
          }
          return Promise.resolve({ success: false });
        }
        case "window.evalFloatingWindow": {
          return Promise.resolve({
            success: true,
            result: "mock_eval_result_for_" + (params.script || "")
          });
        }
        case "window.getFloatingWindowState": {
          const targetId = params.id || _MockEngine.mockFloatingWindows.keys().next().value;
          const target = targetId ? _MockEngine.mockFloatingWindows.get(targetId) : null;
          if (target) {
            return Promise.resolve({ ...target });
          }
          return Promise.reject(new Error("Floating window not found: " + targetId));
        }
        case "ipc.send":
        case "ipc.broadcast": {
          const eventPayload = {
            channel: params.channel,
            senderId: params.senderId || "mock_sender",
            targetId: "all",
            payload: params.payload,
            timestamp: Date.now()
          };
          if (typeof window !== "undefined" && window.__onNativeRpcEvent) {
            window.__onNativeRpcEvent(JSON.stringify({ event: "ipc.message", data: eventPayload }));
          }
          _MockEngine.emitMockEvent("ipc.message", eventPayload);
          return Promise.resolve({ success: true, recipientCount: 1 });
        }
        case "ipc.sendTo": {
          const eventPayload = {
            channel: params.channel,
            senderId: params.senderId || "mock_sender",
            targetId: params.targetId,
            payload: params.payload,
            timestamp: Date.now()
          };
          if (typeof window !== "undefined" && window.__onNativeRpcEvent) {
            window.__onNativeRpcEvent(JSON.stringify({ event: "ipc.message", data: eventPayload }));
          }
          _MockEngine.emitMockEvent("ipc.message", eventPayload);
          return Promise.resolve({ success: true, targetId: params.targetId });
        }
        case "dialog.alert":
          if (typeof window !== "undefined") {
            window.alert(params.message || "");
          }
          return Promise.resolve({ confirmed: true });
        case "dialog.confirm":
          const conf = typeof window !== "undefined" ? window.confirm(params.message || "") : true;
          return Promise.resolve({ confirmed: conf });
        case "dialog.prompt":
          const promptVal = typeof window !== "undefined" ? window.prompt(params.message || "", params.defaultValue || "") : null;
          return Promise.resolve({ confirmed: promptVal !== null, value: promptVal });
        case "storage.set":
          if (typeof localStorage !== "undefined" && params.key) {
            localStorage.setItem("me_" + params.key, params.value || "");
          } else if (params.key) {
            _MockEngine.memoryStorage.set("me_" + params.key, params.value || "");
          }
          return Promise.resolve({ success: true });
        case "storage.get":
          let sVal = null;
          if (typeof localStorage !== "undefined" && params.key) {
            sVal = localStorage.getItem("me_" + params.key);
          } else if (params.key) {
            sVal = _MockEngine.memoryStorage.has("me_" + params.key) ? _MockEngine.memoryStorage.get("me_" + params.key) : null;
          }
          return Promise.resolve({ value: sVal, exists: sVal !== null });
        case "storage.remove":
          if (typeof localStorage !== "undefined" && params.key) {
            localStorage.removeItem("me_" + params.key);
          } else if (params.key) {
            _MockEngine.memoryStorage.delete("me_" + params.key);
          }
          return Promise.resolve({ success: true });
        case "storage.clear":
          if (typeof localStorage !== "undefined") {
            Object.keys(localStorage).filter((k) => k.startsWith("me_")).forEach((k) => localStorage.removeItem(k));
          } else {
            _MockEngine.memoryStorage.clear();
          }
          return Promise.resolve({ success: true });
        case "storage.keys":
          let sKeys = [];
          if (typeof localStorage !== "undefined") {
            sKeys = Object.keys(localStorage).filter((k) => k.startsWith("me_")).map((k) => k.replace("me_", ""));
          } else {
            sKeys = Array.from(_MockEngine.memoryStorage.keys()).filter((k) => k.startsWith("me_")).map((k) => k.replace("me_", ""));
          }
          return Promise.resolve({ keys: sKeys });
        case "file.getPaths":
          return Promise.resolve({ documents: "/mock/documents", cache: "/mock/cache", temp: "/mock/temp" });
        case "file.write":
          return Promise.resolve({ success: true, bytesWritten: (params.content || "").length, fullPath: "/mock/documents/" + params.path });
        case "file.read":
          return Promise.resolve({ content: "Mock file content for " + params.path, size: 24, encoding: params.encoding || "utf8" });
        case "file.exists":
          return Promise.resolve({ exists: true, isFile: true, isDirectory: false });
        case "file.delete":
        case "file.mkdir":
        case "file.download":
          return Promise.resolve({ success: true, size: 1024, fullPath: "/mock/documents/" + (params.destinationPath || "") });
        case "file.list":
          return Promise.resolve({ files: [{ name: "sample.txt", isDirectory: false, size: 100, lastModified: Date.now() }] });
        case "device.toast":
          console.log(`[Toast]: ${params.message}`);
          return Promise.resolve({});
        case "device.getClipboard":
          return Promise.resolve({ text: "" });
        case "device.setClipboard":
          return Promise.resolve({ success: true });
        case "cookie.get":
        case "cookie.getAll":
        case "page.getCookies":
        case "page.getAllCookies": {
          const rawDoc = typeof document !== "undefined" ? document.cookie : "";
          const items = rawDoc.split(";").filter(Boolean).map((p) => {
            const idx = p.indexOf("=");
            const name = idx > -1 ? p.slice(0, idx).trim() : p.trim();
            const value = idx > -1 ? p.slice(idx + 1).trim() : "";
            return {
              name,
              value,
              domain: typeof window !== "undefined" ? window.location.hostname : "localhost",
              path: "/",
              secure: false,
              httpOnly: false
            };
          });
          return Promise.resolve({
            cookies: rawDoc,
            details: items,
            count: items.length,
            profile: params.profile || "default"
          });
        }
        case "cookie.import":
        case "cookie.set":
        case "page.setCookies":
          if (typeof document !== "undefined") {
            if (Array.isArray(params.cookies)) {
              params.cookies.forEach((c) => {
                if (c.name) document.cookie = `${c.name}=${c.value}; path=${c.path || "/"}`;
              });
            } else if (params.input || params.cookies) {
              document.cookie = params.input || params.cookies;
            }
          }
          return Promise.resolve({ count: 1, success: true, profile: params.profile || "default" });
        case "cookie.clear":
          return Promise.resolve({ success: true, profile: params.profile || "default" });
        case "storage.getLocalStorage":
        case "page.getLocalStorage": {
          const data = {};
          if (typeof localStorage !== "undefined") {
            for (let i = 0; i < localStorage.length; i++) {
              const k = localStorage.key(i);
              if (k && !k.startsWith("me_")) data[k] = localStorage.getItem(k) || "";
            }
          }
          return Promise.resolve({ data, count: Object.keys(data).length });
        }
        case "storage.setLocalStorage":
        case "page.setLocalStorage": {
          if (typeof localStorage !== "undefined" && params.data) {
            for (const k of Object.keys(params.data)) {
              localStorage.setItem(k, params.data[k]);
            }
          }
          return Promise.resolve({ success: true });
        }
        case "storage.clearLocalStorage":
        case "page.clearLocalStorage": {
          if (typeof localStorage !== "undefined") {
            localStorage.clear();
          }
          return Promise.resolve({ success: true });
        }
        case "storage.dumpStorage":
        case "page.dumpStorage": {
          const ls = {};
          const ss = {};
          if (typeof localStorage !== "undefined") {
            for (let i = 0; i < localStorage.length; i++) {
              const k = localStorage.key(i);
              if (k) ls[k] = localStorage.getItem(k) || "";
            }
          }
          if (typeof sessionStorage !== "undefined") {
            for (let i = 0; i < sessionStorage.length; i++) {
              const k = sessionStorage.key(i);
              if (k) ss[k] = sessionStorage.getItem(k) || "";
            }
          }
          return Promise.resolve({
            cookies: [],
            cookieString: typeof document !== "undefined" ? document.cookie : "",
            localStorage: ls,
            sessionStorage: ss,
            url: typeof window !== "undefined" ? window.location.href : "",
            profile: params.profile || "default"
          });
        }
        case "network.getStatus": {
          const online = typeof navigator !== "undefined" && typeof navigator.onLine === "boolean" ? navigator.onLine : true;
          return Promise.resolve({
            isConnected: online,
            type: "wifi",
            isMetered: false
          });
        }
        case "network.fetch":
          return Promise.resolve({
            status: 200,
            headers: { "content-type": "application/json" },
            body: JSON.stringify({ message: "Mock native response", params })
          });
        case "page.create": {
          const pageId = "page_mock_" + Date.now() + "_" + Math.random().toString(36).slice(2, 6);
          const background = Boolean((_f = params == null ? void 0 : params.background) != null ? _f : params == null ? void 0 : params.backgroud);
          const autoCloseMs = _MockEngine.parseAutoCloseMs(params, background);
          _MockEngine.mockTabs.set(pageId, {
            id: pageId,
            tabId: pageId,
            url: (params == null ? void 0 : params.url) || "",
            active: false,
            isHeadless: true,
            background,
            isFloating: false,
            profileId: (params == null ? void 0 : params.profile) || "default"
          });
          _MockEngine.scheduleMockAutoClose(pageId, autoCloseMs);
          return Promise.resolve({
            pageId,
            profile: params.profile || "default",
            url: params.url || "",
            background,
            multiProfileSupported: false,
            hardware: params.hardware || {}
          });
        }
        case "page.list":
          return Promise.resolve({
            pages: [
              { pageId: "main", url: typeof window !== "undefined" ? window.location.href : "", title: "Mock Main", isHeadless: false, isForeground: true, profile: "default" }
            ],
            multiProfileSupported: false
          });
        case "page.listProfiles":
          return Promise.resolve({ profiles: ["default"] });
        case "page.deleteProfile":
        case "page.bringToFront":
        case "page.sendToBack":
        case "page.clearData":
        case "page.close":
          return Promise.resolve({ success: true });
        case "page.startDouyinQrLogin":
          return Promise.resolve({ success: true, message: "Mock Douyin QR Login Triggered" });
        case "page.extractQrCode":
          return Promise.resolve({ base64: "" });
        case "page.evaluate":
          return Promise.resolve({ result: null });
        case "tabbar.setItems":
          return Promise.resolve({ success: true, count: ((params == null ? void 0 : params.items) || []).length });
        case "tabbar.show":
        case "tabbar.setVisible":
          return Promise.resolve({ success: true, visible: true });
        case "tabbar.hide":
          return Promise.resolve({ success: true, visible: false });
        case "tabbar.toggle":
          return Promise.resolve({ success: true, visible: true });
        case "tabbar.setSelected":
        case "tabbar.setBadge":
          return Promise.resolve({ success: true });
        case "tabbar.getState":
          return Promise.resolve({ visible: true, selectedId: "tab_0", selectedIndex: 0, items: [] });
        case "debug.show":
        case "debug.hide":
        case "debug.toggle":
        case "debug.setFloatingButtonVisible":
          return Promise.resolve({ success: true, visible: true });
        case "debug.openDevTools":
          if (typeof window !== "undefined" && window.eruda) {
            window.eruda.show();
          }
          return Promise.resolve({ success: true, devtoolsSupported: true, opened: true });
        case "debug.closeDevTools":
          if (typeof window !== "undefined" && window.eruda) {
            window.eruda.hide();
          }
          return Promise.resolve({ success: true, opened: false });
        case "debug.toggleDevTools":
          return Promise.resolve({ success: true });
        case "debug.getInfo":
          return Promise.resolve({ platform: "web-mock", pid: 0 });
        case "hotUpdate.getCurrentVersion":
          return Promise.resolve({
            version: "2.0.0-mock",
            buildNumber: 100,
            isHotUpdated: false,
            source: "builtin",
            description: "Web Mock \u5F00\u53D1\u4EFF\u771F\u73AF\u5883"
          });
        case "hotUpdate.checkForUpdate":
          return Promise.resolve({
            hasUpdate: true,
            currentVersion: "2.0.0-mock",
            currentBuild: 100,
            latestVersion: "2.1.0",
            latestBuild: 210,
            packageUrl: "http://127.0.0.1:8088/bundle-v2.1.0.mep",
            packageHash: "sha256:mock_hash_for_browser_test",
            packageSize: 33075,
            description: "Mock \u6A21\u62DF\u65B0\u7248\u672C\u589E\u91CF\u5305\u53D1\u5E03 (\u70ED\u66F4\u6D4B\u8BD5)",
            mandatory: false,
            diff: {
              isDiffSupported: true,
              canUseDiff: true,
              changedCount: 2,
              reusableCount: 3,
              diffSize: 4890,
              fullPackageSize: 33075,
              savedPercent: 85.2,
              filesBaseUrl: "http://127.0.0.1:8088/files/",
              changedFiles: [
                { path: "index.html", hash: "sha256:mock_html", size: 3200 },
                { path: "assets/index.js", hash: "sha256:mock_js", size: 1690 }
              ]
            }
          });
        case "hotUpdate.downloadAndInstall":
          return Promise.resolve({
            version: "2.1.0",
            buildNumber: 210,
            isHotUpdated: true,
            source: "sandbox",
            updateType: ((_g = params == null ? void 0 : params.diff) == null ? void 0 : _g.canUseDiff) ? "incremental_diff" : "full_package",
            diffFilesCount: ((_h = params == null ? void 0 : params.diff) == null ? void 0 : _h.canUseDiff) ? 2 : 0,
            hash: "sha256:mock_hash_for_browser_test",
            appliedAt: Date.now()
          });
        case "hotUpdate.applyAndReload":
          if (typeof window !== "undefined") {
            window.location.reload();
          }
          return Promise.resolve({ applied: true });
        case "hotUpdate.rollback":
          return Promise.resolve({ rolledBack: true });
        case "haptics.impact":
        case "haptics.notification":
        case "haptics.selection":
        case "haptics.vibrate":
          if (typeof window !== "undefined" && "vibrate" in navigator) {
            navigator.vibrate((params == null ? void 0 : params.duration) || 20);
          }
          return Promise.resolve({ success: true });
        case "biometrics.isAvailable":
          return Promise.resolve({
            available: true,
            supported: true,
            deviceSecure: true,
            hasFingerprint: true,
            hasFace: true,
            biometricType: "face"
          });
        case "biometrics.authenticate":
          const ok = typeof window !== "undefined" ? confirm(`[Mock \u751F\u7269\u8BC6\u522B] ${(params == null ? void 0 : params.title) || "\u9A8C\u8BC1\u8EAB\u4EFD"}
${(params == null ? void 0 : params.description) || "\u6A21\u62DF\u6307\u7EB9/\u9762\u5BB9\u8BC6\u522B\u6210\u529F\uFF1F"}`) : true;
          if (ok) {
            return Promise.resolve({ success: true, authenticated: true });
          } else {
            return Promise.reject(new Error("\u7528\u6237\u53D6\u6D88\u4E86\u751F\u7269\u8BC6\u522B (Mock)"));
          }
        case "secureStorage.setItem": {
          const k = "sec_" + ((params == null ? void 0 : params.key) || "");
          if (typeof sessionStorage !== "undefined") {
            sessionStorage.setItem(k, (params == null ? void 0 : params.value) || "");
          } else {
            _MockEngine.memorySecureStorage.set(k, (params == null ? void 0 : params.value) || "");
          }
          return Promise.resolve({ success: true });
        }
        case "secureStorage.getItem": {
          const k = "sec_" + ((params == null ? void 0 : params.key) || "");
          let val = null;
          if (typeof sessionStorage !== "undefined") {
            val = sessionStorage.getItem(k);
          } else {
            val = _MockEngine.memorySecureStorage.has(k) ? _MockEngine.memorySecureStorage.get(k) : null;
          }
          return Promise.resolve({ value: val, exists: val !== null });
        }
        case "secureStorage.removeItem": {
          const k = "sec_" + ((params == null ? void 0 : params.key) || "");
          if (typeof sessionStorage !== "undefined") {
            sessionStorage.removeItem(k);
          } else {
            _MockEngine.memorySecureStorage.delete(k);
          }
          return Promise.resolve({ success: true });
        }
        case "secureStorage.clear": {
          if (typeof sessionStorage !== "undefined") {
            const toDel = [];
            for (let i = 0; i < sessionStorage.length; i++) {
              const k = sessionStorage.key(i);
              if (k && k.startsWith("sec_")) toDel.push(k);
            }
            toDel.forEach((k) => sessionStorage.removeItem(k));
          }
          return Promise.resolve({ success: true });
        }
        case "secureStorage.getAllKeys": {
          const keys = [];
          if (typeof sessionStorage !== "undefined") {
            for (let i = 0; i < sessionStorage.length; i++) {
              const k = sessionStorage.key(i);
              if (k && k.startsWith("sec_")) keys.push(k.substring(4));
            }
          }
          return Promise.resolve({ keys });
        }
        case "camera.takePhoto":
        case "camera.pickImage":
          return Promise.resolve({
            base64: "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==",
            width: 640,
            height: 480
          });
        case "camera.scanBarcode":
          const mockCode = prompt("[Mock \u6A21\u62DF\u626B\u7801] \u8BF7\u8F93\u5165\u626B\u7801\u7ED3\u679C\u5B57\u7B26\u4E32:", "https://mobile-electron.dev/scanned-sample");
          if (mockCode !== null) {
            return Promise.resolve({ text: mockCode, format: "QR_CODE" });
          } else {
            return Promise.reject(new Error("\u7528\u6237\u53D6\u6D88\u4E86\u626B\u7801 (Mock)"));
          }
        case "clipboard.readText":
          return Promise.resolve({ text: _MockEngine.mockClipboardText || "" });
        case "clipboard.writeText":
          _MockEngine.mockClipboardText = (params == null ? void 0 : params.text) || "";
          return Promise.resolve({ success: true });
        case "clipboard.hasText":
          return Promise.resolve({ hasText: Boolean(_MockEngine.mockClipboardText) });
        case "clipboard.clear":
          _MockEngine.mockClipboardText = "";
          return Promise.resolve({ success: true });
        case "notification.show": {
          const notifId = (params == null ? void 0 : params.id) || "mock_notif_" + Date.now();
          console.info("[Mock Notification]", params == null ? void 0 : params.title, (params == null ? void 0 : params.body) || (params == null ? void 0 : params.message));
          return Promise.resolve({ success: true, id: notifId });
        }
        case "notification.cancel":
        case "notification.cancelAll":
          return Promise.resolve({ success: true });
        case "notification.areNotificationsEnabled":
          return Promise.resolve({ enabled: true });
        // ================= 状态栏 Mock =================
        case "statusBar.setStyle":
        case "statusBar.setColor":
        case "statusBar.setTransparent":
        case "statusBar.show":
        case "statusBar.hide":
          return Promise.resolve({ success: true });
        case "statusBar.getInfo":
          return Promise.resolve({ height: 24 });
        // ================= 屏幕与显示控制 Mock =================
        case "screen.setOrientation":
          return Promise.resolve({ success: true, orientation: (params == null ? void 0 : params.orientation) || "portrait" });
        case "screen.getOrientation":
          return Promise.resolve({ orientation: "portrait" });
        case "screen.setKeepScreenOn":
          return Promise.resolve({ success: true, keepScreenOn: (_i = params == null ? void 0 : params.keepScreenOn) != null ? _i : true });
        case "screen.setBrightness":
          return Promise.resolve({ success: true, brightness: (_j = params == null ? void 0 : params.brightness) != null ? _j : 1 });
        case "screen.getBrightness":
          return Promise.resolve({ brightness: 1 });
        // ================= 软键盘 Mock =================
        case "keyboard.hide":
        case "keyboard.show":
          return Promise.resolve({ success: true });
        case "keyboard.isVisible":
          return Promise.resolve({ visible: false, height: 0 });
        // ================= 电池感知 Mock =================
        case "battery.getStatus":
          return Promise.resolve({
            level: 98,
            isCharging: true,
            plugged: "ac"
          });
        // ================= 设备信息 Mock =================
        case "device.getInfo":
          return Promise.resolve({
            brand: "Google",
            model: "Pixel 8 Pro (Mock)",
            manufacturer: "Google",
            device: "husky",
            systemVersion: "14",
            apiLevel: 34,
            platform: "web-mock",
            screenWidth: typeof window !== "undefined" ? window.innerWidth : 1080,
            screenHeight: typeof window !== "undefined" ? window.innerHeight : 2400,
            density: 2.625,
            densityDpi: 420,
            deviceId: "mock_device_uuid_8888",
            language: "zh",
            country: "CN"
          });
        // ================= 交互与原生分享 Mock =================
        case "dialog.actionSheet":
          return Promise.resolve({
            index: 0,
            value: (params == null ? void 0 : params.options) && params.options.length > 0 ? params.options[0] : "",
            cancelled: false
          });
        case "dialog.share":
          console.info("[Mock Share]", params == null ? void 0 : params.title, params == null ? void 0 : params.text, params == null ? void 0 : params.url);
          return Promise.resolve({ success: true });
        // ================= 文件下载与打开 Mock =================
        case "file.downloadFile":
          return Promise.resolve({
            success: true,
            downloadId: Date.now(),
            fileName: (params == null ? void 0 : params.fileName) || "downloaded_mock.dat"
          });
        case "file.openFile":
          console.info("[Mock Open File]", params == null ? void 0 : params.path, params == null ? void 0 : params.mimeType);
          return Promise.resolve({ success: true, path: (params == null ? void 0 : params.path) || "" });
        // ================= 应用生命周期 Mock =================
        case "app.minimize":
          console.info("[Mock App Minimize] app.minimize() called");
          return Promise.resolve({ success: true });
        case "app.relaunch":
          console.info("[Mock App Relaunch] app.relaunch() called");
          return Promise.resolve({ success: true });
        // ================= Node.js 运行时 Mock =================
        case "node.status":
        case "node.start":
          return Promise.resolve({
            state: "RUNNING",
            abi: "arm64-v8a",
            nodeInfo: {
              status: "ready",
              version: "v22.23.2",
              arch: "arm64",
              pid: 12345,
              dataDir: "/data/user/0/com.xinmeitool.qijie/files/node-data"
            }
          });
        case "node.invoke": {
          const action2 = params == null ? void 0 : params.action;
          if (action2 === "sha256") {
            return Promise.resolve({ input: ((_k = params == null ? void 0 : params.params) == null ? void 0 : _k.text) || "", algorithm: "sha256", hash: "mocked_hash_value" });
          }
          if (action2 === "getSystemInfo") {
            return Promise.resolve({
              nodeVersion: "v22.23.2",
              arch: "arm64",
              platform: "android",
              pid: 12345
            });
          }
          return Promise.resolve({ ok: true, mockResult: true, action: action2 });
        }
        case "node.send":
          return Promise.resolve({ ok: true });
        default:
          return Promise.resolve({ success: true, mock: true });
      }
    }
  };
  _MockEngine.isMockEnabled = true;
  _MockEngine.eventHandlers = /* @__PURE__ */ new Set();
  _MockEngine.memoryStorage = /* @__PURE__ */ new Map();
  _MockEngine.memorySecureStorage = /* @__PURE__ */ new Map();
  _MockEngine.mockFloatingWindows = /* @__PURE__ */ new Map();
  _MockEngine.mockTabs = /* @__PURE__ */ new Map();
  _MockEngine.mockAutoCloseTimers = /* @__PURE__ */ new Map();
  _MockEngine.mockClipboardText = "";
  var MockEngine = _MockEngine;

  // src/client.ts
  var Page = class {
    constructor(pageId, isHeadless, profile = "default", client, hardware) {
      this.pageId = pageId;
      this.isHeadless = isHeadless;
      this.profile = profile;
      this.client = client;
      this.hardware = hardware;
    }
    /**
     * 获取当前页面被注入的硬件参数与设备指纹 (CPU核心数/内存/GPU/屏幕)
     */
    async getHardware() {
      const res = await this.client.invoke("page", "getHardware", { pageId: this.pageId });
      return res.hardware;
    }
    /**
     * 动态修改或重新注入当前页面的硬件参数
     */
    async setHardware(hw) {
      const res = await this.client.invoke("page", "setHardware", { pageId: this.pageId, hardware: hw });
      return res.success;
    }
    /**
     * 导航至指定 URL，等待加载完成
     */
    async goto(url, timeoutMs = 15e3) {
      return this.client.invoke("page", "goto", { pageId: this.pageId, url, timeoutMs });
    }
    /**
     * 将该页面从后台静默运行状态无缝切换至前台全屏展示
     */
    async bringToFront() {
      return this.client.invoke("page", "bringToFront", { pageId: this.pageId });
    }
    /**
     * 将当前页面退回后台隐形运行，切回主页
     */
    async sendToBack() {
      return this.client.invoke("page", "sendToBack", { pageId: this.pageId });
    }
    /**
     * 获取当前页面底层的完整 Cookie 字符串 (a=b; c=d，包含所有 HttpOnly)
     */
    async getCookies(url) {
      const res = await this.client.invoke("page", "getCookies", { pageId: this.pageId, url });
      return res.cookies;
    }
    /**
     * 全量提取当前页面底层的全部 Cookie 结构体对象 (包含所有 HttpOnly、Secure、Domain、Path、Expires)
     */
    async getAllCookies(url) {
      const res = await this.client.invoke("page", "getAllCookies", { pageId: this.pageId, url });
      return res.details || [];
    }
    /**
     * 导入并设置当前页面的 Cookie (精准写入其独立 Profile 分区，支持字符串或 CookieDetail 数组)
     */
    async setCookies(cookies) {
      const payload = { pageId: this.pageId };
      if (Array.isArray(cookies)) {
        payload.cookies = cookies;
      } else {
        payload.cookies = cookies;
        payload.input = cookies;
      }
      const res = await this.client.invoke("page", "setCookies", payload);
      return res.success;
    }
    /**
     * 读取当前页面加载域名下的完整 LocalStorage 键值字典
     */
    async getLocalStorage() {
      const res = await this.client.invoke("page", "getLocalStorage", { pageId: this.pageId });
      return res.data || {};
    }
    /**
     * 向当前页面的 LocalStorage 批量写入键值对
     */
    async setLocalStorage(data) {
      const res = await this.client.invoke("page", "setLocalStorage", { pageId: this.pageId, data });
      return res.success;
    }
    /**
     * 清空当前页面的 LocalStorage
     */
    async clearLocalStorage() {
      const res = await this.client.invoke("page", "clearLocalStorage", { pageId: this.pageId });
      return res.success;
    }
    /**
     * 一键导出当前页面的全量存储快照 (全部含 HttpOnly 的 Cookie + LocalStorage + SessionStorage)
     */
    async dumpStorage() {
      return this.client.invoke("page", "dumpStorage", { pageId: this.pageId });
    }
    /**
     * 清空当前页面对应 Profile 的所有 Cookie 和本地存储 (LocalStorage / IndexedDB)
     */
    async clearData() {
      await this.client.invoke("page", "clearData", { pageId: this.pageId });
    }
    /**
     * 从当前页面渲染的 DOM / Canvas 中抓取二维码图片（返回 Base64 Data URL）
     */
    async extractQrCode(selector) {
      const res = await this.client.invoke("page", "extractQrCode", {
        pageId: this.pageId,
        selector: selector || 'img[src*="qr"], img.qrcode, canvas.qrcode, #qrcode img, #qrcode canvas'
      });
      return res.base64;
    }
    /**
     * 在目标页面上下文执行任意 JavaScript 脚本并取回返回值
     */
    async evaluate(script) {
      const res = await this.client.invoke("page", "evaluate", { pageId: this.pageId, script });
      return res.result;
    }
    /**
     * 监听当前页面触发的网络响应
     */
    onResponse(urlPattern, callback) {
      return this.client.on("network:responseCaptured", (evt) => {
        if (evt.pageId === this.pageId && (!urlPattern || evt.url.includes(urlPattern))) {
          callback(evt);
        }
      });
    }
    /**
     * 关闭并从原生内存中销毁该 WebView 实例
     */
    async close() {
      return this.client.invoke("page", "close", { pageId: this.pageId });
    }
  };
  var MobileElectronClient = class {
    constructor() {
      this.pendingRequests = /* @__PURE__ */ new Map();
      this.eventListeners = /* @__PURE__ */ new Map();
      this.platform = this.detectPlatform();
      this.initBridgeListener();
      MockEngine.addMockEventListener((eventName, data) => {
        const listeners = this.eventListeners.get(eventName);
        if (listeners) {
          listeners.forEach((fn) => fn(data));
        }
      });
    }
    get currentPlatform() {
      return this.platform;
    }
    get isRunningInContainer() {
      return this.platform === "android" || this.platform === "ios";
    }
    detectPlatform() {
      var _a, _b;
      if (typeof window === "undefined") return "unknown";
      if (window.AndroidBridge) return "android";
      if ((_b = (_a = window.webkit) == null ? void 0 : _a.messageHandlers) == null ? void 0 : _b.NativeBridge) return "ios";
      return "web-mock";
    }
    initBridgeListener() {
      if (typeof window === "undefined") return;
      const prevResponse = window.__onNativeRpcResponse;
      window.__onNativeRpcResponse = (responseJson) => {
        if (typeof prevResponse === "function") {
          try {
            prevResponse(responseJson);
          } catch (e) {
          }
        }
        try {
          const response = typeof responseJson === "string" ? JSON.parse(responseJson) : responseJson;
          const pending = this.pendingRequests.get(response.id);
          if (pending) {
            clearTimeout(pending.timer);
            this.pendingRequests.delete(response.id);
            if (response.code === 200) {
              pending.resolve(response.data);
            } else {
              pending.reject(new Error(`[NativeError ${response.code}] ${response.message}`));
            }
          }
        } catch (err) {
          console.error("[MobileElectron] Failed to parse native response:", err);
        }
      };
      const prevEvent = window.__onNativeRpcEvent;
      window.__onNativeRpcEvent = (eventJson) => {
        if (typeof prevEvent === "function") {
          try {
            prevEvent(eventJson);
          } catch (e) {
          }
        }
        try {
          const event = typeof eventJson === "string" ? JSON.parse(eventJson) : eventJson;
          const listeners = this.eventListeners.get(event.event);
          if (listeners) {
            listeners.forEach((fn) => fn(event.data));
          }
        } catch (err) {
          console.error("[MobileElectron] Failed to parse native event:", err);
        }
      };
    }
    invoke(module, action, params = {}, timeoutMs = 15e3) {
      if (!this.isRunningInContainer) {
        return MockEngine.mockInvoke(module, action, params);
      }
      return new Promise((resolve, reject) => {
        const reqId = "rpc_" + Date.now() + "_" + Math.random().toString(36).substr(2, 8);
        const request = {
          id: reqId,
          module,
          action,
          params,
          timestamp: Date.now()
        };
        const timer = setTimeout(() => {
          this.pendingRequests.delete(reqId);
          reject(new Error(`[NativeTimeout] RPC call ${module}.${action} timed out after ${timeoutMs}ms`));
        }, timeoutMs);
        this.pendingRequests.set(reqId, { resolve, reject, timer });
        const payloadStr = JSON.stringify(request);
        if (this.platform === "android") {
          window.AndroidBridge.dispatch(payloadStr);
        } else if (this.platform === "ios") {
          window.webkit.messageHandlers.NativeBridge.postMessage(payloadStr);
        }
      });
    }
    on(eventName, listener) {
      if (!this.eventListeners.has(eventName)) {
        this.eventListeners.set(eventName, /* @__PURE__ */ new Set());
      }
      this.eventListeners.get(eventName).add(listener);
      return () => {
        const listeners = this.eventListeners.get(eventName);
        if (listeners) {
          listeners.delete(listener);
        }
      };
    }
  };

  // src/modules/browser.ts
  var BrowserModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 创建一个全新的页面实例
     * @param options.profile 指定独立 Profile 目录名称（例如 'account_alpha'），享有独立 Cookie 和存储
     * @param options.headless 是否后台静默运行
     */
    async newPage(options = { headless: true, profile: "default" }) {
      var _a;
      const res = await this.client.invoke("page", "create", options);
      return new Page(res.pageId, (_a = options.headless) != null ? _a : true, res.profile || "default", this.client, res.hardware);
    }
    /**
     * 获取当前容器所在的主页面实例
     */
    current() {
      return new Page("main", false, "default", this.client);
    }
    /**
     * 获取容器内所有正在运行的页面及其 Profile 绑定情况
     */
    async getAllPages() {
      const res = await this.client.invoke("page", "list");
      return res.pages;
    }
    /**
     * 获取所有现存的 Profile 数据目录列表
     */
    async listProfiles() {
      const res = await this.client.invoke("page", "listProfiles");
      return res.profiles;
    }
    /**
     * 删除指定的独立 Profile 分区并清空其持久化数据
     */
    async deleteProfile(profileName) {
      const res = await this.client.invoke("page", "deleteProfile", { profile: profileName });
      return res.success;
    }
    /**
     * 将指定后台页面切换至前台全屏展示
     */
    async switchToPage(pageId) {
      return this.client.invoke("page", "bringToFront", { pageId });
    }
    /**
     * 启动抖音创作者中心 (creator.douyin.com) 隐形 WebView 扫码登录与二维码双向状态监控
     */
    async startDouyinQrLogin() {
      return this.client.invoke("page", "startDouyinQrLogin", {});
    }
  };

  // src/modules/cookie.ts
  var CookieModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 读取指定 URL 下的 Cookie 字符串 (标准格式 a=b; c=d)
     * 无论是否带有 HttpOnly 属性均完整提取
     * @param url 目标网站 URL（为空则自动使用目标 PageId 的当前页面地址）
     * @param target 可选指定读取哪个 pageId 或 profile 独立分区
     */
    async get(url, target) {
      const res = await this.client.invoke("cookie", "get", {
        url,
        pageId: target == null ? void 0 : target.pageId,
        profile: target == null ? void 0 : target.profile
      });
      return res.cookies;
    }
    /**
     * 全量提取指定 WebView 实例或 Profile 分区下的所有 Cookie 结构化对象（包括所有 HttpOnly、Secure、Domain、Path、Expires）
     * @param options 可选配置过滤条件（pageId / profile / url / domain / all）
     */
    async getAll(options) {
      var _a;
      const res = await this.client.invoke(
        "cookie",
        "getAll",
        {
          pageId: options == null ? void 0 : options.pageId,
          profile: options == null ? void 0 : options.profile,
          url: options == null ? void 0 : options.url,
          domain: options == null ? void 0 : options.domain,
          all: (_a = options == null ? void 0 : options.all) != null ? _a : true
        }
      );
      return res.details || [];
    }
    /**
     * 提取带完整元数据（HttpOnly、Domain、Path、Secure）的 Cookie 结构体列表
     * @param url 目标 URL
     * @param target 目标 pageId 或 profile
     */
    async getDetails(url, target) {
      const res = await this.client.invoke("cookie", "get", {
        url,
        pageId: target == null ? void 0 : target.pageId,
        profile: target == null ? void 0 : target.profile
      });
      return res.details || [];
    }
    /**
     * 导入或设置 Cookie（支持标准字符串、Set-Cookie 格式、或 CookieDetail 结构化对象数组）
     * 支持显式指定 httpOnly: true 属性精准注入
     * @param url 目标网站 URL
     * @param cookies 支持格式: "key=val; key2=val2" 或 CookieDetail[] 结构化数组
     * @param target 可选指定写入哪个 pageId 或 profile 独立分区
     * @returns 成功设置的 Cookie 键值对数量
     */
    async set(url, cookies, target) {
      const payload = {
        url,
        pageId: target == null ? void 0 : target.pageId,
        profile: target == null ? void 0 : target.profile
      };
      if (Array.isArray(cookies)) {
        payload.cookies = cookies;
      } else {
        payload.input = cookies;
        payload.cookies = cookies;
      }
      const res = await this.client.invoke("cookie", "set", payload);
      return res.count;
    }
    /**
     * 清空指定分区或全局 Cookie
     */
    async clear(target) {
      const res = await this.client.invoke("cookie", "clear", {
        pageId: target == null ? void 0 : target.pageId,
        profile: target == null ? void 0 : target.profile
      });
      return res.success;
    }
  };

  // src/modules/network.ts
  var NetworkModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 获取当前设备原生网络连接状态 (Wi-Fi / 蜂窝 / 离线)
     */
    async getStatus() {
      return this.client.invoke("network", "getStatus");
    }
    /**
     * 注册原生网络状态实时变更监听
     */
    onNetworkChange(listener) {
      return this.client.on("network.onNetworkChange", listener);
    }
    /**
     * 通过原生底层 HTTP 客户端发起请求，彻底绕过浏览器 CORS 跨域限制与请求头屏蔽
     */
    async fetchNative(options) {
      return this.client.invoke("network", "fetch", options);
    }
    /**
     * 全局监听拦截到的网络响应（如用于捕获二维码轮询结果或特定业务 API）
     */
    onResponse(urlPattern, callback) {
      return this.client.on("network:responseCaptured", (evt) => {
        if (!urlPattern || evt.url.includes(urlPattern)) {
          callback(evt);
        }
      });
    }
  };

  // src/modules/device.ts
  var DeviceModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 获取当前物理设备的软硬件核心信息 (机型、系统版本、屏幕物理分辨率、UUID/设备唯一标识等)
     */
    async getInfo() {
      return this.client.invoke("device", "getInfo");
    }
    /**
     * 读取原生系统剪贴板文本
     */
    async getClipboard() {
      const res = await this.client.invoke("device", "getClipboard");
      return res.text;
    }
    /**
     * 将文本写入原生系统剪贴板
     */
    async setClipboard(text) {
      const res = await this.client.invoke("device", "setClipboard", { text });
      return res.success;
    }
    /**
     * 弹出原生轻量提示 (Toast)
     */
    async toast(message) {
      return this.client.invoke("device", "toast", { message });
    }
  };

  // src/modules/window.ts
  var WindowModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 设置原生状态栏样式
     * @param options.color 状态栏颜色十六进制，例如 '#FFFFFF'
     * @param options.darkIcons 图标/文字是否深色
     * @param options.immersive 是否沉浸式无边框（内容延伸至状态栏下）
     */
    async setStatusBar(options) {
      const res = await this.client.invoke("window", "setStatusBar", options);
      return res.success;
    }
    /**
     * 切换或设置全屏模式（隐藏/显示系统状态栏与虚拟导航栏）
     */
    async setFullscreen(fullscreen = true) {
      const res = await this.client.invoke("window", "setFullscreen", { fullscreen });
      return res.success;
    }
    /**
     * 重新加载当前前台活跃页面
     */
    async reload() {
      const res = await this.client.invoke("window", "reload");
      return res.success;
    }
    /**
     * 后退至上一历史记录
     */
    async goBack() {
      const res = await this.client.invoke("window", "goBack");
      return res.success;
    }
    /**
     * 查询是否可以后退
     */
    async canGoBack() {
      const res = await this.client.invoke("window", "canGoBack");
      return res.canGoBack;
    }
    /**
     * 控制当前前台窗口加载指定 URL
     */
    async loadUrl(url) {
      const res = await this.client.invoke("window", "loadUrl", { url });
      return res.success;
    }
    /**
     * 显式开启或关闭原生调试工具栏（地址栏/底栏）
     */
    async setDebugToolbarVisible(visible) {
      const res = await this.client.invoke("window", "setDebugToolbarVisible", { visible });
      return res.success;
    }
    /**
     * 创建并在当前应用视图内挂载轻量级画中画 / 悬浮多窗口 (Floating Picture-in-Picture Window)
     * @param options 浮窗配置项（url, title, width, height, x, y, draggable, showControls）
     */
    async createFloatingWindow(options) {
      return await this.client.invoke("window", "createFloatingWindow", options);
    }
    /**
     * 关闭并销毁悬浮小窗
     * @param id 浮窗 ID（若未提供则关闭默认或活动中的悬浮窗）
     */
    async closeFloatingWindow(id) {
      const res = await this.client.invoke("window", "closeFloatingWindow", { id });
      return res.success;
    }
    /**
     * 显式显示或隐藏悬浮窗
     */
    async setFloatingWindowVisible(id, visible = true) {
      const res = await this.client.invoke("window", "setFloatingWindowVisible", { id, visible });
      return res.success;
    }
    /**
     * 最小化悬浮窗为轻量微型浮标，或从微型浮标还原
     */
    async minimizeFloatingWindow(id, minimized = true) {
      const res = await this.client.invoke("window", "minimizeFloatingWindow", { id, minimized });
      return res.success;
    }
    /**
     * 动态调整悬浮窗位置与尺寸
     */
    async updateFloatingWindow(id, options) {
      const res = await this.client.invoke("window", "updateFloatingWindow", { id, ...options });
      return res.success;
    }
    /**
     * 向悬浮窗内嵌的独立 WebView 执行 JavaScript 脚本并获取执行结果
     */
    async evalFloatingWindow(id, script) {
      const res = await this.client.invoke("window", "evalFloatingWindow", { id, script });
      return res.result;
    }
    /**
     * 查询悬浮窗当前实时状态（坐标、尺寸、是否最小化、可见性等）
     */
    async getFloatingWindowState(id) {
      try {
        return await this.client.invoke("window", "getFloatingWindowState", { id });
      } catch (e) {
        return null;
      }
    }
  };

  // src/modules/app.ts
  var AppModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 注册应用前后台生命周期切换事件监听 (active / background)
     */
    onStateChange(listener) {
      return this.client.on("app.onStateChange", listener);
    }
    /**
     * 获取当前 App 容器运行时详细信息
     */
    async getInfo() {
      return this.client.invoke("app", "getInfo");
    }
    /**
     * 检查设备是否能够处理指定的自定义协议 Scheme 或 URL (例如 'snssdk1128://', 'weixin://', 'tiktok://')
     * @param url 完整的协议或链接字符串
     */
    async canOpenUrl(url) {
      var _a;
      const res = await this.client.invoke("app", "canOpenUrl", { url });
      return (_a = res == null ? void 0 : res.canOpen) != null ? _a : false;
    }
    /**
     * 调起系统或第三方外部应用协议 (支持完整的通用协议与参数，如 'snssdk1128://webview?url=https://iesdouyin.com/user/123')
     * @param url 完整协议字符串
     * @param options 可选配置项 (如未安装应用时的 fallbackUrl 兜底地址)
     */
    async openUrl(url, options) {
      return this.client.invoke("app", "openUrl", {
        url,
        fallbackUrl: options == null ? void 0 : options.fallbackUrl
      });
    }
    /**
     * 获取框架当前加载的应用配置 (app-config.json)
     */
    async getConfig() {
      return this.client.invoke("app", "getConfig");
    }
    /**
     * 获取当前配置生效来源与白名单状态
     */
    async getConfigStatus() {
      return this.client.invoke("app", "getConfigStatus");
    }
    /**
     * 动态从远程云端配置服务器拉取新配置并实时生效持久化
     * @param url 云控配置 JSON 下载地址
     */
    async fetchRemoteConfig(url) {
      return this.client.invoke("app", "fetchRemoteConfig", { url });
    }
    /**
     * 运行时动态更新生效配置 (可选择是否持久化到应用沙箱)
     * @param config 新的配置对象
     * @param persist 是否持久化到沙箱缓存 (默认 true)
     */
    async applyRemoteConfig(config, persist = true) {
      return this.client.invoke("app", "applyRemoteConfig", { config, persist });
    }
    /**
     * 重置清除远程沙箱配置，恢复出厂内置 Assets / Bundle 默认配置
     */
    async resetRemoteConfig() {
      return this.client.invoke("app", "resetRemoteConfig");
    }
    /**
     * 退出当前应用程序
     */
    async exit() {
      await this.client.invoke("app", "exit");
    }
    /**
     * 将应用程序压入后台并返回手机系统桌面 (等同于用户按下手机 Home 键)
     */
    async minimize() {
      await this.client.invoke("app", "minimize");
    }
    /**
     * 重启当前应用程序 (常用于热更新应用生效后重启容器)
     */
    async relaunch() {
      await this.client.invoke("app", "relaunch");
    }
  };

  // src/modules/file.ts
  var FileModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 获取应用安全沙箱的基础路径（documents, cache, temp）
     */
    async getPaths() {
      return this.client.invoke("file", "getPaths");
    }
    /**
     * 写入文件（支持 UTF-8 文本或 Base64 二进制数据）
     */
    async write(options) {
      return this.client.invoke("file", "write", options);
    }
    /**
     * 读取文件内容（支持返回文本字符串或 Base64）
     */
    async read(options) {
      return this.client.invoke("file", "read", options);
    }
    /**
     * 快捷写入 UTF-8 文本文件
     */
    async writeText(path, text, directory = "documents") {
      const res = await this.write({ path, content: text, encoding: "utf8", directory });
      return res.fullPath;
    }
    /**
     * 快捷读取 UTF-8 文本文件
     */
    async readText(path, directory = "documents") {
      const res = await this.read({ path, encoding: "utf8", directory });
      return res.content;
    }
    /**
     * 检查文件或目录是否存在
     */
    async exists(path, directory = "documents") {
      return this.client.invoke("file", "exists", { path, directory });
    }
    /**
     * 删除文件或递归删除目录
     */
    async delete(path, directory = "documents") {
      const res = await this.client.invoke("file", "delete", { path, directory });
      return res.success;
    }
    /**
     * 列出指定目录下的文件与子目录列表
     */
    async list(path = "", directory = "documents") {
      const res = await this.client.invoke("file", "list", { path, directory });
      return res.files;
    }
    /**
     * 创建目录
     */
    async mkdir(path, directory = "documents") {
      const res = await this.client.invoke("file", "mkdir", { path, directory });
      return res.success;
    }
    /**
     * 原生后台下载网络文件并保存至指定沙箱路径
     */
    async download(options) {
      return this.client.invoke("file", "download", options);
    }
    /**
     * 使用系统级下载管理器 (DownloadManager) 下载文件
     * 自动在系统通知栏展示下载进度与完成通知，支持后台断点下载
     */
    async downloadFile(options) {
      return this.client.invoke("file", "downloadFile", options);
    }
    /**
     * 调用系统关联应用程序打开本地文件 (例如调用外部阅读器打开 PDF、图片、Word、Excel 文档)
     */
    async openFile(options) {
      var _a;
      const opts = typeof options === "string" ? { path: options } : options;
      const res = await this.client.invoke("file", "openFile", opts);
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
  };

  // src/modules/storage.ts
  var StorageModule = class {
    constructor(client) {
      this.client = client;
    }
    // ==================== 1. 原生跨页面持久化存储 (突破 Web 5MB 限制) ====================
    /**
     * 保存键值数据至原生持久化层
     */
    async set(key, value) {
      const res = await this.client.invoke("storage", "set", { key, value });
      return res.success;
    }
    /**
     * 读取原生持久化数据（未找到返回 null）
     */
    async get(key) {
      const res = await this.client.invoke("storage", "get", { key });
      return res.value;
    }
    /**
     * 快捷保存 JSON 对象
     */
    async setObject(key, object) {
      return this.set(key, JSON.stringify(object));
    }
    /**
     * 快捷读取 JSON 对象
     */
    async getObject(key) {
      const str = await this.get(key);
      if (!str) return null;
      try {
        return JSON.parse(str);
      } catch (e) {
        return null;
      }
    }
    /**
     * 删除指定原生持久化键
     */
    async remove(key) {
      const res = await this.client.invoke("storage", "remove", { key });
      return res.success;
    }
    /**
     * 清空全部原生持久化数据
     */
    async clear() {
      const res = await this.client.invoke("storage", "clear");
      return res.success;
    }
    /**
     * 获取所有原生持久化键名列表
     */
    async keys() {
      const res = await this.client.invoke("storage", "keys");
      return res.keys;
    }
    // ==================== 2. WebView 实例 LocalStorage 深度读写 ====================
    /**
     * 读取指定 WebView 实例 (或当前前台活跃 WebView) 的完整 LocalStorage 键值字典
     * @param options 可选指定 target pageId
     */
    async getLocalStorage(options) {
      const res = await this.client.invoke("storage", "getLocalStorage", {
        pageId: options == null ? void 0 : options.pageId
      });
      return res.data || {};
    }
    /**
     * 向指定 WebView 实例批量写入 LocalStorage 键值对
     * @param data 要写入的键值字典
     * @param options 可选指定 target pageId
     */
    async setLocalStorage(data, options) {
      const res = await this.client.invoke("storage", "setLocalStorage", {
        data,
        pageId: options == null ? void 0 : options.pageId
      });
      return res.success;
    }
    /**
     * 清空指定 WebView 实例的 LocalStorage
     * @param options 可选指定 target pageId
     */
    async clearLocalStorage(options) {
      const res = await this.client.invoke("storage", "clearLocalStorage", {
        pageId: options == null ? void 0 : options.pageId
      });
      return res.success;
    }
    // ==================== 3. WebView 实例 SessionStorage 读写 ====================
    /**
     * 读取指定 WebView 实例的 SessionStorage
     */
    async getSessionStorage(options) {
      const res = await this.client.invoke("storage", "getSessionStorage", {
        pageId: options == null ? void 0 : options.pageId
      });
      return res.data || {};
    }
    /**
     * 写入 SessionStorage
     */
    async setSessionStorage(data, options) {
      const res = await this.client.invoke("storage", "setSessionStorage", {
        data,
        pageId: options == null ? void 0 : options.pageId
      });
      return res.success;
    }
    /**
     * 清空 SessionStorage
     */
    async clearSessionStorage(options) {
      const res = await this.client.invoke("storage", "clearSessionStorage", {
        pageId: options == null ? void 0 : options.pageId
      });
      return res.success;
    }
    // ==================== 4. 一键导出全量存储 (Cookies含HttpOnly + LocalStorage) ====================
    /**
     * 一键导出目标页面的全部存储数据（包含所有带 HttpOnly 的 Cookie、LocalStorage、SessionStorage）
     */
    async dumpStorage(options) {
      return this.client.invoke("storage", "dumpStorage", {
        pageId: options == null ? void 0 : options.pageId
      });
    }
  };

  // src/modules/dialog.ts
  var DialogModule = class {
    constructor(client) {
      this.client = client;
    }
    async alert(arg1, title, buttonText) {
      const options = typeof arg1 === "string" ? { message: arg1, title: title || "\u63D0\u793A", buttonText: buttonText || "\u786E\u5B9A" } : arg1;
      const res = await this.client.invoke("dialog", "alert", options);
      return res.confirmed;
    }
    async confirm(arg1, title) {
      const options = typeof arg1 === "string" ? { message: arg1, title: title || "\u8BF7\u786E\u8BA4", confirmText: "\u786E\u8BA4", cancelText: "\u53D6\u6D88" } : arg1;
      const res = await this.client.invoke("dialog", "confirm", options);
      return res.confirmed;
    }
    async prompt(arg1, defaultValue, title) {
      const options = typeof arg1 === "string" ? { message: arg1, defaultValue: defaultValue || "", title: title || "\u8BF7\u8F93\u5165" } : arg1;
      const res = await this.client.invoke("dialog", "prompt", options);
      return res.confirmed ? res.value : null;
    }
    /**
     * 弹出原生操作选择列表 (ActionSheet 底部菜单)
     * @param options 包含 options 选项数组、标题与取消文本
     */
    async actionSheet(options) {
      return this.client.invoke("dialog", "actionSheet", options);
    }
    /**
     * 唤起系统级原生分享面板 (ShareSheet)
     * 支持分享文本、网页 URL 链接至微信、系统好友等
     */
    async share(options) {
      var _a;
      const res = await this.client.invoke("dialog", "share", options);
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
  };

  // src/modules/tabBar.ts
  var TabBarModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 动态设置原生 TabBar 的列表项与样式配置
     * @param items TabBar 项数组（每个包含 id, title, icon 等）
     * @param options 可选配置（selectedId, backgroundColor, color, selectedColor, visible 等）
     */
    async setItems(items, options) {
      return this.client.invoke("tabbar", "setItems", {
        items,
        ...options
      });
    }
    /**
     * 显示原生 TabBar
     */
    async show() {
      const res = await this.client.invoke("tabbar", "show", { visible: true });
      return res.visible;
    }
    /**
     * 隐藏原生 TabBar
     */
    async hide() {
      const res = await this.client.invoke("tabbar", "hide", { visible: false });
      return res.visible;
    }
    /**
     * 设置原生 TabBar 是否可见
     */
    async setVisible(visible) {
      const res = await this.client.invoke("tabbar", "setVisible", { visible });
      return res.visible;
    }
    /**
     * 切换原生 TabBar 的显示/隐藏状态
     */
    async toggle() {
      const res = await this.client.invoke("tabbar", "toggle", {});
      return res.visible;
    }
    /**
     * 动态设置当前选中的 Tab
     * @param idOrIndex 选项卡 ID 或数字索引
     */
    async setSelected(idOrIndex) {
      const payload = typeof idOrIndex === "number" ? { index: idOrIndex } : { id: idOrIndex };
      const res = await this.client.invoke("tabbar", "setSelected", payload);
      return res.success;
    }
    /**
     * 动态设置某个 Tab 的角标徽标内容
     * @param idOrIndex 选项卡 ID 或数字索引
     * @param badge 角标文本（传空字符串隐藏）
     */
    async setBadge(idOrIndex, badge) {
      const payload = typeof idOrIndex === "number" ? { index: idOrIndex, badge } : { id: idOrIndex, badge };
      const res = await this.client.invoke("tabbar", "setBadge", payload);
      return res.success;
    }
    /**
     * 获取当前 TabBar 的状态（包含可见性、选项卡列表、当前选中项）
     */
    async getState() {
      return this.client.invoke("tabbar", "getState", {});
    }
    /**
     * 监听原生 TabBar 的点击事件
     * @param listener 点击回调函数，接收点击的 tab 项信息 { id, index, title }
     * @returns 取消监听的函数
     */
    onTabClick(listener) {
      return this.client.on("tabBar:click", listener);
    }
  };

  // src/modules/debug.ts
  var DebugModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 调出框架调试中心对话框
     */
    async show() {
      const res = await this.client.invoke("debug", "show", {});
      return res.visible;
    }
    /**
     * 关闭框架调试中心对话框
     */
    async hide() {
      const res = await this.client.invoke("debug", "hide", {});
      return res.visible;
    }
    /**
     * 切换框架调试中心对话框显隐状态
     */
    async toggle() {
      const res = await this.client.invoke("debug", "toggle", {});
      return res.visible;
    }
    /**
     * 打开当前活跃 WebView 的 DevTools（在手机端唤出 Eruda 控制台，并确认开启 Chromium 远程调试）
     */
    async openDevTools() {
      return this.client.invoke("debug", "openDevTools", {});
    }
    /**
     * 关闭当前活跃 WebView 的 DevTools
     */
    async closeDevTools() {
      return this.client.invoke("debug", "closeDevTools", {});
    }
    /**
     * 切换当前活跃 WebView 的 DevTools 显隐
     */
    async toggleDevTools() {
      return this.client.invoke("debug", "toggleDevTools", {});
    }
    /**
     * 获取框架运行环境与调试信息
     */
    async getInfo() {
      return this.client.invoke("debug", "getInfo", {});
    }
    /**
     * 设置屏幕右下角悬浮调试球显隐
     */
    async setFloatingButtonVisible(visible) {
      const res = await this.client.invoke("debug", "setFloatingButtonVisible", { visible });
      return res.visible;
    }
  };

  // src/modules/hotUpdate.ts
  var HotUpdateModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 监听后台静默完成部署的新版本就绪事件 (前台静默差分就绪时触发)
     */
    onUpdateReady(listener) {
      return this.client.on("hotUpdate.onUpdateReady", listener);
    }
    /**
     * 获取当前生效的离线包版本与来源信息
     */
    async getCurrentVersion() {
      return this.client.invoke("hotUpdate", "getCurrentVersion");
    }
    /**
     * 检查远端是否有新版本离线包
     * @param url 自定义更新清单地址 (不传则使用默认配置或开发服务器)
     */
    async checkForUpdate(url) {
      return this.client.invoke("hotUpdate", "checkForUpdate", { url });
    }
    /**
     * 下载离线包并解压安装到本地沙箱 (支持增量差分下载与整包全量下载)
     * @param options packageUrl, packageHash 及可选的增量差分信息 diff
     * @param onProgress 进度回调函数
     */
    async downloadAndInstall(options, onProgress) {
      let cleanup = null;
      if (onProgress) {
        cleanup = this.client.on("hotUpdate:progress", (evt) => {
          onProgress(evt);
        });
      }
      try {
        return await this.client.invoke("hotUpdate", "downloadAndInstall", options);
      } finally {
        if (cleanup) {
          cleanup();
        }
      }
    }
    /**
     * 应用新版本并立即重新加载页面
     */
    async applyAndReload() {
      return this.client.invoke("hotUpdate", "applyAndReload");
    }
    /**
     * 安全回滚至原生底座内置静态离线包并重载
     */
    async rollback() {
      return this.client.invoke("hotUpdate", "rollback");
    }
  };

  // src/modules/haptics.ts
  var HapticsModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 触发冲击碰撞触感反馈 (支持 light, medium, heavy)
     */
    async impact(style = "medium") {
      var _a;
      const res = await this.client.invoke("haptics", "impact", { style });
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 触发状态通知触感反馈 (支持 success, warning, error)
     */
    async notification(type = "success") {
      var _a;
      const res = await this.client.invoke("haptics", "notification", { type });
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 触发刻度滚轮/选择项切换极微触感 (类似 iOS 滚轮拨动或 Android 滑动刻度)
     */
    async selection() {
      var _a;
      const res = await this.client.invoke("haptics", "selection");
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 触发指定时长的标准系统马达震动
     * @param durationMs 震动毫秒数 (默认 200ms)
     */
    async vibrate(durationMs = 200) {
      var _a;
      const res = await this.client.invoke("haptics", "vibrate", { duration: durationMs });
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
  };

  // src/modules/biometrics.ts
  var BiometricsModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 检查当前设备生物识别可用状态 (是否配备硬件、是否已录入特征、支持的类型等)
     */
    async isAvailable() {
      return this.client.invoke("biometrics", "isAvailable");
    }
    /**
     * 调起系统原生生物特征认证弹窗 (指纹/面容/凭据验证)
     * @param options 弹窗标题、副标题、提示说明与取消按钮文案
     */
    async authenticate(options) {
      return this.client.invoke("biometrics", "authenticate", options || {});
    }
  };

  // src/modules/secureStorage.ts
  var SecureStorageModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 安全加密保存键值数据
     * @param key 键名
     * @param value 敏感数据字符串 (如 Token, PrivateKey, 密码凭证)
     */
    async setItem(key, value) {
      const res = await this.client.invoke("secureStorage", "setItem", { key, value });
      return !!res.success;
    }
    /**
     * 安全解密获取键值数据
     * @param key 键名
     * @returns 解密后的明文字符串，若不存在返回 null
     */
    async getItem(key) {
      var _a;
      const res = await this.client.invoke("secureStorage", "getItem", { key });
      return (_a = res.value) != null ? _a : null;
    }
    /**
     * 删除指定安全键值数据
     * @param key 键名
     */
    async removeItem(key) {
      const res = await this.client.invoke("secureStorage", "removeItem", { key });
      return !!res.success;
    }
    /**
     * 清空当前应用所有的安全加密数据
     */
    async clear() {
      const res = await this.client.invoke("secureStorage", "clear", {});
      return !!res.success;
    }
    /**
     * 获取所有受保护的安全存储键名列表
     */
    async getAllKeys() {
      const res = await this.client.invoke("secureStorage", "getAllKeys", {});
      return res.keys || [];
    }
  };

  // src/modules/camera.ts
  var CameraModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 调起原生摄像头拍照
     * @param options 拍照参数（质量、最大限制宽度）
     */
    async takePhoto(options = {}) {
      return this.client.invoke("camera", "takePhoto", options);
    }
    /**
     * 调起原生系统相册选取图片
     * @param options 选图参数
     */
    async pickImage(options = {}) {
      return this.client.invoke("camera", "pickImage", options);
    }
    /**
     * 调起原生摄像头扫描二维码/条码 (QR Code / EAN-13 / Code-128 等)
     * @returns 扫码识别出的文本及编码格式
     */
    async scanBarcode() {
      return this.client.invoke("camera", "scanBarcode", {});
    }
  };

  // src/modules/ipc.ts
  var IpcModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 发送 IPC 消息给其他所有窗口 (广播模式)
     * @param channel 消息频道 / 主题
     * @param payload 携带的数据载荷
     */
    async send(channel, payload) {
      const res = await this.client.invoke("ipc", "send", { channel, payload });
      return res.success;
    }
    /**
     * 向指定目标窗口定向投递 IPC 消息
     * @param targetId 目标窗口 ID（例如 'main', 'pip_player_01', 'sandbox_01'）
     * @param channel 消息频道 / 主题
     * @param payload 携带的数据载荷
     */
    async sendTo(targetId, channel, payload) {
      const res = await this.client.invoke("ipc", "sendTo", { targetId, channel, payload });
      return res.success;
    }
    /**
     * 向所有其他活跃窗口广播 IPC 消息
     * @param channel 消息频道 / 主题
     * @param payload 携带的数据载荷
     */
    async broadcast(channel, payload) {
      const res = await this.client.invoke("ipc", "broadcast", { channel, payload });
      return res.success;
    }
    /**
     * 持续监听指定 Channel 的跨窗口 IPC 消息
     * @param channel 消息频道 / 主题
     * @param listener 消息接收回调
     * @returns 取消监听的函数
     */
    on(channel, listener) {
      return this.client.on("ipc.message", (rawEvent) => {
        if (rawEvent && rawEvent.channel === channel) {
          listener(rawEvent);
        }
      });
    }
    /**
     * 仅监听一次指定 Channel 的跨窗口 IPC 消息，触发后自动注销
     * @param channel 消息频道 / 主题
     * @param listener 消息接收回调
     */
    once(channel, listener) {
      let unsub = () => {
      };
      unsub = this.on(channel, (event) => {
        unsub();
        listener(event);
      });
      return unsub;
    }
  };

  // src/modules/clipboard.ts
  var ClipboardModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 读取系统剪贴板中的纯文本内容
     */
    async readText() {
      var _a;
      const res = await this.client.invoke("clipboard", "readText");
      return (_a = res == null ? void 0 : res.text) != null ? _a : "";
    }
    /**
     * 将指定纯文本写入系统剪贴板
     * @param text 要写入的文本
     */
    async writeText(text) {
      var _a;
      const res = await this.client.invoke("clipboard", "writeText", { text });
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 判断系统剪贴板当前是否包含有效文本
     */
    async hasText() {
      var _a;
      const res = await this.client.invoke("clipboard", "hasText");
      return (_a = res == null ? void 0 : res.hasText) != null ? _a : false;
    }
    /**
     * 清空系统剪贴板中的内容
     */
    async clear() {
      var _a;
      const res = await this.client.invoke("clipboard", "clear");
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
  };

  // src/modules/notification.ts
  var NotificationModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 派发一条本地通知
     * @param options 通知配置项 (title, body, id, badge, data, sound)
     */
    async show(options) {
      const payload = {
        ...options
      };
      if (options.data && typeof options.data === "object") {
        payload.data = JSON.stringify(options.data);
      }
      return this.client.invoke("notification", "show", payload);
    }
    /**
     * 取消指定 ID 的通知
     * @param id 通知唯一 ID
     */
    async cancel(id) {
      var _a;
      const res = await this.client.invoke("notification", "cancel", { id });
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 取消所有已发送或挂起的本地通知
     */
    async cancelAll() {
      var _a;
      const res = await this.client.invoke("notification", "cancelAll");
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 检查当前 App 是否具备发送系统通知的权限
     */
    async areNotificationsEnabled() {
      var _a;
      const res = await this.client.invoke("notification", "areNotificationsEnabled");
      return (_a = res == null ? void 0 : res.enabled) != null ? _a : true;
    }
  };

  // src/modules/statusBar.ts
  var StatusBarModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 设置状态栏文字与图标明暗风格
     * @param style 'light' (浅色白字，适用于深色背景) 或 'dark' (深色黑字，适用于浅色背景)
     */
    async setStyle(style) {
      var _a;
      const res = await this.client.invoke("statusBar", "setStyle", { style });
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 设置状态栏背景颜色 (十六进制，例如 '#FFFFFF' 或 '#0F172A')
     */
    async setColor(color) {
      var _a;
      const res = await this.client.invoke("statusBar", "setColor", { color });
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 设置是否开启沉浸式全屏透明状态栏 (网页延伸至状态栏下方)
     */
    async setTransparent(transparent = true) {
      var _a;
      const res = await this.client.invoke("statusBar", "setTransparent", { transparent });
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 显示状态栏
     */
    async show() {
      var _a;
      const res = await this.client.invoke("statusBar", "show");
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 隐藏状态栏 (进入全屏无干扰体验)
     */
    async hide() {
      var _a;
      const res = await this.client.invoke("statusBar", "hide");
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 获取状态栏详细物理尺寸 (例如状态栏高度，用于前端自定义导航栏安全区 paddingTop)
     */
    async getInfo() {
      return this.client.invoke("statusBar", "getInfo");
    }
  };

  // src/modules/screen.ts
  var ScreenModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 锁定或切换屏幕方向
     * @param orientation 'portrait' (竖屏) | 'landscape' (横屏) | 'sensor' | 'auto' (随重力感应自动旋转)
     */
    async setOrientation(orientation) {
      var _a;
      const res = await this.client.invoke("screen", "setOrientation", { orientation });
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 获取当前屏幕方向 ('portrait' 或 'landscape')
     */
    async getOrientation() {
      var _a;
      const res = await this.client.invoke("screen", "getOrientation");
      return (_a = res == null ? void 0 : res.orientation) != null ? _a : "portrait";
    }
    /**
     * 设置屏幕防息屏常亮 (常用于视频播放、扫码或阅读场景)
     */
    async setKeepScreenOn(keepScreenOn = true) {
      var _a;
      const res = await this.client.invoke("screen", "setKeepScreenOn", { keepScreenOn });
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 调节当前窗口屏幕亮度
     * @param brightness 亮度浮点数值 0.0 ~ 1.0 (传入 -1 恢复系统默认自动亮度)
     */
    async setBrightness(brightness) {
      var _a;
      const res = await this.client.invoke("screen", "setBrightness", { brightness });
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 获取当前窗口屏幕亮度
     */
    async getBrightness() {
      var _a;
      const res = await this.client.invoke("screen", "getBrightness");
      return (_a = res == null ? void 0 : res.brightness) != null ? _a : -1;
    }
  };

  // src/modules/keyboard.ts
  var KeyboardModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 手动收起并隐藏系统软键盘
     */
    async hide() {
      var _a;
      const res = await this.client.invoke("keyboard", "hide");
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 尝试拉起软键盘
     */
    async show() {
      var _a;
      const res = await this.client.invoke("keyboard", "show");
      return (_a = res == null ? void 0 : res.success) != null ? _a : true;
    }
    /**
     * 查询当前软键盘是否处于可见弹起状态及其弹起高度
     */
    async isVisible() {
      return this.client.invoke("keyboard", "isVisible");
    }
    /**
     * 监听系统软键盘弹起与收起事件，以及软键盘弹起高度变化
     * (解决移动端 Web 输入框被软键盘遮挡时的页面自适应上推避让)
     * @param listener 状态回调函数
     * @returns 解除监听的函数
     */
    onVisibilityChange(listener) {
      return this.client.on("keyboard.onVisibilityChange", listener);
    }
  };

  // src/modules/battery.ts
  var BatteryModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 获取当前系统电池状态 (电量百分比 0-100、是否在充电、充电方式)
     */
    async getStatus() {
      return this.client.invoke("battery", "getStatus");
    }
    /**
     * 监听系统电池电量或充电状态变化
     * @param listener 状态回调函数
     * @returns 解除监听的函数
     */
    onChange(listener) {
      return this.client.on("battery.onChange", listener);
    }
  };

  // src/modules/node.ts
  var NodeModule = class {
    constructor(client) {
      this.client = client;
    }
    /**
     * 获取 Node.js 运行时状态与运行信息
     */
    async status() {
      return this.client.invoke("node", "status", {});
    }
    /**
     * 启动或确认启动 Node.js 运行时
     */
    async start() {
      return this.client.invoke("node", "start", {});
    }
    /**
     * 向 Node.js 独立运行时发起 RPC 调用并等待返回
     * @param action 调用的 Node.js 业务动作名称（例如 'getSystemInfo', 'sha256', 'fsTest'）
     * @param params 传递给 Node.js 的参数对象
     */
    async invoke(action, params = {}) {
      return this.client.invoke("node", "invoke", { action, params });
    }
    /**
     * 向 Node.js 发送事件
     * @param event 事件名称
     * @param payload 事件载荷
     */
    async send(event, payload = {}) {
      const res = await this.client.invoke("node", "send", { event, payload });
      return Boolean(res && res.ok);
    }
  };

  // src/desktopBridge.ts
  function createDesktopBridge(client) {
    const cli = client || new MobileElectronClient();
    const safeInvoke = async (module, action, params = {}, timeoutMs) => {
      try {
        const raw = await cli.invoke(module, action, params, timeoutMs);
        if (raw && typeof raw === "object") {
          if (raw.ok === false) {
            return {
              ok: false,
              code: raw.code || "FAILED",
              error: raw.error || raw.message || "\u64CD\u4F5C\u5931\u8D25"
            };
          }
          const result = {
            ok: true,
            code: "SUCCESS",
            message: raw.message || "\u64CD\u4F5C\u6210\u529F",
            ...raw
          };
          if (result.data === void 0) {
            result.data = raw;
          }
          return result;
        }
        return { ok: true, code: "SUCCESS", data: raw };
      } catch (err) {
        return {
          ok: false,
          code: "NATIVE_ERROR",
          error: (err == null ? void 0 : err.message) || "\u8C03\u7528\u79FB\u52A8\u539F\u751F\u6865\u63A5\u5F02\u5E38"
        };
      }
    };
    const platformName = cli.currentPlatform;
    const capabilities = [
      "session-restore-v1",
      "mobile-runtime-v1",
      "biometrics",
      "floating-window",
      "platform-runtime-v3",
      "doubao-ai-create-v1",
      "chatgpt-ai-create-v1"
    ];
    const platformObj = {
      name: platformName,
      toString: () => platformName,
      valueOf: () => platformName,
      getStatus: (req = {}) => safeInvoke("platform", "getStatus", req),
      startAuth: (req = {}) => safeInvoke("platform", "startAuth", req),
      cancelAuth: (req = {}) => safeInvoke("platform", "cancelAuth", req),
      startTask: (req = {}) => safeInvoke("platform", "startTask", req),
      pollTask: (req = {}) => safeInvoke("platform", "pollTask", req),
      cancelTask: (req = {}) => safeInvoke("platform", "cancelTask", req),
      checkAlive: (req = {}) => safeInvoke("platform", "checkAlive", req)
    };
    const tabsListFn = (req = {}) => safeInvoke("tabs", "list", req);
    const tabsMethods = {
      list: (req = {}) => safeInvoke("tabs", "list", req),
      select: (req) => safeInvoke("tabs", "select", typeof req === "string" ? { id: req } : req || {}),
      activate: (req) => safeInvoke("tabs", "activate", typeof req === "string" ? { id: req } : req || {}),
      close: (req) => safeInvoke("tabs", "close", typeof req === "string" ? { id: req } : req || {}),
      navigate: (req = {}) => safeInvoke("tabs", "navigate", req),
      create: (req = {}) => safeInvoke("tabs", "create", req),
      openDevTools: (req) => safeInvoke("tabs", "openDevTools", typeof req === "string" ? { id: req } : req || {}),
      dashboard: () => safeInvoke("tabs", "dashboard", {}),
      openAuthTab: (req = {}) => safeInvoke("tabs", "openAuthTab", req),
      saveAuth: (req = {}) => safeInvoke("tabs", "saveAuth", req)
    };
    const tabsFacade = Object.assign(tabsListFn, tabsMethods);
    const bridge = {
      __initialized: true,
      protocolVersion: 1,
      shellVersion: 2,
      platform: platformObj,
      appName: "MobileElectron",
      version: "2.0.0",
      capabilities,
      system: {
        getRuntime: async (req = {}) => {
          const res = await safeInvoke("system", "getRuntime", req);
          if (!res.ok) return res;
          const meta = {
            platform: res.platform || platformName,
            appName: res.appName || "MobileElectron",
            version: res.version || "2.0.0",
            protocolVersion: 1,
            shellVersion: 2,
            capabilities: res.capabilities || capabilities
          };
          return {
            ok: true,
            code: "SUCCESS",
            message: "\u83B7\u53D6\u7CFB\u7EDF\u8FD0\u884C\u65F6\u4FE1\u606F\u6210\u529F",
            data: meta,
            ...meta
          };
        },
        controlWindow: (req = {}) => safeInvoke("system", "controlWindow", req),
        getUpdateStatus: (req = {}) => safeInvoke("system", "getUpdateStatus", req),
        checkUpdates: (req = {}) => safeInvoke("system", "checkUpdates", req),
        installUpdate: (req = {}) => safeInvoke("system", "installUpdate", req)
      },
      runtime: () => bridge.system.getRuntime(),
      controlWindow: (req) => bridge.system.controlWindow(req),
      windowAction: (action) => bridge.system.controlWindow({ action }),
      updateStatus: () => bridge.system.getUpdateStatus(),
      checkUpdates: () => bridge.system.checkUpdates(),
      installUpdate: () => bridge.system.installUpdate(),
      tabs: tabsFacade,
      selectTab: (id) => bridge.tabs.select(id),
      closeTab: (id) => bridge.tabs.close(id),
      dashboard: () => bridge.tabs.dashboard(),
      flushCookies: () => safeInvoke("cookie", "flush", {}),
      openAuthTab: (payload = {}) => bridge.tabs.openAuthTab(payload),
      openDevToolsTab: (id) => bridge.tabs.openDevTools(id),
      openDevTools: (req) => bridge.tabs.openDevTools(req),
      environments: {
        list: (req = {}) => safeInvoke("environments", "list", req),
        prepareLaunch: (req = {}) => safeInvoke("environments", "prepareLaunch", req),
        launch: (req = {}) => safeInvoke("environments", "launch", req),
        launchEncrypted: (req = {}) => safeInvoke("environments", "launchEncrypted", req),
        close: (req) => safeInvoke("environments", "close", typeof req === "string" ? { id: req } : req || {}),
        remove: (req) => safeInvoke("environments", "remove", typeof req === "string" ? { id: req } : req || {}),
        update: (req = {}) => safeInvoke("environments", "update", req)
      },
      prepareLaunch: (req = {}) => bridge.environments.prepareLaunch(req),
      launchEncrypted: (req = {}) => bridge.environments.launchEncrypted(req),
      platformStatus: () => platformObj.getStatus(),
      startPlatformTask: (payload = {}) => safeInvoke("platform", "startTask", payload),
      pollPlatformTask: (payload = {}) => safeInvoke("platform", "pollTask", payload),
      cancelPlatformTask: (payload = {}) => safeInvoke("platform", "cancelTask", payload),
      checkAccountAlive: (req = {}) => platformObj.checkAlive(req),
      getFilePath: (file) => {
        return file && typeof file.path === "string" ? file.path : "";
      },
      allowLocalMedia: (input) => safeInvoke("mediaPublish", "allowLocalMedia", input || {}),
      mediaPublishCapabilities: (input = {}) => safeInvoke("mediaPublish", "capabilities", input),
      mediaInteraction: (input) => safeInvoke("mediaPublish", "interaction", input),
      onMediaInteraction: (callback) => cli.on("media-interaction:available", callback),
      submitMediaPublish: (input) => safeInvoke("mediaPublish", "submit", input || {}),
      queryMediaPublishOptions: (input) => safeInvoke("mediaPublish", "options", input || {}),
      readMediaPublish: (input) => safeInvoke("mediaPublish", "read", input || {}),
      cancelMediaPublish: (input) => safeInvoke("mediaPublish", "cancel", input || {}),
      resumeMediaPublish: (input) => safeInvoke("mediaPublish", "resume", input || {}),
      onMediaPublishEvent: (input) => {
        if (!input || typeof input.listener !== "function") return () => {
        };
        return cli.on("media-publish:event", input.listener);
      },
      generateDoubao: (input) => safeInvoke("aiCreate", "generate", input || {}, 6e5),
      readDoubaoArticle: (input) => safeInvoke("aiCreate", "read-article", input || {}, 18e4),
      deleteDoubaoConversation: (input) => safeInvoke("aiCreate", "delete-conversation", input || {}, 6e4),
      onDoubaoEvent: (input) => {
        const fn = typeof input === "function" ? input : input == null ? void 0 : input.listener;
        if (typeof fn !== "function") return () => {
        };
        return cli.on("ai-create:event", fn);
      },
      generateChatGPT: (input) => safeInvoke("aiCreate", "generate-chatgpt", input || {}, 6e5),
      generateChatGPTImage: (input) => safeInvoke("aiCreate", "generate-chatgpt-image", input || {}, 6e5),
      deleteChatGPTConversation: (input) => safeInvoke("aiCreate", "delete-chatgpt-conversation", input || {}, 6e4),
      onChatGPTEvent: (input) => {
        const fn = typeof input === "function" ? input : input == null ? void 0 : input.listener;
        if (typeof fn !== "function") return () => {
        };
        return cli.on("ai-create:chatgpt-event", fn);
      },
      onChatGPTImageEvent: (input) => {
        const fn = typeof input === "function" ? input : input == null ? void 0 : input.listener;
        if (typeof fn !== "function") return () => {
        };
        return cli.on("ai-create:chatgpt-event", fn);
      },
      tasks: {
        execute: (req = {}) => safeInvoke("tasks", "execute", req),
        query: (req = {}) => safeInvoke("tasks", "query", req),
        cancel: (req = {}) => safeInvoke("tasks", "cancel", req)
      },
      executeTask: (payload = {}) => bridge.tasks.execute(payload),
      queryTask: (payload = {}) => bridge.tasks.query(payload),
      cancelTask: (payload = {}) => bridge.tasks.cancel(payload),
      session: {
        observe: (payload = {}) => safeInvoke("session", "observe", payload),
        read: (payload = {}) => safeInvoke("session", "read", payload),
        capture: (payload = {}) => safeInvoke("session", "capture", payload),
        close: (payload = {}) => safeInvoke("session", "close", payload)
      },
      observeSession: (payload = {}) => safeInvoke("session", "observe", payload),
      readSession: (payload = {}) => safeInvoke("session", "read", payload),
      captureSession: (payload = {}) => safeInvoke("session", "capture", payload),
      closeSession: (payload = {}) => safeInvoke("session", "close", payload),
      events: {
        on: (eventName, callback) => cli.on(eventName, callback),
        once: (eventName, callback) => {
          const unsub = cli.on(eventName, (data) => {
            unsub();
            callback(data);
          });
          return unsub;
        }
      },
      onTabsChanged: (callback) => cli.on("tabs:changed", callback),
      onTaskCompleted: (callback) => cli.on("tasks:completed", callback),
      onUpdateChanged: (callback) => cli.on("updates:changed", callback),
      onAuthSaved: (callback) => cli.on("authorization:saved", callback)
    };
    return bridge;
  }

  // src/index.ts
  var MobileElectron = class {
    constructor() {
      this.client = new MobileElectronClient();
      this.browser = new BrowserModule(this.client);
      this.cookie = new CookieModule(this.client);
      this.network = new NetworkModule(this.client);
      this.device = new DeviceModule(this.client);
      this.window = new WindowModule(this.client);
      this.app = new AppModule(this.client);
      this.file = new FileModule(this.client);
      this.fs = this.file;
      this.storage = new StorageModule(this.client);
      this.dialog = new DialogModule(this.client);
      this.tabBar = new TabBarModule(this.client);
      this.debug = new DebugModule(this.client);
      this.hotUpdate = new HotUpdateModule(this.client);
      this.haptics = new HapticsModule(this.client);
      this.biometrics = new BiometricsModule(this.client);
      this.secureStorage = new SecureStorageModule(this.client);
      this.camera = new CameraModule(this.client);
      this.ipc = new IpcModule(this.client);
      this.clipboard = new ClipboardModule(this.client);
      this.notification = new NotificationModule(this.client);
      this.statusBar = new StatusBarModule(this.client);
      this.screen = new ScreenModule(this.client);
      this.keyboard = new KeyboardModule(this.client);
      this.battery = new BatteryModule(this.client);
      this.node = new NodeModule(this.client);
      this.desktopBridge = createDesktopBridge(this.client);
    }
    /** 当前运行平台: 'android' | 'ios' | 'web-mock' */
    get platform() {
      return this.client.currentPlatform;
    }
    /** 是否真正运行在移动端 Native 容器内部 */
    get isNativeContainer() {
      return this.client.isRunningInContainer;
    }
    /** 统一监听原生推送事件 */
    on(eventName, listener) {
      return this.client.on(eventName, listener);
    }
  };
  var electron = new MobileElectron();
  var mobileElectron = electron;
  if (typeof window !== "undefined") {
    window.MobileElectron = electron;
    window.mobileElectron = electron;
    if (!window.desktopBridge) {
      window.desktopBridge = electron.desktopBridge;
    }
  }
  var index_default = electron;
  return __toCommonJS(index_exports);
})();
if (typeof window !== "undefined" && MobileElectronFacade) { window.MobileElectron = MobileElectronFacade.electron || MobileElectronFacade.default; window.mobileElectron = window.MobileElectron; }
//# sourceMappingURL=mobile-electron-sdk.umd.js.map
