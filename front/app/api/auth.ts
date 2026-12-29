import { deriveCredentials } from "../utils/privateCrypto";
import { apiBase } from "./apiBase";
import { extractErrorMessage } from "./apiError";
import type { User } from "~/composables/userState";

type AuthApiResponse = {
  user?: User
  accessToken?: string
  token?: string
};

let refreshing: Promise<string | null> | null = null;
const sessionPost = (url: string) => fetch(url, {
  method: "POST",
  credentials: "include",
  headers: { "X-Foxtrot": "1" },
});

const withSessionLock = async <T>(run: () => Promise<T>): Promise<T> =>
  navigator.locks ? await navigator.locks.request("foxtrot-session", run) : await run();

export const refreshAccessToken = (): Promise<string | null> => {
  if (!import.meta.client) return Promise.resolve(null);
  if (refreshing) return refreshing;
  const { clearAuth, setToken, user } = useUserState();
  const url = `${apiBase()}/auth/refresh`;
  refreshing = withSessionLock(async () => {
    const res = await sessionPost(url);
    if (!res.ok) {
      if (res.status === 401 || res.status === 403) clearAuth();
      return null;
    }
    const result = await res.json() as AuthApiResponse;
    if (!result.accessToken || !result.user || (user.value && result.user.id !== user.value.id)) {
      clearAuth();
      return null;
    }
    setToken(result.accessToken);
    return result.accessToken;
  }).finally(() => { refreshing = null; });
  return refreshing;
};

export const secureFetch = async (
  url: string,
  options: RequestInit = {}
): Promise<Response> => {
  const { token } = useUserState();
  const headers = new Headers(options.headers || {});

  if (token.value) {
    headers.set("Authorization", `Bearer ${token.value}`);
  }

  // FormData (загрузка файла) не должен получить "application/json" - браузеру самому
  // нужно выставить Content-Type с multipart-boundary, вручную тут это не сделать.
  if (options.body && !(options.body instanceof FormData) && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }

  let response = await fetch(url, {
    ...options,
    credentials: "include",
    headers,
  });

  if (response.status === 401 || response.headers.get("X-Token-Expired") === "true") {
    const newToken = token.value && headers.get("Authorization") !== `Bearer ${token.value}`
      ? token.value : await refreshAccessToken();

    if (newToken) {
      const retryHeaders = new Headers(options.headers || {});
      retryHeaders.set("Authorization", `Bearer ${newToken}`);

      if (options.body && !(options.body instanceof FormData) && !retryHeaders.has("Content-Type")) {
        retryHeaders.set("Content-Type", "application/json");
      }

      response = await fetch(url, {
        ...options,
        credentials: "include",
        headers: retryHeaders,
      });
    }
  }

  return response;
};

// Шаг 1 регистрации: сервер проверяет данные и отправляет код на почту (аккаунт пока не создан)
export const startRegistration = async (data: {
  username: string
  email: string
  password: string
}) => {
  const credentials = await deriveCredentials(data.email, data.password);
  const res = await fetch(`${apiBase()}/auth/register/start`, {
    method: "POST",
    credentials: "include",
    headers: {
      "Content-Type": "application/json"
    },
    body: JSON.stringify({ ...data, password: credentials.password })
  });

  if (!res.ok) {
    throw new Error(await extractErrorMessage(res, "Не удалось отправить код на почту"));
  }
};

// Шаг 2 регистрации: код из письма - создаём аккаунт и сразу входим
export const confirmRegistration = async (data: {
  email: string
  code: string
}, password: string) => {
  const credentials = await deriveCredentials(data.email, password);
  const res = await fetch(`${apiBase()}/auth/register/confirm`, {
    method: "POST",
    credentials: "include",
    headers: {
      "Content-Type": "application/json"
    },
    body: JSON.stringify(data)
  });

  if (!res.ok) {
    throw new Error(await extractErrorMessage(res, "Не удалось подтвердить регистрацию"));
  }

  const response = await res.json() as AuthApiResponse;

  if (response.accessToken || response.token) {
    const { setToken } = useUserState();
    setToken(response.accessToken || response.token || null);
    if (response.user?.id) {
      const { unlockAccount } = await import("./privateMessages");
      try {
        await unlockAccount(response.user.id, credentials.vault);
      } catch (error) {
        console.warn("Foxtrot history unlock deferred", error);
      }
    }
  }

  return response;
};

export const loginUser = async (data: {
  code?: string
  email: string
  password: string
}) => {
  const credentials = await deriveCredentials(data.email, data.password);
  const submit = (legacy: boolean) => fetch(`${apiBase()}/auth/authorization`, {
    method: "POST",
    credentials: "include",
    headers: {
      "Content-Type": "application/json"
    },
    body: JSON.stringify({ ...data, password: credentials.password, legacyPassword: legacy ? data.password : undefined })
  });

  let res = await submit(false);
  if (res.headers.get("X-Legacy-Login") === "required") res = await submit(true);
  if (!res.ok) {
    if (res.headers.get("X-Two-Factor") === "required") throw new Error("TWO_FACTOR_REQUIRED");
    throw new Error(await extractErrorMessage(res, "Не удалось войти"));
  }

  const response = await res.json() as AuthApiResponse;

  if (response.accessToken || response.token) {
    const { setToken } = useUserState();
    setToken(response.accessToken || response.token || null);
    if (response.user?.id) {
      const { unlockAccount } = await import("./privateMessages");
      try {
        await unlockAccount(response.user.id, credentials.vault);
      } catch (error) {
        console.warn("Foxtrot history unlock deferred", error);
      }
    }
  }

  return response;
};

export const fetchMe = async () => {
  return secureFetch(`${apiBase()}/auth/me`)
    .then((res) => {
      if (!res.ok) return null;
      return res.json();
    })
    .catch(() => null);
};

// Reads the `exp` claim out of the JWT payload without verifying the
// signature — only used client-side to decide when to proactively refresh.
const decodeJwtExpMs = (token: string): number | null => {
  const payload = token.split(".")[1];
  if (!payload) return null;
  try {
    const json = JSON.parse(atob(payload.replace(/-/g, "+").replace(/_/g, "/")));
    return typeof json.exp === "number" ? json.exp * 1000 : null;
  } catch {
    return null;
  }
};

export const proactiveRefreshToken = async () => {
  const { token } = useUserState();
  if (!token.value) return;

  const expiresAtMs = decodeJwtExpMs(token.value);
  if (!expiresAtMs) return;

  if (expiresAtMs - Date.now() <= 2 * 60 * 1000) {
    try {
      await refreshAccessToken();
    } catch (error) {
      console.error("Failed to refresh token proactively:", error);
    }
  }
};

export const logoutUser = async () => {
  const { clearAuth } = useUserState();
  const url = `${apiBase()}/auth/logout`;
  await withSessionLock(async () => {
    const res = await sessionPost(url);
    if (!res.ok) throw new Error("Выход не подтверждён сервером");
    clearAuth();
  });
};
