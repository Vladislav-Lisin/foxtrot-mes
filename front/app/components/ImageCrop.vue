<script setup lang="ts">
const props = withDefaults(defineProps<{ file: File | null; wide?: boolean }>(), { wide: false });
const emit = defineEmits<{ close: []; crop: [file: File] }>();
const source = ref("");
const image = ref<HTMLImageElement | null>(null);
const width = ref(0);
const height = ref(0);
const zoom = ref(1);
const centerX = ref(0.5);
const centerY = ref(0.5);
const error = ref("");
const busy = ref(false);
const ratio = computed(() => props.wide ? 16 / 9 : 1);
const frameWidth = computed(() => Math.min(width.value, height.value * ratio.value) / zoom.value);
const frameHeight = computed(() => frameWidth.value / ratio.value);
const cropX = computed(() => Math.min(width.value - frameWidth.value, Math.max(0, centerX.value * width.value - frameWidth.value / 2)));
const cropY = computed(() => Math.min(height.value - frameHeight.value, Math.max(0, centerY.value * height.value - frameHeight.value / 2)));
const imageStyle = computed(() => frameWidth.value > 0 ? {
  width: `${100 * width.value / frameWidth.value}%`,
  height: `${100 * height.value / frameHeight.value}%`,
  left: `${-100 * cropX.value / frameWidth.value}%`,
  top: `${-100 * cropY.value / frameHeight.value}%`,
} : { visibility: "hidden" as const });

watch(() => props.file, (file, _, cleanup) => {
  width.value = height.value = 0;
  centerX.value = centerY.value = 0.5;
  zoom.value = 1;
  error.value = "";
  drag = null;
  source.value = "";
  if (!file) return;
  if (!["image/jpeg", "image/png", "image/webp", "image/gif"].includes(file.type)) {
    error.value = "Выберите PNG, JPEG, WEBP или GIF";
    return;
  }
  if (file.size > 20 * 1024 * 1024) {
    error.value = "Файл больше 20 МБ";
    return;
  }
  const url = URL.createObjectURL(file);
  source.value = url;
  cleanup(() => URL.revokeObjectURL(url));
}, { immediate: false });

function loadImage(event: Event) {
  const img = event.target as HTMLImageElement;
  width.value = img.naturalWidth;
  height.value = img.naturalHeight;
}
function pan(dx: number, dy: number) {
  if (!width.value || !height.value) return;
  const x = Math.min(width.value - frameWidth.value, Math.max(0, cropX.value + dx));
  const y = Math.min(height.value - frameHeight.value, Math.max(0, cropY.value + dy));
  centerX.value = (x + frameWidth.value / 2) / width.value;
  centerY.value = (y + frameHeight.value / 2) / height.value;
}
let drag: { id: number; x: number; y: number } | null = null;
function startDrag(event: PointerEvent) {
  if (event.button !== 0 || !event.isPrimary) return;
  drag = { id: event.pointerId, x: event.clientX, y: event.clientY };
  (event.currentTarget as HTMLElement).setPointerCapture(event.pointerId);
}
function moveDrag(event: PointerEvent) {
  if (!drag || drag.id !== event.pointerId) return;
  const scale = frameWidth.value / (event.currentTarget as HTMLElement).clientWidth;
  pan((drag.x - event.clientX) * scale, (drag.y - event.clientY) * scale);
  drag.x = event.clientX;
  drag.y = event.clientY;
}
function moveWithKeys(event: KeyboardEvent) {
  const step = frameWidth.value / 30;
  if (event.key === "ArrowLeft") pan(step, 0);
  else if (event.key === "ArrowRight") pan(-step, 0);
  else if (event.key === "ArrowUp") pan(0, step);
  else if (event.key === "ArrowDown") pan(0, -step);
  else return;
  event.preventDefault();
}
async function confirmCrop() {
  const original = props.file;
  if (!original || !image.value || !frameWidth.value || busy.value) return;
  busy.value = true;
  error.value = "";
  try {
    const canvas = document.createElement("canvas");
    canvas.width = Math.max(1, Math.round(Math.min(frameWidth.value, props.wide ? 1600 : 512)));
    canvas.height = Math.max(1, Math.round(canvas.width / ratio.value));
    const context = canvas.getContext("2d");
    if (!context) throw new Error("Не удалось подготовить изображение");
    context.drawImage(image.value, cropX.value, cropY.value, frameWidth.value, frameHeight.value, 0, 0, canvas.width, canvas.height);
    const blob = await new Promise<Blob | null>(resolve => canvas.toBlob(resolve, "image/webp", 0.92));
    if (!blob) throw new Error("Не удалось сохранить кадр");
    if (props.file === original) emit("crop", new File([blob], blob.type === "image/webp" ? "crop.webp" : "crop.png", { type: blob.type }));
  } catch (e) {
    error.value = e instanceof Error ? e.message : "Не удалось сохранить кадр";
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <UModal :open="!!file" :title="wide ? 'Кадрирование обложки' : 'Кадрирование аватарки'" @update:open="value => { if (!value) emit('close') }">
    <template #body>
      <div v-if="source" class="space-y-4">
        <div
          tabindex="0"
          role="group"
          aria-label="Область кадрирования. Перемещайте изображение стрелками или перетаскиванием."
          class="relative mx-auto w-full max-w-[min(100%,52dvh)] touch-none cursor-grab select-none overflow-hidden rounded-lg bg-[var(--paper-4)] outline-offset-4 active:cursor-grabbing"
          :style="{ aspectRatio: ratio }"
          @pointerdown="startDrag"
          @pointermove="moveDrag"
          @lostpointercapture="drag = null"
          @keydown="moveWithKeys"
        >
          <img v-if="source" :key="source" ref="image" :src="source" :style="imageStyle" class="pointer-events-none absolute max-w-none" alt="" draggable="false" @load="loadImage" @error="error = 'Не удалось прочитать изображение'">
          <div v-if="!wide" class="pointer-events-none absolute inset-0 rounded-full border border-white/60 shadow-[0_0_0_100vmax_rgba(0,0,0,0.55)]" />
        </div>
        <label class="flex items-center gap-4 text-sm">
          Масштаб
          <input v-model.number="zoom" class="min-w-0 flex-1 accent-[var(--accent)]" type="range" min="1" max="4" step="0.05">
        </label>
        <p v-if="file?.type === 'image/gif'" class="text-xs text-[var(--ink-2)]">После кадрирования GIF сохраняется как статичное изображение.</p>
      </div>
      <p v-if="error" role="alert" class="mt-2 text-sm text-[var(--err)]">{{ error }}</p>
    </template>
    <template #footer>
      <div class="flex w-full justify-end gap-2">
        <UButton label="Отмена" color="neutral" variant="ghost" @click="emit('close')" />
        <UButton label="Применить" :disabled="!width || !!error" :loading="busy" @click="confirmCrop" />
      </div>
    </template>
  </UModal>
</template>
