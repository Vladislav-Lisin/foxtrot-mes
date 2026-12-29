<script setup lang="ts">
import { mediaUrl } from "~/api/apiBase";
const { selected, members, renameCommunity, setCommunityAvatar, removeMember, setRole } = useCommunities();
const emit = defineEmits<{ close: [] }>();
const name = ref(selected.value?.name ?? "");
const avatarFile = ref<File | null>(null);
const avatarInput = ref<HTMLInputElement | null>(null);
const busy = ref(false);
const error = ref("");
const notice = ref("");
const pendingRemoval = ref<string | null>(null);
async function perform(action: () => Promise<void>, success: string) {
  if (busy.value) return;
  busy.value = true; error.value = ""; notice.value = "";
  try { await action(); notice.value = success; }
  catch (e) { error.value = e instanceof Error ? e.message : "Не удалось сохранить изменения"; }
  finally { busy.value = false; }
}
function changeAvatar(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0]; input.value = "";
  avatarFile.value = file ?? null;
}
function saveAvatar(file: File) {
  avatarFile.value = null;
  void perform(() => setCommunityAvatar(file), "Аватар обновлён");
}
function changeRole(id: string, event: Event) {
  const select = event.target as HTMLSelectElement;
  const role = select.value as "ADMIN" | "MEMBER";
  void perform(() => setRole(id, role), "Роль обновлена").finally(() => { select.value = members.value.find(member => member.id === id)?.role ?? "MEMBER"; });
}
</script>
<template>
  <div v-if="selected" class="space-y-6">
    <ImageCrop :file="avatarFile" @close="avatarFile = null" @crop="saveAvatar" />
    <section class="space-y-4">
      <div class="flex items-center gap-4">
        <UAvatar :src="mediaUrl(selected.avatarUrl) ?? undefined" :alt="selected.name" :ui="{ root: 'size-16 text-xl' }" />
        <div><UButton label="Изменить аватар" icon="i-lucide-image-plus" color="neutral" variant="soft" :disabled="busy" @click="avatarInput?.click()" /><input ref="avatarInput" type="file" accept="image/png,image/jpeg,image/webp,image/gif" class="hidden" @change="changeAvatar"><p class="mt-1 text-xs text-[var(--ink-3)]">PNG, JPEG, WEBP или GIF</p></div>
      </div>
      <form class="space-y-2" @submit.prevent="perform(() => renameCommunity(name.trim()), 'Название обновлено')">
        <label for="community-settings-name" class="block text-sm font-medium">Название сервера</label>
        <div class="flex gap-2"><UInput id="community-settings-name" v-model="name" maxlength="100" class="min-w-0 flex-1" /><UButton type="submit" label="Сохранить" :loading="busy" :disabled="!name.trim() || name.trim() === selected.name" /></div>
      </form>
    </section>
    <section class="space-y-2 border-t border-[var(--rule)] pt-4">
      <h3 class="font-semibold">Участники <span class="text-sm font-normal text-[var(--ink-2)]">{{ members.length }}</span></h3>
      <div v-for="member in members" :key="member.id" class="flex flex-wrap items-center gap-3 rounded-xl px-2 py-2 hover:bg-[var(--paper-4)]/50">
        <UAvatar :src="mediaUrl(member.avatarUrl) ?? undefined" :alt="member.username" size="md" />
        <div class="min-w-0 flex-1"><p class="truncate text-sm font-medium">{{ member.username }}</p><p class="truncate text-xs text-[var(--ink-3)]">@{{ member.tag }}</p></div>
        <span v-if="member.role === 'OWNER'" class="text-xs text-[var(--ink-2)]">Владелец</span>
        <template v-else>
          <select :value="member.role" :disabled="busy" :aria-label="`Роль ${member.username}`" class="rounded-lg border border-[var(--rule)] bg-[var(--paper-3)] px-2 py-1.5 text-sm" @change="changeRole(member.id, $event)"><option value="MEMBER">Участник</option><option value="ADMIN">Администратор</option></select>
          <UButton icon="i-lucide-user-minus" color="error" variant="ghost" :disabled="busy" :aria-label="`Удалить ${member.username}`" @click="pendingRemoval = member.id" />
          <div v-if="pendingRemoval === member.id" class="flex w-full items-center justify-end gap-2 text-sm"><span>Удалить {{ member.username }} с сервера?</span><UButton label="Отмена" color="neutral" variant="ghost" size="xs" @click="pendingRemoval = null" /><UButton label="Удалить" color="error" size="xs" :loading="busy" @click="perform(async () => { await removeMember(member.id); pendingRemoval = null; }, 'Участник удалён')" /></div>
        </template>
      </div>
    </section>
    <p v-if="error" role="alert" class="text-sm text-[var(--err)]">{{ error }}</p>
    <p v-if="notice" role="status" class="text-sm text-[var(--ok)]">{{ notice }}</p>
    <div class="flex justify-end"><UButton label="Готово" color="neutral" variant="soft" @click="emit('close')" /></div>
  </div>
</template>
