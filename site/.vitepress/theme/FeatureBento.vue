<script setup lang="ts">
import { computed } from 'vue'
import { useData } from 'vitepress'

const { lang } = useData()
const isEn = computed(() => lang.value.startsWith('en'))

const items = computed(() =>
  isEn.value
    ? [
        {
          id: 'cores',
          title: 'Two cores + Veil & AmneziaWG',
          desc: 'Switch between Xray-core and lightweight xray-rust. Built-in Rust Veil (VWP/1) and AmneziaWG work out of the box.',
        },
        {
          id: 'remnawave',
          title: 'Remnawave & Happ/INCY native',
          desc: 'Automatic Auto-select balancers, SVG logos, traffic, expiry, announcements, HWID, and Happ/INCY routing profiles.',
        },
        {
          id: 'privacy',
          title: 'Zero telemetry, zero open ports',
          desc: 'Built-in TUN without local SOCKS leaks, DNS/IPv6 protection, Keystore/DPAPI/AES-GCM encryption, GPL-3.0 open source.',
        },
        {
          id: 'devices',
          title: 'Phone, TV & Desktop in sync',
          desc: 'One subscription link across Android, Android TV (with QR transfer), Windows Portable, Linux (.deb / .tar.gz), and macOS.',
        },
      ]
    : [
        {
          id: 'cores',
          title: 'Два ядра, Veil и AmneziaWG',
          desc: 'Переключайтесь между Xray-core и лёгким xray-rust. Встроенный Veil на Rust и AmneziaWG работают без лишней настройки.',
        },
        {
          id: 'remnawave',
          title: 'Remnawave и маршруты Happ/INCY',
          desc: 'Балансировщики «Автовыбор», логотипы SVG, трафик, срок, дата обновления, HWID и готовые профили маршрутизации.',
        },
        {
          id: 'privacy',
          title: 'Ноль телеметрии и открытых портов',
          desc: 'Встроенный TUN без утечек DNS/IPv6, шифрование в Keystore / DPAPI / AES-GCM и полностью открытый код (GPL-3.0).',
        },
        {
          id: 'devices',
          title: 'Телефон, телевизор и ПК',
          desc: 'Единая подписка для Android, Android TV (передача по QR с телефона), Windows Portable, Linux (.deb / .tar.gz) и macOS.',
        },
      ],
)
</script>

<template>
  <div class="bento-grid">
    <div v-for="item in items" :key="item.id" class="bento-card">
      <div class="bento-icon" aria-hidden="true">
        <svg v-if="item.id === 'cores'" viewBox="0 0 24 24" width="20" height="20">
          <path d="M13 2 4 14h7l-1 8 9-12h-7l1-8Z" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" />
        </svg>
        <svg v-else-if="item.id === 'remnawave'" viewBox="0 0 24 24" width="20" height="20">
          <path d="M4 7h16M4 12h10M4 17h7M17 14l2 2 3-4" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
        <svg v-else-if="item.id === 'privacy'" viewBox="0 0 24 24" width="20" height="20">
          <path d="M12 3 5 6v6c0 4.5 3 7.8 7 9 4-1.2 7-4.5 7-9V6l-7-3Z" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" />
          <path d="m9.5 12 1.7 1.7L15 10" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
        <svg v-else viewBox="0 0 24 24" width="20" height="20">
          <rect x="3" y="4" width="14" height="10" rx="2" fill="none" stroke="currentColor" stroke-width="1.8" />
          <rect x="14" y="10" width="7" height="10" rx="1.5" fill="var(--vp-c-bg-alt)" stroke="currentColor" stroke-width="1.8" />
        </svg>
      </div>
      <strong>{{ item.title }}</strong>
      <p>{{ item.desc }}</p>
    </div>
  </div>
</template>

<style scoped>
.bento-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
  margin: 18px 0 0;
}

.bento-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 20px;
  border-radius: 14px;
  border: 1px solid var(--vp-c-divider);
  background: var(--vp-c-bg-alt);
  transition: border-color 150ms ease, transform 180ms ease, background-color 150ms ease;
}

.bento-card:hover {
  border-color: color-mix(in srgb, var(--vp-c-brand-1) 45%, var(--vp-c-divider));
  background: var(--vp-c-bg-soft);
  transform: translateY(-2px);
}

.bento-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  background: var(--vp-c-brand-soft);
  color: var(--vp-c-brand-1);
  border: 1px solid color-mix(in srgb, var(--vp-c-brand-1) 25%, transparent);
}

.bento-card strong {
  font-family: var(--rvc-font-display);
  font-size: 17px;
  font-weight: 600;
  letter-spacing: -0.02em;
  color: var(--vp-c-text-1);
}

.bento-card p {
  margin: 0;
  font-size: 14px;
  line-height: 1.6;
  color: var(--vp-c-text-2);
}

@media (max-width: 767px) {
  .bento-grid {
    grid-template-columns: 1fr;
  }
  .bento-card {
    padding: 16px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .bento-card {
    transition: none;
  }
  .bento-card:hover {
    transform: none;
  }
}
</style>
