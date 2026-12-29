<script setup lang="ts">
import { mediaUrl } from "~/api/apiBase";
defineProps<{ url: string }>();
</script>

<template>
  <audio :src="mediaUrl(url) ?? undefined" controls preload="none" aria-label="Голосовое сообщение"
         class="block h-10 w-64 max-w-full" />
</template>
