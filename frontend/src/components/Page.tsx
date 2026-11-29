import type { ReactNode } from "react";

/** `wide` pages (Home, Customer detail) use two columns from the `lg` breakpoint. */
export function Page({
  title, subtitle, children, action, wide,
}: { title: string; subtitle?: string; children: ReactNode; action?: ReactNode; wide?: boolean }) {
  return (
    <div className={`mx-auto w-full max-w-lg px-4 pb-10 pt-6 md:px-8 md:pt-10 ${wide ? "md:max-w-5xl" : "md:max-w-3xl"}`}>
      <div className="mb-5 flex items-end justify-between gap-3">
        <div className="min-w-0">
          <h1 className="font-display text-[30px] font-bold leading-[1.1] tracking-tight md:text-[34px]">{title}</h1>
          {subtitle && <p className="mt-1 text-[16px] text-ink-soft">{subtitle}</p>}
        </div>
        {action}
      </div>
      {children}
    </div>
  );
}

/** A ledger heading: title on the left, optional link on the right, ruled underneath. */
export function Section({
  title, children, right, className = "",
}: { title: string; children: ReactNode; right?: ReactNode; className?: string }) {
  return (
    <section className={`mt-8 ${className}`}>
      <div className="mb-3 flex items-baseline justify-between gap-3 border-b border-cream-line pb-2">
        <h2 className="font-display text-[20px] font-bold leading-tight">{title}</h2>
        {right}
      </div>
      {children}
    </section>
  );
}
