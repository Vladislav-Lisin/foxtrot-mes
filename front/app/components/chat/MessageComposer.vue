<script setup lang="ts">
const text = defineModel<string>({ required: true });
const props = defineProps<{ busy?: boolean; disabled?: boolean; editing?: boolean; hasAttachment?: boolean; accept?: string; sendVoice?: (file: File) => Promise<void> }>();
const emit = defineEmits<{ submit: []; file: [File] }>();
const input = ref<HTMLInputElement | null>(null);
const emojiOpen = ref(false);
const recordingVoice = ref(false);
const emojis = ["😀", "😂", "😊", "😍", "🥰", "🤔", "😢", "🎉", "👍", "👎", "❤️", "🔥", "👏", "🙌", "🤝", "✨"];
function pick(event: Event) { const el=event.target as HTMLInputElement; const file=el.files?.[0]; el.value=""; if(file) emit("file",file); }
function paste(event: ClipboardEvent) {
  const image = Array.from(event.clipboardData?.items ?? []).find(item => item.kind === "file" && item.type.startsWith("image/"));
  const file = image?.getAsFile();
  if (!file || props.busy || props.disabled || props.editing) return;
  event.preventDefault();
  emit("file", file);
}
</script>
<template>
  <ChatVoiceRecorder v-if="recordingVoice && sendVoice" :send-recording="sendVoice" @close="recordingVoice = false" />
  <div v-else class="flex min-w-0 items-center gap-2" @paste="paste">
    <UButton type="button" class="composer-icon shrink-0" color="neutral" variant="soft" icon="i-lucide-paperclip" aria-label="Прикрепить файл" :disabled="busy || disabled || editing" @click="input?.click()" />
    <input ref="input" type="file" :accept="accept" class="hidden" @change="pick">
    <UInput v-model="text" placeholder="Сообщение" aria-label="Сообщение" class="min-w-0 flex-1" size="xl" variant="outline" :disabled="disabled" :ui="{ root: 'w-full', base: 'ft-composer-input w-full rounded-full' }" @keydown.enter.prevent="emit('submit')" />
    <UPopover v-model:open="emojiOpen">
      <UButton type="button" class="composer-icon shrink-0" color="neutral" variant="soft" icon="i-lucide-smile" aria-label="Выбрать эмодзи" :disabled="disabled" />
      <template #content><div class="grid grid-cols-8 gap-1 p-3" aria-label="Эмодзи"><button v-for="emoji in emojis" :key="emoji" type="button" class="rounded-md p-1.5 text-xl hover:bg-[var(--paper-4)]" :aria-label="emoji" @click="text += emoji; emojiOpen = false">{{ emoji }}</button></div></template>
    </UPopover>
    <UButton v-if="sendVoice && !editing && !text.trim() && !hasAttachment" type="button" class="composer-send shrink-0"
             color="primary" icon="i-lucide-mic" aria-label="Записать голосовое сообщение" title="Записать голосовое сообщение"
             :disabled="disabled || busy" @click="recordingVoice = true" />
    <UButton v-else type="button" class="composer-send shrink-0" color="primary" :icon="editing ? 'i-lucide-check' : 'i-lucide-send-horizontal'" :aria-label="editing ? 'Сохранить' : 'Отправить сообщение'" :loading="busy" :disabled="disabled || busy || (!text.trim() && !hasAttachment)" @click="emit('submit')" />
  </div>
</template>
