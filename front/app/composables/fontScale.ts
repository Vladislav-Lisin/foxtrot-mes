// Размер шрифта всего приложения. Все размеры интерфейса заданы в rem, поэтому достаточно
// поменять базовый размер корня (html) - остальное масштабируется само.
export const FONT_SCALES = [
  { key: "small", label: "Мелкий", percent: 87.5 },
  { key: "medium", label: "Обычный", percent: 106.25 },
  { key: "large", label: "Крупный", percent: 112.5 },
  { key: "xlarge", label: "Очень крупный", percent: 125 },
] as const;

export type FontScaleKey = (typeof FONT_SCALES)[number]["key"];

const STORAGE_KEY = "ui_font_scale";
const DEFAULT_KEY: FontScaleKey = "medium";

const isFontScaleKey = (value: unknown): value is FontScaleKey =>
  FONT_SCALES.some(option => option.key === value);

const applyFontScale = (key: FontScaleKey) => {
  if (!import.meta.client) return;
  const option = FONT_SCALES.find(item => item.key === key) ?? FONT_SCALES[1]!;
  document.documentElement.style.fontSize = `${option.percent}%`;
};

export const useFontScale = () => {
  const scale = useState<FontScaleKey>("font_scale", () => DEFAULT_KEY);

  // Настройка хранится в браузере этого устройства. Если localStorage недоступен (приватный
  // режим, запрет хранилища) - просто работаем с обычным размером, без ошибок.
  const loadFontScale = () => {
    let stored: unknown = null;
    try {
      stored = localStorage.getItem(STORAGE_KEY);
    } catch {
      stored = null;
    }
    scale.value = isFontScaleKey(stored) ? stored : DEFAULT_KEY;
    applyFontScale(scale.value);
  };

  const setFontScale = (key: FontScaleKey) => {
    scale.value = key;
    try {
      localStorage.setItem(STORAGE_KEY, key);
    } catch {
      // сохранить не получилось - размер всё равно применим на этот сеанс
    }
    applyFontScale(key);
  };

  return { scale, loadFontScale, setFontScale };
};
