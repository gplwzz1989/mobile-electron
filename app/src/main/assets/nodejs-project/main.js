/**
 * Mobile Electron - Node.js 主业务入口
 * 运行在独立的 Node 运行时线程中，支持 NPM 生态与 Node.js 原生标准库
 */

const bridge = require('node-bridge');
const os = require('os');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

console.log('[NodeRuntime] Main script starting...');
console.log(`[NodeRuntime] Node.js version: ${process.version}, arch: ${process.arch}, pid: ${process.pid}`);

// 1. 注册 RPC 方法：获取 Node.js 与系统环境信息
bridge.rpc.handle('getSystemInfo', async (params) => {
  return {
    nodeVersion: process.version,
    arch: process.arch,
    platform: process.platform,
    pid: process.pid,
    uptime: process.uptime(),
    memoryUsage: process.memoryUsage(),
    cpuCount: os.cpus().length,
    totalMem: os.totalmem(),
    freeMem: os.freemem(),
    dataDir: bridge.getDataDir()
  };
});

// 2. 注册 RPC 方法：计算哈希（验证 crypto 模块与算法）
bridge.rpc.handle('sha256', async (params) => {
  const text = (params && params.text) || '';
  const hash = crypto.createHash('sha256').update(text, 'utf8').digest('hex');
  return {
    input: text,
    algorithm: 'sha256',
    hash: hash
  };
});

// 3. 注册 RPC 方法：沙箱文件读写测试（验证 fs 模块与应用私有目录访问）
bridge.rpc.handle('fsTest', async (params) => {
  const dataDir = bridge.getDataDir();
  const testFileName = `test_${Date.now()}.txt`;
  const filePath = path.join(dataDir, testFileName);
  const content = params && params.content ? params.content : `Hello from Node.js at ${new Date().toISOString()}`;

  // 写入文件
  fs.writeFileSync(filePath, content, 'utf8');

  // 读回文件
  const readBack = fs.readFileSync(filePath, 'utf8');

  // 清理测试文件
  fs.unlinkSync(filePath);

  return {
    ok: true,
    dataDir,
    writtenContent: content,
    readBackContent: readBack,
    verified: content === readBack
  };
});

// 4. 注册通用 Echo 与事件通道
bridge.channel.on('ping', (data) => {
  console.log('[NodeRuntime] Received ping:', JSON.stringify(data));
  bridge.channel.post('pong', {
    replyTo: data,
    timestamp: Date.now(),
    nodeVersion: process.version
  });
});

// 5. 注册平台能力与账号真实存活检测 RPC
let platformRuntime = null;
function getPlatformRuntime() {
  if (!platformRuntime) {
    const runtimePath = path.join(__dirname, 'authorization-runtime.js');
    if (fs.existsSync(runtimePath)) {
      try {
        const code = fs.readFileSync(runtimePath, 'utf8');
        const vm = require('vm');
        const context = vm.createContext({
          module: { exports: {} },
          exports: {},
          window: {},
          URL,
          setTimeout,
          clearTimeout,
          fetch,
          AbortSignal,
          TextDecoder
        });
        new vm.Script(code).runInContext(context);
        platformRuntime = context.window.MediaPlatform || context.module.exports;
        console.log('[NodeRuntime] Successfully initialized platformRuntime from authorization-runtime.js');
      } catch (err) {
        console.error('[NodeRuntime] Failed to load authorization-runtime.js:', err);
      }
    } else {
      console.warn('[NodeRuntime] authorization-runtime.js not found at:', runtimePath);
    }
  }
  return platformRuntime;
}

bridge.rpc.handle('getPlatformCatalog', async () => {
  const runtime = getPlatformRuntime();
  return {
    ok: true,
    catalog: runtime?.catalog || []
  };
});

bridge.rpc.handle('getPlatformInfo', async (params) => {
  const runtime = getPlatformRuntime();
  const key = (params && (params.platformKey || params.platform || ''))?.trim()?.toLowerCase();
  const item = runtime?.catalog?.find(p => p.key === key);
  if (!item) {
    return { ok: false, error: '客户端能力包尚未支持平台: ' + key };
  }
  return { ok: true, platform: item };
});

bridge.rpc.handle('checkAccountAlive', async (params) => {
  const plat = params && (params.platform || params.platformKey || 'unknown');
  console.log(`[NodeRuntime] Received checkAccountAlive RPC for platform: ${plat}`);
  try {
    const runtime = getPlatformRuntime();
    if (runtime && typeof runtime.checkAccountAlive === 'function') {
      const result = await runtime.checkAccountAlive(params || {});
      console.log(`[NodeRuntime] Real checkAccountAlive result for ${plat}:`, JSON.stringify(result));
      return result;
    }
    console.warn('[NodeRuntime] platformRuntime not available, returning safe fallback');
    return { code: -2, msg: '账号检测能力尚未就绪，请稍后重试。', data: -2 };
  } catch (err) {
    console.error(`[NodeRuntime] checkAccountAlive execution error for ${plat}:`, err);
    return { code: -4, msg: '账号检测未完成，请稍后重试。', data: -4 };
  }
});

bridge.rpc.handle('getAccountInfo', async (params) => {
  const plat = params && (params.platformKey || params.platform || 'unknown');
  console.log(`[NodeRuntime] Received getAccountInfo RPC for platform: ${plat}`);
  try {
    const runtime = getPlatformRuntime();
    if (!runtime || typeof runtime.getAccountInfo !== 'function') {
      return { ok: false, code: 'RUNTIME_UNAVAILABLE', error: '平台能力包尚未就绪，无法获取账号信息' };
    }
    const result = await runtime.getAccountInfo({
      platformKey: plat,
      authorizationEntry: typeof params.authorizationEntry === 'string' ? params.authorizationEntry : undefined,
      cookies: Array.isArray(params.cookies) ? params.cookies : [],
      storage: (params.storage && typeof params.storage === 'object') ? params.storage : {},
      url: typeof params.url === 'string' ? params.url : undefined
    });
    console.log(`[NodeRuntime] Real getAccountInfo result for ${plat}:`, JSON.stringify(result));
    return { ...result, packageVersion: runtime.version };
  } catch (err) {
    console.error(`[NodeRuntime] getAccountInfo execution error for ${plat}:`, err);
    return { ok: false, code: 'EXECUTION_ERROR', error: err.message || '获取账号身份异常' };
  }
});

// 发布执行由独立能力包承载，业务网页只通过受控媒体发布桥接调用。
const { MediaPublishHost } = require('./media-publish-host');
let mediaPublishHost;
try {
  if (process.argv[2] && process.argv[3]) {
    mediaPublishHost = new MediaPublishHost({
      directory: process.argv[3],
      homeUrl: process.argv[2],
      onInteractionAvailable: notice => bridge.channel.post('media-interaction:available', notice),
      onEvent: event => bridge.channel.post('media-publish:event', event)
    });
  }
} catch {
  console.warn('[NodeRuntime] Media publish host initialization failed');
}
bridge.rpc.handle('internal.mediaPublish', ({ action, input }) => mediaPublishHost?.invoke(action, input) ??
  { ok: false, code: 'CAPABILITY_UNAVAILABLE', error: '发布能力尚未就绪，请重启客户端。' });

// AI 创作由同一个能力包承载；流式事件经独立通道回推网页，避免与发布事件混淆。
bridge.rpc.handle('internal.aiCreate', ({ action, input }) => mediaPublishHost?.invokeAi(action, input, event => {
  const channel = (action === 'generate-chatgpt' || action === 'generate-chatgpt-image') ? 'ai-create:chatgpt-event' : 'ai-create:event';
  bridge.channel.post(channel, event);
}) ?? { ok: false, code: 'CAPABILITY_UNAVAILABLE', error: 'AI 创作能力尚未就绪，请重启客户端。' });

// 6. 向原生层广播就绪状态
bridge.channel.post('ready', {
  status: 'ready',
  version: process.version,
  arch: process.arch,
  pid: process.pid,
  dataDir: bridge.getDataDir()
});

console.log('[NodeRuntime] Initialization completed, event listeners active.');
