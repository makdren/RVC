<script setup lang="ts">
import { computed } from 'vue'
import { useData } from 'vitepress'
import { RELEASES_URL, formatSize, useLatestRelease } from './release'
import { data as windows } from './windows.data'
import { data as linux } from './linux.data'
import { data as macos } from './macos.data'

const { lang } = useData()
const isEn = computed(() => lang.value.startsWith('en'))
const release = useLatestRelease()
const main = computed(() => release.value?.apks.find((a) => a.abi === 'arm64-v8a'))
</script>

<template>
  <div class="hero-download">
    <div class="hero-pill">
      <span class="hero-dot" aria-hidden="true" />
      <span v-if="release">v{{ release.version }}</span>
      <span v-else>Open Source</span>
      <span class="sep">·</span>
      <span>GPL-3.0</span>
      <span class="sep">·</span>
      <span>{{ isEn ? 'No telemetry' : 'Без телеметрии' }}</span>
    </div>

    <div class="hero-actions">
      <a class="dl-button" :href="main?.url ?? RELEASES_URL">
        <svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true">
          <path d="M12 4v11m0 0-4.5-4.5M12 15l4.5-4.5M5 19.5h14" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
        {{ isEn ? 'Download for Android' : 'Скачать для Android' }}
      </a>
      <a class="dl-button alt" href="#android-tv">
        <svg viewBox="0 0 24 24" width="16" height="16" aria-hidden="true">
          <rect x="3" y="5" width="18" height="12" rx="2" fill="none" stroke="currentColor" stroke-width="1.8" />
          <path d="M8 20h8M12 17v3" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
        </svg>
        Android TV
      </a>
      <a class="dl-button alt" href="#windows">
        <svg viewBox="0 0 24 24" width="15" height="15" aria-hidden="true">
          <path d="M3 5.5 10.5 4.5v7H3zM12 4.3 21 3v8.5h-9zM3 12.5h7.5v7L3 18.5zM12 12.5h9V21l-9-1.3z" fill="currentColor" />
        </svg>
        Windows
      </a>
      <a class="dl-button alt" href="#linux">
        <svg viewBox="0 0 24 24" width="16" height="16" aria-hidden="true">
          <path d="M5 17h14M7 7h10a2 2 0 0 1 2 2v6H5V9a2 2 0 0 1 2-2Z" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
        Linux
      </a>
      <a class="dl-button alt" href="#macos">
        <svg viewBox="0 0 24 24" width="16" height="16" aria-hidden="true">
          <path d="M16.5 12.6c0-2.1 1.7-3.1 1.8-3.2-1-1.4-2.5-1.6-3-1.6-1.3-.1-2.5.8-3.1.8s-1.6-.8-2.7-.7c-1.4 0-2.7.8-3.4 2.1-1.5 2.5-.4 6.2 1 8.2.7 1 1.5 2.1 2.6 2 1 0 1.4-.7 2.7-.7s1.6.7 2.7.7c1.1 0 1.8-1 2.5-2 .8-1.1 1.1-2.2 1.1-2.3-.1 0-2.2-.8-2.2-3.1ZM14.4 6.2c.6-.7 1-1.7.9-2.7-.9 0-1.9.6-2.5 1.3-.5.6-1 1.6-.9 2.6 1 .1 2-.5 2.5-1.2Z" fill="currentColor" />
        </svg>
        macOS
      </a>
    </div>

    <p class="dl-meta">
      <template v-if="main">Android {{ release!.version }} ({{ formatSize(main.size, isEn) }}) · </template>
      <template v-if="windows">Windows {{ windows.version }} · </template>
      <template v-if="linux">Linux {{ linux.version }} · </template>
      <template v-if="macos">macOS {{ macos.version }} · </template>
      <a href="#download">{{ isEn ? 'all builds & checksums' : 'все сборки и SHA-256' }}</a>
    </p>
  </div>
</template>

<style scoped>
.hero-download {
  padding-top: 22px;
}

.hero-pill {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 4px 12px;
  margin-bottom: 14px;
  border-radius: 999px;
  border: 1px solid var(--vp-c-divider);
  background: var(--vp-c-bg-alt);
  font-family: var(--vp-font-family-mono);
  font-size: 12px;
  color: var(--vp-c-text-2);
}

.hero-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--vp-c-brand-1);
  animation: rvc-pulse-dot 2.4s ease-in-out infinite;
}

.sep {
  opacity: 0.45;
}

.hero-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.dl-button {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 0 16px;
  height: 44px;
  border-radius: 10px;
  font-size: 15px;
  font-weight: 600;
  color: var(--vp-button-brand-text);
  background: var(--vp-button-brand-bg);
  text-decoration: none;
  transition: background-color 150ms ease, transform 150ms ease, border-color 150ms ease;
}

.dl-button:hover {
  color: var(--vp-button-brand-hover-text);
  background: var(--vp-button-brand-hover-bg);
  transform: translateY(-1px);
}

.dl-button:active {
  background: var(--vp-button-brand-active-bg);
  transform: scale(0.98);
}

.dl-button.alt {
  color: var(--vp-c-text-1);
  background: var(--vp-c-bg-alt);
  border: 1px solid var(--vp-c-divider);
}

.dl-button.alt:hover {
  background: var(--vp-c-bg-soft);
  border-color: color-mix(in srgb, var(--vp-c-brand-1) 45%, var(--vp-c-divider));
}

.dl-meta {
  margin: 12px 0 0;
  font-size: 13.5px;
  color: var(--vp-c-text-2);
  font-variant-numeric: tabular-nums;
}

.dl-meta a {
  color: var(--vp-c-brand-1);
  text-decoration: none;
}

.dl-meta a:hover {
  text-decoration: underline;
  text-underline-offset: 3px;
}

@media (max-width: 639px) {
  .hero-actions {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .dl-button {
    justify-content: center;
  }
  .dl-button:first-child {
    grid-column: 1 / -1;
  }
}

@media (max-width: 767px) {
  .hero-download {
    text-align: center;
  }
  .hero-actions {
    justify-content: center;
  }
}

@media (prefers-reduced-motion: reduce) {
  .hero-dot {
    animation: none;
  }
  .dl-button {
    transition: none;
  }
  .dl-button:hover,
  .dl-button:active {
    transform: none;
  }
}
</style>
