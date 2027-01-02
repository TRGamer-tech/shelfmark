"use client";

// The calendar as a printer's type case (tools/render/reference/PAGES.md, "Calendar"): a compartment for every day of
// a month, with the light on and the book in it where somebody read, and below them the year as holes that
// light comes through. Which day is where and how bright is worked out in lib/typecase.ts.

import { memo, useMemo } from "react";
import type { DaySummary } from "@/lib/insights";
import type { Book } from "@/lib/model";
import { PARTS } from "@/lib/parts";
import type { Hole, MonthSum, Strength } from "@/lib/typecase";
import { HOLE_WEEKS, booksOfDay, glowOf, weeksOf, yearHoles } from "@/lib/typecase";
import { monthName, weekdayNames } from "../Charts";
import { useDuration, useI18n } from "../i18n";
import { Icon } from "../icons";
import { Fitted, useLight } from "./light";
import { PencilCircle } from "./marks";
import { Piece, pieceUrl, placeStyle } from "./Piece";
import { SmallCover } from "./SmallCover";

/** The compartments begin this far from the left edge of the furniture, and each is this wide. */
const ROW_AT = 20;
const [ROW, HEAD, FOOT] = [PARTS.case_row_0, PARTS.case_head, PARTS.case_foot];
const DAY_WIDE = ROW.width / 7;
/** There are three pictures of a row, which take turns. */
const ROW_PICTURES = 3;
/** A cover in its compartment, and how far to the right a second one looks out behind it. */
const COVER = { wide: 30, high: 44, second: 6 };
/** What stands a little back in the case is seen a little nearer to its middle. */
const DEEPER = 0.99;

/** The words for how much was read on a day: "43 pages · 1 h 10 min", or that a book was finished where nobody knows more. */
export function useDayAmount(): (summary: DaySummary) => string {
  const { t, plural } = useI18n();
  const duration = useDuration();
  return (summary) => [summary.pages > 0 ? plural("pages_count", summary.pages) : "", summary.minutes > 0 ? duration(summary.minutes) : ""].filter(Boolean).join(" · ") || t("calendar_finished_only");
}

/** The month on its label with an arrow at both sides, and the days of the week on the rail below. */
export function CaseHead({ year, month, onTurn }: { year: number; month: number; onTurn: (by: number) => void }) {
  const { t, locale } = useI18n();
  const arrow = (by: number, icon: "left" | "right", label: string, testId: string) => (
    <button type="button" className="case-arrow" aria-label={label} title={label} onClick={() => onTurn(by)} data-testid={testId}>
      <Icon name={icon} size={24} />
    </button>
  );
  return (
    <div className="case-head" style={{ height: HEAD.height }}>
      <Piece name="case_head" />
      <div className="case-title" style={placeStyle(HEAD.places.month)}>
        {arrow(-1, "left", t("calendar_previous"), "calendar-prev")}
        <h2 aria-live="polite" data-testid="calendar-month">
          <Fitted>{monthName(locale, year, month)}</Fitted>
        </h2>
        {arrow(1, "right", t("calendar_next"), "calendar-next")}
      </div>
      <div className="pressed-in-wood case-week" style={placeStyle(HEAD.places.week)} aria-hidden="true">
        {weekdayNames(locale).map((name) => (
          <span key={name}>{name}</span>
        ))}
      </div>
    </div>
  );
}

/** One day: its compartment with what stands in it, and its number on the board below. All of it is one thing to press. */
const Day = memo(function Day({ day, number, column, row, summary, light, books, now, chosen, onChoose }: { day: number; number: number; column: number; row: number; summary: DaySummary | undefined; light: number; books: Map<number, Book>; now: boolean; chosen: boolean; onChoose: (day: number) => void }) {
  const { locale } = useI18n();
  const amount = useDayAmount();
  const { places, lines, width } = PARTS[`case_row_${row}`];
  const [, top, , bottom] = places[`day${column}`];
  const left = column * DAY_WIDE;
  const standing = booksOfDay(summary, books);
  const date = new Intl.DateTimeFormat(locale, { dateStyle: "long", timeZone: "UTC" }).format(new Date(day * 86_400_000));
  // The eye is in front of the middle of the case.
  const middle = width / 2 + (left + DAY_WIDE / 2 - width / 2) * DEEPER - left;
  return (
    <button
      type="button"
      className="case-day"
      style={{ left, width: DAY_WIDE }}
      aria-label={[date, summary ? amount(summary) : "", ...standing.map((book) => book.title)].filter(Boolean).join(", ")}
      aria-pressed={chosen}
      onClick={() => onChoose(day)}
      data-testid={`day-${number}`}
    >
      {standing
        .slice(0, 2)
        .map((book, i) => <SmallCover key={book.id} book={book} width={COVER.wide} height={COVER.high} light={light} style={{ left: middle - COVER.wide / 2 + i * COVER.second, top: lines.floor[0] - COVER.high - i }} />)
        .reverse()}
      <span className="case-number" style={{ top, height: bottom - top }}>
        {now ? <span className="case-today" /> : null}
        <span className={`circled ${now ? "" : "pressed-in-wood"}`} data-read={summary ? "" : undefined}>
          {chosen ? <PencilCircle /> : null}
          <span>{number}</span>
        </span>
      </span>
    </button>
  );
});

/** A week: the wood with the light in its compartments, and the days in it. It is one layer: the light is added to what lies below it there and nowhere else. */
function Week({ week, days, books, most, first, now, chosen, index, onChoose }: { week: (number | null)[]; days: Map<number, DaySummary>; books: Map<number, Book>; most: number; first: number; now: number; chosen: number | null; index: number; onChoose: (day: number) => void }) {
  const light = useLight();
  const row = index % ROW_PICTURES;
  const glows = week.map((day) => (day === null ? 0 : glowOf(days.get(day), most)));
  return (
    <div className="case-week-row" style={{ width: ROW.width, height: ROW.height }}>
      <Piece name={`case_row_${row}`} />
      {glows.map((glow, column) => (glow > 0 ? <img key={column} className="case-glow" src={pieceUrl("case_glow", light)} alt="" draggable={false} style={{ left: column * DAY_WIDE, width: PARTS.case_glow.width, height: PARTS.case_glow.height, opacity: glow }} /> : null))}
      {week.map((day, column) => (day === null ? null : <Day key={day} day={day} number={day - first + 1} column={column} row={row} summary={days.get(day)} light={glows[column]} books={books} now={day === now} chosen={day === chosen} onChoose={onChoose} />))}
    </div>
  );
}

/** All days of a month, with an upright at both sides. */
export function CaseDays({ year, month, days, books, most, now, chosen, onChoose }: { year: number; month: number; days: Map<number, DaySummary>; books: Map<number, Book>; most: number; now: number; chosen: number | null; onChoose: (day: number) => void }) {
  const weeks = weeksOf(year, month);
  const first = weeks[0].find((day) => day !== null) ?? 0;
  return (
    <div className="case-days" style={{ paddingLeft: ROW_AT }}>
      <Piece name="side_left" repeat="y" className="upright" style={{ left: 5, top: 0 }} />
      <Piece name="side_right" repeat="y" className="upright" style={{ right: 5, top: 0 }} />
      {weeks.map((week, index) => (
        <Week key={index} index={index} week={week} days={days} books={books} most={most} first={first} now={now} chosen={chosen} onChoose={onChoose} />
      ))}
    </div>
  );
}

/** The light that comes through the holes, from the weakest to the strongest. The two strongest have a shine around them. */
const LIGHTS = ["#8a5426", "#c98237", "#ffbf66", "#fff0c4"];
const SHINE = 2.4;

const discs = (holes: Hole[], [left, top, apart, radius]: number[]) => holes.map(({ week, weekday }) => `M${(left + week * apart - radius).toFixed(2)} ${(top + weekday * apart).toFixed(2)}a${radius} ${radius} 0 1 0 ${2 * radius} 0a${radius} ${radius} 0 1 0 ${-2 * radius} 0z`).join("");

/** The year on the board: the furniture has the holes, and what is drawn here is the light behind them. */
function YearOfHoles({ holes, label }: { holes: Hole[]; label: string }) {
  const place = FOOT.lines.holes;
  const [left, top, apart, radius] = place;
  const lit = (strength: Strength) => holes.filter((hole) => hole.strength === strength);
  return (
    <svg className="case-holes" width={FOOT.width} height={FOOT.height} viewBox={`0 0 ${FOOT.width} ${FOOT.height}`} role="img" aria-label={label} data-testid="heatmap">
      <defs>
        {[0.3, 0.62].map((alpha, i) => (
          <radialGradient key={i} id={`hole-shine-${i + 3}`}>
            <stop offset="0.42" stopColor="#ffd98a" stopOpacity={alpha} />
            <stop offset="1" stopColor="#ffd98a" stopOpacity="0" />
          </radialGradient>
        ))}
      </defs>
      {/* The last day of a leap year that began on a Sunday has no hole in the furniture. */}
      <path d={discs(holes.filter((hole) => hole.week >= HOLE_WEEKS), place)} fill="#17100b" />
      {([3, 4] as const).map((strength) => (
        <g key={strength} fill={`url(#hole-shine-${strength})`}>
          {lit(strength).map(({ week, weekday }) => (
            <circle key={`${week} ${weekday}`} cx={left + week * apart} cy={top + weekday * apart} r={radius * SHINE} />
          ))}
        </g>
      ))}
      {([1, 2, 3, 4] as const).map((strength) => (
        <path key={strength} d={discs(lit(strength), place)} fill={LIGHTS[strength - 1]} data-strength={strength} />
      ))}
    </svg>
  );
}

/** Below the days: what the month came to on a label, and the year as holes with light behind the days on which something was read. */
export function CaseFoot({ sum, year, days }: { sum: MonthSum; year: number; days: Map<number, DaySummary> }) {
  const { t, plural } = useI18n();
  const duration = useDuration();
  const { holes, reading } = useMemo(() => yearHoles(year, days), [year, days]);
  const said = plural("reading_days", reading);
  return (
    <div className="case-foot" style={{ height: FOOT.height }}>
      <Piece name="case_foot" />
      <p className="case-sum" style={placeStyle(FOOT.places.sum)} data-testid="month-summary">
        <Fitted>{t("calendar_month_summary", sum.pages, duration(sum.minutes), sum.finished)}</Fitted>
      </p>
      <h2 className="pressed-in-wood case-year-title" style={placeStyle(FOOT.places.title)}>
        {t("calendar_year", year)}
      </h2>
      <YearOfHoles holes={holes} label={`${t("calendar_year", year)}: ${said}`} />
      <div className="pressed-in-wood case-scale" style={placeStyle(FOOT.places.foot)}>
        <span data-testid="reading-days">{said}</span>
        <span aria-hidden="true">
          {t("calendar_less")}
          {LIGHTS.map((colour) => (
            <i key={colour} style={{ background: colour }} />
          ))}
          {t("calendar_more")}
        </span>
      </div>
    </div>
  );
}
