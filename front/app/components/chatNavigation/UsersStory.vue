<script setup lang="ts">
import type { PropType } from "vue";
import { formatChatListTime } from "~/utils/chatTime";

const props = defineProps({
  avatar: String,
  username: String,
  tag: String,
  lastMessage: String,
  lastMessageAuthor: String,
  lastStatus: String,
  lastMessageSenderId: String,
  unreadCount: { type: Number, default: 0 },
  muted: { type: Boolean, default: false },
  lastMessageAt: String,
  // null - собеседники заблокировали друг друга, статус скрыт (см. ChatPreviewDTO на бэке) -
  // тогда кружок не рисуем вообще, а не красим его в какой-то один цвет наугад.
  online: { type: [Boolean, null] as PropType<boolean | null>, default: null },
  // "Избранное" - показываем закладку вместо аватарки
  saved: { type: Boolean, default: false },
  // Групповой чат - значок группы вместо аватарки
  group: { type: Boolean, default: false },
  // Закреплённый у текущего пользователя чат - значок булавки у названия
  pinned: { type: Boolean, default: false },
  statusText: { type: [String, null] as PropType<string | null>, default: null },
  // Открытый сейчас чат
  active: { type: Boolean, default: false },
});

const emit = defineEmits(["select"])

const { user } = useUserState();

const normalizeId = (raw: unknown) =>
  typeof raw === "string" ? raw.trim().toLowerCase().replace(/-/g, "") : "";

// Последнее сообщение своё - показываем "Вы: ..." и статус доставки. Чужое - просто текст
// плюс бейдж "непрочитано", если ещё не открывали чат (см. markChatRead в useChats.ts).
const isMine = computed(() =>
  !!props.lastMessageSenderId
  && !!user.value?.id
  && normalizeId(props.lastMessageSenderId) === normalizeId(user.value.id)
);

const hasUnread = computed(() => props.unreadCount > 0);
const initials = computed(() => (props.username || "?").trim().split(/\s+/).slice(0, 2).map(part => part.charAt(0)).join("").toUpperCase());
const avatarColor = computed(() => {
  const colors = ["#0da768", "#3078dd", "#b447a4", "#7da51d", "#09a998", "#d84b2a"];
  const hash = Array.from(props.username || "").reduce((sum, char) => sum + char.charCodeAt(0), 0);
  return colors[hash % colors.length];
});
</script>

<template>
  <div
    class="flex min-h-[70px] cursor-pointer items-center gap-3 rounded-xl border border-transparent px-2.5 py-2 transition-colors"
    :class="active
      ? 'ft-chat-item-active border-[var(--accent)]'
      : 'border-transparent hover:bg-[var(--paper-4)]/60'"
    @click="emit('select')"
  >
    <div class="relative h-12 w-12 shrink-0">
      <div v-if="saved" class="flex h-12 w-12 items-center justify-center rounded-full bg-[#9072e5]">
        <UIcon name="i-lucide-bookmark" class="h-5 w-5 text-white" />
      </div>
      <div v-else-if="!avatar" class="flex h-12 w-12 items-center justify-center rounded-full font-semibold text-white" :style="{ backgroundColor: avatarColor }">
        {{ initials }}
      </div>
      <img v-else :src="avatar" class="h-12 w-12 rounded-full object-cover" alt="">
      <span
        v-if="online !== null"
        class="absolute -bottom-px -right-px h-2.5 w-2.5 rounded-full border-2 border-[var(--paper-1)]"
        :class="online ? 'bg-[var(--accent)]' : 'bg-[var(--ink-3)]'"
        :title="online ? 'в сети' : 'не в сети'"
      />
    </div>
    <div class="flex min-w-0 flex-1 flex-col">
      <span class="flex items-center justify-between gap-2">
        <span class="flex min-w-0 items-center gap-1.5">
          <span
            class="ft-chat-name truncate text-[16px] text-[var(--chat-strong)]"
            :class="hasUnread ? 'font-bold' : 'font-medium'"
          >{{ username }}</span>
          <UIcon v-if="muted" name="i-lucide-bell-off" class="h-3 w-3 shrink-0 opacity-65" aria-label="Звук выключен" />
          <UIcon v-if="pinned" name="i-lucide-pin" class="ft-chat-pin h-3 w-3 shrink-0 text-[var(--chat-strong)]" />
        </span>
        <span class="ft-chat-time shrink-0 text-[11px] tabular-nums text-[var(--chat-strong)]">
          {{ lastMessageAt ? formatChatListTime(lastMessageAt) : '' }}
        </span>
      </span>
      <div v-if="statusText" class="ft-chat-status truncate text-[11.5px] italic text-[var(--chat-strong)]">
        {{ statusText }}
      </div>
      <div class="flex min-w-0 items-center gap-1.5">
        <span
          class="ft-chat-preview truncate text-[15px] text-[var(--chat-preview)]"
          :class="hasUnread ? 'font-medium text-[var(--chat-strong)]' : 'text-[var(--chat-preview)]'"
        >
          <span v-if="lastMessageAuthor" class="ft-chat-author">{{ lastMessageAuthor }}:</span>
          {{ lastMessage }}
        </span>
        <span
          v-if="lastStatus && isMine"
          class="shrink-0 text-[var(--chat-preview)]"
          :title="lastStatus"
          :aria-label="`Статус: ${lastStatus}`"
        >
          <UIcon
            :name="lastStatus === 'READ' ? 'i-lucide-check-check' : 'i-lucide-check'"
            class="h-3.5 w-3.5"
            :class="lastStatus === 'READ' ? 'text-[var(--chat-preview)]' : 'text-[var(--chat-preview)]'"
          />
        </span>
        <span v-if="hasUnread" class="ft-chat-badge ml-auto shrink-0 rounded-full px-1.5 py-px text-[11px] font-semibold leading-4" :class="muted ? 'badge-muted' : 'bg-[var(--accent)] text-[var(--on-accent)]'">
          {{ unreadCount > 9 ? "9+" : unreadCount }}
        </span>
      </div>
    </div>
  </div>
</template>
