import { secureFetch } from "~/api/auth";
import { apiBase } from "~/api/apiBase";
import type { CommunityChannel } from "~/composables/useCommunities";

export function useCommunityVoice() {
  const { selected, channels, openChannel } = useCommunities();
  const { activeCall, enterCommunityVoice, leaveActiveCall } = useCall();
  const joinedChannel = useState<string | null>("community-voice-channel", () => null);
  const joinedChannelName = useState<string | null>("community-voice-channel-name", () => null);
  const voiceParticipants = useState<Record<string, string[]>>("community-voice-participants", () => ({}));
  const connecting = useState("community-voice-connecting", () => false);
  const error = useState<string | null>("community-voice-error", () => null);

  async function refreshParticipants() {
    const communityId = selected.value?.id;
    if (!communityId) return;
    const voiceChannels = channels.value.filter(channel => channel.type === "VOICE");
    const results = await Promise.all(voiceChannels.map(async channel => {
      const response = await secureFetch(`${apiBase()}/calls/community/${communityId}/channels/${channel.id}/participants`);
      return response.ok ? [channel.id, await response.json() as string[]] as const : null;
    }));
    if (selected.value?.id !== communityId) return;
    voiceParticipants.value = Object.fromEntries(results.filter(result => result !== null));
  }

  async function selectChannel(channel: CommunityChannel) {
    if (channel.type === "VOICE" && connecting.value) return;
    await openChannel(channel);
    error.value = null;
    if (channel.type !== "VOICE") return;
    if (activeCall.value && joinedChannel.value === channel.id) return;
    const communityId = selected.value?.id;
    if (!communityId) return;
    connecting.value = true;
    try {
      if (activeCall.value && !joinedChannel.value) throw new Error("Сначала выйдите из текущего звонка.");
      if (activeCall.value) await leaveActiveCall();
      joinedChannel.value = null;
      joinedChannelName.value = null;
      await enterCommunityVoice(communityId, channel.id);
      joinedChannel.value = channel.id;
      joinedChannelName.value = channel.name;
    } catch (e) {
      error.value = e instanceof Error ? e.message : "Не удалось подключиться к комнате";
    } finally {
      connecting.value = false;
      await refreshParticipants().catch(() => {});
    }
  }

  async function leaveVoice() {
    await leaveActiveCall();
    joinedChannel.value = null;
    joinedChannelName.value = null;
    await refreshParticipants();
  }

  return { joinedChannel, joinedChannelName, voiceParticipants, connecting, error, refreshParticipants, selectChannel, leaveVoice };
}
