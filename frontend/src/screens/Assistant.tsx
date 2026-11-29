import { AudioLines, Headphones, SendHorizonal, Volume2, VolumeX } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { ChatBubble, ThinkingBubble } from "../components/ChatBubble";
import { ErrorBanner } from "../components/ErrorBanner";
import { MicButton } from "../components/MicButton";
import { VoiceAssistant, type AssistantVisualStatus } from "../components/VoiceAssistant";
import { useVoiceInput } from "../hooks/useVoiceInput";
import { hasUserGesture, useSpeechOutput } from "../hooks/useSpeechOutput";
import { matchConfirmPhrase } from "../lib/matchConfirmPhrase";
import { useChat } from "../state/chat";

interface Chip { label: string; text: string; sendNow: boolean }

const DEMO_CHIPS: Chip[] = [
  { label: "Rahul sale (demo)", text: "Rahul ko paanch rice bag becha 2500 mein, 1500 cash diya, baaki kal dega. Kal subah supplier ko call yaad dilana.", sendNow: false },
  { label: "Rahul ka kitna baaki hai?", text: "Rahul ka kitna baaki hai?", sendNow: true },
  { label: "Kitna rice bacha hai?", text: "kitna rice bacha hai?", sendNow: true },
  { label: "Sunita ne 500 UPI diye", text: "Sunita ne 500 UPI diye", sendNow: false },
];
const YES_NO: Chip[] = [
  { label: "Haan", text: "haan", sendNow: true },
  { label: "Nahi", text: "nahi", sendNow: true },
];
const TASK_CHIPS: Chip[] = [
  { label: "Haan, UPI se de diya", text: "haan, UPI se de diya", sendNow: true },
  { label: "Haan, cash mil gaya", text: "haan, cash mil gaya", sendNow: true },
];

// Session-wide memory of what has already been read aloud, so leaving and re-opening Ask never repeats it.
const spokenMessageIds = new Set<string>();
const spokenConfirmIds = new Set<string>();

const AUTO_SEND_MS = 1500;
const HANDS_FREE_SILENCE_MS = 10_000;

export default function Assistant() {
  const { messages, thinking, activeTask, send, confirm, cancel, focusTick } = useChat();
  const [draft, setDraft] = useState("");
  const [voiceDraft, setVoiceDraft] = useState(false);
  const [autoSend, setAutoSend] = useState(false); // a spoken transcript is about to be sent
  const [voiceNote, setVoiceNote] = useState<string | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const [handsFree, setHandsFree] = useState(false);
  const inputRef = useRef<HTMLTextAreaElement>(null);
  const endRef = useRef<HTMLDivElement>(null);
  const autoListen = useRef(false); // open the mic once VAANI stops talking (due follow-up prompt)
  const wasSpeaking = useRef(false);
  const speech = useSpeechOutput();

  const focusInput = () => requestAnimationFrame(() => inputRef.current?.focus());
  const showToast = (text: string) => { setToast(text); window.setTimeout(() => setToast((t) => (t === text ? null : t)), 2200); };

  const voice = useVoiceInput({
    onTranscript: (t) => {
      // Editable preview: it also appears in the chat once sent. It auto-sends after a moment unless cancelled or edited.
      setVoiceNote(null);
      setVoiceDraft(true);
      setDraft(t);
      setAutoSend(true);
      focusInput();
    },
    onError: (m) => {
      setVoiceNote(m);
      setAutoSend(false);
      setHandsFree(false); // never loop on errors
      focusInput(); // typing always works
    },
    silenceTimeoutMs: handsFree ? HANDS_FREE_SILENCE_MS : undefined,
    onSilence: () => {
      setHandsFree(false);
      setVoiceNote("Hands-free stopped because it was quiet. Tap the mic when you are ready.");
    },
  });

  // Start listening (or, in typing mode, just focus the box). Reads the latest hook state through a ref.
  const openMicRef = useRef(() => {});
  openMicRef.current = () => {
    if (voice.mode === "text") { focusInput(); return; }
    if (voice.status === "idle" && !draft.trim()) voice.toggle();
  };

  useEffect(() => { endRef.current?.scrollIntoView({ behavior: "smooth", block: "end" }); }, [messages, thinking]);
  useEffect(() => { if (focusTick > 0) inputRef.current?.focus(); }, [focusTick]);

  // Read each new assistant reply aloud (newest only if several arrived). Never read errors.
  useEffect(() => {
    const fresh = messages.filter((m) => m.role === "assistant" && !spokenMessageIds.has(m.id));
    if (fresh.length === 0) return;
    fresh.forEach((m) => spokenMessageIds.add(m.id));
    const m = fresh[fresh.length - 1];
    if (m.kind === "ERROR") return;
    const spoken = speech.speak(m.text);
    if (m.kind === "TASK_PROMPT") {
      // Due follow-up: say it, then open the mic for the answer.
      if (spoken) autoListen.current = true;
      else if (hasUserGesture()) openMicRef.current(); // never open the mic before the person has touched the page
    }
  }, [messages, speech.speak]);

  // After a successful Confirm, read the backend's message. Hands-free ends with a confirm.
  useEffect(() => {
    for (const message of messages) {
      const card = message.card;
      if (card?.status === "confirmed" && card.resultMessage && !spokenConfirmIds.has(card.action.actionId)) {
        spokenConfirmIds.add(card.action.actionId);
        speech.speak(card.resultMessage);
        setHandsFree(false);
      }
    }
  }, [messages, speech.speak]);

  // When VAANI finishes speaking: open the mic if a follow-up asked for it, or if hands-free is on.
  useEffect(() => {
    if (wasSpeaking.current && !speech.isSpeaking && !thinking && (autoListen.current || handsFree)) {
      autoListen.current = false;
      openMicRef.current();
    }
    wasSpeaking.current = speech.isSpeaking;
  }, [speech.isSpeaking, thinking, handsFree]);

  // Turning hands-free on starts listening right away (after render, so the silence timeout is applied).
  useEffect(() => { if (handsFree) openMicRef.current(); }, [handsFree]);

  useEffect(() => { // auto-grow textarea
    const el = inputRef.current;
    if (el) { el.style.height = "auto"; el.style.height = `${Math.min(el.scrollHeight, 112)}px`; }
  }, [draft]);

  const last = messages[messages.length - 1];
  const chips = activeTask ? TASK_CHIPS : last?.kind === "CLARIFICATION" ? YES_NO : messages.length === 0 ? DEMO_CHIPS : [];

  const submit = async () => {
    const text = draft.trim();
    if (!text || thinking) return;
    setAutoSend(false);

    // Voice confirm: only while the newest proposal is still pending and the WHOLE utterance is a phrase from
    // the strict list. Anything else (e.g. "nahi, 4 bag") is a normal command. Same guard as tapping Confirm.
    const newest = [...messages].reverse().find((m) => m.kind !== "REMINDER");
    if (newest?.card?.status === "pending" && !activeTask) {
      const match = matchConfirmPhrase(text);
      if (match) {
        const spoken = voiceDraft;
        setDraft("");
        setVoiceDraft(false);
        setVoiceNote(null);
        speech.cancel();
        showToast(match === "confirm" ? (spoken ? "Confirming by voice" : "Confirming") : (spoken ? "Cancelling by voice" : "Cancelling"));
        if (match === "confirm") await confirm(newest.id);
        else await cancel(newest.id);
        return;
      }
    }

    setDraft("");
    setVoiceDraft(false);
    setVoiceNote(null);
    await send(text);
  };

  // Auto-send for spoken transcripts. Typing, Cancel or Edit all clear `autoSend` and stop the timer.
  const submitRef = useRef(submit);
  submitRef.current = submit;
  useEffect(() => {
    if (!autoSend) return;
    const t = window.setTimeout(() => { void submitRef.current(); }, AUTO_SEND_MS);
    return () => window.clearTimeout(t);
  }, [autoSend]);

  const onChip = (c: Chip) => {
    if (thinking) return;
    setAutoSend(false);
    if (c.sendNow) {
      setVoiceDraft(false);
      void send(c.text);
    } else {
      setVoiceDraft(false);
      setDraft(c.text);
      focusInput();
    }
  };

  const visualStatus: AssistantVisualStatus = speech.isSpeaking
    ? "speaking"
    : thinking || voice.status === "uploading"
      ? "processing"
      : voice.status === "recording" ? "listening" : "idle";

  const toggleVoice = () => {
    if (speech.isSpeaking) speech.cancel(); // a new recording interrupts speech
    autoListen.current = false;
    setAutoSend(false);
    if (voice.status === "idle") inputRef.current?.blur(); // recording: put the keyboard away, after the tap has landed
    voice.toggle();
  };

  const toggleHandsFree = () => {
    if (handsFree) { setHandsFree(false); voice.cancel(); }
    else { speech.cancel(); setHandsFree(true); }
  };

  const toolBtn = "tap flex shrink-0 items-center justify-center rounded-full border border-cream-edge bg-white text-ink-soft active:bg-cream-deep";

  const controls = (
    <>
      <button
        type="button" className={`${toolBtn} h-11 w-11`} aria-pressed={speech.muted}
        aria-label={speech.muted ? "Unmute VAANI's voice" : "Mute VAANI's voice"}
        onClick={() => { speech.setMuted(!speech.muted); if (!speech.muted) setHandsFree(false); }}
      >
        {speech.muted ? <VolumeX className="h-5 w-5" aria-hidden /> : <Volume2 className="h-5 w-5" aria-hidden />}
      </button>
      <button
        type="button"
        className={`${toolBtn} h-11 w-11 disabled:opacity-40 ${handsFree ? "!border-leaf !bg-leaf !text-white" : ""}`}
        aria-pressed={handsFree}
        aria-label={handsFree ? "Turn hands-free off" : "Turn hands-free on"}
        disabled={speech.muted || voice.mode === "text"}
        onClick={toggleHandsFree}
      >
        <Headphones className="h-5 w-5" aria-hidden />
      </button>
    </>
  );

  return (
    <div className="flex h-full flex-col">
      {/* Chat header: voice status on the left, mute and hands-free on the right. Fixed height, never overlaps messages. */}
      {messages.length > 0 && (
        <div className="flex h-14 shrink-0 items-center gap-2 border-b border-cream-line bg-white pl-4 pr-3">
          <VoiceAssistant status={visualStatus} compact seconds={voice.seconds} />
          {controls}
        </div>
      )}

      <div className="relative min-h-0 flex-1">
      {messages.length === 0 && <div className="absolute right-3 top-2 z-20 flex gap-2">{controls}</div>}

      <div className="h-full overflow-y-auto px-4 pb-3 pt-4 md:px-8" aria-live="polite">
        <div className={`mx-auto flex max-w-2xl flex-col gap-4 ${messages.length === 0 ? "min-h-full justify-center" : ""}`}>
          {messages.length === 0 && (
            <div className="pb-4">
              <VoiceAssistant status={visualStatus} seconds={voice.seconds} />
              <p className="mx-auto mt-4 max-w-sm text-center text-[16px] text-ink-soft">
                Bolo, main likh leti hoon. Sales, payments, aur reminders bolkar ya type karke batayein.
              </p>
              {handsFree && <p className="mx-auto mt-2 max-w-sm text-center text-[15px] font-semibold text-leaf-dark">Hands-free is on. Just speak after VAANI replies.</p>}
            </div>
          )}
          {messages.map((m) => <ChatBubble key={m.id} message={m} />)}
          {thinking && <ThinkingBubble />}
          <div ref={endRef} />
        </div>
      </div>
      </div>

      {/* Composer: a flex sibling of the chat (not fixed), so it always sits above the keyboard and the bottom bar. */}
      <div
        className="shrink-0 border-t border-cream-line bg-cream pt-3"
        // Pressing a button here must not blur the text box: blur hides the keyboard, the bottom bar reappears and the
        // composer jumps up between press and release, which swallows the tap. Clicks still fire normally.
        onMouseDown={(e) => { if ((e.target as HTMLElement).closest("button")) e.preventDefault(); }}
      >
        <div className="mx-auto max-w-2xl md:px-5">
          <ErrorBanner />
          {toast && (
            <p role="status" className="mx-3 mb-2 rounded-xl bg-leaf-light px-3.5 py-2.5 text-[15px] font-semibold text-leaf-dark">{toast}</p>
          )}
          {voiceNote && (
            <div role="alert" className="mx-3 mb-2 flex items-center gap-3 rounded-xl bg-amber-soft px-3.5 py-2.5 text-[15px] font-semibold text-amber-ink">
              <span className="min-w-0 flex-1">{voiceNote}</span>
              {voice.mode !== "text" && (
                <button type="button" className="tap shrink-0 rounded-lg bg-white px-3 text-[15px] font-bold text-leaf-dark" onClick={() => { setVoiceNote(null); toggleVoice(); }}>
                  Try again
                </button>
              )}
            </div>
          )}
          {voiceDraft && draft.trim() && (
            autoSend ? (
              <div className="mx-3 mb-2 overflow-hidden rounded-xl border border-cream-line bg-white" role="status">
                <div className="flex items-center gap-2 px-3.5 py-2">
                  <AudioLines className="h-4 w-4 shrink-0 text-leaf-dark" aria-hidden />
                  <span className="min-w-0 flex-1 text-[15px] font-semibold text-leaf-dark">Sending what I heard…</span>
                  <button type="button" className="tap rounded-lg px-3 text-[15px] font-bold text-brick" onClick={() => { setAutoSend(false); setDraft(""); setVoiceDraft(false); }}>Cancel</button>
                  <button type="button" className="tap rounded-lg px-3 text-[15px] font-bold text-leaf-dark" onClick={() => { setAutoSend(false); focusInput(); }}>Edit</button>
                </div>
                <div className="h-1 bg-cream-deep"><div className="h-full animate-countdown bg-saffron" /></div>
              </div>
            ) : (
              <p className="mx-4 mb-2 flex items-center gap-2 text-[15px] font-semibold text-leaf-dark">
                <AudioLines className="h-4 w-4 shrink-0" aria-hidden />
                This is what I heard. Fix it if needed, then send.
              </p>
            )
          )}
          {chips.length > 0 && (
            <div className="no-scrollbar mb-3 flex gap-2 overflow-x-auto px-3" role="group" aria-label="Quick replies">
              {chips.map((c) => (
                <button key={c.label} className="tap shrink-0 rounded-full border border-cream-edge bg-white px-4 text-[15px] font-semibold text-leaf-dark active:bg-leaf-light disabled:opacity-50" disabled={thinking} onClick={() => onChip(c)}>
                  {c.label}
                </button>
              ))}
            </div>
          )}
          <form className="flex items-end gap-2.5 px-3 pb-3" onSubmit={(e) => { e.preventDefault(); void submit(); }}>
            <div className="relative min-w-0 flex-1">
              <textarea
                ref={inputRef}
                rows={1}
                value={draft}
                onChange={(e) => { setDraft(e.target.value); setAutoSend(false); }}
                onKeyDown={(e) => { if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); void submit(); } }}
                placeholder={activeTask ? "Reply to VAANI…" : "Type or tap the mic…"}
                aria-label="Message"
                className="field max-h-28 min-h-[56px] resize-none rounded-2xl py-[15px] pl-4 pr-14 leading-snug"
              />
              <button
                type="submit"
                disabled={thinking || !draft.trim()}
                aria-label="Send"
                className="absolute bottom-1.5 right-1.5 flex h-11 w-11 items-center justify-center rounded-full bg-leaf text-white transition active:scale-95 disabled:bg-cream-deep disabled:text-ink-faint"
              ><SendHorizonal className="h-5 w-5" aria-hidden /></button>
            </div>
            <MicButton status={voice.status} seconds={voice.seconds} onToggle={toggleVoice} disabled={thinking} speaking={speech.isSpeaking} />
          </form>
        </div>
      </div>
    </div>
  );
}
