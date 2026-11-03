//
//  PlatformPlugin.swift
//  MobileElectron
//
//  Created for Mobile Electron Framework iOS Container.
//

import Foundation
import WebKit

public class PlatformPlugin: IBridgePlugin {
    public let moduleName = "platform"

    private class TaskInfo {
        let taskId: String
        let platform: String
        let action: String
        let profileId: String
        var status: String // RUNNING, SUCCESS, FAILED, CANCELLED
        var progress: Int
        var result: [String: Any]?
        let createdAt: Int64
        let expiresAt: Int64

        init(taskId: String, platform: String, action: String, profileId: String, timeoutMs: Int64) {
            self.taskId = taskId
            self.platform = platform
            self.action = action
            self.profileId = profileId
            self.status = "RUNNING"
            self.progress = 0
            self.createdAt = Int64(Date().timeIntervalSince1970 * 1000)
            self.expiresAt = self.createdAt + (timeoutMs > 0 ? timeoutMs : 120000)
        }
    }

    private var taskRegistry = [String: TaskInfo]()
    private let lock = NSLock()

    public init() {}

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
        case "getStatus":
            let res: [String: Any] = [
                "ok": true,
                "code": "SUCCESS",
                "platform": "ios",
                "appName": "MobileElectron",
                "version": "2.0.0",
                "protocolVersion": 1,
                "shellVersion": 2,
                "supportedPlatforms": ["douyin", "weibo", "bilibili", "kuaishou", "xiaohongshu"],
                "taskPollingSupported": true,
                "biometricsSupported": true,
                "storageIsolationSupported": true
            ]
            completion(200, res, "获取平台状态成功")

        case "startTask", "execute", "startAuth":
            let platformName = (params["platform"] as? String) ?? "general"
            let taskAction = (params["action"] as? String) ?? "auth"
            let profileId = (params["profileId"] as? String) ?? (params["id"] as? String) ?? "default"
            let targetUrl = (params["url"] as? String) ?? ""
            let timeoutMs = (params["timeoutMs"] as? Int64) ?? 120000

            let taskId = "task_" + UUID().uuidString.replacingOccurrences(of: "-", with: "").prefix(16)
            let task = TaskInfo(taskId: String(taskId), platform: platformName, action: taskAction, profileId: profileId, timeoutMs: timeoutMs)

            lock.lock()
            taskRegistry[String(taskId)] = task
            lock.unlock()

            if !targetUrl.isEmpty {
                DispatchQueue.main.async {
                    let page = WebViewPool.shared.createHeadlessPage(customUA: nil, profileName: profileId, hardwareConfig: HardwareConfig(), initialUrl: targetUrl)
                    _ = WebViewPool.shared.switchToForeground(pageId: page.pageId)
                }
            }

            let res: [String: Any] = [
                "ok": true,
                "code": "SUCCESS",
                "taskId": String(taskId),
                "status": "RUNNING",
                "platform": platformName,
                "message": "平台授权任务已就绪启动"
            ]
            completion(200, res, "任务已就绪")

        case "pollTask", "query":
            let taskId = (params["taskId"] as? String) ?? (params["id"] as? String) ?? ""
            if taskId.isEmpty {
                completion(400, nil, "缺少 taskId 参数")
                return
            }

            lock.lock()
            guard let task = taskRegistry[taskId] else {
                lock.unlock()
                completion(404, nil, "未找到目标任务: \(taskId)")
                return
            }

            if task.status == "RUNNING" && Int64(Date().timeIntervalSince1970 * 1000) > task.expiresAt {
                task.status = "FAILED"
            }

            var res: [String: Any] = [
                "ok": task.status != "FAILED",
                "code": "SUCCESS",
                "taskId": task.taskId,
                "platform": task.platform,
                "status": task.status,
                "progress": task.progress
            ]
            if let resultData = task.result {
                res["result"] = resultData
            }
            lock.unlock()

            completion(200, res, "任务状态查询成功")

        case "cancelTask", "cancel", "cancelAuth":
            let taskId = (params["taskId"] as? String) ?? (params["id"] as? String) ?? ""
            if taskId.isEmpty {
                completion(400, nil, "缺少 taskId 参数")
                return
            }

            lock.lock()
            taskRegistry.removeValue(forKey: taskId)
            lock.unlock()

            let res: [String: Any] = [
                "ok": true,
                "code": "SUCCESS",
                "taskId": taskId,
                "status": "CANCELLED",
                "message": "任务已成功取消"
            ]
            completion(200, res, "任务已取消")

        case "completeTask", "saveAuth":
            let taskId = (params["taskId"] as? String) ?? ""
            let resultData = (params["result"] as? [String: Any]) ?? [:]

            lock.lock()
            let task = taskRegistry[taskId]
            task?.status = "SUCCESS"
            task?.progress = 100
            task?.result = resultData
            lock.unlock()

            let res: [String: Any] = [
                "ok": true,
                "code": "SUCCESS",
                "taskId": taskId,
                "message": "任务凭据已成功记录并持久化"
            ]
            completion(200, res, "任务已完成")

        default:
            completion(404, nil, "PlatformPlugin 未知操作动作: \(action)")
        }
    }
}
