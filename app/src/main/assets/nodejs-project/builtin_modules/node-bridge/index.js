/**
 * Mobile Electron - Node.js Native Bridge
 * 提供 Node.js 运行时与原生主进程/前端容器之间的双向事件通信与 RPC 调用通道
 */

const EventEmitter = require('events');

let NativeBridge = null;
try {
  NativeBridge = process._linkedBinding('node_bridge');
} catch (e1) {
  try {
    NativeBridge = process._linkedBinding('rn_bridge');
  } catch (e2) {
    console.error('[NodeBridge] Native module node_bridge / rn_bridge not found:', e1.message);
  }
}

const EVENT_CHANNEL = '_EVENTS_';
const SYSTEM_CHANNEL = '_SYSTEM_';
const RPC_CHANNEL = '_RPC_';

class MessageCodec {
  constructor(event, payload) {
    this.event = event;
    this.payload = typeof payload !== 'undefined' ? JSON.stringify(payload) : undefined;
  }

  static serialize(event, payload) {
    const envelope = new MessageCodec(event, payload);
    return JSON.stringify(envelope);
  }

  static deserialize(message) {
    try {
      const envelope = JSON.parse(message);
      if (typeof envelope.payload !== 'undefined') {
        envelope.payload = JSON.parse(envelope.payload);
      }
      return envelope;
    } catch (e) {
      return { event: 'raw', payload: message };
    }
  }
}

class Channel extends EventEmitter {
  constructor(name) {
    super();
    this.name = name;
  }

  /**
   * 发送自定义事件到 Native / Web
   */
  post(event, payload) {
    if (NativeBridge && NativeBridge.sendMessage) {
      NativeBridge.sendMessage(this.name, MessageCodec.serialize(event, payload));
    }
  }

  /**
   * 简单消息发送（兼容模式）
   */
  send(message) {
    if (NativeBridge && NativeBridge.sendMessage) {
      if (typeof message === 'object') {
        this.post('message', message);
      } else {
        NativeBridge.sendMessage(this.name, String(message));
      }
    }
  }

  /**
   * 内部处理来自 Native 的数据分发
   */
  _processData(data) {
    const envelope = MessageCodec.deserialize(data);
    if (envelope.event) {
      this.emit(envelope.event, envelope.payload);
    }
    // 同时分发泛型数据
    this.emit('data', data);
  }
}

// 默认通道单例
const eventChannel = new Channel(EVENT_CHANNEL);
const rpcChannel = new Channel(RPC_CHANNEL);

// 注册 Native 回调通道
if (NativeBridge && NativeBridge.registerChannel) {
  NativeBridge.registerChannel(EVENT_CHANNEL, (channelName, message) => {
    eventChannel._processData(message);
  });

  NativeBridge.registerChannel(RPC_CHANNEL, (channelName, message) => {
    try {
      const req = JSON.parse(message);
      handleRpcRequest(req);
    } catch (e) {
      console.error('[NodeBridge] Failed to parse RPC message:', e.message);
    }
  });
}

// RPC 处理器表
const rpcHandlers = new Map();

function handleRpcRequest(req) {
  const { id, action, params } = req;
  const handler = rpcHandlers.get(action);
  if (!handler) {
    sendRpcResponse(id, false, null, `Unknown Node.js RPC action: ${action}`);
    return;
  }

  Promise.resolve()
    .then(() => handler(params))
    .then((result) => {
      sendRpcResponse(id, true, result, null);
    })
    .catch((err) => {
      sendRpcResponse(id, false, null, err.message || String(err));
    });
}

function sendRpcResponse(id, ok, data, error) {
  if (NativeBridge && NativeBridge.sendMessage) {
    const res = JSON.stringify({
      id,
      ok,
      data: ok ? data : undefined,
      error: !ok ? error : undefined
    });
    NativeBridge.sendMessage(RPC_CHANNEL, res);
  }
}

/**
 * 注册 RPC Action 供前端或原生层调用
 */
function handle(action, callback) {
  rpcHandlers.set(action, callback);
}

/**
 * 获取可写数据目录
 */
function getDataDir() {
  if (NativeBridge && NativeBridge.getDataDir) {
    return NativeBridge.getDataDir();
  }
  return process.cwd();
}

module.exports = {
  channel: eventChannel,
  rpc: {
    handle,
    sendResponse: sendRpcResponse
  },
  getDataDir,
  MessageCodec
};
