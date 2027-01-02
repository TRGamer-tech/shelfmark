// A price as it was typed in.

/**
 * "12.50", "12,50", "1,234.50" and "1.234,50" all say what they say to whoever types them: the last mark stands
 * before the cents, unless three digits follow it. Then it parts the thousands, as every mark before it does.
 * Zero for what is no price.
 */
export function readPrice(text: string): number {
  const typed = text.replace(/[^\d.,]/g, "");
  const at = Math.max(typed.lastIndexOf("."), typed.lastIndexOf(","));
  const digits = (part: string) => part.replace(/\D/g, "");
  const cents = at < 0 ? "" : digits(typed.slice(at));
  const amount = at < 0 || cents.length === 3 ? Number(digits(typed)) : Number(`${digits(typed.slice(0, at))}.${cents}`);
  return Number.isFinite(amount) && amount > 0 ? amount : 0;
}
