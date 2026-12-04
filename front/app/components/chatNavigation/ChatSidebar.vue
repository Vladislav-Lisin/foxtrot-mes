<script setup lang="ts">
import UserList from "./UserList.vue";
import ChatFilteringPanel from "./ChatFilteringPanel.vue";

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
  </div>
</template>
