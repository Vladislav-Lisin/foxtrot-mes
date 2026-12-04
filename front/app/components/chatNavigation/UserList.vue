<script setup lang="ts">
import UsersStory from "./UsersStory.vue";
import CommunityCreationForm from "../communities/CommunityCreationForm.vue";

const { filteredChats, activeFilter, selectChat, togglePin, selectedChat } = useChats();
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
]];
const isCreateCommunity = ref(false);
const { communities, selected: selectedCommunity, channels, members: communityMembers, error: communityError, busy: communityBusy, refresh: refreshCommunities, open: openCommunity, createChannel, openChannel, addMember, setRole } = useCommunities();
const channelName = ref("");
const channelType = ref<"TEXT" | "VOICE">("TEXT");
const addingChannel = ref(false);
const showingMembers = ref(false);
const memberTag = ref("");
const myCommunityRole = computed(() => communityMembers.value.find(member => member.id === user.value?.id)?.role);
async function inviteMember() {
  if (!memberTag.value.trim()) return;
  try { await addMember(memberTag.value); memberTag.value = ""; }
  catch (e) { communityError.value = e instanceof Error ? e.message : "Не удалось добавить участника"; }
}
async function changeMemberRole(id: string, event: Event) {
  const role = (event.target as HTMLSelectElement).value as "ADMIN" | "MEMBER";
  try { await setRole(id, role); }
  catch (e) { communityError.value = e instanceof Error ? e.message : "Не удалось изменить роль"; }
}
watch(activeFilter, (value) => { if (value === "servers") refreshCommunities(); else selectedCommunity.value = null; }, { immediate: true });
async function addChannel() {
  if (!channelName.value.trim()) return;
  try { await createChannel(channelName.value.trim(), channelType.value); channelName.value = ""; addingChannel.value = false; }
  catch (e) { communityError.value = e instanceof Error ? e.message : "Не удалось создать канал"; }
}
const emit = defineEmits<{
  chatSelected: []
}>();

const handleSelectChat = async (chat: (typeof filteredChats.value)[number]) => {
  await selectChat(chat);
  emit("chatSelected");
};
</script>

<template>
  <UButton
    v-if="activeFilter === 'servers'"
    label="Создать сервер"
    color="primary"
    variant="soft"
    class="mb-1 justify-center"
    @click="isCreateCommunity = true"
  />
  <UModal
    v-model:open="isCreateCommunity"
    :ui="{ content: 'max-w-2xl w-full max-h-[80vh]' }"
  >
    <template #content>
      <CommunityCreationForm @close="isCreateCommunity = false" />
    </template>
  </UModal>

  <div v-if="activeFilter === 'servers'" class="space-y-2">
    <p v-if="communityError" role="alert" class="p-2 text-sm text-[var(--err)]">{{ communityError }}</p>
    <template v-if="!selectedCommunity">
      <p v-if="communityBusy" class="p-2 text-sm text-[var(--ink-2)]">Загрузка серверов…</p>
      <p v-else-if="!communities.length" class="p-2 text-sm text-[var(--ink-2)]">У вас пока нет серверов. Создайте первый.</p>
      <button v-for="community in communities" :key="community.id" type="button" class="flex w-full items-center gap-3 rounded-xl p-3 text-left hover:bg-[var(--paper-4)]" @click="openCommunity(community)">
        <span class="flex h-12 w-12 shrink-0 items-center justify-center rounded-full bg-[var(--accent)] font-semibold text-[var(--on-accent)]">{{ community.name.slice(0, 2).toUpperCase() }}</span>
        <span class="min-w-0"><span class="block truncate font-semibold">{{ community.name }}</span><span class="text-sm text-[var(--ink-2)]">{{ community.publicAccess ? 'Открытый сервер' : 'Закрытый сервер' }}</span></span>
      </button>
    </template>
    <template v-else>
      <button type="button" class="px-2 py-1 text-sm text-[var(--accent)]" @click="selectedCommunity = null">‹ Все серверы</button>
      <div class="flex items-center justify-between px-2 py-2"><strong>{{ selectedCommunity.name }}</strong><span class="flex gap-2"><button type="button" aria-label="Участники" @click="showingMembers = !showingMembers"><UIcon name="i-lucide-users" /></button><button v-if="myCommunityRole === 'OWNER' || myCommunityRole === 'ADMIN'" type="button" aria-label="Создать канал" class="text-xl text-[var(--ink-2)]" @click="addingChannel = !addingChannel">+</button></span></div>
      <div v-if="showingMembers" class="space-y-2 rounded-xl bg-[var(--paper-3)] p-3">
        <strong class="text-sm">Участники</strong>
        <div v-for="member in communityMembers" :key="member.id" class="flex items-center justify-between gap-2 text-sm"><span class="truncate">{{ member.username }}</span><select v-if="myCommunityRole === 'OWNER' && member.role !== 'OWNER'" :value="member.role" class="bg-transparent text-xs" :aria-label="`Роль ${member.username}`" @change="changeMemberRole(member.id, $event)"><option value="MEMBER">Участник</option><option value="ADMIN">Администратор</option></select><span v-else class="text-xs text-[var(--ink-2)]">{{ member.role === 'OWNER' ? 'Владелец' : member.role === 'ADMIN' ? 'Администратор' : 'Участник' }}</span></div>
        <form v-if="myCommunityRole === 'OWNER' || myCommunityRole === 'ADMIN'" class="flex gap-2" @submit.prevent="inviteMember"><input v-model="memberTag" class="min-w-0 flex-1 rounded-lg border border-[var(--rule)] bg-[var(--paper-2)] p-2 text-sm" placeholder="@тег участника"><UButton type="submit" icon="i-lucide-user-plus" aria-label="Добавить участника" /></form>
      </div>
      <div v-if="addingChannel" class="space-y-2 rounded-xl bg-[var(--paper-3)] p-3">
        <input v-model="channelName" class="w-full rounded-lg border border-[var(--rule)] bg-[var(--paper-2)] p-2" placeholder="Название канала" maxlength="100">
        <select v-model="channelType" class="w-full rounded-lg bg-[var(--paper-2)] p-2"><option value="TEXT">Текстовый</option><option value="VOICE">Голосовой</option></select>
        <UButton label="Создать канал" @click="addChannel" />
      </div>
      <template v-for="kind in (['TEXT', 'VOICE'] as const)" :key="kind">
        <div class="px-2 pt-3 text-xs font-semibold uppercase text-[var(--ink-3)]">{{ kind === 'TEXT' ? 'Текстовые' : 'Голосовые' }}</div>
        <button v-for="channel in channels.filter(c => c.type === kind)" :key="channel.id" type="button" class="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-left text-sm text-[var(--ink-2)] hover:bg-[var(--paper-4)]" @click="openChannel(channel); emit('chatSelected')"><UIcon :name="kind === 'TEXT' ? 'i-lucide-hash' : 'i-lucide-volume-2'" />{{ channel.name }}</button>
      </template>
    </template>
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
