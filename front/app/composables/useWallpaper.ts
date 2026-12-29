export const WALLPAPERS = {
  paper: { label: "Бумага", light: 'url("/wallpapers/app-light.jpg")', dark: 'url("/wallpapers/app-dark.jpg")' },
  pulse: { label: "Пульс", light: "radial-gradient(ellipse at 60% 52%, #faf6ff, #ebe4fc 72%, #e1dcf5)", dark: "radial-gradient(ellipse at 60% 52%, #0e0523, #040212 66%, #02010a)" },
  liquid: { label: "Жидкая волна", light: "radial-gradient(ellipse at 65% 50%, #eae5fa, #faf9fc 100%)", dark: "radial-gradient(ellipse at 65% 50%, #100e1d, #05050a 100%)" },
  topographyDark: { label: "Тёмный рельеф", light: 'url("/wallpapers/topography-dark.png")', dark: 'url("/wallpapers/topography-dark.png")' },
  topographyForest: { label: "Лесной рельеф", light: 'url("/wallpapers/topography-forest.png")', dark: 'url("/wallpapers/topography-forest.png")' },
  topographyLight: { label: "Светлый рельеф", light: 'url("/wallpapers/topography-light.webp")', dark: 'url("/wallpapers/topography-light.webp")' },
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
    return (WALLPAPERS[preset] ?? WALLPAPERS.paper)[colorMode.value === "dark" ? "dark" : "light"];
  });
  function selectWallpaper(value: WallpaperName) {
    wallpaper.value = value;
    if (import.meta.client) { try { localStorage.setItem("foxtrot-wallpaper", value); } catch {} }
  }
  return { wallpaper, background, selectWallpaper };
}
