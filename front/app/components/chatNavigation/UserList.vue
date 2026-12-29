<script setup lang="ts">
import { mediaUrl } from "~/api/apiBase";
import UsersStory from "./UsersStory.vue";
import CommunityCreationForm from "../communities/CommunityCreationForm.vue";
import CommunitySettings from "../communities/CommunitySettings.vue";

const { filteredChats, activeFilter, selectChat, togglePin, toggleChatMute, selectedChat } = useChats();
const { user } = useUserState();

const normalizeId = (raw: unknown) =>
  typeof raw === "string" ? raw.trim().toLowerCase().replace(/-/g, "") : "";

// Автор последнего сообщения — светлый префикс; сам текст остаётся серым
const lastMessageAuthor = (chat: (typeof filteredChats.value)[number]) => {
  const mine = normalizeId(chat.lastMessageSenderId) === normalizeId(user.value?.id);
  if (mine) return "Вы";
  if (chat.group && chat.lastMessageSenderName && chat.lastMessageSenderId) {
    return chat.lastMessageSenderName;
  }
  return undefined;
};
const toast = useToast();
function showMuteError(error: unknown) {
  toast.add({ title: "Не удалось изменить звук уведомлений", description: error instanceof Error ? error.message : undefined, color: "error" });
}

// Пункты меню по правой кнопке мыши на чате
const chatContextItems = (chat: (typeof filteredChats.value)[number]) => [[
  {
    label: chat.pinnedAt ? "Открепить чат" : "Закрепить чат",
    icon: chat.pinnedAt ? "i-lucide-pin-off" : "i-lucide-pin",
    onSelect: async () => {
      try {
        await togglePin(chat);
      } catch (e) {
        toast.add({ title: "Не удалось изменить закрепление", description: e instanceof Error ? e.message : String(e), color: "error" });
      }
    },
  },
  ...(chat.chatId && !chat.saved && !chat.leftGroup ? [{
    label: chat.notificationsMuted ? "Включить звук уведомлений" : "Выключить звук уведомлений",
    icon: chat.notificationsMuted ? "i-lucide-bell" : "i-lucide-bell-off",
    onSelect: () => toggleChatMute(chat).catch(showMuteError),
  }] : []),
]];
const isCreateCommunity = useState("create-community-open", () => false);
const isCreateCommunityOpen = computed({ get: () => isCreateCommunity.value && activeFilter.value === "servers", set: (value: boolean) => { isCreateCommunity.value = value; } });
const { communities, selected: selectedCommunity, selectedChannel, channels, members: communityMembers, error: communityError, busy: communityBusy, channelStatuses, mutedCommunities, setCommunityMuted, isChannelMuted, refreshStatuses, setMuted, refresh: refreshCommunities, open: openCommunity, createChannel, addMember } = useCommunities();
const { joinedChannel, voiceParticipants, selectChannel, refreshParticipants } = useCommunityVoice();
const { activeCall, participants } = useCall();
const currentMembers = computed(() => communityMembers.value);
const memberById = (id: string) => currentMembers.value.find(member => member.id === id);
let voiceTimer: ReturnType<typeof setInterval> | undefined;
watch(selectedCommunity, () => { void refreshParticipants().catch(() => {}); });
onMounted(() => { voiceTimer = setInterval(() => { void refreshParticipants().catch(() => {}); if (user.value && document.visibilityState === "visible") void refreshStatuses().catch(() => {}); }, 5000); });
onBeforeUnmount(() => { if (voiceTimer) clearInterval(voiceTimer); });
const channelName = ref("");
const channelType = ref<"TEXT" | "VOICE">("TEXT");
const addingChannel = ref(false);
const addingMember = ref(false);
const serverSettingsOpen = ref(false);
const channelError = ref("");
const memberError = ref("");
const channelBusy = ref(false);
const memberBusy = ref(false);
const memberTag = ref("");
const myCommunityRole = computed(() => communityMembers.value.find(member => member.id === user.value?.id)?.role);
async function inviteMember() {
  if (!memberTag.value.trim() || memberBusy.value) return;
  memberBusy.value = true; memberError.value = "";
  try { await addMember(memberTag.value); memberTag.value = ""; addingMember.value = false; }
  catch (e) { memberError.value = e instanceof Error ? e.message : "Не удалось добавить участника"; }
  finally { memberBusy.value = false; }
}
const membersPanelOpen = useState("community-members-panel-open", () => false);
watch(() => selectedCommunity.value?.id, () => { membersPanelOpen.value = false; });
watch(() => user.value?.id, id => { if (!id) { channelStatuses.value = {}; mutedCommunities.value = []; } else void refreshStatuses().catch(() => {}); }, { immediate: true });
const communityUnread = (id: string) => Object.values(channelStatuses.value).filter(status => status.communityId === id).reduce((total, status) => total + status.unreadCount, 0);
const communityIsMuted = (id: string) => mutedCommunities.value.includes(id);
const communityMenu = (id: string) => [[{
  label: communityIsMuted(id) ? "Включить звук сервера" : "Выключить звук сервера",
  icon: communityIsMuted(id) ? "i-lucide-bell" : "i-lucide-bell-off",
  onSelect: () => setCommunityMuted(id, !communityIsMuted(id)).catch(showMuteError),
}]];
const communityHasUnmutedUnread = (id: string) => !communityIsMuted(id) && Object.values(channelStatuses.value).some(status => status.communityId === id && !status.muted && status.unreadCount > 0);
const toggleMute = async (channel: (typeof channels.value)[number]) => {
  try { await setMuted(channel, !channelStatuses.value[channel.id]?.muted); }
  catch (e) { toast.add({ title: "Не удалось изменить уведомления", description: e instanceof Error ? e.message : String(e), color: "error" }); }
};
const channelMenu = (channel: (typeof channels.value)[number]) => [[{ label: channelStatuses.value[channel.id]?.muted ? "Включить уведомления" : "Заглушить канал", icon: channelStatuses.value[channel.id]?.muted ? "i-lucide-bell" : "i-lucide-bell-off", onSelect: () => toggleMute(channel) }]];
watch(activeFilter, (value) => { if (value === "servers") refreshCommunities(); else selectedCommunity.value = null; }, { immediate: true });
async function addChannel() {
  if (!channelName.value.trim() || channelBusy.value) return;
  channelBusy.value = true; channelError.value = "";
  try { await createChannel(channelName.value.trim(), channelType.value); channelName.value = ""; addingChannel.value = false; }
  catch (e) { channelError.value = e instanceof Error ? e.message : "Не удалось создать канал"; }
  finally { channelBusy.value = false; }
}
function openChannelForm(kind: "TEXT" | "VOICE") { channelType.value = kind; channelName.value = ""; channelError.value = ""; addingChannel.value = true; }
const emit = defineEmits<{
  chatSelected: []
}>();

const handleSelectChat = async (chat: (typeof filteredChats.value)[number]) => {
  await selectChat(chat);
  emit("chatSelected");
};
</script>

<template>
  <UModal
    v-model:open="isCreateCommunityOpen"
    :ui="{ content: 'max-w-2xl w-full max-h-[90dvh] overflow-hidden rounded-2xl border border-[var(--rule)] bg-[var(--paper-3)]' }"
  >
    <template #content>
      <CommunityCreationForm @close="isCreateCommunity = false" />
    </template>
  </UModal>
  <UModal v-model:open="addingChannel" :title="channelType === 'TEXT' ? 'Создать текстовый канал' : 'Создать голосовой канал'" :ui="{ content: 'w-[min(92vw,28rem)] rounded-2xl border border-[var(--rule)] bg-[var(--paper-2)]/90 shadow-[var(--shadow-float)] backdrop-blur-xl' }">
    <template #body>
      <form class="space-y-4" @submit.prevent="addChannel">
        <label for="new-channel-name" class="block text-sm font-medium text-[var(--ink-1)]">Название канала</label>
        <UInput id="new-channel-name" v-model="channelName" autofocus maxlength="100" placeholder="Например, общий" class="w-full" :disabled="channelBusy" />
        <p v-if="channelError" role="alert" class="text-sm text-[var(--err)]">{{ channelError }}</p>
        <div class="flex justify-end gap-2"><UButton type="button" label="Отмена" color="neutral" variant="ghost" @click="addingChannel = false" /><UButton type="submit" label="Создать" :loading="channelBusy" :disabled="!channelName.trim()" /></div>
      </form>
    </template>
  </UModal>
  <UModal v-model:open="addingMember" title="Добавить участника" :ui="{ content: 'w-[min(92vw,28rem)] rounded-2xl border border-[var(--rule)] bg-[var(--paper-2)]/90 shadow-[var(--shadow-float)] backdrop-blur-xl' }">
    <template #body>
      <form class="space-y-4" @submit.prevent="inviteMember">
        <label for="new-member-tag" class="block text-sm font-medium text-[var(--ink-1)]">Тег пользователя</label>
        <UInput id="new-member-tag" v-model="memberTag" autofocus placeholder="@тег участника" class="w-full" :disabled="memberBusy" />
        <p v-if="memberError" role="alert" class="text-sm text-[var(--err)]">{{ memberError }}</p>
        <div class="flex justify-end gap-2"><UButton type="button" label="Отмена" color="neutral" variant="ghost" @click="addingMember = false" /><UButton type="submit" label="Добавить" :loading="memberBusy" :disabled="!memberTag.trim()" /></div>
      </form>
    </template>
  </UModal>
  <UModal v-model:open="serverSettingsOpen" title="Настройки сервера" :ui="{ content: 'w-[min(92vw,42rem)] max-h-[85dvh] overflow-y-auto rounded-2xl border border-[var(--rule)] bg-[var(--paper-2)]/90 shadow-[var(--shadow-float)] backdrop-blur-xl' }">
    <template #body><CommunitySettings @close="serverSettingsOpen = false" /></template>
  </UModal>

  <div v-if="activeFilter === 'servers'" class="space-y-2">
    <p v-if="communityError" role="alert" class="p-2 text-sm text-[var(--err)]">{{ communityError }}</p>
    <template v-if="!selectedCommunity">
      <p v-if="communityBusy" class="p-2 text-sm text-[var(--ink-2)]">Загрузка серверов…</p>
      <p v-else-if="!communities.length" class="p-2 text-sm text-[var(--ink-2)]">У вас пока нет серверов. Создайте первый.</p>
      <UContextMenu v-for="community in communities" :key="community.id" :items="communityMenu(community.id)">
      <button type="button" class="flex w-full items-center gap-3 rounded-xl p-3 text-left hover:bg-[var(--paper-4)]" @click="openCommunity(community)">
        <UAvatar v-if="community.avatarUrl" :src="mediaUrl(community.avatarUrl) ?? undefined" :alt="community.name" size="lg" />
        <span v-else class="flex h-12 w-12 shrink-0 items-center justify-center rounded-full bg-[var(--accent)] font-semibold text-[var(--on-accent)]">{{ community.name.slice(0, 2).toUpperCase() }}</span>
        <span class="min-w-0 flex-1"><span class="block truncate font-semibold">{{ community.name }}</span><span class="text-sm text-[var(--ink-2)]">{{ community.publicAccess ? 'Открытый сервер' : 'Закрытый сервер' }}</span></span><UIcon v-if="communityIsMuted(community.id)" name="i-lucide-bell-off" class="shrink-0 text-[var(--ink-3)]" aria-label="Звук выключен" /><span v-if="communityUnread(community.id)" class="min-w-5 rounded-full px-1.5 py-0.5 text-center text-xs font-semibold" :class="communityHasUnmutedUnread(community.id) ? 'bg-[var(--accent)] text-[var(--on-accent)]' : 'bg-[var(--paper-4)] text-[var(--ink-2)]'">{{ communityUnread(community.id) }}</span>
      </button>
      </UContextMenu>
    </template>
    <template v-else>
      <button type="button" class="px-2 py-1 text-sm text-[var(--accent)]" @click="selectedCommunity = null">‹ Все серверы</button>
      <div class="flex items-center justify-between px-2 py-2"><strong class="min-w-0 truncate">{{ selectedCommunity.name }}</strong><span class="flex shrink-0"><UDropdownMenu :items="communityMenu(selectedCommunity.id)"><UButton :icon="communityIsMuted(selectedCommunity.id) ? 'i-lucide-bell-off' : 'i-lucide-bell'" color="neutral" variant="ghost" size="xs" aria-label="Звук уведомлений сервера" /></UDropdownMenu><UButton v-if="myCommunityRole === 'OWNER' || myCommunityRole === 'ADMIN'" type="button" icon="i-lucide-user-plus" color="neutral" variant="ghost" size="xs" aria-label="Добавить пользователя на сервер" @click="memberError = ''; addingMember = true" /><UButton v-if="myCommunityRole === 'OWNER'" type="button" icon="i-lucide-settings" color="neutral" variant="ghost" size="xs" aria-label="Настройки сервера" title="Настройки сервера" @click="serverSettingsOpen = true" /></span></div>
      <template v-for="kind in (['TEXT', 'VOICE'] as const)" :key="kind">
        <div class="flex items-center justify-between px-2 pt-3 text-xs font-semibold uppercase text-[var(--ink-3)]"><span>{{ kind === 'TEXT' ? 'Текстовые' : 'Голосовые' }}</span><UButton v-if="myCommunityRole === 'OWNER' || myCommunityRole === 'ADMIN'" type="button" icon="i-lucide-plus" color="neutral" variant="ghost" size="xs" :aria-label="kind === 'TEXT' ? 'Создать текстовый канал' : 'Создать голосовой канал'" @click="openChannelForm(kind)" /></div>
        <div v-for="channel in channels.filter(c => c.type === kind)" :key="channel.id">
          <UContextMenu :items="kind === 'TEXT' ? channelMenu(channel) : []"><button type="button" class="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-left text-sm text-[var(--ink-2)] hover:bg-[var(--paper-4)]" :class="selectedChannel?.id === channel.id ? 'bg-[var(--paper-3)] font-medium !text-[var(--ink-1)]' : ''" :aria-current="selectedChannel?.id === channel.id ? 'true' : undefined" @click="selectChannel(channel); emit('chatSelected')"><UIcon :name="kind === 'TEXT' ? 'i-lucide-hash' : 'i-lucide-volume-2'" /><span class="min-w-0 flex-1 truncate">{{ channel.name }}</span><UIcon v-if="kind === 'TEXT' && isChannelMuted(channel)" name="i-lucide-bell-off" class="h-3.5 w-3.5 shrink-0 text-[var(--ink-3)]" /><span v-if="channelStatuses[channel.id]?.unreadCount" class="min-w-5 rounded-full px-1.5 py-0.5 text-center text-xs font-semibold" :class="isChannelMuted(channel) ? 'bg-[var(--paper-4)] text-[var(--ink-2)]' : 'bg-[var(--accent)] text-[var(--on-accent)]'">{{ channelStatuses[channel.id]?.unreadCount }}</span></button></UContextMenu>
          <div v-if="kind === 'VOICE'" class="space-y-1 py-1 pl-9">
            <div v-for="id in voiceParticipants[channel.id] || []" :key="id" class="flex min-w-0 items-center gap-2 px-1 py-0.5 text-sm text-[var(--ink-2)]">
              <UAvatar :src="mediaUrl(memberById(id)?.avatarUrl) ?? undefined" :alt="memberById(id)?.username || 'Участник'" size="xs" :class="participants[id]?.speaking ? 'ring-2 ring-[var(--accent)]' : ''" />
              <span class="truncate">{{ memberById(id)?.username || 'Участник' }}</span>
            </div>
          </div>
        </div>
      </template>
    </template>
  </div>

  <div v-if="activeCall && joinedChannel" class="pointer-events-none fixed left-0 top-0 h-px w-px overflow-hidden opacity-0" aria-hidden="true">
    <CallParticipantTile v-for="participant in Object.values(participants)" :key="participant.userId" :label="memberById(participant.userId)?.username || 'Участник'" :user-id="participant.userId" :audio-track="participant.tracks.audio" />
    <CallParticipantTile v-for="participant in Object.values(participants).filter(p => p.tracks.screenAudio)" :key="`${participant.userId}-screen-audio`" :label="memberById(participant.userId)?.username || 'Участник'" :user-id="participant.userId" :audio-track="participant.tracks.screenAudio" is-screen />
  </div>

  <div
    v-for="chat in activeFilter === 'servers' ? [] : filteredChats"
    :key="chat.chatId ?? chat.partnerId"
    class="group relative"
  >
    <UContextMenu :items="chatContextItems(chat)">
      <UsersStory
        :avatar="chat.avatar ?? undefined"
        :tag="chat.userTag"
        :username="chat.username"
        :last-message="chat.lastMessage"
        :last-message-author="lastMessageAuthor(chat)"
        :last-message-at="chat.lastMessageAt ?? undefined"
        :last-status="chat.lastOutgoingStatus ?? undefined"
        :last-message-sender-id="chat.lastMessageSenderId ?? undefined"
        :unread-count="chat.unreadCount"
        :muted="chat.notificationsMuted"
        :online="chat.partnerOnline ?? null"
        :status-text="chat.partnerStatusText ?? null"
        :saved="chat.saved ?? false"
        :group="chat.group ?? false"
        :pinned="!!chat.pinnedAt"
        :active="chat.chatId === selectedChat?.chatId"
        @select="handleSelectChat(chat)"
      />
    </UContextMenu>
    <UButton
      v-if="chat.chatId"
      size="xs"
      variant="ghost"
      color="neutral"
      :icon="chat.pinnedAt ? 'i-lucide-pin-off' : 'i-lucide-pin'"
      :aria-label="chat.pinnedAt ? 'Открепить чат' : 'Закрепить чат'"
      class="absolute bottom-1 right-1 opacity-0 transition group-hover:opacity-100"
      @click.stop="togglePin(chat)"
    />
  </div>
</template>
