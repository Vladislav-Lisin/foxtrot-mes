import { apiBase } from "./apiBase";
import { extractErrorMessage } from "./apiError";
import { secureFetch } from "./auth";

export async function uploadVoice<T>(path: string, file: File): Promise<T> {
  const response = await secureFetch(`${apiBase()}${path}`, {
    method: "POST",
    headers: { "Content-Type": file.type },
    body: file,
  });
  if (!response.ok) throw new Error(await extractErrorMessage(response, "Не удалось отправить голосовое сообщение"));
  return response.json() as Promise<T>;
}
