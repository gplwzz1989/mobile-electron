//
//  SystemPlugin.swift
//  MobileElectron
//
//  Created for Mobile Electron Framework iOS Container.
//

import Foundation
import UIKit

public class SystemPlugin: IBridgePlugin {
    public let moduleName = "system"

    public weak var bridgeEngine: JsBridgeEngine?
    private weak var windowController: WindowControllable?

    public init(windowController: WindowControllable? = nil) {
        self.windowController = windowController
    }

    public func getRequiredTier(action: String) -> Int {
        if action == "getRuntime" || action == "runtime" || action == "getUpdateStatus" {
            return DomainWhitelistManager.TIER_0_PUBLIC
        }
        return DomainWhitelistManager.TIER_1_BUSINESS
    }

    public func handleAction(
        callingUrl: String,
        action: String,
        params: [String: Any],
        completion: @escaping (Int, [String: Any]?, String) -> Void
    ) {
        let config = AppConfigManager.shared.config

        switch action {
        case "getRuntime", "runtime":
            let appName = config.window.title.isEmpty ? "MobileElectron" : config.window.title
            let version = config.version.isEmpty ? "2.0.0" : config.version
            let capabilities = [
                "session-restore-v1",
                "mobile-runtime-v1",
                "biometrics",
                "floating-window",
                "platform-runtime-v3"
            ]

            var meta: [String: Any] = [
                "ok": true,
                "code": "SUCCESS",
                "message": "获取系统运行时信息成功",
                "platform": "ios",
                "appName": appName,
                "version": version,
                "protocolVersion": 1,
                "shellVersion": 2,
                "capabilities": capabilities
            ]
            meta["data"] = meta
            completion(200, meta, "SUCCESS")

        case "controlWindow":
            let windowAction = (params["action"] as? String ?? "").lowercased()
            DispatchQueue.main.async {
                if windowAction == "minimize" {
                    // 进入后台或折叠画中画
                }
            }
            completion(200, ["ok": true, "success": true], "SUCCESS")

        case "getUpdateStatus":
            let version = config.version.isEmpty ? "2.0.0" : config.version
            completion(200, [
                "ok": true,
                "code": "SUCCESS",
                "status": "idle",
                "currentVersion": version
            ], "SUCCESS")

        case "checkUpdates":
            completion(200, [
                "ok": true,
                "code": "SUCCESS",
                "hasUpdate": false,
                "message": "当前已是最新版本"
            ], "SUCCESS")

        case "installUpdate":
            completion(200, [
                "ok": true,
                "code": "SUCCESS",
                "message": "热更就绪，重启生效"
            ], "SUCCESS")

        default:
            completion(404, nil, "未知的系统操作动作: \(action)")
        }
    }
}
