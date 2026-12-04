<script setup lang="ts">
const { activeFilter, searchTag, searchChat } = useChats();

const filterOptions = [
  { key: "all", label: "Все" },
  { key: "personal", label: "Личные" },
  { key: "servers", label: "Сервера" },
] as const;
let searchTimeout: ReturnType<typeof setTimeout> | null = null;

// "@тег" - точный поиск по бэкенду среди всех пользователей платформы (см. searchChat).
// Без "@" - обычное имя, ищем только среди уже существующих чатов - это чисто локальный
// фильтр (см. filteredChats в useChats.ts), к бэкенду вообще не обращаемся.
const trySearchOnEnter = () => {
  if (!searchTag.value.trim().startsWith("@")) return;
  if (searchTimeout) {
    clearTimeout(searchTimeout);
    searchTimeout = null;
  }
  searchChat();
};

watch(searchTag, (value) => {
  if (searchTimeout) clearTimeout(searchTimeout);
  if (!value.trim().startsWith("@")) {
    searchTimeout = null;
    return;
  }

  searchTimeout = setTimeout(() => {
    searchChat();
  }, 300);
});
</script>

<template>
  <UInput
    icon="i-lucide-search"
    size="md"
    variant="outline"
    v-model="searchTag"
    placeholder="Поиск или @тег"
    aria-label="Поиск по чатам или @тег"
    @keyup.enter="trySearchOnEnter()"
  />
  <div class="flex gap-0.5 rounded-full border border-[var(--rule)] bg-[var(--paper-4)] p-0.5" role="group" aria-label="Фильтр чатов">
    <button
      v-for="option in filterOptions"
      :key="option.key"
      type="button"
      class="flex-1 rounded-full px-2 py-2 text-[13px] font-medium transition-colors"
      :class="activeFilter === option.key
        ? 'bg-[var(--paper-3)] text-[var(--ink-1)] shadow-[var(--shadow-1)]'
        : 'text-[var(--ink-2)] hover:text-[var(--ink-1)]'"
      :aria-pressed="activeFilter === option.key"
      @click="activeFilter = option.key"
    >
      {{ option.label }}
    </button>
  </div>
</template>
