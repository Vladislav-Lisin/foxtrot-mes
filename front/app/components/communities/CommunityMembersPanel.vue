<script setup lang="ts">
import { mediaUrl } from "~/api/apiBase";
const { selected, members, setRole } = useCommunities();
const { user } = useUserState();
const open = useState("community-members-panel-open", () => false);
const error = ref("");
const role = computed(() => members.value.find(member => member.id === user.value?.id)?.role);
async function changeRole(id: string, event: Event) {
  error.value = "";
  try { await setRole(id, (event.target as HTMLSelectElement).value as "ADMIN" | "MEMBER"); }
  catch (e) { error.value = e instanceof Error ? e.message : "Не удалось изменить роль"; }
}
</script>
<template>
  <aside v-if="open && selected" class="ft-panel-sidebar absolute inset-y-2 right-2 z-30 flex w-[min(82vw,19rem)] flex-col overflow-hidden rounded-2xl border border-[var(--rule)] shadow-[var(--shadow-float)] md:static md:z-auto md:w-64 md:shrink-0" aria-label="Участники сервера">
    <header class="flex items-center gap-2 border-b border-[var(--rule)] px-4 py-3"><div class="min-w-0 flex-1"><h2 class="font-semibold">Участники</h2><p class="truncate text-xs text-[var(--ink-2)]">{{ selected.name }} · {{ members.length }}</p></div><UButton icon="i-lucide-x" color="neutral" variant="ghost" aria-label="Закрыть список участников" @click="open = false" /></header>
    <div class="min-h-0 flex-1 space-y-1 overflow-y-auto p-3">
      <p v-if="error" role="alert" class="p-2 text-sm text-[var(--err)]">{{ error }}</p>
      <div v-for="member in members" :key="member.id" class="flex items-center gap-3 rounded-xl px-2 py-2 hover:bg-[var(--paper-4)]/50">
        <UAvatar :src="mediaUrl(member.avatarUrl) ?? undefined" :alt="member.username" size="md" />
        <div class="min-w-0 flex-1"><p class="truncate text-sm font-medium text-[var(--ink-1)]">{{ member.username }}</p><p class="truncate text-xs text-[var(--ink-3)]">@{{ member.tag }}</p></div>
        <select v-if="role === 'OWNER' && member.role !== 'OWNER'" :value="member.role" class="max-w-28 rounded-md bg-[var(--paper-3)] px-1 py-1 text-xs text-[var(--ink-2)]" :aria-label="`Роль ${member.username}`" @change="changeRole(member.id, $event)"><option value="MEMBER">Участник</option><option value="ADMIN">Администратор</option></select>
        <span v-else class="text-xs text-[var(--ink-2)]">{{ member.role === 'OWNER' ? 'Владелец' : member.role === 'ADMIN' ? 'Админ' : '' }}</span>
      </div>
    </div>
  </aside>
</template>
