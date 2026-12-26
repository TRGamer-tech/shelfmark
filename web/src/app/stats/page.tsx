"use client";

// Statistics (ui/stats/StatsScreen.kt): the books of the year lie in their months, three drawers lead to the
// calendar, the look back and the milestones, and what else there is to count is pinned below them.

import { useMemo, useState } from "react";
import type { ReactNode } from "react";
import { monthLetters, monthName, nameOfMonth, weekdayNames } from "@/components/Charts";
import { useI18n } from "@/components/i18n";
import { formatKey } from "@/components/labels";
import { useLibrary } from "@/components/library";
import { CardLine, CardLines, IndexCard, WallPage, useWide } from "@/components/paper/frame";
import { ChartSlip, CountSlip, LedgerGoals, LedgerSheet, LedgerTable, TypedSlip } from "@/components/paper/ledger";
import { Hand, Print, Typed } from "@/components/paper/light";
import { Stars } from "@/components/paper/marks";
import { Furniture, Piece } from "@/components/paper/Piece";
import { RisingSlip, SlipBook } from "@/components/paper/rising";
import { YearCase } from "@/components/paper/yearcase";
import { dayAndMonth, fromEpochDay, today } from "@/lib/dates";
import { ledgerRows, spaced } from "@/lib/ledger";
import { formatRating } from "@/lib/libraryLogic";
import { PARTS } from "@/lib/parts";
import { computeStats, goalProgress } from "@/lib/stats";
import { booksOfYear } from "@/lib/yearcase";

/** As many goals as this page has always shown. */
const GOALS_SHOWN = 3;

export default function StatsPage() {
  const { t, plural, locale } = useI18n();
  const { vault } = useLibrary();
  const wide = useWide();
  const day = today();
  const { year, month } = fromEpochDay(day);
  const [chosen, setChosen] = useState<number | null>(null);
  const stats = useMemo(() => computeStats(vault.books, vault.sessions, vault.quotes.length, day), [vault.books, vault.sessions, vault.quotes.length, day]);
  const goals = useMemo(() => vault.goals.filter((g) => !g.archived).slice(0, GOALS_SHOWN).map((g) => goalProgress(g, vault.books, vault.sessions, day)), [vault.goals, vault.books, vault.sessions, day]);
  const rounded = (value: number) => (value > 0 ? formatRating(Math.round(value * 10) / 10, locale) : "-");
  const months = Array.from({ length: 12 }, (_, i) => nameOfMonth(locale, i + 1));

  const lead = [
    { key: "calendar", label: t("calendar_title"), href: "/stats/calendar", testId: "open-calendar" },
    { key: "recap", label: t("recap_title"), href: "/stats/recap", testId: "open-recap" },
    { key: "milestones", label: t("milestones_title"), href: "/stats/milestones", testId: "open-milestones" },
  ];
  const icons = { calendar: "calendar", recap: "sparkle", milestones: "trophy" } as const;

  const finished = chosen === null ? [] : booksOfYear(vault.books, year)[chosen];
  const slip =
    chosen === null ? null : (
      <RisingSlip about={monthName(locale, year, chosen + 1)} pinned={wide} onClose={() => setChosen(null)} testId="month-slip">
        <Typed as="p" size={12.5} ink="soft">
          {plural("book_count", finished.length)}
        </Typed>
        {finished.map((book) => (
          <SlipBook
            key={book.id}
            book={book}
            remark={
              <Print as="span" size={14} ink="soft">
                {dayAndMonth(book.finishedOn, locale)}
              </Print>
            }
          />
        ))}
      </RisingSlip>
    );

  const count = ([name, amount]: [string, number]) => ({ key: name, label: name, count: amount });
  const papers: Record<string, ReactNode> = {
    ledger: (
      <LedgerSheet key="ledger" tack="two" tilt={-0.5} testId="year-card">
        <Hand as="h2" size={26} weight={600} className="ledger-title">
          {t("stats_ledger", year)}
        </Hand>
        <LedgerTable rows={ledgerRows(stats)} year={year} />
        <LedgerGoals goals={goals} href="/stats/goals" />
      </LedgerSheet>
    ),
    authors: stats.topAuthors.length > 0 ? <CountSlip key="authors" id="authors" title={t("stats_top_authors")} tilt={0.6} lines={stats.topAuthors.map(count)} testId="authors-slip" /> : null,
    pages: <ChartSlip key="pages" id="pages" title={t("stats_pages_per_month")} values={stats.thisYear.pagesPerMonth} short={monthLetters(locale)} names={months} squares={2} testId="pages-slip" />,
    weekdays: stats.pagesByWeekday.some((pages) => pages > 0) ? (
      <ChartSlip key="weekdays" id="weekdays" title={t("stats_by_weekday")} values={stats.pagesByWeekday} short={weekdayNames(locale)} names={weekdayNames(locale, "long")} squares={3} testId="weekdays-slip" />
    ) : null,
    genres: stats.topGenres.length > 0 ? <CountSlip key="genres" id="genres" title={t("stats_top_genres")} lines={stats.topGenres.map(count)} testId="genres-slip" /> : null,
    formats: stats.byFormat.length > 0 ? <CountSlip key="formats" id="formats" title={t("stats_by_format")} lines={stats.byFormat.map(([format, amount]) => ({ key: format, label: t(formatKey(format)), count: amount }))} testId="formats-slip" /> : null,
    ratings: stats.byRating.some((amount) => amount > 0) ? <CountSlip key="ratings" id="ratings" title={t("stats_by_rating")} lines={stats.byRating.map((amount, i) => ({ key: String(i), label: <Stars rating={i + 1} size={15} />, count: amount }))} testId="ratings-slip" /> : null,
    library: (
      <TypedSlip
        key="library"
        id="library"
        title={t("stats_library")}
        lines={[
          { label: t("stats_total"), value: spaced(stats.totalBooks) },
          { label: t("status_read"), value: spaced(stats.read) },
          { label: t("status_unread"), value: spaced(stats.unread) },
          { label: t("status_wishlist"), value: spaced(stats.wishlist) },
          { label: t("stats_average_rating"), value: rounded(stats.averageRating) },
          { label: t("stats_average_spice"), value: rounded(stats.averageSpice) },
        ]}
        testId="library-card"
      />
    ),
  };
  const pinned = (...keys: string[]) => keys.map((key) => papers[key]);

  const furniture = (
    <Furniture most={wide ? 1.15 : 1.25} className="year-furniture">
      <YearCase books={vault.books} year={year} now={month - 1} chosen={chosen} onMonth={(next) => setChosen(next === chosen ? null : next)} drawers={lead} />
      {/* The door below goes down to the floor. On a phone the slips are pinned to it. */}
      <div className="year-door">
        {/* Its picture begins as far above as the case is high: so the grain of the uprights goes on without a joint. */}
        <Piece name="year_panel" repeat="y" style={{ backgroundPositionY: -PARTS.year_case.height }} />
        {wide ? null : <div className="pinned-slips">{pinned("ledger", "authors", "pages", "weekdays", "genres", "formats", "ratings", "library")}</div>}
      </div>
    </Furniture>
  );

  return (
    <WallPage title={t("tab_stats")} className="furniture-page" testId="stats-page">
      <IndexCard>
        <CardLines>
          {lead.map(({ key, label, href }) => (
            <CardLine key={key} icon={icons[key as keyof typeof icons]} href={href} data-testid={`card-${key}`}>
              {label}
            </CardLine>
          ))}
          <CardLine icon="flag" href="/stats/goals" data-testid="card-goals">
            {t("goals_manage")}
          </CardLine>
          <CardLine icon="settings" href="/settings" data-testid="card-settings">
            {t("settings_title")}
          </CardLine>
        </CardLines>
      </IndexCard>
      {wide ? (
        <div className="beside-furniture">
          {furniture}
          {/* One column of slips on the wall, and two where there is room: then the second one is read after the first. */}
          <div className="wall-slips">
            <div className="pinned-slips">
              {slip}
              {pinned("ledger", "pages", "genres", "library")}
            </div>
            <div className="pinned-slips">{pinned("authors", "weekdays", "formats", "ratings")}</div>
          </div>
        </div>
      ) : (
        <>
          {furniture}
          {slip}
        </>
      )}
    </WallPage>
  );
}
