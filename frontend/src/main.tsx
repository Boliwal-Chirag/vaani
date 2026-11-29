import React from "react";
import ReactDOM from "react-dom/client";
import { registerSW } from "virtual:pwa-register";
import { API_BASE_URL } from "./api/client";
import App from "./App";
import "./index.css";

async function boot() {
  // Local dev: mocks are ON unless VITE_USE_MOCKS=false (a fresh clone just works).
  // Production builds (Vercel): mocks are OFF unless VITE_USE_MOCKS=true, so a deploy never shows fake data by accident.
  const useMocks = import.meta.env.DEV
    ? import.meta.env.VITE_USE_MOCKS !== "false"
    : import.meta.env.VITE_USE_MOCKS === "true";
  if (useMocks) {
    const { installMocks } = await import("./mocks/browser");
    installMocks();
  } else {
    // Wake the backend (Render free instances sleep) and prove CORS early. The result is ignored.
    void fetch(`${API_BASE_URL}/health`).catch(() => undefined);
  }
  ReactDOM.createRoot(document.getElementById("root")!).render(
    <React.StrictMode>
      <App />
    </React.StrictMode>,
  );
  registerSW({ immediate: true });
}

void boot();
