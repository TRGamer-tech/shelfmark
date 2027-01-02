"use client";

// A month at a glance, as a printer's type case (ui/stats/CalendarScreen.kt): the more was read on a day, the brighter
// is its compartment, and the book stands in it.

import { useCallback, useMemo, useState } from "react";
import { useI18n } from "@/components/i18n";
import { useLibrary } from "@/components/library";
import { WallPage, useWide } from "@/components/paper/frame";
import { Hand, Print, Typed } from "@/components/paper/light";
import { Furniture } from "@/components/paper/Piece";
import { RisingSlip, SlipBook } from "@/components/paper/rising";
import { CaseDays, CaseFoot, CaseHead, useDayAmount } from "@/components/paper/typecase";
import { fromEpochDay, today } from "@/lib/dates";
import { daySummaries } from "@/lib/insights";
import { stampDay } from "@/lib/stamps";
import { booksOfDay, monthSum } from "@/lib/typecase";

export default function CalendarPage() {
  const { t, lang } = useI18n();
  const amount = useDayAmount();
  const { vault } = useLibrary();
  const wide = useWide();
  const now = today();
  const thisMonth = useMemo(() => {
    const { year, month } = fromEpochDay(now);
    return year * 12 + month - 1;
  }, [now]);
  const [monthIndex, setMonthIndex] = useState(thisMonth);
  // In a wide window the slip of today hangs beside the case at first.
  const [chosen, setChosen] = useState<number | null>(() => (wide ? now : null));
  const days = useMemo(() => daySummaries(vault.books, vault.sessions), [vault.books, vault.sessions]);
  const books = useMemo(() => new Map(vault.books.map((b) => [b.id, b])), [vault.books]);

  const year = Math.floor(monthIndex / 12);
  const month = (monthIndex % 12) + 1;
  const sum = useMemo(() => monthSum(days, year, month), [days, year, month]);
  const choose = useCallback((day: number) => setChosen((before) => (before === day ? null : day)), []);
  const turn = (by: number) => {
    setMonthIndex(monthIndex + by);
    setChosen(wide && monthIndex + by === thisMonth ? now : null);
  };

  const summary = chosen === null ? undefined : days.get(chosen);
  const slip =
    chosen === null ? null : (
      <RisingSlip about={stampDay(chosen, lang)} pinned={wide} onClose={wide ? undefined : () => setChosen(null)} testId="day-card">
        {!summary ? (
          <Print size={17} ink="soft">
            {t("calendar_nothing")}
          </Print>
        ) : (
          <>
            <Typed as="p" size={14} weight={700}>
              {amount(summary)}
            </Typed>
            {/* Not all of it was read on this day then. */}
            {summary.restPages > 0 || summary.restMinutes > 0 ? (
              <Print as="p" size={14} ink="soft" data-testid="day-rest">
                {t("calendar_rest")}
              </Print>
            ) : null}
            {booksOfDay(summary, books).map((book) => (
              <SlipBook
                key={book.id}
                book={book}
                remark={
                  summary.finishedIds.includes(book.id) ? (
                    <Hand size={19} weight={600} ink="red">
                      {t("calendar_finished")}
                    </Hand>
                  ) : null
                }
              />
            ))}
          </>
        )}
      </RisingSlip>
    );

  const furniture = (
    <Furniture most={wide ? 1.15 : 1.25} className="type-case">
      <CaseHead year={year} month={month} onTurn={turn} />
      <CaseDays year={year} month={month} days={days} books={books} most={sum.most} now={now} chosen={chosen} onChoose={choose} />
      <CaseFoot sum={sum} year={year} days={days} />
    </Furniture>
  );

  return (
    // In a wide window the case and its slip are so wide together, and the ribbon hangs at the edge of them.
    <WallPage title={t("calendar_title")} back="/stats" width={766} className="furniture-page calendar-page" testId="calendar-page">
      {wide ? (
        <div className="beside-furniture">
          {furniture}
          <div className="wall-slip">{slip}</div>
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
