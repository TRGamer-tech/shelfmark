// The code of a friend, out of whatever was pasted.

// Five signs, a dash and five signs, as a code is written (social.ts, displayCode). Nothing that could be part of a longer one
// stands beside it. A small letter right before it is none: a line break got lost there on the way.
const WRITTEN = /(^|[^A-Z0-9-])([A-Z2-9]{5}-[A-Z2-9]{5})(?![A-Z0-9-])/g;

/** Friends send each other the whole message and not only the code. The last code in it is the one that is meant. Null where there is none. */
export function codeIn(text: string): string | null {
  const all = Array.from(text.matchAll(WRITTEN));
  return all.length > 0 ? all[all.length - 1][2] : null;
}
