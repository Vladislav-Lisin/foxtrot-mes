export type UserResponse = {
  id: string
  username: string
  tag: string
  avatarUrl: string | null
  // null, если собеседники заблокировали друг друга - см. ChatPreviewDTO
  online?: boolean | null
  // Когда был в сети последний раз (ISO), null - скрыто
  lastSeenAt?: string | null
  statusText?: string | null
  bio?: string | null
}

export type ChatFinderResponse = {
  chatId: string | null
  partner: UserResponse
  alreadyExists: boolean
  lastMessage: string | null
  lastMessageAt: string | null
}

export type GroupRole = "owner" | "admin" | "member"

export type GroupMemberDTO = {
  id: string
  username: string
  tag: string
  avatarUrl: string | null
  role: GroupRole
  online?: boolean
  lastSeenAt?: string | null
}

export type ChatPreviewDTO = {
  notificationsMuted?: boolean
  groupCoverUrl?: string | null
  chatId: string
  // null для групповых чатов
  partner: UserResponse | null
  lastMessage: string | null
  lastMessageAt: string | null
  status?: MessageStatus | null
  lastMessageStatus?: MessageStatus | null
  unreadCount?: number
  lastMessageSenderId?: string | null
  // персональный фон ИМЕННО этого чата у текущего пользователя
  backgroundUrl?: string | null
  blockedByMe?: boolean
  blockedByPartner?: boolean
  // "Избранное" - чат с самим собой
  saved?: boolean
  // null - чат не закреплён у текущего пользователя
  pinnedAt?: string | null
  // Я вышел из группы или меня удалили: история видна, писать нельзя
  leftGroup?: boolean
  // Групповой чат: вместо собеседника - название и участники
  group?: boolean
  title?: string | null
  members?: GroupMemberDTO[]
  // Фото группы и моя роль в ней (owner / admin / member)
  groupAvatarUrl?: string | null
  myRole?: GroupRole | null
  // Имя автора последнего сообщения (в группе показываем, кто написал)
  lastMessageSenderName?: string | null
}

export type MessageStatus = "SENT" | "DELIVERED" | "READ"

// Тип вложения определяет сервер по расширению файла
export type AttachmentType = "IMAGE" | "VIDEO" | "AUDIO"

export type ChatAttachment = {
  url: string
  type: AttachmentType
}

export type MessageReply = { messageId: string; author: string; text: string; quote: boolean; unavailable: boolean }
export type MessageContext = { replyToId?: string; quoteText?: string; forwardMessageId?: string; hideForwardAuthor?: boolean }
export type ChatMessage = {
  privateFile?: { key: string; iv: string; mime: string; url: string; type: AttachmentType }
  reply?: MessageReply | null
  forwardAuthor?: string | null
  forwardProfile?: boolean
  id?: string
  chatId: string
  senderId?: string
  content?: string
  timestamp?: number | string
  status?: MessageStatus
  clientTempId?: string
  attachmentUrl?: string | null
  attachmentType?: AttachmentType | null
  // true - сообщение удалено у всех (событие приходит по WebSocket)
  deleted?: boolean
  // Системное сообщение ("A добавил(а) B") - показываем по центру, без пузыря
  systemKind?: string | null
  // Сообщение о звонке: ответили ли и сколько длился разговор
  callAnswered?: boolean | null
  callDurationSec?: number | null
  // true - текст отредактирован (событие приходит по WebSocket или из истории)
  edited?: boolean
}

export type SendMessageRequest = MessageContext & {
  chatId: string
  content: string
  attachmentUrl?: string
}

export type ReadMessageRequest = {
  chatId: string
}

export type ChatHistoryMessage = {
  privateFile?: ChatMessage["privateFile"]
  reply?: MessageReply | null
  forwardAuthor?: string | null
  forwardProfile?: boolean
  id: string
  senderId: string
  content: string | number[] | null
  createdAt: string
  status: MessageStatus | string
  isDeleted: boolean
  attachmentUrl?: string | null
  attachmentType?: AttachmentType | null
  editedAt?: string | null
  systemKind?: string | null
  callAnswered?: boolean | null
  callDurationSec?: number | null
}

export type GetChatHistoryResponse = {
  history: {
    content: ChatHistoryMessage[]
    totalElements: number
    totalPages: number
    number: number
    size: number
    first: boolean
    last: boolean
  }
}
