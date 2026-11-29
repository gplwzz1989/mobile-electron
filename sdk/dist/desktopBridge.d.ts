/**
 * @file desktopBridge.ts
 * @description Mobile Electron 双端对齐标准 window.desktopBridge 门面与异步信封契约实现
 */
import { MobileElectronClient } from './client';
export interface MediaInteractionRequest {
    method: 'getCapabilities' | 'listConversations' | 'getConversation' | 'listMessages' | 'listCommentedContents' | 'listComments' | 'sendMessage' | 'sendComment' | 'startSubscription' | 'getSubscriptionState' | 'readEvents' | 'acknowledgeEvents' | 'stopSubscription';
    args: Record<string, unknown>;
}
export interface MediaInteractionNotice {
    streamKey?: string;
}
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
    onMediaPublishEvent(input: {
        listener: (data: any) => void;
    }): () => void;
    /** 豆包 / ChatGPT AI 创作：平台协议在受控能力包内执行，本桥接仅传参与回传事件。 */
    generateDoubao(input: any): Promise<DesktopBridgeResult>;
    readDoubaoArticle(input: any): Promise<DesktopBridgeResult>;
    deleteDoubaoConversation(input: any): Promise<DesktopBridgeResult>;
    onDoubaoEvent(input: ((data: any) => void) | {
        listener: (data: any) => void;
    }): () => void;
    generateChatGPT(input: any): Promise<DesktopBridgeResult>;
    generateChatGPTImage(input: any): Promise<DesktopBridgeResult>;
    deleteChatGPTConversation(input: any): Promise<DesktopBridgeResult>;
    onChatGPTEvent(input: ((data: any) => void) | {
        listener: (data: any) => void;
    }): () => void;
    onChatGPTImageEvent(input: ((data: any) => void) | {
        listener: (data: any) => void;
    }): () => void;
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
export declare function createDesktopBridge(client?: MobileElectronClient): DesktopBridge;
