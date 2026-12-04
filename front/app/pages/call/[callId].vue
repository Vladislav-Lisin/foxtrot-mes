<script setup lang="ts">
import { getCallInfo, type CallInfo } from "~/api/calls";

// Без middleware auth: в конференцию можно войти и как гость, без регистрации

const route = useRoute();
const callId = computed(() => String(route.params.callId));

const { activeCall, joinExistingCall, joinAsGuest, leaveActiveCall } = useCall();
const { user, token } = useUserState();

const info = ref<CallInfo | null>(null);
const loadError = ref<string | null>(null);
const needsForm = ref(false);
const password = ref("");
const guestNameInput = ref("");
const busy = ref(false);
const formError = ref<string | null>(null);

const isJoined = computed(() => activeCall.value?.callId === callId.value);
const isLoggedIn = computed(() => !!token.value);
const isOwner = computed(() => !!info.value && info.value.ownerId === user.value?.id);

const describeError = (e: unknown) => (e instanceof Error ? e.message : "Не удалось войти в конференцию");

const submit = async () => {
  busy.value = true;
  formError.value = null;
  const pwd = password.value.trim() || null;
  try {
    if (isLoggedIn.value) await joinExistingCall(callId.value, pwd);
    else await joinAsGuest(callId.value, pwd, guestNameInput.value.trim());
  } catch (e) {
    formError.value = describeError(e);
  } finally {
    busy.value = false;
  }
};

onMounted(async () => {
  if (isJoined.value) return;

  try {
    info.value = await getCallInfo(callId.value);
  } catch (e) {
    loadError.value = describeError(e);
    return;
  }
  if (!info.value.active) {
    loadError.value = "Конференция уже завершена";
    return;
  }

  // Авторизованный без пароля (или создатель) - входим сразу, остальным нужна форма
  if (isLoggedIn.value && (isOwner.value || !info.value.requiresPassword)) {
    try {
      await joinExistingCall(callId.value, null);
      return;
    } catch (e) {
      formError.value = describeError(e);
    }
  }
  needsForm.value = true;
});

onBeforeUnmount(() => {
  if (activeCall.value?.callId === callId.value) {
    void leaveActiveCall();
  }
});
</script>

<template>
  <div class="h-dvh">
    <CallRoom v-if="isJoined" />

    <div v-else class="flex h-full items-center justify-center p-4">
      <UPageCard class="w-full max-w-sm bg-[var(--paper-3)]">
        <p v-if="loadError" class="text-center text-[var(--err)]">
          {{ loadError }}
        </p>
        <p v-else-if="!needsForm" class="text-center text-[var(--ink-2)]">
          Подключаемся к конференции...
        </p>

        <form v-else class="flex flex-col gap-4" @submit.prevent="submit">
          <div class="text-center">
            <div class="text-lg font-semibold">
              Конференция
            </div>
            <div class="text-sm text-[var(--ink-2)]">
              {{ isLoggedIn ? "Войти в конференцию" : "Войти как гость, без регистрации" }}
            </div>
          </div>

          <UInput
            v-if="!isLoggedIn"
            v-model="guestNameInput"
            maxlength="40"
            placeholder="Ваше имя (его увидят участники)"
          />

          <UInput
            v-if="info?.requiresPassword"
            v-model="password"
            type="password"
            autocomplete="off"
            placeholder="Пароль конференции"
          />

          <UButton
            type="submit"
            color="primary"
            block
            label="Войти"
            :loading="busy"
            :disabled="busy || (!isLoggedIn && !guestNameInput.trim()) || (!!info?.requiresPassword && !password.trim())"
          />

          <p v-if="formError" class="text-center text-sm text-[var(--err)]">
            {{ formError }}
          </p>
        </form>
      </UPageCard>
    </div>
  </div>
</template>
