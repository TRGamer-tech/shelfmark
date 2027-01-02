"use client";

// Books in a wooden bookcase, as in ui/components/Shelves.kt of the app: standing spine out
// with ornaments between them, standing face out, or as a plain list. Every row of books is
// a compartment of the bookcase, with the wall seen through its open back; in a wide window
// the bookcase is two, side by side. What stands in a compartment is worked out here (Room, in
// lib/room.ts): its depth is drawn from it, and its light is worked out from it (Space.tsx).

import Link from "next/link";
import { createContext, useContext, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import type { ReactNode } from "react";
import { today } from "@/lib/dates";
import type { FestivePhase } from "@/lib/festive";
import { BULB_COLOURS, CONFETTI_DEEP, FIREWORK_NAMES, bulbsFor, confettiFor, festivePhase } from "@/lib/festive";
import type { BookFormat, OrnamentKind } from "@/lib/model";
import { ornamentSpec } from "@/lib/ornaments";
import { tiltOf } from "@/lib/paper";
import type { Room, Standing } from "@/lib/room";
import { BOOK_FACE_DEPTH, TUCKED, depthOf, eyeAcross, footprint, isBook, pulledOut, showsRight, sideColour, sideFaces, topPlanes } from "@/lib/room";
import { TWINKLES, TWINKLE_PERIODS } from "@/lib/roomlights";
import type { ShelfThing } from "@/lib/shelf";
import { LEATHER_BANDS, arrange, bookColor, faceOutSize, leanOf, ornamentSize, packRows, spineHeight, spineLook, spineStyle, spineText, spineWidth, thingHeight, thingWidth } from "@/lib/shelf";
import type { CaseLayout } from "@/lib/wood";
import { CASE, TIMBER, boardSeed, caseCount, caseWidth, casesFor, compartmentHeight, cutsOf, rowHeight, rowRoom } from "@/lib/wood";
import { BookCover } from "./BookCover";
import { ChosenMark, useChosen, useChosenAmong, useSelecting } from "./choosing";
import { useI18n } from "./i18n";
import { measureSpine, useFontsReady } from "./measure";
import { NearbyArea, useNear } from "./nearby";
import { Flame, OrnamentView, ornamentLabelKey } from "./Ornaments";
import { Slip } from "./paper/papers";
import { BrassLabel, Knob } from "./paper/press";
import { follow, twinkleFrames, useRoom, useSpace } from "./Space";

/** Anything that can stand on a shelf: one of my books or a friend's. */
export interface ShelfItem {
  key: number;
  title: string;
  authors: string;
  cover: string | null;
  pageCount: number;
  format: BookFormat | string;
  /** Colour of a small ribbon, e.g. for "currently reading" or "available to borrow". */
  ribbon?: string | null;
  /** Where a click leads. Without it [onClick] of the shelf is called, and without that the book just stands there. */
  href?: string;
  /** A paper label at the foot of the spine, as library books carry their shelfmark. */
  label?: string;
  /** For a book that works as a switch: whether it is the one taken off the shelf. */
  pressed?: boolean;
  /**
   * For a book that is away (lib/away.ts): the words for it, "Lent to Bo". The book is
   * then drawn see-through with a dashed outline, and the words are said with its title.
   */
  away?: string | null;
  /** In the spine view the book shows its cover instead of its spine. */
  faceOut?: boolean;
  /** Whether the reader can turn the book from the shelf (spine out or face out). */
  turnable?: boolean;
  /** The list of the reader's own the book stands on here. Without it, it stands on the shelf of its status. */
  listId?: number;
}

/** A run of books under one heading, e.g. everything on the "Reading" list. */
export interface ShelfSection {
  key: string;
  items: ShelfItem[];
  /** Heading above the shelf, or null for a shelf without one. */
  title?: string | null;
  /** Opens just this list when the heading is clicked. */
  onOpen?: (() => void) | null;
  /** Ornaments on this shelf, each standing after the given number of books. Only the spine view shows them. */
  ornaments?: { position: number; kind: OrnamentKind | string }[];
  /** Opens the dialog for choosing ornaments. */
  onDecorate?: (() => void) | null;
  /** Shown on the bare board when the shelf has nothing on it. Without it an empty shelf is not drawn at all. */
  emptyHint?: string | null;
}

interface ShelfProps {
  sections: ShelfSection[];
  onClick?: (item: ShelfItem) => void;
  /**
   * Turns a book of the spine view to show its cover, or its spine again: by the context
   * menu (a right click, the context menu key, Shift+F10) or a long press on a touch screen.
   */
  onTurn?: (item: ShelfItem) => void;
  /** Sections side by side where there is room, like the bays of a bookcase. */
  grouped?: boolean;
  lively?: boolean;
}

/**
 * The phase of the festive season the shelves below are in (lib/festive.ts), or null: in the
 * christmas phase the boards carry fairy lights, on New Year's Eve and New Year's Day
 * confetti. Whoever draws a shelf decides it: the library from the reader's calendar day and
 * their switch, the front page from the day alone.
 */
const Festive = createContext<FestivePhase | null>(null);

export function FestiveShelves({ phase, children }: { phase: FestivePhase | null; children: ReactNode }) {
  return <Festive.Provider value={phase}>{children}</Festive.Provider>;
}

/**
 * The phase of the festive season today, as the browser's calendar has it. Null until the
 * browser has taken over: a page the server drew, perhaps weeks ago, never decides it, so
 * the lights of a page built in December are not still up in February.
 */
export function useFestivePhase(): FestivePhase | null {
  const [phase, setPhase] = useState<FestivePhase | null>(null);
  useEffect(() => setPhase(festivePhase(today())), []);
  return phase;
}

/**
 * A string of fairy lights along the front edge of a board: a thin wire and small bulbs below the
 * books, never on them. Only drawn, and only seen: a screen reader does not hear it and nothing on
 * it can be clicked. On a lively shelf the bulbs breathe slowly, in two groups that are never in
 * step, and the edge of the board with them (lib/roomlights.ts); everywhere else they glow.
 */
function FairyLights({ number }: { number: number }) {
  const ref = useRef<HTMLDivElement>(null);
  const space = useSpace();
  const moving = space?.setting.moving ?? false;
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    setWidth(element.offsetWidth);
    const observer = new ResizeObserver(([entry]) => setWidth(Math.round(entry.contentRect.width)));
    observer.observe(element);
    return () => observer.disconnect();
  }, []);
  const bulbs = useMemo(() => (width > 0 ? bulbsFor(width, number) : []), [width, number]);
  const lit = bulbs.length > 0;
  useEffect(() => {
    if (!moving || !lit) return;
    const groups = Array.from(ref.current?.querySelectorAll<HTMLElement>(".fairy-group") ?? []);
    groups.forEach((group, n) => follow(group, twinkleFrames, TWINKLE_PERIODS[n]));
    return () => groups.forEach((group) => group.getAnimations().forEach((animation) => animation.cancel()));
  }, [moving, lit]);
  // The wire sags a little between the bulbs it carries.
  const wire = lit ? bulbs.reduce((path, bulb, index) => {
    const x = bulb.at * width;
    if (index === 0) return `M0 3 Q${(x / 2).toFixed(1)} 6 ${x.toFixed(1)} 5`;
    const before = bulbs[index - 1].at * width;
    return `${path} Q${((before + x) / 2).toFixed(1)} 9 ${x.toFixed(1)} 5`;
  }, "") + ` Q${((bulbs[bulbs.length - 1].at * width + width) / 2).toFixed(1)} 6 ${width} 3` : "";
  return (
    <div ref={ref} className="fairy-lights" aria-hidden="true" data-testid="fairy-lights">
      {width > 0 ? (
        <svg className="fairy-wire" width={width} height={12} viewBox={`0 0 ${width} 12`} focusable="false">
          <path d={wire} />
        </svg>
      ) : null}
      {Array.from({ length: TWINKLES }, (_, group) => (
        <span key={group} className="fairy-group">
          {bulbs.map((bulb, index) =>
            bulb.group === group ? <span key={index} className={`fairy-bulb fairy-bulb-${bulb.colour % BULB_COLOURS}`} style={{ left: `${(bulb.at * 100).toFixed(3)}%` }} /> : null,
          )}
        </span>
      ))}
    </div>
  );
}

/**
 * Confetti on the top of a board on New Year's Eve and New Year's Day: paper strips and dots
 * in the colours of the fireworks and white. It lies still on the floor of its compartment, the
 * same on every drawing, as it fell there: [seed] is the board's own (lib/wood.ts, boardSeed). It
 * is part of the floor, so the books stand on it and hide some of it. Only drawn, and only seen: a
 * screen reader does not hear it and nothing on it can be clicked.
 */
function Confetti({ seed, width }: { seed: number; width: number }) {
  const newYear = useContext(Festive) === "newYear";
  const pieces = useMemo(() => (newYear ? confettiFor(width, seed) : []), [newYear, width, seed]);
  if (!newYear) return null;
  const colour = (index: number) => (index < FIREWORK_NAMES.length ? `var(--firework-${FIREWORK_NAMES[index]})` : "var(--confetti-white)");
  return (
    <svg className="confetti" data-testid="confetti" width={width} height={CONFETTI_DEEP} viewBox={`0 0 ${width} ${CONFETTI_DEEP}`} focusable="false" aria-hidden="true">
      {pieces.map((piece, index) => {
        // White has a fine edge, so that it is seen on light wood.
        const style = { fill: colour(piece.colour), stroke: piece.colour === 4 ? "var(--confetti-edge)" : "none" };
        const at = `translate(${(piece.at * width).toFixed(1)} ${piece.deep.toFixed(1)})`;
        return piece.kind === "dot" ? (
          <ellipse key={index} className="confetto" rx={1.5} ry={2.2} transform={at} style={style} />
        ) : (
          <rect key={index} className="confetto" x={-2} y={-2.6} width={4} height={5.2} transform={`${at} skewX(${piece.angle.toFixed(1)})`} style={style} />
        );
      })}
    </svg>
  );
}

/**
 * The width of an element, kept up to date as the window changes. Zero until it is known.
 * It is the width the element is laid out with: a shelf that is drawn larger or smaller
 * than life (as on the front page) still packs its books by its own measure.
 */
function useWidth<T extends HTMLElement>(): [React.RefObject<T | null>, number] {
  const ref = useRef<T | null>(null);
  const [width, setWidth] = useState(0);
  // Before anything is painted: the bookcase is there in the first frame its page is.
  useLayoutEffect(() => {
    const element = ref.current;
    if (!element) return;
    // In whole pixels both times, rounded down. Many screens have fractions of them, and two numbers for one width would draw all
    // compartments twice, with other shapes and other light each time.
    const look = () => setWidth(Math.floor(parseFloat(getComputedStyle(element).width)) || 0);
    look();
    const observer = new ResizeObserver(look);
    observer.observe(element);
    return () => observer.disconnect();
  }, []);
  return [ref, width];
}

/**
 * A board of the bookcase, seen from the front: the edge of the board the row above stands on.
 * Until 26 December the lights hang from it. It is the one with this [number] in its bookcase.
 * [plain] is the small board of the sign-in page, which stands in no bookcase.
 */
export function ShelfBoard({ number = 0, plain = false }: { number?: number; plain?: boolean }) {
  const lights = useContext(Festive) === "christmas";
  if (plain) {
    return (
      <>
        <div className="board-plain" aria-hidden="true" />
        <div className="board-shadow" aria-hidden="true" />
      </>
    );
  }
  return (
    <div className="board" aria-hidden="true">
      {lights ? <FairyLights number={number} /> : null}
    </div>
  );
}

const px = (v: number) => `${Math.round(v * 100) / 100}px`;
const NO_BOOKS: (number | null)[] = [];

/** Where the wood of a compartment is cut (lib/wood.ts, cutsOf), for the stylesheet. */
function woodOf(n: number): React.CSSProperties {
  const cuts = cutsOf(n);
  const deep = 186;
  return {
    "--ceiling": `${px(-cuts.ceiling.along)} ${px(-cuts.ceiling.strip * deep)}`,
    "--floor": `${px(-cuts.floor.along)} ${px(-cuts.floor.strip * deep)}`,
    "--sides": px(-cuts.left.along),
    "--board": `${px(-cuts.board.along)} ${px(-cuts.board.strip * TIMBER.boards.high)}`,
  } as React.CSSProperties;
}

/**
 * The shadows of the books on the wall behind them, and of everything on the floor: the light of
 * the room comes from the upper left, so they lie to the right. A book that is away throws none.
 */
function WallShadows({ room }: { room: Room }) {
  return (
    <span className="wall-shadows">
      {room.things.map((thing, i) => (isBook(thing) && !thing.away ? <span key={i} style={{ left: thing.x + 16, width: thing.w, height: Math.max(0, thing.h - 14) }} /> : null))}
    </span>
  );
}

function FloorShadows({ room }: { room: Room }) {
  // Seen from below the floor, as its element is: the front edge at the head of the picture.
  const at = (x: number, deep: number) => `${x.toFixed(1)} ${deep.toFixed(1)}`;
  const shapes = room.things
    .filter((thing) => !thing.away)
    .map((thing) => {
      const b = footprint(thing);
      return `M${at(b.x0 - 1, b.d0 - 8)}L${at(b.x1 + 6, b.d0 - 5)}L${at(b.x1 + 13, b.d1)}L${at(b.x0 + 4, b.d1)}Z`;
    });
  if (shapes.length === 0) return null;
  return (
    <svg className="floor-shadows" width={room.wide} height={186} viewBox={`0 0 ${room.wide} 186`} focusable="false">
      <defs>
        <filter id="soft-floor" x="-10%" y="-20%" width="120%" height="140%">
          <feGaussianBlur stdDeviation="3 9" />
        </filter>
      </defs>
      <g filter="url(#soft-floor)">
        {shapes.map((d, i) => (
          <path key={i} d={d} />
        ))}
      </g>
    </svg>
  );
}

/**
 * The top and the side of a book that can be seen, as far behind its front as it is deep. [books]
 * are the ids of the books, by their places: those that are chosen are pulled out of the row, and
 * their depth with them, here and in the scene (Space.tsx). Nothing else of the compartment is
 * drawn anew for that.
 */
function Depth({ room: still, books }: { room: Room; books: (number | null)[] }) {
  const ref = useRef<HTMLDivElement>(null);
  const space = useSpace();
  const chosen = useChosenAmong(books);
  const out = useMemo(() => new Set(chosen === "" ? [] : chosen.split(" ").map(Number)), [chosen]);
  const standing = books.join();
  useLayoutEffect(() => {
    const element = ref.current?.closest<HTMLElement>(".room");
    if (element) space?.pull(element, out, standing);
  }, [space, out, standing]);
  const room = pulledOut(still, out);
  const { things } = room;
  // The top of a book lies in the plane of its height, from the front edge of it on.
  const top = (thing: Standing, left: number) => ({ left: left + TUCKED, width: thing.w - 2 * TUCKED, top: BOOK_FACE_DEPTH - depthOf(thing), "--book": thing.colour }) as React.CSSProperties;
  const side = (thing: Standing, right: boolean) => ({ width: depthOf(thing), "--book": sideColour(thing, right) }) as React.CSSProperties;
  const topClass = (thing: Standing) => `book-top${thing.kind === "cover" ? " cover-top" : ""}`;
  const up = (thing: Standing) => (thing.up ? " plane-pulled" : "");
  return (
    <div ref={ref} className="depth" aria-hidden="true">
      {sideFaces(room).map(({ book, right }) => {
        const thing = things[book];
        return <span key={`s${book}`} className={`plane plane-side ${right ? "plane-right" : "plane-left"}${up(thing)}`} data-side={book} style={{ left: right ? thing.x + thing.w - TUCKED : thing.x + TUCKED - depthOf(thing), bottom: thing.up ?? 0, height: thing.h, ...side(thing, right) }} />;
      })}
      {topPlanes(room).flatMap(({ high, books: heads }) => {
        // One that is pulled out has a plane of its own, that comes up with it (globals.css).
        const own = heads.filter((book) => things[book].up);
        const resting = heads.filter((book) => !things[book].up);
        return [...(resting.length > 0 ? [resting] : []), ...own.map((book) => [book])].map((group) => (
          <span key={group === resting ? `t${high}` : `u${group[0]}`} className={`plane plane-top${up(things[group[0]])}`} style={{ bottom: high }}>
            {group.map((book) => (
              <i key={book} className={topClass(things[book])} data-top={book} style={top(things[book], things[book].x)} />
            ))}
          </span>
        ));
      })}
      {things.map((thing, i) => {
        if (thing.lean === 0 || thing.away) return null;
        // A leaning book leans with all its faces.
        const turn = `rotate(${(-thing.lean * 180) / Math.PI}deg)`;
        const right = showsRight(room, thing);
        const bottom = thing.up ?? 0;
        return (
          <span key={`l${i}`} style={{ display: "contents" }}>
            <span className={`plane plane-side ${right ? "plane-right" : "plane-left"} plane-leaning${up(thing)}`} data-side={i} style={{ left: right ? thing.x : thing.x - depthOf(thing), bottom, height: thing.h, transform: `${turn} ${right ? `translateX(${px(thing.w - TUCKED)}) rotateY(90deg)` : `translateX(${px(TUCKED)}) rotateY(-90deg)`}`, ...side(thing, right) }} />
            <span className={`plane plane-top plane-leaning${up(thing)}`} style={{ left: thing.x, bottom, width: thing.w, transform: `${turn} translateY(${px(-thing.h)}) rotateX(90deg)` }}>
              <i className={topClass(thing)} data-top={i} style={top(thing, 0)} />
            </span>
          </span>
        );
      })}
    </div>
  );
}

/**
 * One compartment of the bookcase: under the board above it (or the crown), its heading on a
 * label of brass at the top left and the knob that decorates it at the top right, the row of books
 * standing on the board below, and the front of that board. It is an open box as deep as the case,
 * with the wall at its back (globals.css, "the bookcase"; Space.tsx). [room] is its size and what
 * stands in it; it is as high as that says, so that everything about it is known before it is drawn.
 * [books] are the ids of the books in it by their places, null for an ornament.
 *
 * Of one that is [far] from the screen (nearby.tsx) there is only its height and what is in its row. What is in the row stays
 * the same elements when it comes near: whoever is at a book with the keyboard is still there then.
 */
function Compartment({ room, seed, books = NO_BOOKS, heading, rowClass, rowTestId, far = false, children }: { room: Room; seed: number; books?: (number | null)[]; heading?: ReactNode; rowClass: string; rowTestId?: string; far?: boolean; children?: ReactNode }) {
  const ref = useRef<HTMLDivElement>(null);
  useRoom(ref, far ? null : room, seed);
  if (far) {
    return (
      <div className="compartment">
        {heading}
        <div ref={ref} className="room" style={{ height: room.high }}>
          {null}
          {null}
          {null}
          {null}
          {null}
          <div className="stand">
            {null}
            <div className={`shelf-row ${rowClass}`}>{children}</div>
          </div>
          {null}
        </div>
        <div className="board" aria-hidden="true" />
      </div>
    );
  }
  return (
    <div className="compartment" style={woodOf(room.number)}>
      {/* Its frame reaches over the side panel of the bookcase, so it is not within the opening, which cuts off what does. */}
      {heading}
      <div ref={ref} className="room" style={{ height: room.high, "--eye": px(room.eye) } as React.CSSProperties}>
        <div className="face face-wall" aria-hidden="true">
          <span className="wall-shade" />
          <WallShadows room={room} />
          <span className="wall-light" data-light="wall" />
        </div>
        <div className="face face-ceiling" aria-hidden="true">
          <span className="face-light" data-light="ceiling" />
        </div>
        <div className="face face-floor" aria-hidden="true">
          <Confetti seed={seed} width={room.wide} />
          <FloorShadows room={room} />
          <span className="dark" />
          <span className="face-light" data-light="floor" />
        </div>
        {/* Only the side that faces the eye is ever seen: with two bookcases, one of them. */}
        {room.eye > 0 ? <div className="face face-left" data-light="left" aria-hidden="true" /> : null}
        {room.eye < room.wide ? <div className="face face-right" data-light="right" aria-hidden="true" /> : null}
        <div className="stand">
          <Depth room={room} books={books} />
          <div className={`shelf-row ${rowClass}`} data-testid={rowTestId}>
            {children}
          </div>
        </div>
        {room.things.map((thing, i) => {
          if (thing.ornament !== "CANDLE") return null;
          const [x, y] = ornamentSpec("CANDLE")!.light!;
          return <Flame key={i} x={thing.x + x} y={room.high - thing.h + y} />;
        })}
      </div>
      <ShelfBoard number={room.number} />
    </div>
  );
}

/**
 * A bookcase: the crown on top, a side panel left and right that runs down to the floor,
 * its compartments between them, one under the other, and the plinth at the foot, with a
 * soft shadow on the wall below. All of it is only drawn: a screen reader hears the books.
 */
function Case({ children }: { children: ReactNode }) {
  return (
    <div className="case">
      <div className="case-crown" aria-hidden="true" />
      <div className="case-body">
        <span className="case-side case-side-left" aria-hidden="true" />
        <span className="case-side case-side-right" aria-hidden="true" />
        {children}
        <div className="case-plinth" aria-hidden="true" />
      </div>
    </div>
  );
}

/** A bookcase of one compartment, for a few ornaments that stand by themselves (the empty library). */
export function SmallCase({ kinds, lively, rowClass = "", rowTestId }: { kinds: OrnamentKind[]; lively: boolean; rowClass?: string; rowTestId?: string }) {
  const [ref, width] = useWidth<HTMLDivElement>();
  const wide = width - 2 * CASE.side;
  const sizes = kinds.map(ornamentSize);
  const gap = 10;
  let x = (wide - sizes.reduce((sum, [w]) => sum + w, gap * (sizes.length - 1))) / 2;
  const things = sizes.map(([w, h], i): Standing => {
    const thing = { kind: "deco", x, w, h, lean: 0, away: false, ornament: kinds[i] } as const;
    x += w + gap;
    return thing;
  });
  const high = compartmentHeight(CASE.rowLeast, 0) - CASE.boardFront;
  const room: Room = { number: 0, wide, high, below: 0, eye: wide / 2, things };
  return (
    <div ref={ref} className="bookcase bookcase-small">
      {width > 0 ? (
        <Case>
          <Compartment room={room} seed={0} rowClass={rowClass} rowTestId={rowTestId}>
            {kinds.map((kind, i) => (
              <OrnamentView key={kind} kind={kind} at={i} lively={lively} decorative />
            ))}
          </Compartment>
        </Case>
      ) : null}
    </div>
  );
}

/** From so many compartments on a shelf is long: fewer are hardly more than what is drawn around the screen anyway. */
const LONG = 36;

/** Whether the compartment at a [place] is drawn, and whether its books come to their places before the eyes of the reader, as they do when the page is opened. One the reader comes to later has them already. The topmost is always drawn: the whole room is measured from it (Space.tsx). */
function useDrawn(place: Omit<Place, "seed">): { near: boolean; settle: string } {
  const near = useNear(place.below, place.high + CASE.boardFront) || place.number === 0;
  const [first] = useState(near);
  return { near, settle: first ? "settle" : "" };
}

/** An ornament far from the screen: its name. */
function FarOrnament({ kind }: { kind: OrnamentKind | string }) {
  const { t } = useI18n();
  return ornamentSpec(kind) ? <span data-ornament={kind} role="img" aria-label={t(ornamentLabelKey(kind))} /> : <span data-ornament={kind} aria-hidden="true" />;
}

/** The compartment of the shelf [key] that holds the place behind so many [books], as far as it is on the page. An ornament that stands first in a compartment belongs behind the last book of the one before. */
export function compartmentOf(key: string, books: number): HTMLElement | null {
  let before = 0;
  let found: HTMLElement | null = null;
  for (const compartment of document.querySelectorAll<HTMLElement>(`[data-shelf="${CSS.escape(key)}"] .compartment`)) {
    const row = compartment.querySelector(".shelf-row");
    if (!found || before < books || (before === books && row?.firstElementChild?.matches("[data-ornament]"))) found = compartment;
    before += row?.querySelectorAll(":scope > a, :scope > button, :scope > .still, .cover-slot").length ?? 0;
  }
  return found;
}

/**
 * The heading of a shelf: its name, how many books stand on it, and the knob that decorates it. The name is typed for a
 * list that is always there, and written by hand for one of the reader's own. While books are chosen neither of the two
 * does anything: a tap that misses a book must not lead away.
 */
function Heading({ section, decorate }: { section: ShelfSection; decorate: boolean }) {
  const { t } = useI18n();
  const selecting = useSelecting();
  if (!section.title) return null;
  const knob = decorate && section.onDecorate ? section.onDecorate : null;
  const label = { own: section.key.startsWith("list_"), count: section.items.length };
  return (
    <div className={knob ? "shelf-heading" : "shelf-heading shelf-heading-plain"} data-testid={`shelf-${section.key}`}>
      <h2>
        {section.onOpen ? (
          <BrassLabel {...label} onClick={section.onOpen} disabled={selecting}>
            {section.title}
          </BrassLabel>
        ) : (
          <BrassLabel {...label}>{section.title}</BrassLabel>
        )}
      </h2>
      {knob ? <Knob label={`${t("ornament_title")}: ${section.title}`} onClick={knob} disabled={selecting} data-testid={`decorate-${section.key}`} /> : null}
    </div>
  );
}

/** How long a finger rests on a book before it turns, in milliseconds. */
const LONG_PRESS_MS = 550;
/** A finger that moves further than this, in pixels, scrolls the page and turns nothing. */
const LONG_PRESS_SLACK = 10;

/**
 * Turning a book from the shelf: the context menu (a right click, the context menu key,
 * Shift+F10, and on Android a long press, which opens it too) and, where a long press
 * opens no context menu, a long press of its own. One turn per gesture: whatever comes in
 * right behind a turn belongs to the same gesture, and the click that ends a long press
 * does not open the book.
 */
function useTurning(item: ShelfItem, onTurn?: (item: ShelfItem) => void) {
  const latest = useRef({ item, onTurn });
  latest.current = { item, onTurn };
  const turnedAt = useRef(0);
  const press = useRef<{ timer: number; x: number; y: number } | null>(null);
  useEffect(
    () => () => {
      if (press.current) window.clearTimeout(press.current.timer);
    },
    [],
  );
  if (!onTurn || !item.turnable) return {};
  const turn = () => {
    if (Date.now() - turnedAt.current < 800) return;
    turnedAt.current = Date.now();
    // A book that is turned is wider or narrower, and may move to the next row, where it is
    // drawn anew. The keyboard stays with it: the same book in the same place of the page.
    const active = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    const href = active?.closest(".bookcase") ? active.getAttribute("href") : null;
    const same = (address: string) => Array.from(document.querySelectorAll<HTMLElement>(".bookcase a")).filter((link) => link.getAttribute("href") === address);
    const place = href ? same(href).indexOf(active as HTMLElement) : -1;
    latest.current.onTurn?.(latest.current.item);
    if (href && place >= 0) {
      requestAnimationFrame(() =>
        requestAnimationFrame(() => {
          if (!active?.isConnected) same(href)[place]?.focus();
        }),
      );
    }
  };
  const release = () => {
    if (press.current) window.clearTimeout(press.current.timer);
    press.current = null;
  };
  return {
    onContextMenu: (event: React.MouseEvent) => {
      event.preventDefault();
      turn();
    },
    onKeyDown: (event: React.KeyboardEvent) => {
      // Some browsers open no context menu for the key on a link. Then the key itself turns the book.
      if (event.key === "ContextMenu" || (event.key === "F10" && event.shiftKey)) {
        event.preventDefault();
        turn();
      }
    },
    onPointerDown: (event: React.PointerEvent) => {
      if (event.pointerType !== "touch") return;
      release();
      press.current = { timer: window.setTimeout(turn, LONG_PRESS_MS), x: event.clientX, y: event.clientY };
    },
    onPointerMove: (event: React.PointerEvent) => {
      if (press.current && Math.hypot(event.clientX - press.current.x, event.clientY - press.current.y) > LONG_PRESS_SLACK) release();
    },
    onPointerUp: release,
    onPointerCancel: release,
    onClickCapture: (event: React.MouseEvent) => {
      if (Date.now() - turnedAt.current < 800) {
        event.preventDefault();
        event.stopPropagation();
      }
    },
  };
}

/** What a book on the shelf is: a link to its page, a button that opens something, or simply a book. */
function Clickable({
  item,
  onClick,
  onTurn,
  className,
  style,
  children,
  testId,
}: {
  item: ShelfItem;
  onClick?: (item: ShelfItem) => void;
  onTurn?: (item: ShelfItem) => void;
  className: string;
  style?: React.CSSProperties;
  children: ReactNode;
  testId?: string;
}) {
  // A book that is away says so, to whoever hears the page and to whoever rests the pointer on it.
  const name = item.away ? `${item.title}, ${item.away}` : item.title;
  const { chosen, box } = useChosen(item.key);
  const look = [className, item.away ? "away" : "", chosen ? "chosen" : ""].filter((c) => c !== "").join(" ");
  const turning = useTurning(item, onTurn);
  if (item.href) {
    return (
      <Link href={item.href} prefetch={false} className={look} style={style} aria-label={name} title={name} data-testid={testId} data-away={item.away ?? undefined} {...(box ?? turning)}>
        {children}
        {chosen ? <ChosenMark bookId={item.key} /> : null}
      </Link>
    );
  }
  if (!onClick) {
    // Nothing happens on a click, so it must not look or behave as if something did.
    return (
      <span className={`${look} still`} style={style} role="img" aria-label={name} title={name} data-testid={testId} data-away={item.away ?? undefined}>
        {children}
      </span>
    );
  }
  return (
    <button type="button" className={look} style={style} aria-label={name} title={name} aria-pressed={item.pressed} onClick={() => onClick(item)} data-testid={testId} data-away={item.away ?? undefined}>
      {children}
    </button>
  );
}

/** What is next to a book on its left, where the two touch: how high the lower of them is, and the colour that is seen between them. */
interface Crease {
  high: number;
  colour: string;
}

const creaseStyle = (crease: Crease | null): React.CSSProperties => (crease ? ({ "--crease": px(crease.high), "--beside": crease.colour } as React.CSSProperties) : {});

/**
 * A book of the spine view: its spine, or, turned face out, its cover. [at] is its place on the
 * board: the light that falls on it is painted onto it (Space.tsx). It is one link
 * either way, so that the focus stays on a book that is turned by keyboard. [thing] is how it
 * stands and what is written on it (standingOf). Far from the screen it has none, and is a link with its title.
 */
function Spine({ item, thing, at, onClick, onTurn, order, offset, crease, settle }: { item: ShelfItem; thing: Standing | undefined; at: number; onClick?: (item: ShelfItem) => void; onTurn?: (item: ShelfItem) => void; order: number; offset: number; crease: Crease | null; settle: string }) {
  if (!thing) {
    return (
      <Clickable item={item} onClick={onClick} onTurn={onTurn} className="far-book" testId={item.faceOut ? "face-out" : "spine"}>
        {item.title}
      </Clickable>
    );
  }
  // Called, not drawn as a component of its own: the link has to stay the same element.
  if (thing.kind === "cover") return faceOutOf(item, thing, at, order, settle, onClick, onTurn, crease);
  const material = thing.style!;
  const words = thing.words!;
  const look = spineLook(item.title, material);
  const leaning = thing.lean !== 0;
  const style = {
    width: thing.w,
    height: thing.h,
    color: look.ink,
    "--i": Math.min(order, 14),
    "--spine": look.color,
    ...creaseStyle(crease),
    // The last book of a shelf that is not full leans on its neighbour. The mark it carries while it is chosen stays upright.
    ...(leaning ? { marginLeft: offset, rotate: `${(-thing.lean * 180) / Math.PI}deg`, "--upright": `${(thing.lean * 180) / Math.PI}deg` } : {}),
  } as React.CSSProperties;
  const classes = ["spine", `spine-${material}`, look.foil ? "spine-foil" : "", settle, item.pressed ? "spine-out" : "", item.label ? "spine-marked" : "", crease ? "creased" : ""];
  return (
    <Clickable item={item} onClick={onClick} onTurn={onTurn} className={classes.filter((c) => c !== "").join(" ")} style={style} testId={leaning ? "leaning" : "spine"}>
      {/* The book itself, apart from the place it stands in: of a book that is away the place keeps its outline and the book is see-through. */}
      <span className="spine-body" data-book={at}>
        {/* Leather has raised bands between fine gold lines, cloth gold lines at head and tail, a jacket two printed bands, a paperback two creases (globals.css). */}
        {material === "leather" ? LEATHER_BANDS.map((at) => <span key={at} className="spine-rib" style={{ top: `${at * 100}%` }} />) : null}
        <span className="spine-shade" />
        <span className="spine-title" style={{ top: words.title.top, bottom: words.title.bottom, fontSize: words.title.size }} aria-hidden="true">
          {words.title.lines.map((line, i) => (
            <span key={i}>{line}</span>
          ))}
        </span>
        {words.author ? (
          <span className="spine-author" style={{ bottom: words.author.bottom, fontSize: words.author.size }} aria-hidden="true">
            {words.author.text}
          </span>
        ) : null}
        {item.label ? (
          <span className="spine-label" aria-hidden="true">
            {item.label}
          </span>
        ) : null}
        {item.ribbon ? <span className="ribbon" style={{ background: item.ribbon }} /> : null}
      </span>
    </Clickable>
  );
}

/**
 * A book of the spine view that shows its cover: as tall as its spine would be, upright,
 * with the ribbon of its list, and away when it is away.
 */
function faceOutOf(item: ShelfItem, thing: Standing, at: number, order: number, settle: string, onClick?: (item: ShelfItem) => void, onTurn?: (item: ShelfItem) => void, crease: Crease | null = null) {
  const style = { width: thing.w, height: thing.h, "--i": Math.min(order, 14), ...creaseStyle(crease) } as React.CSSProperties;
  return (
    <Clickable item={item} onClick={onClick} onTurn={onTurn} className={`face-out ${settle} ${item.pressed ? "spine-out" : ""} ${crease ? "creased" : ""}`} style={style} testId="face-out">
      {/* On a see-through book the ribbon can still be seen: it hangs over it, not on it. */}
      <BookCover title={item.title} authors={item.authors} url={item.cover} width={thing.w} height={thing.h} at={at} ribbon={item.away ? null : item.ribbon} />
      {item.away && item.ribbon ? <span className="ribbon" style={{ background: item.ribbon }} /> : null}
    </Clickable>
  );
}

/** How a book stands on its board at [x]: its size, its colour, what it is made of and what is written on it. */
function bookAt(item: ShelfItem, x: number, cover: { w: number; h: number } | null, lean: number): Standing {
  const away = !!item.away;
  // One that shows its cover is as deep as it is thick, and that is as wide as its spine.
  if (cover) return { kind: "cover", x, ...cover, lean: 0, away, deep: spineWidth(item.pageCount), colour: bookColor(item.title) };
  const [w, h] = [spineWidth(item.pageCount), spineHeight(item.title, item.format)];
  const style = spineStyle(item.title);
  const look = spineLook(item.title, style);
  const words = spineText({ title: item.title, authors: item.authors, width: w, height: h, marked: !!item.label }, measureSpine);
  return { kind: "spine", x, w, h, lean, away, colour: look.color, style, foil: look.foil, words, ...(item.label ? { labelled: true } : {}) };
}

/** The place of a compartment in its bookcase, before anything stands in it. */
type Place = Omit<Room, "things"> & { seed: number };

/** Where the things of a row stand, from the inner side of the bookcase, [inset] pixels in and [gap] apart. */
function standing(section: ShelfSection, row: ShelfThing[], lean: { angle: number; offset: number } | null): Standing[] {
  let x: number = CASE.spineInset;
  return row.map((thing, i): Standing => {
    const leans = lean !== null && i === row.length - 1;
    if (leans) x += lean.offset;
    let stands: Standing;
    if (thing.type === "deco") {
      const [w, h] = ornamentSize(thing.kind);
      stands = { kind: "deco", x, w, h, lean: 0, away: false, ornament: String(thing.kind) };
    } else {
      const item = section.items[thing.index];
      const [w, h] = thing.type === "face" ? faceOutSize(item.title, item.format) : [0, 0];
      stands = bookAt(item, x, thing.type === "face" ? { w, h } : null, leans ? (lean.angle * Math.PI) / 180 : 0);
    }
    x += stands.w + 2;
    return stands;
  });
}

/** The crease between a thing and the one before it: as high as the lower of two books that touch; none beside an ornament, a book that leans or one that is away. */
function creaseBefore(room: Room, at: number): Crease | null {
  const [before, thing] = [room.things[at - 1], room.things[at]];
  if (!before || !isBook(before) || !isBook(thing) || before.away || thing.away || thing.lean !== 0 || before.lean !== 0) return null;
  // Between them the eye sees the side of the one that is farther from it.
  return { high: Math.min(before.h, thing.h), colour: (showsRight(room, before) ? before : thing).colour ?? "#000" };
}

/** What stands on the shelves of a section in the spine view, in order: books spine out or face out, and ornaments. */
function thingsOf(section: ShelfSection): ShelfThing[] {
  const ornaments = section.ornaments ?? [];
  return arrange(
    section.items.length,
    ornaments.map((o) => o.position),
  ).map(([isBook, index]) =>
    isBook
      ? { type: section.items[index].faceOut ? "face" : "spine", index, title: section.items[index].title, pageCount: section.items[index].pageCount, format: section.items[index].format }
      : { type: "deco", index, kind: ornaments[index].kind },
  );
}

/** A section as its compartments: the rows its things fill, as [first, last] of [things], and how high each compartment is. */
interface Laid {
  section: ShelfSection;
  /** The width of the bookcase it was laid out for. */
  width: number;
  things: ShelfThing[];
  rows: [number, number][];
  heights: number[];
}

/** How high the heading of a section is: a button to decorate it makes it a little higher. */
const headingOf = (section: ShelfSection, decorate: boolean) => (!section.title ? 0 : decorate && section.onDecorate ? CASE.heading : CASE.headingPlain);

function laySpines(section: ShelfSection, width: number): Laid {
  const things = thingsOf(section);
  const rows = packRows(things.map(thingWidth), rowRoom(width), 2);
  const heights = rows.map(([first, last], index) => compartmentHeight(rowHeight(Math.max(...things.slice(first, last + 1).map(thingHeight))), index === 0 ? headingOf(section, true) : 0));
  // A shelf with nothing on it is one compartment with its heading and, where it has them, the words of an empty shelf.
  if (rows.length === 0) heights.push(compartmentHeight(CASE.rowLeast, headingOf(section, true)));
  return { section, width, things, rows, heights };
}

/** How many covers stand in a row of a bookcase of [width]: one per 112 pixels, three to eight. */
function coverColumns(width: number): number {
  return Math.min(8, Math.max(3, Math.floor(rowRoom(width, CASE.coverInset) / 112)));
}

/** How high a row of covers is in a bookcase of [width]: covers of two to three, 12 pixels apart. */
function coverRow(width: number): number {
  const columns = coverColumns(width);
  return rowHeight(((rowRoom(width, CASE.coverInset) - 12 * (columns - 1)) / columns) * 1.5);
}

function layCovers(section: ShelfSection, width: number): Laid {
  const columns = coverColumns(width);
  const rows: [number, number][] = [];
  for (let i = 0; i < section.items.length; i += columns) rows.push([i, Math.min(section.items.length, i + columns) - 1]);
  const heights = rows.map((_, index) => compartmentHeight(coverRow(width), index === 0 ? headingOf(section, false) : 0));
  if (rows.length === 0) heights.push(compartmentHeight(CASE.rowLeast, headingOf(section, false)));
  return { section, width, things: [], rows, heights };
}

/**
 * The shelves of a library as bookcases: one, or in a wide window two side by side, each
 * holding whole sections, the taller filled up with empty compartments so that both end at
 * the same floor. [draw] draws the compartments of a section, each at the place it gets.
 */
function Bookcases({ sections, grouped, testId, lay, filler, draw }: { sections: ShelfSection[]; grouped: boolean; testId: string; lay: (section: ShelfSection, width: number) => Laid; filler: (width: number) => number; draw: (laid: Laid, places: Place[]) => ReactNode }) {
  const [ref, width] = useWidth<HTMLDivElement>();
  // Once the fonts of the spines arrive their words are measured again.
  useFontsReady();
  const count = caseCount(width, grouped);
  const each = caseWidth(width, count);
  const laid = width > 0 ? sections.map((section) => lay(section, each)) : [];
  const fillerHeight = compartmentHeight(filler(each), 0);
  const heightOf = (l: Laid) => l.heights.reduce((sum, h) => sum + h, 0);
  const layout: CaseLayout = casesFor(laid.map(heightOf), count, fillerHeight);
  const wide = each - 2 * CASE.side;
  const totals = layout.columns.map((column, c) => column.reduce((sum, index) => sum + heightOf(laid[index]), layout.fillers[c] * fillerHeight));
  const tallest = Math.max(0, ...totals);
  // At New Year the rockets look for their places among all compartments (Fireworks.tsx).
  const long = useContext(Festive) !== "newYear" && laid.reduce((sum, l) => sum + l.heights.length, 0) > LONG;
  const cases = (
    <div ref={ref} className={count > 1 ? "bookcase bookcase-two" : "bookcase"} data-testid={testId} data-cases={width > 0 ? count : undefined}>
      {width > 0
        ? layout.columns.map((column, c) => {
            // The compartments of this bookcase from the top, each with its place. The last takes what room is left.
            const rooms = column.flatMap((index) => laid[index].heights.map((h, row) => ({ h, seed: boardSeed(laid[index].section.key, row) })));
            for (let f = 0; f < layout.fillers[c]; f++) rooms.push({ h: fillerHeight, seed: boardSeed(`filler${c}`, f) });
            let below = 0;
            const places = rooms.map(({ h, seed }, number): Place => {
              const high = h + (number === rooms.length - 1 ? tallest - totals[c] : 0) - CASE.boardFront;
              const place = { number, wide, high, below, eye: eyeAcross(c, count, wide, CASE.gap + 2 * CASE.side), seed };
              below += h;
              return place;
            });
            let next = 0;
            return (
              <Case key={c}>
                {column.map((index) => {
                  const own = places.slice(next, (next += laid[index].heights.length));
                  return (
                    <section key={laid[index].section.key} className="shelf-section" data-shelf={laid[index].section.key}>
                      {draw(laid[index], own)}
                    </section>
                  );
                })}
                {places.slice(next).map((place, f) => (
                  <Filler key={`filler${f}`} place={place} />
                ))}
              </Case>
            );
          })
        : null}
    </div>
  );
  return (
    <NearbyArea whole={ref} long={long}>
      {cases}
    </NearbyArea>
  );
}

/** An empty compartment that fills a bookcase up to the floor of the one beside it. */
function Filler({ place: { seed, ...place } }: { place: Place }) {
  return <Compartment room={{ ...place, things: [] }} seed={seed} far={!useDrawn(place).near} rowClass="shelf-row-filler" />;
}

/** The words of a shelf with nothing on it, on a slip of paper that lies in it. */
function EmptyCompartment({ section, place: { seed, ...place }, heading }: { section: ShelfSection; place: Place; heading: ReactNode }) {
  return (
    <Compartment room={{ ...place, things: [] }} seed={seed} heading={heading} rowClass="shelf-row-empty">
      {section.emptyHint ? (
        <Slip as="p" inside="9px 16px 11px" tilt={tiltOf(section.key)} className="empty-shelf-note" testId={`empty-shelf-${section.key}`}>
          {section.emptyHint}
        </Slip>
      ) : null}
    </Compartment>
  );
}

interface RowProps {
  laid: Laid;
  /** Which of its rows. */
  at: number;
  place: Place;
  heading: ReactNode;
  onClick?: (item: ShelfItem) => void;
}

function SpineRow({ laid, at, place: { seed, ...place }, heading, onClick, onTurn, lively }: RowProps & { onTurn?: (item: ShelfItem) => void; lively: boolean }) {
  const { section, things, rows } = laid;
  const { near, settle } = useDrawn(place);
  const row = things.slice(rows[at][0], rows[at][1] + 1);
  const lean = near ? leanOf(section.key, at, row, rowRoom(laid.width)) : null;
  const room: Room = { ...place, things: near ? standing(section, row, lean) : [] };
  return (
    <Compartment room={room} seed={seed} far={!near} books={row.map((thing) => (thing.type === "deco" ? null : section.items[thing.index].key))} heading={heading} rowClass="shelf-row-spines">
      {row.map((thing, position) => {
        const order = at * 3 + position;
        if (thing.type === "deco") {
          return near ? <OrnamentView key={`o${thing.index}`} kind={thing.kind} lively={lively} at={position} className={settle} style={{ "--i": Math.min(order, 14) } as React.CSSProperties} /> : <FarOrnament key={`o${thing.index}`} kind={thing.kind} />;
        }
        return <Spine key={`b${section.items[thing.index].key}`} item={section.items[thing.index]} thing={room.things[position]} at={position} onClick={onClick} onTurn={onTurn} order={order} offset={lean?.offset ?? 0} crease={near ? creaseBefore(room, position) : null} settle={settle} />;
      })}
    </Compartment>
  );
}

function SpineCompartments({ laid, places, onClick, onTurn, lively }: { laid: Laid; places: Place[]; onClick?: (item: ShelfItem) => void; onTurn?: (item: ShelfItem) => void; lively: boolean }) {
  const { section, rows } = laid;
  const heading = <Heading section={section} decorate />;
  if (rows.length === 0) return <EmptyCompartment section={section} place={places[0]} heading={heading} />;
  return rows.map((_, at) => <SpineRow key={at} laid={laid} at={at} place={places[at]} heading={at === 0 ? heading : null} onClick={onClick} onTurn={onTurn} lively={lively} />);
}

function CoverRow({ laid, at, place: { seed, ...place }, heading, onClick }: RowProps) {
  const { section, rows } = laid;
  const { near, settle } = useDrawn(place);
  const columns = coverColumns(laid.width);
  const w = (rowRoom(laid.width, CASE.coverInset) - 12 * (columns - 1)) / columns;
  const row = section.items.slice(rows[at][0], rows[at][1] + 1);
  const room: Room = { ...place, things: near ? row.map((item, column) => bookAt(item, CASE.coverInset + column * (w + 12), { w, h: w * 1.5 }, 0)) : [] };
  return (
    <Compartment room={room} seed={seed} far={!near} books={row.map((item) => item.key)} heading={heading} rowClass="shelf-row-covers">
      {row.map((item, column) => (
        <div key={item.key} className={`cover-slot ${settle}`} style={{ "--i": Math.min(at * 2 + column, 14) } as React.CSSProperties}>
          <Clickable item={item} onClick={onClick} className={near ? "cover-link" : "far-book"} testId="cover">
            {near ? <BookCover title={item.title} authors={item.authors} url={item.cover} width={w} at={column} ribbon={item.away ? null : item.ribbon} /> : item.title}
          </Clickable>
          {near && item.away && item.ribbon ? <span className="ribbon" style={{ background: item.ribbon }} /> : null}
        </div>
      ))}
      {Array.from({ length: near ? columns - row.length : 0 }, (_, i) => (
        <div key={`gap${i}`} />
      ))}
    </Compartment>
  );
}

function CoverCompartments({ laid, places, onClick }: { laid: Laid; places: Place[]; onClick?: (item: ShelfItem) => void }) {
  const { section, rows } = laid;
  const heading = <Heading section={section} decorate={false} />;
  if (rows.length === 0) return <EmptyCompartment section={section} place={places[0]} heading={heading} />;
  return rows.map(([first], at) => <CoverRow key={section.items[first].key} laid={laid} at={at} place={places[at]} heading={at === 0 ? heading : null} onClick={onClick} />);
}

/** Books standing spine out, the way they do on a real shelf. Needs no cover pictures at all. */
export function SpineShelf({ sections, onClick, onTurn, grouped = false, lively = true }: ShelfProps) {
  return (
    <Bookcases
      sections={sections}
      grouped={grouped}
      testId="spine-shelf"
      lay={laySpines}
      filler={() => CASE.fillerRow}
      draw={(laid, places) => <SpineCompartments laid={laid} places={places} onClick={onClick} onTurn={onTurn} lively={lively} />}
    />
  );
}

/** Books standing face out in the compartments of the bookcase, one run of compartments per section. */
export function CoverShelf({ sections, onClick, grouped = false }: ShelfProps) {
  return (
    <Bookcases
      sections={sections}
      grouped={grouped}
      testId="cover-shelf"
      lay={layCovers}
      filler={coverRow}
      draw={(laid, places) => <CoverCompartments laid={laid} places={places} onClick={onClick} />}
    />
  );
}
