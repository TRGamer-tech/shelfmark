// What is printed on a cover of cloth. The app has the same rules (Covers.kt).

import assert from "node:assert/strict";
import { test } from "node:test";
import { coverPrint, coverTitle, syllables } from "../src/lib/coverPrint.ts";

/** Every letter is half as wide as the type is high, which is near enough to try the rule. */
const measure = (text: string, size: number) => text.length * size * 0.5;

test("no word on a cover breaks without a hyphen", () => {
  const print = (title: string, room: number, largest = 12) => {
    const set = coverTitle(title, room, largest, measure);
    return `${set.title} ${set.size}`;
  };
  assert.equal(print("Dune", 40), "Dune 12");
  // A long word makes the type smaller, as little as needed.
  assert.equal(print("Der Vorleser", 40), "Der Vorleser 10");
  // One that does not fit even at 7 is parted near its middle, and the type begins anew at its largest.
  assert.equal(print("Middlemarch", 34, 9.5), "Middle-\nmarch 9.5");
  assert.equal(print("Das Vorleserecht", 35, 9.5), "Das Vorle-\nserecht 9.5");
  // A hyphen that is there already is as good as one of ours, and a dash between words stays where it is.
  assert.equal(print("Moby-Dick", 30), "Moby-Dick 12");
  assert.equal(print("Dune - Der Wüstenplanet", 36, 9.5), "Dune - Der Wüsten-\nplanet 9.5");
  // One hyphen is better than two, also when the type has to be smaller for it.
  assert.equal(print("Vorlesungsverzeichnis", 46), "Vorlesungs-\nverzeichnis 8");
  assert.equal(print("Philosophiegeschichte", 30), "Philoso-\nphiege-\nschichte 7.5");
  // Letters without a vowel are cut where they have to be, and still get their hyphen.
  assert.equal(print("Hmmmmmmmmmmm", 32), "Hmmmmmmm-\nmmmm 7");
  assert.equal(print("  ", 30), " 12");
});

test("a word is parted as one speaks it", () => {
  const parts = (word: string) => [0, ...syllables(word)].map((from, i, all) => word.slice(from, all[i + 1])).join("|");
  assert.equal(parts("Middlemarch"), "Midd|le|march");
  assert.equal(parts("Verwandlung"), "Ver|wand|lung");
  assert.equal(parts("Menschenkind"), "Men|schen|kind");
  assert.equal(parts("Zauberberg"), "Zau|ber|berg");
  assert.equal(parts("Ulysses"), "Ulys|ses");
  // What is spoken together stays together.
  assert.equal(parts("Wüstenplanet"), "Wüs|ten|pla|net");
  // At least two letters stay on each side, and a word without a place for it has none.
  assert.equal(parts("Oda"), "Oda");
  assert.equal(parts("Kunst"), "Kunst");
  assert.equal(parts("1984"), "1984");
});

test("the print of a small cover is closer than that of a large one, and the authors go where there is no room for them", () => {
  const print = (cover: Partial<Parameters<typeof coverPrint>[0]>) => coverPrint({ title: "Emma", authors: "Jane Austen", width: 90, height: 135, marked: false, ...cover }, measure);
  assert.deepEqual(print({}), { grown: 1, title: "Emma", size: 12, lines: 4, authorSize: 9 });
  assert.deepEqual(print({ width: 200, height: 300 }), { grown: 1, title: "Emma", size: 12, lines: 4, authorSize: 9 });
  assert.deepEqual(print({ width: 52, height: 78 }), { grown: 0, title: "Emma", size: 9.5, lines: 4, authorSize: 7.5 });
  // On a cover of 44 there is as little as on one of 52.
  assert.equal(print({ width: 44, height: 66 }).grown, 0);
  const halfway = print({ width: 71, height: 106.5 });
  assert.deepEqual([halfway.grown, halfway.size], [0.5, 10.75]);
  // Below a ribbon there is less room.
  assert.equal(print({ width: 52, height: 78, marked: true }).lines, 4);
  assert.equal(print({ width: 44, height: 66, marked: true }).lines, 2);
  // Four lines of a title and two of the authors do not fit on a small cover.
  const long = "Der Besuch der alten Dame und noch mehr";
  assert.equal(print({ title: long, authors: "Friedrich Duerrenmatt", width: 52, height: 78 }).authorSize, 0);
  assert.equal(print({ title: long, authors: "Friedrich Duerrenmatt", width: 116, height: 174 }).authorSize, 9);
  // Letters the reader has larger count.
  assert.equal(print({ letters: 1.3 }).size, 12 * 1.3);
});
