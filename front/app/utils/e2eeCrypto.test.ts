import { describe, expect, it } from "vitest";
import {
  decryptFrame,
  encryptFrame,
  exportPublicKey,
  generateIdentityKeyPair,
  generateSenderKey,
  importPublicKey,
  unwrapSenderKey,
  wrapSenderKey,
} from "./e2eeCrypto";

const bytes = (text: string) => new TextEncoder().encode(text);
const text = (data: Uint8Array) => new TextDecoder().decode(data);

describe("кадры звонка", () => {
  it("расшифровывают то, что зашифровали", async () => {
    const key = await generateSenderKey();
    const frame = await encryptFrame(key, 1n, bytes("hdr"), bytes("звук и видео"));
    expect(text(await decryptFrame(key, frame))).toBe("звук и видео");
  });

  it("не расшифровываются чужим ключом", async () => {
    const key = await generateSenderKey();
    const other = await generateSenderKey();
    const frame = await encryptFrame(key, 1n, bytes("hdr"), bytes("секрет"));
    await expect(decryptFrame(other, frame)).rejects.toThrow();
  });

  it("ломаются, если подменить открытый заголовок", async () => {
    const key = await generateSenderKey();
    const frame = await encryptFrame(key, 7n, bytes("hdr"), bytes("данные"));
    frame[2]! ^= 0xff; // меняем первый байт заголовка
    await expect(decryptFrame(key, frame)).rejects.toThrow();
  });

  it("ломаются, если подменить счётчик", async () => {
    const key = await generateSenderKey();
    const frame = await encryptFrame(key, 7n, bytes("hdr"), bytes("данные"));
    frame[2 + 3 + 7]! ^= 0x01; // последний байт счётчика (заголовок длиной 3)
    await expect(decryptFrame(key, frame)).rejects.toThrow();
  });

  it("одинаковый кадр с разным счётчиком шифруется по-разному", async () => {
    const key = await generateSenderKey();
    const a = await encryptFrame(key, 1n, bytes("h"), bytes("same"));
    const b = await encryptFrame(key, 2n, bytes("h"), bytes("same"));
    expect(a).not.toEqual(b);
  });
});

describe("обмен ключом отправителя", () => {
  it("два участника получают один и тот же ключ", async () => {
    const alice = await generateIdentityKeyPair();
    const bob = await generateIdentityKeyPair();
    const alicePub = await importPublicKey(await exportPublicKey(alice.publicKey));
    const bobPub = await importPublicKey(await exportPublicKey(bob.publicKey));

    const senderKey = await generateSenderKey();
    const wrapped = await wrapSenderKey(senderKey, alice.privateKey, bobPub);
    const received = await unwrapSenderKey(wrapped, bob.privateKey, alicePub);

    const frame = await encryptFrame(senderKey, 1n, bytes("h"), bytes("проверка"));
    expect(text(await decryptFrame(received, frame))).toBe("проверка");
  });

  it("третий участник не может развернуть ключ, предназначенный Бобу", async () => {
    const alice = await generateIdentityKeyPair();
    const bob = await generateIdentityKeyPair();
    const eve = await generateIdentityKeyPair();
    const bobPub = await importPublicKey(await exportPublicKey(bob.publicKey));
    const alicePub = await importPublicKey(await exportPublicKey(alice.publicKey));

    const wrapped = await wrapSenderKey(await generateSenderKey(), alice.privateKey, bobPub);
    await expect(unwrapSenderKey(wrapped, eve.privateKey, alicePub)).rejects.toThrow();
  });
});
