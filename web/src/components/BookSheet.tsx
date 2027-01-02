"use client";

// Books as a list: they are written one below the other on one long ruled sheet that is pinned to the wall.

import type { ReactNode, Ref } from "react";
import { bookColor } from "@/lib/shelf";
import { BookCover } from "./BookCover";
import { useI18n } from "./i18n";
import { PageBar, Stars } from "./paper/marks";
import { Slip } from "./paper/papers";

/** The sheet. Its lines are list items with a [BookLine] in each. */
export function BookSheet({ children, testId, lines }: { children: ReactNode; testId?: string; lines?: Ref<HTMLUListElement> }) {
  return (
    <Slip as="div" read tack="two" inside={0} className="book-sheet">
      <ul ref={lines} className="book-list" data-testid={testId}>
        {children}
      </ul>
    </Slip>
  );
}

interface LineProps {
  title: string;
  authors: string;
  cover: string | null;
  /** The list it is on. */
  status: string;
  rating: number;
  /** How far it is read, between 0 and 1, for a book that is being read. */
  progress?: number | null;
  /** The words for a book that is away: who has it. */
  away?: string | null;
  /** What lies on its cover. */
  mark?: ReactNode;
}

/** What is written on a line about a book. The link or whatever it is goes around it (.book-row). */
export function BookLine({ title, authors, cover, status, rating, progress = null, away, mark }: LineProps) {
  const { t } = useI18n();
  return (
    <>
      <span className="book-row-cover">
        <BookCover title={title} authors={authors} url={cover} tiny />
        {mark}
      </span>
      <span className="book-row-text">
        <span className="book-row-title">{title}</span>
        {authors.trim() !== "" ? <span className="book-row-authors">{authors}</span> : null}
        {/* Only the cover is see-through. What is written stays as readable as on any other line. */}
        {away ? (
          <span className="away-words" data-testid="away-words">
            {away}
          </span>
        ) : null}
      </span>
      {/* What the library has to say about it, at the end of the line: the list it is on, and its stars or how far it is read. */}
      <span className="book-row-end">
        <span className="status-word">{status}</span>
        {progress !== null ? <PageBar value={progress} high={13} cover={bookColor(title)} label={t("book_section_progress")} /> : rating > 0 ? <Stars rating={rating} size={14} /> : null}
      </span>
    </>
  );
}
