<script setup lang="ts">
const { selected, selectedChannel, messages, refreshMessages, sendMessage } = useCommunities();
const { enterCommunityVoice } = useCall();
const { user } = useUserState();
const text = ref("");
const error = ref("");
const sending = ref(false);
const voiceParticipants = ref<string[]>([]);
const { members } = useCommunities();
import { secureFetch } from "~/api/auth";
import { apiBase } from "~/api/apiBase";
let timer: ReturnType<typeof setInterval> | undefined;
async function refreshVoiceParticipants() {
  if (!selected.value || selectedChannel.value?.type !== "VOICE") return;
  const response = await secureFetch(`${apiBase()}/calls/community/${selected.value.id}/channels/${selectedChannel.value.id}/participants`);
  if (response.ok) voiceParticipants.value = await response.json() as string[];
}
watch(selectedChannel, () => { voiceParticipants.value = []; void refreshVoiceParticipants(); }, { immediate: true });
onMounted(() => { timer = setInterval(() => { refreshMessages().catch(() => {}); refreshVoiceParticipants().catch(() => {}); }, 5000); });
onBeforeUnmount(() => { if (timer) clearInterval(timer); });
async function send() {
  if (!text.value.trim() || sending.value) return;
  sending.value = true; error.value = "";
  try { await sendMessage(text.value); text.value = ""; }
  catch (e) { error.value = e instanceof Error ? e.message : "Не удалось отправить сообщение"; }
  finally { sending.value = false; }
}
defineEmits<{ openSidebar: [] }>();
async function joinVoice() {
  if (!selected.value || !selectedChannel.value || sending.value) return;
  sending.value = true; error.value = "";
  try {
    const call = await enterCommunityVoice(selected.value.id, selectedChannel.value.id);
    await navigateTo(`/call/${call.callId}`);
  } catch (e) { error.value = e instanceof Error ? e.message : "Не удалось войти в комнату"; }
  finally { sending.value = false; }
}
</script>

<template>
  <section class="flex min-h-0 min-w-0 flex-1 flex-col">
    <header class="ft-chat-head flex items-center gap-3 p-4">
      <UButton class="md:hidden" icon="i-lucide-menu" color="neutral" variant="ghost" aria-label="Открыть меню" @click="$emit('openSidebar')" />
      <UIcon :name="selectedChannel?.type === 'VOICE' ? 'i-lucide-volume-2' : 'i-lucide-hash'" class="h-5 w-5 text-[var(--ink-2)]" />
      <strong>{{ selectedChannel?.name || 'Выберите канал' }}</strong>
    </header>
    <template v-if="selectedChannel?.type === 'TEXT'">
      <div class="flex-1 space-y-3 overflow-y-auto p-4">
        <div v-if="!messages.length" class="text-sm text-[var(--ink-2)]">Пока нет сообщений. Начните обсуждение.</div>
        <div v-for="message in messages" :key="message.id" class="flex" :class="message.senderId === user?.id ? 'justify-end' : 'justify-start'">
          <div class="max-w-[80%] rounded-2xl bg-[var(--bubble-in)] px-4 py-2 text-sm" :class="message.senderId === user?.id ? '!bg-[var(--bubble-out)]' : ''">
            <p class="whitespace-pre-wrap break-words">{{ message.content }}</p>
            <span class="block text-right text-xs text-[var(--ink-3)]">{{ new Date(message.createdAt).toLocaleTimeString('ru-RU', { hour: '2-digit', minute: '2-digit' }) }}</span>
          </div>
        </div>
      </div>
      <form class="flex gap-2 p-3" @submit.prevent="send">
        <input v-model="text" class="min-w-0 flex-1 rounded-full bg-[var(--paper-3)] px-4 py-3 text-sm outline-[var(--accent)]" maxlength="4000" placeholder="Сообщение в канал" aria-label="Сообщение в канал">
        <UButton type="submit" icon="i-lucide-send-horizontal" aria-label="Отправить" :loading="sending" />
      </form>
      <p v-if="error" role="alert" class="px-4 pb-3 text-sm text-[var(--err)]">{{ error }}</p>
    </template>
    <div v-else class="flex flex-1 flex-col items-center justify-center gap-4 p-6 text-center text-sm text-[var(--ink-2)]">
      <template v-if="selectedChannel">
        <p>Подключитесь к голосовой комнате, чтобы поговорить с участниками сервера.</p>
        <p v-if="voiceParticipants.length">В комнате: {{ voiceParticipants.map(id => members.find(member => member.id === id)?.username || 'Участник').join(', ') }}</p>
        <p v-else>Сейчас в комнате никого нет.</p>
        <UButton icon="i-lucide-headphones" label="Войти в комнату" :loading="sending" @click="joinVoice" />
        <p v-if="error" role="alert" class="text-[var(--err)]">{{ error }}</p>
      </template>
      <span v-else>Выберите текстовый или голосовой канал.</span>
    </div>
  </section>
</template>
