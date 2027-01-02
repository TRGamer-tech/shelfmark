"use client";

// One book: everything the app shows and edits on its detail page (ui/detail/BookScreen.kt). It is the book
// itself, open on the desk. Paper tabs behind its page lead to what there is about it, to how it was read, to
// the passages that were kept and to the notes stuck into it.

import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import type { CSSProperties, ReactNode } from "react";
import { AutoSaveField } from "@/components/AutoSave";
import { LogSessionDialog, NoteDialog, PurchaseDialog, QuoteDialog } from "@/components/BookDialogs";
import { useDuration, useI18n } from "@/components/i18n";
import { STATUS_CHIPS, formatKey, ownershipKey, statusKey } from "@/components/labels";
import { keepHere, keptHere } from "@/components/kept";
import { useLibrary } from "@/components/library";
import { LoanView } from "@/components/Loans";
import { DeskPage } from "@/components/paper/frame";
import { Hand, Pencil, Print, Typed } from "@/components/paper/light";
import { Chillies, ExLibris, Marked, PageBar, PencilPlus, Stamp, Stars } from "@/components/paper/marks";
import { OnPages, OpenBook, PageSection, Plate, RunningTitle, TwoPages, useFitting } from "@/components/paper/openbook";
import { Slip, TitleSlip } from "@/components/paper/papers";
import { Choice, Choices, LeatherButton, MarkerButton, RuledField, TickLine, TickWord, Word } from "@/components/paper/press";
import { PaperConfirm, PaperDialog, PaperMenu, PaperNameDialog } from "@/components/paper/slips";
import { IconButton, IconLink, digits } from "@/components/ui";
import { awayOf, awayWords } from "@/lib/away";
import { cuttingHeight, languageOf } from "@/lib/cuttings";
import { formatDay, formatMoment, fromEpochDay, fromIsoDate, toIsoDate, today } from "@/lib/dates";
import { newId } from "@/lib/ids";
import { formatPrice, formatRating } from "@/lib/libraryLogic";
import { backByHand, isOut, lentByHand, loanOf, loansAbout, ownedByHand, tyingLoan } from "@/lib/loans";
import type { Book, Note, Purchase, Quote, ReadingSession, ReadingStatus } from "@/lib/model";
import { OWNERSHIPS } from "@/lib/model";
import { createShelf, deleteBook, deleteSession, modifyBook, setFaceOut, setFaceOutOnList, setOnShelf, setStatus } from "@/lib/mutations";
import { highlighterOf, tiltOf } from "@/lib/paper";
import { minutesLeft, pace, percentOf, sessionPages, totalMinutes, totalPages } from "@/lib/readingMath";
import { isAudio, progressOf, withStatusOf } from "@/lib/rules";
import { facesOut, facesOutOnList, forcedOut, spineLook } from "@/lib/shelf";
import { nameOnStamp, stampDay } from "@/lib/stamps";

// ---- the first page ----

/** What stands first in a book: a plate with its cover, what it is called and who wrote it, where and when it came out, and three signs to press. */
function TitleBlock({ book, onDelete }: { book: Book; onDelete: () => void }) {
  const { t, plural, lang } = useI18n();
  const { mutate } = useLibrary();
  const duration = useDuration();
  const title = useFitting<HTMLHeadingElement>(book.title, { largest: 40, smallest: 24, lines: 3, most: 7, least: 16 });
  const favourite = book.favorite;
  const gone = awayOf(book);
  const awaySaid = gone ? awayWords(gone, t("friends_someone")) : null;
  const away = awaySaid ? t(awaySaid.key, awaySaid.who) : null;
  const length = book.pageCount > 0 ? (isAudio(book) ? duration(book.pageCount) : plural("pages_count", book.pageCount)) : "";
  const imprint = [
    [book.publisher, book.publishedYear].filter((part) => part.trim() !== "").join(" · "),
    [length, book.format !== "UNKNOWN" ? t(formatKey(book.format)) : ""].filter((part) => part !== "").join(", "),
  ].filter((line) => line !== "");
  return (
    <header className="title-block">
      {/* A book that is away is see-through here as on the shelf, and the page says why. */}
      <Plate book={book} away={away} testId="book-cover" />
      <div className="title-words">
        <h1 ref={title} className="book-title" lang={languageOf(book.language, lang)} data-testid="book-title">
          {book.title}
        </h1>
        {book.subtitle.trim() !== "" ? <p className="book-subtitle">{book.subtitle}</p> : null}
        {book.authors.trim() !== "" ? <p className="book-authors">{book.authors}</p> : null}
        {imprint.length > 0 || away ? <span className="short-rule" aria-hidden="true" /> : null}
        {imprint.map((line) => (
          <p key={line} className="imprint">
            {line}
          </p>
        ))}
        {away ? (
          <p className="imprint imprint-away" data-testid="away-words">
            {away}
          </p>
        ) : null}
        <div className="title-signs">
          <IconButton
            icon={favourite ? "heart" : "heartOutline"}
            size={22}
            label={t("book_favorite")}
            aria-pressed={favourite}
            className={favourite ? "sign-red" : undefined}
            onClick={() => void mutate(modifyBook(book.id, (b) => ({ ...b, favorite: !favourite }), Date.now()))}
            data-testid="favourite"
          />
          <IconLink href={`/book/edit?id=${book.id}`} icon="edit" label={t("action_edit")} testId="edit-book" />
          <PaperMenu size={22} label={t("action_more")} testId="book-menu" items={[{ label: t("book_delete"), icon: "delete", onPick: onDelete, testId: "delete-book" }]} />
        </div>
      </div>
    </header>
  );
}

/** A year before this one is the beginning of another one: 2 and 20 and 202 on the way to 2025. */
const FIRST_YEAR = 1000;

/** What a date field holds, as a day, null for an empty one. Undefined while somebody is still writing. */
function dayIn(text: string): number | null | undefined {
  if (text === "") return null;
  const day = fromIsoDate(text);
  return day === null || fromEpochDay(day).year < FIRST_YEAR ? undefined : day;
}

/**
 * A day that was stamped into the book. A tap on it sets it anew: the field of the browser lies over the stamp, unseen until
 * somebody writes in it. What is written belongs to the field until it is a whole day: given back after every digit, the
 * browser would begin the year anew each time. It is saved as the other lines of a book are (AutoSave.tsx): shortly after
 * the last digit, on leaving the field, and on leaving the page.
 */
function StampedDay({ label, value, tilt, onChange, testId }: { label: string; value: number | null; tilt: number; onChange: (day: number | null) => void; testId: string }) {
  const { t, lang } = useI18n();
  const id = useId();
  /** With the keyboard the day is written into the field. A finger or a mouse picks it in the calendar of the browser, and the stamp stays to be seen. */
  const [written, setWritten] = useState(true);
  const held = toIsoDate(value);
  /** What the field holds while somebody writes in it. Null when that is the day of the book. */
  const [text, setText] = useState<string | null>(null);
  const field = useRef<HTMLInputElement>(null);
  const typing = useRef(false);
  const latest = useRef({ text, held, onChange });
  latest.current = { text, held, onChange };

  /** Hands on what was written. Half a date is none: with [done] the day of the book stands there again, otherwise it is waited for. */
  const take = (wanted: string | null, done: boolean) => {
    const day = wanted === null || field.current?.validity.badInput ? undefined : dayIn(wanted);
    if (day === undefined && !done) return;
    latest.current.text = null;
    setText(null);
    if (day !== undefined && toIsoDate(day) !== latest.current.held) latest.current.onChange(day);
    else if (day === undefined && wanted !== null && field.current) field.current.value = latest.current.held;
  };
  useEffect(() => {
    if (text === null) return;
    const timer = window.setTimeout(() => take(text, false), 700);
    return () => window.clearTimeout(timer);
  }, [text]);
  useEffect(
    () => () => {
      const { text: left, held: before, onChange: save } = latest.current;
      const day = left === null ? null : dayIn(left);
      if (typeof day === "number" && toIsoDate(day) !== before) save(day);
    },
    [],
  );
  return (
    <div className="stamped-day">
      <label className="small-heading" htmlFor={id}>
        {label}
      </label>
      <span className="stamped-day-place">
        <input
          id={id}
          ref={field}
          type="date"
          // Without an end a year has room for six digits.
          max="9999-12-31"
          value={text ?? held}
          onChange={(event) => {
            setText(event.target.value);
            // A day out of the calendar is a whole one.
            if (!typing.current) take(event.target.value, false);
          }}
          onPointerDown={() => {
            typing.current = false;
            setWritten(false);
          }}
          onKeyDown={(event) => {
            typing.current = event.key !== "Tab";
            setWritten(true);
            if (event.key === "Enter") take(text, false);
          }}
          onBlur={() => {
            typing.current = false;
            setWritten(true);
            if (text !== null) take(text, true);
          }}
          onClick={(event) => {
            try {
              event.currentTarget.showPicker();
            } catch {
              // A browser that opens no calendar when it is asked to. Then the day is written.
              setWritten(true);
            }
          }}
          data-written={written || undefined}
          data-testid={testId}
        />
        {value === null ? (
          <Typed size={14} ink="faint" aria-hidden="true">
            {t("date_not_set")}
          </Typed>
        ) : (
          <Stamp size={16} tilt={tilt} aria-hidden="true">
            {stampDay(value, lang)}
          </Stamp>
        )}
      </span>
    </div>
  );
}

/** How far the book is read, as the cut edge of its pages in its own cover. Without a number of pages only the page is said. */
function Progress({ book }: { book: Book }) {
  const { t } = useI18n();
  const progress = progressOf(book);
  const unit = t(isAudio(book) ? "unit_minutes" : "unit_pages");
  if (progress === null && book.pageCount <= 0) {
    return (
      <Print as="span" size={17} data-testid="current-page">
        {`${book.currentPage} ${unit}`}
      </Print>
    );
  }
  return (
    <PageBar value={progress ?? 0} high={25} cover={spineLook(book.title).color} label={t("book_section_progress")} end={`${percentOf(book.currentPage, book.pageCount)}\u00a0%`}>
      <span data-testid="current-page">{isAudio(book) ? t("goal_done_of", book.currentPage, book.pageCount, unit) : t("continue_page", book.currentPage, book.pageCount)}</span>
    </PageBar>
  );
}

/**
 * Where the book shows its cover in the spine view: a box to tick for the shelf of its status and for every list of
 * the reader's own it stands on, because each of them has a say of its own. A book being read that
 * the setting for it shows face out cannot be turned back on the shelf "Reading": the words say why.
 */
function CoverShown({ book }: { book: Book }) {
  const { t } = useI18n();
  const { vault, prefs, mutate } = useLibrary();
  const id = useId();
  const forced = forcedOut(book, prefs.faceOutReading);
  const lists = vault.shelves.flatMap((shelf) => {
    const link = vault.links.find((l) => l.bookId === book.id && l.shelfId === shelf.id);
    return link ? [{ shelf, link }] : [];
  });
  return (
    <PageSection title={t("book_cover_shown")} titleId={`${id}-title`} className="cover-shown" data-testid={lists.length > 0 ? "face-out-shelves" : undefined}>
      <div className="ticks" role="group" aria-labelledby={`${id}-title`} aria-describedby={`${id}-hint`}>
        <TickWord checked={facesOut(book, prefs.faceOutReading)} disabled={forced} onChange={(out) => void mutate(setFaceOut(book.id, out, Date.now()))} testId="face-out-switch">
          {t(statusKey(book.status))}
        </TickWord>
        {lists.map(({ shelf, link }) => (
          <TickWord key={shelf.id} checked={facesOutOnList(link, book, prefs.faceOutReading)} onChange={(out) => void mutate(setFaceOutOnList(book.id, shelf.id, out))} testId={`face-out-switch-${shelf.id}`}>
            {shelf.name}
          </TickWord>
        ))}
      </div>
      <p id={`${id}-hint`} className="page-note">
        {t(forced ? "settings_face_out_reading_hint" : "book_face_out_hint")}
      </p>
    </PageSection>
  );
}

/** Whose book it is, and whom it is with. */
function Owned({ book, change }: { book: Book; change: (edit: (b: Book) => Book) => void }) {
  const { t, locale } = useI18n();
  const { loans } = useLibrary();
  const [lending, setLending] = useState(false);
  // The loans between friends this book is part of. The one it carries decides who has
  // it: while the server tells of that loan, lending and borrowing by hand step aside.
  const about = loansAbout(book, loans);
  const carried = loanOf(book, loans);
  const lentByLoan = carried?.role === "lender";
  const borrowedByLoan = carried?.role === "borrower";
  return (
    <PageSection title={t("book_section_ownership")}>
      <Choices label={t("book_section_ownership")}>
        {OWNERSHIPS.map((ownership) => (
          // While the book is with me on a loan, the loan says whose it is: the next look at the server would put it back.
          <Choice key={ownership} selected={book.ownership === ownership} disabled={borrowedByLoan && carried !== undefined && isOut(carried)} onClick={() => change((b) => ownedByHand(b, ownership, carried !== undefined))} data-testid={`own-${ownership}`}>
            {t(ownershipKey(ownership))}
          </Choice>
        ))}
      </Choices>
      {about.length > 0 ? (
        <div className="book-loans" data-testid="book-loans">
          {about.map((loan) => (
            <LoanView key={loan.id} loan={loan} />
          ))}
        </div>
      ) : null}
      {book.ownership === "BORROWED" && !borrowedByLoan ? <AutoSaveField key={book.id} className="borrowed-from" value={book.borrowedFrom} label={t("book_borrowed_from")} onSave={(text) => change((b) => ({ ...b, borrowedFrom: text }))} testId="borrowed-from" /> : null}
      {book.ownership === "OWNED" && !lentByLoan ? (
        book.lentTo.trim() !== "" ? (
          <>
            <Print size={17} data-testid="lent-to">
              {t("book_lent_to", book.lentTo, formatDay(book.lentSince, locale))}
            </Print>
            <Word onClick={() => change(backByHand)} data-testid="returned">
              {t("book_returned")}
            </Word>
          </>
        ) : (
          <>
            <TickLine label={t("book_lendable")} checked={book.lendable} onChange={(allowed) => change((b) => ({ ...b, lendable: allowed }))} testId="lendable" />
            <Word onClick={() => setLending(true)} data-testid="mark-lent">
              {t("book_mark_lent")}
            </Word>
          </>
        )
      ) : null}
      {lending ? (
        <PaperNameDialog
          title={t("book_mark_lent")}
          label={t("web_lent_name")}
          initial=""
          onClose={() => setLending(false)}
          onSave={(name) => {
            setLending(false);
            const day = today();
            change((b) => lentByHand(b, name, day));
          }}
        />
      ) : null}
    </PageSection>
  );
}

/** What was paid for the book, where and when, typed as on a receipt. */
function Purchases({ book, purchases }: { book: Book; purchases: Purchase[] }) {
  const { t, locale } = useI18n();
  const [editing, setEditing] = useState<Purchase | "new" | null>(null);
  return (
    <PageSection title={t("purchase_title")}>
      {purchases.map((entry) => {
        const head = [entry.price > 0 ? formatPrice(entry.price, entry.currency, locale) : null, entry.store.trim() !== "" ? entry.store : null].filter(Boolean).join(" · ");
        return (
          <button key={entry.id} type="button" className="receipt-line" onClick={() => setEditing(entry)} data-testid="purchase-row">
            <Typed size={14} weight={700}>
              {head !== "" ? head : t("purchase_title")}
            </Typed>
            <Typed size={12} ink="soft">
              {[formatDay(entry.day, locale), entry.note.trim() !== "" ? entry.note : null].filter(Boolean).join(" · ")}
            </Typed>
          </button>
        );
      })}
      <Word onClick={() => setEditing("new")} data-testid="add-purchase">
        {t("purchase_add")}
      </Word>
      {editing ? <PurchaseDialog purchase={editing === "new" ? null : editing} bookId={book.id} onClose={() => setEditing(null)} /> : null}
    </PageSection>
  );
}

/** The reader's own lists, those the book is on circled in red. */
function Lists({ book }: { book: Book }) {
  const { t } = useI18n();
  const { vault, mutate } = useLibrary();
  const [naming, setNaming] = useState(false);
  const memberOf = new Set(vault.links.filter((l) => l.bookId === book.id).map((l) => l.shelfId));
  return (
    <PageSection title={t("book_section_lists")}>
      {vault.shelves.length > 0 ? (
        <Choices several label={t("book_section_lists")}>
          {vault.shelves.map((shelf) => {
            const member = memberOf.has(shelf.id);
            return (
              <Choice key={shelf.id} selected={member} onClick={() => void mutate(setOnShelf(book.id, shelf.id, !member))} data-testid={`list-chip-${shelf.id}`}>
                {shelf.name}
              </Choice>
            );
          })}
        </Choices>
      ) : null}
      <Word icon="add" onClick={() => setNaming(true)} data-testid="new-list-chip">
        {t("lists_new")}
      </Word>
      {naming ? (
        <PaperNameDialog
          title={t("lists_new")}
          label={t("lists_name")}
          initial=""
          onClose={() => setNaming(false)}
          onSave={(name) => {
            setNaming(false);
            const id = newId();
            void mutate(createShelf(id, name, Date.now()));
            void mutate(setOnShelf(book.id, id, true));
          }}
        />
      ) : null}
    </PageSection>
  );
}

/** What a library writes down about a book: what it is in small capitals, what this one has typed beside it. */
function Details({ book }: { book: Book }) {
  const { t, locale } = useI18n();
  const rows = [
    [t("field_series"), book.series.trim() !== "" ? book.series + (book.seriesPosition > 0 ? ` #${formatRating(book.seriesPosition, locale)}` : "") : ""],
    [t("field_format"), book.format !== "UNKNOWN" ? t(formatKey(book.format)) : ""],
    [t(isAudio(book) ? "field_minutes" : "field_pages"), book.pageCount > 0 ? String(book.pageCount) : ""],
    [t("field_publisher"), book.publisher],
    [t("field_year"), book.publishedYear],
    [t("field_isbn"), book.isbn],
    [t("field_language"), book.language],
    [t("field_genres"), book.genres],
    [t("field_tags"), book.tags],
  ].filter(([, value]) => value.trim() !== "");
  if (rows.length === 0) return null;
  return (
    <PageSection title={t("book_section_details")}>
      <dl className="catalogue">
        {rows.map(([label, value]) => (
          <div key={label}>
            <dt>{label}</dt>
            <dd>{value}</dd>
          </div>
        ))}
      </dl>
    </PageSection>
  );
}

function Blurb({ book }: { book: Book }) {
  const { t, lang } = useI18n();
  const words = useRef<HTMLParagraphElement>(null);
  const [expanded, setExpanded] = useState(false);
  /** Some of it is out of sight. How much six lines hold depends on the page and on the letters. */
  const [cut, setCut] = useState(false);
  useLayoutEffect(() => {
    const text = words.current;
    if (!text || expanded) return;
    const look = () => setCut(text.scrollHeight > text.clientHeight + 1);
    look();
    const watch = new ResizeObserver(look);
    watch.observe(text);
    return () => watch.disconnect();
  }, [book.description, expanded]);
  if (book.description.trim() === "") return null;
  return (
    <PageSection title={t("book_section_blurb")}>
      <p ref={words} className={expanded ? "printed" : "printed printed-cut"} lang={languageOf(book.language, lang)} data-testid="blurb">
        {book.description}
      </p>
      {cut && !expanded ? (
        <Word onClick={() => setExpanded(true)} data-testid="blurb-more">
          {t("action_show_more")}
        </Word>
      ) : null}
    </PageSection>
  );
}

/** The first page, in the order of the approved picture. What the picture has no room for follows below, in a wide window on the right-hand page. */
function Overview({ book, purchases, onLog, onDelete }: { book: Book; purchases: Purchase[]; onLog: () => void; onDelete: () => void }) {
  const { t, plural, locale } = useI18n();
  const { prefs, mutate, notify } = useLibrary();
  const change = (edit: (b: Book) => Book) => void mutate(modifyBook(book.id, edit, Date.now()));

  // One tap on a list restarts a read or counts another one. For a moment it can be taken back.
  const move = (status: ReadingStatus) => {
    if (status === book.status) return;
    void mutate(setStatus(book.id, status, today(), Date.now()));
    notify(t("book_status_changed", t(statusKey(status))), { about: `moved ${book.id}`, action: { label: t("action_undo"), run: () => change((b) => withStatusOf(b, book)) } });
  };

  return (
    <TwoPages
      testId="book-overview"
      left={
        <>
          <TitleBlock book={book} onDelete={onDelete} />

          <PageSection title={t("book_section_list")}>
            <Choices label={t("book_section_list")}>
              {STATUS_CHIPS.map((status) => (
                <Choice key={status} selected={book.status === status} onClick={() => move(status)} data-testid={`status-${status}`}>
                  {t(statusKey(status))}
                </Choice>
              ))}
            </Choices>
            {book.readCount > 1 ? <p className="page-note">{plural("times_read", book.readCount)}</p> : null}
          </PageSection>

          {book.status === "READING" ? (
            <PageSection title={t("book_section_progress")} data-testid="progress-card">
              {/* How far the reader is. A tap on it writes down how much further they got. */}
              <button type="button" className="progress-open" title={t("session_log")} onClick={onLog} data-testid="log-session">
                <Progress book={book} />
                <span className="sr-only">{t("session_log")}</span>
              </button>
            </PageSection>
          ) : null}

          <PageSection title={t("book_section_rating")} className="rating-section">
            <div className="rating-line">
              <Stars rating={book.rating} onChange={(stars) => change((b) => ({ ...b, rating: stars }))} />
              <span className="sr-only" data-testid="rating-text">
                {book.rating > 0 ? t("rating_of_five", formatRating(book.rating, locale)) : t("rating_none")}
              </span>
              <Chillies level={book.spice} onChange={(level) => change((b) => ({ ...b, spice: level }))} />
              <span className="sr-only" data-testid="spice-text">
                {t("spice_label") + (book.spice > 0 ? `  ${book.spice}/5` : "")}
              </span>
            </div>
          </PageSection>

          <PageSection title={t("book_section_review")} className="review-section">
            <AutoSaveField key={book.id} rows={3} className="hand-lines" value={book.review} label={t("book_review_hint")} placeholder={t("book_review_hint")} onSave={(text) => change((b) => ({ ...b, review: text }))} testId="review" />
          </PageSection>

          {/* While it is being read there is no end to speak of. One that is read again still knows the day it was finished the last time, and that is not the end of this reading. */}
          <div className="page-section book-days">
            <div>
              <StampedDay label={t("book_started")} tilt={-2} value={book.startedOn} onChange={(day) => change((b) => ({ ...b, startedOn: day }))} testId="started-on" />
              {book.status !== "READING" ? <StampedDay label={t("book_finished")} tilt={1.2} value={book.finishedOn} onChange={(day) => change((b) => ({ ...b, finishedOn: day }))} testId="finished-on" /> : null}
            </div>
            {prefs.profileName.trim() !== "" ? <ExLibris name={nameOnStamp(prefs.profileName)} data-testid="ex-libris" /> : null}
          </div>
        </>
      }
      right={
        <>
          <CoverShown book={book} />
          <Owned book={book} change={change} />
          <Purchases book={book} purchases={purchases} />
          <Lists book={book} />
          <Details book={book} />
          <Blurb book={book} />
        </>
      }
    />
  );
}

/** What stands on a page that has nothing on it yet. */
const NothingYet = ({ children }: { children: ReactNode }) => (
  <Print size={17} ink="soft" className="nothing-yet">
    {children}
  </Print>
);

// ---- how it was read ----

/** Sets the bookmark without a session, for a reader who does not want to log one. */
function SetPage({ book }: { book: Book }) {
  const { t } = useI18n();
  const { mutate } = useLibrary();
  const [page, setPage] = useState("");
  return (
    <form
      className="set-page"
      onSubmit={(event) => {
        event.preventDefault();
        if (page === "") return;
        const wanted = Number(page);
        void mutate(modifyBook(book.id, (b) => ({ ...b, currentPage: b.pageCount > 0 ? Math.min(wanted, b.pageCount) : wanted }), Date.now()));
        setPage("");
      }}
    >
      <RuledField label={t(isAudio(book) ? "field_minute_position" : "field_page")} inputMode="numeric" value={page} onChange={(event) => setPage(digits(event.target.value))} data-testid="page-field" />
      <Word type="submit" disabled={page === ""} data-testid="page-set">
        {t("web_page_set")}
      </Word>
    </form>
  );
}

/** A sum of the library, typed, with what it is under it. */
function Figure({ value, label }: { value: string; label: string }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{value}</dd>
    </div>
  );
}

function Reading({ book, sessions }: { book: Book; sessions: ReadingSession[] }) {
  const { t, plural, locale } = useI18n();
  const duration = useDuration();
  const { prefs, mutate } = useLibrary();
  const [deleting, setDeleting] = useState<ReadingSession | null>(null);
  const audio = isAudio(book);
  const unit = t(audio ? "unit_minutes" : "unit_pages");
  const left = minutesLeft(book, sessions, prefs.minutesPerPage);
  const newestFirst = sessions.slice().sort((a, b) => b.startedAt - a.startedAt);
  const speed = new Intl.NumberFormat(locale, { minimumFractionDigits: 1, maximumFractionDigits: 1 }).format(pace(sessions, prefs.minutesPerPage));
  const [date, time] = [new Intl.DateTimeFormat(locale, { dateStyle: "medium" }), new Intl.DateTimeFormat(locale, { timeStyle: "short" })];
  return (
    <div data-testid="book-reading">
      <RunningTitle title={book.title} authors={book.authors} />
      <TwoPages
        left={
          <>
            {book.status === "READING" ? (
              <PageSection title={t("book_section_progress")}>
                <Progress book={book} />
                {left !== null ? (
                  <Print size={17} data-testid="time-left">
                    {t("book_time_left", duration(left))}
                  </Print>
                ) : null}
                <SetPage book={book} />
              </PageSection>
            ) : null}
            <PageSection title={t("session_summary")}>
              <dl className="figures">
                <Figure value={String(totalPages(sessions))} label={unit} />
                <Figure value={duration(totalMinutes(sessions))} label={t("session_time")} />
                <Figure value={speed} label={t("session_pace")} />
              </dl>
              {/* The stopwatch is an extra for those who want it, not the main way to log reading. */}
              <Word icon="timer" href={`/book/timer?id=${book.id}`} data-testid="open-timer">
                {t("timer_title")}
              </Word>
            </PageSection>
          </>
        }
        right={
          sessions.length === 0 ? (
            <NothingYet>{t("session_empty")}</NothingYet>
          ) : (
            <div className="sittings">
              {/* Each line says all of it to a screen reader, and needs no head for that. */}
              <div className="sittings-head" aria-hidden="true">
                <span />
                <span>{unit}</span>
                <span>{t("session_time")}</span>
                <span />
              </div>
              {newestFirst.map((session) => (
                <div key={session.id} className="sitting" data-testid="session-row">
                  <span className="sitting-when">
                    {date.format(session.startedAt)} <span>{time.format(session.startedAt)}</span>
                  </span>
                  <span className="sitting-pages">
                    <b>{t("goal_period", session.startPage, session.endPage)}</b> <small>{audio ? duration(sessionPages(session)) : plural("pages_count", sessionPages(session))}</small>
                  </span>
                  <span className="sitting-time">{session.minutes > 0 ? duration(Math.floor(session.minutes)) : null}</span>
                  <IconButton icon="delete" size={18} label={t("action_delete")} onClick={() => setDeleting(session)} data-testid="session-delete" />
                  {session.note.trim() !== "" ? <Pencil className="sitting-note">{session.note}</Pencil> : null}
                </div>
              ))}
            </div>
          )
        }
      />
      {deleting ? (
        <PaperConfirm
          title={t("web_delete_session_title")}
          confirm={t("action_delete")}
          danger
          onClose={() => setDeleting(null)}
          onConfirm={() => {
            void mutate(deleteSession(deleting.id));
            setDeleting(null);
          }}
        />
      ) : null}
    </div>
  );
}

// ---- what readers leave in their books ----

/** A passage marked with a pen on the page itself, with a note in pencil below it and a flag that looks out of the book. A tap on it opens it to be changed. */
function Passage({ quote, language, onEdit }: { quote: Quote; language: string; onEdit: () => void }) {
  const { t } = useI18n();
  const pen = highlighterOf(quote.id);
  const note = quote.note.trim();
  return (
    <button type="button" className="passage" onClick={onEdit} data-testid="quote-row">
      <span className="sr-only">{`${t("quote_edit")}: `}</span>
      <Marked id={quote.id} colour={pen.marker} lang={language}>
        {quote.text}
      </Marked>
      {quote.page > 0 || note !== "" ? (
        <span className="passage-foot">
          <Pencil>{note}</Pencil>
          {quote.page > 0 ? <span className="passage-page">{t("quote_page", quote.page)}</span> : null}
        </span>
      ) : null}
      <span className="paper-flag" style={{ "--flag": pen.flag } as CSSProperties} aria-hidden="true" />
    </button>
  );
}

function Quotes({ book, quotes, onEdit }: { book: Book; quotes: Quote[]; onEdit: (quote: Quote) => void }) {
  const { t, lang } = useI18n();
  const newestFirst = quotes.slice().sort((a, b) => b.createdAt - a.createdAt || b.id - a.id);
  const language = languageOf(book.language, lang);
  return (
    <div data-testid="book-quotes">
      <RunningTitle title={book.title} authors={book.authors} />
      {quotes.length === 0 ? <NothingYet>{t("quote_empty_book")}</NothingYet> : null}
      <OnPages things={newestFirst} height={cuttingHeight}>
        {(quote) => ({ key: quote.id, shown: <Passage quote={quote} language={language} onEdit={() => onEdit(quote)} /> })}
      </OnPages>
    </div>
  );
}

/** Slips of paper stuck into the book, written by hand. The first one is blank: something new goes there. */
function Notes({ book, notes }: { book: Book; notes: Note[] }) {
  const { t, locale } = useI18n();
  const [editing, setEditing] = useState<Note | "new" | null>(null);
  const newestFirst = notes.slice().sort((a, b) => b.createdAt - a.createdAt || b.id - a.id);
  const blank = (
    <Slip as="div" inside={0} className="blank-slip">
      <button type="button" onClick={() => setEditing("new")} data-testid="add-note">
        <PencilPlus />
        <Hand size={23}>{t("note_add")}</Hand>
      </button>
    </Slip>
  );
  const stuckIn = (note: Note) => (
    <Slip as="div" tilt={tiltOf(note.id)} inside={0} className="stuck-in" over={<span className="tape" aria-hidden="true" />}>
      <button type="button" onClick={() => setEditing(note)} data-testid="note-row">
        <span className="sr-only">{`${t("note_edit")}: `}</span>
        {note.title.trim() !== "" ? <Hand size={24}>{note.title}</Hand> : null}
        <span className="stuck-in-text">{note.text}</span>
        <Typed size={11.5} ink="faint">
          {[note.page > 0 ? t("quote_page", note.page) : null, note.createdAt > 0 ? formatMoment(note.createdAt, locale) : null].filter(Boolean).join(" · ")}
        </Typed>
      </button>
    </Slip>
  );
  return (
    <div data-testid="book-notes">
      <RunningTitle title={book.title} authors={book.authors} />
      <OnPages things={[null, ...newestFirst]} height={(note) => (note ? cuttingHeight({ text: note.text, note: "" }) : 90)}>
        {(note) => (note ? { key: note.id, shown: stuckIn(note) } : { key: "blank", shown: blank })}
      </OnPages>
      {notes.length === 0 ? <NothingYet>{t("note_empty")}</NothingYet> : null}
      {editing ? <NoteDialog note={editing === "new" ? null : editing} bookId={book.id} onClose={() => setEditing(null)} /> : null}
    </div>
  );
}

// ---- the page ----

/** The parts of a book, by the tabs at its edge. Which one is open is kept with the page (components/kept.ts), and for which book. */
const PARTS = ["overview", "reading", "quotes", "notes"];
const PART = "book.part";

export default function BookPage() {
  const { t } = useI18n();
  const { vault, mutate, loans } = useLibrary();
  const router = useRouter();
  const params = useSearchParams();
  const id = Number(params.get("id"));
  const [tab, setTab] = useState(() => {
    const [of, part] = String(keptHere(PART) ?? "").split(" ");
    return Number(of) === id && PARTS.includes(part) ? part : PARTS[0];
  });
  const turnTo = (part: string) => {
    setTab(part);
    keepHere(PART, `${id} ${part}`);
  };
  const [logging, setLogging] = useState(false);
  const [quoting, setQuoting] = useState<Quote | "new" | null>(null);
  const [confirmDelete, setConfirmDelete] = useState(false);

  // A book that was just deleted stays to be seen until the shelf is there.
  const deleted = useRef<Book | null>(null);
  const book = vault.books.find((b) => b.id === id) ?? (deleted.current?.id === id ? deleted.current : undefined);
  if (!book) {
    return (
      <DeskPage title={t("web_book_missing")} titled back="/">
        <TitleSlip title={t("web_book_missing")} testId="book-missing">
          <Word href="/">{t("web_to_shelf")}</Word>
        </TitleSlip>
      </DeskPage>
    );
  }
  const quotes = vault.quotes.filter((q) => q.bookId === book.id);
  const notes = vault.notes.filter((n) => n.bookId === book.id);
  const sessions = vault.sessions.filter((s) => s.bookId === book.id);
  const purchases = vault.purchases.filter((p) => p.bookId === book.id);
  // The loan that ties this book down, if there is one. It has to end before the book can go.
  const tied = tyingLoan(book, loans);

  return (
    <DeskPage
      title={book.title}
      titled
      back="/"
      width={1040}
      className="book-page"
      testId="book-page"
      // What a page is mainly there for hangs at its lower right: writing down what was read, and marking a passage.
      action={
        tab === "reading" ? (
          <LeatherButton onClick={() => setLogging(true)} data-testid="log-session-reading">
            {t("session_log")}
          </LeatherButton>
        ) : tab === "quotes" ? (
          <MarkerButton onClick={() => setQuoting("new")} data-testid="add-quote">
            {t("quote_add")}
          </MarkerButton>
        ) : undefined
      }
    >
      <OpenBook
        label={book.title}
        current={tab}
        onChange={turnTo}
        tabs={[
          { key: "overview", label: t("book_tab_overview"), testId: "tab-overview" },
          { key: "reading", label: t("book_tab_reading"), testId: "tab-reading" },
          { key: "quotes", label: t("book_tab_quotes"), count: quotes.length, testId: "tab-quotes" },
          { key: "notes", label: t("book_tab_notes"), count: notes.length, testId: "tab-notes" },
        ]}
      >
        {tab === "overview" ? <Overview book={book} purchases={purchases} onLog={() => setLogging(true)} onDelete={() => setConfirmDelete(true)} /> : null}
        {tab === "reading" ? <Reading book={book} sessions={sessions} /> : null}
        {tab === "quotes" ? <Quotes book={book} quotes={quotes} onEdit={setQuoting} /> : null}
        {tab === "notes" ? <Notes book={book} notes={notes} /> : null}
      </OpenBook>

      {logging ? <LogSessionDialog book={book} onClose={() => setLogging(false)} /> : null}
      {quoting ? <QuoteDialog quote={quoting === "new" ? null : quoting} bookId={book.id} books={[book]} onClose={() => setQuoting(null)} /> : null}
      {confirmDelete && tied ? (
        // A book that is part of a loan stays: as the borrower's copy the next look at the
        // server would bring it back, and as the lender's book the loan would point at nothing.
        <PaperDialog
          title={t("book_delete_title")}
          onClose={() => setConfirmDelete(false)}
          testId="book-in-loan"
          actions={
            <>
              <Word quiet href="/friends/loans" data-testid="to-loans">
                {t("loans_title")}
              </Word>
              <Word onClick={() => setConfirmDelete(false)}>{t("action_ok")}</Word>
            </>
          }
        >
          <p>{t("book_delete_loan")}</p>
        </PaperDialog>
      ) : null}
      {confirmDelete && !tied ? (
        <PaperConfirm
          title={t("book_delete_title")}
          text={t("book_delete_text", book.title)}
          confirm={t("action_delete")}
          danger
          onClose={() => setConfirmDelete(false)}
          onConfirm={() => {
            setConfirmDelete(false);
            deleted.current = book;
            void mutate(deleteBook(book.id));
            // In its place: Back is not to lead to a book that is gone.
            router.replace("/");
          }}
        />
      ) : null}
    </DeskPage>
  );
}
