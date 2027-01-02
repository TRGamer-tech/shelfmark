"use client";

// The form for typing in a book by hand or correcting one (ui/edit/EditScreen.kt).

import { useEffect, useId, useRef, useState } from "react";
import type { FormEvent } from "react";
import { chosenWhereFound } from "@/lib/cart";
import type { Chosen } from "@/lib/draft";
import type { RemoteBook } from "@/lib/catalogue/remoteBook";
import { today } from "@/lib/dates";
import { findCovers } from "@/lib/findCovers";
import { newId } from "@/lib/ids";
import * as Isbn from "@/lib/isbn";
import type { Book, BookFormat, ReadingStatus } from "@/lib/model";
import type { BookFields } from "@/lib/mutations";
import { addBook, fillCover, saveForm, withCover } from "@/lib/mutations";
import { prepareCover } from "@/lib/picture";
import { isAudio, withDefaultsFor } from "@/lib/rules";
import { coverAddressOf } from "@/lib/shelf";
import { ownCoverFile, removeCover, uploadCover } from "@/lib/supabase/covers";
import { useAdultBooks } from "./adults";
import { useAuth } from "./auth";
import { BookCover } from "./BookCover";
import { useCart } from "./cart";
import { useI18n } from "./i18n";
import { formatKey, statusKey } from "./labels";
import { useLibrary } from "./library";
import { DeskPage } from "./paper/frame";
import { Print, SmallHeading } from "./paper/light";
import { Slip, TitleSlip } from "./paper/papers";
import { Choice, Choices, LeatherButton, RuledArea, RuledField, TickWord, Word } from "./paper/press";
import { PaperDialog } from "./paper/slips";
import { Waiting } from "./paper/Waiting";
import { digits } from "./ui";
import { useUnsaved } from "./unsaved";

const FORMATS: BookFormat[] = ["HARDCOVER", "PAPERBACK", "EBOOK", "AUDIOBOOK", "OTHER"];
export const ADD_STATUSES: ReadingStatus[] = ["NONE", "WISHLIST", "READING", "READ", "ABANDONED"];

/** The five built-in lists as words to choose from, and the reader's own lists below them. On a [card] its headings are those of a card. */
export function ListChoice({ status, onStatus, listIds, onLists, card = false }: { status: ReadingStatus; onStatus: (status: ReadingStatus) => void; listIds: number[]; onLists: (ids: number[]) => void; card?: boolean }) {
  const { t } = useI18n();
  const { vault } = useLibrary();
  const id = useId();
  return (
    <div className="choice-stack">
      <SmallHeading card={card} as="h3" id={`${id}-status`}>
        {t("edit_add_to")}
      </SmallHeading>
      <Choices aria-labelledby={`${id}-status`}>
        {ADD_STATUSES.map((choice) => (
          <Choice key={choice} selected={status === choice} onClick={() => onStatus(choice)} data-testid={`pick-${choice}`}>
            {t(statusKey(choice))}
          </Choice>
        ))}
      </Choices>
      {vault.shelves.length > 0 ? (
        <>
          <SmallHeading card={card} as="h3" id={`${id}-lists`}>
            {t("web_add_lists")}
          </SmallHeading>
          <div role="group" aria-labelledby={`${id}-lists`} className="tick-words">
            {vault.shelves.map((shelf) => (
              <TickWord key={shelf.id} checked={listIds.includes(shelf.id)} onChange={(on) => onLists(on ? [...listIds, shelf.id] : listIds.filter((each) => each !== shelf.id))} testId={`pick-list-${shelf.id}`}>
                {shelf.name}
              </TickWord>
            ))}
          </div>
        </>
      ) : null}
    </div>
  );
}

function CoverPicker({ title, authors, isbn, onPick, onClose }: { title: string; authors: string; isbn: string; onPick: (url: string) => void; onClose: () => void }) {
  const { t, lang } = useI18n();
  const [adults] = useAdultBooks();
  const [covers, setCovers] = useState<string[] | null>(null);
  useEffect(() => {
    let alive = true;
    void findCovers(title, authors, isbn, lang, adults).then((found) => {
      if (alive) setCovers(found);
    });
    return () => {
      alive = false;
    };
  }, [title, authors, isbn, lang, adults]);
  return (
    <PaperDialog title={t("cover_search")} onClose={onClose} wide testId="cover-picker">
      {covers === null ? (
        <Waiting text={t("cover_search")} />
      ) : covers.length === 0 ? (
        <p data-testid="no-covers">{t("web_cover_none")}</p>
      ) : (
        <>
          <Print ink="soft">{t("cover_pick")}</Print>
          <div className="cover-choices">
            {covers.map((url, index) => (
              <button key={url} type="button" className="cover-choice" onClick={() => onPick(url)} aria-label={`${t("web_cover_title")} ${index + 1}`} data-testid="cover-choice">
                <img src={url} alt="" referrerPolicy="no-referrer" loading="lazy" />
              </button>
            ))}
          </div>
        </>
      )}
    </PaperDialog>
  );
}

/** What a catalogue record becomes in the form. */
export function draftOf(record: RemoteBook, base: Book): Book {
  return {
    ...base,
    title: record.title,
    subtitle: record.subtitle,
    authors: record.authors.join(", "),
    isbn: record.isbn,
    publisher: record.publisher,
    publishedYear: record.year,
    language: record.language,
    pageCount: record.pageCount,
    format: record.format,
    description: record.description,
    coverUrl: record.coverUrl,
  };
}

interface Props {
  initial: Book;
  isNew: boolean;
  /** What was chosen for a new book where it was found. The form goes on with that. */
  chosen?: Chosen;
  backHref: string;
  onSaved: (id: number) => void;
  /** A new book can go onto the book cart instead of the shelf. Called once it is there. */
  onCarted?: () => void;
}

export function BookForm({ initial, isNew, chosen, backHref, onSaved, onCarted }: Props) {
  const { t, plural, lang } = useI18n();
  const { config, client, user } = useAuth();
  const [adults] = useAdultBooks();
  const { mutate, notify } = useLibrary();
  const { count, entryOf, put } = useCart();
  const [book, setBook] = useState<Book>(initial);
  /** The book as the form found it. The library may change under an open form, and [initial] with it. */
  const [opened] = useState<Book>(initial);
  const [seriesPosition, setSeriesPosition] = useState(initial.seriesPosition > 0 ? String(initial.seriesPosition) : "");
  const [status, setStatus] = useState<ReadingStatus>(isNew ? (chosen?.status ?? "NONE") : initial.status);
  const [listIds, setListIds] = useState<number[]>(() => [...(chosen?.listIds ?? [])]);
  const [picking, setPicking] = useState(false);
  const [address, setAddress] = useState("");
  const [uploading, setUploading] = useState(false);
  const [coverProblem, setCoverProblem] = useState<string | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  // What the form holds, and what it began with: whoever leaves it with something else in it is asked.
  const written = JSON.stringify([book, seriesPosition, status, listIds]);
  const [began] = useState(written);
  const { leave, question } = useUnsaved(written !== began, backHref);
  // The form stays until the next page is there, which takes a while on a slow connection. What it holds is saved once.
  const [done, setDone] = useState(false);
  const finished = useRef(false);
  const finish = () => {
    if (finished.current) return false;
    finished.current = true;
    setDone(true);
    return true;
  };

  const set = (patch: Partial<Book>) => setBook((current) => ({ ...current, ...patch }));
  // Every way of giving the book another cover goes through here, so none forgets the photo on the phone.
  // That it happened is remembered apart from the fields: the library may change under an open form.
  const [coverTouched, setCoverTouched] = useState(false);
  // A picture uploaded in this form that no saved book shows yet. Should the reader pick
  // another cover after all, or leave without saving, nothing would ever show it, and it
  // is taken off the server again. Once a book is saved with it, it goes with that book
  // (components/library.tsx removes it when the book goes or gets another cover).
  const unsaved = useRef<string | null>(null);
  const takeOff = useRef<(file: string) => void>(() => undefined);
  takeOff.current = (file) => {
    if (!user) return;
    void client.auth.getSession().then(
      ({ data }) => {
        if (data.session) void removeCover(config, data.session.access_token, user.id, file);
      },
      () => undefined,
    );
  };
  const setCover = (url: string) => {
    const shown = user ? ownCoverFile(config, user.id, url.trim()) : null;
    if (unsaved.current && unsaved.current !== shown) {
      takeOff.current(unsaved.current);
      unsaved.current = null;
    }
    setBook((current) => withCover(current, url));
    setCoverTouched(true);
  };
  const cover = coverAddressOf(book);
  // Leaving the form without saving.
  const gone = useRef(false);
  useEffect(() => {
    gone.current = false;
    return () => {
      gone.current = true;
      if (unsaved.current) takeOff.current(unsaved.current);
    };
  }, []);

  const upload = async (file: File | undefined) => {
    if (!file || !user) return;
    setCoverProblem(null);
    setUploading(true);
    try {
      const picture = await prepareCover(file);
      const { data } = await client.auth.getSession();
      const token = data.session?.access_token;
      if (!picture || !token) throw new Error("no picture");
      const url = await uploadCover(config, token, user.id, picture);
      const own = ownCoverFile(config, user.id, url);
      // The reader has left the form meanwhile: no book will ever show it.
      if (gone.current && own) return takeOff.current(own);
      // Only the cover changes. Everything else in the form stays.
      setCover(url);
      unsaved.current = own;
    } catch {
      setCoverProblem(t("web_cover_upload_failed"));
    } finally {
      setUploading(false);
      if (fileInput.current) fileInput.current.value = "";
    }
  };

  /** What was typed in, tidied up as it is saved. */
  const fieldsOf = (): BookFields => {
    const position = Number(seriesPosition.replace(",", "."));
    return {
      title: book.title.trim(),
      subtitle: book.subtitle.trim(),
      authors: book.authors.trim(),
      isbn: Isbn.to13(book.isbn) ?? Isbn.clean(book.isbn),
      publisher: book.publisher.trim(),
      publishedYear: book.publishedYear.trim(),
      language: book.language.trim(),
      pageCount: book.pageCount,
      format: book.format,
      description: book.description,
      genres: book.genres.trim(),
      tags: book.tags.trim(),
      series: book.series.trim(),
      seriesPosition: Number.isFinite(position) && position > 0 ? position : 0,
    };
  };

  const save = (event: FormEvent) => {
    event.preventDefault();
    if (book.title.trim() === "" || !finish()) return;
    const fields = fieldsOf();
    const coverUrl = book.coverUrl.trim();
    const now = Date.now();
    // What was uploaded here is saved with the book now, and goes with it from here on.
    unsaved.current = null;
    if (isNew) {
      const id = newId(now);
      const added = withDefaultsFor(withCover({ ...book, ...fields, id }, coverUrl), status, today());
      void mutate(addBook(added, listIds, now));
      // A book that came without a cover gets one looked up in the background.
      if (coverUrl === "") {
        void findCovers(fields.title, fields.authors, fields.isbn, lang, adults).then((found) => {
          if (found[0]) void mutate(fillCover(id, found[0]));
        });
      }
      leave(() => onSaved(id));
    } else {
      // The picture the book showed before, if this account uploaded it, is taken off the
      // server once the save went through and no other book shows it (components/library.tsx).
      void mutate(saveForm(initial, fields, coverTouched ? coverUrl : null, now, opened));
      leave(() => onSaved(book.id));
    }
  };

  // The same book on the cart already, by ISBN or by title and first author.
  const carted = isNew ? entryOf({ title: book.title.trim(), authors: book.authors.trim(), isbn: Isbn.to13(book.isbn) ?? Isbn.clean(book.isbn) }) : undefined;
  const toCart = () => {
    if (book.title.trim() === "" || carted || !finish()) return;
    // A picture uploaded here goes with the book onto the cart. The cart takes it off the
    // server again if the book leaves the cart without being shelved (components/cart.tsx).
    unsaved.current = null;
    // The list chosen here is the book's own on the cart. Left alone, it goes with the rest.
    put(withCover({ ...book, ...fieldsOf() }, book.coverUrl.trim()), chosenWhereFound(status, listIds));
    // The form closes, so it is said where the book went, as the app says it.
    notify(t("cart_put_done", book.title.trim()));
    leave(() => onCarted?.());
  };

  const nameless = book.title.trim() === "";
  // What else can be done, at the end of the form. Saving hangs over all of it, in leather.
  const deeds = (
    <div className="deeds">
      <Word quiet href={backHref}>
        {t("action_cancel")}
      </Word>
      {isNew && onCarted ? (
        <Word icon={carted ? "check" : "cart"} disabled={nameless || uploading || done || carted !== undefined} onClick={toCart} data-testid="manual-cart">
          {t(carted ? "cart_on" : "cart_put")}
        </Word>
      ) : null}
      {isNew && count > 0 ? (
        <Word href="/add/cart" data-testid="cart-open">
          {plural("cart_count", count)}
        </Word>
      ) : null}
    </div>
  );
  return (
    <form onSubmit={save} data-testid="book-form">
      <DeskPage
        title={t(isNew ? "edit_title_new" : "edit_title")}
        titled
        back={backHref}
        actionLast
        action={
          <LeatherButton type="submit" disabled={nameless || uploading || done} data-testid="save-book">
            {t("action_save")}
          </LeatherButton>
        }
      >
        <div className="slips">
          <TitleSlip title={t(isNew ? "edit_title_new" : "edit_title")}>
            <SmallHeading>{t("web_cover_title")}</SmallHeading>
            <div className="book-in-hand">
              <BookCover title={nameless ? t("field_title") : book.title} authors={book.authors} url={cover} />
              <div>
                <Word icon="search" onClick={() => setPicking(true)} disabled={nameless && book.isbn.trim() === ""} data-testid="search-cover">
                  {t("cover_search")}
                </Word>
                <Word icon="upload" onClick={() => fileInput.current?.click()} disabled={uploading} data-testid="upload-cover">
                  {uploading ? t("web_cover_uploading") : t("web_cover_upload")}
                </Word>
                <input ref={fileInput} type="file" accept="image/*" hidden onChange={(event) => void upload(event.target.files?.[0])} data-testid="cover-file" />
                {book.coverUrl.trim() !== "" || book.coverPath.trim() !== "" ? (
                  <Word icon="delete" onClick={() => setCover("")} data-testid="remove-cover">
                    {t("edit_cover_remove")}
                  </Word>
                ) : null}
              </div>
            </div>
            {coverProblem ? (
              <p className="problem" role="alert" data-testid="cover-problem">
                {coverProblem}
              </p>
            ) : null}
            <div className="line-and-word">
              <RuledField label={t("web_cover_address")} type="url" inputMode="url" value={address} onChange={(event) => setAddress(event.target.value)} data-testid="cover-address" />
              <Word
                disabled={!/^https?:\/\/\S+$/i.test(address.trim())}
                onClick={() => {
                  setCover(address);
                  setAddress("");
                }}
                data-testid="cover-address-use"
              >
                {t("web_cover_address_use")}
              </Word>
            </div>
          </TitleSlip>

          <Slip read className="ruled-lines">
            <RuledField label={t("field_title")} value={book.title} onChange={(event) => set({ title: event.target.value })} required autoFocus={isNew} data-testid="field-title" />
            <RuledField label={t("field_subtitle")} value={book.subtitle} onChange={(event) => set({ subtitle: event.target.value })} data-testid="field-subtitle" />
            <RuledField label={t("field_authors")} value={book.authors} onChange={(event) => set({ authors: event.target.value })} hint={t("field_authors_hint")} data-testid="field-authors" />
            <div className="choice-stack">
              <SmallHeading as="h2" id="field-format">
                {t("field_format")}
              </SmallHeading>
              <Choices aria-labelledby="field-format">
                {FORMATS.map((format) => (
                  <Choice key={format} selected={book.format === format} onClick={() => set({ format: book.format === format ? "UNKNOWN" : format })} data-testid={`format-${format}`}>
                    {t(formatKey(format))}
                  </Choice>
                ))}
              </Choices>
            </div>
            <div className="field-row">
              <RuledField
                label={t(isAudio(book) ? "field_minutes" : "field_pages")}
                inputMode="numeric"
                value={book.pageCount > 0 ? String(book.pageCount) : ""}
                onChange={(event) => set({ pageCount: Number(digits(event.target.value, 5)) || 0 })}
                data-testid="field-pages"
              />
              <RuledField label={t("field_year")} inputMode="numeric" value={book.publishedYear} onChange={(event) => set({ publishedYear: event.target.value.slice(0, 10) })} data-testid="field-year" />
            </div>
            <RuledField label={t("field_isbn")} autoCapitalize="characters" value={book.isbn} onChange={(event) => set({ isbn: event.target.value.slice(0, 17) })} data-testid="field-isbn" />
            <RuledField label={t("field_publisher")} value={book.publisher} onChange={(event) => set({ publisher: event.target.value })} data-testid="field-publisher" />
            <RuledField label={t("field_language")} value={book.language} onChange={(event) => set({ language: event.target.value })} data-testid="field-language" />
            <div className="field-row field-row-3">
              <RuledField label={t("field_series")} value={book.series} onChange={(event) => set({ series: event.target.value })} data-testid="field-series" />
              <RuledField label={t("field_series_position")} inputMode="decimal" value={seriesPosition} onChange={(event) => setSeriesPosition(event.target.value.slice(0, 5))} data-testid="field-series-position" />
            </div>
            <RuledField label={t("field_genres")} value={book.genres} onChange={(event) => set({ genres: event.target.value })} hint={t("field_comma_hint")} data-testid="field-genres" />
            <RuledField label={t("field_tags")} value={book.tags} onChange={(event) => set({ tags: event.target.value })} hint={t("field_comma_hint")} data-testid="field-tags" />
            <RuledArea byHand={false} label={t("field_description")} rows={5} value={book.description} onChange={(event) => set({ description: event.target.value })} data-testid="field-description" />
            {isNew ? null : deeds}
          </Slip>

          {isNew ? (
            <Slip as="div" read>
              <ListChoice status={status} onStatus={setStatus} listIds={listIds} onLists={setListIds} />
              {deeds}
            </Slip>
          ) : null}
        </div>
      </DeskPage>

      {picking ? (
        <CoverPicker
          title={book.title.trim()}
          authors={book.authors.trim()}
          isbn={Isbn.to13(book.isbn) ?? ""}
          onClose={() => setPicking(false)}
          onPick={(url) => {
            setPicking(false);
            setCover(url);
          }}
        />
      ) : null}
      {question}
    </form>
  );
}
