import { setResponseHeader } from "h3";

// Only authorize scripts emitted by Nuxt in the document shell, never user content in the page body.
export default defineNitroPlugin((nitro) => {
  if (import.meta.dev) return;
  nitro.hooks.hook("render:html", async (html, { event }) => {
    const api = new URL(String(useRuntimeConfig(event).public.apiBase)).origin;
    const ws = api.replace(/^http/, "ws");
    // Local calls use a separate signaling port. Keep plaintext WS restricted to loopback.
    const localMedia = new Map([
      ["http://localhost:18080", "ws://localhost:14000"],
      ["http://127.0.0.1:18080", "ws://127.0.0.1:14000"],
      ["http://localhost:8080", "ws://localhost:4000"],
      ["http://127.0.0.1:8080", "ws://127.0.0.1:4000"],
    ]).get(api) ?? "";
    const hashes = new Set<string>();
    for (const chunk of [...html.head, ...html.bodyPrepend, ...html.bodyAppend]) {
      for (const script of chunk.matchAll(/<script\b[^>]*>([\s\S]*?)<\/script>/gi)) {
        if (script[1]) hashes.add("'sha256-" + btoa(String.fromCharCode(...new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(script[1]))))) + "'");
      }
    }
    setResponseHeader(event, "Content-Security-Policy", [
      "default-src 'self'",
      "script-src 'self' " + [...hashes].join(" "),
      "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com",
      "font-src 'self' data: https://fonts.gstatic.com",
      `img-src 'self' data: blob: https: ${api}`,
      `media-src 'self' blob: data: ${api}`,
      "worker-src 'self' blob:",
      `connect-src 'self' ${api} ${ws} ${localMedia} wss: https://api.iconify.design`,
      "frame-ancestors 'none'", "object-src 'none'", "base-uri 'self'", "form-action 'self'",
    ].join("; "));
  });
});
