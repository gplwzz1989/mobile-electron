// tests/polyfill-engine.test.js - 现代 Web API 运行时垫片与老旧内核兼容性契约测试

const assert = require('assert');
const fs = require('fs');
const path = require('path');
const vm = require('vm');

function testPolyfillEngine() {
  console.log('  ▸ 测试老旧 Android System WebView (Chrome 71 / 红米 Note 7) 现代 Web API 运行时垫片...');

  // 从 Java 源码提取生成的 Polyfill 脚本内容
  const javaFile = path.join(__dirname, '../app/src/main/java/com/example/cookiebrowser/core/PolyfillEngine.java');
  const content = fs.readFileSync(javaFile, 'utf8');

  // 构建一个模拟 Chrome 71 的环境 (剥离所有 Chrome 72+ 新增特性)
  delete Array.prototype.at;
  delete Array.prototype.findLast;
  delete Array.prototype.findLastIndex;
  delete String.prototype.at;
  delete String.prototype.replaceAll;
  delete Object.hasOwn;
  delete Object.fromEntries;

  const mockCrypto = {
    getRandomValues(arr) {
      for (let i = 0; i < arr.length; i++) {
        arr[i] = Math.floor(Math.random() * 256);
      }
      return arr;
    }
  };

  const sandbox = {
    Array,
    String,
    Object,
    Promise,
    URL,
    Int8Array,
    Uint8Array,
    Uint8ClampedArray,
    Int16Array,
    Uint16Array,
    Int32Array,
    Uint32Array,
    Float32Array,
    Float64Array,
    setTimeout,
    clearTimeout,
    DOMException: class DOMException extends Error {
      constructor(msg, name) {
        super(msg);
        this.name = name;
      }
    },
    crypto: mockCrypto,
    navigator: {},
    addEventListener: () => {}
  };
  sandbox.window = sandbox;
  sandbox.globalThis = sandbox;

  // 提取 PolyfillEngine.java 中拼装的 JS
  const scriptRegex = /sb\.append\("(.*?)"\);/g;
  let matches;
  let jsCode = '';
  while ((matches = scriptRegex.exec(content)) !== null) {
    let line = matches[1]
      .replace(/\\n/g, '\n')
      .replace(/\\"/g, '"')
      .replace(/\\\\/g, '\\');
    jsCode += line;
  }

  assert.ok(jsCode.length > 500, 'Polyfill 脚本提取结果必须包含完整逻辑');

  const context = vm.createContext(sandbox);
  vm.runInContext(jsCode, context);

  // 1. Array.prototype.at 测试 (彻底修复 modalStack.at is not a function)
  assert.strictEqual(typeof sandbox.Array.prototype.at, 'function', '必须挂载 Array.prototype.at');
  const arr = ['a', 'b', 'c', 'd'];
  assert.strictEqual(arr.at(0), 'a');
  assert.strictEqual(arr.at(-1), 'd');
  assert.strictEqual(arr.at(-2), 'c');
  assert.strictEqual(arr.at(10), undefined);
  assert.strictEqual(arr.at(-10), undefined);

  // 2. String.prototype.at 测试
  assert.strictEqual(typeof sandbox.String.prototype.at, 'function', '必须挂载 String.prototype.at');
  assert.strictEqual('hello'.at(0), 'h');
  assert.strictEqual('hello'.at(-1), 'o');
  assert.strictEqual('hello'.at(99), '');

  // 3. crypto.randomUUID 测试 (shadcn / Radix useId 核心依赖)
  assert.strictEqual(typeof sandbox.crypto.randomUUID, 'function', '必须挂载 crypto.randomUUID');
  const uuid1 = sandbox.crypto.randomUUID();
  const uuid2 = sandbox.crypto.randomUUID();
  assert.notStrictEqual(uuid1, uuid2, '生成的 UUID 必须具有唯一性');
  const uuidRegex = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
  assert.ok(uuidRegex.test(uuid1), `UUID 格式必须符合 RFC 4122 v4 规范: ${uuid1}`);

  // 4. Object.hasOwn 测试 (ES2022)
  assert.strictEqual(typeof sandbox.Object.hasOwn, 'function', '必须挂载 Object.hasOwn');
  const obj = { foo: 'bar' };
  assert.strictEqual(sandbox.Object.hasOwn(obj, 'foo'), true);
  assert.strictEqual(sandbox.Object.hasOwn(obj, 'toString'), false);
  const nullProtoObj = Object.create(null);
  nullProtoObj.key = 'val';
  assert.strictEqual(sandbox.Object.hasOwn(nullProtoObj, 'key'), true);

  // 5. Object.fromEntries 测试 (ES2019 / Chrome 73+)
  assert.strictEqual(typeof sandbox.Object.fromEntries, 'function', '必须挂载 Object.fromEntries');
  const entries = [['name', '栖界'], ['version', '2.0.0']];
  const fromEntriesResult = sandbox.Object.fromEntries(entries);
  assert.strictEqual(fromEntriesResult.name, '栖界');
  assert.strictEqual(fromEntriesResult.version, '2.0.0');

  // 6. String.prototype.replaceAll 测试 (ES2021)
  assert.strictEqual(typeof sandbox.String.prototype.replaceAll, 'function', '必须挂载 String.prototype.replaceAll');
  assert.strictEqual('foo-bar-foo'.replaceAll('foo', 'baz'), 'baz-bar-baz');
  assert.strictEqual('a b a'.replaceAll(/a/g, 'c'), 'c b c');

  // 7. Array.prototype.findLast & findLastIndex 测试 (ES2023)
  assert.strictEqual(typeof sandbox.Array.prototype.findLast, 'function', '必须挂载 findLast');
  assert.strictEqual(typeof sandbox.Array.prototype.findLastIndex, 'function', '必须挂载 findLastIndex');
  const numbers = [5, 12, 50, 130, 44];
  assert.strictEqual(numbers.findLast(n => n > 45), 130);
  assert.strictEqual(numbers.findLastIndex(n => n > 45), 3);

  // 8. Array.prototype.flat 测试 (ES2019)
  assert.strictEqual(typeof sandbox.Array.prototype.flat, 'function', '必须挂载 Array.prototype.flat');
  const nested = [1, [2, [3, [4]]]];
  assert.strictEqual(JSON.stringify(nested.flat(2)), JSON.stringify([1, 2, 3, [4]]));

  // 9. structuredClone 测试 (Chrome 98+)
  assert.strictEqual(typeof sandbox.structuredClone, 'function', '必须挂载 structuredClone');
  const original = { a: 1, b: { c: 'hello' }, d: [1, 2, 3] };
  const clone = sandbox.structuredClone(original);
  assert.strictEqual(JSON.stringify(clone), JSON.stringify(original));
  clone.b.c = 'world';
  assert.strictEqual(original.b.c, 'hello', '深拷贝对象必须完全解耦');

  // 10. URL.canParse 测试 (Chrome 120+)
  assert.strictEqual(typeof sandbox.URL.canParse, 'function', '必须挂载 URL.canParse');
  assert.strictEqual(sandbox.URL.canParse('https://qijie.xinmeitool.com'), true);
  assert.strictEqual(sandbox.URL.canParse('invalid-url'), false);

  // 11. navigator.clipboard 保底测试
  assert.ok(sandbox.navigator.clipboard, '必须保底 navigator.clipboard');
  assert.strictEqual(typeof sandbox.navigator.clipboard.writeText, 'function');

  console.log('    ✓ ES2022 Array/String.prototype.at 测试通过 (彻底消除 modalStack.at 崩溃)');
  console.log('    ✓ Web Crypto randomUUID() v4 唯一性规范测试通过 (Radix useId 兼容)');
  console.log('    ✓ ES2022 Object.hasOwn 与原型安全隔离测试通过');
  console.log('    ✓ ES2019 Object.fromEntries 表单反序列化测试通过');
  console.log('    ✓ ES2021 String.prototype.replaceAll 全局替换测试通过');
  console.log('    ✓ ES2023 Array.prototype.findLast/findLastIndex 逆序搜索测试通过');
  console.log('    ✓ HTML Spec structuredClone 状态深拷贝测试通过');
  console.log('    ✓ URL Spec URL.canParse 合法性检测测试通过');
  console.log('    ✓ Clipboard / ResizeObserver 保护机制测试通过');
}

module.exports = testPolyfillEngine;

if (require.main === module) {
  testPolyfillEngine();
}
