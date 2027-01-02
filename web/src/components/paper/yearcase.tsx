"use client";

// The case with the books of a year (tools/render/reference/PAGES.md, "Statistics"): two shelves with room for
// six months each, on which every book that was finished lies in its month, and three drawers below them. What
// lies where is worked out in lib/yearcase.ts.

import { memo, useMemo } from "react";
import type { CSSProperties } from "react";
import { utcZone } from "@/lib/dates";
import type { Book } from "@/lib/model";
import type { Place } from "@/lib/parts";
import { PARTS } from "@/lib/parts";
import { stampMonth } from "@/lib/stamps";
import type { LyingBook, Stack } from "@/lib/yearcase";
import { booksOfYear, lyingTitle, stackOf } from "@/lib/yearcase";
import { nameOfMonth } from "../Charts";
import { useI18n } from "../i18n";
import { measureSpine, useFontsReady } from "../measure";
import type { FrontPlace } from "./drawer";
import { DrawerPull } from "./drawer";
import { Fitted, useLight } from "./light";
import { PencilCircle } from "./marks";
import { Slip } from "./papers";
import { Piece, pieceUrl, placeStyle } from "./Piece";
import { useTinted } from "./tint";

const CASE = PARTS.year_case;
/** The uprights begin here: what lies on the boards throws no shadow on them. */
const UPRIGHT_FROM = 340;
/** How high the spine of each of the twelve lying books is. */
const THICK = Array.from({ length: 12 }, (_, piece) => {
  const [, top, , bottom] = PARTS[`lying_${piece}`].places.spine;
  return bottom - top;
});
/** From the place of a label to the edges of its drawer. */
const DRAWER: FrontPlace = { beside: 10.5, above: 12, below: 37.5 };
/** So far down the spine is the middle of the capitals of a title, and so much higher still: a spine is round, and one looks at it from above. */
const TITLE_AT = { part: 0.565, up: 0.7 };

/** Where a [month], counted from 0, is: all the room above its board, down to its name on the edge of that. */
function placeOf(month: number): Place {
  const [left, , right, bottom] = CASE.places[`months${Math.floor(month / 6)}`];
  const wide = (right - left) / 6;
  const from = left + (month % 6) * wide;
  return [from, CASE.places[month < 6 ? "year" : "months0"][3], from + wide, bottom];
}

/** The months in three letters, as they are stamped: the browsers do not agree how to shorten them. */
export function shortMonth(month: number, lang: "en" | "de"): string {
  return stampMonth(Date.UTC(2024, month, 15), lang, utcZone).slice(0, 3);
}

/** A book of a stack: its picture in its colour, the gold on it, and its title. It is as high as the pressed stack lets it be. */
const Lying = memo(function Lying({ lying: { book, piece, shift, up, thick, look } }: { lying: LyingBook }) {
  const light = useLight();
  const picture = useTinted(`lying_${piece}`, light, look.color);
  useFontsReady();
  const { width, height, places } = PARTS[`lying_${piece}`];
  const [left, top, right, bottom] = places.spine;
  const flat = thick / (bottom - top);
  const title = lyingTitle(book.title.trim(), thick, right - left, measureSpine);
  const at = (top + (bottom - top) * TITLE_AT.part - TITLE_AT.up) * flat;
  return (
    <span className="lying" style={{ left: shift, bottom: up - (height - bottom) * flat, width, height: height * flat, visibility: picture ? undefined : "hidden" }}>
      {picture ? <img src={picture} alt="" draggable={false} /> : null}
      <img src={pieceUrl(`lying_gold_${piece}`, light)} alt="" draggable={false} />
      <span className="lying-title" data-foil={look.foil ? "" : undefined} style={{ left: (left + right) / 2, top: at, color: look.foil ? undefined : look.ink, fontSize: title.size, "--stretch": title.stretch } as CSSProperties}>
        {title.text}
      </span>
      {/* It darkens what it lies on a little, where the two touch. */}
      {up > 0 ? <span className="lying-touch" style={{ left, width: right - left, top: bottom * flat }} /> : null}
    </span>
  );
});

/** What was finished in a month, as a stack. The rest of a very high one is a number on a tag that looks out of it. */
function StackView({ stack, month }: { stack: Stack; month: number }) {
  const [left, , right] = placeOf(month);
  const deck = CASE.lines.deck[Math.floor(month / 6)];
  const wide = PARTS.lying_0.width;
  return (
    <span className="month-stack" style={{ left: (left + right - wide) / 2, top: deck, width: wide }}>
      {stack.drawn.map((lying) => (
        <Lying key={lying.book.id} lying={lying} />
      ))}
      {stack.more > 0 ? (
        <Slip as="span" kind="card" corner={2} tilt={5} inside="1px 4px" className="stack-more" style={{ top: 3 - stack.high }}>
          +{stack.more}
        </Slip>
      ) : null}
    </span>
  );
}

export interface CaseDrawer {
  key: string;
  label: string;
  href: string;
  testId: string;
}

/**
 * The case itself. All of a month is one thing to press ([onMonth]) and one thing for a screen reader; one without
 * a book has nothing to show. [now] is the month that is running, and [chosen] the one whose books are on a slip.
 */
export function YearCase({ books, year, now, chosen, onMonth, drawers }: { books: Book[]; year: number; now: number | null; chosen: number | null; onMonth: (month: number) => void; drawers: CaseDrawer[] }) {
  const { t, plural, lang, locale } = useI18n();
  const stacks = useMemo(() => booksOfYear(books, year).map((month) => stackOf(month, THICK)), [books, year]);
  const shadow = PARTS.lying_shadow;
  return (
    <div className="year-case" style={{ width: CASE.width, height: CASE.height }} data-testid="year-case">
      <Piece name="year_case" />
      <h2 className="pressed-in-wood case-year" style={placeStyle(CASE.places.year)}>
        <span aria-hidden="true">{year}</span>
        <span className="sr-only">{`${t("stats_books_per_month")}, ${year}`}</span>
      </h2>
      {/* First the shadows of all stacks, which end at the upright, then the books. */}
      <span className="stack-shadows" style={{ width: UPRIGHT_FROM, height: CASE.height }} aria-hidden="true">
        {stacks.map(({ drawn }, month) => {
          if (drawn.length === 0) return null;
          const [left, , right] = placeOf(month);
          return <Piece key={month} name="lying_shadow" style={{ position: "absolute", left: (left + right - PARTS.lying_0.width) / 2, top: CASE.lines.deck[Math.floor(month / 6)] - shadow.lines.foot[0] }} />;
        })}
      </span>
      <div className="stacks" aria-hidden="true">
        {stacks.map((stack, month) => (stack.drawn.length > 0 ? <StackView key={month} stack={stack} month={month} /> : null))}
      </div>
      <ul className="case-months">
        {stacks.map((stack, month) => {
          const place = placeOf(month);
          const says = `${nameOfMonth(locale, month + 1)}: ${plural("book_count", stack.books.length)}`;
          const name = (
            <span className={month === now ? "pressed-in-wood case-month case-month-now" : "pressed-in-wood case-month"} aria-hidden="true" style={{ height: CASE.places.months0[3] - CASE.places.months0[1] }}>
              <span className="circled">
                {month === chosen ? <PencilCircle /> : null}
                <span>{shortMonth(month, lang)}</span>
              </span>
            </span>
          );
          return (
            <li key={month} style={placeStyle(place)}>
              {stack.books.length > 0 ? (
                <button type="button" aria-label={says} aria-pressed={month === chosen} onClick={() => onMonth(month)} data-testid={`month-${month + 1}`}>
                  {name}
                </button>
              ) : (
                <span data-testid={`month-${month + 1}`}>
                  <span className="sr-only">{says}</span>
                  {name}
                </span>
              )}
            </li>
          );
        })}
      </ul>
      <nav aria-label={t("tab_stats")}>
        {drawers.map(({ key, label, href, testId }, i) => (
          <DrawerPull key={key} piece="year_case" label={CASE.places[`label${i}`]} front={DRAWER} href={href} data-testid={testId}>
            <Fitted className="case-label">{label}</Fitted>
          </DrawerPull>
        ))}
      </nav>
    </div>
  );
}
