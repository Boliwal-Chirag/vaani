import { ClipboardList, Home, Mic, Package, Users } from "lucide-react";
import { NavLink } from "react-router-dom";
import type { ReactNode } from "react";

const items = [
  { to: "/", label: "Home", icon: Home, end: true },
  { to: "/customers", label: "Customers", icon: Users, end: false },
  { to: "/assistant", label: "Ask", icon: Mic, end: false, hero: true },
  { to: "/stock", label: "Stock", icon: Package, end: false },
  { to: "/tasks", label: "Tasks", icon: ClipboardList, end: false },
];

type Badges = Partial<Record<string, number>>;

function Badge({ count, className = "" }: { count: number; className?: string }) {
  return (
    <span
      className={`flex h-[20px] min-w-[20px] items-center justify-center rounded-full bg-brick px-1.5 text-[12px] font-bold leading-none text-white ${className}`}
      aria-label={`${count} due`}
    >
      {count}
    </span>
  );
}

/**
 * Phone navigation. Five equal slots, nothing raised above the bar, so it never collides with the
 * Ask composer. "Ask" is the one saffron pill: it is the app's main job.
 * `hidden` collapses the bar on touch devices while a text field has focus (on-screen keyboard open).
 */
export function BottomNav({ badges, hidden = false }: { badges: Badges; hidden?: boolean }) {
  return (
    <nav
      className={`pb-safe shrink-0 border-t border-cream-line bg-white md:hidden ${hidden ? "[@media(pointer:coarse)]:hidden" : ""}`}
      aria-label="Main"
    >
      <ul className="mx-auto grid max-w-lg grid-cols-5 px-1">
        {items.map(({ to, label, icon: Icon, end, hero }) => {
          const count = badges[to] ?? 0;
          return (
            <li key={to}>
              <NavLink
                to={to}
                end={end}
                className="flex min-h-[64px] flex-col items-center justify-center gap-1 text-[13px] font-semibold"
              >
                {({ isActive }) => (
                  <>
                    <span
                      className={`relative flex h-8 w-14 items-center justify-center rounded-full transition-colors ${
                        hero
                          ? isActive ? "bg-leaf text-white" : "bg-saffron text-ink"
                          : isActive ? "bg-leaf-light text-leaf-dark" : "text-ink-soft"
                      }`}
                    >
                      <Icon className="h-[22px] w-[22px]" aria-hidden strokeWidth={isActive ? 2.4 : 2} />
                      {count > 0 && <Badge count={count} className="absolute -right-1 -top-1.5 ring-2 ring-white" />}
                    </span>
                    <span className={isActive ? "text-leaf-dark" : "text-ink-soft"}>{label}</span>
                  </>
                )}
              </NavLink>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}

/** Desktop and tablet rail (md and up). Same destinations, same order, same Ask emphasis. */
export function SideNav({ badges, brand, footer }: { badges: Badges; brand: ReactNode; footer?: ReactNode }) {
  return (
    <aside className="hidden w-64 shrink-0 flex-col border-r border-cream-line bg-cream-deep/60 px-4 pb-6 pt-7 md:flex">
      <div className="px-2">{brand}</div>
      <nav aria-label="Main" className="mt-9">
        <ul className="space-y-1.5">
          {items.map(({ to, label, icon: Icon, end, hero }) => {
            const count = badges[to] ?? 0;
            return (
              <li key={to}>
                <NavLink
                  to={to}
                  end={end}
                  className={({ isActive }) =>
                    `flex min-h-[48px] items-center gap-3 rounded-xl px-3.5 text-[16px] font-semibold transition-colors ${
                      hero
                        ? isActive ? "bg-leaf text-white" : "bg-saffron text-ink hover:brightness-95"
                        : isActive ? "border border-cream-line bg-white text-leaf-dark" : "border border-transparent text-ink-soft hover:bg-white/70"
                    }`
                  }
                >
                  <Icon className="h-5 w-5 shrink-0" aria-hidden />
                  <span className="flex-1">{label}</span>
                  {count > 0 && <Badge count={count} />}
                </NavLink>
              </li>
            );
          })}
        </ul>
      </nav>
      <div className="mt-auto px-1">{footer}</div>
    </aside>
  );
}
