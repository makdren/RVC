<script setup lang="ts">
import { computed } from 'vue'
import { useData } from 'vitepress'
import { data as release } from './windows.data'
import { WINDOWS_RELEASES_URL } from './windows-info'
import { formatDate, formatSize } from './release-info'

const { lang } = useData()
const isEn = computed(() => lang.value.startsWith('en'))
</script>

<template>
  <div class="downloads">
    <template v-if="release">
      <p class="dl-version">
        <template v-if="isEn">
          RVC for Windows {{ release.version }} ({{ formatDate(release.date, true) }}) ·
          <a href="/en/guide/windows">how to install</a>
        </template>
        <template v-else>
          RVC для Windows {{ release.version }} от {{ formatDate(release.date) }} ·
          <a href="/guide/windows">как установить</a>
        </template>
      </p>
      <div class="dl-grid">
        <a v-if="release.portable" class="dl-card recommended" :href="release.portable.url">
          <span class="dl-title">{{ isEn ? 'Portable ZIP' : 'Портативная версия' }} <span class="dl-badge">{{ isEn ? 'Recommended' : 'берите этот' }}</span></span>
          <span class="dl-hint">{{ isEn ? 'Extract and run RVC.exe — no installation needed' : 'ZIP: распакуйте и запустите RVC.exe, установка не нужна' }}</span>
          <span class="dl-size">{{ formatSize(release.portable.size, isEn) }}</span>
          <code v-if="release.portable.sha256" class="dl-sha" :title="`SHA-256: ${release.portable.sha256}`">SHA-256 {{ release.portable.sha256.slice(0, 16) }}…</code>
        </a>
        <a v-if="release.msi" class="dl-card" :class="{ recommended: !release.portable }" :href="release.msi.url">
          <span class="dl-title">{{ isEn ? 'MSI Installer' : 'Установщик MSI' }} <span v-if="!release.portable" class="dl-badge">{{ isEn ? 'Recommended' : 'берите этот' }}</span></span>
          <span class="dl-hint">{{ isEn ? 'Windows 10 & 11, 64-bit' : 'Windows 10 и 11, 64 бит' }}</span>
          <span class="dl-size">{{ formatSize(release.msi.size, isEn) }}</span>
          <code v-if="release.msi.sha256" class="dl-sha" :title="`SHA-256: ${release.msi.sha256}`">SHA-256 {{ release.msi.sha256.slice(0, 16) }}…</code>
        </a>
        <a v-if="release.exe" class="dl-card" :href="release.exe.url">
          <span class="dl-title">{{ isEn ? 'EXE Installer' : 'Установщик EXE' }}</span>
          <span class="dl-hint">{{ isEn ? 'Same installer if .msi does not open' : 'То же самое, если .msi не открывается' }}</span>
          <span class="dl-size">{{ formatSize(release.exe.size, isEn) }}</span>
          <code v-if="release.exe.sha256" class="dl-sha" :title="`SHA-256: ${release.exe.sha256}`">SHA-256 {{ release.exe.sha256.slice(0, 16) }}…</code>
        </a>
      </div>
      <p class="dl-more">
        <a :href="release.page">{{ isEn ? 'Release page' : 'Страница релиза' }}</a>
        <template v-if="release.source"> · <a :href="release.source.url">{{ isEn ? 'source code' : 'исходный код' }} ({{ formatSize(release.source.size, isEn) }})</a></template>
      </p>
    </template>
    <p v-else>
      <template v-if="isEn">
        Download <code>RVC-windows.zip</code> from the <a :href="WINDOWS_RELEASES_URL">Windows release</a>.
      </template>
      <template v-else>
        Скачайте <code>RVC-windows.zip</code> из <a :href="WINDOWS_RELEASES_URL">релиза Windows</a>.
      </template>
    </p>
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
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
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
</style>
