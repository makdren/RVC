import { h } from 'vue'
import DefaultTheme from 'vitepress/theme'
import type { Theme } from 'vitepress'
import DownloadList from './DownloadList.vue'
import DownloadHub from './DownloadHub.vue'
import FeatureBento from './FeatureBento.vue'
import HeroDownload from './HeroDownload.vue'
import PlatformGrid from './PlatformGrid.vue'
import WindowsDownload from './WindowsDownload.vue'
import LinuxDownload from './LinuxDownload.vue'
import MacosDownload from './MacosDownload.vue'
import ReadingProgress from './ReadingProgress.vue'
// Для мгновенного отката на прежнее оформление замените './custom.css' на './custom-legacy.css'.
import './custom.css'

export default {
  extends: DefaultTheme,
  Layout: () =>
    h(DefaultTheme.Layout, null, {
      'layout-top': () => h(ReadingProgress),
      'home-hero-info-after': () => h(HeroDownload),
    }),
  enhanceApp({ app }) {
    app.component('DownloadList', DownloadList)
    app.component('PlatformGrid', PlatformGrid)
    app.component('DownloadHub', DownloadHub)
    app.component('FeatureBento', FeatureBento)
    app.component('WindowsDownload', WindowsDownload)
    app.component('LinuxDownload', LinuxDownload)
    app.component('MacosDownload', MacosDownload)
  },
} satisfies Theme
