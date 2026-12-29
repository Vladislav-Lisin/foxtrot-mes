<script setup lang="ts">
import { apiBase, mediaUrl } from "~/api/apiBase";
import { uploadVoice } from "~/api/voice";
import { secureFetch } from "~/api/auth";
import { extractErrorMessage } from "~/api/apiError";
type Message = { id: string; senderId: string; content: string; createdAt: string; attachmentUrl?: string; attachmentType?: string; attachmentName?: string };
const { activeCall, callNames, isGuest } = useCall();
const { user } = useUserState();
const messages=ref<Message[]>([]), text=ref(""), error=ref(""), busy=ref(false), file=ref<File|null>(null);
let timer: ReturnType<typeof setInterval> | undefined;
const url = computed(() => `${apiBase()}/calls/${activeCall.value?.callId}/messages`);
async function refresh() { if (!activeCall.value || isGuest.value) return; const response=await secureFetch(url.value); if(response.ok) messages.value=await response.json() as Message[]; }
async function sendVoiceMessage(file: File) {
  const callId = activeCall.value?.callId;
  if (!callId || isGuest.value) throw new Error("Чат конференции недоступен");
  await uploadVoice(`/calls/${callId}/messages/voice`, file);
  if (activeCall.value?.callId === callId) void refresh().catch(() => {});
}

async function send() {
  if ((!text.value.trim() && !file.value) || busy.value) return;
  busy.value=true; error.value="";
  try {
    let response: Response;
    if(file.value) { const body=new FormData(); body.append("file",file.value); body.append("content",text.value); response=await secureFetch(`${url.value}/attachment`,{method:"POST",body}); }
    else response=await secureFetch(url.value,{method:"POST",body:JSON.stringify({content:text.value})});
    if(!response.ok) throw new Error(await extractErrorMessage(response,"Не удалось отправить сообщение"));
    text.value=""; file.value=null; await refresh();
  } catch(e) { error.value=e instanceof Error?e.message:"Не удалось отправить сообщение"; }
  finally { busy.value=false; }
}
onMounted(() => { void refresh(); timer=setInterval(() => { void refresh().catch(()=>{}); },3000); });
onBeforeUnmount(() => { if(timer) clearInterval(timer); });
</script>
<template>
  <aside class="flex min-h-0 w-full flex-col border-l border-[var(--rule)] bg-[var(--paper-1)] sm:w-96" aria-label="Чат конференции">
    <h2 class="border-b border-[var(--rule)] px-4 py-3 font-semibold">Чат конференции</h2>
    <p v-if="isGuest" class="p-4 text-sm text-[var(--ink-2)]">Чат доступен участникам с аккаунтом.</p>
    <template v-else>
      <div class="min-h-0 flex-1 space-y-1 overflow-y-auto p-3">
        <p v-if="!messages.length" class="text-sm text-[var(--ink-2)]">Сообщений пока нет.</p>
        <div v-for="message in messages" :key="message.id" class="flex" :class="message.senderId === user?.id ? 'justify-end' : 'justify-start'">
        <div class="relative max-w-[90%] rounded-xl bg-[var(--paper-3)] px-3 py-1.5 text-sm" :class="message.attachmentType === 'IMAGE' ? '!bg-transparent !p-0' : ''">
          <div v-if="message.senderId !== user?.id" class="text-xs font-semibold text-[var(--accent)]">{{ callNames[message.senderId] || 'Участник' }}</div>
          <p v-if="message.content" class="whitespace-pre-wrap break-words">{{ message.content }}<time v-if="!message.attachmentUrl" class="ml-2 inline-block whitespace-nowrap text-[11px] text-[var(--ink-3)]">{{ new Date(message.createdAt).toLocaleTimeString('ru-RU', { hour:'2-digit', minute:'2-digit' }) }}</time></p>
          <img v-if="message.attachmentUrl && message.attachmentType === 'IMAGE'" :src="mediaUrl(message.attachmentUrl) ?? ''" class="max-h-60 rounded-lg" :class="message.content ? 'mt-2' : ''" :alt="message.attachmentName || 'Изображение'">
          <video v-else-if="message.attachmentUrl && message.attachmentType === 'VIDEO'" :src="mediaUrl(message.attachmentUrl) ?? ''" class="mt-2 max-h-60 rounded-lg" controls preload="metadata" />
          <ChatVoiceMessage v-else-if="message.attachmentUrl && message.attachmentType === 'AUDIO'" :url="message.attachmentUrl" class="my-1" />
          <a v-else-if="message.attachmentUrl" :href="mediaUrl(message.attachmentUrl) ?? ''" target="_blank" rel="noopener noreferrer" class="mt-2 block break-all text-[var(--accent)] underline">{{ message.attachmentName || 'Скачать файл' }}</a>
          <time v-if="message.attachmentUrl" class="block text-right text-[11px] text-[var(--ink-3)]" :class="message.attachmentType === 'IMAGE' && !message.content ? 'absolute bottom-1 right-1 rounded-md bg-black/60 px-1.5 py-0.5 !text-white' : ''">{{ new Date(message.createdAt).toLocaleTimeString('ru-RU', { hour:'2-digit', minute:'2-digit' }) }}</time>
        </div>
        </div>
      </div>
      <div class="space-y-2 p-2"><p v-if="error" role="alert" class="text-sm text-[var(--err)]">{{ error }}</p><div v-if="file" class="flex items-center gap-2 text-sm"><span class="min-w-0 flex-1 truncate">{{ file.name }}</span><UButton icon="i-lucide-x" color="neutral" variant="ghost" aria-label="Убрать вложение" @click="file=null" /></div><ChatMessageComposer :key="activeCall?.callId" v-model="text" :send-voice="sendVoiceMessage" :busy="busy" :has-attachment="!!file" @file="file=$event" @submit="send" /></div>
    </template>
  </aside>
</template>
