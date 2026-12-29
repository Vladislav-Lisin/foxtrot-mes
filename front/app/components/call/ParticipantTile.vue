<script setup lang="ts">
const props = defineProps<{
  videoTrack?: MediaStreamTrack
  audioTrack?: MediaStreamTrack
  label: string
  isLocal?: boolean
  isScreen?: boolean
  speaking?: boolean
  // Для громкости и "наушников": у своих тайлов не задан
  userId?: string
  // Создатель конференции может удалить участника
  canKick?: boolean
  avatar?: string | null
  audioOutput?: boolean
}>();

const emit = defineEmits<{
  kick: []
}>();

const audio = useCallAudio();
const isVolumeOpen = ref(false);

// Правый клик по собеседнику открывает его громкость (как в Telegram)
const onContextMenu = (event: MouseEvent) => {
  if (props.isLocal || !props.userId) return;
  event.preventDefault();
  isVolumeOpen.value = true;
};

const mediaEl = ref<HTMLVideoElement | HTMLAudioElement | null>(null);

// Звук собеседника выводим через Web Audio, а сам элемент всегда muted - иначе звук пойдёт дважды.
// Громкость 0 при "наушниках" или заданная для участника (100% = обычная, до 200% - громче).
let sourceNode: MediaStreamAudioSourceNode | null = null;
let gainNode: GainNode | null = null;

const targetGain = () => (props.isLocal || audio.deafened.value ? 0 : audio.volumeOf(props.userId) / 100);

const disconnectAudio = () => {
  sourceNode?.disconnect();
  gainNode?.disconnect();
  sourceNode = null;
  gainNode = null;
};

const connectAudio = () => {
  disconnectAudio();
  if (props.isLocal || props.audioOutput === false || !props.audioTrack) return;
  const ctx = getCallAudioContext();
  if (!ctx) return;
  sourceNode = ctx.createMediaStreamSource(new MediaStream([props.audioTrack]));
  gainNode = ctx.createGain();
  gainNode.gain.value = targetGain();
  sourceNode.connect(gainNode).connect(ctx.destination);
  // Контекст стартует "замороженным", пока не было жеста пользователя - снимаем заморозку на ближайшем тапе
  ctx.resume().catch(() => {
    document.addEventListener("pointerdown", retryPlayOnGesture, { once: true });
  });
};

// Плавное изменение громкости без щелчка
watch(targetGain, (gain) => {
  gainNode?.gain.setTargetAtTime(gain, gainNode.context.currentTime, 0.02);
});

const volumePercent = computed(() => audio.volumeOf(props.userId));
const onVolumeInput = (value: number | number[] | undefined) => {
  const percent = Array.isArray(value) ? value[0] : value;
  if (props.userId && percent !== undefined) audio.setVolume(props.userId, percent);
};
const volumeIcon = computed(() => (volumePercent.value === 0 ? "i-lucide-volume-x" : "i-lucide-volume-2"));

// iOS Safari блокирует автовоспроизведение MediaStream-элементов, если непосредственно
// перед .play() не было "живого" пользовательского жеста - атрибут autoplay один этого не
// гарантирует, особенно для <audio>/<video>, у которых srcObject выставлен уже ПОСЛЕ
// монтирования через JS (а не статически при загрузке страницы). play() тогда молча
// реджектится (NotAllowedError), и звук/видео собеседника не идёт вообще, пока пользователь
// сам что-нибудь не нажмёт - например, свой микрофон, потому что getUserMedia() сам по себе
// уже требует пользовательский жест и заодно "разблокирует" автоплей на всей странице.
// Именно поэтому баг выглядел как "звук появляется только после того, как я тоже включил
// микрофон" - совпадение по жесту, а не что-то в сигнализации. Ждём СЛЕДУЮЩЕЕ касание где
// угодно на странице и пробуем снова - тогда для разблокировки достаточно любого тапа, а не
// обязательно именно кнопки микрофона.
const retryPlayOnGesture = () => {
  mediaEl.value?.play().catch(() => {});
  getCallAudioContext()?.resume().catch(() => {});
};

const attach = () => {
  connectAudio();
  if (!mediaEl.value) return;
  const tracks = [props.videoTrack, props.audioTrack].filter((t): t is MediaStreamTrack => !!t);
  mediaEl.value.srcObject = tracks.length ? new MediaStream(tracks) : null;
  if (!tracks.length) return;
  mediaEl.value.play().catch(() => {
    document.addEventListener("pointerdown", retryPlayOnGesture, { once: true });
  });
};

onMounted(attach);
onBeforeUnmount(() => {
  document.removeEventListener("pointerdown", retryPlayOnGesture);
  disconnectAudio();
});
// flush: "post" - иначе это классическая ловушка Vue: по умолчанию watch выполняется ДО
// обновления DOM ("pre"). Когда audioTrack становится доступен раньше videoTrack (только
// микрофон, без камеры), <audio v-else-if> ещё не смонтирован в момент срабатывания
// колбэка - mediaEl.value всё ещё null (от предыдущего v-if), attach() тихо выходит по
// раннему return, и звук никогда не подключается. С "post" колбэк видит уже обновлённый
// DOM/ref. Именно поэтому раньше звук "появлялся" только когда добавлялось видео (камера/
// демонстрация) - тогда onMounted нового <video>-элемента срабатывал уже после монтирования
// и разово подхватывал оба трека сразу.
watch(() => [props.videoTrack, props.audioTrack], attach, { flush: "post" });
</script>

<template>
  <div
    style="container-type: size"
    class="group relative flex h-full w-full min-h-0 min-w-0 items-center justify-center overflow-hidden rounded-lg border bg-[var(--paper-3)]"
    :class="speaking ? 'border-[var(--accent)] shadow-[0_0_0_1px_var(--accent)]' : 'border-[var(--rule)]'"
    @contextmenu="onContextMenu"
  >
    <video
      v-if="videoTrack"
      ref="mediaEl"
      autoplay
      playsinline
      muted
      class="h-full w-full"
      :class="isScreen ? 'bg-black object-contain' : 'object-cover'"
    />
    <audio
      v-else-if="audioTrack"
      ref="mediaEl"
      autoplay
      muted
    />
    <UAvatar
      v-if="!videoTrack && !isScreen"
      :key="avatar || label"
      :src="avatar || undefined"
      :alt="label.replace(/ \((вы|гость)\)$/, '')"
      class="mb-[min(16px,12cqh)] size-[min(46cqmin,9rem)] text-[min(16cqmin,3rem)] font-semibold"
      :class="{ 'ring-2 ring-[var(--accent)] ring-offset-2 ring-offset-[var(--paper-3)]': speaking }"
    />

    <UPopover v-if="!isLocal && userId" v-model:open="isVolumeOpen" :content="{ side: 'bottom', align: 'start' }">
      <UButton
        size="xs"
        variant="solid"
        color="neutral"
        :icon="volumeIcon"
        aria-label="Громкость участника"
        class="absolute left-2 top-2"
      />
      <template #content>
        <div class="w-56 space-y-3 p-3">
          <div class="flex items-center justify-between text-xs text-[var(--ink-2)]">
            <span>Громкость: {{ label }}</span>
            <span>{{ volumePercent }}%</span>
          </div>
          <USlider
            :model-value="volumePercent"
            :min="0"
            :max="200"
            :step="5"
            @update:model-value="onVolumeInput"
          />
        </div>
      </template>
    </UPopover>

    <UButton
      v-if="canKick"
      size="xs"
      variant="solid"
      color="error"
      icon="i-lucide-user-x"
      aria-label="Удалить из конференции"
      class="absolute bottom-2 right-2 opacity-0 transition group-hover:opacity-100"
      @click="emit('kick')"
    />

    <div class="absolute bottom-2 left-2 rounded-md bg-[rgba(18,15,10,0.78)] px-2 py-0.5 text-[11px] font-medium text-[#f0e9dc]">
      {{ label }}
    </div>
    <UIcon
      v-if="!isScreen"
      :name="audioTrack ? 'i-lucide-mic' : 'i-lucide-mic-off'"
      class="absolute right-2 top-2 h-4 w-4"
      :class="audioTrack ? 'text-[#f0e9dc]/75' : 'text-[var(--err)]'"
    />
  </div>
</template>
