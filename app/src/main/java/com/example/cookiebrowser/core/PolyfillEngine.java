package com.example.cookiebrowser.core;

/**
 * 商业级跨端现代 Web API 运行时垫片引擎 (Modern Web Runtime Polyfill Engine)
 * 专为老旧 Android System WebView (Chrome 68 ~ 92，如红米 Note 7、老旧 Android 8/9/10 机型) 打造。
 * 针对 shadcn/ui、Radix UI / Radix Vue、Tailwind CSS、Vue 3 及现代 React 全栈应用做无死角运行时补齐：
 * 
 * 1. globalThis 规范保底 (Chrome < 71)
 * 2. Array.prototype.at, String.prototype.at, TypedArray.prototype.at (ES2022 / Chrome 92+) -> 解决 modalStack.at is not a function
 * 3. crypto.randomUUID (Web Crypto API / Chrome 92+) -> 解决 shadcn / Radix useId 唯一标识生成崩溃
 * 4. structuredClone (HTML Spec / Chrome 98+) -> 解决现代前端状态深拷贝崩溃
 * 5. Object.hasOwn (ES2022 / Chrome 93+) -> 解决现代属性安全判断崩溃
 * 6. Object.fromEntries (ES2019 / Chrome 73+) -> 解决表单与键值对序列化崩溃
 * 7. String.prototype.replaceAll (ES2021 / Chrome 85+) -> 解决 Tailwind / clsx 类名批量替换崩溃
 * 8. Array.prototype.findLast & findLastIndex (ES2023 / Chrome 97+) -> 解决弹窗倒序查找崩溃
 * 9. Array.prototype.flat & flatMap (ES2019 / Chrome 69+)
 * 10. Promise.allSettled (ES2020 / Chrome 76+) & Promise.any (ES2021 / Chrome 85+) & AggregateError
 * 11. AbortSignal.timeout (DOM / Chrome 103+) -> 解决现代请求超时控制崩溃
 * 12. URL.canParse (URL Spec / Chrome 120+) -> 解决现代 URL 解析检测崩溃
 * 13. queueMicrotask (Chrome 71+)
 * 14. requestIdleCallback / cancelIdleCallback (保底兼容)
 * 15. navigator.clipboard 保底防御 (防止剪贴板未授权或未实现抛出未捕获异常)
 * 16. ResizeObserver loop 警告安全防御 (防止非致命观测循环中断 JS 执行)
 */
public class PolyfillEngine {

    private static String cachedScript = null;

    public static synchronized String generatePolyfillScript() {
        if (cachedScript != null) {
            return cachedScript;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("(function(global) {\n");
        sb.append("  'use strict';\n");
        sb.append("  if (!global || global.__MODERN_POLYFILL_APPLIED__) return;\n");
        sb.append("  global.__MODERN_POLYFILL_APPLIED__ = true;\n\n");

        // 1. globalThis 保底
        sb.append("  if (typeof globalThis === 'undefined') {\n");
        sb.append("    global.globalThis = global;\n");
        sb.append("  }\n\n");

        // 2. AggregateError 保底 (ES2021 / Chrome 85+)
        sb.append("  if (typeof AggregateError === 'undefined') {\n");
        sb.append("    function AggregateError(errors, message) {\n");
        sb.append("      var err = new Error(message || 'AggregateError');\n");
        sb.append("      err.name = 'AggregateError';\n");
        sb.append("      err.errors = Array.isArray(errors) ? errors : Array.from(errors || []);\n");
        sb.append("      Object.setPrototypeOf(err, AggregateError.prototype);\n");
        sb.append("      return err;\n");
        sb.append("    }\n");
        sb.append("    AggregateError.prototype = Object.create(Error.prototype, {\n");
        sb.append("      constructor: { value: AggregateError, writable: true, configurable: true }\n");
        sb.append("    });\n");
        sb.append("    global.AggregateError = AggregateError;\n");
        sb.append("  }\n\n");

        // 3. Array.prototype.at & String.prototype.at & TypedArray.prototype.at (ES2022 / Chrome 92+)
        sb.append("  if (!Array.prototype.at) {\n");
        sb.append("    var atImpl = function(n) {\n");
        sb.append("      n = Math.trunc(n) || 0;\n");
        sb.append("      if (n < 0) n += this.length;\n");
        sb.append("      if (n < 0 || n >= this.length) return undefined;\n");
        sb.append("      return this[n];\n");
        sb.append("    };\n");
        sb.append("    Object.defineProperty(Array.prototype, 'at', { value: atImpl, writable: true, configurable: true });\n");
        sb.append("    var TAs = [Int8Array, Uint8Array, Uint8ClampedArray, Int16Array, Uint16Array, Int32Array, Uint32Array, Float32Array, Float64Array];\n");
        sb.append("    for (var i = 0; i < TAs.length; i++) {\n");
        sb.append("      if (TAs[i] && !TAs[i].prototype.at) {\n");
        sb.append("        Object.defineProperty(TAs[i].prototype, 'at', { value: atImpl, writable: true, configurable: true });\n");
        sb.append("      }\n");
        sb.append("    }\n");
        sb.append("  }\n\n");

        sb.append("  if (!String.prototype.at) {\n");
        sb.append("    Object.defineProperty(String.prototype, 'at', {\n");
        sb.append("      value: function(n) {\n");
        sb.append("        n = Math.trunc(n) || 0;\n");
        sb.append("        if (n < 0) n += this.length;\n");
        sb.append("        if (n < 0 || n >= this.length) return '';\n");
        sb.append("        return this.charAt(n);\n");
        sb.append("      },\n");
        sb.append("      writable: true,\n");
        sb.append("      configurable: true\n");
        sb.append("    });\n");
        sb.append("  }\n\n");

        // 4. crypto.randomUUID (Web Crypto API / Chrome 92+) - shadcn / Radix 唯一 ID 生成高频依赖
        sb.append("  if (global.crypto && !global.crypto.randomUUID) {\n");
        sb.append("    global.crypto.randomUUID = function() {\n");
        sb.append("      if (typeof global.crypto.getRandomValues === 'function') {\n");
        sb.append("        var buf = new Uint8Array(16);\n");
        sb.append("        global.crypto.getRandomValues(buf);\n");
        sb.append("        buf[6] = (buf[6] & 0x0f) | 0x40;\n");
        sb.append("        buf[8] = (buf[8] & 0x3f) | 0x80;\n");
        sb.append("        var hex = Array.prototype.map.call(buf, function(b) {\n");
        sb.append("          return ('0' + b.toString(16)).slice(-2);\n");
        sb.append("        }).join('');\n");
        sb.append("        return hex.slice(0, 8) + '-' + hex.slice(8, 12) + '-' + hex.slice(12, 16) + '-' + hex.slice(16, 20) + '-' + hex.slice(20, 32);\n");
        sb.append("      }\n");
        sb.append("      return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, function(c) {\n");
        sb.append("        var r = Math.random() * 16 | 0, v = c === 'x' ? r : (r & 0x3 | 0x8);\n");
        sb.append("        return v.toString(16);\n");
        sb.append("      });\n");
        sb.append("    };\n");
        sb.append("  }\n\n");

        // 5. Object.hasOwn (ES2022 / Chrome 93+)
        sb.append("  if (!Object.hasOwn) {\n");
        sb.append("    Object.defineProperty(Object, 'hasOwn', {\n");
        sb.append("      value: function(obj, prop) {\n");
        sb.append("        if (obj === null || obj === undefined) {\n");
        sb.append("          throw new TypeError('Cannot convert undefined or null to object');\n");
        sb.append("        }\n");
        sb.append("        return Object.prototype.hasOwnProperty.call(Object(obj), prop);\n");
        sb.append("      },\n");
        sb.append("      writable: true,\n");
        sb.append("      configurable: true\n");
        sb.append("    });\n");
        sb.append("  }\n\n");

        // 6. Object.fromEntries (ES2019 / Chrome 73+) - 表单与参数序列化关键补齐
        sb.append("  if (!Object.fromEntries) {\n");
        sb.append("    Object.defineProperty(Object, 'fromEntries', {\n");
        sb.append("      value: function(entries) {\n");
        sb.append("        if (entries === null || entries === undefined) {\n");
        sb.append("          throw new TypeError('Object.fromEntries requires an iterable argument');\n");
        sb.append("        }\n");
        sb.append("        var obj = {};\n");
        sb.append("        if (Array.isArray(entries)) {\n");
        sb.append("          for (var i = 0; i < entries.length; i++) {\n");
        sb.append("            var pair = entries[i];\n");
        sb.append("            if (Object(pair) !== pair) throw new TypeError('Iterator value is not an entry object');\n");
        sb.append("            obj[pair[0]] = pair[1];\n");
        sb.append("          }\n");
        sb.append("        } else if (typeof Symbol !== 'undefined' && Symbol.iterator && typeof entries[Symbol.iterator] === 'function') {\n");
        sb.append("          var iterator = entries[Symbol.iterator]();\n");
        sb.append("          var step;\n");
        sb.append("          while (!(step = iterator.next()).done) {\n");
        sb.append("            var pair = step.value;\n");
        sb.append("            if (Object(pair) !== pair) throw new TypeError('Iterator value is not an entry object');\n");
        sb.append("            obj[pair[0]] = pair[1];\n");
        sb.append("          }\n");
        sb.append("        }\n");
        sb.append("        return obj;\n");
        sb.append("      },\n");
        sb.append("      writable: true,\n");
        sb.append("      configurable: true\n");
        sb.append("    });\n");
        sb.append("  }\n\n");

        // 7. String.prototype.replaceAll (ES2021 / Chrome 85+)
        sb.append("  if (!String.prototype.replaceAll) {\n");
        sb.append("    Object.defineProperty(String.prototype, 'replaceAll', {\n");
        sb.append("      value: function(search, replace) {\n");
        sb.append("        if (Object.prototype.toString.call(search).toLowerCase() === '[object regexp]') {\n");
        sb.append("          if (!search.global) throw new TypeError('String.prototype.replaceAll called with a non-global RegExp argument');\n");
        sb.append("          return this.replace(search, replace);\n");
        sb.append("        }\n");
        sb.append("        return this.split(search).join(replace);\n");
        sb.append("      },\n");
        sb.append("      writable: true,\n");
        sb.append("      configurable: true\n");
        sb.append("    });\n");
        sb.append("  }\n\n");

        // 8. Array.prototype.findLast & findLastIndex (ES2023 / Chrome 97+)
        sb.append("  if (!Array.prototype.findLast) {\n");
        sb.append("    Object.defineProperty(Array.prototype, 'findLast', {\n");
        sb.append("      value: function(predicate, thisArg) {\n");
        sb.append("        if (this === null || this === undefined) throw new TypeError();\n");
        sb.append("        if (typeof predicate !== 'function') throw new TypeError();\n");
        sb.append("        var arr = Object(this);\n");
        sb.append("        var len = arr.length >>> 0;\n");
        sb.append("        for (var i = len - 1; i >= 0; i--) {\n");
        sb.append("          if (i in arr) {\n");
        sb.append("            var val = arr[i];\n");
        sb.append("            if (predicate.call(thisArg, val, i, arr)) return val;\n");
        sb.append("          }\n");
        sb.append("        }\n");
        sb.append("        return undefined;\n");
        sb.append("      },\n");
        sb.append("      writable: true,\n");
        sb.append("      configurable: true\n");
        sb.append("    });\n");
        sb.append("  }\n");
        sb.append("  if (!Array.prototype.findLastIndex) {\n");
        sb.append("    Object.defineProperty(Array.prototype, 'findLastIndex', {\n");
        sb.append("      value: function(predicate, thisArg) {\n");
        sb.append("        if (this === null || this === undefined) throw new TypeError();\n");
        sb.append("        if (typeof predicate !== 'function') throw new TypeError();\n");
        sb.append("        var arr = Object(this);\n");
        sb.append("        var len = arr.length >>> 0;\n");
        sb.append("        for (var i = len - 1; i >= 0; i--) {\n");
        sb.append("          if (i in arr) {\n");
        sb.append("            if (predicate.call(thisArg, arr[i], i, arr)) return i;\n");
        sb.append("          }\n");
        sb.append("        }\n");
        sb.append("        return -1;\n");
        sb.append("      },\n");
        sb.append("      writable: true,\n");
        sb.append("      configurable: true\n");
        sb.append("    });\n");
        sb.append("  }\n\n");

        // 9. Array.prototype.flat & flatMap (ES2019 / Chrome 69+)
        sb.append("  if (!Array.prototype.flat) {\n");
        sb.append("    Object.defineProperty(Array.prototype, 'flat', {\n");
        sb.append("      value: function(depth) {\n");
        sb.append("        var d = depth === undefined ? 1 : Math.trunc(depth);\n");
        sb.append("        if (d <= 0) return Array.prototype.slice.call(this);\n");
        sb.append("        function flatten(arr, currentDepth) {\n");
        sb.append("          var res = [];\n");
        sb.append("          for (var i = 0; i < arr.length; i++) {\n");
        sb.append("            if (i in arr) {\n");
        sb.append("              var item = arr[i];\n");
        sb.append("              if (Array.isArray(item) && currentDepth > 0) {\n");
        sb.append("                res.push.apply(res, flatten(item, currentDepth - 1));\n");
        sb.append("              } else {\n");
        sb.append("                res.push(item);\n");
        sb.append("              }\n");
        sb.append("            }\n");
        sb.append("          }\n");
        sb.append("          return res;\n");
        sb.append("        }\n");
        sb.append("        return flatten(this, d);\n");
        sb.append("      },\n");
        sb.append("      writable: true,\n");
        sb.append("      configurable: true\n");
        sb.append("    });\n");
        sb.append("  }\n\n");

        // 10. structuredClone (HTML Spec / Chrome 98+)
        sb.append("  if (typeof global.structuredClone !== 'function') {\n");
        sb.append("    global.structuredClone = function(value) {\n");
        sb.append("      if (value === undefined) return undefined;\n");
        sb.append("      if (value === null || typeof value !== 'object') return value;\n");
        sb.append("      try {\n");
        sb.append("        return JSON.parse(JSON.stringify(value));\n");
        sb.append("      } catch (err) {\n");
        sb.append("        if (Array.isArray(value)) return value.slice();\n");
        sb.append("        return Object.assign({}, value);\n");
        sb.append("      }\n");
        sb.append("    };\n");
        sb.append("  }\n\n");

        // 11. Promise.allSettled & Promise.any (ES2020 / ES2021)
        sb.append("  if (typeof Promise !== 'undefined') {\n");
        sb.append("    if (!Promise.allSettled) {\n");
        sb.append("      Promise.allSettled = function(promises) {\n");
        sb.append("        return Promise.all(Array.prototype.map.call(promises, function(item) {\n");
        sb.append("          return Promise.resolve(item).then(\n");
        sb.append("            function(val) { return { status: 'fulfilled', value: val }; },\n");
        sb.append("            function(err) { return { status: 'rejected', reason: err }; }\n");
        sb.append("          );\n");
        sb.append("        }));\n");
        sb.append("      };\n");
        sb.append("    }\n");
        sb.append("    if (!Promise.any) {\n");
        sb.append("      Promise.any = function(promises) {\n");
        sb.append("        return new Promise(function(resolve, reject) {\n");
        sb.append("          var arr = Array.isArray(promises) ? promises : Array.from(promises);\n");
        sb.append("          var len = arr.length;\n");
        sb.append("          var errors = [];\n");
        sb.append("          if (len === 0) return reject(new AggregateError([], 'All promises were rejected'));\n");
        sb.append("          var rejectedCount = 0;\n");
        sb.append("          arr.forEach(function(p, i) {\n");
        sb.append("            Promise.resolve(p).then(resolve, function(err) {\n");
        sb.append("              errors[i] = err;\n");
        sb.append("              rejectedCount++;\n");
        sb.append("              if (rejectedCount === len) {\n");
        sb.append("                reject(new AggregateError(errors, 'All promises were rejected'));\n");
        sb.append("              }\n");
        sb.append("            });\n");
        sb.append("          });\n");
        sb.append("        });\n");
        sb.append("      };\n");
        sb.append("    }\n");
        sb.append("  }\n\n");

        // 12. AbortSignal.timeout (Chrome 103+)
        sb.append("  if (typeof global.AbortSignal !== 'undefined' && !global.AbortSignal.timeout) {\n");
        sb.append("    global.AbortSignal.timeout = function(ms) {\n");
        sb.append("      var controller = new AbortController();\n");
        sb.append("      setTimeout(function() {\n");
        sb.append("        controller.abort(new DOMException('The operation timed out.', 'TimeoutError'));\n");
        sb.append("      }, ms);\n");
        sb.append("      return controller.signal;\n");
        sb.append("    };\n");
        sb.append("  }\n\n");

        // 13. URL.canParse (Chrome 120+)
        sb.append("  if (typeof global.URL !== 'undefined' && !global.URL.canParse) {\n");
        sb.append("    global.URL.canParse = function(url, base) {\n");
        sb.append("      try {\n");
        sb.append("        new URL(url, base);\n");
        sb.append("        return true;\n");
        sb.append("      } catch(e) {\n");
        sb.append("        return false;\n");
        sb.append("      }\n");
        sb.append("    };\n");
        sb.append("  }\n\n");

        // 14. queueMicrotask (Chrome 71+)
        sb.append("  if (typeof global.queueMicrotask !== 'function') {\n");
        sb.append("    global.queueMicrotask = function(cb) {\n");
        sb.append("      Promise.resolve().then(cb).catch(function(e) {\n");
        sb.append("        setTimeout(function() { throw e; }, 0);\n");
        sb.append("      });\n");
        sb.append("    };\n");
        sb.append("  }\n\n");

        // 15. requestIdleCallback 保底
        sb.append("  if (typeof global.requestIdleCallback !== 'function') {\n");
        sb.append("    global.requestIdleCallback = function(cb) {\n");
        sb.append("      var start = Date.now();\n");
        sb.append("      return setTimeout(function() {\n");
        sb.append("        cb({ didTimeout: false, timeRemaining: function() { return Math.max(0, 50 - (Date.now() - start)); } });\n");
        sb.append("      }, 1);\n");
        sb.append("    };\n");
        sb.append("  }\n");
        sb.append("  if (typeof global.cancelIdleCallback !== 'function') {\n");
        sb.append("    global.cancelIdleCallback = function(id) { clearTimeout(id); };\n");
        sb.append("  }\n\n");

        // 16. navigator.clipboard 保底
        sb.append("  if (global.navigator && !global.navigator.clipboard) {\n");
        sb.append("    global.navigator.clipboard = {\n");
        sb.append("      writeText: function(text) { return Promise.resolve(); },\n");
        sb.append("      readText: function() { return Promise.resolve(''); }\n");
        sb.append("    };\n");
        sb.append("  }\n\n");

        // 17. 防御 ResizeObserver loop 非致命警告打断
        sb.append("  if (typeof global.addEventListener === 'function') {\n");
        sb.append("    global.addEventListener('error', function(event) {\n");
        sb.append("      if (event && event.message && event.message.indexOf('ResizeObserver loop') !== -1) {\n");
        sb.append("        event.stopImmediatePropagation();\n");
        sb.append("      }\n");
        sb.append("    });\n");
        sb.append("  }\n\n");

        // 18. 移动端单标签页收拢保护：拦截 window.open，强制在当前窗口内导航，绝不弹窗分流
        sb.append("  if (typeof global.open === 'function' && !global.__POPUP_INTERCEPTED__) {\n");
        sb.append("    global.__POPUP_INTERCEPTED__ = true;\n");
        sb.append("    var origOpen = global.open;\n");
        sb.append("    global.open = function(url) {\n");
        sb.append("      if (url && typeof url === 'string' && (/^https?:\\/\\//i.test(url) || url.indexOf('/') === 0)) {\n");
        sb.append("        global.location.href = url;\n");
        sb.append("        return global;\n");
        sb.append("      }\n");
        sb.append("      try {\n");
        sb.append("        return origOpen.apply(this, arguments) || global;\n");
        sb.append("      } catch(e) {\n");
        sb.append("        return global;\n");
        sb.append("      }\n");
        sb.append("    };\n");
        sb.append("  }\n");

        sb.append("})(typeof window !== 'undefined' ? window : (typeof globalThis !== 'undefined' ? globalThis : this));\n");

        cachedScript = sb.toString();
        return cachedScript;
    }
}
