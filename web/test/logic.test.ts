// The cases of LogicTest.kt that concern the website: the library, the reading pace,
// statistics and goals. (The barcode scanner and the text recognition live on the phone.)

import assert from "node:assert/strict";
import { test } from "node:test";
import { toIsoDate, utcZone } from "../src/lib/dates.ts";
import { daySummaries, milestones, recap } from "../src/lib/insights.ts";
import type { LibraryFilter } from "../src/lib/libraryLogic.ts";
import { applyFilter, authorKey, formatPrice, formatRating, inOrder, inOrderOfTitles, matchesQuery, nextRating, sortBooks, sortKey } from "../src/lib/libraryLogic.ts";
import type { Book, ReadingSession, SortOrder } from "../src/lib/model.ts";
import { toGo } from "../src/lib/ledger.ts";
import { minutesLeft, pace, percentOf, totalMinutes, totalPages } from "../src/lib/readingMath.ts";
import { packRows } from "../src/lib/shelf.ts";
import { computeStats, goalHint, goalProgress, openGoals, streaks } from "../src/lib/stats.ts";
import { at, book, day, goal, session } from "./helpers.ts";

// ---- library ----

const books = [
  book({ id: 1, title: "The Hobbit", authors: "J. R. R. Tolkien", status: "READ", rating: 5, addedAt: 10 }),
  book({ id: 2, title: "Der Vorleser", authors: "Bernhard Schlink", status: "READING", rating: 3, addedAt: 30 }),
  book({ id: 3, title: "Emma", authors: "Jane Austen", status: "WISHLIST", ownership: "NOT_OWNED", addedAt: 20 }),
  book({ id: 4, title: "Dune", authors: "Frank Herbert", lentTo: "Ben", addedAt: 40 }),
  book({ id: 5, title: "Momo", authors: "Michael Ende", ownership: "BORROWED", addedAt: 50 }),
];
const links = [
  { bookId: 1, shelfId: 7, faceOut: null },
  { bookId: 4, shelfId: 7, faceOut: false },
];

const titles = (filter: LibraryFilter, query = "", sort: SortOrder = "TITLE") => applyFilter(books, links, filter, query, sort).map((b) => b.title);

test("filters by list, status and ownership", () => {
  assert.deepEqual(titles({ kind: "all" }), ["Dune", "Emma", "The Hobbit", "Momo", "Der Vorleser"]);
  assert.deepEqual(titles({ kind: "status", status: "READ" }), ["The Hobbit"]);
  assert.deepEqual(titles({ kind: "status", status: "WISHLIST" }), ["Emma"]);
  assert.deepEqual(titles({ kind: "shelf", shelfId: 7 }), ["Dune", "The Hobbit"]);
  assert.deepEqual(titles({ kind: "lent" }), ["Dune"]);
  assert.deepEqual(titles({ kind: "borrowed" }), ["Momo"]);
});

test("search matches title and author", () => {
  assert.deepEqual(titles({ kind: "all" }, "schlink"), ["Der Vorleser"]);
  assert.deepEqual(titles({ kind: "all" }, "tolkien hob"), ["The Hobbit"]);
  assert.deepEqual(titles({ kind: "all" }, "xyz"), []);
});

test("sorting ignores articles and uses surnames", () => {
  assert.deepEqual(titles({ kind: "all" }, "", "ADDED"), ["Momo", "Dune", "Der Vorleser", "Emma", "The Hobbit"]);
  assert.deepEqual(titles({ kind: "all" }, "", "AUTHOR"), ["Emma", "Momo", "Dune", "Der Vorleser", "The Hobbit"]);
  assert.equal(titles({ kind: "all" }, "", "RATING")[0], "The Hobbit");
  assert.equal(sortKey("  Das Parfum"), "parfum");
  assert.equal(authorKey("Frank Herbert, Brian Herbert"), "herbert frank herbert");
});

test("spines are packed into rows that fit", () => {
  assert.deepEqual(packRows([40, 40, 40, 40, 40], 130, 2), [
    [0, 2],
    [3, 4],
  ]);
  assert.deepEqual(packRows([200, 200], 130, 2), [
    [0, 0],
    [1, 1],
  ]);
  assert.deepEqual(packRows([], 100, 2), []);
});

test("tapping stars cycles whole, half, clear", () => {
  assert.equal(nextRating(0, 4), 4);
  assert.equal(nextRating(4, 4), 3.5);
  assert.equal(nextRating(3.5, 4), 0);
  assert.equal(nextRating(4, 2), 2);
});

test("ratings and prices are written the way people write them", () => {
  assert.equal(formatRating(4), "4");
  assert.equal(formatRating(4.5, "en"), "4.5");
  assert.equal(formatRating(4.5, "de-CH"), "4.5");
  assert.equal(formatRating(4.5, "de-DE"), "4,5");
  assert.equal(formatPrice(24.9, " CHF ", "en"), "24.90 CHF");
  // Without a currency there is no stray space.
  assert.equal(formatPrice(24.9, "", "en"), "24.90");
});

// ---- reading pace ----

test("time left uses the measured pace when there is one", () => {
  const dune = book({ id: 1, title: "Dune", pageCount: 300, currentPage: 100 });
  // No timed session: the reader's general speed of 1.5 minutes a page.
  assert.equal(minutesLeft(dune, [], 1.5), 300);
  // 40 pages in 80 minutes: 2 minutes a page for this book.
  const timed = [session({ bookId: 1, startPage: 60, endPage: 100, minutes: 80 })];
  assert.equal(minutesLeft(dune, timed, 1.5), 400);
  assert.equal(minutesLeft({ ...dune, currentPage: 300 }, timed, 1.5), null);
  assert.equal(minutesLeft({ ...dune, pageCount: 0 }, timed, 1.5), null);
  // An audiobook's pages are minutes already.
  assert.equal(minutesLeft({ ...dune, format: "AUDIOBOOK" }, timed, 1.5), 200);
  assert.equal(pace([], 1.5), 1.5);
  assert.equal(totalPages(timed), 40);
  assert.equal(totalMinutes(timed), 80);
});

// ---- statistics and goals ----

const statBooks = [
  book({ id: 1, title: "A", authors: "Jane Austen", pageCount: 300, status: "READ", readCount: 1, finishedOn: day("2026-03-10"), rating: 4.5, spice: 2, format: "PAPERBACK", genres: "Classics, Romance" }),
  book({ id: 2, title: "B", authors: "Jane Austen", pageCount: 200, status: "READ", readCount: 1, finishedOn: day("2026-03-20"), rating: 3, format: "HARDCOVER", genres: "Classics" }),
  book({ id: 3, title: "C", authors: "Frank Herbert", pageCount: 600, status: "READING", format: "PAPERBACK" }),
  book({ id: 4, title: "D", authors: "Old One", pageCount: 100, status: "READ", readCount: 1, finishedOn: day("2025-12-01") }),
];
const statSessions = [
  session({ id: 1, bookId: 1, startedAt: at("2026-03-08"), startPage: 0, endPage: 100, minutes: 120 }),
  session({ id: 2, bookId: 1, startedAt: at("2026-03-09"), startPage: 100, endPage: 250, minutes: 0 }),
  session({ id: 3, bookId: 1, startedAt: at("2026-03-10"), startPage: 250, endPage: 300, minutes: 60 }),
  session({ id: 4, bookId: 3, startedAt: at("2026-11-21"), startPage: 0, endPage: 40, minutes: 50 }),
];

test("year statistics count books, pages and time", () => {
  const stats = computeStats(statBooks, statSessions, 3, day("2026-11-22"), utcZone);
  assert.equal(stats.thisYear.booksFinished, 2);
  // Sessions of book 1 (300) and 3 (40), plus book 2 which was ticked off without sessions (200).
  assert.equal(stats.thisYear.pagesRead, 540);
  assert.equal(stats.thisYear.minutesRead, 230);
  assert.equal(stats.thisYear.sessions, 4);
  assert.equal(stats.thisYear.booksPerMonth[2], 2);
  assert.equal(stats.thisYear.pagesPerMonth[2], 500);
  assert.equal(stats.lastYear.booksFinished, 1);
  assert.equal(stats.lastYear.pagesRead, 100);
  assert.equal(stats.averageRating, 3.75);
  assert.deepEqual(stats.topAuthors[0], ["Jane Austen", 2]);
  assert.deepEqual(stats.topGenres[0], ["Classics", 2]);
  assert.deepEqual(stats.byRating, [0, 0, 1, 0, 1]);
  assert.equal(stats.totalBooks, 4);
  assert.equal(stats.read, 3);
  assert.equal(stats.reading, 1);
  assert.equal(stats.quotes, 3);
  assert.equal(stats.averageSpice, 2);
  assert.deepEqual(stats.byFormat, [
    ["PAPERBACK", 2],
    ["HARDCOVER", 1],
  ]);
  // 2026-03-08 was a Sunday, the 9th a Monday, the 10th a Tuesday, the 20th a Friday, 2026-11-21 a Saturday.
  assert.deepEqual(stats.pagesByWeekday, [250, 50, 0, 0, 200, 40, 100]);
});

test("streaks count consecutive days", () => {
  assert.deepEqual(streaks([10, 11, 12], 12), [3, 3]);
  // Nothing read today yet: yesterday's streak still stands.
  assert.deepEqual(streaks([10, 11, 12], 13), [3, 3]);
  // A whole day missed: the current streak is gone, the record stays.
  assert.deepEqual(streaks([10, 11, 12], 14), [0, 3]);
  assert.deepEqual(streaks([1, 2, 3, 4, 9], 9), [1, 4]);
  assert.deepEqual(streaks([], 5), [0, 0]);
});

test("a yearly book goal tracks progress and pace", () => {
  const yearly = goal({ id: 1, kind: "BOOKS", target: 12, repeat: "YEARLY" });
  const progress = goalProgress(yearly, statBooks, statSessions, day("2026-11-22"), utcZone);
  assert.equal(progress.start, day("2026-01-01"));
  assert.equal(progress.end, day("2026-12-31"));
  assert.equal(progress.done, 2);
  assert.equal(progress.daysLeft, 40);
  assert.equal(progress.reached, false);
  // 2 of 12 with the year almost over.
  assert.equal(progress.ahead, false);
  assert.equal(progress.perDay, 0.25);
});

test("page and time goals use their own periods", () => {
  const today = day("2026-11-22"); // a Sunday
  const weekly = goal({ id: 2, kind: "PAGES", target: 30, repeat: "WEEKLY" });
  const week = goalProgress(weekly, statBooks, statSessions, today, utcZone);
  assert.equal(week.start, day("2026-11-16"));
  assert.equal(week.end, day("2026-11-22"));
  assert.equal(week.done, 40);
  assert.equal(week.reached, true);

  const once = goal({ id: 3, kind: "MINUTES", target: 600, startDay: day("2026-03-01"), endDay: day("2026-03-31") });
  const march = goalProgress(once, statBooks, statSessions, today, utcZone);
  assert.equal(march.done, 180);
  assert.equal(march.daysLeft, 0);
  assert.equal(march.perDay, null);

  const daily = goal({ id: 4, kind: "PAGES", target: 20, repeat: "DAILY" });
  assert.equal(goalProgress(daily, statBooks, statSessions, today, utcZone).done, 0);
  assert.equal(goalProgress(daily, statBooks, statSessions, day("2026-11-21"), utcZone).done, 40);

  const monthly = goal({ id: 5, kind: "BOOKS", target: 2, repeat: "MONTHLY" });
  const month = goalProgress(monthly, statBooks, statSessions, day("2026-03-15"), utcZone);
  assert.equal(month.start, day("2026-03-01"));
  assert.equal(month.end, day("2026-03-31"));
  assert.equal(month.done, 2);
  assert.equal(month.fraction, 1);
});

test("names with a mark stand where people look for them", () => {
  // The same list as in the app.
  const titles = ["Zorn", "\u00dcber allem", "Apfel", "Oase", "\u00c4hren", "Ubik", "\u00d6sterreich", "Der \u00c4rger", "The Zoo", "\u00e9toile", "Ende"];
  const sorted = (language: string) => sortBooks(titles.map((title, i) => book({ id: i + 1, title })), "TITLE", language).map((b) => b.title);
  const wanted = ["\u00c4hren", "Apfel", "Der \u00c4rger", "Ende", "\u00e9toile", "Oase", "\u00d6sterreich", "\u00dcber allem", "Ubik", "The Zoo", "Zorn"];
  assert.deepEqual(sorted("de"), wanted);
  assert.deepEqual(sorted("en"), wanted);
  // By the surname, and a book without an author at the end.
  const people = ["Emine Sevgi \u00d6zdamar", "", "Mario Puzo", "Ivan Olbracht", "Juli Zeh"].map((authors, i) => book({ id: i + 1, title: `Book ${i}`, authors }));
  assert.deepEqual(sortBooks(people, "AUTHOR", "de").map((b) => b.authors), ["Ivan Olbracht", "Emine Sevgi \u00d6zdamar", "Mario Puzo", "Juli Zeh", ""]);
  // Books by the same author stand by their titles, and so do books with as many stars.
  const same = [book({ id: 1, title: "Zorn", authors: "A B", rating: 4 }), book({ id: 2, title: "\u00c4hren", authors: "A B", rating: 4 }), book({ id: 3, title: "Mitte", authors: "A B", rating: 5 })];
  assert.deepEqual(sortBooks(same, "AUTHOR", "de").map((b) => b.id), [2, 3, 1]);
  assert.deepEqual(sortBooks(same, "RATING", "de").map((b) => b.id), [3, 2, 1]);
});

test("a book is found by the number on its back and without the marks of its name", () => {
  const reader = book({ id: 1, title: "Der Vorleser", subtitle: "Roman", authors: "Bernhard Schlink", isbn: "9783257229530" });
  const marquez = book({ id: 2, title: "Cien a\u00f1os de soledad", authors: "Gabriel Garc\u00eda M\u00e1rquez" });
  const boell = book({ id: 3, title: "Ansichten eines Clowns", authors: "Heinrich Bo\u0308ll" });
  const found = (query: string) => [reader, marquez, boell].filter((b) => matchesQuery(b, query)).map((b) => b.id);
  for (const query of ["978-3-257-22953-0", "9783257229530", "978 3 257 22953 0", "3-257-22953-4", "3257229534", "97832572", "vorleser 978"]) assert.deepEqual(found(query), [1], query);
  assert.deepEqual(found("978-3-16-148410-0"), []);
  for (const query of ["marquez", "M\u00e1rquez", "garcia a\u00f1os", "SOLEDAD"]) assert.deepEqual(found(query), [2], query);
  for (const query of ["b\u00f6ll", "boll", "Bo\u0308ll clowns"]) assert.deepEqual(found(query), [3], query);
  // Every word has to be there, and no word goes from one line over into the next.
  assert.deepEqual(found("vorleser clowns"), []);
  assert.deepEqual(found("vorleserroman"), []);
  assert.deepEqual(found("  "), [1, 2, 3]);
});

test("the shelf of a friend stands in the order of one's own", () => {
  const books = ["Zorn", "The Hobbit", "Ähren", "Emma"].map((title) => ({ title }));
  assert.deepEqual(inOrderOfTitles(books, "de").map((b) => b.title), ["Ähren", "Emma", "The Hobbit", "Zorn"]);
  assert.deepEqual(inOrder(new Set(["Zug", "Östlich", "Ostern"]), "de"), ["Ostern", "Östlich", "Zug"]);
});

test("a book that is read a second time still counts for the year it was finished in", () => {
  const again = book({ id: 1, title: "Dune", pageCount: 600, status: "READING", readCount: 1, startedOn: day("2026-11-20"), finishedOn: day("2026-03-10") });
  const today = day("2026-11-22");
  const stats = computeStats([again], [], 0, today, utcZone);
  assert.deepEqual([stats.thisYear.booksFinished, stats.thisYear.pagesRead], [1, 600]);
  // Put back among the unread ones another day: it was read all the same, with its pages.
  const back = computeStats([{ ...again, status: "NONE" }], [], 0, today, utcZone);
  assert.deepEqual([back.thisYear.booksFinished, back.thisYear.pagesRead], [1, 600]);
  const pages = goal({ kind: "PAGES", target: 1000, repeat: "YEARLY" });
  assert.equal(goalProgress(pages, [again], [], today, utcZone).done, 600);
  // Read with the timer this time: these pages come to those of the first reading.
  const timed = [session({ id: 1, bookId: 1, startedAt: at("2026-11-21"), startPage: 0, endPage: 20 }), session({ id: 2, bookId: 1, startedAt: at("2027-01-03"), startPage: 20, endPage: 50 })];
  const counted = computeStats([again], timed, 0, day("2027-01-06"), utcZone);
  assert.deepEqual([counted.lastYear.pagesRead, counted.thisYear.pagesRead], [620, 30]);
  assert.equal(daySummaries([again], timed, utcZone).get(day("2026-03-10"))?.pages, 600);
  // What was logged of the reading that was finished is a part of its pages.
  const first = [session({ id: 1, bookId: 1, startedAt: at("2026-03-09"), startPage: 0, endPage: 100 })];
  assert.equal(computeStats([again], first, 0, today, utcZone).thisYear.pagesRead, 600);
  // Never finished is never counted, whatever day stands in it.
  assert.equal(computeStats([{ ...again, readCount: 0 }], [], 0, today, utcZone).thisYear.pagesRead, 0);
});

// The app is held against the same numbers (DiaryTest.aFinishedBookCountsWithAllItsPages).
test("a finished book counts with all its pages, however much of it was logged", () => {
  const emma = book({ id: 1, title: "Emma", pageCount: 300, status: "READ", readCount: 1, startedOn: day("2026-11-01"), finishedOn: day("2026-11-20") });
  const momo = { ...emma, format: "AUDIOBOOK" as const, pageCount: 600 };
  const log = (...all: [string, number, number, number?][]) => all.map(([date, startPage, endPage, minutes = 0], i) => session({ id: i + 1, bookId: 1, startedAt: at(date), startPage, endPage, minutes }));
  const said = (read: Book, sessions: ReadingSession[], kind: "PAGES" | "MINUTES" = "PAGES") => {
    const days = daySummaries([read], sessions, utcZone);
    const amount = (each: { pages: number; minutes: number }) => (kind === "PAGES" ? each.pages : each.minutes);
    const stats = computeStats([read], sessions, 0, day("2026-12-26"), utcZone);
    const done = goalProgress(goal({ kind, target: 1000, repeat: "YEARLY" }), [read], sessions, day("2026-12-26"), utcZone).done;
    const year = recap([read], sessions, [], day("2026-01-01"), day("2026-12-31"), utcZone);
    // The ledger, a goal, the look back and the calendar all say the same.
    assert.deepEqual([done, amount(year)], [kind === "PAGES" ? stats.thisYear.pagesRead : stats.thisYear.minutesRead, done]);
    const all = Array.from(days.values()).sort((a, b) => a.day - b.day);
    assert.equal(milestones([read], sessions, 0, day("2026-12-26"), utcZone).find((each) => each.category === "PAGES")?.value, all.reduce((sum, each) => sum + each.pages, 0));
    return all.map((each) => [toIsoDate(each.day), amount(each), kind === "PAGES" ? each.restPages : each.restMinutes]);
  };
  // Nothing was logged, or the first evening only.
  assert.deepEqual(said(emma, []), [["2026-11-20", 300, 300]]);
  assert.deepEqual(said(emma, log(["2026-11-02", 0, 20])), [["2026-11-02", 20, 0], ["2026-11-20", 280, 280]]);
  // All of it, and a part of it twice: the last day is never less than nothing.
  assert.deepEqual(said(emma, log(["2026-11-02", 0, 200], ["2026-11-20", 200, 300])), [["2026-11-02", 200, 0], ["2026-11-20", 100, 0]]);
  assert.deepEqual(said(emma, log(["2026-11-02", 0, 200], ["2026-11-20", 100, 300])), [["2026-11-02", 200, 0], ["2026-11-20", 200, 0]]);
  // Logged only after it was read, with and without a first day.
  for (const startedOn of [emma.startedOn, null]) assert.deepEqual(said({ ...emma, startedOn }, log(["2026-12-10", 100, 105])), [["2026-11-20", 295, 295], ["2026-12-10", 5, 0]]);
  // A second reading that was only ticked off. What was logged of the first one are the pages of that one.
  assert.deepEqual(said({ ...emma, readCount: 2 }, log(["2025-03-01", 0, 150], ["2025-03-02", 150, 300])), [["2025-03-01", 150, 0], ["2025-03-02", 150, 0], ["2026-11-20", 300, 300]]);
  // Two hours of an audiobook in 80 minutes, and half an hour of which nobody knows where it was.
  assert.deepEqual(said(momo, log(["2026-11-02", 0, 120, 80], ["2026-11-03", 0, 0, 30]), "MINUTES"), [["2026-11-02", 80, 0], ["2026-11-03", 30, 0], ["2026-11-20", 450, 450]]);
});

test("goals stand with the newest first, and a goal that has not begun is not cheered on", () => {
  const set = (id: number, createdAt: number, archived = false) => goal({ id, target: 2, createdAt, archived });
  assert.deepEqual(openGoals([set(1, 100), set(2, 200), set(3, 300, true), set(4, 400), set(5, 400)]).map((each) => each.id), [5, 4, 2, 1]);
  const january = goal({ target: 2, startDay: day("2027-01-01"), endDay: day("2027-01-31") });
  assert.equal(toGo(goalProgress(january, [], [], day("2026-12-20"), utcZone)), null);
  assert.equal(toGo(goalProgress(january, [], [], day("2027-01-01"), utcZone)), 2);
});

test("a percentage is neither all before the end nor nothing after the beginning", () => {
  for (const done of [29, 53, 57, 58, 59]) assert.equal(percentOf(done, 100), done);
  assert.deepEqual([percentOf(0, 900), percentOf(1, 900), percentOf(17, 900), percentOf(899, 900), percentOf(900, 900), percentOf(1_000, 900)], [0, 1, 1, 99, 100, 100]);
  assert.equal(percentOf(5, 0), 0);
  assert.equal(percentOf(99_999_999, 100_000_000), 99);
});

test("only days that are over put a goal behind", () => {
  const daily = goal({ kind: "PAGES", target: 30, repeat: "DAILY" });
  const morning = goalProgress(daily, [], [], day("2026-11-22"), utcZone);
  assert.deepEqual([morning.done, morning.timeFraction, morning.ahead, morning.daysLeft], [0, 0, true, 1]);
  const once = goal({ kind: "BOOKS", target: 10, repeat: "ONCE", startDay: 100, endDay: 109 });
  const on = (today: number) => goalProgress(once, [], [], today, utcZone);
  assert.deepEqual([on(100).timeFraction, on(100).ahead], [0, true]);
  assert.deepEqual([on(101).timeFraction, on(101).ahead], [0.1, false]);
  // On the last day there is still a day to read, and after it none.
  assert.deepEqual([on(109).timeFraction, on(109).daysLeft], [0.9, 1]);
  assert.deepEqual([on(110).timeFraction, on(110).daysLeft, on(110).perDay], [1, 0, null]);
});

test("a goal that has not begun has all of its days, and nobody is behind with it", () => {
  const later = goal({ kind: "BOOKS", target: 5, repeat: "ONCE", startDay: 200, endDay: 209 });
  const before = goalProgress(later, [], [], 150, utcZone);
  assert.deepEqual([before.begun, before.daysLeft, before.timeFraction, before.ahead], [false, 10, 0, true]);
  assert.deepEqual(goalHint(before), { kind: "book_every", days: 2 });
  assert.equal(goalProgress(later, [], [], 200, utcZone).begun, true);
  assert.equal(goalProgress(goal({ target: 3, repeat: "MONTHLY" }), [], [], 150, utcZone).begun, true);
});

test("what it takes to reach a goal is said as people say it", () => {
  const hint = (kind: "BOOKS" | "PAGES" | "MINUTES", target: number, days: number) => goalHint(goalProgress(goal({ kind, target, repeat: "ONCE", startDay: 1, endDay: days }), [], [], 1, utcZone));
  assert.deepEqual(hint("BOOKS", 1, 7), { kind: "book_every", days: 7 });
  assert.deepEqual(hint("BOOKS", 3, 7), { kind: "book_every", days: 2 });
  // Not "a book every 1 days", and not "1 books a day".
  assert.deepEqual(hint("BOOKS", 5, 7), { kind: "book_daily" });
  assert.deepEqual(hint("BOOKS", 7, 7), { kind: "book_daily" });
  assert.deepEqual(hint("BOOKS", 8, 7), { kind: "per_day", amount: 2 });
  assert.deepEqual(hint("PAGES", 7, 7), { kind: "per_day", amount: 1 });
  assert.deepEqual(hint("MINUTES", 100, 7), { kind: "per_day", amount: 15 });
  assert.equal(goalHint(goalProgress(goal({ target: 1, repeat: "ONCE", startDay: 1, endDay: 2 }), [], [], 5, utcZone)), null);
});
