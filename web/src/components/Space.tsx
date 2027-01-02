"use client";

// The bookcase as a space (tools/render/reference/README.md, sections 1 and 8). On a lively shelf
// the wall, the wood and the depth of the books are drawn on one canvas behind the books (scene.ts),
// and all this page has to say while it scrolls is where the eye is: nothing is laid out, nothing
// is worked out again and nothing is drawn by React. The books, their words and the things between
// them are ordinary elements in front of it, and so are the front edges of the boards.
//
// With the lively shelf off, or less movement asked for, on the front page, and in a browser without
// WebGL, the eye stands still: every compartment is seen as if it stood at 0.62 of the visible
// height, and the stylesheet draws it (globals.css, "the bookcase").
//
// The light is worked out by a worker (lighthouse.ts) when the shelf, the wall or a lamp changes.
// Every light then lies on its face as a picture of its own. A light that changes (a flame, a
// string of bulbs, a burst) only changes how strongly its pictures are shown.

import { createContext, useContext, useEffect, useLayoutEffect, useMemo, useRef } from "react";
import type { ReactNode } from "react";
import { confettiFor } from "@/lib/festive";
import type { ShellName, Triple } from "@/lib/light";
import { BURST_DIRECT, EYE_HEIGHT, EYE_TOP, G, SHELLS, glow, lampShare, scaleAt } from "@/lib/light";
import type { Letters, LightOrder, LightPicture, RoomLight } from "@/lib/lightwork";
import type { Pass } from "@/lib/lightwork";
import { SHARP, passesOn } from "@/lib/lightwork";
import { ornamentPicture, ornamentSpec } from "@/lib/ornaments";
import type { Room } from "@/lib/room";
import { FROZEN_HEIGHT, PULLED, WALL_SCALE, frozenEye, liftOf, pulledAfter } from "@/lib/room";
import type { LightGroup } from "@/lib/roomlights";
import { FLICKER_LOOP, FLICKER_MAX, TWINKLE_LEAST, TWINKLE_PERIODS, burstLights, flicker, lightGroups } from "@/lib/roomlights";
import type { WallLook } from "@/lib/walls";
import { channels } from "@/lib/shelf";
import type { Lit } from "./lighthouse";
import { askForLight, lettersOf } from "./lighthouse";
import { useReducedMotion } from "./motion";
import { drawBurst } from "./sparks";
import type { Scene, SceneBurst, SceneLight, SceneRoom, View } from "./scene";

/** What draws the scene. It is fetched for the first shelf that moves: the shelves on the front page stand still and do without. The library sends for it as soon as it is opened (Providers.tsx). */
let Drawn: typeof Scene | null = null;

/** What a shelf stands in: its wall, whether it is New Year's night, whether the bulbs hang, and whether anything moves. */
export interface Setting {
  look: WallLook;
  night: boolean;
  bulbs: boolean;
  moving: boolean;
  /** The visible height the still eye goes by; without it, the window's. */
  height?: number;
}

/** So much light may lie on the shelf, in bytes. What is far from the screen goes first. */
const LIGHT_BUDGET = 18 * 1024 * 1024;
/** Up to here light is worked out before the reader comes to it. */
const AHEAD_BUDGET = 14 * 1024 * 1024;
/** And so much that was taken away is kept: about what a screen full of lamps needs. */
const KEPT_BUDGET = 6 * 1024 * 1024;

/** The light of one group on one compartment, as it lies on its faces. */
export interface Laid {
  group: LightGroup;
  signature: string;
  /** The things it falls on, in one word (Entry.key). */
  things: string;
  elements: HTMLElement[];
  bytes: number;
  lit: Lit | null;
  /** The addresses of its pictures, given back when it goes. */
  addresses: string[];
  /** When it came, on the clock of the document, for fading in. */
  since: number;
  /** Its pictures in the scene, where there is one. */
  scene: SceneLight | null;
  /** The strength its pictures have on average, for what does not follow it. */
  mean: number;
  /** For a burst: how strong it is now. */
  strength: (() => number) | null;
  wanted: boolean;
  /** Pictures that were read beforehand. */
  read?: Partial<Record<"front" | "board", HTMLImageElement>>;
  /** Where its elements go when a burst is out. */
  spare?: Entry["spare"];
  /** The light it takes the place of. It is seen until this one is laid. */
  before?: Laid;
}

/** The bytes of all pictures of a light. */
const bytesOf = (lit: Lit) => [...Object.values(lit.pictures), ...lit.books.flatMap((book) => (book ? [book.picture] : []))].reduce((sum, picture) => sum + picture.data.length, 0);

/** A compartment on the page. */
export interface Entry {
  element: HTMLElement;
  /** What stands in it, lifted as far as it is seen above the edge of the board. */
  stand: HTMLElement;
  room: Room;
  /** The room in one word: another word, another room. */
  key: string;
  /** The number its confetti is thrown by. */
  seed: number;
  /** Whether something in it moves by itself: steam, a cat, a cursor, sand. */
  lives: boolean;
  /** Where flames stand in it, in its own pixels. */
  flames: { x: number; y: number }[];
  /** The room whose letters have been drawn already. */
  lettered: string;
  /** What it is in the scene, where there is one, and for which room and look that was built. */
  made: { room: SceneRoom; of: string } | null;
  /** Its opening, from the upper left corner of the shelf area, in its own pixels; and how large those are on the screen. */
  left: number;
  top: number;
  scale: number;
  /** Which piece of the wall is behind its corner. */
  wall: { x: number; y: number };
  near: boolean;
  /** Its light was asked for before the reader came near it. */
  ahead: boolean;
  /** Light that has been worked out for it and is laid when there is time. */
  later: (() => void)[];
  /** What the light of a burst was laid into, for the next one: an element that is there already costs much less than a new one. */
  spare: Record<"front" | "board", HTMLElement[]>;
  /** How far its things are lifted, as last written. */
  lift: number;
  laid: Map<string, Laid>;
}

/** A book on its way out of its row or back into it: from how high to how high, and since when, on the clock of the document. */
interface Pull {
  from: number;
  to: number;
  since: number;
}
const NOBODY: ReadonlyMap<number, number> = new Map();

const round = (v: number, step: number) => Math.round(v / step) * step;

/** Shows [element] from nothing to [strength] over 200 milliseconds, or at once where nothing moves. */
function appear(element: HTMLElement, strength: number, moving: boolean, then?: () => void): void {
  if (strength !== 1) element.style.opacity = String(strength);
  if (!moving || typeof element.animate !== "function") return then?.();
  const rising = element.animate([{ opacity: 0 }, { opacity: strength }], { duration: 200, easing: "ease-out" });
  if (then) rising.finished.then(then, () => undefined);
}

/**
 * Makes [element] cheap to move. Blink works out the layers of the whole page again when an element
 * moves, unless a transform of it is being animated: then it only moves its layer. So it gets an
 * animation that does nothing and stands still. Other browsers do not mind.
 */
function loosen(element: HTMLElement): void {
  if (element.dataset.moves !== undefined || typeof element.animate !== "function") return;
  element.dataset.moves = "";
  const none = element.animate([{ transform: "none" }, { transform: "none" }], { duration: 1e9, composite: "add" });
  none.pause();
  none.currentTime = 1;
}

/** Lets the opacity of [element] follow [frames], for ever. Everything that follows the same frames is in step, whenever it began. */
export function follow(element: HTMLElement, frames: Keyframe[], seconds: number): void {
  if (typeof element.animate !== "function") return;
  const running = element.animate(frames, { duration: seconds * 1000, iterations: Infinity });
  running.startTime = 0;
}

const flames = new Map<number, Keyframe[]>();
/** The flicker of a flame, told in twelve steps a second. */
export function flameFrames(seed: number): Keyframe[] {
  let frames = flames.get(seed);
  if (!frames) {
    const steps = Math.round(FLICKER_LOOP * 12);
    flames.set(seed, (frames = Array.from({ length: steps + 1 }, (_, i) => ({ opacity: Math.round((flicker((i / steps) * FLICKER_LOOP, seed) / FLICKER_MAX) * 1000) / 1000 }))));
  }
  return frames;
}

export const twinkleFrames: Keyframe[] = [
  { opacity: 1, easing: "ease-in-out" },
  { opacity: TWINKLE_LEAST, easing: "ease-in-out" },
  { opacity: 1 },
];

const letters = new Map<string, Letters | null>();
/** The letters of the spines of a room, kept while the visit lasts: drawing words is slow. */
function lettersIn(room: Room): (Letters | null)[] {
  return room.things.map((thing) => {
    if (thing.kind !== "spine" || thing.away || !thing.words) return null;
    const key = JSON.stringify([thing.words, thing.w, thing.h]);
    if (!letters.has(key)) letters.set(key, lettersOf(thing, SHARP.front));
    return letters.get(key) ?? null;
  });
}

const percent = (v: number) => `${Math.round(v * 1e5) / 1e3}%`;

/** Lays an element on the part of a face that a picture covers. */
function place<T extends HTMLElement>(element: T, picture: Pick<LightPicture, "x" | "y" | "w" | "h">): T {
  element.className = "light";
  Object.assign(element.style, { left: percent(picture.x), top: percent(picture.y), width: percent(picture.w), height: percent(picture.h) });
  return element;
}

/** Puts a picture on a canvas of its own. */
function canvasOf(picture: LightPicture): HTMLCanvasElement {
  const canvas = place(document.createElement("canvas"), picture);
  canvas.width = picture.width;
  canvas.height = picture.height;
  canvas.getContext("2d")?.putImageData(new ImageData(picture.data, picture.width, picture.height), 0, 0);
  return canvas;
}

/** Puts a picture into an element that is painted with what it lies on: a new one, or [print], which was used before. */
function printOf(picture: LightPicture, address: string, print: HTMLElement = document.createElement("span")): HTMLElement {
  place(print, picture);
  print.style.backgroundImage = `url("${address}")`;
  return print;
}

/** The light on an ornament: its pictures lit from the sides the lamps stand on, each in its colour, added to each other, and to the ornament. */
function glowOf(kind: string, passes: Pass[]): HTMLElement | null {
  const spec = ornamentSpec(kind);
  const glow = document.createElement("span");
  glow.className = "glow";
  for (const { pass, colour } of passes) {
    if (!spec || (pass === "self" && !spec.self)) continue;
    const picture = `url("${ornamentPicture(kind, pass)}")`;
    const side = document.createElement("span");
    side.style.backgroundImage = picture;
    side.style.backgroundColor = `rgb(${colour.map((c) => Math.round(c * 255)).join(", ")})`;
    side.style.maskImage = picture;
    glow.append(side);
  }
  return glow.childElementCount > 0 ? glow : null;
}

/** So many books next to a flame flicker with it, and only where it is this strong: on the others it is not seen. */
const FLICKERING = 2;
const FLICKERS_FROM = 0.2;

/** The light a picture stands for, and the other way round: two lights add up as light, not as pictures. */
const lightOf = (v: number) => (1 / (1 - Math.min(0.99, v / 255)) - 1) / G;
const shownAs = (l: number) => Math.round(255 * Math.min(0.74, 1 - 1 / (1 + G * l)));

/**
 * How much higher the canvas of the scene is than what is seen, as a part of that: the browser
 * scrolls ahead of the page. Most of it lies where the reader is going.
 */
const SPARE = 0.8;
const AHEAD = 0.8;
/** The sharpest the scene is drawn, in points a pixel. */
const SHARPEST = 2;
/** How sharp the scene is drawn. The tests draw it coarse where they measure what else the page does: they have no graphics chip. */
const sharpness = (): number => (window as { __sceneSharpness?: number }).__sceneSharpness ?? Math.min(SHARPEST, window.devicePixelRatio || 1);
/** A flame is drawn so often a second when nothing else moves. */
const FLAME_RATE = 12;

export class Space {
  readonly rooms = new Map<HTMLElement, Entry>();
  setting: Setting;
  /** The bursts that are seen now (Fireworks.tsx). */
  bursts: SceneBurst[] = [];
  /** Bursts that stand still, where nothing is to move: they are lights like the lamps. In the pixels of the shelf area. */
  stills: { shell: ShellName; t: number; x: number; y: number; seed: number }[] = [];
  /** Whether a burst is moving: then every frame is drawn. */
  busy = false;
  /** Called with every frame before it is drawn: the fireworks go by it. */
  onFrame: ((now: number) => void) | null = null;
  /** Called when the compartments were measured anew. */
  onPlaced: (() => void) | null = null;
  /** Called when the scene has come or gone. */
  readonly onLive = new Set<() => void>();
  /** The last step for a slow device: no glints any more. */
  glints = true;
  private wall: HTMLElement | null = null;
  private scene: Scene | null = null;
  /** No WebGL here, or it was taken away: the stylesheet's bookcase stays. */
  private flat = false;
  private frame = 0;
  private timer = 0;
  private preparing = 0;
  private measured = false;
  private listening = false;
  /** How far the page was scrolled, and where on it the shelf area begins. */
  private scrolled = 0;
  /** What was moving by itself before the page began to scroll, and stands still until it stops. */
  private held: { animation: Animation; inStep: boolean }[] | null = null;
  /** When it last was. */
  private moved = -Infinity;
  private begins = 0;
  /** The shelf area, and what is seen of it, in pixels of the page from the top of the area. */
  private area = { width: 0, height: 0 };
  private seen = { from: 0, to: 0, high: 0 };
  /** Where the canvas begins, where the reader was a frame ago, and when the depth of the books began to show. */
  private from = NaN;
  private before = 0;
  private risen = 0;
  private crown = 0;
  private middle = 0;
  private size = 1;
  private across = 1;
  /** The eye that stands still, for the first compartment. */
  private still = 0;
  private columns: Entry[][] = [];
  /** The books that are pulled out of their row, by their place in the compartment, and what stood in it then. */
  private readonly pulls = new WeakMap<HTMLElement, { things: string; books: Map<number, Pull> }>();
  /** Those of them that set out since the last frame. */
  private readonly setOut: Pull[] = [];
  private readonly arrivals: (() => void)[] = [];
  /** The light that was taken away last, by its signature: who goes back to the wall of before, or closes the panel beside the shelf, has it at once. */
  private readonly kept = new Map<string, Lit>();
  /** Where the compartments are, in one word, now and when it was last told. */
  private placing = "";
  private placed = "";

  constructor(setting: Setting) {
    this.setting = setting;
  }

  /** Whether the scene is there and the eye follows the reader. */
  get live(): boolean {
    return this.setting.moving && !this.flat && this.scene?.ready === true;
  }

  // ---- what there is ----

  hang(wall: HTMLElement | null): void {
    if (this.wall && !wall) this.close();
    this.wall = wall;
    this.dress();
    this.changed();
  }

  /** A compartment that came, or that has other things in it now. */
  add(element: HTMLElement, room: Room, key: string, seed: number): () => void {
    const stand = element.querySelector<HTMLElement>(".stand");
    if (!stand) return () => undefined;
    const known = this.rooms.get(element);
    const flames = room.things.flatMap((thing) => {
      const at = thing.ornament === "CANDLE" ? ornamentSpec("CANDLE")?.light : undefined;
      return at ? [{ x: thing.x + at[0], y: room.high - thing.h + at[1] }] : [];
    });
    const lives = room.things.some((thing) => ["MUG", "CAT", "COMPUTER", "HOURGLASS"].includes(thing.ornament ?? ""));
    if (known) {
      Object.assign(known, { room, key, flames, lives });
      element.classList.toggle("room-near", lives && known.near);
    } else this.rooms.set(element, { element, stand, room, key, lives, flames, seed, lettered: "", made: null, left: 0, top: 0, scale: 1, wall: { x: 0, y: 0 }, near: false, ahead: false, later: [], spare: { front: [], board: [] }, lift: NaN, laid: new Map() });
    this.changed();
    return () => {
      const entry = this.rooms.get(element);
      if (!entry) return;
      this.dark(entry);
      if (entry.made) this.scene?.drop(entry.made.room);
      this.rooms.delete(element);
      this.changed();
    };
  }

  /**
   * Says which books of a compartment are pulled out of their row now, by their places in it, and
   * which [things] stand there. The stylesheet moves the fronts, the light on them goes along, and
   * the depth behind them follows in the scene in the same time. Nothing else is touched: no light
   * is worked out for it.
   */
  pull(element: HTMLElement, out: ReadonlySet<number>, things: string): void {
    const before = this.pulls.get(element);
    // With other things in the compartment its books are where they are to be, and so without the scene.
    const known = before?.things === things && this.live ? before.books : null;
    const books = new Map<number, Pull>();
    for (const book of new Set([...out, ...(known?.keys() ?? [])])) {
      const to = out.has(book) ? PULLED : 0;
      const now = known?.get(book);
      if (now?.to === to || !known) {
        books.set(book, now ?? { from: to, to, since: 0 });
        continue;
      }
      const pull = { from: now ? this.reached(now) : 0, to, since: this.clock };
      books.set(book, pull);
      this.setOut.push(pull);
    }
    this.pulls.set(element, { things, books });
    if (books.size === 0 && !before?.books.size) return;
    // The tops and the sides of the stylesheet's bookcase may be new elements now, without their light.
    const entry = this.rooms.get(element);
    if (entry) this.shadeBooks(entry);
    this.schedule();
  }

  private reached({ from, to, since }: Pull): number {
    return pulledAfter(from, to, this.clock - since);
  }

  /** How far the books of a compartment are pulled out at this moment, and whether one of them is still on its way. */
  private pulled(element: HTMLElement): { up: ReadonlyMap<number, number>; moving: boolean } {
    const books = this.pulls.get(element)?.books;
    if (!books) return { up: NOBODY, moving: false };
    const up = new Map<number, number>();
    let moving = false;
    for (const [book, pull] of books) {
      const high = this.reached(pull);
      if (high !== pull.to) moving = true;
      if (high > 0) up.set(book, high);
      // Back in its row, and at rest.
      else if (pull.to === 0) books.delete(book);
    }
    return { up, moving };
  }

  set(setting: Setting): void {
    const other = setting.moving !== this.setting.moving;
    this.setting = setting;
    // What stands still and what moves are lit in other ways: all light is laid anew.
    if (other) {
      for (const entry of this.rooms.values()) this.dark(entry);
      if (!setting.moving) this.close();
    }
    this.dress();
    this.changed();
  }

  /** Puts the canvas of the scene on the wall, and tells it how the room looks. */
  private dress(): void {
    const { wall, setting } = this;
    if (!wall || !setting.moving || this.flat || !this.listening) return;
    if (!this.scene) {
      if (!Drawn) {
        void import("./scene").then(
          (module) => {
            Drawn = module.Scene;
            this.dress();
            this.changed();
          },
          // It was lost on the way. The stylesheet's bookcase stays.
          () => {
            this.flat = true;
            this.changed();
          },
        );
        return;
      }
      const canvas = document.createElement("canvas");
      canvas.className = "scene";
      canvas.setAttribute("aria-hidden", "true");
      // Phones take a context away while the page is in the background. The stylesheet's bookcase
      // takes over at once, and when the browser gives the context back a new scene is made.
      canvas.addEventListener("webglcontextlost", (event) => {
        // Its own end is no loss.
        if (this.scene?.canvas !== canvas) return;
        event.preventDefault();
        this.flat = true;
        this.close(true);
        this.changed();
      });
      canvas.addEventListener("webglcontextrestored", () => {
        canvas.remove();
        this.flat = false;
        this.dress();
        this.changed();
      });
      this.scene = Drawn.make(canvas);
      if (!this.scene) {
        this.flat = true;
        return;
      }
      wall.append(canvas);
    }
    const { scene } = this;
    const style = getComputedStyle(wall);
    const value = (name: string) => style.getPropertyValue(name).trim();
    const timber = value("--timber");
    void scene
      .dress({
        wall: setting.look.picture,
        tile: setting.look.tile,
        open: setting.look.open,
        dark: setting.look.dark,
        night: setting.night,
        timber: timber.startsWith("#") ? (channels(timber).map((c) => c / 255) as Triple) : [1, 0.78, 0.53],
        dim: Number(value(setting.night ? "--dim-night" : "--dim")) || 0,
      })
      .then(
        () => {
          if (this.scene !== scene || !scene.ready) return;
          if (!this.risen) this.risen = performance.now();
          wall.closest<HTMLElement>(".space")?.toggleAttribute("data-live", true);
          this.onLive.forEach((tell) => tell());
          this.changed();
        },
        // Its pictures did not come. The stylesheet's bookcase stays.
        () => {
          this.flat = true;
          this.close();
          this.changed();
        },
      );
  }

  /** Takes the scene away, and all light in it. One whose context was [lost] is left on the page, unseen: only so does the browser say when it is given back. */
  private close(lost = false): void {
    const { scene } = this;
    if (!scene) return;
    this.scene = null;
    this.from = NaN;
    this.risen = 0;
    this.wall?.closest<HTMLElement>(".space")?.removeAttribute("data-live");
    for (const entry of this.rooms.values()) {
      this.dark(entry);
      entry.made = null;
      entry.lift = NaN;
      entry.stand.style.transform = "";
    }
    this.onLive.forEach((tell) => tell());
    if (lost) scene.canvas.hidden = true;
    else {
      scene.canvas.remove();
      scene.end();
    }
  }

  /** Something may have moved: everything is measured again, before the next frame. */
  readonly changed = (): void => {
    this.measured = false;
    this.schedule();
  };

  readonly schedule = (): void => {
    if (this.frame === 0 && this.listening) this.frame = requestAnimationFrame(this.paint);
  };

  listen(): () => void {
    this.listening = true;
    // Where the page stands is read here, before anything of this frame has changed: later the
    // browser would have to work out the styles of the page a second time for it.
    // Where the eye stands still nothing is drawn anew, but the compartments the reader comes to need
    // their light there as well.
    const scrolled = () => {
      this.scrolled = window.scrollY;
      this.moved = performance.now();
      if (this.setting.moving) this.hold();
      // A change that nothing announced (a picture that arrived above the bookcase, say) moves the
      // compartments: one of them tells, and then all are measured again.
      const some = this.rooms.values().next().value;
      if (some && this.measured && Math.abs((some.element.getBoundingClientRect().top + this.scrolled - this.begins) / some.scale - some.top) > 0.6) this.measured = false;
      this.schedule();
    };
    // The theme is written on the root of the page (theme.tsx).
    const themed = new MutationObserver(() => {
      this.dress();
      this.changed();
    });
    themed.observe(document.documentElement, { attributes: true, attributeFilter: ["style"] });
    window.addEventListener("scroll", scrolled, { passive: true });
    window.addEventListener("resize", this.changed);
    document.addEventListener("visibilitychange", this.changed);
    const resized = new ResizeObserver(this.changed);
    resized.observe(document.body);
    this.dress();
    this.changed();
    return () => {
      this.listening = false;
      themed.disconnect();
      window.removeEventListener("scroll", scrolled);
      window.removeEventListener("resize", this.changed);
      document.removeEventListener("visibilitychange", this.changed);
      resized.disconnect();
      if (this.frame !== 0) cancelAnimationFrame(this.frame);
      window.clearTimeout(this.timer);
      this.frame = 0;
      this.timer = 0;
      for (const entry of this.rooms.values()) this.dark(entry);
      this.close();
    };
  }

  // ---- where it is ----

  private measure(area: DOMRect | undefined): void {
    const { setting, wall } = this;
    this.measured = true;
    const across = wall && area ? area.width / (wall.offsetWidth || 1) : 1;
    const rooms = [...this.rooms.values()];
    const boxes = rooms.map((entry) => entry.element.getBoundingClientRect());
    rooms.forEach((entry, i) => {
      const box = boxes[i];
      entry.scale = box.width / entry.room.wide || 1;
      entry.left = (box.left - (area?.left ?? 0)) / entry.scale;
      entry.top = (box.top - (area?.top ?? 0)) / entry.scale;
    });
    const first = rooms.find((entry) => entry.room.number === 0);
    this.size = first?.scale ?? across;
    this.across = across;
    this.seen.high = window.innerHeight / this.size;
    this.area = { width: (area?.width ?? window.innerWidth) / this.size, height: (area?.height ?? 0) / this.size };
    const below = this.stillBelow;
    const root = wall?.closest<HTMLElement>(".space");
    root?.style.setProperty("--below", `${Math.round(below * 10) / 10}px`);
    root?.style.setProperty("--lift", `${round(liftOf(below), 1 / (window.devicePixelRatio || 1))}px`);
    // The wall begins at the left edge of the shelf area and at the lower edge of the crown; behind
    // every compartment is the piece of it that is seen there.
    this.crown = first ? first.top : 0;
    this.middle = first ? first.left + first.room.eye : this.area.width / 2;
    this.still = first ? first.top + first.room.high - below : 0;
    const follows = setting.moving && !this.flat;
    for (const entry of rooms) {
      const own = follows ? 0 : ((entry.top + entry.room.high - below - this.still) * (1 - WALL_SCALE)) / WALL_SCALE;
      const x = Math.round(entry.left * 100) / 100;
      const y = Math.round((entry.top - this.crown + own) * 100) / 100;
      entry.wall = { x, y };
      entry.element.style.setProperty("--wall-x", `${-x}px`);
      entry.element.style.setProperty("--wall-y", `${-y}px`);
    }
    this.placeWall(area);
    // The compartments of every bookcase from the top, for finding those near the screen.
    const cases = new Map<Element | null, Entry[]>();
    for (const entry of rooms) {
      const one = entry.element.closest(".case");
      const column = cases.get(one);
      if (column) column.push(entry);
      else cases.set(one, [entry]);
    }
    this.placing = rooms.map((entry) => `${Math.round(entry.left)} ${Math.round(entry.top)} ${entry.key}`).join();
    this.columns = [...cases.values()].map((column) => column.sort((a, b) => a.room.number - b.room.number));
  }

  /** How far below the eye that stands still a floor is. */
  private get stillBelow(): number {
    return frozenEye(this.setting.height ?? this.seen.high - EYE_TOP);
  }

  /** The stylesheet's wall, seen by the eye that stands still. */
  private placeWall(area: DOMRect | undefined): void {
    const picture = this.wall?.querySelector<HTMLElement>(".shelf-wall-picture");
    if (!picture || !area) return;
    const scale = (WALL_SCALE * this.size) / this.across;
    const tile = this.setting.look.tile;
    picture.style.width = `${Math.ceil(area.width / this.across / scale + 2 * tile)}px`;
    picture.style.height = `${Math.ceil(area.height / this.across / scale + 2 * tile)}px`;
    const back = (v: number) => v - Math.ceil(v / (tile * scale)) * tile * scale;
    const x = back((this.middle * (1 - WALL_SCALE) * this.size) / this.across);
    const y = back(((this.still * (1 - WALL_SCALE) + this.crown * WALL_SCALE) * this.size) / this.across);
    picture.style.transform = `translate(${Math.round(x * 100) / 100}px, ${Math.round(y * 100) / 100}px) scale(${scale})`;
  }

  private readonly paint = (now: number): void => {
    this.frame = 0;
    // Nothing is drawn while another tab is in front.
    if (!this.listening || document.hidden) return;
    const again = !this.measured;
    if (again) {
      const area = this.wall?.getBoundingClientRect();
      this.scrolled = window.scrollY;
      this.begins = (area?.top ?? 0) + this.scrolled;
      this.measure(area);
    }
    this.seen.from = (this.scrolled - this.begins) / this.size;
    this.seen.to = this.seen.from + this.seen.high;
    const came = this.near();
    if (again && this.placed !== this.placing) {
      this.placed = this.placing;
      this.onPlaced?.();
    }
    this.onFrame?.(now);
    if (again) this.light([...this.rooms.values()].filter((entry) => entry.near));
    else if (came.length > 0) this.light(came);
    this.arrivals.shift()?.();
    this.draw(now);
    if (this.arrivals.length > 0) this.schedule();
    if (again) this.rest();
  };

  /** Draws the scene as it is seen now, and lifts the things in front of it. */
  private draw(now: number): void {
    const { scene, seen, area } = this;
    if (!this.live || !scene) return;
    const eye = this.eyeY;
    // The canvas is as wide as the shelf area and higher than what is seen of it. It stays where it
    // is on the page until the reader comes near its end.
    const { canvas } = scene;
    const spare = Math.round(seen.high * SPARE);
    const high = Math.ceil(seen.high) + spare;
    const sharp = sharpness();
    const [width, height] = [Math.round(area.width * sharp), Math.round(high * sharp)];
    if (canvas.width !== width || canvas.height !== height) {
      canvas.width = width;
      canvas.height = height;
      canvas.style.width = `${width / sharp}px`;
      canvas.style.height = `${height / sharp}px`;
      this.from = NaN;
    }
    const down = seen.from - this.before;
    this.before = seen.from;
    const end = spare * 0.12;
    if (Number.isNaN(this.from) || (down < 0 && seen.from < this.from + end) || (down > 0 && seen.to > this.from + high - end) || seen.from < this.from || seen.to > this.from + high) {
      const above = down > 0 ? 1 - AHEAD : down < 0 ? AHEAD : 0.5;
      this.from = Math.round(seen.from - spare * above);
      loosen(canvas);
      canvas.style.transform = `translateY(${this.from}px)`;
    }
    const view: View = { x: 0, y: this.from, width: width / sharp, height: height / sharp, eyeX: this.middle, eyeY: eye, crown: this.crown };
    const clock = this.clock;
    // The stylesheet moves the front of a book from this frame on. So it is with the depth behind it.
    for (const pull of this.setOut.splice(0)) pull.since = clock;
    let flames = false;
    let fades = false;
    const rooms: Parameters<Scene["draw"]>[1] = [];
    for (const entry of this.rooms.values()) {
      if (entry.top > this.from + high || entry.top + entry.room.high < this.from) continue;
      this.raise(entry, round(liftOf(entry.top + entry.room.high - eye), 1 / (window.devicePixelRatio || 1)));
      const made = this.build(entry);
      const lights: SceneLight[] = [];
      for (const laid of entry.laid.values()) {
        if (!laid.scene) continue;
        lights.push(laid.scene);
        if (clock - laid.since < 200) fades = true;
      }
      const { up, moving } = this.pulled(entry.element);
      if (moving) fades = true;
      rooms.push({ made, left: entry.left, top: entry.top, wall: entry.wall, lift: entry.lift, up, lights, flames: entry.flames });
      if (entry.flames.length > 0 && entry.top < seen.to && entry.top + entry.room.high > seen.from) flames = true;
    }
    // The books come to their places first, and their depth with them.
    const rise = Math.max(0, Math.min(1, (now - this.risen - 400) / 300));
    const depth = scaleAt(BURST_DIRECT.z);
    const stills = this.stills.map(({ shell, t, x, y, seed }): SceneBurst => ({ shell, seed, t, ...this.project(x, y, depth), still: true, half: false }));
    scene.draw(view, rooms, stills.length > 0 ? [...this.bursts, ...stills] : this.bursts, rise, clock / 1000);
    if (this.busy || fades || rise < 1 || scene.turning) this.schedule();
    else if (flames && this.timer === 0) {
      this.timer = window.setTimeout(() => {
        this.timer = 0;
        this.schedule();
      }, 1000 / FLAME_RATE);
    }
  }

  /** Where the eye is now, from the top of the shelf area. */
  private get eyeY(): number {
    return this.seen.from + EYE_TOP + EYE_HEIGHT * (this.seen.high - EYE_TOP);
  }

  private get clock(): number {
    return Number(document.timeline?.currentTime ?? performance.now());
  }

  /** The compartment as the scene has it, built when it first comes near, and again when something else stands in it. */
  private build(entry: Entry): SceneRoom {
    const of = this.shapeOf(entry);
    if (entry.made?.of !== of) {
      if (entry.made) this.scene!.drop(entry.made.room);
      entry.made = { room: this.scene!.build(entry.room, this.setting.night ? this.confetti(entry) : []), of };
    }
    return entry.made.room;
  }

  private shapeOf(entry: Entry): string {
    return this.setting.night ? `night ${entry.key}` : entry.key;
  }

  private confetti(entry: Entry): { x: number; deep: number; colour: string; strip: boolean; angle: number }[] {
    const style = getComputedStyle(entry.element);
    const colours = ["gold", "rose", "teal", "silver"].map((name) => style.getPropertyValue(`--firework-${name}`).trim());
    const { wide } = entry.room;
    return confettiFor(wide, entry.seed).map((piece) => ({ x: piece.at * wide, deep: piece.deep, colour: colours[piece.colour] ?? "#ffffff", strip: piece.kind === "strip", angle: piece.angle }));
  }

  /** Lifts what stands in a compartment, by whole points of the screen, so that the words on the spines stay sharp. */
  private raise(entry: Entry, lift: number): void {
    if (lift === entry.lift) return;
    entry.lift = lift;
    const transform = `translateY(${-lift}px)`;
    loosen(entry.stand);
    entry.stand.style.transform = transform;
    for (const child of entry.element.children) {
      if (!child.classList.contains("lifted")) continue;
      loosen(child as HTMLElement);
      (child as HTMLElement).style.transform = transform;
    }
  }

  /** The compartments on the screen, and one above and below. Says which have come. */
  private near(): Entry[] {
    const came: Entry[] = [];
    for (const column of this.columns) {
      for (let i = 0; i < column.length; i++) {
        const entry = column[i];
        const near = this.isSeen(entry) || this.isSeen(column[i - 1]) || this.isSeen(column[i + 1]);
        if (near === entry.near) continue;
        entry.near = near;
        // What lives in it only does near the screen (globals.css, "movement"), and not while the page moves.
        if (entry.lives && this.held === null) entry.element.classList.toggle("room-near", near);
        this.stir(entry);
        if (!near) continue;
        came.push(entry);
        for (const lay of entry.later.splice(0)) this.arrive(lay);
      }
    }
    return came;
  }

  /**
   * While the page moves nothing else on the shelf does: dust and snow, the flicker and the cursor of
   * the computer take time in every frame, and nobody sees them then. They go on when it stands still.
   */
  private hold(): void {
    if (this.held !== null) return;
    const inside = this.wall?.closest(".space");
    if (!inside || typeof document.getAnimations !== "function") return;
    this.held = document.getAnimations().flatMap((animation) => {
      const target = (animation.effect as KeyframeEffect | null)?.target;
      if (animation.playState !== "running" || animation.effect?.getTiming().iterations !== Infinity || !target || !inside.contains(target)) return [];
      return [{ animation, inStep: animation.startTime === 0 }];
    });
    for (const { animation } of this.held) animation.pause();
    const release = () => {
      const rest = this.moved + 200 - performance.now();
      if (rest > 0) {
        window.setTimeout(release, rest);
        return;
      }
      const held = this.held ?? [];
      this.held = null;
      for (const { animation, inStep } of held) {
        if (animation.playState !== "paused") continue;
        // What goes by the clock of the page is in step again.
        if (inStep) animation.startTime = 0;
        else animation.play();
      }
      for (const entry of this.rooms.values()) {
        this.stir(entry);
        if (entry.lives) entry.element.classList.toggle("room-near", entry.near);
      }
    };
    window.setTimeout(release, 200);
  }

  /** Lets the light of a compartment flicker and twinkle near the screen, and stand still elsewhere: even what nobody sees takes time in every frame. */
  private stir(entry: Entry): void {
    for (const laid of entry.laid.values()) {
      if (laid.group.change !== "flame" && laid.group.change !== "twinkle") continue;
      for (const element of laid.elements) {
        for (const animation of element.getAnimations()) {
          if (animation.effect?.getTiming().iterations !== Infinity) continue;
          // All of them began at the same moment, so they are in step again.
          if (entry.near && this.held === null) animation.startTime = 0;
          else animation.pause();
        }
      }
    }
  }

  /** What is seen of the shelf area, from its top, and the area itself, in the pixels of the shelf. */
  get visible(): { from: number; to: number; width: number; crown: number } {
    return { from: this.seen.from, to: this.seen.to, width: this.area.width, crown: this.crown };
  }

  /** Where something at depth z behind [x, y] of the shelf area is seen now. */
  project(x: number, y: number, scale: number): { x: number; y: number } {
    return { x: this.middle + (x - this.middle) * scale, y: this.eyeY + (y - this.eyeY) * scale };
  }

  /** The eye of a compartment that stands still, in its own pixels. */
  stillEye(entry: Entry): { x: number; y: number } {
    return { x: entry.room.eye, y: entry.room.high - this.stillBelow };
  }

  /** How far a compartment is from the middle of what the reader sees. */
  distance(entry: Entry): number {
    return Math.abs(entry.top + entry.room.high / 2 - (this.seen.from + this.seen.to) / 2);
  }

  get daylight(): boolean {
    return lampShare(this.setting.look.dark, this.setting.night) < 1;
  }

  // ---- its light ----

  private order(entry: Entry, { lights, ceiling, change }: LightGroup, sharp: number): LightOrder {
    const { room, wall } = entry;
    const { look, moving } = this.setting;
    return {
      room,
      wall: look.open ? null : { ...wall, tile: look.tile },
      lights,
      ceiling,
      faces: { ceiling: (moving && !this.flat) || room.high > this.stillBelow, left: room.eye > 0, right: room.eye < room.wide },
      letters: sharp < 1 ? room.things.map(() => null) : lettersIn(room),
      glints: this.glints,
      sharp,
      joined: change === "burst",
    };
  }

  private groupsOf(entry: Entry): LightGroup[] {
    const { look, night, bulbs, moving } = this.setting;
    return lightGroups(entry.room, { share: lampShare(look.dark, night), moving, bulbs, more: this.stillLights(entry) });
  }

  /** Has the light of these compartments worked out, where it is not the light they have. */
  private light(entries: Entry[]): void {
    // Until the scene is there nothing is lit: its light would have to be laid twice.
    if (this.setting.moving && !this.flat && !this.live) return;
    const { look, moving } = this.setting;
    for (const entry of entries) {
      const groups = this.groupsOf(entry);
      this.sparks(entry);
      for (const [key, laid] of entry.laid) {
        if (laid.group.change === "burst" || groups.some((group) => group.key === key)) continue;
        this.lift(laid);
        entry.laid.delete(key);
        this.shadeBooks(entry);
      }
      for (const group of groups) {
        const signature = JSON.stringify([group.lights, entry.key, entry.wall, look.id, moving, this.glints]);
        const before = entry.laid.get(group.key);
        if (before?.signature === signature) continue;
        void this.ask(entry, group, signature, 1, before).then((laid) => {
          const lay = () => void this.show(entry, laid!);
          if (laid && entry.near) this.arrive(lay);
          else if (laid) {
            entry.later.push(lay);
            this.rest();
          }
          this.save();
        });
      }
    }
    this.save();
  }

  /**
   * Gets the compartments ready that the reader has not come to yet, one after the other while the
   * page has nothing else to do and stands still: their shapes, the letters of their spines, and
   * their light, as long as there is room for it. Nothing of it is seen.
   */
  private readonly prepare = (): void => {
    this.preparing = 0;
    if (!this.live || !this.listening) return;
    if (performance.now() - this.moved < 300) return this.rest(300);
    const nearest = (wanted: (entry: Entry) => boolean) => {
      let next: Entry | null = null;
      for (const entry of this.rooms.values()) if (wanted(entry) && (!next || this.distance(entry) < this.distance(next))) next = entry;
      return next;
    };
    const plain = nearest((entry) => entry.made?.of !== this.shapeOf(entry) || entry.lettered !== entry.key);
    if (plain) {
      if (plain.made?.of !== this.shapeOf(plain)) this.build(plain);
      else {
        lettersIn(plain.room);
        loosen(plain.stand);
        plain.lettered = plain.key;
      }
      return this.rest();
    }
    const lit = nearest((entry) => entry.later.length > 0);
    if (lit) {
      lit.later.shift()!();
      return this.rest();
    }
    if (this.bytes > AHEAD_BUDGET) return;
    const dark = nearest((entry) => !entry.near && !entry.ahead && entry.laid.size === 0 && this.groupsOf(entry).length > 0);
    if (!dark) return;
    dark.ahead = true;
    this.light([dark]);
  };

  private rest(wait = 0): void {
    if (this.preparing !== 0) return;
    this.preparing = wait === 0 && typeof requestIdleCallback === "function" ? requestIdleCallback(this.prepare) : window.setTimeout(this.prepare, Math.max(60, wait));
  }

  /** Lays what has been worked out, one compartment a frame: many at once would hold up the scrolling. */
  arrive(lay: () => void): void {
    this.arrivals.push(lay);
    this.schedule();
  }

  /** Whether a compartment is on the screen, not only near it. */
  isSeen(entry: Entry | undefined): boolean {
    return entry !== undefined && entry.top + entry.room.high + 16 > this.seen.from && entry.top < this.seen.to;
  }

  /** What the bursts that stand still do to a compartment: only those in its own bookcase, as its sides are solid. */
  private stillLights(entry: Entry): RoomLight[] {
    return this.stills.flatMap(({ shell, t, x, y }) => {
      if (x < entry.left || x > entry.left + entry.room.wide) return [];
      return burstLights(entry.room, { shell, x: x - entry.left, y: y - entry.top }, glow(SHELLS[shell], t)) ?? [];
    });
  }

  /** The bursts that stand still as they are seen in a compartment, on the canvases of the stylesheet's bookcase. */
  private sparks(entry: Entry): void {
    const shown = this.live ? [] : this.stills.filter(({ x, y }) => x >= entry.left && x <= entry.left + entry.room.wide && y > entry.top - 300 && y < entry.top + entry.room.high + 200);
    const { room, element } = entry;
    let canvas = element.querySelector<HTMLCanvasElement>(":scope > .sparks");
    if (shown.length === 0) {
      canvas?.remove();
      return;
    }
    if (!canvas) {
      canvas = document.createElement("canvas");
      canvas.className = "sparks";
      canvas.setAttribute("aria-hidden", "true");
      element.querySelector(":scope > .face-wall")?.after(canvas);
    }
    const sharp = 1.5 * Math.min(2, Math.max(1, entry.scale));
    canvas.width = Math.round(room.wide * sharp);
    canvas.height = Math.round(room.high * sharp);
    canvas.style.width = `${room.wide}px`;
    canvas.style.height = `${room.high}px`;
    const context = canvas.getContext("2d");
    if (!context) return;
    context.scale(sharp, sharp);
    // Seen from the eye that stands still.
    const eye = { x: room.eye, y: room.high - this.stillBelow };
    const scale = scaleAt(BURST_DIRECT.z);
    for (const { shell, t, x, y, seed } of shown) drawBurst(context, shell, seed, eye.x + (x - entry.left - eye.x) * scale, eye.y + (y - entry.top - eye.y) * scale, t);
  }

  /** Has the light of a group worked out for a compartment. Null when nobody wants it any more. */
  async ask(entry: Entry, group: LightGroup, signature: string, sharp: number, before?: Laid): Promise<Laid | null> {
    const laid: Laid = { group, signature, things: entry.key, elements: [], bytes: 0, lit: null, addresses: [], since: 0, scene: null, mean: group.change === "flame" ? 1 / FLICKER_MAX : 1, strength: null, wanted: true, before };
    entry.laid.set(group.key, laid);
    // Nobody waits for a light any more that was still on its way.
    if (before && !before.lit) before.wanted = false;
    const known = group.change === "burst" ? undefined : this.kept.get(signature);
    this.kept.delete(signature);
    const lit =
      known ??
      (await askForLight({
        order: () => this.order(entry, group, sharp),
        wall: this.setting.look.normal,
        // The maps of the relief weigh more than all else on the front page together, for the glow of three candles that stand still.
        relief: this.setting.height === undefined,
        rank: () => this.distance(entry) + (group.change === "burst" ? 400 : 0),
        wanted: () => laid.wanted && (entry.near || entry.ahead),
      }));
    if (!lit) {
      // It was scrolled away before its turn came. It is asked for again when it comes back.
      if (entry.laid.get(group.key) === laid) {
        entry.laid.delete(group.key);
        this.lift(laid);
      }
      return null;
    }
    laid.lit = lit;
    return laid;
  }

  /** Waits until the browser has read the pictures of a light that comes and goes, so that they are there in the frame they are laid in. */
  async ready(laid: Laid): Promise<void> {
    const { prints } = laid.lit ?? {};
    await Promise.all(
      (["front", "board"] as const).map(async (face) => {
        const print = prints?.[face];
        if (!print) return;
        const picture = new Image();
        picture.src = URL.createObjectURL(print);
        laid.addresses.push(picture.src);
        laid.read = { ...laid.read, [face]: picture };
        await picture.decode().catch(() => undefined);
      }),
    );
  }

  /** Puts the pictures of a light on the faces of its compartment, and lets them follow it. Says which elements it has made. */
  show(entry: Entry, laid: Laid): HTMLElement[] {
    const { lit, group } = laid;
    if (!lit || !laid.wanted) return [];
    // The light it takes the place of goes in the same moment. Where it is the same light on the
    // same things, on another wall, it takes over as it is: fading in it would dip.
    let same = false;
    for (let old = laid.before; old; old = old.before) if (old.elements.length > 0) same ||= old.things === laid.things;
    if (laid.before) this.lift(laid.before);
    laid.before = undefined;
    // Only what the reader sees fades in: every fade is a layer of its own for as long as it lasts.
    const seen = this.setting.moving && this.isSeen(entry) && !same;
    laid.since = seen ? this.clock : 0;
    const { scene } = this;
    if (this.live && scene) {
      laid.scene = scene.shine(lit.pictures, lit.tops, lit.sides, () => {
        const clock = this.clock;
        const fade = Math.min(1, (clock - laid.since) / 200);
        if (laid.strength) return laid.strength();
        return fade * (group.change === "flame" ? flicker(clock / 1000, group.seed) / FLICKER_MAX : 1);
      });
      if (entry.made) entry.made.room.litNow = "-";
    }
    const lay = (element: HTMLElement, on: Element | null | undefined, picture: LightPicture, follows = true) => {
      if (!on) return;
      if (element.parentElement !== on) on.append(element);
      laid.elements.push(element);
      laid.bytes += picture.data.length;
      if (group.change === "burst") return;
      if (follows) this.start(element, group, seen);
      else appear(element, laid.mean, seen);
    };
    const address = (print: Blob) => {
      const made = URL.createObjectURL(print);
      laid.addresses.push(made);
      return made;
    };
    const spare = (face: "front" | "board") => {
      if (group.change !== "burst") return undefined;
      const element = entry.spare[face].pop() ?? document.createElement("span");
      element.dataset.spare = face;
      return element;
    };
    laid.spare = entry.spare;
    const { front, board, ...faces } = lit.pictures;
    for (const [name, picture] of Object.entries(faces)) {
      if (laid.scene) laid.bytes += picture.data.length;
      else lay(canvasOf(picture), entry.element.querySelector(`[data-light="${name}"]`), picture);
    }
    if (board && lit.prints.board) lay(printOf(board, laid.read?.board?.src ?? address(lit.prints.board), spare("board")), entry.element.parentElement?.querySelector(":scope > .board"), board);
    if (front && lit.prints.front) {
      const print = printOf(front, laid.read?.front?.src ?? address(lit.prints.front), spare("front"));
      print.classList.add("lifted");
      print.style.transform = entry.stand.style.transform;
      lay(print, entry.element, front);
    }
    // Every book keeps its light when it is lifted or leans: it is painted onto it.
    const strongest = lit.books.map((book, i) => [book?.most ?? 0, i]).sort((a, b) => b[0] - a[0]);
    const flickering = new Set(strongest.slice(0, FLICKERING).flatMap(([most, i]) => (most > FLICKERS_FROM ? [i] : [])));
    lit.books.forEach((book, i) => {
      const print = lit.prints.books[i];
      if (book && print) lay(printOf(book.picture, address(print)), entry.stand.querySelector(`[data-book="${i}"]`), book.picture, group.change !== "flame" || flickering.has(i));
    });
    if (group.change !== "burst") this.ornaments(entry, laid, group.lights, (glow) => this.start(glow, group, seen));
    if (!laid.scene) this.shadeBooks(entry);
    if (!entry.near) {
      this.stir(entry);
      // There is time for the next one.
      this.rest();
    }
    this.schedule();
    return laid.elements;
  }

  private start(element: HTMLElement, group: LightGroup, moving: boolean): void {
    const then = (frames: Keyframe[], seconds: number) => () => {
      if (element.isConnected && this.setting.moving) follow(element, frames, seconds);
    };
    if (group.change === "flame") appear(element, 1 / FLICKER_MAX, moving, then(flameFrames(group.seed), FLICKER_LOOP));
    else if (group.change === "twinkle") appear(element, 1, moving, then(twinkleFrames, TWINKLE_PERIODS[group.seed]));
    else appear(element, 1, moving);
  }

  /** Adds what [lights] do to the ornaments of a compartment. */
  ornaments(entry: Entry, laid: Laid, lights: RoomLight[], start: (glow: HTMLElement) => void): void {
    entry.room.things.forEach((thing, i) => {
      if (thing.kind !== "deco") return;
      const passes = passesOn(entry.room, i, lights, this.daylight);
      const glow = passes.length > 0 ? glowOf(thing.ornament ?? "", passes) : null;
      const picture = entry.stand.querySelector(`[data-at="${i}"] .ornament-picture`);
      if (!glow || !picture) return;
      picture.append(glow);
      laid.elements.push(glow);
      start(glow);
    });
  }

  /** The tops and the sides of the books are small: one colour each, of all lights together. The scene has its own. */
  shadeBooks(entry: Entry): void {
    if (this.live) return;
    for (const kind of ["tops", "sides"] as const) {
      for (const element of entry.stand.querySelectorAll<HTMLElement>(kind === "tops" ? "[data-top]" : "[data-side]")) {
        const book = Number(kind === "tops" ? element.dataset.top : element.dataset.side);
        const sum: Triple = [0, 0, 0];
        for (const laid of entry.laid.values()) {
          const lit = laid.lit?.[kind][book];
          if (lit) for (let c = 0; c < 3; c++) sum[c] += lightOf(lit[c]) * laid.mean;
        }
        element.style.setProperty("--lit", Math.max(...sum) > 0.002 ? `rgb(${sum.map(shownAs).join(", ")})` : "#000");
      }
    }
  }

  /** Takes a light away. */
  lift(laid: Laid): void {
    laid.wanted = false;
    if (laid.before) this.lift(laid.before);
    laid.before = undefined;
    if (laid.lit && laid.group.change !== "burst") this.keep(laid.signature, laid.lit);
    for (const element of laid.elements) {
      const face = element.dataset.spare as "front" | "board" | undefined;
      if (face && laid.spare && element.isConnected) {
        element.getAnimations().forEach((animation) => animation.cancel());
        Object.assign(element.style, { opacity: "0", backgroundImage: "none" });
        laid.spare[face].push(element);
      } else element.remove();
    }
    if (laid.scene) this.scene?.darken(laid.scene);
    laid.scene = null;
    laid.addresses.forEach((address) => URL.revokeObjectURL(address));
    laid.addresses = [];
    laid.elements = [];
    laid.bytes = 0;
  }

  /** Keeps a light that is taken away, and lets go of the oldest where there are too many. */
  private keep(signature: string, lit: Lit): void {
    this.kept.delete(signature);
    this.kept.set(signature, lit);
    let sum = 0;
    for (const [key, one] of [...this.kept].reverse()) {
      sum += bytesOf(one);
      if (sum > KEPT_BUDGET) this.kept.delete(key);
    }
  }

  /** Takes all light of a compartment away. */
  private dark(entry: Entry): void {
    for (const laid of entry.laid.values()) this.lift(laid);
    entry.laid.clear();
    entry.later.length = 0;
    for (const element of [...entry.spare.front.splice(0), ...entry.spare.board.splice(0)]) element.remove();
  }

  /** The bytes of all light that is kept now. */
  get bytes(): number {
    let sum = 0;
    for (const entry of this.rooms.values()) for (const laid of entry.laid.values()) sum += laid.bytes;
    return sum;
  }

  /** Takes the light of far compartments away where there is too much of it. */
  private save(): void {
    if (this.bytes <= LIGHT_BUDGET) return;
    for (const entry of [...this.rooms.values()].filter((e) => !e.near && e.laid.size > 0).sort((a, b) => this.distance(b) - this.distance(a))) {
      this.dark(entry);
      if (this.bytes <= LIGHT_BUDGET) return;
    }
  }
}

// ---- for React ----

const Context = createContext<Space | null>(null);
export const useSpace = (): Space | null => useContext(Context);

/**
 * A shelf area: its wall, everything that stands in front of it, and the light on it. [still]
 * keeps the eye where it is for good (the front page); otherwise it follows the reader where
 * [lively] and the system allow it.
 */
export function ShelfSpace({ look, night = false, bulbs = false, lively, still = false, className, children }: { look: WallLook; night?: boolean; bulbs?: boolean; lively: boolean; still?: boolean; className?: string; children: ReactNode }) {
  const reduced = useReducedMotion();
  const moving = lively && !still && !reduced;
  const setting = useMemo<Setting>(() => ({ look, night, bulbs, moving, height: still ? FROZEN_HEIGHT : undefined }), [look.id, night, bulbs, moving, still]);
  const space = useRef<Space | null>(null);
  space.current ??= new Space(setting);
  useLayoutEffect(() => space.current!.set(setting), [setting]);
  useEffect(() => space.current!.listen(), []);
  return (
    <Context.Provider value={space.current}>
      <div className={`space ${className ?? ""}`} data-night={night ? "" : undefined} data-moving={moving ? "" : undefined}>
        {children}
      </div>
    </Context.Provider>
  );
}

/** The wall behind a shelf area: one picture as large as the area, a little smaller than life, as it hangs behind the bookcase, and at New Year the night on it. */
export function ShelfWall() {
  const space = useSpace();
  const ref = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    space?.hang(ref.current);
    return () => space?.hang(null);
  }, [space]);
  return (
    <div ref={ref} className="shelf-wall" aria-hidden="true" data-testid="shelf-wall">
      <div className="shelf-wall-picture" />
    </div>
  );
}

/** Tells the shelf area about a compartment: [ref] is its opening, [seed] the number its confetti is thrown by. Without a [room] it is far from the screen, and nothing of it is drawn or lit. */
export function useRoom(ref: React.RefObject<HTMLElement | null>, room: Room | null, seed: number): void {
  const space = useSpace();
  const signature = room ? JSON.stringify(room) : "";
  const remove = useRef<(() => void) | null>(null);
  useLayoutEffect(() => {
    if (!space || !ref.current) return;
    if (room) remove.current = space.add(ref.current, room, signature, seed);
    else {
      remove.current?.();
      remove.current = null;
    }
    // The room is told apart by what it holds, not by the object it comes in.
  }, [space, signature]);
  useLayoutEffect(() => () => remove.current?.(), []);
}
