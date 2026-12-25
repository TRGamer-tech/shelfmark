"use client";

// Fireworks on the wall on New Year's Eve and New Year's Day (lib/festive.ts), as the app
// draws them: in front of the painted wall and behind the shelves, like the snow, so that
// they never cover a book, an ornament or a paper label. Only drawn, and only seen: a screen
// reader does not hear them, nothing on them can be clicked or takes the focus.

import { useEffect, useId, useMemo, useRef, useState } from "react";
import type { Burst } from "@/lib/festive";
import { BURST_SINK, BURST_TIMING, FIREWORK_NAMES, STILL_BURSTS, STILL_RADIUS, burstWait, fireworkSlots, randomBurst, raysOf } from "@/lib/festive";

/** Whether the system asks for less movement, kept up to date. */
export function useReducedMotion(): boolean {
  const query = "(prefers-reduced-motion: reduce)";
  const [reduced, setReduced] = useState(() => typeof window !== "undefined" && window.matchMedia(query).matches);
  useEffect(() => {
    const media = window.matchMedia(query);
    const listener = () => setReduced(media.matches);
    listener();
    media.addEventListener("change", listener);
    return () => media.removeEventListener("change", listener);
  }, []);
  return reduced;
}

/**
 * One burst: fourteen rays around a soft glow, a dot at the end of each. A moving one blooms,
 * holds and fades as globals.css has it ("burst-bloom"), its rays and dots sinking a little
 * as it fades; a still one stands at its quieter strength. [left] and [top] place its middle.
 */
function BurstView({ burst, moving, left, top }: { burst: Omit<Burst, "x" | "y">; moving: boolean; left: string; top: string }) {
  const glow = `glow${useId().replace(/[^a-zA-Z0-9]/g, "")}`;
  const rays = useMemo(() => raysOf(burst.r, burst.turn), [burst.r, burst.turn]);
  // Half the side of its picture: the radius, the dots on the rays and how far they sink.
  const half = Math.ceil(burst.r + 2 + BURST_SINK.dots + 1);
  const colour = `var(--firework-${FIREWORK_NAMES[burst.colour]})`;
  // The burst, and its echo one wall further down: the wall moves with the page and wraps
  // around (globals.css, "the wall"), so that a burst that moves out at the top comes in again
  // below. Without movement the echo is not drawn.
  const picture = (echo: boolean) => (
    <svg className={echo ? "burst-echo" : undefined} width={2 * half} height={2 * half} viewBox={`${-half} ${-half} ${2 * half} ${2 * half}`} focusable="false">
      {echo ? null : (
        <defs>
          <radialGradient id={glow}>
            <stop offset="0" style={{ stopColor: colour, stopOpacity: 0.35 }} />
            <stop offset="1" style={{ stopColor: colour, stopOpacity: 0 }} />
          </radialGradient>
        </defs>
      )}
      <circle r={burst.r * 0.5} fill={`url(#${glow})`} />
      <g className="burst-rays" style={{ stroke: colour }}>
        {rays.map((ray, i) => (
          <line key={i} x1={ray.x1.toFixed(2)} y1={ray.y1.toFixed(2)} x2={ray.x2.toFixed(2)} y2={ray.y2.toFixed(2)} />
        ))}
      </g>
      <g className="burst-dots" style={{ fill: colour }}>
        {rays.map((ray, i) => (
          <circle key={i} cx={ray.x2.toFixed(2)} cy={ray.y2.toFixed(2)} r={2} />
        ))}
      </g>
    </svg>
  );
  return (
    <span
      className={moving ? "burst burst-moving" : "burst"}
      style={{ left: `calc(${left} - ${half}px)`, top: `calc(${top} - ${half}px)`, width: 2 * half, height: 2 * half }}
      data-testid="burst"
      data-colour={FIREWORK_NAMES[burst.colour]}
    >
      {picture(false)}
      {picture(true)}
    </span>
  );
}

/** The four bursts that stand still, at their places as fractions of the wall they are on. */
function StillBursts() {
  return (
    <>
      {STILL_BURSTS.map((still, i) => (
        <BurstView key={i} burst={{ r: STILL_RADIUS, colour: still.colour, turn: 0 }} moving={false} left={`${still.x * 100}%`} top={`${still.y * 100}%`} />
      ))}
    </>
  );
}

/** How long a moving burst lives, in milliseconds. */
const LIFE = (BURST_TIMING.bloom + BURST_TIMING.hold + BURST_TIMING.fade) * 1000;

/**
 * A place for one burst at a time: it waits 0.8 to 4 seconds, lets one burst bloom and fade
 * at a random place of the wall, and waits again. The slots run on their own, so the bursts
 * never come in step.
 */
function Slot({ wall }: { wall: React.RefObject<{ width: number; height: number }> }) {
  const [burst, setBurst] = useState<Burst | null>(null);
  useEffect(() => {
    let timer = 0;
    const wait = () => {
      timer = window.setTimeout(show, burstWait() * 1000);
    };
    const show = () => {
      setBurst(randomBurst(wall.current.width, wall.current.height));
      timer = window.setTimeout(() => {
        setBurst(null);
        wait();
      }, LIFE);
    };
    wait();
    return () => window.clearTimeout(timer);
  }, [wall]);
  return burst ? <BurstView burst={burst} moving left={`${burst.x.toFixed(1)}px`} top={`${burst.y.toFixed(1)}px`} /> : null;
}

/**
 * The fireworks on the wall of the shelf page: a layer as large as the wall that stands still
 * with it (globals.css, next to the snow). On a lively shelf, where the system asks for no
 * less movement, three slots on a narrow wall and five on a wider one let bursts bloom and
 * fade; otherwise four bursts stand still.
 */
export function Fireworks({ moving }: { moving: boolean }) {
  const ref = useRef<HTMLDivElement>(null);
  const wall = useRef({ width: 0, height: 0 });
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    const measure = (w: number, h: number) => {
      wall.current = { width: w, height: h };
      setWidth(Math.round(w));
    };
    measure(element.clientWidth, element.clientHeight);
    const observer = new ResizeObserver(([entry]) => measure(entry.contentRect.width, entry.contentRect.height));
    observer.observe(element);
    return () => observer.disconnect();
  }, []);
  return (
    <div ref={ref} className="fireworks" aria-hidden="true" data-testid="fireworks">
      {width === 0 ? null : moving ? Array.from({ length: fireworkSlots(width) }, (_, i) => <Slot key={i} wall={wall} />) : <StillBursts />}
    </div>
  );
}

/** The four still bursts on a wall of the front page: behind its shelf and in each paper frame (front.css). Nothing of it moves. */
export function StillFireworks() {
  return (
    <div className="fireworks-still" aria-hidden="true" data-testid="fireworks">
      <StillBursts />
    </div>
  );
}
