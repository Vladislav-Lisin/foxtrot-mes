<script setup lang="ts">
import { apiBase, mediaUrl } from "~/api/apiBase";
import GroupInfo from "./GroupInfo.vue";
import MediaViewer from "./MediaViewer.vue";
import { dayKey, dayLabel, formatClock, formatDuration, formatLastSeen } from "~/utils/chatTime";
import { MAX_ATTACHMENT_BYTES, uploadChatAttachment } from "~/api/chats";
import type { AttachmentType, ChatMessage } from "~/types/chat";
import type { DropdownMenuItem } from "@nuxt/ui";

const messageText = ref("");
const scrollEl = ref<HTMLElement | null>(null);

defineProps<{
  showSidebarToggle?: boolean
}>();

defineEmits<{
  openSidebar: []
}>();

const {
  selectedChat,
  currentMessages,
  sendMessage,
  deleteMessage,
  editMessage,
  ensureChatReady,
  markChatRead,
  searchMessagesInChat
} = useChats();

// Вложение, которое выбрано, но ещё не отправлено (показываем превью над полем ввода)
const attachment = ref<{ file: File, previewUrl: string, type: AttachmentType } | null>(null);
const isUploading = ref(false);
const fileInput = ref<HTMLInputElement | null>(null);
const viewingMedia = ref<{ url: string, type: AttachmentType } | null>(null);

const clearAttachment = () => {
  if (attachment.value) URL.revokeObjectURL(attachment.value.previewUrl);
  attachment.value = null;
};

const onFilePicked = (event: Event) => {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = "";
  if (!file) return;

  const isVideo = file.type.startsWith("video/");
  const isImage = file.type.startsWith("image/");
  const toast = useToast();
  if (!isVideo && !isImage) {
    toast.add({ title: "Можно прикрепить только фото или видео", color: "error" });
    return;
  }
  if (file.size > MAX_ATTACHMENT_BYTES) {
    toast.add({ title: "Файл больше 50 МБ", color: "error" });
    return;
  }

  clearAttachment();
  attachment.value = {
    file,
    previewUrl: URL.createObjectURL(file),
    type: isVideo ? "VIDEO" : "IMAGE",
  };
};

// Правый клик по сообщению: удалить у себя (любое) или у всех (только своё).
// Пока сообщение не подтверждено сервером (временный id), удалять нельзя.
const isDeletable = (msg: ChatMessage) => !!msg.id && !msg.id.startsWith("temp-");

const isDeleteForAllOpen = ref(false);
const pendingDelete = ref<ChatMessage | null>(null);
const isDeletingForAll = ref(false);

const removeForMe = async (msg: ChatMessage) => {
  try {
    await deleteMessage(msg, "me");
  } catch (e) {
    const toast = useToast();
    toast.add({ title: "Не удалось удалить сообщение", description: e instanceof Error ? e.message : String(e), color: "error" });
  }
};

const confirmDeleteForAll = async () => {
  const msg = pendingDelete.value;
  if (!msg) return;
  isDeletingForAll.value = true;
  try {
    await deleteMessage(msg, "all");
    isDeleteForAllOpen.value = false;
  } catch (e) {
    const toast = useToast();
    toast.add({ title: "Не удалось удалить сообщение у всех", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    isDeletingForAll.value = false;
  }
};

const messageMenuItems = (msg: ChatMessage): DropdownMenuItem[][] => {
  if (!isDeletable(msg)) return [];
  const items: DropdownMenuItem[] = [
    { label: "Удалить у себя", icon: "i-lucide-trash", onSelect: () => removeForMe(msg) },
  ];
  if (canEdit(msg)) {
    items.unshift({ label: "Редактировать", icon: "i-lucide-pencil", onSelect: () => startEditing(msg) });
  }
  if (isMine(msg.senderId)) {
    items.push({
      label: "Удалить у всех",
      icon: "i-lucide-trash-2",
      color: "error" as const,
      onSelect: () => {
        pendingDelete.value = msg;
        isDeleteForAllOpen.value = true;
      },
    });
  }
  return [items];
};

const openMedia = (url: string | null | undefined, type: AttachmentType | null | undefined) => {
  if (url && type) viewingMedia.value = { url, type };
};

onBeforeUnmount(clearAttachment);

// Фон конкретного чата важнее фона по умолчанию (общего для всех чатов).
// Свой фон чата/профиля перекрывает общий фон приложения; без него — прозрачно.
const chatBackgroundStyle = computed(() => {
  const url = selectedChat.value?.backgroundUrl ?? user.value?.defaultBackgroundUrl;
  return url ? { backgroundImage: `url(${apiBase()}${url})` } : {};
});

const isProfileOpen = ref(false);
const isAvatarZoomed = ref(false);
const partnerOnlineText = computed(() => {
  const online = selectedChat.value?.partnerOnline;
  if (online == null) return "";
  return online ? "в сети" : "не в сети";
});

const isSearchOpen = ref(false);
const searchQuery = ref("");
const searchResults = ref<{ id: string, senderId: string, content: string, createdAt: string }[]>([]);
const isSearching = ref(false);
const highlightedMessageId = ref<string | null>(null);
let searchDebounceTimer: ReturnType<typeof setTimeout> | null = null;
let searchRequestSeq = 0;

const runSearch = async () => {
  const query = searchQuery.value.trim();
  if (!query) {
    searchResults.value = [];
    return;
  }
  const requestId = ++searchRequestSeq;
  isSearching.value = true;
  try {
    const response = await searchMessagesInChat(query);
    if (requestId !== searchRequestSeq) return; // пришёл ответ на уже устаревший запрос - игнорируем
    searchResults.value = response.history.content.map(m => ({
      id: m.id,
      senderId: m.senderId,
      content: typeof m.content === "string" ? m.content : "",
      createdAt: m.createdAt,
    }));
  } catch (e) {
    const toast = useToast();
    toast.add({ title: "Не удалось выполнить поиск", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    if (requestId === searchRequestSeq) isSearching.value = false;
  }
};

// Динамический поиск - без нажатия Enter, но с задержкой: иначе каждое нажатие клавиши
// слало бы отдельный запрос на сервер, а предыдущий ответ мог прийти ПОСЛЕ более нового
// (гонка) - отсюда searchRequestSeq выше, который отбрасывает устаревшие ответы.
watch(searchQuery, () => {
  if (searchDebounceTimer) clearTimeout(searchDebounceTimer);
  searchDebounceTimer = setTimeout(runSearch, 300);
});

const jumpToMessage = async (messageId: string) => {
  await nextTick();
  const target = scrollEl.value?.querySelector<HTMLElement>(`[data-msg-id="${messageId}"]`);
  if (!target) {
    const toast = useToast();
    toast.add({ title: "Сообщение не найдено в загруженной истории", description: "Долистайте выше, чтобы подгрузить более старые сообщения", color: "warning" });
    return;
  }
  target.scrollIntoView({ behavior: "smooth", block: "center" });
  highlightedMessageId.value = messageId;
  setTimeout(() => {
    if (highlightedMessageId.value === messageId) highlightedMessageId.value = null;
  }, 2000);
};

watch(() => selectedChat.value?.chatId, () => {
  isSearchOpen.value = false;
  searchQuery.value = "";
  searchResults.value = [];
});

const { user } = useUserState();
const { startChatCall, joinExistingCall, activeCall, activeCallByChat, checkActiveCallForChat } = useCall();

const startingCall = ref(false);

// Звонок этого чата уже идёт где-то (мы из него вышли, или его начал собеседник), но мы
// сейчас в нём не находимся - показываем "переподключиться" вместо обычной "позвонить".
const activeCallForChat = computed(() => {
  const chatId = selectedChat.value?.chatId;
  if (!chatId) return null;
  const call = activeCallByChat.value[chatId];
  if (!call || call.status === "ENDED") return null;
  if (activeCall.value?.callId === call.callId) return null; // уже внутри - кнопка звонка не нужна вовсе, но UI и так на /call/[callId]
  return call;
});

const callSelectedChat = async () => {
  if (!selectedChat.value?.chatId || startingCall.value) return;
  startingCall.value = true;
  try {
    const call = await startChatCall(selectedChat.value.chatId);
    await navigateTo(`/call/${call.callId}`);
  } catch (e) {
    const toast = useToast();
    toast.add({
      title: "Не удалось начать звонок",
      description: e instanceof Error ? e.message : String(e),
      color: "error",
    });
  } finally {
    startingCall.value = false;
  }
};

const reconnectToCall = async () => {
  const callId = activeCallForChat.value?.callId;
  if (!callId || startingCall.value) return;
  startingCall.value = true;
  try {
    await joinExistingCall(callId);
    await navigateTo(`/call/${callId}`);
  } catch (e) {
    const toast = useToast();
    toast.add({
      title: "Не удалось переподключиться к звонку",
      description: e instanceof Error ? e.message : String(e),
      color: "error",
    });
  } finally {
    startingCall.value = false;
  }
};

watch(
  () => selectedChat.value?.chatId,
  (chatId) => {
    if (chatId) void checkActiveCallForChat(chatId);
  },
  { immediate: true }
);

const normalizeId = (raw: unknown) =>
  typeof raw === "string"
    ? raw.trim().toLowerCase().replace(/-/g, "")
    : "";

const isMine = (senderId?: string) =>
  !!senderId
  && !!user.value?.id
  && normalizeId(senderId) === normalizeId(user.value.id);

// 1:1 чат - отправитель всегда либо я, либо текущий собеседник, явно по имени, а не только
// по стороне/цвету пузыря (что легко не заметить, особенно на телефоне или при беглом чтении).
// Разделитель дня перед первым сообщением дня (как в Telegram)
// Карточка звонка: если ответили - длительность, иначе пропущенный (у принимающего) или отменённый (у звонившего)
const callTitle = (msg: ChatMessage) =>
  msg.callAnswered
    ? `Звонок · ${formatDuration(msg.callDurationSec ?? 0)}`
    : isMine(msg.senderId) ? "Отменённый звонок" : "Пропущенный звонок";
const callIcon = (msg: ChatMessage) =>
  !msg.callAnswered
    ? "i-lucide-phone-missed"
    : isMine(msg.senderId) ? "i-lucide-phone-outgoing" : "i-lucide-phone-incoming";

// Аватарка отправителя в группе - как в Telegram: только у последнего сообщения подряд от одного человека
const isGroupChat = computed(() => !!selectedChat.value?.group);
const showSenderAvatar = (index: number) => {
  const current = currentMessages.value[index];
  if (!current || isMine(current.senderId) || current.systemKind) return false;
  const next = currentMessages.value[index + 1];
  if (!next || next.systemKind || startsNewDay(index + 1)) return true;
  return normalizeId(next.senderId) !== normalizeId(current.senderId);
};
const senderAvatar = (senderId?: string) =>
  selectedChat.value?.members?.find(m => normalizeId(m.id) === normalizeId(senderId))?.avatar || "/ava.jpg";

const startsNewDay = (index: number) => {
  const current = currentMessages.value[index];
  if (!current) return false;
  const previous = index > 0 ? currentMessages.value[index - 1] : undefined;
  return dayKey(current.timestamp) !== (previous ? dayKey(previous.timestamp) : null);
};

const senderLabel = (senderId?: string) => {
  if (isMine(senderId)) return user.value?.username ?? "Вы";
  if (selectedChat.value?.group) {
    return selectedChat.value.members?.find(m => normalizeId(m.id) === normalizeId(senderId))?.username ?? "Участник";
  }
  return selectedChat.value?.username ?? "Собеседник";
};

// Шапка: в личном чате открывает профиль собеседника, в группе - информацию о группе
const isGroupInfoOpen = ref(false);
// Строка под названием: группа - число участников и онлайн; личный чат - в сети или когда был
const headerDescription = computed(() => {
  const chat = selectedChat.value;
  if (!chat) return "";
  if (chat.saved) return "Заметки для себя";
  if (chat.group) {
    const members = chat.members ?? [];
    const count = `${members.length} участников`;
    // Если в группе только вы - онлайн-счётчик не показываем
    return members.length > 1 ? `${count}, ${members.filter(m => m.online).length} в сети` : count;
  }
  if (chat.partnerOnline == null) return chat.userTag;
  // Время последнего входа может не прийти (старый бэкенд или скрыто) - тогда просто "не в сети"
  const lastSeen = formatLastSeen(chat.partnerLastSeenAt) || "не в сети";
  return `${chat.userTag} · ${chat.partnerOnline ? "в сети" : lastSeen}`;
});

const openHeaderInfo = () => {
  const chat = selectedChat.value;
  if (!chat || chat.saved) return;
  if (chat.group) isGroupInfoOpen.value = true;
  else isProfileOpen.value = true;
};

const formatTime = formatClock;

// Редактирование своего сообщения: текст уходит в поле ввода, отправка сохраняет правку.
// Сервер разрешает правку только 24 часа после отправки - здесь та же проверка, чтобы не
// показывать пункт меню, который всё равно не сработает.
const EDIT_WINDOW_MS = 24 * 60 * 60 * 1000;
const editingMessage = ref<ChatMessage | null>(null);

const canEdit = (msg: ChatMessage) => {
  if (!isDeletable(msg) || !isMine(msg.senderId)) return false;
  const sentAt = typeof msg.timestamp === "number" ? msg.timestamp : Date.parse(String(msg.timestamp));
  return Number.isFinite(sentAt) && Date.now() - sentAt < EDIT_WINDOW_MS;
};

const startEditing = (msg: ChatMessage) => {
  clearAttachment();
  editingMessage.value = msg;
  messageText.value = msg.content ?? "";
};

const cancelEditing = () => {
  editingMessage.value = null;
  messageText.value = "";
};

const submitEdit = async () => {
  const msg = editingMessage.value;
  if (!msg) return;
  const text = messageText.value.trim();
  if (!text && !msg.attachmentUrl) return;
  try {
    await editMessage(msg, text);
    cancelEditing();
  } catch (e) {
    const toast = useToast();
    toast.add({ title: "Не удалось изменить сообщение", description: e instanceof Error ? e.message : String(e), color: "error" });
  }
};

const submitMessage = async () => {
  if (editingMessage.value) {
    await submitEdit();
    return;
  }
  const text = messageText.value.trim();
  if (!text && !attachment.value) return;
  try {
    let uploaded: { url: string, type: AttachmentType } | undefined;
    if (attachment.value) {
      isUploading.value = true;
      const chatId = await ensureChatReady();
      uploaded = await uploadChatAttachment(chatId, attachment.value.file);
    }
    await sendMessage(text, uploaded);
    messageText.value = "";
    clearAttachment();
  } catch (e) {
    const toast = useToast();
    toast.add({
      title: "Не удалось отправить",
      description: e instanceof Error ? e.message : String(e),
      color: "error",
    });
  } finally {
    isUploading.value = false;
  }
};

watch(
  () => currentMessages.value.length,
  async () => {
    await nextTick();
    scrollEl.value?.scrollTo({ top: scrollEl.value.scrollHeight, behavior: "smooth" });
    // Новое сообщение пришло, пока диалог уже открыт - собеседник его тут же видит,
    // так что помечаем прочитанным сразу же, а не только при переключении чатов.
    if (selectedChat.value?.chatId) void markChatRead();
  }
);

watch(
  () => selectedChat.value,
  (chat) => {
    messageText.value = "";
    editingMessage.value = null;
    clearAttachment();
    if (chat?.chatId) void markChatRead();
  },
  { immediate: true }
);
</script>

<template>
  <div class="relative flex h-full flex-col overflow-hidden rounded-xl bg-cover bg-center" :style="chatBackgroundStyle">
    <div class="ft-chat-head shrink-0">
      <div class="flex items-center gap-2.5 px-3 py-2">
        <UButton
          v-if="showSidebarToggle"
          color="primary"
          variant="ghost"
          icon="i-lucide-panel-left-open"
          aria-label="Открыть список чатов"
          class="md:hidden"
          @click="$emit('openSidebar')"
        />
        <div v-if="selectedChat" class="flex min-w-0 flex-1 items-center justify-between gap-3">
          <div
            class="min-w-0 cursor-pointer rounded-lg transition hover:bg-[var(--paper-4)]"
            role="button"
            tabindex="0"
            title="Открыть профиль собеседника"
            @click="openHeaderInfo"
            @keydown.enter="openHeaderInfo"
          >
            <UUser
              :name="selectedChat.username"
              :description="headerDescription"
              :avatar="selectedChat.saved
                ? { icon: 'i-lucide-bookmark', class: 'bg-[var(--accent-soft)] text-[var(--accent)]' }
                : selectedChat.group && !selectedChat.avatar
                  ? { icon: 'i-lucide-users', class: 'bg-[var(--paper-4)] text-[var(--ink-2)]' }
                  : { src: selectedChat.avatar || '/ava.jpg' }"
              :chip="selectedChat.partnerOnline == null ? false : { color: selectedChat.partnerOnline ? 'success' : 'neutral' }"
              size="xl"
            />
            <div v-if="selectedChat.partnerStatusText" class="truncate pl-[3.25rem] text-xs italic text-[var(--accent)]">
              {{ selectedChat.partnerStatusText }}
            </div>
          </div>
          <div class="flex items-center gap-2">
            <UButton
              v-if="selectedChat.blockedByMe || selectedChat.blockedByPartner"
              color="neutral"
              variant="soft"
              disabled
              :label="selectedChat.blockedByMe ? 'Вы заблокировали пользователя' : 'Пользователь вас заблокировал'"
            />
            <template v-else-if="selectedChat.chatId && !selectedChat.saved && !selectedChat.group">
              <UButton
                v-if="activeCallForChat"
                color="success"
                variant="solid"
                icon="i-lucide-phone-incoming"
                label="Переподключиться"
                :loading="startingCall"
                @click="reconnectToCall"
              />
              <UButton
                v-else
                color="primary"
                variant="soft"
                icon="i-lucide-phone"
                aria-label="Позвонить"
                :loading="startingCall"
                @click="callSelectedChat"
              />
            </template>
            <ChatOptionsMenu
              @open-search="isSearchOpen = !isSearchOpen"
              @open-group-info="isGroupInfoOpen = true"
            />
          </div>
        </div>
      </div>
    </div>

    <div v-if="isSearchOpen && selectedChat" class="mx-2 mt-2 rounded-lg border border-[var(--rule)] bg-[var(--paper-1)] p-2.5">
      <div class="flex items-center gap-2">
        <UInput
          v-model="searchQuery"
          placeholder="Поиск по сообщениям этого чата"
          class="flex-1"
          icon="i-lucide-search"
          @keyup.enter="runSearch"
        />
        <UButton icon="i-lucide-x" color="neutral" variant="ghost" aria-label="Закрыть поиск" @click="isSearchOpen = false" />
      </div>
      <div v-if="searchResults.length" class="mt-2 max-h-48 space-y-1 overflow-y-auto">
        <button
          v-for="r in searchResults"
          :key="r.id"
          type="button"
          class="block w-full rounded-lg border border-[var(--rule)] bg-[var(--paper-3)] px-3 py-2 text-left text-sm transition hover:border-[var(--accent-line)] hover:bg-[var(--paper-2)]"
          @click="jumpToMessage(r.id)"
        >
          <div class="text-xs font-medium" :class="isMine(r.senderId) ? 'text-[var(--ink-2)]' : 'text-[var(--accent)]'">
            {{ senderLabel(r.senderId) }}
          </div>
          <div class="text-[var(--ink-1)]">
            {{ r.content }}
          </div>
          <div class="text-[11px] text-[var(--ink-2)]">
            {{ formatTime(r.createdAt) }}
          </div>
        </button>
      </div>
      <div v-else-if="searchQuery.trim() && !isSearching" class="mt-2 text-sm text-[var(--ink-2)]">
        Ничего не найдено
      </div>
    </div>

    <div class="relative flex min-h-0 flex-1 flex-col">
      <div
        ref="scrollEl"
        class="msg-scroll min-h-0 min-w-0 flex-1 space-y-2 overflow-y-auto overflow-x-hidden bg-transparent p-3"
      >
        <div v-if="!selectedChat" class="flex h-full items-start justify-center pt-[26vh]">
          <div class="rounded-xl border border-[var(--rule)] bg-[var(--paper-3)] px-4 py-2 text-center text-sm text-[var(--ink-2)] shadow-[var(--shadow-1)]">
            Выберите чат, чтобы начать общение
          </div>
        </div>
        <div v-else-if="!currentMessages.length" class="flex h-full items-center justify-center text-sm text-[var(--ink-3)]">
          Здесь пока нет сообщений
        </div>
        <!-- Колонка на всю ширину: сообщения у краёв, как просили. Сами пузыри ограничены 85% ширины
           (см. класс ниже), так что длинный текст не растягивается на весь экран. -->
        <div v-else class="msg-column min-w-0 space-y-2">
          <template
            v-for="(msg, index) in currentMessages"
            :key="msg.id || `${msg.chatId}-${msg.timestamp}`"
          >
            <div v-if="startsNewDay(index)" class="flex justify-center py-2">
              <span class="rounded-full border border-[var(--rule)] bg-[var(--paper-3)] px-2.5 py-0.5 text-[11.5px] text-[var(--ink-2)]">{{ dayLabel(msg.timestamp) }}</span>
            </div>
            <!-- Системное сообщение: "A добавил(а) B" - по центру, без пузыря (как в Telegram) -->
            <div v-if="msg.systemKind && msg.systemKind !== 'CALL'" class="flex justify-center py-1">
              <div class="rounded-xl border border-[var(--rule)] bg-[var(--paper-3)] px-4 py-2 text-center text-sm text-[var(--ink-2)] shadow-[var(--shadow-1)]">
                {{ msg.content }}
              </div>
            </div>
            <!-- Звонок в чате - как в Telegram: название, длительность или пропущен/отменён, время -->
            <div
              v-else-if="msg.systemKind === 'CALL'"
              class="flex w-full"
              :class="isMine(msg.senderId) ? 'justify-end' : 'justify-start'"
            >
              <div class="flex min-w-[11rem] items-center gap-3 rounded-xl bg-[var(--paper-3)] px-3 py-2">
                <div class="min-w-0 flex-1">
                  <div class="text-[13px] font-semibold text-[var(--ink-1)]">
                    {{ callTitle(msg) }}
                  </div>
                  <div class="mt-0.5 flex items-center gap-1 text-[11.5px] text-[var(--ink-3)]">
                    <UIcon :name="callIcon(msg)" class="h-3.5 w-3.5" :class="msg.callAnswered ? 'text-[var(--ok)]' : 'text-[var(--err)]'" />
                    <span>{{ formatTime(msg.timestamp) }}</span>
                  </div>
                </div>
                <UIcon name="i-lucide-phone" class="h-4 w-4 shrink-0 text-[var(--accent)]" />
              </div>
            </div>
            <div
              v-else
              class="msg-row flex w-full min-w-0"
              :class="isMine(msg.senderId) ? 'msg-mine' : 'msg-theirs'"
            >
              <!-- Место под аватарку отправителя в группах: у последнего сообщения подряд - картинка, у остальных - пусто -->
              <div v-if="isGroupChat && !isMine(msg.senderId)" class="h-8 w-8 shrink-0 self-end">
                <img
                  v-if="showSenderAvatar(index)"
                  :src="senderAvatar(msg.senderId)"
                  class="h-8 w-8 rounded-full object-cover"
                  alt=""
                >
              </div>
              <UContextMenu :items="messageMenuItems(msg)">
                <div
                  :data-msg-id="msg.id"
                  class="min-w-0 max-w-[85%] w-fit rounded-xl border px-3 py-2 transition-shadow"
                  :class="[
                    isMine(msg.senderId)
                      ? 'rounded-br-md border-[var(--bubble-out-line)] bg-[var(--bubble-out)]'
                      : 'rounded-bl-md border-[var(--bubble-in-line)] bg-[var(--bubble-in)]',
                    highlightedMessageId === msg.id ? 'ring-2 ring-[var(--accent)]' : ''
                  ]"
                >
                  <div
                    class="mb-0.5 text-xs font-medium"
                    :class="isMine(msg.senderId) ? 'text-[var(--ink-1)]' : 'text-[var(--accent)]'"
                  >
                    {{ senderLabel(msg.senderId) }}
                  </div>
                  <button
                    v-if="msg.attachmentUrl && msg.attachmentType === 'IMAGE'"
                    type="button"
                    class="mb-1 block overflow-hidden rounded-lg"
                    aria-label="Открыть фото на весь экран"
                    @click="openMedia(msg.attachmentUrl, msg.attachmentType)"
                  >
                    <img
                      :src="mediaUrl(msg.attachmentUrl) ?? ''"
                      loading="lazy"
                      class="max-h-72 max-w-full cursor-zoom-in rounded-lg object-cover transition hover:brightness-110"
                      alt=""
                    >
                  </button>
                  <video
                    v-else-if="msg.attachmentUrl && msg.attachmentType === 'VIDEO'"
                    :src="mediaUrl(msg.attachmentUrl) ?? ''"
                    controls
                    preload="metadata"
                    class="mb-1 max-h-72 max-w-full rounded-lg"
                  />
                  <div
                    v-if="msg.content"
                    class="msg-text whitespace-pre-wrap break-all break-words text-[var(--ink-1)] [overflow-wrap:anywhere]"
                  >
                    {{ msg.content }}
                  </div>
                  <div class="mt-1.5 flex items-center justify-end gap-1.5 text-[10.5px] text-[var(--ink-2)]">
                    <span v-if="msg.edited" class="italic">изменено</span>
                    <span>{{ formatTime(msg.timestamp) }}</span>
                    <UBadge
                      v-if="isMine(msg.senderId)"
                      size="xs"
                      variant="soft"
                      color="neutral"
                      :label="msg.status || 'SENT'"
                    />
                  </div>
                </div>
              </UContextMenu>
            </div>
          </template>
        </div>
      </div>

      <div
        v-if="selectedChat && (selectedChat.blockedByMe || selectedChat.blockedByPartner)"
        class="mx-3 mb-2 rounded-lg border border-[var(--rule)] bg-[var(--paper-3)] p-2.5 text-center text-sm text-[var(--ink-2)]"
      >
        {{ selectedChat.blockedByMe ? "Вы заблокировали этого пользователя - сообщения не доставляются." : "Этот пользователь заблокировал вас - сообщения не доставляются." }}
      </div>
      <div
        v-else-if="selectedChat && selectedChat.leftGroup"
        class="mx-3 mb-2 rounded-lg border border-[var(--rule)] bg-[var(--paper-3)] p-2.5 text-center text-sm text-[var(--ink-2)]"
      >
        Вы больше не участник группы. История переписки сохранена.
      </div>
      <form
        v-else-if="selectedChat"
        class="flex flex-col gap-2 bg-transparent p-2.5"
        @submit.prevent="submitMessage"
      >
        <div v-if="editingMessage" class="flex items-center gap-2 rounded-lg border border-[var(--accent-line)] bg-[var(--accent-soft)] px-3 py-1.5 text-xs text-[var(--accent)]">
          <UIcon name="i-lucide-pencil" class="h-4 w-4 shrink-0" />
          <span class="min-w-0 flex-1 truncate">Редактирование сообщения</span>
          <UButton icon="i-lucide-x" color="neutral" variant="ghost" size="xs" aria-label="Отменить редактирование" @click="cancelEditing" />
        </div>
        <div v-if="attachment" class="flex items-center gap-3 rounded-lg border border-[var(--rule)] bg-[var(--paper-3)] p-2">
          <img
            v-if="attachment.type === 'IMAGE'"
            :src="attachment.previewUrl"
            class="h-16 w-16 rounded-md object-cover"
            alt=""
          >
          <video
            v-else
            :src="attachment.previewUrl"
            muted
            class="h-16 w-16 rounded-md object-cover"
          />
          <span class="min-w-0 flex-1 truncate text-sm text-[var(--ink-2)]">{{ attachment.file.name }}</span>
          <UButton
            icon="i-lucide-x"
            color="neutral"
            variant="ghost"
            aria-label="Убрать вложение"
            :disabled="isUploading"
            @click="clearAttachment"
          />
        </div>
        <div class="flex items-center gap-2">
          <UButton
            class="rounded-full bg-[var(--paper-3)]"
            color="neutral"
            variant="soft"
            icon="i-lucide-paperclip"
            aria-label="Прикрепить фото или видео"
            :disabled="isUploading || !!editingMessage"
            @click="fileInput?.click()"
          />
          <input
            ref="fileInput"
            type="file"
            accept="image/*,video/*"
            class="hidden"
            @change="onFilePicked"
          >
          <UInput
            v-model="messageText"
            placeholder="Сообщение"
            class="flex-1"
            size="xl"
            variant="outline"
            :ui="{ base: 'rounded-full bg-[var(--paper-3)]' }"
          />
          <UButton
            type="submit"
            class="rounded-full"
            color="primary"
            :icon="editingMessage ? 'i-lucide-check' : 'i-lucide-send'"
            :aria-label="editingMessage ? 'Сохранить' : 'Отправить сообщение'"
            :loading="isUploading"
            :disabled="(!messageText.trim() && !attachment && !(editingMessage?.attachmentUrl)) || isUploading"
          />
        </div>
      </form>
    </div>

    <!-- Размер окна фиксирован: при переключении вкладок оно не должно менять высоту -->
    <UModal
      v-model:open="isProfileOpen"
      title="Профиль"
      :ui="{ content: 'h-[min(85dvh,44rem)] w-[min(92vw,34rem)] sm:max-w-[34rem]' }"
    >
      <template #content>
        <div v-if="selectedChat" class="flex h-full min-h-0 flex-col gap-3 p-6">
          <div class="flex shrink-0 flex-col items-center gap-3">
            <button
              type="button"
              class="rounded-full"
              aria-label="Открыть аватарку на весь экран"
              @click="isAvatarZoomed = true"
            >
              <img
                :src="selectedChat.avatar || '/ava.jpg'"
                class="h-32 w-32 rounded-full object-cover md:h-40 md:w-40"
                alt="avatar"
              >
            </button>
            <div class="text-center">
              <div class="text-xl font-semibold">
                {{ selectedChat.username }}
              </div>
              <div class="text-sm text-[var(--ink-2)]">
                @{{ selectedChat.userTag }}
              </div>
              <div v-if="partnerOnlineText" class="mt-1 flex items-center justify-center gap-2 text-sm">
                <span
                  class="inline-block h-2.5 w-2.5 rounded-full"
                  :class="selectedChat.partnerOnline ? 'bg-[var(--ok)]' : 'bg-[var(--ink-3)]'"
                />
                <span :class="selectedChat.partnerOnline ? 'text-[var(--ok)]' : 'text-[var(--ink-2)]'">{{ partnerOnlineText }}</span>
              </div>
            </div>
            <div
              v-if="selectedChat.partnerStatusText"
              class="w-full rounded-lg border border-[var(--accent-line)] bg-[var(--accent-soft)] px-4 py-2 text-center text-sm italic text-[var(--accent)]"
            >
              {{ selectedChat.partnerStatusText }}
            </div>
            <div class="w-full rounded-lg border border-[var(--rule)] bg-[var(--paper-2)] px-4 py-3 text-sm text-[var(--ink-1)]">
              <div class="mb-1 text-[11.5px] font-medium text-[var(--ink-3)]">
                О себе
              </div>
              <div v-if="selectedChat.partnerBio" class="whitespace-pre-wrap break-words">
                {{ selectedChat.partnerBio }}
              </div>
              <div v-else class="text-[var(--ink-3)]">
                Пока ничего не написано
              </div>
            </div>
          </div>
          <ChatMediaTabs
            v-if="selectedChat.chatId"
            :chat-id="selectedChat.chatId"
            class="min-h-0 flex-1"
          />
        </div>
      </template>
    </UModal>

    <UModal v-model:open="isDeleteForAllOpen" title="Удалить сообщение?">
      <template #content>
        <div class="flex flex-col gap-4 p-6">
          <p class="text-sm text-[var(--ink-2)]">
            Сообщение исчезнет у всех участников чата. Это действие нельзя отменить.
          </p>
          <div class="flex justify-end gap-2">
            <UButton color="neutral" variant="ghost" label="Отмена" @click="isDeleteForAllOpen = false" />
            <UButton color="error" label="Удалить у всех" :loading="isDeletingForAll" @click="confirmDeleteForAll" />
          </div>
        </div>
      </template>
    </UModal>

    <UModal v-model:open="isGroupInfoOpen" title="Группа" :ui="{ content: 'h-[min(85dvh,40rem)] w-[min(92vw,30rem)] sm:max-w-[30rem]' }">
      <template #content>
        <GroupInfo @close="isGroupInfoOpen = false" />
      </template>
    </UModal>

    <MediaViewer :item="viewingMedia" @close="viewingMedia = null" />

    <div
      v-if="isAvatarZoomed && selectedChat"
      class="fixed inset-0 z-[100] flex cursor-zoom-out items-center justify-center bg-black/90 p-4"
      @click="isAvatarZoomed = false"
    >
      <img
        :src="selectedChat.avatar || '/ava.jpg'"
        class="max-h-full max-w-full rounded-lg object-contain"
        alt="avatar"
      >
    </div>
  </div>
</template>

<style scoped>
/* Раскладка зависит от ширины области сообщений, а не экрана:
   узко - свои справа, собеседник слева; очень широко - всё слева друг под другом, текст крупнее. */
.msg-scroll {
  container: msgs / inline-size;
}
.msg-column {
  width: 100%;
}
.msg-row.msg-mine {
  justify-content: flex-end;
}
.msg-row.msg-theirs {
  justify-content: flex-start;
}
.msg-text {
  font-size: 0.875rem;
  line-height: 1.375;
}
@container msgs (min-width: 60rem) {
  .msg-row.msg-mine,
  .msg-row.msg-theirs {
    justify-content: flex-start;
  }
  .msg-text {
    font-size: 1.0625rem;
    line-height: 1.5;
  }
}
</style>
