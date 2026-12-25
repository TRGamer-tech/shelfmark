"use client";

// The fireworks on New Year's Eve and New Year's Day (lib/fireworks.ts, lib/festive.ts). They burst
// between the wall and the books, where a gap between the books shows them, and light the shelf
// around them. The scene draws them (scene.ts); their light is worked out before they burst, and
// then only its strength changes (Space.tsx). Only drawn, and only seen: a screen reader does not
// hear them, and nothing of them can be clicked or takes the focus.
//
// Where nothing is to move, and on a device that cannot keep up, bursts stand still, each at its
// best moment. That is what the front page shows as well.

import { useEffect } from "react";
import type { PlannedBurst, Quality } from "@/lib/fireworks";
import { FireworkPlan, FrameWatch, LEAST_GAP, MOST_BURSTS, STILL_BURSTS, placeFor, slower, strengthAt, strengthFrames, strengthOnThings } from "@/lib/fireworks";
import type { ShellName } from "@/lib/light";
import { BURST_DIRECT, SHELLS, scaleAt } from "@/lib/light";
import { burstGroup, burstLights } from "@/lib/roomlights";
import type { Entry, Laid, Space } from "./Space";
import { useSpace } from "./Space";

/** A burst on its way or in the air. */
interface Burst {
  number: number;
  shell: ShellName;
  seed: number;
  /** Its middle, in the pixels of the shelf area. */
  x: number;
  y: number;
  /** When it bursts, in milliseconds on the clock of the frames, or null while its light is worked out. */
  since: number | null;
  light: { entry: Entry; laid: Laid }[];
}

/** What the tests can ask for: one burst held at a moment, at a part of the window; and that no slow frame changes anything. */
interface Asked {
  __burst?: { shell: ShellName; x: number; y: number; t: number; seed: number };
  __keepUp?: boolean;
  /** Where the bursts are noted, those that move and those that stand still. */
  __bursts?: { shell: ShellName; x: number; y: number; at: number; still: boolean }[];
}
const asked = (): Asked => window as Asked;

/** How much the fireworks of this visit are: all of it, two bursts with half their stars, or bursts that stand still. A visit never steps up again. */
let quality: Quality = "full";

class Show {
  private readonly space: Space;
  private readonly plan: FireworkPlan;
  private readonly watch = new FrameWatch();
  private bursts: Burst[] = [];
  /** Bursts that are out, and whose light is still there. */
  private spent: Burst[] = [];
  private next = 0;
  private lastStart = -Infinity;
  private timer = 0;
  private ended = false;

  constructor(space: Space, seed: number) {
    this.space = space;
    this.plan = new FireworkPlan(seed);
  }

  start(): void {
    this.space.onFrame = (now) => this.frame(now);
    document.addEventListener("visibilitychange", this.away);
    this.soon(this.plan.at(0).start * 1000);
  }

  private readonly away = (): void => this.watch.pause();

  end(): void {
    this.ended = true;
    document.removeEventListener("visibilitychange", this.away);
    window.clearTimeout(this.timer);
    for (const burst of [...this.bursts, ...this.spent]) this.out(burst);
    this.bursts = [];
    this.spent = [];
    this.space.bursts = [];
    this.space.busy = false;
    this.space.onFrame = null;
    this.space.schedule();
  }

  private soon(wait: number): void {
    window.clearTimeout(this.timer);
    this.timer = window.setTimeout(() => void this.prepare(), Math.max(0, wait));
  }

  /**
   * Chooses the place of the next burst and has its light worked out. Then, in one frame, the light
   * of the bursts that are out is taken away, that of this one is laid, dark, and all of it is told
   * when to begin: the browser sorts its layers anew once for a burst, and not while it burns.
   */
  private async prepare(): Promise<void> {
    const { space } = this;
    if (this.ended) return;
    if (!space.live || document.hidden || this.bursts.length >= (quality === "half" ? MOST_BURSTS - 1 : MOST_BURSTS)) return this.soon(400);
    const held = asked().__burst;
    if (held && this.bursts.length > 0) return;
    const planned = this.plan.at(this.next++);
    const burst = held ? this.held(held) : this.choose(planned);
    if (!burst) return this.soon(800);
    this.bursts.push(burst);
    const near = [...space.rooms.values()].filter((entry) => entry.near && burst.x >= entry.left && burst.x <= entry.left + entry.room.wide);
    const lit = await Promise.all(
      near.map(async (entry) => {
        const at = { shell: burst.shell, x: burst.x - entry.left, y: burst.y - entry.top };
        const group = burstGroup(entry.room, at, `burst${burst.number}`);
        if (!group) return null;
        // Where it does not burst itself its light is soft, and half as fine will do.
        const laid = await space.ask(entry, group, "burst", at.y > 0 && at.y < entry.room.high ? 1 : 0.5);
        if (!laid) return null;
        await space.ready(laid);
        return { entry, laid, at };
      }),
    );
    if (this.ended) {
      for (const one of lit) if (one) space.lift(one.laid);
      return;
    }
    space.arrive(() => this.lay(burst, planned, lit.filter((one) => one !== null)));
  }

  private lay(burst: Burst, planned: PlannedBurst, lit: { entry: Entry; laid: Laid; at: { shell: ShellName; x: number; y: number } }[]): void {
    const { space } = this;
    for (const old of this.spent.splice(0)) this.out(old);
    if (this.ended) {
      for (const { laid } of lit) space.lift(laid);
      return;
    }
    const now = performance.now();
    // Never two within 1.2 seconds: always fewer than three flashes a second.
    const since = Math.max(now + 100, this.lastStart + LEAST_GAP * 1000);
    burst.since = since;
    this.lastStart = since;
    const held = asked().__burst;
    const burn = SHELLS[burst.shell].burn * 1000;
    const follow = (element: HTMLElement, of: typeof strengthAt) => {
      if (held) element.style.opacity = String(of(burst.shell, held.t));
      else {
        element.style.opacity = "0";
        element.animate(strengthFrames(burst.shell, of), { delay: since - now, duration: burn, fill: "both" });
      }
    };
    for (const { entry, laid, at } of lit) {
      laid.strength = () => strengthAt(burst.shell, this.age(burst));
      for (const element of [...space.show(entry, laid)]) follow(element, strengthAt);
      space.ornaments(entry, laid, burstLights(entry.room, at, 1) ?? [], (glow) => {
        glow.dataset.thing = "";
        follow(glow, strengthOnThings);
      });
      burst.light.push({ entry, laid });
    }
    asked().__bursts?.push({ shell: burst.shell, x: burst.x, y: burst.y, at: since / 1000, still: false });
    window.setTimeout(() => {
      if (this.ended) return;
      space.busy = !held;
      space.schedule();
    }, since - now);
    this.soon(since - now + (this.plan.at(this.next).start - planned.start) * 1000 - 350);
  }

  /** A burst at the place nearest to the planned one, not where another one burns. */
  private choose({ number, shell, x, y, seed }: PlannedBurst): Burst | null {
    const { space } = this;
    const { from, to, width } = space.visible;
    // Compartments of which most is seen.
    const seen = [...space.rooms.values()].filter((entry) => Math.min(to, entry.top + entry.room.high) - Math.max(from, entry.top) > 0.6 * entry.room.high);
    const taken = seen.flatMap((entry, i) => (this.bursts.some((burst) => burst.y > entry.top && burst.y < entry.top + entry.room.high && burst.x > entry.left && burst.x < entry.left + entry.room.wide) ? [i] : []));
    const place = placeFor(seen, x * width, from + (0.14 + 0.7 * y) * (to - from), taken);
    return place && { number, shell, seed, x: place.x, y: place.y, since: null, light: [] };
  }

  private held({ shell, x, y, seed }: NonNullable<Asked["__burst"]>): Burst {
    const { from, width } = this.space.visible;
    return { number: 0, shell, seed, x: x * width, y: from + y * window.innerHeight, since: null, light: [] };
  }

  /** How old a burst is, in seconds. */
  private age(burst: Burst): number {
    return asked().__burst?.t ?? (performance.now() - (burst.since ?? 0)) / 1000;
  }

  private frame(now: number): void {
    const { space } = this;
    const scale = scaleAt(BURST_DIRECT.z);
    const over = (burst: Burst) => burst.since !== null && this.age(burst) > SHELLS[burst.shell].burn;
    // What is over is dark already. Its light is taken away with the next change.
    this.spent.push(...this.bursts.filter(over));
    this.bursts = this.bursts.filter((burst) => !over(burst));
    const burning = this.bursts.filter((burst) => burst.since !== null && this.age(burst) >= 0);
    space.bursts = burning.map((burst) => ({ shell: burst.shell, seed: burst.seed, ...space.project(burst.x, burst.y, scale), t: this.age(burst), still: false, half: quality === "half" }));
    space.busy = burning.length > 0 && !asked().__burst;
    // Between two bursts there is nothing to draw, which is no slow frame.
    if (!space.busy) this.watch.pause();
    else if (!asked().__keepUp && this.watch.slow(now)) this.stepDown();
  }

  /** Too slow: two bursts with half their stars, then bursts that stand still. Where even those are too much, light without glints. */
  private stepDown(): void {
    const { space } = this;
    quality = slower(quality);
    if (quality !== "still") return;
    this.end();
    stand(space);
    const watch = new FrameWatch();
    const began = performance.now();
    space.busy = true;
    space.onFrame = (now) => {
      const slow = watch.slow(now);
      if (!slow && now - began < 1500) return;
      space.busy = false;
      space.onFrame = null;
      if (!slow) return;
      quality = slower(quality);
      space.glints = false;
      space.changed();
    };
  }

  private out(burst: Burst): void {
    for (const { entry, laid } of burst.light) {
      this.space.lift(laid);
      if (entry.laid.get(laid.group.key) === laid) entry.laid.delete(laid.group.key);
    }
    burst.light = [];
  }
}

/** Puts three bursts that stand still on every height of what is seen, each in a gap near its place. */
function stand(space: Space): void {
  const rooms = [...space.rooms.values()];
  const { from, to, width, crown } = space.visible;
  if (rooms.length === 0 || width === 0) return;
  const bottom = Math.max(...rooms.map((entry) => entry.top + entry.room.high));
  // One that would come round on the screen once in a while: a little more than its height apart.
  const round = space.setting.height ? bottom - crown : Math.min(1.1 * (to - from), bottom - crown);
  const stills: Space["stills"] = [];
  for (let top = crown; top < bottom - 0.3 * round; top += round) {
    const here = rooms.filter((entry) => entry.top + entry.room.high / 2 > top && entry.top + entry.room.high / 2 <= top + round);
    const taken: number[] = [];
    for (const { shell, t, x, y, seed } of STILL_BURSTS) {
      const place = placeFor(here, x * width, top + y * round, taken);
      // A narrow compartment holds one: two would wash each other out.
      if (!place || (taken.includes(place.room) && here[place.room].room.wide < 600)) continue;
      // Three in one compartment stand side by side.
      const beside = stills.filter((other) => Math.hypot(other.x - place.x, other.y - place.y) < 150).length;
      const entry = here[place.room];
      const at = beside === 0 ? place.x : entry.left + x * entry.room.wide;
      taken.push(place.room);
      stills.push({ shell, t, x: at, y: place.y, seed });
    }
  }
  space.stills = stills;
  const log = asked().__bursts;
  if (log) log.push(...stills.map(({ shell, x, y }) => ({ shell, x, y, at: performance.now() / 1000, still: true })));
  space.changed();
}

export function Fireworks({ seed }: { seed: number }) {
  const space = useSpace();
  const moving = space?.setting.moving ?? false;
  useEffect(() => {
    if (!space) return;
    let show: Show | null = null;
    const settle = () => {
      if (space.setting.moving && (quality === "full" || quality === "half")) return;
      stand(space);
    };
    if (moving && (quality === "full" || quality === "half")) {
      show = new Show(space, seed);
      show.start();
    }
    // Bursts that stand still go by the compartments, which are there once they were measured.
    space.onPlaced = settle;
    space.changed();
    return () => {
      show?.end();
      space.onPlaced = null;
      space.onFrame = null;
      space.busy = false;
      space.stills = [];
      space.bursts = [];
      space.changed();
    };
  }, [space, seed, moving]);
  return null;
}
