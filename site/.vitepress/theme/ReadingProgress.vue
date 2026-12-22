<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useData } from 'vitepress'

const { frontmatter } = useData()
const isHome = computed(() => frontmatter.value?.layout === 'home')
const progress = ref(0)
let raf = 0

function update() {
  raf = 0
  const el = document.documentElement
  const total = el.scrollHeight - window.innerHeight
  progress.value = total > 0 ? Math.min(1, Math.max(0, window.scrollY / total)) : 0
}

function onScroll() {
  if (!raf) raf = requestAnimationFrame(update)
}

onMounted(() => {
  update()
  window.addEventListener('scroll', onScroll, { passive: true })
  window.addEventListener('resize', onScroll, { passive: true })
})

onUnmounted(() => {
  if (raf) cancelAnimationFrame(raf)
  window.removeEventListener('scroll', onScroll)
  window.removeEventListener('resize', onScroll)
})
</script>

<template>
  <div v-if="!isHome" class="rvc-reading-progress" aria-hidden="true">
    <div class="rvc-reading-fill" :style="{ transform: `scaleX(${progress})` }" />
  </div>
</template>

<style scoped>
.rvc-reading-progress {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  height: 2px;
  z-index: 60;
  pointer-events: none;
}

.rvc-reading-fill {
  width: 100%;
  height: 100%;
  transform-origin: left center;
  background: var(--vp-c-brand-1);
  transition: transform 80ms linear;
}

@media (prefers-reduced-motion: reduce) {
  .rvc-reading-fill {
    transition: none;
  }
}
</style>
