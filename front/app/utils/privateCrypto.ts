import { Aes256Gcm, CipherSuite, DhkemP256HkdfSha256, HkdfSha256 } from "@hpke/core";

export const prefix = "ft1:";
const suite = new CipherSuite({ kem: new DhkemP256HkdfSha256(), kdf: new HkdfSha256(), aead: new Aes256Gcm() });
const bytes = (value: string) => new TextEncoder().encode(value);
export const encode = (data: ArrayBuffer | Uint8Array) => btoa(String.fromCharCode(...new Uint8Array(data)));
export const decode = (data: string) => Uint8Array.from(atob(data), c => c.charCodeAt(0));
const random = (length: number) => crypto.getRandomValues(new Uint8Array(length));
const aes = (raw: Uint8Array<ArrayBuffer>) => crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt", "decrypt"]);
const params = (iv: Uint8Array<ArrayBuffer>, context: string) => ({ name: "AES-GCM", iv, additionalData: bytes(context) });

export type PrivateIdentity = { publicKey: string; pair: CryptoKeyPair };
export type Backup = { publicKey: string; backup: string };
export type Member = { active?: boolean; id: string; name: string; publicKey: string | null };
export const fingerprint = async (id: string, key: string) => {
  const digest = await crypto.subtle.digest("SHA-256", bytes(JSON.stringify([id, key])));
  return Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2, "0")).join("").match(/.{8}/g)!.join(" ");
};

export async function createBackup(id: string) {
  const pair = await suite.kem.generateKeyPair();
  const publicKey = encode(await suite.kem.serializePublicKey(pair.publicKey));
  const secret = random(32);
  const iv = random(12);
  const raw = await suite.kem.serializePrivateKey(pair.privateKey);
  const encrypted = await crypto.subtle.encrypt(params(iv, JSON.stringify([id, publicKey])), await aes(secret), raw);
  const backup = { publicKey, backup: encode(new Uint8Array([...iv, ...new Uint8Array(encrypted)])) };
  return { backup, recoveryCode: encode(secret) };
}

export async function restorePrivateIdentity(id: string, backup: Backup, code: string): Promise<PrivateIdentity> {
  const encrypted = decode(backup.backup);
  const raw = await crypto.subtle.decrypt(params(encrypted.slice(0, 12), JSON.stringify([id, backup.publicKey])),
    await aes(decode(code.trim())), encrypted.slice(12));
  const imported = await suite.kem.deserializePrivateKey(raw);
  const jwk = await crypto.subtle.exportKey("jwk", imported);
  const privateKey = await crypto.subtle.importKey("jwk", jwk, { name: "ECDH", namedCurve: "P-256" }, false, ["deriveBits"]);
  const publicKey = await suite.kem.deserializePublicKey(decode(backup.publicKey).buffer);
  return { publicKey: backup.publicKey, pair: { privateKey, publicKey } };
}

export async function sealMessage(chatId: string, sender: string, identity: PrivateIdentity, members: Member[], payload: unknown) {
  const secret = random(32);
  const iv = random(12);
  const context = JSON.stringify([prefix, chatId, sender]);
  const data = await crypto.subtle.encrypt(params(iv, context), await aes(secret), bytes(JSON.stringify(payload)));
  const keys: Record<string, string> = {};
  await Promise.all(members.map(async member => {
    if (!member.publicKey) throw new Error("Участник ещё не настроил шифрование");
    const recipientPublicKey = await suite.kem.deserializePublicKey(decode(member.publicKey).buffer);
    const exchange = await suite.createSenderContext({ recipientPublicKey, senderKey: identity.pair, info: bytes(context) });
    const wrapped = await exchange.seal(secret.buffer);
    keys[member.id] = encode(new Uint8Array([...new Uint8Array(exchange.enc), ...new Uint8Array(wrapped)]));
  }));
  return prefix + JSON.stringify({ iv: encode(iv), data: encode(data), keys });
}

export async function openMessage(chatId: string, sender: string, senderKey: string, viewer: string, identity: PrivateIdentity, content: string) {
  const envelope = JSON.parse(content.slice(prefix.length));
  const wrapped = decode(envelope.keys[viewer]);
  const context = JSON.stringify([prefix, chatId, sender]);
  const senderPublicKey = await suite.kem.deserializePublicKey(decode(senderKey).buffer);
  const exchange = await suite.createRecipientContext({
    recipientKey: identity.pair, senderPublicKey, info: bytes(context), enc: wrapped.slice(0, 65),
  });
  const secret = await exchange.open(wrapped.slice(65).buffer);
  const plain = await crypto.subtle.decrypt(params(decode(envelope.iv), context), await aes(new Uint8Array(secret)), decode(envelope.data));
  return JSON.parse(new TextDecoder().decode(plain));
}

export async function sealFile(chatId: string, file: File) {
  const key = random(32);
  const iv = random(12);
  const data = await crypto.subtle.encrypt(params(iv, chatId), await aes(key), await file.arrayBuffer());
  return { data, info: { key: encode(key), iv: encode(iv), mime: file.type } };
}
export async function openFile(chatId: string, data: ArrayBuffer, info: { key: string; iv: string; mime: string }) {
  const plain = await crypto.subtle.decrypt(params(decode(info.iv), chatId), await aes(decode(info.key)), data);
  return new Blob([plain], { type: info.mime });
}


// The login credential and the backup key are independent outputs. Only the
// login credential goes to the authentication endpoint.
export async function deriveCredentials(email: string, password: string) {
  const input = await crypto.subtle.importKey("raw", bytes(password), "PBKDF2", false, ["deriveBits"]);
  const material = await crypto.subtle.deriveBits({
    name: "PBKDF2", hash: "SHA-256", iterations: 600_000,
    salt: bytes("foxtrot:v2:" + email.trim().toLowerCase()),
  }, input, 512);
  return { password: "ft2:" + encode(material.slice(0, 32)), vault: await aes(new Uint8Array(material.slice(32))) };
}

export async function protectBackup(id: string, backup: Backup, secret: string, vault: CryptoKey): Promise<Backup> {
  const iv = random(12);
  const wrapped = await crypto.subtle.encrypt(params(iv, JSON.stringify(["v2", id, backup.publicKey])), vault, decode(secret));
  return { publicKey: backup.publicKey, backup: "v2:" + encode(new Uint8Array([...iv, ...new Uint8Array(wrapped), ...decode(backup.backup)])) };
}

export async function unlockBackup(id: string, backup: Backup, vault: CryptoKey) {
  const data = decode(backup.backup.slice(3));
  const secret = await crypto.subtle.decrypt(params(data.slice(0, 12), JSON.stringify(["v2", id, backup.publicKey])), vault, data.slice(12, 60));
  return restorePrivateIdentity(id, { publicKey: backup.publicKey, backup: encode(data.slice(60)) }, encode(secret));
}
