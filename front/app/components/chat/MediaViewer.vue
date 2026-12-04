<script setup lang="ts">
import { mediaUrl } from "~/api/apiBase";
import type { AttachmentType } from "~/types/chat";

defineProps<{
  item: { url: string, type: AttachmentType } | null
}>();

const emit = defineEmits<{
  close: []
}>();

// Esc закрывает просмотр, как и в обычных галереях
const onKeydown = (event: KeyboardEvent) => {
  if (event.key === "Escape") emit("close");
};
onMounted(() => window.addEventListener("keydown", onKeydown));
onBeforeUnmount(() => window.removeEventListener("keydown", onKeydown));
</script>

<template>
  <Teleport to="body">
    <div
      v-if="item"
      class="fixed inset-0 z-[200] flex items-center justify-center bg-black/90 p-4"
      @click.self="emit('close')"
    >
      <UButton
        class="absolute right-4 top-4"
        color="neutral"
        variant="solid"
        icon="i-lucide-x"
        aria-label="Закрыть"
        @click="emit('close')"
      />
      <img
        v-if="item.type === 'IMAGE'"
        :src="mediaUrl(item.url) ?? ''"
        class="max-h-[92vh] max-w-[92vw] rounded-lg object-contain"
        alt=""
      >
      <video
        v-else
        :src="mediaUrl(item.url) ?? ''"
        controls
        autoplay
        class="max-h-[92vh] max-w-[92vw] rounded-lg"
      />
    </div>
  </Teleport>
</template>
