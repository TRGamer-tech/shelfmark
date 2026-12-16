"use client";

// Books on wooden boards, as in ui/components/Shelves.kt of the app: standing spine out
// with ornaments between them, standing face out, or as a plain list.

import Link from "next/link";
import { createContext, useContext, useEffect, useMemo, useRef, useState } from "react";
import type { ReactNode } from "react";
import { today } from "@/lib/dates";
import { BULB_COLOURS, bulbsFor, isFestiveDay } from "@/lib/festive";
import type { BookFormat, OrnamentKind } from "@/lib/model";
import type { ShelfThing } from "@/lib/shelf";
import { arrange, faceOutSize, javaHash, leanOf, packRows, spineGradient, spineHeight, spineLook, spineStyle, spineWidth, thingWidth } from "@/lib/shelf";
import { BOARD_GRAIN, POST_GRAIN, grainOffset } from "@/lib/wood";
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
 * Whether the boards of the shelves below carry fairy lights (lib/festive.ts), and whether
 * snow falls in their bays. Whoever draws a shelf decides it: the library from the reader's
 * calendar day and their switch, the front page from the day alone, and without snow.
 */
const FestiveLights = createContext({ lights: false, snow: false });

export function FestiveShelves({ lights, snow = false, children }: { lights: boolean; snow?: boolean; children: ReactNode }) {
  const value = useMemo(() => ({ lights, snow: lights && snow }), [lights, snow]);
  return <FestiveLights.Provider value={value}>{children}</FestiveLights.Provider>;
}

/**
 * Whether today is in the festive season, as the browser's calendar has it. False until
 * the browser has taken over: a page the server drew, perhaps weeks ago, never decides it,
 * so the lights of a page built in December are not still up in February.
 */
export function useFestiveDay(): boolean {
  const [festive, setFestive] = useState(false);
  useEffect(() => setFestive(isFestiveDay(today())), []);
  return festive;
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
 * The board a row stands on. In a bay of the bookcase (the spine view) it is the front of
 * a board whose top the bay shows (globals.css), with its own grain: [grainAt] is where
 * along the grain this board was cut. A board with another bay right below it throws its
 * shadow into that bay instead of onto the page.
 */
export function ShelfBoard({ bay = false, shadow = true, grainAt = 0 }: { bay?: boolean; shadow?: boolean; grainAt?: number }) {
  const { lights } = useContext(FestiveLights);
  return (
    <>
      <div className={bay ? "board board-bay" : "board"} style={bay ? ({ "--grain-at": `${-grainAt}px` } as React.CSSProperties) : undefined} aria-hidden="true">
        {lights ? <FairyLights /> : null}
      </div>
      {shadow ? <div className="board-shadow" aria-hidden="true" /> : null}
    </>
  );
}

/**
 * The page has 18 flakes over about 400 by 800 pixels: in a bay, as the app has it, one for
 * every this many square pixels of wall, and they fall as slowly, 16 to 31 pixels a second.
 */
const WALL_AREA_PER_FLAKE = 17_000;
/** How high the wall of a bay is, near enough: the tallest book with the room above it. */
const BAY_WALL_HEIGHT = 190;

/**
 * Snow of the festive season in one bay: it falls in front of the painted wall and behind
 * the books, from the board above to the board below. Each flake has its own place, size and
 * pace, the same every time the bay is drawn.
 */
function BaySnow({ seed, width }: { seed: number; width: number }) {
  const flakes = useMemo(() => {
    const count = Math.min(12, Math.max(2, Math.round((width * BAY_WALL_HEIGHT) / WALL_AREA_PER_FLAKE)));
    const part = (value: number) => ((value % 1) + 1) % 1;
    return Array.from({ length: count }, (_, i) => ({
      left: `${(((i + 0.5 + (part(seed * 9.7 + i * 0.37) - 0.5) * 0.8) / count) * 100).toFixed(2)}%`,
      size: 3 + ((i + Math.floor(seed * 3)) % 3),
      duration: `${(BAY_WALL_HEIGHT / (16 + part(seed * 5.3 + i * 0.71) * 15)).toFixed(2)}s`,
      delay: `${(-part(seed * 11.7 + i * 0.43) * 12).toFixed(2)}s`,
      opacity: 0.75 + (i % 4) * 0.08,
    }));
  }, [seed, width]);
  return (
    <div className="snow bay-snow" aria-hidden="true" data-testid="snow">
      {flakes.map((flake, i) => (
        <span key={i} className="flake" style={{ left: flake.left, width: flake.size, height: flake.size, "--t": flake.duration, "--d": flake.delay, "--o": flake.opacity } as React.CSSProperties} />
      ))}
    </div>
  );
}

/**
 * One bay of the bookcase: the painted wall between two wooden uprights, where a row of
 * the spine view stands (globals.css draws it). [under] is a bay right below another one:
 * it reaches up to the board above and takes the shadow that board throws.
 */
function Bay({ width, under, snowSeed, className, children }: { width: number; under: boolean; snowSeed: number; className: string; children: ReactNode }) {
  const { snow } = useContext(FestiveLights);
  return (
    <div className={`bay ${under ? "bay-under" : ""}`} style={{ "--bay": `${width}px` } as React.CSSProperties}>
      {snow ? <BaySnow seed={snowSeed} width={width} /> : null}
      <div className={className}>{children}</div>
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
      <h2>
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

function EmptyShelf({ hint, sectionKey, bayWidth }: { hint: string; sectionKey: string; bayWidth?: number }) {
  if (bayWidth !== undefined) {
    // An empty bay of the bookcase: the words are on a slip on the wall, where they can be read.
    return (
      <>
        <Bay width={bayWidth} under={false} snowSeed={0} className="shelf-row shelf-row-empty">
          <p data-testid={`empty-shelf-${sectionKey}`}>{hint}</p>
        </Bay>
        <ShelfBoard bay grainAt={grainOffset(sectionKey, 0)} />
      </>
    );
  }
  return (
    <>
      <div className="shelf-row shelf-row-empty" data-testid={`empty-shelf-${sectionKey}`}>
        <p>{hint}</p>
      </div>
      <ShelfBoard />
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
  // Every bay has its own snow, from the shelf and the row, so that two bays never snow alike.
  const snowSeed = (row: number) => (((Math.imul(javaHash(section.key), 31) + row * 7919) >>> 0) % 10007) / 10007;
  return (
    <div ref={ref}>
      {things.length === 0 && section.emptyHint ? <EmptyShelf hint={section.emptyHint} sectionKey={section.key} bayWidth={width} /> : null}
      {rows.map(([first, last], rowIndex) => {
        const row = things.slice(first, last + 1);
        const lean = leanOf(section.key, rowIndex, row, available);
        return (
          <div key={rowIndex}>
            <Bay width={width} under={rowIndex > 0} snowSeed={snowSeed(rowIndex)} className="shelf-row shelf-row-spines">
              {row.map((thing, position) =>
                thing.type !== "deco" ? (
                  <Spine key={`b${section.items[thing.index].key}`} item={section.items[thing.index]} onClick={onClick} onTurn={onTurn} order={rowIndex * 3 + position} lean={position === row.length - 1 ? lean : null} />
                ) : (
                  <OrnamentView key={`o${thing.index}`} kind={thing.kind} lively={lively} standing className="settle" style={{ "--i": Math.min(rowIndex * 3 + position, 14) } as React.CSSProperties} />
                ),
              )}
            </Bay>
            <ShelfBoard bay shadow={rowIndex === rows.length - 1} grainAt={grainOffset(section.key, rowIndex)} />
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
          <ShelfBoard />
        </div>
      ))}
    </div>
  );
}

function sectionClass(section: ShelfSection, grouped: boolean): string {
  // A long shelf takes the whole width of the bookcase, short ones share it.
  return `shelf-section ${grouped && section.items.length > 12 ? "shelf-section-wide" : ""}`;
}

/** The grain of the boards and uprights, drawn once (lib/wood.ts) and shared by every bay of a bookcase. */
const WOOD = { "--board-grain": BOARD_GRAIN, "--post-grain": POST_GRAIN } as React.CSSProperties;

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
    <div className={`bookcase ${grouped ? "bookcase-grouped" : ""}`} data-testid="cover-shelf">
      {sections.map((section) => (
        <section key={section.key} className={sectionClass(section, grouped)}>
          <Heading section={section} decorate={false} />
          <CoverSection section={section} onClick={onClick} />
        </section>
      ))}
    </div>
  );
}
