// tests/tabs-and-platform.test.js - 验证阶段 3 多标签/页面池管理与 platform-runtime-v3 授权任务契约

const assert = require('assert');
const path = require('path');
const { electron } = require('../sdk/dist/index.cjs');

async function testTabsAndPlatform() {
  console.log('  ▸ 测试多标签/页面池管理 (tabs.*) 与 platform-runtime-v3 规范...');

  const bridge = electron.desktopBridge;
  assert.ok(bridge, 'desktopBridge 实例必须就绪');

  // ================= 1. 多标签/页面池管理契约测试 (tabs) =================
  console.log('    • 校验 tabs.list() 查询与页面状态结构契约...');
  const listRes = await bridge.tabs.list();
  assert.strictEqual(listRes.ok, true, 'tabs.list 必须返回 ok: true');
  assert.strictEqual(listRes.code, 'SUCCESS');
  assert.ok(Array.isArray(listRes.tabs), 'tabs 字段必须为数组');
  assert.ok(listRes.tabs.length > 0, '至少应包含主容器标签');
  const mainTab = listRes.tabs[0];
  assert.ok(mainTab.id, '标签项必须包含 id');
  assert.strictEqual(typeof mainTab.active, 'boolean', '标签项必须包含 active 布尔值');
  assert.strictEqual(typeof mainTab.isFloating, 'boolean', '标签项必须包含 isFloating 画中画标识');

  // 测试函数直接调用别名：bridge.tabs() 相当于 bridge.tabs.list()
  const directList = await bridge.tabs();
  assert.strictEqual(directList.ok, true, '直接调用 tabs() 快捷函数必须成功');
  assert.ok(Array.isArray(directList.tabs));

  // 监听 tabs:changed 事件
  let tabsChangedEventReceived = false;
  let changedTabsPayload = null;
  const unsubTabs = bridge.onTabsChanged((data) => {
    tabsChangedEventReceived = true;
    changedTabsPayload = data;
  });

  // 测试创建新标签
  console.log('    • 校验 tabs.create() 创建标签与广播事件...');
  const createRes = await bridge.tabs.create({
    url: 'https://creator.douyin.com',
    profile: 'profile_shop_test'
  });
  assert.strictEqual(createRes.ok, true, 'tabs.create 必须返回 ok: true');
  assert.ok(createRes.tabId || createRes.id, '必须返回新建标签的 tabId/id');
  assert.strictEqual(tabsChangedEventReceived, true, '创建新标签应触发 tabs:changed 事件通知');

  // 测试标签激活与切换
  console.log('    • 校验 tabs.select() / tabs.activate() 激活前台...');
  tabsChangedEventReceived = false;
  const selectRes = await bridge.tabs.select(createRes.tabId);
  assert.strictEqual(selectRes.ok, true, 'tabs.select 必须返回 ok: true');

  const activateRes = await bridge.tabs.activate(createRes.tabId);
  assert.strictEqual(activateRes.ok, true, 'tabs.activate 必须返回 ok: true');
  assert.strictEqual(tabsChangedEventReceived, true, '激活标签应触发 tabs:changed 事件通知');

  // 测试标签导航
  console.log('    • 校验 tabs.navigate() 标签页面跳转...');
  const navRes = await bridge.tabs.navigate({
    id: createRes.tabId,
    url: 'https://creator.douyin.com/creator-micro/home'
  });
  assert.strictEqual(navRes.ok, true, 'tabs.navigate 必须返回 ok: true');

  // 测试标签关闭
  console.log('    • 校验 tabs.close() 关闭标签...');
  tabsChangedEventReceived = false;
  const closeRes = await bridge.tabs.close(createRes.tabId);
  assert.strictEqual(closeRes.ok, true, 'tabs.close 必须返回 ok: true');
  assert.strictEqual(tabsChangedEventReceived, true, '关闭标签应触发 tabs:changed 事件通知');

  // 测试返回主仪表盘
  const dashRes = await bridge.tabs.dashboard();
  assert.strictEqual(dashRes.ok, true, 'tabs.dashboard 必须返回 ok: true');

  // 测试 openAuthTab 授权标签页拉起契约
  console.log('    • 校验 openAuthTab() 拉起自定义网站授权标签...');
  assert.strictEqual(typeof bridge.openAuthTab, 'function', 'bridge.openAuthTab 必须存在');
  assert.strictEqual(typeof bridge.tabs.openAuthTab, 'function', 'bridge.tabs.openAuthTab 必须存在');
  const authTabRes = await bridge.openAuthTab({
    type: 'custom',
    name: '外部电商后台',
    url: 'https://example.com/admin',
    websiteAccountId: 'acc_web_001',
    showSaveButton: true
  });
  assert.strictEqual(authTabRes.ok, true, 'openAuthTab 必须返回 ok: true');
  assert.ok(authTabRes.tabId || authTabRes.id, '必须返回 tabId');

  // 测试 openDevTools / openDevToolsTab 控制台开启契约
  console.log('    • 校验 openDevToolsTab() 与 openDevTools() 打开控制台契约...');
  assert.strictEqual(typeof bridge.openDevToolsTab, 'function', 'bridge.openDevToolsTab 必须存在');
  assert.strictEqual(typeof bridge.openDevTools, 'function', 'bridge.openDevTools 必须存在');
  assert.strictEqual(typeof bridge.tabs.openDevTools, 'function', 'bridge.tabs.openDevTools 必须存在');
  const dtRes1 = await bridge.openDevToolsTab(authTabRes.tabId);
  assert.strictEqual(dtRes1.ok, true, 'openDevToolsTab 必须返回 ok: true');
  assert.strictEqual(dtRes1.opened, true, 'openDevToolsTab 必须返回 opened: true');
  const dtRes2 = await bridge.openDevTools({ id: authTabRes.tabId });
  assert.strictEqual(dtRes2.ok, true, 'openDevTools 必须返回 ok: true');

  unsubTabs();

  // ================= 2. 平台认证与任务调度契约测试 (Platform / Tasks) =================
  console.log('    • 校验 platform-runtime-v3 平台状态与能力声明...');
  const platRes = await bridge.platformStatus();
  assert.strictEqual(platRes.ok, true, 'platformStatus 必须返回 ok: true');
  assert.strictEqual(platRes.code, 'SUCCESS');
  assert.ok(Array.isArray(platRes.supportedPlatforms), '应返回 supportedPlatforms 平台列表');
  assert.ok(platRes.supportedPlatforms.includes('shipinhao'), '必须支持视频号 (shipinhao) 平台认证');
  assert.ok(platRes.supportedPlatforms.includes('douyin'), '必须支持抖音平台认证');
  assert.ok(platRes.supportedPlatforms.includes('xiaohongshu'), '必须支持小红书平台认证');
  assert.strictEqual(platRes.taskPollingSupported, true, '必须支持长任务异步轮询能力');

  // 测试启动任务 (tasks.execute / startPlatformTask)
  console.log('    • 校验 tasks.execute() 启动异步任务与返回状态...');
  const taskRes = await bridge.tasks.execute({
    platform: 'douyin',
    action: 'auth',
    profileId: 'shop_001'
  });
  assert.strictEqual(taskRes.ok, true, 'tasks.execute 必须返回 ok: true');
  assert.ok(taskRes.taskId, '应返回 taskId');
  assert.strictEqual(taskRes.status, 'RUNNING', '初始状态应为 RUNNING');

  // 测试轮询任务 (tasks.query / pollPlatformTask)
  console.log('    • 校验 tasks.query() 轮询任务状态...');
  const pollRes = await bridge.tasks.query({ taskId: taskRes.taskId });
  assert.strictEqual(pollRes.ok, true, 'tasks.query 必须返回 ok: true');
  assert.strictEqual(pollRes.taskId, taskRes.taskId);
  assert.ok(['RUNNING', 'SUCCESS'].includes(pollRes.status), '查询状态有效');

  // 测试取消任务 (tasks.cancel / cancelPlatformTask)
  console.log('    • 校验 tasks.cancel() 取消任务...');
  const cancelRes = await bridge.tasks.cancel({ taskId: taskRes.taskId });
  assert.strictEqual(cancelRes.ok, true, 'tasks.cancel 必须返回 ok: true');
  assert.strictEqual(cancelRes.status, 'CANCELLED');

  console.log('    ✔ tabs 多标签管理与 platform-runtime-v3 任务调度契约 100% 通过');
}

module.exports = testTabsAndPlatform;

if (require.main === module) {
  testTabsAndPlatform()
    .then(() => process.exit(0))
    .catch((err) => {
      console.error(err);
      process.exit(1);
    });
}
