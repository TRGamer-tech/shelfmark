// Quotes as cuttings from the pages of books (tools/render/reference/PAGES.md, "Quotes"): how such a
// cutting lies on the desk, on which side of its running head the page number stands, and what the
// scissors left of the lines around the passage. How it is cut and marked is in lib/paper.ts. The app
// does the same, and both are held against test/fixtures/paper-cases.json.

import type { Lang } from "../i18n/index.ts";
import { javaHash } from "./shelf.ts";

/** How a cutting lies on a screen 360 wide, in pixels. A wider screen makes it wider, not what is free beside it. */
export interface Cutting {
  /** What is free at its left and at its right: 34 to 42 together. At the right there is always room for the flag. */
  left: number;
  right: number;
  /** How far below its upper edge the flag is stuck to it: beside the first line or the second. */
  flag: number;
}

/** So much is free at its left at least, and so far the flag stands out at its right. */
const LEFT = 14;
export const FLAG_OUT = 17;

/** How the quote with this [id] lies: always the same way. */
export function cuttingOf(id: string | number): Cutting {
  const hash = Math.abs(javaHash(String(id)));
  const free = 34 + 2 * (hash % 5);
  const left = LEFT + (Math.floor(hash / 5) % (free - LEFT - FLAG_OUT + 1));
  return { left, right: free - left, flag: 34 + 6 * (Math.floor(hash / 7) % 5) };
}

/** Where the number of a page stands in its running head: at the outer edge. In every book the odd pages are the right-hand ones. */
export const outerSide = (page: number): "left" | "right" => (page % 2 === 0 ? "left" : "right");

/** What stood above a passage, by the language of the page around it. Below it the same words stand the other way round. */
const NEIGHBOURS: Record<Lang, string> = {
  de: "wegen dieser Sache noch am selben Abend und ohne ein weiteres Wort darüber nachgedacht hatte er",
  en: "though the evening had been long and nobody spoke of it again until the lamp went out",
};

/** The lines above and below a passage. The scissors went through the middle of them: nobody can read them, and nobody has to. */
export function linesAround(lang: Lang): { above: string; below: string } {
  const above = NEIGHBOURS[lang];
  return { above, below: above.split(" ").reverse().join(" ") };
}

/** About how high a cutting is, in pixels, by what is written on it: enough to know how many of them make a column. */
export function cuttingHeight({ text, note }: { text: string; note: string }): number {
  const lines = text.split("\n").reduce((sum, part) => sum + Math.max(1, Math.ceil(part.length / 37)), 0);
  return 100 + 25 * lines + 22 * Math.max(0, Math.ceil(note.length / 30) - 1);
}

/**
 * Lays things one below the other in at most [count] columns of about the same height. Each is filled before the
 * next one: one reads down the first, then down the second, and the order stays what it was.
 */
export function inColumns<T>(things: T[], count: number, height: (thing: T) => number): T[][] {
  const columns: T[][] = Array.from({ length: Math.max(1, Math.min(count, things.length)) }, () => []);
  const whole = things.reduce((sum, thing) => sum + height(thing), 0);
  let above = 0;
  for (const thing of things) {
    const tall = height(thing);
    // It belongs where its middle is.
    columns[Math.min(columns.length - 1, Math.floor(((above + tall / 2) / whole) * columns.length))].push(thing);
    above += tall;
  }
  return columns;
}

/** The two languages everybody writes out in a field for the language of a book. */
const NAMES: Record<string, string> = { german: "de", deutsch: "de", english: "en", englisch: "en" };

/**
 * The language a book is in, as the browser wants it for its hyphens: catalogues write "ger" or "deu"
 * for "de". Where a book does not say, or says it in words nobody foresaw, it is taken to be in [otherwise].
 */
export function languageOf(said: string, otherwise: Lang): string {
  const word = said.trim().toLowerCase();
  if (NAMES[word]) return NAMES[word];
  if (!/^[a-z]{2,3}(-[a-z0-9]{2,8})*$/.test(word)) return otherwise;
  try {
    return new Intl.Locale(word).language ?? otherwise;
  } catch {
    return otherwise;
  }
}
