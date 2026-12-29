<script setup lang="ts">
import type { DropdownMenuItem } from "@nuxt/ui";
import { uploadDefaultChatBackground, resetDefaultChatBackground } from "~/api/settings";

const emit = defineEmits<{
  openSearch: []
  openGroupInfo: []
}>();

const { selectedChat, blockPartner, unblockPartner, deleteChatForMe, deleteChatForEveryone, togglePin, toggleChatMute, leaveGroup } = useChats();
const { user, setUser } = useUserState();
const { wallpaper, selectWallpaper } = useWallpaper();
const toast = useToast();

const fileInput = ref<HTMLInputElement | null>(null);
const isDeleteModalOpen = ref(false);
const busy = ref(false);

const triggerBackgroundPicker = () => {
  fileInput.value?.click();
};

const onFileSelected = async (event: Event) => {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = ""; // тот же файл можно будет выбрать повторно
  if (!file) return;

  busy.value = true;
  try {
    const result = await uploadDefaultChatBackground(file);
    if (user.value) setUser({ ...user.value, defaultBackgroundUrl: result.defaultBackgroundUrl });
    selectWallpaper("custom");
    toast.add({ title: "Фон приложения обновлён", color: "success" });
  } catch (e) {
    toast.add({ title: "Не удалось загрузить фон", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    busy.value = false;
  }
};

const handleResetBackground = async () => {
  busy.value = true;
  try {
    const result = await resetDefaultChatBackground();
    if (user.value) setUser({ ...user.value, defaultBackgroundUrl: result.defaultBackgroundUrl });
    selectWallpaper("paper");
    toast.add({ title: "Фон приложения сброшен", color: "success" });
  } catch (e) {
    toast.add({ title: "Не удалось сбросить фон", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    busy.value = false;
  }
};

const handleToggleBlock = async () => {
  busy.value = true;
  try {
    if (selectedChat.value?.blockedByMe) {
      await unblockPartner();
      toast.add({ title: "Пользователь разблокирован", color: "success" });
    } else {
      await blockPartner();
      toast.add({ title: "Пользователь заблокирован", color: "success" });
    }
  } catch (e) {
    toast.add({ title: "Не удалось изменить блокировку", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    busy.value = false;
  }
};

const handleDeleteForMe = async () => {
  busy.value = true;
  try {
    await deleteChatForMe();
    isDeleteModalOpen.value = false;
    toast.add({ title: "Чат удалён у вас", color: "success" });
  } catch (e) {
    toast.add({ title: "Не удалось удалить чат", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    busy.value = false;
  }
};

const handleDeleteForEveryone = async () => {
  busy.value = true;
  try {
    await deleteChatForEveryone();
    isDeleteModalOpen.value = false;
    toast.add({ title: "Чат удалён для всех", color: "success" });
  } catch (e) {
    toast.add({ title: "Не удалось удалить чат", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    busy.value = false;
  }
};

const handleTogglePin = async () => {
  const chat = selectedChat.value;
  if (!chat) return;
  busy.value = true;
  try {
    await togglePin(chat);
    toast.add({ title: chat.pinnedAt ? "Чат откреплён" : "Чат закреплён", color: "success" });
  } catch (e) {
    toast.add({ title: "Не удалось изменить закрепление", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    busy.value = false;
  }
};

// Группа, из которой уже вышли или удалены: удаляем у себя, у остальных она остаётся
const handleDeleteLeftGroup = async () => {
  busy.value = true;
  try {
    await deleteChatForMe();
    toast.add({ title: "Группа удалена у вас", color: "success" });
  } catch (e) {
    toast.add({ title: "Не удалось удалить чат", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    busy.value = false;
  }
};

const handleLeaveGroup = async () => {
  const chat = selectedChat.value;
  if (!chat) return;
  busy.value = true;
  try {
    await leaveGroup(chat);
    toast.add({ title: "Вы вышли из группы", color: "success" });
  } catch (e) {
    toast.add({ title: "Не удалось выйти из группы", description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    busy.value = false;
  }
};

const menuItems = computed(() => {
  const chat = selectedChat.value;
  const groups: DropdownMenuItem[][] = [[
    ...(chat?.chatId
      ? [{
          label: chat.pinnedAt ? "Открепить чат" : "Закрепить чат",
          icon: chat.pinnedAt ? "i-lucide-pin-off" : "i-lucide-pin",
          onSelect: handleTogglePin,
        }]
      : []),
    ...(chat?.chatId && !chat.saved && !chat.leftGroup ? [{
      label: chat.notificationsMuted ? "Включить звук уведомлений" : "Выключить звук уведомлений",
      icon: chat.notificationsMuted ? "i-lucide-bell" : "i-lucide-bell-off",
      onSelect: () => toggleChatMute(chat).catch(() => toast.add({ title: "Не удалось изменить звук уведомлений", color: "error" })),
    }] : []),
    { label: "Сменить фон приложения", icon: "i-lucide-image", onSelect: triggerBackgroundPicker },
    ...(wallpaper.value === "custom"
      ? [{ label: "Сбросить фон приложения", icon: "i-lucide-image-off", onSelect: handleResetBackground }]
      : []),
    { label: "Поиск по сообщениям", icon: "i-lucide-search", onSelect: () => emit("openSearch") },
  ]];
  if (chat?.group) {
    groups.push([
      { label: "Информация о группе", icon: "i-lucide-users", onSelect: () => emit("openGroupInfo") },
      chat.leftGroup
        ? { label: "Удалить чат", icon: "i-lucide-trash-2", color: "error" as const, onSelect: handleDeleteLeftGroup }
        : { label: "Выйти из группы", icon: "i-lucide-log-out", color: "error" as const, onSelect: handleLeaveGroup },
    ]);
  }
  // В "Избранном" блокировать себя и удалять чат незачем, в группах для этого есть выход
  if (!chat?.saved && !chat?.group) {
    groups.push([
      chat?.blockedByMe
        ? { label: "Разблокировать", icon: "i-lucide-circle-check", onSelect: handleToggleBlock }
        : { label: "Заблокировать", icon: "i-lucide-circle-slash", color: "error" as const, onSelect: handleToggleBlock },
      { label: "Удалить чат", icon: "i-lucide-trash-2", color: "error" as const, onSelect: () => (isDeleteModalOpen.value = true) },
    ]);
  }
  return groups;
});
</script>

<template>
  <div>
    <input
      ref="fileInput"
      type="file"
      accept="image/*"
      class="hidden"
      @change="onFileSelected"
    >

    <UDropdownMenu :items="menuItems" :content="{ align: 'end' }">
      <UButton
        color="neutral"
        variant="ghost"
        icon="i-lucide-ellipsis-vertical"
        aria-label="Меню чата"
        :loading="busy"
      />
    </UDropdownMenu>

    <UModal v-model:open="isDeleteModalOpen" title="Удалить чат">
      <template #content>
        <div class="flex flex-col gap-4 p-4">
          <p class="text-sm text-[var(--ink-2)]">
            Чат с <b>{{ selectedChat?.username }}</b> будет удалён. Выберите, как именно:
          </p>
          <div>
            <UButton
              label="Удалить только у меня"
              color="neutral"
              variant="soft"
              block
              :loading="busy"
              @click="handleDeleteForMe"
            />
            <p class="mt-1 text-xs text-[var(--ink-2)]">
              Собеседник ничего не теряет - чат и сообщения остаются у него.
            </p>
          </div>
          <div>
            <UButton
              label="Удалить для всех"
              color="error"
              variant="solid"
              block
              :loading="busy"
              @click="handleDeleteForEveryone"
            />
            <p class="mt-1 text-xs text-[var(--err)]">
              Необратимо стирает переписку с обеих сторон.
            </p>
          </div>
          <UButton label="Отмена" color="neutral" variant="ghost" block @click="isDeleteModalOpen = false" />
        </div>
      </template>
    </UModal>
  </div>
</template>
