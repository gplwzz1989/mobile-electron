//
//  EnvironmentPlugin.swift
//  MobileElectron
//
//  Created for Mobile Electron Framework iOS Container.
//

import Foundation
import WebKit

public class EnvironmentPlugin: IBridgePlugin {
    public let moduleName = "environments"

    private let queue = DispatchQueue(label: "com.mobileelectron.environments.queue", attributes: .concurrent)
    private var pendingLaunches = [String: [String: Any]]()
    private let lock = NSLock()

    public init() {}

    public func getRequiredTier(action: String) -> Int {
        return DomainWhitelistManager.TIER_1_BUSINESS
    }

    public func handleAction(
        callingUrl: String,
        action: String,
        params: [String: Any],
        completion: @escaping (Int, [String: Any]?, String) -> Void
    ) {
        switch action {
        case "prepareLaunch":
            let scope = params["scope"] as? String ?? ""
            let resourceId = params["resourceId"] as? String ?? ""
            if scope.isEmpty || resourceId.isEmpty {
                completion(400, nil, "参数错误: scope 与 resourceId 不能为空")
                return
            }

            let requestId = UUID().uuidString
            let nonce = UUID().uuidString.replacingOccurrences(of: "-", with: "") + UUID().uuidString.replacingOccurrences(of: "-", with: "")
            let expiresAt = Int64(Date().timeIntervalSince1970 * 1000) + 60000

            let res: [String: Any] = [
                "ok": true,
                "requestId": requestId,
                "protocol": "desktop-launch-v1",
                "scope": scope,
                "resourceId": resourceId,
                "publicKey": "-----BEGIN PUBLIC KEY-----\nMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA0mockkey...\n-----END PUBLIC KEY-----\n",
                "nonce": nonce,
                "data": [
                    "requestId": requestId,
                    "protocol": "desktop-launch-v1",
                    "scope": scope,
                    "resourceId": resourceId,
                    "nonce": nonce
                ]
            ]

            lock.lock()
            pendingLaunches[requestId] = [
                "scope": scope,
                "resourceId": resourceId,
                "nonce": nonce,
                "expiresAt": expiresAt
            ]
            lock.unlock()

            completion(200, res, "SUCCESS")

        case "launch", "launchEncrypted":
            let requestId = params["requestId"] as? String ?? ""
            let envelope = params["envelope"] as? [String: Any]
            guard !requestId.isEmpty, let env = envelope else {
                completion(400, nil, "参数错误: requestId 与 envelope 不能为空")
                return
            }

            let resourceId = (env["resourceId"] as? String) ?? "env_\(Int64(Date().timeIntervalSince1970 * 1000))"
            let targetUrl = "about:blank"
            let background = TabsPlugin.parseBackgroundFlag(params)
            let autoCloseSeconds = TabsPlugin.parseAutoCloseSeconds(params, background: background)

            DispatchQueue.main.async {
                let page = WebViewPool.shared.createHeadlessPage(
                    customUA: nil,
                    profileName: "profile_\(resourceId)",
                    hardwareConfig: HardwareConfig(),
                    initialUrl: targetUrl
                )
                WebViewPool.shared.configureAutoClose(page: page, background: background, autoCloseSeconds: autoCloseSeconds)
                let resData: [String: Any] = [
                    "ok": true,
                    "tabId": page.pageId,
                    "environmentId": resourceId,
                    "background": background,
                    "data": [
                        "tabId": page.pageId,
                        "environmentId": resourceId,
                        "background": background
                    ]
                ]
                completion(200, resData, "SUCCESS")
            }

        case "list":
            let pages = WebViewPool.shared.getAllPages()
            var list = [[String: Any]]()
            for p in pages {
                list.append([
                    "id": p.pageId,
                    "profileId": p.profileName,
                    "active": p.isForeground,
                    "isForeground": p.isForeground,
                    "externalReference": [
                        "resourceId": p.profileName,
                        "scope": "default"
                    ]
                ])
            }
            completion(200, [
                "ok": true,
                "environments": list,
                "tabs": list,
                "data": list
            ], "SUCCESS")

        case "close":
            let id = (params["id"] as? String) ?? (params["tabId"] as? String) ?? ""
            if !id.isEmpty {
                DispatchQueue.main.async {
                    WebViewPool.shared.closePage(pageId: id)
                }
            }
            completion(200, ["ok": true, "success": true], "SUCCESS")

        case "remove", "update":
            completion(200, ["ok": true, "success": true], "SUCCESS")

        default:
            completion(404, nil, "未知的环境操作: \(action)")
        }
    }
}
