// How books and ornaments stand on a shelf (ui/components/Shelves.kt, Covers.kt and
// Ornaments.kt). Sizes are in CSS pixels, which is what dp are on a phone.

import type { BookFormat, OrnamentKind } from "./model.ts";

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

/** The warm gold of the title on a leather spine. */
export const LEATHER_GOLD = "#D9B26A";

/**
 * Leather is a deeper finish than cloth: the colour of the book, this much darker. Without it
 * a gold title would be harder to read than the light one it replaces on nearly every colour.
 */
export const LEATHER_DEPTH = 0.25;

/** The contrast a gold title must reach, the usual rule for small text. Short of it the title keeps its light ink. */
export const GOLD_CONTRAST = 4.5;

/** How much deeper or lighter than the spine the printed bands of a jacket are. */
export const JACKET_BAND = 0.3;

/** How a spine looks: the colour it is bound in, the ink of its title and, on a jacket, the colour of its printed bands. */
export interface SpineLook {
  color: string;
  ink: string;
  band?: string;
}

/**
 * The look of a spine of colour [base] made of [style]. Leather is a shade deeper, with its
 * title in gold where gold can be read well, else in light ink. A jacket is printed: the
 * colour of the book, with a band near its head and one near its foot in a deeper or a
 * lighter shade of it, whichever stands further from the ink. Its title stands on the spine
 * itself, as on cloth, never on a label.
 */
export function spineLookOf(base: string, style: SpineStyle): SpineLook {
  if (style === "leather") {
    const hide = darker(base, LEATHER_DEPTH);
    return { color: hide, ink: contrastOf(LEATHER_GOLD, spineMiddle(hide)) >= GOLD_CONTRAST ? LEATHER_GOLD : inkOn(hide) };
  }
  const ink = inkOn(base);
  if (style === "jacket") {
    const deeper = darker(base, JACKET_BAND);
    const paler = lighter(base, JACKET_BAND);
    return { color: base, ink, band: contrastOf(ink, deeper) >= contrastOf(ink, paler) ? deeper : paler };
  }
  return { color: base, ink };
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

/** The title of a spine: bold serif of 11 pixels, its lines 13 apart where a wide spine gives it two. */
export const SPINE_TITLE = { size: 11, line: 13 };
/** Spines at least this wide set a long title in two lines. */
export const WIDE_SPINE = 44;
/** The surname of the author at the foot of a spine: 70 percent of the title, and only on a spine at least this wide. */
export const SPINE_AUTHOR = { size: 7.7, minWidth: 18, gap: 5 };
/** The two printed bands of a jacket: how far from the head and the foot they are, and how high, as parts of the height. */
export const JACKET_BANDS = { top: [0.06, 0.12], bottom: [0.05, 0.1] } as const;

/** The surname of the first author, as the shelf sorts by it: the last word before the first comma. "" for none. */
export function surnameOf(authors: string): string {
  const first = authors.split(",")[0].trim();
  return first.split(/\s+/).pop() ?? "";
}

/** Where the words of a spine stand: its title between [top] and [bottom] pixels from the head and the foot, and the author's surname, if any, ending [bottom] above the foot. */
export interface SpineText {
  title: { top: number; bottom: number };
  author: { text: string; bottom: number } | null;
}

/** Whether [text] goes into [lines] lines of [room] pixels, broken between words; [measure] says how long a piece of it is. */
export function fitsIn(text: string, room: number, lines: number, measure: (piece: string) => number): boolean {
  // A pixel to spare, as the browser and the measure may round apart.
  const length = room - 1;
  if (length <= 0) return false;
  if (lines <= 1) return measure(text) <= length;
  const space = measure(" ");
  let used = 1;
  let line = -1;
  for (const word of text.split(/\s+/).filter((w) => w !== "")) {
    const width = measure(word);
    if (width > length) return false;
    if (line < 0) line = width;
    else if (line + space + width <= length) line += space + width;
    else {
      used++;
      line = width;
    }
  }
  return used <= lines;
}

/**
 * The words of a spine of [width] by [height] made of [style]: the title between the head and
 * the foot, 20 pixels from either (on a jacket it may stand on a printed band, which reads well
 * with its ink), and the surname of the first author at the foot, small, 3 pixels above the
 * tail band (on leather above the lower ribs, on a paperback above the publisher's block, on a
 * jacket above its lower band, with a label of the front page above that). The surname is only
 * written where the spine is wide enough and the title still fits whole beside it; otherwise
 * the title keeps all the room. [measure] says how long a text is in the font of the spine at a
 * size.
 */
export function spineText(
  spine: { title: string; authors: string; style: SpineStyle; width: number; height: number; marked: boolean },
  measure: (text: string, size: number) => number,
): SpineText {
  const { style, height } = spine;
  const plain: SpineText = { title: { top: 20, bottom: spine.marked ? 32 : 20 }, author: null };
  const surname = surnameOf(spine.authors);
  if (surname === "" || spine.width < SPINE_AUTHOR.minWidth) return plain;
  const jacketFoot = height * (1 - JACKET_BANDS.bottom[0] - JACKET_BANDS.bottom[1]);
  const foot = spine.marked ? 30 : style === "cloth" ? 15 : style === "leather" ? 17.5 : style === "paperback" ? 20 : Math.round((height - jacketFoot + 3) * 10) / 10;
  const bottom = Math.ceil(foot + measure(surname, SPINE_AUTHOR.size) + SPINE_AUTHOR.gap);
  const lines = spine.width >= WIDE_SPINE ? 2 : 1;
  if (!fitsIn(spine.title, height - 20 - bottom, lines, (piece) => measure(piece, SPINE_TITLE.size))) return plain;
  return { title: { top: 20, bottom }, author: { text: surname, bottom: foot } };
}

/**
 * Whether a book stands face out in the spine view ("Face out" in the contract): turned
 * by the reader, or being read while the reader shows what they read with its cover.
 */
export function facesOut(book: { faceOut: boolean; status: string }, faceOutReading: boolean): boolean {
  return book.faceOut || (faceOutReading && book.status === "READING");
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

/** Width and height of an ornament. They are sized to sit among book spines. */
export function ornamentSize(kind: OrnamentKind | string): [number, number] {
  switch (kind) {
    case "PLANT":
      return [46, 78];
    case "CACTUS":
      return [36, 68];
    case "CANDLE":
      return [22, 58];
    case "MUG":
      return [42, 40];
    case "VASE":
      return [36, 84];
    case "LAMP":
      return [48, 92];
    case "GLOBE":
      return [46, 70];
    case "CLOCK":
      return [44, 50];
    case "TROPHY":
      return [42, 72];
    case "FRAME":
      return [50, 62];
    case "PUMPKIN":
      return [52, 42];
    case "BOOKEND":
      return [28, 74];
    case "CAT":
      return [74, 40];
    case "BOOKSTACK":
      return [64, 44];
    default:
      // Something a newer app put there. It keeps its place as a small gap.
      return [30, 40];
  }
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

function channels(hex: string): [number, number, number] {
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

/**
 * The light on a rounded spine, as it comes from the upper left: a fine light line at the very
 * left edge, the left edge in shade (black 0.30), a highlight at 30 percent of the width (white
 * 0.12), the colour of the book itself in the middle, where the title is, and the right edge in
 * deeper shade (black 0.35).
 */
export const SPINE_ROUNDING = "linear-gradient(90deg, rgba(255, 255, 255, 0.22) 0 1px, rgba(0, 0, 0, 0.3) 1px, rgba(0, 0, 0, 0) 16%, rgba(255, 255, 255, 0.12) 30%, rgba(255, 255, 255, 0) 46%, rgba(0, 0, 0, 0) 54%, rgba(0, 0, 0, 0.35))";

/** The colours of a spine under its title, from left to right: what the rounding makes of the colour of the book there (SPINE_ROUNDING). */
export function spineGround(color: string, at: number): string {
  if (at <= 0.16) return darker(color, 0.3 * (1 - at / 0.16));
  if (at <= 0.3) return lighter(color, (0.12 * (at - 0.16)) / 0.14);
  if (at <= 0.46) return lighter(color, (0.12 * (0.46 - at)) / 0.16);
  if (at <= 0.54) return color;
  return darker(color, (0.35 * (at - 0.54)) / 0.46);
}

/** A spine is rounded: the colour of the book under the light of SPINE_ROUNDING. */
export function spineGradient(title: string, style: SpineStyle = spineStyle(title)): string {
  return `${SPINE_ROUNDING}, ${spineLook(title, style).color}`;
}

export function clothGradient(title: string): string {
  const base = bookColor(title);
  return `linear-gradient(${base}, ${darker(base, 0.22)})`;
}

/** Only web addresses are shown as pictures. A photo that lives on the phone has none. */
export function coverAddressOf(book: { coverUrl: string }): string | null {
  return /^https?:\/\//i.test(book.coverUrl.trim()) ? book.coverUrl.trim() : null;
}
