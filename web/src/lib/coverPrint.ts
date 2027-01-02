// What is printed on a cover of cloth, for a book without a picture: how large its title is, where a long
// word of it is parted, and what fits below it. The app has the same rules (ui/components/Covers.kt).

import type { SpineMeasure } from "./shelf.ts";

/** Covers from this width on have their print in full size, on smaller ones it is closer, down to a width of the lesser. */
const LARGE_COVER = 90;
const SMALL_COVER = 52;

/** The title of a large cover and of a small one, and how small it may get so that its longest word fits. */
const LARGE_TITLE = 12;
const SMALL_TITLE = 9.5;
const SMALLEST_TITLE = 7;
const TITLE_STEP = 0.5;

/** A line of a title is so high, by the size of its letters. */
const TITLE_LINE = 7 / 6;

export interface CoverPrint {
  /** 0 on a small cover, 1 on a large one: the margins and the frame go by it. */
  grown: number;
  /** The title, with a line break behind every hyphen that was put into it. */
  title: string;
  size: number;
  /** So many lines of it there is room for. */
  lines: number;
  /** The authors at the foot, or 0 where there is no room for them below the title. */
  authorSize: number;
}

const between = (small: number, large: number, grown: number) => small + (large - small) * grown;

/**
 * What is printed on a cover [width] by [height] pixels. [marked]: a ribbon hangs over its upper corner, and the title
 * begins below it. [letters] is how much larger than usual the reader has their letters.
 */
export function coverPrint(cover: { title: string; authors: string; width: number; height: number; marked: boolean; letters?: number }, measure: SpineMeasure): CoverPrint {
  const { width, height, letters = 1 } = cover;
  const grown = Math.min(1, Math.max(0, (width - SMALL_COVER) / (LARGE_COVER - SMALL_COVER)));
  const room = Math.max(1, width - between(8, 14, grown) - between(6, 10, grown));
  const top = cover.marked ? between(22, 26, grown) : between(14, 12, grown);
  const wide = (text: string, size: number) => measure(text, size * letters, "title");

  // A hair of the room is left: a browser rounds the width of a word.
  const { title, size } = coverTitle(cover.title, room - 0.7, between(SMALL_TITLE, LARGE_TITLE, grown), wide);
  const line = size * letters * TITLE_LINE;
  const lines = Math.min(4, Math.max(1, Math.floor((height - top - between(4, 6, grown) - 7) / line)));

  const authorSize = between(7.5, 9, grown) * letters;
  const below = top + Math.min(lines, linesOf(title, room, (text) => wide(text, size))) * line + 8;
  const authorLines = Math.min(2, linesOf(cover.authors, room, (text) => measure(text, authorSize, "author")));
  const fits = below + authorLines * between(9, 11, grown) * letters + between(6, 10, grown) <= height;
  return { grown, title, size: size * letters, lines, authorSize: fits ? authorSize : 0 };
}

/**
 * How a title is printed where only so much [room] is free. The type gets smaller from [largest] down until the longest
 * word fits. Where one does not even at the smallest, it is parted with a hyphen, and the type begins anew at its largest.
 */
export function coverTitle(title: string, room: number, largest: number, wide: (text: string, size: number) => number): { title: string; size: number } {
  const sizes: number[] = [];
  for (let size = largest; size >= SMALLEST_TITLE; size -= TITLE_STEP) sizes.push(size);
  // The words, each in the pieces it has already: a line may also end after a hyphen that is there.
  const words = wordsOf(title).map((word) => word.match(/[^-]*-|[^-]+/g) ?? [word]);
  const whole = sizes.find((size) => words.flat().every((piece) => wide(piece, size) <= room));
  if (whole !== undefined) return { title: title.trim(), size: whole };
  // One hyphen in a word is better than two, also when the type has to be smaller for it.
  for (let hyphens = 1; hyphens <= 3; hyphens++) {
    for (const size of sizes) {
      const parted = words.map((word) => word.map((piece) => partedWord(piece, hyphens, (text) => wide(text, size) <= room)));
      if (!parted.flat().includes(null)) return { title: parted.map((word) => word.join("")).join(" "), size };
    }
  }
  // Nothing helps: as many letters as there is room for.
  const fits = (text: string) => wide(text, SMALLEST_TITLE) <= room;
  return { title: words.map((word) => word.map((piece) => cutToFit(piece, fits)).join("")).join(" "), size: SMALLEST_TITLE };
}

const wordsOf = (text: string) => text.trim().split(/\s+/).filter((word) => word !== "");

/** So many lines a text takes in its [room]. */
function linesOf(text: string, room: number, wide: (text: string) => number): number {
  let lines = 0;
  let line = "";
  for (const word of text.trim().split(/ +/)) {
    const [first, ...more] = word.split("\n");
    if (line === "" || wide(`${line} ${first}`) > room) {
      lines++;
      line = first;
    } else line = `${line} ${first}`;
    for (const piece of more) {
      lines++;
      line = piece;
    }
  }
  return text.trim() === "" ? 0 : lines;
}

function cutToFit(word: string, fits: (text: string) => boolean): string {
  const pieces: string[] = [];
  let rest = word;
  while (rest.length > 2 && !fits(rest)) {
    let most = rest.length - 1;
    while (most > 1 && !fits(`${rest.slice(0, most)}-`)) most--;
    pieces.push(`${rest.slice(0, most)}-`);
    rest = rest.slice(most);
  }
  return [...pieces, rest].join("\n");
}

/** A word parted with so many [hyphens] at the most, so that every piece [fits], as near to its middle as its syllables allow. Null where that cannot be done. */
function partedWord(word: string, hyphens: number, fits: (text: string) => boolean): string | null {
  if (fits(word)) return word;
  if (hyphens === 0) return null;
  const middle = word.length / 2;
  for (const at of syllables(word).sort((a, b) => Math.abs(a - middle) - Math.abs(b - middle))) {
    const first = `${word.slice(0, at)}-`;
    // What is left over of the hyphens goes to the end of the word.
    const second = fits(first) ? partedWord(word.slice(at), hyphens - 1, fits) : null;
    if (second !== null) return `${first}\n${second}`;
  }
  return null;
}

const VOWELS = "aeiouyäöüàâáéèêëíîïóôúûæœ";
const ONE_SOUND = ["schl", "schm", "schn", "schr", "schw", "sch", "spr", "str", "bl", "br", "ch", "ck", "cl", "cr", "dr", "fl", "fr", "gl", "gr", "kl", "kr", "pf", "ph", "pl", "pr", "sh", "th", "tr"];
const isLetter = (sign: string) => /\p{L}/u.test(sign);

/** Where a word may be parted: before the last consonant in front of a vowel, or before those that are spoken together. At least two letters stay on each side. */
export function syllables(word: string): number[] {
  const low = word.toLowerCase();
  const places = new Set<number>();
  for (let vowel = 2; vowel < low.length; vowel++) {
    if (!VOWELS.includes(low[vowel]) || VOWELS.includes(low[vowel - 1]) || !isLetter(low[vowel - 1])) continue;
    const at = vowel - (ONE_SOUND.find((sound) => low.startsWith(sound, vowel - sound.length))?.length ?? 1);
    if (at >= 2 && low.length - at >= 2 && isLetter(low[at - 1])) places.add(at);
  }
  return [...places];
}
