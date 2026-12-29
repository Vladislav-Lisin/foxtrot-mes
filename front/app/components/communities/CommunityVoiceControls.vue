<script setup lang="ts">
const { activeCall, micEnabled, toggleMic, screenSharing, toggleScreenShare, reconnecting } = useCall();
const { joinedChannel, joinedChannelName, leaveVoice } = useCommunityVoice();
const toast = useToast();

async function runAction(action: () => Promise<void>, fallback: string) {
  try { await action(); }
  catch (error) {
    if (error instanceof DOMException && error.name === "AbortError") return;
    toast.add({ title: fallback, description: error instanceof Error ? error.message : undefined, color: "error" });
  }
}
</script>

<template>
  <div v-if="activeCall && joinedChannel" class="shrink-0 border-t border-[var(--rule)] px-3 py-3">
    <div class="mb-2 flex min-w-0 items-center gap-2 text-sm">
      <UIcon name="i-lucide-volume-2" class="h-4 w-4 shrink-0 text-[var(--accent)]" />
      <span class="min-w-0 truncate font-medium text-[var(--ink-1)]">{{ joinedChannelName || 'Голосовой канал' }}</span>
      <span class="ml-auto shrink-0 text-xs text-[var(--ink-3)]">{{ reconnecting ? 'Переподключение…' : 'Подключено' }}</span>
    </div>
    <div class="grid grid-cols-3 gap-2">
      <UButton class="justify-center" :icon="micEnabled ? 'i-lucide-mic' : 'i-lucide-mic-off'" :aria-label="micEnabled ? 'Выключить микрофон' : 'Включить микрофон'" :title="micEnabled ? 'Выключить микрофон' : 'Включить микрофон'" color="neutral" variant="soft" @click="runAction(toggleMic, 'Не удалось переключить микрофон')" />
      <UButton class="justify-center" :icon="screenSharing ? 'i-lucide-monitor-off' : 'i-lucide-monitor-up'" :aria-label="screenSharing ? 'Остановить демонстрацию' : 'Демонстрация экрана'" :title="screenSharing ? 'Остановить демонстрацию' : 'Демонстрация экрана'" :color="screenSharing ? 'primary' : 'neutral'" variant="soft" @click="runAction(toggleScreenShare, 'Не удалось запустить демонстрацию')" />
      <UButton icon="i-lucide-phone-off" aria-label="Выйти из голосового канала" title="Выйти из голосового канала" color="error" variant="soft" class="justify-center" @click="runAction(leaveVoice, 'Не удалось выйти из канала')" />
    </div>
  </div>
</template>
