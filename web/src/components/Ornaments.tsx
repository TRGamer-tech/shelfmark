"use client";

// The little things that stand between the books. Each is a picture, rendered once in the light
// of the room and once for every side a lamp can stand on (lib/ornaments.ts): on a shelf the light
// of the lamps beside it is added to it (Space.tsx). A few of them live where movement is switched
// on: the tea steams, the cat breathes, the cursor of the old computer blinks, the clock tells the
// time, and the sand of the hourglass falls while a reading session is running. The flame of the
// candle belongs to its compartment, as it shines over everything behind it (Flame).

import { useContext, useEffect, useRef, useState } from "react";
import type { OrnamentKind } from "@/lib/model";
import type { OrnamentSpec } from "@/lib/ornaments";
import { ornamentPicture, ornamentSpec } from "@/lib/ornaments";
import { ornamentSize } from "@/lib/shelf";
import { useI18n } from "./i18n";
import { useSpace } from "./Space";
import { ReadingSession } from "./reading";

/** The name of the text that says what an ornament is. */
export function ornamentLabelKey(kind: OrnamentKind | string): string {
  return `ornament_${String(kind).toLowerCase()}`;
}

/** The time on the reader's clock, refreshed while a clock is on screen. Null until then. */
function useClock(live: boolean): Date | null {
  const [now, setNow] = useState<Date | null>(null);
  useEffect(() => {
    if (!live) {
      setNow(null);
      return;
    }
    setNow(new Date());
    const timer = window.setInterval(() => setNow(new Date()), 20_000);
    return () => window.clearInterval(timer);
  }, [live]);
  return now;
}

/** The hands of the clock: dark steel over the dial, with a soft shadow to the lower right. It tells the time; standing still it shows ten past ten, as clocks in shops do. */
function Hands({ spec, live }: { spec: OrnamentSpec; live: boolean }) {
  const now = useClock(live);
  const [cx, cy, radius] = spec.dial!;
  const minutes = (now ? now.getMinutes() + now.getSeconds() / 60 : 10) / 60;
  const hours = (((now ? now.getHours() : 10) % 12) + minutes) / 12;
  const hand = (turns: number, length: number, wide: number) => {
    const [dx, dy] = [Math.sin(2 * Math.PI * turns) * radius, -Math.cos(2 * Math.PI * turns) * radius];
    const line = { x1: cx - dx * 0.14, y1: cy - dy * 0.14, x2: cx + dx * length, y2: cy + dy * length };
    return (
      <>
        <line {...line} transform="translate(0.6 0.6)" stroke="#000" strokeOpacity={0.14} strokeWidth={wide + 0.9} />
        <line {...line} transform="translate(0.6 0.6)" stroke="#000" strokeOpacity={0.22} strokeWidth={wide} />
        <line {...line} className="hand" strokeWidth={wide} />
      </>
    );
  };
  return (
    <svg className="ornament-hands" viewBox={`0 0 ${spec.box[0]} ${spec.box[1]}`} strokeLinecap="round" focusable="false" aria-hidden="true">
      {hand(hours, 0.5, 1.5)}
      {hand(minutes, 0.76, 1)}
      <circle className="hand-pin" cx={cx} cy={cy} r={1.3} />
    </svg>
  );
}

/** Three thin wisps of steam over the tea, each of two puffs that rise, sway and are gone. */
function Steam({ spec }: { spec: OrnamentSpec }) {
  const [x, y] = spec.steam!;
  return (
    <span className="steam" aria-hidden="true">
      {[0, 1, 2, 3, 4, 5].map((i) => (
        <span key={i} className="wisp" style={{ left: x + ((i % 3) - 1) * 4.2, top: y, "--i": i } as React.CSSProperties} />
      ))}
    </span>
  );
}

interface Props {
  kind: OrnamentKind | string;
  scale?: number;
  /** Whether the reader left "a lively shelf" switched on. The clock only runs then. */
  lively?: boolean;
  /** Leave the name out where the ornament stands next to its name anyway. */
  decorative?: boolean;
  /** Its place on the board of a compartment, among the things that stand there: it takes the light of the shelf. Without one it is only its picture. */
  at?: number;
  className?: string;
  style?: React.CSSProperties;
}

export function OrnamentView({ kind, scale = 1, lively = true, decorative = false, at, className, style }: Props) {
  const { t } = useI18n();
  const reading = useContext(ReadingSession);
  const [w, h] = ornamentSize(kind);
  const spec = ornamentSpec(kind);
  const label = decorative || !spec ? undefined : t(ornamentLabelKey(kind));
  const standing = at !== undefined;
  const px = (v: number) => v * scale;
  return (
    <span
      className={`ornament ${className ?? ""}`}
      style={{ width: px(w), height: px(h), ...style }}
      role={label ? "img" : undefined}
      aria-label={label}
      aria-hidden={label ? undefined : true}
      data-ornament={kind}
      data-at={at}
    >
      {/* An ornament a newer app knows and this website does not keeps its place, empty. */}
      {spec ? (
        <>
          <span className={standing && kind === "CAT" ? "ornament-picture breath" : "ornament-picture"} style={{ left: px(spec.at[0]), top: px(spec.at[1]), width: px(spec.size[0]), height: px(spec.size[1]) }}>
            <img src={ornamentPicture(kind, "room")} alt="" draggable={false} decoding="async" />
            {/* The room is dark behind a dark wall, and so is what stands in it. */}
            {standing ? <span className="ornament-dim" style={{ maskImage: `url("${ornamentPicture(kind, "room")}")` }} /> : null}
          </span>
          {spec.dial && scale === 1 ? <Hands spec={spec} live={lively} /> : null}
          {/* On a shelf the flame belongs to the compartment. A candle that stands anywhere else burns by itself, still. */}
          {!standing && kind === "CANDLE" && spec.light ? (
            <span className="flame" style={{ left: px(spec.light[0]) - 34, top: px(spec.light[1]) - 41, transform: `scale(${scale})`, transformOrigin: "34px 41px" }}>
              <span className="flame-frame">
                <span className="flame-sheet" style={{ transform: frameAt(STILL_FRAME) }} />
              </span>
            </span>
          ) : null}
          {standing && spec.steam ? <Steam spec={spec} /> : null}
          {standing && spec.cursor ? <span className="cursor" style={{ left: spec.cursor[0], top: spec.cursor[1], width: spec.cursor[2], height: spec.cursor[3] }} /> : null}
          {standing && spec.sand && reading ? <span className="sand" style={{ left: spec.sand[0] - 0.25, top: spec.sand[1], height: spec.sand[2] - spec.sand[1] }} data-testid="sand" /> : null}
        </>
      ) : null}
    </span>
  );
}

/** The frames of the flame, four by four, and how many of them there are in a second. */
const FRAMES = 16;
const FRAME_RATE = 12;
/** The frame of a flame that stands still. */
const STILL_FRAME = 5;
/** Where frame [n] is on the sheet, which is laid four flames wide and high. */
const frameAt = (n: number) => `translate(${-(n % 4) * 25}%, ${-Math.floor(n / 4) * 25}%)`;

/**
 * The flame of a candle: a loop of pictures, each fading into the next, with a small halo, added
 * to what is behind it. Two sheets take turns: while one can be seen the other goes on to its next
 * frame. [x] and [y] are where it stands on its wick. Only opacity and place change, which the
 * browser does by itself.
 */
export function Flame({ x, y }: { x: number; y: number }) {
  const space = useSpace();
  const ref = useRef<HTMLSpanElement>(null);
  const moving = space?.setting.moving ?? false;
  // The scene draws its flames itself. This one burns where there is none.
  const [drawn, setDrawn] = useState(false);
  useEffect(() => {
    if (!space) return;
    const tell = () => setDrawn(space.live);
    tell();
    space.onLive.add(tell);
    return () => {
      space.onLive.delete(tell);
    };
  }, [space]);
  useEffect(() => {
    const sheets = ref.current?.querySelectorAll<HTMLElement>(".flame-sheet");
    if (!sheets || !sheets[0] || !moving || drawn || typeof sheets[0].animate !== "function") return;
    const running: Animation[] = [];
    const run = (element: HTMLElement, frames: Keyframe[], seconds: number) => {
      const animation = element.animate(frames, { duration: seconds * 1000, iterations: Infinity });
      animation.startTime = 0;
      running.push(animation);
    };
    sheets.forEach((sheet, odd) => {
      const steps: Keyframe[] = [];
      // Frame n is seen best at n and is gone one frame before and after: there its sheet moves on.
      for (let n = odd; n < FRAMES + 2; n += 2) steps.push({ transform: frameAt(n % FRAMES), offset: Math.max(0, n - 1) / FRAMES, easing: "steps(1, end)" });
      if (steps[steps.length - 1].offset! > 1) steps.pop();
      const last = steps[steps.length - 1];
      if (last.offset! < 1) steps.push({ transform: last.transform, offset: 1 });
      run(sheet, steps, FRAMES / FRAME_RATE);
      const seen = odd ? [0, 1, 0] : [1, 0, 1];
      run(sheet.parentElement!, seen.map((opacity) => ({ opacity })), 2 / FRAME_RATE);
    });
    return () => running.forEach((animation) => animation.cancel());
  }, [moving, drawn]);
  return (
    <span ref={ref} className="flame lifted" style={{ left: x - 34, top: y - 41 }} aria-hidden="true">
      {(drawn ? [] : [STILL_FRAME, STILL_FRAME]).map((frame, i) => (
        <span key={i} className="flame-frame" style={{ opacity: i === 0 ? 1 : 0 }}>
          <span className="flame-sheet" style={{ transform: frameAt(frame) }} />
        </span>
      ))}
    </span>
  );
}
