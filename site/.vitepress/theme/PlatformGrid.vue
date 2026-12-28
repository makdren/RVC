<script setup lang="ts">
import { computed } from 'vue'
import { useData } from 'vitepress'

type PlatformId = 'android' | 'tv' | 'windows' | 'linux' | 'macos'

interface PlatformCard {
  id: PlatformId
  label: string
  title: string
  desc: string
  linkText: string
  href: string
}

const { lang } = useData()
const isEn = computed(() => lang.value.startsWith('en'))

const platforms = computed<PlatformCard[]>(() =>
  isEn.value
    ? [
        {
          id: 'android',
          label: 'Phone & tablet',
          title: 'Android',
          desc: 'Add a subscription by link or scan a QR code.',
          linkText: 'Get started',
          href: '/en/guide/',
        },
        {
          id: 'tv',
          label: 'TV & box',
          title: 'Android TV',
          desc: 'Navigate with a remote and send subscriptions from your phone.',
          linkText: 'TV guide',
          href: '/en/guide/android-tv',
        },
        {
          id: 'windows',
          label: 'Desktop',
          title: 'Windows',
          desc: 'Extract the portable archive and run RVC on Windows 10 & 11.',
          linkText: 'Windows guide',
          href: '/en/guide/windows',
        },
        {
          id: 'linux',
          label: 'Desktop',
          title: 'Linux',
          desc: 'DEB package for Ubuntu/Debian or portable archive for any distro.',
          linkText: 'Linux guide',
          href: '/en/guide/linux',
        },
        {
          id: 'macos',
          label: 'Desktop',
          title: 'macOS',
          desc: 'Apple Silicon (M1–M5). Install with one command or from DMG.',
          linkText: 'macOS guide',
          href: '/en/guide/macos',
        },
      ]
    : [
        {
          id: 'android',
          label: 'Телефон и планшет',
          title: 'Android',
          desc: 'Добавьте подписку по ссылке или отсканируйте QR-код.',
          linkText: 'Начало работы',
          href: '/guide/',
        },
        {
          id: 'tv',
          label: 'ТВ и приставка',
          title: 'Android TV',
          desc: 'Управляйте с пульта и передавайте подписку с телефона.',
          linkText: 'Руководство для TV',
          href: '/guide/android-tv',
        },
        {
          id: 'windows',
          label: 'Компьютер',
          title: 'Windows',
          desc: 'Распакуйте архив и запустите RVC на Windows 10 и 11.',
          linkText: 'Руководство Windows',
          href: '/guide/windows',
        },
        {
          id: 'linux',
          label: 'Компьютер',
          title: 'Linux',
          desc: 'Пакет .deb для Ubuntu/Debian или архив для любого Linux.',
          linkText: 'Руководство Linux',
          href: '/guide/linux',
        },
        {
          id: 'macos',
          label: 'Компьютер',
          title: 'macOS',
          desc: 'Apple Silicon (M1–M5). Установка одной командой или из DMG.',
          linkText: 'Руководство macOS',
          href: '/guide/macos',
        },
      ],
)
</script>

<template>
  <div class="pgrid">
    <a v-for="item in platforms" :key="item.id" class="pcard" :href="item.href">
      <div class="pcard-top">
        <span class="pcard-icon" aria-hidden="true">
          <svg v-if="item.id === 'android'" viewBox="0 0 24 24" width="18" height="18">
            <path d="M17.6 9.5 19.3 6.5a.5.5 0 0 0-.86-.5l-1.73 3A9.7 9.7 0 0 0 12 8c-1.7 0-3.3.37-4.71 1L5.56 6a.5.5 0 0 0-.86.5l1.7 3A8.5 8.5 0 0 0 3 16.5h18a8.5 8.5 0 0 0-3.4-7ZM8.5 13.8a1 1 0 1 1 0-2 1 1 0 0 1 0 2Zm7 0a1 1 0 1 1 0-2 1 1 0 0 1 0 2Z" fill="currentColor" />
          </svg>
          <svg v-else-if="item.id === 'tv'" viewBox="0 0 24 24" width="18" height="18">
            <rect x="3" y="5" width="18" height="12" rx="2" fill="none" stroke="currentColor" stroke-width="1.8" />
            <path d="M8 20h8M12 17v3" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
          </svg>
          <svg v-else-if="item.id === 'windows'" viewBox="0 0 24 24" width="16" height="16">
            <path d="M3 5.5 10.5 4.5v7H3zM12 4.3 21 3v8.5h-9zM3 12.5h7.5v7L3 18.5zM12 12.5h9V21l-9-1.3z" fill="currentColor" />
          </svg>
          <svg v-else-if="item.id === 'linux'" viewBox="0 0 24 24" width="18" height="18">
            <path d="M5 17h14M7 7h10a2 2 0 0 1 2 2v6H5V9a2 2 0 0 1 2-2Z" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
          </svg>
          <svg v-else viewBox="0 0 24 24" width="18" height="18">
            <path d="M16.5 12.6c0-2.1 1.7-3.1 1.8-3.2-1-1.4-2.5-1.6-3-1.6-1.3-.1-2.5.8-3.1.8s-1.6-.8-2.7-.7c-1.4 0-2.7.8-3.4 2.1-1.5 2.5-.4 6.2 1 8.2.7 1 1.5 2.1 2.6 2 1 0 1.4-.7 2.7-.7s1.6.7 2.7.7c1.1 0 1.8-1 2.5-2 .8-1.1 1.1-2.2 1.1-2.3-.1 0-2.2-.8-2.2-3.1ZM14.4 6.2c.6-.7 1-1.7.9-2.7-.9 0-1.9.6-2.5 1.3-.5.6-1 1.6-.9 2.6 1 .1 2-.5 2.5-1.2Z" fill="currentColor" />
          </svg>
        </span>
        <span class="pcard-label">{{ item.label }}</span>
      </div>
      <strong class="pcard-title">{{ item.title }}</strong>
      <p class="pcard-desc">{{ item.desc }}</p>
      <span class="pcard-link">{{ item.linkText }} →</span>
    </a>
  </div>
</template>

<style scoped>
.pgrid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 14px;
  margin: 20px 0 0;
}

.pcard {
  display: grid;
  grid-template-rows: auto auto 1fr auto;
  align-content: start;
  gap: 8px;
  min-width: 0;
  padding: 18px;
  border: 1px solid var(--vp-c-divider);
  border-radius: 14px;
  background: var(--vp-c-bg-alt);
  color: var(--vp-c-text-1);
  text-decoration: none !important;
  transition: border-color 150ms ease, background-color 150ms ease, transform 180ms ease;
}

.pcard:hover {
  border-color: color-mix(in srgb, var(--vp-c-brand-1) 55%, var(--vp-c-divider));
  background: var(--vp-c-bg-soft);
  transform: translateY(-2px);
}

.pcard:focus-visible {
  outline: 2px solid var(--vp-c-brand-1);
  outline-offset: 3px;
}

.pcard-top {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 2px;
}

.pcard-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  background: var(--vp-c-brand-soft);
  color: var(--vp-c-brand-1);
  border: 1px solid color-mix(in srgb, var(--vp-c-brand-1) 25%, transparent);
}

.pcard-label {
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.03em;
  text-transform: uppercase;
  line-height: 1.25;
  color: var(--vp-c-text-3);
}

.pcard-title {
  font-family: var(--rvc-font-display);
  font-size: 20px;
  font-weight: 600;
  letter-spacing: -0.025em;
  color: var(--vp-c-text-1);
}

.pcard-desc {
  margin: 0;
  font-size: 14px;
  line-height: 1.55;
  color: var(--vp-c-text-2);
}

.pcard-link {
  margin-top: 6px;
  font-size: 14px;
  font-weight: 500;
  color: var(--vp-c-brand-1);
  transition: transform 160ms ease;
}

.pcard:hover .pcard-link {
  transform: translateX(3px);
}

@media (max-width: 1039px) and (min-width: 680px) {
  .pgrid {
    grid-template-columns: repeat(6, minmax(0, 1fr));
  }
  .pcard:nth-child(-n + 3) {
    grid-column: span 2;
  }
  .pcard:nth-child(n + 4) {
    grid-column: span 3;
  }
}

@media (max-width: 679px) and (min-width: 480px) {
  .pgrid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .pcard:nth-child(5) {
    grid-column: 1 / -1;
  }
}

@media (max-width: 479px) {
  .pgrid {
    grid-template-columns: 1fr;
  }
  .pcard {
    padding: 16px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .pcard,
  .pcard-link {
    transition: none;
  }
  .pcard:hover,
  .pcard:hover .pcard-link {
    transform: none;
  }
}
</style>
