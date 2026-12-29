import { apiBase } from "./apiBase";
import { secureFetch } from "./auth";
import { getChatHistory, sendChatMessage } from "./chats";
import { createBackup, protectBackup, unlockBackup, openFile, openMessage, prefix, sealFile, sealMessage } from "../utils/privateCrypto";
import type { Backup, PrivateIdentity, Member } from "../utils/privateCrypto";
import type { ChatHistoryMessage, ChatMessage, AttachmentType, MessageReply, MessageContext } from "~/types/chat";

type FileInfo = { key: string; iv: string; mime: string; url: string; type: AttachmentType };
type Payload = { content: string; reply?: MessageReply | null; forwardAuthor?: string | null; file?: FileInfo };

async function local<T>(id: string, value?: T): Promise<T | undefined> {
  const request = indexedDB.open("foxtrot-private-messages", 1);
  request.onupgradeneeded = () => request.result.createObjectStore("accounts");
  const db = await new Promise<IDBDatabase>((resolve, reject) => {
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
  try {
    return await new Promise((resolve, reject) => {
      const tx = db.transaction("accounts", value === undefined ? "readonly" : "readwrite");
      const store = tx.objectStore("accounts");
      const operation = value === undefined ? store.get(id) : store.put(value, id);
      tx.oncomplete = () => resolve(operation.result as T);
      tx.onabort = () => reject(tx.error);
    });
  } finally { db.close(); }
}

async function request(path: string, options?: RequestInit) {
  const response = await secureFetch(apiBase() + path, options);
  if (!response.ok) throw new Error("Не удалось получить данные для шифрования. Проверьте подключение и права доступа.");
  return response;
}

const identityPath = "/settings/private-identity";
export async function identityStatus(id: string) {
  const identity = await local<PrivateIdentity>(id);
  if (identity) return { identity, backup: null };
  const response = await request(identityPath);
  const text = await response.text();
  return { identity: null, backup: text ? JSON.parse(text) as Backup : null };
}

export async function unlockAccount(id: string, vault: CryptoKey) {
  const response = await request(identityPath);
  const text = await response.text();
  let backup: Backup | null = text ? JSON.parse(text) : null;
  if (!backup || !backup.backup.startsWith("v2:")) {
    const fresh = backup ? null : await createBackup(id);
    const secret = fresh?.recoveryCode ?? await local<string>(`transfer:${id}`);
    if (!secret) throw new Error("Для переноса старой истории войдите на устройстве, где она уже доступна.");
    const protectedCopy = await protectBackup(id, backup ?? fresh!.backup, secret, vault);
    const result = await secureFetch(apiBase() + identityPath, {
      method: backup ? "PUT" : "POST", body: JSON.stringify(protectedCopy),
    });
    if (result.ok) backup = protectedCopy;
    else {
      backup = await (await request(identityPath)).json();
      if (!backup?.backup.startsWith("v2:")) throw new Error("Не удалось сохранить ключ переписки");
    }
  }
  const identity = await unlockBackup(id, backup, vault);
  await local(id, identity);
}

export async function roster(chatId: string): Promise<Member[]> {
  return (await request(`/chats/${chatId}/private-keys`)).json();
}

export async function useKeys(id: string, members: Member[], sending: boolean) {
  const identity = await local<PrivateIdentity>(id);
  if (!identity) throw new Error("Войдите в аккаунт заново, чтобы загрузить переписку.");
  if (members.find(m => m.id === id)?.publicKey !== identity.publicKey) throw new Error("Ключ этого аккаунта изменился");
  for (const member of members) {
    if (member.id === id) continue;
    const pin = `pin:${id}:${member.id}`;
    const known = await local<string>(pin);
    if (known && known !== member.publicKey) throw new Error(`Изменился ключ пользователя ${member.name}`);
    if (!sending || known) continue;
    if (!member.publicKey) throw new Error(`Пользователю ${member.name} нужно войти в Foxtrot после обновления.`);
    await local(pin, member.publicKey);
  }
  return identity;
}

export async function encryptOutgoing(id: string, chatId: string, payload: Payload, attachment?: { file: File; type: AttachmentType }) {
  const members = (await roster(chatId)).filter(member => member.active !== false);
  const identity = await useKeys(id, members, true);
  if (payload.content.length > 10000) throw new Error("Сообщение слишком длинное");
  if (attachment) {
    if (attachment.file.size > 50 * 1024 * 1024 - 16) throw new Error("Файл больше 50 МБ");
    const { data, info } = await sealFile(chatId, attachment.file);
    const form = new FormData();
    form.append("file", new Blob([data], { type: "application/octet-stream" }), "data.enc");
    form.append("type", attachment.type);
    const uploaded = await request(`/chats/${chatId}/encrypted-attachments`, { method: "POST", body: form });
    payload.file = { ...info, url: (await uploaded.json()).url, type: attachment.type };
  }
  const content = await sealMessage(chatId, id, identity, members, payload);
  return { content, attachmentUrl: payload.file?.url };
}

const objectUrls = new Map<string, string>();
export function clearPrivateFiles() {
  objectUrls.forEach(url => URL.revokeObjectURL(url));
  objectUrls.clear();
}

export async function decryptIncoming<T extends ChatMessage | ChatHistoryMessage>(id: string, chatId: string, message: T, members?: Member[]): Promise<T> {
  if (typeof message.content !== "string" || !message.content.startsWith(prefix)) return message;
  try {
    const list = members ?? await roster(chatId);
    const identity = await useKeys(id, list, false);
    const sender = list.find(m => m.id === message.senderId);
    if (!sender?.publicKey) throw new Error("Нет ключа автора");
    const payload: Payload = await openMessage(chatId, sender.id, sender.publicKey, id, identity, message.content);
    const result = { ...message, content: payload.content, reply: payload.reply, forwardAuthor: message.forwardAuthor, privateFile: payload.file };
    if (payload.file && message.attachmentUrl && payload.file.url !== message.attachmentUrl) throw new Error("Вложение изменено");
    if (payload.file) {
      const { url, mime, type } = payload.file;
      if (!/^\/uploads\/[a-f0-9-]{36}\.enc$/.test(url) || !/^(image\/(jpeg|png|gif|webp)|video\/(mp4|webm|quicktime)|audio\/(webm|ogg|mp4))$/.test(mime.split(";")[0]!)) {
        throw new Error("Неверный формат вложения");
      }
      const cacheKey = `${id}:${chatId}:${url}:${payload.file.key}`;
      let objectUrl = objectUrls.get(cacheKey);
      if (!objectUrl) {
        const response = await request(url);
        const blob = await openFile(chatId, await response.arrayBuffer(), payload.file);
        objectUrl = URL.createObjectURL(blob);
        objectUrls.set(cacheKey, objectUrl);
      }
      result.attachmentUrl = objectUrl;
      result.attachmentType = type;
    }
    return result;
  } catch {
    return { ...message, content: "Не удалось расшифровать. Проверьте ключ в настройках приватности.", attachmentUrl: null, attachmentType: null };
  }
}

export async function privateHistory(id: string, chatId: string, page = 0, size = 50) {
  const response = await getChatHistory(chatId, page, size);
  const entries = response.history.content;
  if (entries.some(m => typeof m.content === "string" && m.content.startsWith(prefix))) {
    const members = await roster(chatId);
    response.history.content = await Promise.all(entries.map(m => decryptIncoming(id, chatId, m, members)));
  }
  return response;
}

export async function sendPrivate(id: string, chatId: string, content: string, context: MessageContext,
                                  source?: ChatMessage, attachment?: { file: File; type: AttachmentType }) {
  if ((context.forwardMessageId || context.replyToId) && !source) throw new Error("Исходное сообщение недоступно");
  if (context.forwardMessageId && source) {
    content = source.content ?? "";
    if (source.attachmentUrl && source.attachmentType) {
      const url = source.attachmentUrl;
      const response = url.startsWith("blob:") ? await fetch(url) : await request(url);
      if (!response.ok) throw new Error("Вложение недоступно");
      const blob = await response.blob();
      attachment = { file: new File([blob], "attachment", { type: blob.type }), type: source.attachmentType };
    }
  }
  const reply = context.replyToId && source ? {
    messageId: context.replyToId, author: "", text: context.quoteText || source.content || "Вложение",
    quote: !!context.quoteText, unavailable: false,
  } : undefined;
  const wire = await encryptOutgoing(id, chatId, { content, reply }, attachment);
  const raw = await sendChatMessage(chatId, { ...wire, forwardMessageId: context.forwardMessageId, hideForwardAuthor: context.hideForwardAuthor });
  return decryptIncoming(id, chatId, raw);
}
