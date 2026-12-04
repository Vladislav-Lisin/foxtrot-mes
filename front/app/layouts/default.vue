<script setup lang="ts">
const route = useRoute();
const { background, wallpaper } = useWallpaper();

const isPanel = computed(() => route.path === "/user/panel");
const wallpaperStyle = computed(() => (isPanel.value
  ? { backgroundImage: background.value }
  : {}));
</script>

<template>
  <div class="ft-wallpaper min-h-dvh bg-[var(--paper-0)] bg-cover bg-center text-[var(--ink-1)]" :data-wallpaper="isPanel ? wallpaper : 'paper'" :style="wallpaperStyle">
    <CallIncomingCallBanner />
    <slot />
  </div>
</template>
