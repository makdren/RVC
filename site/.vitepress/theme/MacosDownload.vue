<script setup lang="ts">
import { computed, ref } from 'vue'
import { useData } from 'vitepress'
import { data as release } from './macos.data'
import { MACOS_RELEASES_URL } from './macos-info'
import { formatDate, formatSize } from './release-info'

const { lang } = useData()
const isEn = computed(() => lang.value.startsWith('en'))
const copied = ref(false)
const installCmd = 'curl -fsSL https://rvcapp.com/install-macos.sh | bash'

async function copyCmd() {
  try {
    await navigator.clipboard.writeText(installCmd)
    copied.value = true
    setTimeout(() => {
      copied.value = false
    }, 1800)
  } catch {
    // ignore clipboard errors
  }
}
</script>

<template>
  <div class="downloads">
    <template v-if="release">
      <p class="dl-version">
        <template v-if="isEn">
          RVC for macOS {{ release.version }} ({{ formatDate(release.date, true) }}) ·
          <a href="/en/guide/macos">how to install</a>
        </template>
        <template v-else>
          RVC для macOS {{ release.version }} от {{ formatDate(release.date) }} ·
          <a href="/guide/macos">как установить</a>
        </template>
      </p>
      <div class="dl-grid">
        <a v-if="release.dmg" class="dl-card recommended" :href="release.dmg.url">
          <span class="dl-title">{{ isEn ? 'DMG Image' : 'Образ DMG' }} <span class="dl-badge">Apple Silicon</span></span>
          <span class="dl-hint">{{ isEn ? 'macOS 13+ (M1 / M2 / M3 / M4) — drag RVC to Applications' : 'macOS 13+ (M1 / M2 / M3 / M4) — перетащите RVC в «Программы»' }}</span>
          <span class="dl-size">{{ formatSize(release.dmg.size, isEn) }}</span>
          <code v-if="release.dmg.sha256" class="dl-sha" :title="`SHA-256: ${release.dmg.sha256}`">SHA-256 {{ release.dmg.sha256.slice(0, 16) }}…</code>
        </a>
      </div>
      <p class="dl-more">
        <a :href="release.page">{{ isEn ? 'Release page' : 'Страница релиза' }}</a>
      </p>
    </template>
    <p v-else>
      <template v-if="isEn">
        Download <code>.dmg</code> from <a :href="MACOS_RELEASES_URL">macOS releases</a> (or see the <a href="/en/guide/macos">macOS install guide</a>).
      </template>
      <template v-else>
        Скачайте <code>.dmg</code> со <a :href="MACOS_RELEASES_URL">страницы релизов macOS</a> (подробнее — в <a href="/guide/macos">инструкции по установке</a>).
      </template>
    </p>

    <div class="dl-cmd-box">
      <div class="dl-cmd-head">
        <span>{{ isEn ? 'Quick Terminal install (Apple Silicon)' : 'Быстрая установка одной командой (Terminal)' }}</span>
        <button type="button" class="dl-cmd-copy" @click="copyCmd">
          {{ copied ? (isEn ? 'Copied' : 'Скопировано') : (isEn ? 'Copy' : 'Копировать') }}
        </button>
      </div>
      <code class="dl-cmd">{{ installCmd }}</code>
    </div>
  </div>
</template>

<style scoped>
.dl-version,
.dl-more {
  font-size: 14px;
  color: var(--vp-c-text-2);
}

.dl-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 12px;
  margin: 12px 0;
}

.dl-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 16px;
  border: 1px solid var(--vp-c-divider);
  border-radius: 14px;
  background: var(--vp-c-bg-alt);
  color: var(--vp-c-text-1);
  text-decoration: none !important;
  transition: border-color 150ms ease, transform 150ms ease;
}

.dl-card:hover {
  border-color: var(--vp-c-brand-1);
}

.dl-card:active {
  transform: scale(0.98);
}

.dl-card.recommended {
  border-color: color-mix(in srgb, var(--vp-c-brand-1) 55%, transparent);
  background: var(--vp-c-brand-soft);
}

.dl-title {
  font-weight: 600;
}

.dl-badge {
  margin-left: 6px;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  background: var(--vp-button-brand-bg);
  color: var(--vp-button-brand-text);
}

.dl-hint,
.dl-size {
  font-size: 13px;
  color: var(--vp-c-text-2);
  font-variant-numeric: tabular-nums;
}

.dl-sha {
  font-size: 11px;
  align-self: flex-start;
}

.dl-cmd-box {
  margin-top: 14px;
  padding: 12px 14px;
  border-radius: 12px;
  border: 1px solid var(--vp-c-divider);
  background: var(--vp-c-bg-soft);
}

.dl-cmd-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 6px;
  font-size: 12.5px;
  color: var(--vp-c-text-2);
}

.dl-cmd-copy {
  padding: 3px 10px;
  border-radius: 7px;
  border: 1px solid var(--vp-c-divider);
  background: var(--vp-c-bg-alt);
  color: var(--vp-c-text-1);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.dl-cmd-copy:hover {
  border-color: var(--vp-c-brand-1);
  color: var(--vp-c-brand-1);
}

.dl-cmd {
  display: block;
  overflow-x: auto;
  white-space: nowrap;
  font-size: 12.5px;
  padding: 0;
  background: transparent;
}
</style>
