import { Keyboard, RefreshCw, WifiOff } from "lucide-react";
import { useChat } from "../state/chat";

/** Global banner for LLM_UNAVAILABLE / NETWORK_ERROR in the chat: Retry or Type instead. */
export function ErrorBanner() {
  const { banner, thinking, retryLast, dismissBanner, requestFocus } = useChat();
  if (!banner) return null;
  const offline = banner.code === "NETWORK_ERROR";
  return (
    <div role="alert" className="mx-3 mb-2 rounded-2xl border border-brick/30 bg-brick-light p-3">
      <div className="flex items-start gap-2 text-[15px] font-semibold text-brick">
        <WifiOff className="mt-1 h-4 w-4 shrink-0" aria-hidden />
        <p>{offline ? "No connection to the server." : banner.message}</p>
      </div>
      <div className="mt-2.5 flex gap-2">
        <button className="btn-primary min-h-[44px] flex-1" disabled={thinking} onClick={retryLast}>
          <RefreshCw className="h-4 w-4" aria-hidden /> Retry
        </button>
        <button className="btn-ghost min-h-[44px] flex-1" onClick={() => { dismissBanner(); requestFocus(); }}>
          <Keyboard className="h-4 w-4" aria-hidden /> Type instead
        </button>
      </div>
    </div>
  );
}
