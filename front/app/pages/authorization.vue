<script setup lang="ts">
const mode = ref<"login" | "registration">("login");
const colorMode = useColorMode();
const isDark = computed(() => colorMode.value === "dark");
const toggleTheme = () => {
  colorMode.preference = isDark.value ? "light" : "dark";
};
</script>

<template>
  <div class="relative mx-auto mt-8 flex w-full max-w-md flex-col items-center px-4 pb-16">
    <UButton
      class="absolute right-4 top-0"
      color="neutral"
      variant="ghost"
      :icon="isDark ? 'i-lucide-sun' : 'i-lucide-moon'"
      :aria-label="isDark ? 'Включить светлую тему' : 'Включить тёмную тему'"
      :title="isDark ? 'Светлая тема' : 'Тёмная тема'"
      @click="toggleTheme"
    />
    <div class="mb-5 flex w-full flex-col items-center gap-1.5 text-center">
      <img src="/fox.png" alt="" class="h-16 w-16">
      <span class="text-2xl font-bold tracking-tight text-[var(--ink-1)]">Foxtrot</span>
      <p class="text-sm text-[var(--ink-2)]">
        Приватный мессенджер с видеосвязью
      </p>
    </div>

    <div class="mb-4 flex w-full gap-1 rounded-lg border border-[var(--rule)] bg-[var(--paper-1)] p-1" role="group" aria-label="Вход или регистрация">
      <button
        type="button"
        class="flex-1 rounded-md px-3 py-1.5 text-sm font-medium transition-colors"
        :class="mode === 'login' ? 'bg-[var(--paper-3)] text-[var(--ink-1)] shadow-[var(--shadow-1)]' : 'text-[var(--ink-2)] hover:text-[var(--ink-1)]'"
        :aria-pressed="mode === 'login'"
        @click="mode = 'login'"
      >
        Вход
      </button>
      <button
        type="button"
        class="flex-1 rounded-md px-3 py-1.5 text-sm font-medium transition-colors"
        :class="mode === 'registration' ? 'bg-[var(--paper-3)] text-[var(--ink-1)] shadow-[var(--shadow-1)]' : 'text-[var(--ink-2)] hover:text-[var(--ink-1)]'"
        :aria-pressed="mode === 'registration'"
        @click="mode = 'registration'"
      >
        Регистрация
      </button>
    </div>

    <LoginForm v-if="mode === 'login'" />
    <RegistrationForm v-else />
  </div>
</template>
