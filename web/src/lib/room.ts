// A compartment of the bookcase as a space (tools/render/reference/README.md, section 1): an open
// box, 186 deep, with the wall at its back, seen from an eye 1192 in front of it. Here is where
// everything stands in it, in CSS pixels, from its inner left side (x) and its ceiling (y); depth
// runs into the case. globals.css ("the bookcase") draws it, lib/lightwork.ts lights it.

import { BOOK_DEPTH, CASE_DEPTH, EYE_AWAY, FROZEN_ROW, EYE_HEIGHT, SET_BACK, scaleAt } from "./light.ts";
import type { Blocker, Footprint } from "./light.ts";
import type { SpineStyle, SpineText } from "./shelf.ts";

/** Something that stands on the board of a compartment. */
export interface Standing {
  /** A book by its spine, a book that shows its cover, or an ornament. */
  kind: "spine" | "cover" | "deco";
  x: number;
  w: number;
  h: number;
  /** How far it leans to the left, on its lower left corner, in radians. */
  lean: number;
  /** A book that is away is only an outline of itself: it has no depth, throws no shadow and takes no light. */
  away: boolean;
  /** How far a book reaches back, where that is not as far as a book by its spine does: one that shows its cover is as deep as it is thick. */
  deep?: number;
  /** The colour of a book. */
  colour?: string;
  style?: SpineStyle;
  /** The words of a spine and whether they are stamped in foil, for the relief of its letters. */
  words?: SpineText;
  foil?: boolean;
  /** A paper label at the foot of a spine lies above all light. */
  labelled?: boolean;
  /** The kind of an ornament. */
  ornament?: string;
}

/** A compartment: its place in its bookcase, its size inside, and what stands in it. */
export interface Room {
  /** Counted from the top of its bookcase, 0 under the crown. It picks the wood (lib/wood.ts, cutsOf). */
  number: number;
  wide: number;
  high: number;
  /** How far below the crown it begins. */
  below: number;
  /** Where the eye is across it: the middle of the whole shelf area, which with two bookcases lies beside it. */
  eye: number;
  things: Standing[];
}

/** Where the eye is across the inside of bookcase [index] of [count], each [wide] inside, [apart] from side to side between their insides. */
export function eyeAcross(index: number, count: number, wide: number, apart: number): number {
  return ((count - 1) / 2 - index) * (wide + apart) + wide / 2;
}

/** How far above the floor of a compartment the eye is where nothing moves with the scroll, on a shelf area [visible] high (reference, section 1); negative is above. */
export function frozenEye(visible: number): number {
  return (FROZEN_ROW - EYE_HEIGHT) * visible;
}

/** The visible height that the front page freezes its bookcases for: that of a phone, as in the reference. */
export const FROZEN_HEIGHT = 860;

/**
 * How far the things on a board are seen above its front edge: they stand 18 back from it, and
 * the floor is [below] pixels below the eye. Negative where the board is above the eye.
 */
export function liftOf(below: number): number {
  return below * (1 - scaleAt(-SET_BACK));
}

/** How deep something [deep] deep looks behind its front: from the front of a book the space goes on as if it began there. */
const faceDepth = (deep: number): number => EYE_AWAY * (scaleAt(-SET_BACK) / scaleAt(-SET_BACK - deep) - 1);

/** The same for a book by its spine. */
export const BOOK_FACE_DEPTH = faceDepth(BOOK_DEPTH);

/** The same for the book [thing]. */
export const depthOf = (thing: Standing): number => faceDepth(thing.deep ?? BOOK_DEPTH);

/** The top and the side of a book begin this much within its front, so that no gap shows between them. */
export const TUCKED = 0.4;

/** The paper of its pages. The right side of a book that shows its cover is its pages; one by its spine has a cover on either side. */
export const PAPER = "#ded1b2";
export const sideColour = (thing: Standing, right: boolean): string => (thing.kind === "cover" && right ? PAPER : (thing.colour ?? "#000000"));

/** How large the wall is seen, next to the front of the bookcase. */
export const WALL_SCALE = scaleAt(-CASE_DEPTH);

export const isBook = (thing: Standing): boolean => thing.kind !== "deco";

/** What a light has to go around on its way to the wall: every book and every tall ornament but the light itself. */
export function blockersOf(room: Room, light: number): Blocker[] {
  return room.things.filter((thing, i) => i !== light && !thing.away && (isBook(thing) || thing.h > 60));
}

/** Where a thing stands on the floor, seen from above. */
export function footprint(thing: Standing): Footprint {
  if (isBook(thing)) return { x0: thing.x, x1: thing.x + thing.w, d0: SET_BACK, d1: SET_BACK + (thing.deep ?? BOOK_DEPTH) };
  return { x0: thing.x + thing.w * 0.12, x1: thing.x + thing.w * 0.88, d0: SET_BACK + 6, d1: SET_BACK + 6 + Math.min(44, thing.w * 0.7) };
}

/** Whether the eye sees the right side of a thing rather than its left one: the side that faces the middle. */
export const showsRight = (room: Room, thing: Standing): boolean => thing.x + thing.w / 2 < room.eye;

/** The top of a book: which one, and how high it is. Books of one height share one plane. */
export interface TopPlane {
  high: number;
  books: number[];
}

/** The tops of the books of a compartment that stand upright, one plane for every height. A leaning book has its own. */
export function topPlanes(room: Room): TopPlane[] {
  const planes: TopPlane[] = [];
  room.things.forEach((thing, i) => {
    if (!isBook(thing) || thing.away || thing.lean !== 0) return;
    const plane = planes.find((p) => Math.abs(p.high - thing.h) < 0.05);
    if (plane) plane.books.push(i);
    else planes.push({ high: thing.h, books: [i] });
  });
  // The lower ones first: a higher one next to it hides them.
  return planes.sort((a, b) => a.high - b.high);
}

/** The side of a book that can be seen. */
export interface SideFace {
  book: number;
  right: boolean;
}

/**
 * The sides of the upright books that show: next to a lower book, an ornament, a book that is away
 * or leans, or nothing. A side is there down to the board: over the top of the lower book beside it
 * the eye sees it farther down the farther back it looks.
 */
export function sideFaces(room: Room): SideFace[] {
  const faces: SideFace[] = [];
  room.things.forEach((thing, i) => {
    if (!isBook(thing) || thing.away || thing.lean !== 0) return;
    const right = showsRight(room, thing);
    const beside = room.things[right ? i + 1 : i - 1];
    const hidden = beside && isBook(beside) && !beside.away && beside.lean === 0 ? beside.h : 0;
    if (thing.h - hidden > 0.5) faces.push({ book: i, right });
  });
  // From the outside towards the eye, so that nearer ones cover farther ones.
  const away = (face: SideFace) => Math.abs(room.things[face.book].x + room.things[face.book].w / 2 - room.eye);
  return faces.sort((a, b) => away(b) - away(a));
}
