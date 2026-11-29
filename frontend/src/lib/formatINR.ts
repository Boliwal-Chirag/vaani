const nf = new Intl.NumberFormat("en-IN", { maximumFractionDigits: 0 });

/** Money is always integer rupees. This is the ONLY money formatter. */
export function formatINR(amount: number): string {
  const sign = amount < 0 ? "-" : "";
  return `${sign}₹${nf.format(Math.abs(amount))}`;
}

export function formatNumber(n: number): string {
  return nf.format(n);
}
