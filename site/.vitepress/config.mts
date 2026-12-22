import { defineConfig } from 'vitepress'

const repo = 'https://github.com/makdren/RVC'
const site = 'https://rvc.rowny.shop'

export default defineConfig({
  title: 'RVC',
  base: '/',
  cleanUrls: true,
  lastUpdated: true,
  sitemap: { hostname: site },
  appearance: 'dark',
  head: [
    ['link', { rel: 'icon', type: 'image/svg+xml', href: '/logo.svg' }],
    ['meta', { name: 'theme-color', content: '#09090B' }],
    ['link', { rel: 'preconnect', href: 'https://fonts.googleapis.com' }],
    ['link', { rel: 'preconnect', href: 'https://fonts.gstatic.com', crossorigin: '' }],
    ['link', { rel: 'stylesheet', href: 'https://fonts.googleapis.com/css2?family=IBM+Plex+Mono:wght@400;500;600&family=Onest:wght@400;500;600;700&family=Space+Grotesk:wght@500;600;700&display=swap' }],
    ['meta', { name: 'yandex-verification', content: '3691c7dbe36409ee' }],
    ['meta', { property: 'og:title', content: 'RVC — VPN client for Android, TV, Windows & Linux' }],
    ['meta', { property: 'og:type', content: 'website' }],
    ['meta', { property: 'og:description', content: 'Fast open-source VPN client for Android, Android TV, Windows, and Linux: Xray-core, xray-rust, AmneziaWG, Veil, and Remnawave subscriptions.' }],
  ],
  // Canonical URL matches sitemap.xml (no .html or index).
  transformPageData(pageData) {
    const path = pageData.relativePath.replace(/(^|\/)index\.md$/, '$1').replace(/\.md$/, '')
    const url = `${site}/${path}`
    pageData.frontmatter.head ??= []
    pageData.frontmatter.head.push(
      ['link', { rel: 'canonical', href: url }],
      ['meta', { property: 'og:url', content: url }],
    )
  },
  locales: {
    root: {
      label: 'Русский',
      lang: 'ru-RU',
      description: 'VPN-клиент для Android, Android TV, Windows и Linux: подписки Remnawave, Xray-core, xray-rust, AmneziaWG, Veil.',
      themeConfig: {
        nav: [
          { text: 'Документация', link: '/guide/', activeMatch: '/guide/' },
          { text: 'Провайдерам', link: '/provider/', activeMatch: '/provider/' },
          { text: 'Разработчикам', link: '/dev/build', activeMatch: '/dev/' },
          { text: 'Помощь', link: '/guide/faq' },
          { text: 'Скачать', link: '/#download' },
        ],
        sidebar: {
          '/guide/': [
            {
              text: 'Устройства',
              items: [
                { text: 'Android', link: '/guide/' },
                { text: 'Android TV', link: '/guide/android-tv' },
                { text: 'Windows', link: '/guide/windows' },
                { text: 'Linux', link: '/guide/linux' },
              ],
            },
            {
              text: 'Возможности и настройка',
              items: [
                { text: 'Локации и пинг', link: '/guide/locations' },
                { text: 'Маршрутизация и приложения', link: '/guide/routing' },
                { text: 'Режим прокси', link: '/guide/proxy' },
                { text: 'Белые списки (БС)', link: '/guide/whitelist' },
                { text: 'Быстрый доступ (Android)', link: '/guide/quick-access' },
                { text: 'Обновления и магазины', link: '/guide/updates' },
              ],
            },
            {
              text: 'Справка',
              items: [
                { text: 'Частые вопросы', link: '/guide/faq' },
                { text: 'История изменений', link: '/changelog' },
              ],
            },
          ],
          '/changelog': [
            {
              text: 'Устройства',
              items: [
                { text: 'Android', link: '/guide/' },
                { text: 'Android TV', link: '/guide/android-tv' },
                { text: 'Windows', link: '/guide/windows' },
                { text: 'Linux', link: '/guide/linux' },
              ],
            },
            {
              text: 'Возможности и настройка',
              items: [
                { text: 'Локации и пинг', link: '/guide/locations' },
                { text: 'Маршрутизация и приложения', link: '/guide/routing' },
                { text: 'Режим прокси', link: '/guide/proxy' },
                { text: 'Белые списки (БС)', link: '/guide/whitelist' },
                { text: 'Быстрый доступ (Android)', link: '/guide/quick-access' },
                { text: 'Обновления и магазины', link: '/guide/updates' },
              ],
            },
            {
              text: 'Справка',
              items: [
                { text: 'Частые вопросы', link: '/guide/faq' },
                { text: 'История изменений', link: '/changelog' },
              ],
            },
          ],
          '/provider/': [
            {
              text: 'Провайдерам',
              items: [
                { text: 'Настройка Remnawave', link: '/provider/' },
                { text: 'Карточка RVC на странице подписки', link: '/provider/remnawave-app' },
                { text: 'Конфигуратор подписки', link: '/provider/configurator' },
                { text: 'Запрос подписки и HWID', link: '/provider/subscription' },
                { text: 'Заголовки ответа', link: '/provider/headers' },
                { text: 'Ссылки серверов', link: '/provider/links' },
                { text: 'Профили маршрутизации', link: '/provider/routing' },
                { text: 'Deep links', link: '/provider/deeplinks' },
                { text: 'Push-уведомления', link: '/provider/notifications' },
              ],
            },
          ],
          '/dev/': [
            {
              text: 'Разработчикам',
              items: [
                { text: 'Сборка и выпуск', link: '/dev/build' },
                { text: 'Устройство приложения', link: '/dev/architecture' },
                { text: 'Безопасность', link: '/dev/security' },
                { text: 'Ограничения', link: '/dev/limitations' },
                { text: 'Производительность и сравнение', link: '/dev/performance' },
                { text: 'Статистика', link: '/dev/stats' },
              ],
            },
          ],
        },
        editLink: {
          pattern: `${repo}/edit/main/site/:path`,
          text: 'Предложить правку',
        },
        outline: { level: [2, 3], label: 'На этой странице' },
        docFooter: { prev: 'Назад', next: 'Дальше' },
        lastUpdated: { text: 'Обновлено' },
        darkModeSwitchLabel: 'Тема',
        lightModeSwitchTitle: 'Светлая тема',
        darkModeSwitchTitle: 'Тёмная тема',
        sidebarMenuLabel: 'Меню',
        returnToTopLabel: 'Наверх',
        langMenuLabel: 'Язык',
        notFound: {
          title: 'Страница не найдена',
          quote: 'Такой страницы нет — возможно, её переименовали.',
          linkText: 'На главную',
        },
        footer: {
          message: 'GPL-3.0 · Xray-core & xray-rust (MPL-2.0), amneziawg-go (MIT) · <a href="https://t.me/rvcapp">чат в Telegram</a>',
          copyright: 'RVC',
        },
      },
    },
    en: {
      label: 'English',
      lang: 'en-US',
      link: '/en/',
      description: 'Open-source VPN client for Android, Android TV, Windows, and Linux: Remnawave subscriptions, Xray-core, xray-rust, AmneziaWG, Veil.',
      themeConfig: {
        nav: [
          { text: 'Docs', link: '/en/guide/', activeMatch: '/en/guide/' },
          { text: 'Providers', link: '/en/provider/', activeMatch: '/en/provider/' },
          { text: 'Developers', link: '/en/dev/build', activeMatch: '/en/dev/' },
          { text: 'FAQ', link: '/en/guide/faq' },
          { text: 'Download', link: '/en/#download' },
        ],
        sidebar: {
          '/en/guide/': [
            {
              text: 'Devices',
              items: [
                { text: 'Android', link: '/en/guide/' },
                { text: 'Android TV', link: '/en/guide/android-tv' },
                { text: 'Windows', link: '/en/guide/windows' },
                { text: 'Linux', link: '/en/guide/linux' },
              ],
            },
            {
              text: 'Features & Settings',
              items: [
                { text: 'Locations & Ping', link: '/en/guide/locations' },
                { text: 'Routing & Per-App VPN', link: '/en/guide/routing' },
                { text: 'Proxy Mode', link: '/en/guide/proxy' },
                { text: 'Whitelist Detector', link: '/en/guide/whitelist' },
                { text: 'Quick Access (Android)', link: '/en/guide/quick-access' },
                { text: 'Updates & App Stores', link: '/en/guide/updates' },
              ],
            },
            {
              text: 'Help',
              items: [
                { text: 'FAQ', link: '/en/guide/faq' },
                { text: 'Changelog', link: '/en/changelog' },
              ],
            },
          ],
          '/en/changelog': [
            {
              text: 'Devices',
              items: [
                { text: 'Android', link: '/en/guide/' },
                { text: 'Android TV', link: '/en/guide/android-tv' },
                { text: 'Windows', link: '/en/guide/windows' },
                { text: 'Linux', link: '/en/guide/linux' },
              ],
            },
            {
              text: 'Features & Settings',
              items: [
                { text: 'Locations & Ping', link: '/en/guide/locations' },
                { text: 'Routing & Per-App VPN', link: '/en/guide/routing' },
                { text: 'Proxy Mode', link: '/en/guide/proxy' },
                { text: 'Whitelist Detector', link: '/en/guide/whitelist' },
                { text: 'Quick Access (Android)', link: '/en/guide/quick-access' },
                { text: 'Updates & App Stores', link: '/en/guide/updates' },
              ],
            },
            {
              text: 'Help',
              items: [
                { text: 'FAQ', link: '/en/guide/faq' },
                { text: 'Changelog', link: '/en/changelog' },
              ],
            },
          ],
          '/en/provider/': [
            {
              text: 'For Providers',
              items: [
                { text: 'Remnawave Setup', link: '/en/provider/' },
                { text: 'RVC Card on Subscription Page', link: '/en/provider/remnawave-app' },
                { text: 'Subscription Configurator', link: '/en/provider/configurator' },
                { text: 'Subscription Request & HWID', link: '/en/provider/subscription' },
                { text: 'Response Headers', link: '/en/provider/headers' },
                { text: 'Server Links', link: '/en/provider/links' },
                { text: 'Routing Profiles', link: '/en/provider/routing' },
                { text: 'Deep Links', link: '/en/provider/deeplinks' },
                { text: 'Push Notifications', link: '/en/provider/notifications' },
              ],
            },
          ],
          '/en/dev/': [
            {
              text: 'For Developers',
              items: [
                { text: 'Build & Release', link: '/en/dev/build' },
                { text: 'Architecture', link: '/en/dev/architecture' },
                { text: 'Security', link: '/en/dev/security' },
                { text: 'Limitations', link: '/en/dev/limitations' },
                { text: 'Performance & Benchmarks', link: '/en/dev/performance' },
                { text: 'Stats', link: '/en/dev/stats' },
              ],
            },
          ],
        },
        editLink: {
          pattern: `${repo}/edit/main/site/:path`,
          text: 'Edit this page on GitHub',
        },
        outline: { level: [2, 3], label: 'On this page' },
        docFooter: { prev: 'Previous', next: 'Next' },
        lastUpdated: { text: 'Updated' },
        darkModeSwitchLabel: 'Theme',
        lightModeSwitchTitle: 'Light mode',
        darkModeSwitchTitle: 'Dark mode',
        sidebarMenuLabel: 'Menu',
        returnToTopLabel: 'Back to top',
        langMenuLabel: 'Language',
        notFound: {
          title: 'Page not found',
          quote: 'This page does not exist or may have been moved.',
          linkText: 'Go home',
        },
        footer: {
          message: 'GPL-3.0 · Xray-core & xray-rust (MPL-2.0), amneziawg-go (MIT) · <a href="https://t.me/rvcapp">Telegram chat</a>',
          copyright: 'RVC',
        },
      },
    },
  },
  themeConfig: {
    logo: '/logo.svg',
    siteTitle: 'RVC',
    socialLinks: [
      { icon: 'telegram', link: 'https://t.me/rvcapp', ariaLabel: 'Telegram chat' },
      { icon: 'github', link: repo },
    ],
    search: {
      provider: 'local',
      options: {
        locales: {
          root: {
            translations: {
              button: { buttonText: 'Поиск', buttonAriaLabel: 'Поиск' },
              modal: {
                displayDetails: 'Подробнее',
                resetButtonTitle: 'Сбросить',
                backButtonTitle: 'Закрыть',
                noResultsText: 'Ничего не найдено',
                footer: { selectText: 'выбрать', navigateText: 'перейти', closeText: 'закрыть' },
              },
            },
          },
          en: {
            translations: {
              button: { buttonText: 'Search', buttonAriaLabel: 'Search' },
              modal: {
                displayDetails: 'Details',
                resetButtonTitle: 'Reset',
                backButtonTitle: 'Close',
                noResultsText: 'No results found',
                footer: { selectText: 'select', navigateText: 'navigate', closeText: 'close' },
              },
            },
          },
        },
      },
    },
  },
})
