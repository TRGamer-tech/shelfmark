"use client";

// Looks back at one month or one year, as pages out of a diary: what was read, how much, and when
// (ui/stats/RecapScreen.kt).

import Link from "next/link";
import { useMemo, useState } from "react";
import type { ReactNode } from "react";
import { monthName, weekdayNames } from "@/components/Charts";
import { useDuration, useI18n } from "@/components/i18n";
import { useLibrary } from "@/components/library";
import { Album } from "@/components/paper/Album";
import { SlipColumns, useColumnsWidth } from "@/components/paper/SlipColumns";
import { DeskPage, useWide } from "@/components/paper/frame";
import { Cover, Hand, Print } from "@/components/paper/light";
import { Stars } from "@/components/paper/marks";
import { Slip, TitleSlip } from "@/components/paper/papers";
import { Choice, Choices } from "@/components/paper/press";
import { IconButton } from "@/components/ui";
import { daysInMonth, formatDay, fromEpochDay, toEpochDay, today } from "@/lib/dates";
import type { ReaderType, TimeOfDay } from "@/lib/insights";
import { loggedOn, recap as makeRecap } from "@/lib/insights";
import { spaced } from "@/lib/ledger";
import { formatPrice, formatRating } from "@/lib/libraryLogic";

const READER_KEYS: Record<ReaderType, string> = {
  QUIET_SHELF: "reader_quiet",
  WEEKEND_READER: "reader_weekend",
  EARLY_BIRD: "reader_early",
  AFTERNOON_ESCAPIST: "reader_afternoon",
  EVENING_UNWINDER: "reader_evening",
  NIGHT_OWL: "reader_night",
};

const TIME_KEYS: Record<TimeOfDay, string> = { MORNING: "time_morning", AFTERNOON: "time_afternoon", EVENING: "time_evening", NIGHT: "time_night" };

/** Something worth remembering: a small word for what it is, and below it what it was. One about a book leads to it. */
function Fact({ label, value, href, beside }: { label: string; value: string; href?: string; beside?: ReactNode }) {
  const inner = (
    <>
      <span>
        <Print as="span" size={13.5} ink="faint">
          {label}
        </Print>{" "}
        <Print as="span" size={17} weight={600}>
          {value}
        </Print>
      </span>
      {beside}
    </>
  );
  return href ? (
    <Link href={href} className="diary-fact">
      {inner}
    </Link>
  ) : (
    <div className="diary-fact">{inner}</div>
  );
}

export default function RecapPage() {
  const { t, plural, locale } = useI18n();
  const duration = useDuration();
  const wide = useWide();
  const width = useColumnsWidth();
  const { vault } = useLibrary();
  const [yearly, setYearly] = useState(false);
  const [monthIndex, setMonthIndex] = useState(() => {
    const { year, month } = fromEpochDay(today());
    return year * 12 + month - 1;
  });
  const year = Math.floor(monthIndex / 12);
  const month = (monthIndex % 12) + 1;
  const from = yearly ? toEpochDay(year, 1, 1) : toEpochDay(year, month, 1);
  const to = yearly ? toEpochDay(year, 12, 31) : toEpochDay(year, month, daysInMonth(year, month));
  const recap = useMemo(() => makeRecap(vault.books, vault.sessions, vault.purchases, from, to), [vault.books, vault.sessions, vault.purchases, from, to]);
  const ranked = (items: [string, number][]) => items.map(([name, count]) => `${name} (${count})`).join(", ");
  const best = recap.bestDay && loggedOn(recap.bestDay);
  const highlights = recap.bestRated !== null || recap.longest !== null || recap.bestDay !== null || recap.favouriteWeekday !== null;
  const step = yearly ? 12 : 1;

  const numbers: [string, string][] = [
    [t("stats_books_finished"), spaced(recap.finished.length)],
    [t("stats_pages"), spaced(recap.pages)],
    [t("stats_time"), duration(recap.minutes)],
    [t("stats_sessions"), spaced(recap.sessions)],
    [t("recap_reading_days"), spaced(recap.readingDays)],
    [t("stats_streak_best"), plural("days", recap.bestStreak)],
  ];

  const slips = {
    title: (
      <TitleSlip key="title" kind="book" title={t("recap_title")}>
        <Choices label={t("recap_title")} className="recap-span">
          <Choice selected={!yearly} onClick={() => setYearly(false)} data-testid="recap-month">
            {t("recap_month")}
          </Choice>
          <Choice selected={yearly} onClick={() => setYearly(true)} data-testid="recap-year">
            {t("recap_year")}
          </Choice>
        </Choices>
        <div className="recap-turn">
          <IconButton icon="left" size={26} label={t("calendar_previous")} onClick={() => setMonthIndex(monthIndex - step)} data-testid="recap-prev" />
          <Cover as="h2" size={20} aria-live="polite" data-testid="recap-period">
            {yearly ? String(year) : monthName(locale, year, month)}
          </Cover>
          <IconButton icon="right" size={26} label={t("calendar_next")} onClick={() => setMonthIndex(monthIndex + step)} data-testid="recap-next" />
        </div>
        <Hand as="h3" size={28} className="reader-type" data-testid="reader-type">
          {t(READER_KEYS[recap.readerType])}
        </Hand>
        <Print size={17} ink="soft">
          {t(`${READER_KEYS[recap.readerType]}_text`)}
        </Print>
      </TitleSlip>
    ),
    numbers: (
      <Slip key="numbers" kind="book" title={t("recap_numbers")} testId="recap-numbers">
        <dl className="diary-numbers">
          {numbers.map(([label, value]) => (
            <div key={label}>
              <Print as="dt" size={16}>
                {label}
              </Print>
              <Hand as="dd" size={22} weight={600}>
                {value}
              </Hand>
            </div>
          ))}
        </dl>
      </Slip>
    ),
    finished:
      recap.finished.length > 0 ? (
        <Slip key="finished" kind="book" title={t("recap_finished")} testId="recap-finished">
          <Album key={from + to} books={recap.finished} />
        </Slip>
      ) : null,
    highlights: highlights ? (
      <Slip key="highlights" kind="book" title={t("recap_highlights")} testId="recap-highlights">
        {recap.bestRated ? <Fact label={t("recap_best_rated")} value={recap.bestRated.title} href={`/book?id=${recap.bestRated.id}`} beside={<Stars rating={recap.bestRated.rating} size={16} />} /> : null}
        {recap.longest ? <Fact label={t("recap_longest")} value={`${recap.longest.title} (${plural("pages_count", recap.longest.pageCount)})`} href={`/book?id=${recap.longest.id}`} /> : null}
        {recap.bestDay && best ? <Fact label={t("recap_best_day")} value={`${formatDay(recap.bestDay.day, locale)}: ${best.pages > 0 ? plural("pages_count", best.pages) : duration(best.minutes)}`} /> : null}
        {recap.averageRating > 0 ? <Fact label={t("stats_average_rating")} value={formatRating(Math.round(recap.averageRating * 10) / 10, locale)} /> : null}
        {recap.favouriteWeekday !== null ? <Fact label={t("recap_favourite_weekday")} value={weekdayNames(locale, "long")[recap.favouriteWeekday - 1]} /> : null}
        {recap.favouriteTime !== null ? <Fact label={t("recap_favourite_time")} value={t(TIME_KEYS[recap.favouriteTime])} /> : null}
      </Slip>
    ) : null,
    favourites:
      recap.topAuthors.length > 0 || recap.topGenres.length > 0 ? (
        <Slip key="favourites" kind="book" title={t("recap_favourites")} testId="recap-favourites">
          {recap.topAuthors.length > 0 ? <Fact label={t("stats_top_authors")} value={ranked(recap.topAuthors)} /> : null}
          {recap.topGenres.length > 0 ? <Fact label={t("stats_top_genres")} value={ranked(recap.topGenres)} /> : null}
        </Slip>
      ) : null,
    spent:
      recap.spent.size > 0 ? (
        <Slip key="spent" kind="book" title={t("recap_spent")} testId="recap-spent">
          {Array.from(recap.spent.entries()).map(([currency, amount]) => (
            <Hand key={currency} as="p" size={24} weight={600}>
              {formatPrice(amount, currency, locale)}
            </Hand>
          ))}
        </Slip>
      ) : null,
  };

  return (
    <DeskPage title={t("recap_title")} titled back="/stats" width={width} testId="recap-page">
      {/* In a wide window the covers and what was best lie beside the numbers. */}
      <SlipColumns>{wide ? [[slips.title, slips.numbers, slips.favourites, slips.spent], [slips.finished, slips.highlights]] : [[slips.title, slips.numbers, slips.finished, slips.highlights, slips.favourites, slips.spent]]}</SlipColumns>
    </DeskPage>
  );
}
