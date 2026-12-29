<script setup lang="ts">
import type { ChatPreviewUI } from "~/composables/useChats";
import ChatMediaTabs from "./ChatMediaTabs.vue";

const props = defineProps<{
  profile: Pick<ChatPreviewUI, "username" | "avatar" | "userTag" | "partnerOnline" | "partnerStatusText" | "partnerBio"> | null
  chatId?: string | null
  loading?: boolean
  error?: string
  ownProfile?: boolean
  callDisabled?: boolean
}>();

const open = defineModel<boolean>("open", { required: true });
const emit = defineEmits<{ message: []; call: []; search: [] }>();
const avatarOpen = ref(false);
const avatar = computed(() => props.profile?.avatar || "/ava.jpg");

watch(open, (value) => {
  if (!value) avatarOpen.value = false;
});
</script>

<template>
  <UModal
    v-model:open="open"
    title="Профиль"
    :ui="{ content: 'w-[min(92vw,460px)] max-h-[min(800px,90dvh)] overflow-hidden rounded-2xl border border-[var(--rule)] bg-[var(--paper-1)] sm:max-w-[460px]' }"
  >
    <template #content>
      <div class="relative overflow-y-auto p-6">
        <UButton class="absolute right-3 top-3" icon="i-lucide-x" color="neutral" variant="ghost" aria-label="Закрыть профиль" @click="open = false" />
        <p v-if="loading" role="status" class="pr-10 text-sm text-[var(--ink-2)]">Загрузка профиля…</p>
        <p v-else-if="error" role="alert" class="pr-10 text-sm text-[var(--err)]">{{ error }}</p>
        <template v-else-if="profile">
          <div class="flex flex-col items-center gap-2">
            <button type="button" class="rounded-full" aria-label="Открыть аватарку на весь экран" @click="avatarOpen = true">
              <img :src="avatar" class="size-[124px] rounded-full object-cover" :alt="profile.username">
            </button>
            <div class="max-w-full break-words text-center">
              <div class="text-xl font-semibold">{{ profile.username }}</div>
              <div v-if="profile.partnerOnline != null" class="mt-1 flex items-center justify-center gap-2 text-sm" :class="profile.partnerOnline ? 'text-[var(--accent)]' : 'text-[var(--ink-2)]'">
                <span class="size-2.5 rounded-full" :class="profile.partnerOnline ? 'bg-[var(--accent)]' : 'bg-[var(--ink-3)]'" />
                {{ profile.partnerOnline ? 'в сети' : 'не в сети' }}
              </div>
            </div>
          </div>

          <div class="mt-5 grid grid-cols-3 gap-2">
            <button type="button" class="profile-action" :title="ownProfile ? 'Открыть Избранное' : undefined" @click="emit('message')">
              <UIcon name="i-lucide-message-square" class="size-[18px]" />
              <span>Написать</span>
            </button>
            <button type="button" class="profile-action" :disabled="(!ownProfile && !chatId) || callDisabled"
                    :title="ownProfile ? 'Начать конференцию' : undefined" @click="emit('call')">
              <UIcon name="i-lucide-phone" class="size-[18px]" />
              <span>Позвонить</span>
            </button>
            <button type="button" class="profile-action" :disabled="!ownProfile && !chatId"
                    :title="ownProfile ? 'Поиск в Избранном' : undefined" @click="emit('search')">
              <UIcon name="i-lucide-search" class="size-[18px]" />
              <span>Поиск</span>
            </button>
          </div>

          <div class="mt-5 space-y-4 text-sm">
            <div v-if="profile.partnerStatusText">
              <p class="whitespace-pre-wrap break-words">{{ profile.partnerStatusText }}</p>
              <p class="mt-1 text-xs text-[var(--ink-3)]">Статус</p>
            </div>
            <div>
              <p class="whitespace-pre-wrap break-words" :class="!profile.partnerBio && 'text-[var(--ink-3)]'">{{ profile.partnerBio || 'Пока ничего не написано' }}</p>
              <p class="mt-1 text-xs text-[var(--ink-3)]">О себе</p>
            </div>
            <div v-if="profile.userTag">
              <p class="break-words">@{{ profile.userTag.replace(/^@/, '') }}</p>
              <p class="mt-1 text-xs text-[var(--ink-3)]">Имя пользователя</p>
            </div>
          </div>

          <ChatMediaTabs v-if="chatId" :key="chatId" :chat-id="chatId" profile class="mt-6" />

          <UModal v-model:open="avatarOpen" title="Аватар" :ui="{ content: 'max-w-[min(92vw,64rem)]' }">
            <template #body>
              <img :src="avatar" class="mx-auto max-h-[75dvh] w-auto rounded-lg object-contain" :alt="profile.username">
            </template>
          </UModal>
        </template>
      </div>
    </template>
  </UModal>
</template>

<style scoped>
.profile-action {
  display: flex;
  min-height: 58px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  border-radius: calc(var(--ui-radius) * 1.25);
  background: var(--paper-4);
  color: var(--ink-1);
  font-size: 11.5px;
}
.profile-action:hover:not(:disabled) { background: var(--accent-soft); }
.profile-action:disabled { opacity: .45; cursor: not-allowed; }
</style>
