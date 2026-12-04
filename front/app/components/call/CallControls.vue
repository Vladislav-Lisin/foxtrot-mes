<script setup lang="ts">
import { setCallPassword } from "~/api/calls";

const {
  micEnabled, cameraEnabled, screenSharing, myGroup, groupHotkeys,
  toggleMic, toggleCamera, toggleScreenShare, switchGroup, leaveActiveCall, endActiveCall, activeCall, afterCallPath,
} = useCall();
const toast = useToast();
const isPasswordOpen = ref(false);
const passwordInput = ref("");
const isSavingPassword = ref(false);

const savePassword = async (clear: boolean) => {
  if (!activeCall.value) return;
  isSavingPassword.value = true;
  try {
    const value = clear ? null : passwordInput.value.trim() || null;
    await setCallPassword(activeCall.value.callId, value);
    toast.add({ title: value ? "Пароль установлен" : "Пароль снят", color: "success" });
    isPasswordOpen.value = false;
    passwordInput.value = "";
  } catch (e) {
    toast.add({ title: "Не удалось поменять пароль", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    isSavingPassword.value = false;
  }
};

const { deafened, toggleDeafen } = useCallAudio();
const { user } = useUserState();
const isOwner = computed(() => activeCall.value?.ownerId === user.value?.id);

const groupOptions = computed(() =>
  Object.entries(groupHotkeys)
    .filter((entry): entry is [string, string] => entry[1] !== null)
    .map(([key, group]) => ({ key, group }))
);

const groupColor = (group: string) => {
  if (group === "green") return "success";
  if (group === "blue") return "info";
  if (group === "red") return "error";
  return "primary";
};

const leaving = ref(false);
const ending = ref(false);

const handleLeave = async () => {
  leaving.value = true;
  try {
    await leaveActiveCall();
    await navigateTo(afterCallPath());
  } finally {
    leaving.value = false;
  }
};

const handleEnd = async () => {
  ending.value = true;
  try {
    await endActiveCall();
    await navigateTo(afterCallPath());
  } finally {
    ending.value = false;
  }
};
</script>

<template>
  <div class="flex justify-center px-3 pb-3 pt-1">
    <div class="flex flex-wrap items-center justify-center gap-2 rounded-xl border border-[var(--rule-strong)] bg-[var(--paper-3)] p-2 shadow-[var(--shadow-2)]">
      <UButton
        :color="micEnabled ? 'primary' : 'neutral'"
        variant="soft"
        :icon="micEnabled ? 'i-lucide-mic' : 'i-lucide-mic-off'"
        aria-label="Микрофон"
        @click="toggleMic"
      />
      <!-- Наушники: выключают входящий звук всех участников. Свой микрофон от этого не меняется. -->
      <UButton
        :color="deafened ? 'error' : 'neutral'"
        variant="soft"
        :icon="deafened ? 'i-lucide-headphone-off' : 'i-lucide-headphones'"
        :aria-label="deafened ? 'Включить звук собеседников' : 'Выключить звук собеседников'"
        :title="deafened ? 'Включить звук собеседников' : 'Выключить звук собеседников'"
        @click="toggleDeafen"
      />
      <UButton
        :color="cameraEnabled ? 'primary' : 'neutral'"
        variant="soft"
        :icon="cameraEnabled ? 'i-lucide-video' : 'i-lucide-video-off'"
        aria-label="Камера"
        @click="toggleCamera"
      />
      <UButton
        :color="screenSharing ? 'primary' : 'neutral'"
        variant="soft"
        icon="i-lucide-monitor-up"
        aria-label="Демонстрация экрана"
        @click="toggleScreenShare"
      />

      <div class="mx-2 flex items-center gap-1">
        <UButton
          v-for="opt in groupOptions"
          :key="opt.key"
          size="xs"
          :variant="myGroup === opt.group ? 'solid' : 'outline'"
          :color="groupColor(opt.group)"
          :label="opt.key"
          @click="switchGroup(opt.group)"
        />
        <UButton
          size="xs"
          :variant="myGroup === null ? 'solid' : 'outline'"
          color="neutral"
          label="0"
          @click="switchGroup(null)"
        />
      </div>

      <UButton
        color="error"
        variant="soft"
        icon="i-lucide-phone-off"
        label="Выйти"
        :loading="leaving"
        @click="handleLeave"
      />
      <UButton
        v-if="isOwner"
        color="neutral"
        variant="soft"
        icon="i-lucide-lock"
        label="Пароль"
        @click="isPasswordOpen = true"
      />
      <UButton
        v-if="isOwner"
        color="error"
        variant="solid"
        icon="i-lucide-square"
        label="Завершить для всех"
        :loading="ending"
        @click="handleEnd"
      />

      <UModal v-model:open="isPasswordOpen" title="Пароль конференции" :ui="{ content: 'max-w-sm w-full' }">
        <template #content>
          <div class="flex flex-col gap-4 p-6">
            <p class="text-sm text-[var(--ink-2)]">
              Гости и участники смогут войти только с этим паролем. Оставьте поле пустым и нажмите «Сохранить», чтобы сделать конференцию открытой.
            </p>
            <UInput v-model="passwordInput" type="password" autocomplete="new-password" placeholder="Новый пароль" />
            <div class="flex justify-end gap-2">
              <UButton color="neutral" variant="ghost" label="Снять пароль" :loading="isSavingPassword" @click="savePassword(true)" />
              <UButton color="primary" label="Сохранить" :loading="isSavingPassword" @click="savePassword(false)" />
            </div>
          </div>
        </template>
      </UModal>
    </div>
  </div>
</template>
