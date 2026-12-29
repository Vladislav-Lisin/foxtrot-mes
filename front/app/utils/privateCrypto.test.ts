import { expect, it } from "vitest";
import { createBackup, openMessage, restorePrivateIdentity, sealMessage, sealFile, openFile } from "./privateCrypto";

it("recovers a second device and authenticates a group message without server keys", async () => {
  const saved = await createBackup("alice");
  const alice = await restorePrivateIdentity("alice", saved.backup, saved.recoveryCode);
  const second = await restorePrivateIdentity("alice", saved.backup, saved.recoveryCode);
  const other = await createBackup("bob");
  const bob = await restorePrivateIdentity("bob", other.backup, other.recoveryCode);
  const members = [{ id: "alice", name: "Alice", publicKey: alice.publicKey }, { id: "bob", name: "Bob", publicKey: bob.publicKey }];
  const payload = { content: "Секрет", quote: "Частичная цитата" };
  const wire = await sealMessage("room", "alice", alice, members, payload);
  expect(wire).not.toContain("Секрет");
  expect(wire).not.toContain("Цитата");
  expect(await openMessage("room", "alice", alice.publicKey, "bob", bob, wire)).toEqual(payload);
  expect(await openMessage("room", "alice", alice.publicKey, "alice", second, wire)).toEqual(payload);
  await expect(openMessage("other", "alice", alice.publicKey, "bob", bob, wire)).rejects.toThrow();
  await expect(openMessage("room", "alice", bob.publicKey, "bob", bob, wire)).rejects.toThrow();
  await expect(restorePrivateIdentity("alice", saved.backup, other.recoveryCode)).rejects.toThrow();
});

it("encrypts voice and media files for their destination and refuses changed bytes", async () => {
  const file = new File(["voice bytes"], "voice.webm", { type: "audio/webm" });
  const { data, info } = await sealFile("chat", file);
  expect(new TextDecoder().decode(data)).not.toContain("voice bytes");
  expect(await (await openFile("chat", data, info)).text()).toBe("voice bytes");
  await expect(openFile("other", data, info)).rejects.toThrow();
  new Uint8Array(data)[0]! ^= 1;
  await expect(openFile("chat", data, info)).rejects.toThrow();
});
