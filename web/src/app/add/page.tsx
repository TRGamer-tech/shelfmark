"use client";

// Adding a book: search with suggestions while typing, by ISBN, or entirely by hand
// (ui/add/SearchScreen.kt and PreviewSheet.kt). Every book that is found can go straight
// onto the shelf or onto the book cart, to be shelved later with the others.

import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { AgeQuestion, useAdultBooks } from "@/components/adults";
import { BookCover } from "@/components/BookCover";
import { ListChoice } from "@/components/BookForm";
import { CartBar, useCart } from "@/components/cart";
import { useI18n } from "@/components/i18n";
import { formatKey } from "@/components/labels";
import { keepHere, keptHere } from "@/components/kept";
import { useLibrary } from "@/components/library";
import { DeskPage } from "@/components/paper/frame";
import { Print, Typed } from "@/components/paper/light";
import { PencilPlus } from "@/components/paper/marks";
import { Slip, TitleSlip } from "@/components/paper/papers";
import { BrassPlate, LeatherButton, RuledField, Word } from "@/components/paper/press";
import { PulledCard } from "@/components/paper/slips";
import { Waiting } from "@/components/paper/Waiting";
import { chosenWhereFound } from "@/lib/cart";
import { countryOf } from "@/lib/catalogue/asked";
import type { RemoteBook } from "@/lib/catalogue/remoteBook";
import { authorLine, fillFrom, remoteBook, toBook } from "@/lib/catalogue/remoteBook";
import { today } from "@/lib/dates";
import { setDraft } from "@/lib/draft";
import { findCovers } from "@/lib/findCovers";
import { newId } from "@/lib/ids";
import * as Isbn from "@/lib/isbn";
import type { Book, ReadingStatus } from "@/lib/model";
import { newBook } from "@/lib/model";
import { addBook, fillCover } from "@/lib/mutations";
import { withDefaultsFor } from "@/lib/rules";
import { indexOf } from "@/lib/sameBook";
import { within } from "@/lib/within";

const MIN_CHARS = 3;
const TYPING_PAUSE_MS = 450;
/** The words of the search, as they are kept with the page (components/kept.ts). */
const WORDS = "add.words";

/** What the last search found, for as long as the site is open: whoever comes back from the form, or from a book, does not search again. */
let found: { words: string; adults: boolean; results: RemoteBook[]; hidden: number; suggestions: boolean } | null = null;

/** Whatever the route sent, as catalogue records. Anything else is left out. */
function recordsOf(items: unknown): RemoteBook[] {
  if (!Array.isArray(items)) return [];
  return items
    .filter((item): item is Record<string, unknown> => typeof item === "object" && item !== null && typeof (item as { title?: unknown }).title === "string")
    .map((item) => {
      const text = (key: string) => (typeof item[key] === "string" ? (item[key] as string) : "");
      return remoteBook({
        title: text("title"),
        subtitle: text("subtitle"),
        authors: Array.isArray(item.authors) ? item.authors.filter((a): a is string => typeof a === "string") : [],
        isbn: text("isbn"),
        publisher: text("publisher"),
        year: text("year"),
        pageCount: typeof item.pageCount === "number" ? item.pageCount : 0,
        description: text("description"),
        coverUrl: /^https?:\/\//.test(text("coverUrl")) ? text("coverUrl") : "",
        language: text("language"),
        format: (["HARDCOVER", "PAPERBACK", "EBOOK", "AUDIOBOOK", "OTHER"].includes(text("format")) ? text("format") : "UNKNOWN") as RemoteBook["format"],
        source: text("source"),
      });
    });
}

const countOf = (value: unknown) => (typeof value === "number" && value > 0 ? value : 0);

/** One book by its ISBN. [hidden] is 1 when there is one that is meant for adults, and they are not wanted. */
async function byIsbn(isbn: string, lang: string, adults: boolean, signal: AbortSignal): Promise<{ book: RemoteBook | null; hidden: number }> {
  const response = await fetch(`/api/books/isbn/${isbn}?lang=${lang}&country=${countryOf(navigator.language)}${adults ? "&adults=1" : ""}`, { signal });
  if (response.status === 404) return { book: null, hidden: 0 };
  if (!response.ok) throw new Error("lookup failed");
  const answer = (await response.json()) as { book?: unknown; hidden?: unknown };
  return { book: recordsOf([answer.book])[0] ?? null, hidden: countOf(answer.hidden) };
}

/** The id of the book in the library that a catalogue record means, if it is there already. */
function existingId(record: RemoteBook, library: Book[]): number | null {
  return indexOf(library).find({ title: record.title, authors: authorLine(record), isbn: record.isbn })?.id ?? null;
}

/**
 * The one button of a search result: a plus in red pencil that puts the book on the cart, and a
 * tick once it is there, which takes it off again. It says which of the two it is, and with the
 * title of the book, for whoever hears the list button by button.
 */
function CartToggle({ record }: { record: RemoteBook }) {
  const { t } = useI18n();
  const { entryOf, toggle } = useCart();
  const on = entryOf({ title: record.title, authors: authorLine(record), isbn: record.isbn }) !== undefined;
  const label = t(on ? "cart_on" : "cart_put");
  return (
    <button type="button" className="hit-cart" aria-pressed={on} aria-label={`${label}: ${record.title}`} title={on ? t("cart_take_off") : label} onClick={() => toggle(toBook(record))} data-testid="cart-toggle">
      <PencilPlus size={30} done={on} />
    </button>
  );
}

function useMetaLine(): (book: RemoteBook) => string {
  const { t } = useI18n();
  // "2014 · 320 p. · Paperback", leaving out what is unknown.
  return (book) =>
    [book.year, book.pageCount > 0 ? t("pages_short", book.pageCount) : "", book.format !== "UNKNOWN" ? t(formatKey(book.format)) : "", book.language.toUpperCase(), book.publisher]
      .filter((part) => part.trim() !== "")
      .join(" · ");
}

export default function AddPage() {
  const { t, plural, lang } = useI18n();
  const { vault, mutate } = useLibrary();
  const { entryOf, put, takeOff } = useCart();
  const [adults, wantAdults] = useAdultBooks();
  const router = useRouter();
  const metaLine = useMetaLine();
  // Where somebody comes back to this page, it goes on with what they searched for.
  const [began] = useState(() => {
    const words = String(keptHere(WORDS) ?? "");
    return { words, found: found !== null && words !== "" && found.words === words && found.adults === adults ? found : null };
  });
  const [query, setQuery] = useState(began.words);
  const [results, setResults] = useState<RemoteBook[]>(began.found?.results ?? []);
  /** How many books for adults the search left out. */
  const [hidden, setHidden] = useState(began.found?.hidden ?? 0);
  /** Asks for the age, because of what was left out or because of one book. */
  const [asking, setAsking] = useState<"hidden" | RemoteBook | null>(null);
  const [loading, setLoading] = useState(false);
  /** True while the list holds quick suggestions for a half-typed query. */
  const [suggestions, setSuggestions] = useState(began.found?.suggestions ?? false);
  const [failed, setFailed] = useState(false);
  /** True once a search has finished, so "nothing found" is only said after really looking. */
  const [searched, setSearched] = useState(began.found !== null);
  const [preview, setPreview] = useState<RemoteBook | null>(null);
  const [status, setStatus] = useState<ReadingStatus>("NONE");
  const [listIds, setListIds] = useState<number[]>([]);
  const running = useRef<AbortController | null>(null);
  const timer = useRef<number | null>(null);
  /** The book whose preview is open, for an answer that comes late. */
  const inHand = useRef<RemoteBook | null>(null);

  const stop = () => {
    if (timer.current !== null) window.clearTimeout(timer.current);
    timer.current = null;
    running.current?.abort();
    running.current = null;
  };
  useEffect(() => {
    // After a reload the words are still there, and what they found is not.
    if (began.words.length >= MIN_CHARS && !began.found) void run(began.words, true, 8);
    return stop;
  }, []);

  const run = async (text: string, partial: boolean, limit: number, withAdults = adults) => {
    stop();
    keepHere(WORDS, text);
    const controller = new AbortController();
    running.current = controller;
    setLoading(true);
    setFailed(false);
    try {
      const isbn = Isbn.to13(text);
      let hits: RemoteBook[];
      let left = 0;
      if (isbn) {
        const answer = await byIsbn(isbn, lang, withAdults, controller.signal);
        hits = answer.book ? [answer.book] : [];
        left = answer.hidden;
      } else {
        const params = new URLSearchParams({ q: text, lang, limit: String(limit), country: countryOf(navigator.language) });
        if (partial) params.set("partial", "1");
        if (withAdults) params.set("adults", "1");
        const response = await fetch(`/api/books/search?${params}`, { signal: controller.signal });
        if (!response.ok) throw new Error("search failed");
        const answer = (await response.json()) as { results?: unknown; hidden?: unknown };
        hits = recordsOf(answer.results);
        left = countOf(answer.hidden);
      }
      if (controller.signal.aborted) return;
      found = { words: text, adults: withAdults, results: hits, hidden: left, suggestions: partial && !isbn };
      setResults(hits);
      setHidden(left);
      setSuggestions(found.suggestions);
      setSearched(true);
      setLoading(false);
    } catch {
      // A search that was overtaken by the next keystroke is not a failure.
      if (controller.signal.aborted) return;
      setLoading(false);
      setFailed(true);
      setSearched(true);
    }
  };

  /** Called on every keystroke: after a short pause the catalogues are asked for suggestions. */
  const onQueryChange = (text: string) => {
    setQuery(text);
    setFailed(false);
    stop();
    if (text.trim().length < MIN_CHARS) {
      keepHere(WORDS, "");
      setResults([]);
      setHidden(0);
      setLoading(false);
      setSearched(false);
      return;
    }
    timer.current = window.setTimeout(() => void run(text.trim(), true, 8), TYPING_PAUSE_MS);
  };

  /** The full search, when the reader asks for it. */
  const submit = (event?: FormEvent) => {
    event?.preventDefault();
    if (query.trim() === "") return;
    void run(query.trim(), false, 30);
  };

  const show = (book: RemoteBook | null) => {
    inHand.current = book;
    setPreview(book);
  };

  /** Opens the preview and quietly fetches the blurb and binding the result list did not carry. */
  const open = (book: RemoteBook, withAdults = adults) => {
    show(book);
    setStatus("NONE");
    setListIds([]);
    if (book.isbn.trim() === "" || book.description.trim() !== "") return;
    byIsbn(book.isbn, lang, withAdults, within(8000))
      .then(({ book: detail, hidden: left }) => {
        // Closed in the meantime, or another book is open.
        if (inHand.current !== book) return;
        if (left > 0) {
          // The other catalogues know more than the search did: it is a book for adults.
          show(null);
          setResults((all) => all.filter((each) => each !== book));
          setHidden((count) => count + 1);
          setAsking(book);
        } else if (detail) {
          // The title and authors the reader picked stay, only the gaps are filled.
          show(fillFrom(book, { ...detail, coverUrl: "" }));
        }
      })
      .catch(() => undefined);
  };

  /** Somebody who is 18 sees them from now on: the search is done again, and the book that was asked about is opened. */
  const grownUp = () => {
    const book = asking;
    wantAdults(true);
    setAsking(null);
    if (query.trim().length >= MIN_CHARS) void run(query.trim(), suggestions, suggestions ? 8 : 30, true);
    if (book !== null && book !== "hidden") open(book, true);
  };

  const add = (record: RemoteBook) => {
    const now = Date.now();
    const id = newId(now);
    const book = withDefaultsFor({ ...toBook(record), id }, status, today());
    void mutate(addBook(book, listIds, now));
    if (book.coverUrl.trim() === "") {
      void findCovers(book.title, book.authors, book.isbn, lang, adults).then((found) => {
        if (found[0]) void mutate(fillCover(id, found[0]));
      });
    }
    show(null);
    router.push(`/book?id=${id}`);
  };

  // What was chosen in the preview is the book's own on the cart. Left alone, it goes with the rest.
  const toCart = (record: RemoteBook) => {
    put(toBook(record), chosenWhereFound(status, listIds));
    show(null);
  };

  const manual = (book: Book, status: ReadingStatus = "NONE", listIds: readonly number[] = []) => {
    setDraft({ book, status, listIds });
    router.push("/add/manual");
  };

  const previewExisting = preview ? existingId(preview, vault.books) : null;
  const previewCarted = preview ? entryOf({ title: preview.title, authors: authorLine(preview), isbn: preview.isbn }) : undefined;

  return (
    <DeskPage title={t("add_book")} titled back="/" width={1230} className="add-page" testId="add-page" action={<CartBar />}>
      <TitleSlip title={t("add_book")}>
        <form className="line-and-word" onSubmit={submit} role="search">
          {/* While the catalogues are asked the line is drawn again and again. */}
          <RuledField
            className={loading ? "ruled-busy" : undefined}
            label={t("add_search_hint")}
            type="search"
            value={query}
            onChange={(event) => onQueryChange(event.target.value)}
            placeholder={t("search_hint")}
            autoFocus={began.words === ""}
            autoComplete="off"
            data-testid="search-field"
          />
          <Word type="submit" disabled={query.trim() === ""} data-testid="search-submit">
            {t("web_add_search")}
          </Word>
        </form>
        <span className="sr-only" role="status">
          {/* How much was found, in a word. The list itself would be read out from end to end, over what is being typed. */}
          {loading ? t("search_running") : !searched || failed ? "" : results.length > 0 ? plural(suggestions ? "web_hits_suggested" : "web_hits", results.length) : hidden > 0 ? plural("adult_hidden", hidden) : t("search_nothing")}
        </span>
        <div className="add-words">
          {failed ? (
            <p className="problem" role="alert" data-testid="search-failed">
              {t("search_failed")}
            </p>
          ) : searched && results.length === 0 && hidden === 0 && !loading ? (
            <Print data-testid="search-nothing">{t("search_nothing")}</Print>
          ) : results.length === 0 && hidden === 0 && !loading ? (
            <Print ink="soft">{t("search_intro")}</Print>
          ) : null}
          {/* Books for adults are never left out without a word. */}
          {hidden > 0 && !failed ? (
            <span className="add-hidden">
              <Print as="span" ink="soft" data-testid="adults-hidden">
                {plural("adult_hidden", hidden)}
              </Print>
              <Word onClick={() => setAsking("hidden")} data-testid="adults-show">
                {t("library_show")}
              </Word>
            </span>
          ) : null}
          {/* Old editions without a catalogue entry can always be typed in. */}
          <Word icon="edit" onClick={() => manual(newBook({ title: Isbn.to13(query) === null ? query.trim() : "", isbn: Isbn.to13(query) ?? "" }))} data-testid="manual-entry">
            {t("search_manual")}
          </Word>
        </div>
      </TitleSlip>

      <div className="hits" data-testid="search-results">
        {results.length > 0 ? (
          <div className="on-wood">
            <h2 data-testid="results-heading">{t(suggestions ? "search_suggestions" : "search_results")}</h2>
            {suggestions ? (
              <BrassPlate onClick={() => submit()} data-testid="show-all">
                {t("search_show_all")}
              </BrassPlate>
            ) : null}
          </div>
        ) : loading ? (
          <Waiting className="on-wood-waiting" />
        ) : null}
        {results.map((book, index) => (
          <Slip key={`${index}-${book.title}-${book.isbn}`} as="div" kind="card" read inside="8px 6px 8px 12px" className="hit" testId="result-row">
            <button type="button" className="hit-book" onClick={() => open(book)} data-testid="search-result">
              {/* Result lists load the medium sized cover, the large one is kept for the library. */}
              <BookCover title={book.title} authors={authorLine(book)} url={book.coverUrl !== "" ? book.coverUrl.replace("-L.jpg", "-M.jpg") : null} width={44} />
              <span className="hit-words">
                <span className="hit-title">{book.title}</span>
                {book.authors.length > 0 ? <span className="hit-authors">{authorLine(book)}</span> : null}
                {metaLine(book) !== "" ? <span className="hit-meta">{metaLine(book)}</span> : null}
                {existingId(book, vault.books) !== null ? (
                  <span className="hit-here" data-testid="already-owned">
                    {t("add_already_in_library")}
                  </span>
                ) : null}
              </span>
            </button>
            <CartToggle record={book} />
          </Slip>
        ))}
      </div>

      {preview ? (
        <PulledCard title={t(previewExisting !== null ? "add_already_in_library" : "add_book")} onClose={() => show(null)} testId="preview">
          <div className="book-in-hand">
            <BookCover title={preview.title} authors={authorLine(preview)} url={preview.coverUrl !== "" ? preview.coverUrl : null} />
            <div>
              <Print as="h3" size={21} weight={600} data-testid="preview-title">
                {preview.title}
              </Print>
              {preview.subtitle.trim() !== "" ? <Print ink="soft">{preview.subtitle}</Print> : null}
              {preview.authors.length > 0 ? <Print italic>{authorLine(preview)}</Print> : null}
              <Typed as="p" size={12.5} ink="soft">
                {metaLine(preview)}
              </Typed>
              {preview.isbn.trim() !== "" ? (
                <Typed as="p" size={12.5} ink="soft">
                  ISBN {preview.isbn}
                </Typed>
              ) : null}
            </div>
          </div>
          {preview.description.trim() !== "" ? <p className="blurb blurb-clamped">{preview.description}</p> : null}
          {previewExisting === null ? <ListChoice card status={status} onStatus={setStatus} listIds={listIds} onLists={setListIds} /> : null}
          <div className="deeds">
            {previewExisting !== null ? (
              <LeatherButton onClick={() => router.push(`/book?id=${previewExisting}`)} data-testid="open-existing">
                {t("add_open_existing")}
              </LeatherButton>
            ) : (
              <>
                <Word onClick={() => manual(toBook(preview), status, listIds)} data-testid="edit-first">
                  {t("add_edit_first")}
                </Word>
                {previewCarted ? (
                  <Word
                    icon="check"
                    onClick={() => {
                      takeOff(previewCarted.key);
                      show(null);
                    }}
                    data-testid="preview-cart"
                  >
                    {t("cart_take_off")}
                  </Word>
                ) : (
                  <Word icon="cart" onClick={() => toCart(preview)} data-testid="preview-cart">
                    {t("cart_put")}
                  </Word>
                )}
                <LeatherButton onClick={() => add(preview)} data-testid="confirm-add">
                  {t("add_confirm")}
                </LeatherButton>
              </>
            )}
          </div>
        </PulledCard>
      ) : null}
      {asking !== null ? <AgeQuestion found={asking !== "hidden"} onYes={grownUp} onClose={() => setAsking(null)} /> : null}
    </DeskPage>
  );
}
