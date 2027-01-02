"use client";

// Looking up covers for every book that has none, e.g. after a list came in from another
// app (findMissingCovers in the app's AppContainer.kt). It goes on while the reader
// moves to other pages, so it lives above them.

import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import type { ReactNode } from "react";
import { askForLasting, isbnOfCover } from "@/lib/catalogue/lasting";
import { findCovers } from "@/lib/findCovers";
import { booksWithoutCover, fillCovers, moveCovers } from "@/lib/mutations";
import { useAdultBooks } from "./adults";
import { useI18n } from "./i18n";
import { useLibrary } from "./library";

interface CoverJob {
  /** How many books were looked up, of how many. Null when nothing is being searched. */
  progress: [number, number] | null;
  start: () => void;
}

const Context = createContext<CoverJob | null>(null);

export function useCoverJob(): CoverJob {
  const value = useContext(Context);
  if (!value) throw new Error("useCoverJob needs a CoverJobProvider above it");
  return value;
}

// So many found covers are saved together. One save per book would send the whole
// library to the server hundreds of times for a long list.
const SAVE_EVERY = 10;

export function CoverJobProvider({ children }: { children: ReactNode }) {
  const { t, plural, lang } = useI18n();
  const { vault, status, mutate, notify } = useLibrary();
  const [progress, setProgress] = useState<[number, number] | null>(null);
  const running = useRef(false);
  // The search ends with the library it is for: whoever signs in next has other books.
  const open = useRef(true);
  useEffect(() => {
    open.current = true;
    return () => {
      open.current = false;
    };
  }, []);
  const [adults] = useAdultBooks();
  const latest = useRef({ vault, mutate, notify, t, plural, lang, adults });
  latest.current = { vault, mutate, notify, t, plural, lang, adults };

  // Covers that were found by ISBN in earlier times stay away once a shelf has a hundred of them. Each is moved
  // to the address of the picture itself: once per visit at most, as one save, and only where there are any.
  const opened = status !== "loading" && status !== "failed";
  const moved = useRef(false);
  useEffect(() => {
    if (!opened || moved.current) return;
    moved.current = true;
    const limited = new Map(latest.current.vault.books.flatMap((book) => {
      const isbn = isbnOfCover(book.coverUrl);
      return isbn === null ? [] : [[book.coverUrl, isbn] as const];
    }));
    if (limited.size === 0) return;
    void askForLasting(Array.from(new Set(limited.values()))).then((found) => {
      const addresses = new Map(Array.from(limited).flatMap(([from, isbn]) => (found[isbn] ? [[from, found[isbn]] as const] : [])));
      if (open.current && addresses.size > 0) void latest.current.mutate(moveCovers(addresses, Date.now()));
    });
  }, [opened]);

  const start = useCallback(() => {
    if (running.current) return;
    running.current = true;
    const books = booksWithoutCover(latest.current.vault);
    setProgress([0, books.length]);
    void (async () => {
      let waiting: { bookId: number; url: string }[] = [];
      let found = 0;
      const save = () => {
        if (waiting.length === 0) return;
        // A book that got a cover or a photo in the meantime keeps it, the change looks again.
        void latest.current.mutate(fillCovers(waiting, Date.now()));
        waiting = [];
      };
      try {
        for (let index = 0; index < books.length; index++) {
          if (!open.current) return;
          const book = books[index];
          const [url] = await findCovers(book.title, book.authors, book.isbn, latest.current.lang, latest.current.adults);
          if (url) {
            waiting.push({ bookId: book.id, url });
            found++;
            if (waiting.length >= SAVE_EVERY) save();
          }
          setProgress([index + 1, books.length]);
        }
      } finally {
        running.current = false;
        if (!open.current) return;
        save();
        setProgress(null);
        const say = latest.current;
        say.notify(found > 0 ? say.plural("web_covers_found", found) : say.t("web_covers_none"));
      }
    })();
  }, []);

  const value = useMemo(() => ({ progress, start }), [progress, start]);
  return <Context.Provider value={value}>{children}</Context.Provider>;
}
