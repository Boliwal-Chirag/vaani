import { Bell, MessageCircleQuestion, TriangleAlert } from "lucide-react";
import type { ChatMessage } from "../state/chat";
import { ProposalCard } from "./ProposalCard";

export function ChatBubble({ message }: { message: ChatMessage }) {
  if (message.role === "user") {
    return (
      <div className="flex animate-rise justify-end">
        <p className="max-w-[85%] whitespace-pre-wrap rounded-2xl rounded-br-md bg-leaf px-4 py-3 text-[17px] leading-snug text-white md:max-w-[70%]">
          {message.text}
        </p>
      </div>
    );
  }

  const tone =
    message.kind === "ERROR"
      ? "border-brick/30 bg-brick-light text-brick"
      : message.kind === "TASK_PROMPT" || message.kind === "REMINDER"
        ? "border-saffron/50 bg-saffron-light text-ink"
        : "border-cream-line bg-white text-ink";
  const Icon = message.kind === "ERROR" ? TriangleAlert : message.kind === "CLARIFICATION" ? MessageCircleQuestion : message.kind === "TASK_PROMPT" || message.kind === "REMINDER" ? Bell : null;
  const iconTone = message.kind === "ERROR" ? "text-brick" : "text-saffron-dark";

  return (
    <div className="flex animate-rise flex-col items-start gap-2.5">
      <div className={`flex max-w-[90%] gap-2.5 whitespace-pre-wrap rounded-2xl rounded-bl-md border px-4 py-3 text-[17px] leading-snug md:max-w-[75%] ${tone}`}>
        {Icon && <Icon className={`mt-0.5 h-[18px] w-[18px] shrink-0 ${iconTone}`} aria-hidden />}
        <span>{message.text}</span>
      </div>
      {message.card && <ProposalCard messageId={message.id} card={message.card} />}
    </div>
  );
}

export function ThinkingBubble() {
  return (
    <div className="flex animate-rise justify-start" role="status" aria-label="VAANI is thinking">
      <div className="flex gap-1.5 rounded-2xl rounded-bl-md border border-cream-line bg-white px-4 py-4">
        {[0, 1, 2].map((i) => (
          <span key={i} className="h-2 w-2 animate-dot rounded-full bg-ink-soft" style={{ animationDelay: `${i * 0.18}s` }} />
        ))}
      </div>
    </div>
  );
}
