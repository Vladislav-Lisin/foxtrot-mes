import { secureFetch } from "./auth";
import { apiBase } from "./apiBase";
import { extractErrorMessage } from "./apiError";
import { prepareImageForUpload } from "./imageCompress";

type ProfileSettingsResponse = {
  username: string
  tag: string
  avatarUrl: string | null
  statusText: string | null
  bio: string | null
  defaultBackgroundUrl: string | null
};

export const updateUserSettings = async (data: {
  username: string
  tag: string
  // undefined - не трогать статус; "" - явно сбросить; текст - обновить (см. бэкенд).
  statusText?: string
  // Постоянное описание профиля ("о себе"), до 200 символов
  bio?: string
}) => {
  const response = await secureFetch(`${apiBase()}/settings/profile`, {
    method: "PUT",
    body: JSON.stringify(data),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось обновить настройки пользователя"));
  }

  return response.json() as Promise<ProfileSettingsResponse>;
};

export const uploadAvatar = async (original: File) => {
  const file = await prepareImageForUpload(original);
  const formData = new FormData();
  formData.append("file", file);

  const response = await secureFetch(`${apiBase()}/settings/avatar`, {
    method: "POST",
    body: formData,
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось загрузить аватарку"));
  }

  return response.json() as Promise<ProfileSettingsResponse>;
};

export const resetAvatar = async () => {
  const response = await secureFetch(`${apiBase()}/settings/avatar`, { method: "DELETE" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось сбросить аватарку"));
  }

  return response.json() as Promise<ProfileSettingsResponse>;
};

export const uploadDefaultChatBackground = async (original: File) => {
  const file = await prepareImageForUpload(original);
  const formData = new FormData();
  formData.append("file", file);

  const response = await secureFetch(`${apiBase()}/settings/chat-background`, {
    method: "POST",
    body: formData,
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось загрузить фон для чатов"));
  }

  return response.json() as Promise<ProfileSettingsResponse>;
};

export const resetDefaultChatBackground = async () => {
  const response = await secureFetch(`${apiBase()}/settings/chat-background`, { method: "DELETE" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось сбросить фон для чатов"));
  }

  return response.json() as Promise<ProfileSettingsResponse>;
};

export type GroupInvitePolicy = "EVERYONE" | "NOBODY";

export const getPrivacySettings = async () => {
  const response = await secureFetch(`${apiBase()}/settings/privacy`, { method: "GET" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось загрузить настройки приватности"));
  }

  return (await response.json()) as { groupInvitePolicy: GroupInvitePolicy };
};

export const updatePrivacySettings = async (groupInvitePolicy: GroupInvitePolicy) => {
  const response = await secureFetch(`${apiBase()}/settings/privacy`, {
    method: "PUT",
    body: JSON.stringify({ groupInvitePolicy }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось сохранить настройки приватности"));
  }

  return (await response.json()) as { groupInvitePolicy: GroupInvitePolicy };
};

// Публичный ключ личности (для сквозного шифрования звонков); пустая строка - ключа ещё нет
export const getIdentityKey = async () => {
  const response = await secureFetch(`${apiBase()}/settings/identity-key`, { method: "GET" });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось загрузить ключ шифрования"));
  }

  return ((await response.json()) as { publicKey: string }).publicKey;
};

export const putIdentityKey = async (publicKey: string) => {
  const response = await secureFetch(`${apiBase()}/settings/identity-key`, {
    method: "PUT",
    body: JSON.stringify({ publicKey }),
  });

  if (!response.ok) {
    throw new Error(await extractErrorMessage(response, "Не удалось сохранить ключ шифрования"));
  }
};
