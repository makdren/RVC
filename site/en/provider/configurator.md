---
aside: false
description: Configure your RVC provider card and generate subscription response headers for Remnawave.
---

<script setup>
import ProviderConfigurator from '../../.vitepress/theme/ProviderConfigurator.vue'
</script>

# Subscription Configurator

Configure your provider title, announcement, and subscription URLs. Copy the generated headers into **Subscription → Settings → Response headers** in Remnawave. Everything runs locally in your browser.

<ProviderConfigurator />

See the [response headers reference](/en/provider/headers) for all supported RVC subscription settings. To serve full Xray configurations, configure [Response Rules](/en/provider/#response-rules).
