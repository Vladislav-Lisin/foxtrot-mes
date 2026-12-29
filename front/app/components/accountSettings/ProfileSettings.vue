<script setup lang="ts">
import { useUserState } from "~/composables/userState";
import { updateUserSettings, uploadAvatar, resetAvatar } from "~/api/settings";
import { apiBase } from "~/api/apiBase";
import { logoutUser, secureFetch } from "~/api/auth";

const { user, setUser } = useUserState();
const { resetChatUiForAccountSwitch } = useChats();
const loggingOut = ref(false);

const emit = defineEmits(["close", "save"]);

const firstName = ref("");
const lastName = ref("");
const userTag = ref("");
const statusText = ref("");
const bio = ref("");
const isSaving = ref(false);
const errorMessage = ref<string | null>(null);

const avatarFile = ref<File | null>(null);
const avatarInput = ref<HTMLInputElement | null>(null);
const isUploadingAvatar = ref(false);

const onAvatarPicked = (event: Event) => {
  const input = event.target as HTMLInputElement;
  avatarFile.value = input.files?.[0] ?? null;
  input.value = ""; // чтобы можно было выбрать тот же файл повторно
};

// avatarUrl с бэкенда - относительный путь ("/uploads/..."), как и фон чата - добавляем
// apiBase сами; внешние ссылки (старые/будущие) трогать не нужно, они уже абсолютные.
const avatarSrc = computed(() => {
  const url = user.value?.avatarUrl;
  if (!url) return "/ava.jpg";
  return url.startsWith("/") ? `${apiBase()}${url}` : url;
});

const saveAvatar = async (file: File) => {
  avatarFile.value = null;
  isUploadingAvatar.value = true;
  errorMessage.value = null;
  try {
    const result = await uploadAvatar(file);
    if (user.value) setUser({ ...user.value, avatarUrl: result.avatarUrl });
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : "Не удалось загрузить аватарку";
  } finally {
    isUploadingAvatar.value = false;
  }
};

const handleResetAvatar = async () => {
  isUploadingAvatar.value = true;
  errorMessage.value = null;
  try {
    const result = await resetAvatar();
    if (user.value) setUser({ ...user.value, avatarUrl: result.avatarUrl });
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : "Не удалось сбросить аватарку";
  } finally {
    isUploadingAvatar.value = false;
  }
};

watch(
  user,
  (value) => {
    firstName.value = value?.username ?? "";
    lastName.value = "";
    userTag.value = value?.tag ?? "";
    statusText.value = value?.statusText ?? "";
    bio.value = value?.bio ?? "";
  },
  { immediate: true }
);

async function saveProfile() {
  if (!user.value) return;

  isSaving.value = true;
  errorMessage.value = null;

  try {
    const result = await updateUserSettings({
      username: firstName.value.trim(),
      tag: userTag.value.trim(),
      statusText: statusText.value.trim(),
      bio: bio.value.trim(),
    });

    setUser({
      ...user.value,
      username: result.username,
      tag: result.tag,
      statusText: result.statusText,
      bio: result.bio,
    });

    emit("save", {
      firstName: firstName.value,
      lastName: lastName.value,
      tag: userTag.value,
    });
  } catch (error) {
    errorMessage.value = error instanceof Error
      ? error.message
      : "Не удалось сохранить настройки пользователя";
    console.error(error);
  } finally {
    isSaving.value = false;
  }
}

type Session = { id: string; refreshedAt: string; current: boolean };
const sessions = ref<Session[]>([]);
const showSessions = ref(false);
const busy = ref(false);
const manageSessions = async (target?: string) => {
  if (busy.value) return;
  busy.value = true;
  errorMessage.value = null;
  try {
    const base = `${apiBase()}/auth/sessions`;
    if (target && !(await secureFetch(`${base}/${target}`, { method: "DELETE" })).ok) throw new Error();
    const res = await secureFetch(base);
    if (!res.ok) throw new Error();
    sessions.value = await res.json();
    showSessions.value = true;
  } catch {
    errorMessage.value = "Не удалось обновить список сеансов";
  } finally {
    busy.value = false;
  }
};

const logout = async () => {
  loggingOut.value = true;
  try {
    await logoutUser();
    // Закрываем WebSocket и сбрасываем список чатов, чтобы следующий вход не видел чужие данные
    await useChatSocket().disconnect();
    await resetChatUiForAccountSwitch();
    emit("close");
    await navigateTo("/authorization");
  } catch {
    errorMessage.value = "Сервер не подтвердил выход. Проверьте соединение и повторите попытку.";
  } finally {
    loggingOut.value = false;
  }
};
</script>

<template>
  <div class="flex gap-3 p-4 flex-col items-center w-full">
    <ImageCrop :file="avatarFile" @close="avatarFile = null" @crop="saveAvatar" />
    <input
      ref="avatarInput"
      type="file"
      accept="image/png,image/jpeg,image/webp,image/gif"
      class="hidden"
      @change="onAvatarPicked"
    >

    <button
      type="button"
      class="group relative rounded-full"
      :disabled="isUploadingAvatar"
      aria-label="Сменить аватарку"
      @click="avatarInput?.click()"
    >
      <img
        :src="avatarSrc"
        class="w-28 h-28 md:w-40 md:h-40 rounded-full object-cover"
        alt="avatar"
      >
      <span class="absolute inset-0 flex items-center justify-center rounded-full bg-black/50 text-sm text-white opacity-0 transition group-hover:opacity-100">
        Сменить фото
      </span>
    </button>

    <div class="flex items-center gap-2">
      <UButton
        variant="ghost"
        color="primary"
        label="Изменить фотографию"
        :loading="isUploadingAvatar"
        @click="avatarInput?.click()"
      />
      <UButton
        v-if="user?.avatarUrl"
        variant="ghost"
        color="neutral"
        label="Сбросить"
        :loading="isUploadingAvatar"
        @click="handleResetAvatar"
      />
    </div>

    <UFieldGroup orientation="vertical" class="w-70">
      <UInput
        v-model="firstName"
        size="xl"
        variant="outline"
        placeholder="Имя"
      />

      <p class="mt-1 text-sm text-[var(--ink-2)]">
        Укажите имя для Вашего профиля.
      </p>

      <UInput
        class="mt-2"
        v-model="userTag"
        size="xl"
        variant="outline"
        placeholder="ID пользователя"
      />

      <p class="mt-1 text-sm text-[var(--ink-2)]">
        Придумайте @tag для Вашего профиля.
      </p>

      <UInput
        class="mt-2"
        v-model="statusText"
        size="xl"
        variant="outline"
        placeholder="Статус, например: в отпуске до 15 числа"
        maxlength="100"
      />

      <p class="mt-1 text-sm text-[var(--ink-2)]">
        Виден всем рядом с вашим именем, даже без захода в профиль. Оставьте пустым, чтобы убрать.
      </p>

      <UInput
        class="mt-2"
        v-model="bio"
        size="xl"
        variant="outline"
        placeholder="О себе"
        maxlength="200"
      />

      <p class="mt-1 text-sm text-[var(--ink-2)]">
        Постоянное описание профиля - видно в мини-профиле собеседника.
      </p>
    </UFieldGroup>

    <UButton
      class="w-full max-w-70 justify-center"
      color="primary"
      label="Готово"
      variant="subtle"
      :disabled="isSaving"
      @click="saveProfile"
    />

    <p v-if="errorMessage" class="mt-3 text-sm text-[var(--err)]">
      {{ errorMessage }}
    </p>

    <!-- Внизу, отдельно от сохранения профиля: выход - действие необратимое для текущей сессии -->
    <section class="mt-5 w-full max-w-70 space-y-3">
      <UButton label="Активные сеансы" color="neutral" variant="soft" block
               :loading="busy" @click="showSessions ? showSessions = false : manageSessions()" />
      <template v-if="showSessions">
        <div v-for="s in sessions" :key="s.id" class="flex items-center justify-between gap-2 text-sm">
          <div>
            {{ s.current ? "Этот сеанс" : "Сеанс " + s.id.slice(0, 6) }}
            <div class="text-xs opacity-70">Обновлён {{ new Date(s.refreshedAt).toLocaleString() }}</div>
          </div>
          <UButton v-if="!s.current" label="Завершить" color="error" variant="ghost" size="xs"
                   :disabled="busy" @click="manageSessions(s.id)" />
        </div>
        <UButton v-if="sessions.length > 1" label="Завершить остальные сеансы" block color="error"
                 variant="outline" :disabled="busy" @click="manageSessions('others')" />
      </template>
    </section>
    <div class="mt-6 w-full max-w-70 border-t border-[var(--rule)] pt-4">
      <UButton
        class="w-full justify-center"
        color="error"
        variant="subtle"
        icon="i-lucide-log-out"
        label="Выйти из аккаунта"
        :loading="loggingOut"
        @click="logout"
      />
    </div>
  </div>
</template>
