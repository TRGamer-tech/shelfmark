// The bookcase the books stand in (globals.css, "the bookcase"; ui/components/Bookcase.kt in
// the app): its measures, where its timber is cut, and how the shelves of a library
// are shared out between two bookcases side by side in a wide window.
//
// The wood is three pictures of timber (public/shelf/timber-*.webp, painted by
// tools/render/make_timber.py), multiplied with the colour of the theme's wood: the front edges of
// boards, the tops of boards, and sides. How the bookcase is seen in depth is in lib/room.ts, and
// how its light is worked out in lib/lightwork.ts.

import { javaHash } from "./shelf.ts";

/** The measures of the bookcase in CSS pixels, which are dp on a phone. */
export const CASE = {
  /** The front face of a side panel. */
  side: 14,
  /** The crown on top: its front face, and how far it reaches beyond the side panels. */
  crown: 12,
  crownReach: 4,
  /** The room at the top of a compartment, under the board above it (or the crown). */
  underside: 6,
  /** The front face of a board. */
  boardFront: 16,
  /** The plinth at the foot, and how far it is set back behind the side panels. */
  plinth: 22,
  plinthSetBack: 4,
  /** How far the first book of a row stands from the inner side of a panel, and the first cover. */
  spineInset: 12,
  coverInset: 16,
  /** The wall between two bookcases side by side, and around a bookcase on a phone. */
  gap: 24,
  margin: 6,
  /** The heading of a compartment, with the button to decorate it beside it and without one (its label ends 40 above the front of the tallest book), and a row of books: at least so high, else 14 above its tallest thing; the books stand on the top line of the board's front face. */
  heading: 80,
  headingPlain: 70,
  rowLeast: 110,
  rowAbove: 14,
  rowBelow: 0,
  /** The row of an empty compartment that fills a bookcase up to the height of its neighbour. */
  fillerRow: 200,
  /** From this width on the shelves of a library stand in two bookcases. */
  twoFrom: 600,
} as const;

/** How many bookcases a bookcase of [width] pixels is: two side by side where the shelves are grouped and there is room. */
export function caseCount(width: number, grouped: boolean): number {
  return grouped && width >= CASE.twoFrom ? 2 : 1;
}

/** How wide each of [count] bookcases is, side by side in [width]. */
export function caseWidth(width: number, count: number): number {
  return count > 1 ? (width - CASE.gap * (count - 1)) / count : width;
}

/** How wide a row of books may be in a bookcase of [width]: between the side panels, keeping clear of them by [inset]. */
export function rowRoom(width: number, inset: number = CASE.spineInset): number {
  return width - 2 * CASE.side - 2 * inset;
}

/** How high a row of books is whose tallest thing is [tallest] pixels high. */
export function rowHeight(tallest: number): number {
  return Math.max(CASE.rowLeast, CASE.rowAbove + tallest + CASE.rowBelow);
}

/** How high a compartment is with a row of [row] pixels, and a heading of [heading] pixels, or 0 for none. */
export function compartmentHeight(row: number, heading: number): number {
  return CASE.underside + heading + row + CASE.boardFront;
}

export interface CaseLayout {
  /** The sections in each bookcase, by their place in the list, in order. */
  columns: number[][];
  /** How many empty compartments of [filler] pixels each bookcase gets at its foot. */
  fillers: number[];
}

/**
 * Shares out shelves of the given [heights] between [count] bookcases: each, in order, goes
 * into the one that is shortest so far (the first of equals). The shorter bookcase then gets
 * as many empty compartments of [filler] pixels as fit into what it lacks; the last
 * compartment of each takes up the rest, so that both end at the same floor.
 */
export function casesFor(heights: number[], count: number, filler: number): CaseLayout {
  const columns: number[][] = Array.from({ length: Math.max(1, count) }, () => []);
  const used = columns.map(() => 0);
  heights.forEach((height, index) => {
    const shortest = used.indexOf(Math.min(...used));
    columns[shortest].push(index);
    used[shortest] += height;
  });
  const tallest = Math.max(...used);
  const fillers = used.map((height) => (filler > 0 && columns.length > 1 ? Math.floor((tallest - height) / filler) : 0));
  return { columns, fillers };
}

// ---- the timber ----

/** How long the timber pictures are along their grain, in CSS pixels: three pixels of a picture to one, closed at their ends. */
export const TIMBER_LENGTH = 2048 / 3;
/** The strips of the pictures: six front edges of 16 pixels, three tops of 64 (laid over the whole depth of the case), two sides of 32. */
export const TIMBER = { boards: { strips: 6, high: 16 }, faces: { strips: 3, high: 64 }, panels: { strips: 2, wide: 32 } } as const;

/** A piece of a timber picture: which strip, and from where along its grain, in CSS pixels. */
export interface Cut {
  strip: number;
  along: number;
}

/**
 * Where the wood of compartment [n] of its bookcase is cut, counted from the top (0 under the
 * crown), so that no board looks like its neighbours: the ceiling, the floor, the two sides and
 * the front edge of the board, as the reference has it (scene.js), and the same in the app.
 */
export function cutsOf(n: number): { ceiling: Cut; floor: Cut; left: Cut; right: Cut; board: Cut } {
  const along = (60 + ((700 * n) % 1200)) / 3;
  return {
    ceiling: { strip: (n + 1) % 3, along: (90 * n) / 3 },
    floor: { strip: n % 3, along: (90 * n + 200) / 3 },
    left: { strip: 0, along },
    right: { strip: 1, along },
    board: { strip: (n * 2 + 2) % 6, along: (170 * n + 40) / 3 },
  };
}

/** Where the front faces of the two side panels are cut: from this pixel across the picture (20 of its first strip, 20 of its second), and this one along it, at the lower edge of the crown. */
export const PANEL_FRONT = { left: 20 / 3, right: 116 / 3, along: 60 / 3 } as const;

/**
 * The board of a shelf and its row: a number of its own, the same every time, that decides how
 * its confetti lies (lib/festive.ts) and how its candle flickers. 0 to 899.
 */
export function boardSeed(shelfKey: string, row: number): number {
  return ((Math.imul(javaHash(shelfKey), 31) + Math.imul(row, 337)) >>> 0) % 900;
}
