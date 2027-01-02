"use client";

// A library of two thousand books is two hundred compartments and more, and five of them are on the screen. So a long shelf
// is drawn where the reader is (lib/nearby.ts). A compartment far from there has its height and its books, each of them as
// a plain link: the page is as long as it will be, the keyboard goes from book to book, and whoever hears the page or
// searches it finds them all. Short shelves are drawn as a whole and know nothing of this.

import { createContext, useContext, useLayoutEffect, useMemo, useSyncExternalStore } from "react";
import type { ReactNode, RefObject } from "react";
import type { Range } from "@/lib/nearby";
import { nextRange } from "@/lib/nearby";

/** So much more is drawn in one frame: a row in each bookcase. */
const STEP = 240;
/** So many lines of a list are drawn before it is known how high they are. */
const FIRST_LINES = 40;

class Nearby {
  private range: Range | null = null;
  /** For a list, whose lines are not all of one height: the first and the last that are drawn. */
  private lines: [number, number];
  /** On paper there is no screen. */
  private printing = false;
  private frame = 0;
  private readonly listeners = new Set<() => void>();
  private readonly whole: RefObject<HTMLElement | null>;
  private readonly list: boolean;

  constructor(whole: RefObject<HTMLElement | null>, list: boolean, first: number) {
    this.whole = whole;
    this.list = list;
    this.lines = [0, first];
  }

  readonly subscribe = (tell: () => void): (() => void) => {
    this.listeners.add(tell);
    return () => this.listeners.delete(tell);
  };

  /** Whether something that begins [top] below the top of the whole and is [high] is drawn. */
  holds(top: number, high: number): boolean {
    if (this.printing) return true;
    this.range ??= this.next();
    return !this.range || (top < this.range.to && top + high > this.range.from);
  }

  holdsLine(at: number): boolean {
    return this.printing || (at >= this.lines[0] && at <= this.lines[1]);
  }

  private next(): Range | null {
    const element = this.whole.current;
    if (!element) return null;
    const { top } = element.getBoundingClientRect();
    return nextRange(this.range, { from: -top, to: window.innerHeight - top }, STEP);
  }

  /** The line of the list that is so far below its top. They follow each other, so it is looked for by halves. */
  private lineAt(below: number): number {
    const all = this.whole.current?.children;
    if (!all || all.length === 0) return 0;
    const top = this.whole.current!.getBoundingClientRect().top;
    let [low, high] = [0, all.length - 1];
    while (low < high) {
      const middle = (low + high + 1) >> 1;
      if (all[middle].getBoundingClientRect().top - top <= below) low = middle;
      else high = middle - 1;
    }
    return low;
  }

  private tell(): void {
    for (const listener of Array.from(this.listeners)) listener();
  }

  private readonly look = (): void => {
    const next = this.next();
    if (!next || next === this.range) return;
    this.range = next;
    if (this.list) this.lines = [this.lineAt(next.from), this.lineAt(next.to)];
    this.tell();
    // The rest of it follows frame by frame.
    if (this.frame === 0) {
      this.frame = requestAnimationFrame(() => {
        this.frame = 0;
        this.look();
      });
    }
  };

  /** Other lines stand in the list, as after a letter of a search. Nobody scrolled, so they are looked for where the screen is now. */
  renew(): void {
    const next = this.next();
    if (!this.list || !next) return;
    this.range = next;
    this.lines = [this.lineAt(next.from), this.lineAt(next.to)];
    this.tell();
    this.look();
  }

  listen(): () => void {
    const print = (on: boolean) => () => {
      this.printing = on;
      this.tell();
    };
    const [before, after] = [print(true), print(false)];
    this.look();
    window.addEventListener("scroll", this.look, { passive: true });
    window.addEventListener("resize", this.look);
    window.addEventListener("beforeprint", before);
    window.addEventListener("afterprint", after);
    return () => {
      cancelAnimationFrame(this.frame);
      this.frame = 0;
      window.removeEventListener("scroll", this.look);
      window.removeEventListener("resize", this.look);
      window.removeEventListener("beforeprint", before);
      window.removeEventListener("afterprint", after);
    };
  }
}

const Context = createContext<Nearby | null>(null);

/**
 * Around the pieces of something [long] that stands in the element [whole]. Where it is not long, everything in it is always
 * drawn. With [list] its children are the lines of a list, of which the [first] ones are drawn before anything is known. Where
 * the lines are of many heights, [of] is another thing whenever others stand there.
 */
export function NearbyArea({ whole, long, list = false, first = FIRST_LINES, of, children }: { whole: RefObject<HTMLElement | null>; long: boolean; list?: boolean; first?: number; of?: unknown; children: ReactNode }) {
  const nearby = useMemo(() => (long ? new Nearby(whole, list, first) : null), [whole, long, list, first]);
  useLayoutEffect(() => nearby?.listen(), [nearby]);
  useLayoutEffect(() => {
    if (of !== undefined) nearby?.renew();
  }, [nearby, of]);
  return <Context.Provider value={nearby}>{children}</Context.Provider>;
}

const never = () => () => undefined;
const always = () => true;

/** Whether a piece that begins [top] below the top of the whole and is [high] is near enough to be drawn. */
export function useNear(top: number, high: number): boolean {
  const nearby = useContext(Context);
  return useSyncExternalStore(nearby?.subscribe ?? never, nearby ? () => nearby.holds(top, high) : always, always);
}

/** The same for the line of a list with the number [at]. */
export function useNearLine(at: number): boolean {
  const nearby = useContext(Context);
  return useSyncExternalStore(nearby?.subscribe ?? never, nearby ? () => nearby.holdsLine(at) : always, always);
}
