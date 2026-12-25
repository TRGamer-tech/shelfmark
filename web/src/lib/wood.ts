// The bookcase the books stand in (globals.css, "the bookcase"; ui/components/Bookcase.kt in
// the app): its measures, where the grain of its wood is cut, and how the shelves of a library
// are shared out between two bookcases side by side in a wide window.
//
// The wood is one grey picture of grain (public/shelf/wood-grain.webp, painted by
// tools/wallpaper/make_wood.py), multiplied with the colour of the theme's wood. It belongs to
// the wood: it moves with the bookcase, never with anything else.

import { javaHash } from "./shelf.ts";

/** The measures of the bookcase in CSS pixels, which are dp on a phone. */
export const CASE = {
  /** The front face of a side panel, and the inner face of it seen inside each compartment. */
  side: 14,
  inner: 6,
  /** The crown on top: its front face, and how far it reaches beyond the side panels. */
  crown: 12,
  crownReach: 4,
  /** The room at the top of a compartment, under the board above it (or the crown), where its underside shows when it is above the eye. */
  underside: 6,
  /** A board: the depth its confetti is laid out for on its top face (the face itself shows as deep as the eye sees it, DEPTH), and its front face. */
  boardTop: 6,
  boardFront: 16,
  /** The plinth at the foot, and how far it is set back behind the side panels. */
  plinth: 22,
  plinthSetBack: 4,
  /** How far the books keep from a side panel: its inner face and 6 pixels more; covers 10 more. */
  spineInset: 12,
  coverInset: 16,
  /** The wall between two bookcases side by side, and around a bookcase on a phone. */
  gap: 24,
  margin: 6,
  /** The heading of a compartment, and a row of books: at least so high, else 14 above its tallest thing; the books stand on the top line of the board's front face. */
  heading: 58,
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

/** How high a compartment is with a row of [row] pixels, and with its heading or without. */
export function compartmentHeight(row: number, heading: boolean): number {
  return CASE.underside + (heading ? CASE.heading : 0) + row + CASE.boardFront;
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

// ---- the bookcase in perspective ----

/**
 * How the bookcase is seen from an eye at the vertical middle of the visible shelf area, as
 * one walks along it while scrolling (globals.css, "the bookcase in perspective"): a board
 * below the eye shows its top face, one above it its underside, and the books below the eye
 * show their tops. [still] is how every board is drawn where nothing may move with the scroll
 * (the lively shelf off, less movement asked for, the front page): seen a little from above.
 */
export const DEPTH = { topBase: 2, topPerD: 10, underBase: 2, underPerD: 8, bookTop: 5, still: 0.5 } as const;

/** How the wall moves with the bookcase while the library scrolls: a little slower, as it hangs a little deeper. Where nothing may move with the scroll, exactly with it. */
export const WALL_DRIFT = 0.9;

/**
 * Where a board stands from the eye, -1 to 1: the middle of its front face [face] against the
 * middle of the visible area from [top] to [bottom], in half its height. Positive is below the eye.
 */
export function depthOf(face: number, top: number, bottom: number): number {
  const half = (bottom - top) / 2;
  if (half <= 0) return DEPTH.still;
  return Math.max(-1, Math.min(1, (face - (top + bottom) / 2) / half));
}

/** How high the top face of a board shows at depth [d]: 2 + 10 d below the eye, nothing above it. */
export function topFaceOf(d: number): number {
  return d > 0 ? DEPTH.topBase + DEPTH.topPerD * d : 0;
}

/** How high the underside of a board shows at depth [d]: 2 + 8 |d| above the eye, nothing below it. */
export function undersideOf(d: number): number {
  return d < 0 ? DEPTH.underBase + DEPTH.underPerD * -d : 0;
}

/** How high the tops of the books on a board at depth [d] show: 5 d below the eye, nothing above it. */
export function bookTopOf(d: number): number {
  return d > 0 ? DEPTH.bookTop * d : 0;
}

/** The grain picture as it is laid on the wood, in CSS pixels: half its size, sharp on a phone. */
export const GRAIN_TILE = [512, 256] as const;

/**
 * The board of a shelf and its row: a number of its own, the same every time, that decides
 * where its grain is cut and how its confetti lies (lib/festive.ts). 0 to 899.
 */
export function grainOffset(shelfKey: string, row: number): number {
  return ((Math.imul(javaHash(shelfKey), 31) + Math.imul(row, 337)) >>> 0) % 900;
}

/** Where the grain of a board is cut, from its [seed]: across and up the grain picture, so that no two boards of a bookcase show the same stretch. */
export function grainPlace(seed: number): { x: number; y: number } {
  return { x: -(seed % GRAIN_TILE[0]), y: -((seed * 37) % GRAIN_TILE[1]) };
}
