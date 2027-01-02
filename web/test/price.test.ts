// What was paid for a book, as it is typed in (lib/price.ts).

import assert from "node:assert/strict";
import { test } from "node:test";
import { readPrice } from "../src/lib/price.ts";

test("a price is read with a point or a comma, and with a mark between the thousands", () => {
  for (const [text, price] of [
    ["12", 12],
    ["12.5", 12.5],
    ["12,50", 12.5],
    ["12.", 12],
    [",5", 0.5],
    ["1,234.50", 1234.5],
    ["1.234,50", 1234.5],
    ["1'234.50", 1234.5],
    // Three digits are no cents.
    ["1.234", 1234],
    ["1,234", 1234],
    ["1.234.567", 1_234_567],
  ] as const) assert.equal(readPrice(text), price, text);
});

test("what is no price costs nothing", () => {
  for (const text of ["", ".", ",", "0", "0.00", "free"]) assert.equal(readPrice(text), 0, text);
});
