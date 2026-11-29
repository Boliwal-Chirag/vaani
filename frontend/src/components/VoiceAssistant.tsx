import type { CSSProperties } from "react";

export type AssistantVisualStatus = "idle" | "listening" | "processing" | "speaking";

const COPY: Record<AssistantVisualStatus, { title: string; hint: string }> = {
  idle: { title: "Ready", hint: "Tap the mic and speak, or type below." },
  listening: { title: "Listening", hint: "Say your sale or payment. Tap stop when you are done." },
  processing: { title: "Processing", hint: "Reading what you said." },
  speaking: { title: "Speaking", hint: "Tap the mic to interrupt." },
};

/**
 * Each state has its own shape of motion, so the four states stay distinguishable without colour or text:
 *   ready      - a flat, quiet line
 *   listening  - fast, uneven saffron bars (a voice coming in)
 *   processing - a leaf-green wave that sweeps across (working through it)
 *   speaking   - slow, smooth, symmetric swells (VAANI talking)
 * With reduced motion the bars stop and keep a static height per state (see .wave-bar in index.css).
 */
const BAR_CLASS: Record<AssistantVisualStatus, string> = {
  idle: "bg-leaf/25",
  listening: "bg-saffron animate-wave",
  processing: "bg-leaf/80 animate-sweep",
  speaking: "bg-leaf-dark animate-waveSlow",
};

function barStyle(i: number, n: number, status: AssistantVisualStatus): CSSProperties {
  let lo: number, hi: number, delay: number, dur: number | undefined;
  switch (status) {
    case "listening":
      hi = 0.35 + 0.65 * Math.abs(Math.sin(i * 2.3 + 1));
      lo = hi * 0.22; delay = i * 0.06; dur = 0.7 + (i % 5) * 0.11;
      break;
    case "processing":
      hi = 0.8; lo = 0.18; delay = i * 0.07;
      break;
    case "speaking": {
      const env = Math.sin((Math.PI * (i + 0.5)) / n);
      hi = 0.25 + 0.75 * env; lo = hi * 0.35; delay = i * 0.09;
      break;
    }
    default:
      lo = hi = 0.14 + 0.16 * Math.abs(Math.sin(i * 1.7 + 0.5)); delay = 0;
  }
  return { "--lo": lo, "--hi": hi, animationDelay: `${delay}s`, ...(dur ? { animationDuration: `${dur}s` } : {}) } as CSSProperties;
}

function Bars({ status, count, className }: { status: AssistantVisualStatus; count: number; className: string }) {
  return (
    <div className={className} aria-hidden="true">
      {Array.from({ length: count }, (_, i) => (
        <span key={i} className={`wave-bar ${BAR_CLASS[status]}`} data-s={status} style={barStyle(i, count, status)} />
      ))}
    </div>
  );
}

const fmt = (s: number) => `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;

/**
 * Voice state display. Empty chat: a full stage. Once the chat has messages: a compact status that lives in the
 * chat header row (see Assistant), always there so the layout never jumps.
 */
export function VoiceAssistant({
  status, compact = false, seconds,
}: { status: AssistantVisualStatus; compact?: boolean; seconds?: number }) {
  const { title, hint } = COPY[status];
  const timer = status === "listening" && seconds !== undefined ? ` ${fmt(seconds)}` : "";

  if (compact) {
    const short = status === "idle" ? "Tap the mic to speak." : hint;
    return (
      <div className="flex min-w-0 flex-1 items-center gap-3" data-assistant-status={status} role="status" aria-live="polite" aria-label={`VAANI voice: ${title}`}>
        <Bars status={status} count={7} className="flex h-6 shrink-0 items-center gap-1 [&>span]:w-1" />
        <p className="min-w-0 leading-tight">
          <span className="block text-[16px] font-bold text-leaf-dark">{title}<span className="num">{timer}</span></span>
          <span className="block truncate text-[14px] text-ink-soft">{short}</span>
        </p>
      </div>
    );
  }

  return (
    <section className="pb-1 pt-4 text-center" aria-label="VAANI voice assistant" data-assistant-status={status}>
      <Bars status={status} count={19} className="mx-auto flex h-20 items-center justify-center gap-[7px]" />
      <p className="mt-3 font-display text-[26px] font-bold leading-tight text-leaf-dark" role="status" aria-live="polite">
        {title}<span className="num">{timer}</span>
      </p>
      <p className="mx-auto mt-1 max-w-[20rem] text-[16px] text-ink-soft">{hint}</p>
    </section>
  );
}
