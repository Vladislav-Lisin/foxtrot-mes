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
  <div class="privacy-layout">
    <div class="privacy-intro"><h2>Приватность и безопасность</h2><p>Управляйте видимостью аккаунта и доступом к нему.</p></div>
    <section v-if="account" class="privacy-card">
      <div class="privacy-card-heading">
        <span class="privacy-icon"><UIcon name="i-lucide-eye-off" /></span>
        <div class="grow"><h3>Скрытый аккаунт</h3><p>При пересылке имя останется видимым, ссылка на профиль исчезнет.</p></div>
        <USwitch :model-value="account.hidden" :disabled="isSaving" aria-label="Скрытый аккаунт"
          @update:model-value="hidden => changeAccount('hidden', 'PUT', JSON.stringify({ hidden }))" />
      </div>
    </section>
    <section v-if="account" class="privacy-card">
      <div class="privacy-card-heading">
        <span class="privacy-icon"><UIcon name="i-lucide-user-round-x" /></span>
        <div><h3>Заблокированные пользователи</h3><p v-if="!account.blocked.length">Список пуст</p></div>
      </div>
      <div v-for="person in account.blocked" :key="person.id" class="flex items-center gap-3">
        <UAvatar :src="mediaUrl(person.avatarUrl) ?? undefined" :alt="person.username" />
        <span class="min-w-0 flex-1 truncate">{{ person.username }} · @{{ person.tag }}</span>
        <UButton size="sm" variant="soft" :disabled="isSaving" @click="changeAccount('blocked/' + person.id, 'DELETE')">Разблокировать</UButton>
      </div>
    </section>
    <div class="privacy-card"><AccountSettingsTwoFactor /></div>
    <section class="privacy-card">
      <div class="privacy-card-heading">
        <span class="privacy-icon"><UIcon name="i-lucide-lock-keyhole" /></span>
        <div><h3>Сквозное шифрование</h3><p>Личные чаты и группы синхронизируются при входе в аккаунт.</p></div>
      </div>
    </section>
    <section class="privacy-card">
      <div class="privacy-card-heading">
        <span class="privacy-icon"><UIcon name="i-lucide-users" /></span>
        <div><h3>Кто может добавлять меня в группы</h3><p>По ссылке-приглашению можно вступить самостоятельно.</p></div>
      </div>
      <div class="privacy-options" role="group" aria-label="Кто может добавлять меня в группы">
        <button v-for="option in options" :key="option.key" type="button" :aria-pressed="policy === option.key"
          :disabled="isLoading || isSaving" @click="choose(option.key)">
          <UIcon :name="policy === option.key ? 'i-lucide-check' : option.key === 'NOBODY' ? 'i-lucide-user-round-x' : 'i-lucide-users'" class="size-4" />
          {{ option.label }}
        </button>
      </div>
    </section>
    <p v-if="errorMessage" class="text-sm text-[var(--err)]" role="alert">{{ errorMessage }}</p>
  </div>
</template>
