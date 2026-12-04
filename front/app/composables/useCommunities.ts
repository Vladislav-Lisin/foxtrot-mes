import { secureFetch } from "~/api/auth";
import { apiBase } from "~/api/apiBase";
import { extractErrorMessage } from "~/api/apiError";

export interface Community { id: string; name: string; ownerId: string; publicAccess: boolean }
export interface CommunityChannel { id: string; communityId: string; name: string; type: "TEXT" | "VOICE" }
export interface CommunityMessage { id: string; senderId: string; content: string; createdAt: string }
export interface CommunityMember { id: string; username: string; tag: string; avatarUrl: string | null; role: "OWNER" | "ADMIN" | "MEMBER" }

async function request<T>(path: string, options?: RequestInit): Promise<T> {
  const response = await secureFetch(`${apiBase()}/communities${path}`, options);
  if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось выполнить запрос"));
  return response.json() as Promise<T>;
}
export function useCommunities() {
  const communities = useState<Community[]>("communities", () => []);
  const selected = useState<Community | null>("selected-community", () => null);
  const channels = useState<CommunityChannel[]>("community-channels", () => []);
  const selectedChannel = useState<CommunityChannel | null>("community-channel", () => null);
  const messages = useState<CommunityMessage[]>("community-messages", () => []);
  const members = useState<CommunityMember[]>("community-members", () => []);
  const error = useState<string | null>("community-error", () => null);
  const busy = useState("community-busy", () => false);
  async function refresh() {
    busy.value = true; error.value = null;
    try { communities.value = await request<Community[]>(""); }
    catch (e) { error.value = e instanceof Error ? e.message : "Не удалось загрузить серверы"; }
    finally { busy.value = false; }
  }
  async function open(community: Community) {
    error.value = null;
    try { const [loadedChannels, loadedMembers] = await Promise.all([request<CommunityChannel[]>(`/${community.id}/channels`), request<CommunityMember[]>(`/${community.id}/members`)]); channels.value = loadedChannels; members.value = loadedMembers; selected.value = community; selectedChannel.value = null; }
    catch (e) { error.value = e instanceof Error ? e.message : "Не удалось открыть сервер"; }
  }
  async function create(name: string, publicAccess: boolean) {
    const community = await request<Community>("", { method: "POST", body: JSON.stringify({ name, publicAccess }) });
    communities.value = [...communities.value, community];
    await open(community);
  }
  async function createChannel(name: string, type: "TEXT" | "VOICE") {
    if (!selected.value) return;
    const channel = await request<CommunityChannel>(`/${selected.value.id}/channels`, { method: "POST", body: JSON.stringify({ name, type }) });
    channels.value = [...channels.value, channel];
  }
  async function openChannel(channel: CommunityChannel) {
    selectedChannel.value = channel; messages.value = [];
    if (channel.type === "TEXT") await refreshMessages();
  }
  async function refreshMessages() {
    if (!selected.value || !selectedChannel.value || selectedChannel.value.type !== "TEXT") return;
    messages.value = await request<CommunityMessage[]>(`/${selected.value.id}/channels/${selectedChannel.value.id}/messages`);
  }
  async function sendMessage(content: string) {
    if (!selected.value || !selectedChannel.value || !content.trim()) return;
    await request<CommunityMessage>(`/${selected.value.id}/channels/${selectedChannel.value.id}/messages`, { method: "POST", body: JSON.stringify({ content }) });
    await refreshMessages();
  }
  async function addMember(tag: string) {
    if (!selected.value) return;
    const member = await request<CommunityMember>(`/${selected.value.id}/members`, { method: "POST", body: JSON.stringify({ tag }) });
    members.value = [...members.value, member];
  }
  async function setRole(id: string, role: "ADMIN" | "MEMBER") {
    if (!selected.value) return;
    const response = await secureFetch(`${apiBase()}/communities/${selected.value.id}/members/${id}/role`, { method: "PUT", body: JSON.stringify({ role }) });
    if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось изменить роль"));
    members.value = members.value.map(member => member.id === id ? { ...member, role } : member);
  }
  return { communities, selected, channels, selectedChannel, messages, members, error, busy, refresh, open, create, createChannel, openChannel, refreshMessages, sendMessage, addMember, setRole };
}
