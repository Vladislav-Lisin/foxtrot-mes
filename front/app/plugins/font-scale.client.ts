import { useFontScale } from "~/composables/fontScale";

export default defineNuxtPlugin(() => {
  useFontScale().loadFontScale();
});
