import { defineLoader } from 'vitepress'
import { RELEASES_API, parseMacosRelease, type MacosRelease } from './macos-info'

declare const data: MacosRelease | null
export { data }

export default defineLoader({
  async load(): Promise<MacosRelease | null> {
    const headers: Record<string, string> = { Accept: 'application/vnd.github+json' }
    if (process.env.GITHUB_TOKEN) headers.Authorization = `Bearer ${process.env.GITHUB_TOKEN}`
    try {
      const r = await fetch(RELEASES_API, { headers })
      if (!r.ok) throw new Error(`GitHub API: ${r.status}`)
      return parseMacosRelease(await r.json())
    } catch (e) {
      console.warn(`[macos] не удалось получить релиз, кнопка поведёт на список релизов: ${e}`)
      return null
    }
  },
})
