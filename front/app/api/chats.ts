import { secureFetch } from "./auth";
import { apiBase } from "./apiBase";
import { extractErrorMessage } from "./apiError";
import { prepareImageForUpload } from "./imageCompress";
import type {
  AttachmentType,
  ChatAttachment,
  ChatFinderResponse,
  ChatPreviewDTO,
  GetChatHistoryResponse
} from "~/types/chat";

// Должно совпадать с spring.servlet.multipart.max-file-size на бэкенде
export const MAX_ATTACHMENT_BYTES = 50 * 1024 * 1024;

export const findChatByTag = async (tag: string) => {
  const response = await secureFetch(`${apiBase()}/chats/finder`, {
    method: "POST",
    body: JSON.stringify({ tag }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось найти чат по тегу"));
  }

  const dto = (await response.json()) as {
    chatId: string | null
    partner: ChatFinderResponse["partner"]
    alreadyExists: boolean
    lastMessage: string | null
    lastMessageAt: string | null
  };

  return dto as ChatFinderResponse;
};

export const createPrivateChat = async (partnerId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/create-private`, {
    method: "POST",
    body: JSON.stringify({ partnerId }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось создать приватный чат"));
  }

  return (await response.json()) as ChatFinderResponse;
};

export const getAllChatsPreview = async () => {
  const response = await secureFetch(`${apiBase()}/chats/all-chats-preview`, {
    method: "GET",
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось загрузить список чатов"));
  }

  const result = await response.json() as { allChats: ChatPreviewDTO[] };
  return result.allChats;
};

export const getChatHistory = async (chatId: string, page = 0, size = 30) => {
  const url = `${apiBase()}/chats/${chatId}/history?page=${page}&size=${size}`;
  const response = await secureFetch(url, {
    method: "GET",
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось загрузить историю чата"));
  }

  return (await response.json()) as GetChatHistoryResponse;
};

export const searchChatMessages = async (chatId: string, query: string, page = 0, size = 20) => {
  const url = `${apiBase()}/chats/${chatId}/search?${new URLSearchParams({ query, page: String(page), size: String(size) })}`;
  const response = await secureFetch(url, { method: "GET" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось выполнить поиск по сообщениям"));
  }

  return (await response.json()) as GetChatHistoryResponse;
};

export const uploadChatAttachment = async (chatId: string, original: File) => {
  if (original.size > MAX_ATTACHMENT_BYTES) throw new Error("Файл больше 50 МБ");
  // Картинки ужимаем так же, как аватарки; видео отправляем как есть.
  const file = original.type.startsWith("image/") ? await prepareImageForUpload(original) : original;
  const formData = new FormData();
  formData.append("file", file);

  const response = await secureFetch(`${apiBase()}/chats/${chatId}/attachments`, {
    method: "POST",
    body: formData,
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось загрузить файл"));
  }

  return (await response.json()) as ChatAttachment;
};

export const getChatMedia = async (chatId: string, type: AttachmentType, page = 0, size = 30) => {
  const url = `${apiBase()}/chats/${chatId}/media?${new URLSearchParams({ type, page: String(page), size: String(size) })}`;
  const response = await secureFetch(url, { method: "GET" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось загрузить медиа чата"));
  }

  return (await response.json()) as GetChatHistoryResponse;
};

export const getChatLinks = async (chatId: string, page = 0, size = 30) => {
  const url = `${apiBase()}/chats/${chatId}/links?${new URLSearchParams({ page: String(page), size: String(size) })}`;
  const response = await secureFetch(url, { method: "GET" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось загрузить ссылки чата"));
  }

  return (await response.json()) as GetChatHistoryResponse;
};

export const uploadChatBackground = async (chatId: string, original: File) => {
  const file = await prepareImageForUpload(original);
  const formData = new FormData();
  formData.append("file", file);

  const response = await secureFetch(`${apiBase()}/chats/${chatId}/background`, {
    method: "POST",
    body: formData,
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось загрузить фон чата"));
  }

  return (await response.json()) as { backgroundUrl: string };
};

export const resetChatBackground = async (chatId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/background`, { method: "DELETE" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось сбросить фон чата"));
  }
};

export const blockChatPartner = async (chatId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/block`, { method: "POST" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось заблокировать пользователя"));
  }
};

export const unblockChatPartner = async (chatId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/block`, { method: "DELETE" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось разблокировать пользователя"));
  }
};

export const createGroupChat = async (title: string, memberTags: string[]) => {
  const response = await secureFetch(`${apiBase()}/chats/groups`, {
    method: "POST",
    body: JSON.stringify({ title, memberTags }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось создать группу"));
  }

  return (await response.json()) as ChatPreviewDTO;
};

export const addGroupMember = async (chatId: string, tag: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/members`, {
    method: "POST",
    body: JSON.stringify({ tag }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось добавить участника"));
  }

  return (await response.json()) as ChatPreviewDTO;
};

export const leaveGroup = async (chatId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/leave`, { method: "POST" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось выйти из группы"));
  }
};

export const deleteMessageForEveryone = async (chatId: string, messageId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/messages/${messageId}/for-everyone`, { method: "DELETE" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось удалить сообщение у всех"));
  }
};

export const editChatMessage = async (chatId: string, messageId: string, content: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/messages/${messageId}`, {
    method: "PATCH",
    body: JSON.stringify({ content }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось изменить сообщение"));
  }
};

export const deleteMessageForMe = async (chatId: string, messageId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/messages/${messageId}/for-me`, { method: "DELETE" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось удалить сообщение у себя"));
  }
};

export const removeGroupMember = async (chatId: string, userId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/members/${userId}`, { method: "DELETE" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось удалить участника"));
  }
};

export const setGroupAdmin = async (chatId: string, userId: string, admin: boolean) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/members/${userId}/admin`, {
    method: "POST",
    body: JSON.stringify({ admin }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось изменить права администратора"));
  }
};

export const setGroupAvatar = async (chatId: string, original: File) => {
  const file = await prepareImageForUpload(original);
  const formData = new FormData();
  formData.append("file", file);

  const response = await secureFetch(`${apiBase()}/chats/${chatId}/avatar`, { method: "POST", body: formData });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось поменять фото группы"));
  }
};

export const resetGroupAvatar = async (chatId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/avatar`, { method: "DELETE" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось убрать фото группы"));
  }
};

// Каждый вызов создаёт новую одноразовую ссылку
export const createGroupInvite = async (chatId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/invites`, { method: "POST" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось создать ссылку-приглашение"));
  }

  return (await response.json()) as { token: string };
};

export type GroupInvitePreview = {
  chatId: string
  title: string
  avatarUrl: string | null
  memberCount: number
  alreadyMember: boolean
}

export const previewGroupInvite = async (token: string) => {
  const response = await secureFetch(`${apiBase()}/chats/invites/${token}`, { method: "GET" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Ссылка-приглашение недействительна"));
  }

  return (await response.json()) as GroupInvitePreview;
};

export const joinGroupByInvite = async (token: string) => {
  const response = await secureFetch(`${apiBase()}/chats/invites/${token}/join`, { method: "POST" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось вступить в группу"));
  }

  return (await response.json()) as ChatPreviewDTO;
};

export const pinChat = async (chatId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/pin`, { method: "POST" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось закрепить чат"));
  }
};

export const unpinChat = async (chatId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/pin`, { method: "DELETE" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось открепить чат"));
  }
};

export const deleteChatForMe = async (chatId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/for-me`, { method: "DELETE" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось удалить чат"));
  }
};

export const deleteChatForEveryone = async (chatId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/for-everyone`, { method: "DELETE" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось удалить чат для всех"));
  }
};

export const sendChatMessage = async (chatId: string, payload: Omit<import("~/types/chat").SendMessageRequest, "chatId">) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/messages`, { method: "POST", body: JSON.stringify(payload) });
  if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось отправить сообщение"));
  return await response.json() as import("~/types/chat").ChatMessage;
};

export const getChatMessage = async (chatId: string, messageId: string) => {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/messages/${messageId}`);
  if (!response.ok) throw new Error(await extractErrorMessage(response, "Исходное сообщение недоступно"));
  return await response.json() as import("~/types/chat").ChatHistoryMessage;
};

export async function setChatMuted(chatId: string, muted: boolean) {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/mute`, {
    method: "PUT", body: JSON.stringify({ muted }),
  });
  if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось изменить звук уведомлений"));
}

export async function setGroupCover(chatId: string, file?: File) {
  const body = file ? new FormData() : undefined;
  if (file && body) body.append("file", file);
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/cover`, {
    method: file ? "POST" : "DELETE", body,
  });
  if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось сохранить обложку"));
  return file ? (await response.json() as { url: string }).url : null;
}

export async function getForwardAuthor(chatId: string, messageId: string) {
  const response = await secureFetch(`${apiBase()}/chats/${chatId}/messages/${messageId}/forward-author`);
  if (!response.ok) throw new Error(await extractErrorMessage(response, "Профиль автора недоступен"));
  return await response.json() as import("~/types/chat").UserResponse;
}
