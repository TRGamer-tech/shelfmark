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

/** How a spine looks: the colour it is bound in, the ink of its title and, on a jacket, the label the title is on. */
export interface SpineLook {
  color: string;
  ink: string;
  band?: string;
}

/**
 * The look of a spine of colour [base] made of [style]. Leather is a shade deeper, with its
 * title in gold where gold can be read well, else in light ink. A jacket has a light label
 * behind its title, so the title on it is dark and far easier to read than on the bare spine.
 */
export function spineLookOf(base: string, style: SpineStyle): SpineLook {
  if (style === "leather") {
    const hide = darker(base, LEATHER_DEPTH);
    return { color: hide, ink: contrastOf(LEATHER_GOLD, spineMiddle(hide)) >= GOLD_CONTRAST ? LEATHER_GOLD : inkOn(hide) };
  }
  if (style === "jacket") {
    const band = lighter(base, 0.8);
    return { color: base, ink: inkOn(band), band };
  }
  return { color: base, ink: inkOn(base) };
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

/** Lighter in the middle, darker at the edges: a spine is rounded. */
export function spineGradient(title: string, style: SpineStyle = spineStyle(title)): string {
  const base = spineLook(title, style).color;
  return `linear-gradient(90deg, ${darker(base, 0.28)}, ${lighter(base, 0.1)}, ${darker(base, 0.22)})`;
}

export function clothGradient(title: string): string {
  const base = bookColor(title);
  return `linear-gradient(${base}, ${darker(base, 0.22)})`;
}

/** Only web addresses are shown as pictures. A photo that lives on the phone has none. */
export function coverAddressOf(book: { coverUrl: string }): string | null {
  return /^https?:\/\//i.test(book.coverUrl.trim()) ? book.coverUrl.trim() : null;
}
