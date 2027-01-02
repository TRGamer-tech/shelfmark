"use client";

// Every quote of the library, cut out of the pages of its book (ui/quotes/QuotesScreen.kt in the app).

import { useRouter } from "next/navigation";
import { memo, useDeferredValue, useMemo, useState } from "react";
import type { CSSProperties } from "react";
import { QuoteDialog } from "@/components/BookDialogs";
import { useI18n } from "@/components/i18n";
import { useLibrary } from "@/components/library";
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

/** A quote as a piece of the page it stood on: marked with a highlighter, with the reader's note in pencil and a flag at its edge. There can be a thousand of them, so each is drawn again only when it is another one. */
const Cutting = memo(function Cutting({ quote, book, onEdit, onDelete, notify }: { quote: Quote; book: Book | undefined; onEdit: (quote: Quote) => void; onDelete: (quote: Quote) => void; notify: (text: string) => void }) {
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
    <div className="cutting-place">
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
    </div>
  );
});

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
  const quotes = useMemo(() => {
    const words = asked
      .toLowerCase()
      .split(" ")
      .filter((w) => w.trim() !== "");
    return vault.quotes
      .slice()
      .sort((a, b) => b.createdAt - a.createdAt || b.id - a.id)
      .filter((quote) => {
        const book = byId.get(quote.bookId);
        const hay = `${quote.text} ${quote.note} ${book?.title ?? ""} ${book?.authors ?? ""}`.toLowerCase();
        return words.every((word) => hay.includes(word));
      });
  }, [vault.quotes, byId, asked]);
  const laid = useMemo(() => inColumns(quotes, columns, cuttingHeight), [quotes, columns]);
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
            {plural("quote_count", quotes.length)}
          </Typed>
          <IconButton icon="close" size={20} label={t("action_clear")} onClick={() => setQuery("")} data-testid="quotes-search-clear" />
        </Slip>
      ) : null}
      {vault.quotes.length === 0 || quotes.length === 0 ? (
        <Slip className="quotes-none">
          <Print>{vault.quotes.length > 0 ? t("search_nothing") : t(noBooks ? "quote_no_books" : "quote_empty")}</Print>
        </Slip>
      ) : null}

      <div className="cuttings">
        {laid.map((column, i) => (
          <div key={i} className="cuttings-column">
            {column.map((quote) => (
              <Cutting key={quote.id} quote={quote} book={byId.get(quote.bookId)} onEdit={setEditing} onDelete={setDeleting} notify={notify} />
            ))}
          </div>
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
