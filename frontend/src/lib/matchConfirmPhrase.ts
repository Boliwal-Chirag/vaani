export type ConfirmMatch = "confirm" | "cancel" | null;

const CONFIRM = new Set(["haan", "ha", "yes", "confirm", "ok", "kar do", "theek hai"]);
const CANCEL = new Set(["nahi", "no", "cancel", "ruko", "rehne do"]);

/**
 * Voice confirm. Pure, no LLM. Matches only when the WHOLE utterance is one of the phrases
 * (after trimming, lowercasing and dropping trailing punctuation that speech-to-text adds).
 * "nahi, 4 bag" or "haan par 4 bag" return null, so they go through as normal commands.
 */
export function matchConfirmPhrase(text: string): ConfirmMatch {
  const t = text.trim().toLowerCase().replace(/[\s.!?,।]+$/u, "").replace(/\s+/g, " ");
  if (CONFIRM.has(t)) return "confirm";
  if (CANCEL.has(t)) return "cancel";
  return null;
}
