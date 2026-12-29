<script setup lang="ts">
import * as z from "zod";
import type { FormSubmitEvent, AuthFormField } from "@nuxt/ui";
import { confirmRegistration, startRegistration } from "~/api/auth";
import { useUserState } from "~/composables/userState";

const { setUser } = useUserState();

const RESEND_COOLDOWN = 60;

const fields: AuthFormField[] = [
  {
    name: "username",
    type: "text",
    label: "Имя пользователя",
    placeholder: "Минимум 3 символа",
    required: true,
  },
  {
    name: "email",
    type: "email",
    label: "Email",
    placeholder: "Введите email",
    required: true,
  },
  {
    name: "password",
    label: "Пароль",
    type: "password",
    placeholder: "Введите пароль",
    required: true,
  },
  {
    name: "repassword",
    label: "Повторите пароль",
    type: "password",
    placeholder: "Введите пароль повторно",
    required: true,
  },
];

const schema = z
  .object({
    username: z.string().min(3, "Минимум 3 символа"),
    email: z.string().email("Некорректный email"),
    password: z.string().min(8, "Минимум 8 символов"),
    repassword: z.string(),
  })
  .refine(data => data.password === data.repassword, {
    message: "Пароли не совпадают",
    path: ["repassword"],
  });

type Schema = z.output<typeof schema>;

// step: "details" - данные регистрации, "code" - ввод кода из письма
const step = ref<"details" | "code">("details");
const pendingData = ref<Schema | null>(null);
const code = ref("");
const loading = ref(false);
const error = ref("");
const info = ref("");
const resendIn = ref(0);

let cooldownTimer: ReturnType<typeof setInterval> | null = null;

const startCooldown = () => {
  resendIn.value = RESEND_COOLDOWN;
  if (cooldownTimer) clearInterval(cooldownTimer);
  cooldownTimer = setInterval(() => {
    resendIn.value -= 1;
    if (resendIn.value <= 0 && cooldownTimer) {
      clearInterval(cooldownTimer);
      cooldownTimer = null;
    }
  }, 1000);
};

onBeforeUnmount(() => {
  if (cooldownTimer) clearInterval(cooldownTimer);
});

const sendCode = async (data: Schema) => {
  await startRegistration({
    username: data.username,
    email: data.email,
    password: data.password,
  });
  pendingData.value = data;
  startCooldown();
};

async function onSubmit(payload: FormSubmitEvent<Schema>) {
  try {
    loading.value = true;
    error.value = "";
    info.value = "";
    await sendCode(payload.data);
    code.value = "";
    step.value = "code";
    info.value = `Код отправлен на ${payload.data.email}`;
  } catch (e: unknown) {
    error.value = e instanceof Error ? e.message : "Не удалось отправить код";
  } finally {
    loading.value = false;
  }
}

async function resendCode() {
  if (!pendingData.value || resendIn.value > 0) return;
  try {
    loading.value = true;
    error.value = "";
    info.value = "";
    await sendCode(pendingData.value);
    info.value = "Код отправлен повторно";
  } catch (e: unknown) {
    error.value = e instanceof Error ? e.message : "Не удалось отправить код";
  } finally {
    loading.value = false;
  }
}

async function confirmCode() {
  if (!pendingData.value) return;
  try {
    loading.value = true;
    error.value = "";
    const result = await confirmRegistration({
      email: pendingData.value.email,
      code: code.value.trim(),
    }, pendingData.value.password);

    if (result.user) {
      setUser(result.user);
    }

    navigateTo("/user/panel");
  } catch (e: unknown) {
    error.value = e instanceof Error ? e.message : "Ошибка регистрации";
  } finally {
    loading.value = false;
  }
}

function backToDetails() {
  step.value = "details";
  error.value = "";
  info.value = "";
}
</script>

<template>
  <div class="flex flex-col items-center justify-center gap-4 p-4">
    <UPageCard v-if="step === 'details'" class="w-full max-w-none border-[var(--rule)] bg-[var(--paper-3)]">
      <UAuthForm
        :schema="schema"
        title="Регистрация"
        description="Создайте аккаунт"
        icon="i-lucide-user"
        :fields="fields"
        :submit="{
          label: loading ? 'Отправка кода...' : 'Получить код на почту',
          color: 'primary',
          disabled: loading
        }"
        @submit="onSubmit"
      />

      <p v-if="error" class="mt-3 text-center text-sm text-[var(--err)]">
        {{ error }}
      </p>
    </UPageCard>

    <UPageCard v-else class="w-full max-w-none border-[var(--rule)] bg-[var(--paper-3)]">
      <div class="flex flex-col gap-4">
        <div class="text-center">
          <h2 class="text-xl font-semibold">
            Подтвердите почту
          </h2>
          <p class="mt-1 text-sm text-[var(--ink-2)]">
            Введите 6-значный код, который мы отправили на {{ pendingData?.email }}
          </p>
        </div>

        <UInput
          v-model="code"
          inputmode="numeric"
          autocomplete="one-time-code"
          maxlength="6"
          placeholder="000000"
          size="xl"
          class="text-center tracking-[0.5em]"
          @keyup.enter="confirmCode"
        />

        <UButton
          color="primary"
          block
          :loading="loading"
          :disabled="code.trim().length !== 6 || loading"
          label="Подтвердить и создать аккаунт"
          @click="confirmCode"
        />

        <div class="flex items-center justify-between text-sm">
          <UButton
            variant="link"
            color="neutral"
            label="Изменить данные"
            :disabled="loading"
            @click="backToDetails"
          />
          <UButton
            variant="link"
            color="primary"
            :label="resendIn > 0 ? `Отправить снова через ${resendIn} с` : 'Отправить код снова'"
            :disabled="resendIn > 0 || loading"
            @click="resendCode"
          />
        </div>

        <p v-if="info" class="text-center text-sm text-[var(--ink-2)]">
          {{ info }}
        </p>
        <p v-if="error" class="text-center text-sm text-[var(--err)]">
          {{ error }}
        </p>
      </div>
    </UPageCard>
  </div>
</template>
