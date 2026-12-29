<script setup lang="ts">
import { apiBase } from "~/api/apiBase";
import { secureFetch } from "~/api/auth";
import { extractErrorMessage } from "~/api/apiError";

const enabled = ref(false);
const busy = ref(true);
const error = ref("");
const password = ref("");
const code = ref("");
const sent = ref(false);
const email = ref("");
import { deriveCredentials } from "~/utils/privateCrypto";

async function call(action: string, data?: object) {
  const response = await secureFetch(`${apiBase()}/settings/two-factor${action}`, {
    method: data ? "POST" : "GET", body: data ? JSON.stringify(data) : undefined,
  });
  if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось изменить двухфакторный вход"));
  return response;
}
async function run(action: () => Promise<void>) {
  busy.value = true;
  error.value = "";
  try { await action(); }
  catch (e) { error.value = e instanceof Error ? e.message : "Ошибка"; }
  finally { busy.value = false; }
}
onMounted(() => run(async () => { const state = await (await call("")).json();
  enabled.value = state.enabled;
  email.value = state.email; }));

async function submit() {
  await run(async () => {
    if (!email.value) throw new Error("Войдите в аккаунт заново");
    const credentials = await deriveCredentials(email.value, password.value);
    if (!sent.value) {
      await call("/setup", { password: credentials.password });
      sent.value = true;
      return;
    }
    await call(enabled.value ? "/disable" : "/enable", { password: credentials.password, code: code.value.trim() });
    enabled.value = !enabled.value;
    sent.value = false;
    password.value = "";
    code.value = "";
  });
}
</script>

<template>
  <section class="flex w-full flex-col gap-3">
    <div class="privacy-card-heading">
      <span class="privacy-icon"><UIcon name="i-lucide-mail-check" /></span>
      <div><h3>Двухфакторный вход · {{ enabled ? "включён" : "выключен" }}</h3>
        <p>При входе с паролем Foxtrot отправит код на вашу почту.</p>
      </div>
    </div>
    <form class="flex flex-col gap-2" @submit.prevent="submit">
      <UInput v-if="!sent" v-model="password" type="password" autocomplete="current-password" placeholder="Текущий пароль" required />
      <template v-else>
        <p>Введите код из письма. Он действует 5 минут.</p>
        <UInput v-model="code" autocomplete="one-time-code" inputmode="numeric" pattern="[0-9]{6}" maxlength="6" placeholder="6 цифр" required />
      </template>
      <UButton :disabled="busy" type="submit">{{ !sent ? "Отправить код" : enabled ? "Отключить" : "Включить" }}</UButton>
    </form>
    <p v-if="error" role="alert" class="text-[var(--err)]">{{ error }}</p>
  </section>
</template>
