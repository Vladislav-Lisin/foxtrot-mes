<script setup lang="ts">
import ProfileSettings from "./ProfileSettings.vue";
import SupportPanel from "./SupportPanel.vue";
import ChatSettings from "./ChatSettings.vue";
import PrivacySettings from "./PrivacySettings.vue";

const activeSettings = ref('account');
const emit = defineEmits(["close"]);
</script>

<template>
  <div class="flex justify-end p-2 shrink-0">
    <UButton
      class="rounded-full"
      icon="i-lucide-x"
      size="md"
      color="primary"
      variant="soft"
      @click="emit('close')"
    />
  </div>
  <div class="flex min-h-0 flex-col md:flex-row flex-1 overflow-hidden">
    <UCard class="shrink-0 rounded-none border-0 bg-transparent md:flex-[0_0_22%] md:min-w-[15rem] md:max-w-[20rem]">
      <UFieldGroup class="flex flex-col gap-1">
        <UButton
          icon="i-lucide-user-pen"
          class="justify-start text-sm"
          :class="activeSettings === 'account' ? '!bg-[var(--accent-soft)] !text-[var(--ink-1)] shadow-[inset_2px_0_0_var(--accent)]' : ''"
          label="Профиль"
          color="neutral"
          variant="ghost"
          @click="activeSettings = 'account'"
        />
        <UButton
          icon="i-lucide-message-square"
          class="justify-start text-sm"
          :class="activeSettings === 'chats' ? '!bg-[var(--accent-soft)] !text-[var(--ink-1)] shadow-[inset_2px_0_0_var(--accent)]' : ''"
          label="Чаты"
          color="neutral"
          variant="ghost"
          @click="activeSettings = 'chats'"
        />
        <UButton
          icon="i-lucide-shield"
          class="justify-start text-sm"
          :class="activeSettings === 'privacy' ? '!bg-[var(--accent-soft)] !text-[var(--ink-1)] shadow-[inset_2px_0_0_var(--accent)]' : ''"
          label="Приватность"
          color="neutral"
          variant="ghost"
          @click="activeSettings = 'privacy'"
        />
        <UButton
          icon="i-lucide-mail-question-mark"
          class="justify-start text-sm"
          :class="activeSettings === 'support' ? '!bg-[var(--accent-soft)] !text-[var(--ink-1)] shadow-[inset_2px_0_0_var(--accent)]' : ''"
          label="Поддержка"
          color="neutral"
          variant="ghost"
          @click="activeSettings = 'support'"
        />
      </UFieldGroup>
    </UCard>
    <UCard class="min-h-0 flex-1 overflow-y-auto overflow-x-hidden rounded-none border-0 bg-transparent">
      <ProfileSettings v-if="activeSettings === 'account'" />
      <ChatSettings v-else-if="activeSettings === 'chats'" />
      <PrivacySettings v-else-if="activeSettings === 'privacy'" />
      <SupportPanel v-else-if="activeSettings === 'support'" />
    </UCard>
  </div>
</template>
