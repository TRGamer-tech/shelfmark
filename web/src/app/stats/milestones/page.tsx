"use client";

// How far the reader has come in each discipline, as a printed pass with seals, and when the big moments happened
// (ui/stats/MilestonesScreen.kt).

import Link from "next/link";
import { useMemo } from "react";
import { useI18n } from "@/components/i18n";
import { useLibrary } from "@/components/library";
import { DeskPage } from "@/components/paper/frame";
import { Cover, Fitted, Hand, Print } from "@/components/paper/light";
import { Seal, Stamp } from "@/components/paper/marks";
import { Slip } from "@/components/paper/papers";
import { today } from "@/lib/dates";
import type { Milestone, MilestoneCategory, MilestoneEvent } from "@/lib/insights";
import { milestoneTimeline, milestones } from "@/lib/insights";
import { spaced } from "@/lib/ledger";
import { PASS_ROWS, sealsOf } from "@/lib/seals";
import { stampDay } from "@/lib/stamps";

const LABELS: Record<MilestoneCategory, string> = {
  BOOKS: "milestone_books",
  PAGES: "milestone_pages",
  SESSIONS: "milestone_sessions",
  HOURS: "milestone_hours",
  REVIEWS: "milestone_reviews",
  QUOTES: "milestone_quotes",
  STREAK: "milestone_streak",
  LONG_BOOKS: "milestone_long_books",
};

/** A row of the pass: what is counted, how far the reader is, by hand, and five seals, those that are reached in gold. */
function PassRow({ milestone }: { milestone: Milestone }) {
  const { t, plural } = useI18n();
  const { category, value, next, reached, tiers } = milestone;
  // Of a streak the days are written after the number, a little smaller.
  const [before, after] = category === "STREAK" ? plural("days", value).split(String(value)) : ["", ""];
  return (
    <li className="pass-row" data-testid={`milestone-${category}`}>
      <p className="pass-line">
        <Print as="span" size={12} weight={600} ink="faint" className="pass-kind">
          {t(LABELS[category])}
        </Print>{" "}
        <Hand size={24} weight={600} className="pass-value" data-testid="milestone-value">
          {before ? <small>{before}</small> : null}
          {spaced(value)}
          {after ? <small>{after}</small> : null}
        </Hand>
        {/* What comes next can be seen by the seals. */}
        <span className="sr-only">. {next !== null ? t("milestone_next", next) : t("milestone_all_done")}</span>
      </p>
      <div className="pass-seals" role="group" aria-label={`${reached} / ${tiers.length}`}>
        {sealsOf(milestone).map(({ tier, gold }) => (
          <Seal key={tier} tier={tier} reached={gold} />
        ))}
      </div>
    </li>
  );
}

/** The way so far on a second sheet: every moment with its book and the stamped date. */
function Journey({ events }: { events: MilestoneEvent[] }) {
  const { t, lang } = useI18n();
  return (
    <Slip read tilt={0.35} inside="18px 20px 14px" className="journey" testId="journey">
      <Cover as="h2" size={20} ink="green">
        {t("milestones_journey")}
      </Cover>
      <ol>
        {events.map(({ category, tier, book, day }) => {
          const moment = (
            <>
              <span>
                <Print as="span" size={16} weight={600}>
                  {t(category === "LONG_BOOKS" ? "milestone_event_long" : "milestone_event_book", tier)}
                </Print>{" "}
                {book ? (
                  <Print as="span" size={14.5} italic ink="soft">
                    {book.title}
                  </Print>
                ) : null}
              </span>{" "}
              <Stamp size={12}>{stampDay(day, lang)}</Stamp>
            </>
          );
          return (
            <li key={`${category}_${tier}`}>
              {book ? (
                <Link href={`/book?id=${book.id}`} className="journey-line" data-testid="timeline-item">
                  {moment}
                </Link>
              ) : (
                <div className="journey-line" data-testid="timeline-item">
                  {moment}
                </div>
              )}
            </li>
          );
        })}
      </ol>
    </Slip>
  );
}

export default function MilestonesPage() {
  const { t } = useI18n();
  const { vault, prefs } = useLibrary();
  const day = today();
  const all = useMemo(() => new Map(milestones(vault.books, vault.sessions, vault.quotes.length, day).map((m) => [m.category, m])), [vault.books, vault.sessions, vault.quotes.length, day]);
  const events = useMemo(() => milestoneTimeline(vault.books), [vault.books]);
  const name = prefs.profileName.trim();

  return (
    <DeskPage title={t("milestones_title")} back="/stats" className="milestones-page" testId="milestones-page">
      <Slip tilt={-0.3} corner={3} inside="25px 24px 30px" className="reading-pass">
        <header className="pass-head">
          <Cover as="h2" size={27} ink="green">
            {t("milestones_pass")}
          </Cover>
          {name === "" ? null : (
            <Hand size={25} weight={600} className="pass-name">
              <Fitted>{name}</Fitted>
            </Hand>
          )}
        </header>
        <ul className="pass-rows">
          {PASS_ROWS.map((kind) => {
            const milestone = all.get(kind);
            return milestone ? <PassRow key={kind} milestone={milestone} /> : null;
          })}
        </ul>
      </Slip>
      {events.length > 0 ? <Journey events={events} /> : null}
    </DeskPage>
  );
}
