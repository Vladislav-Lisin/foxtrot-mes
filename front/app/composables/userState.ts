export interface User {
  id: string
  username: string
  tag: string
  avatarUrl: string | null
  platformRole?: "USER" | "ADMIN"
  // Короткий статус вида "в отпуске до 15 числа" - виден везде, не только в своём профиле.
  statusText?: string | null
  // Постоянное описание профиля ("о себе")
  bio?: string | null
  // Фон по умолчанию для всех чатов (фон конкретного чата важнее)
  defaultBackgroundUrl?: string | null
}

// Время последнего локального изменения пользователя. Фоновое обновление не должно
// перезаписывать данные, если пользователь успел поменять их, пока его запрос был в пути.
let lastUserWriteAt = 0;

export const useUserState = () => {
  const user = useState<User | null>("user", () => null);
  const token = useState<string | null>("token", () => null);
  const isAuthReady = useState("auth_ready", () => false);

  const setUser = (u: User) => {
    lastUserWriteAt = Date.now();
    user.value = u;
  };

  const userWrittenSince = (ts: number) => lastUserWriteAt > ts;

  const setToken = (value: string | null) => {
    token.value = value;
  };

  const clearUser = () => {
    user.value = null;
  };

  const clearAuth = () => {
    user.value = null;
    setToken(null);
  };

  return {
    user,
    userWrittenSince,
    token,
    isAuthReady,
    setUser,
    setToken,
    clearUser,
    clearAuth,
  };
};
