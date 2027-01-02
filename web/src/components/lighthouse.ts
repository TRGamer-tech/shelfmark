"use client";

// Asks for the light of compartments: from the worker (light.worker.ts), one compartment after the
// other, the one the reader sees first, or, in a browser without workers, in the idle moments of
// the page. The relief of the materials is fetched with the first light that is asked for, so a
// page without a lamp never loads it, and no page does before it has been painted.

import type { Letters, LightOrder, LightPicture, LitRoom, Relief, ReliefName, Reliefs } from "@/lib/lightwork";
import { RoomSurfaces, keepWalls, lightSteps } from "@/lib/lightwork";
import type { Standing } from "@/lib/room";
import { SPINE_TITLE } from "@/lib/shelf";
import type { LightAnswer, LightMap, LightRequest, Prints } from "./light.worker";

/** Where the relief of each material is; the wall's comes with the wall (lib/walls.ts). */
const MAPS: Record<Exclude<ReliefName, "wall">, string> = {
  boards: "/shelf/timber-boards-normal.webp",
  faces: "/shelf/timber-faces-normal.webp",
  panels: "/shelf/timber-panels-normal.webp",
  cloth: "/shelf/spine-cloth-normal.webp",
  leather: "/shelf/spine-leather-normal.webp",
  paper: "/shelf/spine-paper-normal.webp",
};

/** The maps an order needs: those of the wood, those of its books, and that of the wall behind it. */
export function mapsFor(order: LightOrder, wall: string | null): Partial<Record<ReliefName, string>> {
  const maps: Partial<Record<ReliefName, string>> = { boards: MAPS.boards, faces: MAPS.faces, panels: MAPS.panels };
  if (order.wall && wall) maps.wall = wall;
  for (const thing of order.room.things) {
    if (thing.kind !== "spine" || thing.away) continue;
    const material = thing.style === "cloth" || thing.style === "leather" ? thing.style : "paper";
    maps[material] = MAPS[material];
  }
  return maps;
}

const mapsOf = (asked: Asked, order: LightOrder) => (asked.relief ? mapsFor(order, asked.wall) : {});

/** The light of a compartment, and those of its pictures that are painted into elements, as files. */
export interface Lit extends LitRoom {
  prints: Prints;
}

interface Asked {
  order: () => LightOrder;
  wall: string | null;
  /** Whether the relief of the materials is seen in it. Without it the light falls on smooth wood, and no map is fetched. */
  relief: boolean;
  /** How far from what the reader sees; the lowest comes first. Asked when its turn comes. */
  rank: () => number;
  /** Null when nobody wants it any more. */
  done: (lit: Lit | null) => void;
  wanted: () => boolean;
}

const queue: Asked[] = [];
let working: Asked | null = null;
let worker: Worker | null | undefined;
let count = 0;

/** Reads the pixels of a picture on the page itself. */
async function readHere(address: string): Promise<Relief | null> {
  try {
    const picture = new Image();
    picture.src = address;
    await picture.decode();
    const canvas = document.createElement("canvas");
    canvas.width = picture.naturalWidth;
    canvas.height = picture.naturalHeight;
    const context = canvas.getContext("2d", { willReadFrequently: true });
    if (!context) return null;
    context.drawImage(picture, 0, 0);
    return { width: canvas.width, height: canvas.height, data: context.getImageData(0, 0, canvas.width, canvas.height).data };
  } catch {
    return null;
  }
}

/** Makes a file of a picture on the page itself, where the worker cannot. */
function printHere(picture: LightPicture | null | undefined): Promise<Blob | null> {
  if (!picture) return Promise.resolve(null);
  const canvas = document.createElement("canvas");
  canvas.width = picture.width;
  canvas.height = picture.height;
  canvas.getContext("2d")?.putImageData(new ImageData(picture.data, picture.width, picture.height), 0, 0);
  return new Promise((resolve) => canvas.toBlob(resolve));
}

function finish(lit: LitRoom | null, prints: Prints | null = null): void {
  const asked = working;
  working = null;
  if (asked) {
    if (!lit || !asked.wanted()) asked.done(null);
    else if (prints) asked.done({ ...lit, prints });
    else {
      void Promise.all([Promise.all(lit.books.map((book) => printHere(book?.picture))), printHere(lit.pictures.board), printHere(lit.pictures.front)]).then(([books, board, front]) => asked.done({ ...lit, prints: { books, board, front } }));
    }
  }
  next();
}

function start(): Worker | null {
  try {
    const made = new Worker(new URL("./light.worker.ts", import.meta.url), { type: "module" });
    made.onmessage = ({ data }: MessageEvent<LightAnswer>) => {
      if ("read" in data) {
        void readHere(data.read).then((relief) => made.postMessage({ map: data.read, relief } satisfies LightMap));
        return;
      }
      if (data.id === count) finish(data.lit, data.prints);
    };
    // A worker that does not start, or breaks, leaves the work to the page.
    made.onerror = (event) => {
      event.preventDefault();
      made.terminate();
      worker = null;
      if (working) void work(working).then((lit) => finish(lit));
    };
    return made;
  } catch {
    return null;
  }
}

const here = new Map<string, Promise<Relief | null>>();
const idle = (run: () => void) => (typeof requestIdleCallback === "function" ? requestIdleCallback(run, { timeout: 500 }) : window.setTimeout(run, 30));

/** The work of the worker, done by the page, a face at a time while it has nothing else to do. */
async function work(asked: Asked): Promise<LitRoom | null> {
  const order = asked.order();
  const reliefs: Reliefs = {};
  await Promise.all(
    Object.entries(mapsOf(asked, order)).map(async ([name, address]) => {
      let map = here.get(address);
      if (!map) here.set(address, (map = readHere(address)));
      const relief = await map;
      if (relief) reliefs[name as ReliefName] = relief;
    }),
  );
  if (asked.wall) keepWalls(here, asked.wall);
  const steps = lightSteps(order, reliefs, new RoomSurfaces(order, reliefs));
  return new Promise((resolve) => {
    const step = () => {
      const at = steps.next();
      if (at.done) resolve(at.value);
      else idle(step);
    };
    idle(step);
  });
}

function next(): void {
  if (working) return;
  for (let i = queue.length - 1; i >= 0; i--) if (!queue[i].wanted()) queue.splice(i, 1)[0].done(null);
  if (queue.length === 0) return;
  let first = 0;
  const ranks = queue.map((asked) => asked.rank());
  for (let i = 1; i < ranks.length; i++) if (ranks[i] < ranks[first]) first = i;
  const asked = queue.splice(first, 1)[0];
  working = asked;
  if (worker === undefined) worker = typeof Worker === "undefined" ? null : start();
  if (worker) {
    const order = asked.order();
    worker.postMessage({ id: ++count, order, maps: mapsOf(asked, order) } satisfies LightRequest);
  } else void work(asked).then((lit) => finish(lit));
}

/** Asks for the light of an order. It is worked out when its turn comes, if it is still [wanted] then; otherwise the answer is null. */
export function askForLight(asked: Omit<Asked, "done">): Promise<Lit | null> {
  return new Promise((done) => {
    queue.push({ ...asked, done });
    // What is asked for in one go is sorted before the first of it starts.
    queueMicrotask(next);
  });
}

// ---- the letters of a spine ----

const SERIF = '"Playfair Display", "Iowan Old Style", "Palatino Linotype", Georgia, serif';
const SANS = '"Lato", "Segoe UI", system-ui, -apple-system, "Helvetica Neue", Arial, sans-serif';
let sheet: HTMLCanvasElement | null = null;

/** Draws the words of a spine as they stand on the page, [sharp] points a pixel, and says how much ink is at every point: the relief of its letters is made of it. */
export function lettersOf(thing: Standing, sharp: number): Letters | null {
  const { words, w, h } = thing;
  if (!words) return null;
  const width = Math.max(1, Math.round(w * sharp));
  const height = Math.max(1, Math.round(h * sharp));
  sheet ??= document.createElement("canvas");
  sheet.width = width;
  sheet.height = height;
  const context = sheet.getContext("2d", { willReadFrequently: true });
  if (!context) return null;
  context.clearRect(0, 0, width, height);
  context.fillStyle = "#fff";
  // Turned as the words run: down the spine, their feet to the left.
  const write = (text: string, font: string, across: number, along: number, align: CanvasTextAlign) => {
    context.setTransform(0, sharp, -sharp, 0, across * sharp, along * sharp);
    context.font = font;
    context.textAlign = align;
    context.textBaseline = "alphabetic";
    // A line of vertical text is centred on the middle between its ascent and its descent.
    const { fontBoundingBoxAscent: up, fontBoundingBoxDescent: down } = context.measureText(text);
    context.fillText(text, 0, (up - down) / 2);
  };
  const { title, author } = words;
  const middle = title.top + (h - title.top - title.bottom) / 2;
  const line = title.size * SPINE_TITLE.line;
  title.lines.forEach((text, i) => write(text, `700 ${title.size}px ${SERIF}`, w / 2 + ((title.lines.length - 1) / 2 - i) * line, middle, "center"));
  if (author) write(author.text, `400 ${author.size}px ${SANS}`, w / 2, h - author.bottom, "right");
  const pixels = context.getImageData(0, 0, width, height).data;
  const data = new Uint8Array(width * height);
  for (let i = 0, p = 3; i < data.length; i++, p += 4) data[i] = pixels[p];
  return { width, height, data };
}
