"use client";

// The note that is pinned to the wall above the bookcase (tools/render/reference/PAGES.md, section 6): the greeting
// and the book to go on with, or what is shown instead of all books, by its name and number.

import Link from "next/link";
import { useLayoutEffect, useRef } from "react";
import type { CSSProperties, ReactNode } from "react";
import { languageOf } from "@/lib/cuttings";
import type { Book } from "@/lib/model";
import { progressOf } from "@/lib/rules";
import { bookColor, coverAddressOf } from "@/lib/shelf";
import { BookCover } from "./BookCover";
import { Icon } from "./icons";
import { useI18n } from "./i18n";
import { Hand, Print, SmallHeading, Typed } from "./paper/light";
import { PageBar } from "./paper/marks";
import { Slip } from "./paper/papers";
import { IconButton } from "./ui";

/** A white note, held by a tack and a little askew. */
export function WallNote({ children, className, testId }: { children: ReactNode; className?: string; testId?: string }) {
  return (
    <Slip as="div" tack tilt={-0.8} inside="15px 18px 17px 20px" className={className ? `wall-note ${className}` : "wall-note"} testId={testId}>
      {children}
    </Slip>
  );
}

/** The sizes a greeting is written in: as large as it may be to stay on one line. Only what does not fit in the smallest goes on on a second one. */
const [LARGEST, SMALLEST] = [31, 25];

function Greeting({ children }: { children: string }) {
  const line = useRef<HTMLHeadingElement>(null);
  useLayoutEffect(() => {
    const words = line.current;
    if (!words) return;
    const fit = () => {
      words.style.setProperty("--size", String(LARGEST));
      words.style.whiteSpace = "nowrap";
      const size = Math.min(LARGEST, Math.floor((LARGEST * words.clientWidth * 2) / words.scrollWidth) / 2);
      words.style.whiteSpace = "";
      words.style.setProperty("--size", String(Math.max(SMALLEST, size)));
    };
    fit();
    // Again in a note of another width, and once the typeface is there.
    const watch = new ResizeObserver(fit);
    if (words.parentElement) watch.observe(words.parentElement);
    document.fonts.addEventListener("loadingdone", fit);
    return () => {
      watch.disconnect();
      document.fonts.removeEventListener("loadingdone", fit);
    };
  }, [children]);
  return (
    <h2 ref={line} className="by-hand" style={{ "--size": LARGEST } as CSSProperties}>
      {children}
    </h2>
  );
}

/** The greeting by hand, how many books there are, and below a line the book that was last read in, to pick up where one left off. [asleep]: it leads nowhere now. */
export function GreetingNote({ greeting, books, current, away, asleep }: { greeting: string; books: number; current?: Book; away: string | null; asleep: boolean }) {
  const { t, plural, lang } = useI18n();
  const progress = current ? progressOf(current) : null;
  return (
    <WallNote testId="greeting">
      <Greeting>{greeting}</Greeting>
      <Typed as="p" size={12.5} ink="soft">
        {plural("greeting_books", books)}
      </Typed>
      {current ? (
        <Link href={`/book?id=${current.id}`} className={away ? "note-book away" : "note-book"} aria-disabled={asleep || undefined} onClick={(event) => asleep && event.preventDefault()} data-testid="continue-reading" data-away={away ?? undefined}>
          <BookCover title={current.title} authors="" url={coverAddressOf(current)} width={52} />
          <span className="note-book-words">
            <SmallHeading as="span" size={10.5} ink="red">
              {t("continue_reading")}
            </SmallHeading>
            <Print as="span" size={22} weight={600} className="note-book-title" lang={languageOf(current.language, lang)}>
              {current.title}
            </Print>
            {away ? (
              <span className="away-words" data-testid="away-words">
                {away}
              </span>
            ) : null}
            {progress !== null ? (
              <PageBar value={progress} cover={bookColor(current.title)} label={t("book_section_progress")}>
                {current.pageCount > 0 ? t("continue_page", current.currentPage, current.pageCount) : undefined}
              </PageBar>
            ) : null}
          </span>
        </Link>
      ) : null}
    </WallNote>
  );
}

/**
 * What is shown when it is not everything: the [name] of a list, typed for one that is always there and by hand for one
 * of the reader's [own], the [words] that were searched for, and how many books that are. The cross shows all of them again.
 */
export function FoundNote({ name, own, words, found, onAll }: { name: string | null; own: boolean; words: string; found: number; onAll: () => void }) {
  const { t, plural } = useI18n();
  return (
    <WallNote className="wall-note-found" testId="shelf-found">
      <div>
        {name === null ? null : own ? (
          <Hand as="h2" size={29}>
            {name}
          </Hand>
        ) : (
          <Typed as="h2" size={19} weight={700}>
            {name}
          </Typed>
        )}
        {words === "" ? null : (
          <Hand as={name === null ? "h2" : "p"} size={name === null ? 29 : 23} className="note-words">
            <Icon name="search" size={19} />
            {words}
          </Hand>
        )}
        {found === 0 ? (
          <Print size={15} ink="soft" data-testid="nothing-matches">
            {t("library_nothing_matches")}
          </Print>
        ) : (
          <Typed as="p" size={12.5} ink="soft" data-testid="book-count">
            {plural("book_count", found)}
          </Typed>
        )}
      </div>
      <IconButton icon="close" size={24} label={t("library_show_all")} onClick={onAll} data-testid="show-all" />
    </WallNote>
  );
}
