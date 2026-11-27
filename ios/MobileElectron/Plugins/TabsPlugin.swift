//
//  TabsPlugin.swift
//  MobileElectron
//
//  Created for Mobile Electron Framework iOS Container.
//

import Foundation
import WebKit

public class TabsPlugin: IBridgePlugin {
    public let moduleName = "tabs"

    public init() {
        WebViewPool.shared.onPageAutoClosed = { [weak self] _ in
            DispatchQueue.main.async {
                self?.broadcastTabsChanged()
            }
        }
    }

    public static func parseBackgroundFlag(_ params: [String: Any]) -> Bool {
        if let val = params["background"] as? Bool { return val }
        if let val = params["backgroud"] as? Bool { return val }
        return false
    }

    public static func parseAutoCloseSeconds(_ params: [String: Any], background: Bool) -> Double {
        guard background else { return 0 }
        let raw = params["autoclose_time"] ?? params["auto_closetime"]
        if let num = raw as? Double, num.isFinite, num > 0 { return num }
        if let num = raw as? Int, num > 0 { return Double(num) }
        if let num = raw as? NSNumber, num.doubleValue.isFinite, num.doubleValue > 0 { return num.doubleValue }
        if let str = raw as? String, let num = Double(str), num.isFinite, num > 0 { return num }
        return 0
    }

    public func getRequiredTier(action: String) -> Int {
        return DomainWhitelistManager.TIER_2_CORE
    }

    public func handleAction(
        callingUrl: String,
        action: String,
        params: [String: Any],
        completion: @escaping (Int, [String: Any]?, String) -> Void
    ) {
        switch action {
        case "list":
            DispatchQueue.main.async {
                let tabsArr = self.buildTabsList()
                let activeId = WebViewPool.shared.getActiveForegroundPage()?.pageId ?? "main"
                let res: [String: Any] = [
                    "ok": true,
                    "code": "SUCCESS",
                    "tabs": tabsArr,
                    "data": tabsArr,
                    "activeTabId": activeId
                ]
                completion(200, res, "获取标签列表成功")
            }

        case "select", "activate":
            let id = (params["id"] as? String) ?? (params["tabId"] as? String) ?? ""
            if id.isEmpty {
                completion(400, nil, "参数缺少页面或标签 ID (id/tabId)")
                return
            }

            DispatchQueue.main.async {
                // 1. 先检查是否为悬浮画中画窗口
                if let floatState = FloatingWindowManager.shared.getFloatingWindowState(id: id) {
                    _ = FloatingWindowManager.shared.setFloatingWindowVisible(id: id, visible: true)
                    _ = FloatingWindowManager.shared.minimizeFloatingWindow(id: id, minimize: false)
                    self.broadcastTabsChanged()
                    completion(200, ["ok": true, "code": "SUCCESS", "activeId": id, "isFloating": true], "已激活悬浮画中画窗口")
                    return
                }

                // 2. 检查普通页面池
                let ok = WebViewPool.shared.switchToForeground(pageId: id)
                if ok {
                    self.broadcastTabsChanged()
                    completion(200, ["ok": true, "code": "SUCCESS", "activeId": id, "isFloating": false], "标签切换成功")
                } else {
                    completion(404, nil, "未找到目标标签页面: \(id)")
                }
            }

        case "close":
            let id = (params["id"] as? String) ?? (params["tabId"] as? String) ?? ""
            if id.isEmpty {
                completion(400, nil, "参数缺少待关闭的页面或标签 ID")
                return
            }

            if id.lowercased() == "main" {
                completion(403, nil, "禁止关闭移动端主容器页面")
                return
            }

            DispatchQueue.main.async {
                // 1. 若为悬浮窗
                if FloatingWindowManager.shared.closeFloatingWindow(id: id) {
                    self.broadcastTabsChanged()
                    completion(200, ["ok": true, "code": "SUCCESS", "closedId": id], "悬浮窗口已关闭")
                    return
                }

                // 2. 普通页面
                if let _ = WebViewPool.shared.getPage(pageId: id) {
                    WebViewPool.shared.closePage(pageId: id)
                    self.broadcastTabsChanged()
                    completion(200, ["ok": true, "code": "SUCCESS", "closedId": id], "标签页已关闭")
                } else {
                    completion(404, nil, "未找到待关闭的标签页: \(id)")
                }
            }

        case "create":
            let url = (params["url"] as? String) ?? ""
            let profile = (params["profile"] as? String) ?? (params["partition"] as? String) ?? "default"
            let background = Self.parseBackgroundFlag(params)
            let autoCloseSeconds = Self.parseAutoCloseSeconds(params, background: background)
            let isHeadless = background || ((params["isHeadless"] as? Bool) ?? false)

            DispatchQueue.main.async {
                let page = WebViewPool.shared.createHeadlessPage(
                    customUA: nil,
                    profileName: profile,
                    hardwareConfig: HardwareConfig(),
                    initialUrl: url
                )
                WebViewPool.shared.configureAutoClose(page: page, background: background, autoCloseSeconds: autoCloseSeconds)
                if !isHeadless {
                    _ = WebViewPool.shared.switchToForeground(pageId: page.pageId)
                }
                self.broadcastTabsChanged()

                let res: [String: Any] = [
                    "ok": true,
                    "code": "SUCCESS",
                    "tabId": page.pageId,
                    "id": page.pageId,
                    "profileId": page.profileName,
                    "url": url,
                    "isHeadless": isHeadless,
                    "background": background
                ]
                completion(200, res, "标签创建成功")
            }

        case "navigate":
            let id = (params["id"] as? String) ?? (params["tabId"] as? String) ?? ""
            let url = (params["url"] as? String) ?? ""
            if url.isEmpty {
                completion(400, nil, "缺少导航目标 URL")
                return
            }

            DispatchQueue.main.async {
                var targetWv: WKWebView? = nil
                if !id.isEmpty {
                    targetWv = WebViewPool.shared.getPage(pageId: id)?.webView
                }
                if targetWv == nil {
                    targetWv = WebViewPool.shared.getActiveForegroundPage()?.webView
                }

                if let wv = targetWv {
                    WebViewPool.loadUrl(webView: wv, urlString: url)
                    self.broadcastTabsChanged()
                    completion(200, ["ok": true, "code": "SUCCESS", "url": url], "导航指令已下发")
                } else {
                    completion(404, nil, "未找到可导航的标签页实例")
                }
            }

        case "dashboard":
            DispatchQueue.main.async {
                _ = WebViewPool.shared.switchToForeground(pageId: "main")
                self.broadcastTabsChanged()
                completion(200, ["ok": true, "code": "SUCCESS", "activeId": "main"], "已切换回主仪表盘")
            }

        case "openDevTools":
            let id = (params["id"] as? String) ?? WebViewPool.shared.getActiveForegroundPage()?.pageId ?? "main"
            DispatchQueue.main.async {
                if let p = WebViewPool.shared.getPage(pageId: id) {
                    let erudaScript = "if (window.eruda) { window.eruda.show(); } else { " +
                        "var script = document.createElement('script'); " +
                        "script.src = 'https://cdn.jsdelivr.net/npm/eruda'; " +
                        "document.body.appendChild(script); " +
                        "script.onload = function () { eruda.init(); eruda.show(); }; }"
                    p.webView.evaluateJavaScript(erudaScript, completionHandler: nil)
                    completion(200, ["ok": true, "code": "SUCCESS", "opened": true], "已开启调试面板")
                } else {
                    completion(404, nil, "未找到页面实例: \(id)")
                }
            }

        default:
            completion(404, nil, "TabsPlugin 未知操作动作: \(action)")
        }
    }

    private func buildTabsList() -> [[String: Any]] {
        var tabsArr = [[String: Any]]()
        let activeId = WebViewPool.shared.getActiveForegroundPage()?.pageId ?? "main"

        let pages = WebViewPool.shared.getAllPages()
        for page in pages {
            let tab: [String: Any] = [
                "id": page.pageId,
                "tabId": page.pageId,
                "title": page.webView.title ?? page.pageId,
                "url": page.webView.url?.absoluteString ?? "",
                "active": (page.pageId == activeId && !page.isHeadless),
                "isHeadless": page.isHeadless,
                "background": page.isBackgroundHidden,
                "isFloating": false,
                "profileId": page.profileName,
                "createdAt": Int64(page.createdAt.timeIntervalSince1970 * 1000)
            ]
            tabsArr.append(tab)
        }
        return tabsArr
    }

    private func broadcastTabsChanged() {
        let payload: [String: Any] = [
            "tabs": buildTabsList(),
            "activeId": WebViewPool.shared.getActiveForegroundPage()?.pageId ?? "main",
            "timestamp": Int64(Date().timeIntervalSince1970 * 1000)
        ]
        NotificationCenter.default.post(name: NSNotification.Name("TabsChangedNotification"), object: payload)
    }
}
