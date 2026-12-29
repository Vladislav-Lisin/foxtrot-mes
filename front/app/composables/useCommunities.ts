import { secureFetch } from "~/api/auth";
import { apiBase } from "~/api/apiBase";
import { extractErrorMessage } from "~/api/apiError";

export interface Community { id: string; name: string; ownerId: string; publicAccess: boolean; avatarUrl?: string | null }
export interface CommunityChannel { id: string; communityId: string; name: string; type: "TEXT" | "VOICE"; coverUrl?: string | null }
export interface CommunityMessage { id: string; senderId: string; content: string; createdAt: string; attachmentUrl?: string | null; attachmentType?: string | null; attachmentName?: string | null }
export interface CommunityMember { id: string; username: string; tag: string; avatarUrl: string | null; role: "OWNER" | "ADMIN" | "MEMBER" }
export interface CommunityChannelStatus { channelId: string; communityId: string; unreadCount: number; muted: boolean }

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
  const channelStatuses = useState<Record<string, CommunityChannelStatus>>("community-channel-statuses", () => ({}));
  const mutedCommunities = useState<string[]>("muted-communities", () => []);
  const { user } = useUserState();
  async function refreshCommunityMutes() {
    const accountId = user.value?.id;
    const muted = await request<string[]>("/muted");
    if (user.value?.id === accountId) mutedCommunities.value = muted;
  }
  async function setCommunityMuted(id: string, muted: boolean) {
    const accountId = user.value?.id;
    const response = await secureFetch(`${apiBase()}/communities/${id}/mute`, {
      method: "PUT", body: JSON.stringify({ muted }),
    });
    if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось изменить звук уведомлений"));
    if (user.value?.id !== accountId) return;
    const remaining = mutedCommunities.value.filter(item => item !== id);
    mutedCommunities.value = muted ? [...remaining, id] : remaining;
  }
  const isChannelMuted = (channel: CommunityChannel) =>
    mutedCommunities.value.includes(channel.communityId) || !!channelStatuses.value[channel.id]?.muted;

  async function setChannelCover(channel: CommunityChannel, file?: File) {
    const body = file ? new FormData() : undefined;
    if (file && body) body.append("file", file);
    const updated = await request<CommunityChannel>(`/${channel.communityId}/channels/${channel.id}/cover`, {
      method: file ? "POST" : "DELETE", body,
    });
    channels.value = channels.value.map(item => item.id === updated.id ? updated : item);
    if (selectedChannel.value?.id === updated.id) selectedChannel.value = updated;
  }
  async function refreshStatuses() {
    const statuses = await request<CommunityChannelStatus[]>("/channel-status");
    channelStatuses.value = Object.fromEntries(statuses.map(status => [status.channelId, status]));
  }
  async function setMuted(channel: CommunityChannel, muted: boolean) {
    const response = await secureFetch(`${apiBase()}/communities/${channel.communityId}/channels/${channel.id}/mute`, { method: "PUT", body: JSON.stringify({ muted }) });
    if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось изменить уведомления"));
    await refreshStatuses();
  }
  async function refresh() {
    busy.value = true; error.value = null;
    try { communities.value = await request<Community[]>(""); await Promise.all([refreshStatuses(), refreshCommunityMutes()]); }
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
    const communityId = selected.value.id, channelId = selectedChannel.value.id;
    const loaded = await request<CommunityMessage[]>(`/${communityId}/channels/${channelId}/messages`);
    if (selected.value?.id !== communityId || selectedChannel.value?.id !== channelId) return;
    messages.value = loaded;
    const last = loaded[loaded.length - 1];
    if (last && import.meta.client && document.visibilityState === "visible" && document.hasFocus()) {
      const response = await secureFetch(`${apiBase()}/communities/${communityId}/channels/${channelId}/read`, { method: "POST", body: JSON.stringify({ messageId: last.id }) });
      if (response.ok) await refreshStatuses();
    }
  }
  async function sendMessage(content: string, file?: File) {
    if (!selected.value || !selectedChannel.value || (!content.trim() && !file)) return;
    if (file) {
      const body = new FormData(); body.append("file", file); body.append("content", content);
      await request<CommunityMessage>(`/${selected.value.id}/channels/${selectedChannel.value.id}/messages/attachment`, { method: "POST", body });
    } else await request<CommunityMessage>(`/${selected.value.id}/channels/${selectedChannel.value.id}/messages`, { method: "POST", body: JSON.stringify({ content }) });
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
  function applyCommunity(updated: Community) {
    communities.value = communities.value.map(item => item.id === updated.id ? updated : item);
    if (selected.value?.id === updated.id) selected.value = updated;
  }
  async function renameCommunity(name: string) {
    if (!selected.value) return;
    applyCommunity(await request<Community>(`/${selected.value.id}`, { method: "PUT", body: JSON.stringify({ name }) }));
  }
  async function setCommunityAvatar(file: File) {
    if (!selected.value) return;
    const body = new FormData(); body.append("file", file);
    applyCommunity(await request<Community>(`/${selected.value.id}/avatar`, { method: "POST", body }));
  }
  async function removeMember(id: string) {
    if (!selected.value) return;
    const response = await secureFetch(`${apiBase()}/communities/${selected.value.id}/members/${id}`, { method: "DELETE" });
    if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось удалить участника"));
    members.value = members.value.filter(member => member.id !== id);
  }
  return { communities, selected, channels, selectedChannel, messages, members, error, busy, channelStatuses, mutedCommunities, setCommunityMuted, isChannelMuted, setChannelCover, refreshStatuses, setMuted, refresh, open, create, createChannel, openChannel, refreshMessages, sendMessage, addMember, setRole, renameCommunity, setCommunityAvatar, removeMember };
}
