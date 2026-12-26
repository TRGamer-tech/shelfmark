"use client";

// Books in a diary: their covers are stuck in, and corners of dark paper hold them.

import Link from "next/link";
import { useState } from "react";
import type { Book } from "@/lib/model";
import { coverAddressOf } from "@/lib/shelf";
import { BookCover } from "../BookCover";
import { useI18n } from "../i18n";
import { Word } from "./press";

/** How wide a cover in it is (app/paper-furniture.css). */
const WIDE = 84;
/** So many are there at first: a year can have more of them than anybody wants to scroll past. */
const FIRST = 12;

export function Album({ books }: { books: Book[] }) {
  const { t } = useI18n();
  const [all, setAll] = useState(false);
  const shown = all ? books : books.slice(0, FIRST);
  return (
    <>
      <ul className="album">
        {shown.map((book) => (
          <li key={book.id}>
            <Link href={`/book?id=${book.id}`} aria-label={book.title} title={book.title} data-testid="album-book">
              <BookCover title={book.title} authors={book.authors} url={coverAddressOf(book)} width={WIDE} />
            </Link>
          </li>
        ))}
      </ul>
      {shown.length < books.length ? (
        <Word onClick={() => setAll(true)} className="album-more" data-testid="album-more">
          {t("action_show_more")}
        </Word>
      ) : null}
    </>
  );
}
