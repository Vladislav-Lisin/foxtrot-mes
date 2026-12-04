<script setup lang="ts">
const emit = defineEmits<{
  close: []
}>();

const { createGroup } = useChats();

const title = ref("");
const tagsInput = ref("");
const loading = ref(false);
const error = ref("");

const submit = async () => {
  const name = title.value.trim();
  // Теги можно через запятую или пробел, с @ или без - сервер сам приводит их к нужному виду
  const tags = tagsInput.value.split(/[,\s]+/).map(t => t.trim()).filter(Boolean);

  if (!name) {
    error.value = "Укажите название группы.";
    return;
  }

  loading.value = true;
  error.value = "";
  try {
    await createGroup(name, tags);
    emit("close");
  } catch (e) {
    error.value = e instanceof Error ? e.message : "Не удалось создать группу";
  } finally {
    loading.value = false;
  }
};
</script>

<template>
  <div class="flex flex-col gap-4 p-6">
    <h2 class="text-lg font-semibold">
      Новая группа
    </h2>

    <UInput v-model="title" placeholder="Название группы" maxlength="64" size="xl" />
    <UInput
      v-model="tagsInput"
      placeholder="Теги участников: @anna, @boris"
      size="xl"
      @keyup.enter="submit"
    />
    <p class="text-xs text-[var(--ink-2)]">
      Теги участников через запятую или пробел. Можно создать группу и без них - участников добавите позже.
    </p>

    <p v-if="error" class="text-sm text-[var(--err)]">
      {{ error }}
    </p>

    <div class="flex justify-end gap-2">
      <UButton color="neutral" variant="ghost" label="Отмена" @click="emit('close')" />
      <UButton color="primary" label="Создать" :loading="loading" @click="submit" />
    </div>
  </div>
</template>
