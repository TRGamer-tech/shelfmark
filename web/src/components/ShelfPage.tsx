"use client";

// The shelf: the home of the site, as LibraryScreen in the app.

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { memo, useDeferredValue, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import type { RefObject } from "react";
import { BookLine, BookSheet } from "@/components/BookSheet";
import { ChoosingShelves, ChosenMark, useChoose, useChosen } from "@/components/choosing";
import type { DecorateTab } from "@/components/DecorateView";
import { DecorateView, PANEL_FROM, SHEET_SHARE } from "@/components/DecorateView";
import { useI18n } from "@/components/i18n";
import { sortKeyOf, statusKey, viewKey } from "@/components/labels";
import { useCart } from "@/components/cart";
import { keepHere, keptHere } from "@/components/kept";
import { NearbyArea, useNearLine } from "@/components/nearby";
import { useLibrary } from "@/components/library";
import { CardHeading, CardLine, CardLines, CardSearch, IndexCard, WallPage, useIndexCard } from "@/components/paper/frame";
import { Hand, Print } from "@/components/paper/light";
import { Choice, Choices, LeatherButton, Word } from "@/components/paper/press";
import { SelectCard } from "@/components/Selecting";
import { FoundNote, GreetingNote, WallNote } from "@/components/ShelfNote";
import type { ShelfItem, ShelfSection } from "@/components/Shelves";
import { CoverShelf, FestiveShelves, SmallCase, SpineShelf, compartmentOf } from "@/components/Shelves";
import { ShelfSpace, ShelfWall } from "@/components/Space";
import { Fireworks } from "@/components/Fireworks";
import { useSystemDark } from "@/components/theme";
import type { LibraryFilter } from "@/lib/libraryLogic";
import { STATUS_ORDER, applyFilter } from "@/lib/libraryLogic";
import type { Book, BookShelf, ReadingStatus, SortOrder, Vault, VaultPrefs, ViewMode } from "@/lib/model";
import { awayOf, awayWords } from "@/lib/away";
import { today } from "@/lib/dates";
import { festiveGreeting, festiveGreetingKey, festivePhase } from "@/lib/festive";
import { READING_STATUSES, SORT_ORDERS, VIEW_MODES } from "@/lib/model";
import { setFaceOut, setFaceOutOnList, setPrefs } from "@/lib/mutations";
import { progressOf } from "@/lib/rules";
import { coverAddressOf, facesOut, facesOutOnList, forcedOut } from "@/lib/shelf";
import { wallLookFor } from "@/lib/theme";

/** Which part of the library an address asks for. */
function filterOf({ status, list, show }: Record<"status" | "list" | "show", string | null>): LibraryFilter {
  if (status && (READING_STATUSES as string[]).includes(status)) return { kind: "status", status: status as ReadingStatus };
  if (list && Number.isFinite(Number(list))) return { kind: "shelf", shelfId: Number(list) };
  if (show === "lent") return { kind: "lent" };
  if (show === "borrowed") return { kind: "borrowed" };
  return { kind: "all" };
}

function hrefOf(filter: LibraryFilter): string {
  switch (filter.kind) {
    case "status":
      return `/?status=${filter.status}`;
    case "shelf":
      return `/?list=${filter.shelfId}`;
    case "lent":
      return "/?show=lent";
    case "borrowed":
      return "/?show=borrowed";
    default:
      return "/";
  }
}

/** What can go on over the shelf: decorating it, or choosing several books. It is part of the address, so that Back ends it. */
type Over = "decorate" | "select";

function addressOf(filter: LibraryFilter, over: Over): string {
  const href = hrefOf(filter);
  return `${href}${href.includes("?") ? "&" : "?"}${over}`;
}

/** The tab the view to decorate the shelf was at last, for as long as the page is open. It begins with the wall. */
let lastTab: DecorateTab = "wall";

/** The words of the search, as they are kept with the page (components/kept.ts). */
const WORDS = "shelf.words";

/** The hour on the reader's clock. A tab stays open over night, and nobody is to be wished a good evening in the morning. */
function useHour(): number {
  const [hour, setHour] = useState(() => new Date().getHours());
  useEffect(() => {
    const look = () => setHour(new Date().getHours());
    const timer = window.setInterval(look, 60_000);
    document.addEventListener("visibilitychange", look);
    return () => {
      window.clearInterval(timer);
      document.removeEventListener("visibilitychange", look);
    };
  }, []);
  return hour;
}

/** The views in the order they stand on the card. */
const VIEWS: ViewMode[] = ["SPINES", "COVERS", "LIST"];

const sameFilter = (a: LibraryFilter, b: LibraryFilter) => JSON.stringify(a) === JSON.stringify(b);

/** Sixteen specks of dust drifting through the lamplight, four at a time. They are only drawn, clicks go through. */
function DustMotes() {
  const drifts = useMemo(
    () =>
      Array.from({ length: 4 }, (_, group) => {
        const seed = group * 0.618034;
        return {
          duration: `${38 + ((seed * 5.3) % 1) * 40}s`,
          delay: `${-((seed * 11.7) % 1) * 60}s`,
          opacity: 0.18 + group * 0.05,
          motes: Array.from({ length: 4 }, (_, n) => {
            const own = (group + n * 4) * 0.618034;
            return { left: `${((own * 7.13) % 1) * 100}%`, top: `${40 + ((own * 3.71) % 1) * 60}%`, size: 2 + ((group + n) % 3) };
          }),
        };
      }),
    [],
  );
  return (
    <div className="dust" aria-hidden="true">
      {drifts.map(({ duration, delay, opacity, motes }, i) => (
        <span key={i} className="drift" style={{ "--t": duration, "--d": delay, "--o": opacity } as React.CSSProperties}>
          {motes.map(({ left, top, size }, n) => (
            <span key={n} className="mote" style={{ left, top, width: size, height: size }} />
          ))}
        </span>
      ))}
    </div>
  );
}

/**
 * Snow of the festive season, where the dust drifts the rest of the year: a few slow
 * flakes behind the shelves, so that they never fall over a book or its words. Like the
 * dust they only move on a lively shelf, and without movement there is no snow at all.
 * It falls over all of the wall, as in the app: 18 flakes on a phone, twice as many on a
 * wider wall (globals.css), each taking 29 to 56 seconds to fall its height.
 */
function Snow() {
  const flakes = useMemo(
    () =>
      Array.from({ length: 36 }, (_, i) => {
        const seed = i * 0.618034;
        const pace = (seed * 5.3) % 1;
        return {
          left: `${((seed * 7.13) % 1) * 100}%`,
          size: 3 + (i % 3),
          duration: `${(1 / (0.018 + pace * 0.016)).toFixed(1)}s`,
          delay: `${-((seed * 11.7) % 1) * 56}s`,
          opacity: 0.75 + (i % 4) * 0.08,
        };
      }),
    [],
  );
  return (
    <div className="snow snow-wall" aria-hidden="true" data-testid="snow">
      {flakes.map((flake, i) => (
        <span key={i} className="flake" style={{ left: flake.left, width: flake.size, height: flake.size, "--t": flake.duration, "--d": flake.delay, "--o": flake.opacity } as React.CSSProperties} />
      ))}
    </div>
  );
}

/** The words for a book that is away, "Lent to Bo", or null for a book that is here. */
function useAwayWords(): (book: Book) => string | null {
  const { t } = useI18n();
  return (book) => {
    const away = awayOf(book);
    if (!away) return null;
    const words = awayWords(away, t("friends_someone"));
    return t(words.key, words.who);
  };
}

/** A line of the list. Far from the screen it has the words that make it as high as it is, and neither its cover nor its stars (globals.css, .far-row). */
function BookRow({ book, at }: { book: Book; at: number }) {
  const { t } = useI18n();
  const away = useAwayWords()(book);
  const { chosen, box } = useChosen(book.id);
  const near = useNearLine(at);
  return (
    <Link href={`/book?id=${book.id}`} prefetch={false} className={`book-row${near ? "" : " far-row"}${away ? " away" : ""}${chosen ? " chosen" : ""}`} data-testid="book-row" data-away={away ?? undefined} {...box}>
      {near ? (
        <BookLine
          title={book.title}
          authors={book.authors}
          cover={coverAddressOf(book)}
          status={t(statusKey(book.status))}
          rating={book.rating}
          progress={book.status === "READING" ? progressOf(book) : null}
          away={away}
          mark={chosen ? <ChosenMark bookId={book.id} /> : null}
        />
      ) : (
        <>
          <span className="book-row-text">
            <span className="book-row-title">{book.title}</span>
            {book.authors.trim() !== "" ? <span className="book-row-authors">{book.authors}</span> : null}
            {away ? <span className="away-words">{away}</span> : null}
          </span>
          <span className="book-row-end status-word">{t(statusKey(book.status))}</span>
        </>
      )}
    </Link>
  );
}

/** From so many lines on the list is long (components/nearby.tsx). */
const LONG = 120;

function BookList({ books }: { books: Book[] }) {
  const lines = useRef<HTMLUListElement>(null);
  return (
    <NearbyArea whole={lines} long={books.length > LONG} list>
      <BookSheet testId="book-list" lines={lines}>
        {books.map((book, at) => (
          <li key={book.id}>
            <BookRow book={book} at={at} />
          </li>
        ))}
      </BookSheet>
    </NearbyArea>
  );
}

/** What the shelves can ask of the page. */
interface Asks {
  open: (filter: LibraryFilter) => void;
  decorate: (key: string) => void;
  turn: (shelved: ShelfItem) => void;
}

/**
 * The books of the page, in the view that is chosen. A full library is much to draw, so it is
 * drawn again only when something on the shelves has changed: another wall, another tab of the
 * view to decorate them, a word in the menu or a library that has been saved changes none of it.
 */
const ShelvedBooks = memo(function ShelvedBooks({
  visible,
  shelves,
  links,
  ornaments,
  filter,
  searched,
  viewMode,
  faceOutReading,
  lively,
  asks,
}: {
  visible: Book[];
  shelves: Vault["shelves"];
  links: Vault["links"];
  ornaments: Vault["ornaments"];
  filter: LibraryFilter;
  /** What a search finds stands on one shelf without a name. */
  searched: boolean;
  viewMode: ViewMode;
  faceOutReading: boolean;
  lively: boolean;
  asks: RefObject<Asks>;
}) {
  const { t } = useI18n();
  const awayText = useAwayWords();
  // Each shelf has a say of its own whether a book shows its cover there: [link] is the book on a list.
  const item = (book: Book, link?: BookShelf): ShelfItem => ({
    key: book.id,
    away: awayText(book),
    faceOut: link ? facesOutOnList(link, book, faceOutReading) : facesOut(book, faceOutReading),
    turnable: link !== undefined || !forcedOut(book, faceOutReading),
    listId: link?.shelfId,
    title: book.title,
    authors: book.authors,
    cover: coverAddressOf(book),
    pageCount: book.pageCount,
    format: book.format,
    ribbon: book.lentTo.trim() !== "" ? "var(--spice)" : book.status === "READING" ? "var(--secondary)" : null,
    href: `/book?id=${book.id}`,
  });

  // With no filter the bookcase has a shelf per list, like sorting books by where they stand in life.
  const grouped = filter.kind === "all" && !searched;
  const section = (key: string, title: string, items: ShelfItem[], emptyHint: string | null, onOpen: (() => void) | null): ShelfSection => ({
    key,
    items,
    title,
    onOpen,
    ornaments: ornaments.filter((o) => o.shelfKey === key).map((o) => ({ position: o.position, kind: o.kind })),
    onDecorate: () => asks.current.decorate(key),
    emptyHint,
  });
  /** The visible books that are on a list of one's own, as they stand there. */
  const onList = (shelfId: number): ShelfItem[] => {
    const here = new Map(links.filter((l) => l.shelfId === shelfId).map((l) => [l.bookId, l]));
    return visible.filter((book) => here.has(book.id)).map((book) => item(book, here.get(book.id)));
  };
  let sections: ShelfSection[];
  if (grouped) {
    sections = [];
    for (const status of STATUS_ORDER) {
      const books = visible.filter((b) => b.status === status);
      if (books.length > 0) sections.push(section(status, t(statusKey(status)), books.map((book) => item(book)), null, () => asks.current.open({ kind: "status", status })));
    }
    // Lists of one's own are shelves of their own, below the built-in ones.
    // A book that is on a list stands there as well as on the shelf of its state.
    for (const shelf of shelves) sections.push(section(`list_${shelf.id}`, shelf.name, onList(shelf.id), t("list_empty_shelf"), () => asks.current.open({ kind: "shelf", shelfId: shelf.id })));
  } else if (filter.kind === "status" && !searched) {
    // A single list keeps its heading, so it can be decorated too.
    sections = [section(filter.status, t(statusKey(filter.status)), visible.map((book) => item(book)), null, null)];
  } else if (filter.kind === "shelf" && !searched) {
    sections = [section(`list_${filter.shelfId}`, shelves.find((s) => s.id === filter.shelfId)?.name ?? "", onList(filter.shelfId), t("list_empty_shelf"), null)];
  } else {
    // What stands without a shelf stands as on the shelf of its status.
    sections = [{ key: "all", items: visible.map((book) => item(book)) }];
  }

  if (viewMode === "SPINES") return <SpineShelf sections={sections} grouped={grouped} lively={lively} onTurn={(shelved) => asks.current.turn(shelved)} />;
  if (viewMode === "COVERS") return <CoverShelf sections={sections} grouped={grouped} />;
  return <BookList books={visible} />;
});

/** The library on its shelves. Several books of it can be chosen at once (Selecting.tsx). */
export function ShelfPage() {
  return (
    <ChoosingShelves>
      <TheLibrary />
    </ChoosingShelves>
  );
}

function TheLibrary() {
  const { t, plural } = useI18n();
  const { vault, prefs, mutate, notify } = useLibrary();
  const { count: carted } = useCart();
  const params = useSearchParams();
  const [query, setQuery] = useState(() => String(keptHere(WORDS) ?? ""));
  // The line answers at once, and the shelf follows as soon as it can. What was asked for in between is never drawn.
  const asked = useDeferredValue(query);
  const words = asked.trim();
  const card = useIndexCard();
  const hour = useHour();

  // Decorating the shelf and choosing books both go on when another list is shown behind them.
  const decorating = params.has("decorate");
  const selecting = params.has("select") && !decorating;
  const over: Over | null = decorating ? "decorate" : selecting ? "select" : null;
  const { status, list, show } = { status: params.get("status"), list: params.get("list"), show: params.get("show") };
  const filter = useMemo<LibraryFilter>(() => {
    const requested = filterOf({ status, list, show });
    // A list that was deleted while selected falls back to everything.
    return requested.kind === "shelf" && !vault.shelves.some((s) => s.id === requested.shelfId) ? { kind: "all" } : requested;
  }, [status, list, show, vault.shelves]);
  // Whoever has said what the shelf is to show wants to see it: the card goes back into its box, and what is shown
  // begins at its top, where the note says what it is.
  const showing = (change?: () => void) =>
    card.push(() => {
      change?.();
      window.scrollTo(0, 0);
    });
  // The place on the page belongs to the address before it, so that Back leads to where one was.
  const setFilter = (next: LibraryFilter) =>
    showing(() => {
      if (over) window.history.replaceState(null, "", addressOf(next, over));
      // The list that is shown already is no step of its own. That is asked when it is its turn: another choice may come first.
      else if (hrefOf(next) !== window.location.pathname + window.location.search) window.history.pushState(null, "", hrefOf(next));
    });

  const viewMode: ViewMode = (VIEW_MODES as string[]).includes(prefs.viewMode) ? prefs.viewMode : "COVERS";
  const sort: SortOrder = prefs.sort;
  const setView = (view: Partial<Pick<VaultPrefs, "viewMode" | "sort">>) => {
    if (Object.entries(view).some(([key, value]) => prefs[key as keyof typeof view] !== value)) void mutate(setPrefs(view));
    showing();
  };
  const visible = useMemo(() => applyFilter(vault.books, vault.links, filter, asked, sort), [vault.books, vault.links, filter, asked, sort]);

  // Whoever comes back from a book finds what they searched for. While the card is up it has a step of its own in the history, that
  // goes with it, so the words are kept once it is down; on the card for several books, which has none, after a pause.
  useEffect(() => {
    if (card.up && !selecting) return;
    const timer = window.setTimeout(() => card.push(() => keepHere(WORDS, query)), card.up ? 300 : 0);
    return () => window.clearTimeout(timer);
  }, [query, card.up, card.push, selecting]);

  // ---- what goes on over the shelf ----
  /** The address it was begun over, if it was begun here. */
  const begunOver = useRef<string | null>(null);
  const begin = (what: Over, on: LibraryFilter) => {
    begunOver.current = hrefOf(on);
    // The reader walks along the shelves meanwhile: ending it must not take them back.
    window.history.scrollRestoration = "manual";
    window.history.pushState(null, "", addressOf(on, what));
  };
  const end = () => {
    const back = begunOver.current === hrefOf(filter);
    begunOver.current = null;
    if (back) window.history.back();
    else window.history.replaceState(null, "", hrefOf(filter));
  };
  useEffect(() => {
    if (!over) return;
    return () => {
      begunOver.current = null;
      window.history.scrollRestoration = "auto";
    };
  }, [over]);

  // ---- choosing several books ----
  // What is chosen stays chosen while other books are shown, and is forgotten when it ends.
  const choose = useChoose();
  useLayoutEffect(() => {
    if (!selecting) return;
    choose(new Set());
    document.documentElement.dataset.selecting = "";
    return () => {
      choose(null);
      delete document.documentElement.dataset.selecting;
    };
  }, [selecting, choose]);

  // ---- decorating the shelf ----
  const [decor, setDecor] = useState<{ tab: DecorateTab; key: string | null }>({ tab: lastTab, key: null });
  /** The place on the shelves that changes: it is scrolled to where it can be seen. */
  const [looking, setLooking] = useState<{ key: string; books: number; at: number } | null>(null);
  const lookAt = (key: string, books: number) => setLooking({ key, books, at: performance.now() });
  const decorate = (tab: DecorateTab, key: string | null = null) => {
    lastTab = tab;
    setDecor({ tab, key: key ?? decor.key });
    if (key !== null) lookAt(key, 0);
    // A shelf that is not on the screen is only found among all of them.
    const own = filter.kind === "status" ? filter.status : filter.kind === "shelf" ? `list_${filter.shelfId}` : null;
    const hidden = key !== null && (query.trim() !== "" || (filter.kind !== "all" && own !== key));
    if (hidden) setQuery("");
    const next: LibraryFilter = hidden ? { kind: "all" } : filter;
    if (!decorating) begin("decorate", next);
    else if (hidden) window.history.replaceState(null, "", addressOf(next, "decorate"));
  };
  // The compartment that changes is scrolled to where nothing covers it, if it is not there already:
  // once the page has it, and again when something new on the shelf has made another row.
  useEffect(() => {
    if (!looking) return;
    const late = () => performance.now() - looking.at > 1000;
    if (late()) return;
    let frame = requestAnimationFrame(() => {
      frame = requestAnimationFrame(function look() {
        const box = compartmentOf(looking.key, looking.books)?.getBoundingClientRect();
        // A shelf that a filter hid is drawn a moment after the filter goes, and later still on a slow device.
        if (!box) {
          if (!late()) frame = requestAnimationFrame(look);
          return;
        }
        const free = window.innerHeight * (window.matchMedia(PANEL_FROM).matches ? 1 : 1 - SHEET_SHARE);
        if (box.top >= 0 && box.bottom <= free) return;
        // The board above it stays in sight.
        window.scrollTo({ top: window.scrollY + box.top - 24, behavior: prefs.motion ? "smooth" : "auto" });
      });
    });
    return () => cancelAnimationFrame(frame);
  }, [looking, vault.ornaments, prefs.motion]);

  const awayText = useAwayWords();
  // A book turned from the shelf, by its context menu or a long press, for the shelf it stands on
  // and for no other. It says what happened and where: the change can be far from where the reader looks.
  const turn = ({ key, listId, faceOut, turnable }: ShelfItem) => {
    const book = vault.books.find((b) => b.id === key);
    const list = vault.shelves.find((s) => s.id === listId);
    if (!book || !turnable || (listId !== undefined && !list)) return;
    void mutate(list ? setFaceOutOnList(book.id, list.id, !faceOut) : setFaceOut(book.id, !faceOut, Date.now()));
    notify(t(faceOut ? "book_face_out_off_shelf" : "book_face_out_on_shelf", list ? list.name : t(statusKey(book.status))));
  };

  // Kept in one place that never changes, so that the shelves are not drawn again for it.
  const latest: Asks = { open: setFilter, decorate: (key) => decorate("shelf", key), turn };
  const asks = useRef(latest);
  asks.current = latest;

  // The festive season, from the reader's own calendar day each time the shelf is drawn
  // (lib/festive.ts): snow in all of it, the fairy lights until 26 December, fireworks and
  // confetti on New Year's Eve and New Year's Day. The fireworks move on a lively shelf only.
  const day = today();
  const phase = prefs.festive ? festivePhase(day) : null;
  const festive = phase !== null;
  const dayGreeting = festive ? festiveGreeting(day) : null;

  // What the page shows: an empty library, nothing that matches, or the books. The bookcase stands in
  // front of a painted wall, and the sheet of the list view is pinned to it.
  const empty = vault.books.length === 0;
  const nothing = !empty && visible.length === 0 && !(filter.kind === "shelf" && words === "");
  const systemDark = useSystemDark();
  const look = wallLookFor(prefs, systemDark);

  // With no filter the bookcase has a shelf per list, like sorting books by where they stand in life.
  const grouped = filter.kind === "all" && words === "";
  // The book that was last read in, to pick up where one left off.
  const current = vault.books.filter((b) => b.status === "READING").sort((a, b) => b.updatedAt - a.updatedAt)[0];
  const name = prefs.profileName.trim();
  const time = hour >= 5 && hour <= 10 ? "morning" : hour >= 11 && hour <= 17 ? "day" : hour >= 18 && hour <= 22 ? "evening" : "night";
  const greeting = dayGreeting ? t(festiveGreetingKey(dayGreeting, name !== ""), name) : name === "" ? t(`greeting_${time}`) : t(`greeting_${time}_name`, name);

  const count = (f: LibraryFilter) => {
    switch (f.kind) {
      case "all":
        return vault.books.length;
      case "status":
        return vault.books.filter((b) => b.status === f.status).length;
      case "shelf":
        return vault.links.filter((l) => l.shelfId === f.shelfId).length;
      case "lent":
        return vault.books.filter((b) => b.lentTo.trim() !== "").length;
      case "borrowed":
        return vault.books.filter((b) => b.ownership === "BORROWED").length;
    }
  };
  const chips: { filter: LibraryFilter; label: string; key: string }[] = [
    { filter: { kind: "all" }, label: t("filter_all"), key: "all" },
    ...STATUS_ORDER.map((status) => ({ filter: { kind: "status", status } as LibraryFilter, label: t(statusKey(status)), key: status })),
  ];
  if (count({ kind: "lent" }) > 0 || filter.kind === "lent") chips.push({ filter: { kind: "lent" }, label: t("filter_lent_out"), key: "lent" });
  if (count({ kind: "borrowed" }) > 0 || filter.kind === "borrowed") chips.push({ filter: { kind: "borrowed" }, label: t("filter_borrowed"), key: "borrowed" });
  for (const shelf of vault.shelves) chips.push({ filter: { kind: "shelf", shelfId: shelf.id }, label: shelf.name, key: `list_${shelf.id}` });

  // What is shown and how: on the card of the shelf, and on the one for several books where it is unfolded.
  const finding = (
    <>
      <CardSearch
        label={t("library_search_hint")}
        value={query}
        onChange={(event) => {
          setQuery(event.target.value);
          // What is found begins at the top as well: the note there counts along, above the card.
          if (window.scrollY > 0) window.scrollTo(0, 0);
        }}
        onKeyDown={(event) => event.key === "Enter" && showing()}
        onClear={() => setQuery("")}
        testId="library-search"
      />
      <CardHeading>{t("library_show")}</CardHeading>
      <Choices label={t("library_show")}>
        {chips.map((chip) => (
          <Choice key={chip.key} selected={sameFilter(filter, chip.filter)} count={count(chip.filter)} onClick={() => setFilter(chip.filter)} data-testid={`filter-${chip.key}`}>
            {chip.label}
          </Choice>
        ))}
      </Choices>
      <CardHeading>{t("library_view")}</CardHeading>
      <Choices label={t("library_view")}>
        {VIEWS.map((mode) => (
          <Choice key={mode} selected={mode === viewMode} onClick={() => setView({ viewMode: mode })} data-testid={`view-${mode}`}>
            {t(viewKey(mode))}
          </Choice>
        ))}
      </Choices>
      <CardHeading>{t("library_sort")}</CardHeading>
      <Choices label={t("library_sort")}>
        {SORT_ORDERS.map((order) => (
          <Choice key={order} selected={order === sort} onClick={() => setView({ sort: order })} data-testid={`sort-${order}`}>
            {t(sortKeyOf(order))}
          </Choice>
        ))}
      </Choices>
    </>
  );

  const note = grouped ? (
    <GreetingNote greeting={greeting} books={vault.books.length} current={current} away={current ? awayText(current) : null} asleep={selecting} />
  ) : (
    <FoundNote
      name={filter.kind === "all" ? null : (chips.find((chip) => sameFilter(chip.filter, filter))?.label ?? null)}
      own={filter.kind === "shelf"}
      words={words}
      found={visible.length}
      onAll={() => {
        setQuery("");
        if (filter.kind !== "all") setFilter({ kind: "all" });
      }}
    />
  );

  return (
    <WallPage
      title="Shelfmark"
      lamp={false}
      className="shelf-page on-wall"
      action={
        selecting ? null : (
          // Out of the way while the shelf is being decorated (globals.css). Books that wait on the cart are counted on the tab of
          // the shelf. The way to them goes through here, so it is said here as well.
          <LeatherButton icon="add" href="/add" data-testid="add-book">
            {t("add_book")}
            {carted > 0 ? <span className="sr-only">{plural("cart_count", carted)}</span> : null}
          </LeatherButton>
        )
      }
    >
      {/* Whoever hears the page is told how many books a search leaves. It is there from the start: a change is only read out in something that was there before. */}
      <p className="sr-only" role="status" data-testid="search-status">
        {words === "" ? "" : visible.length === 0 ? t("library_nothing_matches") : plural("book_count", visible.length)}
      </p>
      {/* The shelf is the one place that lives: lamplight, dust in it, a candle that flickers. The
          bookcase stands in front of a wall, and is seen from where the reader stands as the page
          scrolls (Space.tsx). At New Year it is night. */}
      <ShelfSpace look={look} night={phase === "newYear"} bulbs={phase === "christmas"} lively={prefs.motion}>
        <ShelfWall />
        {/* In the festive season snow falls, in front of the wall and behind the shelves: never over a
            book. On New Year's Eve and New Year's Day fireworks burst behind the books. */}
        {phase === "newYear" ? <Fireworks seed={day} /> : null}
        {festive ? <Snow /> : null}
        <FestiveShelves phase={phase}>
          <div className="before-wall">
            {empty ? (
              <div className="empty-shelf" data-testid="empty-library">
                <WallNote className="wall-note-empty">
                  <Hand as="h2" size={27}>
                    {t("library_empty_title")}
                  </Hand>
                  <Print>{t("library_empty_text")}</Print>
                  <Word href="/add">{t("library_empty_action")}</Word>
                </WallNote>
                {/* A shelf that is ready and waiting: light on, tea poured, the cat already asleep. */}
                <div className="still-life-board">
                  <SmallCase kinds={["LAMP", "BOOKSTACK", "MUG", "CAT"]} lively={prefs.motion} rowClass="still-life" rowTestId="still-life" />
                </div>
              </div>
            ) : (
              <>
                {note}
                {nothing ? null : (
                  <ShelvedBooks
                    visible={visible}
                    shelves={vault.shelves}
                    links={vault.links}
                    ornaments={vault.ornaments}
                    filter={filter}
                    searched={words !== ""}
                    viewMode={viewMode}
                    faceOutReading={prefs.faceOutReading}
                    lively={prefs.motion}
                    asks={asks}
                  />
                )}
              </>
            )}
          </div>
        </FestiveShelves>
        {/* In front of the books, where dust is. */}
        {festive ? null : <DustMotes />}
      </ShelfSpace>
      {selecting ? (
        <SelectCard visible={visible} finding={finding} onDone={end} />
      ) : (
        <IndexCard>
          {finding}
          <CardLines>
            <CardLine icon="select" disabled={empty} onClick={() => card.push(() => begin("select", filter))} data-testid="menuSelect">
              {t("select_books")}
            </CardLine>
            {decorating ? null : (
              <CardLine icon="flower" onClick={() => card.push(() => decorate("wall"))} data-testid="menu-decorate">
                {t("decorate_title")}
              </CardLine>
            )}
            <CardLine icon="settings" href="/settings" data-testid="card-settings">
              {t("settings_title")}
            </CardLine>
          </CardLines>
        </IndexCard>
      )}
      <DecorateView
        open={decorating}
        tab={decor.tab}
        onTab={(tab) => {
          lastTab = tab;
          setDecor({ ...decor, tab });
        }}
        shelfKey={decor.key}
        onShelf={(key) => decorate("shelf", key)}
        onLook={lookAt}
        onClose={end}
      />
    </WallPage>
  );
}
