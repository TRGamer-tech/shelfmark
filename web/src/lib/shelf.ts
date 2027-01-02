// How books and ornaments stand on a shelf (ui/components/Shelves.kt, Covers.kt and
// Ornaments.kt). Sizes are in CSS pixels, which is what dp are on a phone.

import type { BookFormat, OrnamentKind } from "./model.ts";
import { ornamentSpec } from "./ornaments.ts";
import { cut } from "./text.ts";

/** String.hashCode of the JVM, so that a book has the same colour and height here as in the app. */
export function javaHash(text: string): number {
  let hash = 0;
  for (let i = 0; i < text.length; i++) hash = (Math.imul(hash, 31) + text.charCodeAt(i)) | 0;
  return hash;
}

/** Cloth and leather tones for books that have no cover picture. */
export const BOOK_COLORS = [
  "#1F4D46", "#7B2D26", "#2F3E5C", "#8A6529",
  "#4A3B52", "#3F5D3A", "#A6522F", "#22475E",
  "#6B4226", "#5C2A44", "#39524F", "#8C7A3B",
];

/** Stable colour for a book, derived from its title so it never changes. */
export function bookColor(seed: string): string {
  return BOOK_COLORS[Math.abs(javaHash(seed)) % BOOK_COLORS.length];
}

/** What a spine is made of ("The books" in the 1.8.0 design, supabase/samples/spine-styles.json). */
export type SpineStyle = "cloth" | "leather" | "paperback" | "jacket";

/**
 * The material bucket of a title, 0 to 19, counted with the wrap-around of a Kotlin Int so
 * that the app and the website give a book the same spine. The seed is the one that picks
 * its colour (abs(hash) mod 12); the hash is mixed first, because 12 and 20 share a factor
 * and without the mixing some colours would never come in some materials.
 */
export function spineBucket(title: string): number {
  const h = javaHash(title);
  let x = h ^ (h >>> 16);
  x = Math.imul(x, 0x45d9f3b);
  x = x ^ (x >>> 16);
  return ((x % 20) + 20) % 20;
}

/** Cloth for about two in five books, leather for one in five, paperbacks for a quarter, the rest in jackets. */
export function spineStyle(title: string): SpineStyle {
  const bucket = spineBucket(title);
  if (bucket < 8) return "cloth";
  if (bucket < 12) return "leather";
  if (bucket < 17) return "paperback";
  return "jacket";
}

/** The warm gold of a title stamped in foil. */
export const LEATHER_GOLD = "#D9B26A";

/**
 * Leather is a deeper finish than cloth: the colour of the book, this much darker. Without it
 * a gold title would be harder to read than the light one it replaces on nearly every colour.
 */
export const LEATHER_DEPTH = 0.25;

/** The contrast a gold title must reach, the usual rule for small text. Short of it the title keeps its light ink. */
export const GOLD_CONTRAST = 4.5;

/** The light ink of a title. */
export const SPINE_INK = "#F8F1E1";

/** How a spine looks: the colour it is bound in, the ink of its title, and whether that is stamped in gold foil. */
export interface SpineLook {
  color: string;
  ink: string;
  foil: boolean;
}

/**
 * The look of a spine of colour [base] made of [style]. Leather is a shade deeper. On cloth and
 * leather the title is stamped in gold foil where gold can be read well, else it is in light ink,
 * as on a paperback and a jacket. Its title stands on the spine itself, never on a label.
 */
export function spineLookOf(base: string, style: SpineStyle): SpineLook {
  const color = style === "leather" ? darker(base, LEATHER_DEPTH) : base;
  const foil = (style === "leather" || style === "cloth") && contrastOf(LEATHER_GOLD, spineMiddle(color)) >= GOLD_CONTRAST;
  return { color, ink: foil ? LEATHER_GOLD : SPINE_INK, foil };
}

/** The lightest part of a spine's round shading: the middle, where the title is. */
export function spineMiddle(color: string): string {
  return lighter(color, 0.1);
}

/** The look of the spine of a book, from its title. */
export function spineLook(title: string, style: SpineStyle = spineStyle(title)): SpineLook {
  return spineLookOf(bookColor(title), style);
}

/** Width of a spine. Thick books get thick spines. */
export function spineWidth(pageCount: number): number {
  if (pageCount <= 0) return 34;
  return 24 + (Math.min(1000, Math.max(60, pageCount)) / 1000) * 36;
}

/** Height of a spine, varied a little per title so the row looks like a real shelf. */
export function spineHeight(title: string, format: BookFormat | string): number {
  return 146 + (Math.abs(javaHash(title)) % 5) * 6 + (format === "HARDCOVER" ? 12 : 0);
}

// ---- what is written on a spine ----

/**
 * The title of a spine, bold Playfair: at most 13.5 pixels and 0.42 of the width of the spine,
 * smaller by half a pixel until it fits, but not below 9 (tools/render/reference/README.md, "The
 * same on both sides", 6). On a spine of 44 pixels and more it may then take two lines.
 */
export const SPINE_TITLE = { most: 13.5, share: 0.42, step: 0.5, least: 9, line: 1.15 };
/** Spines at least this wide set a long title in two lines. */
export const WIDE_SPINE = 44;
/** The surname of the author at the foot of a spine, Lato: at most 8.5 pixels and 0.3 of the width, ending 20 above the foot. */
export const SPINE_AUTHOR = { most: 8.5, share: 0.3, foot: 20 };
/** How far the words keep from the head, and the title from the surname. */
export const SPINE_ROOM = { head: 18, foot: 16, gap: 20 };
/** The room at the foot of a spine that carries a paper label (the front page). */
export const SPINE_LABEL = 32;
/** The raised bands of leather, and the two printed bands of a jacket (where each begins and how high it is), as parts of the height. */
export const LEATHER_BANDS = [0.1, 0.3, 0.7, 0.9] as const;
export const JACKET_BANDS = [
  [0.06, 0.12],
  [0.85, 0.1],
] as const;
/** Black this strong prints the bands of a jacket. */
export const JACKET_BAND = 0.26;

/** The surname of the first author, as the shelf sorts by it: the last word before the first comma. "" for none. */
export function surnameOf(authors: string): string {
  const first = authors.split(",")[0].trim();
  return first.split(/\s+/).pop() ?? "";
}

/** The two fonts of a spine. [measure] says how long a text is in one of them at a size. */
export type SpineFont = "title" | "author";
export type SpineMeasure = (text: string, size: number, font: SpineFont) => number;

/** What stands on a spine: the lines of its title, their size and the stretch they are centred in (pixels from the head and from the foot), and the surname at the foot, if there is room for it. */
export interface SpineText {
  title: { lines: string[]; size: number; top: number; bottom: number };
  author: { text: string; size: number; bottom: number } | null;
}

/** Breaks [text] into two lines of at most [room] pixels, as even as they come, or null where it does not fit. */
function twoLines(text: string, room: number, size: number, measure: SpineMeasure): [string, string] | null {
  const words = text.split(/\s+/).filter((w) => w !== "");
  let best: [string, string] | null = null;
  let longest = Infinity;
  for (let i = 1; i < words.length; i++) {
    const lines: [string, string] = [words.slice(0, i).join(" "), words.slice(i).join(" ")];
    const length = Math.max(...lines.map((line) => measure(line, size, "title")));
    if (length <= room && length < longest) {
      best = lines;
      longest = length;
    }
  }
  return best;
}

/** Shortens [text] with an ellipsis until it fits [room] pixels. */
export function shortened(text: string, room: number, size: number, measure: SpineMeasure): string {
  let end = text.length;
  while (end > 1 && measure(`${cut(text, end).trimEnd()}\u2026`, size, "title") > room) end--;
  return `${cut(text, end).trimEnd()}\u2026`;
}

/**
 * The words of a spine of [width] by [height] pixels. The title is set as large as it fits
 * between the head and the surname (SPINE_TITLE). Where not even its least size fits: in two
 * lines on a wide spine; else without the surname, if that alone makes it fit; else shortened.
 */
export function spineText(spine: { title: string; authors: string; width: number; height: number; marked: boolean }, measure: SpineMeasure): SpineText {
  const { width, height } = spine;
  const surname = spine.marked ? "" : surnameOf(spine.authors);
  const small = Math.min(SPINE_AUTHOR.most, width * SPINE_AUTHOR.share);
  const most = Math.min(SPINE_TITLE.most, width * SPINE_TITLE.share);
  const least = Math.min(SPINE_TITLE.least, most);
  const place = (name: number) => {
    const bottom = spine.marked ? SPINE_LABEL : SPINE_AUTHOR.foot + SPINE_ROOM.foot + name;
    return { top: SPINE_ROOM.head, bottom, room: height - SPINE_ROOM.head - bottom };
  };
  /** The title in the room beside a surname of [name] pixels, or null where it does not fit whole. */
  const whole = (name: number): SpineText["title"] | null => {
    const { room, top, bottom } = place(name);
    for (let size = most; size > least; size -= SPINE_TITLE.step) if (measure(spine.title, size, "title") <= room) return { lines: [spine.title], size, top, bottom };
    if (measure(spine.title, least, "title") <= room) return { lines: [spine.title], size: least, top, bottom };
    const lines = width >= WIDE_SPINE ? twoLines(spine.title, room, least, measure) : null;
    return lines && { lines, size: least, top, bottom };
  };
  const name = surname === "" ? 0 : measure(surname, small, "author");
  const author = surname === "" ? null : { text: surname, size: small, bottom: SPINE_AUTHOR.foot };
  const beside = whole(name);
  if (beside) return { title: beside, author };
  const alone = author ? whole(0) : null;
  if (alone) return { title: alone, author: null };
  const { room, top, bottom } = place(name);
  return { title: { lines: [shortened(spine.title, room, least, measure)], size: least, top, bottom }, author };
}

/**
 * Whether a book stands face out in the spine view on the shelf of its status ("Face out" in
 * the contract): turned by the reader, or being read while the reader shows what they read
 * with its cover. Where books stand without a shelf, as what a search finds, they stand so too.
 */
export function facesOut(book: { faceOut: boolean; status: string }, faceOutReading: boolean): boolean {
  return book.faceOut || forcedOut(book, faceOutReading);
}

/** A book that the setting for books being read turns is not turned back on the shelf "Reading": there it is not on offer. On a list of one's own it is. */
export function forcedOut(book: { status: string }, faceOutReading: boolean): boolean {
  return faceOutReading && book.status === "READING";
}

/**
 * Whether a book stands face out on a list of the reader's own. The list has a say of its
 * own; one that never said anything goes by the shelf of the book's status.
 */
export function facesOutOnList(link: { faceOut: boolean | null }, book: { faceOut: boolean; status: string }, faceOutReading: boolean): boolean {
  return link.faceOut ?? facesOut(book, faceOutReading);
}

/**
 * Width and height of a book that stands face out: as tall as it stands spine out, and as
 * wide as a cover of that height (2 to 3, as every cover is drawn).
 */
export function faceOutSize(title: string, format: BookFormat | string): [number, number] {
  const height = spineHeight(title, format);
  return [Math.round((height * 2) / 3), height];
}

/** Breaks a run of widths into rows that each fit [maxWidth]. Returns [first, last] index pairs. */
export function packRows(widths: number[], maxWidth: number, gap: number): [number, number][] {
  const rows: [number, number][] = [];
  let start = 0;
  let used = 0;
  widths.forEach((w, i) => {
    const needed = i === start ? w : used + gap + w;
    if (i > start && needed > maxWidth) {
      rows.push([start, i - 1]);
      start = i;
      used = w;
    } else {
      used = needed;
    }
  });
  if (widths.length > 0) rows.push([start, widths.length - 1]);
  return rows;
}

/** Width and height of an ornament. They are sized to sit among book spines. Something a newer app put there keeps its place as a small gap. */
export function ornamentSize(kind: OrnamentKind | string): readonly [number, number] {
  return ornamentSpec(kind)?.box ?? [30, 40];
}

/**
 * What stands on a shelf in the spine view: a spine, a book face out, or an ornament. A
 * book face out stands upright like an ornament: it never leans, and a book next to it
 * has nothing to lean on.
 */
export type ShelfThing =
  | { type: "spine"; index: number; title: string; pageCount: number; format: BookFormat | string }
  | { type: "face"; index: number; title: string; pageCount: number; format: BookFormat | string }
  | { type: "deco"; index: number; kind: OrnamentKind | string };

export function thingWidth(thing: ShelfThing): number {
  if (thing.type === "spine") return spineWidth(thing.pageCount);
  if (thing.type === "face") return faceOutSize(thing.title, thing.format)[0];
  return ornamentSize(thing.kind)[0];
}

export function thingHeight(thing: ShelfThing): number {
  if (thing.type === "deco") return ornamentSize(thing.kind)[1];
  return spineHeight(thing.title, thing.format);
}

/**
 * Puts every ornament behind the book it follows. Ornaments beyond the last book end up
 * at the end. Returns [isBook, index] pairs in the order things stand on the shelf.
 */
export function arrange(itemCount: number, ornamentPositions: number[]): [boolean, number][] {
  const out: [boolean, number][] = [];
  const sorted = ornamentPositions.map((position, index) => ({ position, index })).sort((a, b) => a.position - b.position);
  let next = 0;
  for (let i = 0; i <= itemCount; i++) {
    while (next < sorted.length && (sorted[next].position <= i || i === itemCount)) {
      out.push([false, sorted[next].index]);
      next++;
    }
    if (i < itemCount) out.push([true, i]);
  }
  return out;
}

/** How the last book of a row leans: by how many degrees, and how far its foot stands from the neighbour. */
export interface Lean {
  angle: number;
  offset: number;
}

/**
 * Decides whether the last book of a row leans. It does whenever the shelf is not full
 * and there is a neighbour to lean on, as on a real shelf, where the last book never
 * stands by itself. (An ornament behind it holds the row up, a bookend for instance.)
 * The angle differs from shelf to shelf. The foot of the book stands just far enough out
 * that its edge touches the neighbour. A book that stands face out neither leans nor is
 * leant on: it holds the row up as an ornament does.
 */
export function leanOf(sectionKey: string, rowIndex: number, row: ShelfThing[], available: number): Lean | null {
  const last = row[row.length - 1];
  const neighbour = row[row.length - 2];
  if (!last || last.type !== "spine" || !neighbour || neighbour.type !== "spine") return null;
  const mood = ((Math.imul(javaHash(sectionKey), 31) + rowIndex) | 0) & 0x7fffffff;
  const angle = 5 + (mood % 5);
  const radians = (angle * Math.PI) / 180;
  const height = spineHeight(last.title, last.format);
  const neighbourHeight = spineHeight(neighbour.title, neighbour.format);
  // Against a taller neighbour the top corner touches, against a shorter one the edge rests on its corner.
  const offset = Math.min(height * Math.sin(radians), neighbourHeight * Math.tan(radians));
  const used = row.reduce((sum, thing) => sum + thingWidth(thing), 0) + 2 * (row.length - 1);
  return available - used >= offset + 2 ? { angle, offset } : null;
}

// ---- the colours of a drawn book ----

export function channels(hex: string): [number, number, number] {
  const value = parseInt(hex.slice(1), 16);
  return [(value >> 16) & 0xff, (value >> 8) & 0xff, value & 0xff];
}

const toHex = (rgb: number[]) => "#" + rgb.map((c) => Math.round(c).toString(16).padStart(2, "0")).join("");

export function darker(hex: string, amount: number): string {
  return toHex(channels(hex).map((c) => c * (1 - amount)));
}

export function lighter(hex: string, amount: number): string {
  return toHex(channels(hex).map((c) => c + (255 - c) * amount));
}

function luminanceOf(hex: string): number {
  const linear = channels(hex).map((c) => {
    const s = c / 255;
    return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
  });
  return 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2];
}

/** The contrast of two colours, 1 to 21, as WCAG measures it. */
export function contrastOf(a: string, b: string): number {
  const [light, dark] = [luminanceOf(a), luminanceOf(b)].sort((x, y) => y - x);
  return (light + 0.05) / (dark + 0.05);
}

/** Ink for a cloth cover: dark on a light cloth, cream on a dark one. */
export function inkOn(hex: string): string {
  return luminanceOf(hex) > 0.45 ? "#211D17" : "#F8F1E1";
}

/** The light of the room on a round spine, from its left edge to its right one: where, and how bright (tools/render/reference/scene.js). */
export const SPINE_ROUND: readonly (readonly [number, number])[] = [
  [0, 0.42],
  [0.05, 0.7],
  [0.16, 0.97],
  [0.3, 1.08],
  [0.5, 1],
  [0.72, 0.8],
  [0.9, 0.54],
  [1, 0.32],
];

/** The strip of gloss on a spine, 0.29 across: how strong it is and how far it reaches to either side, as a part of the width. */
export const SPINE_GLOSS: Record<SpineStyle, readonly [number, number]> = { cloth: [0.04, 0.3], leather: [0.17, 0.14], paperback: [0.14, 0.1], jacket: [0.3, 0.06] };

const percent = (part: number) => `${Math.round(part * 1000) / 10}%`;
const white = (alpha: number) => `rgba(255, 255, 255, ${Math.round(alpha * 1000) / 1000})`;

/** The light on a spine as the stylesheets draw it: darker towards both edges, brightest at 30 percent, and its strip of gloss. */
export function spineShading(style: SpineStyle): string {
  const [strength, wide] = SPINE_GLOSS[style];
  const stops = SPINE_ROUND.map(([at, light]) => `${light < 1 ? `rgba(0, 0, 0, ${Math.round((1 - light) * 100) / 100})` : `rgba(255, 248, 235, ${Math.round((light - 1) * 120) / 100})`} ${percent(at)}`);
  return `linear-gradient(90deg, ${white(0)} ${percent(0.29 - wide)}, ${white(strength)} 29%, ${white(0)} ${percent(0.29 + wide)}), linear-gradient(90deg, ${stops.join(", ")})`;
}

/** The colours of a spine under its title, from left to right: what the light of the room makes of the colour of the book there (SPINE_ROUND). */
export function spineGround(color: string, at: number): string {
  const i = Math.max(1, SPINE_ROUND.findIndex(([x]) => x >= at));
  const [x0, l0] = SPINE_ROUND[i - 1];
  const [x1, l1] = SPINE_ROUND[i];
  const light = l0 + ((l1 - l0) * (at - x0)) / (x1 - x0);
  return light < 1 ? darker(color, 1 - light) : lighter(color, (light - 1) * 1.2);
}

export function clothGradient(title: string): string {
  const base = bookColor(title);
  return `linear-gradient(${base}, ${darker(base, 0.22)})`;
}

/** Only web addresses are shown as pictures. A photo that lives on the phone has none. */
export function coverAddressOf(book: { coverUrl: string }): string | null {
  return /^https?:\/\//i.test(book.coverUrl.trim()) ? book.coverUrl.trim() : null;
}
