import { ACCENTS, type AccentName, useAccent } from "~/composables/useAccent";

export default defineNuxtPlugin(() => {
  const { accent, colorMode, apply, setAccent } = useAccent();
  try {
    const stored = localStorage.getItem("foxtrot-accent");
    if (stored && Object.hasOwn(ACCENTS, stored)) setAccent(stored as AccentName);
  } catch {}
  watch([accent, () => colorMode.value], apply, { immediate: true });
});
