import { h } from 'vue'
import DefaultTheme from 'vitepress/theme'
import type { Theme } from 'vitepress'
import DownloadList from './DownloadList.vue'
import HeroDownload from './HeroDownload.vue'
import WindowsDownload from './WindowsDownload.vue'
import LinuxDownload from './LinuxDownload.vue'
// Для мгновенного отката на прежнее оформление замените './custom.css' на './custom-legacy.css'.
import './custom.css'

export default {
  extends: DefaultTheme,
  // Кнопка «Скачать» с прямой ссылкой на APK — прямо в шапке главной страницы.
  Layout: () => h(DefaultTheme.Layout, null, { 'home-hero-info-after': () => h(HeroDownload) }),
  enhanceApp({ app }) {
    app.component('DownloadList', DownloadList)
    app.component('WindowsDownload', WindowsDownload)
    app.component('LinuxDownload', LinuxDownload)
  },
} satisfies Theme
