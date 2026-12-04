<script setup lang="ts">
const colorMode = useColorMode();
const { user } = useUserState();
const isWsConnected = useState<boolean>("wsConnected", () => false);

const isDark = computed(() => colorMode.value === "dark");
const statusLabel = computed(() => (isWsConnected.value ? "На связи" : "Нет связи"));

const toggleTheme = () => {
  colorMode.preference = isDark.value ? "light" : "dark";
};
</script>

<template>
  <header class="sticky top-0 z-50 flex h-12 items-center border-b border-[var(--rule)] ft-topbar px-3">
    <NuxtLink
      to="/user/panel"
      class="absolute left-1/2 top-1/2 -translate-x-1/2 -translate-y-1/2"
      aria-label="Foxtrot — на главную"
      :title="user ? statusLabel : 'Foxtrot'"
    >
      <img src="/fox.png" alt="Foxtrot" class="h-8 w-8">
      <span
        v-if="user"
        class="absolute -bottom-0.5 -right-0.5 h-2 w-2 rounded-full border-2 border-[var(--paper-1)]"
        :class="isWsConnected ? 'bg-[var(--ok)]' : 'bg-[var(--err)]'"
        :title="statusLabel"
      />
    </NuxtLink>

    <span class="flex-1" />

    <ClientOnly>
      <UButton
        color="neutral"
        variant="ghost"
        :icon="isDark ? 'i-lucide-sun' : 'i-lucide-moon'"
        :aria-label="isDark ? 'Включить светлую тему' : 'Включить тёмную тему'"
        :title="isDark ? 'Светлая тема' : 'Тёмная тема'"
        @click="toggleTheme"
      />
      <template #fallback>
        <span class="h-8 w-8" aria-hidden="true" />
      </template>
    </ClientOnly>
  </header>
</template>
