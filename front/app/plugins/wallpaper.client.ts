import { WALLPAPERS, type WallpaperName, useWallpaper } from "~/composables/useWallpaper";

export default defineNuxtPlugin(() => {
  const { selectWallpaper } = useWallpaper();
  try {
    const stored = localStorage.getItem("foxtrot-wallpaper");
    if (!stored) return;
    if (stored === "custom" || Object.hasOwn(WALLPAPERS, stored)) selectWallpaper(stored as WallpaperName);
    else selectWallpaper("paper");
  } catch {}
});
