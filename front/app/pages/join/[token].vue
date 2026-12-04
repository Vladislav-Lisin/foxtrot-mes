<script setup lang="ts">
import { previewGroupInvite, joinGroupByInvite, type GroupInvitePreview } from "~/api/chats";
import { mediaUrl } from "~/api/apiBase";

definePageMeta({ middleware: "auth" });

const route = useRoute();
const token = computed(() => String(route.params.token));
const { openChatFromDto } = useChats();

const preview = ref<GroupInvitePreview | null>(null);
const errorMessage = ref<string | null>(null);
const isJoining = ref(false);

onMounted(async () => {
  try {
    preview.value = await previewGroupInvite(token.value);
  } catch (e) {
    errorMessage.value = e instanceof Error ? e.message : "Ссылка-приглашение недействительна";
  }
});

const join = async () => {
  isJoining.value = true;
  errorMessage.value = null;
  try {
    const dto = await joinGroupByInvite(token.value);
    await openChatFromDto(dto);
    await navigateTo("/user/panel");
  } catch (e) {
    errorMessage.value = e instanceof Error ? e.message : "Не удалось вступить в группу";
  } finally {
    isJoining.value = false;
  }
};
</script>

<template>
  <div class="flex min-h-[60vh] items-center justify-center p-4">
    <UPageCard class="w-full max-w-sm border-[var(--rule)] bg-[var(--paper-3)]">
      <div class="flex flex-col items-center gap-4 text-center">
        <template v-if="preview">
          <img
            v-if="preview.avatarUrl"
            :src="mediaUrl(preview.avatarUrl) ?? ''"
            class="h-20 w-20 rounded-full object-cover"
            alt=""
          >
          <div v-else class="flex h-20 w-20 items-center justify-center rounded-full bg-[var(--paper-4)]">
            <UIcon name="i-lucide-users" class="h-9 w-9 text-[var(--ink-2)]" />
          </div>
          <div>
            <div class="text-lg font-semibold text-[var(--ink-1)]">
              {{ preview.title }}
            </div>
            <div class="text-sm text-[var(--ink-2)]">
              {{ preview.memberCount }} участников
            </div>
          </div>
          <p v-if="preview.alreadyMember" class="text-sm text-[var(--ink-2)]">
            Вы уже в этой группе.
          </p>
          <UButton
            v-else
            block
            color="primary"
            label="Вступить в группу"
            :loading="isJoining"
            @click="join"
          />
        </template>
        <p v-else-if="!errorMessage" class="text-sm text-[var(--ink-2)]">
          Проверяем ссылку...
        </p>
        <p v-if="errorMessage" class="text-sm text-[var(--err)]">
          {{ errorMessage }}
        </p>
        <UButton variant="link" color="neutral" label="В список чатов" @click="navigateTo('/user/panel')" />
      </div>
    </UPageCard>
  </div>
</template>
