import { fetchMe, proactiveRefreshToken, refreshAccessToken } from "~/api/auth";

export default defineNuxtPlugin(async () => {
  const { setUser, clearAuth, isAuthReady } = useUserState();
  try {
    for (const key of ["auth_token", "auth_token_created", "auth_refresh_token"]) localStorage.removeItem(key);
    const me = await refreshAccessToken() ? await fetchMe() : null;
    if (me) setUser(me);
    else clearAuth();
  } catch {
    clearAuth();
  } finally {
    isAuthReady.value = true;
  }
  setInterval(proactiveRefreshToken, 60_000);
  window.addEventListener("focus", () => void proactiveRefreshToken());
});
