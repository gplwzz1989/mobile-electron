import { readFileSync, writeFileSync } from 'node:fs'
import { resolve, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { runInNewContext } from 'node:vm'

/** 构建时同步独立能力项目的发布物，移动端不维护平台业务代码副本。 */
class MobilePlatformRuntimeSync {
  run(): void {
    const root = resolve(dirname(fileURLToPath(import.meta.url)), '..')
    const platformRoot = resolve(root, '../media-platform')
    execFileSync(process.execPath, [resolve(platformRoot, 'scripts/release.cjs')], {
      cwd: platformRoot, env: { ...process.env, PLATFORM_NCC_CLI: '' }, stdio: 'inherit', windowsHide: true
    })
    const manifest: { file: string; sha256: string; version: string } = JSON.parse(readFileSync(resolve(platformRoot, 'dist/manifest.json'), 'utf8'))
    if (!/^authorization-[\w.-]+\.js$/.test(manifest.file)) throw new Error('授权能力文件名无效。')
    const bytes = readFileSync(resolve(platformRoot, 'dist', manifest.file))
    if (createHash('sha256').update(bytes).digest('hex') !== manifest.sha256) throw new Error('授权能力摘要校验失败。')
    const context = { module: { exports: {} as { version?: string; checkAccountAlive?: unknown } }, window: {}, URL, AbortSignal, setTimeout, clearTimeout, fetch, TextDecoder }
    runInNewContext(bytes.toString('utf8'), context)
    if (context.module.exports.version !== manifest.version || typeof context.module.exports.checkAccountAlive !== 'function') throw new Error('授权能力版本或接口不完整。')
    const assets = resolve(root, 'app/src/main/assets')
    writeFileSync(resolve(assets, 'nodejs-project/authorization-runtime.js'), bytes)
    writeFileSync(resolve(assets, 'platform-catalog.json'), readFileSync(resolve(platformRoot, 'src/catalog.json')))
    console.log(`移动端授权能力及平台目录已同步：${manifest.version}`)
  }
}

new MobilePlatformRuntimeSync().run()
