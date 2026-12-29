import { clearPrivateFiles, decryptIncoming, privateHistory, sendPrivate, encryptOutgoing } from "~/api/privateMessages"
import type { StompSubscription } from "@stomp/stompjs"
import { apiBase, mediaUrl } from "~/api/apiBase"
import { fetchMe } from "~/api/auth"
import {
  createPrivateChat,
  findChatByTag,
  getAllChatsPreview,
  uploadChatBackground as uploadChatBackgroundApi,
  resetChatBackground as resetChatBackgroundApi,
  blockChatPartner as blockChatPartnerApi,
  unblockChatPartner as unblockChatPartnerApi,
  deleteChatForMe as deleteChatForMeApi,
  deleteChatForEveryone as deleteChatForEveryoneApi,
  setChatMuted as setChatMutedApi,
  setGroupCover as setGroupCoverApi,
  pinChat as pinChatApi,
  unpinChat as unpinChatApi,
  removeGroupMember as removeGroupMemberApi,
  setGroupAdmin as setGroupAdminApi,
  setGroupAvatar as setGroupAvatarApi,
  resetGroupAvatar as resetGroupAvatarApi,
  createGroupInvite as createGroupInviteApi,
  deleteMessageForEveryone as deleteMessageForEveryoneApi,
  editChatMessage as editChatMessageApi,
  deleteMessageForMe as deleteMessageForMeApi,
  createGroupChat as createGroupChatApi,
  addGroupMember as addGroupMemberApi,
  leaveGroup as leaveGroupApi
} from "~/api/chats"
import type {
  AttachmentType,
  GroupRole,
  ChatFinderResponse,
  ChatMessage,
  ChatPreviewDTO,
  UserResponse,
  MessageStatus,
  SendMessageRequest
} from "~/types/chat"

export type ChatFilter = "all" | "personal" | "servers"

export type ChatPreviewUI = {
  partnerId: string
  chatId: string | null
  userTag: string
  username: string
  avatar: string | null
  type: "personal"
  lastMessage: string
  lastMessageAt: string | null
  /** Статус последнего сообщения текущего пользователя (из WS / локально при отправке) */
  lastOutgoingStatus?: MessageStatus | null
  alreadyExists: boolean
  unreadCount: number
  notificationsMuted?: boolean
  groupCoverUrl?: string | null
  /** Кто прислал lastMessage - для "Вы: ..." в списке чатов у отправителя */
  lastMessageSenderId?: string | null
  /** null, если собеседники заблокировали друг друга (см. ChatPreviewDTO) */
  partnerOnline?: boolean | null
  partnerLastSeenAt?: string | null
  partnerStatusText?: string | null
  partnerBio?: string | null
  backgroundUrl?: string | null
  blockedByMe?: boolean
  blockedByPartner?: boolean
  /** "Избранное" - чат с самим собой (без звонков, блокировки и удаления) */
  saved?: boolean
  /** Время закрепления у текущего пользователя; null - не закреплён */
  pinnedAt?: string | null
  /** Групповой чат */
  group?: boolean
  title?: string | null
  members?: GroupMemberUI[]
  /** Имя автора последнего сообщения (для групп) */
  lastMessageSenderName?: string | null
  /** Моя роль в группе */
  myRole?: GroupRole | null
  /** Я больше не участник группы: история видна, писать нельзя */
  leftGroup?: boolean
}

export type GroupMemberUI = {
  id: string
  username: string
  tag: string
  avatar: string | null
  role: GroupRole
  online: boolean
}

function normalizeTagForRequest(tag: string) {
  const t = tag.replace(/\s+/g, "").trim()
  if (!t) return ""
  return t.startsWith("@") ? t.slice(1) : t
}

// Закреплённые - сверху (по времени закрепления), остальные - по времени последнего сообщения
function sortPreviews(list: ChatPreviewUI[]) {
  return [...list].sort((a, b) => {
    const pinA = a.pinnedAt ? Date.parse(a.pinnedAt) : null
    const pinB = b.pinnedAt ? Date.parse(b.pinnedAt) : null
    if (pinA !== null || pinB !== null) {
      if (pinA === null) return 1
      if (pinB === null) return -1
      return pinB - pinA
    }
    const atA = a.lastMessageAt ? Date.parse(a.lastMessageAt) : -Infinity
    const atB = b.lastMessageAt ? Date.parse(b.lastMessageAt) : -Infinity
    return atB - atA
  })
}

function upsertPreview(list: ChatPreviewUI[], incoming: ChatPreviewUI) {
  const idx = list.findIndex((p) => {
    if (incoming.chatId && p.chatId) return p.chatId === incoming.chatId
    return p.partnerId === incoming.partnerId
  })

  if (idx >= 0) {
    const existing = list[idx]!
    const merged = { ...existing, ...incoming }

    if (
      existing.lastOutgoingStatus
      && incoming.lastOutgoingStatus == null
      && incoming.lastMessage === existing.lastMessage
    ) {
      merged.lastOutgoingStatus = existing.lastOutgoingStatus
    }

    const next = [...list.slice(0, idx), merged, ...list.slice(idx + 1)]
    return sortPreviews(next)
  }

  return sortPreviews([incoming, ...list])
}

function dtoToPreview(dto: ChatPreviewDTO): ChatPreviewUI {
  const status = dto.status ?? (dto as ChatPreviewDTO & { lastMessageStatus?: MessageStatus }).lastMessageStatus ?? null
  const partner = dto.partner
  const isGroup = !!dto.group

  return {
    partnerId: partner?.id ?? dto.chatId ?? "",
    chatId: dto.chatId,
    userTag: partner?.tag ?? "",
    // В "Избранном" собеседник - это сам пользователь, показываем название вместо его ника
    username: isGroup ? (dto.title ?? "Группа") : dto.saved ? "Избранное" : (partner?.username ?? ""),
    // У группы - своё фото (если поставили), у личного чата - аватарка собеседника
    avatar: isGroup
      ? mediaUrl(dto.groupAvatarUrl ?? null)
      : dto.saved ? null : mediaUrl(partner?.avatarUrl ?? null),
    myRole: dto.myRole ?? null,
    leftGroup: dto.leftGroup ?? false,
    type: "personal",
    saved: dto.saved ?? false,
    pinnedAt: dto.pinnedAt ?? null,
    group: isGroup,
    title: dto.title ?? null,
    members: (dto.members ?? []).map(m => ({
      id: m.id,
      username: m.username,
      tag: m.tag,
      avatar: mediaUrl(m.avatarUrl),
      role: m.role,
      online: m.online ?? false,
    })),
    lastMessageSenderName: dto.lastMessageSenderName ?? null,
    lastMessage: dto.lastMessage ?? "",
    lastMessageAt: dto.lastMessageAt ?? null,
    lastOutgoingStatus: status,
    alreadyExists: true,
    unreadCount: dto.unreadCount ?? 0,
    notificationsMuted: dto.notificationsMuted ?? false,
    groupCoverUrl: mediaUrl(dto.groupCoverUrl ?? null),
    lastMessageSenderId: dto.lastMessageSenderId ?? null,
    partnerOnline: isGroup ? null : (partner?.online ?? null),
    partnerLastSeenAt: isGroup ? null : (partner?.lastSeenAt ?? null),
    partnerStatusText: isGroup ? null : (partner?.statusText ?? null),
    partnerBio: isGroup ? null : (partner?.bio ?? null),
    backgroundUrl: dto.backgroundUrl ?? null,
    blockedByMe: dto.blockedByMe ?? false,
    blockedByPartner: dto.blockedByPartner ?? false,
  }
}

function finderToPreview(dto: ChatFinderResponse): ChatPreviewUI {
  return {
    partnerId: dto.partner.id,
    chatId: dto.chatId,
    userTag: dto.partner.tag,
    username: dto.partner.username,
    avatar: mediaUrl(dto.partner.avatarUrl),
    type: "personal",
    lastMessage: dto.alreadyExists ? (dto.lastMessage ?? "") : "здесь пока нет сообщений",
    lastMessageAt: dto.lastMessageAt ?? null,
    alreadyExists: dto.alreadyExists,
    unreadCount: 0,
    lastMessageSenderId: null,
    partnerOnline: dto.partner.online ?? null,
    partnerStatusText: dto.partner.statusText ?? null,
    partnerBio: dto.partner.bio ?? null,
  }
}

// Текст для превью чата: если текста нет, показываем тип вложения ("Фото"/"Видео")
const previewTextOf = (content: string | null | undefined, attachmentType?: AttachmentType | null): string => {
  if (content) return content;
  if (attachmentType === "AUDIO") return "Голосовое сообщение";
  if (attachmentType === "VIDEO") return "Видео";
  if (attachmentType === "IMAGE") return "Фото";
  return "";
};

export function decodeMessageContent(content: unknown): string {
  if (typeof content === "string") return content
  if (Array.isArray(content)) {
    try {
      return new TextDecoder().decode(new Uint8Array(content as number[]))
    } catch {
      return ""
    }
  }
  return ""
}

function canonicalUserId(raw: unknown) {
  if (typeof raw !== "string") return ""
  const s = raw.trim().toLowerCase()
  if (!s) return ""
  return s.replace(/-/g, "")
}

let chatRealtimeWatchersStarted = false
let latestSearchRequestId = 0

export const useChats = () => {
  const { token, user } = useUserState()

  const chatPreviews = useState<ChatPreviewUI[]>("chatPreviews", () => [])
  const activeFilter = useState<ChatFilter>("chatFilter", () => "all")
  const selectedChat = useState<ChatPreviewUI | null>("selectedChat", () => null)
  const searchTag = useState<string>("chatSearchTag", () => "")
  const isSearching = useState<boolean>("chatSearchLoading", () => false)
  const lastSearchedTag = useState<string>("chatLastSearchedTag", () => "")

  // messages per chatId
  const messagesByChatId = useState<Record<string, ChatMessage[]>>("chatMessagesById", () => ({}))
  const isWsConnected = useState<boolean>("wsConnected", () => false)
  const pendingOutbox = useState<Record<string, string>>("chatPendingOutbox", () => ({}))

  const chatTopicSub = useState<StompSubscription | null>("chatTopicSub", () => null)

  const filteredChats = computed(() => {
    let list = chatPreviews.value
    if (activeFilter.value !== "all") {
      list = list.filter(c => c.type === activeFilter.value)
    }

    // Поиск по @тегу - отдельный сценарий (см. searchChat): точный запрос к бэкенду среди
    // ВСЕХ пользователей платформы, для старта чата с новым человеком - подменяет
    // chatPreviews целиком, сюда не попадает. Без "@" - обычное имя, ищем только среди уже
    // существующих чатов, локально и мгновенно, без похода на бэкенд.
    const query = searchTag.value.trim()
    if (query && !query.startsWith("@")) {
      const needle = query.toLowerCase()
      list = list.filter(c => c.username.toLowerCase().includes(needle))
    }

    return list
  })

  const currentMessages = computed(() => {
    const chatId = selectedChat.value?.chatId
    if (!chatId) return []
    return messagesByChatId.value[chatId] ?? []
  })

  const loadHistory = async (chatId: string) => {
    const id = user.value?.id
    if (!id) return
    const response = await privateHistory(id, chatId)
    if (user.value?.id !== id) return
    const content = response.history?.content ?? []
    // backend returns DESC order; UI usually needs ASC
    const normalized = [...content]
      .reverse()
      .map(m => ({
        id: m.id,
        chatId,
        senderId: m.senderId,
        content: decodeMessageContent(m.content),
        timestamp: m.createdAt,
        status: (m.status as ChatMessage["status"]) ?? "SENT",
        privateFile: m.privateFile,
        attachmentUrl: m.attachmentUrl ?? null,
        attachmentType: m.attachmentType ?? null,
        reply: m.reply,
        forwardAuthor: m.forwardAuthor,
        forwardProfile: m.forwardProfile,
        edited: !!m.editedAt,
        systemKind: m.systemKind ?? null,
        callAnswered: m.callAnswered ?? null,
        callDurationSec: m.callDurationSec ?? null,
      }))

    messagesByChatId.value = {
      ...messagesByChatId.value,
      [chatId]: normalized,
    }
  }

  const loadUserChatPreviews = async () => {
    if (!import.meta.client) return
    if (!token.value) return

    try {
      const previews = await getAllChatsPreview()
      chatPreviews.value = sortPreviews(previews.map(dtoToPreview))
    } catch (error) {
      console.error("Failed to load user chat previews:", error)
    }
  }

  const connectWsIfNeeded = async () => {
    if (!import.meta.client) return
    if (!token.value) return

    const socket = useChatSocket()
    await socket.ensureConnected({
      accessToken: token.value,
      baseHttpUrl: apiBase(),
      handlers: {
        onConnectedChange: v => {
          isWsConnected.value = v
          if (v && selectedChat.value?.chatId && chatTopicSub.value) {
            void openChatSubscription(selectedChat.value.chatId)
          }
        },
        onPreview: (dto) => {
          const preview = dtoToPreview(dto)
          chatPreviews.value = upsertPreview(chatPreviews.value, preview)
          // Открытый чат обновляем сразу, а не через фоновое обновление статусов
          if (selectedChat.value?.chatId === preview.chatId) {
            selectedChat.value = { ...selectedChat.value, ...preview }
          }
        },
        onPersonalStatus: (msg) => {
          // backend sends DELIVERED to sender with full message fields,
          // and READ as status-only payload (no id).
          const chatId = msg.chatId
          if (!chatId) return
          const list = messagesByChatId.value[chatId] ?? []
          const myCanon = canonicalUserId(user.value?.id)

          if (msg.id) {
            messagesByChatId.value = {
              ...messagesByChatId.value,
              [chatId]: list.map(m => (m.id === msg.id ? { ...m, status: msg.status } : m)),
            }
            const senderCanon = canonicalUserId(msg.senderId)
            if (
              msg.status
              && myCanon
              && senderCanon
              && senderCanon === myCanon
            ) {
              const p = chatPreviews.value.find(c => c.chatId === chatId)
              if (p) {
                chatPreviews.value = upsertPreview(chatPreviews.value, {
                  ...p,
                  lastOutgoingStatus: msg.status as MessageStatus,
                })
              }
            }
            return
          }

          if (msg.status === "READ") {
            messagesByChatId.value = {
              ...messagesByChatId.value,
              [chatId]: list.map(m => ({ ...m, status: "READ" })),
            }
            const p = chatPreviews.value.find(c => c.chatId === chatId)
            if (p && myCanon) {
              const lastOutgoing = [...list].reverse().find(m => canonicalUserId(m.senderId) === myCanon)
              if (lastOutgoing) {
                chatPreviews.value = upsertPreview(chatPreviews.value, {
                  ...p,
                  lastOutgoingStatus: "READ",
                })
              }
            }
          }
        },
        onCallNotification: (notification) => {
          useCall().handleIncomingCallNotification(notification)
        },
        onTokenExpired: async () => {
          // Token was refreshed, reconnect WebSocket
          await connectWsIfNeeded()
        },
      },
    })
  }

  const disconnectWs = async () => {
    if (!import.meta.client) return
    const socket = useChatSocket()
    chatTopicSub.value?.unsubscribe()
    chatTopicSub.value = null
    await socket.disconnect()
    isWsConnected.value = false
  }

  const resetChatUiForAccountSwitch = async () => {
    if (!import.meta.client) return

    chatPreviews.value = []
    selectedChat.value = null
    clearPrivateFiles()
    messagesByChatId.value = {}
    pendingOutbox.value = {}
    searchTag.value = ""
    lastSearchedTag.value = ""
    chatTopicSub.value?.unsubscribe()
    chatTopicSub.value = null

    await disconnectWs()
  }

  const startRealtimeWatchersOnce = () => {
    if (!import.meta.client || chatRealtimeWatchersStarted) return
    chatRealtimeWatchersStarted = true

    watch(
      () => canonicalUserId(user.value?.id),
      async (id, prevId) => {
        // prevId пустой значит либо "оба раза не залогинены" (нечего сбрасывать), либо
        // САМОЕ ПЕРВОЕ появление user.value в этой сессии - a это не переключение аккаунта,
        // а обычный логин. Состояние восстанавливает auth-init.client.ts.
        if (!prevId) return
        if (id !== prevId) {
          await resetChatUiForAccountSwitch()
          if (token.value) await connectWsIfNeeded()
        }
      }
    )

    watch(
      () => token.value,
      async (t) => {
        if (!t) {
          await resetChatUiForAccountSwitch()
          return
        }
        await loadUserChatPreviews()
        await connectWsIfNeeded()
      },
      { immediate: true }
    )

    watch(
      () => searchTag.value,
      async (tag) => {
        const normalized = normalizeTagForRequest(tag)
        if (!normalized) {
          latestSearchRequestId += 1
          isSearching.value = false
        }

        if (!normalized && lastSearchedTag.value) {
          lastSearchedTag.value = ""
          await loadUserChatPreviews()
        }
      }
    )

    const route = useRoute()
    watch(
      () => route.path,
      async (path) => {
        if (path === "/authorization" || path.startsWith("/authorization/")) {
          await resetChatUiForAccountSwitch()
          if (token.value) await connectWsIfNeeded()
        }
      }
    )
  }

  startRealtimeWatchersOnce()

  const openChatSubscription = async (chatId: string) => {
    if (!import.meta.client) return
    await connectWsIfNeeded()
    const socket = useChatSocket()
    await socket.waitUntilConnected()

    chatTopicSub.value?.unsubscribe()
    chatTopicSub.value = null

    let incoming = Promise.resolve()
    const sub = socket.subscribeChat(chatId, (raw) => {
      const id = user.value?.id
      if (!id) return
      incoming = incoming.then(async () => {
        const msg = await decryptIncoming(id, chatId, raw)
        if (user.value?.id !== id) return
        applyIncoming(msg)
      }).catch(() => { console.error("Не удалось обновить чат") })
    })
    const applyIncoming = (msg: ChatMessage) => {
      // Удалено у всех - убираем сообщение из переписки у каждого участника
      if (msg.deleted) {
        if (msg.id) removeMessageLocally(chatId, msg.id)
        return
      }
      // Текст изменён - обновляем сообщение на месте, новое сообщение не добавляем
      if (msg.edited) {
        if (msg.id) replaceMessageContent(chatId, msg.id, msg.content ?? "")
        return
      }

      if (msg.id && (messagesByChatId.value[chatId] ?? []).some(m => m.id === msg.id)) return

      // merge echo with optimistic message if possible
      const myIdCanon = canonicalUserId(user.value?.id)
      const senderCanon = canonicalUserId(msg.senderId)

      if (myIdCanon && senderCanon === myIdCanon) {
        const list = messagesByChatId.value[chatId] ?? []
        const optimisticIdx = list.findIndex(
          m =>
            !!m.id
            && m.id.startsWith("temp-")
            && pendingOutbox.value[m.id] === (msg.content ?? "")
        )
        if (optimisticIdx >= 0) {
          const optimisticMessage = list[optimisticIdx]!
          const tempId = optimisticMessage.id!
          const { [tempId]: _, ...rest } = pendingOutbox.value
          pendingOutbox.value = rest

          const replaced = [...list]
          replaced[optimisticIdx] = {
            ...msg,
          }
          messagesByChatId.value = { ...messagesByChatId.value, [chatId]: replaced }
        } else {
          messagesByChatId.value = {
            ...messagesByChatId.value,
            [chatId]: [...list, msg],
          }
        }
      } else {
        // append message if belongs to current chat
        messagesByChatId.value = {
          ...messagesByChatId.value,
          [chatId]: [...(messagesByChatId.value[chatId] ?? []), msg],
        }
      }

      // local preview update
      const preview = chatPreviews.value.find(p => p.chatId === chatId)
      if (preview) {
        const myCanon = canonicalUserId(user.value?.id)
        const senderCanon = canonicalUserId(msg.senderId)
        const isOutgoing
          = !!myCanon && !!senderCanon && senderCanon === myCanon
        chatPreviews.value = upsertPreview(chatPreviews.value, {
          ...preview,
          lastMessage: previewTextOf(msg.content, msg.attachmentType),
          lastMessageAt: new Date().toISOString(),
          ...(isOutgoing && msg.status
            ? { lastOutgoingStatus: msg.status as MessageStatus }
            : {}),
          alreadyExists: true,
        })
      }
    }

    if (!sub) {
      console.error("[ws] Failed to subscribe to chat topic:", chatId)
      throw new Error("Failed to subscribe to chat topic")
    }

    chatTopicSub.value = sub
  }

  const selectChat = async (chat: ChatPreviewUI) => {
    selectedChat.value = chat

    if (!chat.chatId) {
      chatTopicSub.value?.unsubscribe()
      chatTopicSub.value = null
      return
    }

    await loadHistory(chat.chatId)
    await openChatSubscription(chat.chatId)
  }

  const searchChat = async () => {
    const tag = normalizeTagForRequest(searchTag.value)
    if (!tag) return
    if (isSearching.value) return

    const requestId = ++latestSearchRequestId

    // Clear old previews immediately whenever a search is performed,
    // so only the search result is shown.
    chatPreviews.value = []
    selectedChat.value = null
    chatTopicSub.value?.unsubscribe()
    chatTopicSub.value = null
    isSearching.value = true

    try {
      const dto = await findChatByTag(tag)
      if (requestId !== latestSearchRequestId) return

      lastSearchedTag.value = tag
      chatPreviews.value = [finderToPreview(dto)]
    } catch (error) {
      if (requestId !== latestSearchRequestId) return

      lastSearchedTag.value = tag
      chatPreviews.value = []
      console.error("Search failed or chat not found:", error)
    } finally {
      if (requestId === latestSearchRequestId) {
        isSearching.value = false
      }
    }
  }

  const savedConversation = computed(() => {
    if (selectedChat.value?.saved) return selectedChat.value
    return chatPreviews.value.find(chat => chat.saved) ?? null
  })

  const getSavedConversation = async () => {
    if (savedConversation.value?.chatId) return savedConversation.value
    const saved = (await getAllChatsPreview()).find(chat => chat.saved)
    if (!saved) throw new Error("Не удалось загрузить «Избранное»")
    const preview = dtoToPreview(saved)
    chatPreviews.value = upsertPreview(chatPreviews.value, preview)
    return preview
  }

  const findPrivateConversation = (partnerId: string) => {
    const matches = (chat: ChatPreviewUI) =>
      !chat.group && !chat.saved && canonicalUserId(chat.partnerId) === canonicalUserId(partnerId)
    const current = selectedChat.value
    if (current?.chatId && matches(current)) return current
    return chatPreviews.value.find(chat => chat.chatId && matches(chat))
  }

  const openPrivateConversation = async (partner: UserResponse) => {
    const existing = findPrivateConversation(partner.id)
    activeFilter.value = "personal"
    await selectChat(existing ?? finderToPreview({
      chatId: null, partner, alreadyExists: false, lastMessage: null, lastMessageAt: null,
    }))
  }

  const ensurePrivateChatCreated = async () => {
    const chat = selectedChat.value
    if (!chat) return
    if (chat.chatId) return

    const dto = await createPrivateChat(chat.partnerId)
    const preview = finderToPreview(dto)
    chatPreviews.value = upsertPreview(chatPreviews.value, preview)
    await selectChat(preview)
  }

  // Возвращает id чата, создавая приватный чат при первом обращении (нужно до загрузки вложения)
  const ensureChatReady = async (): Promise<string> => {
    if (!selectedChat.value) throw new Error("chat is not selected")
    if (!selectedChat.value.chatId) {
      await ensurePrivateChatCreated()
    }
    const chatId = selectedChat.value?.chatId
    if (!chatId) throw new Error("chatId is null (чат ещё не создан)")
    return chatId
  }

  const sendMessage = async (content: string, attachment?: { file: File, type: AttachmentType }, context: import("~/types/chat").MessageContext = {}, targetChatId?: string) => {
    if (!import.meta.client) return
    const chatId = targetChatId ?? await ensureChatReady()
    const id = user.value?.id
    if (!id) throw new Error("Сначала войдите в аккаунт")
    const source = currentMessages.value.find(m => m.id === (context.forwardMessageId ?? context.replyToId))
    const message = await sendPrivate(id, chatId, content, context, source, attachment)
    const list = messagesByChatId.value[chatId] ?? []
    if (!list.some(m => m.id === message.id)) {
      messagesByChatId.value = { ...messagesByChatId.value, [chatId]: [...list, message] }
    }
    void loadUserChatPreviews().catch(() => {})
    return message
  }

  const markChatRead = async () => {
    const chatId = selectedChat.value?.chatId
    if (!import.meta.client) return
    if (!chatId) return

    // Бэкенд шлёт READ-статус только остальным участникам (см. ChatWebSocketController.readMessage) -
    // себе самому обновлённый preview не прилетает, поэтому счётчик обнуляем оптимистично тут же.
    const preview = chatPreviews.value.find(p => p.chatId === chatId)
    if (preview && preview.unreadCount > 0) {
      chatPreviews.value = upsertPreview(chatPreviews.value, { ...preview, unreadCount: 0 })
    }

    const socket = useChatSocket()
    await connectWsIfNeeded()
    await socket.waitUntilConnected()
    await socket.send("/app/read", { chatId })
  }

  // Применяет изменение и к selectedChat (если это он), и к записи в списке чатов -
  // иначе шапка открытого чата и список слева после действия разошлись бы до следующей
  // полной перезагрузки превью.
  const replaceMessageContent = (chatId: string, messageId: string, content: string) => {
    const list = messagesByChatId.value[chatId]
    if (!list) return
    messagesByChatId.value = {
      ...messagesByChatId.value,
      [chatId]: list.map(m => m.id === messageId ? { ...m, content, edited: true }
        : m.reply?.messageId === messageId && !m.reply.quote ? { ...m, reply: { ...m.reply, text: content || "Вложение" } } : m),
    }
  }

  // Изменить текст своего сообщения (в течение 24 часов после отправки)
  const editMessage = async (msg: ChatMessage, content: string) => {
    const chatId = msg.chatId
    const messageId = msg.id
    if (!chatId || !messageId) return
    const id = user.value?.id
    if (!id) throw new Error("Сначала войдите в аккаунт")
    const wire = await encryptOutgoing(id, chatId, { content, reply: msg.reply, file: msg.privateFile })
    await editChatMessageApi(chatId, messageId, wire.content)
    replaceMessageContent(chatId, messageId, content)
  }

  const removeMessageLocally = (chatId: string, messageId: string) => {
    const list = messagesByChatId.value[chatId]
    if (!list) return
    messagesByChatId.value = { ...messagesByChatId.value, [chatId]: list.filter(m => m.id !== messageId).map(m => m.reply?.messageId === messageId ? { ...m, reply: { ...m.reply, text: "Сообщение недоступно", author: "", unavailable: true } } : m) }
  }

  // Удалить сообщение: "me" - только у себя, "all" - у всех участников (только свои сообщения)
  // Открыть группу по DTO с сервера (после вступления по ссылке) - добавить в список и выбрать
  const openChatFromDto = async (dto: ChatPreviewDTO) => {
    const preview = dtoToPreview(dto)
    chatPreviews.value = upsertPreview(chatPreviews.value, preview)
    await selectChat(preview)
  }

  // Участники группы: удалить (админ) и назначить админа (создатель). Изменения приходят и по WebSocket.
  const removeMemberFromGroup = async (chat: ChatPreviewUI, userId: string) => {
    if (!chat.chatId) return
    await removeGroupMemberApi(chat.chatId, userId)
  }

  const setMemberAdmin = async (chat: ChatPreviewUI, userId: string, admin: boolean) => {
    if (!chat.chatId) return
    await setGroupAdminApi(chat.chatId, userId, admin)
  }

  const toggleChatMute = async (chat: ChatPreviewUI) => {
    if (!chat.chatId) return
    const accountId = user.value?.id
    const notificationsMuted = !chat.notificationsMuted
    await setChatMutedApi(chat.chatId, notificationsMuted)
    if (user.value?.id !== accountId) return
    chatPreviews.value = chatPreviews.value.map(item => item.chatId === chat.chatId ? { ...item, notificationsMuted } : item)
    if (selectedChat.value?.chatId === chat.chatId) selectedChat.value = { ...selectedChat.value, notificationsMuted }
  }

  const changeGroupCover = async (chat: ChatPreviewUI, file?: File) => {
    if (!chat.chatId) return
    const accountId = user.value?.id
    const groupCoverUrl = mediaUrl(await setGroupCoverApi(chat.chatId, file))
    if (user.value?.id !== accountId) return
    chatPreviews.value = chatPreviews.value.map(item => item.chatId === chat.chatId ? { ...item, groupCoverUrl } : item)
    if (selectedChat.value?.chatId === chat.chatId) selectedChat.value = { ...selectedChat.value, groupCoverUrl }
  }

  const changeGroupAvatar = async (chat: ChatPreviewUI, file: File) => {
    if (!chat.chatId) return
    await setGroupAvatarApi(chat.chatId, file)
  }

  const resetGroupAvatar = async (chat: ChatPreviewUI) => {
    if (!chat.chatId) return
    await resetGroupAvatarApi(chat.chatId)
  }

  const createInvite = async (chat: ChatPreviewUI): Promise<string> => {
    if (!chat.chatId) throw new Error("Чат ещё не создан")
    const { token } = await createGroupInviteApi(chat.chatId)
    return `${window.location.origin}/join/${token}`
  }

  const deleteMessage = async (msg: ChatMessage, scope: "me" | "all") => {
    const chatId = msg.chatId
    const messageId = msg.id
    if (!chatId || !messageId) return
    if (scope === "all") await deleteMessageForEveryoneApi(chatId, messageId)
    else await deleteMessageForMeApi(chatId, messageId)
    removeMessageLocally(chatId, messageId)
  }

  // Групповой чат: создаём и сразу открываем
  const createGroup = async (title: string, memberTags: string[]) => {
    const dto = await createGroupChatApi(title, memberTags)
    const preview = dtoToPreview(dto)
    chatPreviews.value = upsertPreview(chatPreviews.value, preview)
    await selectChat(preview)
  }

  const addMemberToGroup = async (chat: ChatPreviewUI, tag: string) => {
    if (!chat.chatId) return
    const dto = await addGroupMemberApi(chat.chatId, tag)
    const preview = dtoToPreview(dto)
    chatPreviews.value = upsertPreview(chatPreviews.value, preview)
    if (selectedChat.value?.chatId === chat.chatId) selectedChat.value = preview
  }

  const leaveGroup = async (chat: ChatPreviewUI) => {
    if (!chat.chatId) return
    await leaveGroupApi(chat.chatId)
    removeChatFromState(chat.chatId)
  }

  // Закрепить или открепить чат у себя (состояние видно только мне)
  const togglePin = async (chat: ChatPreviewUI) => {
    if (!chat.chatId) return
    const pin = !chat.pinnedAt
    if (pin) await pinChatApi(chat.chatId)
    else await unpinChatApi(chat.chatId)
    applyToSelectedAndPreview(chat.chatId, { pinnedAt: pin ? new Date().toISOString() : null })
  }

  const applyToSelectedAndPreview = (chatId: string, patch: Partial<ChatPreviewUI>) => {
    if (selectedChat.value?.chatId === chatId) {
      selectedChat.value = { ...selectedChat.value, ...patch }
    }
    const preview = chatPreviews.value.find(p => p.chatId === chatId)
    if (preview) {
      chatPreviews.value = upsertPreview(chatPreviews.value, { ...preview, ...patch })
    }
  }

  const removeChatFromState = (chatId: string) => {
    chatPreviews.value = chatPreviews.value.filter(p => p.chatId !== chatId)
    if (selectedChat.value?.chatId === chatId) selectedChat.value = null
  }

  const requireSelectedChatId = () => {
    const chatId = selectedChat.value?.chatId
    if (!chatId) throw new Error("chat is not selected")
    return chatId
  }

  const uploadBackground = async (file: File) => {
    const chatId = requireSelectedChatId()
    const { backgroundUrl } = await uploadChatBackgroundApi(chatId, file)
    applyToSelectedAndPreview(chatId, { backgroundUrl })
  }

  const resetBackground = async () => {
    const chatId = requireSelectedChatId()
    await resetChatBackgroundApi(chatId)
    applyToSelectedAndPreview(chatId, { backgroundUrl: null })
  }

  const blockPartner = async () => {
    const chatId = requireSelectedChatId()
    await blockChatPartnerApi(chatId)
    applyToSelectedAndPreview(chatId, { blockedByMe: true, partnerOnline: null })
  }

  const unblockPartner = async () => {
    const chatId = requireSelectedChatId()
    await unblockChatPartnerApi(chatId)
    applyToSelectedAndPreview(chatId, { blockedByMe: false })
  }

  const deleteChatForMe = async () => {
    const chatId = requireSelectedChatId()
    await deleteChatForMeApi(chatId)
    removeChatFromState(chatId)
  }

  const deleteChatForEveryone = async () => {
    const chatId = requireSelectedChatId()
    await deleteChatForEveryoneApi(chatId)
    removeChatFromState(chatId)
  }

  const searchMessagesInChat = async (query: string, page = 0, size = 20) => {
    const chatId = requireSelectedChatId()
    const id = user.value?.id
    if (!id) throw new Error("Сначала войдите в аккаунт")
    const matches: import("~/types/chat").ChatHistoryMessage[] = []
    const needle = query.toLocaleLowerCase()
    let current = 0
    let response
    do {
      response = await privateHistory(id, chatId, current++, 100)
      matches.push(...response.history.content.filter(m => decodeMessageContent(m.content).toLocaleLowerCase().includes(needle)))
    } while (!response.history.last && matches.length < (page + 1) * size)
    return { history: { ...response.history, content: matches.slice(page * size, (page + 1) * size) } }
  }

  // Фоновое обновление без перезагрузки страницы: heartbeat (fetchMe сам по себе обновляет
  // lastSeen на бэке) + тихо подтягиваем поля собеседников (онлайн, статус, аватарка, фон,
  // блокировка). Сообщения и непрочитанные не трогаем - ими управляет WebSocket.
  const refreshPresence = async () => {
    if (!import.meta.client || !token.value) return

    const startedAt = Date.now()
    const me = await fetchMe()
    const { setUser, userWrittenSince } = useUserState()
    if (me && !userWrittenSince(startedAt)) {
      setUser({ ...me, statusText: me.statusText ?? null })
    }

    // Во время активного поиска по тегу список специально подменён результатом поиска -
    // не трогаем, иначе он бы перезатирался.
    if (lastSearchedTag.value || isSearching.value) return

    const fresh = await getAllChatsPreview()
    const freshByChatId = new Map(fresh.map(dto => [dto.chatId, dto]))

    chatPreviews.value = chatPreviews.value.map((p) => {
      const dto = p.chatId ? freshByChatId.get(p.chatId) : undefined
      if (!dto) return p
      const f = dtoToPreview(dto)
      return {
        ...p,
        username: f.username,
        userTag: f.userTag,
        avatar: f.avatar,
        partnerOnline: f.partnerOnline,
        partnerStatusText: f.partnerStatusText,
        partnerBio: f.partnerBio,
        backgroundUrl: f.backgroundUrl,
        blockedByMe: f.blockedByMe,
        blockedByPartner: f.blockedByPartner,
      }
    })

    const sel = selectedChat.value
    if (sel?.chatId) {
      const updated = chatPreviews.value.find(p => p.chatId === sel.chatId)
      if (updated) {
        selectedChat.value = {
          ...sel,
          username: updated.username,
          userTag: updated.userTag,
          avatar: updated.avatar,
          partnerOnline: updated.partnerOnline,
          partnerStatusText: updated.partnerStatusText,
          backgroundUrl: updated.backgroundUrl,
          blockedByMe: updated.blockedByMe,
          blockedByPartner: updated.blockedByPartner,
        }
      }
    }
  }

  return {
    refreshPresence,
    chatPreviews,
    activeFilter,
    filteredChats,
    selectedChat,
    currentMessages,
    messagesByChatId,
    isWsConnected,
    isSearching,
    searchTag,
    searchChat,
    selectChat,
    openPrivateConversation,
    findPrivateConversation,
    savedConversation,
    getSavedConversation,
    ensurePrivateChatCreated,
    ensureChatReady,
    sendMessage,
    markChatRead,
    connectWsIfNeeded,
    resetChatUiForAccountSwitch,
    uploadBackground,
    resetBackground,
    blockPartner,
    unblockPartner,
    deleteChatForMe,
    deleteChatForEveryone,
    searchMessagesInChat,
    togglePin,
    deleteMessage,
    openChatFromDto,
    removeMemberFromGroup,
    setMemberAdmin,
    toggleChatMute,
    changeGroupCover,
    changeGroupAvatar,
    resetGroupAvatar,
    createInvite,
    editMessage,
    createGroup,
    addMemberToGroup,
    leaveGroup,
  }
}
