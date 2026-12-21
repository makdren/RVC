import { REPO } from './release-info'

export const LINUX_TAG_PREFIX = 'linux-v'
export const RELEASES_API = `https://api.github.com/repos/${REPO}/releases?per_page=30`
export const LINUX_RELEASES_URL = `https://github.com/${REPO}/releases?q=linux&expanded=true`

export interface LinuxFile {
  url: string
  size: number
  sha256?: string
}

export interface LinuxRelease {
  tag: string
  version: string
  date: string
  page: string
  deb?: LinuxFile
  portable?: LinuxFile
}

function file(a: any): LinuxFile {
  return {
    url: a.browser_download_url,
    size: a.size,
    sha256: typeof a.digest === 'string' ? a.digest.replace(/^sha256:/, '') : undefined,
  }
}

export function parseLinuxRelease(list: any): LinuxRelease | null {
  if (!Array.isArray(list)) return null
  const rel = list.find((r) => typeof r?.tag_name === 'string' && r.tag_name.startsWith(LINUX_TAG_PREFIX) && !r.draft && !r.prerelease)
  if (!rel || !Array.isArray(rel.assets)) return null
  const out: LinuxRelease = {
    tag: rel.tag_name,
    version: rel.tag_name.slice(LINUX_TAG_PREFIX.length),
    date: (rel.published_at ?? '').slice(0, 10),
    page: rel.html_url,
  }
  for (const a of rel.assets) {
    if (a.name.endsWith('.deb')) out.deb = file(a)
    else if (a.name.endsWith('-portable.tar.gz')) out.portable = file(a)
  }
  return out.deb || out.portable ? out : null
}
