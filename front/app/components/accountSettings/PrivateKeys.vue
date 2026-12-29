<script setup lang="ts">
import { createBackup, fingerprint, identityStatus, setupIdentity } from "~/api/privateMessages";
import type { Backup } from "~/utils/privateCrypto";

const { user } = useUserState();
const backup = ref<Backup | null>(null);
const code = ref("");
const generated = ref("");
const keyId = ref("");
const busy = ref(true);
const error = ref("");

async function run(action: (id: string) => Promise<void>) {
  busy.value = true;
  error.value = "";
  try {
    if (!user.value?.id) throw new Error("Сначала войдите в аккаунт");
    await action(user.value.id);
  } catch (e) {
    error.value = e instanceof Error ? e.message : "Не удалось настроить шифрование";
  } finally { busy.value = false; }
}

onMounted(() => run(async id => {
  const status = await identityStatus(id);
  backup.value = status.backup;
  if (status.identity) keyId.value = await fingerprint(id, status.identity.publicKey);
}));

function generate() {
  return run(async id => {
    const result = await createBackup(id);
    generated.value = result.recoveryCode;
    backup.value = result.backup;
  });
}

function unlock() {
  return run(async id => {
    if (!backup.value) return;
    if (generated.value && generated.value !== code.value.trim()) throw new Error("Код не совпадает");
    const identity = await setupIdentity(id, backup.value, code.value, !!generated.value);
    keyId.value = await fingerprint(id, identity.publicKey);
    code.value = "";
    generated.value = "";
  });
}
</script>

<template>
  <section class="flex w-full flex-col gap-3">
    <h3 class="font-semibold">Шифрование личных чатов и групп</h3>
    <p class="text-sm text-[var(--ink-2)]">Для отправки сообщений каждый участник должен настроить ключ. Новые устройства используют код восстановления.</p>
    <template v-if="keyId">
      <p>Ваш отпечаток для сверки с собеседниками</p>
      <code class="break-words select-all">{{ keyId }}</code>
    </template>
    <template v-else-if="backup">
      <template v-if="generated">
        <p>Сохраните код восстановления в надёжном месте. Без него на новом устройстве история будет недоступна.</p>
        <code class="break-all select-all">{{ generated }}</code>
      </template>
      <UInput v-model="code" type="password" autocomplete="off" placeholder="Код восстановления" />
      <UButton :disabled="busy || !code" @click="unlock">{{ generated ? "Подтвердить и включить" : "Восстановить на этом устройстве" }}</UButton>
    </template>
    <UButton v-else-if="!busy && !error" @click="generate">Настроить шифрование</UButton>
    <p v-if="error" class="text-[var(--err)]">{{ error }}</p>
  </section>
</template>
