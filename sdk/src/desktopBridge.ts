/**
 * @file desktopBridge.ts
 * @description Mobile Electron 双端对齐标准 window.desktopBridge 门面与异步信封契约实现
 */

import { MobileElectronClient } from './client';

export interface MediaInteractionRequest {
    method: 'getCapabilities' | 'listConversations' | 'getConversation' | 'listMessages' | 'listCommentedContents' |
        'listComments' | 'sendMessage' | 'sendComment' | 'startSubscription' | 'getSubscriptionState' |
        'readEvents' | 'acknowledgeEvents' | 'stopSubscription';
    args: Record<string, unknown>;
}
export interface MediaInteractionNotice { streamKey?: string }

export interface DesktopBridgeResult<T = any> {
    ok: boolean;
    data?: T;
    error?: string;
    code?: string | number;
    message?: string;
    [key: string]: any;
}

export interface DesktopRuntimeInfo {
    platform: string;
    appName: string;
    version: string;
    protocolVersion: number;
    shellVersion: number;
    capabilities: string[];
    multiProfileSupported?: boolean;
    [key: string]: any;
}

export interface DesktopBridge {
    __initialized?: boolean;
    protocolVersion: number;
    shellVersion: number;
    platform: any;
    appName: string;
    version: string;
    capabilities: string[];

    system: {
        getRuntime(req?: any): Promise<DesktopBridgeResult<DesktopRuntimeInfo>>;
        controlWindow(req?: any): Promise<DesktopBridgeResult>;
        getUpdateStatus(req?: any): Promise<DesktopBridgeResult>;
        checkUpdates(req?: any): Promise<DesktopBridgeResult>;
        installUpdate(req?: any): Promise<DesktopBridgeResult>;
    };

    runtime(): Promise<DesktopBridgeResult<DesktopRuntimeInfo>>;
    controlWindow(req?: any): Promise<DesktopBridgeResult>;
    windowAction(action?: string): Promise<DesktopBridgeResult>;
    updateStatus(): Promise<DesktopBridgeResult>;
    checkUpdates(): Promise<DesktopBridgeResult>;
    installUpdate(): Promise<DesktopBridgeResult>;

    tabs: ((req?: any) => Promise<DesktopBridgeResult>) & {
        list(req?: any): Promise<DesktopBridgeResult>;
        select(req?: any): Promise<DesktopBridgeResult>;
        activate(req?: any): Promise<DesktopBridgeResult>;
        close(req?: any): Promise<DesktopBridgeResult>;
        navigate(req?: any): Promise<DesktopBridgeResult>;
        create(req?: any): Promise<DesktopBridgeResult>;
        openDevTools(req?: any): Promise<DesktopBridgeResult>;
        dashboard(req?: any): Promise<DesktopBridgeResult>;
        openAuthTab(req?: any): Promise<DesktopBridgeResult>;
        saveAuth(req?: any): Promise<DesktopBridgeResult>;
    };
    selectTab(id: any): Promise<DesktopBridgeResult>;
    closeTab(id: any): Promise<DesktopBridgeResult>;
    dashboard?(req?: any): Promise<DesktopBridgeResult>;
    flushCookies?(): Promise<DesktopBridgeResult>;
    openAuthTab(payload?: any): Promise<DesktopBridgeResult>;
    openDevToolsTab?(id: any): Promise<DesktopBridgeResult>;
    openDevTools?(req?: any): Promise<DesktopBridgeResult>;

    environments: {
        list(req?: any): Promise<DesktopBridgeResult>;
        prepareLaunch(req?: any): Promise<DesktopBridgeResult>;
        launch(req?: any): Promise<DesktopBridgeResult>;
        launchEncrypted(req?: any): Promise<DesktopBridgeResult>;
        close(req?: any): Promise<DesktopBridgeResult>;
        remove(req?: any): Promise<DesktopBridgeResult>;
        update(req?: any): Promise<DesktopBridgeResult>;
    };
    prepareLaunch(req?: any): Promise<DesktopBridgeResult>;
    launchEncrypted(req?: any): Promise<DesktopBridgeResult>;

    platformStatus(): Promise<DesktopBridgeResult>;
    startPlatformTask(payload?: any): Promise<DesktopBridgeResult>;
    pollPlatformTask(payload?: any): Promise<DesktopBridgeResult>;
    cancelPlatformTask(payload?: any): Promise<DesktopBridgeResult>;
    checkAccountAlive(req?: any): Promise<DesktopBridgeResult>;

    getFilePath(file: any): string;
    allowLocalMedia(input: any): Promise<DesktopBridgeResult>;
    mediaPublishCapabilities(input?: any): Promise<DesktopBridgeResult>;
    mediaInteraction(input: MediaInteractionRequest): Promise<DesktopBridgeResult>;
    onMediaInteraction(callback: (notice?: MediaInteractionNotice) => void): () => void;
    submitMediaPublish(input: any): Promise<DesktopBridgeResult>;
    queryMediaPublishOptions(input: any): Promise<DesktopBridgeResult>;
    readMediaPublish(input: any): Promise<DesktopBridgeResult>;
    cancelMediaPublish(input: any): Promise<DesktopBridgeResult>;
    resumeMediaPublish(input: any): Promise<DesktopBridgeResult>;
    onMediaPublishEvent(input: { listener: (data: any) => void }): () => void;

    /** 豆包 / ChatGPT AI 创作：平台协议在受控能力包内执行，本桥接仅传参与回传事件。 */
    generateDoubao(input: any): Promise<DesktopBridgeResult>;
    readDoubaoArticle(input: any): Promise<DesktopBridgeResult>;
    deleteDoubaoConversation(input: any): Promise<DesktopBridgeResult>;
    onDoubaoEvent(input: ((data: any) => void) | { listener: (data: any) => void }): () => void;
    generateChatGPT(input: any): Promise<DesktopBridgeResult>;
    generateChatGPTImage(input: any): Promise<DesktopBridgeResult>;
    deleteChatGPTConversation(input: any): Promise<DesktopBridgeResult>;
    onChatGPTEvent(input: ((data: any) => void) | { listener: (data: any) => void }): () => void;
    onChatGPTImageEvent(input: ((data: any) => void) | { listener: (data: any) => void }): () => void;

    tasks: {
        execute(req?: any): Promise<DesktopBridgeResult>;
        query(req?: any): Promise<DesktopBridgeResult>;
        cancel(req?: any): Promise<DesktopBridgeResult>;
    };
    executeTask(payload?: any): Promise<DesktopBridgeResult>;
    queryTask(payload?: any): Promise<DesktopBridgeResult>;
    cancelTask(payload?: any): Promise<DesktopBridgeResult>;

    session: {
        observe(payload?: any): Promise<DesktopBridgeResult>;
        read(payload?: any): Promise<DesktopBridgeResult>;
        capture(payload?: any): Promise<DesktopBridgeResult>;
        close(payload?: any): Promise<DesktopBridgeResult>;
    };
    observeSession(payload?: any): Promise<DesktopBridgeResult>;
    readSession(payload?: any): Promise<DesktopBridgeResult>;
    captureSession(payload?: any): Promise<DesktopBridgeResult>;
    closeSession(payload?: any): Promise<DesktopBridgeResult>;

    events: {
        on(eventName: string, callback: (data: any) => void): () => void;
        once(eventName: string, callback: (data: any) => void): () => void;
    };
    onTabsChanged(callback: (data: any) => void): () => void;
    onTaskCompleted(callback: (data: any) => void): () => void;
    onUpdateChanged(callback: (data: any) => void): () => void;
    onAuthSaved(callback: (data: any) => void): () => void;
}

export function createDesktopBridge(client?: MobileElectronClient): DesktopBridge {
    const cli = client || new MobileElectronClient();
    const safeInvoke = async <T = any>(module: string, action: string, params: Record<string, any> = {}, timeoutMs?: number): Promise<DesktopBridgeResult<T>> => {
        try {
            const raw = await cli.invoke<any>(module, action, params, timeoutMs);
            if (raw && typeof raw === 'object') {
                if (raw.ok === false) {
                    return {
                        ok: false,
                        code: raw.code || 'FAILED',
                        error: raw.error || raw.message || '操作失败'
                    };
                }
                const result: DesktopBridgeResult<T> = {
                    ok: true,
                    code: 'SUCCESS',
                    message: raw.message || '操作成功',
                    ...raw
                };
                if (result.data === undefined) {
                    result.data = raw;
                }
                return result;
            }
            return { ok: true, code: 'SUCCESS', data: raw };
        } catch (err: any) {
            return {
                ok: false,
                code: 'NATIVE_ERROR',
                error: err?.message || '调用移动原生桥接异常'
            };
        }
    };

    const platformName = cli.currentPlatform;
    const capabilities = [
        'session-restore-v1',
        'mobile-runtime-v1',
        'biometrics',
        'floating-window',
        'platform-runtime-v3',
        'doubao-ai-create-v1',
        'chatgpt-ai-create-v1'
    ];

    const platformObj: any = {
        name: platformName,
        toString: () => platformName,
        valueOf: () => platformName,
        getStatus: (req: any = {}) => safeInvoke('platform', 'getStatus', req),
        startAuth: (req: any = {}) => safeInvoke('platform', 'startAuth', req),
        cancelAuth: (req: any = {}) => safeInvoke('platform', 'cancelAuth', req),
        startTask: (req: any = {}) => safeInvoke('platform', 'startTask', req),
        pollTask: (req: any = {}) => safeInvoke('platform', 'pollTask', req),
        cancelTask: (req: any = {}) => safeInvoke('platform', 'cancelTask', req),
        checkAlive: (req: any = {}) => safeInvoke('platform', 'checkAlive', req)
    };

    const tabsListFn = (req: any = {}) => safeInvoke('tabs', 'list', req);
    const tabsMethods = {
        list: (req: any = {}) => safeInvoke('tabs', 'list', req),
        select: (req: any) => safeInvoke('tabs', 'select', typeof req === 'string' ? { id: req } : (req || {})),
        activate: (req: any) => safeInvoke('tabs', 'activate', typeof req === 'string' ? { id: req } : (req || {})),
        close: (req: any) => safeInvoke('tabs', 'close', typeof req === 'string' ? { id: req } : (req || {})),
        navigate: (req: any = {}) => safeInvoke('tabs', 'navigate', req),
        create: (req: any = {}) => safeInvoke('tabs', 'create', req),
        openDevTools: (req: any) => safeInvoke('tabs', 'openDevTools', typeof req === 'string' ? { id: req } : (req || {})),
        dashboard: () => safeInvoke('tabs', 'dashboard', {}),
        openAuthTab: (req: any = {}) => safeInvoke('tabs', 'openAuthTab', req),
        saveAuth: (req: any = {}) => safeInvoke('tabs', 'saveAuth', req)
    };
    const tabsFacade = Object.assign(tabsListFn, tabsMethods);

    const bridge: DesktopBridge = {
        __initialized: true,
        protocolVersion: 1,
        shellVersion: 2,
        platform: platformObj,
        appName: 'MobileElectron',
        version: '2.0.0',
        capabilities,

        system: {
            getRuntime: async (req: any = {}) => {
                const res = await safeInvoke<DesktopRuntimeInfo>('system', 'getRuntime', req);
                if (!res.ok) return res;
                const meta: DesktopRuntimeInfo = {
                    platform: res.platform || platformName,
                    appName: res.appName || 'MobileElectron',
                    version: res.version || '2.0.0',
                    protocolVersion: 1,
                    shellVersion: 2,
                    capabilities: res.capabilities || capabilities
                };
                return {
                    ok: true,
                    code: 'SUCCESS',
                    message: '获取系统运行时信息成功',
                    data: meta,
                    ...meta
                };
            },
            controlWindow: (req: any = {}) => safeInvoke('system', 'controlWindow', req),
            getUpdateStatus: (req: any = {}) => safeInvoke('system', 'getUpdateStatus', req),
            checkUpdates: (req: any = {}) => safeInvoke('system', 'checkUpdates', req),
            installUpdate: (req: any = {}) => safeInvoke('system', 'installUpdate', req)
        },

        runtime: () => bridge.system.getRuntime(),
        controlWindow: (req: any) => bridge.system.controlWindow(req),
        windowAction: (action?: string) => bridge.system.controlWindow({ action }),
        updateStatus: () => bridge.system.getUpdateStatus(),
        checkUpdates: () => bridge.system.checkUpdates(),
        installUpdate: () => bridge.system.installUpdate(),

        tabs: tabsFacade,
        selectTab: (id: any) => bridge.tabs.select(id),
        closeTab: (id: any) => bridge.tabs.close(id),
        dashboard: () => bridge.tabs.dashboard(),
        flushCookies: () => safeInvoke('cookie', 'flush', {}),
        openAuthTab: (payload: any = {}) => bridge.tabs.openAuthTab(payload),
        openDevToolsTab: (id: any) => bridge.tabs.openDevTools(id),
        openDevTools: (req: any) => bridge.tabs.openDevTools(req),

        environments: {
            list: (req: any = {}) => safeInvoke('environments', 'list', req),
            prepareLaunch: (req: any = {}) => safeInvoke('environments', 'prepareLaunch', req),
            launch: (req: any = {}) => safeInvoke('environments', 'launch', req),
            launchEncrypted: (req: any = {}) => safeInvoke('environments', 'launchEncrypted', req),
            close: (req: any) => safeInvoke('environments', 'close', typeof req === 'string' ? { id: req } : (req || {})),
            remove: (req: any) => safeInvoke('environments', 'remove', typeof req === 'string' ? { id: req } : (req || {})),
            update: (req: any = {}) => safeInvoke('environments', 'update', req)
        },
        prepareLaunch: (req: any = {}) => bridge.environments.prepareLaunch(req),
        launchEncrypted: (req: any = {}) => bridge.environments.launchEncrypted(req),

        platformStatus: () => platformObj.getStatus(),
        startPlatformTask: (payload: any = {}) => safeInvoke('platform', 'startTask', payload),
        pollPlatformTask: (payload: any = {}) => safeInvoke('platform', 'pollTask', payload),
        cancelPlatformTask: (payload: any = {}) => safeInvoke('platform', 'cancelTask', payload),
        checkAccountAlive: (req: any = {}) => platformObj.checkAlive(req),

        getFilePath: (file: any) => {
            return (file && typeof file.path === 'string') ? file.path : '';
        },
        allowLocalMedia: (input: any) => safeInvoke('mediaPublish', 'allowLocalMedia', input || {}),
        mediaPublishCapabilities: (input: any = {}) => safeInvoke('mediaPublish', 'capabilities', input),
        mediaInteraction: (input: MediaInteractionRequest) => safeInvoke('mediaPublish', 'interaction', input),
        onMediaInteraction: (callback: (notice?: MediaInteractionNotice) => void) => cli.on('media-interaction:available', callback),
        submitMediaPublish: (input: any) => safeInvoke('mediaPublish', 'submit', input || {}),
        queryMediaPublishOptions: (input: any) => safeInvoke('mediaPublish', 'options', input || {}),
        readMediaPublish: (input: any) => safeInvoke('mediaPublish', 'read', input || {}),
        cancelMediaPublish: (input: any) => safeInvoke('mediaPublish', 'cancel', input || {}),
        resumeMediaPublish: (input: any) => safeInvoke('mediaPublish', 'resume', input || {}),
        onMediaPublishEvent: (input: { listener: (data: any) => void }) => {
            if (!input || typeof input.listener !== 'function') return () => {};
            return cli.on('media-publish:event', input.listener);
        },

        generateDoubao: (input: any) => safeInvoke('aiCreate', 'generate', input || {}, 600000),
        readDoubaoArticle: (input: any) => safeInvoke('aiCreate', 'read-article', input || {}, 180000),
        deleteDoubaoConversation: (input: any) => safeInvoke('aiCreate', 'delete-conversation', input || {}, 60000),
        onDoubaoEvent: (input: ((data: any) => void) | { listener: (data: any) => void }) => {
            const fn = typeof input === 'function' ? input : input?.listener;
            if (typeof fn !== 'function') return () => {};
            return cli.on('ai-create:event', fn);
        },
        generateChatGPT: (input: any) => safeInvoke('aiCreate', 'generate-chatgpt', input || {}, 600000),
        generateChatGPTImage: (input: any) => safeInvoke('aiCreate', 'generate-chatgpt-image', input || {}, 600000),
        deleteChatGPTConversation: (input: any) => safeInvoke('aiCreate', 'delete-chatgpt-conversation', input || {}, 60000),
        onChatGPTEvent: (input: ((data: any) => void) | { listener: (data: any) => void }) => {
            const fn = typeof input === 'function' ? input : input?.listener;
            if (typeof fn !== 'function') return () => {};
            return cli.on('ai-create:chatgpt-event', fn);
        },
        onChatGPTImageEvent: (input: ((data: any) => void) | { listener: (data: any) => void }) => {
            const fn = typeof input === 'function' ? input : input?.listener;
            if (typeof fn !== 'function') return () => {};
            return cli.on('ai-create:chatgpt-event', fn);
        },

        tasks: {
            execute: (req: any = {}) => safeInvoke('tasks', 'execute', req),
            query: (req: any = {}) => safeInvoke('tasks', 'query', req),
            cancel: (req: any = {}) => safeInvoke('tasks', 'cancel', req)
        },
        executeTask: (payload: any = {}) => bridge.tasks.execute(payload),
        queryTask: (payload: any = {}) => bridge.tasks.query(payload),
        cancelTask: (payload: any = {}) => bridge.tasks.cancel(payload),

        session: {
            observe: (payload: any = {}) => safeInvoke('session', 'observe', payload),
            read: (payload: any = {}) => safeInvoke('session', 'read', payload),
            capture: (payload: any = {}) => safeInvoke('session', 'capture', payload),
            close: (payload: any = {}) => safeInvoke('session', 'close', payload)
        },
        observeSession: (payload: any = {}) => safeInvoke('session', 'observe', payload),
        readSession: (payload: any = {}) => safeInvoke('session', 'read', payload),
        captureSession: (payload: any = {}) => safeInvoke('session', 'capture', payload),
        closeSession: (payload: any = {}) => safeInvoke('session', 'close', payload),

        events: {
            on: (eventName: string, callback: (data: any) => void) => cli.on(eventName, callback),
            once: (eventName: string, callback: (data: any) => void) => {
                const unsub = cli.on(eventName, (data: any) => {
                    unsub();
                    callback(data);
                });
                return unsub;
            }
        },
        onTabsChanged: (callback: (data: any) => void) => cli.on('tabs:changed', callback),
        onTaskCompleted: (callback: (data: any) => void) => cli.on('tasks:completed', callback),
        onUpdateChanged: (callback: (data: any) => void) => cli.on('updates:changed', callback),
        onAuthSaved: (callback: (data: any) => void) => cli.on('authorization:saved', callback)
    };

    return bridge;
}
