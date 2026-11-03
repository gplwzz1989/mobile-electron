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
