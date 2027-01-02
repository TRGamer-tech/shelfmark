// The furniture of the pages: the books of a year in their months, the type case of the calendar,
// the ledger, the seals and the card catalogue. What both sides must answer is in
// tools/render/reference/furniture-cases.json, which the app is tested against as well.

import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { HATCH, hatched } from "../src/lib/byhand.ts";
import { toEpochDay, utcZone, weekdayOf } from "../src/lib/dates.ts";
import { cardsOf, drawerRows } from "../src/lib/drawers.ts";
import type { DaySummary, MilestoneCategory } from "../src/lib/insights.ts";
import { MILESTONE_CATEGORIES, MILESTONE_TIERS, daySummaries, milestone } from "../src/lib/insights.ts";
import { goalMark, ledgerRows, ledgerTime, spaced, toGo } from "../src/lib/ledger.ts";
import type { Book, GoalKind, ReadingStatus } from "../src/lib/model.ts";
import { sealSize, tierText } from "../src/lib/paper.ts";
import { PASS_ROWS, sealsOf } from "../src/lib/seals.ts";
import type { SpineMeasure } from "../src/lib/shelf.ts";
import { spineLook, spineStyle } from "../src/lib/shelf.ts";
import { SMALL_COVER, smallCoverText } from "../src/lib/smallcover.ts";
import type { YearStats } from "../src/lib/stats.ts";
import { computeStats, goalProgress } from "../src/lib/stats.ts";
import { HOLE_WEEKS, booksOfDay, glowOf, monthSum, strengthOf, weeksOf, yearHoles } from "../src/lib/typecase.ts";
import { LYING_TITLE, STACK_HIGH, STACK_MOST, STACK_SHIFT, booksOfYear, lyingPiece, lyingTitle, stackOf } from "../src/lib/yearcase.ts";
import { at, book, day, fixture, goal, session } from "./helpers.ts";

interface Cases {
  lying: { title: string; pages: number; piece: number }[];
  askew: { id: number; aside: number }[];
  year: { year: number; books: { id: number; title: string; pages: number; finishedOn: number | null; status: ReadingStatus; readCount: number }[]; months: number[][] };
  piles: { pages: number[]; pressed: number; feet: number[]; high: number; more: number }[];
  thick: number[];
  weeks: { year: number; month: number; rows: number[][] }[];
  glow: { amount: number; most: number; glow: number }[];
  strength: { amount: number; most: number; strength: number }[];
  holes: { year: number; lead: number; days: number; weeks: number; last: [number, number] }[];
  ledger: { now: Record<string, number>; before: Record<string, number>; streak: number; record: number; streakBefore: number; lines: [string, number, number | null][] }[];
  hours: { minutes: number; hours: number; left: number | null }[];
  goals: { kind: GoalKind; target: number; done: number; marks: string; reached: boolean; toGo: number | null }[];
  numbers: { number: number; text: string }[];
  rows: MilestoneCategory[];
  seals: { kind: MilestoneCategory; value: number; seals: [number, boolean][] }[];
  drawers: number[];
  titles: { title: string; thick: number; long: number; text: string; size: number; stretch: number }[];
  hatched: { id: string; columns: [number, number, number][]; base: number; outline: number[][]; strokes: number[][] }[];
  late: { kind: GoalKind; target: number; done: number; daysLeft: number; toGo: number | null }[];
  sealSizes: { text: string; size: number }[];
}

const cases = JSON.parse(fixture("furniture-cases.json")) as Cases;
const close = (actual: number, wanted: number, what = "", by = 0.001) => assert.ok(Math.abs(actual - wanted) <= by, `${what} ${actual} instead of ${wanted}`);

test("the copy of the shared cases is the original", () => {
  const original = fileURLToPath(new URL("../../tools/render/reference/furniture-cases.json", import.meta.url));
  if (existsSync(original)) assert.equal(fixture("furniture-cases.json"), readFileSync(original, "utf8"));
});

// ---- by hand ----

/** The strokes of a path, each from x, y to x, y. */
const strokesOf = (path: string) => Array.from(path.matchAll(/M(-?[\d.]+) (-?[\d.]+)L(-?[\d.]+) (-?[\d.]+)/g), (stroke) => stroke.slice(1).map(Number));

test("a chart is hatched like the one in the app, stroke by stroke", () => {
  for (const { id, columns, base, outline, strokes } of cases.hatched) {
    const drawn = hatched(id, columns.map(([x, wide, high]) => ({ x, wide, high })), base);
    for (const [path, wanted] of [[drawn.outline, outline], [drawn.strokes, strokes]] as [string, number[][]][]) {
      const all = strokesOf(path);
      assert.equal(all.length, wanted.length, id);
      all.forEach((stroke, i) => stroke.forEach((at, k) => close(at, wanted[i][k], `${id}, stroke ${i}`, 0.051)));
    }
  }
});

test("a hatched column stays within its outline, but for the slips of the hand", () => {
  const { outline, strokes } = hatched("pages", [{ x: 10, wide: 12, high: 40 }, { x: 30, wide: 12, high: 0 }, { x: 50, wide: 12, high: 5 }], 100);
  const points = (path: string) => strokesOf(path).flatMap(([x0, y0, x1, y1]) => [[x0, y0], [x1, y1]]);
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

/** How thick the spines of the pieces are: six in cloth, six in leather. */
const THICK = [...cases.thick, ...cases.thick];

test("a lying book is as thick as its pages, in cloth or in the leather of its spine", () => {
  for (const { title, pages, piece } of cases.lying) assert.equal(lyingPiece({ title, pageCount: pages }), piece, `${title}, ${pages} pages`);
  // A paperback and a jacket lie there in cloth.
  const seen = new Set<string>();
  for (let i = 0; i < 200; i++) {
    const title = `Book ${i}`;
    seen.add(spineStyle(title));
    assert.equal(lyingPiece({ title, pageCount: 100 }), spineStyle(title) === "leather" ? 6 : 0, title);
  }
  assert.equal(seen.size, 4);
});

test("every book the statistics count lies in the month it was finished in, the first one at the bottom", () => {
  const { year, books: given, months } = cases.year;
  const books = given.map(({ id, title, pages, finishedOn, status, readCount }) => book({ id, title, pageCount: pages, finishedOn, status, readCount }));
  // Whatever order they come in, they lie in the order they were finished.
  for (const shuffled of [books, books.slice().reverse(), books.slice().sort((a, b) => (a.title < b.title ? -1 : 1))]) {
    assert.deepEqual(
      booksOfYear(shuffled, year).map((month) => month.map((b) => b.id)),
      months,
    );
  }
  assert.deepEqual(
    computeStats(books, [], 0, toEpochDay(year, 12, 31), utcZone).thisYear.booksPerMonth,
    months.map((month) => month.length),
  );
  assert.deepEqual(booksOfYear(books, 2020).flat(), []);
});

test("the books of a month lie one on the other, pressed together where there are too many", () => {
  for (const { pages, pressed, feet, high, more } of cases.piles) {
    const books = pages.map((pageCount, i) => book({ id: i + 1, title: "Emma", pageCount }));
    const stack = stackOf(books, THICK);
    const what = `${pages}`;
    close(stack.press, pressed, what, 0.0002);
    close(stack.high, high, what, 0.01);
    assert.equal(stack.more, more, what);
    // The first ones are drawn, and a tap shows all of them.
    assert.deepEqual(stack.drawn.map((lying) => lying.book), books.slice(0, STACK_MOST));
    assert.deepEqual(stack.books, books);
    assert.equal(stack.drawn.length, feet.length, what);
    feet.forEach((foot, i) => close(stack.drawn[i].up, foot, what, 0.01));
    assert.ok(stack.high <= STACK_HIGH + 0.001);
  }
});

test("a lying book has the colour and the ink of its spine", () => {
  for (const title of ["Der Vorleser", "Momo", "Dune"]) assert.deepEqual(stackOf([book({ title })], THICK).drawn[0].look, spineLook(title));
});

test("nobody lays books down exactly one on the other", () => {
  const shift = (id: number) => stackOf([book({ id, title: "A" })], THICK).drawn[0].shift;
  for (const { id, aside } of cases.askew) close(shift(id), aside, `${id}`, 0.0002);
  // The books of a small library have the ids 1, 2, 3: they must not all stick out to the same side.
  const shifts = Array.from({ length: 60 }, (_, i) => shift(i + 1));
  assert.ok(shifts.every((aside) => Math.abs(aside) <= STACK_SHIFT));
  assert.ok(shifts.filter((aside) => aside > 0.7).length > 10 && shifts.filter((aside) => aside < -0.7).length > 10, `${shifts}`);
});

test("the title of a lying book is as large as its spine allows, and never wider than its place", () => {
  // Every letter is half as wide as high.
  const measure: SpineMeasure = (text, size) => text.length * size * 0.5;
  for (const { title, thick, long, text, size, stretch } of cases.titles) {
    const set = lyingTitle(title, thick, long, measure);
    assert.equal(set.text, text);
    close(set.size, size, title);
    close(set.stretch, stretch, title);
  }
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
  for (const { year, month, rows } of cases.weeks) {
    const first = toEpochDay(year, month, 1);
    assert.deepEqual(
      weeksOf(year, month).map((week) => week.map((d) => (d === null ? 0 : d - first + 1))),
      rows,
      `${year}-${month}`,
    );
  }
  for (let month = 1; month <= 12; month++) {
    for (const week of weeksOf(2024, month)) week.forEach((d, i) => assert.ok(d === null || weekdayOf(d) === i + 1));
  }
});

/** A day on which so many pages were read, and nothing else is known. */
const pagesOn = (number: number, pages: number): DaySummary => ({ day: number, pages, minutes: 0, sessions: 1, bookIds: [1], finishedIds: [], restPages: 0, restMinutes: 0 });

test("a compartment is as bright as the day was, and the holes of the year have four strengths", () => {
  for (const { amount, most, glow } of cases.glow) close(glowOf(pagesOn(0, amount), most), glow, `${amount} of ${most}`, 0.0002);
  assert.equal(glowOf(undefined, 40), 0);
  for (const { amount, most, strength } of cases.strength) assert.equal(strengthOf(amount, most), strength, `${amount} of ${most}`);
});

const read = (id: number, date: string, pages: number, minutes = 0) => session({ id, bookId: 1, startedAt: at(date), startPage: 0, endPage: pages, minutes });
const dune = book({ id: 1, title: "Dune", status: "READING", pageCount: 600 });
const heidi = book({ id: 2, title: "Heidi", status: "READ", finishedOn: day("2026-12-06") });

test("the label below the days sums up the month", () => {
  const days = daySummaries([dune, heidi], [read(1, "2026-12-01", 20), read(2, "2026-12-02", 80), read(3, "2026-12-02", 20, 45), read(4, "2026-11-30", 400)], utcZone);
  // The day before the month does not count, however much was read on it.
  assert.deepEqual(monthSum(days, 2026, 12), { pages: 120, minutes: 45, finished: 1, most: 100 });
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

test("the year has a hole for every day, in the column of its week", () => {
  for (const { year, lead, days: length, weeks, last } of cases.holes) {
    const first = toEpochDay(year, 1, 1);
    const listened = { ...pagesOn(first + 40, 0), minutes: 30 };
    // Only marked as finished: nobody knows an amount, so the hole stays dark.
    const marked = { ...pagesOn(first + 41, 0), finishedIds: [1] };
    const { holes, reading } = yearHoles(year, new Map([pagesOn(first, 100), listened, marked, pagesOn(first - 1, 900)].map((d) => [d.day, d])));
    assert.equal(holes.length, length, `${year}`);
    assert.deepEqual(holes[0], { week: 0, weekday: lead, strength: 4 }, `${year}`);
    assert.deepEqual([holes[length - 1].week, holes[length - 1].weekday], last, `${year}`);
    assert.equal(holes[length - 1].week + 1, weeks, `${year}`);
    assert.deepEqual([holes[1].strength, holes[40].strength, holes[41].strength], [0, 2, 0]);
    assert.equal(reading, 2);
    // Only a leap year that begins on a Sunday needs one hole more than the furniture has columns for.
    assert.equal(holes.filter((hole) => hole.week >= HOLE_WEEKS).length, weeks > HOLE_WEEKS ? 1 : 0, `${year}`);
  }
});

test("a cover as small as a stamp has its title in up to three lines and the author's name below", () => {
  // Every letter is half as wide as high.
  const measure: SpineMeasure = (text, size) => text.length * size * 0.5;
  const [width, height] = [30, 44];
  const room = width * SMALL_COVER.room;
  const set = (title: string, authors = "Mary Shelley") => smallCoverText({ title, authors }, width, height, measure);
  const dune = set("Dune", "Frank Herbert, Jemand Anders");
  assert.deepEqual(dune.lines.map((line) => line.text), ["Dune"]);
  close(dune.size, SMALL_COVER.most * width);
  assert.equal(dune.name?.text, "Herbert");
  // Words go on one line as long as they fit.
  assert.deepEqual(set("Der Name der Rose").lines.map((line) => line.text), ["Der Name", "der Rose"]);
  // A long word makes the letters smaller, and is cut where even the smallest are too large.
  const frankenstein = set("Frankenstein");
  assert.deepEqual(frankenstein.lines.map((line) => line.text), ["Frankenstein"]);
  assert.ok(frankenstein.size < dune.size && frankenstein.size >= SMALL_COVER.least * width);
  const steamer = set("Donaudampfschifffahrtsgesellschaft");
  assert.equal(steamer.lines.length, 1);
  assert.ok(steamer.lines[0].text.endsWith("\u2026"));
  const long = set("Die unglaubliche Reise der Pflanzen durch die Jahrhunderte");
  assert.equal(long.lines.length, 3);
  assert.ok(long.lines[2].text.endsWith("\u2026"));
  for (const each of [dune, frankenstein, steamer, long]) {
    for (const line of each.lines) assert.ok(measure(line.text, each.size, "title") <= room + 0.001, line.text);
    assert.ok(each.rule > each.lines[each.lines.length - 1].y && each.rule < height);
  }
  // Nobody known wrote it, and a name that is wider than the frame.
  assert.equal(set("Edda", "").name, null);
  const name = set("Stiller", "Donaudampfschifffahrtsgesellschaft").name!;
  close(measure(name.text, name.size, "author"), room);
});

// ---- the ledger ----

test("the ledger has this year beside the last one", () => {
  const empty = computeStats([], [], 0, day("2026-12-26"), utcZone);
  const yearOf = (whole: YearStats, numbers: Record<string, number>, bestStreak = 0): YearStats => ({ ...whole, booksFinished: numbers.books, pagesRead: numbers.pages, minutesRead: numbers.minutes, sessions: numbers.sessions, bestStreak });
  for (const { now, before, streak, record, streakBefore, lines } of cases.ledger) {
    const stats = { ...empty, currentStreak: streak, bestStreak: record, thisYear: yearOf(empty.thisYear, now), lastYear: yearOf(empty.lastYear, before, streakBefore) };
    assert.deepEqual(ledgerRows(stats).map((row) => [row.key, row.now, row.before]), lines);
  }
});

test("the longest streak of a year ends with the year", () => {
  const sessions = ["2025-12-29", "2025-12-30", "2025-12-31", "2026-01-01", "2026-03-01"].map((date, i) => read(i + 1, date, 10));
  const finished = book({ id: 3, title: "C", status: "READ", finishedOn: day("2026-03-02") });
  const stats = computeStats([dune, finished], sessions, 0, day("2026-03-02"), utcZone);
  // The four days over New Year are the record. Three of them belong to last year, one to this one.
  assert.deepEqual([stats.currentStreak, stats.bestStreak, stats.lastYear.bestStreak, stats.thisYear.bestStreak], [2, 4, 3, 2]);
  assert.equal(computeStats([dune], [], 0, day("2026-03-02"), utcZone).lastYear.bestStreak, 0);
});

test("a long time is written in whole hours, and a large number with a gap", () => {
  for (const { minutes, hours, left } of cases.hours) assert.deepEqual(ledgerTime(minutes), { hours, minutes: left });
  for (const { number, text } of cases.numbers) assert.equal(spaced(number).replaceAll("\u00a0", " "), text);
});

test("a small goal is counted in tally marks, a large one is a bar, and the last three books are announced", () => {
  for (const { kind, target, done, marks, reached, toGo: left } of cases.goals) {
    // The books and the pages are only there to be counted.
    const progress = { ...goalProgress(goal({ kind, target, repeat: "YEARLY" }), [], [], day("2026-12-26"), utcZone), done, reached: done >= target, remaining: Math.max(0, target - done) };
    const what = `${done} of ${target} ${kind}`;
    assert.equal(goalMark(progress), marks, what);
    assert.equal(progress.reached, reached, what);
    assert.equal(toGo(progress), left, what);
  }
  for (const { kind, target, done, daysLeft, toGo: left } of cases.late) {
    const progress = { ...goalProgress(goal({ kind, target, repeat: "ONCE" }), [], [], 0, utcZone), done, daysLeft, reached: done >= target, remaining: target - done };
    assert.equal(toGo(progress), left, `${done} of ${target}, ${daysLeft} days left`);
  }
});

// ---- the seals ----

test("a row has five seals, gold up to where the reader got, and the next one is among them", () => {
  assert.deepEqual(PASS_ROWS, cases.rows);
  assert.deepEqual(PASS_ROWS.slice().sort(), MILESTONE_CATEGORIES.slice().sort());
  for (const { kind, value, seals } of cases.seals) assert.deepEqual(sealsOf(milestone(kind, value)).map(({ tier, gold }) => [tier, gold]), seals, `${kind} ${value}`);
  for (const kind of MILESTONE_CATEGORIES) {
    for (const value of [0, ...MILESTONE_TIERS[kind]]) {
      const all = milestone(kind, value);
      const row = sealsOf(all);
      assert.equal(row.length, 5, kind);
      assert.equal(row.find((seal) => !seal.gold)?.tier ?? null, all.next, `${kind} ${value}`);
    }
  }
});

test("the number on a seal fits into its ring", () => {
  for (const { text, size } of cases.sealSizes) assert.equal(sealSize(text), size, text);
  for (const tier of Object.values(MILESTONE_TIERS).flat()) assert.equal(sealSize(tierText(tier)), sealSize(spaced(tier)), `${tier}`);
});

// ---- the card catalogue ----

test("the drawers fill the cabinet row by row, and no row is the one above it", () => {
  const phone = drawerRows(["none", "read", "wish", "abandoned"], [], 1, cases.drawers.length - 2);
  assert.deepEqual([...phone.above, ...phone.below].flatMap((row) => row.pieces), cases.drawers);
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
