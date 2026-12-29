<script setup lang="ts">
import { apiBase } from "~/api/apiBase";
import { secureFetch } from "~/api/auth";
import { extractErrorMessage } from "~/api/apiError";

const enabled = ref(false);
const busy = ref(true);
const error = ref("");
const password = ref("");
const code = ref("");
const seed = ref("");
const recovery = ref<string[]>([]);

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
onMounted(() => run(async () => { enabled.value = (await (await call("")).json()).enabled; }));

async function submit() {
  await run(async () => {
    if (enabled.value) {
      await call("/disable", { password: password.value, code: code.value.trim() });
      enabled.value = false;
    } else if (seed.value) {
      recovery.value = await (await call("/enable", { code: code.value.trim() })).json();
      seed.value = "";
      enabled.value = true;
    } else {
      seed.value = (await (await call("/setup", { password: password.value })).json()).seed;
    }
    password.value = "";
    code.value = "";
  });
}
</script>

<template>
  <section class="flex w-full flex-col gap-3">
    <h3 class="font-semibold">Двухфакторный вход · {{ enabled ? "включён" : "выключен" }}</h3>
    <template v-if="recovery.length">
      <p>Сохраните эти одноразовые коды. Они помогут войти при потере телефона.</p>
      <code class="select-all break-all whitespace-pre-line">{{ recovery.join("\n") }}</code>
      <UButton @click="recovery = []">Коды сохранены</UButton>
    </template>
    <form v-else class="flex flex-col gap-2" @submit.prevent="submit">
      <UInput v-if="!seed" v-model="password" type="password" autocomplete="current-password" placeholder="Текущий пароль" required />
      <template v-if="seed">
        <p>Добавьте ключ в приложение-аутентификатор. Выберите TOTP, 6 цифр, 30 секунд. При включении остальные сеансы завершатся.</p>
        <code class="select-all break-all">{{ seed }}</code>
      </template>
      <UInput v-if="enabled || seed" v-model="code" autocomplete="one-time-code" placeholder="Одноразовый код" required />
      <UButton :disabled="busy" type="submit">{{ enabled ? "Отключить" : seed ? "Подтвердить" : "Настроить" }}</UButton>
    </form>
    <p v-if="error" class="text-[var(--err)]">{{ error }}</p>
  </section>
</template>
