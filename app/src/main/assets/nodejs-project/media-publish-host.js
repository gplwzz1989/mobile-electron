'use strict';

const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');

const { LocalPublishSources } = require('./media-publish-local-sources');

const maximumBytes = 16 * 1024 * 1024;
const actions = {
  capabilities: 'getCapabilities',
  options: 'queryPublishOptions',
  read: 'getPublishState',
  cancel: 'cancelPublish',
  resume: 'resumePublish',
  submit: 'submitPublish'
};

function replyError(code, error) {
  return { ok: false, code, error };
}

class MediaPublishHost {
  constructor({ directory, homeUrl, onEvent, onInteractionAvailable }) {
    this.onInteractionAvailable = onInteractionAvailable;
    this.home = new URL(homeUrl);
    this.directory = path.join(directory, crypto.createHash('sha256').update(this.home.origin).digest('hex'));
    this.onEvent = onEvent;
    this.localSources = new LocalPublishSources();
    this.owners = new Map();
    this.jobs = new Map();
    this.ready = this.initialize().catch(err => {
      console.error('[MediaPublishHost] initialize error:', err);
    });
  }

  async initialize() {
    if (this.home.protocol !== 'https:' &&
        !(this.home.protocol === 'http:' && ['localhost', '127.0.0.1', '[::1]'].includes(this.home.hostname))) return;

    fs.mkdirSync(this.directory, { recursive: true, mode: 0o700 });
    const stateFile = path.join(this.directory, 'host.json');
    if (!fs.existsSync(stateFile)) {
      this.save(stateFile, { clientId: crypto.randomUUID(), key: crypto.randomBytes(32).toString('hex'), owners: [] });
    }
    const state = JSON.parse(fs.readFileSync(stateFile, 'utf8'));
    if (typeof state.clientId !== 'string' || !/^[a-f0-9]{64}$/.test(state.key) || !Array.isArray(state.owners)) return;
    this.clientId = state.clientId;
    this.key = state.key;
    for (const owner of state.owners) {
      this.owners.set(owner.taskId, owner);
      if (owner.jobId) this.jobs.set(owner.jobId, owner);
    }

    const manifestFile = path.join(this.directory, 'node-manifest.json');
    let cached;
    try {
      cached = JSON.parse(fs.readFileSync(manifestFile, 'utf8'));
      this.verified(cached);
    } catch {
      cached = undefined;
    }

    // 先检查受信发布源，更新失败时继续使用已校验的本机版本。
    let candidate;
    try {
      const source = new URL('/api/platform-releases/node-manifest.json', this.home);
      const signal = AbortSignal.timeout(9000);
      const manifest = JSON.parse((await this.download(source, 65536, signal)).toString('utf8'));
      this.validateManifest(manifest);
      const version = manifest.version.split('.').map(Number);
      const current = cached?.version.split('.').map(Number);
      const firstDifference = current && version.findIndex((part, index) => part !== current[index]);
      if (!current || (firstDifference !== -1 && version[firstDifference] > current[firstDifference])) {
        const bytes = await this.download(new URL(manifest.entry.file, source), manifest.entry.bytes, signal);
        this.checkBytes(bytes, manifest);
        const file = this.packageFile(manifest);
        this.save(file, bytes);
        candidate = manifest;
      }
    } catch (err) {
      // 网络中断、清单不兼容或摘要不匹配均保留本机版本。
      console.warn('[MediaPublishHost] check update failed:', err?.message || err);
    }

    for (const manifest of [candidate, cached]) {
      if (!manifest) continue;
      try {
        this.verified(manifest);
        const core = require(this.packageFile(manifest));
        if (core.apiVersion !== manifest.apiVersion || core.packageVersion !== manifest.version || typeof core.createMediaPlatform !== 'function') continue;
        const service = core.createMediaPlatform({
          inputCapabilities: ['video-vertical-cover-v1'],
          state: { mode: 'file', directory: path.join(this.directory, 'state'), encryptionKey: Buffer.from(this.key, 'hex') },
          onInteractionAvailable: this.onInteractionAvailable,
          onEvent: event => this.receive(event)
        });
        if (Object.values(actions).some(action => typeof service[action] !== 'function')) {
          await service.dispose?.({ mode: 'drain' });
          continue;
        }
        this.service = service;
        // 豆包与 ChatGPT AI 创作函数与发布服务来自同一个能力包；单独保存，发布与创作互不干扰。
        this.ai = {
          text: typeof core.generateDoubaoText === 'function' ? core.generateDoubaoText : undefined,
          image: typeof core.generateDoubaoImages === 'function' ? core.generateDoubaoImages : undefined,
          music: typeof core.generateDoubaoMusic === 'function' ? core.generateDoubaoMusic : undefined,
          article: typeof core.readDoubaoArticle === 'function' ? core.readDoubaoArticle : undefined,
          deleteConversation: typeof core.deleteDoubaoConversation === 'function' ? core.deleteDoubaoConversation : undefined,
          chatgptText: typeof core.generateChatGPTText === 'function' ? core.generateChatGPTText : undefined,
          chatgptImage: typeof core.generateChatGPTImages === 'function' ? core.generateChatGPTImages : undefined,
          deleteChatGPTConversation: typeof core.deleteChatGPTConversation === 'function' ? core.deleteChatGPTConversation : undefined
        };
        this.manifest = manifest;
        if (manifest === candidate) this.save(manifestFile, manifest);
        return;
      } catch (err) {
        // 有效的旧版仍可尝试载入。
        console.error('[MediaPublishHost] load candidate failed:', manifest?.version, err?.stack || err);
      }
    }
  }

  validateManifest(manifest) {
    const minimum = manifest?.runtime?.minVersion;
    if (manifest?.format !== 'media-platform-node-release/1' || manifest.apiVersion !== 'media-platform-api/1' ||
        manifest.runtime?.kind !== 'node' || typeof minimum !== 'string' || !/^\d+\.\d+\.\d+$/.test(minimum) ||
        !/^\d+\.\d+\.\d+$/.test(manifest.version) || !/^[\w.-]+\.cjs$/.test(manifest.entry?.file) ||
        !/^[a-f0-9]{64}$/.test(manifest.entry?.sha256) ||
        !Number.isSafeInteger(manifest.entry?.bytes) || manifest.entry.bytes < 1 || manifest.entry.bytes > maximumBytes) throw Error();
    const required = minimum.split('.').map(Number);
    const installed = process.versions.node.split('.').map(Number);
    const firstDifference = installed.findIndex((part, index) => part !== required[index]);
    if (firstDifference !== -1 && installed[firstDifference] < required[firstDifference]) throw Error();
  }

  packageFile(manifest) {
    return path.join(this.directory, manifest.entry.sha256 + '.cjs');
  }

  verified(manifest) {
    this.validateManifest(manifest);
    const file = this.packageFile(manifest);
    if (fs.statSync(file).size !== manifest.entry.bytes) throw Error();
    this.checkBytes(fs.readFileSync(file), manifest);
  }

  checkBytes(bytes, manifest) {
    if (bytes.length !== manifest.entry.bytes || crypto.createHash('sha256').update(bytes).digest('hex') !== manifest.entry.sha256) throw Error();
  }

  async download(url, limit, signal) {
    const response = await fetch(url, { redirect: 'error', signal });
    if (!response.ok || !response.body) throw Error();
    const chunks = [];
    let size = 0;
    for await (const chunk of response.body) {
      size += chunk.length;
      if (size > limit) throw Error();
      chunks.push(chunk);
    }
    return Buffer.concat(chunks, size);
  }

  save(file, value) {
    fs.writeFileSync(file + '.pending', Buffer.isBuffer(value) ? value : JSON.stringify(value), { mode: 0o600 });
    fs.renameSync(file + '.pending', file);
  }

  persistOwners() {
    this.save(path.join(this.directory, 'host.json'), { clientId: this.clientId, key: this.key, owners: Array.from(this.owners.values()) });
  }

  receive(event) {
    const owner = this.owners.get(event.snapshot.taskId);
    if (!owner || (owner.jobId && owner.jobId !== event.jobId)) return;
    if (!owner.jobId) {
      owner.jobId = event.jobId;
      this.jobs.set(event.jobId, owner);
      this.persistOwners();
    }
    this.onEvent(event);
  }

  async invoke(action, input) {
    try {
      if (action === 'allowLocalMedia') {
        this.localSources.allow(input.paths);
        return { ok: true };
      }
      if (action === 'interaction') {
        await this.ready;
        const api = this.service?.interaction;
        if (!api || !['getCapabilities','listConversations','getConversation','listMessages','listCommentedContents','listComments','sendMessage','sendComment','startSubscription','getSubscriptionState','readEvents','acknowledgeEvents','stopSubscription','getAnalyticsCapabilities','collectAccountAnalytics'].includes(input?.method)) return replyError('CAPABILITY_UNAVAILABLE', '请更新互动能力包。');
        return this.reply(await api[input.method](input.args));
      }
      if (!Object.hasOwn(actions, action)) return replyError('CAPABILITY_UNAVAILABLE', '当前客户端不支持此发布操作。');
      await this.ready;
      if (!this.service) return replyError('CAPABILITY_UNAVAILABLE', '发布能力包尚未就绪，请检查网络后重启客户端。');
      if (action === 'submit') return await this.submit(input);
      if (action === 'read') {
        const { jobIds = [], taskIds = [], afterSequence } = input;
        if (![jobIds, taskIds].every(ids => Array.isArray(ids) && ids.length <= 1000 && ids.every(id => typeof id === 'string'))) return replyError('INVALID_ARGUMENT', '发布任务读取参数无效。');
        if (jobIds.some(id => !this.jobs.has(id))) return replyError('PERMISSION_DENIED', '此发布任务不属于当前客户端。');
        const resolved = [...new Set([...jobIds, ...taskIds.map(id => this.owners.get(id)?.jobId).filter(Boolean)])];
        const pendingTaskIds = taskIds.filter(id => !this.owners.get(id)?.jobId);
        if (!resolved.length) return { ok: true, data: { snapshots: [], events: [], pendingTaskIds } };
        const result = await this.service.getPublishState({ jobIds: resolved, afterSequence });
        if (result.ok) result.data.pendingTaskIds = pendingTaskIds;
        return this.reply(result);
      }
      if ((action === 'cancel' || action === 'resume') && !this.jobs.has(input.jobId)) return replyError('PERMISSION_DENIED', '此发布任务不属于当前客户端。');
      const reply = this.reply(await this.service[actions[action]](input));
      if (reply.ok && action === 'capabilities') {
        reply.data = { ...reply.data, clientId: this.clientId, clientCapabilities: ['media-publish-video-input-v1', 'media-publish-vertical-cover-v1', 'media-publish-local-file-v1', 'media-publish-article-v1'], runtime: this.manifest };
      }
      return reply;
    } catch {
      return replyError('MEDIA_RUNTIME_ERROR', '发布操作尚未确认，请刷新任务状态。');
    }
  }

  formatChatGPTImage(image) {
    const url = `data:${image.mimeType};base64,${image.base64}`;
    return {
      id: typeof image.id === 'string' && image.id.startsWith('chatgpt-') ? image.id : `chatgpt-${image.id}`,
      mimeType: image.mimeType,
      width: image.width,
      height: image.height,
      url,
      originalUrl: url,
      previewUrl: url
    };
  }

  formatChatGPTResult(raw) {
    const record = raw && typeof raw === 'object' ? raw : {};
    const images = Array.isArray(record.images) ? record.images.map(image => this.formatChatGPTImage(image)) : [];
    return {
      platform: 'chatgpt',
      ...(typeof record.kind === 'string' ? { kind: record.kind } : {}),
      text: typeof record.text === 'string' ? record.text : '',
      ...(typeof record.replyText === 'string' ? { replyText: record.replyText } : {}),
      images,
      music: [],
      ...(record.conversation?.id ? { conversation: record.conversation } : {})
    };
  }

  /** AI 创作：与发布服务共用能力包，流式事件经 onAiEvent 回推网页。 */
  async invokeAi(action, input, onAiEvent) {
    await this.ready;
    if (!this.ai || (!this.ai.deleteConversation && !this.ai.text && !this.ai.chatgptText && !this.ai.chatgptImage)) {
      return replyError('CAPABILITY_UNAVAILABLE', 'AI 创作能力包尚未就绪，请检查网络后重启客户端。');
    }
    try {
      if (action === 'generate' || action === 'generate-chatgpt' || action === 'generate-chatgpt-image') {
        const isChatGPT = action === 'generate-chatgpt' || action === 'generate-chatgpt-image';
        const { kind, cookie, prompt, stream, userAgent, requestId, envelope, ...rest } = input || {};
        const validKind = isChatGPT ? (kind === 'text' || kind === 'image') : ['text', 'image', 'music'].includes(kind);
        if (!validKind || typeof cookie !== 'string' || !cookie ||
            typeof prompt !== 'string' || !prompt.trim() || prompt.length > 10000) return replyError('INVALID_ARGUMENT', '创作参数无效。');
        const generate = isChatGPT ? (kind === 'text' ? this.ai.chatgptText : this.ai.chatgptImage) : this.ai[kind];
        if (typeof generate !== 'function') {
          const msg = isChatGPT
            ? (kind === 'text' ? '当前能力包尚未支持 ChatGPT 文章创作，请更新客户端或能力包。' : '当前能力包尚未支持 ChatGPT 图片创作，请更新客户端或能力包。')
            : '当前能力包不支持此创作类型，请更新客户端。';
          return replyError('CAPABILITY_UNAVAILABLE', msg);
        }
        const output = generate({
          cookie,
          prompt: prompt.trim(),
          timeoutMs: 600000,
          ...(isChatGPT && typeof userAgent === 'string' && userAgent.trim() ? { userAgent: userAgent.trim() } : {}),
          ...(stream ? { stream: true } : {}),
          ...(!isChatGPT ? rest : {})
        });
        if (stream && output && typeof output[Symbol.asyncIterator] === 'function') {
          let complete;
          for await (const rawEvent of output) {
            if (isChatGPT) {
              if (rawEvent?.type === 'image' && rawEvent.image) {
                onAiEvent?.({ type: 'image', image: this.formatChatGPTImage(rawEvent.image) });
                continue;
              }
              if (rawEvent?.type === 'complete') {
                complete = this.formatChatGPTResult(rawEvent.result);
                onAiEvent?.({ type: 'complete', result: complete });
                continue;
              }
            } else if (rawEvent?.type === 'complete') {
              complete = rawEvent.result;
            }
            onAiEvent?.(rawEvent);
          }
          if (!complete) return replyError('INCOMPLETE_RESPONSE', '流式创作未返回完整结果。');
          return { ok: true, data: complete };
        }
        const rawResult = await output;
        return { ok: true, data: isChatGPT ? this.formatChatGPTResult(rawResult) : rawResult };
      }
      if (action === 'read-article') {
        const { cookie, artifactId } = input;
        if (typeof cookie !== 'string' || !cookie || typeof artifactId !== 'string' || !/^[a-zA-Z0-9]{10,100}$/.test(artifactId)) return replyError('INVALID_ARGUMENT', '文章附件编号无效。');
        if (typeof this.ai.article !== 'function') return replyError('CAPABILITY_UNAVAILABLE', '当前能力包不支持读取文章附件，请更新客户端。');
        return { ok: true, data: await this.ai.article({ cookie, artifactId, timeoutMs: 180000 }) };
      }
      if (action === 'delete-conversation') {
        const { cookie, conversationId } = input;
        if (typeof cookie !== 'string' || !cookie || typeof conversationId !== 'string' || !/^[a-zA-Z0-9]{6,40}$/.test(conversationId)) return replyError('INVALID_ARGUMENT', '待删除的会话编号无效。');
        if (typeof this.ai.deleteConversation !== 'function') return replyError('CAPABILITY_UNAVAILABLE', '当前能力包不支持删除会话，请更新客户端。');
        const result = await this.ai.deleteConversation({ cookie, conversationId, timeoutMs: 60000 });
        return { ok: true, data: result };
      }
      if (action === 'delete-chatgpt-conversation') {
        const { cookie, conversationId, userAgent } = input || {};
        if (typeof cookie !== 'string' || !cookie || typeof conversationId !== 'string' || !/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/i.test(conversationId)) return replyError('INVALID_ARGUMENT', '待删除的 ChatGPT 会话编号无效。');
        if (typeof this.ai.deleteChatGPTConversation !== 'function') return replyError('CAPABILITY_UNAVAILABLE', '当前能力包尚未支持删除 ChatGPT 会话，请更新客户端或能力包。');
        const result = await this.ai.deleteChatGPTConversation({
          cookie,
          conversationId,
          timeoutMs: 60000,
          ...(typeof userAgent === 'string' && userAgent.trim() ? { userAgent: userAgent.trim() } : {})
        });
        return { ok: true, data: result };
      }
      return replyError('INVALID_ARGUMENT', '不支持的 AI 创作操作。');
    } catch (error) {
      const known = error || {};
      const isKnownAiError = known.name === 'DoubaoError' || known.name === 'ChatGPTError';
      return replyError(known.code && typeof known.code === 'string' ? known.code : 'AI_RUNTIME_ERROR',
        isKnownAiError && typeof known.message === 'string' ? known.message : 'AI 创作失败，请检查账号登录状态后重试。');
    }
  }

  async submit(input) {
    if (input.protocol !== 'client-media/1' || typeof input.requestId !== 'string' || !Array.isArray(input.items) ||
        !input.items.length || input.items.length > 100) return replyError('INVALID_ARGUMENT', '发布指令格式无效。');
    const tasks = [];
    const additions = new Map();
    for (const item of input.items) {
      const task = item?.task;
      if (typeof item?.dispatchId !== 'string' || !item.dispatchId || typeof task?.taskId !== 'string' || !task.taskId) return replyError('INVALID_ARGUMENT', '发布指令缺少任务标识。');
      if (task.contentType !== 'dynamic' && task.contentType !== 'video' && task.contentType !== 'article') return replyError('CONTENT_TYPE_UNSUPPORTED', '移动端暂不支持此发布类型。');
      const assets = task.contentType === 'video'
        ? [task.content?.video, task.content?.covers?.primary, ...(task.content?.covers?.horizontal ? [task.content.covers.horizontal] : []), ...(task.content?.covers?.vertical ? [task.content.covers.vertical] : [])]
        : task.contentType === 'article' ? (task.content?.covers?.images || []) : task.content?.images;
      if (task.contentType === 'video' && task.platformKey === 'wechat') {
        const additionalVideos = task.platformOptions?.values?.additionalVideos;
        if (additionalVideos !== undefined && !Array.isArray(additionalVideos)) return replyError('INVALID_ARGUMENT', '公众号其他视频素材格式无效。');
        for (const item of Array.isArray(additionalVideos) ? additionalVideos : []) assets.push(item?.video, item?.cover);
      }
      if (!Array.isArray(assets) || !assets.every(asset => this.validSource(asset?.source))) return replyError('ASSET_INVALID', '素材未获客户端授权，请重新选择。');
      if (task.contentType === 'article') {
        const additionalArticles = task.platformOptions?.values?.additionalArticles;
        const articleBodies = [task.content?.content, ...(Array.isArray(additionalArticles) ? additionalArticles.map(article => article?.content) : [])];
        if (!articleBodies.every(content => this.localSources.validArticle(content))) return replyError('ASSET_INVALID', '正文包含未授权的本地素材，请重新选择。');
      }
      const previous = this.owners.get(task.taskId) || additions.get(task.taskId);
      if (previous && (previous.dispatchId !== item.dispatchId || previous.origin !== this.home.origin)) return replyError('PERMISSION_DENIED', '发布任务已关联其他调用来源或执行批次。');
      if (!previous) additions.set(task.taskId, { taskId: task.taskId, dispatchId: item.dispatchId, origin: this.home.origin });
      tasks.push(task);
    }
    for (const [id, owner] of additions) this.owners.set(id, owner);
    this.persistOwners();
    const result = await this.service.submitPublish({ protocol: 'media-publish/1', requestId: input.requestId, tasks });
    if (result.ok) {
      for (const item of result.data.accepted) {
        const owner = this.owners.get(item.taskId);
        owner.jobId = item.jobId;
        this.jobs.set(item.jobId, owner);
      }
      for (const item of result.data.rejected) {
        if (additions.has(item.taskId) && !this.owners.get(item.taskId)?.jobId) this.owners.delete(item.taskId);
      }
      this.persistOwners();
    }
    return this.reply(result);
  }

  validSource(source) {
    if (source?.kind === 'file') return this.localSources.valid(source.path);
    if (source?.kind !== 'url' || source.headers !== undefined || typeof source.url !== 'string') return false;
    try {
      const url = new URL(source.url);
      return url.origin === this.home.origin && !url.username && !url.password;
    } catch {
      return false;
    }
  }

  reply(result) {
    return result.ok ? result : replyError(result.error.code, result.error.message);
  }
}

module.exports = { MediaPublishHost };
