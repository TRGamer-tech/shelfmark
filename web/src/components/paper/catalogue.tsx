"use client";

// The card catalogue (tools/render/reference/PAGES.md, "Lists"): every list is a drawer of a cabinet with its
// name on a card, and in the box on top stand the books being read, each on a card with a tab. Which drawer is
// where is worked out in lib/drawers.ts. In a wide window the cabinet is two units wide.

import Link from "next/link";
import { Fragment } from "react";
import type { CSSProperties, ReactNode } from "react";
import { cardsOf, drawerRows } from "@/lib/drawers";
import type { DrawerRow } from "@/lib/drawers";
import type { Book } from "@/lib/model";
import type { Place } from "@/lib/parts";
import { PARTS } from "@/lib/parts";
import { progressOf } from "@/lib/rules";
import { useI18n } from "../i18n";
import type { FrontPlace } from "./drawer";
import { DrawerPull } from "./drawer";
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

/** From the card of a drawer to the edges of its front. */
const FRONT: FrontPlace = { beside: 21, above: 14.7, below: 32 };

/** The name of a list and how many books there are, two lines on a card. */
function OnCard({ name, count, own }: { name: string; count: number; own?: boolean }) {
  const { plural } = useI18n();
  return (
    <span className={own ? "drawer-card drawer-card-own" : "drawer-card"}>
      <Fitted className="drawer-name">{name}</Fitted> <span className="drawer-count">{plural("book_count", count)}</span>
    </span>
  );
}

/** A drawer of a row, whose picture begins at [from]. All of its front opens the list. */
function OneDrawer({ drawer, piece, side, from: [fromLeft, fromTop] }: { drawer: Drawer; piece: string; side: number; from: [number, number] }) {
  const label = PARTS[piece].places[`label${side}`];
  const [left, top, right, bottom] = label;
  const [x, y] = [left - FRONT.beside, top - FRONT.above];
  return (
    <li style={{ left: fromLeft + x, top: fromTop + y, width: right - left + 2 * FRONT.beside, height: bottom - top + FRONT.above + FRONT.below }} data-testid={drawer.own ? "list-row" : undefined}>
      <DrawerPull piece={piece} label={label} front={FRONT} from={[-x, -y]} href={drawer.href} data-testid={drawer.testId}>
        <OnCard name={drawer.name} count={drawer.count} own={!!drawer.own} />
      </DrawerPull>
      {drawer.own ? (
        <div className={side === 0 ? "drawer-dots drawer-dots-left on-paper" : "drawer-dots on-paper"} style={{ left: right - x, top: (top + bottom) / 2 - y }}>
          <PaperMenu label={drawer.own.menu} items={drawer.own.items} size={18} testId="list-menu" />
        </div>
      ) : null}
    </li>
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
          drawers.map((drawer, at) => {
            const unit = Math.floor(at / 2);
            return drawer ? <OneDrawer key={drawer.key} drawer={drawer} piece={`cat_row_${pieces[unit]}`} side={at % 2} from={[unit * ROW.width, row * ROW.height]} /> : null;
          }),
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

/** The box on top of the cabinet: up to three of the books being read on cards with a tab, the one last read in at the front. All of it opens their list. */
function ReadingBox({ books, units }: { books: Book[]; units: number }) {
  const { t } = useI18n();
  const cards = cardsOf(books);
  const name = `cat${units > 1 ? "2" : ""}_top_${cards.length}`;
  const { places, width } = PARTS[name];
  const front = cards[0];
  const progress = front ? progressOf(front) : null;
  // The box is in the middle of its picture, and as wide as on a phone.
  const from = (width - PARTS.cat_top_0.width) / 2;
  const inBox = ([left, top, right, bottom]: Place): CSSProperties => placeStyle([left - from, top, right - from, bottom]);
  return (
    <div className="reading-box">
      <Piece name={name} />
      <Link href="/?status=READING" className="box-front" style={{ left: from }} data-testid="open-READING">
        <span className="drawer-label" style={inBox(places.label)}>
          <OnCard name={t("status_reading")} count={books.filter((book) => book.status === "READING").length} />
        </span>
        {cards.map((book, i) => (
          <Fragment key={book.id}>
            <span className="sr-only">, </span>
            <span className="card-tab" style={inBox(places[`tab${i}`])} data-testid="reading-card">
              <Fitted>{book.title}</Fitted>
            </span>
            {/* What there is to say about the one in front follows its title, as it is read out. */}
            {book === front ? (
              <span className="card-front" style={inBox(places.body)}>
                <Fitted className="card-who">{front.authors}</Fitted> {progress === null ? null : <span>{t("lists_card_page", front.currentPage, front.pageCount)}</span>}
                {progress === null ? null : <span className="card-progress" style={{ "--part": progress } as CSSProperties} />}
              </span>
            ) : null}
          </Fragment>
        ))}
      </Link>
    </div>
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
