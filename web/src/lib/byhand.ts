// What looks drawn or laid down by hand, the same on every visit and the same as in the app
// (tools/render/reference/PAGES.md, "Drawn by hand"). The chance in it comes from the id of the
// thing, never from the clock: a book that sticks out of its stack does so tomorrow as well.

import { javaHash } from "./shelf.ts";

/** Numbers from 0 to 1, always the same row of them for the same [id]. */
export function chance(id: string): () => number {
  let s = (Math.abs(javaHash(id)) % 2147483646) + 1;
  return () => {
    s = (s * 16807) % 2147483647;
    return s / 2147483647;
  };
}

/** How far apart the pencil strokes of a hatched column are, and how far a stroke misses its mark at either end. */
export const HATCH = { apart: 3.2, miss: 0.6 };

/** A column of a chart: where it stands and how high it is. */
export interface Column {
  x: number;
  wide: number;
  high: number;
}

/**
 * The columns of a chart as somebody draws them on squared paper: an outline of three strokes that
 * do not quite meet, filled with slanting ones. [columns] stand on the line y = [base] and the strokes
 * run on from one to the next, so that no two columns are hatched alike. Gives back two paths: the
 * outlines and the hatching. A column without a height is not drawn.
 */
export function hatched(id: string, columns: Column[], base: number): { outline: string; strokes: string } {
  const next = chance(id);
  const off = () => (next() - 0.5) * 2 * HATCH.miss;
  const at = (x: number, y: number) => `${(x + off()).toFixed(1)} ${(base - y + off()).toFixed(1)}`;
  let outline = "";
  let strokes = "";
  for (const { x, wide, high } of columns) {
    if (high <= 0) continue;
    outline += `M${at(x, 0)}L${at(x, high)}M${at(x, high)}L${at(x + wide, high)}M${at(x + wide, high)}L${at(x + wide, 0)}`;
    // The strokes rise to the right, as a right hand draws them: on each, the way from the right edge and the way up add up to the same.
    for (let sum = HATCH.apart; sum < wide + high; sum += HATCH.apart) {
      const low = Math.max(0, sum - wide);
      const top = Math.min(high, sum);
      strokes += `M${at(x + wide - sum + low, low)}L${at(x + wide - sum + top, top)}`;
    }
  }
  return { outline, strokes };
}
