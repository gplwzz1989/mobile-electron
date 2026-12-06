/**
 * @file scripts/package-mobile.js
 * @description Mobile Electron 多环境打包与产物隔离构建工具 (dev / test / prod)
 * 
 * 核心对齐规则：
 * 1. 与桌面端 package.ps1 一致的环境隔离机制 (dev / test / prod)
 * 2. 不同环境加载不同的目标 appUrl 与应用标识 (appName / applicationId)
 * 3. 不同环境产物完全隔离输出到独立的子目录：dist/dev/、dist/test/、dist/prod/
 */

const fs = require('fs');
const path = require('path');
const { execSync } = require('child_process');

const ROOT_DIR = path.resolve(__dirname, '..');
const SDK_DIR = path.join(ROOT_DIR, 'sdk');
const DIST_ROOT = path.join(ROOT_DIR, 'dist');

const ANDROID_CONFIG_PATH = path.join(ROOT_DIR, 'app', 'src', 'main', 'assets', 'app-config.json');
const IOS_CONFIG_PATH = path.join(ROOT_DIR, 'ios', 'MobileElectron', 'app-config.json');
const ANDROID_STRINGS_PATH = path.join(ROOT_DIR, 'app', 'src', 'main', 'res', 'values', 'strings.xml');
const RES_DIR = path.join(ROOT_DIR, 'app', 'src', 'main', 'res');

function updateAndroidStrings(appName) {
  if (!fs.existsSync(ANDROID_STRINGS_PATH) || !appName) return;
  let content = fs.readFileSync(ANDROID_STRINGS_PATH, 'utf8');
  content = content.replace(/<string name="app_name">.*?<\/string>/, `<string name="app_name">${appName}<\/string>`);
  fs.writeFileSync(ANDROID_STRINGS_PATH, content, 'utf8');
}

function updateAndroidAppIcon(iconRelPath) {
  if (!iconRelPath) return;
  const resolvedIcon = path.resolve(ROOT_DIR, iconRelPath);
  if (!fs.existsSync(resolvedIcon)) {
    console.warn(`⚠️ 指定的应用图标不存在: ${resolvedIcon}`);
    return;
  }

  // 部署到 Android 各分辨率 mipmap 目录
  const densities = [
    { name: 'mipmap-mdpi', size: 48 },
    { name: 'mipmap-hdpi', size: 72 },
    { name: 'mipmap-xhdpi', size: 96 },
    { name: 'mipmap-xxhdpi', size: 144 },
    { name: 'mipmap-xxxhdpi', size: 192 }
  ];

  try {
    for (const d of densities) {
      const folder = path.join(RES_DIR, d.name);
      if (!fs.existsSync(folder)) fs.mkdirSync(folder, { recursive: true });
      fs.copyFileSync(resolvedIcon, path.join(folder, 'ic_launcher.png'));
      fs.copyFileSync(resolvedIcon, path.join(folder, 'ic_launcher_round.png'));
    }
    console.log(`🖼️  已应用环境专属 App 图标: ${iconRelPath}`);
  } catch (err) {
    console.warn(`⚠️ 复制 App 图标失败: ${err.message}`);
  }
}

function parseArgs() {
  const args = process.argv.slice(2);
  const options = {
    env: 'prod', // 'dev' | 'test' | 'prod'
    url: '',
    abi: '',
    config: '',
    skipBuild: false,
    skipApk: false
  };

  for (let i = 0; i < args.length; i++) {
    const arg = args[i];
    if ((arg === '--env' || arg === '-e' || arg === '--environment') && args[i + 1]) {
      options.env = args[++i].toLowerCase();
    } else if (arg === '--url' && args[i + 1]) {
      options.url = args[++i];
    } else if (arg === '--abi' && args[i + 1]) {
      options.abi = args[++i];
    } else if (arg === '--config' && args[i + 1]) {
      options.config = args[++i];
    } else if (arg === '--skip-build') {
      options.skipBuild = true;
    } else if (arg === '--skip-apk') {
      options.skipApk = true;
    }
  }

  return options;
}

function loadBuildConfig(customConfigPath) {
  const configPath = customConfigPath
    ? path.resolve(ROOT_DIR, customConfigPath)
    : (fs.existsSync(path.join(ROOT_DIR, 'build-config.json'))
        ? path.join(ROOT_DIR, 'build-config.json')
        : path.join(ROOT_DIR, 'build-config.example.json'));

  if (!fs.existsSync(configPath)) {
    throw new Error(`未找到多环境打包配置文件: ${configPath}`);
  }

  const raw = fs.readFileSync(configPath, 'utf8');
  return JSON.parse(raw);
}

function ensureCleanDir(targetDir, preserveApk = false) {
  if (fs.existsSync(targetDir)) {
    // 递归清空目标目录文件 (保留已生成的 APK 文件，防止测试或配置更新误删)
    const entries = fs.readdirSync(targetDir);
    for (const entry of entries) {
      if (preserveApk && entry.endsWith('.apk')) {
        continue;
      }
      const curPath = path.join(targetDir, entry);
      fs.rmSync(curPath, { recursive: true, force: true });
    }
  } else {
    fs.mkdirSync(targetDir, { recursive: true });
  }
}

function updateAppConfig(configPath, envConfig, targetUrl) {
  if (!fs.existsSync(configPath)) return;

  const raw = fs.readFileSync(configPath, 'utf8');
  const config = JSON.parse(raw);

  if (!config.app) config.app = {};
  if (!config.window) config.window = {};
  if (!config.security) config.security = {};

  config.app.name = envConfig.appName || config.app.name || 'Mobile Electron App';
  config.app.appId = envConfig.applicationId || config.app.appId || 'com.xinmeitool.qijie';
  config.window.defaultUrl = targetUrl;

  let host = '';
  try {
    const parsed = new URL(targetUrl);
    host = parsed.hostname;
  } catch {}

  if (host) {
    if (!Array.isArray(config.security.whitelist)) config.security.whitelist = [];
    if (!config.security.whitelist.includes(host)) {
      config.security.whitelist.push(host);
    }
    if (!Array.isArray(config.security.saasDomains)) config.security.saasDomains = [];
    if (!config.security.saasDomains.includes(host)) {
      config.security.saasDomains.push(host);
    }
  }

  fs.writeFileSync(configPath, JSON.stringify(config, null, 2), 'utf8');
}

function getGitCommitHash() {
  try {
    return execSync('git rev-parse --short HEAD', { cwd: ROOT_DIR, encoding: 'utf8' }).trim();
  } catch {
    return 'unknown';
  }
}

async function packageMobile(cliOptions = {}) {
  const options = { ...parseArgs(), ...cliOptions };
  const envName = options.env;

  if (!['dev', 'test', 'prod'].includes(envName)) {
    throw new Error(`不支持的环境名称: [${envName}]，仅支持 'dev' | 'test' | 'prod'`);
  }

  const allConfigs = loadBuildConfig(options.config);
  const envConfig = allConfigs[envName];
  if (!envConfig) {
    throw new Error(`在配置文件中未找到 [${envName}] 环境的配置`);
  }

  const targetUrl = options.url || envConfig.appUrl;
  if (!targetUrl) {
    throw new Error(`未指定 [${envName}] 环境的目标加载 URL (appUrl)`);
  }

  const buildType = envConfig.buildType || (envName === 'dev' ? 'debug' : 'release');
  // 打包前同步当前独立授权能力，避免 APK 固化旧检测与身份提取规则。
  execSync('npm run sync:platform', { cwd: ROOT_DIR, stdio: 'inherit' });
  const outputDir = path.join(DIST_ROOT, envName);

  console.log('\n======================================================');
  console.log(`📱 Mobile Electron 移动基座打包启动 [环境: ${envName.toUpperCase()}]`);
  console.log(`📦 目标产物目录: dist/${envName}`);
  console.log(`🌐 目标加载 URL: ${targetUrl}`);
  console.log(`🏷️  应用标识:   ${envConfig.appName} (${envConfig.applicationId})`);
  console.log(`⚙️  构建变体:   ${buildType}`);
  console.log('======================================================\n');

  // 1. 初始化并清空专属环境产物目录
  console.log(`🧹 [1/4] 清理并准备独立产物目录: ${path.relative(ROOT_DIR, outputDir)}...`);
  ensureCleanDir(outputDir, options.skipApk);

  // 2. 注入对应环境的应用配置与 URL 白名单
  console.log('⚙️  [2/4] 写入多端原生环境配置 (app-config.json)...');
  updateAppConfig(ANDROID_CONFIG_PATH, envConfig, targetUrl);
  updateAppConfig(IOS_CONFIG_PATH, envConfig, targetUrl);
  updateAndroidStrings(envConfig.appName);
  updateAndroidAppIcon(envConfig.appIcon);

  // 3. 构建核心 SDK
  if (!options.skipBuild) {
    console.log('📦 [3/4] 编译构建 @mobile-electron/core SDK 产物...');
    execSync('npm run build', { cwd: SDK_DIR, stdio: 'inherit' });
  } else {
    console.log('⏩ [3/4] 跳过 SDK 编译构建 (--skip-build)');
  }

  // 4. 执行原生 Android Gradle 打包
  let apkFileName = `mobile-electron-${envName}.apk`;
  let apkFinalPath = path.join(outputDir, apkFileName);
  let apkSize = 0;

  if (!options.skipApk) {
    console.log(`\n🤖 [4/4] 执行 Android Gradle 构建 (:app:assemble${buildType.charAt(0).toUpperCase() + buildType.slice(1)})...`);
    const gradleCmd = process.platform === 'win32' ? '.\\gradlew.bat' : './gradlew';
    const gradleTask = buildType.toLowerCase() === 'debug' ? 'assembleDebug' : 'assembleRelease';
    const appIdFlag = envConfig.applicationId ? `"-PcustomApplicationId=${envConfig.applicationId}"` : '';
    const abiFlag = options.abi ? `"-PtargetAbi=${options.abi}"` : '';
    const fullGradleCmd = `${gradleCmd} ${gradleTask} ${appIdFlag} ${abiFlag}`.trim();
    console.log(`执行构建命令: ${fullGradleCmd}`);

    try {
      execSync(fullGradleCmd, { cwd: ROOT_DIR, stdio: 'inherit' });
    } catch (err) {
      throw new Error(`Gradle 打包失败: ${err.message}`);
    }

    // 寻找 Gradle 产出的 APK
    const apkSourceDir = path.join(ROOT_DIR, 'app', 'build', 'outputs', 'apk', buildType);
    let foundApk = null;
    if (fs.existsSync(apkSourceDir)) {
      const apks = fs.readdirSync(apkSourceDir).filter(f => f.endsWith('.apk'));
      for (const apk of apks) {
        fs.copyFileSync(path.join(apkSourceDir, apk), path.join(outputDir, apk));
        console.log(`  -> 同步产物: ${apk}`);
      }
      if (apks.length > 0) {
        if (options.abi) {
          foundApk = apks.find(f => f.includes(options.abi));
        }
        if (!foundApk) {
          foundApk = apks.find(f => f.includes('x86_64')) || apks.find(f => f.includes('arm64-v8a')) || apks[0];
        }
      }
    }

    if (foundApk) {
      const srcPath = path.join(apkSourceDir, foundApk);
      fs.copyFileSync(srcPath, apkFinalPath);
      apkSize = fs.statSync(apkFinalPath).size;
      console.log(`\n🎉 成功生成专属 APK: ${apkFinalPath} (${(apkSize / 1024 / 1024).toFixed(2)} MB)`);
    } else {
      console.warn(`\n⚠️ 未在 ${apkSourceDir} 中检测到 APK 产物`);
    }
  } else {
    console.log('⏩ [4/4] 跳过原生 APK 构建 (--skip-apk)');
    if (fs.existsSync(apkFinalPath)) {
      apkSize = fs.statSync(apkFinalPath).size;
    }
  }

  // 5. 写入该环境构建元数据 build-info.json
  const buildInfo = {
    environment: envName,
    appName: envConfig.appName,
    applicationId: envConfig.applicationId,
    appIcon: envConfig.appIcon || null,
    appUrl: targetUrl,
    buildType: buildType,
    outputDir: `dist/${envName}`,
    apkFile: fs.existsSync(apkFinalPath) ? apkFileName : null,
    apkSize: apkSize,
    gitCommit: getGitCommitHash(),
    builtAt: new Date().toISOString()
  };

  const infoPath = path.join(outputDir, 'build-info.json');
  fs.writeFileSync(infoPath, JSON.stringify(buildInfo, null, 2), 'utf8');
  console.log(`📋 构建清单已记录至: ${infoPath}`);

  console.log('\n======================================================');
  console.log(`✅ [${envName.toUpperCase()}] 环境打包顺利完成！`);
  console.log(`📂 产物路径: dist/${envName}/`);
  console.log('======================================================\n');

  return buildInfo;
}

module.exports = {
  packageMobile,
  loadBuildConfig
};

if (require.main === module) {
  packageMobile().catch(err => {
    console.error('\n❌ 打包发生异常:', err.message);
    process.exit(1);
  });
}
