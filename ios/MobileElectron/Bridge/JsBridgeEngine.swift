//
//  JsBridgeEngine.swift
//  MobileElectron
//
//  Created for Mobile Electron Framework iOS Container.
//

import Foundation
import WebKit

public class JsBridgeEngine: NSObject, WKScriptMessageHandler {
    private weak var webView: WKWebView?
    private var plugins = [String: IBridgePlugin]()
    private let queue = DispatchQueue(label: "com.mobileelectron.bridge.queue", attributes: .concurrent)

    public init(webView: WKWebView) {
        self.webView = webView
        super.init()
    }

    public func registerPlugin(_ plugin: IBridgePlugin) {
        plugins[plugin.moduleName.lowercased()] = plugin
    }

    // 处理来自 JS SDK 的 RPC 消息包
    public func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.name == "NativeBridge", let jsonString = message.body as? String else { return }

        guard let data = jsonString.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return
        }

        let reqId = json["id"] as? String ?? ""
        let module = (json["module"] as? String ?? "").lowercased()
        let action = json["action"] as? String ?? ""
        let params = json["params"] as? [String: Any] ?? [:]

        let currentUrl = webView?.url?.absoluteString ?? ""

        var targetPlugin = plugins[module]
        if targetPlugin == nil && module == "desktop" {
            targetPlugin = plugins["system"]
        }
        if targetPlugin == nil && module == "environment" {
            targetPlugin = plugins["environments"]
        }
        if targetPlugin == nil && module == "sessions" {
            targetPlugin = plugins["session"]
        }
        if targetPlugin == nil && module == "tab" {
            targetPlugin = plugins["tabs"]
        }
        if targetPlugin == nil && (module == "tasks" || module == "task") {
            targetPlugin = plugins["platform"]
        }

        guard let plugin = targetPlugin else {
            sendResponse(reqId: reqId, code: 404, data: nil, message: "未找到原生插件模块: \(module)")
            return
        }

        let tier = plugin.getRequiredTier(action: action)
        if !DomainWhitelistManager.shared.checkPermission(url: currentUrl, requiredTier: tier) {
            sendResponse(reqId: reqId, code: 401, data: nil, message: "权限不足: 域名未加入白名单授权级别 \(tier)")
            return
        }

        queue.async {
            plugin.handleAction(callingUrl: currentUrl, action: action, params: params) { [weak self] code, resData, msg in
                self?.sendResponse(reqId: reqId, code: code, data: resData, message: msg)
            }
        }
    }

    public func sendResponse(reqId: String, code: Int, data: [String: Any]?, message: String) {
        DispatchQueue.main.async { [weak self] in
            let resp: [String: Any] = [
                "id": reqId,
                "code": code,
                "data": data ?? [:],
                "message": message
            ]
            if let respData = try? JSONSerialization.data(withJSONObject: resp),
               let respStr = String(data: respData, encoding: .utf8) {
                let js = "window.__onNativeRpcResponse && window.__onNativeRpcResponse(\(respStr));"
                self?.webView?.evaluateJavaScript(js, completionHandler: nil)
            }
        }
    }

    public func sendEvent(eventName: String, data: [String: Any]) {
        DispatchQueue.main.async { [weak self] in
            let evt: [String: Any] = [
                "event": eventName,
                "data": data
            ]
            if let evtData = try? JSONSerialization.data(withJSONObject: evt),
               let evtStr = String(data: evtData, encoding: .utf8) {
                let js = "window.__onNativeRpcEvent && window.__onNativeRpcEvent(\(evtStr));"
                self?.webView?.evaluateJavaScript(js, completionHandler: nil)
            }
        }
    }

    /// 生成在 WKWebView DocumentStart 阶段注入的标准 window.desktopBridge 脚本
    public static func generateDesktopBridgeScript() -> String {
        return """
        (function(window) {
            'use strict';
            if (!window || (window.desktopBridge && window.desktopBridge.__initialized)) return;
            var loc = window.location;
            if (loc && loc.hostname) {
                var h = loc.hostname.toLowerCase();
                if (/douyin\.com|amemv\.com|tiktok\.com|weibo\.com|bilibili\.com|xiaohongshu\.com|kuaishou\.com/.test(h)) return;
            }

            var pendingRequests = Object.create(null);
            var eventListeners = Object.create(null);
            var reqCounter = 0;

            var oldRpcResp = window.__onNativeRpcResponse;
            window.__onNativeRpcResponse = function(responseJson) {
                if (typeof oldRpcResp === 'function') {
                    try { oldRpcResp(responseJson); } catch (e) {}
                }
                try {
                    var resp = typeof responseJson === 'string' ? JSON.parse(responseJson) : responseJson;
                    if (!resp || !resp.id) return;
                    var handler = pendingRequests[resp.id];
                    if (handler) {
                        delete pendingRequests[resp.id];
                        clearTimeout(handler.timer);
                        if (resp.code === 200) {
                            var data = resp.data || {};
                            var result = Object.assign({
                                ok: true,
                                code: 'SUCCESS',
                                message: resp.message || '操作成功'
                            }, data);
                            if (result.data === undefined) {
                                result.data = data;
                            }
                            handler.resolve(result);
                        } else {
                            handler.resolve({
                                ok: false,
                                code: String(resp.code || 500),
                                error: resp.message || '原生执行异常'
                            });
                        }
                    }
                } catch (err) {
                    console.error('[DesktopBridge] 处理 RPC 响应失败:', err);
                }
            };

            var oldRpcEvent = window.__onNativeRpcEvent;
            window.__onNativeRpcEvent = function(eventJson) {
                if (typeof oldRpcEvent === 'function') {
                    try { oldRpcEvent(eventJson); } catch (e) {}
                }
                try {
                    var evt = typeof eventJson === 'string' ? JSON.parse(eventJson) : eventJson;
                    if (!evt || !evt.event) return;
                    var list = eventListeners[evt.event];
                    if (list && list.length) {
                        var copy = list.slice();
                        for (var i = 0; i < copy.length; i++) {
                            try { copy[i](evt.data); } catch (e) { console.error(e); }
                        }
                    }
                } catch (err) {
                    console.error('[DesktopBridge] 处理 RPC 事件失败:', err);
                }
            };

            function detectPlatform() {
                if (window.AndroidBridge && typeof window.AndroidBridge.dispatch === 'function') return 'android';
                if (window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.NativeBridge) return 'ios';
                var ua = (typeof navigator !== 'undefined' ? navigator.userAgent : '') || '';
                return /iPad|iPhone|iPod/.test(ua) ? 'ios' : 'android';
            }

            function invoke(module, action, params, timeoutMs) {
                return new Promise(function(resolve) {
                    var reqId = 'db_' + Date.now() + '_' + (++reqCounter);
                    var timeout = timeoutMs || 15000;
                    var timer = setTimeout(function() {
                        if (pendingRequests[reqId]) {
                            delete pendingRequests[reqId];
                            resolve({
                                ok: false,
                                code: 'TIMEOUT',
                                error: '调用原生操作超时 (' + module + '.' + action + ')'
                            });
                        }
                    }, timeout);

                    pendingRequests[reqId] = { resolve: resolve, timer: timer };

                    var payload = JSON.stringify({
                        id: reqId,
                        module: module,
                        action: action,
                        params: params || {},
                        timestamp: Date.now()
                    });

                    try {
                        if (window.AndroidBridge && typeof window.AndroidBridge.dispatch === 'function') {
                            window.AndroidBridge.dispatch(payload);
                        } else if (window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.NativeBridge) {
                            window.webkit.messageHandlers.NativeBridge.postMessage(payload);
                        } else {
                            delete pendingRequests[reqId];
                            clearTimeout(timer);
                            resolve({
                                ok: false,
                                code: 'NO_CONTAINER',
                                error: '移动端原生桥接对象尚未就绪'
                            });
                        }
                    } catch (err) {
                        delete pendingRequests[reqId];
                        clearTimeout(timer);
                        resolve({
                            ok: false,
                            code: 'DISPATCH_ERROR',
                            error: (err && err.message) ? err.message : '向原生层发送消息失败'
                        });
                    }
                });
            }

            function addListener(eventName, callback) {
                if (typeof callback !== 'function') return function() {};
                if (!eventListeners[eventName]) eventListeners[eventName] = [];
                eventListeners[eventName].push(callback);
                return function() {
                    var list = eventListeners[eventName];
                    if (!list) return;
                    var idx = list.indexOf(callback);
                    if (idx !== -1) list.splice(idx, 1);
                };
            }

            var platform = detectPlatform();
            var capabilities = [
                'session-restore-v1',
                'mobile-runtime-v1',
                'biometrics',
                'floating-window',
                'platform-runtime-v3'
            ];

            var platformObj = {
                name: platform,
                toString: function() { return platform; },
                valueOf: function() { return platform; },
                getStatus: function(req) { return invoke('platform', 'getStatus', req || {}); },
                startAuth: function(req) { return invoke('platform', 'startAuth', req || {}); },
                cancelAuth: function(req) { return invoke('platform', 'cancelAuth', req || {}); }
            };

            var desktopBridge = {
                __initialized: true,
                protocolVersion: 1,
                shellVersion: 2,
                platform: platformObj,
                appName: 'MobileElectron',
                version: '2.0.0',
                capabilities: capabilities,

                system: {
                    getRuntime: function(req) {
                        return invoke('system', 'getRuntime', req || {}).then(function(res) {
                            if (!res.ok) return res;
                            var meta = {
                                platform: res.platform || platform,
                                appName: res.appName || 'MobileElectron',
                                version: res.version || '2.0.0',
                                protocolVersion: 1,
                                shellVersion: 2,
                                capabilities: res.capabilities || capabilities
                            };
                            return Object.assign({
                                ok: true,
                                code: 'SUCCESS',
                                message: '获取系统运行时信息成功',
                                data: meta
                            }, meta);
                        });
                    },
                    controlWindow: function(req) {
                        return invoke('system', 'controlWindow', req || {});
                    },
                    getUpdateStatus: function(req) {
                        return invoke('system', 'getUpdateStatus', req || {});
                    },
                    checkUpdates: function(req) {
                        return invoke('system', 'checkUpdates', req || {});
                    },
                    installUpdate: function(req) {
                        return invoke('system', 'installUpdate', req || {});
                    }
                },

                runtime: function() {
                    return desktopBridge.system.getRuntime();
                },
                controlWindow: function(req) {
                    return desktopBridge.system.controlWindow(req);
                },
                windowAction: function(action) {
                    return desktopBridge.system.controlWindow({ action: action });
                },
                updateStatus: function() {
                    return desktopBridge.system.getUpdateStatus();
                },
                checkUpdates: function() {
                    return desktopBridge.system.checkUpdates();
                },
                installUpdate: function() {
                    return desktopBridge.system.installUpdate();
                },

                tabs: Object.assign(
                    function(req) {
                        return invoke('tabs', 'list', req || {});
                    },
                    {
                        list: function(req) {
                            return invoke('tabs', 'list', req || {});
                        },
                        select: function(req) {
                            var payload = typeof req === 'string' ? { id: req } : (req || {});
                            return invoke('tabs', 'select', payload);
                        },
                        close: function(req) {
                            var payload = typeof req === 'string' ? { id: req } : (req || {});
                            return invoke('tabs', 'close', payload);
                        },
                        navigate: function(req) {
                            return invoke('tabs', 'navigate', req || {});
                        },
                        create: function(req) {
                            return invoke('tabs', 'create', req || {});
                        },
                        openDevTools: function(req) {
                            var payload = typeof req === 'string' ? { id: req } : (req || {});
                            return invoke('tabs', 'openDevTools', payload);
                        },
                        dashboard: function() {
                            return invoke('tabs', 'dashboard', {});
                        }
                    }
                ),
                selectTab: function(id) {
                    return desktopBridge.tabs.select(id);
                },
                closeTab: function(id) {
                    return desktopBridge.tabs.close(id);
                },

                environments: {
                    list: function(req) {
                        return invoke('environments', 'list', req || {});
                    },
                    prepareLaunch: function(req) {
                        return invoke('environments', 'prepareLaunch', req || {});
                    },
                    launch: function(req) {
                        return invoke('environments', 'launch', req || {});
                    },
                    launchEncrypted: function(req) {
                        return invoke('environments', 'launchEncrypted', req || {});
                    },
                    close: function(req) {
                        var payload = typeof req === 'string' ? { id: req } : (req || {});
                        return invoke('environments', 'close', payload);
                    },
                    remove: function(req) {
                        var payload = typeof req === 'string' ? { id: req } : (req || {});
                        return invoke('environments', 'remove', payload);
                    },
                    update: function(req) {
                        return invoke('environments', 'update', req || {});
                    }
                },
                prepareLaunch: function(req) {
                    return desktopBridge.environments.prepareLaunch(req);
                },
                launchEncrypted: function(req) {
                    return desktopBridge.environments.launchEncrypted(req);
                },

                platformStatus: function() {
                    return platformObj.getStatus();
                },
                startPlatformTask: function(payload) {
                    return invoke('platform', 'startTask', payload || {});
                },
                pollPlatformTask: function(payload) {
                    return invoke('platform', 'pollTask', payload || {});
                },
                cancelPlatformTask: function(payload) {
                    return invoke('platform', 'cancelTask', payload || {});
                },

                tasks: {
                    execute: function(req) {
                        return invoke('tasks', 'execute', req || {});
                    },
                    query: function(req) {
                        return invoke('tasks', 'query', req || {});
                    },
                    cancel: function(req) {
                        return invoke('tasks', 'cancel', req || {});
                    }
                },
                executeTask: function(payload) {
                    return desktopBridge.tasks.execute(payload);
                },
                queryTask: function(payload) {
                    return desktopBridge.tasks.query(payload);
                },
                cancelTask: function(payload) {
                    return desktopBridge.tasks.cancel(payload);
                },

                session: {
                    observe: function(payload) { return invoke('session', 'observe', payload || {}); },
                    read: function(payload) { return invoke('session', 'read', payload || {}); },
                    capture: function(payload) { return invoke('session', 'capture', payload || {}); },
                    close: function(payload) { return invoke('session', 'close', payload || {}); }
                },
                observeSession: function(payload) {
                    return invoke('session', 'observe', payload || {});
                },
                readSession: function(payload) {
                    return invoke('session', 'read', payload || {});
                },
                captureSession: function(payload) {
                    return invoke('session', 'capture', payload || {});
                },
                closeSession: function(payload) {
                    return invoke('session', 'close', payload || {});
                },

                events: {
                    on: function(eventName, callback) {
                        return addListener(eventName, callback);
                    },
                    once: function(eventName, callback) {
                        if (typeof callback !== 'function') return function() {};
                        var unsub = addListener(eventName, function(data) {
                            unsub();
                            callback(data);
                        });
                        return unsub;
                    }
                },
                onTabsChanged: function(callback) {
                    return desktopBridge.events.on('tabs:changed', callback);
                },
                onTaskCompleted: function(callback) {
                    return desktopBridge.events.on('tasks:completed', callback);
                },
                onUpdateChanged: function(callback) {
                    return desktopBridge.events.on('updates:changed', callback);
                },
                onAuthSaved: function(callback) {
                    return desktopBridge.events.on('authorization:saved', callback);
                }
            };

            window.desktopBridge = desktopBridge;
            console.log('[MobileElectron] Desktop bridge injected successfully (protocolVersion: 1, platform: ' + platform + ')');
        })(typeof window !== 'undefined' ? window : this);
        """
    }
}
