// What happens when a script of the page does not arrive (lib/arrival.ts). The watch in the head is
// run here against a browser that is played: its clock goes on by hand.

import assert from "node:assert/strict";
import { test } from "node:test";
import { AGAIN_AFTER, AGAIN_KEY, ARRIVAL_SCRIPT, MOMENT, PATIENCE, isLostScript, mayLoadAgain } from "../src/lib/arrival.ts";

interface Tab {
  /** What the tab remembers from one load of the page to the next. */
  memory: Map<string, string>;
  now: number;
}

const newTab = (): Tab => ({ memory: new Map(), now: 1_800_000_000_000 });

/** What the page shows: the first screen, the same while it waits for the server and says so, the front page, or something of its own. */
type Shows = "splash" | "working" | "landing" | "page";

/** One load of a page in a tab. */
function load(tab: Tab, { first = "splash", online = true, locked = false }: { first?: Shows; online?: boolean; locked?: boolean } = {}) {
  let shows = first;
  const finds = (selector: string) => {
    if (selector === ".splash,.landing") return shows !== "page";
    if (selector === ".splash") return shows === "splash" || shows === "working";
    assert.equal(selector, ".splash:not([data-working])");
    return shows === "splash";
  };
  const attributes = new Set<string>();
  const listeners: Record<string, ((event: unknown) => void)[]> = {};
  const timers: { at: number; run: () => void }[] = [];
  const page = { reloads: 0, stuck: () => attributes.has("data-stuck"), old: () => attributes.has("data-old") };
  const root = { hasAttribute: (name: string) => attributes.has(name), setAttribute: (name: string) => void attributes.add(name) };
  const memory = {
    getItem: (key: string) => {
      if (locked) throw new Error("storage is switched off");
      return tab.memory.get(key) ?? null;
    },
    setItem: (key: string, value: string) => void tab.memory.set(key, value),
  };
  new Function("document", "location", "sessionStorage", "navigator", "addEventListener", "setTimeout", "Date", ARRIVAL_SCRIPT)(
    { documentElement: root, querySelector: (selector: string) => (finds(selector) ? {} : null), querySelectorAll: (selector: string) => (finds(selector) ? [{ getClientRects: () => [{}] }] : []) },
    { reload: () => page.reloads++ },
    memory,
    { onLine: online },
    (name: string, listener: (event: unknown) => void) => (listeners[name] ??= []).push(listener),
    (run: () => void, after: number) => timers.push({ at: tab.now + after, run }),
    { now: () => tab.now },
  );
  const happens = (name: string, event: unknown = {}) => listeners[name]?.forEach((listener) => listener(event));
  return {
    page,
    /** A script that was asked for is refused, or lost on the way. */
    loses: (tagName = "SCRIPT") => happens("error", { target: { tagName, src: "/_next/static/chunks/a.js" } }),
    /** A script is there, and the browser makes nothing of it. That is an error of the window, and no tag is named. */
    cannotRead: (filename = "https://shelf.example/_next/static/chunks/a.js", error: unknown = new SyntaxError("Invalid regular expression: invalid group specifier name")) => happens("error", { target: {}, filename, error }),
    /** The page comes to life, and shows this. */
    arrives: (next: Shows = "page") => {
      attributes.add("data-arrived");
      shows = next;
    },
    backOnline: () => happens("online"),
    presses: (again: boolean) => happens("click", { target: { closest: (selector: string) => (again && selector === "[data-again]" ? {} : null) } }),
    passes: (time: number) => {
      tab.now += time;
      for (const timer of timers.splice(0)) {
        if (timer.at <= tab.now) timer.run();
        else timers.push(timer);
      }
    },
  };
}

test("a page that lost a script is loaded anew once, and says so if that does not help", () => {
  const tab = newTab();
  const first = load(tab);
  first.loses();
  first.loses();
  assert.equal(first.page.reloads, 0, "the scripts that did arrive get a moment");
  first.passes(MOMENT);
  assert.equal(first.page.reloads, 1);
  assert.equal(first.page.stuck(), false, "nothing is said on the way");

  const second = load(tab);
  second.loses();
  second.passes(MOMENT);
  assert.equal(second.page.reloads, 0, "never round in circles");
  assert.equal(second.page.stuck(), true);
  second.presses(false);
  assert.equal(second.page.reloads, 0);
  second.presses(true);
  assert.equal(second.page.reloads, 1, "the button loads the page again");

  // Another day in the same tab.
  tab.now += AGAIN_AFTER;
  const later = load(tab);
  later.loses();
  later.passes(MOMENT);
  assert.equal(later.page.reloads, 1);
});

test("a page that came to life all the same is left alone", () => {
  const visit = load(newTab());
  visit.loses();
  visit.arrives();
  visit.passes(PATIENCE);
  assert.deepEqual([visit.page.reloads, visit.page.stuck()], [0, false]);
  visit.loses();
  visit.passes(PATIENCE);
  assert.deepEqual([visit.page.reloads, visit.page.stuck()], [0, false], "what gets lost later is no matter of the first screen");
});

test("a page that came to life without the one that was asked for is loaded anew too", () => {
  const tab = newTab();
  for (const [reloads, stuck] of [
    [1, false],
    [0, true],
  ] as const) {
    const visit = load(tab);
    visit.loses();
    // First it waits for the library and says so. That is no matter of a lost script, however long it takes.
    visit.arrives("working");
    visit.passes(MOMENT);
    visit.passes(MOMENT);
    assert.deepEqual([visit.page.reloads, visit.page.stuck()], [0, false]);
    // Then the library is there, and the page to show it is not.
    visit.arrives("splash");
    visit.passes(MOMENT);
    assert.deepEqual([visit.page.reloads, visit.page.stuck()], [reloads, stuck]);
  }
});

test("the front page is loaded anew once as well, and nothing is made of it after that", () => {
  const tab = newTab();
  for (const reloads of [1, 0]) {
    const visit = load(tab, { first: "landing" });
    visit.loses();
    visit.passes(MOMENT);
    assert.equal(visit.page.reloads, reloads);
  }
});

test("a picture that is missing is no lost script, and a page that waits for none is left alone", () => {
  const visit = load(newTab());
  visit.loses("IMG");
  visit.passes(MOMENT);
  assert.equal(visit.page.reloads, 0);
  const imprint = load(newTab(), { first: "page" });
  imprint.loses();
  imprint.passes(MOMENT);
  assert.deepEqual([imprint.page.reloads, imprint.page.stuck()], [0, false]);
});

test("without a connection, or a memory, the page says so at once, and comes back with the connection", () => {
  for (const how of [{ online: false }, { locked: true }]) {
    const visit = load(newTab(), how);
    visit.loses();
    visit.passes(MOMENT);
    assert.deepEqual([visit.page.reloads, visit.page.stuck()], [0, true]);
    visit.backOnline();
    assert.equal(visit.page.reloads, 1);
  }
  const fine = load(newTab());
  fine.backOnline();
  assert.equal(fine.page.reloads, 0, "a page that is not stuck stays as it is");
});

test("after a long while without a sign of life the reader is told, and the page goes on loading", () => {
  const visit = load(newTab());
  visit.passes(PATIENCE - 1);
  assert.equal(visit.page.stuck(), false);
  visit.passes(1);
  assert.deepEqual([visit.page.reloads, visit.page.stuck()], [0, true]);
});

test("the pages use the same rule: once in five minutes, and never where nothing is remembered", () => {
  const memory = new Map<string, string>();
  const storage = () => ({ getItem: (key: string) => memory.get(key) ?? null, setItem: (key: string, value: string) => void memory.set(key, value) });
  assert.equal(mayLoadAgain(storage, 1_000_000), true);
  assert.equal(memory.get(AGAIN_KEY), "1000000");
  assert.equal(mayLoadAgain(storage, 1_000_000 + AGAIN_AFTER - 1), false);
  assert.equal(mayLoadAgain(storage, 1_000_000 + AGAIN_AFTER), true);
  assert.equal(mayLoadAgain(storage, 5), true, "a clock that was put back does not lock the door");
  assert.equal(mayLoadAgain(() => ({ getItem: () => null, setItem: () => undefined }), 1), false);
  assert.equal(
    mayLoadAgain(() => {
      throw new Error("storage is switched off");
    }, 1),
    false,
  );
});

test("a lost script is told from other mistakes", () => {
  assert.equal(isLostScript(Object.assign(new Error("x"), { name: "ChunkLoadError" })), true);
  assert.equal(isLostScript(new Error("Failed to load chunk /_next/static/chunks/0a.js from module 1")), true);
  assert.equal(isLostScript(new Error("Loading chunk 12 failed.")), true);
  assert.equal(isLostScript(new TypeError("Failed to fetch dynamically imported module: https://x")), true);
  assert.equal(isLostScript(new TypeError("Cannot read properties of undefined")), false);
  assert.equal(isLostScript("Loading chunk 12 failed."), false);
});

test("a browser that cannot read a script of the site is told that it is too old, at once and without loading anew", () => {
  const visit = load(newTab());
  visit.cannotRead();
  assert.deepEqual([visit.page.old(), visit.page.stuck()], [true, true]);
  // What else gets lost makes no difference any more.
  visit.loses();
  visit.passes(PATIENCE);
  assert.equal(visit.page.reloads, 0, "loading again does not make the browser newer");

  // A script of an extension, an error of another kind, and a page that lives: none of them says anything about the browser.
  for (const [filename, error, lives] of [
    ["moz-extension://a/b.js", new SyntaxError("x"), false],
    ["https://shelf.example/_next/static/chunks/a.js", new TypeError("x"), false],
    ["https://shelf.example/_next/static/chunks/a.js", new SyntaxError("x"), true],
  ] as const) {
    const other = load(newTab());
    if (lives) other.arrives();
    other.cannotRead(filename, error);
    assert.equal(other.page.old(), false, filename);
  }
  // The front page can be read all the same.
  const front = load(newTab(), { first: "page" });
  front.cannotRead();
  assert.equal(front.page.stuck(), false);
});
