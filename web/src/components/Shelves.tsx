"use client";

// Books in a wooden bookcase, as in ui/components/Shelves.kt of the app: standing spine out
// with ornaments between them, standing face out, or as a plain list. Every row of books is
// a compartment of the bookcase, with the wall seen through its open back; in a wide window
// the bookcase is two, side by side.

import Link from "next/link";
import { createContext, useContext, useEffect, useMemo, useRef, useState } from "react";
import type { ReactNode } from "react";
import { today } from "@/lib/dates";
import type { FestivePhase } from "@/lib/festive";
import { BOARD_TOP, BULB_COLOURS, CONFETTI_OVERHANG, FIREWORK_NAMES, bulbsFor, confettiFor, festivePhase } from "@/lib/festive";
import type { BookFormat, OrnamentKind } from "@/lib/model";
import type { ShelfThing } from "@/lib/shelf";
import { arrange, faceOutSize, leanOf, packRows, spineGradient, spineHeight, spineLook, spineStyle, spineText, spineWidth, thingHeight, thingWidth } from "@/lib/shelf";
import type { CaseLayout } from "@/lib/wood";
import { CASE, caseCount, caseWidth, casesFor, compartmentHeight, grainOffset, grainPlace, rowHeight, rowRoom } from "@/lib/wood";
import { BookCover } from "./BookCover";
import { Icon } from "./icons";
import { useI18n } from "./i18n";
import { measureSerif, useFontsReady } from "./measure";
import { OrnamentView } from "./Ornaments";
import { IconButton } from "./ui";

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
 * A string of fairy lights along the front edge of a board: a thin wire and small warm
 * bulbs below the books, never on them. Only drawn, and only seen: a screen reader does
 * not hear it and nothing on it can be clicked. The bulbs twinkle slowly and out of step
 * where movement is wanted (globals.css), and glow steadily everywhere else.
 */
function FairyLights() {
  const ref = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    setWidth(element.offsetWidth);
    const observer = new ResizeObserver(([entry]) => setWidth(Math.round(entry.contentRect.width)));
    observer.observe(element);
    return () => observer.disconnect();
  }, []);
  const bulbs = useMemo(() => (width > 0 ? bulbsFor(width) : []), [width]);
  // The wire sags a little between the bulbs it carries.
  const wire = bulbs.length > 0 ? bulbs.reduce((path, bulb, index) => {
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
      {bulbs.map((bulb, index) => (
        <span
          key={index}
          className={`fairy-bulb fairy-bulb-${bulb.colour % BULB_COLOURS}`}
          style={{ left: `${(bulb.at * 100).toFixed(3)}%`, "--p": `${bulb.period.toFixed(2)}s`, "--s": `${bulb.shift.toFixed(2)}s` } as React.CSSProperties}
        />
      ))}
    </div>
  );
}

/** The picture of a board's confetti, in pixels: from a little above the back of the board's top face (a piece lies at most a pixel behind it) down over its front edge. */
const CONFETTI_REACH = 1.5;
const CONFETTI_HEIGHT = CONFETTI_REACH + BOARD_TOP + CONFETTI_OVERHANG + 0.5;

/**
 * Confetti on the top of a board on New Year's Eve and New Year's Day: paper strips and dots
 * in the colours of the fireworks and white. It lies still, the same on every drawing, as it
 * fell on the board of its row: [seed] is the board's own, the one of its grain (lib/wood.ts,
 * grainOffset). The row draws it before its books, which stand on it and hide some of it
 * (globals.css). Only drawn, and only seen: a screen reader does not hear it and nothing on
 * it can be clicked.
 */
export function Confetti({ seed }: { seed: number }) {
  return useContext(Festive) === "newYear" ? <ConfettiPieces seed={seed} /> : null;
}

function ConfettiPieces({ seed }: { seed: number }) {
  const ref = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    setWidth(element.offsetWidth);
    const observer = new ResizeObserver(([entry]) => setWidth(Math.round(entry.contentRect.width)));
    observer.observe(element);
    return () => observer.disconnect();
  }, []);
  const pieces = useMemo(() => (width > 0 ? confettiFor(width, seed) : []), [width, seed]);
  const colour = (index: number) => (index < FIREWORK_NAMES.length ? `var(--firework-${FIREWORK_NAMES[index]})` : "var(--confetti-white)");
  return (
    <div ref={ref} className="confetti" aria-hidden="true" data-testid="confetti">
      {width > 0 ? (
        <svg width={width} height={CONFETTI_HEIGHT} viewBox={`0 ${-CONFETTI_REACH} ${width} ${CONFETTI_HEIGHT}`} focusable="false">
          {pieces.map((piece, index) => {
            // White has a fine edge, so that it is seen on light wood.
            const style = { fill: colour(piece.colour), stroke: piece.colour === 4 ? "var(--confetti-edge)" : "none" };
            const x = (piece.at * width).toFixed(1);
            const y = piece.y.toFixed(2);
            return piece.kind === "dot" ? (
              <circle key={index} className="confetto" cx={x} cy={y} r={1.5} style={style} />
            ) : (
              <rect key={index} className="confetto" x={-2} y={-1.25} width={4} height={2.5} transform={`translate(${x} ${y}) rotate(${piece.angle.toFixed(1)})`} style={style} />
            );
          })}
        </svg>
      ) : null}
    </div>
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
  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    setWidth(element.offsetWidth);
    const observer = new ResizeObserver(([entry]) => setWidth(entry.contentRect.width));
    observer.observe(element);
    return () => observer.disconnect();
  }, []);
  return [ref, width];
}

/**
 * A board of the bookcase, seen from the front: the edge of the board the row above stands
 * on (its top face, as deep as the eye sees it, is drawn at the foot of the row, its underside
 * at the top of the compartment below), with its grain cut at the place of its compartment
 * (globals.css, "the bookcase"). Until 26 December the lights hang from it.
 * The confetti of the New Year lies on its top, in the row (Confetti). [plain] is the small
 * board of the sign-in page, which stands in no bookcase.
 */
export function ShelfBoard({ plain = false }: { plain?: boolean }) {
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
      {lights ? <FairyLights /> : null}
    </div>
  );
}

/** Where the grain of a compartment's wood is cut, from its own seed (lib/wood.ts). */
function grainStyle(seed: number): React.CSSProperties {
  const place = grainPlace(seed);
  return { "--grain-x": `${place.x}px`, "--grain-y": `${place.y}px` } as React.CSSProperties;
}

/**
 * One compartment of the bookcase: under the board above it (or the crown), its heading on a
 * paper label at the top left and the button to decorate it at the top right, the row of
 * books standing on the board below, and the front of that board. The wall is seen through
 * its open back, darker inside (globals.css). The last compartment of a bookcase takes what
 * room is left, so that two bookcases side by side end at the same floor.
 */
function Compartment({ seed, last, heading, rowClass, rowTestId, children }: { seed: number; last: boolean; heading?: ReactNode; rowClass: string; rowTestId?: string; children?: ReactNode }) {
  return (
    <div className={last ? "compartment compartment-last" : "compartment"} style={grainStyle(seed)}>
      {heading}
      <div className={`shelf-row ${rowClass}`} data-testid={rowTestId}>
        <Confetti seed={seed} />
        {children}
      </div>
      <ShelfBoard />
    </div>
  );
}

/**
 * A bookcase: the crown on top, a side panel left and right that runs down to the floor,
 * its compartments between them, one under the other, and the plinth at the foot, with a
 * soft shadow on the wall below. All of it is only drawn: a screen reader hears the books.
 */
function Case({ children, seed }: { children: ReactNode; seed: number }) {
  return (
    <div className="case" style={grainStyle(seed)}>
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

/** A bookcase of one compartment, for a few things that stand by themselves (the empty library). */
export function SmallCase({ children, rowClass = "", rowTestId }: { children: ReactNode; rowClass?: string; rowTestId?: string }) {
  return (
    <div className="bookcase bookcase-small">
      <Case seed={0}>
        <Compartment seed={0} last rowClass={rowClass} rowTestId={rowTestId}>
          {children}
        </Compartment>
      </Case>
    </div>
  );
}

function DecorateButton({ section }: { section: ShelfSection }) {
  const { t } = useI18n();
  return <IconButton icon="flower" label={`${t("ornament_title")}: ${section.title}`} onClick={section.onDecorate ?? undefined} className="muted" data-testid={`decorate-${section.key}`} />;
}

function Heading({ section, decorate }: { section: ShelfSection; decorate: boolean }) {
  if (!section.title) return null;
  const inner = (
    <>
      <span>{section.title}</span>
      <span className="shelf-count">{section.items.length}</span>
    </>
  );
  return (
    <div className="shelf-heading" data-testid={`shelf-${section.key}`}>
      <h2 className="plate">
        {section.onOpen ? (
          <button type="button" className="shelf-open" onClick={section.onOpen}>
            {inner}
            <Icon name="right" />
          </button>
        ) : (
          <span className="shelf-open">{inner}</span>
        )}
      </h2>
      <span className="grow" />
      {decorate && section.onDecorate ? <DecorateButton section={section} /> : null}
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
  const look = item.away ? `${className} away` : className;
  const turning = useTurning(item, onTurn);
  if (item.href) {
    return (
      <Link href={item.href} className={look} style={style} aria-label={name} title={name} data-testid={testId} data-away={item.away ?? undefined} {...turning}>
        {children}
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

/**
 * A book of the spine view: its spine, or, turned face out, its cover. It is one link
 * either way, so that the focus stays on a book that is turned by keyboard. [crease] is how
 * high the dark line is where it touches the book before it, the lower of the two.
 */
function Spine({ item, onClick, onTurn, order, lean, crease }: { item: ShelfItem; onClick?: (item: ShelfItem) => void; onTurn?: (item: ShelfItem) => void; order: number; lean: { angle: number; offset: number } | null; crease: number | null }) {
  const fonts = useFontsReady();
  const width = spineWidth(item.pageCount);
  const height = spineHeight(item.title, item.format);
  // What the book is bound in, from its title: cloth, leather, a paperback or a jacket.
  const material = spineStyle(item.title);
  const words = useMemo(
    () => spineText({ title: item.title, authors: item.authors, style: material, width, height, marked: !!item.label }, measureSerif),
    // The fonts are not read, but once they arrive the words are measured again.
    [item.title, item.authors, material, width, height, item.label, fonts],
  );
  // Called, not drawn as a component of its own: the link has to stay the same element.
  if (item.faceOut) return faceOutOf(item, order, onClick, onTurn, crease);
  const look = spineLook(item.title, material);
  const style: React.CSSProperties & Record<string, string | number> = {
    width,
    height,
    color: look.ink,
    "--i": Math.min(order, 14),
    "--spine": look.color,
  };
  if (look.band) style["--band"] = look.band;
  if (crease) style["--crease"] = `${crease}px`;
  if (lean) {
    // The last book of a shelf that is not full leans on its neighbour.
    style.marginLeft = lean.offset;
    style.rotate = `${-lean.angle}deg`;
  }
  const classes = ["spine", `spine-${material}`, "settle", width >= 44 ? "spine-wide" : "", item.pressed ? "spine-out" : "", item.label ? "spine-marked" : "", crease ? "creased" : ""];
  return (
    <Clickable item={item} onClick={onClick} onTurn={onTurn} className={classes.filter((c) => c !== "").join(" ")} style={style} testId={lean ? "leaning" : "spine"}>
      {/* The book itself, apart from the place it stands in: of a book that is away the place keeps its outline and the book is see-through. */}
      <span className="spine-body" style={{ background: spineGradient(item.title, material) }}>
        {/* The head: a darker cap where the spine rounds over, with the head band under it on cloth and leather. A paperback is flat. */}
        {material === "paperback" ? null : <span className="spine-head" />}
        {/* Head and tail bands belong to a book bound in cloth. Leather has raised ribs instead (globals.css), a jacket two printed bands, a paperback neither. */}
        {material === "cloth" ? (
          <>
            <span className="spine-band" style={{ top: 9 }} />
            <span className="spine-band spine-band-thin" style={{ top: 13 }} />
            {item.label ? null : <span className="spine-band" style={{ bottom: 10 }} />}
          </>
        ) : null}
        {material === "jacket" ? (
          <>
            <span className="spine-print spine-print-head" />
            <span className="spine-print spine-print-foot" />
          </>
        ) : null}
        <span className="spine-title" style={{ top: words.title.top, bottom: words.title.bottom }} aria-hidden="true">
          <span>{item.title}</span>
        </span>
        {words.author ? (
          <span className="spine-author" style={{ bottom: words.author.bottom }} aria-hidden="true">
            {words.author.text}
          </span>
        ) : null}
        {item.label ? (
          <span className="spine-label" aria-hidden="true">
            {item.label}
          </span>
        ) : null}
      </span>
      {/* Its top, where the eye looks down on it (globals.css, "the bookcase in perspective"). */}
      <span className="spine-top" aria-hidden="true" />
      {item.ribbon ? <span className="ribbon" style={{ background: item.ribbon }} /> : null}
    </Clickable>
  );
}

/**
 * A book of the spine view that shows its cover: as tall as its spine would be, upright,
 * with the ribbon of its list, and away when it is away.
 */
function faceOutOf(item: ShelfItem, order: number, onClick?: (item: ShelfItem) => void, onTurn?: (item: ShelfItem) => void, crease: number | null = null) {
  const [width, height] = faceOutSize(item.title, item.format);
  const style = { width, height, "--i": Math.min(order, 14), ...(crease ? { "--crease": `${crease}px` } : {}) } as React.CSSProperties;
  return (
    <Clickable item={item} onClick={onClick} onTurn={onTurn} className={`face-out settle ${item.pressed ? "spine-out" : ""} ${crease ? "creased" : ""}`} style={style} testId="face-out">
      <BookCover title={item.title} authors={item.authors} url={item.cover} />
      <span className="face-top" aria-hidden="true" />
      {item.ribbon ? <span className="ribbon" style={{ background: item.ribbon }} /> : null}
    </Clickable>
  );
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

function laySpines(section: ShelfSection, width: number): Laid {
  const things = thingsOf(section);
  const rows = packRows(things.map(thingWidth), rowRoom(width), 2);
  const heights = rows.map(([first, last], index) => compartmentHeight(rowHeight(Math.max(...things.slice(first, last + 1).map(thingHeight))), index === 0 && !!section.title));
  // A shelf with nothing on it is one compartment with its heading and, where it has them, the words of an empty shelf.
  if (rows.length === 0) heights.push(compartmentHeight(CASE.rowLeast, !!section.title));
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
  const heights = rows.map((_, index) => compartmentHeight(coverRow(width), index === 0 && !!section.title));
  if (rows.length === 0) heights.push(compartmentHeight(CASE.rowLeast, !!section.title));
  return { section, width, things: [], rows, heights };
}

/**
 * The shelves of a library as bookcases: one, or in a wide window two side by side, each
 * holding whole sections, the taller filled up with empty compartments so that both end at
 * the same floor. [draw] draws the compartments of a section; it is told which is the very
 * last of its bookcase.
 */
function Bookcases({ sections, grouped, testId, lay, filler, draw }: { sections: ShelfSection[]; grouped: boolean; testId: string; lay: (section: ShelfSection, width: number) => Laid; filler: (width: number) => number; draw: (laid: Laid, lastOfCase: boolean) => ReactNode }) {
  const [ref, width] = useWidth<HTMLDivElement>();
  const count = caseCount(width, grouped);
  const each = caseWidth(width, count);
  const laid = width > 0 ? sections.map((section) => lay(section, each)) : [];
  const fillerHeight = compartmentHeight(filler(each), false);
  const layout: CaseLayout = casesFor(
    laid.map((l) => l.heights.reduce((sum, h) => sum + h, 0)),
    count,
    fillerHeight,
  );
  return (
    <div ref={ref} className={count > 1 ? "bookcase bookcase-two" : "bookcase"} data-testid={testId} data-cases={width > 0 ? count : undefined}>
      {width > 0
        ? layout.columns.map((column, c) => (
            <Case key={c} seed={grainOffset(`case${c}`, column.length)}>
              {column.map((index, i) => (
                <section key={laid[index].section.key} className="shelf-section">
                  {draw(laid[index], i === column.length - 1 && layout.fillers[c] === 0)}
                </section>
              ))}
              {Array.from({ length: layout.fillers[c] }, (_, f) => (
                <Compartment key={`filler${f}`} seed={grainOffset(`filler${c}`, f)} last={f === layout.fillers[c] - 1} rowClass="shelf-row-filler" />
              ))}
            </Case>
          ))
        : null}
    </div>
  );
}

function SpineCompartments({ laid, last, onClick, onTurn, lively }: { laid: Laid; last: boolean; onClick?: (item: ShelfItem) => void; onTurn?: (item: ShelfItem) => void; lively: boolean }) {
  const { section, things, rows } = laid;
  const heading = <Heading section={section} decorate />;
  if (rows.length === 0) {
    // On the wall the words of an empty shelf are on a paper label, where they can be read.
    return (
      <Compartment seed={grainOffset(section.key, 0)} last={last} heading={heading} rowClass="shelf-row-empty">
        {section.emptyHint ? (
          <p className="plate muted" data-testid={`empty-shelf-${section.key}`}>
            {section.emptyHint}
          </p>
        ) : null}
      </Compartment>
    );
  }
  const available = rowRoom(laid.width);
  return (
    <>
      {rows.map(([first, lastThing], rowIndex) => {
        const row = things.slice(first, lastThing + 1);
        const lean = leanOf(section.key, rowIndex, row, available);
        return (
          <Compartment key={rowIndex} seed={grainOffset(section.key, rowIndex)} last={last && rowIndex === rows.length - 1} heading={rowIndex === 0 ? heading : null} rowClass="shelf-row-spines">
            {row.map((thing, position) => {
              if (thing.type === "deco") {
                return <OrnamentView key={`o${thing.index}`} kind={thing.kind} lively={lively} standing className="settle" style={{ "--i": Math.min(rowIndex * 3 + position, 14) } as React.CSSProperties} />;
              }
              // Where two books touch, a dark crease as high as the lower of them. A book that leans touches its neighbour only at the top.
              const before = row[position - 1];
              const leaning = position === row.length - 1 && lean !== null;
              const crease = before && before.type !== "deco" && !leaning ? Math.min(thingHeight(before), thingHeight(thing)) : null;
              return <Spine key={`b${section.items[thing.index].key}`} item={section.items[thing.index]} onClick={onClick} onTurn={onTurn} order={rowIndex * 3 + position} lean={leaning ? lean : null} crease={crease} />;
            })}
          </Compartment>
        );
      })}
    </>
  );
}

function CoverCompartments({ laid, last, onClick }: { laid: Laid; last: boolean; onClick?: (item: ShelfItem) => void }) {
  const { section, rows } = laid;
  const heading = <Heading section={section} decorate={false} />;
  if (rows.length === 0) {
    return (
      <Compartment seed={grainOffset(section.key, 0)} last={last} heading={heading} rowClass="shelf-row-empty">
        {section.emptyHint ? (
          <p className="plate muted" data-testid={`empty-shelf-${section.key}`}>
            {section.emptyHint}
          </p>
        ) : null}
      </Compartment>
    );
  }
  const columns = coverColumns(laid.width);
  return (
    <>
      {rows.map(([first, lastItem], rowIndex) => {
        const row = section.items.slice(first, lastItem + 1);
        return (
          <Compartment key={row[0].key} seed={grainOffset(section.key, rowIndex)} last={last && rowIndex === rows.length - 1} heading={rowIndex === 0 ? heading : null} rowClass="shelf-row-covers">
            {row.map((item, column) => (
              <div key={item.key} className="cover-slot settle" style={{ "--i": Math.min(rowIndex * 2 + column, 14) } as React.CSSProperties}>
                <Clickable item={item} onClick={onClick} className="cover-link" testId="cover">
                  <BookCover title={item.title} authors={item.authors} url={item.cover} />
                  <span className="face-top" aria-hidden="true" />
                </Clickable>
                {item.ribbon ? <span className="ribbon" style={{ background: item.ribbon }} /> : null}
              </div>
            ))}
            {Array.from({ length: columns - row.length }, (_, i) => (
              <div key={`gap${i}`} />
            ))}
          </Compartment>
        );
      })}
    </>
  );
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
      draw={(laid, last) => <SpineCompartments laid={laid} last={last} onClick={onClick} onTurn={onTurn} lively={lively} />}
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
      draw={(laid, last) => <CoverCompartments laid={laid} last={last} onClick={onClick} />}
    />
  );
}
