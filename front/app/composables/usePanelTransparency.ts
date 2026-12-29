const storageKey = "foxtrot-panel-transparency";
export const MAX_PANEL_TRANSPARENCY = 60;

export function usePanelTransparency() {
  const transparency = useState("panel-transparency", () => 28);

  function setTransparency(value: number) {
    if (!Number.isInteger(value) || value < 0 || value > MAX_PANEL_TRANSPARENCY) return;
    transparency.value = value;
    if (!import.meta.client) return;
    document.documentElement.style.setProperty("--ft-panel-opacity", `${100 - value}%`);
    try { localStorage.setItem(storageKey, String(value)); } catch {}
  }

  function loadTransparency() {
    try {
      const saved = localStorage.getItem(storageKey);
      if (saved !== null) setTransparency(Number(saved));
    } catch {}
  }

  return { transparency, setTransparency, loadTransparency };
}
