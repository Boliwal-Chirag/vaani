import { useCallback, useEffect, useRef, useState } from "react";

// Browsers block audio until the first tap or key press, so we never try to speak before that.
let userGesture = false;
if (typeof window !== "undefined") {
  const mark = () => { userGesture = true; };
  for (const ev of ["pointerdown", "touchstart", "keydown"]) window.addEventListener(ev, mark, { once: true, passive: true });
}
export const hasUserGesture = () => userGesture;

// Mute is remembered for the session (in memory), including when you leave and re-open the Ask screen.
let sessionMuted = false;

/** Speaks assistant replies (en-IN, falling back to the default voice) unless muted. */
export function useSpeechOutput() {
  const [isSpeaking, setIsSpeaking] = useState(false);
  const [muted, setMutedState] = useState(sessionMuted);
  const utteranceRef = useRef<SpeechSynthesisUtterance | null>(null);

  const cancel = useCallback(() => {
    if (typeof window !== "undefined" && "speechSynthesis" in window) window.speechSynthesis.cancel();
    utteranceRef.current = null;
    setIsSpeaking(false);
  }, []);

  const speak = useCallback((message: string) => {
    if (sessionMuted || !userGesture) return false;
    if (typeof window === "undefined" || !("speechSynthesis" in window) || !message.trim()) return false;
    window.speechSynthesis.cancel();
    const utterance = new SpeechSynthesisUtterance(message);
    utterance.lang = "en-IN";
    utterance.onstart = () => {
      if (utteranceRef.current === utterance) setIsSpeaking(true);
    };
    utterance.onend = () => {
      if (utteranceRef.current === utterance) {
        utteranceRef.current = null;
        setIsSpeaking(false);
      }
    };
    utterance.onerror = () => {
      if (utteranceRef.current === utterance) {
        utteranceRef.current = null;
        setIsSpeaking(false);
      }
    };
    utteranceRef.current = utterance;
    setIsSpeaking(true);
    window.speechSynthesis.speak(utterance);
    return true;
  }, []);

  const setMuted = useCallback((value: boolean) => {
    sessionMuted = value;
    setMutedState(value);
    if (value) cancel();
  }, [cancel]);

  useEffect(() => () => {
    if (typeof window !== "undefined" && "speechSynthesis" in window) window.speechSynthesis.cancel();
  }, []);

  return { isSpeaking, speak, cancel, muted, setMuted };
}
