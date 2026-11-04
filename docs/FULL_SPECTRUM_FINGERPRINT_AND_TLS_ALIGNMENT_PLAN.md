# 全谱系指纹适配与双端 TLS/JSAPI 自洽架构规划方案（移动端容器）

> **文档状态**：实施规划中（Architecture & Development Blueprint）  
> **制定日期**：2026-11-04  
> **适用项目**：`electron.mobile`（移动端跨端容器）  
> **协同项目**：`electron.fingerprint`（PC 桌面客户端）、`saas-server`（云端协同中心）  
> **核心基线**：**默认基线对齐 Chromium 138**，实现 **“网络传输层（TLS/H2）与页面执行层（JSAPI/DOM）100% 物理级逻辑自洽”**。

---

## 一、 架构背景与核心痛点

### 1.1 背景现状
在防关联指纹浏览器体系中，移动端（`electron.mobile`）作为 SaaS 系统的官方移动宿主底座，承载了社交电商、多账号运营、平台授权与自动化 RPA 等核心业务。过去移动端主要依赖两层能力：
1. **渲染与环境层**：通过 [`HardwareConfig.java`](file:///f:/mywork/electron.mobile/app/src/main/java/com/example/cookiebrowser/core/HardwareConfig.java) 在 WebView 初始化阶段注入 JS 脚本，伪装 `navigator`、`screen`、`WebGL` 及声卡浮点微扰；
2. **兼容垫片层**：通过 [`PolyfillEngine.java`](file:///f:/mywork/electron.mobile/app/src/main/java/com/example/cookiebrowser/core/PolyfillEngine.java) 为老旧 Android WebView 补齐现代 ES2022+ API。

### 1.2 致命缺陷：网络层与 JSAPI 层指纹撕裂（“穿西装打赤脚”）
现代反作弊与风控体系（如 Cloudflare、Akamai、DataDome、Kasada、TikTok/抖音风控）不仅检测前端 JSAPI，更在**建立连接的前 1 毫秒**深度扫描传输层握手特征：
1. **TLS 指纹无法在 JS 伪装**：系统 WebView 内部的 TLS ClientHello 完全由底层的 C++ BoringSSL 决定，JavaScript 运行时（无论如何 `Object.defineProperty`）根本无法干预密码套件、扩展顺序、ALPN、GREASE 等。
2. **特征自相矛盾（致命破绽）**：
   - 当应用将 User-Agent 伪装为 `Chrome 138 Desktop` 时，底层 Android 9 系统 WebView 发出的却是 `Chrome 70 Android` 的 TLS 握手特征（缺少 TLS 1.3 Kyber 抗量子密码群、缺少 `zstd` 压缩支持、JA4 哈希为老旧移动端特征）。
   - 风控比对“网络层 JA4 指纹”与“HTTP 标头/JS User-Agent”一旦发现不匹配，立刻直接将连接判定为伪造环境（Bot/Suspicious Client）。
3. **百 GB 源码无法落地**：自编译整套 Chromium for Android（AOSP/Blink）需拉取超 100GB 源码，CI 构建耗时极巨，产物 APK 膨胀至 150MB+，且老旧千元机极易 OOM，工程不可行。

---

## 二、 核心原则：双端同构与 100% 物理自洽

为彻底解决上述破绽，本项目与桌面端 [`electron.fingerprint`](file:///f:/mywork/electron.fingerprint) 必须共同严格遵守以下铁律：

### 2.1 铁律一：双端指纹模型同构性
移动端与 PC 桌面端共享完全一致的 `FingerprintProfile` 协议规范。相同的配置在 PC 端和移动端运行，其输出的 TLS ClientHello、HTTP/2 参数、标头语序、JSAPI 返回值必须**保持绝对一致**。

### 2.2 铁律二：基准内核默认对齐 Chromium 138
双端默认预设基准版本锁定为 **Chromium 138（2025/2026 最新工业标准）**。所有涉及协议、标头、加密算法、DOM API 的版本标识必须严格统一，拒绝跨版本拼凑。

### 2.3 铁律三：全维度立体自洽矩阵（无矛盾假象）
每一套指纹配置必须在全谱系 5 个物理层级上做到**环环相扣、逻辑自洽**：

| 指纹层级 | 物理归属 | 承接模块 | 自洽约束标准 (以默认 Chrome 138 桌面预设为例) |
| :--- | :--- | :--- | :--- |
| **Layer 1: TLS 握手** | 传输层 (L4) | `NativeTlsClient` (JNI uTLS) | 必须包含 X25519Kyber768 混合群、GREASE 混淆、JA4 匹配 Chrome 138 标准指纹 |
| **Layer 2: HTTP/2 帧** | 协议层 (L7) | `NativeTlsClient` (JNI uTLS) | 必须严格匹配 Chrome 138 的 SETTINGS 帧参数与 `[:method,:authority,:scheme,:path]` 伪头顺序 |
| **Layer 3: HTTP 标头** | 语法层 (L7) | `NativeTlsClient` (JNI uTLS) | `Accept-Encoding: gzip, deflate, br, zstd`；`sec-ch-ua` 包含 `"Chromium";v="138"` |
| **Layer 4: JS & DOM** | 渲染层 (DOM) | `HardwareConfig.java` / Preload | `navigator.userAgentData`、`platform`、`cores`、`memory`、`Screen` 与 Layer 1/3 完全吻合 |
| **Layer 5: 硬件与图形** | 硬件层 (API) | `HardwareConfig.java` / WebGL | 显卡 Vendor/Renderer、Canvas 噪点哈希、Audio 频响抖动与操作系统平台相匹配 |

---

## 三、 移动端总体技术架构设计

移动端采用 **“轻量 WebView 视图容器 + Native JNI TLS 拦截引擎”** 的微内核解耦架构，零 Chromium C++ 源码编译，整包仅增加约 **8MB~12MB** 的 `.so` 原生库。

```mermaid
flowchart TD
    subgraph UI ["移动端渲染呈现层 (Android UI / WebView)"]
        WV["WebView 视图 (DOM/Blink 渲染)"]
        Inject["Document-Start 注入引擎"]
        WV --- Inject
    end

    subgraph Intercept ["网络层精准拦截与会话分流"]
        Req["shouldInterceptRequest / Local SOCKS5 Proxy"]
        WV -->|所有 HTTPS / API 流量| Req
    end

    subgraph Core ["Native 跨平台指纹引擎 (libnative_tls.so)"]
        JNI["JNI 胶水层 (TlsBridge.java)"]
        Engine["uTLS / curl-impersonate 核心 (C/Go/Rust)"]
        Preset["Chrome 138 协议/指纹模板库 (JA4 / H2 / Ciphers)"]
        Req --> JNI --> Engine
        Preset --> Engine
    end

    subgraph Target ["目标外网与平台"]
        Server["目标 SaaS / 媒体平台服务器 (Akamai/Cloudflare/Douyin/XHS)"]
        Engine -->|1:1 纯正 Chrome 138 TLS ClientHello| Server
    end
```

### 3.1 核心组件职责分工

1. **Native TLS 核心引擎 (`libnative_tls.so`)**：
   - 跨平台纯 C / Go (`uTLS` / `curl-impersonate`) 实现；
   - 负责 1:1 构建完整的 ClientHello 报文（精确到字节序的加密套件、扩展列表、GREASE、ALPN、Kyber768）；
   - 负责构建合规的 HTTP/2 连接前言与 `SETTINGS` 帧，维护流优先级与伪头顺序。
2. **流量拦截分流器 (`TlsInterceptController.java`)**：
   - 结合 `WebViewClient.shouldInterceptRequest` 与 AndroidX `ProxyController` 本地回环代理；
   - 将所有页面资源、AJAX/Fetch、平台授权请求重定向至本地 Native TLS 客户端；
   - 保持 Cookie 与持久化存储的双向自动同步。
3. **JSAPI 运行时自洽注入器 (`HardwareConfig.java` 增强版)**：
   - 在页面解析前（`atDocumentStart`）精准注入与 Native TLS 预设完全一致的 JS 属性：
     - `navigator.userAgent` & `navigator.userAgentData`（Client Hints 高阶熵值）；
     - `navigator.platform`、`hardwareConcurrency`、`deviceMemory`；
     - WebGL 显卡厂商伪装（支持按操作系统自动匹配 ANGLE/NVIDIA/Apple/Adreno）；
     - Web Audio 频响微扰与 Canvas 2D 噪点哈希。

---

## 四、 实施计划与里程碑 (Milestones)

```mermaid
flowchart LR
    M1["阶段 1: Native 核心与 JNI 编译"] --> M2["阶段 2: WebView 网络拦截接管"]
    M2 --> M3["阶段 3: 双端自洽预设库对齐"]
    M3 --> M4["阶段 4: 风控检测门禁与验收"]
```

### 阶段 1：跨平台 Native TLS 核心库编译与 JNI 桥接
- **工作目标**：输出适配 Android（`arm64-v8a`, `armeabi-v7a`）的轻量级 `libnative_tls.so`，打通 Java/Kotlin 调用。
- **具体任务**：
  1. 引入并交叉编译 `curl-impersonate` / `uTLS`，输出针对 Android 的 `.so` 动态库（控制体积在 10MB 内）；
  2. 实现 `com.example.cookiebrowser.net.TlsBridge` JNI 胶水层，提供 `executeRequest(byte[] requestPayload)` 原生接口；
  3. 固化 **Chromium 138** 默认指纹套件（含 RFC 8701 GREASE 算法与 Kyber768 抗量子草案）；
  4. 编写本地单元测试，验证 JNI 发起的 HTTPS 连接输出的 JA4 哈希与官方 Chrome 138 完全一致。

### 阶段 2：WebView 全面网络拦截与双向会话同步
- **工作目标**：使 WebView 中的所有网络请求透明穿透 Native TLS 核心库，杜绝系统老旧 BoringSSL 握手泄露。
- **具体任务**：
  1. 改造 `MainActivity.java` 与 `WebViewPool.java` 中的 `shouldInterceptRequest`，对目标域名进行精准拦截并交付 Native 库抓取；
  2. 针对 POST 请求与 WebSocket 流量，实现内置 Loopback 回环 SOCKS5 代理模块（通过 `ProxyController.getInstance().setProxyOverride` 绑定）；
  3. 实现 `CookieManager` 底层 SQLite 数据库与 Native TLS 引擎的 Cookie 内存池秒级双向同步；
  4. 支持自包含 Stream 流式传输回 `WebResourceResponse`，保障大型静态资源和音视频播放不卡顿。

### 阶段 3：双端 Profile 契约对齐与 Chrome 138 指纹预设库建设
- **工作目标**：建立与桌面端完全一致的 `FingerprintProfile` 格式，打通动态 Profile 加载。
- **具体任务**：
  1. 统一制定 `fingerprint-profile.json` 契约规范（见第五节）；
  2. 扩展 `HardwareConfig.java`：
     - 新增 Canvas 2D 像素微扰（确定性伪随机扰动，规避 Canvas 指纹追踪）；
     - 完善 `navigator.userAgentData` 的 `getHighEntropyValues` 异步规范实现；
     - 动态根据传入的 Profile 自动联动 WebGL 显卡与 CPU 架构；
  3. 严格验证自洽性检查规则：严禁出现系统平台、UA、Client Hints 与 TLS 握手特征相互矛盾。

### 阶段 4：专业防探测门禁校验与双端端到端联调
- **工作目标**：在权威指纹检测平台与真实第三方风控体系下通过 100% 验证。
- **具体任务**：
  1. 真机访问 [CreepJS](https://abrahamjuliot.github.io/creepjs/)：
     - 确保整体信任评分（Trust Score）在 90% 以上；
     - 确保无 `Lies`（谎言探测）警告，无原型链篡改痕迹；
  2. 真机访问 [BrowserLeaks](https://browserleaks.com/) 与 [IPhey](https://iphey.com/)：
     - 验证 JA3/JA4 哈希与 Chrome 138 官方指纹库完全匹配；
     - 验证 HTTP/2 帧顺序、`zstd` 压缩支持、Canvas/WebGL 一致性；
  3. 协同 SaaS 页面在红米 Note 7 等老旧机型上端到端测试，验证无语法报错、登录弹窗正常弹出、账号授权采集完全可用。

---

## 五、 统一指纹配置规范（双端通用 JSON 契约）

为保障双端完全同构，在两端统一使用如下配置结构下发与解析：

```json
{
  "version": "2.0.0",
  "baseEngine": "Chromium 138.0.7204.0",
  "profileId": "env_profile_01",
  "network": {
    "tlsPreset": "chrome_138_windows",
    "http2Settings": {
      "headerTableSize": 65536,
      "enablePush": 0,
      "maxConcurrentStreams": 1000,
      "initialWindowSize": 6291456,
      "maxFrameSize": 16384,
      "maxHeaderListSize": 262144
    },
    "acceptEncoding": "gzip, deflate, br, zstd"
  },
  "runtime": {
    "userAgent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36",
    "platform": "Win32",
    "clientHints": {
      "brands": [
        { "brand": "Chromium", "version": "138" },
        { "brand": "Google Chrome", "version": "138" },
        { "brand": "Not=A?Brand", "version": "24" }
      ],
      "mobile": false,
      "platform": "Windows",
      "architecture": "x86",
      "bitness": "64"
    },
    "screen": {
      "width": 1920,
      "height": 1080,
      "devicePixelRatio": 1.0,
      "colorDepth": 24
    },
    "hardware": {
      "cpuCores": 16,
      "deviceMemory": 32,
      "maxTouchPoints": 0
    },
    "webgl": {
      "vendor": "Google Inc. (NVIDIA)",
      "renderer": "ANGLE (NVIDIA, NVIDIA GeForce RTX 4080 Direct3D11 vs_5_0 ps_5_0, D3D11)"
    },
    "locale": {
      "language": "zh-CN",
      "languages": ["zh-CN", "zh"],
      "timezone": "Asia/Shanghai"
    },
    "noise": {
      "canvasNoiseSeed": 4829104,
      "audioNoiseEnabled": true
    }
  }
}
```

---

## 六、 结论与后续启动指南

本方案通过“移动端轻量 WebView + Native JNI TLS 拦截引擎”的技术路线，避开了 100GB 源码编译的工程泥潭，用仅约 10MB 的体积增量，换取了与桌面端同级的工业级 TLS 握手控制权。

- **文档归档路径**：`electron.mobile/docs/FULL_SPECTRUM_FINGERPRINT_AND_TLS_ALIGNMENT_PLAN.md`
- **协同实施顺序**：完成本规划审定后，进入阶段 1 开展 JNI 交叉编译与指纹预设库的开发。
- **守则提示**：在开发阶段，严格遵守当前不修改功能代码的指示，待实施方案评审确认后逐步推动代码合入与测试。