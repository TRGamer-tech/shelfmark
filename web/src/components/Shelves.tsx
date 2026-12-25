"use client";

// Books on wooden boards, as in ui/components/Shelves.kt of the app: standing spine out
// with ornaments between them, standing face out, or as a plain list.

import Link from "next/link";
import { createContext, useContext, useEffect, useMemo, useRef, useState } from "react";
import type { ReactNode } from "react";
import { today } from "@/lib/dates";
import type { FestivePhase } from "@/lib/festive";
import { BOARD_TOP, BULB_COLOURS, CONFETTI_OVERHANG, FIREWORK_NAMES, bulbsFor, confettiFor, festivePhase } from "@/lib/festive";
import type { BookFormat, OrnamentKind } from "@/lib/model";
import type { ShelfThing } from "@/lib/shelf";
import { arrange, faceOutSize, leanOf, packRows, spineGradient, spineHeight, spineLook, spineStyle, spineWidth, thingWidth } from "@/lib/shelf";
import { BOARD_GRAIN, grainOffset } from "@/lib/wood";
import { BookCover } from "./BookCover";
import { Icon } from "./icons";
import { useI18n } from "./i18n";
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
 * A small iron bracket under a board, seen from the front, 10 by 14 pixels as in the app: its
 * arm under the board, its leg down the wall on the side of the board's end, and a curved
 * brace between them. Lit on its left edge, as everything here is lit from the upper left,
 * with two screws in the leg. The right one is the left one mirrored, but for its light.
 */
function Bracket({ side }: { side: "left" | "right" }) {
  const mirrored = side === "right";
  const leg = mirrored ? 7.6 : 0;
  return (
    <svg className={`bracket bracket-${side}`} width={10} height={14} viewBox="0 0 10 14" focusable="false" aria-hidden="true">
      <g transform={mirrored ? "matrix(-1 0 0 1 10 0)" : undefined}>
        <rect width={10} height={2.4} rx={0.6} />
        <rect width={2.4} height={14} rx={1.2} />
        <path d="M2.4 10.08Q3.2 3.2 9.2 2.4L7.8 2.4Q2.8 4 2.4 7.7Z" />
      </g>
      <rect className="bracket-light" x={leg} width={0.6} height={12.8} fillOpacity={0.18} />
      <rect className="bracket-light" width={10} height={0.6} fillOpacity={0.14} />
      <circle className="bracket-light" cx={leg + 1.2} cy={5} r={0.55} fillOpacity={0.3} />
      <circle className="bracket-light" cx={leg + 1.2} cy={10.5} r={0.55} fillOpacity={0.3} />
    </svg>
  );
}

/**
 * The board a row stands on. On a wall shelf (the spine and the covers view) it is the front
 * of a board whose top is the strip at the foot of the row, with its own grain, [grainAt]
 * being where along the grain it was cut, on two iron brackets. On the wall come first the
 * brackets, then the board, then the lights that hang from it until 26 December. The
 * confetti of the New Year lies on its top, in the row (Confetti).
 */
export function ShelfBoard({ wall = false, grainAt = 0 }: { wall?: boolean; grainAt?: number }) {
  const lights = useContext(Festive) === "christmas";
  return (
    <>
      <div className={wall ? "board board-wall" : "board"} style={wall ? ({ "--grain-at": `${-grainAt}px` } as React.CSSProperties) : undefined} aria-hidden="true">
        {wall ? (
          <>
            <Bracket side="left" />
            <Bracket side="right" />
          </>
        ) : null}
        {lights ? <FairyLights /> : null}
      </div>
      <div className="board-shadow" aria-hidden="true" />
    </>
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

function EmptyShelf({ hint, sectionKey }: { hint: string; sectionKey: string }) {
  // On the wall the words are on a paper label, where they can be read.
  return (
    <>
      <div className="shelf-row shelf-row-empty">
        <Confetti seed={grainOffset(sectionKey, 0)} />
        <p className="plate muted" data-testid={`empty-shelf-${sectionKey}`}>
          {hint}
        </p>
      </div>
      <ShelfBoard wall grainAt={grainOffset(sectionKey, 0)} />
    </>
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
 * either way, so that the focus stays on a book that is turned by keyboard.
 */
function Spine({ item, onClick, onTurn, order, lean }: { item: ShelfItem; onClick?: (item: ShelfItem) => void; onTurn?: (item: ShelfItem) => void; order: number; lean: { angle: number; offset: number } | null }) {
  // Called, not drawn as a component of its own: the link has to stay the same element.
  if (item.faceOut) return faceOutOf(item, order, onClick, onTurn);
  const width = spineWidth(item.pageCount);
  const height = spineHeight(item.title, item.format);
  // What the book is bound in, from its title: cloth, leather, a paperback or a jacket.
  const material = spineStyle(item.title);
  const look = spineLook(item.title, material);
  const style: React.CSSProperties & Record<string, string | number> = {
    width,
    height,
    color: look.ink,
    "--i": Math.min(order, 14),
  };
  if (look.band) style["--band"] = look.band;
  if (lean) {
    // The last book of a shelf that is not full leans on its neighbour.
    style.marginLeft = lean.offset;
    style.rotate = `${-lean.angle}deg`;
  }
  return (
    <Clickable item={item} onClick={onClick} onTurn={onTurn} className={`spine spine-${material} settle ${width >= 44 ? "spine-wide" : ""} ${item.pressed ? "spine-out" : ""} ${item.label ? "spine-marked" : ""}`} style={style} testId={lean ? "leaning" : "spine"}>
      {/* The book itself, apart from the place it stands in: of a book that is away the place keeps its outline and the book is see-through. */}
      <span className="spine-body" style={{ background: spineGradient(item.title, material) }}>
        {/* Head and tail bands belong to a book bound in cloth. Leather has raised ribs instead, the others neither (globals.css). */}
        {material === "cloth" ? (
          <>
            <span className="spine-band" style={{ top: 9 }} />
            <span className="spine-band spine-band-thin" style={{ top: 13 }} />
            {item.label ? null : <span className="spine-band" style={{ bottom: 10 }} />}
          </>
        ) : null}
        <span className="spine-title" aria-hidden="true">
          <span>{item.title}</span>
        </span>
        {item.label ? (
          <span className="spine-label" aria-hidden="true">
            {item.label}
          </span>
        ) : null}
      </span>
      {item.ribbon ? <span className="ribbon" style={{ background: item.ribbon }} /> : null}
    </Clickable>
  );
}

/**
 * A book of the spine view that shows its cover: as tall as its spine would be, upright,
 * with the ribbon of its list, and away when it is away.
 */
function faceOutOf(item: ShelfItem, order: number, onClick?: (item: ShelfItem) => void, onTurn?: (item: ShelfItem) => void) {
  const [width, height] = faceOutSize(item.title, item.format);
  return (
    <Clickable item={item} onClick={onClick} onTurn={onTurn} className={`face-out settle ${item.pressed ? "spine-out" : ""}`} style={{ width, height, "--i": Math.min(order, 14) } as React.CSSProperties} testId="face-out">
      <BookCover title={item.title} authors={item.authors} url={item.cover} />
      {item.ribbon ? <span className="ribbon" style={{ background: item.ribbon }} /> : null}
    </Clickable>
  );
}

function SpineSection({ section, onClick, onTurn, lively }: { section: ShelfSection; onClick?: (item: ShelfItem) => void; onTurn?: (item: ShelfItem) => void; lively: boolean }) {
  const [ref, width] = useWidth<HTMLDivElement>();
  const ornaments = section.ornaments ?? [];
  const things = useMemo<ShelfThing[]>(
    () =>
      arrange(
        section.items.length,
        ornaments.map((o) => o.position),
      ).map(([isBook, index]) =>
        isBook
          ? { type: section.items[index].faceOut ? "face" : "spine", index, title: section.items[index].title, pageCount: section.items[index].pageCount, format: section.items[index].format }
          : { type: "deco", index, kind: ornaments[index].kind },
      ),
    [section.items, ornaments],
  );
  // The board is as wide as the section, the books keep 16 pixels from either end.
  const available = width - 32;
  const rows = width > 0 ? packRows(things.map(thingWidth), available, 2) : [];
  return (
    <div ref={ref}>
      {things.length === 0 && section.emptyHint ? <EmptyShelf hint={section.emptyHint} sectionKey={section.key} /> : null}
      {rows.map(([first, last], rowIndex) => {
        const row = things.slice(first, last + 1);
        const lean = leanOf(section.key, rowIndex, row, available);
        return (
          <div key={rowIndex}>
            <div className="shelf-row shelf-row-spines">
              <Confetti seed={grainOffset(section.key, rowIndex)} />
              {row.map((thing, position) =>
                thing.type !== "deco" ? (
                  <Spine key={`b${section.items[thing.index].key}`} item={section.items[thing.index]} onClick={onClick} onTurn={onTurn} order={rowIndex * 3 + position} lean={position === row.length - 1 ? lean : null} />
                ) : (
                  <OrnamentView key={`o${thing.index}`} kind={thing.kind} lively={lively} standing className="settle" style={{ "--i": Math.min(rowIndex * 3 + position, 14) } as React.CSSProperties} />
                ),
              )}
            </div>
            <ShelfBoard wall grainAt={grainOffset(section.key, rowIndex)} />
          </div>
        );
      })}
    </div>
  );
}

function CoverSection({ section, onClick }: { section: ShelfSection; onClick?: (item: ShelfItem) => void }) {
  const [ref, width] = useWidth<HTMLDivElement>();
  const columns = Math.min(8, Math.max(3, Math.floor(width / 112)));
  const rows: ShelfItem[][] = [];
  if (width > 0) for (let i = 0; i < section.items.length; i += columns) rows.push(section.items.slice(i, i + columns));
  return (
    <div ref={ref}>
      {section.items.length === 0 && section.emptyHint ? <EmptyShelf hint={section.emptyHint} sectionKey={section.key} /> : null}
      {rows.map((row, rowIndex) => (
        <div key={row[0].key}>
          <div className="shelf-row shelf-row-covers">
            <Confetti seed={grainOffset(section.key, rowIndex)} />
            {row.map((item, column) => (
              <div key={item.key} className="cover-slot settle" style={{ "--i": Math.min(rowIndex * 2 + column, 14) } as React.CSSProperties}>
                <Clickable item={item} onClick={onClick} className="cover-link" testId="cover">
                  <BookCover title={item.title} authors={item.authors} url={item.cover} />
                </Clickable>
                {item.ribbon ? <span className="ribbon" style={{ background: item.ribbon }} /> : null}
              </div>
            ))}
            {Array.from({ length: columns - row.length }, (_, i) => (
              <div key={`gap${i}`} />
            ))}
          </div>
          <ShelfBoard wall grainAt={grainOffset(section.key, rowIndex)} />
        </div>
      ))}
    </div>
  );
}

function sectionClass(section: ShelfSection, grouped: boolean): string {
  // A long shelf takes the whole width of the bookcase, short ones share it.
  return `shelf-section ${grouped && section.items.length > 12 ? "shelf-section-wide" : ""}`;
}

/** The grain of the boards, drawn once (lib/wood.ts) and shared by every board below whoever carries it. */
export const WOOD = { "--board-grain": BOARD_GRAIN } as React.CSSProperties;

/** Books standing spine out, the way they do on a real shelf. Needs no cover pictures at all. */
export function SpineShelf({ sections, onClick, onTurn, grouped = false, lively = true }: ShelfProps) {
  return (
    <div className={`bookcase ${grouped ? "bookcase-grouped" : ""}`} style={WOOD} data-testid="spine-shelf">
      {sections.map((section) => (
        <section key={section.key} className={sectionClass(section, grouped)}>
          <Heading section={section} decorate />
          <SpineSection section={section} onClick={onClick} onTurn={onTurn} lively={lively} />
        </section>
      ))}
    </div>
  );
}

/** Books standing face out on shelf boards, one group of shelves per section. */
export function CoverShelf({ sections, onClick, grouped = false }: ShelfProps) {
  return (
    <div className={`bookcase ${grouped ? "bookcase-grouped" : ""}`} style={WOOD} data-testid="cover-shelf">
      {sections.map((section) => (
        <section key={section.key} className={sectionClass(section, grouped)}>
          <Heading section={section} decorate={false} />
          <CoverSection section={section} onClick={onClick} />
        </section>
      ))}
    </div>
  );
}
