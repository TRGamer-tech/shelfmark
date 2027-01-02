// A day as a date field of the browser holds it, also while somebody is still writing the year (lib/dates.ts).

import assert from "node:assert/strict";
import { test } from "node:test";
import { fromEpochDay, fromIsoDate, toEpochDay, toIsoDate } from "../src/lib/dates.ts";

test("a year that is being typed stays the year it is", () => {
  // The digits of 2025 as the field hands them on one after the other. Date.UTC would make 1902 of the first.
  for (const text of ["0002-01-05", "0020-01-05", "0202-01-05", "2025-01-05"]) assert.equal(toIsoDate(fromIsoDate(text)), text);
  for (const year of [0, 4, 99, 100, 1000]) assert.deepEqual(fromEpochDay(toEpochDay(year, 2, 28)), { year, month: 2, day: 28 });
});

test("the days of every other year are where they were", () => {
  assert.equal(toEpochDay(1970, 1, 1), 0);
  assert.equal(toEpochDay(1902, 1, 5), -24_833);
  assert.equal(toEpochDay(2026, 12, 31), 20_818);
  assert.equal(fromIsoDate(""), null);
  assert.equal(fromIsoDate("05.01.2025"), null);
  assert.equal(toIsoDate(null), "");
});
