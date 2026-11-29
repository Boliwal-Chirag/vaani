import { useQueryClient } from "@tanstack/react-query";
import {
  createContext, useCallback, useContext, useEffect, useMemo, useReducer, useRef, useState, type ReactNode,
} from "react";
import { toApiError } from "../api/client";
import {
  cancelAction, confirmAction, patchAction, postCommand, type AnyProposal,
} from "../api/endpoints";
import type { AssistantResponse, ProposedAction, Task } from "../api/types";
import { useDueTasks } from "../hooks/queries";

export type CardStatus =
  | "pending" | "confirming" | "cancelling" | "patching"
  | "confirmed" | "cancelled" | "handled" | "disabled";

export interface CardState {
  action: ProposedAction;
  status: CardStatus;
  resultMessage?: string;
  error?: { code: string; message: string };
}

export interface ChatMessage {
  id: string;
  role: "user" | "assistant";
  text: string;
  kind?: AssistantResponse["kind"] | "TASK_PROMPT" | "REMINDER" | "ERROR";
  card?: CardState;
}

export interface Banner { code: string; message: string; lastText: string }

interface State {
  messages: ChatMessage[];
  conversationId: string | undefined;
  thinking: boolean;
  activeTask: Task | null;
  banner: Banner | null;
  editingId: string | null;
}

type Act =
  | { t: "add"; m: ChatMessage }
  | { t: "card"; id: string; patch: Partial<CardState> }
  | { t: "thinking"; v: boolean }
  | { t: "conv"; id: string }
  | { t: "active"; task: Task | null }
  | { t: "banner"; b: Banner | null }
  | { t: "edit"; id: string | null }
  | { t: "reset" };

const initial: State = { messages: [], conversationId: undefined, thinking: false, activeTask: null, banner: null, editingId: null };

function reducer(s: State, a: Act): State {
  switch (a.t) {
    case "add": return { ...s, messages: [...s.messages, a.m] };
    case "card":
      return {
        ...s,
        messages: s.messages.map((m) => (m.id === a.id && m.card ? { ...m, card: { ...m.card, ...a.patch } } : m)),
      };
    case "thinking": return { ...s, thinking: a.v };
    case "conv": return { ...s, conversationId: a.id };
    case "active": return { ...s, activeTask: a.task };
    case "banner": return { ...s, banner: a.b };
    case "edit": return { ...s, editingId: a.id };
    case "reset": return { ...initial };
  }
}

interface Ctx extends State {
  send: (text: string) => Promise<void>;
  retryLast: () => Promise<void>;
  confirm: (msgId: string) => Promise<void>;
  cancel: (msgId: string) => Promise<void>;
  /** Returns an error message to show inside the sheet, or null on success. */
  saveEdit: (msgId: string, proposal: AnyProposal) => Promise<string | null>;
  openEdit: (msgId: string) => void;
  closeEdit: () => void;
  askTask: (task: Task) => void;
  dismissBanner: () => void;
  resetChat: () => void;
  dueCount: number;
  /** Bumped whenever something wants the text box focused (e.g. mic failed). */
  focusTick: number;
  requestFocus: () => void;
}

const ChatContext = createContext<Ctx | null>(null);
export const useChat = () => {
  const c = useContext(ChatContext);
  if (!c) throw new Error("useChat must be inside ChatProvider");
  return c;
};

let idSeq = 0;
const mid = () => `m${++idSeq}`;

export function ChatProvider({ children }: { children: ReactNode }) {
  const [state, dispatch] = useReducer(reducer, initial);
  const qc = useQueryClient();
  const ref = useRef(state);
  ref.current = state;
  const busy = useRef(false);
  const announced = useRef(new Set<string>());
  const [focusTick, setFocusTick] = useState(0);

  const due = useDueTasks();

  // ---- send a command ----
  const run = useCallback(async (text: string, addUser: boolean) => {
    if (busy.current) return;
    busy.current = true;
    if (addUser) dispatch({ t: "add", m: { id: mid(), role: "user", text } });
    dispatch({ t: "thinking", v: true });
    dispatch({ t: "banner", b: null });
    try {
      const s = ref.current;
      const res = await postCommand({
        conversationId: s.conversationId,
        message: text,
        ...(s.activeTask ? { taskId: s.activeTask.id } : {}),
      });
      dispatch({ t: "conv", id: res.conversationId });
      dispatch({
        t: "add",
        m: {
          id: mid(), role: "assistant", text: res.reply, kind: res.kind,
          card: res.action ? { action: res.action, status: "pending" } : undefined,
        },
      });
      if (res.kind === "PROPOSAL") dispatch({ t: "active", task: null });
    } catch (e) {
      const err = toApiError(e);
      dispatch({ t: "add", m: { id: mid(), role: "assistant", text: err.message, kind: "ERROR" } });
      dispatch({ t: "banner", b: { code: err.code, message: err.message, lastText: text } });
    } finally {
      dispatch({ t: "thinking", v: false });
      busy.current = false;
    }
  }, []);

  const send = useCallback(async (raw: string) => {
    const text = raw.trim();
    if (text) await run(text, true);
  }, [run]);

  const retryLast = useCallback(async () => {
    const b = ref.current.banner;
    if (b) await run(b.lastText, false);
  }, [run]);

  // ---- card actions ----
  const confirm = useCallback(async (id: string) => {
    const msg = ref.current.messages.find((m) => m.id === id);
    if (!msg?.card || msg.card.status !== "pending") return; // blocks double taps
    dispatch({ t: "card", id, patch: { status: "confirming", error: undefined } });
    try {
      const r = await confirmAction(msg.card.action.actionId);
      dispatch({ t: "card", id, patch: { status: "confirmed", resultMessage: r.message } });
      qc.invalidateQueries(); // dashboard, customers, products, sales, tasks (incl. due)
    } catch (e) {
      const err = toApiError(e);
      if (err.code === "INSUFFICIENT_STOCK") {
        dispatch({ t: "card", id, patch: { status: "pending", error: { code: err.code, message: err.message } } });
        if (msg.card.action.intent === "RECORD_SALE") dispatch({ t: "edit", id });
      } else if (err.code === "ACTION_NOT_PENDING") {
        dispatch({ t: "card", id, patch: { status: "handled", error: { code: err.code, message: err.message } } });
        qc.invalidateQueries();
      } else if (err.code === "NOT_FOUND") {
        dispatch({ t: "card", id, patch: { status: "disabled", error: { code: err.code, message: err.message } } });
      } else {
        // LLM_UNAVAILABLE / NETWORK_ERROR / anything else: stay pending, Confirm doubles as Retry (idempotent)
        dispatch({ t: "card", id, patch: { status: "pending", error: { code: err.code, message: err.message } } });
      }
    }
  }, [qc]);

  const cancel = useCallback(async (id: string) => {
    const msg = ref.current.messages.find((m) => m.id === id);
    if (!msg?.card || msg.card.status !== "pending") return;
    dispatch({ t: "card", id, patch: { status: "cancelling", error: undefined } });
    try {
      await cancelAction(msg.card.action.actionId);
      dispatch({ t: "card", id, patch: { status: "cancelled" } });
      dispatch({ t: "active", task: null });
    } catch (e) {
      const err = toApiError(e);
      if (err.code === "ACTION_NOT_PENDING") {
        dispatch({ t: "card", id, patch: { status: "handled", error: { code: err.code, message: err.message } } });
        qc.invalidateQueries();
      } else if (err.code === "NOT_FOUND") {
        dispatch({ t: "card", id, patch: { status: "disabled", error: { code: err.code, message: err.message } } });
      } else {
        dispatch({ t: "card", id, patch: { status: "pending", error: { code: err.code, message: err.message } } });
      }
    }
  }, [qc]);

  const saveEdit = useCallback(async (id: string, proposal: AnyProposal): Promise<string | null> => {
    const msg = ref.current.messages.find((m) => m.id === id);
    if (!msg?.card) return "This card is no longer available.";
    dispatch({ t: "card", id, patch: { status: "patching" } });
    try {
      const fresh = await patchAction(msg.card.action.actionId, proposal);
      dispatch({ t: "card", id, patch: { action: fresh, status: "pending", error: undefined } });
      return null;
    } catch (e) {
      const err = toApiError(e);
      if (err.code === "ACTION_NOT_PENDING") {
        dispatch({ t: "card", id, patch: { status: "handled", error: { code: err.code, message: err.message } } });
        qc.invalidateQueries();
        dispatch({ t: "edit", id: null });
        return null;
      }
      if (err.code === "NOT_FOUND") {
        dispatch({ t: "card", id, patch: { status: "disabled", error: { code: err.code, message: err.message } } });
        dispatch({ t: "edit", id: null });
        return null;
      }
      // INSUFFICIENT_STOCK etc: keep the previous proposal, show the message in the sheet
      dispatch({ t: "card", id, patch: { status: "pending" } });
      return err.message;
    }
  }, [qc]);

  // ---- due-task prompts ----
  useEffect(() => {
    const list = due.data;
    if (!list) return;
    const s = ref.current;
    // one-off reminders (supplier call etc.): announce once, never block the chat
    for (const t of list) {
      if (t.type !== "PAYMENT_FOLLOWUP" && !announced.current.has(t.id)) {
        announced.current.add(t.id);
        dispatch({ t: "add", m: { id: mid(), role: "assistant", kind: "REMINDER", text: `Reminder: ${t.title}` } });
      }
    }
    if (s.activeTask) return; // one follow-up at a time, never mix taskIds
    const next = list
      .filter((t) => t.type === "PAYMENT_FOLLOWUP" && t.prompt && !announced.current.has(t.id))
      .sort((a, b) => a.dueAt.localeCompare(b.dueAt))[0];
    if (next) {
      announced.current.add(next.id);
      dispatch({ t: "add", m: { id: mid(), role: "assistant", kind: "TASK_PROMPT", text: next.prompt! } });
      dispatch({ t: "active", task: next });
    }
  }, [due.data, state.activeTask]);

  const askTask = useCallback((task: Task) => {
    if (!task.prompt) return;
    announced.current.add(task.id);
    dispatch({ t: "add", m: { id: mid(), role: "assistant", kind: "TASK_PROMPT", text: task.prompt } });
    dispatch({ t: "active", task });
  }, []);

  const resetChat = useCallback(() => {
    announced.current.clear();
    dispatch({ t: "reset" });
  }, []);

  const value = useMemo<Ctx>(() => ({
    ...state,
    send, retryLast, confirm, cancel, saveEdit,
    openEdit: (id) => dispatch({ t: "edit", id }),
    closeEdit: () => dispatch({ t: "edit", id: null }),
    askTask,
    dismissBanner: () => dispatch({ t: "banner", b: null }),
    resetChat,
    dueCount: due.data?.length ?? 0,
    focusTick,
    requestFocus: () => setFocusTick((n) => n + 1),
  }), [state, send, retryLast, confirm, cancel, saveEdit, askTask, resetChat, due.data, focusTick]);

  return <ChatContext.Provider value={value}>{children}</ChatContext.Provider>;
}
