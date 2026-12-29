<script setup lang="ts">
import { uploadDefaultChatBackground, resetDefaultChatBackground } from "~/api/settings";
import { apiBase } from "~/api/apiBase";
import { useUserState } from "~/composables/userState";
import { JETBRAINS_MONO } from "~/composables/useCustomFonts";
import { MAX_PANEL_TRANSPARENCY } from "~/composables/usePanelTransparency";
import { FONT_SCALES, useFontScale } from "~/composables/fontScale";
import { ACCENTS, useAccent } from "~/composables/useAccent";
import { WALLPAPERS, useWallpaper } from "~/composables/useWallpaper";

const { radius, setRadius } = useCornerRadius();
const { transparency, setTransparency } = usePanelTransparency();
const { scale, setFontScale } = useFontScale();
const { fonts, selected: selectedFont, busy: fontBusy, error: fontError, addFont, selectFont, removeFont } = useCustomFonts();
const fontInput = ref<HTMLInputElement | null>(null);
const fontChoice = computed({
  get: () => selectedFont.value,
  set: (id: string) => { void selectFont(id); },
});
function pickFont(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = "";
  if (file) void addFont(file);
}
const { accent, setAccent } = useAccent();
const { wallpaper, background, selectWallpaper } = useWallpaper();

const { user, setUser } = useUserState();
const colorMode = useColorMode();
const isBusy = ref(false);
const errorMessage = ref<string | null>(null);
const fileInput = ref<HTMLInputElement | null>(null);

const previewSrc = computed(() => {
  const url = wallpaper.value === "custom" ? user.value?.defaultBackgroundUrl : null;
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
    selectWallpaper("custom");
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
    selectWallpaper("paper");
  } catch (e) {
    errorMessage.value = e instanceof Error ? e.message : "Не удалось сбросить фон";
  } finally {
    isBusy.value = false;
  }
};
</script>

<template>
  <div class="appearance">
    <section>
      <h3>Акцентный цвет</h3>
      <div class="choices" role="group" aria-label="Акцентный цвет">
        <button v-for="(palette, name) in ACCENTS" :key="name" type="button" class="choice"
                :aria-pressed="accent === name" @click="setAccent(name)">
          <span class="swatch" :style="{ backgroundColor: palette.light[0] }">
            <UIcon v-if="accent === name" name="i-lucide-check" class="size-3.5 text-white" />
          </span>
          <span>{{ palette.label }}</span>
        </button>
      </div>
    </section>
    <section>
      <div class="flex items-center justify-between gap-2">
        <h3><label for="corner-setting">Скругление углов</label></h3>
        <output for="corner-setting" class="text-sm tabular-nums text-[var(--ink-2)]">{{ radius }} px</output>
      </div>
      <div class="flex items-center gap-4">
        <span class="corner" aria-hidden="true" />
        <input id="corner-setting" class="min-w-0 flex-1 cursor-pointer" type="range" :style="{ '--progress': (radius / 16 * 100) + '%' }" min="0" max="16" step="1"
               :value="radius" :aria-valuetext="radius + ' пикселей'" @input="setRadius(($event.target as HTMLInputElement).valueAsNumber)">
        <span class="corner curved" aria-hidden="true" />
      </div>
    </section>
    <section>
      <div class="flex items-center justify-between gap-2">
        <h3><label for="transparency-setting">Прозрачность интерфейса</label></h3>
        <output for="transparency-setting" class="text-sm tabular-nums text-[var(--ink-2)]">{{ transparency }}%</output>
      </div>
      <input id="transparency-setting" class="w-full cursor-pointer" type="range"
             :style="{ '--progress': (transparency / MAX_PANEL_TRANSPARENCY * 100) + '%' }"
             min="0" :max="MAX_PANEL_TRANSPARENCY" step="1" :value="transparency"
             :aria-valuetext="transparency + '% прозрачности'"
             @input="setTransparency(($event.target as HTMLInputElement).valueAsNumber)">
      <p class="text-sm text-[var(--ink-2)]">Фон боковых панелей, шапки чата и поля ввода.</p>
    </section>
    <section>
      <div class="flex flex-wrap items-center justify-between gap-2">
        <h3>Фон для всех чатов</h3>
        <div class="flex flex-wrap items-center gap-2">
          <UButton v-if="previewSrc" color="neutral" size="sm" variant="ghost" label="Сбросить" :loading="isBusy" @click="handleReset" />
          <UButton color="neutral" size="sm" variant="ghost" icon="i-lucide-image-plus" label="Выбрать фото" :loading="isBusy" @click="fileInput?.click()" />
        </div>
      </div>
      <div class="sample preview" :data-preset="wallpaper" :style="{ backgroundImage: background }">
        <PulseWave v-if="wallpaper === 'pulse'" />
      </div>
      <div class="papers" role="group" aria-label="Обои чатов">
        <button v-for="(option, id) in WALLPAPERS" :key="id" type="button" class="paper"
                :aria-pressed="wallpaper === id" @click="selectWallpaper(id)">
          <span class="sample" :data-preset="id" :style="{ backgroundImage: option[colorMode.value === 'dark' ? 'dark' : 'light'] }">
            <PulseWave v-if="id === 'pulse'" still />
          </span>
          <span class="caption">{{ option.label }}</span>
        </button>
      </div>
      <input ref="fileInput" type="file" accept="image/png,image/jpeg,image/webp,image/gif" class="hidden" @change="onPicked">
      <p v-if="errorMessage" class="text-sm text-[var(--err)]">{{ errorMessage }}</p>
    </section>
    <section>
      <div class="flex flex-wrap items-center justify-between gap-2">
        <h3>Шрифт интерфейса</h3>
        <UButton label="Добавить шрифт" icon="i-lucide-upload" color="neutral" variant="soft" :loading="fontBusy" @click="fontInput?.click()" />
      </div>
      <input ref="fontInput" type="file" accept=".woff2,.woff,.ttf,.otf" class="hidden" @change="pickFont">
      <select class="w-full rounded-lg border border-[var(--rule)] bg-[var(--paper-3)] px-3 py-2 text-sm" aria-label="Шрифт интерфейса"
              v-model="fontChoice" :disabled="fontBusy">
        <option value="">Стандартный</option>
        <option :value="JETBRAINS_MONO">JetBrains Mono</option>
        <option v-for="font in fonts" :key="font.id" :value="font.id">{{ font.label }}</option>
      </select>
      <UButton v-if="fonts.some(font => font.id === selectedFont)" label="Удалить выбранный шрифт" color="neutral" variant="ghost" size="sm" :disabled="fontBusy"
               class="justify-self-start" @click="removeFont(selectedFont)" />
      <p class="text-sm text-[var(--ink-2)]">Шрифты хранятся в этом браузере. WOFF2, WOFF, TTF или OTF, до 5 МБ.</p>
      <p v-if="fontError" role="alert" class="text-sm text-[var(--err)]">{{ fontError }}</p>
    </section>
    <section>
      <h3>Размер шрифта</h3>
      <div class="choices" role="group" aria-label="Размер шрифта">
        <button v-for="option in FONT_SCALES" :key="option.key" type="button" class="choice justify-center"
                :aria-pressed="scale === option.key" @click="setFontScale(option.key)">{{ option.label }}</button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.appearance { margin:auto; max-width:36rem; padding:.25rem; container-type:inline-size; }
section { display:grid; gap:.75rem; grid-template-columns:minmax(0, 1fr); }
section + section { margin-top:1.2rem; padding-top:1.2rem; border-top:1px solid var(--rule); }
h3 { font-weight:600; color:var(--ink-1); font-size:.96rem; }
.choices, .papers { display:grid; gap:.5rem; grid-template-columns:repeat(2,minmax(0,1fr)); }
.choices button, .paper {
  cursor:pointer; font-size:.82rem; min-width:0; overflow-wrap:anywhere; color:var(--ink-2);
  border:1px solid var(--rule); border-radius:calc(var(--ui-radius) * 1.5);
}
.choice { display:flex; align-items:center; gap:.5rem; padding:.58rem .65rem; }
.swatch { display:grid; place-items:center; width:1.12rem; height:1.12rem; flex:none; border-radius:50%; }
button:hover { border-color:var(--rule-strong); color:var(--ink-1); }
button[aria-pressed="true"] { border-color:var(--accent); background:var(--accent-soft); color:var(--ink-1); }
.corner { width:1.1rem; height:1.1rem; border:1.5px solid var(--ink-2); }
.curved { border-radius:45%; }
input[type=range] {
  appearance:none; height:1.5rem; accent-color:var(--accent);
  background:linear-gradient(to right, var(--accent) var(--progress), var(--rule-strong) var(--progress)) center / 100% 4px no-repeat;
}
input[type=range]::-webkit-slider-thumb { appearance:none; width:1rem; height:1rem; background:var(--accent); border-radius:50%; }
input[type=range]::-moz-range-thumb { width:1rem; height:1rem; background:var(--accent); border:none; border-radius:50%; }
.papers { grid-template-columns:repeat(3,minmax(0,1fr)); }
.paper { overflow:hidden; }
.caption { display:block; font-size:.76rem; padding:.37rem .2rem; }
.sample { display:grid; grid-template-rows:minmax(0,1fr); place-items:center; height:3.3rem; background-size:cover; background-position:center; overflow:hidden; }
.preview { height:clamp(9rem,33cqw,13rem); border-radius:calc(var(--ui-radius) * 2); box-shadow:inset 0 0 0 1px var(--rule); }
.sample canvas, .sample::before { width:auto; height:100%; min-height:0; }
.sample[data-preset="liquid"]::before { content:""; aspect-ratio:1; }
.sample[data-preset="liquid"]::before { background:url('/wallpapers/liquid-wave.svg') center / contain no-repeat; }
@container (min-width: 35rem) { .choices { grid-template-columns:repeat(4,minmax(0,1fr)); } }
@container (max-width: 20rem) { .papers { grid-template-columns:repeat(2,minmax(0,1fr)); } }
@container (max-width: 16.8rem) { .choices { grid-template-columns:1fr; } }
</style>
