"use client";

// The earlier versions of the library that the server keeps (lib/history.ts), in the
// settings next to the backup: which there are, and a way to bring one back.

import { useCallback, useEffect, useState } from "react";
import { formatMoment } from "@/lib/dates";
import type { VaultVersion } from "@/lib/history";
import { restoreProblemKey } from "@/lib/history";
import { serverProblemKey } from "@/lib/supabase/errors";
import { reasonOf } from "@/lib/sync";
import { useAuth } from "./auth";
import { useI18n } from "./i18n";
import { useLibrary } from "./library";
import { Print, Typed } from "./paper/light";
import { Slip } from "./paper/papers";
import { Word } from "./paper/press";
import { PaperConfirm } from "./paper/slips";

export function HistoryCard() {
  const { t, plural, locale } = useI18n();
  const { api } = useAuth();
  const { restoreVersion, notify, revision } = useLibrary();
  // Null until the server has answered.
  const [versions, setVersions] = useState<VaultVersion[] | null>(null);
  const [unavailable, setUnavailable] = useState(false);
  /** Why an earlier version was not brought back. */
  const [problem, setProblem] = useState<string | null>(null);
  /** Why the list could not be fetched. It goes with the next look that works. */
  const [unread, setUnread] = useState<string | null>(null);
  const [asking, setAsking] = useState<VaultVersion | null>(null);
  const [busy, setBusy] = useState(false);

  const why = useCallback(
    (reason: string) => t(restoreProblemKey(reason) ?? serverProblemKey(reason), reason),
    [t],
  );

  const load = useCallback(async () => {
    try {
      setVersions(await api.history());
      setUnavailable(false);
      setUnread(null);
    } catch (error) {
      const reason = reasonOf(error);
      // A server from before this has no list to give. That is said once, in place of the list.
      if (reason === "setup") setUnavailable(true);
      else setUnread(why(reason));
      setVersions([]);
    }
  }, [api, why]);

  // Asked again after every save: that is when the server may have kept another version.
  useEffect(() => {
    void load();
  }, [load, revision]);

  const when = (version: VaultVersion) => formatMoment(version.at, locale, true);

  const bringBack = async (version: VaultVersion) => {
    setAsking(null);
    if (busy) return;
    setBusy(true);
    setProblem(null);
    try {
      await restoreVersion(version.revision);
      notify(t("history_restored", when(version)));
    } catch (error) {
      setProblem(why(reasonOf(error)));
    } finally {
      setBusy(false);
      void load();
    }
  };

  return (
    <Slip title={t("history_title")} testId="history-card">
      <Print size={15.5}>{t("history_text")}</Print>
      {unavailable ? (
        <Print size={15} ink="soft" className="below-line" data-testid="history-unavailable">
          {t("history_unavailable")}
        </Print>
      ) : versions === null ? null : versions.length === 0 && !unread ? (
        <Print size={15} ink="soft" className="below-line" data-testid="history-empty">
          {t("history_empty")}
        </Print>
      ) : (
        <ul className="version-list" data-testid="history-list">
          {versions.map((version) => (
            <li key={version.revision} className="version-row" data-testid="version" data-revision={version.revision} data-books={version.books}>
              <span>
                <Typed as="span" size={13.5}>
                  {when(version)}
                </Typed>
                <Typed as="span" size={12} ink="soft">
                  {plural("book_count", version.books)}
                </Typed>
              </span>
              <Word disabled={busy} onClick={() => setAsking(version)} aria-label={`${t("history_restore")}: ${when(version)}`} data-testid="version-restore">
                {t("history_restore")}
              </Word>
            </li>
          ))}
        </ul>
      )}
      {(problem ?? unread) ? (
        <p className="problem" role="alert" data-testid="history-problem">
          {problem ?? unread}
        </p>
      ) : null}
      {asking ? (
        <PaperConfirm
          title={t("history_restore_title", when(asking))}
          text={t("history_restore_text")}
          confirm={t("history_restore")}
          testId="history-restore-dialog"
          onClose={() => setAsking(null)}
          onConfirm={() => void bringBack(asking)}
        />
      ) : null}
    </Slip>
  );
}
