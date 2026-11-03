# electron.mobile 项目协作与架构规范

## 1. 项目定位与双端矩阵关系

- **核心定位**：`electron.mobile` 是专为移动端（Android / iOS）打造的微内核跨端浏览器容器底座，是 **SaaS 系统的官方移动端运行基座**（"Mobile Electron / Puppeteer for Native"）。
- **用途同构与双端协同**：
  - **`electron.fingerprint`**（PC 桌面端）：负责桌面端 Chromium/Electron 内核级指纹定制、多标签隔离、桌面自动化与 SaaS 系统协同。
  - **`electron.mobile`**（移动端）：负责真实移动设备与模拟器环境下的 WebView 容器封装、Cookie 读写隔离、ProfileStore 物理多租户隔离、移动端硬件伪装（Stealth Engine）、画中画悬浮窗与原生系统特权插件。
  - **JSAPI 一致性铁律**：**SaaS 业务前端只面向一套统一的客户端 JSAPI 编程**。本移动端基座打包启动加载 SaaS 网页后，必须注入与 PC 桌面端完全一致的 `window.desktopBridge` 规范接口，保持异步信封格式（`{ ok: true, ... }` / `{ ok: false, error: "中文说明" }`）与核心调用语义强一致，实现“一套 SaaS 前端代码，无缝运行于桌面与移动两端”。
  - 详细对齐实施计划见 [`docs/SAAS_MOBILE_BASE_AND_JSAPI_ALIGNMENT_PLAN.md`](docs/SAAS_MOBILE_BASE_AND_JSAPI_ALIGNMENT_PLAN.md)。

---

## 2. 核心架构与职责分工

```text
.
├── app/                        # Android 原生微内核工程 (Java/WebView/ProfileStore/Plugins)
├── ios/                        # iOS 原生微内核工程 (Swift/WKWebView/WKWebsiteDataStore)
├── sdk/                        # 跨端 TypeScript SDK (@mobile-electron/core 与兼容桥接)
├── packages/                   # 跨端 CLI 运维与开发脚手架 (@mobile-electron/cli 等)
├── web/                        # 前端控制台 / Web 界面工程 (Vue 3/Vite/TypeScript)
├── scripts/                    # 自动化打包与双模切换脚本 (prepare-build / build-bundle)
├── docs/                       # 架构白皮书、双模打包、接口手册与 SaaS 移动端对齐计划
└── tests/                      # 全栈自动化测试套件 (契约、差分、白名单、SDK Mock)
```

1. **原生层 (`app/`, `ios/`)**：
   - 保持微内核设计，所有原生特权能力通过标准化 `JsBridgeEngine` 插件对外开放。
   - 数据隔离严格走底层的物理存储引擎（Android Chromium `androidx.webkit.ProfileStore`、iOS `WKWebsiteDataStore`），禁止跨 Profile 共享 Cookie 或 Storage。
   - 维持无敏感特权权限设计，悬浮窗在宿主 View 根层级实现，不申请全局悬浮窗系统高危权限。
   - 原生层捕获所有底层异常并转换成清晰的中文错误说明，不暴露未捕获的崩溃或堆栈。
2. **SDK 与桥接层 (`sdk/`)**：
   - 使用 TypeScript 编写，输出 ESM、CJS、UMD 与类型定义。
   - 保证在 `atDocumentStart` 时挂载标准 `window.desktopBridge` 接口对象，使 SaaS 的 `desktop-sdk.js` 能够自动感知并激活 `window.workspaceBridge`。
3. **安全沙箱与白名单**：
   - 严格遵守 `app-config.json` 中的安全域名白名单规则，确保仅信任的 SaaS 域名与本地地址具有特权 JSAPI 调用权限。

---

## 3. 开发与构建基本规则

1. **语言与注释**：代码注释、文档与提交信息优先使用规范的中文或中英双语；保留现有注释与架构设计。
2. **测试门禁**：任何对 SDK 协议、插件调度或热更算法的修改，必须运行 `npm test`（`node tests/run-all.js`）保证 100% 通过。
3. **双模打包机制**：
   - 本地离线模式：`npm run mode:local` 将 Web 产物内嵌到原生 Assets，实现零网络秒开。
   - 在线模式：`npm run mode:online` 或通过参数指定目标 URL（如 SaaS 服务地址），支持远程即时热跑与调试。

---

## 4. 移动端特权 JSAPI 暴露与防第三方平台风控探测铁律（强制）

### 适用背景与风控根因
移动端媒体平台与社交应用（如抖音、快手、小红书移动版及 H5）同样具备成熟的客户端反作弊与 WebView 环境指纹检测 SDK。其核心探测逻辑包括对全局 `window` 对象自有属性的遍历，以及检测是否存在注入的私有桥接接口（如 `desktopBridge` 或暴露的原生注入对象名）。若在不受信的第三方页面中暴露这些私有对象，会被第三方风控判定为异常或外挂环境。

### 硬性防守规范
1. **白名单精准注入**：
   - 移动端微内核 WebView 在注入 `window.desktopBridge` 时，**必须严格限制仅在匹配安全白名单的 SaaS 业务页面（或本地内嵌控制台）注入**。
   - 严禁在不受信或未授权的外部域名中无差别注入 `window.desktopBridge` 门面脚本。
2. **第三方外部页面绝对静默**：
   - 当移动端 WebView 加载任何未在白名单内的第三方外部平台网页（如各平台创作者后台、登录授权页、第三方社交网络等）时，**绝对禁止注入 `window.desktopBridge` 及任何特权桥接对象**。
   - 保持非白名单页面的全局 `window` 干净无污染，杜绝因暴露客户端私有桥接而被判定为环境异常。
3. **双端契约边界一致性**：
   - 与 PC 桌面端保持完全一致的受控边界：受信任的 SaaS 业务页面获得完整的 `window.desktopBridge` 能力支持；被访问/被操作的第三方媒体平台页面保持绝对纯净，双端遵循相同的反风控安全标准。
