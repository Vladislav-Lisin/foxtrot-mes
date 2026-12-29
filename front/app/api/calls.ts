import { secureFetch } from "./auth";
import { apiBase } from "./apiBase";
import { extractErrorMessage } from "./apiError";
import type { CallResponse } from "~/types/call";

// Зеркало CallController.java

export const startCall = async (chatId?: string) => {
  const response = await secureFetch(`${apiBase()}/calls`, {
    method: "POST",
    body: JSON.stringify({ chatId: chatId ?? null }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось начать звонок"));
  }

  return (await response.json()) as CallResponse;
};

export const joinCommunityVoice = async (communityId: string, channelId: string): Promise<CallResponse> => {
  const response = await secureFetch(`${apiBase()}/calls/community/${communityId}/channels/${channelId}/join`, { method: "POST" });
  if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось войти в голосовой канал"));
  return await response.json() as CallResponse;
};

export const getCall = async (callId: string) => {
  const response = await secureFetch(`${apiBase()}/calls/${callId}`, {
    method: "GET",
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось получить данные звонка"));
  }

  return (await response.json()) as CallResponse;
};

// null, если в чате сейчас нет активного звонка (204 No Content)
export const getActiveCallForChat = async (chatId: string): Promise<CallResponse | null> => {
  const response = await secureFetch(`${apiBase()}/calls/active-by-chat/${chatId}`, {
    method: "GET",
  });

  if (response.status === 204) return null;
  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось проверить активный звонок"));
  }

  return (await response.json()) as CallResponse;
};

export const joinCall = async (callId: string, password?: string | null) => {
  const response = await secureFetch(`${apiBase()}/calls/${callId}/join`, {
    method: "POST",
    body: JSON.stringify({ password: password ?? null }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось присоединиться к звонку"));
  }

  return (await response.json()) as CallResponse;
};

export const leaveCall = async (callId: string) => {
  const response = await secureFetch(`${apiBase()}/calls/${callId}/leave`, {
    method: "POST",
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось выйти из звонка"));
  }
};

export const endCall = async (callId: string) => {
  const response = await secureFetch(`${apiBase()}/calls/${callId}/end`, {
    method: "POST",
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось завершить звонок"));
  }
};

// ---------- гости и пароль конференции ----------

export type CallInfo = {
  active: boolean
  standalone: boolean
  requiresPassword: boolean
  ownerId: string | null
}

// Без авторизации: страница входа гостя узнаёт, нужен ли пароль
export const getCallInfo = async (callId: string) => {
  const response = await secureFetch(`${apiBase()}/calls/${callId}/info`);

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Конференция не найдена"));
  }

  return (await response.json()) as CallInfo;
};

// Вход гостем: без учётной записи, только для конференций по ссылке
export const guestJoinCall = async (callId: string, password: string | null, name: string) => {
  const response = await fetch(`${apiBase()}/calls/${callId}/guest-join`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ password, name }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось войти в конференцию"));
  }

  return (await response.json()) as CallResponse;
};

// Пароль конференции: задаёт создатель, пустое значение - снять пароль
export const setCallPassword = async (callId: string, password: string | null) => {
  const response = await secureFetch(`${apiBase()}/calls/${callId}/password`, {
    method: "PUT",
    body: JSON.stringify({ password }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось поменять пароль конференции"));
  }
};

// Удалить участника из конференции (только создатель)
export const kickCallParticipant = async (callId: string, userId: string) => {
  const response = await secureFetch(`${apiBase()}/calls/${callId}/participants/${userId}/kick`, { method: "POST" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось удалить участника"));
  }
};

// Публичные ключи личности участников конференции (гости ключей не имеют)
export const fetchCallIdentityKeys = async (callId: string): Promise<Record<string, string>> => {
  const response = await secureFetch(`${apiBase()}/calls/${callId}/keys`);

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось загрузить ключи участников"));
  }

  return (await response.json()) as Record<string, string>;
};
