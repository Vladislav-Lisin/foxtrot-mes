<script setup lang="ts">
import { getPrivacySettings, updatePrivacySettings, type GroupInvitePolicy } from "~/api/settings";

import { apiBase, mediaUrl } from "~/api/apiBase";
import { secureFetch } from "~/api/auth";
import type { UserResponse } from "~/types/chat";

const account = ref<{ hidden: boolean; blocked: UserResponse[] } | null>(null);
async function privacyRequest(path: string, method = "GET", body?: string) {
  const response = await secureFetch(`${apiBase()}/settings/privacy/${path}`, { method, body });
  if (!response.ok) throw new Error("Не удалось обновить настройки приватности");
  return response;
}
async function changeAccount(path: string, method: string, body?: string) {
  isSaving.value = true;
  errorMessage.value = null;
  try {
    await privacyRequest(path, method, body);
    account.value = await (await privacyRequest("account")).json();
    await useChats().refreshPresence();
  } catch (e) {
    errorMessage.value = e instanceof Error ? e.message : "Ошибка сохранения";
  } finally { isSaving.value = false; }
}

const policy = ref<GroupInvitePolicy>("EVERYONE");
const isLoading = ref(true);
const isSaving = ref(false);
const errorMessage = ref<string | null>(null);

const options: { key: GroupInvitePolicy, label: string }[] = [
  { key: "NOBODY", label: "Никто" },
  { key: "EVERYONE", label: "Все" },
];

onMounted(async () => {
  try {
    account.value = await (await privacyRequest("account")).json();
    policy.value = (await getPrivacySettings()).groupInvitePolicy;
  } catch (e) {
    errorMessage.value = e instanceof Error ? e.message : "Не удалось загрузить настройки";
  } finally {
    isLoading.value = false;
  }
});

const choose = async (value: GroupInvitePolicy) => {
  if (value === policy.value) return;
  isSaving.value = true;
  errorMessage.value = null;
  try {
    policy.value = (await updatePrivacySettings(value)).groupInvitePolicy;
  } catch (e) {
    errorMessage.value = e instanceof Error ? e.message : "Не удалось сохранить настройку";
  } finally {
    isSaving.value = false;
  }
};
</script>

<template>
  <div class="flex w-full flex-col items-center gap-4 p-4">
    <section v-if="account" class="flex w-full flex-col gap-3">
      <div class="flex items-center justify-between gap-3">
        <h3 class="font-semibold">Скрытый аккаунт</h3>
        <USwitch :model-value="account.hidden" :disabled="isSaving" aria-label="Скрытый аккаунт"
          @update:model-value="hidden => changeAccount('hidden', 'PUT', JSON.stringify({ hidden }))" />
      </div>
      <p class="text-sm text-[var(--ink-2)]">При пересылке ваших сообщений имя останется видимым, а ссылка на профиль исчезнет.</p>
      <h3 class="font-semibold">Заблокированные пользователи</h3>
      <p v-if="!account.blocked.length" class="text-sm text-[var(--ink-2)]">Список пуст</p>
      <div v-for="person in account.blocked" :key="person.id" class="flex items-center gap-3">
        <UAvatar :src="mediaUrl(person.avatarUrl) ?? undefined" :alt="person.username" />
        <span class="min-w-0 flex-1 truncate">{{ person.username }} · @{{ person.tag }}</span>
        <UButton size="sm" variant="soft" :disabled="isSaving" @click="changeAccount('blocked/' + person.id, 'DELETE')">Разблокировать</UButton>
      </div>
    </section>
    <AccountSettingsTwoFactor />
    <AccountSettingsPrivateKeys />
    <h3 class="text-base font-semibold text-[var(--ink-1)]">
      Кто может добавлять меня в группы
    </h3>

    <div class="flex gap-2">
      <UButton
        v-for="option in options"
        :key="option.key"
        size="sm"
        :color="policy === option.key ? 'primary' : 'neutral'"
        :variant="policy === option.key ? 'solid' : 'outline'"
        :label="option.label"
        :disabled="isLoading || isSaving"
        @click="choose(option.key)"
      />
    </div>

    <p class="max-w-md text-center text-sm text-[var(--ink-2)]">
      «Никто» - добавить вас по тегу нельзя. Вступить в группу самостоятельно по ссылке-приглашению при этом по-прежнему можно.
    </p>

    <p v-if="errorMessage" class="text-sm text-[var(--err)]">
      {{ errorMessage }}
    </p>
  </div>
</template>
