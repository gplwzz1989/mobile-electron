import * as fs from 'node:fs'

/** 本地发布只读取原生层已核验并放行的文件，不信任网页自报路径。 */
export class LocalPublishSources {
  private readonly allowed = new Set<string>()

  allow(paths: string[]): void {
    for (const value of paths) this.allowed.add(fs.realpathSync(value))
  }

  valid(value: unknown): boolean {
    if (typeof value !== 'string') return false
    try { return this.allowed.has(fs.realpathSync(value)) && fs.statSync(value).isFile() } catch { return false }
  }

  validArticle(html: unknown): boolean {
    if (typeof html !== 'string') return false
    for (const match of html.matchAll(/\b(?:src|data-src)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))/gi)) {
      const raw = (match[1] ?? match[2] ?? match[3] ?? '').replace(/&amp;/g, '&')
      if (!raw || /^(?:https?:|data:|\/\/)/i.test(raw)) continue
      let path = raw
      if (raw.startsWith('local-media:')) {
        try {
          const url = new URL(raw)
          path = url.searchParams.get('path') || decodeURIComponent(url.pathname)
        } catch { return false }
      }
      if (!this.valid(path)) return false
    }
    return true
  }
}
