<script setup lang="ts">
const emit = defineEmits(["close"]);
const name = ref("");
const items = ref(["Открытое", "Закрытое"]);
const type = ref("Открытое");
const busy = ref(false);
const error = ref("");
const { create } = useCommunities();
async function submit() {
  if (!name.value.trim()) { error.value = "Введите название сервера"; return; }
  busy.value = true; error.value = "";
  try { await create(name.value.trim(), type.value === "Открытое"); emit("close"); }
  catch (e) { error.value = e instanceof Error ? e.message : "Не удалось создать сервер"; }
  finally { busy.value = false; }
}
</script>

<template>
  <div class="relative flex w-full flex-col gap-4 p-6">
    <img src="/communicationInAClearing.png" alt="Лиса, собака, заяц и мышь на поляне" class="mx-auto max-h-44 w-full object-contain" />
    <div class="flex items-start justify-between gap-3">
      <div>
        <h2 class="text-base font-semibold text-[var(--ink-1)]">
          Создание сервера
        </h2>
        <p class="mt-1 text-sm text-[var(--ink-2)]">
          Создайте пространство для общения с вашей командой.
        </p>
      </div>
      <UButton
        class="shrink-0 rounded-full"
        icon="i-lucide-x"
        size="sm"
        color="neutral"
        variant="soft"
        aria-label="Закрыть"
        @click="emit('close')"
      />
    </div>

    <div class="flex flex-col gap-3">
      <div class="field">
        <label class="text-xs font-medium text-[var(--ink-2)]" for="community-name">Название сообщества</label>
        <UInput id="community-name" v-model="name" placeholder="Например, «Дизайн-команда»" />
      </div>

      <div class="flex flex-col gap-1.5">
        <span class="text-xs font-medium text-[var(--ink-2)]">Тип сообщества</span>
        <URadioGroup
          indicator="end"
          size="xs"
          orientation="horizontal"
          variant="table"
          v-model="type"
          :items="items"
        />
      </div>
    </div>

    <div class="flex justify-end gap-2 pt-1">
      <UButton color="neutral" variant="ghost" label="Отмена" @click="emit('close')" />
      <UButton label="Создать сервер" :loading="busy" @click="submit" />
    </div>
    <p v-if="error" role="alert" class="text-sm text-[var(--err)]">{{ error }}</p>
  </div>
</template>
