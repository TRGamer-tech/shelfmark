"use client";

// The small forms around a book: a reading session, a quote, a note, a purchase. Each is a slip of paper with
// ruled lines to write on.

import { useState } from "react";
import { fromIsoDate, toIsoDate, today } from "@/lib/dates";
import { newId } from "@/lib/ids";
import type { Book, Note, Purchase, Quote } from "@/lib/model";
import { noteCodec, purchaseCodec, quoteCodec, sessionCodec } from "@/lib/model";
import { deleteNote, deletePurchase, deleteQuote, logSession, saveNote, savePurchase, saveQuote } from "@/lib/mutations";
import { readPrice } from "@/lib/price";
import { isAudio } from "@/lib/rules";
import { useI18n } from "./i18n";
import { useLibrary } from "./library";
import { RuledArea, RuledField, RuledSelect, Word } from "./paper/press";
import { PaperDialog } from "./paper/slips";
import { digits } from "./ui";

/** Asked at the foot of a form before what it is about is deleted for good. */
function DeleteLine({ question, onDelete }: { question: string; onDelete: () => void }) {
  const { t } = useI18n();
  return (
    <p className="delete-line" role="alert">
      <span>{question}</span>
      <Word onClick={onDelete} data-testid="confirm">
        {t("action_delete")}
      </Word>
    </p>
  );
}

interface LogSessionProps {
  book: Book;
  onClose: () => void;
  /** What the reading timer measured. The reader can still correct it. */
  presetMinutes?: number;
  /** When the timer was started. Without a timer the start is worked back from the minutes. */
  startedAt?: number;
  /** Called after the session went into the library, not when the form is only closed. */
  onSaved?: () => void;
}

/** Asks from which page to which the reader read, and optionally for how long. */
export function LogSessionDialog({ book, onClose, presetMinutes, startedAt, onSaved }: LogSessionProps) {
  const { t } = useI18n();
  const { mutate } = useLibrary();
  const [from, setFrom] = useState(String(book.status === "READ" ? 0 : book.currentPage));
  const [to, setTo] = useState("");
  const [minutes, setMinutes] = useState(presetMinutes === undefined ? "" : String(presetMinutes));
  const [note, setNote] = useState("");
  const fromPage = from === "" ? null : Number(from);
  const toPage = to === "" ? null : Number(to);
  const valid = fromPage !== null && toPage !== null && toPage > fromPage && (book.pageCount <= 0 || toPage <= book.pageCount);
  const unit = t(isAudio(book) ? "field_minute_position" : "field_page");

  const save = () => {
    if (!valid || fromPage === null || toPage === null) return;
    const spent = minutes === "" ? 0 : Number(minutes);
    const now = Date.now();
    // The start time is worked back from now, so the session lands on the right day.
    const session = { ...sessionCodec.read({}), id: newId(now), bookId: book.id, startedAt: startedAt ?? now - Math.round(spent * 60_000), startPage: fromPage, endPage: toPage, minutes: spent, note: note.trim() };
    void mutate(logSession(session, today(), now));
    onClose();
    onSaved?.();
  };

  return (
    <PaperDialog
      title={t("session_log")}
      onClose={onClose}
      keep={to !== "" || note.trim() !== ""}
      testId="session-dialog"
      actions={
        <>
          <Word quiet onClick={onClose}>
            {t("action_cancel")}
          </Word>
          <Word type="submit" form="session-form" disabled={!valid} data-testid="session-save">
            {t("action_save")}
          </Word>
        </>
      }
    >
      <form
        id="session-form"
        className="stack"
        onSubmit={(event) => {
          event.preventDefault();
          save();
        }}
      >
        <div className="field-row">
          <RuledField label={t("session_from", unit)} inputMode="numeric" value={from} onChange={(event) => setFrom(digits(event.target.value))} data-testid="session-from" />
          <RuledField label={t("session_to", unit)} inputMode="numeric" value={to} onChange={(event) => setTo(digits(event.target.value))} data-first="" data-testid="session-to" />
        </div>
        <RuledField label={t("session_minutes")} inputMode="numeric" value={minutes} onChange={(event) => setMinutes(digits(event.target.value, 4))} data-testid="session-minutes" />
        <RuledField byHand label={t("web_session_note")} value={note} onChange={(event) => setNote(event.target.value.slice(0, 200))} />
        {book.pageCount > 0 ? <p className="small muted">{t("session_book_length", book.pageCount)}</p> : null}
      </form>
    </PaperDialog>
  );
}

/** A new quote or an existing one. Without [bookId] the reader chooses the book. */
export function QuoteDialog({ quote, bookId, books, onClose }: { quote: Quote | null; bookId?: number; books: Book[]; onClose: () => void }) {
  const { t } = useI18n();
  const { mutate } = useLibrary();
  const [chosen, setChosen] = useState<number | null>(quote?.bookId ?? bookId ?? null);
  const [text, setText] = useState(quote?.text ?? "");
  const [page, setPage] = useState(quote && quote.page > 0 ? String(quote.page) : "");
  const [note, setNote] = useState(quote?.note ?? "");
  const [confirming, setConfirming] = useState(false);
  const valid = chosen !== null && text.trim() !== "";

  const save = () => {
    if (!valid || chosen === null) return;
    const base = quote ?? { ...quoteCodec.read({}), id: newId(), createdAt: Date.now() };
    void mutate(saveQuote({ ...base, bookId: chosen, text: text.trim(), page: page === "" ? 0 : Number(page), note: note.trim() }));
    onClose();
  };

  const paste = async () => {
    try {
      const clip = (await navigator.clipboard.readText()).trim();
      if (clip !== "") setText((current) => (current.trim() === "" ? clip : `${current.trimEnd()} ${clip}`));
    } catch {
      // The browser did not allow it. Pasting with the keyboard still works.
    }
  };

  return (
    <PaperDialog
      title={t(quote ? "quote_edit" : "quote_add")}
      onClose={onClose}
      wide
      keep={text !== (quote?.text ?? "") || note !== (quote?.note ?? "")}
      testId="quote-dialog"
      actions={
        <>
          {quote ? (
            <Word quiet onClick={() => setConfirming(true)} data-testid="quote-delete">
              {t("action_delete")}
            </Word>
          ) : null}
          <Word quiet onClick={onClose}>
            {t("action_cancel")}
          </Word>
          <Word onClick={save} disabled={!valid} data-testid="quote-save">
            {t("action_save")}
          </Word>
        </>
      }
    >
      {bookId === undefined ? (
        <RuledSelect label={t("quote_book")} value={chosen ?? ""} onChange={(event) => setChosen(event.target.value === "" ? null : Number(event.target.value))} data-testid="quote-book">
          <option value="">{t("quote_choose_book")}</option>
          {books.map((book) => (
            <option key={book.id} value={book.id}>
              {book.title}
            </option>
          ))}
        </RuledSelect>
      ) : null}
      {/* A passage out of a book is no handwriting. */}
      <RuledArea byHand={false} label={t("quote_text")} value={text} onChange={(event) => setText(event.target.value)} rows={4} data-first="" data-testid="quote-text" />
      <Word icon="paste" className="paste" onClick={() => void paste()}>
        {t("quote_paste")}
      </Word>
      <div className="field-row field-row-3">
        <RuledField byHand label={t("quote_note")} value={note} onChange={(event) => setNote(event.target.value)} data-testid="quote-note" />
        <RuledField label={t("field_page")} inputMode="numeric" value={page} onChange={(event) => setPage(digits(event.target.value, 5))} data-testid="quote-page" />
      </div>
      {confirming && quote ? (
        <DeleteLine
          question={t("web_delete_quote_title")}
          onDelete={() => {
            void mutate(deleteQuote(quote.id));
            onClose();
          }}
        />
      ) : null}
    </PaperDialog>
  );
}

export function NoteDialog({ note, bookId, onClose }: { note: Note | null; bookId: number; onClose: () => void }) {
  const { t } = useI18n();
  const { mutate } = useLibrary();
  const [title, setTitle] = useState(note?.title ?? "");
  const [text, setText] = useState(note?.text ?? "");
  const [page, setPage] = useState(note && note.page > 0 ? String(note.page) : "");
  const [confirming, setConfirming] = useState(false);
  const valid = text.trim() !== "";

  const save = () => {
    if (!valid) return;
    const base = note ?? { ...noteCodec.read({}), id: newId(), bookId, createdAt: Date.now() };
    void mutate(saveNote({ ...base, title: title.trim(), text: text.trim(), page: page === "" ? 0 : Number(page) }));
    onClose();
  };

  return (
    <PaperDialog
      title={t(note ? "note_edit" : "note_add")}
      onClose={onClose}
      wide
      keep={text !== (note?.text ?? "") || title !== (note?.title ?? "")}
      testId="note-dialog"
      actions={
        <>
          {note ? (
            <Word quiet onClick={() => setConfirming(true)} data-testid="note-delete">
              {t("action_delete")}
            </Word>
          ) : null}
          <Word quiet onClick={onClose}>
            {t("action_cancel")}
          </Word>
          <Word onClick={save} disabled={!valid} data-testid="note-save">
            {t("action_save")}
          </Word>
        </>
      }
    >
      <RuledField byHand label={t("note_title")} value={title} onChange={(event) => setTitle(event.target.value)} data-testid="note-title" />
      <RuledArea label={t("note_text")} value={text} onChange={(event) => setText(event.target.value)} rows={4} data-first="" data-testid="note-text" />
      <RuledField label={t("web_note_page")} inputMode="numeric" value={page} onChange={(event) => setPage(digits(event.target.value, 5))} />
      {confirming && note ? (
        <DeleteLine
          question={t("web_delete_note_title")}
          onDelete={() => {
            void mutate(deleteNote(note.id));
            onClose();
          }}
        />
      ) : null}
    </PaperDialog>
  );
}

/** The currency of the reader's region, as a sensible first guess. */
function localCurrency(locale: string): string {
  const region = /-([A-Z]{2})\b/.exec(locale)?.[1] ?? "";
  if (region === "CH" || region === "LI") return "CHF";
  if (region === "GB") return "GBP";
  if (region === "US") return "USD";
  if (["DE", "AT", "FR", "IT", "ES", "NL", "BE", "IE", "PT", "FI", "LU"].includes(region)) return "EUR";
  return "";
}

/** What was paid for the book, where and when. A book can have several entries, e.g. a second copy. */
export function PurchaseDialog({ purchase, bookId, onClose }: { purchase: Purchase | null; bookId: number; onClose: () => void }) {
  const { t, locale } = useI18n();
  const { mutate } = useLibrary();
  const [price, setPrice] = useState(purchase && purchase.price > 0 ? purchase.price.toFixed(2) : "");
  const [currency, setCurrency] = useState(purchase ? purchase.currency : localCurrency(locale));
  const [store, setStore] = useState(purchase?.store ?? "");
  const [note, setNote] = useState(purchase?.note ?? "");
  const [day, setDay] = useState(toIsoDate(purchase?.day ?? today()));
  const [confirming, setConfirming] = useState(false);
  const written = [price, currency, store, note, day].join("\n");
  const [began] = useState(written);

  const save = () => {
    const base = purchase ?? { ...purchaseCodec.read({}), id: newId(), bookId };
    void mutate(
      savePurchase({
        ...base,
        price: readPrice(price),
        currency: currency.trim(),
        store: store.trim(),
        note: note.trim(),
        day: fromIsoDate(day) ?? base.day ?? today(),
      }),
    );
    onClose();
  };

  return (
    <PaperDialog
      title={t(purchase ? "purchase_edit" : "purchase_add")}
      onClose={onClose}
      keep={written !== began}
      testId="purchase-dialog"
      actions={
        <>
          {purchase ? (
            <Word quiet onClick={() => setConfirming(true)} data-testid="purchase-delete">
              {t("action_delete")}
            </Word>
          ) : null}
          <Word quiet onClick={onClose}>
            {t("action_cancel")}
          </Word>
          <Word onClick={save} data-testid="purchase-save">
            {t("action_save")}
          </Word>
        </>
      }
    >
      <div className="field-row field-row-3">
        <RuledField label={t("purchase_price")} inputMode="decimal" value={price} onChange={(event) => setPrice(event.target.value.replace(/[^\d.,]/g, "").slice(0, 9))} data-first="" data-testid="purchase-price" />
        <RuledField label={t("purchase_currency")} value={currency} onChange={(event) => setCurrency(event.target.value.slice(0, 4).toUpperCase())} data-testid="purchase-currency" />
      </div>
      <RuledField label={t("purchase_store")} value={store} onChange={(event) => setStore(event.target.value.slice(0, 60))} data-testid="purchase-store" />
      <RuledField byHand label={t("quote_note")} value={note} onChange={(event) => setNote(event.target.value.slice(0, 120))} />
      <RuledField label={t("purchase_date", "").trim()} type="date" value={day} onChange={(event) => setDay(event.target.value)} />
      {confirming && purchase ? (
        <DeleteLine
          question={t("web_delete_entry_title")}
          onDelete={() => {
            void mutate(deletePurchase(purchase.id));
            onClose();
          }}
        />
      ) : null}
    </PaperDialog>
  );
}
