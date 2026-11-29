import { FlaskConical, LogOut } from "lucide-react";
import { useCallback, useEffect, useRef, useState } from "react";
import { Outlet, useSearchParams } from "react-router-dom";
import { useChat } from "../state/chat";
import { useAuth } from "../AuthContext";
import { BottomNav, SideNav } from "./BottomNav";
import { DemoPanel } from "./DemoPanel";
import { EditProposalSheet } from "./EditProposalSheet";

const DEMO_KEY = "vaani-demo";
const readDemoFlag = () => { try { return sessionStorage.getItem(DEMO_KEY) === "1"; } catch { return false; } };
const writeDemoFlag = () => { try { sessionStorage.setItem(DEMO_KEY, "1"); } catch { /* storage unavailable: fine */ } };

/**
 * Keeps the app exactly as tall as what the person can see. Android Chrome already resizes the layout
 * for the keyboard (see the viewport meta tag); iOS Safari does not, so we follow the visual viewport and
 * publish its height as --app-h. Pinch-zoom is ignored so zooming never shrinks the layout.
 */
function useVisibleHeight() {
  useEffect(() => {
    const vv = window.visualViewport;
    if (!vv) return;
    const root = document.documentElement;
    const sync = () => {
      if (Math.abs(vv.scale - 1) < 0.02) root.style.setProperty("--app-h", `${Math.round(vv.height)}px`);
      if (vv.offsetTop > 0) window.scrollTo(0, 0); // iOS nudges the page up when the keyboard opens
    };
    sync();
    vv.addEventListener("resize", sync);
    vv.addEventListener("scroll", sync);
    return () => {
      vv.removeEventListener("resize", sync);
      vv.removeEventListener("scroll", sync);
      root.style.removeProperty("--app-h");
    };
  }, []);
}

/** True while a text field is focused. On touch phones that is the on-screen keyboard. */
function useTextFieldFocused() {
  const [focused, setFocused] = useState(false);
  useEffect(() => {
    const isField = (el: Element | null) => {
      if (!el) return false;
      if (el.tagName === "TEXTAREA" || el.tagName === "SELECT") return true;
      if (el.tagName !== "INPUT") return false;
      return !["checkbox", "radio", "button", "submit", "range"].includes((el as HTMLInputElement).type);
    };
    let t: number | undefined;
    const onIn = (e: FocusEvent) => { window.clearTimeout(t); setFocused(isField(e.target as Element)); };
    const onOut = () => { t = window.setTimeout(() => setFocused(isField(document.activeElement)), 80); };
    document.addEventListener("focusin", onIn);
    document.addEventListener("focusout", onOut);
    return () => { window.clearTimeout(t); document.removeEventListener("focusin", onIn); document.removeEventListener("focusout", onOut); };
  }, []);
  return focused;
}

export function AppShell() {
  const { dueCount } = useChat();
  const { session, signOut } = useAuth();
  const [params] = useSearchParams();
  const [demoEnabled, setDemoEnabled] = useState(readDemoFlag);
  const [panelOpen, setPanelOpen] = useState(false);
  const pressTimer = useRef<number | undefined>(undefined);
  const fieldFocused = useTextFieldFocused();
  useVisibleHeight();

  useEffect(() => {
    if (params.get("demo") === "1") { writeDemoFlag(); setDemoEnabled(true); }
  }, [params]);

  const startPress = useCallback(() => {
    pressTimer.current = window.setTimeout(() => { writeDemoFlag(); setDemoEnabled(true); setPanelOpen(true); }, 700);
  }, []);
  const endPress = useCallback(() => window.clearTimeout(pressTimer.current), []);

  const brand = (
    <button
      className="flex items-center gap-3 text-left"
      onPointerDown={startPress} onPointerUp={endPress} onPointerLeave={endPress} onPointerCancel={endPress}
      onContextMenu={(e) => e.preventDefault()}
      aria-label="VAANI. Long press for demo controls."
    >
      <img src="/favicon.svg" alt="" className="h-10 w-10 rounded-xl" />
      <span className="leading-none">
        <span className="block font-display text-[23px] font-extrabold tracking-tight text-leaf">VAANI</span>
        <span className="mt-1 block max-w-[190px] truncate text-[13px] text-ink-soft">{session?.account.shopName ?? "Bolo, VAANI likh lega"}</span>
      </span>
    </button>
  );

  const demoButton = demoEnabled && (
    <button className="tap flex items-center gap-1.5 rounded-full bg-saffron-light px-3.5 text-[14px] font-bold text-saffron-dark" onClick={() => setPanelOpen(true)}>
      <FlaskConical className="h-4 w-4" aria-hidden /> Demo
    </button>
  );

  const badges = { "/assistant": dueCount, "/tasks": dueCount };
  const signOutButton = (
    <button type="button" onClick={signOut} className="tap flex items-center gap-2 rounded-xl px-3 text-[15px] font-semibold text-ink-soft hover:bg-white" aria-label="Sign out">
      <LogOut className="h-5 w-5" aria-hidden /> Sign out
    </button>
  );

  return (
    <div className="flex h-[var(--app-h,100dvh)] bg-cream">
      <SideNav badges={badges} brand={brand} footer={<div className="space-y-2">{demoButton}{signOutButton}</div>} />

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="pt-safe shrink-0 border-b border-cream-line bg-cream md:hidden">
          <div className="mx-auto flex h-16 max-w-lg items-center justify-between px-4">
            {brand}
            <div className="flex items-center gap-1">{demoButton}{signOutButton}</div>
          </div>
        </header>

        <main className="min-h-0 flex-1 overflow-y-auto"><Outlet /></main>

        <BottomNav badges={badges} hidden={fieldFocused} />
      </div>

      <EditProposalSheet />
      <DemoPanel open={panelOpen} onClose={() => setPanelOpen(false)} />
    </div>
  );
}
