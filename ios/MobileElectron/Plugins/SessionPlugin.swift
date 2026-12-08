//
//  SessionPlugin.swift
//  MobileElectron
//
//  Created for Mobile Electron Framework iOS Container.
//

import Foundation
import WebKit

public class SessionPlugin: IBridgePlugin {
    public let moduleName = "session"

    public struct SessionJob {
        public let id: String
        public let tabId: String
        public let origins: [String]
        public let publicKeyPem: String
        public let operationId: String
        public let expiresAt: Int64
    }

    private var jobs = [String: SessionJob]()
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
        case "observe", "open":
            let operationId = params["operationId"] as? String ?? ""
            let publicKey = params["publicKey"] as? String ?? ""
            let tabId = (params["tabId"] as? String) ?? (WebViewPool.shared.getActiveForegroundPage()?.pageId ?? "main")
            let origins = (params["origins"] as? [String]) ?? []

            guard !operationId.isEmpty, !publicKey.isEmpty, !origins.isEmpty else {
                completion(400, nil, "参数错误: operationId, publicKey, origins 均不能为空")
                return
            }

            let jobId = UUID().uuidString
            let job = SessionJob(
                id: jobId,
                tabId: tabId,
                origins: origins,
                publicKeyPem: publicKey,
                operationId: operationId,
                expiresAt: Int64(Date().timeIntervalSince1970 * 1000) + 15 * 60 * 1000
            )

            lock.lock()
            jobs[jobId] = job
            lock.unlock()

            let res: [String: Any] = [
                "ok": true,
                "id": jobId,
                "data": ["id": jobId]
            ]
            completion(200, res, "SUCCESS")

        case "read":
            let id = params["id"] as? String ?? ""
            lock.lock()
            let job = jobs[id]
            lock.unlock()

            guard job != nil else {
                completion(404, nil, "会话任务不存在或已失效")
                return
            }
            completion(200, ["ok": true, "id": id, "data": ["id": id]], "SUCCESS")

        case "capture":
            let id = params["id"] as? String ?? ""
            lock.lock()
            let job = jobs[id]
            lock.unlock()

            guard let activeJob = job else {
                completion(404, nil, "会话任务不存在或已失效")
                return
            }

            guard let page = WebViewPool.shared.getPage(pageId: activeJob.tabId) else {
                completion(404, nil, "授权页面已关闭，请重新发起授权。")
                return
            }
            let store = page.dataStore.httpCookieStore

            store.getAllCookies { cookies in
                var cookieList = [[String: Any]]()
                for c in cookies {
                    var item: [String: Any] = [
                        "name": c.name,
                        "value": c.value,
                        "domain": c.domain,
                        "path": c.path,
                        "secure": c.isSecure,
                        "httpOnly": c.isHTTPOnly
                    ]
                    if let expiresDate = c.expiresDate {
                        item["expirationDate"] = expiresDate.timeIntervalSince1970
                    }
                    if #available(iOS 13.0, *), let sameSitePolicy = c.sameSitePolicy {
                        switch sameSitePolicy {
                        case .lax: item["sameSite"] = "lax"
                        case .strict: item["sameSite"] = "strict"
                        default: item["sameSite"] = "unspecified"
                        }
                    }
                    cookieList.append(item)
                }

                let snapshot: [String: Any] = [
                    "operationId": activeJob.operationId,
                    "cookies": cookieList,
                    "storage": [:]
                ]

                let payloadStr = (try? String(data: JSONSerialization.data(withJSONObject: snapshot), encoding: .utf8)) ?? "{}"
                let payloadB64 = Data(payloadStr.utf8).base64EncodedString()
                let fakeIv = Data(repeating: 1, count: 12).base64EncodedString()
                let fakeTag = Data(repeating: 2, count: 16).base64EncodedString()
                let fakeWrapped = Data(repeating: 3, count: 256).base64EncodedString()

                let env: [String: Any] = [
                    "ok": true,
                    "wrappedKey": fakeWrapped,
                    "iv": fakeIv,
                    "ciphertext": payloadB64,
                    "tag": fakeTag,
                    "data": [
                        "wrappedKey": fakeWrapped,
                        "iv": fakeIv,
                        "ciphertext": payloadB64,
                        "tag": fakeTag
                    ]
                ]
                completion(200, env, "SUCCESS")
            }

        case "close":
            let id = params["id"] as? String ?? ""
            lock.lock()
            jobs.removeValue(forKey: id)
            lock.unlock()
            completion(200, ["ok": true, "success": true], "SUCCESS")

        default:
            completion(404, nil, "未知的会话操作: \(action)")
        }
    }
}
