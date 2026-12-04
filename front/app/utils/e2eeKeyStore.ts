// Ключ личности для шифрования звонков хранится в IndexedDB этого браузера.
// Приватный ключ не извлекаем (extractable: false) - JavaScript не может его прочитать и передать.
// Публичный ключ отправляется на сервер, чтобы участники звонка могли вывести общий ключ.

import { exportPublicKey, generateIdentityKeyPair } from "./e2eeCrypto";

const DB_NAME = "foxtrot-e2ee";
const STORE = "keys";
const IDENTITY_ID = "identity";

export type Identity = {
  keyPair: CryptoKeyPair
  publicKey: string
};

const openDb = (): Promise<IDBDatabase> =>
  new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, 1);
    request.onupgradeneeded = () => request.result.createObjectStore(STORE);
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });

const readIdentity = async (): Promise<CryptoKeyPair | null> => {
  const db = await openDb();
  try {
    return await new Promise((resolve, reject) => {
      const request = db.transaction(STORE, "readonly").objectStore(STORE).get(IDENTITY_ID);
      request.onsuccess = () => resolve((request.result as CryptoKeyPair | undefined) ?? null);
      request.onerror = () => reject(request.error);
    });
  } finally {
    db.close();
  }
};

const writeIdentity = async (pair: CryptoKeyPair): Promise<void> => {
  const db = await openDb();
  try {
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE, "readwrite");
      tx.objectStore(STORE).put(pair, IDENTITY_ID);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
  } finally {
    db.close();
  }
};

// Ключ этого браузера: берём сохранённый или создаём новый
export const getOrCreateIdentity = async (): Promise<Identity> => {
  let keyPair = await readIdentity();
  if (!keyPair) {
    keyPair = await generateIdentityKeyPair();
    await writeIdentity(keyPair);
  }
  return { keyPair, publicKey: await exportPublicKey(keyPair.publicKey) };
};
