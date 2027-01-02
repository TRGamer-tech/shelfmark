// Small things about texts that several places have to do alike.

/** Half of a sign that takes two places in a text, an emoji for instance, without its other half, and the sign that stands for nothing at all. */
const UNWRITABLE = /\p{Cs}|\0/u;
const UNWRITABLE_ALL = /\p{Cs}|\0/gu;

/**
 * A text as the server can keep it. It refuses a document that holds half an emoji or a NUL, whatever
 * else is in it, and with it everything that was changed since. Both come into a text by themselves: the one
 * where something cuts after so many signs, the other out of a file.
 */
export function writable(text: string): string {
  return UNWRITABLE.test(text) ? text.replace(UNWRITABLE_ALL, "") : text;
}

/** The same for everything that stands in something that is sent. What is fine already comes back as it is. */
export function writableAll<T>(value: T): T {
  if (typeof value === "string") return writable(value) as T;
  if (Array.isArray(value)) {
    const items = value.map(writableAll);
    return (items.some((item, index) => item !== value[index]) ? items : value) as T;
  }
  if (typeof value !== "object" || value === null) return value;
  let changed = false;
  const out: Record<string, unknown> = {};
  for (const [key, item] of Object.entries(value)) {
    out[writable(key)] = writableAll(item);
    changed ||= out[key] !== item;
  }
  return changed ? (out as T) : value;
}

/** The first [most] signs of a text. It never ends in the middle of an emoji. */
export function cut(text: string, most: number): string {
  const half = /[\uD800-\uDBFF]/.test(text.charAt(most - 1));
  return text.slice(0, Math.max(0, half ? most - 1 : most));
}

const PLAIN = /^[\x00-\x7f]*$/;

/**
 * A text for searching: in small letters and without the marks above and below them, so that "marquez"
 * finds "García Márquez". Catalogues write a letter with its mark as one sign or as two, which comes to the same here.
 */
export function folded(text: string): string {
  const small = text.toLowerCase();
  return PLAIN.test(small) ? small : small.normalize("NFD").replace(/\p{M}/gu, "");
}
