// Шифрование звонков по схеме "ключ отправителя" (вариант B).
//
// - У каждого участника свой ключ отправителя (AES-256-GCM). Он шифрует его кадры.
// - Ключ передаётся каждому участнику отдельно, зашифрованный через ECDH (P-256) с его публичным ключом.
// - Сервер (медиасервер и бэкенд) видит только зашифрованные кадры и зашифрованные ключи.
//
// Этот модуль - чистая криптография через WebCrypto, без связи с звонком: её можно тестировать отдельно.

// Байты с явным буфером: так WebCrypto принимает их без приведений типов
type Bytes = Uint8Array<ArrayBuffer>;

const WRAP_INFO = new TextEncoder().encode("foxtrot-e2ee-key-wrap-v1");
const FRAME_VERSION = 1;
const IV_BYTES = 12;

const toBase64 = (bytes: Bytes): string => btoa(String.fromCharCode(...bytes));
const fromBase64 = (value: string): Bytes => {
  const binary = atob(value);
  const out: Bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
};

// ---------- ключи личности (ECDH P-256) ----------

export const generateIdentityKeyPair = (): Promise<CryptoKeyPair> =>
  crypto.subtle.generateKey({ name: "ECDH", namedCurve: "P-256" }, false, ["deriveBits"]);

export const exportPublicKey = async (publicKey: CryptoKey): Promise<string> =>
  toBase64(new Uint8Array(await crypto.subtle.exportKey("raw", publicKey)));

export const importPublicKey = (value: string): Promise<CryptoKey> =>
  crypto.subtle.importKey("raw", fromBase64(value), { name: "ECDH", namedCurve: "P-256" }, true, []);

// Общий ключ обёртки для пары участников: ECDH -> HKDF -> AES-GCM
const deriveWrapKey = async (privateKey: CryptoKey, peerPublicKey: CryptoKey): Promise<CryptoKey> => {
  const shared = await crypto.subtle.deriveBits({ name: "ECDH", public: peerPublicKey }, privateKey, 256);
  const hkdfKey = await crypto.subtle.importKey("raw", shared, "HKDF", false, ["deriveKey"]);
  return crypto.subtle.deriveKey(
    { name: "HKDF", hash: "SHA-256", salt: new Uint8Array(32), info: WRAP_INFO },
    hkdfKey,
    { name: "AES-GCM", length: 256 },
    false,
    ["encrypt", "decrypt"],
  );
};

// ---------- ключ отправителя (AES-256-GCM) ----------

export const generateSenderKey = (): Promise<CryptoKey> =>
  crypto.subtle.generateKey({ name: "AES-GCM", length: 256 }, true, ["encrypt", "decrypt"]);

export const exportSenderKey = async (key: CryptoKey): Promise<Bytes> =>
  new Uint8Array(await crypto.subtle.exportKey("raw", key));

export const importSenderKey = (raw: Bytes): Promise<CryptoKey> =>
  crypto.subtle.importKey("raw", raw, { name: "AES-GCM", length: 256 }, true, ["encrypt", "decrypt"]);

// Ключ отправителя, зашифрованный для одного получателя. Передаётся через сигнализацию.
export type WrappedSenderKey = { iv: string, ciphertext: string };

export const wrapSenderKey = async (
  senderKey: CryptoKey,
  myPrivateKey: CryptoKey,
  peerPublicKey: CryptoKey,
): Promise<WrappedSenderKey> => {
  const wrapKey = await deriveWrapKey(myPrivateKey, peerPublicKey);
  const iv: Bytes = crypto.getRandomValues(new Uint8Array(IV_BYTES));
  const raw = await exportSenderKey(senderKey);
  const ciphertext = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, wrapKey, raw));
  return { iv: toBase64(iv), ciphertext: toBase64(ciphertext) };
};

export const unwrapSenderKey = async (
  wrapped: WrappedSenderKey,
  myPrivateKey: CryptoKey,
  peerPublicKey: CryptoKey,
): Promise<CryptoKey> => {
  const wrapKey = await deriveWrapKey(myPrivateKey, peerPublicKey);
  const raw: Bytes = new Uint8Array(
    await crypto.subtle.decrypt({ name: "AES-GCM", iv: fromBase64(wrapped.iv) }, wrapKey, fromBase64(wrapped.ciphertext)),
  );
  return importSenderKey(raw);
};

// ---------- шифрование кадров ----------
// Формат зашифрованного кадра:
//   [версия 1 байт][длина открытого заголовка 1 байт][открытый заголовок][счётчик 8 байт][шифротекст + тег]
// Заголовок (первые байты кодека) остаётся открытым, чтобы медиасервер и декодер могли его читать,
// но он аутентифицирован: подмена заголовка ломает расшифровку.
// Счётчик уникален для каждого кадра отправителя: IV строится из него, поэтому ключ нужно менять
// до того, как счётчик повторится.

const buildIv = (counter: bigint): Bytes => {
  const iv: Bytes = new Uint8Array(IV_BYTES);
  new DataView(iv.buffer).setBigUint64(IV_BYTES - 8, counter);
  return iv;
};

export const encryptFrame = async (
  key: CryptoKey,
  counter: bigint,
  header: Bytes,
  payload: Bytes,
): Promise<Bytes> => {
  if (header.length > 255) throw new Error("E2EE header is too long");
  const counterBytes: Bytes = new Uint8Array(8);
  new DataView(counterBytes.buffer).setBigUint64(0, counter);
  const aad: Bytes = new Uint8Array([...header, ...counterBytes]);
  const ciphertext: Bytes = new Uint8Array(
    await crypto.subtle.encrypt({ name: "AES-GCM", iv: buildIv(counter), additionalData: aad }, key, payload),
  );
  const out: Bytes = new Uint8Array(2 + header.length + 8 + ciphertext.length);
  out[0] = FRAME_VERSION;
  out[1] = header.length;
  out.set(header, 2);
  out.set(counterBytes, 2 + header.length);
  out.set(ciphertext, 2 + header.length + 8);
  return out;
};

export const decryptFrame = async (key: CryptoKey, frame: Bytes): Promise<Bytes> => {
  if (frame.length < 2 || frame[0] !== FRAME_VERSION) throw new Error("Unknown E2EE frame version");
  const headerLength = frame[1] ?? 0;
  const headerEnd = 2 + headerLength;
  if (frame.length < headerEnd + 8) throw new Error("E2EE frame is truncated");
  const header: Bytes = frame.slice(2, headerEnd);
  const counterBytes: Bytes = frame.slice(headerEnd, headerEnd + 8);
  const counter = new DataView(counterBytes.buffer, counterBytes.byteOffset, 8).getBigUint64(0);
  const aad: Bytes = new Uint8Array([...header, ...counterBytes]);
  const plain = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: buildIv(counter), additionalData: aad },
    key,
    frame.slice(headerEnd + 8),
  );
  return new Uint8Array(plain);
};
