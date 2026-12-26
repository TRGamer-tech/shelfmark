"use client";

// The card catalogue (tools/render/reference/PAGES.md, "Lists"): every list is a drawer of a cabinet with its
// name on a card, and in the box on top stand the books being read, each on a card with a tab. Which drawer is
// where is worked out in lib/drawers.ts. In a wide window the cabinet is two units wide.

import Link from "next/link";
import type { CSSProperties, ReactNode } from "react";
import { cardsOf, drawerRows } from "@/lib/drawers";
import type { DrawerRow } from "@/lib/drawers";
import type { Book } from "@/lib/model";
import { PARTS } from "@/lib/parts";
import { progressOf } from "@/lib/rules";
import { useI18n } from "../i18n";
import { useWide } from "./frame";
import { Fitted, useLight } from "./light";
import { Furniture, Piece, pieceUrl, placeStyle } from "./Piece";
import { Engraved } from "./press";
import type { MenuEntry } from "./slips";
import { PaperMenu } from "./slips";
import { useWindowSize } from "./windowSize";

/** The box stands this far below the upper edge of the window, and the drawers begin this far below the edge of the box, whose shadow falls on them. */
const TOP = 32;
const FIRST_ROW = 147;
/** Where the uprights are, from the left edge and from the right one, and how wide the one between two units is. */
const UPRIGHT = 5;
const MIDDLE = 9;
const ROW = PARTS.cat_row_0;
const STRIP = PARTS.cat_strip;
/** What of the strip keeps its shape where it is longer: the plates at its two ends. */
const PLATES: [number, number] = [136, 128];

/** A drawer with a list in it. */
export interface Drawer {
  key: string;
  href: string;
  name: string;
  count: number;
  /** One of the reader's own lists: its name is written by hand, and it has a menu. */
  own?: { menu: string; items: MenuEntry[] };
  testId?: string;
}

/** The front of a drawer, all of which opens the list. The card in its frame says the name and how many books there are. */
function DrawerFront({ drawer, piece, side }: { drawer: Drawer; piece: number; side: number }) {
  const { plural } = useI18n();
  const [left, top, right, bottom] = PARTS[`cat_row_${piece}`].places[`label${side}`];
  const from = side * (ROW.width / 2);
  return (
    <>
      <Link href={drawer.href} className="drawer-front" data-testid={drawer.testId}>
        <span className={drawer.own ? "drawer-card drawer-card-own" : "drawer-card"} style={placeStyle([left - from, top, right - from, bottom])}>
          <Fitted className="drawer-name">{drawer.name}</Fitted> <span className="drawer-count">{plural("book_count", drawer.count)}</span>
        </span>
      </Link>
      {drawer.own ? (
        <div className={side === 0 ? "drawer-dots drawer-dots-left on-paper" : "drawer-dots on-paper"} style={{ left: right - from, top: (top + bottom) / 2 }}>
          <PaperMenu label={drawer.own.menu} items={drawer.own.items} size={18} testId="list-menu" />
        </div>
      ) : null}
    </>
  );
}

/** Rows of drawers, one below the other. */
function Rows({ rows, label, children }: { rows: DrawerRow<Drawer>[]; label: string; children?: ReactNode }) {
  return (
    <div className="drawer-rows">
      {rows.map(({ pieces }, row) => (
        <div key={row} className="drawer-pictures">
          {pieces.map((piece, unit) => (
            <Piece key={unit} name={`cat_row_${piece}`} />
          ))}
        </div>
      ))}
      {rows[0]?.pieces.slice(1).map((_, unit) => (
        <Piece key={unit} name="side_left" repeat="y" width={MIDDLE} className="upright-middle" style={{ left: (unit + 1) * ROW.width - MIDDLE / 2 }} />
      ))}
      <ul aria-label={label}>
        {rows.map(({ pieces, drawers }, row) =>
          drawers.map((drawer, at) =>
            drawer ? (
              <li key={drawer.key} className="drawer" style={{ left: at * (ROW.width / 2), top: row * ROW.height }} data-testid={drawer.own ? "list-row" : undefined}>
                <DrawerFront drawer={drawer} piece={pieces[Math.floor(at / 2)]} side={at % 2} />
              </li>
            ) : null,
          ),
        )}
      </ul>
      {children}
    </div>
  );
}

/** Between the lists that are always there and the reader's own: a plate with their name, and one to press for a new list. */
function Strip({ units, onNew }: { units: number; onNew: () => void }) {
  const { t } = useI18n();
  const light = useLight();
  const { name, press } = STRIP.places;
  const longer = (units - 1) * ROW.width;
  // The plate that is pressed goes down a little: a second picture of it, seen only then.
  const plate = { "--plate": `url("${pieceUrl("cat_strip", light)}") ${-press[0]}px ${-press[1]}px / ${STRIP.width}px ${STRIP.height}px` } as CSSProperties;
  return (
    <div className="drawer-strip">
      <Piece name="cat_strip" {...(units > 1 ? { stretch: PLATES, width: STRIP.width + longer } : {})} />
      <h2 className="strip-name" style={placeStyle(name)}>
        <Fitted>{t("lists_custom")}</Fitted>
      </h2>
      <button type="button" className="strip-press" style={{ ...placeStyle([press[0] + longer, press[1], press[2] + longer, press[3]]), ...plate }} onClick={onNew} data-testid="new-list">
        <Engraved name="add" size={18} />
        <Fitted>{t("lists_new")}</Fitted>
      </button>
    </div>
  );
}

/** The box on top of the cabinet: up to three of the books being read on cards with a tab, the one last read in at the front. */
function ReadingBox({ books, units }: { books: Book[]; units: number }) {
  const { t, plural } = useI18n();
  const reading = books.filter((book) => book.status === "READING").length;
  const cards = cardsOf(books);
  const name = `cat${units > 1 ? "2" : ""}_top_${cards.length}`;
  const { places } = PARTS[name];
  return (
    <section className="reading-box" aria-label={t("status_reading")}>
      <Piece name={name} />
      {cards.map((book, i) => {
        const progress = progressOf(book);
        return (
          // The card in front is one thing with its tab, though it lies below all three of them.
          <Link key={book.id} href={`/book?id=${book.id}`} className="reading-card" data-testid="reading-card">
            <span className="card-tab" style={placeStyle(places[`tab${i}`])}>
              <Fitted>{book.title}</Fitted>
            </span>
            {i === 0 ? (
              <span className="card-front" style={placeStyle(places.body)}>
                {" "}
                <Fitted className="card-who">{book.authors}</Fitted> {progress === null ? null : <span>{t("lists_card_page", book.currentPage, book.pageCount)}</span>}
                {progress === null ? null : <span className="card-progress" style={{ "--part": progress } as CSSProperties} />}
              </span>
            ) : null}
          </Link>
        );
      })}
      <Link href="/?status=READING" className="box-front" data-testid="open-reading">
        <span className="drawer-card">
          <Fitted className="drawer-name">{t("status_reading")}</Fitted> <span className="drawer-count">{plural("book_count", reading)}</span>
        </span>
      </Link>
    </section>
  );
}

/**
 * The whole cabinet: the box, the drawers of the library itself, the strip, and the reader's [own], with
 * blank drawers after them down to the foot of the page. [hint] is pinned over the blank ones while there are no own lists.
 */
export function Catalogue({ books, library, own, hint, onNew }: { books: Book[]; library: Drawer[]; own: Drawer[]; hint: ReactNode; onNew: () => void }) {
  const { t } = useI18n();
  const units = useWide() ? 2 : 1;
  const [windowWide, windowHigh] = useWindowSize();
  const width = 2 * (UPRIGHT + PARTS.side_left.width) + units * ROW.width;
  const most = units > 1 ? 1.15 : 1.25;
  const above = Math.ceil(library.length / (units * 2));
  // Down to the foot of the window, and one row more than there are lists: that one lies behind the card index.
  const free = windowHigh / Math.min(most, windowWide / width) - TOP - FIRST_ROW - above * ROW.height - STRIP.height;
  const rows = drawerRows(library, own, units, Math.max(Math.ceil(free / ROW.height), Math.ceil(own.length / (units * 2)) + 1));
  return (
    <Furniture width={width} most={most} className="catalogue" style={{ paddingTop: TOP }}>
      <Piece name="side_left" repeat="y" height={`calc(100% - ${TOP + FIRST_ROW}px)`} className="upright" style={{ left: UPRIGHT }} />
      <Piece name="side_right" repeat="y" height={`calc(100% - ${TOP + FIRST_ROW}px)`} className="upright" style={{ right: UPRIGHT }} />
      <ReadingBox books={books} units={units} />
      <div className="cabinet" style={{ width: units * ROW.width, marginTop: FIRST_ROW - PARTS.cat_top_0.height }}>
        <Rows rows={rows.above} label={t("lists_standard")} />
        <Strip units={units} onNew={onNew} />
        <Rows rows={rows.below} label={t("lists_custom")}>
          {own.length === 0 ? hint : null}
        </Rows>
      </div>
    </Furniture>
  );
}
