const test = require('node:test');
const assert = require('node:assert/strict');
const { LocalPublishSources } = require('../app/src/main/assets/nodejs-project/media-publish-local-sources');
const { MediaPublishHost } = require('../app/src/main/assets/nodejs-project/media-publish-host');

test('本地素材必须先放行，正文路径与 local-media 路径同样受约束', () => {
  const policy = new LocalPublishSources();
  assert.equal(policy.valid(__filename), false);
  policy.allow([__filename]);
  assert.equal(policy.valid(__filename), true);
  assert.equal(policy.valid(__dirname), false);
  assert.equal(policy.validArticle(`<img src="local-media://local/?path=${encodeURIComponent(__filename)}">`), true);
  assert.equal(policy.validArticle('<img src="/data/private/secret.png">'), false);
  assert.equal(policy.validArticle('<img src="https://example.test/public.png">'), true);
});

test('发布宿主接收已放行文件及文章任务，拒绝未放行文件', async () => {
  const host = Object.create(MediaPublishHost.prototype);
  host.localSources = new LocalPublishSources();
  host.home = new URL('https://example.test/');
  host.owners = new Map(); host.jobs = new Map(); host.persistOwners = () => {};
  host.service = { submitPublish: async ({ tasks }) => ({ ok: true, data: { accepted: tasks.map(task => ({ taskId: task.taskId, jobId: task.taskId + '-job', state: 'queued' })), rejected: [] } }) };
  const task = { taskId: 'only-test', contentType: 'article', content: { content: `<img src="local-media://local/?path=${encodeURIComponent(__filename)}">`, covers: { images: [{ source: { kind: 'file', path: __filename } }] } } };
  const input = { protocol: 'client-media/1', requestId: 'only-test', items: [{ dispatchId: 'test-dispatch', task }] };
  assert.equal((await host.submit(input)).ok, false);
  host.localSources.allow([__filename]);
  assert.equal((await host.submit(input)).ok, true);
  task.content.content = '<img src="/data/private/secret.png">';
  assert.equal((await host.submit(input)).ok, false);
});

test('竖封面与视频、主封面同样校验本地授权，不能由新字段旁路读取', async () => {
  const host = Object.create(MediaPublishHost.prototype);
  host.localSources = new LocalPublishSources(); host.home = new URL('https://example.test/');
  host.owners = new Map(); host.jobs = new Map(); host.persistOwners = () => {};
  host.service = { submitPublish: async ({ tasks }) => ({ ok: true, data: { accepted: tasks.map(task => ({ taskId: task.taskId, jobId: task.taskId + '-job', state: 'queued' })), rejected: [] } }) };
  const task = { taskId: 'vertical-test', contentType: 'video', content: { video: { source: { kind: 'url', url: 'https://example.test/video' } }, covers: { primary: { source: { kind: 'url', url: 'https://example.test/cover' } }, vertical: { source: { kind: 'file', path: __filename } } } } };
  const input = { protocol: 'client-media/1', requestId: 'vertical-test', items: [{ dispatchId: 'vertical-dispatch', task }] };
  assert.equal((await host.submit(input)).ok, false);
  host.localSources.allow([__filename]); assert.equal((await host.submit(input)).ok, true);
  task.content.covers.vertical.source = { kind: 'url', url: 'https://foreign.example/vertical' };
  assert.equal((await host.submit(input)).ok, false);
});
