// Paper, ink and what a hand draws (tools/render/reference/PAGES.md, sections 4 and 5): the colour of the
// binding, how a slip lies, and every stroke that is drawn by hand. The same in the app (ui/paper): chance
// comes from one counter that starts with the id of a thing, so a thing always looks the same, here and there.

import { javaHash } from "./shelf.ts";
import type { Rgb, ThemePreset } from "./theme.ts";

// ---- the binding ----

const RED: Rgb = [126, 29, 25];
const GREEN: Rgb = [30, 78, 52];
const TEAL: Rgb = [14, 84, 78];
const PETROL: Rgb = [16, 78, 88];
const NIGHT_BLUE: Rgb = [28, 44, 92];
const BLUE: Rgb = [24, 72, 124];
const PLUM: Rgb = [76, 38, 104];
const ROSE: Rgb = [134, 32, 66];
const COAL: Rgb = [54, 52, 58];

/** The colour of leather and ribbon by theme. */
export const BINDINGS: Record<string, Rgb> = {
  ember: RED,
  paper: RED,
  peach: RED,
  cocoa: RED,
  mocha: RED,
  sand: RED,
  forest: GREEN,
  sage: GREEN,
  mint: TEAL,
  ocean: PETROL,
  midnight: NIGHT_BLUE,
  deepsea: NIGHT_BLUE,
  sky: BLUE,
  slate: BLUE,
  plum: PLUM,
  lavender: PLUM,
  rose: ROSE,
  graphite: COAL,
};

/** An accent whose channels lie closer together than a tenth has no hue worth keeping. */
const NEARLY_GREY = 25.5;

/** The binding of a theme. One of the reader's own gets the hue of its accent, as deep as the others, and coal where the accent is nearly grey. */
export function bindingOf(theme: ThemePreset): Rgb {
  const known = BINDINGS[theme.key];
  if (known) return known;
  const [r, g, b] = theme.accent;
  const [most, least] = [Math.max(r, g, b), Math.min(r, g, b)];
  const spread = most - least;
  if (spread < NEARLY_GREY) return COAL;
  const sixth = most === r ? ((g - b) / spread + 6) % 6 : most === g ? (b - r) / spread + 2 : (r - g) / spread + 4;
  // Saturation .6 and lightness .27.
  const reach = 0.6 * Math.min(0.27, 1 - 0.27);
  const channel = (n: number) => {
    const k = (n + sixth * 2) % 12;
    return Math.round(255 * (0.27 - reach * Math.max(-1, Math.min(k - 3, 9 - k, 1))));
  };
  return [channel(0), channel(8), channel(4)];
}

/** What leather and silk make of the binding: some of the light that falls on them comes back without its colour, more by day than under a lamp. How much of the colour is kept, and what is added to each channel. */
const FINISH = {
  leather: { day: [0.588, 27], night: [0.534, 18] },
  ribbon: { day: [0.835, 20], night: [0.75, 12] },
} as const;

/** The colour a white piece is given, all of it together, for things made of [binding]. */
export function finishOf(piece: keyof typeof FINISH, light: "day" | "night", binding: Rgb): Rgb {
  const [kept, shine] = FINISH[piece][light];
  return binding.map((channel) => Math.min(255, Math.round(channel * kept + shine))) as Rgb;
}

// ---- papers ----

/** The grey textures of the papers are a little darker than white. This much lighter they give a paper the colour it is said to have. */
const TEXTURE_LIGHT = 1.037;

/** What a texture is multiplied with so that the paper is seen in [colour], in the same hue where that would be lighter than white. */
export function dyeOf(colour: Rgb): Rgb {
  const most = Math.max(...colour) * TEXTURE_LIGHT;
  return colour.map((channel) => Math.round(channel * TEXTURE_LIGHT * Math.min(1, 255 / most))) as Rgb;
}

/** The five cards of the index, by their colours: shelf, lists, statistics, quotes, friends. */
export type IndexColour = "cream" | "sage" | "blue" | "ochre" | "rose";

/** How much the quieter inks keep of their own colour on each of them, in percent: the darker the card, the nearer they come to plain ink, so that small print can be read on all of them. */
export const KEEP: Record<IndexColour, number> = { cream: 85, sage: 68, blue: 61, ochre: 68, rose: 54 };

// ---- chance ----

/** Numbers between 0 and 1 that look like chance and are always the same for the same [id]. A number counts as it is written. */
export function chance(id: string | number): () => number {
  let s = (Math.abs(javaHash(String(id))) % 2147483646) + 1;
  return () => {
    s = (s * 16807) % 2147483647;
    return s / 2147483647;
  };
}

/** How far a slip that lies about is turned, in degrees: up to .9, always by the same for the same [id]. */
export function tiltOf(id: string | number): number {
  return (((Math.abs(javaHash(String(id))) % 21) - 10) / 10) * 0.9;
}

// ---- drawn by hand ----

/** A circle in red pencil, in a box of 82 by 30. It is stretched to its word, its line is not. */
export const CIRCLE = "M12 6C28 .5 60 0 73 7c11 6.5 5 16-14 19.5C40 30 10 29.5 4 20-.5 12 12 4.5 34 3.2c9-.6 18-.4 26 .8";
/** The tick of a box, in a box of 19, and the dash of one that is only half on. */
export const TICK = "M3.5 9.5c1.5 1.8 2.6 3.2 3.6 5C9 9.5 12 5 17.5 1.5";
export const HALF = "M4.2 10.4c2.7-.9 5.4-.9 8.2-1.1";
/** A plus in a circle, in a box of 34: what is still missing goes here. */
export const PLUS_CIRCLE = "M8 8C13 2 25 2 29 10c4 9-1 19-11 20C8 31 2 24 4 15c1-5 5-9 11-10";
export const PLUS = "M17 10.5V24M10.3 17.3h13.6";
/** A tick that stands in the circle of the plus. */
export const PLUS_DONE = "M10.5 17.4c2 2 3.5 3.9 4.7 6.3 2.3-5 5.4-9.9 10.1-14";

const at = (n: number) => String(Math.round(n * 100) / 100);

/** From this many on a number is written instead of its strokes. */
export const TALLY_MOST = 30;

/** Tally marks for [count], four strokes and a fifth across them: one path, 19 high, and how wide it is. */
export function tallyMarks(count: number, id: string | number): { path: string; width: number } {
  const next = chance(id);
  const r = () => next() - 0.5;
  let x = 0;
  let path = "";
  for (let i = 1; i <= count; i++) {
    if (i % 5 === 0) {
      path += `M${at(x - 21 + 2 * r())} ${at(13 + 2 * r())}L${at(x + 1 + 2 * r())} ${at(4 + 2 * r())}`;
      x += 9;
    } else {
      path += `M${at(x + r())} ${at(2 + 2 * r())}L${at(x + 2 * r())} ${at(16 + 2 * r())}`;
      x += 5;
    }
  }
  return { path, width: x + 4 };
}

/** The four highlighters, and the little flags that go with them. */
export const HIGHLIGHTERS = [
  { marker: "#ffe24a", flag: "#e8b321" },
  { marker: "#ff9ec4", flag: "#d9477f" },
  { marker: "#8fe0c0", flag: "#2f9d7c" },
  { marker: "#ffbe6b", flag: "#d98324" },
] as const;

/** The highlighter and the flag of the quote with this [id]. */
export const highlighterOf = (id: string | number) => HIGHLIGHTERS[Math.abs(javaHash(String(id))) % HIGHLIGHTERS.length];

/** One line of a text, measured from the upper left corner of what holds it. */
export interface TextLine {
  left: number;
  top: number;
  right: number;
  bottom: number;
}

/** A stroke of a highlighter over each line, a little askew, and the darker end where the pen stopped. */
export function markerStrokes(lines: TextLine[], id: string | number): { strokes: string; ends: string } {
  const next = chance(id);
  let strokes = "";
  let ends = "";
  for (const line of lines) {
    const top = line.top + 4.2 + next() * 1.2;
    const bottom = line.bottom - 3.2 + next() * 1.2;
    const left = line.left - 3 - next() * 4;
    const right = line.right + 3 + next() * 5;
    const askew = (next() - 0.5) * 1.6;
    const high = bottom - top;
    strokes +=
      `M${at(left)} ${at(top + 1.5)}q1-2 4-2L${at(right - 2)} ${at(top + askew)}q2.4 1 2 ${at(high * 0.5)}q.4 ${at(high * 0.45)}-3 ${at(high * 0.5)}` +
      `L${at(left + 2)} ${at(bottom + askew)}q-2.6-2-2-${at(high * 0.5)}z`;
    ends += `M${at(right - 6 - next() * 5)} ${at(top + askew)}h6v${at(high - 0.5)}h-7z`;
  }
  return { strokes, ends };
}

/** The scissors were not quite straight: the outline of a cutting of this size, no point of it more than 3.5 off its edge. */
export function cutOutline(width: number, height: number, id: string | number): [number, number][] {
  const next = chance(id);
  const off = (by: number) => (next() - 0.5) * by;
  const [a, b, c, d] = [off(3) + 2, off(3) + 2, off(3) + 2, off(3) + 2];
  const inside = (by: number) => Math.min(3.5, Math.max(0, by));
  const outline: [number, number][] = [];
  const edge = (steps: number, point: (t: number) => [number, number]) => {
    for (let i = 0; i <= steps; i++) outline.push(point(i / steps));
  };
  edge(5, (t) => [t * width, inside(a + (b - a) * t + off(0.7))]);
  edge(6, (t) => [width - inside(c + (a - c) * t + off(0.6)), t * height]);
  edge(5, (t) => [width - t * width, height - inside(d + (b - d) * t + off(0.7))]);
  edge(6, (t) => [inside(b + (d - b) * t + off(0.6)), height - t * height]);
  return outline;
}

/** A stamp is never quite straight: 1 to 4 degrees, to one side or the other, by what is stamped. */
export function stampTilt(text: string): number {
  const next = chance(text);
  const far = 1 + 3 * next();
  return next() < 0.5 ? -far : far;
}

/** The picture of the worn ink is laid this large: patches much smaller than a letter, so that none is lost in one. */
export const INK_TILE = 64;

/** Where it begins below this stamp, so that no two are thin in the same places. */
export function stampWorn(text: string): [number, number] {
  const next = chance(text);
  return [-next() * INK_TILE, -next() * INK_TILE];
}

// ---- the bar code of a library card ----

// Code 39: five bars and the four gaps between them, three of the nine wide. In every ten signs two of the bars
// are wide, in the order of a counter, and which gap is wide says which ten it is.
const WIDE_BARS = [
  [0, 4],
  [1, 4],
  [0, 1],
  [2, 4],
  [0, 2],
  [1, 2],
  [3, 4],
  [0, 3],
  [1, 3],
  [2, 3],
];
const TENS: [string, number][] = [
  ["1234567890", 1],
  ["ABCDEFGHIJ", 2],
  ["KLMNOPQRST", 3],
  ["UVWXYZ-. *", 0],
];
/** Four signs without a wide bar: all gaps but one are wide. */
const NO_WIDE_BAR = "%+/$";

function wideOnes(sign: string): number[] | null {
  for (const [ten, gap] of TENS) {
    const index = ten.indexOf(sign);
    if (index >= 0) return [...WIDE_BARS[index].map((bar) => bar * 2), gap * 2 + 1];
  }
  const without = NO_WIDE_BAR.indexOf(sign);
  return without < 0 ? null : [0, 1, 2, 3].filter((gap) => gap !== without).map((gap) => gap * 2 + 1);
}

/**
 * [text] as Code 39, with its sign for start and stop at both ends: how wide each bar and each gap is, in
 * turn, narrow 1 and wide 2, beginning and ending with a bar. What the code does not know is left out.
 */
export function code39(text: string): number[] {
  const elements: number[] = [];
  for (const sign of `*${text.toUpperCase().replace(/\*/g, "")}*`) {
    const wide = wideOnes(sign);
    if (!wide) continue;
    if (elements.length > 0) elements.push(1);
    for (let i = 0; i < 9; i++) elements.push(wide.includes(i) ? 2 : 1);
  }
  return elements;
}

/** The bars of [text] as one path, 1 high and as wide as it has modules. */
export function barCode(text: string): { path: string; width: number } {
  let x = 0;
  let path = "";
  code39(text).forEach((wide, i) => {
    if (i % 2 === 0) path += `M${x} 0h${wide}v1h-${wide}z`;
    x += wide;
  });
  return { path, width: x };
}

// ---- what is written on things of a fixed size ----

/** What does not fit gets smaller by steps, down to three quarters. Below that it is cut off. */
export const FITS = [1, 0.95, 0.9, 0.85, 0.8, 0.75] as const;

/** The step at which a text of [length] fits into [room]. */
export function fitStep(length: number, room: number): number {
  return FITS.find((step) => length * step <= room) ?? FITS[FITS.length - 1];
}

/** The number on a seal, from ten thousand on with a thin gap in it. */
export const tierText = (tier: number): string => (tier < 10_000 ? String(tier) : `${Math.floor(tier / 1000)}\u202F${String(tier % 1000).padStart(3, "0")}`);

/** How large it is written there, by how many letters it has. */
export function sealSize(text: string): number {
  return text.length > 6 ? 10 : text.length > 4 ? 12 : text.length > 3 ? 13.5 : text.length > 2 ? 17 : 20;
}
