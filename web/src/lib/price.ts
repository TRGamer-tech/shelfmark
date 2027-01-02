// A price as it was typed in.

/** With its thousands set apart: "1.299,00" here, "1,299.00" there, and "1.299" or "1,299": no price has three digits behind its point. */
const THOUSANDS = /^[1-9]\d{0,2}(?:(?:\.\d{3})+(?:,\d{0,2})?|(?:,\d{3})+(?:\.\d{0,2})?)$/;

/**
 * "12.50", "12,50", "1,234.50" and "1.234,50" all say what they say to whoever types them: the last mark stands
 * before the cents, unless three digits follow it. Then it parts the thousands, as every mark before it does. The app
 * reads it the same way. Zero for what is no price.
 */
export function readPrice(text: string): number {
  const typed = text.replace(/[^\d.,]/g, "");
  // Without the mark between the thousands there is at most the one before the cents.
  const plain = THOUSANDS.test(typed) ? typed.replaceAll(/[.,]/.exec(typed)![0], "") : typed;
  const at = Math.max(plain.lastIndexOf("."), plain.lastIndexOf(","));
  const digits = (part: string) => part.replace(/\D/g, "");
  const amount = at < 0 ? Number(plain) : Number(`${digits(plain.slice(0, at))}.${digits(plain.slice(at))}`);
  return Number.isFinite(amount) && amount > 0 ? amount : 0;
}
