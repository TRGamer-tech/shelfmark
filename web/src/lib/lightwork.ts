// Works out what lights do to a compartment of the bookcase: one picture for each of its faces and
// one for the fronts of its books, in their own flat coordinates, every point against the relief
// of its material (tools/render/reference/README.md, sections 3 to 5). Plain loops over arrays,
// free of the browser: a worker runs them (components/light.worker.ts), or the page itself in idle
// moments where there is none.

import type { Glow, Pair, Triple } from "./light.ts";
import { CASE_DEPTH, EYE_AWAY, G, GLINT_EYE, SET_BACK, falloff, lightAt, sees, shadows } from "./light.ts";
import type { Room, Standing } from "./room.ts";
import { blockersOf, footprint, isBook, showsRight } from "./room.ts";
import { LEATHER_BANDS } from "./shelf.ts";
import { CASE, TIMBER, cutsOf } from "./wood.ts";

/** A normal map: red and green say how the surface leans to the right and down (128 is flat), blue how much it shines. Four bytes a point. */
export interface Relief {
  width: number;
  height: number;
  data: Uint8Array | Uint8ClampedArray;
}

export type ReliefName = "wall" | "boards" | "faces" | "panels" | "cloth" | "leather" | "paper";
export type Reliefs = Partial<Record<ReliefName, Relief>>;

/** How many points of a map make a pixel of the shelf. The wall's depends on its tile. */
const FINE = { boards: 1.5, faces: 1.5, panels: 1.5, cloth: 4, leather: 6.4, paper: 4 } as const;

/** How many points of a light picture make a pixel of the shelf: on the faces, into their depth (which is seen much shorter), and on the fronts of books. */
export const SHARP = { face: 1, floorDepth: 0.5, sideDepth: 0.35, board: 1.5, front: 2 } as const;

/** What a light is, which decides where it arrives. */
export type LightKind = "bare" | "shaded" | "bulb" | "fire" | "bounce";

export interface RoomLight extends Glow {
  kind: LightKind;
  colour: Triple;
  k: number;
  /** The thing in the room that gives it, or -1. */
  own: number;
  /** Where it counts, for the bulbs that twinkle: on the front edge of the board only, or on everything else. */
  on?: "board" | "rest";
}

/** The letters of a spine as they are drawn, one byte a point, SHARP.front points a pixel. */
export interface Letters {
  width: number;
  height: number;
  data: Uint8Array;
}

/** What has to be known to light a compartment. */
export interface LightOrder {
  room: Room;
  /** Which piece of the wall is behind the room: where its corner lies on the picture, and how large the picture is laid. Null where no light falls on it (the night sky). */
  wall: { x: number; y: number; tile: number } | null;
  lights: RoomLight[];
  /** The most a picture may hold (light.ts, CEILING). */
  ceiling: number;
  /** Which faces can be seen at all. */
  faces: { ceiling: boolean; left: boolean; right: boolean };
  /** The letters of the spines, by their place in the room. */
  letters: (Letters | null)[];
  /** Without glints the relief alone is left: the last step for a slow device. */
  glints: boolean;
  /** How finely it is worked out, of what SHARP says: 1, or a half where a burst is far away. */
  sharp: number;
  /** The light on the fronts of all books in one picture, for a light that comes and goes; otherwise every book has its own, which it keeps when it is moved. */
  joined: boolean;
}

/** A picture of light, for color-dodge: the part of a face that is lit at all. x, y, w and h are parts of the face. */
export interface LightPicture {
  x: number;
  y: number;
  w: number;
  h: number;
  width: number;
  height: number;
  data: Uint8ClampedArray<ArrayBuffer>;
}

export type FaceName = "wall" | "ceiling" | "floor" | "left" | "right" | "board" | "front";
export interface LitRoom {
  pictures: Partial<Record<FaceName, LightPicture>>;
  /** The light on the front of each book, in its own coordinates, and how strong the strongest of it is (0 to 1), or null. */
  books: ({ picture: LightPicture; most: number } | null)[];
  /** What the light does to the top and the side of each book, one colour each (0 to 255), or null. */
  tops: (Triple | null)[];
  sides: (Triple | null)[];
}

/** Below this a light is not seen. */
const LEAST = 0.004;

/** What a byte of red or green says of the lean. */
const LEAN = Float32Array.from({ length: 256 }, (_, i) => i / 127.5 - 1);
/** From where on a glint turns to the eye at all, for every shine: saves working out those that are not seen. */
const GLINT_FROM = Float32Array.from({ length: 257 }, (_, i) => Math.exp(-9 / (6 + (70 * i) / 256)));

// ---- a surface ----

/** A surface point by point: its unit normal in its own directions (along, down, out of it), its shine, and for a round one how far each column lies back. */
interface Surface {
  /** Its size in pixels of the shelf and in points. */
  w: number;
  h: number;
  across: number;
  down: number;
  nx: Float32Array;
  ny: Float32Array;
  nz: Float32Array;
  shine: Float32Array;
  back: Float32Array | null;
}

/** Fills a surface from [lean], which puts the lean to the right and down and the shine of the point (a, b) into its argument. */
function surfaceOf(w: number, h: number, across: number, down: number, lean: (a: number, b: number, out: Float32Array) => void, bend = 0): Surface {
  const n = across * down;
  const s: Surface = { w, h, across, down, nx: new Float32Array(n), ny: new Float32Array(n), nz: new Float32Array(n), shine: new Float32Array(n), back: bend ? new Float32Array(across) : null };
  const out = new Float32Array(3);
  for (let i = 0; i < across; i++) {
    const a = ((i + 0.5) / across) * w;
    const turn = (a / w - 0.5) * bend;
    const c = Math.cos(turn);
    const sn = Math.sin(turn);
    if (s.back) s.back[i] = -(1 - c) * w * 0.5;
    for (let j = 0, at = i; j < down; j++, at += across) {
      lean(a, ((j + 0.5) / down) * h, out);
      const tx = out[0];
      const ty = out[1];
      const tz = Math.sqrt(Math.max(0, 1 - tx * tx - ty * ty));
      s.nx[at] = tx * c + tz * sn;
      s.ny[at] = ty;
      s.nz[at] = tz * c - tx * sn;
      s.shine[at] = out[2];
    }
  }
  return s;
}

const wrap = (v: number, n: number) => ((v % n) + n) % n;

/** Reads a map from (x0, y0) of it on, [fine] points a pixel, closed at its edges; [high] wraps a strip of it. */
function reader(map: Relief, fineX: number, fineY: number, x0: number, y0: number, strip = 0, high = map.height) {
  const { width, data } = map;
  return (a: number, b: number, out: Float32Array) => {
    const x = wrap(Math.floor(x0 + a * fineX), width);
    const y = strip + wrap(Math.floor(y0 + b * fineY), high);
    const at = (y * width + x) * 4;
    out[0] = LEAN[data[at]];
    out[1] = LEAN[data[at + 1]];
    out[2] = data[at + 2] / 255;
  };
}

// ---- light on a surface ----

/** Where the light and the eye are, seen from the corner of a surface in its own directions. */
interface Seen {
  a: number;
  b: number;
  out: number;
}

/** The light that has fallen on a surface: red, green and blue for every point. */
interface Sum {
  r: Float32Array;
  g: Float32Array;
  b: Float32Array;
  most: number;
}

const newSum = (n: number): Sum => ({ r: new Float32Array(n), g: new Float32Array(n), b: new Float32Array(n), most: 0 });

/** Adds what [light] does to [s], where [mask] lets it arrive. This is lightAt() of lib/light.ts for every point, without the calls. */
function shine(s: Surface, sum: Sum, light: RoomLight, at: Seen, eye: Seen, mask: Float32Array | null, glints: boolean): void {
  // How far the light is seen at all.
  const reach2 = (Math.pow(light.k * 560, 2 / 3) - 1) * light.far * light.far;
  const flat2 = reach2 - at.out * at.out;
  if (!(flat2 > 0)) return;
  const reach = Math.sqrt(flat2);
  const stepA = s.w / s.across;
  const stepB = s.h / s.down;
  const i0 = Math.max(0, Math.floor((at.a - reach) / stepA));
  const i1 = Math.min(s.across, Math.ceil((at.a + reach) / stepA));
  const j0 = Math.max(0, Math.floor((at.b - reach) / stepB));
  const j1 = Math.min(s.down, Math.ceil((at.b + reach) / stepB));
  const perFar = 1 / (light.far * light.far);
  const [cr, cg, cb] = light.colour;
  const { nx, ny, nz, shine: gloss, back } = s;
  const { r: red, g: green, b: blue } = sum;
  let most = sum.most;
  for (let j = j0; j < j1; j++) {
    const b = (j + 0.5) * stepB;
    const ly = at.b - b;
    const ey = eye.b - b;
    for (let i = i0, p = j * s.across + i0; i < i1; i++, p++) {
      const share = mask === null ? 1 : mask[p];
      if (share < LEAST) continue;
      const a = (i + 0.5) * stepA;
      const behind = back === null ? 0 : back[i];
      const lx = at.a - a;
      const lz = at.out - behind;
      const r2 = lx * lx + ly * ly + lz * lz;
      const r = Math.sqrt(r2) || 1e-3;
      const q = 1 + r2 * perFar;
      const f = 1 / (q * Math.sqrt(q));
      const d = (nx[p] * lx + ny[p] * ly + nz[p] * lz) / r;
      if (d <= -0.06) continue;
      let k = ((d + 0.06) / 1.06) * f;
      const g = gloss[p];
      if (glints && d > 0) {
        const strength = g * g * f * 2.2;
        if (strength > 0.0005) {
          const ex = eye.a - a;
          const ez = eye.out - behind;
          const e = Math.sqrt(ex * ex + ey * ey + ez * ez);
          const hx = ex / e + lx / r;
          const hy = ey / e + ly / r;
          const hz = ez / e + lz / r;
          const h = (nx[p] * hx + ny[p] * hy + nz[p] * hz) / (Math.sqrt(hx * hx + hy * hy + hz * hz) || 1e-3);
          if (h > GLINT_FROM[(g * 256) | 0]) k += strength * Math.pow(h, 6 + 70 * g);
        }
      }
      k *= light.k * share;
      if (k > most) most = k;
      red[p] += cr * k;
      green[p] += cg * k;
      blue[p] += cb * k;
    }
  }
  sum.most = most;
}

/** The picture of what has fallen on [across] by [down] points: only the part of it that is lit, or null where nothing is. */
function pictureOf(sum: Sum, across: number, down: number, ceiling: number): LightPicture | null {
  if (sum.most < LEAST) return null;
  const { r, g, b } = sum;
  let left = across;
  let right = -1;
  let top = down;
  let bottom = -1;
  for (let j = 0, p = 0; j < down; j++) {
    for (let i = 0; i < across; i++, p++) {
      if (r[p] > 0.002 || g[p] > 0.002 || b[p] > 0.002) {
        if (i < left) left = i;
        if (i > right) right = i;
        if (j < top) top = j;
        bottom = j;
      }
    }
  }
  if (right < 0) return null;
  const width = right - left + 1;
  const height = bottom - top + 1;
  const data = new Uint8ClampedArray(width * height * 4);
  const most = ceiling * 255;
  for (let j = 0, o = 0; j < height; j++) {
    for (let i = 0, p = (top + j) * across + left; i < width; i++, p++, o += 4) {
      data[o] = Math.min(most, 255 - 255 / (1 + G * r[p]));
      data[o + 1] = Math.min(most, 255 - 255 / (1 + G * g[p]));
      data[o + 2] = Math.min(most, 255 - 255 / (1 + G * b[p]));
      data[o + 3] = 255;
    }
  }
  return { x: left / across, y: top / down, w: width / across, h: height / down, width, height, data };
}

// ---- where light arrives ----

/** Fills [points] on a sheet of [across] by [down] points that is [w] by [h] pixels: [put] gets every point that is covered, and how much of it. */
export function fill(points: readonly Pair[], across: number, down: number, w: number, h: number, put: (at: number, covered: number) => void): void {
  const sx = across / w;
  const sy = down / h;
  const crossings: number[] = [];
  const row = new Float32Array(across);
  for (let j = 0; j < down; j++) {
    let first = across;
    let last = -1;
    for (const part of [0.25, 0.75]) {
      const y = (j + part) / sy;
      crossings.length = 0;
      for (let n = 0, m = points.length - 1; n < points.length; m = n++) {
        const [x0, y0] = points[m];
        const [x1, y1] = points[n];
        if (y0 > y !== y1 > y) crossings.push((x0 + ((x1 - x0) * (y - y0)) / (y1 - y0)) * sx);
      }
      crossings.sort((p, q) => p - q);
      for (let n = 0; n + 1 < crossings.length; n += 2) {
        const from = Math.max(0, crossings[n]);
        const to = Math.min(across, crossings[n + 1]);
        if (to <= from) continue;
        const i0 = Math.floor(from);
        const i1 = Math.min(across - 1, Math.ceil(to) - 1);
        for (let i = i0; i <= i1; i++) row[i] += 0.5 * (Math.min(to, i + 1) - Math.max(from, i));
        if (i0 < first) first = i0;
        if (i1 > last) last = i1;
      }
    }
    for (let i = first; i <= last; i++) {
      if (row[i] > 0) put(j * across + i, Math.min(1, row[i]));
      row[i] = 0;
    }
  }
}

/** Softens [values] by about [rx] points across and [ry] down: two passes of a sliding mean each way, close to a bell curve. */
export function soften(values: Float32Array, across: number, down: number, rx: number, ry: number): void {
  const slide = (count: number, length: number, step: number, stride: number, radius: number) => {
    if (radius < 1) return;
    const line = new Float32Array(length);
    const part = 1 / (2 * radius + 1);
    for (let n = 0; n < count; n++) {
      const start = n * stride;
      for (let i = 0; i < length; i++) line[i] = values[start + i * step];
      let sum = 0;
      for (let i = -radius; i <= radius; i++) sum += line[Math.max(0, Math.min(length - 1, i))];
      for (let i = 0; i < length; i++) {
        values[start + i * step] = sum * part;
        sum += line[Math.min(length - 1, i + radius + 1)] - line[Math.max(0, i - radius)];
      }
    }
  };
  // Two means of radius r spread as a bell curve of about 0.82 r does.
  for (let pass = 0; pass < 2; pass++) {
    slide(down, across, 1, across, Math.round(rx * 1.22));
    slide(across, down, across, 1, Math.round(ry * 1.22));
  }
}

/** A flame is not a point: the wall is seen from three places side by side, which softens the edges of what stands before it. */
const ASIDE: readonly Pair[] = [
  [-3, 0.3],
  [0, 0.4],
  [3, 0.3],
];

/** How much of a light gets to each point of the wall. */
function onWall(room: Room, light: RoomLight, across: number, down: number): Float32Array | null {
  if (light.kind === "fire") return null;
  const mask = new Float32Array(across * down);
  // The books keep most of what comes back from the room.
  if (light.kind === "bounce") return mask.fill(0.2);
  if (light.kind === "bulb") return null;
  const { wide, high } = room;
  const fine = across / wide;
  const beside = blockersOf(room, light.own);
  for (const [aside, share] of ASIDE) fill(sees({ x: light.x + aside, y: light.y }, beside, 0, wide, 0, high), across, down, wide, high, (at, covered) => (mask[at] += share * covered));
  soften(mask, across, down, 3 * fine, 3 * fine);
  if (light.kind === "shaded") {
    // The shade cuts the light into a cone up and a cone down.
    const { x, y } = light;
    const cones = new Float32Array(across * down);
    const outline: Pair[] = [
      [x - 13, y - 28],
      [x - 120, 0],
      [x + 120, 0],
      [x + 13, y - 28],
      [x + 24, y + 12],
      [x + 90, high],
      [x - 90, high],
      [x - 24, y + 12],
    ];
    fill(outline, across, down, wide, high, (at, covered) => (cones[at] = covered));
    soften(cones, across, down, 13 * fine, 13 * fine);
    for (let i = 0; i < mask.length; i++) mask[i] *= cones[i];
  }
  return mask;
}

/** How much of a light gets to each point of the floor, seen from above (the front edge first): books throw shadows, ornaments lighter ones. */
function onFloor(room: Room, light: RoomLight, across: number, deep: number): Float32Array | null {
  if (light.kind === "bulb") return null;
  const mask = new Float32Array(across * deep).fill(light.kind === "bounce" ? 0.333 : 1);
  const shadow = new Float32Array(across * deep);
  room.things.forEach((thing, i) => {
    if (i === light.own || thing.away) return;
    const box = footprint(thing);
    // A light above a low thing throws a short shadow, one beside a tall thing a long one.
    const far = thing.h < room.high - light.y ? 60 : 700;
    for (const [aside, dark] of [
      [-4, 0.34],
      [0, 0.5],
      [4, 0.9],
    ]) {
      shadow.fill(0);
      for (const quad of shadows({ x: light.x + aside, d: -light.z }, [box], far)) {
        fill(quad, across, deep, room.wide, CASE_DEPTH, (at, covered) => {
          if (covered > shadow[at]) shadow[at] = covered;
        });
      }
      const strength = dark * (isBook(thing) ? 1 : 0.6);
      for (let p = 0; p < mask.length; p++) if (shadow[p] > 0) mask[p] *= 1 - strength * shadow[p];
    }
  });
  soften(mask, across, deep, (2.2 * across) / room.wide, (2.2 * deep) / CASE_DEPTH);
  return mask;
}

/** How much of a light gets to each point of a side at [edge]: over the things beside the light, and nothing below their horizon. */
function onSide(room: Room, light: RoomLight, edge: number, deep: number, down: number): Float32Array | null {
  if (light.kind === "fire" || light.kind === "bulb") return null;
  const mask = new Float32Array(deep * down);
  if (light.kind === "bounce") return mask.fill(0.267);
  const at = sees(light, blockersOf(room, light.own), 0, room.wide, 0, room.high)
    .filter(([x]) => Math.abs(x - edge) < 0.6)
    .map(([, y]) => y);
  if (at.length === 0) return mask;
  const horizon = Math.max(...at);
  for (let j = 0; j < down; j++) if (((j + 0.5) / down) * room.high < horizon) mask.fill(1, j * deep, (j + 1) * deep);
  soften(mask, deep, down, 0, (5 * down) / room.high);
  return mask;
}

// ---- the faces ----

const clamp = (v: number, most: number) => Math.max(-most, Math.min(most, v));
const points = (size: number, sharp: number) => Math.max(1, Math.round(size * sharp));

/** What a compartment and its relief are, apart from the lights: two orders with the same key use the same surfaces. */
export const surfaceKey = (order: LightOrder): string => JSON.stringify([order.room, order.wall, order.sharp]);

/** What a material without its relief is like: its picture was not there, so it is flat and dull. */
const flat = (_a: number, _b: number, out: Float32Array): void => {
  out[0] = 0;
  out[1] = 0;
  out[2] = 0.2;
};

/**
 * The surfaces of a compartment with the relief of their wood, their wall and their books. They
 * do not depend on the lights: a candle, a lamp and three bursts in the same compartment use them
 * again.
 */
export class RoomSurfaces {
  private readonly made = new Map<string, Surface>();
  private readonly order: LightOrder;
  private readonly maps: Reliefs;

  constructor(order: LightOrder, maps: Reliefs) {
    this.order = order;
    this.maps = maps;
  }

  private once(name: string, make: () => Surface): Surface {
    let surface = this.made.get(name);
    if (!surface) this.made.set(name, (surface = make()));
    return surface;
  }

  face(name: Exclude<FaceName, "front">): Surface | null {
    const { room, wall, sharp } = this.order;
    const { boards, faces, panels, wall: paper } = this.maps;
    const { wide, high } = room;
    const cuts = cutsOf(room.number);
    const across = points(wide, SHARP.face * sharp);
    const down = points(high, SHARP.face * sharp);
    switch (name) {
      case "wall": {
        if (!wall) return null;
        if (!paper) return this.once(name, () => surfaceOf(wide, high, across, down, flat));
        // Every embossed leaf lies on its printed one: the relief begins where the picture of the wall does.
        const fine = paper.width / wall.tile;
        return this.once(name, () => surfaceOf(wide, high, across, down, reader(paper, fine, fine, wall.x * fine, wall.y * fine)));
      }
      case "ceiling":
      case "floor": {
        if (!faces) return this.once(name, () => surfaceOf(wide, CASE_DEPTH, across, points(CASE_DEPTH, SHARP.floorDepth * sharp), flat));
        const cut = cuts[name];
        const strip = faces.height / TIMBER.faces.strips;
        return this.once(name, () => surfaceOf(wide, CASE_DEPTH, across, points(CASE_DEPTH, SHARP.floorDepth * sharp), reader(faces, FINE.faces, (strip - 1) / CASE_DEPTH, cut.along * FINE.faces, 0, cut.strip * strip, strip)));
      }
      case "left":
      case "right": {
        if (!panels) return this.once(name, () => surfaceOf(CASE_DEPTH, high, points(CASE_DEPTH, SHARP.sideDepth * sharp), down, flat));
        const cut = cuts[name];
        const strip = panels.width / TIMBER.panels.strips;
        const read = reader(panels, (strip - 1) / CASE_DEPTH, FINE.panels, cut.strip * strip, cut.along * FINE.panels);
        return this.once(name, () => surfaceOf(CASE_DEPTH, high, points(CASE_DEPTH, SHARP.sideDepth * sharp), down, read));
      }
      case "board": {
        const strip = boards ? boards.height / TIMBER.boards.strips : 0;
        const read = !boards ? flat : reader(boards, FINE.boards, FINE.boards, cuts.board.along * FINE.boards, 0, cuts.board.strip * strip, strip);
        const front = CASE.boardFront;
        return this.once(name, () =>
          surfaceOf(wide, front, points(wide, SHARP.board * sharp), points(front, SHARP.board * sharp), (a, b, out) => {
            read(a, b, out);
            // Its edges are rounded over two pixels.
            const round = b < 2 ? -(2 - b) * 0.42 : b > front - 2 ? (b - front + 2) * 0.42 : 0;
            out[1] = clamp(out[1] + round, 0.95);
          }),
        );
      }
    }
  }

  /** The front of a book: its round back with its material, its raised bands and its letters, or its flat cover. */
  book(at: number): Surface {
    const thing = this.order.room.things[at];
    const across = points(thing.w, SHARP.front * this.order.sharp);
    const down = points(thing.h, SHARP.front * this.order.sharp);
    if (thing.kind === "cover") {
      return this.once(`book${at}`, () =>
        surfaceOf(thing.w, thing.h, across, down, (_a, _b, out) => {
          out[0] = 0;
          out[1] = 0;
          // A laminated cover shines a little.
          out[2] = 0.34;
        }),
      );
    }
    return this.once(`book${at}`, () => surfaceOf(thing.w, thing.h, across, down, this.spine(thing, this.order.letters[at]), 2));
  }

  private spine(thing: Standing, letters: Letters | null) {
    const material = thing.style === "cloth" || thing.style === "leather" ? thing.style : "paper";
    const map = this.maps[material];
    const read = map ? reader(map, FINE[material], FINE[material], 0, 0) : null;
    const { style, foil, h, w } = thing;
    const bands = style === "leather" ? LEATHER_BANDS.map((p) => p * h) : [];
    const ink = letters?.data;
    const across = letters?.width ?? 0;
    const down = letters?.height ?? 0;
    return (a: number, b: number, out: Float32Array) => {
      if (read) read(a, b, out);
      else out.fill(0);
      if (style === "jacket") out[2] = 0.62;
      for (const band of bands) {
        const d = (b - band) / 2.6;
        if (d > -1.4 && d < 1.4) {
          out[1] += Math.sin((clamp(d, 1) * Math.PI) / 2) * 0.62 * (1 - Math.abs(d) / 1.4 + 0.3);
          if (out[2] < 0.5) out[2] = 0.5;
        }
      }
      if (ink) {
        const i = Math.floor((a / w) * across);
        const j = Math.floor((b / h) * down);
        if (i > 0 && j > 0 && i < across - 1 && j < down - 1) {
          const p = j * across + i;
          const here = ink[p] / 255;
          if (here > 0.02 || ink[p + 1] > 5 || ink[p + across] > 5) {
            // Foil is pressed in: its edges turn to the light. Ink lies flat.
            if (foil) {
              out[0] += ((ink[p + 1] - ink[p - 1]) / 255) * 0.38;
              out[1] += ((ink[p + across] - ink[p - across]) / 255) * 0.38;
            }
            out[2] = out[2] * (1 - here) + (foil ? 0.97 : 0.3) * here;
          }
        }
      }
      out[0] = clamp(out[0], 0.9);
      out[1] = clamp(out[1], 0.9);
      const steep = out[0] * out[0] + out[1] * out[1];
      if (steep > 0.9) {
        const less = Math.sqrt(0.9 / steep);
        out[0] *= less;
        out[1] *= less;
      }
    };
  }
}

/** Lights the front of a book: what falls on it, for every point of it. */
function lightBook(order: LightOrder, surfaces: RoomSurfaces, at: number): { surface: Surface; sum: Sum } {
  const { room } = order;
  const thing = room.things[at];
  const surface = surfaces.book(at);
  const sum = newSum(surface.across * surface.down);
  const top = room.high - thing.h;
  const eye = { a: room.eye - thing.x, b: room.high - GLINT_EYE - top, out: EYE_AWAY + SET_BACK };
  for (const light of order.lights) if (light.on !== "board") shine(surface, sum, light, { a: light.x - thing.x, b: light.y - top, out: light.z + SET_BACK }, eye, null, order.glints);
  return { surface, sum };
}

/** The fronts of all books of a compartment in one picture, as they stand: the leaning one turned, nothing between them, nothing on a paper label. */
function fronts(order: LightOrder, surfaces: RoomSurfaces): LightPicture | null {
  const { room } = order;
  const s = SHARP.front * order.sharp;
  const across = points(room.wide, s);
  const down = points(room.high, s);
  const all = newSum(across * down);
  room.things.forEach((thing, at) => {
    if (!isBook(thing) || thing.away) return;
    const { surface, sum } = lightBook(order, surfaces, at);
    if (sum.most < LEAST) return;
    all.most = Math.max(all.most, sum.most);
    const top = room.high - thing.h;
    // Its corners are round, and a label at its foot is paper.
    const labelled = thing.labelled ? thing.h - 27 : Infinity;
    const put = (i: number, j: number, a: number, b: number) => {
      if (a < 0 || b < 0 || a >= thing.w || b >= thing.h || b > labelled) return;
      if (b < 2.2) {
        const dx = a < 2.2 ? 2.2 - a : a > thing.w - 2.2 ? a - thing.w + 2.2 : 0;
        if (dx > 0 && dx * dx + (2.2 - b) * (2.2 - b) > 4.84) return;
      }
      const from = Math.min(surface.down - 1, Math.floor((b / thing.h) * surface.down)) * surface.across + Math.min(surface.across - 1, Math.floor((a / thing.w) * surface.across));
      const to = j * across + i;
      all.r[to] = sum.r[from];
      all.g[to] = sum.g[from];
      all.b[to] = sum.b[from];
    };
    // Leaning to the left on its lower left corner.
    const cos = Math.cos(thing.lean);
    const sin = Math.sin(thing.lean);
    const i0 = Math.max(0, Math.floor((thing.x - thing.h * sin) * s));
    const i1 = Math.min(across, Math.ceil((thing.x + thing.w) * s));
    const j0 = Math.max(0, Math.floor((top - thing.w * sin) * s) - 1);
    for (let j = j0; j < down; j++) {
      for (let i = i0; i < i1; i++) {
        const dx = (i + 0.5) / s - thing.x;
        const dy = (j + 0.5) / s - room.high;
        put(i, j, dx * cos - dy * sin, thing.h + dx * sin + dy * cos);
      }
    }
  });
  return pictureOf(all, across, down, order.ceiling);
}

/** What the lights do to something small: one colour for all of it. */
function small(x: number, y: number, z: number, n: Triple, lights: RoomLight[], order: LightOrder): Triple | null {
  const { room, ceiling } = order;
  const sum = [0, 0, 0];
  const out = { dull: 0, glint: 0 };
  for (const light of lights) {
    lightAt(x, y, z, ...n, 0.2, light, { x: room.eye, y: room.high - GLINT_EYE }, out);
    for (let c = 0; c < 3; c++) sum[c] += light.colour[c] * light.k * (out.dull + (order.glints ? out.glint : 0));
  }
  if (Math.max(...sum) < LEAST) return null;
  return sum.map((l) => Math.round(255 * Math.min(ceiling, 1 - 1 / (1 + G * l)))) as Triple;
}

/** The lights that see the side of a book: those no other book keeps from it. */
function atSide(room: Room, thing: Standing, right: boolean, lights: RoomLight[]): RoomLight[] {
  return lights.filter((light) => {
    if (light.kind === "bulb") return false;
    if (light.kind === "fire" || light.kind === "bounce") return true;
    return !blockersOf(room, light.own).some((other) => other.x !== thing.x && (right ? other.x > thing.x && other.x < light.x : other.x < thing.x && other.x > light.x));
  });
}

/** Works out what the lights of an order do to its compartment. [surfaces] may be kept for the next order of the same compartment. */
export function lightRoom(order: LightOrder, maps: Reliefs, surfaces?: RoomSurfaces): LitRoom {
  const steps = lightSteps(order, maps, surfaces);
  for (;;) {
    const step = steps.next();
    if (step.done) return step.value;
  }
}

/** The same, face by face, for a page that has no worker and does it in its idle moments. */
export function* lightSteps(order: LightOrder, maps: Reliefs, surfaces: RoomSurfaces = new RoomSurfaces(order, maps)): Generator<void, LitRoom, void> {
  const { room } = order;
  const lights = order.lights.filter((light) => light.on !== "board");
  const { wide, high } = room;
  const eyeY = high - GLINT_EYE;
  const pictures: LitRoom["pictures"] = {};
  const face = (name: Exclude<FaceName, "front">, which: RoomLight[], seen: (l: { x: number; y: number; z: number }) => Seen, mask: (light: RoomLight, s: Surface) => Float32Array | null) => {
    if (which.length === 0) return;
    const surface = surfaces.face(name);
    if (!surface) return;
    const sum = newSum(surface.across * surface.down);
    const eye = seen({ x: room.eye, y: eyeY, z: EYE_AWAY });
    for (const light of which) shine(surface, sum, light, seen(light), eye, mask(light, surface), order.glints);
    const picture = pictureOf(sum, surface.across, surface.down, order.ceiling);
    if (picture) pictures[name] = picture;
  };
  const none = () => null;
  // The wall is too far behind the bulbs of the fairy lights.
  face("wall", lights.filter((l) => l.kind !== "bulb"), (l) => ({ a: l.x, b: l.y, out: l.z + CASE_DEPTH }), (light, s) => onWall(room, light, s.across, s.down));
  yield;
  face("floor", lights, (l) => ({ a: l.x, b: -l.z, out: high - l.y }), (light, s) => onFloor(room, light, s.across, s.down));
  yield;
  if (order.faces.ceiling) face("ceiling", lights, (l) => ({ a: l.x, b: -l.z, out: l.y }), none);
  if (order.faces.left) face("left", lights, (l) => ({ a: -l.z, b: l.y, out: l.x }), (light, s) => onSide(room, light, 0, s.across, s.down));
  if (order.faces.right) face("right", lights, (l) => ({ a: -l.z, b: l.y, out: wide - l.x }), (light, s) => onSide(room, light, wide, s.across, s.down));
  face("board", order.lights.filter((l) => l.kind !== "fire" && l.on !== "rest"), (l) => ({ a: l.x, b: l.y - high, out: l.z }), none);
  yield;
  const front = order.joined && lights.length > 0 ? fronts(order, surfaces) : null;
  if (front) pictures.front = front;
  const books = room.things.map((thing, at) => {
    if (order.joined || !isBook(thing) || thing.away || lights.length === 0) return null;
    const { surface, sum } = lightBook(order, surfaces, at);
    if (thing.labelled) {
      // A label at its foot is paper, above all light.
      const from = Math.floor(((thing.h - 27) / thing.h) * surface.down) * surface.across;
      for (const channel of [sum.r, sum.g, sum.b]) channel.fill(0, from);
    }
    const picture = pictureOf(sum, surface.across, surface.down, order.ceiling);
    return picture && { picture, most: Math.min(order.ceiling, 1 - 1 / (1 + G * sum.most)) };
  });
  const steady = lights.filter((l) => l.kind !== "bulb");
  const each = (make: (thing: Standing) => Triple | null) => room.things.map((thing) => (isBook(thing) && !thing.away && steady.length > 0 ? make(thing) : null));
  return {
    pictures,
    books,
    tops: each((thing) => small(thing.x + thing.w / 2, high - thing.h, -60, [0, -1, 0], steady, order)),
    sides: each((thing) => {
      const right = showsRight(room, thing);
      return small(right ? thing.x + thing.w : thing.x, high - thing.h / 2, -60, [right ? 1 : -1, 0, 0], atSide(room, thing, right, steady), order);
    }),
  };
}

// ---- light on an ornament ----

/** A picture of an ornament lit from one side, how strong and in which colour it is added. */
export interface Pass {
  pass: "left" | "right" | "back" | "self";
  colour: Triple;
}

/** The glow an ornament gives itself, on its own picture: the shade of the lamp, the wax of the candle, the screen. */
const SELF: Record<string, Triple> = { LAMP: [0.62, 0.56, 0.46], COMPUTER: [1, 1, 1] };
const SELF_ELSE: Triple = [1, 0.92, 0.8];

/** Keeps the relief of [wall] and of the wall before it in [maps], and lets go of every other wall's: a reader who looks through the walls does not fill the memory. */
export function keepWalls(maps: Map<string, unknown>, wall: string): void {
  const relief = maps.get(wall);
  if (relief === undefined) return;
  maps.delete(wall);
  maps.set(wall, relief);
  const walls = [...maps.keys()].filter((address) => address.startsWith("/shelf/wall-"));
  walls.slice(0, -2).forEach((address) => maps.delete(address));
}

/** Which pictures of ornament [at] the lights add, and how strongly (reference scene.js, "ornaments"). In [daylight] what shines itself is half as strong. */
export function passesOn(room: Room, at: number, lights: readonly RoomLight[], daylight: boolean): Pass[] {
  const thing = room.things[at];
  const middle = thing.x + thing.w / 2;
  const out: Pass[] = [];
  const add = (pass: Pass["pass"], colour: readonly number[], k: number) => {
    if (k > 0.01) out.push({ pass, colour: colour.map((c) => c * k) as Triple });
  };
  for (const light of lights) {
    if (light.own === at) add("self", SELF[thing.ornament ?? ""] ?? SELF_ELSE, daylight && thing.ornament !== "COMPUTER" ? 0.5 : 1);
    else if (light.kind === "fire") {
      const k = Math.min(1, light.k * 0.75) * falloff(Math.max(0, Math.hypot(middle - light.x, room.high - thing.h / 2 - light.y) - 30), 170);
      add("back", light.colour, k);
      add(light.x < middle ? "left" : "right", light.colour, k * 0.42);
    } else if (light.kind === "bare" || light.kind === "shaded") {
      const hidden = room.things.some((o) => isBook(o) && !o.away && o.h > 60 && (light.x < middle ? o.x > light.x && o.x < thing.x : o.x < light.x && o.x > thing.x));
      if (!hidden) add(light.x < middle ? "left" : "right", light.colour, Math.min(1, light.k * 0.85 * falloff(Math.max(0, Math.abs(middle - light.x) - thing.w / 2), 62)));
    }
  }
  return out;
}
