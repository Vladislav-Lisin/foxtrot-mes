const storageKey = "foxtrot-corners";
export function useCornerRadius() {
  const radius = useState("corner-radius", () => 8);
  function setRadius(value: number) {
    if (!Number.isInteger(value) || value < 0 || value > 16) return;
    radius.value = value;
    if (!import.meta.client) return;
    document.documentElement.style.setProperty("--ui-radius", value + "px");
    try { localStorage.setItem(storageKey, String(value)); } catch {}
  }
  function loadRadius() {
    try {
      const saved = localStorage.getItem(storageKey);
      if (saved) setRadius(Number(saved));
    } catch {}
  }
  return { radius, setRadius, loadRadius };
}
