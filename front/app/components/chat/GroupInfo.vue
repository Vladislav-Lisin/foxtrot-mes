<script setup lang="ts">
import type { DropdownMenuItem } from "@nuxt/ui";
import type { GroupMemberUI, ChatPreviewUI } from "~/composables/useChats";

const emit = defineEmits<{
  close: []
}>();

const {
  selectedChat,
  chatPreviews,
  addMemberToGroup,
  leaveGroup,
  removeMemberFromGroup,
  setMemberAdmin,
  changeGroupAvatar,
  changeGroupCover,
  resetGroupAvatar,
  createInvite,
} = useChats();
const { user } = useUserState();
const toast = useToast();

const tag = ref("");
const busy = ref(false);
const isAddOpen = ref(false);
const crop = shallowRef<{ file: File; chat: ChatPreviewUI; wide: boolean } | null>(null);
const coverInput = ref<HTMLInputElement | null>(null);
const avatarInput = ref<HTMLInputElement | null>(null);

const normalizeId = (raw: unknown) =>
  typeof raw === "string" ? raw.trim().toLowerCase().replace(/-/g, "") : "";

const myId = computed(() => normalizeId(user.value?.id));
const isOwner = computed(() => selectedChat.value?.myRole === "owner");
const isAdmin = computed(() => selectedChat.value?.myRole === "owner" || selectedChat.value?.myRole === "admin");
const memberCount = computed(() => selectedChat.value?.members?.length ?? 0);
const onlineCount = computed(() => (selectedChat.value?.members ?? []).filter(m => m.online).length);

const roleLabel = (role: string) => (role === "owner" ? "создатель" : role === "admin" ? "админ" : "");

// Порядок: создатель, админы, остальные (как в списке участников с сервера)
const members = computed(() => selectedChat.value?.members ?? []);
const memberIds = computed(() => new Set(members.value.map(m => normalizeId(m.id))));

// Недавние собеседники: личные чаты по времени последнего сообщения, кого ещё нет в группе
const recentContacts = computed<ChatPreviewUI[]>(() =>
  chatPreviews.value
    .filter(p => !p.group && !p.saved && p.partnerId && !memberIds.value.has(normalizeId(p.partnerId)))
    .sort((a, b) => (Date.parse(b.lastMessageAt ?? "") || 0) - (Date.parse(a.lastMessageAt ?? "") || 0))
    .slice(0, 10)
);

const canRemove = (m: GroupMemberUI) =>
  isAdmin.value && m.role !== "owner" && normalizeId(m.id) !== myId.value && (isOwner.value || m.role === "member");

const canToggleAdmin = (m: GroupMemberUI) =>
  isOwner.value && m.role !== "owner" && normalizeId(m.id) !== myId.value;

const memberMenu = (m: GroupMemberUI): DropdownMenuItem[][] => {
  const items: DropdownMenuItem[] = [];
  if (canToggleAdmin(m)) {
    items.push(m.role === "admin"
      ? { label: "Снять права админа", icon: "i-lucide-shield-off", onSelect: () => toggleAdmin(m, false) }
      : { label: "Сделать админом", icon: "i-lucide-shield-check", onSelect: () => toggleAdmin(m, true) });
  }
  if (canRemove(m)) {
    items.push({ label: "Удалить из группы", icon: "i-lucide-user-x", color: "error" as const, onSelect: () => removeMember(m) });
  }
  return [items];
};

const run = async (action: () => Promise<void>, errorTitle: string) => {
  busy.value = true;
  try {
    await action();
  } catch (e) {
    toast.add({ title: errorTitle, description: e instanceof Error ? e.message : String(e), color: "error" });
  } finally {
    busy.value = false;
  }
};

const addByTag = async () => {
  const chat = selectedChat.value;
  const value = tag.value.trim();
  if (!chat || !value) return;
  await run(async () => {
    await addMemberToGroup(chat, value);
    tag.value = "";
    toast.add({ title: "Участник добавлен", color: "success" });
  }, "Не удалось добавить участника");
};

const addContact = async (contact: ChatPreviewUI) => {
  const chat = selectedChat.value;
  if (!chat || !contact.userTag) return;
  await run(async () => {
    await addMemberToGroup(chat, contact.userTag);
    toast.add({ title: `${contact.username} добавлен(а)`, color: "success" });
  }, "Не удалось добавить участника");
};

const copyInvite = async () => {
  const chat = selectedChat.value;
  if (!chat) return;
  await run(async () => {
    const link = await createInvite(chat);
    try {
      await navigator.clipboard.writeText(link);
      toast.add({ title: "Ссылка скопирована", description: "Она одноразовая: открыть её может только один человек", color: "success" });
    } catch {
      toast.add({ title: "Ссылка-приглашение", description: link, color: "success" });
    }
  }, "Не удалось создать ссылку");
};

const removeMember = (m: GroupMemberUI) => {
  const chat = selectedChat.value;
  if (!chat) return;
  run(async () => {
    await removeMemberFromGroup(chat, m.id);
  }, "Не удалось удалить участника");
};

const toggleAdmin = (m: GroupMemberUI, admin: boolean) => {
  const chat = selectedChat.value;
  if (!chat) return;
  run(async () => {
    await setMemberAdmin(chat, m.id, admin);
  }, "Не удалось изменить права");
};

const pickImage = (event: Event, wide: boolean) => {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = "";
  const chat = selectedChat.value;
  if (!file || !chat) return;
  crop.value = { file, chat, wide };
};

const saveCrop = (file: File) => {
  const pending = crop.value;
  crop.value = null;
  if (!pending) return;
  if (pending.wide) void run(() => changeGroupCover(pending.chat, file), "Не удалось изменить обложку");
  else void run(() => changeGroupAvatar(pending.chat, file), "Не удалось поменять фото группы");
};

const removeAvatar = () => {
  const chat = selectedChat.value;
  if (!chat) return;
  run(async () => {
    await resetGroupAvatar(chat);
  }, "Не удалось убрать фото");
};

const avatarMenu = computed<DropdownMenuItem[][]>(() => [[
  { label: "Выбрать фото", icon: "i-lucide-image-plus", onSelect: () => avatarInput.value?.click() },
  ...(selectedChat.value?.avatar
    ? [{ label: "Убрать фото", icon: "i-lucide-image-off", color: "error" as const, onSelect: removeAvatar }]
    : []),
]]);

const leave = async () => {
  const chat = selectedChat.value;
  if (!chat) return;
  await run(async () => {
    await leaveGroup(chat);
    emit("close");
    toast.add({ title: "Вы вышли из группы", color: "success" });
  }, "Не удалось выйти из группы");
};
</script>

<template>
  <div v-if="selectedChat" class="flex max-h-[85dvh] flex-col gap-4 overflow-y-auto p-6">
    <ImageCrop :file="crop?.file ?? null" :wide="crop?.wide" @close="crop = null" @crop="saveCrop" />
    <img v-if="selectedChat.groupCoverUrl" :src="selectedChat.groupCoverUrl" class="aspect-video w-full rounded-xl object-cover" alt="Обложка группы">
    <div v-if="isAdmin" class="flex flex-wrap justify-center gap-2">
      <input ref="coverInput" type="file" accept="image/png,image/jpeg,image/webp,image/gif" class="hidden" @change="pickImage($event, true)">
      <UButton label="Изменить обложку" icon="i-lucide-image-plus" color="neutral" variant="soft" :disabled="busy" @click="coverInput?.click()" />
      <UButton v-if="selectedChat.groupCoverUrl" label="Удалить обложку" color="neutral" variant="ghost" :disabled="busy" @click="run(() => changeGroupCover(selectedChat!), 'Не удалось удалить обложку')" />
    </div>
    <div class="flex shrink-0 flex-col items-center gap-2">
      <div class="relative">
        <img
          v-if="selectedChat.avatar"
          :src="selectedChat.avatar"
          class="h-20 w-20 rounded-full object-cover"
          alt=""
        >
        <div v-else class="flex h-20 w-20 items-center justify-center rounded-full bg-[var(--paper-4)]">
          <UIcon name="i-lucide-users" class="h-9 w-9 text-[var(--ink-2)]" />
        </div>
        <input
          ref="avatarInput"
          type="file"
          accept="image/png,image/jpeg,image/webp,image/gif"
          class="hidden"
          @change="pickImage($event, false)"
        >
        <UDropdownMenu v-if="isAdmin" :items="avatarMenu">
          <UButton
            size="xs"
            color="neutral"
            icon="i-lucide-camera"
            class="absolute -bottom-1 -right-1"
            aria-label="Изменить фото группы"
            :loading="busy"
          />
        </UDropdownMenu>
      </div>
      <div class="text-xl font-semibold">
        {{ selectedChat.username }}
      </div>
    </div>

    <div class="flex shrink-0 items-center justify-between">
      <span class="text-sm text-[var(--ink-2)]">
        {{ memberCount }} участников<template v-if="memberCount > 1">, {{ onlineCount }} в сети</template>
      </span>
      <UPopover v-if="!selectedChat.leftGroup" v-model:open="isAddOpen">
        <UButton
          size="sm"
          variant="soft"
          color="primary"
          icon="i-lucide-user-plus"
          aria-label="Добавить участников"
        />
        <template #content>
          <div class="w-72 space-y-3 p-3">
            <div class="text-xs uppercase tracking-wide text-[var(--ink-3)]">
              Недавние собеседники
            </div>
            <ul v-if="recentContacts.length" class="max-h-56 space-y-1 overflow-y-auto">
              <li
                v-for="contact in recentContacts"
                :key="contact.partnerId"
                class="flex items-center justify-between gap-2"
              >
                <span class="min-w-0 truncate text-sm">
                  {{ contact.username }} <span class="text-[var(--ink-3)]">@{{ contact.userTag }}</span>
                </span>
                <UButton size="xs" color="primary" variant="soft" label="Добавить" :loading="busy" @click="addContact(contact)" />
              </li>
            </ul>
            <p v-else class="text-sm text-[var(--ink-3)]">
              Нет недавних собеседников
            </p>

            <div class="flex gap-2">
              <UInput v-model="tag" size="sm" class="flex-1" placeholder="@тег" @keyup.enter="addByTag" />
              <UButton size="sm" color="primary" label="Добавить" :disabled="!tag.trim()" :loading="busy" @click="addByTag" />
            </div>

            <UButton
              block
              size="sm"
              color="neutral"
              variant="soft"
              icon="i-lucide-link"
              label="Скопировать ссылку-приглашение"
              :loading="busy"
              @click="copyInvite"
            />
            <p class="text-xs text-[var(--ink-3)]">
              Ссылка одноразовая: открыть её может только один человек.
            </p>
          </div>
        </template>
      </UPopover>
    </div>

    <ChatMediaTabs :chat-id="selectedChat.chatId ?? ''" with-members class="min-h-[18rem]">
      <template #members>
        <ul class="space-y-2">
          <li
            v-for="member in members"
            :key="member.id"
            class="flex items-center gap-3 rounded-lg border border-[var(--rule)] px-3 py-2"
          >
            <img :src="member.avatar || '/ava.jpg'" class="h-9 w-9 rounded-full object-cover" alt="">
            <div class="min-w-0 flex-1">
              <div class="flex items-center gap-2">
                <span class="truncate text-sm font-medium">{{ member.username }}</span>
                <span
                  v-if="roleLabel(member.role)"
                  class="shrink-0 rounded bg-[var(--accent-soft)] px-1.5 text-[10px] text-[var(--accent)]"
                >{{ roleLabel(member.role) }}</span>
              </div>
              <div class="truncate text-xs text-[var(--ink-2)]">
                @{{ member.tag }}
              </div>
            </div>
            <UDropdownMenu v-if="canRemove(member) || canToggleAdmin(member)" :items="memberMenu(member)">
              <UButton icon="i-lucide-ellipsis-vertical" size="xs" variant="ghost" color="neutral" aria-label="Действия с участником" />
            </UDropdownMenu>
          </li>
        </ul>
      </template>
    </ChatMediaTabs>

    <p v-if="selectedChat.leftGroup" class="shrink-0 text-center text-sm text-[var(--ink-2)]">
      Вы больше не участник группы. Чтобы убрать её из списка, удалите чат.
    </p>
    <UButton
      v-else
      class="shrink-0 justify-center"
      color="error"
      variant="soft"
      icon="i-lucide-log-out"
      label="Выйти из группы"
      :loading="busy"
      @click="leave"
    />
  </div>
</template>
