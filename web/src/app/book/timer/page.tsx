"use client";

// A stopwatch for a reading session (ui/detail/TimerScreen.kt in the app). It keeps
// counting while another page is open, and while the browser is closed. The book lies on the
// desk, and beside it stands the time in a frame of brass.

import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { LogSessionDialog } from "@/components/BookDialogs";
import { useI18n } from "@/components/i18n";
import { useLibrary } from "@/components/library";
import { DeskPage } from "@/components/paper/frame";
import { Fitted, Print } from "@/components/paper/light";
import { PageBar } from "@/components/paper/marks";
import { Plate } from "@/components/paper/openbook";
import { Slip, TitleSlip } from "@/components/paper/papers";
import { Piece, placeStyle } from "@/components/paper/Piece";
import { LeatherButton, Word } from "@/components/paper/press";
import { PaperConfirm } from "@/components/paper/slips";
import { TimerLine, useNow, useTimer } from "@/components/timer";
import { languageOf } from "@/lib/cuttings";
import { PARTS } from "@/lib/parts";
import { spineLook } from "@/lib/shelf";
import { elapsedSeconds, formatClock, isRunning, minutesOf, ringDegrees, toggled } from "@/lib/timer";

/** The frame of the clock is the label of a shelf, so much larger. */
const LARGER = 1.32;
const FRAME = PARTS.holder;

export default function TimerPage() {
  const { t, lang } = useI18n();
  const { vault } = useLibrary();
  const router = useRouter();
  const id = Number(useSearchParams().get("id"));
  const book = vault.books.find((b) => b.id === id);
  const { timer: current, setTimer } = useTimer();
  // There is one timer. When it runs for another book, this page starts from nothing.
  const timer = current && current.bookId === id ? current : null;
  const other = current && current.bookId !== id ? current : null;
  const running = isRunning(timer);
  const now = useNow(running);
  const [logging, setLogging] = useState(false);
  const [asking, setAsking] = useState(false);

  if (!book) {
    return (
      <DeskPage title={t("web_book_missing")} titled back="/">
        <TitleSlip title={t("web_book_missing")} testId="book-missing">
          <Word href="/">{t("web_to_shelf")}</Word>
        </TitleSlip>
      </DeskPage>
    );
  }

  const elapsed = timer ? elapsedSeconds(timer, now) : 0;
  const back = `/book?id=${book.id}`;
  const toggle = () => setTimer(toggled(timer, book.id, book.currentPage, Date.now()));

  return (
    <DeskPage title={t("timer_title")} titled back={back} className="timer-page" testId="timer-page">
      <TitleSlip title={t("timer_title")}>
        <Print as="h2" size={22} weight={600} lang={languageOf(book.language, lang)} data-testid="timer-book">
          {book.title}
        </Print>
        {book.authors.trim() !== "" ? (
          <Print size={16} italic ink="soft">
            {book.authors}
          </Print>
        ) : null}
      </TitleSlip>
      {other ? (
        <div className="timer-other">
          <TimerLine always />
        </div>
      ) : null}
      <div className="watch">
        <Plate book={book} />
        <div>
          <div className="watch-frame">
            <Piece name="holder" scale={LARGER} width="100%" stretch={[30, 30]} />
            <div className="watch-clock" style={{ ...placeStyle(FRAME.places.text, LARGER), width: undefined, right: (FRAME.width - FRAME.places.text[2]) * LARGER }} role="timer" data-testid="timer-clock">
              <Fitted>{formatClock(elapsed)}</Fitted>
            </div>
          </div>
          <LeatherButton icon={running ? "pause" : "play"} onClick={() => (timer === null && other ? setAsking(true) : toggle())} data-testid="timer-toggle" data-running={running}>
            {t(running ? "timer_pause" : "timer_start")}
          </LeatherButton>
        </div>
      </div>
      <Slip as="div" className="watch-slip">
        {/* It is full once a minute, a quiet sign that the clock is running. */}
        <div aria-hidden="true">
          <PageBar value={ringDegrees(elapsed) / 360} cover={spineLook(book.title).color} />
        </div>
        <div className="deeds">
          <Word quiet disabled={!timer} onClick={() => setTimer(null)} data-testid="timer-discard">
            {t("timer_discard")}
          </Word>
          <Word disabled={!timer || elapsed < 1} onClick={() => setLogging(true)} data-testid="timer-stop">
            {t("timer_stop_and_log")}
          </Word>
        </div>
      </Slip>
      {asking && other ? (
        // While it holds time for another book, starting it here would drop that time.
        <PaperConfirm
          title={t("timer_other_title")}
          text={t("timer_other_text", vault.books.find((b) => b.id === other.bookId)?.title ?? "", formatClock(elapsedSeconds(other, Date.now())))}
          confirm={t("timer_other_confirm")}
          danger
          onClose={() => setAsking(false)}
          onConfirm={() => {
            setAsking(false);
            toggle();
          }}
        />
      ) : null}
      {logging && timer ? (
        <LogSessionDialog
          book={book}
          presetMinutes={minutesOf(elapsed)}
          startedAt={timer.startedAt}
          onClose={() => setLogging(false)}
          onSaved={() => {
            setTimer(null);
            router.replace(back);
          }}
        />
      ) : null}
    </DeskPage>
  );
}
