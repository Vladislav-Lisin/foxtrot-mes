// Время в чатах: всегда 24-часовой формат и локальный часовой пояс пользователя.
const LOCALE = "ru-RU";

const toDate = (v: unknown): Date | null => {
  if (v === null || v === undefined || v === "") return null;
  const d = typeof v === "number" ? new Date(v) : new Date(String(v));
  return Number.isNaN(d.getTime()) ? null : d;
};

const isSameDay = (a: Date, b: Date) =>
  a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();

// Время сообщения: "14:05"
export const formatClock = (v: unknown): string => {
  const d = toDate(v);
  if (!d) return "";
  return d.toLocaleTimeString(LOCALE, { hour: "2-digit", minute: "2-digit", hour12: false });
};

// Ключ дня в локальном часовом поясе - по нему понимаем, что сообщение начинает новый день
export const dayKey = (v: unknown): string | null => {
  const d = toDate(v);
  if (!d) return null;
  return `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`;
};

// Разделитель дня в диалоге: "Сегодня", "Вчера", "5 октября" (с годом, если он не текущий)
export const dayLabel = (v: unknown): string => {
  const d = toDate(v);
  if (!d) return "";
  const now = new Date();
  if (isSameDay(d, now)) return "Сегодня";
  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  if (isSameDay(d, yesterday)) return "Вчера";
  const options: Intl.DateTimeFormatOptions = { day: "numeric", month: "long" };
  if (d.getFullYear() !== now.getFullYear()) options.year = "numeric";
  return d.toLocaleDateString(LOCALE, options);
};

// Время последнего сообщения в списке чатов: сегодня - только время, раньше - дата и время
export const formatChatListTime = (v: unknown): string => {
  const d = toDate(v);
  if (!d) return "";
  const time = formatClock(d);
  if (isSameDay(d, new Date())) return time;
  const date = d.toLocaleDateString(LOCALE, { day: "2-digit", month: "2-digit" });
  return `${date} ${time}`;
};

// Длительность звонка: "02:14" или "1:02:14" для часов
export const formatDuration = (totalSeconds: number): string => {
  const sec = Math.max(0, Math.floor(totalSeconds));
  const h = Math.floor(sec / 3600);
  const m = Math.floor((sec % 3600) / 60);
  const s = sec % 60;
  const pad = (n: number) => String(n).padStart(2, "0");
  return h > 0 ? `${h}:${pad(m)}:${pad(s)}` : `${pad(m)}:${pad(s)}`;
};

// Статус "был в сети": только что / сегодня в 14:05 / вчера в 21:10 / 3 окт в 09:12
export const formatLastSeen = (iso: string | null | undefined): string => {
  const d = toDate(iso);
  if (!d) return "";
  if ((Date.now() - d.getTime()) / 60000 < 1) return "был(а) только что";
  const now = new Date();
  if (isSameDay(d, now)) return `был(а) в ${formatClock(d.getTime())}`;
  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  if (isSameDay(d, yesterday)) return `был(а) вчера в ${formatClock(d.getTime())}`;
  const date = d.toLocaleDateString(LOCALE, { day: "numeric", month: "short" });
  return `был(а) ${date} в ${formatClock(d.getTime())}`;
};
