<script setup lang="ts">
import { uploadDefaultChatBackground, resetDefaultChatBackground } from "~/api/settings";
import { apiBase } from "~/api/apiBase";
import { useUserState } from "~/composables/userState";
import { FONT_SCALES, useFontScale } from "~/composables/fontScale";
import { ACCENTS, useAccent } from "~/composables/useAccent";
import { WALLPAPERS, useWallpaper } from "~/composables/useWallpaper";

const { scale, setFontScale } = useFontScale();
const { accent, setAccent } = useAccent();
const { wallpaper, background, selectWallpaper } = useWallpaper();

const { user, setUser } = useUserState();
const colorMode = useColorMode();
const isBusy = ref(false);
const errorMessage = ref<string | null>(null);
const fileInput = ref<HTMLInputElement | null>(null);

const previewSrc = computed(() => {
  const url = user.value?.defaultBackgroundUrl;
  if (url) return `${apiBase()}${url}`;
  return null;
});

const onPicked = async (event: Event) => {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = "";
  if (!file) return;

  isBusy.value = true;
  errorMessage.value = null;
  try {
    const result = await uploadDefaultChatBackground(file);
    if (user.value) setUser({ ...user.value, defaultBackgroundUrl: result.defaultBackgroundUrl });
  } catch (e) {
    errorMessage.value = e instanceof Error ? e.message : "Не удалось загрузить фон";
  } finally {
    isBusy.value = false;
  }
};

const handleReset = async () => {
  isBusy.value = true;
  errorMessage.value = null;
  try {
    const result = await resetDefaultChatBackground();
    if (user.value) setUser({ ...user.value, defaultBackgroundUrl: result.defaultBackgroundUrl });
  } catch (e) {
    errorMessage.value = e instanceof Error ? e.message : "Не удалось сбросить фон";
  } finally {
    isBusy.value = false;
  }
};
</script>

<template>
  <div class="flex w-full flex-col items-center gap-4 p-4">
    <div class="flex w-full max-w-md flex-col gap-3">
      <h3 class="text-base font-semibold text-[var(--ink-1)]">Акцентный цвет</h3>
      <div class="grid grid-cols-2 gap-2 sm:grid-cols-4" role="group" aria-label="Акцентный цвет">
        <button v-for="(palette, name) in ACCENTS" :key="name" type="button" class="flex items-center gap-2 rounded-xl border p-2 text-sm" :class="accent === name ? 'border-[var(--accent)] bg-[var(--accent-soft)]' : 'border-[var(--rule)]'" :aria-pressed="accent === name" @click="setAccent(name)">
          <span class="h-5 w-5 shrink-0 rounded-full" :style="{ backgroundColor: palette.light[0] }" />{{ palette.label }}
        </button>
      </div>
    </div>
    <h3 class="text-base font-semibold text-[var(--ink-1)]">
      Фон для всех чатов
    </h3>

    <div
      class="flex h-48 w-full max-w-md items-center justify-center overflow-hidden rounded-xl border border-[var(--rule)] bg-[var(--paper-2)] bg-cover bg-center"
      :style="{ backgroundImage: previewSrc ? `url(${previewSrc})` : background }"
    >
      <span v-if="!user?.defaultBackgroundUrl" class="text-sm text-[var(--ink-3)]">Стандартный фон темы</span>
    </div>
    <div class="grid w-full max-w-md grid-cols-2 gap-2 sm:grid-cols-4" role="group" aria-label="Обои чатов">
      <button v-for="(option, id) in WALLPAPERS" :key="id" type="button" class="overflow-hidden rounded-xl border text-left text-xs" :class="wallpaper === id ? 'border-[var(--accent)]' : 'border-[var(--rule)]'" :aria-pressed="wallpaper === id" @click="selectWallpaper(id)">
        <span class="block h-16 bg-cover bg-center" :style="{ backgroundImage: option[colorMode.value === 'dark' ? 'dark' : 'light'] }" />
        <span class="block px-2 py-2">{{ option.label }}</span>
      </button>
    </div>

    <input
      ref="fileInput"
      type="file"
      accept="image/png,image/jpeg,image/webp,image/gif"
      class="hidden"
      @change="onPicked"
    >

    <div class="flex items-center gap-2">
      <UButton color="primary" variant="subtle" label="Выбрать фото" :loading="isBusy" @click="fileInput?.click()" />
      <UButton v-if="previewSrc" color="neutral" variant="ghost" label="Сбросить" :loading="isBusy" @click="handleReset" />
    </div>

    <p class="max-w-md text-center text-sm text-[var(--ink-2)]">
      Этот фон появится во всех чатах, где вы не выбрали свой. Если поставить фон в конкретном чате, он будет только там.
    </p>

    <p v-if="errorMessage" class="text-sm text-[var(--err)]">
      {{ errorMessage }}
    </p>

    <div class="mt-4 flex w-full max-w-md flex-col items-center gap-3 border-t border-[var(--rule)] pt-4">
      <h3 class="text-base font-semibold text-[var(--ink-1)]">
        Размер шрифта
      </h3>

      <div class="flex flex-wrap justify-center gap-2">
        <UButton
          v-for="option in FONT_SCALES"
          :key="option.key"
          size="sm"
          :color="scale === option.key ? 'primary' : 'neutral'"
          :variant="scale === option.key ? 'solid' : 'outline'"
          :label="option.label"
          @click="setFontScale(option.key)"
        />
      </div>

      <p class="text-center text-sm text-[var(--ink-2)]">
        Так будет выглядеть текст сообщений и списка чатов.
      </p>
    </div>
  </div>
</template>
