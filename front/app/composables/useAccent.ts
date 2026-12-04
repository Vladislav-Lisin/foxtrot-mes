export const ACCENTS = {
  violet: { label: "Фиолетовый", light: ["#5b57d9", "#4a46c4", "#ecebff", "#cfcdfa", "#6a5cf0"], dark: ["#b3a6ff", "#c7bcff", "rgba(179,166,255,.16)", "rgba(179,166,255,.42)", "#6f60e8"] },
  blue: { label: "Синий", light: ["#2869c8", "#1e55a4", "#e5efff", "#b9d1f6", "#2869c8"], dark: ["#96bcff", "#b7d0ff", "rgba(120,172,255,.17)", "rgba(150,188,255,.42)", "#3269b7"] },
  teal: { label: "Бирюзовый", light: ["#087b77", "#066460", "#dcf4f0", "#a9dcd4", "#087b77"], dark: ["#7dd6cc", "#a2e8df", "rgba(100,205,191,.17)", "rgba(125,214,204,.42)", "#167a74"] },
  rose: { label: "Розовый", light: ["#b0447f", "#923566", "#fbe8f2", "#edbfd6", "#b0447f"], dark: ["#f2a6cf", "#ffc4e2", "rgba(235,135,188,.17)", "rgba(242,166,207,.42)", "#ad4f83"] },
} as const;
export type AccentName = keyof typeof ACCENTS;

export function useAccent() {
  const accent = useState<AccentName>("accent", () => "violet");
  const colorMode = useColorMode();
  const apply = () => {
    if (!import.meta.client) return;
    const values = ACCENTS[accent.value][colorMode.value === "dark" ? "dark" : "light"];
    ["--accent", "--accent-hover", "--accent-soft", "--accent-line", "--selection-bg"].forEach((name, index) => document.documentElement.style.setProperty(name, values[index] ?? ""));
  };
  const setAccent = (value: AccentName) => {
    accent.value = value;
    if (import.meta.client) { try { localStorage.setItem("foxtrot-accent", value); } catch {} }
    apply();
  };
  return { accent, colorMode, apply, setAccent };
}
