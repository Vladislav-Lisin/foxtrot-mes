import { apiBase } from "./apiBase";
import { secureFetch } from "./auth";
import { identityStatus, useKeys } from "./privateMessages";
import { decode, encode, openMessage, sealMessage } from "../utils/privateCrypto";
import type { Member } from "../utils/privateCrypto";

const storage = (callId: string) => "foxtrot:sframe:" + callId;
export function createConferenceKey(callId: string) {
  sessionStorage.setItem(storage(callId), encode(crypto.getRandomValues(new Uint8Array(32))));
}
export function readConferenceKey(callId: string) {
  const code = new URLSearchParams(location.hash.slice(1)).get("sframe");
  if (code && decode(code).length === 32) sessionStorage.setItem(storage(callId), code);
  return sessionStorage.getItem(storage(callId));
}
export function conferenceFragment(callId: string) {
  const key = sessionStorage.getItem(storage(callId));
  return key ? "#sframe=" + encodeURIComponent(key) : "";
}

async function participants(callId: string): Promise<Member[]> {
  const response = await secureFetch(`${apiBase()}/calls/${callId}/private-keys`);
  if (!response.ok) throw new Error("Список участников недоступен");
  return response.json();
}

export async function callEncryption(callId: string, id: string, standalone: boolean, send: (envelope: string) => Promise<unknown>) {
  if (typeof RTCRtpScriptTransform !== "function") throw new Error("Браузер не поддерживает защищённые звонки");
  const shared = standalone ? readConferenceKey(callId) : null;
  if (standalone && !shared) throw new Error("Запросите у организатора полную ссылку на защищённую конференцию");
  const identity = standalone ? null : (await identityStatus(id)).identity;
  if (!standalone && !identity) throw new Error("Настройте шифрование в разделе «Приватность»");
  const worker = new Worker(new URL("../utils/sframeWorker.ts", import.meta.url), { type: "module" });
  let active = true;
  let revision = 0;
  let roster: Member[] = [];
  function install(sender: string, base: Uint8Array) {
    if (active) worker.postMessage({ sender, base });
  }
  if (shared) install("conference", decode(shared));

  async function rotate() {
    if (!identity || !active) return;
    const generation = ++revision;
    const list = await participants(callId);
    if (!active || generation !== revision) return;
    roster = list.filter(member => member.publicKey);
    if (roster.find(member => member.id === id)?.publicKey !== identity.publicKey) throw new Error("Неверный ключ участника");
    await useKeys(id, roster, true);
    if (!active || generation !== revision) return;
    const base = crypto.getRandomValues(new Uint8Array(32));
    const envelope = await sealMessage("sframe:" + callId, id, identity, roster, { key: encode(base) });
    if (!active || generation !== revision) return;
    await send(envelope);
    if (active && generation === revision) install(id, base);
  }

  async function receive(sender: string, envelope: string) {
    if (!identity || !active) return;
    const member = roster.find(m => m.id === sender) ?? (await participants(callId)).find(m => m.id === sender);
    if (!member?.publicKey) return;
    const result = await openMessage("sframe:" + callId, sender, member.publicKey, id, identity, envelope);
    install(sender, decode(result.key));
  }
  function transform(target: RTCRtpSender | RTCRtpReceiver, kind: string, peer: string, operation: "send" | "receive") {
    target.transform = new RTCRtpScriptTransform(worker, { kind, peer, operation });
  }
  return { rotate, receive, transform, close() { active = false; worker.terminate(); } };
}
