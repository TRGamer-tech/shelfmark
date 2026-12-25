"use client";

import { useEffect, useState } from "react";
import { bookColor, clothGradient, inkOn } from "@/lib/shelf";

interface Props {
  title: string;
  authors: string;
  /** Address of the cover picture, or null for a book without one. */
  url: string | null;
  /** For covers the size of a thumbnail: a drawn cover then shows one letter instead of small print. */
  tiny?: boolean;
  className?: string;
  /** Its place on the board of a compartment: the light of the shelf is painted onto it (Space.tsx). */
  at?: number;
  /** The colour of the ribbon that hangs over it. */
  ribbon?: string | null;
}

/**
 * A book's front. Shows the cover picture when there is one and it loads, otherwise a
 * drawn cloth cover with title and author, so every book looks like a book.
 */
export function BookCover({ title, authors, url, tiny = false, className, at, ribbon }: Props) {
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [url]);
  const ink = inkOn(bookColor(title));
  return (
    <span className={`cover ${className ?? ""}`} style={{ background: clothGradient(title), color: ink }} data-book={at}>
      {tiny ? (
        <span className="cover-letter" aria-hidden="true">
          {title.trim().slice(0, 1).toUpperCase()}
        </span>
      ) : (
        <span className="cover-drawn" aria-hidden="true">
          <span className="cover-title">{title}</span>
          <span className="cover-rule" />
          {authors.trim() !== "" ? <span className="cover-author">{authors}</span> : null}
        </span>
      )}
      {url && !failed ? <img src={url} alt="" loading="lazy" referrerPolicy="no-referrer" onError={() => setFailed(true)} data-testid="cover-image" /> : null}
      {ribbon ? <span className="ribbon" style={{ background: ribbon }} /> : null}
    </span>
  );
}
