# @mobile-electron/core 前端 SDK 接口规范说明 (API Reference)

全平台 Cookie 在共用 SaaS 页面的授权、重新授权及会话更新提交前固定延期 31 天并清除安全属性；移动基座按服务端保存的有效期和属性恢复，不在 WebView 写入时重新延期。平台后续响应可以重新设置 Cookie。打包前自动执行 `npm run sync:platform`，从同级独立能力项目生成并校验最新授权脚本和平台目录；能力缺失时返回无法检测，禁止返回有效。发布、AI 和互动的 Node 功能包仍通过原有清单及摘要校验更新，不嵌入 SaaS 业务代码。

视频发布的可选 `content.covers.vertical` 与主封面使用同一素材结构，必须通过现有本地素材放行或受信任源站校验。移动 Node 宿主校验该角色后在初始化时启用 `inputCapabilities: ['video-vertical-cover-v1']`，对首页返回 `media-publish-vertical-cover-v1`；网页不能传入或修改初始化权限。旧客户端加载新能力包时默认拒绝该字段，SaaS 提示更新。此变更不新增平台网络代码或原生接口，SDK 测试不等于真实设备及 iOS 发布验收。


> **版本**：v2.0.0  
> **包名**：`@mobile-electron/core`  
> **UMD 全局对象**：`window.MobileElectron` / `window.mobileElectron`

---

## 1. 快速接入

### 1.1 前端工程安装 (npm / yarn / pnpm)

```bash
npm install @mobile-electron/core
```

```typescript
import electron from '@mobile-electron/core';

// 检查容器环境
if (electron.isNativeContainer) {
    console.log('运行在原生容器中，平台:', electron.platform);
} else {
    console.warn('当前运行在 Web Mock 仿真调试环境中');
}
```

### 1.2 传统 HTML / CDN 直接引用

```html
<script src="dist/mobile-electron-sdk.umd.js"></script>
<script>
    const electron = window.MobileElectron;
    electron.device.toast('SDK 加载成功！');
</script>
```

---

## 2. 模块详细接口说明

### 2.1 视窗与导航控制模块 (`electron.window`)

负责控制原生应用窗口、状态栏外观、沉浸式以及页面历史导航。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `setStatusBar(options)` | `StatusBarOptions` | `Promise<boolean>` | 配置状态栏颜色、图标明暗与沉浸模式 |
| `setFullscreen(fullscreen)` | `boolean` (默认 `true`) | `Promise<boolean>` | 切换或设置是否全屏沉浸（隐藏状态栏） |
| `reload()` | 无 | `Promise<boolean>` | 重新加载当前前台页面 |
| `goBack()` | 无 | `Promise<boolean>` | 返回上一历史页面 |
| `canGoBack()` | 无 | `Promise<boolean>` | 查询当前页面是否能够后退 |
| `loadUrl(url)` | `string` | `Promise<boolean>` | 控制容器加载新 URL |
| `setDebugToolbarVisible(visible)` | `boolean` | `Promise<boolean>` | 显示/隐藏原生调试工具条（地址栏与底栏） |

#### 示例：
```typescript
// 沉浸式透明状态栏（黑色图标）
await electron.window.setStatusBar({
    color: '#FFFFFF',
    darkIcons: true,
    immersive: true
});

// 进入全屏模式
await electron.window.setFullscreen(true);
```

---

### 2.2 宿主应用系统模块 (`electron.app`)

获取宿主应用环境、配置与应用级生命周期。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `getInfo()` | 无 | `Promise<AppInfo>` | 获取 App 应用名、版本、是否支持 Multi-Profile、配置等 |
| `getConfig()` | 无 | `Promise<Record<string, any>>` | 获取当前生效的 `app-config.json` 原始配置 |
| `exit()` | 无 | `Promise<void>` | 安全关闭并退出当前应用程序 |

#### 示例：
```typescript
const info = await electron.app.getInfo();
console.log('当前 App 版本:', info.version, 'Profile隔离支持:', info.multiProfileSupported);

// 退出应用
await electron.app.exit();
```

---

### 2.3 底层 Cookie 读写模块 (`electron.cookie`)

直接操作 Chromium 底层 SQLite 数据库与 iOS `WKHTTPCookieStore`，**突破浏览器安全沙箱限制，100% 完整提取包含 HttpOnly、Secure 在内的全部 Cookie**，支持按域名及 Profile 分区隔离读写。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `getAll(options?)` | `{ pageId?: string; profile?: string; url?: string; domain?: string; all?: boolean }` | `Promise<CookieDetail[]>` | **全量提取底层所有 Cookie 结构化对象（包括所有 HttpOnly、Secure、Domain、Path、Expires）** |
| `getDetails(url?, target?)` | `url?: string, target?: { pageId?: string; profile?: string }` | `Promise<CookieDetail[]>` | 提取指定 URL 下的所有结构化 Cookie 对象（含 HttpOnly） |
| `get(url?, target?)` | `url?: string, target?: { pageId?: string; profile?: string }` | `Promise<string>` | 读取指定 URL 的标准 Cookie 字符串 (`k1=v1; k2=v2`) |
| `set(url, cookies, target?)` | `url: string, cookies: string \| CookieDetail[], target?` | `Promise<number>` | 批量或单条写入 Cookie（支持传入结构体对象数组，**支持显式注入 `httpOnly: true`**） |
| `clear(target?)` | `target?: { pageId?: string; profile?: string }` | `Promise<boolean>` | 清空全局或指定 Profile 分区的 Cookie |

#### `CookieDetail` 结构体：
```typescript
interface CookieDetail {
    name: string;        // Cookie 键名
    value: string;       // Cookie 明文键值
    domain: string;      // 作用域名 (如 .douyin.com)
    path: string;        // 作用路径 (如 /)
    httpOnly: boolean;   // 核心安全标识: 是否为 HttpOnly Cookie
    secure: boolean;     // 是否要求 HTTPS 传输
    expires?: number;    // Unix 过期时间戳（秒），0 表示 Session 会话 Cookie
    sameSite?: string;   // SameSite 规则 ('Lax' | 'Strict' | 'None' | 'Unspecified')
}
```

#### 示例：
```typescript
// 1. 全量提取某 WebView 下的所有 Cookie (含所有 HttpOnly)
const allCookies = await electron.cookie.getAll({ url: 'https://creator.douyin.com' });
allCookies.forEach(c => {
    console.log(`${c.name}=${c.value}`, c.httpOnly ? '[HttpOnly]' : '');
});

// 2. 注入带 HttpOnly 标志的高危 Session Cookie
await electron.cookie.set('https://creator.douyin.com', [
    {
        name: 'session_token',
        value: 'ABC_XYZ_SECRET_TOKEN',
        domain: '.douyin.com',
        path: '/',
        httpOnly: true,
        secure: true
    }
]);

// 3. 读取标准格式分号拼接字符串
const cookieStr = await electron.cookie.get('https://m.baidu.com');
```


---

### 2.4 多页面与独立沙箱调度模块 (`electron.browser`)

创建、管理多 WebView，支持后台无头任务（Headless）与前后台无缝调度。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `newPage(options?)` | `PageOptions` | `Promise<Page>` | 创建一个新页面，支持独立 Profile、硬件指纹与后台静默运行 |
| `current()` | 无 | `Page` | 获取当前主容器页面实例 |
| `getAllPages()` | 无 | `Promise<PageInfo[]>` | 获取当前容器中所有活跃页面及其 Profile 绑定列表 |
| `listProfiles()` | 无 | `Promise<string[]>` | 获取系统中所有已存在的 Profile 数据分区名称 |
| `deleteProfile(name)` | `string` | `Promise<boolean>` | 物理删除指定的独立 Profile 分区并清空持久化文件 |
| `switchToPage(pageId)` | `string` | `Promise<void>` | 将后台指定的 WebView 切换至前台全屏展示 |
| `startDouyinQrLogin()` | 无 | `Promise<{ success: boolean; message: string }>` | 启动抖音创作者中心隐形扫码登录与二维码监控 |

#### `Page` 实例成员方法：

- `page.goto(url, timeoutMs?)`: 导航至指定地址；
- `page.bringToFront()`: 将此页面切到前台全屏展示；
- `page.sendToBack()`: 将此页面退至后台，切回主页；
- `page.getAllCookies(url?)`: **全量提取该页面底层所有 Cookie 结构体对象 (包含所有 HttpOnly、Secure、Domain、Path、Expires)**；
- `page.getCookies(url?)`: 获取此页面底层标准 Cookie 字符串 (`k1=v1; k2=v2`，自动匹配独立 Profile 分区)；
- `page.setCookies(cookies)`: 向此页面所属 Profile 注入 Cookie（支持字符串或 `CookieDetail[]`，**支持显式注入 `httpOnly: true`**）；
- `page.getLocalStorage()`: **读取当前页面域名下的完整 `window.localStorage` 键值字典**；
- `page.setLocalStorage(data)`: **向当前页面的 `window.localStorage` 批量写入键值对**；
- `page.clearLocalStorage()`: **清空当前页面的 `window.localStorage`**；
- `page.dumpStorage()`: **一键导出当前页面的全量存储快照 (全部含 HttpOnly 的 Cookie + LocalStorage + SessionStorage)**；
- `page.clearData()`: 清空此 Profile 的所有 Cookie 和本地存储；
- `page.extractQrCode(selector?)`: 从页面 DOM/Canvas 中抓取二维码 Base64 图片；
- `page.evaluate<T>(script)`: 在目标页面上下文中执行任意 JS 脚本；
- `page.getHardware()`: 获取该页面注入的硬件参数（CPU、内存、GPU）；
- `page.setHardware(hw)`: 动态重置该页面的硬件指纹；
- `page.onResponse(urlPattern, callback)`: 监听目标页面捕获的网络响应；
- `page.close()`: 销毁并释放该 WebView 原生内存。


#### 示例：
```typescript
// 创建独立账号沙箱
const page = await electron.browser.newPage({
    url: 'https://m.douyin.com',
    profile: 'account_douyin_01',
    headless: true,
    hardwarePreset: 'flagship'
});

// 在目标页面抓取二维码
const qrBase64 = await page.extractQrCode();

// 销毁页面
await page.close();
```

---

### 2.5 原生网络增强模块 (`electron.network`)

利用原生底层客户端发起 HTTP 请求，彻底绕过 Web CORS 同源策略限制。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `fetchNative(options)` | `NativeRequestOptions` | `Promise<NativeResponse>` | 发起原生底层 HTTP 请求（绕过 CORS、Cookie 限制） |
| `onResponse(urlPattern, callback)` | `pattern: string, cb: Function` | `UnsubscribeFn` | 注册全局网络响应捕获监听器 |

#### 示例：
```typescript
const res = await electron.network.fetchNative({
    url: 'https://api.github.com/zen',
    method: 'GET'
});
console.log('状态码:', res.status, 'Body:', res.body);
```

---

### 2.6 原生设备与界面模块 (`electron.device`)

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `toast(message)` | `string` | `Promise<void>` | 弹出系统原生轻量 Toast 提示 |
| `getClipboard()` | 无 | `Promise<string>` | 读取系统剪贴板文本 |
| `setClipboard(text)` | `string` | `Promise<boolean>` | 将文本写入系统剪贴板 |

---

### 2.7 本地安全沙箱文件系统 (`electron.file` / `electron.fs`)

提供类似 Node.js `fs` 的移动端沙箱文件系统操控能力，支持文本与二进制读写、目录管理与后台大文件下载。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `getPaths()` | 无 | `Promise<{ documents, cache, temp }>` | 获取沙箱三大核心目录系统物理绝对路径 |
| `write(options)` | `FileWriteOptions` | `Promise<{ success, bytesWritten, fullPath }>` | 写入文件（支持 UTF-8 / Base64 / 追加模式） |
| `read(options)` | `FileReadOptions` | `Promise<{ content, size, encoding }>` | 读取文件内容（返回文本或 Base64） |
| `writeText(path, text, dir?)` | `path: string, text: string, dir?: DirectoryType` | `Promise<string>` | 快捷写入 UTF-8 文本文件，返回完整路径 |
| `readText(path, dir?)` | `path: string, dir?: DirectoryType` | `Promise<string>` | 快捷读取 UTF-8 文本文件内容 |
| `exists(path, dir?)` | `path: string, dir?: DirectoryType` | `Promise<{ exists, isFile, isDirectory }>` | 检查文件或目录是否存在 |
| `delete(path, dir?)` | `path: string, dir?: DirectoryType` | `Promise<boolean>` | 删除文件或递归删除目录 |
| `list(path?, dir?)` | `path?: string, dir?: DirectoryType` | `Promise<FileInfo[]>` | 遍历指定目录下的文件与文件夹元信息 |
| `mkdir(path, dir?)` | `path: string, dir?: DirectoryType` | `Promise<boolean>` | 递归创建目录 |
| `download(options)` | `FileDownloadOptions` | `Promise<{ success, size, fullPath }>` | 原生后台下载网络大文件并存入沙箱 |

#### 示例：
```typescript
// 1. 写入本地离线配置文件
await electron.fs.writeText('config.json', JSON.stringify({ token: 'abc' }));

// 2. 读取文件
const content = await electron.fs.readText('config.json');

// 3. 原生下载文件
await electron.fs.download({
    url: 'https://example.com/data.zip',
    destinationPath: 'cache_data.zip',
    directory: 'cache'
});
```

---

### 2.8 原生持久化与 WebView LocalStorage 存储 (`electron.storage`)

包含两大核心能力：
1. **原生持久化 KV 存储**：突破 Web 端 `localStorage` 5MB 大小限制，跨 Profile 共享，持久化安全存储企业配置与 Token。
2. **WebView LocalStorage 深度操控**：直接在目标 WebView 实例上下文读取、批量写入、清空 `window.localStorage`，并支持一键导出包含 HttpOnly Cookie 与本地存储的完整快照。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `getLocalStorage(options?)` | `{ pageId?: string }` | `Promise<Record<string, string>>` | **读取目标 WebView 实例的完整 LocalStorage 键值字典** |
| `setLocalStorage(data, options?)` | `data: Record<string, string>, options?` | `Promise<boolean>` | **向目标 WebView 实例批量写入 LocalStorage 键值** |
| `clearLocalStorage(options?)` | `{ pageId?: string }` | `Promise<boolean>` | **清空目标 WebView 实例的 LocalStorage** |
| `getSessionStorage(options?)` | `{ pageId?: string }` | `Promise<Record<string, string>>` | 读取目标 WebView 实例的 SessionStorage |
| `setSessionStorage(data, options?)` | `data: Record<string, string>, options?` | `Promise<boolean>` | 写入 SessionStorage |
| `clearSessionStorage(options?)` | `{ pageId?: string }` | `Promise<boolean>` | 清空 SessionStorage |
| `dumpStorage(options?)` | `{ pageId?: string }` | `Promise<StorageDump>` | **一键导出目标页面的全量存储快照 (全部含 HttpOnly 的 Cookie + LocalStorage + SessionStorage)** |
| `set(key, value)` | `key: string, value: string` | `Promise<boolean>` | 保存原生持久化字符串键值 |
| `get(key)` | `key: string` | `Promise<string \| null>` | 读取原生持久化字符串键值 |
| `setObject(key, obj)` | `key: string, obj: any` | `Promise<boolean>` | 快捷保存 JSON 对象 |
| `getObject(key)` | `key: string` | `Promise<T \| null>` | 快捷读取 JSON 对象 |
| `remove(key)` | `key: string` | `Promise<boolean>` | 删除指定键 |
| `clear()` | 无 | `Promise<boolean>` | 清空所有键值 |
| `keys()` | 无 | `Promise<string[]>` | 获取全部已存储的键名列表 |

#### 示例：
```typescript
// 1. 读取指定 WebView 实例的 LocalStorage
const ls = await electron.storage.getLocalStorage({ pageId: 'page_headless_101' });
console.log('LocalStorage 内容:', ls);

// 2. 向前台 WebView 写入 LocalStorage
await electron.storage.setLocalStorage({
    user_token: 'TOKEN_123456',
    theme: 'dark'
});

// 3. 一键导出全量存储快照
const dump = await electron.storage.dumpStorage();
console.log('快照导出:', {
    url: dump.url,
    cookies: dump.cookies, // 包含所有 HttpOnly Cookie
    localStorage: dump.localStorage,
    sessionStorage: dump.sessionStorage
});
```

---


### 2.9 原生弹窗与对话框交互 (`electron.dialog`)

提供非阻塞的原生 Material (Android) 与 Cupertino (iOS) 风格对话框、底部 ActionSheet 及系统级 Share 原生分享。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `alert(message, title?)` | `string \| AlertOptions` | `Promise<boolean>` | 原生提示弹窗 |
| `confirm(message, title?)` | `string \| ConfirmOptions` | `Promise<boolean>` | 原生确认选择弹窗（返回 true/false） |
| `prompt(message, defaultVal?)` | `string \| PromptOptions` | `Promise<string \| null>` | 原生文本输入弹窗（取消返回 null） |
| `actionSheet(options)` | `ActionSheetOptions` | `Promise<ActionSheetResult>` | 原生底部选择菜单（返回选中项索引与内容） |
| `share(options)` | `ShareOptions` | `Promise<boolean>` | 调起系统原生分享面板 (分享文本、URL至微信等) |

#### 示例：
```typescript
// 1. 弹出底部 ActionSheet 菜单
const res = await electron.dialog.actionSheet({
    title: '选择图片来源',
    options: ['拍照', '从手机相册选择']
});
if (!res.cancelled) {
    console.log('选中第', res.index, '项:', res.value);
}

// 2. 调起系统级原生分享
await electron.dialog.share({
    title: '分享好物',
    text: '快来看看这个精彩内容！',
    url: 'https://example.com/item/1001'
});
```

---

### 2.10 系统状态栏与沉浸式 UI (`electron.statusBar`)

用于动态操控原生顶部状态栏背景色、文字明暗模式、安全区高度与全屏沉浸。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `setStyle(style)` | `'light' \| 'dark'` | `Promise<boolean>` | 状态栏文字图标深色/浅色（适配深浅色模式） |
| `setColor(color)` | `string` (如 `'#FFFFFF'`) | `Promise<boolean>` | 动态改变状态栏背景色 |
| `setTransparent(transparent)` | `boolean` (默认 `true`) | `Promise<boolean>` | 沉浸式全屏透明（网页内容穿透至状态栏下方） |
| `show()` | 无 | `Promise<boolean>` | 显示状态栏 |
| `hide()` | 无 | `Promise<boolean>` | 隐藏状态栏（进入沉浸模式） |
| `getInfo()` | 无 | `Promise<StatusBarInfo>` | 获取状态栏高度（用于前端安全区 paddingTop 动态适配） |

---

### 2.11 屏幕与显示控制模块 (`electron.screen`)

控制屏幕方向、锁定横竖屏、防息屏常亮以及屏幕亮度控制。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `setOrientation(orientation)`| `'portrait' \| 'landscape' \| 'sensor' \| 'auto'` | `Promise<boolean>` | 锁定或切换横竖屏方向 |
| `getOrientation()` | 无 | `Promise<'portrait' \| 'landscape'>` | 获取当前屏幕方向 |
| `setKeepScreenOn(keepOn)` | `boolean` (默认 `true`) | `Promise<boolean>` | 设置屏幕防息屏常亮（常用于视频播放、阅读） |
| `setBrightness(brightness)` | `number` (0.0 ~ 1.0, -1 为自动) | `Promise<boolean>` | 调节当前窗口屏幕亮度 |
| `getBrightness()` | 无 | `Promise<number>` | 获取当前窗口屏幕亮度 |

---

### 2.12 软键盘交互与避让高度感知 (`electron.keyboard`)

解决移动端 Web 页面中输入框被软键盘遮挡的经典难题。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `hide()` | 无 | `Promise<boolean>` | 手动收起隐藏系统软键盘 |
| `show()` | 无 | `Promise<boolean>` | 呼出软键盘 |
| `isVisible()` | 无 | `Promise<KeyboardVisibilityEvent>` | 查询软键盘当前显隐状态及弹起高度 |
| `onVisibilityChange(callback)`| `(event) => void` | `() => void` | 监听软键盘弹起/收起与弹起高度动态变化 |

#### 示例：
```typescript
// 监听软键盘弹起，动态给页面底部追加 padding 避免遮挡提交按钮
const unsub = electron.keyboard.onVisibilityChange(evt => {
    if (evt.visible) {
        document.body.style.paddingBottom = `${evt.height}px`;
    } else {
        document.body.style.paddingBottom = '0px';
    }
});
```

---

### 2.13 电池电量与状态感知 (`electron.battery`)

感知设备电量与充电状态，便于执行长任务节能控制。

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `getStatus()` | 无 | `Promise<BatteryStatus>` | 获取电量百分比(0-100)、是否在充电、充电接口类型 |
| `onChange(callback)` | `(status) => void` | `() => void` | 监听设备电量或充电状态变更 |

---

### 2.14 设备硬件参数与唯一标识 (`electron.device.getInfo`)

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `getInfo()` | 无 | `Promise<DeviceInfo>` | 获取物理设备品牌、型号、系统版本、物理屏幕像素、Android ID/UUID、语言国家等 |

---

### 2.15 系统级文件下载与打开 (`electron.file`)

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `downloadFile(options)` | `DownloadFileOptions` | `Promise<DownloadFileResult>` | 调用系统 DownloadManager 后台下载带通知栏进度 |
| `openFile(options)` | `OpenFileOptions \| string` | `Promise<boolean>` | 调用系统默认关联应用打开本地文件 (PDF/图片/Word/Excel等) |

---

### 2.16 应用生命周期与进程控制 (`electron.app`)

| 方法名 | 参数 | 返回值 | 说明 |
| :--- | :--- | :--- | :--- |
| `exit()` | 无 | `Promise<void>` | 完全退出当前应用程序 |
| `minimize()` | 无 | `Promise<void>` | 将应用程序压入后台返回手机桌面 (等同 Home 键) |
| `relaunch()` | 无 | `Promise<void>` | 重启当前应用程序 (热更新后重载) |

---

## 3. Web 开发环境与 Mock 仿真调试

当在本地浏览器环境（例如 `http://localhost:5173`）调试时：
- SDK 会自动识别非容器环境，将 `electron.platform` 标记为 `'web-mock'`；
- 调用全部 23+ 个原生接口不会发生未捕获异常崩溃；
- 控制台将打印黄色提示：`[MobileElectron Mock] (module.action) called outside of native container.`，并返回合理的模拟数据；
- 极大提升前端开发者“纯浏览器开发、无缝真机运行”的开发体验。

