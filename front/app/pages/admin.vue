<script setup lang="ts">
import { apiBase } from "~/api/apiBase";
import { secureFetch } from "~/api/auth";
import { extractErrorMessage } from "~/api/apiError";

type AdminUser = { id: string; username: string; email: string; tag: string; blocked: boolean; online: boolean; lastSeen: string | null; sentMessages: number; conferences: number };
type Channel = { id: string; communityId: string; communityName: string; name: string; type: string; publicAccess: boolean; blocked: boolean };
type Message = { id: string; senderId: string; content: string; createdAt: string };
const session = ref("");
const password = ref("");
const error = ref("");
const busy = ref(false);
const overview = ref({ totalUsers: 0, onlineUsers: 0 });
const users = ref<AdminUser[]>([]);
const total = ref(0);
const page = ref(0);
const query = ref("");
const range = ref<"day" | "week" | "month">("day");
const activity = ref<Array<{ hour: string; activeUsers: number }>>([]);
const selectedUser = ref<AdminUser | null>(null);
const channels = ref<Channel[]>([]);
const selectedChannel = ref<Channel | null>(null);
const messages = ref<Message[]>([]);
const messagePage = ref(0);

async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const headers = new Headers(options.headers);
  if (session.value) headers.set("X-Admin-Session", session.value);
  const response = await secureFetch(`${apiBase()}/admin${path}`, { ...options, headers });
  if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось выполнить запрос"));
  return response.status === 204 ? undefined as T : await response.json() as T;
}
async function perform(action: () => Promise<void>) {
  busy.value = true; error.value = "";
  try { await action(); } catch (e) { error.value = e instanceof Error ? e.message : "Не удалось выполнить запрос"; }
  finally { busy.value = false; }
}
async function loadUsers() {
  const result = await request<{ items: AdminUser[]; total: number }>(`/users?page=${page.value}&size=20&q=${encodeURIComponent(query.value)}`);
  users.value = result.items; total.value = result.total;
}
async function loadActivity() { activity.value = await request(`/activity?range=${range.value}`); }
async function login() {
  await perform(async () => {
    session.value = (await request<{ session: string }>("/access", { method: "POST", body: JSON.stringify({ password: password.value }) })).session;
    password.value = "";
    [overview.value] = await Promise.all([request<typeof overview.value>("/overview"), loadUsers(), loadActivity()]);
  });
}
async function chooseUser(user: AdminUser) {
  selectedUser.value = user; selectedChannel.value = null; messages.value = [];
  await perform(async () => { channels.value = await request(`/users/${user.id}/channels`); });
}
async function changeUserBlock(user: AdminUser) {
  await perform(async () => {
    await request(`/users/${user.id}/block`, { method: "PUT", body: JSON.stringify({ blocked: !user.blocked }) });
    await loadUsers();
    if (selectedUser.value?.id === user.id) selectedUser.value = users.value.find(item => item.id === user.id) ?? null;
  });
}
async function changeChannelBlock(channel: Channel) {
  await perform(async () => {
    await request(`/channels/${channel.id}/block`, { method: "PUT", body: JSON.stringify({ blocked: !channel.blocked }) });
    if (selectedUser.value) channels.value = await request(`/users/${selectedUser.value.id}/channels`);
  });
}
async function showMessages(channel: Channel, nextPage = 0) {
  selectedChannel.value = channel; messagePage.value = nextPage;
  await perform(async () => { messages.value = await request(`/channels/${channel.id}/messages?page=${nextPage}`); });
}
const chart = computed(() => {
  const count = range.value === "day" ? 24 : range.value === "week" ? 168 : 720;
  const end = Math.floor(Date.now() / 3600000) * 3600000;
  const map = new Map(activity.value.map(item => [Date.parse(item.hour), item.activeUsers]));
  const values = Array.from({ length: count }, (_, i) => ({ hour: new Date(end - (count - 1 - i) * 3600000), count: map.get(end - (count - 1 - i) * 3600000) ?? 0 }));
  const max = Math.max(1, ...values.map(value => value.count));
  return { values, max, points: values.map((value, i) => `${i * 1000 / Math.max(1, count - 1)},${110 - value.count * 100 / max}`).join(" ") };
});
</script>

<template>
  <main class="min-h-dvh bg-[var(--paper-0)] px-4 py-6 text-[var(--ink-1)] sm:px-8">
    <div class="mx-auto max-w-7xl">
      <header class="mb-7 flex flex-wrap items-center justify-between gap-4">
        <div><NuxtLink to="/user/panel" class="text-sm text-[var(--accent)]">← Вернуться в Foxtrot</NuxtLink><h1 class="mt-2 text-2xl font-semibold">Администрирование</h1></div>
        <UButton v-if="session" color="neutral" variant="soft" label="Закрыть панель" @click="session = ''" />
      </header>
      <p v-if="error" role="alert" class="mb-4 rounded-lg bg-[var(--err-soft)] p-3 text-sm text-[var(--err)]">{{ error }}</p>
      <form v-if="!session" class="ft-admin-glass mx-auto mt-16 max-w-md space-y-4 rounded-2xl p-6" @submit.prevent="login">
        <h2 class="text-lg font-semibold">Подтверждение администратора</h2>
        <p class="text-sm text-[var(--ink-2)]">Войдите под аккаунтом администратора и введите дополнительный пароль.</p>
        <label class="block text-sm font-medium" for="admin-password">Пароль администратора</label>
        <input id="admin-password" v-model="password" type="password" required autocomplete="current-password" class="w-full rounded-lg border border-[var(--rule)] bg-[var(--paper-2)] px-3 py-2">
        <UButton type="submit" label="Открыть панель" block :loading="busy" />
      </form>
      <template v-else>
        <div class="mb-4 grid gap-3 sm:grid-cols-2">
          <div class="ft-admin-glass rounded-xl p-5"><p class="text-sm text-[var(--ink-2)]">Пользователей</p><p class="mt-1 text-3xl font-semibold tabular-nums">{{ overview.totalUsers }}</p></div>
          <div class="ft-admin-glass rounded-xl p-5"><p class="text-sm text-[var(--ink-2)]">Сейчас онлайн</p><p class="mt-1 text-3xl font-semibold tabular-nums">{{ overview.onlineUsers }}</p></div>
        </div>
        <section class="ft-admin-glass mb-4 rounded-xl p-5">
          <div class="flex flex-wrap items-center justify-between gap-3"><div><h2 class="font-semibold">Активность пользователей</h2><p class="text-xs text-[var(--ink-2)]">Уникальные пользователи за каждый час. История собирается с момента включения статистики.</p></div><div class="flex gap-1" role="group" aria-label="Период"><UButton v-for="item in (['day','week','month'] as const)" :key="item" :label="item === 'day' ? 'День' : item === 'week' ? 'Неделя' : 'Месяц'" :variant="range === item ? 'solid' : 'ghost'" size="sm" @click="range = item; perform(loadActivity)" /></div></div>
          <div class="mt-5 h-40" :aria-label="`Активные пользователи по часам, максимум ${chart.max}`" role="img"><svg class="h-full w-full overflow-visible" viewBox="0 0 1000 120" preserveAspectRatio="none" aria-hidden="true"><line x1="0" y1="110" x2="1000" y2="110" stroke="var(--rule-strong)" /><polyline :points="chart.points" fill="none" stroke="var(--accent)" stroke-width="2" vector-effect="non-scaling-stroke" /></svg></div>
          <div class="mt-2 flex justify-between text-xs text-[var(--ink-3)]"><span>{{ chart.values[0]?.hour.toLocaleString('ru-RU') }}</span><span>{{ chart.values[chart.values.length - 1]?.hour.toLocaleString('ru-RU') }}</span></div>
        </section>
        <div class="grid gap-4 lg:grid-cols-[minmax(0,1.1fr)_minmax(0,1fr)]">
          <section class="ft-admin-glass min-w-0 rounded-xl p-5"><div class="flex flex-wrap items-center justify-between gap-3"><h2 class="font-semibold">Пользователи <span class="text-[var(--ink-3)]">{{ total }}</span></h2><form class="flex gap-2" @submit.prevent="page = 0; perform(loadUsers)"><input v-model="query" aria-label="Поиск пользователей" placeholder="Имя или email" class="min-w-0 rounded-lg border border-[var(--rule)] bg-[var(--paper-2)] px-3 py-1.5 text-sm"><UButton type="submit" icon="i-lucide-search" aria-label="Найти" /></form></div>
            <div class="mt-4 divide-y divide-[var(--rule)]"><div v-for="person in users" :key="person.id" class="flex items-center gap-3 py-3"><button class="min-w-0 flex-1 text-left" @click="chooseUser(person)"><span class="block truncate font-medium">{{ person.username }} <span v-if="person.online" class="text-xs text-[var(--ok)]">● онлайн</span></span><span class="block truncate text-xs text-[var(--ink-2)]">{{ person.email }}</span><span class="mt-1 block text-xs text-[var(--ink-3)]">Сообщений: {{ person.sentMessages }} · Конференций: {{ person.conferences }}</span></button><UButton :label="person.blocked ? 'Разблокировать' : 'Блокировать'" :color="person.blocked ? 'neutral' : 'error'" variant="soft" size="xs" @click="changeUserBlock(person)" /></div></div>
            <div class="mt-4 flex items-center justify-between text-sm text-[var(--ink-2)]"><UButton label="Назад" variant="ghost" :disabled="page === 0" @click="page--; perform(loadUsers)" /><span>{{ page + 1 }} / {{ Math.max(1, Math.ceil(total / 20)) }}</span><UButton label="Вперёд" variant="ghost" :disabled="(page + 1) * 20 >= total" @click="page++; perform(loadUsers)" /></div>
          </section>
          <section class="ft-admin-glass min-w-0 rounded-xl p-5"><h2 class="font-semibold">{{ selectedUser ? `Серверы и каналы: ${selectedUser.username}` : 'Каналы пользователя' }}</h2><p v-if="!selectedUser" class="mt-3 text-sm text-[var(--ink-2)]">Выберите пользователя, чтобы посмотреть его серверы.</p><p v-else-if="!channels.length" class="mt-3 text-sm text-[var(--ink-2)]">У пользователя нет серверов.</p><div v-for="channel in channels" :key="channel.id" class="flex items-center gap-2 border-b border-[var(--rule)] py-3"><button class="min-w-0 flex-1 text-left" @click="showMessages(channel)"><span class="block truncate text-sm font-medium">{{ channel.communityName }} / {{ channel.name }}</span><span class="text-xs text-[var(--ink-3)]">{{ channel.type === 'VOICE' ? 'Голосовой' : 'Текстовый' }} · {{ channel.publicAccess ? 'Открытый сервер' : 'Закрытый сервер' }}</span></button><UButton :label="channel.blocked ? 'Разблокировать' : 'Блокировать'" :color="channel.blocked ? 'neutral' : 'error'" variant="soft" size="xs" @click="changeChannelBlock(channel)" /></div>
            <div v-if="selectedChannel" class="mt-5"><h3 class="font-medium">Сообщения: {{ selectedChannel.name }}</h3><p v-if="!messages.length" class="mt-2 text-sm text-[var(--ink-2)]">Сообщений нет.</p><div v-for="message in messages" :key="message.id" class="mt-2 rounded-lg bg-[var(--paper-2)] p-3 text-sm"><p class="break-words whitespace-pre-wrap">{{ message.content }}</p><p class="mt-1 text-xs text-[var(--ink-3)]">{{ message.senderId }} · {{ new Date(message.createdAt).toLocaleString('ru-RU') }}</p></div><div class="mt-2 flex gap-2"><UButton label="Новые" variant="ghost" :disabled="messagePage === 0" @click="showMessages(selectedChannel!, messagePage - 1)" /><UButton label="Старые" variant="ghost" :disabled="messages.length < 100" @click="showMessages(selectedChannel!, messagePage + 1)" /></div></div>
          </section>
        </div>
      </template>
    </div>
  </main>
</template>
