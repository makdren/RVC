import { defineLoader } from 'vitepress'
import { RELEASES_API, parseLinuxRelease, type LinuxRelease } from './linux-info'

declare const data: LinuxRelease | null
export { data }

export default defineLoader({
  async load(): Promise<LinuxRelease | null> {
    const headers: Record<string, string> = { Accept: 'application/vnd.github+json' }
    if (process.env.GITHUB_TOKEN) headers.Authorization = `Bearer ${process.env.GITHUB_TOKEN}`
    try {
      const r = await fetch(RELEASES_API, { headers })
      if (!r.ok) throw new Error(`GitHub API: ${r.status}`)
      return parseLinuxRelease(await r.json())
    } catch (e) {
      console.warn(`[linux] не удалось получить релиз, кнопка поведёт на список релизов: ${e}`)
      return null
    }
  },
})
