// Display only. The browser clock is never used to decide whether something is "due".
// Backend dates carry an explicit offset, so we render them in Asia/Kolkata.

const dayMonth = new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", timeZone: "Asia/Kolkata" });
const time = new Intl.DateTimeFormat("en-IN", {
  hour: "numeric",
  minute: "2-digit",
  hour12: true,
  timeZone: "Asia/Kolkata",
});

export function formatDue(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return `${dayMonth.format(d)}, ${time.format(d).toUpperCase()}`;
}

export function formatDay(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return dayMonth.format(d);
}

/** "2026-11-28T09:00:00+05:30" -> "2026-11-28T09:00" (value for <input type=datetime-local>). */
export function isoToLocalInput(iso: string): string {
  return iso.slice(0, 16);
}

/** "2026-11-28T09:00" -> "2026-11-28T09:00:00+05:30". */
export function localInputToIso(v: string): string {
  return `${v}:00+05:30`;
}
