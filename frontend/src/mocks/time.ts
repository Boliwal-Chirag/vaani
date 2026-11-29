const IST = 19_800_000; // +05:30
const DAY = 86_400_000;
const pad = (n: number) => String(n).padStart(2, "0");

export function toIso(ms: number): string {
  const d = new Date(ms + IST);
  return `${d.getUTCFullYear()}-${pad(d.getUTCMonth() + 1)}-${pad(d.getUTCDate())}T${pad(d.getUTCHours())}:${pad(
    d.getUTCMinutes(),
  )}:${pad(d.getUTCSeconds())}+05:30`;
}

export function istDayKey(ms: number): number {
  return Math.floor((ms + IST) / DAY);
}

/** Epoch ms for `hour:00` IST, `dayOffset` days after the IST day of `ms`. */
export function atHour(ms: number, dayOffset: number, hour: number): number {
  const dayStart = istDayKey(ms) * DAY - IST;
  return dayStart + dayOffset * DAY + hour * 3_600_000;
}
