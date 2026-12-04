<script setup lang="ts">
const { incomingCall, acceptIncomingCall, dismissIncomingCall } = useCall();
const { chatPreviews } = useChats();
const toast = useToast();

const accepting = ref(false);

// Для 1:1 чата звонящий - это партнёр в том самом чате; для standalone-звонка (chatId
// нет) ищем по ownerId среди уже известных партнёров, фолбэк - короткий id.
const caller = computed(() => {
  const call = incomingCall.value;
  if (!call) return null;
  const byChat = call.chatId ? chatPreviews.value.find(p => p.chatId === call.chatId) : null;
  if (byChat) return byChat;
  return chatPreviews.value.find(p => p.partnerId === call.ownerId) ?? null;
});

const callerName = computed(() => {
  const call = incomingCall.value;
  if (!call) return "";
  return caller.value?.username ?? `Пользователь ${call.ownerId.slice(0, 8)}`;
});

const accept = async () => {
  const callId = incomingCall.value?.callId;
  if (!callId) return;

  accepting.value = true;
  try {
    await acceptIncomingCall();
    await navigateTo(`/call/${callId}`);
  } catch (e) {
    toast.add({
      title: "Не удалось подключиться к звонку",
      description: e instanceof Error ? e.message : String(e),
      color: "error",
    });
  } finally {
    accepting.value = false;
  }
};
</script>

<template>
  <div
    v-if="incomingCall"
    class="fixed inset-x-0 top-4 z-40 mx-auto flex w-[min(92vw,26rem)] items-center gap-3 rounded-xl border border-[var(--rule-strong)] border-l-[3px] border-l-[var(--accent)] bg-[var(--paper-3)] p-2.5 shadow-[var(--shadow-2)]"
    role="dialog"
    :aria-label="`Входящий звонок от ${callerName}`"
  >
    <span class="avatar relative h-11 w-11 shrink-0 overflow-hidden rounded-full bg-[var(--paper-4)]">
      <img
        v-if="caller?.avatar"
        :src="caller.avatar"
        class="h-11 w-11 object-cover"
        alt=""
      >
      <UIcon v-else name="i-lucide-user-round" class="m-auto h-5 w-5 text-[var(--ink-2)]" />
    </span>

    <div class="min-w-0 flex-1">
      <div class="flex items-center gap-1.5 text-[11px] font-semibold text-[var(--accent)]">
        <span class="h-1.5 w-1.5 rounded-full bg-[var(--accent)]" />
        Входящий звонок
      </div>
      <div class="truncate text-sm font-bold text-[var(--ink-1)]">
        {{ callerName }}
      </div>
      <div class="truncate text-xs text-[var(--ink-2)]">
        {{ incomingCall.chatId ? "Личный звонок" : "Конференция" }}
      </div>
    </div>

    <div class="flex shrink-0 gap-1.5">
      <UButton
        color="success"
        variant="solid"
        icon="i-lucide-phone"
        label="Принять"
        :loading="accepting"
        aria-label="Принять звонок"
        @click="accept"
      />
      <UButton
        color="neutral"
        variant="outline"
        icon="i-lucide-phone-off"
        label="Скрыть"
        aria-label="Скрыть уведомление о звонке"
        @click="dismissIncomingCall"
      />
    </div>
  </div>
</template>
