// Публикует ключ личности этого браузера на сервер, если там лежит другой (или ничего).
// Вызывается перед звонком авторизованного пользователя.
import { getIdentityKey, putIdentityKey } from "~/api/settings";
import { getOrCreateIdentity, type Identity } from "./e2eeKeyStore";

export const ensureIdentityPublished = async (): Promise<Identity> => {
  const identity = await getOrCreateIdentity();
  const onServer = await getIdentityKey();
  if (onServer !== identity.publicKey) {
    await putIdentityKey(identity.publicKey);
  }
  return identity;
};
