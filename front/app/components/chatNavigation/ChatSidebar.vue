<script setup lang="ts">
import UserList from "./UserList.vue";
import ChatFilteringPanel from "./ChatFilteringPanel.vue";
const { activeFilter } = useChats();
const isCreateCommunity = useState("create-community-open", () => false);

defineEmits<{
  chatSelected: []
}>();
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3 overflow-hidden bg-transparent p-3">
    <div class="flex shrink-0 flex-col gap-2.5 px-0.5">
      <ChatFilteringPanel />
    </div>
    <div class="min-h-0 flex-1 overflow-y-auto overflow-x-hidden">
      <UserList @chat-selected="$emit('chatSelected')" />
    </div>
    <UButton v-if="activeFilter === 'servers'" label="Создать сервер" color="primary" variant="soft" class="w-full shrink-0 justify-center" @click="isCreateCommunity = true" />
  </div>
</template>
