<script setup lang="ts">
import { apiBase, mediaUrl } from "~/api/apiBase";
import GroupInfo from "./GroupInfo.vue";
import MediaViewer from "./MediaViewer.vue";
import UserProfileModal from "./UserProfileModal.vue";
import { dayKey, dayLabel, formatClock, formatDuration, formatLastSeen } from "~/utils/chatTime";
import { uploadVoice } from "~/api/voice";
import { getForwardAuthor, getChatMessage, MAX_ATTACHMENT_BYTES, uploadChatAttachment } from "~/api/chats";
import type { AttachmentType, ChatAttachment, ChatMessage, UserResponse } from "~/types/chat";
import type { DropdownMenuItem } from "@nuxt/ui";

const messageText = ref("");
const dialogEl = ref<HTMLElement | null>(null);
const scrollEl = ref<HTMLElement | null>(null);

defineProps<{
  showSidebarToggle?: boolean
}>();

defineEmits<{
  openSidebar: []
}>();

const {
  selectedChat,
  openPrivateConversation,
  findPrivateConversation,
  savedConversation,
  getSavedConversation,
  selectChat,
  chatPreviews,
  currentMessages,
  sendMessage,
  deleteMessage,
  editMessage,
  ensureChatReady,
  markChatRead,
  searchMessagesInChat
} = useChats();

const { user } = useUserState();
const originalMessage = ref<import("~/types/chat").ChatHistoryMessage | null>(null);
const replyDraft = ref<{ message: ChatMessage; quote?: string } | null>(null);
const selectionDraft = ref<{ message: ChatMessage; text: string } | null>(null);
const quoteMessage = ref<ChatMessage | null>(null);
const quoteTextEl = ref<HTMLElement | null>(null);
const quoteSelection = ref("");
const forwardProfile = ref<UserResponse | null>(null);
const profileLoading = ref(false);
const profileError = ref("");
const profileMode = ref<"partner" | "forward" | null>(null);
const profileOpen = computed({
  get: () => profileMode.value !== null,
  set: (open: boolean) => { if (!open) profileMode.value = null; },
});
const profileIsSelf = computed(() =>
  profileMode.value === "forward" && !!forwardProfile.value && forwardProfile.value.id === user.value?.id,
);
const profileChat = computed(() => {
  if (profileMode.value === "partner") return selectedChat.value;
  if (profileIsSelf.value) return savedConversation.value;
  return forwardProfile.value ? findPrivateConversation(forwardProfile.value.id) : null;
});
const profile = computed(() => {
  if (profileMode.value === "partner") return selectedChat.value;
  const author = forwardProfile.value;
  if (!author) return null;
  return {
    username: author.username,
    avatar: mediaUrl(author.avatarUrl),
    userTag: author.tag,
    partnerOnline: profileChat.value?.partnerOnline ?? author.online,
    partnerStatusText: author.statusText,
    partnerBio: author.bio,
  };
});
let profileRequest = 0;
const forwarding = ref<ChatMessage | null>(null);
const forwardSearch = ref("");
const forwardComment = ref("");
const hideForwardAuthor = ref(false);
const forwardBusy = ref(false);
const forwardTargets = computed(() => chatPreviews.value.filter(chat => chat.chatId && !chat.leftGroup && !chat.blockedByMe && !chat.blockedByPartner && (chat.username ?? "").toLowerCase().includes(forwardSearch.value.toLowerCase())));
const shortMessage = (msg: ChatMessage) => {
  if (msg.content) return msg.content;
  if (msg.attachmentType === "AUDIO") return "Голосовое сообщение";
  return msg.attachmentType === "VIDEO" ? "Видео" : "Фото";
};
const focusComposer = () => nextTick(() => dialogEl.value?.querySelector<HTMLInputElement>(".ft-composer-input")?.focus());
const startReply = (msg: ChatMessage, quote?: string) => {
  editingMessage.value = null;
  replyDraft.value = { message: msg, quote };
  selectionDraft.value = null;
  window.getSelection()?.removeAllRanges();
  void focusComposer();
};
function readSelection(container: HTMLElement, content: string) {
  const selection = window.getSelection();
  const text = selection?.toString() ?? "";
  if (!text.trim() || !selection?.anchorNode || !selection.focusNode) return "";
  if (!container.contains(selection.anchorNode) || !container.contains(selection.focusNode)) return "";
  return content.includes(text) ? text : "";
}
const captureQuote = (event: Event, msg: ChatMessage) => {
  const text = readSelection(event.currentTarget as HTMLElement, msg.content ?? "");
  selectionDraft.value = text && text.length <= 1000 ? { message: msg, text } : null;
};
function openQuoteEditor(message: ChatMessage) {
  window.getSelection()?.removeAllRanges();
  quoteSelection.value = "";
  quoteMessage.value = message;
}
function confirmQuote() {
  const message = quoteMessage.value;
  if (!message || !quoteSelection.value || quoteSelection.value.length > 1000) return;
  quoteMessage.value = null;
  startReply(message, quoteSelection.value);
}
async function showForwardProfile(message: ChatMessage) {
  if (!message.id || !message.forwardProfile) return;
  const request = ++profileRequest;
  profileMode.value = "forward";
  profileLoading.value = true;
  profileError.value = "";
  forwardProfile.value = null;
  try {
    const author = await getForwardAuthor(message.chatId, message.id);
    if (request === profileRequest) forwardProfile.value = author;
  } catch (e) {
    if (request === profileRequest) profileError.value = e instanceof Error ? e.message : "Профиль автора недоступен";
  } finally {
    if (request === profileRequest) profileLoading.value = false;
  }
}
async function messageProfile() {
  const author = profileMode.value === "forward" ? forwardProfile.value : null;
  const own = profileIsSelf.value;
  profileOpen.value = false;
  try {
    if (own) {
      await selectChat(await getSavedConversation());
    } else if (author) {
      await openPrivateConversation(author);
    }
    await focusComposer();
  } catch (e) {
    useToast().add({ title: "Не удалось открыть переписку", description: e instanceof Error ? e.message : undefined, color: "error" });
  }
}

async function searchProfileChat() {
  const own = profileIsSelf.value;
  const current = profileChat.value;
  profileOpen.value = false;
  try {
    const chat = own ? await getSavedConversation() : current;
    if (!chat?.chatId) return;
    if (selectedChat.value?.chatId !== chat.chatId) await selectChat(chat);
    if (selectedChat.value?.chatId === chat.chatId) isSearchOpen.value = true;
  } catch (e) {
    useToast().add({ title: "Не удалось открыть поиск", description: e instanceof Error ? e.message : undefined, color: "error" });
  }
}

function callProfile() {
  if (profileIsSelf.value) {
    profileOpen.value = false;
    void placeCall(startStandaloneCall);
    return;
  }
  const chat = profileChat.value;
  if (!chat?.chatId || chat.blockedByMe || chat.blockedByPartner) return;
  profileOpen.value = false;
  void callChat(chat.chatId);
}
const captureDocumentSelection = () => {
  if (quoteMessage.value) {
    const container = quoteTextEl.value;
    quoteSelection.value = container ? readSelection(container, quoteMessage.value.content ?? "") : "";
    return;
  }
  const selection = window.getSelection();
  const textNode = selection?.anchorNode;
  const element = textNode instanceof Element ? textNode : textNode?.parentElement;
  const container = element?.closest<HTMLElement>(".msg-text");
  const id = container?.closest<HTMLElement>("[data-msg-id]")?.dataset.msgId;
  const message = currentMessages.value.find(m => m.id === id);
  if (container && message && selection?.toString()) captureQuote({ currentTarget: container } as unknown as Event, message);
};
onMounted(() => document.addEventListener("selectionchange", captureDocumentSelection));
onBeforeUnmount(() => document.removeEventListener("selectionchange", captureDocumentSelection));

const openForward = (msg: ChatMessage) => {
  forwarding.value = msg;
  forwardComment.value = "";
  forwardSearch.value = "";
  hideForwardAuthor.value = false;
};
const submitForward = async (chatId: string) => {
  if (!forwarding.value?.id || forwardBusy.value) return;
  forwardBusy.value = true;
  try {
    await sendMessage("", undefined, { forwardMessageId: forwarding.value.id, hideForwardAuthor: hideForwardAuthor.value }, chatId);
    forwarding.value = null;
    if (forwardComment.value.trim()) await sendMessage(forwardComment.value.trim(), undefined, {}, chatId);
    useToast().add({ title: "Сообщение переслано", color: "success" });
  } catch (e) {
    useToast().add({ title: "Не удалось отправить", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally { forwardBusy.value = false; }
};

// Вложение, которое выбрано, но ещё не отправлено (показываем превью над полем ввода)
const attachment = ref<{ file: File, previewUrl: string, type: AttachmentType } | null>(null);
const isUploading = ref(false);
const viewingMedia = ref<{ url: string, type: AttachmentType } | null>(null);

const clearAttachment = () => {
  if (attachment.value) URL.revokeObjectURL(attachment.value.previewUrl);
  attachment.value = null;
};

const onFilePicked = (file: File) => {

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
  const actions: DropdownMenuItem[] = [
    { label: "Ответить", icon: "i-lucide-reply", onSelect: () => startReply(msg) },
    ...(msg.content?.trim() ? [{ label: "Выбрать фрагмент для ответа", icon: "i-lucide-quote", onSelect: () => openQuoteEditor(msg) }] : []),
    { label: "Переслать", icon: "i-lucide-forward", onSelect: () => openForward(msg) },
  ];
  if (selectionDraft.value && selectionDraft.value.message.id === msg.id) {
    const quote = selectionDraft.value.text;
    actions.unshift({ label: "Цитировать выделенное", icon: "i-lucide-quote", onSelect: () => startReply(msg, quote) });
  }
  return [actions, items];
};

const openMedia = (url: string | null | undefined, type: AttachmentType | null | undefined) => {
  if (url && type) viewingMedia.value = { url, type };
};

onBeforeUnmount(clearAttachment);

// Фон конкретного чата важнее фона по умолчанию (общего для всех чатов).
// Свой фон чата/профиля перекрывает общий фон приложения; без него — прозрачно.
const chatBackgroundStyle = computed(() => ({}));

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
    if (!selectedChat.value?.chatId) return;
    try { originalMessage.value = await getChatMessage(selectedChat.value.chatId, messageId); }
    catch (e) { useToast().add({ title: "Исходное сообщение недоступно", description: e instanceof Error ? e.message : String(e), color: "warning" }); }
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

const { startChatCall, startStandaloneCall, joinExistingCall, activeCall, activeCallByChat, checkActiveCallForChat } = useCall();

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

const callSelectedChat = () => callChat(selectedChat.value?.chatId);

const callChat = (chatId?: string | null) => {
  if (chatId) return placeCall(() => startChatCall(chatId));
};

const placeCall = async (start: typeof startStandaloneCall) => {
  if (startingCall.value) return;
  startingCall.value = true;
  try {
    const call = await start();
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
const joinsPrevious = (index: number) => {
  const current = currentMessages.value[index], previous = currentMessages.value[index - 1];
  return !!current && !!previous && !current.systemKind && !previous.systemKind
    && current.senderId === previous.senderId && !startsNewDay(index)
    && Math.abs(new Date(current.timestamp ?? 0).getTime() - new Date(previous.timestamp ?? 0).getTime()) < 300000;
};
const showSenderAvatar = (index: number) => {
  const current = currentMessages.value[index];
  if (!current || isMine(current.senderId) || current.systemKind) return false;
  const next = currentMessages.value[index + 1];
  if (!next || next.systemKind || startsNewDay(index + 1)) return true;
  return !joinsPrevious(index + 1);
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
  if (chat.partnerOnline == null) return "";
  if (chat.partnerOnline) return "В сети";
  return formatLastSeen(chat.partnerLastSeenAt) || "не в сети";
});

const openHeaderInfo = () => {
  const chat = selectedChat.value;
  if (!chat || chat.saved) return;
  if (chat.group) isGroupInfoOpen.value = true;
  else profileMode.value = "partner";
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
  replyDraft.value = null;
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

async function sendVoiceMessage(file: File) {
  const reply = replyDraft.value;
  const chatId = await ensureChatReady();
  const uploaded = await uploadVoice<ChatAttachment>(`/chats/${chatId}/voice`, file);
  await sendMessage("", uploaded, { replyToId: reply?.message.id, quoteText: reply?.quote }, chatId);
  if (selectedChat.value?.chatId === chatId && replyDraft.value === reply) replyDraft.value = null;
}

const submitMessage = async () => {
  if (isUploading.value) return;
  if (editingMessage.value) {
    await submitEdit();
    return;
  }
  const text = messageText.value.trim();
  if (!text && !attachment.value) return;
  isUploading.value = true;
  try {
    let uploaded: { url: string, type: AttachmentType } | undefined;
    if (attachment.value) {
      isUploading.value = true;
      const chatId = await ensureChatReady();
      uploaded = await uploadChatAttachment(chatId, attachment.value.file);
    }
    await sendMessage(text, uploaded, { replyToId: replyDraft.value?.message.id, quoteText: replyDraft.value?.quote });
    replyDraft.value = null;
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
  () => selectedChat.value?.chatId,
  (chat) => {
    messageText.value = "";
    editingMessage.value = null;
    replyDraft.value = null;
    selectionDraft.value = null;
    quoteMessage.value = null;
    profileOpen.value = false;
    profileRequest++;
    clearAttachment();
    if (chat) void markChatRead();
  },
  { immediate: true }
);
</script>

<template>
  <div ref="dialogEl" class="relative flex h-full flex-col overflow-hidden rounded-xl bg-cover bg-center" :style="chatBackgroundStyle">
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
            class="min-w-0 cursor-pointer rounded-lg"
            role="button"
            tabindex="0"
            title="Открыть профиль собеседника"
            @click="openHeaderInfo"
            @keydown.enter="openHeaderInfo"
          >
            <UUser
              :name="selectedChat.username"
              :ui="{ wrapper: 'min-w-0', name: 'truncate' }"
              :avatar="selectedChat.saved
                ? { icon: 'i-lucide-bookmark', class: 'bg-[var(--accent-soft)] text-[var(--accent)]' }
                : selectedChat.group && !selectedChat.avatar
                  ? { icon: 'i-lucide-users', class: 'bg-[var(--paper-4)] text-[var(--ink-2)]' }
                  : { src: selectedChat.avatar || '/ava.jpg' }"
              size="xl"
            >
              <template v-if="headerDescription || selectedChat.partnerStatusText" #description>
                <span class="flex min-w-0 items-baseline gap-1.5">
                  <span v-if="headerDescription" class="max-w-full shrink-0 truncate"
                        :class="{ 'text-xs text-[var(--accent)]': !selectedChat.saved && !selectedChat.group && selectedChat.partnerOnline }">
                    {{ headerDescription }}
                  </span>
                  <span v-if="headerDescription && selectedChat.partnerStatusText" class="shrink-0 text-xs text-[var(--ink-2)]" aria-hidden="true">·</span>
                  <span v-if="selectedChat.partnerStatusText" class="min-w-0 whitespace-normal text-xs leading-4 italic text-[var(--accent)] [overflow-wrap:anywhere]">
                    {{ selectedChat.partnerStatusText }}
                  </span>
                </span>
              </template>
            </UUser>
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
            <UButton color="neutral" variant="ghost" icon="i-lucide-search" aria-label="Поиск по сообщениям" @click="isSearchOpen = !isSearchOpen" />
            <ChatOptionsMenu
              @open-search="isSearchOpen = !isSearchOpen"
              @open-group-info="isGroupInfoOpen = true"
            />
          </div>
        </div>
        <div v-else class="flex min-h-12 items-center text-sm font-medium text-[var(--ink-2)]">Чаты</div>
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
        class="msg-scroll min-h-0 min-w-0 flex-1 overflow-y-auto overflow-x-hidden bg-transparent px-3 py-4 sm:px-[22px]"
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
        <div v-else class="msg-column min-w-0 space-y-1">
          <template
            v-for="(msg, index) in currentMessages"
            :key="msg.id || `${msg.chatId}-${msg.timestamp}`"
          >
            <div v-if="startsNewDay(index)" class="flex justify-center py-2">
              <span class="rounded-xl border border-[var(--rule)] bg-[var(--paper-3)] px-2.5 py-0.5 text-[11.5px] text-[var(--ink-2)]">{{ dayLabel(msg.timestamp) }}</span>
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
              :class="[isMine(msg.senderId) ? 'msg-mine' : 'msg-theirs', { 'msg-joined': joinsPrevious(index) }]"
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
                  class="message-bubble min-w-0 w-fit transition-shadow"
                  :class="[
                    isMine(msg.senderId)
                      ? 'message-bubble--mine'
                      : 'message-bubble--theirs',
                    msg.attachmentType === 'IMAGE' ? 'message-bubble--image' : msg.attachmentType === 'VIDEO' && msg.attachmentUrl && !msg.content && !msg.reply && !msg.forwardAuthor ? 'message-bubble--media' : '',
                    highlightedMessageId === msg.id ? 'ring-2 ring-[var(--accent)]' : ''
                  ]"
                >
                  <div
                    v-if="isGroupChat && !isMine(msg.senderId) && !joinsPrevious(index)"
                    class="mb-0.5 text-xs font-semibold text-[var(--accent)]"
                  >
                    {{ senderLabel(msg.senderId) }}
                  </div>
                  <div v-if="msg.forwardAuthor" class="forward-label">
                    <UIcon name="i-lucide-forward" /> Переслано от
                    <button v-if="msg.forwardProfile" type="button" class="cursor-pointer rounded-sm hover:underline focus-visible:underline"
                            @click="showForwardProfile(msg)">{{ msg.forwardAuthor }}</button>
                    <span v-else>{{ msg.forwardAuthor }}</span>
                  </div>
                  <button v-if="msg.reply" class="reply-preview" type="button" :disabled="msg.reply.unavailable" @click="jumpToMessage(msg.reply.messageId)">
                    <strong>{{ msg.reply.author || 'Исходное сообщение' }} <span v-if="msg.reply.quote">❞</span></strong>
                    <span>{{ msg.reply.text }}</span>
                  </button>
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
                  <ChatVoiceMessage v-else-if="msg.attachmentUrl && msg.attachmentType === 'AUDIO'" :url="msg.attachmentUrl" class="my-1" />
                  <span
                    v-if="msg.content"
                    class="msg-text whitespace-pre-wrap text-[var(--ink-1)] [overflow-wrap:anywhere]"
                    @mouseup="captureQuote($event, msg)" @touchend="captureQuote($event, msg)" @contextmenu="captureQuote($event, msg)"
                  >
                    {{ msg.content }}
                  </span>
                  <span class="message-meta ml-2 inline-flex items-center gap-1 whitespace-nowrap align-baseline text-[10.5px] text-[var(--ink-2)]" :class="{ 'message-meta--media': (msg.attachmentType === 'IMAGE' || msg.attachmentType === 'VIDEO') && msg.attachmentUrl && !msg.content && !msg.reply && !msg.forwardAuthor }">
                    <span v-if="msg.edited" class="italic">изменено</span>
                    <span>{{ formatTime(msg.timestamp) }}</span>
                    <UIcon
                      v-if="isMine(msg.senderId)"
                      :name="msg.status === 'READ' || msg.status === 'DELIVERED' ? 'i-lucide-check-check' : 'i-lucide-check'"
                      class="h-3.5 w-3.5"
                      :class="msg.status === 'READ' ? 'text-[var(--accent)]' : 'text-[var(--ink-2)]'"
                      :aria-label="msg.status === 'READ' ? 'Прочитано' : msg.status === 'DELIVERED' ? 'Доставлено' : 'Отправлено'"
                    />
                  </span>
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
        class="mx-auto flex w-full max-w-[920px] flex-col gap-2 bg-transparent p-2.5"
        @submit.prevent="submitMessage"
      >
        <div v-if="selectionDraft" class="flex items-center justify-between gap-2 text-sm">
          <button type="button" class="text-[var(--accent)]" @click="startReply(selectionDraft.message, selectionDraft.text)">Ответить на выделенный фрагмент</button>
          <UButton icon="i-lucide-x" variant="ghost" aria-label="Отменить выделение" @click="selectionDraft = null" />
        </div>
        <div v-if="replyDraft" class="reply-draft">
          <UIcon name="i-lucide-reply" class="shrink-0 text-[var(--accent)]" />
          <div class="min-w-0 flex-1"><strong>{{ replyDraft.quote ? 'Цитата' : 'Ответ' }} · {{ senderLabel(replyDraft.message.senderId) }}</strong><p class="truncate">{{ replyDraft.quote || shortMessage(replyDraft.message) }}</p></div>
          <UButton v-if="replyDraft.message.content?.trim()" icon="i-lucide-quote" variant="ghost" aria-label="Выбрать фрагмент" title="Выбрать фрагмент" @click="openQuoteEditor(replyDraft.message)" />
          <UButton icon="i-lucide-x" variant="ghost" aria-label="Отменить ответ" @click="replyDraft = null" />
        </div>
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
        <ChatMessageComposer :key="selectedChat?.partnerId" v-model="messageText" :send-voice="sendVoiceMessage" accept="image/*,video/*" :busy="isUploading" :editing="!!editingMessage" :has-attachment="!!attachment || !!editingMessage?.attachmentUrl" @file="onFilePicked" @submit="submitMessage" />
      </form>
    </div>

    <UserProfileModal
      v-model:open="profileOpen"
      :profile="profile"
      :chat-id="profileChat?.chatId"
      :loading="profileMode === 'forward' && profileLoading"
      :error="profileMode === 'forward' ? profileError : undefined"
      :own-profile="profileIsSelf"
      :call-disabled="startingCall || profileChat?.blockedByMe || profileChat?.blockedByPartner"
      @message="messageProfile"
      @call="callProfile"
      @search="searchProfileChat"
    />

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

  <UModal :open="!!quoteMessage" title="Ответить цитатой" @update:open="value => { if (!value) quoteMessage = null }">
    <template #body>
      <div v-if="quoteMessage" class="space-y-3">
        <p class="text-sm text-[var(--ink-2)]">Выдели фрагмент текста для цитаты.</p>
        <div class="max-h-[45dvh] overflow-y-auto rounded-xl bg-[var(--bubble-in)] p-3">
          <strong class="text-sm text-[var(--accent)]">{{ senderLabel(quoteMessage.senderId) }}</strong>
          <p ref="quoteTextEl" class="mt-1 cursor-text select-text whitespace-pre-wrap [overflow-wrap:anywhere]">{{ quoteMessage.content }}</p>
        </div>
        <p v-if="quoteSelection.length > 1000" role="alert" class="text-sm text-[var(--err)]">Выдели до 1000 символов.</p>
        <UButton v-if="quoteMessage.id" icon="i-lucide-arrow-up-right" label="Показать в чате" color="neutral" variant="ghost"
                 @click="jumpToMessage(quoteMessage.id!); quoteMessage = null" />
      </div>
    </template>
    <template #footer>
      <div class="flex w-full flex-wrap justify-end gap-2">
        <UButton label="Отмена" color="neutral" variant="ghost" @click="quoteMessage = null" />
        <UButton label="Цитировать выделенное" :disabled="!quoteSelection || quoteSelection.length > 1000" @click="confirmQuote" />
      </div>
    </template>
  </UModal>

  <UModal :open="!!originalMessage" title="Исходное сообщение" @update:open="value => { if (!value) originalMessage = null }">
    <template #body><div v-if="originalMessage" class="flex flex-col gap-3">
      <strong class="text-[var(--accent)]">{{ senderLabel(originalMessage.senderId) }}</strong>
      <p class="whitespace-pre-wrap break-words text-sm">{{ originalMessage.content }}</p>
      <img v-if="originalMessage.attachmentType === 'IMAGE'" :src="mediaUrl(originalMessage.attachmentUrl) || ''" alt="Вложение" class="max-h-80 object-contain">
      <video v-if="originalMessage.attachmentType === 'VIDEO'" :src="mediaUrl(originalMessage.attachmentUrl) || ''" controls class="max-h-80" />
      <ChatVoiceMessage v-if="originalMessage.attachmentType === 'AUDIO' && originalMessage.attachmentUrl" :url="originalMessage.attachmentUrl" />
      <span class="text-xs text-[var(--ink-2)]">{{ dayLabel(originalMessage.createdAt) }} · {{ formatTime(originalMessage.createdAt) }}</span>
    </div></template>
  </UModal>
  <UModal :open="!!forwarding" title="Переслать сообщение" @update:open="value => { if (!value && !forwardBusy) forwarding = null }">
    <template #body>
      <div class="flex flex-col gap-3">
        <div v-if="forwarding" class="reply-preview"><strong>{{ senderLabel(forwarding.senderId) }}</strong><span>{{ shortMessage(forwarding) }}</span></div>
        <UCheckbox v-model="hideForwardAuthor" label="Скрыть имя автора" />
        <UInput v-model="forwardComment" placeholder="Добавить комментарий" aria-label="Комментарий к пересылке" :disabled="forwardBusy" />
        <UInput v-model="forwardSearch" icon="i-lucide-search" placeholder="Найти чат" aria-label="Поиск чата для пересылки" />
        <div class="max-h-72 overflow-y-auto">
          <button v-for="chat in forwardTargets" :key="chat.chatId!" type="button" class="forward-target" :disabled="forwardBusy" @click="submitForward(chat.chatId!)">
            <img :src="chat.avatar || '/ava.jpg'" alt="" class="h-9 w-9 rounded-full object-cover"><span>{{ chat.username }}</span><UIcon name="i-lucide-send" class="ml-auto" />
          </button>
          <p v-if="!forwardTargets.length" class="py-4 text-sm text-[var(--ink-2)]">Нет доступных чатов</p>
        </div>
      </div>
    </template>
  </UModal>
  </div>
</template>

<style scoped>
.msg-column {
  width: min(100%, 900px);
  margin-inline: auto;
}
.msg-row { align-items:flex-end; gap:7px; margin-top:8px; }
.msg-row.msg-joined { margin-top:3px; }
.message-meta { margin-top:0; min-height:15px; }
.msg-row.msg-mine {
  justify-content: flex-end;
}
.msg-row.msg-theirs {
  justify-content: flex-start;
}
.msg-text {
  font-size: 14px;
  line-height: 1.48;
}
.message-bubble {
  max-width: min(85%, 560px);
  padding: 6px 10px 4px;
  border-radius: calc(var(--ui-radius) * 1.5);
}
.message-bubble--mine { background: var(--bubble-out); border-bottom-right-radius: calc(var(--ui-radius) * .5); }
.message-bubble--theirs { background: var(--bubble-in); border-bottom-left-radius: calc(var(--ui-radius) * .5); }
.message-bubble--media { position: relative; padding: 0; background: transparent; }
.message-bubble--image { position: relative; padding: 0; background: transparent; }
.message-bubble--image .msg-text { display: inline; }
.message-meta--media { position: absolute; right: 6px; bottom: 8px; padding: 2px 5px; border-radius: 8px; background: rgba(0,0,0,.62); color: #fff; }
.message-meta--media :deep(svg) { color: #fff; }
.reply-preview { display:flex; flex-direction:column; gap:2px; width:100%; min-width:0; margin:3px 0 5px; padding:6px 9px; border-left:3px solid var(--accent); border-radius:5px; background:var(--accent-soft); text-align:left; font-size:13px; overflow:hidden; }
.reply-preview strong { color:var(--accent); font-weight:600; }
.reply-preview > span { display:-webkit-box; -webkit-line-clamp:2; -webkit-box-orient:vertical; overflow:hidden; overflow-wrap:anywhere; }
.reply-draft { display:flex; align-items:center; gap:10px; padding:7px 10px; border-left:3px solid var(--accent); border-radius:6px; background:var(--paper-3); font-size:13px; }
.reply-draft strong, .forward-label { color:var(--accent); font-size:12px; }
.forward-label { margin-bottom:4px; overflow-wrap:anywhere; }
.forward-target { display:flex; align-items:center; gap:10px; width:100%; padding:10px; border-radius:8px; text-align:left; }
.forward-target:hover { background:var(--accent-soft); }
.forward-target:disabled { opacity:.5; }
</style>
