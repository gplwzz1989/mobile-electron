// tests/encrypted-launch.test.js - 验证 desktop-launch-v1 加密启动信封与 Session Capture 采集信封规范

const assert = require('assert');
const crypto = require('crypto');
const { electron } = require('../sdk/dist/index.cjs');

async function testEncryptedLaunch() {
  console.log('  ▸ 测试 desktop-launch-v1 加密启动信封与 Session 凭据捕获规范...');

  // 1. 验证 Node.js 原生模拟 RSA-OAEP-SHA256 + AES-256-GCM 加密与解密闭环
  const { publicKey, privateKey } = crypto.generateKeyPairSync('rsa', {
    modulusLength: 2048,
    publicKeyEncoding: { type: 'spki', format: 'pem' },
    privateKeyEncoding: { type: 'pkcs8', format: 'pem' }
  });

  const scope = 'saas_account_1';
  const resourceId = 'env_shop_888';
  const nonce = crypto.randomBytes(32).toString('hex');
  const expiresAt = Date.now() + 60000;

  // 准备需要加密传输的 Profile / 指纹与登录信息
  const payloadToEncrypt = JSON.stringify({
    profileId: resourceId,
    targetUrl: 'https://creator.douyin.com',
    cookies: [
      { name: 'session_token', value: 'secret_abc_123', domain: '.douyin.com', path: '/' }
    ],
    fingerprint: {
      userAgent: 'Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro)',
      hardwareConcurrency: 8,
      deviceMemory: 8
    }
  });

  // AAD 规范对齐：{"format":"desktop-launch-v1","scope":"...","resourceId":"...","nonce":"...","expiresAt":...}
  const aadObj = {
    format: 'desktop-launch-v1',
    scope: scope,
    resourceId: resourceId,
    nonce: nonce,
    expiresAt: expiresAt
  };
  const aadBuffer = Buffer.from(JSON.stringify(aadObj), 'utf8');

  // 生成 AES-256 临时对称密钥和 12 字节 IV
  const aesKey = crypto.randomBytes(32);
  const iv = crypto.randomBytes(12);

  const cipher = crypto.createCipheriv('aes-256-gcm', aesKey, iv);
  cipher.setAAD(aadBuffer);
  let ciphertext = cipher.update(payloadToEncrypt, 'utf8');
  ciphertext = Buffer.concat([ciphertext, cipher.final()]);
  const tag = cipher.getAuthTag();

  // 使用移动端提供的 RSA 公钥包装 AES 对称密钥 (RSA-OAEP with SHA-256)
  const wrappedKey = crypto.publicEncrypt(
    {
      key: publicKey,
      padding: crypto.constants.RSA_PKCS1_OAEP_PADDING,
      oaepHash: 'sha256'
    },
    aesKey
  );

  const envelope = {
    format: 'desktop-launch-v1',
    scope: scope,
    resourceId: resourceId,
    nonce: nonce,
    expiresAt: expiresAt,
    wrappedKey: wrappedKey.toString('base64'),
    iv: iv.toString('base64'),
    tag: tag.toString('base64'),
    ciphertext: ciphertext.toString('base64')
  };

  // 验证在端侧/接收方解密
  const decryptedAesKey = crypto.privateDecrypt(
    {
      key: privateKey,
      padding: crypto.constants.RSA_PKCS1_OAEP_PADDING,
      oaepHash: 'sha256'
    },
    Buffer.from(envelope.wrappedKey, 'base64')
  );
  assert.strictEqual(decryptedAesKey.toString('hex'), aesKey.toString('hex'), 'RSA-OAEP 解密的对称密钥应完全一致');

  const decipher = crypto.createDecipheriv('aes-256-gcm', decryptedAesKey, Buffer.from(envelope.iv, 'base64'));
  decipher.setAAD(aadBuffer);
  decipher.setAuthTag(Buffer.from(envelope.tag, 'base64'));
  let decryptedPayload = decipher.update(Buffer.from(envelope.ciphertext, 'base64'), null, 'utf8');
  decryptedPayload += decipher.final('utf8');

  const parsedPayload = JSON.parse(decryptedPayload);
  assert.strictEqual(parsedPayload.profileId, resourceId, '解密出的 profileId 应与加密前一致');
  assert.strictEqual(parsedPayload.cookies[0].value, 'secret_abc_123', '解密出的 Cookie 应与加密前一致');

  // 2. 验证 Session Capture 加密封装契约 (captureSession)
  const serverKeyPair = crypto.generateKeyPairSync('rsa', {
    modulusLength: 2048,
    publicKeyEncoding: { type: 'spki', format: 'pem' },
    privateKeyEncoding: { type: 'pkcs8', format: 'pem' }
  });

  const sessionData = {
    profileId: resourceId,
    cookies: 'session_token=secret_abc_123; user_id=98765;',
    capturedAt: Date.now()
  };
  const sessionAesKey = crypto.randomBytes(32);
  const sessionIv = crypto.randomBytes(12);
  const sessionCipher = crypto.createCipheriv('aes-256-gcm', sessionAesKey, sessionIv);
  const sessionAad = Buffer.from('op_capture_1001', 'utf8');
  sessionCipher.setAAD(sessionAad);
  let sessionCiphertext = sessionCipher.update(JSON.stringify(sessionData), 'utf8');
  sessionCiphertext = Buffer.concat([sessionCiphertext, sessionCipher.final()]);
  const sessionTag = sessionCipher.getAuthTag();

  const sessionWrappedKey = crypto.publicEncrypt(
    {
      key: serverKeyPair.publicKey,
      padding: crypto.constants.RSA_PKCS1_OAEP_PADDING,
      oaepHash: 'sha256'
    },
    sessionAesKey
  );

  const captureEnvelope = {
    wrappedKey: sessionWrappedKey.toString('base64'),
    iv: sessionIv.toString('base64'),
    ciphertext: sessionCiphertext.toString('base64'),
    tag: sessionTag.toString('base64')
  };

  // SaaS 服务端用私钥解密 capture 凭据
  const serverDecryptedKey = crypto.privateDecrypt(
    {
      key: serverKeyPair.privateKey,
      padding: crypto.constants.RSA_PKCS1_OAEP_PADDING,
      oaepHash: 'sha256'
    },
    Buffer.from(captureEnvelope.wrappedKey, 'base64')
  );
  const sessionDecipher = crypto.createDecipheriv('aes-256-gcm', serverDecryptedKey, Buffer.from(captureEnvelope.iv, 'base64'));
  sessionDecipher.setAAD(sessionAad);
  sessionDecipher.setAuthTag(Buffer.from(captureEnvelope.tag, 'base64'));
  let decryptedSession = sessionDecipher.update(Buffer.from(captureEnvelope.ciphertext, 'base64'), null, 'utf8');
  decryptedSession += sessionDecipher.final('utf8');
  const restoredSession = JSON.parse(decryptedSession);
  assert.strictEqual(restoredSession.profileId, resourceId, '服务端解密捕获的会话 profileId 匹配');

  // 3. 验证 SDK 桥接对象的 Mock 接口与契约信封
  const bridge = electron.desktopBridge;
  
  // prepareLaunch 契约验证
  const prepareRes = await bridge.environments.prepareLaunch({ scope: 'tenant_1', resourceId: 'res_1' });
  assert.strictEqual(prepareRes.ok, true, 'prepareLaunch 应返回 ok: true');
  assert(prepareRes.requestId, '应包含一次性 requestId');
  assert(prepareRes.publicKey, '应返回临时公钥 SPKI PEM');
  assert(prepareRes.nonce, '应返回随机 Nonce');

  // launchEncrypted 契约验证
  const launchRes = await bridge.environments.launchEncrypted({
    requestId: prepareRes.requestId,
    envelope: envelope
  });
  assert.strictEqual(launchRes.ok, true, 'launchEncrypted 应返回 ok: true');
  assert(launchRes.tabId, '应返回启动的 tabId');

  // session.capture 契约验证
  const captureRes = await bridge.session.capture({
    id: resourceId,
    publicKey: serverKeyPair.publicKey,
    operationId: 'op_test_1'
  });
  assert.strictEqual(captureRes.ok, true, 'captureSession 应返回 ok: true');

  console.log('    ✔ desktop-launch-v1 与 session:capture 端到端加解密与 SDK 信封契约 100% 通过');
}

module.exports = testEncryptedLaunch;

if (require.main === module) {
  testEncryptedLaunch()
    .then(() => process.exit(0))
    .catch((err) => {
      console.error(err);
      process.exit(1);
    });
}
