import { formatINR } from "../lib/formatINR";

type Tone = "plain" | "owed" | "auto";

/**
 * Displays money. With tone="owed" a positive balance is red, zero is green and a negative
 * balance is shown as credit (docs: "Show a negative balance as credit").
 */
export function MoneyText({
  amount, tone = "plain", className = "",
}: { amount: number; tone?: Tone; className?: string }) {
  if (tone === "owed" || tone === "auto") {
    if (amount < 0) return <span className={`num font-semibold text-leaf ${className}`}>{formatINR(-amount)} credit</span>;
    if (amount === 0) return <span className={`num font-semibold text-leaf ${className}`}>{formatINR(0)}</span>;
    return <span className={`num font-semibold text-brick ${className}`}>{formatINR(amount)}</span>;
  }
  return <span className={`num ${className}`}>{formatINR(amount)}</span>;
}
