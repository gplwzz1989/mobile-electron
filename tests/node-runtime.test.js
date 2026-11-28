// tests/node-runtime.test.js - Node.js 嵌入式运行时与通信桥接契约测试

const assert = require('assert');
const path = require('path');

async function testNodeRuntime() {
  console.log('  ▸ 测试 Node.js 嵌入式独立运行时模块契约与内置 node-bridge 编解码...');

  // 1. 验证 SDK 导出的 node 模块
  const sdkPath = path.resolve(__dirname, '../sdk/dist/index.cjs');
  const { electron, MobileElectron } = require(sdkPath);

  assert.ok(electron.node, 'electron.node 模块必须存在');
  assert.strictEqual(typeof electron.node.status, 'function', 'status() 必须为函数');
  assert.strictEqual(typeof electron.node.start, 'function', 'start() 必须为函数');
  assert.strictEqual(typeof electron.node.invoke, 'function', 'invoke() 必须为函数');
  assert.strictEqual(typeof electron.node.send, 'function', 'send() 必须为函数');

  // 2. 测试状态查询与运行信息契约
  const status = await electron.node.status();
  assert.ok(status, 'status 应返回有效对象');
  assert.ok(['IDLE', 'STARTING', 'RUNNING', 'STOPPED', 'ERROR'].includes(status.state), 'state 必须为有效枚举');
  assert.strictEqual(status.abi, 'arm64-v8a', '默认或模拟 ABI 必须为目标 arm64-v8a');
  assert.ok(status.nodeInfo, 'nodeInfo 必须存在');
  assert.ok(status.nodeInfo.version, 'nodeInfo 必须包含 version');

  // 3. 测试 RPC 异步调用契约
  const hashRes = await electron.node.invoke('sha256', { text: 'hello-mobile-electron' });
  assert.ok(hashRes, 'sha256 调用必须返回结果');
  assert.strictEqual(hashRes.algorithm, 'sha256');

  const sysInfo = await electron.node.invoke('getSystemInfo');
  assert.ok(sysInfo, 'getSystemInfo 必须返回环境信息');
  assert.ok(sysInfo.nodeVersion.startsWith('v22.'), 'nodeVersion 必须匹配 Node.js 22 系列 (与 PC 端 electron 一致)');

  // 4. 测试事件发送契约
  const sendRes = await electron.node.send('ping', { time: Date.now() });
  assert.strictEqual(sendRes, true, 'send 事件投递应成功返回 true');

  // 5. 验证 Android Gradle 文件的 ABI Splits 分包配置
  const fs = require('fs');
  const gradleContent = fs.readFileSync(path.resolve(__dirname, '../app/build.gradle'), 'utf8');
  assert.ok(gradleContent.includes('splits {'), 'build.gradle 必须包含 splits 配置');
  assert.ok(gradleContent.includes('include "arm64-v8a"'), 'splits.abi 必须包含 arm64-v8a');
  assert.ok(gradleContent.includes('universalApk false'), 'universalApk 必须为 false (按架构分别打包)');
  assert.ok(gradleContent.includes('targetAbi'), '必须支持 targetAbi 单架构快速打包参数');

  // 6. 验证随包内嵌的 node-bridge MessageCodec 编解码一致性
  const bridgePath = path.resolve(__dirname, '../app/src/main/assets/nodejs-project/builtin_modules/node-bridge/index.js');
  const nodeBridge = require(bridgePath);
  assert.ok(nodeBridge.MessageCodec, 'MessageCodec 必须存在');

  const rawPayload = { action: 'test', count: 100, ok: true };
  const serialized = nodeBridge.MessageCodec.serialize('customEvent', rawPayload);
  assert.strictEqual(typeof serialized, 'string', '序列化产物应为字符串');

  const deserialized = nodeBridge.MessageCodec.deserialize(serialized);
  assert.strictEqual(deserialized.event, 'customEvent');
  assert.deepStrictEqual(deserialized.payload, rawPayload);

  // 6. 验证兼容性别名 rn-bridge
  const rnBridgePath = path.resolve(__dirname, '../app/src/main/assets/nodejs-project/builtin_modules/rn-bridge/index.js');
  const rnBridge = require(rnBridgePath);
  assert.strictEqual(rnBridge, nodeBridge, 'rn-bridge 必须完全指向 node-bridge');

  // 7. 验证移动端 MediaPublishHost 与 desktopBridge 已接入 ChatGPT 纯 Node 生图与会话清理
  const os = require('os');
  const crypto = require('crypto');
  const { createDesktopBridge } = require(sdkPath);
  const bridge = createDesktopBridge();
  assert.strictEqual(typeof bridge.generateChatGPT, 'function', 'desktopBridge.generateChatGPT 必须存在');
  assert.strictEqual(typeof bridge.generateChatGPTImage, 'function', 'desktopBridge.generateChatGPTImage 必须存在');
  assert.strictEqual(typeof bridge.deleteChatGPTConversation, 'function', 'desktopBridge.deleteChatGPTConversation 必须存在');
  assert.strictEqual(typeof bridge.onChatGPTEvent, 'function', 'desktopBridge.onChatGPTEvent 必须存在');
  assert.strictEqual(typeof bridge.onChatGPTImageEvent, 'function', 'desktopBridge.onChatGPTImageEvent 必须存在');
  assert.ok(bridge.capabilities.includes('chatgpt-ai-create-v1'), 'capabilities 必须声明 chatgpt-ai-create-v1');

  const { MediaPublishHost } = require('../app/src/main/assets/nodejs-project/media-publish-host');
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'mobile-chatgpt-host-'));
  try {
    const host = new MediaPublishHost({ directory: tmpDir, homeUrl: 'https://workspace.example/', onEvent: () => {} });
    const emitted = [];
    const convId = '11111111-2222-3333-4444-555555555555';
    host.ready = Promise.resolve();
    host.ai = {
      chatgptText: async function* (input) {
        assert.strictEqual(input.userAgent, 'MobileTestUA/1.0');
        yield { type: 'progress', message: '正在向 ChatGPT 发送文章创作请求…' };
        yield { type: 'text-delta', delta: '# 移动端文章\n\n正文完成', text: '# 移动端文章\n\n正文完成' };
        yield { type: 'complete', result: { platform: 'chatgpt', kind: 'text', conversation: { id: convId }, text: '# 移动端文章\n\n正文完成', replyText: '# 移动端文章\n\n正文完成', artifacts: [], images: [], music: [] } };
      },
      chatgptImage: async function* (input) {
        assert.strictEqual(input.userAgent, 'MobileTestUA/1.0');
        yield { type: 'progress', message: '正在向 ChatGPT 提交图片生成请求…' };
        const img = { id: 'file_m1', mimeType: 'image/png', width: 1024, height: 1024, base64: 'iVBORw0KGgo=' };
        yield { type: 'image', image: img };
        yield { type: 'complete', result: { platform: 'chatgpt', kind: 'image', conversation: { id: convId }, images: [img] } };
      },
      deleteChatGPTConversation: async (input) => ({ platform: 'chatgpt', conversationId: input.conversationId, deleted: true })
    };

    const genRes = await host.invokeAi('generate-chatgpt-image', {
      kind: 'image',
      cookie: 'oai-did=test; __Secure-next-auth.session-token=tok',
      prompt: '画一只橘猫',
      userAgent: 'MobileTestUA/1.0',
      stream: true
    }, ev => emitted.push(ev));
    assert.strictEqual(genRes.ok, true);
    assert.strictEqual(genRes.data.platform, 'chatgpt');
    assert.strictEqual(genRes.data.images[0].id, 'chatgpt-file_m1');
    assert.strictEqual(genRes.data.images[0].url, 'data:image/png;base64,iVBORw0KGgo=');
    assert.strictEqual(genRes.data.conversation.id, convId);
    assert.ok(emitted.some(e => e.type === 'image' && e.image.url === 'data:image/png;base64,iVBORw0KGgo='));

    const textEmitted = [];
    const textRes = await host.invokeAi('generate-chatgpt', {
      kind: 'text',
      cookie: 'oai-did=test; __Secure-next-auth.session-token=tok',
      prompt: '写一篇移动端测试文章',
      userAgent: 'MobileTestUA/1.0',
      stream: true
    }, ev => textEmitted.push(ev));
    assert.strictEqual(textRes.ok, true);
    assert.strictEqual(textRes.data.platform, 'chatgpt');
    assert.strictEqual(textRes.data.kind, 'text');
    assert.strictEqual(textRes.data.text, '# 移动端文章\n\n正文完成');
    assert.ok(textEmitted.some(e => e.type === 'text-delta' && e.text === '# 移动端文章\n\n正文完成'));

    const delRes = await host.invokeAi('delete-chatgpt-conversation', {
      cookie: 'oai-did=test',
      conversationId: convId,
      userAgent: 'MobileTestUA/1.0'
    });
    assert.deepStrictEqual(delRes, { ok: true, data: { platform: 'chatgpt', conversationId: convId, deleted: true } });
  } finally {
    const recycle = path.join(os.tmpdir(), '媒体测试回收站');
    fs.mkdirSync(recycle, { recursive: true });
    fs.renameSync(tmpDir, path.join(recycle, path.basename(tmpDir) + '-' + crypto.randomUUID().slice(0, 8)));
  }

  console.log('    ✔ Node.js 独立运行时 SDK 模块契约、node-bridge 编解码与 ChatGPT 纯 Node 桥接 100% 通过');
}

module.exports = { testNodeRuntime };

if (require.main === module) {
  testNodeRuntime().catch(err => {
    console.error(err);
    process.exit(1);
  });
}
