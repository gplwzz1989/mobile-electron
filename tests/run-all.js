// tests/run-all.js - Mobile Electron Master Test Suite Runner

const testJsonRpcProtocol = require('./rpc-protocol.test');
const testSdkModules = require('./sdk-modules.test');
const testDiffAlgorithm = require('./diff-algorithm.test');
const testDomainWhitelist = require('./domain-whitelist.test');
const testDesktopBridge = require('./desktop-bridge.test');
const testEncryptedLaunch = require('./encrypted-launch.test');
const testTabsAndPlatform = require('./tabs-and-platform.test');
const testE2ESaasFlow = require('./e2e-saas-flow.test');
const testPackageEnvironments = require('./package-environments.test');
const testPolyfillEngine = require('./polyfill-engine.test');
const testTlsFingerprint = require('./tls-fingerprint.test');
const { testNodeRuntime } = require('./node-runtime.test');

async function runAllTests() {
  console.log('\n======================================================');
  console.log('🧪 Mobile Electron 全栈跨端核心套件自动化测试');
  console.log('======================================================\n');

  const startTime = Date.now();
  let passCount = 0;
  let totalCount = 12;

  try {
    // 1. JSON-RPC 协议测试
    testJsonRpcProtocol();
    passCount++;

    // 2. 双端兼容桥接注入层 (window.desktopBridge) 与 SaaS 握手测试
    await testDesktopBridge();
    passCount++;

    // 3. 现代 Web API 运行时垫片与老旧内核 (Chrome 71 / 红米 Note 7) 兼容性契约测试
    testPolyfillEngine();
    passCount++;

    // 4. 加密启动链路 (desktop-launch-v1) 与会话凭据加密捕获测试
    await testEncryptedLaunch();
    passCount++;

    // 5. 多标签/页面池管理与 platform-runtime-v3 任务调度契约测试
    await testTabsAndPlatform();
    passCount++;

    // 6. SaaS 移动端容器全链路端到端闭环验收测试
    await testE2ESaasFlow();
    passCount++;

    // 7. 多环境打包隔离与不同产物目录契约测试
    await testPackageEnvironments();
    passCount++;

    // 8. SDK 模块与 Mock 仿真测试
    await testSdkModules();
    passCount++;

    // 9. 传输层 TLS 指纹多版本自适应与 Client Hints 全链路自洽测试
    testTlsFingerprint();
    passCount++;

    // 10. 增量差分热更算法测试
    testDiffAlgorithm();
    passCount++;

    // 11. 安全沙箱白名单规则测试
    testDomainWhitelist();
    passCount++;

    // 12. Node.js 嵌入式独立运行时与消息通道测试
    await testNodeRuntime();
    passCount++;

    const duration = Date.now() - startTime;
    console.log('\n======================================================');
    console.log(`🎉 全部测试通过！通过率: 100% (${passCount}/${totalCount}) · 耗时: ${duration}ms`);
    console.log('======================================================\n');
    process.exit(0);
  } catch (err) {
    console.error('\n✖ 测试执行失败:', err);
    process.exit(1);
  }
}

runAllTests();
