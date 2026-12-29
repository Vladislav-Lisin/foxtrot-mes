<script setup lang="ts">
const { activeFilter, searchTag, searchChat } = useChats();

const filterOptions = [
  { key: "all", label: "Все" },
  { key: "personal", label: "Личные" },
  { key: "servers", label: "Сервера" },
] as const;
const filterTrack = ref<HTMLElement | null>(null);
const dragPosition = ref<number | null>(null);
const selectedIndex = computed(() => Math.max(0, filterOptions.findIndex(o => o.key === activeFilter.value)));
let drag: { pointerId: number; startX: number; startIndex: number; width: number; moved: boolean } | null = null;
let suppressClick = false;
function startDrag(event: PointerEvent, index: number) {
  suppressClick = false;
  if (index !== selectedIndex.value || !event.isPrimary || event.button !== 0 || !filterTrack.value) return;
  const width = (filterTrack.value.clientWidth - 8) / filterOptions.length;
  if (width <= 0) return;
  drag = { pointerId: event.pointerId, startX: event.clientX, startIndex: index, width, moved: false };
  filterTrack.value.setPointerCapture(event.pointerId);
}
function moveDrag(event: PointerEvent) {
  if (!drag || drag.pointerId !== event.pointerId) return;
  const delta = event.clientX - drag.startX;
  if (Math.abs(delta) > 4) drag.moved = true;
  if (drag.moved) dragPosition.value = Math.max(0, Math.min(filterOptions.length - 1, drag.startIndex + delta / drag.width));
}
function finishDrag(event: PointerEvent, cancelled = false) {
  if (!drag || drag.pointerId !== event.pointerId) return;
  if (!cancelled) moveDrag(event);
  if (!cancelled && drag.moved) {
    const option = filterOptions[Math.round(dragPosition.value ?? drag.startIndex)];
    if (option) activeFilter.value = option.key;
  }
  suppressClick = drag.moved;
  drag = null;
  dragPosition.value = null;
  if (filterTrack.value?.hasPointerCapture(event.pointerId)) filterTrack.value.releasePointerCapture(event.pointerId);
}
function selectFilter(event: MouseEvent, key: typeof filterOptions[number]['key']) {
  if (suppressClick && event.detail !== 0) { suppressClick = false; return; }
  activeFilter.value = key;
}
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
  <div ref="filterTrack" class="glass-filter" :class="{ dragging: dragPosition !== null }"
       @pointermove="moveDrag" @pointerup="finishDrag($event)"
       @pointercancel="finishDrag($event, true)" @lostpointercapture="finishDrag($event, true)" role="group" aria-label="Фильтр чатов"
       :style="{ '--selected': dragPosition ?? selectedIndex }">
    <span class="glass-selection" aria-hidden="true" />
    <button v-for="(option, index) in filterOptions" :key="option.key" type="button"
            :aria-pressed="activeFilter === option.key" @pointerdown="startDrag($event, index)" @click="selectFilter($event, option.key)">
      {{ option.label }}
    </button>
  </div>
</template>

<style scoped>
.glass-filter {
  position:relative; isolation:isolate; display:grid; grid-template-columns:repeat(3,minmax(0,1fr));
  padding:4px; background:linear-gradient(145deg,#ffffff13,#ffffff03),var(--paper-3);
  border:1px solid var(--rule-strong); border-radius:calc(var(--ui-radius)*2.5);
  box-shadow:inset 0 1px 0 #ffffff20,0 3px 10px #00000012;
  backdrop-filter:blur(18px) saturate(135%);
}
.glass-selection {
  position:absolute; z-index:-1; left:4px; top:4px; bottom:4px; width:calc((100% - 8px)/3);
  border-radius:calc(var(--ui-radius)*2); background:linear-gradient(145deg,#ffffff22,#ffffff08),var(--paper-4);
  border:1px solid var(--rule-strong); box-shadow:inset 0 1px 0 #ffffff30,0 2px 6px #0002;
  transform:translateX(calc(var(--selected)*100%)); transition:transform .38s cubic-bezier(.2,.8,.2,1);
}
button { padding:8px 2px; min-width:0; font-size:13px; font-weight:500; color:var(--ink-2); cursor:pointer; }
button[aria-pressed="true"] { color:var(--ink-1); cursor:grab; touch-action:none; }
button { user-select:none; }
button:focus-visible { outline:2px solid var(--ink-2); outline-offset:-3px; border-radius:calc(var(--ui-radius)*2); }
.dragging, .dragging button { cursor:grabbing; }
.dragging .glass-selection { transition:none; }
@media(prefers-reduced-motion:reduce) { .glass-selection { transition:none; } }
</style>
