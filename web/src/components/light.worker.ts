// The worker that works out the light of the shelf (lib/lightwork.ts), away from the page. It loads
// the relief of the materials itself, once, when the first light asks for it, and keeps the
// surfaces of the last few compartments, so that the next light in the same one is quick.

import type { LightOrder, LightPicture, LitRoom, Relief, ReliefName, Reliefs } from "../lib/lightwork.ts";
import { RoomSurfaces, keepWalls, lightRoom, surfaceKey } from "../lib/lightwork.ts";

/** What the page asks: the light of a compartment, against these maps. */
export interface LightRequest {
  id: number;
  order: LightOrder;
  maps: Partial<Record<ReliefName, string>>;
}

/** Pixels the page has read for a worker that cannot do it itself. */
export interface LightMap {
  map: string;
  relief: Relief | null;
}

/** The pictures that are painted into elements of the page, as files: a book, the front of its board, all books at once. An element with a picture costs nothing while the page scrolls, a canvas does. */
export interface Prints {
  books: (Blob | null)[];
  board: Blob | null;
  front: Blob | null;
}

/** What the page hears back: the light, or a picture it has to read first. */
export type LightAnswer = { id: number; lit: LitRoom; prints: Prints | null } | { read: string };

const scope = self as unknown as { onmessage: ((event: MessageEvent<LightRequest | LightMap>) => void) | null; postMessage: (message: LightAnswer, transfer?: Transferable[]) => void };

/** The maps, by their address. One that cannot be loaded is null: what it lies on is then flat. */
const maps = new Map<string, Promise<Relief | null>>();
const waiting = new Map<string, (relief: Relief | null) => void>();

async function read(address: string): Promise<Relief | null> {
  if (typeof OffscreenCanvas === "undefined" || typeof createImageBitmap === "undefined") {
    return new Promise((resolve) => {
      waiting.set(address, resolve);
      scope.postMessage({ read: address });
    });
  }
  try {
    const answer = await fetch(address);
    if (!answer.ok) return null;
    // As it was painted: a normal map is no picture, and must not be fitted to a screen.
    const picture = await createImageBitmap(await answer.blob(), { colorSpaceConversion: "none", premultiplyAlpha: "none" });
    const canvas = new OffscreenCanvas(picture.width, picture.height);
    const context = canvas.getContext("2d", { willReadFrequently: true });
    if (!context) return null;
    context.drawImage(picture, 0, 0);
    picture.close();
    return { width: canvas.width, height: canvas.height, data: context.getImageData(0, 0, canvas.width, canvas.height).data };
  } catch {
    return null;
  }
}

function mapAt(address: string): Promise<Relief | null> {
  let map = maps.get(address);
  if (!map) maps.set(address, (map = read(address)));
  return map;
}

/** The surfaces of the compartments that were lit last, the newest last. */
const surfaces = new Map<string, RoomSurfaces>();
const KEEP = 6;

function surfacesOf(order: LightOrder, reliefs: Reliefs, address: string): RoomSurfaces {
  const key = address + surfaceKey(order);
  const kept = surfaces.get(key) ?? new RoomSurfaces(order, reliefs);
  surfaces.delete(key);
  surfaces.set(key, kept);
  for (const old of surfaces.keys()) {
    if (surfaces.size <= KEEP) break;
    surfaces.delete(old);
  }
  return kept;
}

async function print(picture: LightPicture | null | undefined): Promise<Blob | null> {
  if (!picture) return null;
  const canvas = new OffscreenCanvas(picture.width, picture.height);
  canvas.getContext("2d")?.putImageData(new ImageData(picture.data, picture.width, picture.height), 0, 0);
  return canvas.convertToBlob();
}

async function light({ id, order, maps: wanted }: LightRequest): Promise<void> {
  const names = Object.keys(wanted) as ReliefName[];
  const read = await Promise.all(names.map((name) => mapAt(wanted[name]!)));
  if (wanted.wall) keepWalls(maps, wanted.wall);
  const reliefs: Reliefs = {};
  names.forEach((name, i) => {
    if (read[i]) reliefs[name] = read[i];
  });
  const lit = lightRoom(order, reliefs, surfacesOf(order, reliefs, wanted.wall ?? ""));
  const files = typeof OffscreenCanvas !== "undefined" && "convertToBlob" in OffscreenCanvas.prototype;
  const prints = files ? { books: await Promise.all(lit.books.map((book) => print(book?.picture))), board: await print(lit.pictures.board), front: await print(lit.pictures.front) } : null;
  const buffers = [...Object.values(lit.pictures), ...lit.books.flatMap((book) => (book ? [book.picture] : []))].map((picture) => picture.data.buffer);
  scope.postMessage({ id, lit, prints }, buffers);
}

// One after the other, in the order they came.
let last: Promise<void> = Promise.resolve();
scope.onmessage = ({ data }) => {
  if ("map" in data) {
    waiting.get(data.map)?.(data.relief);
    waiting.delete(data.map);
    return;
  }
  last = last.then(() => light(data));
};
