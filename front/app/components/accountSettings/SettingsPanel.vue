<script setup lang="ts">
import ProfileSettings from "./ProfileSettings.vue";
import SupportPanel from "./SupportPanel.vue";
import ChatSettings from "./ChatSettings.vue";
import PrivacySettings from "./PrivacySettings.vue";

const sections = [
  { title: "Профиль", icon: "i-lucide-user-round", panel: ProfileSettings },
  { title: "Чаты", icon: "i-lucide-message-square", panel: ChatSettings },
  { title: "Приватность", icon: "i-lucide-shield", panel: PrivacySettings },
  { title: "Поддержка", icon: "i-lucide-life-buoy", panel: SupportPanel },
] as const;
const selected = ref(0);
const emit = defineEmits(["close"]);
</script>

<template>
  <header class="settings-header flex shrink-0 items-center justify-between py-3 pl-5 pr-3">
    <h2 class="text-lg font-semibold tracking-tight">Настройки</h2>
    <UButton aria-label="Закрыть настройки" icon="i-lucide-x" color="neutral" variant="ghost" @click="emit('close')" />
  </header>
  <div class="settings-body">
    <nav aria-label="Разделы настроек">
      <button v-for="(section, i) in sections" :key="section.title" type="button"
              :aria-current="selected === i ? 'page' : undefined" @click="selected = i">
        <UIcon :name="section.icon" class="size-[1.12rem] shrink-0" />
        {{ section.title }}
      </button>
    </nav>
    <section :key="selected" class="min-w-0 overflow-y-auto overscroll-contain p-3 sm:p-5" :aria-label="sections[selected]?.title">
      <component :is="sections[selected]?.panel" />
    </section>
  </div>
</template>

<style scoped>
.settings-header { border-bottom:1px solid color-mix(in srgb, var(--rule) 65%, transparent); background:rgb(255 255 255 / 3%); }
.settings-body { display:grid; grid-template-columns: minmax(12rem, 24%) minmax(0,1fr); min-height:0; flex:1; }
nav { display:grid; align-content:start; gap:.25rem; padding:1rem .7rem; border-right:1px solid var(--rule); background:rgb(255 255 255 / 3%); }
nav button {
  display:flex; align-items:center; gap:.65rem; padding:.7rem .8rem; min-width:0;
  border-radius:calc(var(--ui-radius) * 1.5); font-size:.875rem; font-weight:500;
  cursor:pointer; color:var(--ink-2); transition:background-color .14s, color .14s;
}
nav button:hover { color:var(--ink-1); background:color-mix(in srgb, var(--ink-1) 6%, transparent); }
nav button[aria-current] { color:var(--accent); background:linear-gradient(145deg, rgb(255 255 255 / 10%), transparent 72%), var(--accent-soft); box-shadow:inset 0 0 0 1px var(--accent-line), inset 0 1px 0 rgb(255 255 255 / 18%); font-weight:600; }
@media (max-width: 760px) {
  .settings-body { grid-template-columns:1fr; grid-template-rows:auto minmax(0,1fr); }
  nav { grid-template-columns:repeat(2,minmax(0,1fr)); padding:.5rem; border-right:0; border-bottom:1px solid var(--rule); }
  nav button { font-size:clamp(12px,3.55vw,.875rem); gap:.4rem; padding:.55rem .4rem; justify-content:center; }
}
</style>
