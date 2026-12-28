<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useData } from 'vitepress'
import DownloadList from './DownloadList.vue'
import WindowsDownload from './WindowsDownload.vue'
import LinuxDownload from './LinuxDownload.vue'
import MacosDownload from './MacosDownload.vue'

type TabId = 'android' | 'tv' | 'windows' | 'linux' | 'macos'

const { lang } = useData()
const isEn = computed(() => lang.value.startsWith('en'))
const active = ref<TabId>('android')

const tabs = computed(() => [
  {
    id: 'android' as TabId,
    label: 'Android',
    hint: isEn.value
      ? 'Choose arm64 for most modern phones. Universal APK works everywhere.'
      : 'Для большинства телефонов подойдёт arm64. Универсальный APK работает на любом устройстве.',
    guide: isEn.value ? '/en/guide/' : '/guide/',
    guideLabel: isEn.value ? 'Android guide' : 'Руководство Android',
  },
  {
    id: 'tv' as TabId,
    label: 'Android TV',
    hint: isEn.value
      ? 'Universal APK for Android TV / Google TV 8.0+. Transfer subscriptions from your phone by QR.'
      : 'Универсальный APK для Android TV / Google TV 8.0+. Передача подписки с телефона по QR-коду.',
    guide: isEn.value ? '/en/guide/android-tv' : '/guide/android-tv',
    guideLabel: isEn.value ? 'Android TV guide' : 'Руководство Android TV',
  },
  {
    id: 'windows' as TabId,
    label: 'Windows',
    hint: isEn.value
      ? 'Portable ZIP for Windows 10 & 11 x64 — extract and run RVC.exe.'
      : 'Портативный ZIP для Windows 10 и 11 x64 — распакуйте архив и запустите RVC.exe.',
    guide: isEn.value ? '/en/guide/windows' : '/guide/windows',
    guideLabel: isEn.value ? 'Windows guide' : 'Руководство Windows',
  },
  {
    id: 'linux' as TabId,
    label: 'Linux',
    hint: isEn.value
      ? 'DEB package for Ubuntu/Debian/Mint (auto VPN permissions) or portable .tar.gz for any distro.'
      : 'Пакет .deb для Ubuntu/Debian/Mint (права VPN выдаются сразу) или портативный .tar.gz для любого Linux.',
    guide: isEn.value ? '/en/guide/linux' : '/guide/linux',
    guideLabel: isEn.value ? 'Linux guide' : 'Руководство Linux',
  },
  {
    id: 'macos' as TabId,
    label: 'macOS',
    hint: isEn.value
      ? 'DMG image for macOS 13+ (Apple Silicon) — drag RVC to Applications.'
      : 'Образ DMG для macOS 13+ (Apple Silicon) — перетащите RVC в «Программы».',
    guide: isEn.value ? '/en/guide/macos' : '/guide/macos',
    guideLabel: isEn.value ? 'macOS guide' : 'Руководство macOS',
  },
])

const currentTab = computed(() => tabs.value.find((t) => t.id === active.value) ?? tabs.value[0])

function tabFromHash(hash: string): TabId | null {
  switch (hash.toLowerCase()) {
    case '#android':
      return 'android'
    case '#android-tv':
    case '#tv':
      return 'tv'
    case '#windows':
      return 'windows'
    case '#linux':
      return 'linux'
    case '#macos':
    case '#mac':
      return 'macos'
    default:
      return null
  }
}

function selectTab(id: TabId) {
  active.value = id
}

function onHashChange() {
  const fromHash = tabFromHash(window.location.hash)
  if (fromHash) {
    active.value = fromHash
    document.getElementById('download')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }
}

onMounted(() => {
  const fromHash = tabFromHash(window.location.hash)
  if (fromHash) {
    active.value = fromHash
  } else {
    const ua = navigator.userAgent.toLowerCase()
    if (ua.includes('windows')) active.value = 'windows'
    else if (ua.includes('macintosh') || ua.includes('mac os x')) active.value = 'macos'
    else if (ua.includes('android')) active.value = 'android'
    else if (ua.includes('linux')) active.value = 'linux'
  }
  window.addEventListener('hashchange', onHashChange)
})

onUnmounted(() => {
  window.removeEventListener('hashchange', onHashChange)
})
</script>

<template>
  <div class="dl-hub">
    <span id="android" class="dl-anchor" />
    <span id="android-tv" class="dl-anchor" />
    <span id="windows" class="dl-anchor" />
    <span id="linux" class="dl-anchor" />
    <span id="macos" class="dl-anchor" />

    <div class="dl-tabs" role="tablist" :aria-label="isEn ? 'Choose platform' : 'Выбор платформы'">
      <button
        v-for="tab in tabs"
        :key="tab.id"
        type="button"
        role="tab"
        class="dl-tab"
        :class="{ active: active === tab.id }"
        :aria-selected="active === tab.id"
        @click="selectTab(tab.id)"
      >
        <svg v-if="tab.id === 'android'" viewBox="0 0 24 24" width="16" height="16" aria-hidden="true">
          <path d="M17.6 9.5 19.3 6.5a.5.5 0 0 0-.86-.5l-1.73 3A9.7 9.7 0 0 0 12 8c-1.7 0-3.3.37-4.71 1L5.56 6a.5.5 0 0 0-.86.5l1.7 3A8.5 8.5 0 0 0 3 16.5h18a8.5 8.5 0 0 0-3.4-7ZM8.5 13.8a1 1 0 1 1 0-2 1 1 0 0 1 0 2Zm7 0a1 1 0 1 1 0-2 1 1 0 0 1 0 2Z" fill="currentColor" />
        </svg>
        <svg v-else-if="tab.id === 'tv'" viewBox="0 0 24 24" width="16" height="16" aria-hidden="true">
          <rect x="3" y="5" width="18" height="12" rx="2" fill="none" stroke="currentColor" stroke-width="1.8" />
          <path d="M8 20h8M12 17v3" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
        </svg>
        <svg v-else-if="tab.id === 'windows'" viewBox="0 0 24 24" width="15" height="15" aria-hidden="true">
          <path d="M3 5.5 10.5 4.5v7H3zM12 4.3 21 3v8.5h-9zM3 12.5h7.5v7L3 18.5zM12 12.5h9V21l-9-1.3z" fill="currentColor" />
        </svg>
        <svg v-else-if="tab.id === 'linux'" viewBox="0 0 24 24" width="16" height="16" aria-hidden="true">
          <path d="M5 17h14M7 7h10a2 2 0 0 1 2 2v6H5V9a2 2 0 0 1 2-2Z" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
        <svg v-else viewBox="0 0 24 24" width="16" height="16" aria-hidden="true">
          <path d="M16.5 12.6c0-2.1 1.7-3.1 1.8-3.2-1-1.4-2.5-1.6-3-1.6-1.3-.1-2.5.8-3.1.8s-1.6-.8-2.7-.7c-1.4 0-2.7.8-3.4 2.1-1.5 2.5-.4 6.2 1 8.2.7 1 1.5 2.1 2.6 2 1 0 1.4-.7 2.7-.7s1.6.7 2.7.7c1.1 0 1.8-1 2.5-2 .8-1.1 1.1-2.2 1.1-2.3-.1 0-2.2-.8-2.2-3.1ZM14.4 6.2c.6-.7 1-1.7.9-2.7-.9 0-1.9.6-2.5 1.3-.5.6-1 1.6-.9 2.6 1 .1 2-.5 2.5-1.2Z" fill="currentColor" />
        </svg>
        <span>{{ tab.label }}</span>
      </button>
    </div>

    <div class="dl-panel">
      <Transition name="rvc-tab" mode="out-in">
        <div :key="active" class="dl-panel-inner">
          <div class="dl-panel-head">
            <p class="dl-panel-hint">{{ currentTab.hint }}</p>
            <a class="dl-panel-guide" :href="currentTab.guide">{{ currentTab.guideLabel }} →</a>
          </div>
          <DownloadList v-if="active === 'android'" />
          <DownloadList v-else-if="active === 'tv'" abi="universal" />
          <WindowsDownload v-else-if="active === 'windows'" />
          <LinuxDownload v-else-if="active === 'linux'" />
          <MacosDownload v-else />
        </div>
      </Transition>
    </div>
  </div>
</template>

<style scoped>
.dl-hub {
  margin: 16px 0 12px;
  position: relative;
}

.dl-anchor {
  position: relative;
  top: -84px;
  display: block;
  height: 0;
  pointer-events: none;
}

.dl-tabs {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 6px;
  padding: 5px;
  border-radius: 12px;
  background: var(--vp-c-bg-alt);
  border: 1px solid var(--vp-c-divider);
  margin-bottom: 14px;
}

.dl-tab {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 36px;
  padding: 0 14px;
  border-radius: 8px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--vp-c-text-2);
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
  transition: color 150ms ease, background-color 150ms ease, border-color 150ms ease;
}

.dl-tab:hover {
  color: var(--vp-c-text-1);
  background: var(--vp-c-bg-soft);
}

.dl-tab.active {
  color: var(--vp-c-brand-1);
  background: var(--vp-c-brand-soft);
  border-color: color-mix(in srgb, var(--vp-c-brand-1) 35%, transparent);
}

.dl-tab:focus-visible {
  outline: 2px solid var(--vp-c-brand-1);
  outline-offset: 2px;
}

.dl-panel {
  padding: 20px;
  border-radius: 16px;
  border: 1px solid var(--vp-c-divider);
  background: var(--vp-c-bg-alt);
}

.dl-panel-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 16px;
  margin-bottom: 10px;
}

.dl-panel-hint {
  margin: 0;
  font-size: 14px;
  color: var(--vp-c-text-2);
}

.dl-panel-guide {
  font-size: 13.5px;
  font-weight: 500;
  color: var(--vp-c-brand-1);
  text-decoration: none;
  white-space: nowrap;
}

.dl-panel-guide:hover {
  text-decoration: underline;
  text-underline-offset: 3px;
}

.rvc-tab-enter-active,
.rvc-tab-leave-active {
  transition: opacity 160ms ease, transform 160ms ease;
}

.rvc-tab-enter-from {
  opacity: 0;
  transform: translateY(5px);
}

.rvc-tab-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

@media (max-width: 639px) {
  .dl-tabs {
    display: grid;
    grid-template-columns: repeat(6, minmax(0, 1fr));
    width: 100%;
  }
  .dl-tab {
    justify-content: center;
    padding: 0 8px;
    font-size: 13px;
  }
  .dl-tab:nth-child(-n + 2) {
    grid-column: span 3;
  }
  .dl-tab:nth-child(n + 3) {
    grid-column: span 2;
  }
  .dl-panel {
    padding: 16px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .dl-tab,
  .rvc-tab-enter-active,
  .rvc-tab-leave-active {
    transition: none;
  }
}
</style>
