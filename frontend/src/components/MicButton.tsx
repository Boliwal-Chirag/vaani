import { Loader2, Mic, Square } from "lucide-react";
import type { VoiceStatus } from "../hooks/useVoiceInput";

/**
 * The one microphone. Ready: saffron. Recording: red stop button with a pulse. Processing: spinner.
 * While VAANI is speaking it keeps a soft green pulse; tapping it interrupts the speech.
 */
export function MicButton({
  status, seconds, onToggle, disabled, speaking = false,
}: { status: VoiceStatus; seconds: number; onToggle: () => void; disabled?: boolean; speaking?: boolean }) {
  const mm = String(Math.floor(seconds / 60)).padStart(1, "0");
  const ss = String(seconds % 60).padStart(2, "0");
  const recording = status === "recording";
  const uploading = status === "uploading";

  return (
    <div className="relative flex h-14 w-14 shrink-0 items-center justify-center">
      {recording && (
        <>
          <span className="absolute inset-0 animate-pulseRing rounded-full bg-brick/45" aria-hidden />
          <span className="absolute inset-0 animate-pulseRing rounded-full bg-brick/45 [animation-delay:.7s]" aria-hidden />
        </>
      )}
      {speaking && !recording && !uploading && (
        <span className="absolute inset-0 animate-pulseRing rounded-full bg-leaf/35 [animation-duration:2.2s]" aria-hidden />
      )}
      <button
        type="button"
        onClick={onToggle}
        disabled={disabled || uploading}
        aria-label={recording ? "Stop recording" : uploading ? "Processing voice" : speaking ? "Interrupt and speak" : "Start voice input"}
        aria-pressed={recording}
        className={`relative z-10 flex h-14 w-14 items-center justify-center rounded-full shadow-md transition active:scale-95 disabled:opacity-60 ${
          recording ? "bg-brick text-white" : uploading ? "bg-leaf-light text-leaf" : "bg-saffron text-ink"
        }`}
      >
        {uploading ? <Loader2 className="h-6 w-6 animate-spin" aria-hidden /> : recording ? <Square className="h-5 w-5 fill-white" aria-hidden /> : <Mic className="h-6 w-6" aria-hidden />}
      </button>
      {recording && <span className="sr-only">Recording {mm}:{ss}</span>}
    </div>
  );
}
