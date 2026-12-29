<script setup lang="ts">
import type { CommunityChannel } from "~/composables/useCommunities";
import { uploadVoice } from "~/api/voice";
import { mediaUrl } from "~/api/apiBase";
const { selectedChannel, messages, refreshMessages, sendMessage, channelStatuses, setMuted, mutedCommunities, setChannelCover } = useCommunities();
const { activeCall, participants, myCallUserId, micEnabled, localTracks, screenSharing } = useCall();
const { joinedChannel, voiceParticipants, connecting, error: voiceError } = useCommunityVoice();
const { user } = useUserState();
const membersPanelOpen = useState("community-members-panel-open", () => false);
const text = ref("");
const coverInput = ref<HTMLInputElement | null>(null);
const coverCrop = shallowRef<{ file: File; channel: CommunityChannel } | null>(null);
const coverBusy = ref(false);
const { members } = useCommunities();
const canSetCover = computed(() => members.value.some(member =>
  member.id === user.value?.id && (member.role === "OWNER" || member.role === "ADMIN")));
const serverMuted = computed(() => !!selectedChannel.value && mutedCommunities.value.includes(selectedChannel.value.communityId));
function pickCover(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = "";
  if (file && selectedChannel.value) coverCrop.value = { file, channel: selectedChannel.value };
}
async function saveCover(file?: File) {
  const channel = file ? coverCrop.value?.channel : selectedChannel.value;
  coverCrop.value = null;
  if (!channel || coverBusy.value) return;
  coverBusy.value = true;
  try { await setChannelCover(channel, file); }
  catch (e) { useToast().add({ title: e instanceof Error ? e.message : "Не удалось сохранить обложку", color: "error" }); }
  finally { coverBusy.value = false; }
}
const error = ref("");
const sending = ref(false);
const attachment = ref<File | null>(null);
const fullscreenScreen = ref<string | null>(null);
const joined = computed(() => !!activeCall.value && joinedChannel.value === selectedChannel.value?.id);
const visibleParticipantIds = computed(() => {
  if (!joined.value || !selectedChannel.value) return [];
  return Array.from(new Set([
    ...(voiceParticipants.value[selectedChannel.value.id] ?? []),
    ...Object.keys(participants.value),
    ...(myCallUserId.value ? [myCallUserId.value] : []),
  ]));
});
const screenTiles = computed(() => {
  const tiles: Array<{ id: string; label: string; track: MediaStreamTrack; local?: boolean }> = [];
  if (screenSharing.value && localTracks.screen) tiles.push({ id: "local-screen", label: "Ваш экран", track: localTracks.screen, local: true });
  for (const participant of Object.values(participants.value)) {
    if (participant.tracks.screen) tiles.push({ id: participant.userId, label: `${memberById(participant.userId)?.username || 'Участник'} — экран`, track: participant.tracks.screen });
  }
  return tiles;
});
let timer: ReturnType<typeof setInterval> | undefined;
const memberById = (id: string) => members.value.find(member => member.id === id);
function syncFullscreen() { if (!document.fullscreenElement) fullscreenScreen.value = null; }
async function toggleScreenFullscreen(event: MouseEvent, id: string) {
  const element = (event.currentTarget as HTMLElement).parentElement;
  if (!element) return;
  try {
    if (document.fullscreenElement === element) await document.exitFullscreen();
    else { await element.requestFullscreen(); fullscreenScreen.value = id; }
  } catch { error.value = "Не удалось открыть демонстрацию на весь экран"; }
}
onMounted(() => { document.addEventListener("fullscreenchange", syncFullscreen); timer = setInterval(() => { refreshMessages().catch(() => {}); }, 5000); });
onBeforeUnmount(() => { document.removeEventListener("fullscreenchange", syncFullscreen); if (timer) clearInterval(timer); });
async function sendVoiceMessage(file: File) {
  const channel = selectedChannel.value;
  if (!channel || channel.type !== "TEXT") throw new Error("Текстовый канал недоступен");
  await uploadVoice(`/communities/${channel.communityId}/channels/${channel.id}/messages/voice`, file);
  if (selectedChannel.value?.id === channel.id) void refreshMessages().catch(() => {});
}

async function send() {
  if ((!text.value.trim() && !attachment.value) || sending.value) return;
  sending.value = true; error.value = "";
  try { await sendMessage(text.value, attachment.value ?? undefined); text.value = ""; attachment.value = null; }
  catch (e) { error.value = e instanceof Error ? e.message : "Не удалось отправить сообщение"; }
  finally { sending.value = false; }
}
async function toggleMute() {
  if (!selectedChannel.value) return;
  try { await setMuted(selectedChannel.value, !channelStatuses.value[selectedChannel.value.id]?.muted); }
  catch (e) { error.value = e instanceof Error ? e.message : "Не удалось изменить уведомления"; }
}
defineEmits<{ openSidebar: [] }>();
</script>

<template>
  <section class="community-channel flex min-h-0 min-w-0 flex-1 flex-col overflow-hidden">
    <ImageCrop :file="coverCrop?.file ?? null" wide @close="coverCrop = null" @crop="saveCover" />
    <input ref="coverInput" type="file" accept="image/png,image/jpeg,image/webp,image/gif" class="hidden" @change="pickCover">
    <header class="ft-chat-head flex items-center gap-3 p-4">
      <UButton class="md:hidden" icon="i-lucide-menu" color="neutral" variant="ghost" aria-label="Открыть меню" @click="$emit('openSidebar')" />
      <UIcon :name="selectedChannel?.type === 'VOICE' ? 'i-lucide-volume-2' : 'i-lucide-hash'" class="h-5 w-5 text-[var(--ink-2)]" />
      <strong>{{ selectedChannel?.name || 'Выберите канал' }}</strong>
      <UButton v-if="selectedChannel?.type === 'TEXT'" class="ml-auto" :disabled="serverMuted" :title="serverMuted ? 'Звук выключен для всего сервера' : undefined" :icon="serverMuted || channelStatuses[selectedChannel.id]?.muted ? 'i-lucide-bell-off' : 'i-lucide-bell'" color="neutral" variant="ghost" :aria-label="channelStatuses[selectedChannel.id]?.muted ? 'Включить уведомления канала' : 'Заглушить канал'" @click="toggleMute" />
      <UButton :class="selectedChannel?.type === 'TEXT' ? '' : 'ml-auto'" icon="i-lucide-users" color="neutral" variant="ghost" :aria-label="membersPanelOpen ? 'Закрыть список участников' : 'Показать участников сервера'" :aria-pressed="membersPanelOpen" @click="membersPanelOpen = !membersPanelOpen" />
      <UDropdownMenu v-if="selectedChannel?.type === 'VOICE' && canSetCover" :items="[[{ label: 'Изменить обложку', icon: 'i-lucide-image-plus', onSelect: () => coverInput?.click() }, ...(selectedChannel.coverUrl ? [{ label: 'Удалить обложку', icon: 'i-lucide-image-off', onSelect: () => saveCover() }] : [])]]">
        <UButton icon="i-lucide-image" aria-label="Обложка канала" color="neutral" variant="ghost" :loading="coverBusy" />
      </UDropdownMenu>
    </header>
    <img v-if="selectedChannel?.coverUrl" :src="mediaUrl(selectedChannel.coverUrl) ?? ''" class="mx-auto mt-3 aspect-video w-[min(90%,24rem)] shrink-0 rounded-xl object-cover" alt="Обложка канала">
    <template v-if="selectedChannel?.type === 'TEXT'">
      <div class="mx-auto w-full max-w-[932px] flex-1 space-y-1 overflow-y-auto p-4">
        <div v-if="!messages.length" class="text-sm text-[var(--ink-2)]">Пока нет сообщений. Начните обсуждение.</div>
        <div v-for="message in messages" :key="message.id" class="flex" :class="message.senderId === user?.id ? 'justify-end' : 'justify-start'">
          <div class="relative max-w-[85%] rounded-2xl bg-[var(--bubble-in)] px-3 py-1.5 text-sm sm:max-w-[70%]" :class="[message.senderId === user?.id ? 'rounded-br-sm !bg-[var(--bubble-out)]' : 'rounded-bl-sm', message.attachmentType === 'IMAGE' ? '!bg-transparent !p-0' : '']">
            <p v-if="message.senderId !== user?.id" class="text-xs font-semibold text-[var(--accent)]">{{ memberById(message.senderId)?.username || 'Участник' }}</p>
            <p v-if="message.content" class="whitespace-pre-wrap break-words leading-snug">{{ message.content }}<span v-if="!message.attachmentUrl" class="ml-2 inline-block whitespace-nowrap align-baseline text-[11px] text-[var(--ink-3)]">{{ new Date(message.createdAt).toLocaleTimeString('ru-RU', { hour: '2-digit', minute: '2-digit' }) }}</span></p>
            <img v-if="message.attachmentUrl && message.attachmentType === 'IMAGE'" :src="mediaUrl(message.attachmentUrl) ?? ''" class="max-h-80 rounded-lg object-contain" :class="message.content ? 'mt-2' : ''" :alt="message.attachmentName || 'Изображение'">
            <video v-else-if="message.attachmentUrl && message.attachmentType === 'VIDEO'" :src="mediaUrl(message.attachmentUrl) ?? ''" class="mt-2 max-h-80 rounded-lg" controls preload="metadata" />
            <ChatVoiceMessage v-else-if="message.attachmentUrl && message.attachmentType === 'AUDIO'" :url="message.attachmentUrl" class="my-1" />
            <a v-else-if="message.attachmentUrl" :href="mediaUrl(message.attachmentUrl) ?? ''" target="_blank" rel="noopener noreferrer" class="mt-2 block break-all text-[var(--accent)] underline">{{ message.attachmentName || 'Скачать файл' }}</a>
            <span v-if="message.attachmentUrl" class="block text-right text-[11px] text-[var(--ink-3)]" :class="message.attachmentType === 'IMAGE' && !message.content ? 'absolute bottom-1 right-1 rounded-md bg-black/60 px-1.5 py-0.5 !text-white' : ''">{{ new Date(message.createdAt).toLocaleTimeString('ru-RU', { hour: '2-digit', minute: '2-digit' }) }}</span>
          </div>
        </div>
      </div>
      <div class="mx-auto w-full max-w-[924px] space-y-2 p-3">
        <div v-if="attachment" class="flex items-center gap-2 text-sm"><span class="min-w-0 flex-1 truncate">{{ attachment.name }}</span><UButton icon="i-lucide-x" color="neutral" variant="ghost" aria-label="Убрать вложение" @click="attachment = null" /></div>
        <ChatMessageComposer :key="selectedChannel.id" v-model="text" :send-voice="sendVoiceMessage" :busy="sending" :has-attachment="!!attachment" @file="attachment = $event" @submit="send" />
      </div>
      <p v-if="error" role="alert" class="px-4 pb-3 text-sm text-[var(--err)]">{{ error }}</p>
    </template>
    <div v-else class="flex min-h-0 flex-1 flex-col gap-4 overflow-y-auto p-4 text-sm text-[var(--ink-2)]">
      <template v-if="selectedChannel">
        <p v-if="connecting" class="text-sm">Подключаемся к комнате…</p>
        <div v-else-if="joined" class="flex min-h-0 flex-1 flex-col gap-5">
          <div v-if="screenTiles.length" class="grid min-h-0 min-w-0 flex-1 auto-rows-fr gap-3" :class="screenTiles.length > 1 ? 'md:grid-cols-2' : 'grid-cols-1'">
            <div v-for="screen in screenTiles" :key="screen.id" class="relative min-h-48 min-w-0 overflow-hidden rounded-xl bg-black">
              <CallParticipantTile :video-track="screen.track" :label="screen.label" :is-local="screen.local" :audio-output="false" is-screen />
              <UButton class="absolute right-3 top-3" :icon="fullscreenScreen === screen.id ? 'i-lucide-minimize' : 'i-lucide-maximize'" color="neutral" variant="solid" :aria-label="fullscreenScreen === screen.id ? 'Выйти из полноэкранного режима' : 'На весь экран'" @click="toggleScreenFullscreen($event, screen.id)" />
            </div>
          </div>
          <div class="grid min-h-0 gap-3" :class="screenTiles.length ? 'shrink-0 grid-cols-2 sm:grid-cols-4' : visibleParticipantIds.length === 1 ? 'flex-1 auto-rows-fr grid-cols-1' : 'voice-participant-grid flex-1 auto-rows-fr grid-cols-1'">
            <div v-for="id in visibleParticipantIds" :key="id" class="min-h-32 overflow-hidden rounded-xl">
              <CallParticipantTile :avatar="mediaUrl(memberById(id)?.avatarUrl ?? (id === myCallUserId ? user?.avatarUrl : null))" :label="`${memberById(id)?.username || (id === myCallUserId ? user?.username : 'Участник')}${id === myCallUserId ? ' (вы)' : ''}`" :speaking="participants[id]?.speaking" :is-local="id === myCallUserId" :audio-track="id === myCallUserId && micEnabled ? localTracks.audio : participants[id]?.tracks.audio" :audio-output="false" />
            </div>
          </div>
        </div>
        <p v-if="voiceError || error" role="alert" class="text-[var(--err)]">{{ voiceError || error }}</p>
      </template>
      <span v-else>Выберите текстовый или голосовой канал.</span>
    </div>
  </section>
</template>

<style scoped>
.community-channel { container-type: inline-size; }
@container (min-width: 700px) {
  .voice-participant-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
