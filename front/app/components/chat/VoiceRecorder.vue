<script setup lang="ts">
const props = defineProps<{ sendRecording: (file: File) => Promise<void> }>();
const emit = defineEmits<{ close: [] }>();
const MAX_SECONDS = 120;
const MAX_BYTES = 3 * 1024 * 1024;
const formats = ["audio/webm;codecs=opus", "audio/ogg;codecs=opus", "audio/mp4"];
const state = ref<"starting" | "recording" | "stopping" | "preview" | "error">("starting");
const seconds = ref(0);
const preview = ref("");
const error = ref("");
const sending = ref(false);
const clock = computed(() => `${Math.floor(seconds.value / 60)}:${String(seconds.value % 60).padStart(2, "0")}`);

let stream: MediaStream | undefined;
let recorder: MediaRecorder | undefined;
let timer: ReturnType<typeof setInterval> | undefined;
let recording: File | undefined;
let cancelled = false;

function releaseMicrophone() {
  clearInterval(timer);
  stream?.getTracks().forEach(track => track.stop());
  stream = undefined;
}

function stop() {
  if (recorder?.state !== "recording") return;
  state.value = "stopping";
  recorder.stop();
}

async function start() {
  try {
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === "undefined") {
      throw new Error("Запись с микрофона доступна по HTTPS или на localhost в браузере с поддержкой записи");
    }
    const mimeType = formats.find(format => MediaRecorder.isTypeSupported(format));
    if (!mimeType) throw new Error("Браузер не поддерживает запись голосовых сообщений");
    const microphone = await navigator.mediaDevices.getUserMedia({ audio: true });
    if (cancelled) {
      microphone.getTracks().forEach(track => track.stop());
      return;
    }
    stream = microphone;
    const chunks: Blob[] = [];
    let bytes = 0;
    recorder = new MediaRecorder(stream, { mimeType, audioBitsPerSecond: 48000 });
    recorder.ondataavailable = ({ data }) => {
      if (cancelled) return;
      bytes += data.size;
      if (bytes <= MAX_BYTES && data.size) chunks.push(data);
      if (bytes > MAX_BYTES) stop();
    };
    recorder.onerror = () => {
      releaseMicrophone();
      state.value = "error";
      error.value = "Не удалось записать звук";
    };
    recorder.onstop = () => {
      releaseMicrophone();
      if (cancelled || state.value === "error") return;
      if (bytes > MAX_BYTES || !bytes) {
        state.value = "error";
        error.value = bytes ? "Запись больше 3 МБ" : "Запись пуста. Попробуй ещё раз.";
        return;
      }
      const type = mimeType.split(";")[0]!;
      recording = new File(chunks, `voice.${type.split("/")[1]}`, { type });
      preview.value = URL.createObjectURL(recording);
      state.value = "preview";
    };
    recorder.start(250);
    state.value = "recording";
    const started = Date.now();
    timer = setInterval(() => {
      seconds.value = Math.min(MAX_SECONDS, Math.floor((Date.now() - started) / 1000));
      if (seconds.value === MAX_SECONDS) stop();
    }, 250);
  } catch (e) {
    releaseMicrophone();
    if (cancelled) return;
    state.value = "error";
    error.value = e instanceof DOMException && e.name === "NotAllowedError"
      ? "Разреши доступ к микрофону в настройках браузера"
      : e instanceof Error ? e.message : "Не удалось открыть микрофон";
  }
}

async function send() {
  if (!recording || sending.value) return;
  sending.value = true;
  error.value = "";
  try {
    await props.sendRecording(recording);
    emit("close");
  } catch (e) {
    error.value = e instanceof Error ? e.message : "Не удалось отправить запись";
  } finally { sending.value = false; }
}

onMounted(start);
onBeforeUnmount(() => {
  cancelled = true;
  if (recorder?.state === "recording") recorder.stop();
  releaseMicrophone();
  if (preview.value) URL.revokeObjectURL(preview.value);
});
</script>

<template>
  <div class="min-w-0 space-y-2 rounded-xl border border-[var(--rule)] bg-[var(--paper-3)] p-2.5">
    <div class="flex flex-wrap items-center gap-2">
      <UButton type="button" icon="i-lucide-x" color="neutral" variant="ghost" aria-label="Отменить запись" :disabled="sending" @click="emit('close')" />
      <div v-if="state === 'recording'" class="flex min-w-0 flex-1 items-center gap-2 text-sm" role="status">
        <span class="size-2 shrink-0 rounded-full bg-[var(--err)]" />
        <span>Запись</span>
        <span class="tabular-nums" aria-live="off">{{ clock }}</span>
      </div>
      <span v-else-if="state === 'starting'" class="flex-1 text-sm" role="status">Ожидание доступа к микрофону…</span>
      <span v-else-if="state === 'stopping'" class="flex-1 text-sm" role="status">Подготовка записи…</span>
      <ChatVoiceMessage v-else-if="state === 'preview'" :url="preview" class="min-w-0 flex-1" />
      <UButton v-if="state === 'recording'" type="button" icon="i-lucide-square" color="error" variant="soft" label="Остановить" @click="stop" />
      <UButton v-if="state === 'preview'" type="button" icon="i-lucide-send" label="Отправить" :loading="sending" @click="send" />
    </div>
    <p v-if="error" role="alert" class="text-sm text-[var(--err)]">{{ error }}</p>
  </div>
</template>
