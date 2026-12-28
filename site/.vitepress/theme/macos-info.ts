import { REPO } from './release-info'

export const MACOS_TAG_PREFIX = 'macos-v'
export const RELEASES_API = `https://api.github.com/repos/${REPO}/releases?per_page=30`
export const MACOS_RELEASES_URL = `https://github.com/${REPO}/releases?q=macos&expanded=true`

export interface MacosFile {
  url: string
  size: number
  sha256?: string
}

export interface MacosRelease {
  tag: string
  version: string
  date: string
  page: string
  dmg?: MacosFile
}

function file(a: any): MacosFile {
  return {
    url: a.browser_download_url,
    size: a.size,
    sha256: typeof a.digest === 'string' ? a.digest.replace(/^sha256:/, '') : undefined,
  }
}

export function parseMacosRelease(list: any): MacosRelease | null {
  if (!Array.isArray(list)) return null
  const rel = list.find((r) => typeof r?.tag_name === 'string' && r.tag_name.startsWith(MACOS_TAG_PREFIX) && !r.draft && !r.prerelease)
  if (!rel || !Array.isArray(rel.assets)) return null
  const out: MacosRelease = {
    tag: rel.tag_name,
    version: rel.tag_name.slice(MACOS_TAG_PREFIX.length),
    date: (rel.published_at ?? '').slice(0, 10),
    page: rel.html_url,
  }
  for (const a of rel.assets) {
    if (a.name.endsWith('.dmg')) out.dmg = file(a)
  }
  return out.dmg ? out : null
}
