import { useCallback, useEffect, useRef, useState } from "react";
import { toApiError } from "../api/client";
import { transcribeAudio } from "../api/endpoints";
import { blobToWav } from "../lib/wav";

export type VoiceStatus = "idle" | "recording" | "uploading";

export type SttMode = "server" | "browser" | "text";

interface Options {
  /** Transcript goes into the input box as an editable preview. */
  onTranscript: (text: string) => void;
  /** Short, user-safe message. The caller should show it and focus the text input. */
  onError: (message: string) => void;
  /** Hands-free only: stop listening if nobody speaks for this long. Read each time listening starts. */
  silenceTimeoutMs?: number;
  /** Called when listening was stopped because of silence (nothing is uploaded). */
  onSilence?: () => void;
}

const MAX_SECONDS = 20; // the backend limit is 5 MB; 20 s of 16 kHz mono WAV is about 640 KB
const STT_MODE: SttMode = import.meta.env.VITE_STT_MODE === "browser" ? "browser" : import.meta.env.VITE_STT_MODE === "text" ? "text" : "server";

const DIDNT_CATCH = "I didn't catch that. Try again, or type instead.";

/** Picks the recording format at runtime: webm/opus where supported, else mp4 (iOS Safari). */
function pickMime(): { mime: string | undefined; ext: string } {
  const candidates: [string, string][] = [
    ["audio/webm;codecs=opus", "webm"],
    ["audio/webm", "webm"],
    ["audio/mp4", "m4a"],
  ];
  if (typeof MediaRecorder !== "undefined" && MediaRecorder.isTypeSupported) {
    for (const [m, ext] of candidates) if (MediaRecorder.isTypeSupported(m)) return { mime: m, ext };
  }
  return { mime: undefined, ext: "webm" };
}

function micErrorMessage(e: unknown): string {
  const name = (e as { name?: string })?.name;
  if (name === "NotAllowedError" || name === "SecurityError")
    return "Microphone permission was denied. You can type your message instead.";
  if (name === "NotFoundError" || name === "OverconstrainedError")
    return "No microphone was found. You can type your message instead.";
  return "I couldn't use the microphone. You can type your message instead.";
}

/**
 * Voice adapter. Three interchangeable modes (VITE_STT_MODE):
 *  - "server":  MediaRecorder -> 16 kHz mono WAV -> POST /voice/transcriptions -> transcript
 *  - "browser": client-side dictation (Web Speech API), no upload.
 *  - "text":    no recording. The mic button points to typing or keyboard dictation (e.g. Wispr Flow).
 */
export function useVoiceInput({ onTranscript, onError, silenceTimeoutMs, onSilence }: Options) {
  const [status, setStatus] = useState<VoiceStatus>("idle");
  const [seconds, setSeconds] = useState(0);
  const recorder = useRef<MediaRecorder | null>(null);
  const stream = useRef<MediaStream | null>(null);
  const chunks = useRef<Blob[]>([]);
  const timer = useRef<number | undefined>(undefined);
  const recognition = useRef<{ stop: () => void } | null>(null);
  const cb = useRef({ onTranscript, onError, silenceTimeoutMs, onSilence });
  cb.current = { onTranscript, onError, silenceTimeoutMs, onSilence };
  const cancelled = useRef(false);
  const audioCtx = useRef<AudioContext | null>(null);
  const silenceTimer = useRef<number | undefined>(undefined);

  const clearTimer = () => {
    if (timer.current) window.clearInterval(timer.current);
    timer.current = undefined;
  };
  const releaseStream = () => {
    window.clearInterval(silenceTimer.current);
    silenceTimer.current = undefined;
    void audioCtx.current?.close().catch(() => undefined);
    audioCtx.current = null;
    stream.current?.getTracks().forEach((t) => t.stop());
    stream.current = null;
  };
  const startTimer = (onMax: () => void) => {
    setSeconds(0);
    let n = 0;
    timer.current = window.setInterval(() => {
      n += 1;
      setSeconds(n);
      if (n >= MAX_SECONDS) onMax();
    }, 1000);
  };

  useEffect(() => () => { clearTimer(); releaseStream(); recognition.current?.stop(); }, []);

  // ---------- server mode ----------
  const stopServer = useCallback(() => {
    const r = recorder.current;
    if (r && r.state !== "inactive") r.stop();
  }, []);

  const startServer = useCallback(async () => {
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === "undefined") {
      cb.current.onError("Voice needs a secure (HTTPS) page and a supported browser. Please type instead.");
      return;
    }
    try {
      stream.current = await navigator.mediaDevices.getUserMedia({ audio: true });
    } catch (e) {
      cb.current.onError(micErrorMessage(e));
      return;
    }
    const { mime } = pickMime();
    const r = new MediaRecorder(stream.current, mime ? { mimeType: mime } : undefined);
    chunks.current = [];
    r.ondataavailable = (ev) => { if (ev.data.size > 0) chunks.current.push(ev.data); };
    r.onstop = async () => {
      clearTimer();
      releaseStream();
      if (cancelled.current) { cancelled.current = false; setStatus("idle"); return; }
      const blob = new Blob(chunks.current, { type: r.mimeType || mime || "audio/webm" });
      if (blob.size < 800) { // basically silence / accidental tap
        setStatus("idle");
        cb.current.onError(DIDNT_CATCH);
        return;
      }
      setStatus("uploading");
      let wav: Blob;
      try {
        wav = await blobToWav(blob); // the backend rejects WebM/MP4, so always upload WAV
      } catch {
        setStatus("idle");
        cb.current.onError("I couldn't read that recording. Try again, or type instead.");
        return;
      }
      try {
        const { transcript } = await transcribeAudio(wav, "command.wav");
        setStatus("idle");
        if (transcript.trim()) cb.current.onTranscript(transcript.trim());
        else cb.current.onError(DIDNT_CATCH); // empty transcript: never call /assistant/commands
      } catch (e) {
        setStatus("idle");
        const err = toApiError(e);
        cb.current.onError(
          err.code === "LLM_UNAVAILABLE"
            ? "I couldn't turn that into text right now. Please try again or type instead."
            : err.message,
        );
      }
    };
    recorder.current = r;
    cancelled.current = false;
    r.start();
    setStatus("recording");
    startTimer(stopServer);

    // Hands-free: if nobody speaks for N seconds, stop. If they never spoke, nothing is uploaded.
    const limit = cb.current.silenceTimeoutMs;
    const AC: typeof AudioContext | undefined =
      window.AudioContext ?? (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (limit && AC && stream.current) {
      try {
        const ac = new AC();
        audioCtx.current = ac;
        const analyser = ac.createAnalyser();
        analyser.fftSize = 1024;
        ac.createMediaStreamSource(stream.current).connect(analyser);
        const data = new Float32Array(analyser.fftSize);
        let heard = false;
        let quietSince = performance.now();
        silenceTimer.current = window.setInterval(() => {
          analyser.getFloatTimeDomainData(data);
          let sum = 0;
          for (const x of data) sum += x * x;
          const now = performance.now();
          if (Math.sqrt(sum / data.length) > 0.02) { heard = true; quietSince = now; return; }
          if (now - quietSince < limit) return;
          window.clearInterval(silenceTimer.current);
          if (heard) { stopServer(); return; }  // they spoke, then paused: send what we have
          cancelled.current = true;             // they never spoke: drop it
          stopServer();
          cb.current.onSilence?.();
        }, 200);
      } catch { /* no silence detection: the 20 s cap still applies */ }
    }
  }, [stopServer]);

  // ---------- browser dictation mode ----------
  const startBrowser = useCallback(() => {
    const W = window as unknown as Record<string, unknown>;
    const Ctor = (W.SpeechRecognition ?? W.webkitSpeechRecognition) as (new () => any) | undefined;
    if (!Ctor) {
      cb.current.onError("Dictation isn't supported in this browser. Please type instead.");
      return;
    }
    const rec = new Ctor();
    rec.lang = "en-IN";
    rec.interimResults = false;
    rec.maxAlternatives = 1;
    let got = false;
    rec.onresult = (ev: any) => {
      got = true;
      const text = ev.results?.[0]?.[0]?.transcript as string | undefined;
      if (text?.trim()) cb.current.onTranscript(text.trim());
    };
    rec.onerror = (ev: any) => {
      got = true;
      cb.current.onError(
        ev.error === "not-allowed" ? micErrorMessage({ name: "NotAllowedError" }) : "Dictation failed. Please type instead.",
      );
    };
    rec.onend = () => {
      clearTimer();
      setStatus("idle");
      recognition.current = null;
      if (!got) cb.current.onError(DIDNT_CATCH);
    };
    recognition.current = rec;
    rec.start();
    setStatus("recording");
    startTimer(() => rec.stop());
  }, []);

  /** Stops listening without uploading or transcribing anything. */
  const cancel = useCallback(() => {
    if (recorder.current && recorder.current.state !== "inactive") { cancelled.current = true; recorder.current.stop(); }
    recognition.current?.stop();
  }, []);

  const toggle = useCallback(() => {
    if (STT_MODE === "text") {
      cb.current.onError("Typing mode is on. Type in the box, or use your keyboard's microphone (Wispr Flow or Google voice typing).");
      return;
    }
    if (status === "uploading") return;
    if (STT_MODE === "browser") {
      if (status === "recording") recognition.current?.stop();
      else startBrowser();
      return;
    }
    if (status === "recording") stopServer();
    else void startServer();
  }, [status, startBrowser, startServer, stopServer]);

  return { status, seconds, toggle, cancel, mode: STT_MODE };
}
