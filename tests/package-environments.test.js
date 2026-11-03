// tests/package-environments.test.js - 验证多环境打包与产物隔离 (dev / test / prod)

const assert = require('assert');
const path = require('path');
const fs = require('fs');
const { packageMobile, loadBuildConfig } = require('../scripts/package-mobile');

async function testPackageEnvironments() {
  console.log('  ▸ 测试多环境打包配置与产物隔离 (dev / test / prod)...');

  // 1. 验证配置文件定义完整性
  console.log('    • 校验 build-config.json 多环境参数与 URL 区分...');
  const config = loadBuildConfig();
  assert.ok(config.dev, '必须配置 dev 环境');
  assert.ok(config.test, '必须配置 test 环境');
  assert.ok(config.prod, '必须配置 prod 环境');

  assert.notStrictEqual(config.dev.appUrl, config.prod.appUrl, 'dev 与 prod 的加载 URL 必须不同');
  assert.notStrictEqual(config.dev.outputDir, config.prod.outputDir, 'dev 与 prod 产物目录必须不同');
  assert.notStrictEqual(config.dev.applicationId, config.prod.applicationId, 'dev 与 prod 应用包名必须不同');

  // 2. 执行 dev 环境打包隔离验证
  console.log('    • 执行 dev 环境打包并检验 dist/dev 产物目录...');
  const devResult = await packageMobile({
    env: 'dev',
    skipBuild: true,
    skipApk: true
  });
  assert.strictEqual(devResult.environment, 'dev');
  assert.strictEqual(devResult.appUrl, config.dev.appUrl);
  assert.strictEqual(devResult.applicationId, 'com.xinmeitool.qijietest');
  assert.strictEqual(devResult.outputDir, 'dist/dev');

  const devInfoPath = path.resolve(__dirname, '../dist/dev/build-info.json');
  assert.ok(fs.existsSync(devInfoPath), 'dist/dev/build-info.json 必须成功生成');
  const devInfo = JSON.parse(fs.readFileSync(devInfoPath, 'utf8'));
  assert.strictEqual(devInfo.appUrl, config.dev.appUrl);

  // 3. 执行 prod 环境打包隔离验证
  console.log('    • 执行 prod 环境打包并检验 dist/prod 产物目录...');
  const prodResult = await packageMobile({
    env: 'prod',
    skipBuild: true,
    skipApk: true
  });
  assert.strictEqual(prodResult.environment, 'prod');
  assert.strictEqual(prodResult.appUrl, config.prod.appUrl);
  assert.strictEqual(prodResult.applicationId, 'com.xinmeitool.qijie');
  assert.strictEqual(prodResult.outputDir, 'dist/prod');

  const prodInfoPath = path.resolve(__dirname, '../dist/prod/build-info.json');
  assert.ok(fs.existsSync(prodInfoPath), 'dist/prod/build-info.json 必须成功生成');
  const prodInfo = JSON.parse(fs.readFileSync(prodInfoPath, 'utf8'));
  assert.strictEqual(prodInfo.appUrl, config.prod.appUrl);

  // 4. 验证不同环境产物目录完全隔离，互不覆盖
  assert.ok(fs.existsSync(devInfoPath), '执行 prod 打包后，dist/dev 目录仍应独立保留');
  assert.ok(fs.existsSync(prodInfoPath), 'dist/prod 目录应独立存在');
  assert.notStrictEqual(devInfo.appUrl, prodInfo.appUrl, '两个产物目录中记录的目标加载 URL 应完全不同');

  // 5. 验证原生配置文件正确注入了 prod 环境
  const androidConfigPath = path.resolve(__dirname, '../app/src/main/assets/app-config.json');
  const androidCfg = JSON.parse(fs.readFileSync(androidConfigPath, 'utf8'));
  assert.strictEqual(androidCfg.window.defaultUrl, config.prod.appUrl, '原生配置应被更新为当前构建环境的目标 URL');
  assert.strictEqual(androidCfg.app.name, config.prod.appName);
  assert.strictEqual(androidCfg.app.appId, 'com.xinmeitool.qijie');
  assert.strictEqual(prodResult.appName, '栖界');
  const stringsXml = fs.readFileSync(path.resolve(__dirname, '../app/src/main/res/values/strings.xml'), 'utf8');
  assert.ok(stringsXml.includes('<string name="app_name">栖界</string>'), 'strings.xml 中的 app_name 必须注入为 栖界');

  console.log('    ✔ 多环境打包配置、URL 隔离与独立产物目录检验 100% 通过！\n');
}

module.exports = testPackageEnvironments;

if (require.main === module) {
  testPackageEnvironments()
    .then(() => process.exit(0))
    .catch(err => {
      console.error(err);
      process.exit(1);
    });
}
