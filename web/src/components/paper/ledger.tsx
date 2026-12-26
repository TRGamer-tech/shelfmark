"use client";

// What is counted, on paper (tools/render/reference/PAGES.md, "Statistics"): a ledger with a red margin in which this
// year stands beside the last one, slips with tally marks, charts drawn in pencil on squared paper, and a typed
// card. What stands in the ledger is worked out in lib/ledger.ts, the strokes of a chart in lib/byhand.ts.

import type { ReactNode } from "react";
import { hatched } from "@/lib/byhand";
import type { LedgerKey, LedgerRow } from "@/lib/ledger";
import { goalMark, ledgerTime, spaced, toGo } from "@/lib/ledger";
import { tiltOf } from "@/lib/paper";
import type { GoalProgress } from "@/lib/stats";
import { useGoalLine } from "../Charts";
import { useI18n } from "../i18n";
import { goalUnitKey } from "../labels";
import { Hand, Pencil, Print, SmallHeading, Typed } from "./light";
import { PageBar, Tally } from "./marks";
import type { PaperKind, SlipProps } from "./papers";
import { Slip } from "./papers";
import { Word } from "./press";

const LABELS: Record<LedgerKey, string> = {
  BOOKS: "stats_books_finished",
  PAGES: "stats_pages",
  TIME: "stats_time",
  STREAK: "stats_streak",
  RECORD: "stats_streak_best",
  SESSIONS: "stats_sessions",
};

/** A sheet of a ledger: ruled in blue, with a double red margin at the left. */
export function LedgerSheet({ className, children, ...rest }: SlipProps) {
  return (
    <Slip inside={0} className={className ? `ledger ${className}` : "ledger"} {...rest}>
      <span className="ledger-lines" aria-hidden="true" />
      <div className="ledger-inside">{children}</div>
    </Slip>
  );
}

/** A time as a ledger has it: "2 h 25 min", and from ten hours on "148 h". */
export function useLedgerTime(): (minutes: number) => string {
  const { t } = useI18n();
  return (all) => {
    const { hours, minutes } = ledgerTime(all);
    if (minutes === null) return t("duration_h", hours);
    return hours === 0 ? t("duration_min", minutes) : t("duration_h_min", hours, minutes);
  };
}

/**
 * The lines of the ledger, this [year] beside the last one, by hand. Without anything last year there is one column only. In large letters
 * the numbers stand below the words.
 */
export function LedgerTable({ rows, year }: { rows: LedgerRow[]; year: number }) {
  const { t, plural } = useI18n();
  const time = useLedgerTime();
  const both = rows.some((row) => row.before !== null);
  const written = (key: LedgerKey, amount: number, unit: boolean) => (key === "TIME" ? time(amount) : (key === "STREAK" || key === "RECORD") && unit ? plural("days", amount) : spaced(amount));
  return (
    // Laid out as a grid it would no longer be a table to every screen reader, so the roles are said.
    <table role="table" className={both ? "ledger-table" : "ledger-table ledger-table-one"}>
      <thead role="rowgroup">
        <tr role="row">
          <td role="cell" />
          <th role="columnheader" scope="col">
            {year}
          </th>
          {both ? (
            <th role="columnheader" scope="col">
              {year - 1}
            </th>
          ) : null}
        </tr>
      </thead>
      <tbody role="rowgroup">
        {rows.map(({ key, now, before }) => (
          <tr key={key} role="row" data-testid={`ledger-${key}`}>
            <th role="rowheader" scope="row">
              {t(LABELS[key])}
              {key === "STREAK" ? <span className="sr-only"> ({t("stats_streak_current")})</span> : null}
            </th>
            <td role="cell" className="ledger-now">
              {written(key, now, true)}
            </td>
            {both ? (
              <td role="cell" className="ledger-before">
                {before === null ? "" : written(key, before, false)}
              </td>
            ) : null}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

/** What there is to say about a goal by hand: that it is reached, that only a few books are left, or nothing. */
function Said({ progress }: { progress: GoalProgress }) {
  const { t, plural } = useI18n();
  const left = toGo(progress);
  if (!progress.reached && left === null) return null;
  return (
    <Hand as="p" size={20} weight={600} ink="red" className="ledger-said">
      {progress.reached ? t("goal_reached") : plural("goal_to_go", left ?? 0)}
    </Hand>
  );
}

/** How far a goal is: a stroke for each that is done, or the number, beside its name, and for a large one the pages of a book as a bar below. */
export function GoalMarks({ progress, name }: { progress: GoalProgress; name: ReactNode }) {
  const { t, plural } = useI18n();
  const { goal, done } = progress;
  const mark = goalMark(progress);
  const says = t("goal_done_of", done, goal.target, plural(goalUnitKey(goal.kind), goal.target));
  return (
    <>
      <div className="goal-line" title={says}>
        <Print as="span" size={15.5}>
          {name}
          <span className="sr-only">: {says}</span>
        </Print>
        <span className="goal-done" aria-hidden="true">
          {mark === "STROKES" ? (
            <Tally count={done} id={goal.id} />
          ) : (
            <Hand size={21} weight={600}>
              {spaced(done)}
            </Hand>
          )}
        </span>
      </div>
      {mark === "BAR" ? <PageBar value={progress.fraction} label={says} /> : null}
    </>
  );
}

/** The goals below the ledger, and the way to all of them. */
export function LedgerGoals({ goals, href }: { goals: GoalProgress[]; href: string }) {
  const { t } = useI18n();
  const goalLine = useGoalLine();
  const last = goals.at(-1);
  return (
    <div className="ledger-goals" data-testid="goals-card">
      <h3 className="sr-only">{t("goals_title")}</h3>
      {goals.length === 0 ? (
        <Print size={15.5} ink="soft" className="ledger-none">
          {t("goals_none")}
        </Print>
      ) : null}
      {goals.map((progress) => (
        <div key={progress.goal.id} className="ledger-goal">
          <GoalMarks progress={progress} name={goalLine(progress.goal)} />
          {/* The last of them shares its line with the way to all goals. */}
          {progress === last ? null : <Said progress={progress} />}
        </div>
      ))}
      <div className="ledger-foot">
        {last ? <Said progress={last} /> : null}
        <Word href={href} data-testid="open-goals">
          {t("goals_manage")}
        </Word>
      </div>
    </div>
  );
}

// ---- counted by hand ----

/** A slip with a title by hand and something counted on every line. */
export function CountSlip({ title, id, kind = "card", tilt, lines, testId }: { title: string; id: string; kind?: PaperKind; tilt?: number; lines: { key: string; label: ReactNode; count: number }[]; testId?: string }) {
  return (
    <Slip kind={kind} corner={2} tilt={tilt ?? tiltOf(id)} tack inside={0} className="count-slip" testId={testId}>
      <Hand as="h2" size={24} weight={600}>
        {title}
      </Hand>
      <ul>
        {lines.map(({ key, label, count }) => (
          <li key={key}>
            <span className="count-label">{label}</span>
            <Tally count={count} id={key} />
          </li>
        ))}
      </ul>
    </Slip>
  );
}

// ---- charts ----

/** A square of the paper. A chart is six of them high and stands two from the edge of its slip. */
const SQUARE = 11;
const CHART_HIGH = 6 * SQUARE;

/**
 * So much in every month or on every weekday, as columns somebody drew in pencil on squared paper, each [squares] of it from the next.
 * [names] are what is read out, [short] what stands below the columns.
 */
export function ChartSlip({ title, id, values, short, names, squares, testId }: { title: string; id: string; values: number[]; short: string[]; names: string[]; squares: number; testId?: string }) {
  const { t } = useI18n();
  const most = Math.max(0, ...values);
  const apart = squares * SQUARE;
  const wide = squares <= 2 ? 1.4 * SQUARE : 2 * SQUARE;
  const columns = values.map((value, i) => ({ x: i * apart + (apart - wide) / 2, wide, high: most > 0 ? (CHART_HIGH * value) / most : 0 }));
  const { outline, strokes } = hatched(id, columns, CHART_HIGH);
  const long = values.length * apart;
  return (
    <Slip tilt={tiltOf(id)} tack inside={0} className="chart-slip" style={{ width: long + 4 * SQUARE }} testId={testId}>
      <span className="chart-squares" aria-hidden="true" />
      <figure>
        <Hand as="h2" size={24} weight={600}>
          {title}
        </Hand>
        <Pencil as="figcaption" size={19}>
          {t("stats_chart_max", most)}
        </Pencil>
        <svg width={long} height={CHART_HIGH} viewBox={`0 0 ${long} ${CHART_HIGH}`} role="img" aria-label={`${title}: ${values.map((value, i) => `${names[i]} ${value}`).join(", ")}`}>
          <path className="chart-strokes" d={strokes} />
          <path className="chart-outline" d={outline} />
          <path className="chart-base" d={`M-3 ${CHART_HIGH + 0.4}L${long + 4} ${CHART_HIGH - 0.5}`} />
        </svg>
        <div className="chart-names" aria-hidden="true">
          {short.map((name, i) => (
            <span key={i}>{name}</span>
          ))}
        </div>
      </figure>
    </Slip>
  );
}

// ---- typed ----

/** A typed card: every number at the end of its line, with dots leading to it. */
export function TypedSlip({ title, id, lines, testId }: { title: string; id: string; lines: { label: string; value: string }[]; testId?: string }) {
  return (
    <Slip read tilt={tiltOf(id)} tack inside="18px 20px" className="typed-slip" testId={testId}>
      <SmallHeading>{title}</SmallHeading>
      <dl>
        {lines.map(({ label, value }) => (
          <div key={label}>
            <Typed as="dt" size={13.5}>
              {label}
            </Typed>
            <Typed as="dd" size={13.5} weight={700}>
              {value}
            </Typed>
          </div>
        ))}
      </dl>
    </Slip>
  );
}
