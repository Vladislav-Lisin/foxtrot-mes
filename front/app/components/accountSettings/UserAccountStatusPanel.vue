<script setup lang="ts">
import SettingsPanel from "./SettingsPanel.vue";
import GroupCreationForm from "../chatNavigation/GroupCreationForm.vue";
import { apiBase } from "~/api/apiBase";

const isSettingsOpen = ref(false);
const isCreateGroup = ref(false);
const { user } = useUserState();
const { startStandaloneCall } = useCall();
const toast = useToast();
const startingCall = ref(false);
const colorMode = useColorMode();
const isDark = computed(() => colorMode.value === "dark");
const toggleTheme = () => {
  colorMode.preference = isDark.value ? "light" : "dark";
};

defineProps({
  userID: String,
});

// Встреча без общего чата (как в Zoom) - joinExistingCall на /call/[callId]
// принимает любой валидный callId, так что ссылка на комнату и есть "ссылка на конференцию".
const startConference = async () => {
  startingCall.value = true;
  try {
    const call = await startStandaloneCall();
    const link = `${location.origin}/call/${call.callId}`;
    try {
      await navigator.clipboard.writeText(link);
      toast.add({ title: "Конференция создана", description: "Ссылка скопирована в буфер обмена", color: "success" });
    } catch {
      toast.add({ title: "Конференция создана", description: link, color: "success" });
    }
    await navigateTo(`/call/${call.callId}`);
  } catch (e) {
    toast.add({
      title: "Не удалось начать конференцию",
      description: e instanceof Error ? e.message : String(e),
      color: "error",
    });
  } finally {
    startingCall.value = false;
  }
};
</script>

<template>
  <aside class="account-panel mt-auto shrink-0 border-t border-[var(--rule)] bg-transparent p-3">
    <!-- Верхняя часть -->
    <!-- Профиль зависит от пользователя, которого на сервере ещё нет (он грузится в браузере),
         поэтому рендерим только на клиенте - иначе после F5 Vue оставляет серверную заглушку. -->
    <ClientOnly>
      <div class="account-panel-content flex items-center gap-3">
        <div class="account-panel-profile flex min-w-0 flex-1 items-center gap-3">
        <img
          :src="user?.avatarUrl ? `${apiBase()}${user.avatarUrl}` : '/ava.jpg'"
          class="h-11 w-11 shrink-0 rounded-full object-cover"
          alt="avatar"
        >
        <div class="flex min-w-0 flex-col">
          <span class="truncate text-sm font-semibold text-[var(--ink-1)]">{{ user?.username }}</span>
          <span class="truncate text-sm text-[var(--ink-2)]"> @{{ user?.tag }} </span>
        </div>
        </div>
        <div class="account-panel-actions flex shrink-0 items-center">
        <UButton color="neutral" variant="ghost" icon="i-lucide-video" aria-label="Начать конференцию" title="Начать конференцию" :loading="startingCall" @click="startConference" />
        <UButton color="neutral" variant="ghost" icon="i-lucide-users-round" aria-label="Создать группу" title="Создать группу" @click="isCreateGroup = true" />
        <UButton v-if="user?.platformRole === 'ADMIN'" color="neutral" variant="ghost" icon="i-lucide-shield" aria-label="Админ-панель" title="Админ-панель" to="/admin" />
        <UButton color="neutral" variant="ghost" icon="i-lucide-settings" aria-label="Настройки" title="Настройки" @click="isSettingsOpen = true" />
        <UButton color="neutral" variant="ghost" :icon="isDark ? 'i-lucide-sun' : 'i-lucide-moon'" :aria-label="isDark ? 'Включить светлую тему' : 'Включить тёмную тему'" @click="toggleTheme" />
        </div>
      </div>
      <template #fallback>
        <div class="flex items-center gap-3">
          <div class="h-11 w-11 rounded-full bg-[var(--paper-4)]" />
          <div class="h-4 w-24 rounded bg-[var(--paper-4)]" />
        </div>
      </template>
    </ClientOnly>

    <UModal
      v-model:open="isSettingsOpen"
      title="Настройки"
      :ui="{ content: 'ft-settings-glass max-w-4xl w-[calc(100%-1rem)] h-[min(90dvh,48rem)] overflow-hidden flex flex-col', overlay: 'bg-black/25' }"
    >
      <template #content>
        <SettingsPanel @close="isSettingsOpen = false" />
      </template>
    </UModal>

    <UModal v-model:open="isCreateGroup" title="Группа" :ui="{ content: 'max-w-md w-full' }">
      <template #content>
        <GroupCreationForm @close="isCreateGroup = false" />
      </template>
    </UModal>
  </aside>
</template>

<style scoped>
.account-panel { container-type: inline-size; }
@container (max-width: 330px) {
  .account-panel-content { flex-direction: column-reverse; align-items: stretch; gap: 8px; }
  .account-panel-actions { justify-content: space-around; }
}
</style>
