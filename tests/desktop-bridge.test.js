// tests/desktop-bridge.test.js - 双端兼容桥接注入层与 desktop-sdk.js 契约测试

const assert = require('assert');
const path = require('path');
const vm = require('vm');
const fs = require('fs');

async function testDesktopBridge() {
  console.log('  ▸ 测试双端兼容桥接注入层 (window.desktopBridge) 与 SaaS 握手规范...');

  // 1. 验证编译产物中导出的 desktopBridge 与 SDK 门面
  const sdkPath = path.resolve(__dirname, '../sdk/dist/index.cjs');
  const { electron, MobileElectron, createDesktopBridge } = require(sdkPath);

  assert.ok(electron.desktopBridge, 'electron.desktopBridge 门面对象必须存在');
  assert.strictEqual(electron.desktopBridge.protocolVersion, 1, '协议版本 protocolVersion 必须为 1');
  assert.strictEqual(electron.desktopBridge.shellVersion, 2, '外壳版本 shellVersion 必须为 2');
  assert.ok(Array.isArray(electron.desktopBridge.capabilities), 'capabilities 必须为数组');
  assert.ok(electron.desktopBridge.capabilities.includes('session-restore-v1'), '必须声明 session-restore-v1 能力');
  assert.ok(electron.desktopBridge.capabilities.includes('mobile-runtime-v1'), '必须声明 mobile-runtime-v1 能力');
  assert.ok(electron.desktopBridge.capabilities.includes('platform-runtime-v3'), '必须声明 platform-runtime-v3 能力');

  // 2. 验证 desktop.system.getRuntime() 与 desktop.runtime() 握手返回
  const runtimeMeta = await electron.desktopBridge.system.getRuntime();
  assert.strictEqual(runtimeMeta.ok, true, 'getRuntime 必须返回 ok: true');
  assert.strictEqual(runtimeMeta.code, 'SUCCESS', 'getRuntime 成功响应 code 必须为 SUCCESS');
  assert.ok(runtimeMeta.capabilities.length > 0, '运行时返回必须包含 capabilities');
  assert.ok(runtimeMeta.data && runtimeMeta.data.capabilities, '嵌套 data 字段必须同时可用以保证双向兼容');

  const directRuntime = await electron.desktopBridge.runtime();
  assert.strictEqual(directRuntime.ok, true, 'desktop.runtime() 快捷调用必须返回 ok: true');
  assert.strictEqual(directRuntime.platform, 'web-mock', 'Mock 模式下平台识别为 web-mock');

  // 3. 验证系统与窗口控制、更新状态等信封返回
  const winRes = await electron.desktopBridge.controlWindow({ action: 'minimize' });
  assert.strictEqual(winRes.ok, true, 'controlWindow 必须返回标准成功信封');

  const updateRes = await electron.desktopBridge.updateStatus();
  assert.strictEqual(updateRes.ok, true, 'updateStatus 必须返回标准成功信封');

  const checkRes = await electron.desktopBridge.checkUpdates();
  assert.strictEqual(checkRes.ok, true, 'checkUpdates 必须返回标准成功信封');

  // 3.1 验证 PC 最近新增接口对齐：账号存活检测 (platform.checkAlive / checkAccountAlive)
  assert.strictEqual(typeof electron.desktopBridge.platform.checkAlive, 'function', 'platform.checkAlive 必须存在');
  assert.strictEqual(typeof electron.desktopBridge.checkAccountAlive, 'function', 'checkAccountAlive 必须存在');
  const aliveRes1 = await electron.desktopBridge.platform.checkAlive({ accountId: 'acc_1' });
  assert.strictEqual(aliveRes1.code, 0, 'checkAlive 返回 code 必须为 0');
  const aliveRes2 = await electron.desktopBridge.checkAccountAlive({ accountId: 'acc_1' });
  assert.strictEqual(aliveRes2.code, 0, 'checkAccountAlive 返回 code 必须为 0');

  // 3.2 验证 PC 最近新增接口对齐：媒体发布能力与本地媒体直通 (mediaPublish* / allowLocalMedia / getFilePath)
  assert.strictEqual(typeof electron.desktopBridge.mediaPublishCapabilities, 'function', 'mediaPublishCapabilities 必须存在');
  assert.strictEqual(typeof electron.desktopBridge.submitMediaPublish, 'function', 'submitMediaPublish 必须存在');
  assert.strictEqual(typeof electron.desktopBridge.getFilePath, 'function', 'getFilePath 必须存在');
  assert.strictEqual(typeof electron.desktopBridge.allowLocalMedia, 'function', 'allowLocalMedia 必须存在');

  const pubCaps = await electron.desktopBridge.mediaPublishCapabilities();
  assert.strictEqual(pubCaps.ok, true, 'mediaPublishCapabilities 必须返回成功信封');
  assert.strictEqual(pubCaps.protocol, 'media-publish/1', '发布协议必须为 media-publish/1');
  assert.ok(pubCaps.platforms.length >= 6, '必须包含多媒体与图文平台');

  const filePath = electron.desktopBridge.getFilePath({ path: '/storage/emulated/0/DCIM/test.png' });
  assert.strictEqual(filePath, '/storage/emulated/0/DCIM/test.png', 'getFilePath 提取本地路径成功');

  // 4. 验证原生生成的注入脚本 (JsBridgeEngine.generateDesktopBridgeScript)
  // 在独立的 VM 沙箱中模拟 Android 容器注入与 dispatch 调度
  console.log('    • 校验原生注入脚本在独立沙箱中的初始化与 RPC 信封交互...');
  
  // 从 Android 端生成的标准脚本逻辑
  // 读取 app/src/main/java/.../JsBridgeEngine.java 中的脚本字符串定义
  const javaEnginePath = path.resolve(__dirname, '../app/src/main/java/com/example/cookiebrowser/bridge/JsBridgeEngine.java');
  const javaContent = fs.readFileSync(javaEnginePath, 'utf8');
  assert.ok(javaContent.includes('generateDesktopBridgeScript'), 'JsBridgeEngine 必须包含 generateDesktopBridgeScript 静态方法');

  // 模拟沙箱 DOM Window 与 AndroidBridge
  const sandboxWindow = {
    console: {
      log: () => {},
      error: console.error,
      warn: console.warn
    },
    setTimeout,
    clearTimeout,
    Date,
    JSON,
    AndroidBridge: {
      dispatch: (payloadStr) => {
        const req = JSON.parse(payloadStr);
        // 模拟原生 Native 响应
        setTimeout(() => {
          if (req.module === 'system' && (req.action === 'getRuntime' || req.action === 'runtime')) {
            const resp = {
              id: req.id,
              code: 200,
              data: {
                ok: true,
                platform: 'android',
                appName: 'MobileElectron',
                version: '2.0.0',
                protocolVersion: 1,
                shellVersion: 2,
                capabilities: [
                  'session-restore-v1',
                  'mobile-runtime-v1',
                  'biometrics',
                  'floating-window',
                  'platform-runtime-v3'
                ]
              },
              message: 'success'
            };
            sandboxWindow.__onNativeRpcResponse(JSON.stringify(resp));
          } else if (req.module === 'system' && req.action === 'controlWindow') {
            const resp = {
              id: req.id,
              code: 200,
              data: { success: true },
              message: 'success'
            };
            sandboxWindow.__onNativeRpcResponse(JSON.stringify(resp));
          } else {
            const resp = {
              id: req.id,
              code: 404,
              data: {},
              message: `未找到模块动作: ${req.module}.${req.action}`
            };
            sandboxWindow.__onNativeRpcResponse(JSON.stringify(resp));
          }
        }, 5);
      }
    }
  };

  // 提取 generateDesktopBridgeScript 内的 JS 源码并注入到 VM 沙箱
  const scriptMatch = javaContent.match(/return\s+"([\s\S]*?)";\s*\}/);
  assert.ok(scriptMatch, '提取原生注入脚本字符串成功');
  const rawJsScript = eval('"' + scriptMatch[1] + '"');

  vm.createContext(sandboxWindow);
  vm.runInContext(rawJsScript, sandboxWindow);

  assert.ok(sandboxWindow.desktopBridge, '原生脚本注入后 window.desktopBridge 必须存在');
  assert.strictEqual(sandboxWindow.desktopBridge.protocolVersion, 1);
  assert.strictEqual(String(sandboxWindow.desktopBridge.platform), 'android');

  // 执行原生沙箱中的 getRuntime 异步握手
  const sandboxRuntime = await sandboxWindow.desktopBridge.system.getRuntime();
  assert.strictEqual(sandboxRuntime.ok, true, '沙箱中 getRuntime 握手必须成功');
  assert.strictEqual(sandboxRuntime.platform, 'android');
  assert.ok(sandboxRuntime.capabilities.includes('session-restore-v1'));

  // 执行原生沙箱中未知动作测试错误信封
  const unknownCall = await sandboxWindow.desktopBridge.system.installUpdate();
  assert.strictEqual(unknownCall.ok, false, '未定义/出错操作必须返回 ok: false');
  assert.ok(unknownCall.error.includes('未找到模块动作'), '错误信封必须携带清晰说明');

  // 5. 核心集成验证：与真实的 SaaS desktop-sdk.js 契约完全对齐
  console.log('    • 校验与 SaaS 官方 public/desktop-sdk.js 的透明识别与 window.workspaceBridge 激活...');
  const saasSdkPath = path.resolve(__dirname, '../../saas-server/public/desktop-sdk.js');
  if (fs.existsSync(saasSdkPath)) {
    const saasSdkCode = fs.readFileSync(saasSdkPath, 'utf8');

    // 在 sandboxWindow 环境下执行 SaaS 前端的 desktop-sdk.js
    sandboxWindow.window = sandboxWindow;
    vm.runInContext(saasSdkCode, sandboxWindow);

    assert.ok(sandboxWindow.workspaceBridge, 'desktop-sdk.js 必须成功识别 desktopBridge 并激活 window.workspaceBridge');
    assert.strictEqual(typeof sandboxWindow.workspaceBridge.system.getRuntime, 'function', 'workspaceBridge.system.getRuntime 必须就绪');

    const saasRuntimeRes = await sandboxWindow.workspaceBridge.system.getRuntime();
    assert.strictEqual(saasRuntimeRes.ok, true, 'SaaS workspaceBridge 握手必须成功');
    assert.strictEqual(saasRuntimeRes.code, 'SUCCESS');
    assert.strictEqual(saasRuntimeRes.data.platform, 'android');

    console.log('    ✔ SaaS 官方 desktop-sdk.js 100% 识别并成功激活移动端 workspaceBridge！');
  } else {
    console.log('    ℹ saas-server 路径未直接找到，跳过本地文件跨仓库直接执行测试');
  }

  console.log('    ✔ 双端兼容桥接注入层 (window.desktopBridge) 握手与错误信封规范 100% 通过\n');
}

module.exports = testDesktopBridge;

if (require.main === module) {
  testDesktopBridge().catch(err => {
    console.error('测试失败:', err);
    process.exit(1);
  });
}
