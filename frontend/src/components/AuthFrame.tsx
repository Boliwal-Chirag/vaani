import type { ReactNode } from "react";

export function AuthFrame({ title, subtitle, children, footer }: {
  title: string; subtitle: string; children: ReactNode; footer: ReactNode;
}) {
  const usesMockData = import.meta.env.DEV && import.meta.env.VITE_USE_MOCKS !== "false";
  return (
    <main className="flex min-h-full items-center justify-center bg-cream px-4 py-8 sm:px-6">
      <section className="w-full max-w-md">
        <div className="mb-6 flex items-center justify-center gap-3 sm:justify-start">
          <img src="/favicon.svg" alt="" className="h-12 w-12 rounded-2xl" />
          <div><p className="font-display text-[26px] font-extrabold leading-none tracking-tight text-leaf">VAANI</p>
            <p className="mt-1 text-[14px] text-ink-soft">Bolo, VAANI likh lega</p></div>
        </div>
        <div className="rounded-[28px] border border-cream-line bg-white p-5 shadow-entry sm:p-8">
          <p className="mb-2 inline-flex rounded-full bg-leaf-light px-3 py-1 text-[13px] font-bold uppercase tracking-[.08em] text-leaf-dark">Your shop, in your hands</p>
          <h1 className="font-display text-[30px] font-bold leading-tight text-ink">{title}</h1>
          <p className="mb-6 mt-2 text-[16px] leading-relaxed text-ink-soft">{subtitle}</p>
          {children}
        </div>
        <p className="mt-5 text-center text-[13px] text-ink-faint">
          {usesMockData ? "Mock mode uses shared sample data; it doesn’t test shop privacy." : "Your shop records are private to your account."}
        </p>
        <div className="mt-5">{footer}</div>
      </section>
    </main>
  );
}
