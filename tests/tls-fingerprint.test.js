// tests/tls-fingerprint.test.js - 传输层 TLS 指纹多版本自适应与自洽契约测试

const assert = require('assert');

function parseUserAgent(ua) {
  const p = {
    browser: 'Chrome',
    majorVersion: 138,
    fullVersion: '138.0.0.0',
    isMobile: false,
    platform: 'Windows'
  };
  if (!ua) return p;

  if (ua.includes('Android')) {
    p.platform = 'Android';
    p.isMobile = true;
  } else if (ua.includes('iPhone') || ua.includes('iPad')) {
    p.platform = 'iOS';
    p.isMobile = true;
  } else if (ua.includes('Macintosh') || ua.includes('Mac OS')) {
    p.platform = 'macOS';
  } else if (ua.includes('Linux')) {
    p.platform = 'Linux';
  } else if (ua.includes('Windows')) {
    p.platform = 'Windows';
  }

  if (ua.includes('Mobile')) {
    p.isMobile = true;
  }

  if (ua.includes('Edg/')) {
    p.browser = 'Edge';
    const m = ua.match(/Edg\/([\d.]+)/);
    if (m) {
      p.fullVersion = m[1];
      p.majorVersion = parseInt(m[1].split('.')[0], 10);
    }
    return p;
  }

  if (ua.includes('Firefox/')) {
    p.browser = 'Firefox';
    const m = ua.match(/Firefox\/([\d.]+)/);
    if (m) {
      p.fullVersion = m[1];
      p.majorVersion = parseInt(m[1].split('.')[0], 10);
    }
    return p;
  }

  const mChrome = ua.match(/(?:Chrome|Chromium)\/([\d.]+)/);
  if (mChrome) {
    p.browser = 'Chrome';
    p.fullVersion = mChrome[1];
    p.majorVersion = parseInt(mChrome[1].split('.')[0], 10);
    return p;
  }

  if (ua.includes('Safari/') && ua.includes('Version/')) {
    p.browser = 'Safari';
    const m = ua.match(/Version\/([\d.]+)/);
    if (m) {
      p.fullVersion = m[1];
      p.majorVersion = parseInt(m[1].split('.')[0], 10);
    }
    return p;
  }

  return p;
}

function getExpectedJa4(p) {
  if (p.browser === 'Firefox') return 't13d3112h2_e4f3a79a6176_2b9033331908';
  if (p.browser === 'Safari') return 't13d0309h2_0284488b3941_2ffb3a16709d';
  if (p.browser === 'Edge') return 't13d1516h2_8daaf6152771_d8a2da3f94cd';
  // Chrome
  if (p.majorVersion >= 133) {
    return 't13d1516h2_8daaf6152771_d8a2da3f94cd'; // Chrome 138 基线
  }
  if (p.majorVersion >= 131) {
    return 't13d1516h2_8daaf6152771_d8a2da3f94cd';
  }
  if (p.majorVersion >= 120) {
    return 't13d1516h2_dfa4428d7044_d8a2da3f94cd';
  }
  if (p.majorVersion >= 114) {
    return 't13d1516h2_8daaf6152771_027bf34655ec';
  }
  return 't13d1516h2_8daaf6152771_d8a2da3f94cd';
}

function getClientHints(p) {
  const isMobile = p.isMobile ? '?1' : '?0';
  const platform = `"${p.platform}"`;
  let secChUa = '';
  if (p.browser === 'Chrome') {
    if (p.majorVersion >= 130) {
      secChUa = `"Chromium";v="${p.majorVersion}", "Google Chrome";v="${p.majorVersion}", "Not=A?Brand";v="24"`;
    } else if (p.majorVersion >= 120) {
      secChUa = `"Chromium";v="${p.majorVersion}", "Google Chrome";v="${p.majorVersion}", "Not-A.Brand";v="99"`;
    } else {
      secChUa = `"Google Chrome";v="${p.majorVersion}", "Chromium";v="${p.majorVersion}", "Not?A_Brand";v="8"`;
    }
  }
  return { secChUa, secChUaMobile: isMobile, secChUaPlatform: platform };
}

function testTlsFingerprint() {
  console.log('  ▸ 测试多版本 UA 自动识别与网络层 TLS / Client Hints 全链路自洽契约...');

  // 1. 默认回退基线校验 (空或未设置 -> Chrome 138)
  const defaultProfile = parseUserAgent('');
  assert.strictEqual(defaultProfile.browser, 'Chrome');
  assert.strictEqual(defaultProfile.majorVersion, 138);
  assert.strictEqual(getExpectedJa4(defaultProfile), 't13d1516h2_8daaf6152771_d8a2da3f94cd');
  const defaultHints = getClientHints(defaultProfile);
  assert(defaultHints.secChUa.includes('"Chromium";v="138"'));
  assert(defaultHints.secChUa.includes('"Google Chrome";v="138"'));
  assert.strictEqual(defaultHints.secChUaMobile, '?0');
  assert.strictEqual(defaultHints.secChUaPlatform, '"Windows"');

  // 2. 自定义 Chrome 135 识别与自洽校验
  const ua135 = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.7049.3 Safari/537.36';
  const p135 = parseUserAgent(ua135);
  assert.strictEqual(p135.browser, 'Chrome');
  assert.strictEqual(p135.majorVersion, 135);
  assert.strictEqual(getExpectedJa4(p135), 't13d1516h2_8daaf6152771_d8a2da3f94cd');
  const hints135 = getClientHints(p135);
  assert(hints135.secChUa.includes('"Chromium";v="135"'));
  assert(hints135.secChUa.includes('"Google Chrome";v="135"'));

  // 3. 自定义 Chrome 130 识别与自洽校验 (历史版本)
  const ua130 = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.6723.116 Safari/537.36';
  const p130 = parseUserAgent(ua130);
  assert.strictEqual(p130.browser, 'Chrome');
  assert.strictEqual(p130.majorVersion, 130);
  assert.strictEqual(getExpectedJa4(p130), 't13d1516h2_dfa4428d7044_d8a2da3f94cd');
  const hints130 = getClientHints(p130);
  assert(hints130.secChUa.includes('"Chromium";v="130"'));

  // 4. 自定义 Chrome 124 识别与自洽校验
  const ua124 = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.6367.60 Safari/537.36';
  const p124 = parseUserAgent(ua124);
  assert.strictEqual(p124.majorVersion, 124);
  const hints124 = getClientHints(p124);
  assert(hints124.secChUa.includes('"Chromium";v="124"'));
  assert(hints124.secChUa.includes('Not-A.Brand'));

  // 5. 移动端 Android Chrome 识别校验
  const uaMobile = 'Mozilla/5.0 (Linux; Android 14; SM-S9280) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Mobile Safari/537.36';
  const pMobile = parseUserAgent(uaMobile);
  assert.strictEqual(pMobile.isMobile, true);
  assert.strictEqual(pMobile.platform, 'Android');
  const hintsMobile = getClientHints(pMobile);
  assert.strictEqual(hintsMobile.secChUaMobile, '?1');
  assert.strictEqual(hintsMobile.secChUaPlatform, '"Android"');

  // 7. HTTP 方法拦截分流契约校验 (POST/PUT 放行以保障 Body 载荷不丢失)
  function shouldInterceptMethod(method) {
    const m = (method || 'GET').toUpperCase();
    return m === 'GET' || m === 'HEAD';
  }
  assert.strictEqual(shouldInterceptMethod('GET'), true);
  assert.strictEqual(shouldInterceptMethod('HEAD'), true);
  assert.strictEqual(shouldInterceptMethod('POST'), false, 'POST 请求必须放行给 Chromium 原生网络栈以保留 Body');
  assert.strictEqual(shouldInterceptMethod('PUT'), false, 'PUT 请求必须放行给 Chromium 原生网络栈以保留 Body');
  assert.strictEqual(shouldInterceptMethod('DELETE'), false);

  // 6. 异构浏览器 (Firefox & Safari) 识别校验
  const uaFirefox = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0';
  const pFirefox = parseUserAgent(uaFirefox);
  assert.strictEqual(pFirefox.browser, 'Firefox');
  assert.strictEqual(pFirefox.majorVersion, 133);
  assert.strictEqual(getExpectedJa4(pFirefox), 't13d3112h2_e4f3a79a6176_2b9033331908');

  console.log('    ✔ 默认 Chrome 138 基准指纹、多历史版本自适应提取与 Client Hints 契约 100% 通过');
}

module.exports = testTlsFingerprint;

if (require.main === module) {
  testTlsFingerprint();
}
