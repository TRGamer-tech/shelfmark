"use client";

// A book that lies open on the desk. On a phone its right-hand page fills the screen, in a wide window both
// pages are there. Paper tabs stand up behind the page and lead to its other parts. How it looks is in the
// stylesheet (app/paper-pages.css).

import { Fragment, useId, useLayoutEffect, useRef } from "react";
import type { CSSProperties, HTMLAttributes, ReactNode } from "react";
import { inColumns, languageOf } from "@/lib/cuttings";
import type { Book } from "@/lib/model";
import { bookColor, coverAddressOf, inkOn } from "@/lib/shelf";
import { BookCover } from "../BookCover";
import { useI18n } from "../i18n";
import { useBothPages } from "./columns";
import { Fitted, SmallHeading } from "./light";

export interface PaperTab {
  key: string;
  label: string;
  /** How many things there are behind it. Nothing is said about none. */
  count?: number;
  testId?: string;
}

interface OpenBookProps {
  tabs: PaperTab[];
  current: string;
  onChange: (key: string) => void;
  /** What the tabs belong to, for those who cannot see it. */
  label: string;
  children: ReactNode;
}

/** The open book with its tabs. Within them the arrow keys go from one to the next, as people expect of tabs. */
export function OpenBook({ tabs, current, onChange, label, children }: OpenBookProps) {
  const id = useId();
  const list = useRef<HTMLDivElement>(null);
  const move = (by: number) => {
    const next = tabs[(tabs.findIndex((tab) => tab.key === current) + by + tabs.length) % tabs.length];
    onChange(next.key);
    list.current?.querySelector<HTMLButtonElement>(`[data-tab="${next.key}"]`)?.focus();
  };
  return (
    <div className="open-book on-paper">
      <div
        ref={list}
        className="paper-tabs"
        role="tablist"
        aria-label={label}
        onKeyDown={(event) => {
          if (event.key === "ArrowRight") move(1);
          else if (event.key === "ArrowLeft") move(-1);
        }}
      >
        {tabs.map(({ key, label: name, count = 0, testId }) => (
          <button
            key={key}
            type="button"
            role="tab"
            id={`${id}-${key}`}
            aria-selected={key === current}
            aria-controls={`${id}-page`}
            aria-label={count > 0 ? `${name} (${count})` : undefined}
            tabIndex={key === current ? 0 : -1}
            className="paper-tab"
            onClick={() => onChange(key)}
            data-tab={key}
            data-testid={testId}
          >
            <Fitted>
              {name}
              {count > 0 ? <span className="paper-tab-count">{count}</span> : null}
            </Fitted>
          </button>
        ))}
      </div>
      <div id={`${id}-page`} className="open-book-page" role="tabpanel" aria-labelledby={`${id}-${current}`}>
        {children}
      </div>
    </div>
  );
}

/** A part of the page below its small heading. */
export function PageSection({ title, titleId, className, children, ...rest }: { title: ReactNode; titleId?: string } & Omit<HTMLAttributes<HTMLElement>, "title">) {
  return (
    <section className={className ? `page-section ${className}` : "page-section"} {...rest}>
      <SmallHeading id={titleId}>{title}</SmallHeading>
      {children}
    </section>
  );
}

/** What is on the left page of the book and on the right one. On a phone it is all on one, the right after the left. */
export function TwoPages({ left, right, testId }: { left: ReactNode; right: ReactNode; testId?: string }) {
  return (
    <div className="two-pages" data-testid={testId}>
      <div>{left}</div>
      <div>{right}</div>
    </div>
  );
}

/** Things one below the other: with both pages there, they begin on the left one and go on on the right one. [height] says about how high a thing is. */
export function OnPages<T>({ things, height, children }: { things: T[]; height: (thing: T) => number; children: (thing: T) => { key: string | number; shown: ReactNode } }) {
  const both = useBothPages();
  const pages = both ? inColumns(things, 2, height) : [things];
  if (both && pages.length < 2) pages.push([]);
  return (
    <div className="two-pages">
      {pages.map((page, i) => (
        <div key={i}>
          {page.map((thing) => {
            const { key, shown } = children(thing);
            return <Fragment key={key}>{shown}</Fragment>;
          })}
        </div>
      ))}
    </div>
  );
}

/** What stands at the head of the pages behind the first one: which book this is. On two pages the author stands over the left one and the title over the right one, as in every book. */
export function RunningTitle({ title, authors }: { title: string; authors: string }) {
  const both = useBothPages();
  const book = [title, authors].filter((part) => part.trim() !== "").join(" · ");
  return (
    <h1 className="running-title" aria-label={book}>
      {both ? (
        <>
          <Fitted>{authors}</Fitted>
          <Fitted>{title}</Fitted>
        </>
      ) : (
        <Fitted>{book}</Fitted>
      )}
    </h1>
  );
}

interface FittingProps {
  /** The sizes it may have, in pixels at the usual letter size of the browser, and how many lines it should take. */
  largest: number;
  smallest: number;
  lines: number;
  /** Below the smallest size it takes as many lines as it needs, up to this, and only gets smaller where a word would be broken otherwise. */
  most: number;
  /** So small it may get before one of its words is broken in two. */
  least: number;
  /** It stands on a thing that does not grow with the reader's letters. */
  still?: boolean;
}

/** A title as large as it fits: from the largest size down until it takes no more lines than it should. */
export function useFitting<T extends HTMLElement>(text: string, { largest, smallest, lines, most, least, still = false }: FittingProps) {
  const ref = useRef<T>(null);
  useLayoutEffect(() => {
    const words = ref.current;
    if (!words) return;
    const scale = still ? 1 : Math.max(1, parseFloat(getComputedStyle(document.documentElement).fontSize) / 16);
    const low = smallest / scale;
    const fits = (size: number, inLines: number) => {
      words.style.setProperty("--size", String(size));
      return words.scrollWidth <= words.clientWidth + 1 && words.scrollHeight <= parseFloat(getComputedStyle(words).lineHeight) * inLines + 2;
    };
    const down = (from: number, to: number, inLines: number) => {
      for (let size = from; size >= to; size--) if (fits(size, inLines)) return true;
      return false;
    };
    const fit = () => {
      if (words.clientWidth === 0) return;
      // Its words stay whole. Only where one is too long in every size it is broken, with a hyphen if there is one for it.
      words.style.overflowWrap = "normal";
      words.style.hyphens = "manual";
      if (down(largest, low, lines) || down(low, least / scale, most)) return;
      words.style.overflowWrap = "";
      words.style.hyphens = "";
      fits(low, most);
    };
    fit();
    // Another width, and the typeface when it arrives.
    let wide = words.clientWidth;
    const watch = new ResizeObserver(() => {
      if (words.clientWidth === wide) return;
      wide = words.clientWidth;
      fit();
    });
    watch.observe(words);
    document.fonts.addEventListener("loadingdone", fit);
    return () => {
      watch.disconnect();
      document.fonts.removeEventListener("loadingdone", fit);
    };
  }, [text, largest, smallest, lines, most, least, still]);
  return ref;
}

/** The front of a book bound in cloth: a frame, its title in it, and its author at the foot. */
function ClothPlate({ title, authors, language }: { title: string; authors: string; language: string }) {
  const words = useFitting<HTMLSpanElement>(title, { largest: 19, smallest: 10, lines: 4, most: 5, least: 8, still: true });
  const cloth = bookColor(title);
  return (
    <span className="cloth-plate" style={{ "--cloth": cloth, color: inkOn(cloth) } as CSSProperties} aria-hidden="true">
      <span ref={words} className="cloth-plate-title" lang={language}>
        {title}
      </span>
      {authors.trim() !== "" ? <span className="cloth-plate-author">{authors}</span> : null}
    </span>
  );
}

/** The cover of a [book] as a plate: the photograph as it is, and without one the front of a book bound in cloth. One that is [away] is see-through, as on the shelf. */
export function Plate({ book, away, testId }: { book: Book; away?: string | null; testId?: string }) {
  const { lang } = useI18n();
  const cover = coverAddressOf(book);
  return (
    <span className={away ? "cover-frame plate away" : "cover-frame plate"} data-testid={testId} data-away={away ?? undefined}>
      {cover ? <BookCover title={book.title} authors={book.authors} url={cover} /> : <ClothPlate title={book.title} authors={book.authors} language={languageOf(book.language, lang)} />}
    </span>
  );
}
