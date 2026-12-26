// A drawn cover as small as a stamp, for the compartments of the calendar (tools/render/reference/PAGES.md,
// "Calendar"): cloth in the colour of the book, a frame, the title in up to three lines, a short rule and the
// author's surname. The measures are parts of its width and height, the same as in the app.

import type { SpineMeasure } from "./shelf.ts";
import { shortened, surnameOf } from "./shelf.ts";

export const SMALL_COVER = {
  /** How far the frame is from each edge. */
  frame: { left: 0.11, right: 0.07, upDown: 0.05 },
  /** The middle of what is written, and how wide a line may be. */
  middle: 0.52,
  room: 0.78,
  /** Where the middle of the first line is, and that of the name. */
  first: 0.183,
  name: 0.87,
  /** The letters of a title: as large as this, smaller by steps where a word is too long for it, down to the least. */
  most: 0.145,
  least: 0.095,
  step: 0.01,
  nameLetters: 0.1,
  lines: 3,
  /** From one line to the next, in letters. */
  apart: 1.07,
};

/** What is written on a small cover, in its own pixels: every line with the middle it is centred on. */
export interface SmallCoverText {
  size: number;
  lines: { text: string; y: number }[];
  /** Where the short rule below the title is. */
  rule: number;
  /** The surname at the foot, or null where there is none or the title leaves no room for it. */
  name: { text: string; size: number; y: number } | null;
}

/** Sets the title and the author of a cover of [width] by [height]. */
export function smallCoverText(book: { title: string; authors: string }, width: number, height: number, measure: SpineMeasure): SmallCoverText {
  const words = book.title.trim().split(/\s+/);
  const room = width * SMALL_COVER.room;
  const linesAt = (size: number): string[] => {
    const lines: string[] = [];
    for (const word of words) {
      const longer = lines.length > 0 ? `${lines[lines.length - 1]} ${word}` : null;
      if (longer !== null && measure(longer, size, "title") <= room) lines[lines.length - 1] = longer;
      else lines.push(word);
    }
    return lines;
  };
  let part = SMALL_COVER.most;
  let lines = linesAt(part * width);
  while (part > SMALL_COVER.least && (lines.length > SMALL_COVER.lines || lines.some((line) => measure(line, part * width, "title") > room))) {
    part = Math.max(SMALL_COVER.least, part - SMALL_COVER.step);
    lines = linesAt(part * width);
  }
  const size = part * width;
  const more = lines.length > SMALL_COVER.lines;
  const kept = lines.slice(0, SMALL_COVER.lines).map((line, i) => (measure(line, size, "title") > room || (more && i === SMALL_COVER.lines - 1) ? shortened(line, room, size, measure) : line));
  const top = height * SMALL_COVER.first;
  const rule = top + (kept.length - 1) * size * SMALL_COVER.apart + size * 1.25;
  const surname = surnameOf(book.authors);
  const usual = width * SMALL_COVER.nameLetters;
  const long = surname === "" ? 0 : measure(surname, usual, "author");
  return {
    size,
    lines: kept.map((text, i) => ({ text, y: top + i * size * SMALL_COVER.apart })),
    rule,
    name: surname === "" || rule >= height * (SMALL_COVER.name - 0.08) ? null : { text: surname, size: long > room ? (usual * room) / long : usual, y: height * SMALL_COVER.name },
  };
}
