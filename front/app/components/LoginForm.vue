<script setup lang="ts">
import * as z from "zod";
import type { FormSubmitEvent, AuthFormField } from "@nuxt/ui";
import { loginUser } from "~/api/auth";
import { useUserState } from "~/composables/userState";

const { setUser } = useUserState();

const needsCode = ref(false);
const fields = computed<AuthFormField[]>(() => [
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
  ...(needsCode.value ? [{ name: "code", type: "text" as const, label: "Код из письма", required: true }] : []),
]);

const schema = z.object({
  code: z.string().optional(),
  email: z.email("Некорректный email"),
  password: z
    .string("Необходимо ввести корректный пароль")
    .min(8, "Должно быть не меньше 8 символов"),
});

type Schema = z.output<typeof schema>;
const loading = ref(false);
const error = ref("");

async function onSubmit(payload: FormSubmitEvent<Schema>) {
  try {
    loading.value = true;
    error.value = "";

    const result = await loginUser({
      email: payload.data.email,
      password: payload.data.password,
      code: payload.data.code?.trim(),
    });

    if (result.user) {
      setUser(result.user);
    }

    // успех → редирект
    navigateTo("/user/panel");
  } catch (e: unknown) {
    if (e instanceof Error && e.message === "TWO_FACTOR_REQUIRED") {
      needsCode.value = true;
      error.value = "Введите шестизначный код из письма. Он действует 5 минут.";
    } else if (e instanceof Error) {
      error.value = e.message
    } else {
      error.value = "Ошибка регистрации"
    }
  } finally {
    loading.value = false;
  }
}
</script>

<template>
  <div class="flex flex-col items-center justify-center gap-4 p-4">
    <UPageCard class="w-full max-w-none border-[var(--rule)] bg-[var(--paper-3)]">
      <UAuthForm
        :schema="schema"
        title="Вход"
        description="Продолжите переписку и звонки с того места, где остановились"
        icon="i-lucide-door-open"
        :fields="fields"
        :loading="loading"
        :submit="{
          label: 'Войти',
          color: 'primary',
          loading
        }"
        @submit="onSubmit"
      />
      <p v-if="error" class="mt-3 text-center text-sm text-[var(--err)]" role="alert">
        {{ error }}
      </p>
    </UPageCard>
  </div>
</template>
