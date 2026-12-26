"use client";

// What can be done about somebody: remove a friend, block them, report something ("Blocking and
// reporting" in supabase/README.md). The same menu on the friends page and on a friend's shelf,
// and a button to report wherever words of the other side are to be read.

import { useState } from "react";
import type { ReportReason, Reported } from "@/lib/report";
import { REPORT_REASONS, REPORT_WORDS, proposesBlock, reportOf } from "@/lib/report";
import type { ServerFriend } from "@/lib/social";
import { loanProblemKey, serverProblemKey } from "@/lib/supabase/errors";
import { reasonOf } from "@/lib/sync";
import { useI18n } from "./i18n";
import { useLibrary } from "./library";
import { Button, ConfirmDialog, Dialog, MoreMenu, Switch, TextArea } from "./ui";

/** What can be done about a friend. [onGone] is called once they are none any more, for a page that is about them. */
export function FriendMenu({ friend, onGone }: { friend: ServerFriend; onGone?: () => void }) {
  const { t } = useI18n();
  const { removeFriend, notify } = useLibrary();
  const [asking, setAsking] = useState<"remove" | "block" | "report" | null>(null);
  const name = friend.name.trim() !== "" ? friend.name : t("friends_someone");
  const close = () => setAsking(null);

  const remove = async () => {
    close();
    try {
      await removeFriend(friend.id);
      onGone?.();
    } catch (error) {
      const reason = reasonOf(error);
      notify(t(serverProblemKey(reason), reason));
    }
  };

  return (
    <>
      <MoreMenu
        label={`${t("action_more")}: ${name}`}
        testId="friendMenu"
        items={[
          { label: t("friends_remove"), icon: "delete", onPick: () => setAsking("remove"), testId: "friendRemove" },
          { label: t("friends_block"), icon: "block", onPick: () => setAsking("block"), testId: "friendBlock" },
          { label: t("report_action"), icon: "flag", onPick: () => setAsking("report"), testId: "friendReport" },
        ]}
      />
      {asking === "remove" ? <ConfirmDialog title={t("web_friend_remove_title", name)} text={t("web_friend_remove_text")} confirm={t("friends_remove")} danger onClose={close} onConfirm={() => void remove()} /> : null}
      {asking === "block" ? <BlockDialog person={{ id: friend.id, name }} onClose={close} onBlocked={onGone} /> : null}
      {asking === "report" ? <ReportDialog about={{ kind: "person", person: friend.id, name }} onClose={close} onBlocked={onGone} /> : null}
    </>
  );
}

/** Asks before somebody is blocked, and says what follows from it. Should the server say no, it stays open and says why. */
function BlockDialog({ person, onClose, onBlocked }: { person: { id: string; name: string }; onClose: () => void; onBlocked?: () => void }) {
  const { t } = useI18n();
  const { blockPerson, notify } = useLibrary();
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  // What is on its way cannot be called back: until the answer is there the question stays.
  const close = () => {
    if (!busy) onClose();
  };

  const block = async () => {
    if (busy) return;
    setBusy(true);
    setProblem(null);
    try {
      await blockPerson(person);
      notify(t("friends_blocked", person.name));
      onClose();
      onBlocked?.();
    } catch (error) {
      const reason = reasonOf(error);
      setProblem(t(serverProblemKey(reason), reason));
      setBusy(false);
    }
  };

  return (
    <Dialog
      title={t("friends_block_title", person.name)}
      onClose={close}
      testId="blockDialog"
      actions={
        <>
          <Button variant="text" disabled={busy} onClick={close}>
            {t("action_cancel")}
          </Button>
          <Button variant="danger" disabled={busy} onClick={() => void block()} data-testid="blockConfirm">
            {t("friends_block")}
          </Button>
        </>
      }
    >
      <p>{t("friends_block_text", person.name)}</p>
      {problem ? (
        <p className="problem" role="alert" data-testid="block-problem">
          {problem}
        </p>
      ) : null}
    </Dialog>
  );
}

/** The quiet button that reports a book of a friend, or a loan, and its dialog. */
export function ReportButton({ about, onBlocked }: { about: Reported; onBlocked?: () => void }) {
  const { t } = useI18n();
  const [asking, setAsking] = useState(false);
  return (
    <>
      <button type="button" className="quiet-button" onClick={() => setAsking(true)} data-testid="friendReport">
        {t("report_action")}
      </button>
      {asking ? <ReportDialog about={about} onClose={() => setAsking(false)} onBlocked={onBlocked} /> : null}
    </>
  );
}

/**
 * Reports a person, a book on their shelf or a loan with them to whoever runs the server: a reason,
 * a few words if the reader likes, and the offer to block the person in the same go. First the
 * report, then the block. Whatever does not work is said here, with everything still in place.
 */
export function ReportDialog({ about, onClose, onBlocked }: { about: Reported; onClose: () => void; onBlocked?: () => void }) {
  const { t } = useI18n();
  const { sendReport, blockPerson, notify } = useLibrary();
  const [reason, setReason] = useState<ReportReason | null>(null);
  const [words, setWords] = useState("");
  const [block, setBlock] = useState(() => proposesBlock(about));
  const [busy, setBusy] = useState(false);
  /** What has gone through already. Pressed again after a block that did not work, the same report is not sent a second time. */
  const [sent, setSent] = useState("");
  const [problem, setProblem] = useState<string | null>(null);
  const { name } = about;
  // As in the dialog above.
  const close = () => {
    if (!busy) onClose();
  };
  const title = about.kind === "book" ? t("report_title_book", about.title, name) : t(about.kind === "loan" ? "report_title_loan" : "report_title_person", name);

  const send = async () => {
    if (busy || reason === null) return;
    setBusy(true);
    setProblem(null);
    try {
      const report = reportOf(about, reason, words);
      if (sent !== JSON.stringify(report)) {
        await sendReport(report);
        setSent(JSON.stringify(report));
        notify(t("report_sent"));
      }
      if (block) {
        await blockPerson({ id: about.person, name });
        notify(t("friends_blocked", name));
      }
      onClose();
      if (block) onBlocked?.();
    } catch (error) {
      const why = reasonOf(error);
      setProblem(t(why === "unknown_loan" ? loanProblemKey(why) : serverProblemKey(why), why));
      setBusy(false);
    }
  };

  return (
    <Dialog
      title={title}
      onClose={close}
      keep={words.trim() !== ""}
      testId="reportDialog"
      actions={
        <>
          <Button variant="text" disabled={busy} onClick={close}>
            {t("action_cancel")}
          </Button>
          <Button type="submit" form="report-form" disabled={busy || reason === null} data-testid="reportSend">
            {t("report_send")}
          </Button>
        </>
      }
    >
      <form
        id="report-form"
        className="stack"
        onSubmit={(event) => {
          event.preventDefault();
          void send();
        }}
      >
        <fieldset className="choice report-reasons">
          <legend>{t("report_about")}</legend>
          {REPORT_REASONS.map((key) => (
            <label key={key} className="choice-row">
              <input type="radio" name="reason" checked={reason === key} onChange={() => setReason(key)} data-testid={`reportReason_${key}`} />
              <span>{t(`report_reason_${key}`)}</span>
            </label>
          ))}
        </fieldset>
        <TextArea label={t("report_words")} rows={3} value={words} maxLength={REPORT_WORDS} onChange={(event) => setWords(event.target.value)} data-testid="reportWords" />
        <Switch label={t("report_block_too", name)} checked={block} onChange={setBlock} testId="reportBlockToo" />
        <p className="small muted">{t("report_text", name)}</p>
        {problem ? (
          <p className="problem" role="alert" data-testid="report-problem">
            {problem}
          </p>
        ) : null}
      </form>
    </Dialog>
  );
}
