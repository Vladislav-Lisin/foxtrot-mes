// Звук участников звонка: громкость каждого отдельно (0-200%) и "наушники" - выключить весь
// входящий звук разом. Удалённый звук идёт через Web Audio (GainNode на участника), а не через
// громкость <audio>: там максимум 100%, а нам нужно и "громче".

// Общий AudioContext на страницу: браузеры ограничивают число контекстов, и все тайлы
// звонка живут в одном месте.
let sharedContext: AudioContext | null = null;

export const getCallAudioContext = (): AudioContext | null => {
  if (!import.meta.client) return null;
  if (!sharedContext) {
    const Ctor = window.AudioContext ?? (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    sharedContext = new Ctor();
  }
  return sharedContext;
};

export const useCallAudio = () => {
  // Проценты: 100 - обычная громкость, 0 - выключен, 200 - максимум
  const volumes = useState<Record<string, number>>("call_volumes", () => ({}));
  const deafened = useState<boolean>("call_deafened", () => false);

  const volumeOf = (userId: string | undefined) => (userId ? volumes.value[userId] ?? 100 : 100);

  const setVolume = (userId: string, percent: number) => {
    volumes.value = { ...volumes.value, [userId]: percent };
  };

  const toggleDeafen = () => {
    deafened.value = !deafened.value;
  };

  return { volumes, volumeOf, setVolume, deafened, toggleDeafen };
};
