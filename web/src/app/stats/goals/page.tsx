"use client";

// Reading goals (ui/stats/GoalsScreen.kt): each on a card of its own, with tally marks for what is done.

import { useId, useMemo, useState } from "react";
import { useGoalTitle } from "@/components/Charts";
import { useI18n } from "@/components/i18n";
import { Icon } from "@/components/icons";
import { goalUnitKey, repeatKey } from "@/components/labels";
import { useLibrary } from "@/components/library";
import { SlipColumns, useColumnsWidth } from "@/components/paper/SlipColumns";
import { DeskPage, useWide } from "@/components/paper/frame";
import { Hand, Print, SmallHeading } from "@/components/paper/light";
import { PageBar, Stamp, Tally } from "@/components/paper/marks";
import { Slip, TitleSlip } from "@/components/paper/papers";
import { Choice, Choices, LeatherButton, RuledField, Word } from "@/components/paper/press";
import { PaperConfirm, PaperDialog } from "@/components/paper/slips";
import { digits } from "@/components/ui";
import { formatDay, fromEpochDay, fromIsoDate, toEpochDay, toIsoDate, today } from "@/lib/dates";
import { newId } from "@/lib/ids";
import { goalMark, spaced } from "@/lib/ledger";
import type { Goal, GoalKind, GoalRepeat } from "@/lib/model";
import { GOAL_KINDS, GOAL_REPEATS, goalCodec } from "@/lib/model";
import { deleteGoal, saveGoal } from "@/lib/mutations";
import { percentOf } from "@/lib/readingMath";
import type { GoalProgress } from "@/lib/stats";
import { goalHint, goalProgress, openGoals } from "@/lib/stats";

/** How a goal stands, as a rubber stamp: blue where all is well, red where it is not. None for a goal that has not begun: it says when it will. */
function GoalStamp({ progress }: { progress: GoalProgress }) {
  const { t, locale } = useI18n();
  if (!progress.begun && !progress.reached) {
    return (
      <Print as="span" size={15} italic ink="soft" data-testid="goal-begins">
        {t("web_goal_begins", formatDay(progress.start, locale))}
      </Print>
    );
  }
  const [words, ink] = progress.reached
    ? (["goal_reached", "violet"] as const)
    : progress.daysLeft <= 0
      ? (["goal_over", "red"] as const)
      : progress.ahead
        ? (["goal_ahead", "blue"] as const)
        : (["goal_behind", "red"] as const);
  return (
    <Stamp boxed ink={ink} size={11.5} data-testid="goal-stamp">
      {t(words)}
    </Stamp>
  );
}

/** A goal: what it is, how far one is, and stamped on it whether that is enough. All of the card opens it. */
function GoalCard({ progress, onEdit, onDelete }: { progress: GoalProgress; onEdit: () => void; onDelete: () => void }) {
  const { t, plural, locale } = useI18n();
  const { goal, done, fraction, daysLeft } = progress;
  const title = useGoalTitle()(goal);
  const unit = (count: number) => plural(goalUnitKey(goal.kind), count);
  const mark = goalMark(progress);
  const way = goalHint(progress);
  const hint =
    way === null
      ? null
      : way.kind === "book_every"
        ? t("goal_hint_book_every", way.days)
        : way.kind === "book_daily"
          ? t("web_goal_hint_book_daily")
          : t(way.amount === 1 ? "web_goal_hint_one_a_day" : "goal_hint_per_day", way.amount, unit(way.amount));
  return (
    <Slip read kind="card" inside="12px 18px 16px" className="goal-paper" testId="goal-card">
      <Print as="h2" size={19} weight={600} className="goal-name">
        <button type="button" className="entry-button" onClick={onEdit} aria-label={`${t("goal_edit")}: ${title}`}>
          {title}
        </button>
      </Print>
      <button type="button" className="icon-btn goal-away" aria-label={`${t("action_delete")}: ${title}`} title={t("action_delete")} onClick={onDelete} data-testid="goal-delete">
        <Icon name="delete" size={21} />
      </button>
      {/* The marks are for the eye: the words below them say the same. */}
      <div className="goal-marks" aria-hidden="true">
        {mark === "STROKES" ? (
          <Tally count={done} id={goal.id} />
        ) : mark === "NUMBER" ? (
          <Hand size={25} weight={600}>
            {spaced(done)}
          </Hand>
        ) : (
          <PageBar value={fraction} label={title} />
        )}
      </div>
      <div className="goal-stands">
        <Print size={17}>
          <span data-testid="goal-done">{t("goal_done_of", done, goal.target, unit(goal.target))}</span>
          {`\u00a0· ${percentOf(done, goal.target)}\u00a0%`}
        </Print>
        <GoalStamp progress={progress} />
      </div>
      {hint ? (
        <Hand as="p" size={20} weight={500} className="goal-hint">
          {hint}
        </Hand>
      ) : null}
      <Print size={14} ink="soft">
        {t("goal_period", formatDay(progress.start, locale), formatDay(progress.end, locale)) + " · " + plural("days_left", daysLeft)}
      </Print>
    </Slip>
  );
}

function GoalDialog({ goal, isNew, onClose }: { goal: Goal; isNew: boolean; onClose: () => void }) {
  const { t, plural } = useI18n();
  const { mutate } = useLibrary();
  const id = useId();
  const [name, setName] = useState(goal.name);
  const [kind, setKind] = useState<GoalKind>(goal.kind);
  const [target, setTarget] = useState(String(goal.target));
  const [repeat, setRepeat] = useState<GoalRepeat>(goal.repeat);
  const [start, setStart] = useState(toIsoDate(goal.startDay));
  const [end, setEnd] = useState(toIsoDate(goal.endDay));
  const amount = target === "" ? 0 : Number(target);
  const startDay = fromIsoDate(start);
  const endDay = fromIsoDate(end);
  const valid = amount > 0 && (repeat !== "ONCE" || (startDay !== null && endDay !== null && endDay >= startDay));
  const capital = (text: string) => text.charAt(0).toUpperCase() + text.slice(1);

  const save = () => {
    if (!valid) return;
    void mutate(saveGoal({ ...goal, name: name.trim(), kind, target: amount, repeat, startDay: startDay ?? goal.startDay, endDay: endDay ?? goal.endDay }));
    onClose();
  };

  return (
    <PaperDialog
      title={t(isNew ? "goal_new" : "goal_edit")}
      onClose={onClose}
      keep={name !== goal.name || target !== String(goal.target)}
      testId="goal-dialog"
      actions={
        <>
          <Word quiet onClick={onClose}>
            {t("action_cancel")}
          </Word>
          <Word type="submit" form={`${id}-form`} disabled={!valid} data-testid="goal-save">
            {t("action_save")}
          </Word>
        </>
      }
    >
      <form
        id={`${id}-form`}
        className="goal-form"
        onSubmit={(event) => {
          event.preventDefault();
          save();
        }}
      >
        <SmallHeading as="h3" id={`${id}-what`}>
          {t("goal_what")}
        </SmallHeading>
        <Choices aria-labelledby={`${id}-what`}>
          {GOAL_KINDS.map((k) => (
            <Choice key={k} selected={kind === k} onClick={() => setKind(k)} data-testid={`goal-kind-${k}`}>
              {capital(plural(goalUnitKey(k), 2))}
            </Choice>
          ))}
        </Choices>
        <RuledField label={t("goal_target")} inputMode="numeric" value={target} onChange={(event) => setTarget(digits(event.target.value))} data-testid="goal-target" />
        <SmallHeading as="h3" id={`${id}-when`}>
          {t("goal_when")}
        </SmallHeading>
        <Choices aria-labelledby={`${id}-when`}>
          {GOAL_REPEATS.map((r) => (
            <Choice key={r} selected={repeat === r} onClick={() => setRepeat(r)} data-testid={`goal-repeat-${r}`}>
              {t(repeatKey(r))}
            </Choice>
          ))}
        </Choices>
        {repeat === "ONCE" ? (
          <div className="field-row">
            <RuledField label={t("goal_from", "").trim()} type="date" value={start} onChange={(event) => setStart(event.target.value)} data-testid="goal-from" />
            <RuledField label={t("goal_until", "").trim()} type="date" value={end} onChange={(event) => setEnd(event.target.value)} data-testid="goal-until" />
          </div>
        ) : null}
        <RuledField byHand label={t("goal_name")} value={name} onChange={(event) => setName(event.target.value.slice(0, 60))} data-testid="goal-name" />
      </form>
    </PaperDialog>
  );
}

export default function GoalsPage() {
  const { t } = useI18n();
  const wide = useWide();
  const width = useColumnsWidth();
  const { vault, mutate } = useLibrary();
  const [editing, setEditing] = useState<{ goal: Goal; isNew: boolean } | null>(null);
  const [deleting, setDeleting] = useState<Goal | null>(null);
  const day = today();
  const progress = useMemo(() => openGoals(vault.goals).map((g) => goalProgress(g, vault.books, vault.sessions, day)), [vault.goals, vault.books, vault.sessions, day]);

  const create = () => {
    const { year } = fromEpochDay(day);
    // A new goal starts as "twelve books this year", the one most people set.
    setEditing({
      isNew: true,
      goal: { ...goalCodec.read({}), id: newId(), kind: "BOOKS", target: 12, startDay: toEpochDay(year, 1, 1), endDay: toEpochDay(year, 12, 31), repeat: "YEARLY", createdAt: Date.now() },
    });
  };

  const title = (
    <TitleSlip key="title" title={t("goals_title")}>
      {progress.length === 0 ? (
        <Print size={17} ink="soft">
          {t("goals_empty")}
        </Print>
      ) : null}
    </TitleSlip>
  );
  const cards = progress.map((item) => <GoalCard key={item.goal.id} progress={item} onEdit={() => setEditing({ goal: item.goal, isNew: false })} onDelete={() => setDeleting(item.goal)} />);
  // In a wide window the second half of them lies beside the first, so that they still are read in their order.
  const columns = wide && cards.length > 1;
  const half = Math.floor(cards.length / 2);

  return (
    <DeskPage
      title={t("goals_title")}
      titled
      back="/stats"
      width={columns ? width : undefined}
      action={
        <LeatherButton icon="add" onClick={create} data-testid="new-goal">
          {t("goal_new")}
        </LeatherButton>
      }
      testId="goals-page"
    >
      <SlipColumns>{columns ? [[title, ...cards.slice(0, half)], cards.slice(half)] : [[title, ...cards]]}</SlipColumns>
      {editing ? <GoalDialog goal={editing.goal} isNew={editing.isNew} onClose={() => setEditing(null)} /> : null}
      {deleting ? (
        <PaperConfirm
          title={t("web_delete_goal_title")}
          confirm={t("action_delete")}
          danger
          onClose={() => setDeleting(null)}
          onConfirm={() => {
            void mutate(deleteGoal(deleting.id));
            setDeleting(null);
          }}
        />
      ) : null}
    </DeskPage>
  );
}
