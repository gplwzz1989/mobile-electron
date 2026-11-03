# electron.mobile 项目协作与架构规范

## 1. 项目定位与双端矩阵关系

- **核心定位**：`electron.mobile` 是专为移动端（Android / iOS）打造的微内核跨端浏览器容器与指纹底座（"Mobile Electron / Puppeteer for Native"）。
- **产品协同**：
  - **`electron.fingerprint`**（桌面端）：负责 PC 桌面端 Chromium/Electron 内核级指纹定制、多开隔离、桌面自动化与 SaaS 系统协同。
  - **`electron.mobile`**（移动端）：负责真实移动设备与模拟器环境下的 WebView 容器封装、Cookie 读写隔离、ProfileStore 物理多租户隔离、移动端硬件伪装（Stealth Engine）、画中画悬浮窗与原生系统特权插件（JSON-RPC 2.0）。
  - **协同目标**：形成“PC 桌面端 + 移动移动端”全场景浏览器底座矩阵，共同对外提供全方位的环境隔离与自动化能力。

---

## 2. 核心架构与职责分工

```text
.
├── app/                        # Android 原生微内核工程 (Java/WebView/ProfileStore/Plugins)
├── ios/                        # iOS 原生微内核工程 (Swift/WKWebView/WKWebsiteDataStore)
├── sdk/                        # 跨端 TypeScript SDK (@mobile-electron/core)
├── packages/                   # 跨端 CLI 运维与开发脚手架 (@mobile-electron/cli 等)
├── web/                        # 前端控制台 / Web 界面工程 (Vue 3/Vite/TypeScript)
├── scripts/                    # 自动化打包与双模切换脚本 (prepare-build / build-bundle)
├── docs/                       # 架构白皮书、双模打包、接口手册与 Node 双端集成计划
└── tests/                      # 全栈自动化测试套件 (契约、差分、白名单、SDK Mock)
```

1. **原生层 (`app/`, `ios/`)**：
   - 保持微内核设计，所有原生特权能力通过标准化 `JsBridgeEngine` 插件对外开放。
   - 数据隔离严格走底层的物理存储引擎（Android Chromium `androidx.webkit.ProfileStore`、iOS `WKWebsiteDataStore`），禁止跨 Profile 共享 Cookie 或 Storage。
   - 维持无敏感特权权限设计，悬浮窗在宿主 View 根层级实现，不申请全局悬浮窗系统高危权限。
2. **SDK 层 (`sdk/`)**：
   - 使用 TypeScript 编写，输出 ESM、CJS、UMD 与类型定义。
   - 所有调用优先走 JSON-RPC 2.0 协议；在非原生容器（如普通浏览器环境）运行时提供友好的 MockEngine 保底与日志回显。
3. **安全沙箱与白名单**：
   - 严格遵守 `app-config.json` 中的安全域名白名单规则，阻断未授权页面的特权调用与伪装注入。

---

## 3. 开发与构建基本规则

1. **语言与注释**：代码注释、文档与提交信息优先使用规范的中文或中英双语；保留现有注释与架构设计。
2. **测试门禁**：任何对 SDK 协议、插件调度或热更算法的修改，必须运行 `npm test`（`node tests/run-all.js`）保证 100% 通过。
3. **双模打包机制**：
   - 本地离线模式：`npm run mode:local` 将 Web 产物内嵌到原生 Assets，实现零网络秒开。
   - 在线模式：`npm run mode:online` 或通过参数指定目标 URL，支持远程即时热跑与调试。
