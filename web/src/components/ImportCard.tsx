"use client";

// Bringing books over from other apps: choose a CSV file, see what was found, import.
// The reading of the file is src/lib/csvImport.ts, a port of the app's importer.

import { useMemo, useRef, useState } from "react";
import type { ImportPlan } from "@/lib/csvImport";
import { applyImport, importIdsFor, previewImport } from "@/lib/csvImport";
import { newId } from "@/lib/ids";
import type { Book } from "@/lib/model";
import { booksWithoutCover, importBooks } from "@/lib/mutations";
import { useCoverJob } from "./coverJob";
import { useI18n } from "./i18n";
import { useLibrary } from "./library";
import { Print, Typed } from "./paper/light";
import { PageBar } from "./paper/marks";
import { Slip } from "./paper/papers";
import { Word } from "./paper/press";
import { PaperDialog } from "./paper/slips";

/** The card in the settings: the two buttons, and what went wrong with a file. */
export function ImportCard({ problem, onFile }: { problem: string | null; onFile: (file: File | undefined) => void }) {
  const { t } = useI18n();
  const { progress, start } = useCoverJob();
  const fileInput = useRef<HTMLInputElement>(null);
  return (
    <Slip title={t("settings_import")} testId="import-card">
      <Print size={15.5}>{t("settings_import_text")}</Print>
      <div className="words">
        <Word icon="upload" onClick={() => fileInput.current?.click()} data-testid="import-csv">
          {t("settings_import_button")}
        </Word>
        <input
          ref={fileInput}
          type="file"
          accept=".csv,.tsv,.txt,text/csv,text/plain"
          hidden
          onChange={(event) => {
            onFile(event.target.files?.[0]);
            // The same file can be chosen again, which a remembered choice would not report.
            event.target.value = "";
          }}
          data-testid="import-file"
        />
        <Word icon="search" disabled={progress !== null} onClick={start} data-testid="find-covers">
          {progress ? t("cover_finding", progress[0], progress[1]) : t("cover_find_missing")}
        </Word>
      </div>
      {/* How many of them were looked up already: the pages of a book, read so far. */}
      {progress && progress[1] > 0 ? <PageBar value={progress[0] / progress[1]} label={t("cover_finding", progress[0], progress[1])} /> : null}
      {problem ? (
        <p className="problem" role="alert" data-testid="import-problem">
          {problem}
        </p>
      ) : null}
    </Slip>
  );
}

function Titles({ books }: { books: Book[] }) {
  return (
    <ul className="import-titles">
      {books.map((book, index) => (
        <li key={index}>
          {book.title}
          {book.authors.trim() !== "" ? <i>{` · ${book.authors}`}</i> : null}
        </li>
      ))}
    </ul>
  );
}

/** A count that opens into the list of what it counts. Nothing to open when it counts nothing. */
function Counted({ text, books, testId }: { text: string; books: Book[]; testId: string }) {
  if (books.length === 0) return <p data-testid={testId}>{text}</p>;
  return (
    <details className="import-group" data-testid={testId}>
      <summary>{text}</summary>
      <Titles books={books} />
    </details>
  );
}

/**
 * What follows choosing a file: the preview of what was found, and after the import what
 * came of it. Nothing is saved before the reader says so.
 */
export function ImportFlow({ plan, onClose }: { plan: ImportPlan | null; onClose: () => void }) {
  const { t, plural } = useI18n();
  const { vault, mutate } = useLibrary();
  const { start, progress } = useCoverJob();
  const [done, setDone] = useState<{ added: number; completed: number } | null>(null);
  // Once the import is done there is nothing left to preview, whatever the library does meanwhile.
  const preview = useMemo(() => (plan && !done ? previewImport(vault, plan) : null), [plan, vault, done]);

  if (done) {
    const close = () => {
      setDone(null);
      onClose();
    };
    const missing = booksWithoutCover(vault).length > 0;
    return (
      <PaperDialog
        title={t("import_books_done")}
        onClose={close}
        testId="import-done-dialog"
        actions={
          <>
            <Word quiet onClick={close} data-testid="import-done-close">
              {t("action_close")}
            </Word>
            {missing ? (
              <Word
                disabled={progress !== null}
                onClick={() => {
                  start();
                  close();
                }}
                data-testid="import-find-covers"
              >
                {t("cover_find_missing")}
              </Word>
            ) : null}
          </>
        }
      >
        <p data-testid="import-added">{plural("import_added", done.added)}</p>
        <p data-testid="import-completed">{plural("import_completed", done.completed)}</p>
        {missing ? <Print ink="soft">{t("import_books_covers")}</Print> : null}
      </PaperDialog>
    );
  }

  if (!plan || !preview) return null;

  const confirm = () => {
    const now = Date.now();
    // The ids are made here, before the change exists, so that the change is the same
    // however often it has to be applied.
    const ids = importIdsFor(plan, () => newId(now));
    const outcome = applyImport(vault, plan, ids, now);
    // Everything in one change, and so in one save. A file that brings nothing new saves nothing.
    if (outcome.vault !== vault) void mutate(importBooks(plan, ids, now));
    setDone({ added: outcome.added.length, completed: outcome.completed });
  };

  return (
    <PaperDialog
      title={t("import_books_title", plan.source)}
      onClose={onClose}
      wide
      testId="import-dialog"
      actions={
        <>
          <Word quiet onClick={onClose}>
            {t("action_cancel")}
          </Word>
          <Word onClick={confirm} data-testid="import-confirm">
            {t("import_books_confirm")}
          </Word>
        </>
      }
    >
      <Print size={17} weight={600} data-testid="import-found">
        {plural("web_import_found", plan.books.length)}
      </Print>
      <Counted text={plural("import_new_books", preview.added.length)} books={preview.added} testId="import-new" />
      <Counted text={plural("import_known_books", preview.known.length)} books={preview.known} testId="import-known" />
      {preview.newLists.length > 0 ? <p data-testid="import-lists">{t("web_import_new_lists", preview.newLists.join(", "))}</p> : null}
      {plan.unreadDates > 0 ? <p data-testid="import-unread-dates">{plural("web_import_unread_dates", plan.unreadDates)}</p> : null}
      <Typed as="p" size={12.5} ink="soft" data-testid="import-columns">
        {t("web_import_columns", plan.columns.join(", "))}
      </Typed>
      {plan.ignored.length > 0 ? (
        <Typed as="p" size={12.5} ink="soft" data-testid="import-ignored">
          {t("web_import_ignored", plan.ignored.join(", "))}
        </Typed>
      ) : null}
    </PaperDialog>
  );
}
