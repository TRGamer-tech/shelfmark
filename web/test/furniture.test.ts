// The furniture of the pages: the books of a year in their months, the type case of the calendar,
// the ledger, the seals and the card catalogue. The app has the same cases.

import assert from "node:assert/strict";
import { test } from "node:test";
import { HATCH, chance, hatched } from "../src/lib/byhand.ts";
import { utcZone, weekdayOf } from "../src/lib/dates.ts";
import { cardsOf, drawerRows } from "../src/lib/drawers.ts";
import type { MilestoneCategory } from "../src/lib/insights.ts";
import { MILESTONE_CATEGORIES, MILESTONE_TIERS, daySummaries, milestone } from "../src/lib/insights.ts";
import { TALLY_MOST, goalMark, goalWord, ledgerRows, ledgerTime } from "../src/lib/ledger.ts";
import type { Book } from "../src/lib/model.ts";
import { sealNumber, sealSize, sealsOf } from "../src/lib/seals.ts";
import type { SpineMeasure } from "../src/lib/shelf.ts";
import { spineLook, spineStyle } from "../src/lib/shelf.ts";
import { computeStats, goalProgress } from "../src/lib/stats.ts";
import { HOLE_WEEKS, booksOfDay, glowOf, monthSum, strengthOf, weeksOf, yearHoles } from "../src/lib/typecase.ts";
import { LYING_TITLE, STACK_HIGH, STACK_MOST, STACK_SHIFT, booksOfYear, lyingPiece, lyingTitle, stackOf, thicknessOf } from "../src/lib/yearcase.ts";
import { at, book, day, goal, session } from "./helpers.ts";

const close = (actual: number, wanted: number, what?: string) => assert.ok(Math.abs(actual - wanted) < 0.001, `${what ?? ""} ${actual} instead of ${wanted}`);

// ---- chance ----

test("chance is the same for the same id, everywhere", () => {
  // |hash("7")| is 55, so the row starts with 56.
  const next = chance("7");
  close(next(), (56 * 16807) / 2147483647);
  close(next(), ((56 * 16807 * 16807) % 2147483647) / 2147483647);
  const row = (id: string) => {
    const one = chance(id);
    return Array.from({ length: 200 }, one);
  };
  assert.deepEqual(row("Dune"), row("Dune"));
  assert.notDeepEqual(row("Dune"), row("Emma"));
  const all = [...row("Dune"), ...row("Emma"), ...row("1795400000000123")];
  assert.ok(all.every((r) => r > 0 && r < 1));
  const mean = all.reduce((a, b) => a + b, 0) / all.length;
  assert.ok(mean > 0.4 && mean < 0.6, `the mean is ${mean}`);
  // The hash that is furthest from 0 on the JVM has no positive twin there. It must not stop the row either.
  assert.ok(row("polygenelubricants").every((r) => r > 0 && r < 1));
});

test("a hatched column stays within its outline, but for the slips of the hand", () => {
  const { outline, strokes } = hatched("pages", [{ x: 10, wide: 12, high: 40 }, { x: 30, wide: 12, high: 0 }, { x: 50, wide: 12, high: 5 }], 100);
  const points = (path: string) => Array.from(path.matchAll(/[ML]([\d.-]+) ([\d.-]+)/g), (m) => [Number(m[1]), Number(m[2])]);
  // Three strokes for each of the two columns that have a height.
  assert.equal(outline.match(/M/g)!.length, 6);
  assert.ok(strokes.match(/M/g)!.length > 15);
  for (const [x, y] of [...points(outline), ...points(strokes)]) {
    const first = x >= 10 - HATCH.miss - 0.05 && x <= 22 + HATCH.miss + 0.05 && y >= 60 - HATCH.miss - 0.05;
    const last = x >= 50 - HATCH.miss - 0.05 && x <= 62 + HATCH.miss + 0.05 && y >= 95 - HATCH.miss - 0.05;
    assert.ok((first || last) && y <= 100 + HATCH.miss + 0.05, `${x}, ${y}`);
  }
  // Every stroke rises to the right.
  const ends = points(strokes);
  for (let i = 0; i < ends.length; i += 2) if (Math.abs(ends[i][1] - ends[i + 1][1]) > 3) assert.ok(ends[i + 1][0] > ends[i][0] && ends[i + 1][1] < ends[i][1]);
  assert.deepEqual(hatched("pages", [{ x: 0, wide: 9, high: 9 }], 20), hatched("pages", [{ x: 0, wide: 9, high: 9 }], 20));
});

// ---- the year ----

/** The spines of the pieces: six in cloth, six in leather. */
const THICK = [6.2, 8.5, 11.2, 14.5, 18.5, 24, 6.2, 8.5, 11.2, 14.5, 18.5, 24];
const CLOTH = ["Dune", "Emma", "Momo", "Krabat", "Heidi", "Babel", "Faust", "Medea", "Walden", "Solaris", "Ulysses", "Tschick"].find((title) => spineStyle(title) === "cloth")!;
const LEATHER = ["Dune", "Emma", "Momo", "Krabat", "Heidi", "Babel", "Faust", "Medea", "Walden", "Solaris", "Ulysses", "Tschick"].find((title) => spineStyle(title) === "leather")!;

test("a book is as thick as its pages, and a book nobody counted is of the third kind", () => {
  const cases: [number, number][] = [[1, 0], [149, 0], [150, 1], [249, 1], [250, 2], [399, 2], [400, 3], [549, 3], [550, 4], [749, 4], [750, 5], [5000, 5], [0, 2], [-1, 2]];
  for (const [pages, thick] of cases) assert.equal(thicknessOf(pages), thick, `${pages} pages`);
});

test("a book lies there in the material of its spine: leather, or cloth for all the others", () => {
  assert.equal(lyingPiece({ title: CLOTH, pageCount: 300 }), 2);
  assert.equal(lyingPiece({ title: LEATHER, pageCount: 300 }), 8);
  assert.equal(lyingPiece({ title: LEATHER, pageCount: 900 }), 11);
  const seen = new Set<string>();
  for (let i = 0; i < 200; i++) {
    const title = `Book ${i}`;
    seen.add(spineStyle(title));
    assert.equal(lyingPiece({ title, pageCount: 100 }), spineStyle(title) === "leather" ? 6 : 0, title);
  }
  assert.equal(seen.size, 4);
});

test("every book the statistics count lies in the month it was finished in, the first one at the bottom", () => {
  const books = [
    book({ id: 5, title: "Late", status: "READ", finishedOn: day("2026-03-30"), addedAt: 1 }),
    book({ id: 4, title: "Same day, came later", status: "READ", finishedOn: day("2026-03-02"), addedAt: 30 }),
    book({ id: 9, title: "Same day, came first", status: "READ", finishedOn: day("2026-03-02"), addedAt: 20 }),
    // Read once and being read again: it was finished all the same.
    book({ id: 6, title: "Again", status: "READING", readCount: 1, finishedOn: day("2026-01-01") }),
    book({ id: 7, title: "New Year's Eve", status: "READ", finishedOn: day("2026-12-31") }),
    book({ id: 1, title: "The year before", status: "READ", finishedOn: day("2025-12-31") }),
    book({ id: 2, title: "Given up", status: "ABANDONED", finishedOn: day("2026-05-05") }),
    book({ id: 3, title: "No date", status: "READ" }),
  ];
  const months = booksOfYear(books, 2026);
  assert.deepEqual(
    months.map((month) => month.map((b) => b.title)),
    [["Again"], [], ["Same day, came first", "Same day, came later", "Late"], [], [], [], [], [], [], [], [], ["New Year's Eve"]],
  );
  assert.deepEqual(
    months.map((month) => month.length),
    computeStats(books, [], 0, day("2026-12-31"), utcZone).thisYear.booksPerMonth,
  );
});

test("the books of a month lie one on the other, each a little out of line", () => {
  const books = [book({ id: 1, title: CLOTH, pageCount: 300 }), book({ id: 2, title: LEATHER, pageCount: 800 }), book({ id: 3, title: CLOTH, pageCount: 90 })];
  const stack = stackOf(books, THICK);
  assert.deepEqual(stack.books, books);
  assert.equal(stack.more, 0);
  assert.equal(stack.press, 1);
  assert.deepEqual(
    stack.drawn.map((lying) => [lying.piece, lying.up, lying.thick].map((v) => Math.round(v * 10) / 10)),
    [
      [2, 0, 11.2],
      [11, 11.2, 24],
      [0, 35.2, 6.2],
    ],
  );
  close(stack.high, 41.4);
  assert.deepEqual(stack.drawn[1].look, spineLook(LEATHER));
  // The books of a small library have the ids 1, 2, 3: they must not all stick out to the same side.
  const shifts = Array.from({ length: 60 }, (_, i) => stackOf([book({ id: i + 1, title: "A" })], THICK).drawn[0].shift);
  assert.ok(shifts.every((shift) => Math.abs(shift) <= STACK_SHIFT));
  assert.ok(shifts.filter((shift) => shift > 0.5).length > 12 && shifts.filter((shift) => shift < -0.5).length > 12, `${shifts}`);
  close(shifts[0], (((50 * 16807 * 16807) % 2147483647) / 2147483647) * 2 * STACK_SHIFT - STACK_SHIFT);
  const none = stackOf([], THICK);
  assert.deepEqual([none.drawn.length, none.more, none.high], [0, 0, 0]);
});

test("a stack that is too high is pressed together, and what does not fit any more is a number", () => {
  const thickOnes = (count: number) => Array.from({ length: count }, (_, i) => book({ id: i + 1, title: CLOTH, pageCount: 1000 }));
  // 3 x 24 fits, 4 x 24 is 4 too high.
  assert.equal(stackOf(thickOnes(3), THICK).press, 1);
  const four = stackOf(thickOnes(4), THICK);
  close(four.press, 92 / 96);
  close(four.high, STACK_HIGH);
  close(four.drawn[3].up, 69);
  assert.ok(four.drawn.every((lying) => Math.abs(lying.thick - 23) < 0.001));
  const full = stackOf(thickOnes(STACK_MOST), THICK);
  assert.deepEqual([full.drawn.length, full.more], [14, 0]);
  const many = stackOf(thickOnes(40), THICK);
  assert.deepEqual([many.drawn.length, many.more, many.books.length], [14, 26, 40]);
  close(many.high, STACK_HIGH);
  // The first ones are drawn: they lie at the bottom.
  assert.deepEqual(many.drawn.map((lying) => lying.book.id), Array.from({ length: 14 }, (_, i) => i + 1));
  // Thin ones need no pressing, however many there are.
  assert.equal(stackOf(Array.from({ length: 14 }, (_, i) => book({ id: i, title: CLOTH, pageCount: 100 })), THICK).press, 1);
});

test("the title of a lying book is as large as its spine allows, and never wider than its place", () => {
  // Every letter is half as wide as high.
  const measure: SpineMeasure = (text, size) => text.length * size * 0.5;
  const long = 47;
  const room = long * LYING_TITLE.room;
  const short = lyingTitle("Emma", 11.2, long, measure);
  assert.equal(short.text, "Emma");
  close(short.size, 11.2 * LYING_TITLE.high);
  // On a thick book the letters stop growing wider and become taller.
  const folio = lyingTitle("Ulysses", 24, long, measure);
  assert.equal(folio.size, LYING_TITLE.most);
  close(folio.size * folio.stretch, 24 * LYING_TITLE.tall);
  assert.ok(folio.stretch > 1.5 && short.stretch < 1);
  // A long one gets smaller first.
  const longer = lyingTitle("Die Verwandlung", 11.2, long, measure);
  assert.equal(longer.text, "Die Verwandlung");
  close(measure(longer.text, longer.size, "title"), room);
  // And then shorter.
  const cut = lyingTitle("Harry Potter und der Gefangene von Askaban", 24, long, measure);
  assert.equal(cut.size, LYING_TITLE.least);
  assert.ok(cut.text.startsWith("Harry Potter") && cut.text.endsWith("\u2026"));
  assert.ok(measure(cut.text, cut.size, "title") <= room);
  // In a stack that is pressed flat the letters are smaller than that, but the title is still there.
  const flat = lyingTitle("Emma", 1.7, long, measure);
  assert.deepEqual([flat.text, Math.round(flat.size * 100) / 100], ["Emma", 0.94]);
});

// ---- the calendar ----

test("the weeks of a month begin on Monday, four to six of them", () => {
  const numbers = (year: number, month: number) => {
    const first = day(`${year}-${String(month).padStart(2, "0")}-01`);
    return weeksOf(year, month).map((week) => week.map((d) => (d === null ? 0 : d - first + 1)));
  };
  // The month of the picture.
  assert.deepEqual(numbers(2026, 12), [
    [0, 1, 2, 3, 4, 5, 6],
    [7, 8, 9, 10, 11, 12, 13],
    [14, 15, 16, 17, 18, 19, 20],
    [21, 22, 23, 24, 25, 26, 27],
    [28, 29, 30, 31, 0, 0, 0],
  ]);
  // A February that begins on a Monday, and an August that begins on a Saturday.
  assert.equal(numbers(2027, 2).length, 4);
  assert.deepEqual(numbers(2026, 8)[0], [0, 0, 0, 0, 0, 1, 2]);
  assert.deepEqual(numbers(2026, 8)[5], [31, 0, 0, 0, 0, 0, 0]);
  for (let month = 1; month <= 12; month++) {
    for (const week of weeksOf(2024, month)) week.forEach((d, i) => assert.ok(d === null || weekdayOf(d) === i + 1));
  }
});

const read = (id: number, date: string, pages: number, minutes = 0) => session({ id, bookId: 1, startedAt: at(date), startPage: 0, endPage: pages, minutes });
const dune = book({ id: 1, title: "Dune", status: "READING", pageCount: 600 });
const heidi = book({ id: 2, title: "Heidi", status: "READ", finishedOn: day("2026-12-06") });

test("a compartment is as bright as the day was, and never too dark to see the book", () => {
  const days = daySummaries([dune, heidi], [read(1, "2026-12-01", 20), read(2, "2026-12-02", 80), read(3, "2026-12-02", 20, 45), read(4, "2026-11-30", 400)], utcZone);
  const sum = monthSum(days, 2026, 12);
  // The day before the month does not count, however much was read on it.
  assert.deepEqual(sum, { pages: 120, minutes: 45, finished: 1, most: 100 });
  close(glowOf(days.get(day("2026-12-02")), sum.most), 1);
  close(glowOf(days.get(day("2026-12-01")), sum.most), 0.35 + 0.65 * 0.2);
  // Only marked as finished: lit, without an amount.
  close(glowOf(days.get(day("2026-12-06")), sum.most), 0.35);
  assert.equal(glowOf(undefined, sum.most), 0);
  // A month in which nothing but that happened.
  close(glowOf(days.get(day("2026-12-06")), 0), 0.35);
  assert.deepEqual(monthSum(days, 2026, 10), { pages: 0, minutes: 0, finished: 0, most: 0 });
});

test("a day shows the books that are still there", () => {
  const days = daySummaries([dune, heidi], [read(1, "2026-12-06", 20)], utcZone);
  const here = new Map<number, Book>([[1, dune], [2, heidi]]);
  assert.deepEqual(booksOfDay(days.get(day("2026-12-06")), here).map((b) => b.title), ["Dune", "Heidi"]);
  here.delete(1);
  assert.deepEqual(booksOfDay(days.get(day("2026-12-06")), here).map((b) => b.title), ["Heidi"]);
  assert.deepEqual(booksOfDay(undefined, here), []);
});

test("the holes of the year have four strengths, a quarter of the most each", () => {
  const cases: [number, number][] = [[0, 0], [1, 1], [25, 1], [26, 2], [50, 2], [51, 3], [75, 3], [76, 4], [100, 4]];
  for (const [amount, strength] of cases) assert.equal(strengthOf(amount, 100), strength, `${amount} of 100`);
  assert.deepEqual([1, 2, 3].map((amount) => strengthOf(amount, 3)), [2, 3, 4]);
  assert.equal(strengthOf(0, 0), 0);
});

test("the year has a hole for every day, in the column of its week", () => {
  const days = daySummaries([dune], [read(1, "2026-01-01", 100), read(2, "2026-12-31", 20), read(3, "2025-12-31", 900)], utcZone);
  const { holes, reading } = yearHoles(2026, days);
  assert.equal(holes.length, 365);
  assert.equal(reading, 2);
  // 2026 began on a Thursday and ended on one, in the last column of the furniture.
  assert.deepEqual(holes[0], { week: 0, weekday: 3, strength: 4 });
  assert.deepEqual(holes[4], { week: 1, weekday: 0, strength: 0 });
  assert.deepEqual(holes[364], { week: HOLE_WEEKS - 1, weekday: 3, strength: 1 });
  // Nothing read at all: all dark.
  const dark = yearHoles(2023, days);
  assert.equal(dark.reading, 0);
  assert.ok(dark.holes.every((hole) => hole.strength === 0));
  // A leap year that begins on a Sunday needs one hole more than the furniture has columns for.
  assert.deepEqual(yearHoles(2012, days).holes[365], { week: HOLE_WEEKS, weekday: 0, strength: 0 });
  for (let year = 1995; year <= 2045; year++) {
    const beyond = yearHoles(year, days).holes.filter((hole) => hole.week >= HOLE_WEEKS).length;
    assert.equal(beyond, [2012, 2040].includes(year) ? 1 : 0, `${year}`);
  }
});

// ---- the ledger ----

test("the ledger has this year beside the last one", () => {
  const books = [
    book({ id: 1, title: "A", status: "READING", pageCount: 600 }),
    book({ id: 2, title: "B", status: "READ", finishedOn: day("2025-05-04"), pageCount: 90 }),
    book({ id: 3, title: "C", status: "READ", finishedOn: day("2026-03-02"), pageCount: 0 }),
  ];
  const sessions = [
    read(1, "2025-12-29", 10, 60),
    read(2, "2025-12-30", 10, 60),
    read(3, "2025-12-31", 10, 60),
    read(4, "2026-01-01", 10, 60),
    read(5, "2026-03-01", 40, 60),
  ];
  const stats = computeStats(books, sessions, 0, day("2026-03-02"), utcZone);
  const rows = new Map(ledgerRows(stats).map((row) => [row.key, [row.now, row.before]]));
  assert.deepEqual(Array.from(rows.keys()), ["books", "pages", "time", "sessions", "streak", "record"]);
  assert.deepEqual(rows.get("books"), [1, 1]);
  assert.deepEqual(rows.get("pages"), [50, 120]);
  assert.deepEqual(rows.get("time"), [120, 180]);
  assert.deepEqual(rows.get("sessions"), [2, 3]);
  // On the first and the second of March something was read. The four days over New Year are the record; three of them belong to last year.
  assert.deepEqual(rows.get("streak"), [2, 3]);
  assert.deepEqual(rows.get("record"), [4, null]);
  // Nobody who begins this year is shown a column of zeros.
  const fresh = ledgerRows(computeStats(books.slice(2), sessions.slice(3), 0, day("2026-03-02"), utcZone));
  assert.ok(fresh.every((row) => row.before === null));
});

test("a long time is written in whole hours, a short one with its minutes", () => {
  assert.deepEqual(ledgerTime(0), { hours: 0, minutes: 0 });
  assert.deepEqual(ledgerTime(145), { hours: 2, minutes: 25 });
  assert.deepEqual(ledgerTime(599), { hours: 9, minutes: 59 });
  assert.deepEqual(ledgerTime(600), { hours: 10, minutes: null });
  assert.deepEqual(ledgerTime(148 * 60 + 59), { hours: 148, minutes: null });
});

test("a small goal is counted in tally marks, a large one is a bar, and the last three books are announced", () => {
  const finished = (count: number) => Array.from({ length: count }, (_, i) => book({ id: i + 1, title: `${i}`, status: "READ", finishedOn: day("2026-02-01") }));
  const progress = (target: number, done: number, kind: "BOOKS" | "PAGES" = "BOOKS", today = "2026-12-26") => goalProgress(goal({ kind, target, repeat: "YEARLY" }), finished(done), [], day(today), utcZone);
  assert.equal(goalMark(progress(24, 23)), "tally");
  assert.equal(goalMark(progress(TALLY_MOST, 30)), "tally");
  assert.equal(goalMark(progress(TALLY_MOST + 1, 3)), "bar");
  assert.equal(goalMark(progress(12, 31)), "number");
  assert.equal(goalMark(progress(5000, 0, "PAGES")), "bar");
  assert.equal(goalWord(progress(24, 20)), null);
  assert.deepEqual([21, 22, 23].map((done) => goalWord(progress(24, done))), ["toGo", "toGo", "toGo"]);
  assert.deepEqual([24, 25].map((done) => goalWord(progress(24, done))), ["reached", "reached"]);
  // Three pages are not three books.
  assert.equal(goalWord(progress(3, 0, "PAGES")), null);
  // Too late to cheer anybody on.
  const over = goalProgress(goal({ kind: "BOOKS", target: 3, repeat: "ONCE", startDay: day("2026-01-01"), endDay: day("2026-01-31") }), [], [], day("2026-12-26"), utcZone);
  assert.equal(goalWord(over), null);
});

// ---- the seals ----

test("a row has five seals, gold up to where the reader got, and the next one is among them", () => {
  const row = (category: MilestoneCategory, value: number) => sealsOf(milestone(category, value)).map(({ tier, gold }) => (gold ? tier : -tier));
  assert.deepEqual(row("BOOKS", 23), [1, 10, -25, -50, -100]);
  assert.deepEqual(row("BOOKS", 0), [-1, -10, -25, -50, -100]);
  assert.deepEqual(row("BOOKS", 99), [1, 10, 25, 50, -100]);
  // From here on the row moves with the reader.
  assert.deepEqual(row("BOOKS", 100), [10, 25, 50, 100, -250]);
  assert.deepEqual(row("BOOKS", 250), [25, 50, 100, 250, -500]);
  assert.deepEqual(row("BOOKS", 9999), [25, 50, 100, 250, 500]);
  assert.deepEqual(row("REVIEWS", 9), [1, -10, -25, -50, -100]);
  assert.deepEqual(row("REVIEWS", 100), [1, 10, 25, 50, 100]);
  for (const category of MILESTONE_CATEGORIES) {
    for (const value of [0, 1, 7, 40, 120, 700, 30_000, 1_000_000]) {
      const all = milestone(category, value);
      const seals = sealsOf(all);
      assert.equal(seals.length, 5, category);
      assert.ok(all.next === null || seals.some((seal) => seal.tier === all.next && !seal.gold), `${category} ${value}`);
      for (const seal of seals) assert.equal(seal.gold, value >= seal.tier);
    }
  }
});

test("the number on a seal fits into its ring", () => {
  assert.equal(sealNumber(1), "1");
  assert.equal(sealNumber(1000), "1000");
  assert.equal(sealNumber(10_000), "10\u202f000");
  assert.equal(sealNumber(100_000), "100\u202f000");
  assert.deepEqual(["1", "10", "100", "1000", "10\u202f000", "100\u202f000"].map(sealSize), [20, 20, 17, 13.5, 12, 10]);
  assert.ok(Object.values(MILESTONE_TIERS).flat().every((tier) => sealSize(sealNumber(tier)) >= 10));
});

// ---- the card catalogue ----

test("the drawers fill the cabinet row by row, and no row is the one above it", () => {
  const { above, below } = drawerRows(["none", "read", "wish", "abandoned"], ["a", "b", "c", "d", "e"], 1, 5);
  assert.deepEqual(above, [
    { pieces: [0], drawers: ["none", "read"] },
    { pieces: [1], drawers: ["wish", "abandoned"] },
  ]);
  assert.deepEqual(below, [
    { pieces: [2], drawers: ["a", "b"] },
    { pieces: [3], drawers: ["c", "d"] },
    { pieces: [4], drawers: ["e", null] },
    { pieces: [5], drawers: [null, null] },
    { pieces: [1], drawers: [null, null] },
  ]);
  // Lent and borrowed books have drawers of their own, once there are any.
  const more = drawerRows(["none", "read", "wish", "abandoned", "lent"], [], 1, 0);
  assert.deepEqual(more.above[2], { pieces: [3], drawers: ["lent", null] });
  // Without lists of one's own there is still a row to put a hint on.
  assert.deepEqual(more.below, [{ pieces: [2], drawers: [null, null] }]);
  const wide = drawerRows(["none", "read", "wish", "abandoned"], ["a", "b", "c", "d", "e"], 2, 1);
  assert.deepEqual(wide.above, [{ pieces: [0, 2], drawers: ["none", "read", "wish", "abandoned"] }]);
  assert.deepEqual(wide.below, [
    { pieces: [2, 0], drawers: ["a", "b", "c", "d"] },
    { pieces: [1, 3], drawers: ["e", null, null, null] },
  ]);
  const long = drawerRows([1, 2, 3, 4], Array.from({ length: 61 }, (_, i) => i), 2, 0);
  const rows = [...long.above, ...long.below];
  for (let i = 1; i < rows.length; i++) assert.ok(rows[i].pieces.every((piece, unit) => piece !== rows[i - 1].pieces[unit]), `row ${i}`);
  assert.deepEqual(long.below.flatMap((row) => row.drawers).filter((item) => item !== null).length, 61);
});

test("the box on top holds up to three of the books being read, the one last read in at the front", () => {
  const reading = (id: number, updatedAt: number) => book({ id, title: `${id}`, status: "READING", updatedAt });
  const books = [reading(1, 10), reading(2, 40), book({ id: 3, title: "3", status: "READ", updatedAt: 99 }), reading(4, 30), reading(5, 20)];
  assert.deepEqual(cardsOf(books).map((b) => b.id), [2, 4, 5]);
  assert.deepEqual(cardsOf(books.slice(0, 1)).map((b) => b.id), [1]);
  assert.deepEqual(cardsOf([]), []);
});
