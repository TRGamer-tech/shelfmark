"use client";

// A friend's shelf: what they own, what they have read, and what can be borrowed
// (ui/friends/FriendLibraryScreen.kt).

import { useRouter, useSearchParams } from "next/navigation";
import { memo, useEffect, useMemo, useState } from "react";
import { BookCover } from "@/components/BookCover";
import { ReportButton, useFriendDeeds } from "@/components/FriendMenu";
import { useI18n } from "@/components/i18n";
import { statusKey } from "@/components/labels";
import { useLibrary } from "@/components/library";
import { LoanView } from "@/components/Loans";
import { CardHeading, CardLine, CardLines, IndexCard, WallPage, useIndexCard } from "@/components/paper/frame";
import { Hand, Print, SmallHeading, Typed } from "@/components/paper/light";
import { Chillies, Stars } from "@/components/paper/marks";
import { Choice, Choices, LeatherButton, RuledArea, Word } from "@/components/paper/press";
import { PaperDialog } from "@/components/paper/slips";
import { Waiting } from "@/components/paper/Waiting";
import { WallNote } from "@/components/ShelfNote";
import type { ShelfItem } from "@/components/Shelves";
import { CoverShelf } from "@/components/Shelves";
import { ShelfSpace, ShelfWall } from "@/components/Space";
import { useSystemDark } from "@/components/theme";
import { IconButton } from "@/components/ui";
import { formatDay, today } from "@/lib/dates";
import { newId } from "@/lib/ids";
import { inOrder, inOrderOfTitles } from "@/lib/libraryLogic";
import { myLoanOf } from "@/lib/loans";
import type { ReadingStatus, SharedBook, SharedLibrary } from "@/lib/model";
import { newBook } from "@/lib/model";
import { addBook } from "@/lib/mutations";
import { withDefaultsFor } from "@/lib/rules";
import { indexOf } from "@/lib/sameBook";
import { coverAddressOf } from "@/lib/shelf";
import type { ServerFriend } from "@/lib/social";
import { loanProblemKey } from "@/lib/supabase/errors";
import { reasonOf } from "@/lib/sync";
import { wallLookFor } from "@/lib/theme";

type FriendFilter = { kind: "all" } | { kind: "owned" } | { kind: "available" } | { kind: "status"; status: ReadingStatus } | { kind: "list"; name: string };

const NO_BOOKS: SharedBook[] = [];

const same = (a: FriendFilter, b: FriendFilter) => JSON.stringify(a) === JSON.stringify(b);

function matches(book: SharedBook, filter: FriendFilter): boolean {
  switch (filter.kind) {
    case "owned":
      return book.ownership === "OWNED";
    case "available":
      return book.available;
    case "status":
      return book.status === filter.status;
    case "list":
      return book.shelves.includes(filter.name);
    default:
      return true;
  }
}

function FriendBookDialog({ friendId, friendName, library, book, onClose, onBlocked }: { friendId: string; friendName: string; library: SharedLibrary; book: SharedBook; onClose: () => void; onBlocked: () => void }) {
  const { t, locale } = useI18n();
  const { vault, mutate, loans, askLoan } = useLibrary();
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const ownership = book.ownership === "BORROWED" ? "friend_borrowed" : book.ownership === "NOT_OWNED" ? "friend_not_owned" : "friend_owns";
  const opinion = library.includesRatings && (book.rating > 0 || book.spice > 0 || book.review.trim() !== "");
  // A book they are reading again still has the day they finished it the last time. That is not the end of this reading.
  const days = [book.startedOn, book.status === "READING" ? null : book.finishedOn].filter((day): day is number => day !== null);
  // Words of the friend's own: a review, or the names of the lists the book is on.
  const words = (library.includesRatings && book.review.trim() !== "") || (library.includesStatus && book.shelves.some((name) => name.trim() !== ""));

  // My own loan of this book: the one that is running, or else how the last one ended.
  const { open, last } = myLoanOf(loans, friendId, book.id);
  // Once the book is with me, it stands on my own shelf as well.
  const copy = open ? vault.books.find((mine) => mine.loanId === open.id) : undefined;
  // The same book may stand in my library already, bought or wished for. Then it says so, and no second one is added.
  // The whole library is asked: two books of one name in it say that this is a series, and then another ISBN is a volume that is not there.
  const own = useMemo(() => indexOf(vault.books).find(book), [vault.books, book]);

  const ask = async () => {
    if (busy) return;
    setBusy(true);
    setProblem(null);
    try {
      await askLoan(friendId, book, note);
      setNote("");
    } catch (error) {
      const reason = reasonOf(error);
      setProblem(t(loanProblemKey(reason), reason));
    } finally {
      setBusy(false);
    }
  };

  const wish = () => {
    if (own) return;
    const now = Date.now();
    const wanted = withDefaultsFor(
      newBook({ id: newId(now), title: book.title, authors: book.authors, isbn: book.isbn, coverUrl: book.coverUrl, pageCount: book.pages, format: book.format, description: book.description }),
      "WISHLIST",
      today(),
    );
    void mutate(addBook(wanted, [], now));
  };

  return (
    <PaperDialog title={book.title} onClose={onClose} keep={note.trim() !== ""} wide testId="friend-book">
      <div className="book-in-hand">
        <BookCover title={book.title} authors={book.authors} url={coverAddressOf(book)} />
        <div>
          {book.authors.trim() !== "" ? (
            <Print italic size={16.5}>
              {book.authors}
            </Print>
          ) : null}
          <Print>{t(ownership, friendName)}</Print>
          {book.status ? (
            <Typed as="p" size={12.5} ink="soft">
              {t(statusKey(book.status))}
            </Typed>
          ) : null}
        </div>
      </div>
      {opinion ? (
        <div data-testid="friend-opinion">
          <SmallHeading as="h3">{t("friend_opinion", friendName)}</SmallHeading>
          <div className="row opinion-foils">
            {book.rating > 0 ? <Stars rating={book.rating} size={23} /> : null}
            {book.spice > 0 ? <Chillies level={book.spice} size={18} /> : null}
          </div>
          {days.length > 0 ? (
            <Typed as="p" size={12.5} ink="soft">
              {days.map((day) => formatDay(day, locale)).join("  -  ")}
            </Typed>
          ) : null}
          {/* A review is written by hand, by whoever wrote it. */}
          {book.review.trim() !== "" ? (
            <Hand as="p" size={20} weight={500} className="opinion-words" data-testid="friend-review">
              {book.review}
            </Hand>
          ) : null}
        </div>
      ) : null}
      {words ? <ReportButton about={{ kind: "book", person: friendId, name: friendName, bookId: book.id, title: book.title }} onBlocked={onBlocked} /> : null}
      {book.description.trim() !== "" ? <p className="blurb blurb-clamped">{book.description}</p> : null}

      {open ? (
        <div className="loan-box" data-testid="my-loan">
          <LoanView loan={open} bookHref={copy ? `/book?id=${copy.id}` : undefined} />
        </div>
      ) : (
        <>
          {/* A loan that is over stays in view until it is put away. Asking again is possible all the same. */}
          {last ? (
            <div className="loan-box" data-testid="last-loan">
              <LoanView loan={last} />
            </div>
          ) : null}
          {book.available ? (
            <>
              <RuledArea label={t("friend_borrow_note")} rows={2} value={note} onChange={(event) => setNote(event.target.value.slice(0, 300))} data-testid="loan-note-field" />
              <LeatherButton wide onClick={() => void ask()} disabled={busy} data-testid="ask-to-borrow">
                {t("friend_ask_to_borrow")}
              </LeatherButton>
            </>
          ) : (
            <p className="muted" data-testid="not-available">
              {t("friend_not_available")}
            </p>
          )}
        </>
      )}
      {problem ? (
        <p className="problem" role="alert" data-testid="ask-problem">
          {problem}
        </p>
      ) : null}
      <Word wide disabled={own !== undefined} onClick={wish} data-testid="add-to-wishlist">
        {t(own === undefined ? "friend_add_to_wishlist" : own.status === "WISHLIST" ? "friend_wishlisted" : "add_already_in_library")}
      </Word>
    </PaperDialog>
  );
}

/** The books of a friend in their bookcase. They are drawn again when others are to be shown, and not for the slip of a book that comes or goes, nor for a look at the server that found nothing new. */
const TheirBooks = memo(function TheirBooks({ books, onOpen }: { books: SharedBook[]; onOpen: (id: number) => void }) {
  const items: ShelfItem[] = books.map((book) => ({
    key: book.id,
    title: book.title,
    authors: book.authors,
    cover: coverAddressOf(book),
    pageCount: book.pages,
    format: book.format,
    ribbon: book.available ? "var(--good)" : null,
  }));
  return <CoverShelf sections={[{ key: "friend", items }]} onClick={(item) => onOpen(item.key)} />;
});

/** What can be done about the friend, as lines on their card. */
function Deeds({ friend, onGone }: { friend: ServerFriend; onGone: () => void }) {
  const { deeds, dialog } = useFriendDeeds(friend, onGone);
  return (
    <>
      <CardLines>
        {deeds.map(({ label, icon, onPick, testId }) => (
          <CardLine key={testId} icon={icon} onClick={onPick} data-testid={testId}>
            {label}
          </CardLine>
        ))}
      </CardLines>
      {dialog}
    </>
  );
}

export default function FriendLibraryPage() {
  const { t, plural } = useI18n();
  const { friends, libraries, syncFriends, lastSync, prefs } = useLibrary();
  const router = useRouter();
  const friendId = useSearchParams().get("id") ?? "";
  const [filter, setFilter] = useState<FriendFilter>({ kind: "all" });
  const { push } = useIndexCard();
  // As on one's own shelf: the card goes back into its box, and what was asked for begins at its top.
  const show = (next: FriendFilter) =>
    push(() => {
      setFilter(next);
      window.scrollTo(0, 0);
    });
  const [openId, setOpenId] = useState<number | null>(null);
  // A friend's books stand in a bookcase in front of the same wall as one's own, seen as one's own are.
  const look = wallLookFor(prefs, useSystemDark());

  // Opened directly (a bookmark, a reload): the friends have to be fetched first.
  useEffect(() => {
    if (lastSync === 0) void syncFriends();
  }, [lastSync, syncFriends]);

  const friend = friends.find((f) => f.id === friendId);
  const entry = libraries.get(friendId);
  const name = (friend?.name ?? entry?.library.ownerName ?? "").trim() || t("friends_someone");
  const handedOn = entry?.library.books ?? NO_BOOKS;
  const books = useMemo(() => inOrderOfTitles(handedOn), [handedOn]);
  const visible = useMemo(() => books.filter((book) => matches(book, filter)), [books, filter]);
  const open = books.find((book) => book.id === openId);
  const listNames = useMemo(() => inOrder(new Set(books.flatMap((book) => book.shelves))), [books]);

  const chips: { filter: FriendFilter; label: string; key: string }[] = [
    { filter: { kind: "all" }, label: t("filter_all"), key: "all" },
    { filter: { kind: "owned" }, label: t("friend_filter_owned"), key: "owned" },
    { filter: { kind: "available" }, label: t("friend_filter_available"), key: "available" },
  ];
  if (entry?.library.includesStatus) {
    for (const status of ["READ", "READING", "WISHLIST"] as ReadingStatus[]) chips.push({ filter: { kind: "status", status }, label: t(statusKey(status)), key: status });
    for (const list of listNames) chips.push({ filter: { kind: "list", name: list }, label: list, key: `list-${list}` });
  }
  const chosen = chips.find((chip) => same(filter, chip.filter));

  /** The shelf of somebody who is no friend any more is not there to be shown. */
  const leave = () => router.replace("/friends");

  return (
    <WallPage title={t("web_friend_shelf", name)} titled back="/friends" lamp={false} className="on-wall" testId="friend-library">
      <ShelfSpace look={look} lively={prefs.motion}>
        <ShelfWall />
        <div className="before-wall">
          {/* Whose shelf it is, and what is shown of it when it is not everything. */}
          <WallNote className="wall-note-found">
            <div>
              <Hand as="h1" size={27}>
                {t("web_friend_shelf", name)}
              </Hand>
              {!entry ? (
                friend || lastSync !== 0 ? (
                  <Print size={15} ink="soft">
                    {friend ? t("web_friend_no_library", name) : t("library_nothing_matches")}
                  </Print>
                ) : (
                  <Waiting text={t("server_syncing")} />
                )
              ) : (
                <>
                  {filter.kind === "all" || !chosen ? null : filter.kind === "list" ? (
                    <Hand as="p" size={22}>
                      {chosen.label}
                    </Hand>
                  ) : (
                    <Typed as="p" size={16} weight={700}>
                      {chosen.label}
                    </Typed>
                  )}
                  {visible.length === 0 ? (
                    <Print size={15} ink="soft">
                      {t("library_nothing_matches")}
                    </Print>
                  ) : (
                    <Typed as="p" size={12.5} ink="soft">
                      {plural("book_count", visible.length)}
                    </Typed>
                  )}
                </>
              )}
            </div>
            {filter.kind === "all" ? null : <IconButton icon="close" size={24} label={t("library_show_all")} onClick={() => show({ kind: "all" })} data-testid="show-all" />}
          </WallNote>
          {visible.length === 0 ? null : <TheirBooks books={visible} onOpen={setOpenId} />}
        </div>
      </ShelfSpace>
      <IndexCard label={name} icon="person" colour="rose" testId="friend-tab">
        {entry ? (
          <>
            <CardHeading>{t("library_show")}</CardHeading>
            <Choices label={t("library_show")}>
              {chips.map((chip) => (
                <Choice key={chip.key} selected={chip === chosen} count={books.filter((book) => matches(book, chip.filter)).length} onClick={() => show(chip.filter)} data-testid={`friend-filter-${chip.key}`}>
                  {chip.label}
                </Choice>
              ))}
            </Choices>
          </>
        ) : null}
        {friend ? <Deeds friend={friend} onGone={leave} /> : null}
      </IndexCard>
      {open && entry ? (
        <FriendBookDialog
          key={open.id}
          friendId={friendId}
          friendName={name}
          library={entry.library}
          book={open}
          onClose={() => setOpenId(null)}
          onBlocked={leave}
        />
      ) : null}
    </WallPage>
  );
}
