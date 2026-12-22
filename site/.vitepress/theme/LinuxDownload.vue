<script setup lang="ts">
import { computed } from 'vue'
import { useData } from 'vitepress'
import { data as release } from './linux.data'
import { LINUX_RELEASES_URL } from './linux-info'
import { formatDate, formatSize } from './release-info'

const { lang } = useData()
const isEn = computed(() => lang.value.startsWith('en'))
</script>

<template>
  <div class="downloads">
    <template v-if="release">
      <p class="dl-version">
        <template v-if="isEn">
          RVC for Linux {{ release.version }} ({{ formatDate(release.date, true) }}) ·
          <a href="/en/guide/linux">how to install</a>
        </template>
        <template v-else>
          RVC для Linux {{ release.version }} от {{ formatDate(release.date) }} ·
          <a href="/guide/linux">как установить</a>
        </template>
      </p>
      <div class="dl-grid">
        <a v-if="release.deb" class="dl-card recommended" :href="release.deb.url">
          <span class="dl-title">{{ isEn ? 'DEB Package' : 'Пакет DEB' }} <span class="dl-badge">{{ isEn ? 'Ubuntu / Debian' : 'Ubuntu / Debian' }}</span></span>
          <span class="dl-hint">{{ isEn ? 'Recommended for Ubuntu, Debian & Mint (amd64)' : 'Для Ubuntu, Debian и Mint (64 бит) — ставится в один клик' }}</span>
          <span class="dl-size">{{ formatSize(release.deb.size, isEn) }}</span>
          <code v-if="release.deb.sha256" class="dl-sha" :title="`SHA-256: ${release.deb.sha256}`">SHA-256 {{ release.deb.sha256.slice(0, 16) }}…</code>
        </a>
        <a v-if="release.portable" class="dl-card" :class="{ recommended: !release.deb }" :href="release.portable.url">
          <span class="dl-title">{{ isEn ? 'Portable TAR.GZ' : 'Портативный архив' }}</span>
          <span class="dl-hint">{{ isEn ? 'Any 64-bit Linux distro + install.sh' : 'Для любого Linux (64 бит) + скрипт install.sh' }}</span>
          <span class="dl-size">{{ formatSize(release.portable.size, isEn) }}</span>
          <code v-if="release.portable.sha256" class="dl-sha" :title="`SHA-256: ${release.portable.sha256}`">SHA-256 {{ release.portable.sha256.slice(0, 16) }}…</code>
        </a>
      </div>
      <p class="dl-more">
        <a :href="release.page">{{ isEn ? 'Release page' : 'Страница релиза' }}</a>
      </p>
    </template>
    <p v-else>
      <template v-if="isEn">
        Download <code>.deb</code> or <code>.tar.gz</code> from <a :href="LINUX_RELEASES_URL">Linux releases</a> (or see the <a href="/en/guide/linux">Linux install guide</a>).
      </template>
      <template v-else>
        Скачайте <code>.deb</code> или <code>.tar.gz</code> со <a :href="LINUX_RELEASES_URL">страницы релизов Linux</a> (подробнее — в <a href="/guide/linux">инструкции по установке</a>).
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
