import { API_BASE_URL } from "../api/client";
import { handleMock } from "./handlers";

/**
 * Installs an in-browser mock backend by intercepting fetch() calls to the API base URL.
 * Same contract shapes and error codes as the real backend (docs/API.md).
 * Switch it off with VITE_USE_MOCKS=false and the app talks to the real server.
 *
 * Dev tip: run `window.__vaaniFail = true` in the console to simulate LLM_UNAVAILABLE (502).
 */
export function installMocks() {
  const realFetch = window.fetch.bind(window);
  const basePath = new URL(API_BASE_URL, window.location.origin).pathname.replace(/\/+$/, "");

  window.fetch = async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = new URL(
      typeof input === "string" ? input : input instanceof URL ? input.href : input.url,
      window.location.origin,
    );
    if (!url.pathname.startsWith(basePath + "/") && url.pathname !== basePath) return realFetch(input, init);

    const method = (init?.method ?? (input instanceof Request ? input.method : "GET")).toUpperCase();
    let body: unknown = undefined;
    if (init?.body instanceof FormData) body = init.body;
    else if (typeof init?.body === "string") {
      try { body = JSON.parse(init.body); } catch { body = undefined; }
    }
    const path = url.pathname.slice(basePath.length) + url.search;

    await new Promise((r) => setTimeout(r, 220 + Math.random() * 280)); // feel like a network
    const { status, body: out } = handleMock(method, path, body);
    return new Response(JSON.stringify(out), { status, headers: { "Content-Type": "application/json" } });
  };
  console.info("[VAANI] Mock backend is ON (VITE_USE_MOCKS=true)");
}
