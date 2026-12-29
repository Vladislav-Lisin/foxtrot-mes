<script setup lang="ts">
const emit = defineEmits<{ close: [] }>();
const name = ref("");
const publicAccess = ref(true);
const busy = ref(false);
const error = ref("");
const { create } = useCommunities();
async function submit() {
  if (!name.value.trim()) { error.value = "Введите название сервера"; return; }
  busy.value = true; error.value = "";
  try { await create(name.value.trim(), publicAccess.value); emit("close"); }
  catch (e) { error.value = e instanceof Error ? e.message : "Не удалось создать сервер"; }
  finally { busy.value = false; }
}
</script>

<template>
  <div class="relative grid w-full overflow-hidden bg-[var(--paper-3)] sm:grid-cols-[40%_60%]">
    <UButton class="absolute right-2 top-2 z-10" icon="i-lucide-x" color="neutral" variant="ghost" aria-label="Закрыть" @click="emit('close')" />
    <div class="flex items-center justify-center bg-[var(--paper-1)] p-4 sm:min-h-[320px]">
      <img src="/communicationInAClearing.png" alt="Лиса, собака, заяц и мышь на поляне" class="max-h-40 w-full object-contain sm:max-h-none">
    </div>
    <form class="flex flex-col gap-4 p-6" @submit.prevent="submit">
      <h2 class="pr-6 text-xl font-semibold text-[var(--ink-1)]">Создание сервера</h2>
      <label for="community-name" class="flex flex-col gap-1.5 text-xs text-[var(--ink-2)]">Название сервера
        <input id="community-name" v-model="name" maxlength="100" class="w-full rounded-lg border border-[var(--rule-strong)] bg-[var(--paper-2)] px-3 py-2.5 text-sm text-[var(--ink-1)] outline-[var(--accent)]" placeholder="Например, «Команда дизайна»">
      </label>
      <fieldset class="space-y-2"><legend class="text-xs text-[var(--ink-2)]">Тип сервера</legend>
        <div class="grid grid-cols-2 gap-2">
          <button v-for="option in [{ label: 'Открытый', value: true, icon: 'i-lucide-lock-open' }, { label: 'Закрытый', value: false, icon: 'i-lucide-lock' }]" :key="option.label" type="button" class="flex items-center justify-center gap-2 rounded-lg border px-2 py-2.5 text-sm" :class="publicAccess === option.value ? 'border-[var(--accent)] bg-[var(--accent)] text-[var(--on-accent)]' : 'border-[var(--rule)] bg-[var(--paper-1)] text-[var(--ink-1)]'" :aria-pressed="publicAccess === option.value" @click="publicAccess = option.value"><UIcon :name="option.icon" />{{ option.label }}</button>
        </div>
      </fieldset>
      <p v-if="error" role="alert" class="text-sm text-[var(--err)]">{{ error }}</p>
      <UButton type="submit" class="mt-auto justify-center" label="Создать сервер" :loading="busy" />
    </form>
  </div>
</template>
