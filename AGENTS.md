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

---

## 5. 跨端媒体平台授权架构与移动端防越权铁律（强制执行）

### 适用背景与历史恶性 Bug 根因
历史开发中，移动端原生层曾反复出现严重越权与违规劣化实现：
1. **宿主越权替代能力层**：开发人员图省事，在 Java 原生代码（`MainActivity.java`、`WebViewPool.java`）中硬编码快手特定的 DOM 选择器（`.user-name`、`.user-avatar img`）和粗暴的 Cookie 匹配，导致微信视频号、公众号、小红书、抖音等现代 SPA 平台全军覆没。
2. **恶性数据伪造**：在未获取到平台用户真实 ID 时，代码擅自捏造假 ID（`user_xxxx`）和假昵称推给 SaaS，造成新授权入库废账号、重新授权报 409 身份冲突的灾难性后果。

### 统一架构六步闭环分工
系统全平台授权严格遵循以下链路，各层职责不可逾越：
1. **SaaS 发起**：SaaS 页面将用户所选平台代码（`platformKey`）、任务标识（`taskId`）、期望用户 ID（`expectedUserId`）下发给客户端。
2. **获取参数**：客户端收到后调用 `media-platform` 获取该平台的标准授权地址（`url`）、安全域名（`origins`）、网络监听路径（`responsePaths` / `documentPaths`）等参数。
3. **创建容器并监听**：客户端原生层创建独立隔离的 WebView 标签页，加载授权页面并对上下文建立网络/请求响应监听机制。
4. **判定登录**：`media-platform` 根据监听捕获的接口响应或特征检测器（`detectors`）裁决是否授权/登录成功，客户端原生层绝不自行臆断。
5. **提取身份**：授权成功后，由 `media-platform` 官方契约接口/函数读取会话 Cookie 并拉取真实用户信息（解析出真实唯一的 `platformUserId`、`name`、`avatar`）。
6. **合规组装与强阻断推送**：
   - 只有成功取得真实、合法的 `platformUserId` 时，客户端才组装完整凭据（Cookies, Storage, Identity）通过 Bridge 推送给 SaaS 页面；
   - **强阻断红线**：若未能获取到真实的 `platformUserId`，坚决按**授权失败**处理，直接弹出明确错误提示（如“未能获取平台真实身份，请确认是否已完成登录”），**严禁向 SaaS 推送任何残缺或伪造数据**！

### 移动端硬性禁令（违者必究）
1. **严禁在原生层（Java/Kotlin/Swift）硬编码平台业务**：禁止在客户端原生代码中出现任何针对特定平台的 DOM 选择器、特定页面类名查找或硬编码的 Cookie 键名匹配。
2. **严禁捏造假数据**：严禁出现任何诸如 `"user_" + Math.abs(...)`、默认兜底假昵称（如“某某用户”）或空头像提交的伪造逻辑。
3. **单一事实来源**：所有平台的登录检测、接口请求、身份解析必须且只能由 `media-platform`（移动端内置 `authorization-runtime.js` 或其同源执行契约）统一驱动，保持双端 100% 同构！

## 参考功能源码与 npm 依赖规则（强制）

- 参考功能的唯一指定源码来源为 `F:\awork\coozf.nodeservice\src`。需要复用功能时，只能按功能范围复制源代码并接入当前项目，保留相关注释，不得通过安装参考项目的 npm 包代替源码实现。
- 禁止引入、安装或调用 `@yixiaoer/platform-service`，包括 npm 注册表版本、本地目录、压缩包、别名、链接及重新打包的同类替代物。
- 禁止从本地安装任何 npm 包，包括 `file:` 依赖、本地 `.tgz` / `.tar.gz`、目录安装及 `npm link` 等链接方式；确实必须使用本地 npm 包时，必须先说明包来源、用途和影响，并取得用户明确确认许可后才能执行，不能默认批准。
- 通用基础库必须独立声明实际依赖，禁止依靠被禁业务包的传递依赖；复制的功能必须能够在没有参考项目目录和该业务包的环境中构建、运行。
- 参考源码一致性规则仅适用于逻辑代码（业务流程、数据处理、接口调用及相关校验），不适用于 UI 代码、视觉样式、页面布局、组件选择或界面交互设计；UI 按用户当前的设计要求及项目界面规范实现。逻辑代码无论位于服务端、客户端还是前端文件中，均须遵守本规则。
- 用户给出明确的参考源码目录时，逻辑代码必须优先与参考源码保持一致：逐项核对调用顺序、Cookie 处理、存储取值与转换、接口地址、请求头、请求体、分页游标、错误处理及消息分发。禁止凭猜测增加参考源码中不存在的校验、开通门槛、回退、参数替换或业务分支；确需因当前架构进行适配时，先说明具体差异、依据及影响，不能将推测当作已确认事实。
