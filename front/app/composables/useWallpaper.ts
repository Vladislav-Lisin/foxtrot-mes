export const WALLPAPERS = {
  paper: { label: "Бумага", light: 'url("/wallpapers/app-light.jpg")', dark: 'url("/wallpapers/app-dark.jpg")' },
  wave: { label: "Живая волна", light: "radial-gradient(ellipse at 65% 50%, #ddd7ff, #f8f7fc 75%)", dark: "radial-gradient(ellipse at 65% 50%, #161735, #090c19 100%)" },
  pulse: { label: "Пульс", light: "radial-gradient(ellipse at 60% 52%, #faf6ff, #ebe4fc 72%, #e1dcf5)", dark: "radial-gradient(ellipse at 60% 52%, #0e0523, #040212 66%, #02010a)" },
  liquid: { label: "Жидкая волна", light: "radial-gradient(ellipse at 65% 50%, #eae5fa, #faf9fc 100%)", dark: "radial-gradient(ellipse at 65% 50%, #100e1d, #05050a 100%)" },
  indigo: { label: "Индиго", light: "linear-gradient(135deg, #f2f2ff, #e4e5ff, #eef6ff)", dark: "linear-gradient(135deg, #16152b, #1d1a3a, #121826)" },
  sage: { label: "Шалфей", light: "linear-gradient(135deg, #eef6f0, #e1ede4, #f6f4ea)", dark: "linear-gradient(135deg, #141d17, #1a2620, #121815)" },
  sand: { label: "Песок", light: "linear-gradient(135deg, #f8f2e7, #efe6d6, #f6f3ec)", dark: "linear-gradient(135deg, #221d15, #2a2318, #191612)" },
  sky: { label: "Небо", light: "linear-gradient(135deg, #ebf3fb, #dcebf8, #eef6ff)", dark: "linear-gradient(135deg, #111b27, #16283a, #0e151f)" },
  rose: { label: "Роза", light: "linear-gradient(135deg, #f9eef4, #f1e0ea, #f7f1f4)", dark: "linear-gradient(135deg, #241820, #2c1c28, #1a1319)" },
} as const;
import { mediaUrl } from "~/api/apiBase";
export type WallpaperName = keyof typeof WALLPAPERS | "custom";
export function useWallpaper() {
  const wallpaper = useState<WallpaperName>("wallpaper", () => "paper");
  const colorMode = useColorMode();
  const { user } = useUserState();
  const background = computed(() => {
    if (wallpaper.value === "custom" && user.value?.defaultBackgroundUrl) return `url("${mediaUrl(user.value.defaultBackgroundUrl)}")`;
    const preset = wallpaper.value === "custom" ? "paper" : wallpaper.value;
    return WALLPAPERS[preset][colorMode.value === "dark" ? "dark" : "light"];
  });
  function selectWallpaper(value: WallpaperName) {
    wallpaper.value = value;
    if (import.meta.client) { try { localStorage.setItem("foxtrot-wallpaper", value); } catch {} }
  }
  return { wallpaper, background, selectWallpaper };
}
