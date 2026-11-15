/**
 * @file node.ts
 * @description Mobile Electron - Node.js 运行时通信模块
 * 支持与嵌入式 Node.js 独立运行时的双向 RPC 调用与事件投递
 */

import { MobileElectronClient } from '../client';

export interface NodeRuntimeStatus {
    state: 'IDLE' | 'STARTING' | 'RUNNING' | 'STOPPED' | 'ERROR';
    abi: string;
    error?: string;
    nodeInfo?: {
        status?: string;
        version?: string;
        arch?: string;
        pid?: number;
        dataDir?: string;
    };
}

export class NodeModule {
    private readonly client: MobileElectronClient;

    constructor(client: MobileElectronClient) {
        this.client = client;
    }

    /**
     * 获取 Node.js 运行时状态与运行信息
     */
    public async status(): Promise<NodeRuntimeStatus> {
        return this.client.invoke<NodeRuntimeStatus>('node', 'status', {});
    }

    /**
     * 启动或确认启动 Node.js 运行时
     */
    public async start(): Promise<NodeRuntimeStatus> {
        return this.client.invoke<NodeRuntimeStatus>('node', 'start', {});
    }

    /**
     * 向 Node.js 独立运行时发起 RPC 调用并等待返回
     * @param action 调用的 Node.js 业务动作名称（例如 'getSystemInfo', 'sha256', 'fsTest'）
     * @param params 传递给 Node.js 的参数对象
     */
    public async invoke<T = any>(action: string, params: Record<string, any> = {}): Promise<T> {
        return this.client.invoke<T>('node', 'invoke', { action, params });
    }

    /**
     * 向 Node.js 发送事件
     * @param event 事件名称
     * @param payload 事件载荷
     */
    public async send(event: string, payload: Record<string, any> = {}): Promise<boolean> {
        const res = await this.client.invoke<{ ok: boolean }>('node', 'send', { event, payload });
        return Boolean(res && res.ok);
    }
}
