"use client";

// Every quote of the library, cut out of the pages of its book (ui/quotes/QuotesScreen.kt in the app).

import { useRouter } from "next/navigation";
import { memo, useDeferredValue, useLayoutEffect, useMemo, useRef, useState } from "react";
import type { CSSProperties } from "react";
import { QuoteDialog } from "@/components/BookDialogs";
import { useI18n } from "@/components/i18n";
import { useLibrary } from "@/components/library";
import { NearbyArea, useNearLine } from "@/components/nearby";
import { useColumns } from "@/components/paper/columns";
import { CardLine, CardLines, CardSearch, DeskPage, IndexCard, useIndexCard } from "@/components/paper/frame";
import { Fitted, Hand, Pencil, Print, Typed } from "@/components/paper/light";
import { Marked } from "@/components/paper/marks";
import { Slip } from "@/components/paper/papers";
import { MarkerButton } from "@/components/paper/press";
import { PaperConfirm, PaperMenu } from "@/components/paper/slips";
import { handOn } from "@/components/sharing";
import { IconButton } from "@/components/ui";
import { cuttingHeight, cuttingOf, inColumns, languageOf, linesAround, outerSide } from "@/lib/cuttings";
import { sortBooks } from "@/lib/libraryLogic";
import type { Book, Quote } from "@/lib/model";
import { deleteQuote } from "@/lib/mutations";
import { highlighterOf, tiltOf } from "@/lib/paper";

interface CuttingProps {
  quote: Quote;
  book: Book | undefined;
  onEdit: (quote: Quote) => void;
  onDelete: (quote: Quote) => void;
  notify: (text: string) => void;
}

/** A quote as a piece of the page it stood on: marked with a highlighter, with the reader's note in pencil and a flag at its edge. There can be a thousand of them, so each is drawn again only when it is another one. */
const Cutting = memo(function Cutting({ quote, book, onEdit, onDelete, notify }: CuttingProps) {
  const { t, lang } = useI18n();
  const router = useRouter();
  const { left, right, flag } = cuttingOf(quote.id);
  const pen = highlighterOf(quote.id);
  const { above, below } = linesAround(lang);
  const source = [book?.title, book?.authors].filter((part) => part !== undefined && part.trim() !== "");

  const share = async () => {
    const from = [book?.authors, book?.title].filter((part) => part !== undefined && part.trim() !== "").join(", ");
    if ((await handOn(`„${quote.text}“\n${from}`.trim())) === "copied") notify(t("web_quote_copied"));
  };

  return (
    <Slip
      as="article"
      kind="book"
      cut={quote.id}
      tilt={tiltOf(quote.id)}
      className="cutting"
      style={{ marginLeft: left, marginRight: right }}
      testId="quote-card"
      over={
        <>
          <span className="cutting-flag" style={{ "--at": `${flag}px`, "--flag": pen.flag } as CSSProperties} aria-hidden="true" />
          <PaperMenu
            className="cutting-menu"
            size={20}
            label={`${t("action_more")}: ${quote.text.slice(0, 40)}`}
            testId="quote-menu"
            items={[
              { label: t("action_edit"), icon: "edit", onPick: () => onEdit(quote), testId: "quote-edit" },
              ...(book ? [{ label: t("loan_open_book"), icon: "book" as const, onPick: () => router.push(`/book?id=${book.id}`), testId: "quote-open-book" }] : []),
              { label: t("action_share"), icon: "share", onPick: () => void share(), testId: "quote-share" },
              { label: t("action_delete"), icon: "delete", onPick: () => onDelete(quote), testId: "quote-remove" },
            ]}
          />
        </>
      }
    >
      <Print as="div" className="scrap scrap-above" aria-hidden="true">
        <span>{above}</span>
      </Print>
      <button type="button" className="cutting-open" onClick={() => onEdit(quote)}>
        <span className="sr-only">{`${t("quote_edit")}: `}</span>
        <span className="running-head" data-side={quote.page > 0 ? outerSide(quote.page) : undefined}>
          {quote.page > 0 ? <span className="running-head-page">{quote.page}</span> : null}
          <Fitted className="running-head-book">{source.join(" · ")}</Fitted>
        </span>
        <Marked id={quote.id} colour={pen.marker} lang={languageOf(book?.language ?? "", lang)}>
          {quote.text}
        </Marked>
        <span className="cutting-foot">{quote.note.trim() !== "" ? <Pencil>{quote.note}</Pencil> : null}</span>
      </button>
      <Print as="div" className="scrap scrap-below" aria-hidden="true">
        <span>{below}</span>
      </Print>
    </Slip>
  );
});

/** From so many quotes on only those near the screen are drawn (components/nearby.tsx). */
const LONG = 60;
/** So many of each column are drawn before it is known where the screen is. */
const FIRST = 8;

/** How high the quotes were when they were drawn last. So a page one comes back to is as long as it was, and Back finds the place that was left. */
class Heights {
  private wide = 0;
  private high = new WeakMap<Quote, number>();
  private readonly quotes = new WeakMap<Element, Quote>();
  private observer: ResizeObserver | null = null;

  /** What was never drawn is about as high as its text makes it. */
  of(quote: Quote): number {
    return this.high.get(quote) ?? cuttingHeight(quote);
  }

  watch(place: Element, quote: Quote): () => void {
    this.quotes.set(place, quote);
    this.observer ??= new ResizeObserver((all) => {
      // A place has neither an edge nor a margin inside, so what is in it is as large as the place itself.
      for (const { target, contentRect } of all) {
        const seen = this.quotes.get(target);
        if (!seen || contentRect.height === 0) continue;
        // In a column of another width all of them are of another height.
        if (Math.abs(contentRect.width - this.wide) > 0.5) [this.wide, this.high] = [contentRect.width, new WeakMap()];
        this.high.set(seen, contentRect.height);
      }
    });
    this.observer.observe(place);
    return () => {
      this.quotes.delete(place);
      this.observer?.unobserve(place);
    };
  }
}
const heights = new Heights();

/** The place of a quote, which is number [at] in its column. Far from the screen it is as high as the quote and nothing else. A quote that has the keyboard stays, however far one looks around. */
const Place = memo(function Place({ at, ...cutting }: CuttingProps & { at: number }) {
  const { quote } = cutting;
  const near = useNearLine(at);
  const [held, setHeld] = useState(false);
  const place = useRef<HTMLDivElement>(null);
  const drawn = near || held;
  useLayoutEffect(() => (drawn && place.current ? heights.watch(place.current, quote) : undefined), [drawn, quote]);
  return (
    <div ref={place} className="cutting-place" style={drawn ? undefined : { height: heights.of(quote) }} onFocus={() => setHeld(true)} onBlur={(event) => setHeld(event.currentTarget.contains(event.relatedTarget))}>
      {drawn ? <Cutting {...cutting} /> : null}
    </div>
  );
});

function Column({ quotes, long, books, ...rest }: { quotes: Quote[]; long: boolean; books: ReadonlyMap<number, Book> } & Omit<CuttingProps, "quote" | "book">) {
  const whole = useRef<HTMLDivElement>(null);
  return (
    <NearbyArea whole={whole} long={long} list first={FIRST} of={quotes}>
      <div ref={whole} className="cuttings-column">
        {quotes.map((quote, at) => (
          <Place key={quote.id} at={at} quote={quote} book={books.get(quote.bookId)} {...rest} />
        ))}
      </div>
    </NearbyArea>
  );
}

export default function QuotesPage() {
  const { t, plural } = useI18n();
  const { vault, mutate, notify } = useLibrary();
  const { push } = useIndexCard();
  const columns = useColumns(1100);
  const [editing, setEditing] = useState<Quote | "new" | null>(null);
  const [deleting, setDeleting] = useState<Quote | null>(null);
  const [query, setQuery] = useState("");
  // The line to search in answers at once, and the quotes follow as soon as they can.
  const asked = useDeferredValue(query);
  const byId = useMemo(() => new Map(vault.books.map((b) => [b.id, b])), [vault.books]);
  const all = useMemo(() => vault.quotes.slice().sort((a, b) => b.createdAt - a.createdAt || b.id - a.id), [vault.quotes]);
  const laid = useMemo(() => inColumns(all, columns, cuttingHeight), [all, columns]);
  const words = useMemo(
    () =>
      asked
        .toLowerCase()
        .split(" ")
        .filter((w) => w.trim() !== ""),
    [asked],
  );
  const searching = words.length > 0;
  /** What every quote is found by, put together once and not for every letter. */
  const said = useMemo(() => {
    const hay = (quote: Quote, book = byId.get(quote.bookId)) => `${quote.text} ${quote.note} ${book?.title ?? ""} ${book?.authors ?? ""}`.toLowerCase();
    return searching ? new Map(all.map((quote) => [quote, hay(quote)])) : null;
  }, [searching, all, byId]);
  // What is not looked for is taken away. The others stay in their columns: nothing jumps about while one types.
  const shown = useMemo(() => (said ? laid.map((column) => column.filter((quote) => words.every((word) => said.get(quote)?.includes(word)))) : laid), [laid, said, words]);
  const found = shown.reduce((sum, column) => sum + column.length, 0);
  const noBooks = vault.books.length === 0;

  return (
    <DeskPage
      title={t("tab_quotes")}
      className="quotes-page"
      testId="quotes-page"
      action={
        <MarkerButton onClick={() => setEditing("new")} disabled={noBooks} title={noBooks ? t("quote_no_books") : undefined} data-testid="add-quote">
          {t("quote_add")}
        </MarkerButton>
      }
    >
      <IndexCard>
        <CardSearch
          label={t("quote_search_hint")}
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          onClear={() => setQuery("")}
          onKeyDown={(event) => {
            if (event.key === "Enter") push();
          }}
          testId="quote-search"
        />
        <CardLines>
          <CardLine icon="add" disabled={noBooks} onClick={() => push(() => setEditing("new"))}>
            {t("quote_add")}
          </CardLine>
          <CardLine icon="settings" href="/settings">
            {t("settings_title")}
          </CardLine>
        </CardLines>
      </IndexCard>

      {asked.trim() !== "" ? (
        <Slip as="div" tack className="searched" testId="quotes-searched">
          <Hand size={23}>{asked.trim()}</Hand>
          <Typed size={12.5} ink="soft" role="status">
            {plural("quote_count", found)}
          </Typed>
          <IconButton icon="close" size={20} label={t("action_clear")} onClick={() => setQuery("")} data-testid="quotes-search-clear" />
        </Slip>
      ) : null}
      {found === 0 ? (
        <Slip className="quotes-none">
          <Print>{vault.quotes.length > 0 ? t("search_nothing") : t(noBooks ? "quote_no_books" : "quote_empty")}</Print>
        </Slip>
      ) : null}

      {/* Not all of them are drawn, so whoever hears the page is told how many there are. */}
      {found > 0 && asked.trim() === "" ? <p className="sr-only">{plural("quote_count", found)}</p> : null}
      <div className="cuttings">
        {shown.map((column, i) => (
          <Column key={i} quotes={column} long={all.length > LONG} books={byId} onEdit={setEditing} onDelete={setDeleting} notify={notify} />
        ))}
      </div>

      {editing ? <QuoteDialog quote={editing === "new" ? null : editing} books={sortBooks(vault.books, "TITLE")} onClose={() => setEditing(null)} /> : null}
      {deleting ? (
        <PaperConfirm
          title={t("web_delete_quote_title")}
          text={t("delete_no_undo")}
          confirm={t("action_delete")}
          danger
          onClose={() => setDeleting(null)}
          onConfirm={() => {
            void mutate(deleteQuote(deleting.id));
            setDeleting(null);
          }}
        />
      ) : null}
    </DeskPage>
  );
}
