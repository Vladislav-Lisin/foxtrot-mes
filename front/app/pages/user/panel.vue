<script setup lang="ts">
import UserAccountStatusPanel from "~/components/accountSettings/UserAccountStatusPanel.vue";
import DialogWindow from "~/components/chat/DialogWindow.vue";
import ChatSidebar from "~/components/chatNavigation/ChatSidebar.vue";
import CommunityChannelView from "~/components/communities/CommunityChannelView.vue";
import CommunityVoiceControls from "~/components/communities/CommunityVoiceControls.vue";
import CommunityMembersPanel from "~/components/communities/CommunityMembersPanel.vue";
import { navigateTo } from "#app";

const { user, isAuthReady } = useUserState();
const { activeFilter } = useChats();
const { selected: selectedCommunity } = useCommunities();
const isSidebarOpen = ref(false);

const closeSidebar = () => {
  isSidebarOpen.value = false;
};

const openSidebar = () => {
  isSidebarOpen.value = true;
};

watch(
  () => isAuthReady.value,
  (ready) => {
    if (!ready) return;

    if (!user.value) {
      navigateTo("/authorization");
    }
  },
  { immediate: true }
);

watch(
  () => user.value?.id,
  () => {
    isSidebarOpen.value = false;
  }
);
</script>

<template>
  <div class="relative flex h-dvh gap-2.5 overflow-hidden p-2.5">
    <div
      v-if="isSidebarOpen"
      class="absolute inset-0 z-30 bg-[var(--scrim)] md:hidden"
      @click="closeSidebar"
    />

    <aside
      class="ft-panel-sidebar absolute inset-y-2 left-2 z-40 flex h-auto min-h-0 w-[min(85vw,23rem)] max-w-[23rem] flex-col overflow-hidden rounded-[24px] border border-[var(--rule)] transition-transform duration-200 md:static md:inset-auto md:z-auto md:w-auto md:max-w-[23rem] md:min-w-[17rem] md:flex-[0_0_26%] md:translate-x-0"
      :class="isSidebarOpen ? 'translate-x-0' : '-translate-x-full md:translate-x-0'"
    >
      <div class="flex shrink-0 items-center justify-between border-b border-[var(--rule)] px-4 py-3 md:hidden">
        <span class="text-sm font-semibold text-[var(--ink-1)]">Навигация</span>
        <UButton
          color="primary"
          variant="ghost"
          icon="i-lucide-x"
          aria-label="Закрыть панель"
          @click="closeSidebar"
        />
      </div>

      <ChatSidebar class="min-h-0 flex-1" @chat-selected="closeSidebar" />
      <ClientOnly><CommunityVoiceControls /></ClientOnly>
      <UserAccountStatusPanel />
    </aside>

    <!-- Диалог зависит от пользователя (обои, аватарки, статусы), который на сервере ещё не
         загружен - рендерим только в браузере, иначе после F5 остаётся серверный вид без фона. -->
    <ClientOnly>
      <DialogWindow
        v-if="activeFilter !== 'servers' || !selectedCommunity"
        class="relative min-h-0 min-w-0 flex-1"
        :show-sidebar-toggle="true"
        @open-sidebar="openSidebar"
      />
      <CommunityChannelView v-else @open-sidebar="openSidebar" />
      <CommunityMembersPanel v-if="activeFilter === 'servers' && selectedCommunity" />
      <template #fallback>
        <div class="relative min-h-0 min-w-0 flex-1 rounded-xl bg-[var(--paper-2)]" />
      </template>
    </ClientOnly>
  </div>
</template>
