<script setup lang="ts">
import { getPrivacySettings, updatePrivacySettings, type GroupInvitePolicy } from "~/api/settings";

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
