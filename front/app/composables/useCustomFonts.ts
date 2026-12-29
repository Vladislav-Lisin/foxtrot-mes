type LocalFont = { id: string; label: string; bytes: ArrayBuffer };
type FontPreferences = { fonts: LocalFont[]; selected: string };
const databaseName = "foxtrot-fonts";
const storeName = "preferences";
export const JETBRAINS_MONO = "jetbrains-mono";
const maxSize = 5 * 1024 * 1024;
let loadedFace: FontFace | undefined;

async function openDatabase(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(databaseName, 1);
    request.onupgradeneeded = () => { request.result.createObjectStore(storeName); };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(new Error("Не удалось открыть хранилище шрифтов"));
    request.onblocked = () => reject(new Error("Хранилище шрифтов занято другой вкладкой"));
  });
}

async function readPreferences(): Promise<FontPreferences | undefined> {
  const db = await openDatabase();
  try {
    return await new Promise((resolve, reject) => {
      const request = db.transaction(storeName).objectStore(storeName).get("local");
      request.onsuccess = () => resolve(request.result as FontPreferences | undefined);
      request.onerror = () => reject(new Error("Не удалось прочитать список шрифтов"));
    });
  } finally { db.close(); }
}

async function savePreferences(value: FontPreferences) {
  const db = await openDatabase();
  try {
    await new Promise<void>((resolve, reject) => {
      const transaction = db.transaction(storeName, "readwrite");
      transaction.objectStore(storeName).put(value, "local");
      transaction.oncomplete = () => resolve();
      transaction.onabort = () => reject(new Error("Не удалось сохранить шрифты. Проверьте свободное место в браузере."));
    });
  } finally { db.close(); }
}

async function decodeFont(font: LocalFont) {
  const face = new FontFace("Foxtrot Local Font", font.bytes);
  try { return await face.load(); }
  catch { throw new Error("Браузер не смог открыть этот шрифт"); }
}

function applyFont(selected: string, face?: FontFace) {
  if (loadedFace) document.fonts.delete(loadedFace);
  loadedFace = face;
  if (face) {
    document.fonts.add(face);
    document.documentElement.style.setProperty("--ft-custom-font", '"Foxtrot Local Font"');
  } else if (selected === JETBRAINS_MONO) {
    document.documentElement.style.setProperty("--ft-custom-font", '"JetBrains Mono"');
  } else {
    document.documentElement.style.removeProperty("--ft-custom-font");
  }
}

export function useCustomFonts() {
  const fonts = useState<{ id: string; label: string }[]>("custom-font-list", () => []);
  const selected = useState("custom-font-selected", () => "");
  const busy = useState("custom-font-busy", () => false);
  const error = useState("custom-font-error", () => "");

  function setMetadata(preferences: FontPreferences) {
    fonts.value = preferences.fonts.map(({ id, label }) => ({ id, label }));
    selected.value = preferences.selected;
  }

  async function restore() {
    busy.value = true;
    try {
      const data = await readPreferences();
      if (!data) return;
      setMetadata(data);
      const font = data.fonts.find(item => item.id === data.selected);
      applyFont(data.selected, font ? await decodeFont(font) : undefined);
    } catch (e) {
      selected.value = "";
      error.value = e instanceof Error ? e.message : "Не удалось восстановить шрифт";
    } finally { busy.value = false; }
  }

  async function update(change: (data: FontPreferences) => void) {
    if (busy.value) return;
    busy.value = true;
    error.value = "";
    try {
      const data = await readPreferences() ?? { fonts: [], selected: "" };
      change(data);
      const font = data.fonts.find(item => item.id === data.selected);
      const face = font ? await decodeFont(font) : undefined;
      await savePreferences(data);
      setMetadata(data);
      applyFont(data.selected, face);
    } catch (e) {
      error.value = e instanceof Error ? e.message : "Не удалось сохранить шрифт";
    } finally { busy.value = false; }
  }

  async function addFont(file: File) {
    if (!/\.(woff2?|ttf|otf)$/i.test(file.name) || !file.size || file.size > maxSize) {
      error.value = "Выберите файл WOFF2, WOFF, TTF или OTF размером до 5 МБ";
      return;
    }
    const bytes = await file.arrayBuffer().catch(() => null);
    if (!bytes) { error.value = "Не удалось прочитать файл"; return; }
    await update(data => {
      if (data.fonts.length >= 10) throw new Error("Можно сохранить до 10 шрифтов");
      const id = crypto.randomUUID();
      data.fonts.push({ id, label: file.name.replace(/\.[^.]+$/, ""), bytes });
      data.selected = id;
    });
  }

  function selectFont(id: string) {
    return update(data => { data.selected = id; });
  }

  function removeFont(id: string) {
    return update(data => {
      data.fonts = data.fonts.filter(font => font.id !== id);
      if (data.selected === id) data.selected = "";
    });
  }

  return { fonts, selected, busy, error, restore, addFont, selectFont, removeFont };
}
