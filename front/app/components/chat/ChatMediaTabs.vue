<script setup lang="ts">
import { privateHistory } from "~/api/privateMessages";
const { user } = useUserState();
import { mediaUrl } from "~/api/apiBase";
import { decodeMessageContent } from "~/composables/useChats";
import MediaViewer from "./MediaViewer.vue";
import type { AttachmentType } from "~/types/chat";

const props = withDefaults(defineProps<{
  chatId: string
  // Для группы: первая вкладка "Участники" (содержимое передаётся в слоте members)
  withMembers?: boolean
  profile?: boolean
}>(), { withMembers: false, profile: false });

type Tab = "MEMBERS" | "IMAGE" | "VIDEO" | "LINKS";
type MediaEntry = { id: string, url: string, type: AttachmentType, createdAt: string };
type LinkEntry = { id: string, url: string, createdAt: string };

const PAGE_SIZE = 30;
// Только http/https - остальное в тексте не превращаем в ссылку
const LINK_PATTERN = /https?:\/\/[^\s<>"']+/gi;

const tabs = computed(() => [
  ...(props.withMembers ? [{ label: "Участники", value: "MEMBERS" }] : []),
  { label: "Фото", value: "IMAGE" },
  { label: "Видео", value: "VIDEO" },
  { label: "Ссылки", value: "LINKS" },
]);

const tab = ref<Tab>(props.withMembers ? "MEMBERS" : "IMAGE");
const mediaItems = ref<MediaEntry[]>([]);
const linkItems = ref<LinkEntry[]>([]);
const page = ref(0);
const isLast = ref(true);
const isLoading = ref(false);
const viewing = ref<{ url: string, type: AttachmentType } | null>(null);
// Сбрасываем устаревшие ответы, если пользователь успел переключить вкладку или чат
let requestSeq = 0;

const formatDate = (v: string) => {
  const d = new Date(v);
  if (Number.isNaN(d.getTime())) return "";
  return d.toLocaleString("ru-RU", { day: "2-digit", month: "2-digit", year: "numeric", hour: "2-digit", minute: "2-digit", hour12: false });
};

const load = async (reset: boolean) => {
  if (tab.value === "MEMBERS") return;
  const seq = ++requestSeq;
  const nextPage = reset ? 0 : page.value + 1;
  isLoading.value = true;

  try {
    if (!user.value?.id) return;
    const response = await privateHistory(user.value.id, props.chatId, nextPage, PAGE_SIZE);
    if (tab.value === "LINKS") {
      const entries = response.history.content.flatMap(msg =>
        (decodeMessageContent(msg.content).match(LINK_PATTERN) ?? []).map((url, i) => ({
          id: `${msg.id}-${i}`,
          url,
          createdAt: msg.createdAt,
        }))
      );
      if (seq !== requestSeq) return;
      linkItems.value = reset ? entries : [...linkItems.value, ...entries];
      isLast.value = response.history.last;
    } else {

      const entries = response.history.content
        .filter(msg => !!msg.attachmentUrl && msg.attachmentType === tab.value)
        .map(msg => ({
          id: msg.id,
          url: msg.attachmentUrl as string,
          type: tab.value as AttachmentType,
          createdAt: msg.createdAt,
        }));
      if (seq !== requestSeq) return;
      mediaItems.value = reset ? entries : [...mediaItems.value, ...entries];
      isLast.value = response.history.last;
    }
    page.value = nextPage;
  } catch (error) {
    if (seq !== requestSeq) return;
    console.error("Failed to load chat media:", error);
  } finally {
    if (seq === requestSeq) isLoading.value = false;
  }
};

watch(
  [tab, () => props.chatId],
  () => {
    mediaItems.value = [];
    linkItems.value = [];
    void load(true);
  },
  { immediate: true }
);
</script>

<template>
  <div class="flex h-full min-h-0 w-full flex-col">
    <div v-if="profile" role="tablist" aria-label="Медиа чата" class="flex shrink-0 gap-5 border-b border-[var(--rule)]">
      <button v-for="item in tabs" :key="item.value" type="button" role="tab" :aria-selected="tab === item.value" class="border-b-2 px-0 pb-2 text-sm transition-colors" :class="tab === item.value ? 'border-[var(--accent)] font-semibold text-[var(--ink-1)]' : 'border-transparent text-[var(--ink-2)] hover:text-[var(--ink-1)]'" @click="tab = item.value as Tab">{{ item.label }}</button>
    </div>
    <UTabs v-else v-model="tab" :items="tabs" :content="false" color="primary" class="w-full shrink-0" />

    <div v-if="tab === 'MEMBERS'" class="mt-3 min-h-0 flex-1 overflow-y-auto">
      <slot name="members" />
    </div>
    <div v-else class="mt-3 min-h-0 flex-1 overflow-y-auto">
      <template v-if="tab !== 'LINKS'">
        <div v-if="mediaItems.length" class="grid grid-cols-3 gap-1">
          <button
            v-for="item in mediaItems"
            :key="item.id"
            type="button"
            class="relative aspect-square overflow-hidden rounded-md bg-black/40"
            :aria-label="item.type === 'IMAGE' ? 'Открыть фото' : 'Открыть видео'"
            @click="viewing = { url: item.url, type: item.type }"
          >
            <img
              v-if="item.type === 'IMAGE'"
              :src="mediaUrl(item.url) ?? ''"
              loading="lazy"
              class="h-full w-full object-cover"
              alt=""
            >
            <video
              v-else
              :src="mediaUrl(item.url) ?? ''"
              preload="metadata"
              muted
              class="h-full w-full object-cover"
            />
            <span
              v-if="item.type === 'VIDEO'"
              class="absolute bottom-1 right-1 rounded bg-black/60 px-1 text-[10px] text-white"
            >Видео</span>
          </button>
        </div>
        <div v-else-if="!isLoading" class="py-6 text-center text-sm text-[var(--ink-3)]">
          {{ tab === 'IMAGE' ? 'Фото в этом чате пока нет' : 'Видео в этом чате пока нет' }}
        </div>
      </template>

      <template v-else>
        <ul v-if="linkItems.length" class="space-y-2">
          <li
            v-for="link in linkItems"
            :key="link.id"
            class="rounded-lg border border-[var(--rule)] px-3 py-2"
          >
            <a
              :href="link.url"
              target="_blank"
              rel="noopener noreferrer"
              class="block truncate text-sm text-[var(--accent)] hover:underline"
            >{{ link.url }}</a>
            <div class="text-[11px] text-[var(--ink-3)]">
              {{ formatDate(link.createdAt) }}
            </div>
          </li>
        </ul>
        <div v-else-if="!isLoading" class="py-6 text-center text-sm text-[var(--ink-3)]">
          Ссылок в этом чате пока нет
        </div>
      </template>

      <div v-if="!isLast" class="mt-3 text-center">
        <UButton
          color="neutral"
          variant="soft"
          label="Загрузить ещё"
          :loading="isLoading"
          @click="load(false)"
        />
      </div>
    </div>

    <MediaViewer :item="viewing" @close="viewing = null" />
  </div>
</template>
