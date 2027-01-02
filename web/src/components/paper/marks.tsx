"use client";

// What is drawn, stamped and pressed on paper: a word circled in red pencil, ticks, tally marks, the strokes
// of a highlighter, rubber stamps, the pages of a book as a bar, foil, seals and a bar code. The strokes come
// from lib/paper.ts and are the same in the app.

import { useId, useLayoutEffect, useRef, useState, useSyncExternalStore } from "react";
import type { CSSProperties, HTMLAttributes, ReactNode } from "react";
import { formatRating, nextRating } from "@/lib/libraryLogic";
import type { TextLine } from "@/lib/paper";
import { CIRCLE, HALF, HIGHLIGHTERS, PLUS, PLUS_CIRCLE, PLUS_DONE, TALLY_MOST, TICK, barCode, markerStrokes, sealSize, stampTilt, stampWorn, tallyMarks, tierText } from "@/lib/paper";
import { useI18n } from "../i18n";
import { Fitted, Hand } from "./light";

/** What stands in an element as text, for chance to begin with. */
const textOf = (children: ReactNode): string => (typeof children === "string" || typeof children === "number" ? String(children) : "");

// ---- red pencil ----

/** The circle itself, for something that says by its role that it is chosen. It is as large as what it stands in, which has to be positioned. */
export function PencilCircle() {
  return (
    <svg className="circle" viewBox="0 0 82 30" preserveAspectRatio="none" aria-hidden="true">
      <path d={CIRCLE} vectorEffect="non-scaling-stroke" />
    </svg>
  );
}

/**
 * A word circled in red pencil, while it is the one ([on]). The word stands in an element of its own, here and wherever else
 * the circle comes and goes: a browser that translates the page wraps every bare text into something of its own, and React
 * then finds no place to put the circle before it, and takes the page away.
 */
export function Circled({ on = true, className, children, ...rest }: { on?: boolean } & HTMLAttributes<HTMLSpanElement>) {
  return (
    <span className={className ? `circled ${className}` : "circled"} {...rest}>
      {on ? <PencilCircle /> : null}
      <span>{children}</span>
    </span>
  );
}

/** Words with a line of red pencil drawn below them. */
export function Underlined({ className, ...rest }: HTMLAttributes<HTMLSpanElement>) {
  return <span className={className ? `underlined ${className}` : "underlined"} {...rest} />;
}

/** The drawing of a box: empty, ticked, or half on, for something that is true of some and not of others. */
export function TickMark({ checked, half }: { checked: boolean; half?: boolean }) {
  return (
    <svg className="tick-mark" viewBox="0 0 19 19" aria-hidden="true">
      <rect x="1.5" y="3" width="13.5" height="13.5" />
      {half ? <path d={HALF} /> : checked ? <path d={TICK} /> : null}
    </svg>
  );
}

/** A plus in a circle, in red pencil: here goes something new. Once it is there, a tick stands in the circle ([done]). */
export function PencilPlus({ size = 34, done = false }: { size?: number; done?: boolean }) {
  return (
    <svg className="pencil-plus" viewBox="0 0 34 34" width={size} height={size} aria-hidden="true">
      <path d={PLUS_CIRCLE} vectorEffect="non-scaling-stroke" />
      <path d={done ? PLUS_DONE : PLUS} vectorEffect="non-scaling-stroke" />
    </svg>
  );
}

// ---- the pen of the reader ----

/** Tally marks for a number up to 30, above that the number by hand. [id] is what is counted: the same always gets the same strokes. */
export function Tally({ count, id = "", label, testId }: { count: number; id?: string | number; label?: string; testId?: string }) {
  if (count > TALLY_MOST) {
    return (
      <Hand size={21} weight={600} data-testid={testId}>
        {count}
      </Hand>
    );
  }
  const { path, width } = tallyMarks(count, id);
  return (
    <svg className="tally" width={width} height={19} viewBox={`0 0 ${width} 19`} role="img" aria-label={label ?? String(count)} data-testid={testId}>
      <path d={path} />
    </svg>
  );
}

/** Text marked with a highlighter, a stroke for every line. [colour] is one of the HIGHLIGHTERS (lib/paper.ts, highlighterOf), [id] decides how the hand went. */
export function Marked({ colour = HIGHLIGHTERS[0].marker, id, className, children, ...rest }: { colour?: string; id?: string | number } & Omit<HTMLAttributes<HTMLSpanElement>, "id">) {
  const block = useRef<HTMLSpanElement>(null);
  const words = useRef<HTMLSpanElement>(null);
  const [drawn, setDrawn] = useState<{ strokes: string; ends: string } | null>(null);
  const by = id ?? textOf(children);
  useLayoutEffect(() => {
    const [outer, inner] = [block.current, words.current];
    if (!outer || !inner) return;
    const draw = () => setDrawn(markerStrokes(linesOf(outer, inner), by));
    // Another width breaks the lines anew, and so does the typeface when it arrives, in a block as large as before.
    const watch = new ResizeObserver(draw);
    watch.observe(outer);
    document.fonts.addEventListener("loadingdone", draw);
    return () => {
      watch.disconnect();
      document.fonts.removeEventListener("loadingdone", draw);
    };
  }, [children, by]);
  return (
    <span ref={block} className={className ? `marked ${className}` : "marked"} {...rest}>
      {drawn ? (
        <svg aria-hidden="true" fill={colour}>
          <path d={drawn.strokes} opacity="0.74" />
          <path d={drawn.ends} opacity="0.28" />
        </svg>
      ) : null}
      <span ref={words}>{children}</span>
    </span>
  );
}

/**
 * The lines of a text as they lie in the block around it. The slip below may be turned (--tilt), and what the
 * browser measures then is the box around each turned line: it is turned back about the middle of the block,
 * which stays where it is.
 */
function linesOf(block: HTMLElement, words: HTMLElement): TextLine[] {
  const tilt = (parseFloat(getComputedStyle(block).getPropertyValue("--tilt")) || 0) * (Math.PI / 180);
  const [cos, sin, away] = [Math.cos(tilt), Math.sin(tilt), Math.abs(Math.sin(tilt))];
  const spread = cos * cos - away * away;
  const around = block.getBoundingClientRect();
  const [wide, high] = [block.offsetWidth, block.offsetHeight];
  // At what scale it is drawn: furniture grows with the window.
  const scale = wide > 0 ? (around.width * cos - around.height * away) / spread / wide : 1;
  const middle = { x: around.left + around.width / 2, y: around.top + around.height / 2 };
  const lines: TextLine[] = [];
  for (const rect of words.getClientRects()) {
    const [w, h] = [(rect.width * cos - rect.height * away) / spread / scale, (rect.height * cos - rect.width * away) / spread / scale];
    const [dx, dy] = [(rect.left + rect.width / 2 - middle.x) / scale, (rect.top + rect.height / 2 - middle.y) / scale];
    const [x, y] = [dx * cos + dy * sin + wide / 2, dy * cos - dx * sin + high / 2];
    const line = { left: x - w / 2, right: x + w / 2, top: y - h / 2, bottom: y + h / 2 };
    const last = lines.at(-1);
    // Words in italics within a line are boxes of their own.
    if (last && Math.abs(last.top - line.top) < 6) [last.left, last.right] = [Math.min(last.left, line.left), Math.max(last.right, line.right)];
    else if (w > 1) lines.push(line);
  }
  return lines;
}

// ---- rubber stamps ----

export type StampInk = "violet" | "red" | "blue";

/** A date or a few words from a rubber stamp. [boxed] ones have a frame around them. How crooked it is, in degrees, comes from what is stamped unless [tilt] says it. */
export function Stamp({ ink = "violet", boxed, size, tilt, className, style, children, ...rest }: { ink?: StampInk; boxed?: boolean; size?: number; tilt?: number } & HTMLAttributes<HTMLSpanElement>) {
  const text = textOf(children);
  const [x, y] = stampWorn(text);
  const own = { "--turn": `${tilt ?? stampTilt(text)}deg`, "--worn": `${Math.round(x)}px ${Math.round(y)}px`, ...(size === undefined ? {} : { "--size": size }), ...style } as CSSProperties;
  const classes = ["stamp", ink === "violet" ? "" : `stamp-${ink}`, boxed ? "stamp-boxed" : "", className ?? ""].filter(Boolean).join(" ");
  return (
    <span className={classes} style={own} {...rest}>
      {children}
    </span>
  );
}

/** "Ex Libris" and the reader's [name] in an oval: whose book it is. */
export function ExLibris({ name, tilt = -7, className, ...rest }: { name: string; tilt?: number } & HTMLAttributes<HTMLSpanElement>) {
  const { t } = useI18n();
  const [x, y] = stampWorn(`ex libris ${name}`);
  return (
    <span className={`stamp stamp-blue stamp-oval ${className ?? ""}`} style={{ "--turn": `${tilt}deg`, "--worn": `${Math.round(x)}px ${Math.round(y)}px` } as CSSProperties} {...rest}>
      <span>{t("ex_libris")}</span>
      <Fitted>{name}</Fitted>
    </span>
  );
}

// ---- how far a book is read ----

export interface PageBarProps {
  value: number;
  /** What it says to those who cannot see it. */
  label?: string;
  /** How high the pages are: 13 on a note, 25 on the page of a book. A low one for a line in a list has no ribbon. */
  high?: number;
  /** The colour of the cover around them. */
  cover?: string;
  /** What stands below it, clear of the ribbon: "Seite 301 von 904". */
  children?: ReactNode;
  /** What stands at the end of that line: "34 %". */
  end?: ReactNode;
  testId?: string;
}

/** The pages of a book as a bar: how far something is along. It takes the place of the old ProgressBar. */
export function PageBar({ value, label, high = 13, cover, children, end, testId }: PageBarProps) {
  const part = Number.isFinite(value) ? Math.min(1, Math.max(0, value)) : 0;
  return (
    <div className={high > 18 ? "page-bar page-bar-large" : "page-bar"} style={{ "--part": part, "--high": `${high}px`, ...(cover ? { "--cover": cover } : {}) } as CSSProperties}>
      <div className="page-bar-block" role="progressbar" aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(part * 100)} aria-label={label} data-testid={testId}>
        <span className="page-bar-read" />
        {high >= 10 ? <span className="page-bar-ribbon" /> : null}
      </div>
      {children === undefined && end === undefined ? null : (
        <BarWords part={part} end={end}>
          {children}
        </BarWords>
      )}
    </div>
  );
}

/** The line below a bar. Its words stand a little to the right of the ribbon, or before it where they do not fit there, and [end] at the far end as long as the ribbon does not hang over it. */
function BarWords({ part, end, children }: { part: number; end?: ReactNode; children?: ReactNode }) {
  const row = useRef<HTMLDivElement>(null);
  const words = useRef<HTMLSpanElement>(null);
  const last = useRef<HTMLSpanElement>(null);
  useLayoutEffect(() => {
    const [line, first] = [row.current, words.current];
    if (!line || !first) return;
    const place = () => {
      delete line.dataset.below;
      const [wide, long, far] = [line.clientWidth, first.offsetWidth, last.current ? last.current.offsetWidth : 0];
      const [at, beside, gap] = [part * wide, 0.05 * wide, far > 0 ? 8 : 0];
      const before = at - beside;
      let [from, farFrom] = [at + beside, wide - far];
      if (from + long + gap + far > wide) {
        const over = farFrom < at + 8;
        from = before - long - (over ? gap + far : 0);
        if (over) farFrom = before - far;
      }
      first.style.marginLeft = `${Math.max(0, from)}px`;
      if (last.current) last.current.style.marginLeft = `${Math.max(0, farFrom)}px`;
      if (from >= 0) return;
      for (const each of [first, last.current]) if (each) each.style.marginLeft = "";
      line.dataset.below = "";
    };
    place();
    const watch = new ResizeObserver(place);
    for (const each of [line, first, last.current]) if (each) watch.observe(each);
    return () => watch.disconnect();
  }, [part, children, end]);
  return (
    <div ref={row} className="page-bar-words">
      <span ref={words}>{children}</span>
      {end === undefined ? null : (
        <span ref={last} className="page-bar-end">
          {end}
        </span>
      )}
    </div>
  );
}

// ---- foil ----

/** Stars of gold foil, one to five with half steps, those not given pressed into the paper. It takes what RatingBar took, and is only read without [onChange]. */
export function Stars({ rating, size = 27, onChange }: { rating: number; size?: number; onChange?: (rating: number) => void }) {
  const { t, locale } = useI18n();
  const words = (stars: number) => t("rating_description", formatRating(stars, locale));
  return (
    <Foils
      kind="star"
      size={size}
      label={words(rating)}
      given={rating}
      // Tapping a star gives that many, tapping it again takes half a star off, a third time clears.
      press={onChange ? (star) => ({ label: words(nextRating(rating, star)), run: () => onChange(nextRating(rating, star)), testId: `star${star}` }) : undefined}
    />
  );
}

/** How hot a book is, in chillies of red foil. It takes what SpiceBar took. Tapping the level it has clears it. */
export function Chillies({ level, size = 19, onChange }: { level: number; size?: number; onChange?: (level: number) => void }) {
  const { t } = useI18n();
  const words = (chillies: number) => t("spice_description", chillies);
  return (
    <Foils
      kind="chilli"
      size={size}
      label={words(level)}
      given={level}
      press={onChange ? (i) => ({ label: words(level === i ? 0 : i), run: () => onChange(level === i ? 0 : i), testId: `spice${i}` }) : undefined}
    />
  );
}

function Foils({ kind, size, label, given, press }: { kind: "star" | "chilli"; size: number; label: string; given: number; press?: (n: number) => { label: string; run: () => void; testId: string } }) {
  const last = useRef(given);
  const more = given > last.current;
  last.current = given;
  const foil = (n: number) => {
    const on = given >= n ? "all" : given >= n - 0.5 ? "half" : undefined;
    return <span className={`foil foil-${kind} ${on && press && more ? "pop" : ""}`} data-on={on} />;
  };
  const all = [1, 2, 3, 4, 5];
  const style = { "--foil": size } as CSSProperties;
  if (!press) {
    return (
      <span className="foils" style={style} role="img" aria-label={label}>
        {all.map((n) => (
          <span key={n}>{foil(n)}</span>
        ))}
      </span>
    );
  }
  return (
    <span className="foils" style={style} role="group" aria-label={label}>
      {all.map((n) => {
        const { label: does, run, testId } = press(n);
        return (
          <button key={n} type="button" aria-label={does} onClick={run} data-testid={testId}>
            {foil(n)}
          </button>
        );
      })}
    </span>
  );
}

// ---- seals ----

/** A milestone of this [tier], 58 across: pressed in gold foil once it is [reached], before that into the paper without any. */
export function Seal({ tier, reached, testId }: { tier: number; reached: boolean; testId?: string }) {
  const { t } = useI18n();
  const text = tierText(tier);
  return (
    <span className="seal" role="img" aria-label={t(reached ? "milestone_reached" : "milestone_open", tier)} style={{ fontSize: sealSize(text) }} data-reached={reached ? "" : undefined} data-testid={testId}>
      {text}
    </span>
  );
}

// ---- bar codes ----

/** How many pixels of the screen there are to one of ours: a bar code is read by whole ones. */
function useSharpness(): number {
  return useSyncExternalStore(
    (changed) => {
      window.addEventListener("resize", changed);
      return () => window.removeEventListener("resize", changed);
    },
    () => window.devicePixelRatio || 1,
    () => 1,
  );
}

/**
 * [text] as a bar code that a reader of bar codes understands (Code 39), [high] pixels high. Its narrowest bar
 * is a little over half a pixel wide and always whole pixels of the screen, or it is as wide as [width] says.
 * It is not read out unless it gets a [label]: what it says stands beside it.
 */
export function BarCode({ text, high = 29, width, label, testId }: { text: string; high?: number; width?: number; label?: string; testId?: string }) {
  const id = useId();
  const sharpness = useSharpness();
  const code = barCode(text);
  const narrow = Math.max(1, Math.round(0.64 * sharpness)) / sharpness;
  return (
    <svg
      className="bar-code"
      width={width ?? code.width * narrow}
      height={high}
      viewBox={`0 0 ${code.width} 1`}
      preserveAspectRatio="none"
      shapeRendering="crispEdges"
      role={label ? "img" : undefined}
      aria-labelledby={label ? id : undefined}
      aria-hidden={label ? undefined : true}
      data-testid={testId}
    >
      {label ? <title id={id}>{label}</title> : null}
      <path d={code.path} />
    </svg>
  );
}
