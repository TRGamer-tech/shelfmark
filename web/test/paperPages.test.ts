// The pages made of paper: how a quote is cut out and lies on the desk, what a date stamp says, and
// what stands on the due-date slip. The cases are written down in fixtures/paper-cases.json, worked out by
// other means than the code here, and the app is held against the same ones.

import assert from "node:assert/strict";
import { test } from "node:test";
import { FLAG_OUT, cuttingHeight, cuttingOf, inColumns, languageOf, linesAround, outerSide } from "../src/lib/cuttings.ts";
import { utcNoon, utcZone } from "../src/lib/dates.ts";
import { SLIP_LINES, dueSlip } from "../src/lib/dueslip.ts";
import type { Loan } from "../src/lib/loans.ts";
import { readLoan } from "../src/lib/loans.ts";
import { HIGHLIGHTERS, highlighterOf, tiltOf } from "../src/lib/paper.ts";
import { bookColor } from "../src/lib/shelf.ts";
import { nameOnStamp, stampDay, stampMonth } from "../src/lib/stamps.ts";
import { fixture } from "./helpers.ts";

const cases = JSON.parse(fixture("paper-cases.json"));

test("a quote lies where its id puts it, and leaves room for its flag", () => {
  const pens = ["yellow", "pink", "green", "orange"];
  for (const { id, left, right, flag, marker, tilt } of cases.cuttings) {
    assert.deepEqual(cuttingOf(id), { left, right, flag }, String(id));
    assert.equal(highlighterOf(id), HIGHLIGHTERS[pens.indexOf(marker)], `the pen of ${id}`);
    assert.ok(Math.abs(tiltOf(id) - tilt) < 1e-9, `how far ${id} is turned`);
  }
  // Whatever the id: 318 to 326 wide on a screen of 360, and the flag stays on the screen.
  const widths = new Set<number>();
  for (let id = 0; id < 3000; id++) {
    const { left, right, flag } = cuttingOf(id * 7919);
    widths.add(360 - left - right);
    assert.ok(left >= 14 && right >= FLAG_OUT && flag >= 34 && flag <= 58, String(id));
  }
  assert.deepEqual([...widths].sort(), [318, 320, 322, 324, 326]);
});

test("columns are filled one after the other, and are about as high as each other", () => {
  const numbers = Array.from({ length: 40 }, (_, i) => i);
  const high = (n: number) => 100 + ((n * 37) % 90);
  for (const count of [1, 2, 3]) {
    const columns = inColumns(numbers, count, high);
    assert.equal(columns.length, count);
    assert.deepEqual(columns.flat(), numbers, "read down one column after the other, nothing has moved");
    const heights = columns.map((column) => column.reduce((sum, n) => sum + high(n), 0));
    assert.ok(Math.max(...heights) - Math.min(...heights) <= 190, `${count}: ${heights}`);
  }
  // No more columns than there is something for, and each of them has something.
  for (let many = 1; many <= 4; many++) assert.ok(inColumns(numbers.slice(0, many), 3, () => 1).every((column) => column.length > 0), String(many));
  assert.deepEqual(inColumns([], 3, high), [[]]);
  assert.deepEqual(inColumns([1, 2], 3, () => 1), [[1], [2]]);
  // A quote is as high as its lines, wherever they come from.
  assert.equal(cuttingHeight({ text: "x".repeat(37), note: "" }), 125);
  assert.equal(cuttingHeight({ text: "x".repeat(38), note: "" }), 150);
  assert.equal(cuttingHeight({ text: "a\n\nb", note: "y".repeat(31) }), 197);
});

test("the number of a page stands at the outer side of its head", () => {
  for (const { page, side } of cases.sides) assert.equal(outerSide(page), side, String(page));
});

test("the scissors left the same words around every passage, in the language of the page", () => {
  for (const lang of ["de", "en"] as const) assert.deepEqual(linesAround(lang), cases.around[lang]);
});

test("a book says its language in many ways, and the hyphens need one", () => {
  for (const { said, is } of cases.languages) {
    assert.equal(languageOf(said, "de"), is, said);
    assert.equal(languageOf(` ${said} `, "en"), is, said);
  }
  // Nothing, something else, and what is no language at all.
  for (const said of ["", "Schweizerdeutsch", "?", "und", "de/en", "a b"]) {
    assert.equal(languageOf(said, "de"), "de", said);
    assert.equal(languageOf(said, "en"), "en", said);
  }
});

test("a stamp has three letters for a month and says the year in full", () => {
  for (const { day, de, en, monthDe, monthEn } of cases.stamps) {
    assert.equal(stampDay(day, "de"), de);
    assert.equal(stampDay(day, "en"), en);
    assert.equal(stampMonth(utcNoon(day), "de", utcZone), monthDe);
    assert.equal(stampMonth(utcNoon(day), "en", utcZone), monthEn);
  }
});

test("a name is on the stamp as a whole where it fits, and else its first word is", () => {
  const cases = [["Ivy", "Ivy"], [" Anna B. ", "Anna B."], ["Maria Magdalen", "Maria Magdalen"], ["Annemarie Schwarzenbach", "Annemarie"], ["Jean-Luc von Hohenlohe", "Jean-Luc"], ["Annamarie-Charlotte von Hohenlohe", "Annamarie"], ["", ""]];
  for (const [name, on] of cases) assert.equal(nameOnStamp(name), on, name);
});

test("a friend has the colour of one of the twelve cloths", () => {
  for (const { id, colour } of cases.bands) assert.equal(bookColor(id), colour, id);
});

const loanOf = (raw: { title: string }): Loan => ({ ...(readLoan({ ...raw, book: { title: raw.title } }) as Loan) });

test("the due-date slip has the books that are out, the next one to go back first", () => {
  for (const { about, today, loans, lines, here, away, waiting } of cases.slips) {
    const slip = dueSlip(loans.map(loanOf), today);
    assert.deepEqual(
      slip.lines.map(({ loan, mine, late }) => ({ id: loan.id, mine, late })),
      lines,
      about,
    );
    for (const line of slip.lines) assert.equal(line.due, line.mine && line.loan.state === "given_back" ? null : line.loan.dueOn, about);
    assert.deepEqual([slip.here, slip.away, slip.waiting], [here, away, waiting], about);
    assert.ok(slip.lines.length <= SLIP_LINES, about);
  }
});
