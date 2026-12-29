<script setup lang="ts">
const route = useRoute();
const { background, wallpaper } = useWallpaper();

// Apply browser preferences after hydration so server-rendered paper cannot remain underneath.
const ready = ref(false);
onMounted(() => { ready.value = true; });
const isPanel = computed(() => ready.value && route.path === "/user/panel");
const wallpaperStyle = computed(() => (isPanel.value
  ? { backgroundImage: background.value }
  : {}));
</script>

<template>
  <div class="ft-wallpaper min-h-dvh bg-[var(--paper-0)] bg-cover bg-center text-[var(--ink-1)]" :data-wallpaper="isPanel ? wallpaper : 'paper'" :style="wallpaperStyle">
    <PulseWave v-if="isPanel && wallpaper === 'pulse'" class="panel-pulse" />
    <CallIncomingCallBanner />
    <slot />
  </div>
</template>

<style scoped>
.panel-pulse {
  position:fixed; z-index:-1; pointer-events:none; top:50%; left:50%;
  width:min(99vw, 94dvh, 960px); transform:translate(-50%, -50%);
}
@media (min-width: 48rem) {
  .panel-pulse { left:calc(50% + clamp(8.5rem, 13vw, 11.5rem)); width:min(calc(100vw - clamp(17rem, 26vw, 23rem)), 96dvh, 960px); }
}
</style>
