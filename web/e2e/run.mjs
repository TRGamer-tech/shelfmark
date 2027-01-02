// End to end tests: the built site in a real browser against the stand-in for Supabase
// (supabase/dev_server.py) and recorded catalogue answers.
//
//   npm run e2e                 builds the site, starts everything, runs every test
//   npm run e2e -- --no-build   reuses the last build
//   npm run e2e -- --only=timer runs only the tests whose name holds that word
//
// See README.md for what has to be running (a PostgreSQL with the schema loaded).

import { readFileSync, writeFileSync } from "node:fs";
import {
  CONFIRM_PORT,
  CONFIRM_SERVER,
  COVER_PNG,
  FIXTURES,
  KEY,
  NIGHT_WATCH,
  OUTPUT,
  PLAIN,
  SERVER,
  SERVER_PORT,
  SHOTS,
  WEB,
  WEB_DIR,
  assert,
  buildSites,
  equal,
  jpegSize,
  leftOut,
  loadPlaywright,
  png,
  results,
  rpc,
  signIn,
  startGateway,
  startSites,
  startStandIn,
  stopAll,
  test,
  untilVault,
  vaultOf,
} from "./lib.mjs";
import { pageTests } from "./pages.mjs";
import { paperTests } from "./paper.mjs";
import { visitTests } from "./visits.mjs";

const { chromium } = loadPlaywright();
const stamp = Date.now();
const namesakes = new Map();
/** Somebody new. Tests that know nothing of each other like the same names, so a namesake gets an address of their own. */
const account = (name) => {
  const before = namesakes.get(name) ?? 0;
  namesakes.set(name, before + 1);
  return { name, email: `${name.toLowerCase()}${before === 0 ? "" : before + 1}.${stamp}@example.org`, password: `pw-${name.toLowerCase()}-123` };
};
const anna = account("Anna");
const ben = account("Ben");
const carl = account("Carl");
const zed = account("Zed");

// Days are days since 1970 in local time. The browsers of these tests run in UTC.
const today = Math.floor(Date.now() / 86_400_000);
const isoToday = new Date(today * 86_400_000).toISOString().slice(0, 10);

/** A day as the English and the German pages write it, and as a date field holds it. */
const enDay = (day) => new Intl.DateTimeFormat("en-GB", { dateStyle: "medium", timeZone: "UTC" }).format(new Date(day * 86_400_000));
const deDay = (day) => new Intl.DateTimeFormat("de-CH", { dateStyle: "medium", timeZone: "UTC" }).format(new Date(day * 86_400_000));
const iso = (day) => new Date(day * 86_400_000).toISOString().slice(0, 10);
/** The same day as it is stamped on a slip, in the capitals of a stamp (lib/stamps.ts). */
const stamped = (day, months, point) => {
  const at = new Date(day * 86_400_000);
  const month = months.split(" ")[at.getUTCMonth()];
  return `${at.getUTCDate()}${point} ${month}${month === "MAI" ? "" : point} ${at.getUTCFullYear()}`;
};
const enStamp = (day) => stamped(day, "JAN FEB MAR APR MAY JUN JUL AUG SEP OCT NOV DEC", "");
const deStamp = (day) => stamped(day, "JAN FEB MÄR APR MAI JUN JUL AUG SEP OKT NOV DEZ", ".");

const DESKTOP = { width: 1440, height: 900 };
const PHONE = { width: 360, height: 780 };

let browser;
let gateway;
const problems = [];

/**
 * Stands in for the notifications of the browser, in every page of a test browser. A
 * test browser shows none and says "denied" whatever it was told, so what the website
 * would have the browser show is noted in window.__notify instead:
 *
 * - `told`: every notification that was put up, with its title, body, tag, whether it was
 *   closed, and a way to click it. Without the reader's yes nothing is put up, as in a browser.
 * - `asked`: how often the browser was asked for the permission.
 * - `answer`: what the reader will say when asked. A test sets it before it presses the button.
 *
 * [permission] is what the reader said so far: "default" (never asked), "granted",
 * "denied", or "none" for a browser that has no notifications at all. Like a browser it
 * remembers the answer for the site, here in an entry of its own in the storage.
 * The page can also be taken out of sight and back (window.__setHidden), which no test
 * browser does by itself.
 */
function standInForTheBrowser(permission) {
  const KEY = "e2e.notifications";
  const said = () => {
    try {
      return window.localStorage.getItem(KEY) ?? permission;
    } catch {
      return permission;
    }
  };
  const told = [];
  window.__notify = { told, asked: 0, answer: "default", open: () => told.filter((entry) => !entry.closed) };
  if (permission === "none") {
    delete window.Notification;
    Object.defineProperty(window, "Notification", { value: undefined, configurable: true, writable: true });
  } else {
    class Stand {
      static get permission() {
        return said();
      }
      static requestPermission() {
        window.__notify.asked++;
        const answer = window.__notify.answer;
        try {
          if (answer !== "default") window.localStorage.setItem(KEY, answer);
        } catch {
          // Not remembered then.
        }
        return Promise.resolve(answer);
      }
      constructor(title, options = {}) {
        this.onclick = null;
        this.entry = null;
        if (said() !== "granted") return;
        this.entry = { title, body: options.body ?? "", tag: options.tag ?? "", lang: options.lang ?? "", closed: false, click: () => this.onclick?.({}) };
        // The browser keeps one notification per tag: a new one takes the place of the old one.
        for (const other of told) if (other.tag === this.entry.tag) other.closed = true;
        told.push(this.entry);
      }
      close() {
        if (this.entry) this.entry.closed = true;
      }
    }
    Object.defineProperty(window, "Notification", { value: Stand, configurable: true, writable: true });
  }
  let hidden = false;
  Object.defineProperty(document, "visibilityState", { get: () => (hidden ? "hidden" : "visible"), configurable: true });
  Object.defineProperty(document, "hidden", { get: () => hidden, configurable: true });
  window.__setHidden = (next) => {
    hidden = next;
    document.dispatchEvent(new Event("visibilitychange"));
  };
}

/** Takes a page out of sight, as when the reader goes to another tab, or brings it back to the front. */
const setHidden = (page, hidden) => page.evaluate((next) => window.__setHidden(next), hidden);

/** What the browser was asked to show: every notification, or only those still up. */
const notified = (page, onlyOpen = false) =>
  page.evaluate((open) => window.__notify.told.filter((entry) => !open || !entry.closed).map(({ title, body, tag, lang }) => ({ title, body, tag, lang })), onlyOpen);

/**
 * A browser of its own: own storage, own sign-in. Everything outside this machine is
 * kept out. [notifications] is what the reader said about notifications so far. With [peeps]
 * the site has never been opened in it.
 */
async function newContext({ viewport = DESKTOP, locale = "en-GB", colorScheme = "light", reducedMotion = "no-preference", notifications = "default", sharpness = 0.5, keepUp = true, deviceScaleFactor = 2, peeps = false } = {}) {
  const context = await browser.newContext({ viewport, locale, colorScheme, reducedMotion, deviceScaleFactor, timezoneId: "UTC", acceptDownloads: true });
  await context.addInitScript(standInForTheBrowser, notifications);
  // This machine has no graphics chip, the bookcase is drawn by the processor: coarse, but for the
  // pictures (shot), and without the fireworks stepping down for a slow device.
  await context.addInitScript(
    ([scene, keep]) => {
      window.__sceneSharpness = scene;
      window.__keepUp = keep;
      window.__bursts = [];
    },
    [sharpness, keepUp],
  );
  // The first two times the site is opened the card of the shelf looks out of the index. Only the test about that has it so.
  if (!peeps)
    await context.addInitScript(() => {
      // An empty page has no storage.
      if (window.origin !== "null") window.localStorage.setItem("shelfmark.card", "2");
    });
  await context.route(
    (url) => url.hostname !== "127.0.0.1" && url.hostname !== "localhost",
    (route) => {
      // Cover pictures of the catalogues are answered with a picture of our own, the rest of the world does not exist.
      if (route.request().resourceType() === "image") return route.fulfill({ status: 200, contentType: "image/png", body: COVER_PNG });
      return route.abort();
    },
  );
  context.on("page", (page) => {
    page.on("pageerror", (error) => problems.push(`page error on ${page.url()}: ${error.message}`));
    page.on("console", (message) => {
      if (message.type() !== "error") return;
      const text = message.text();
      // A refused request is logged by the browser itself. The tests that cause one on purpose check the page instead.
      if (/Failed to load resource/.test(text)) return;
      problems.push(`console error on ${page.url()}: ${text}`);
    });
  });
  return context;
}

/** Draws the bookcase as sharp as a reader sees it, for as long as [body] takes. */
async function sharply(page, body) {
  const draw = (sharpness) =>
    page.evaluate(
      ([to]) =>
        new Promise((done) => {
          const before = window.__sceneSharpness;
          if (!document.querySelector("canvas.scene")) return done(before);
          window.__sceneSharpness = to ?? undefined;
          window.dispatchEvent(new Event("resize"));
          requestAnimationFrame(() => requestAnimationFrame(() => requestAnimationFrame(() => done(before))));
        }),
      [sharpness],
    );
  const before = await draw(null);
  try {
    return await body();
  } finally {
    await draw(before ?? null).catch(() => {});
  }
}

const shot = (page, name, options = {}) => sharply(page, () => page.screenshot({ path: `${SHOTS}${name}.png`, ...options }));

/** Pulls up the card of the open page with a click on its tab, if it is not up already. */
const cardUp = async (page) => {
  if ((await page.locator(".index[data-up]").count()) === 0) await page.locator("button.index-tab").click();
  await page.locator(".index[data-up] .index-card-inside").waitFor();
};
/** Pushes it back, if it did not go by itself, and waits until nothing of it is there any more, on the page and in the history. */
const cardDown = async (page) => {
  if ((await page.locator(".index[data-up]").count()) > 0) await page.locator("button.index-tab").click();
  await page.locator(".index-card-inside").waitFor({ state: "detached" });
  await page.waitForFunction(() => window.history.state?.card !== true);
};
/** Does something on the card of the page, which then is down again. While several books are chosen it is done on their card, where it is unfolded for it. */
const withCard = async (page, body) => {
  const choosing = (await page.getByTestId("selectBar").count()) > 0;
  const fold = page.getByTestId("selectShow");
  if (!choosing) await cardUp(page);
  else if ((await fold.getAttribute("aria-expanded")) === "false") await fold.click();
  await body();
  if (choosing) await fold.click();
  else await cardDown(page);
};
/** Chooses something on it: "view-LIST", "sort-TITLE", "filter-READ". */
const onCard = (page, entry) => withCard(page, () => page.getByTestId(entry).click());
/** Searches the library, or with "" does so no longer. */
const search = (page, words) => withCard(page, () => page.getByTestId("library-search").fill(words));

/** Opens the view to decorate the shelf from the card of the shelf, if it is not open, and turns it to one of its tabs. */
const decorate = async (page, tab) => {
  if ((await page.getByTestId("decorate-view").count()) === 0) {
    await cardUp(page);
    await page.getByTestId("menu-decorate").click();
  }
  await page.getByTestId(`decorate-tab-${tab}`).click();
};
const doneDecorating = async (page) => {
  await page.getByTestId("decorate-close").click();
  await page.getByTestId("decorate-view").waitFor({ state: "detached" });
};

/** Asks to delete the book of the open page, from the menu behind its title. */
const askToDelete = async (page) => {
  await page.getByTestId("book-menu").click();
  await page.getByTestId("delete-book").click();
};

/** Opens the menu of a friend on their card and picks an entry of it. */
const fromFriendMenu = async (where, entry) => {
  await where.getByTestId("friendMenu").click();
  await where.getByTestId(entry).click();
};
/** The same on the page of their library, where it stands on the card with their name. */
const fromFriendCard = async (page, entry) => {
  await cardUp(page);
  await page.getByTestId("index-card").getByTestId(entry).click();
};

/**
 * Where the wall of the shelf page is, and what it and the scene in front of it do as the page
 * scrolls: the canvas always covers what is seen, and the boards the books stand on stay with them.
 */
const wallPlace = (on) =>
  on.evaluate(async () => {
    const wall = document.querySelector(".shelf-wall");
    const box = wall.getBoundingClientRect();
    const main = document.querySelector("main#content").getBoundingClientRect();
    const frames = (n) => new Promise((done) => (n > 0 ? requestAnimationFrame(() => frames(n - 1).then(done)) : done()));
    const bottom = window.innerHeight;
    const scroller = document.scrollingElement;
    let covered = true;
    for (const at of [0, 200, 600, 300, 0]) {
      scroller.scrollTop = at;
      await frames(2);
      const scene = document.querySelector("canvas.scene")?.getBoundingClientRect();
      covered &&= !!scene && scene.top <= Math.max(0, wall.getBoundingClientRect().top) + 1 && scene.bottom >= Math.min(bottom, wall.getBoundingClientRect().bottom) - 1;
    }
    scroller.scrollTop = 0;
    return { fills: Math.abs(box.left - main.left) < 1 && Math.abs(box.right - main.right) < 1 && Math.abs(box.top + scroller.scrollTop) < 1 && box.bottom >= bottom - 1, live: document.querySelector(".space").hasAttribute("data-live"), covered };
  });

/**
 * Makes a page note, frame by frame from before its first paint, whether the front page
 * can be seen. Somebody who is signed in must never see it flash by on the way to their shelf.
 */
async function watchForFrontPage(page) {
  await page.addInitScript(() => {
    window.__frontPage = { frames: 0, shown: 0, signIn: 0 };
    const look = () => {
      const landing = document.querySelector('[data-testid="landing"]');
      window.__frontPage.frames++;
      if (landing && getComputedStyle(landing).display !== "none") window.__frontPage.shown++;
      // The sign-in page must not flash by either, on the way to the page a link of a mail leads to.
      if (document.querySelector('[data-testid="login-form"]')) window.__frontPage.signIn++;
      requestAnimationFrame(look);
    };
    requestAnimationFrame(look);
  });
}

const frontPageSeen = (page) => page.evaluate(() => window.__frontPage);

/** What Supabase puts behind the address when the link of a mail is too old or was used before. */
const USED_UP = "#error=access_denied&error_code=otp_expired&error_description=Email+link+is+invalid+or+has+expired";

/** A call to the stand-in for Supabase, as the Android app or a mail program would make it. */
const post = (base, path, body) => fetch(`${base}${path}`, { method: "POST", headers: { apikey: KEY, "Content-Type": "application/json" }, body: JSON.stringify(body) });

/** An account made by talking to the server directly, as the Android app would make it. Saying hello makes its profile, with a name or without one. */
async function signUpByApi(who, name = who.name) {
  const created = await (await post(SERVER, "/auth/v1/signup", { email: who.email, password: who.password })).json();
  who.session = { token: created.access_token, id: created.user.id };
  const hello = () => rpc(who.session.token, "shelfmark_hello", name === "" ? {} : { p_name: name });
  // The stand-in answers a moment before the account is written down. On a busy machine this question came first now and then.
  await hello().catch(async () => {
    await new Promise((resolve) => setTimeout(resolve, 500));
    await hello();
  });
}

/** The loans of an account as the server lists them: one record that both sides read. */
const loansOf = async (who) => (await rpc(who.session.token, "shelfmark_sync", { p_known: {} })).loans;

/** A step in a loan, taken by talking to the server directly, as another device of that person would. */
const act = (who, loanId, action, more = {}) => rpc(who.session.token, "shelfmark_loan_act", { p_loan: loanId, p_action: action, ...more });

/** Makes a page look at the server now, as it does by itself every minute and whenever its window comes to the front. */
const lookNow = (page) => page.evaluate(() => window.dispatchEvent(new Event("focus")));

/**
 * Makes a page look at the server until it shows [locator]. A look joins one that is on
 * its way already instead of starting another, so a single look right after a change on
 * the server can come back with what the server said before it, and the next look by
 * itself is a minute away.
 */
async function lookUntilShown(page, locator, what, seconds = 15) {
  await until(async () => {
    await lookNow(page);
    return (await locator.count()) > 0;
  }, what, seconds);
}

const FRONT_LINK_FAILED =
  "This link does not work any more: it is too old, or it was used before. If your address is confirmed already, sign in. If signing in tells you to confirm your address, you can have the mail sent again from there. For a new password, choose “Forgot the password?”.";

/** Whether an address is the one of a save: of the whole library, or of what changed in it. */
const isSave = (url) => /\/rest\/v1\/rpc\/shelfmark_vault_(push|patch)$/.test(url);

async function waitSaved(page) {
  // Give the page a moment to notice that there is something to save at all.
  await page.waitForTimeout(150);
  await page.waitForFunction(() => {
    const states = Array.from(document.querySelectorAll('[data-testid="save-state"]'));
    return states.length > 0 && states.every((element) => element.dataset.state === "saved" || element.dataset.state === "idle");
  });
}

async function until(check, what, seconds = 10) {
  const end = Date.now() + seconds * 1000;
  for (;;) {
    if (await check()) return;
    if (Date.now() > end) throw new Error(`Never happened: ${what}`);
    await new Promise((resolve) => setTimeout(resolve, 150));
  }
}

async function signUp(page, who, base = WEB) {
  await page.goto(`${base}/login`);
  await page.getByTestId("mode-up").click();
  await page.getByTestId("email").fill(who.email);
  await page.getByTestId("password").fill(who.password);
  await page.getByTestId("name").fill(who.name);
  await page.getByTestId("submit").click();
}

async function signInOnPage(page, who) {
  await page.goto(`${WEB}/login`);
  await page.getByTestId("email").fill(who.email);
  await page.getByTestId("password").fill(who.password);
  await page.getByTestId("submit").click();
}

async function addByHand(page, { title, authors, pages, status = "NONE", format, year, genres }) {
  await page.goto(`${WEB}/add/manual`);
  await page.getByTestId("field-title").fill(title);
  await page.getByTestId("field-authors").fill(authors);
  if (pages) await page.getByTestId("field-pages").fill(String(pages));
  if (format) await page.getByTestId(`format-${format}`).click();
  if (year) await page.getByTestId("field-year").fill(year);
  if (genres) await page.getByTestId("field-genres").fill(genres);
  await page.getByTestId(`pick-${status}`).click();
  await page.getByTestId("save-book").click();
  await page.getByTestId("book-page").waitFor();
  await waitSaved(page);
}

const bookOf = (vault, title) => vault.books.find((b) => b.title === title);

async function openBook(page, who, title) {
  const { vault } = await vaultOf(who);
  const book = bookOf(vault, title);
  assert(book, `${title} is not in the library on the server`);
  await page.goto(`${WEB}/book?id=${book.id}`);
  await page.getByTestId("book-page").waitFor();
  return book;
}

/** What a careful person checking for accessibility would look at first, on whatever page is open. */
async function audit(page) {
  return page.evaluate(() => {
    const visible = (element) => {
      const style = getComputedStyle(element);
      return style.display !== "none" && style.visibility !== "hidden" && !element.hidden && element.getClientRects().length > 0;
    };
    const found = [];
    for (const field of document.querySelectorAll("input, select, textarea")) {
      if (field.type === "hidden" || field.hidden) continue;
      const labelled = (field.labels && field.labels.length > 0) || field.getAttribute("aria-label") || field.getAttribute("aria-labelledby");
      if (!labelled) found.push(`a field without a label: ${field.outerHTML.slice(0, 120)}`);
    }
    for (const control of document.querySelectorAll("button, a[href]")) {
      if (!visible(control)) continue;
      const name = (control.getAttribute("aria-label") || control.textContent || control.getAttribute("title") || "").trim();
      if (!name) found.push(`a button or link without a name: ${control.outerHTML.slice(0, 120)}`);
    }
    for (const fake of document.querySelectorAll("div[onclick], span[onclick]")) found.push(`something clickable that is no button: ${fake.outerHTML.slice(0, 120)}`);
    if (!document.documentElement.lang) found.push("the page does not say which language it is in");
    if (document.querySelectorAll("h1").length !== 1) found.push(`${document.querySelectorAll("h1").length} main headings instead of one`);
    if (document.scrollingElement.scrollWidth > window.innerWidth + 1) found.push(`the page is wider than the window: ${document.scrollingElement.scrollWidth} > ${window.innerWidth}`);
    return found;
  });
}

/** What the frames of the bookcase took, for the summary (e2e/output/frame-times.json). */
const times = [];

/**
 * How long the page works on each frame while [body] runs, on a processor slowed down four times:
 * script, style, layout and paint of its own thread, as the browser's trace has them, in the time of
 * the processor, so that what else this machine does is not counted. The bookcase is drawn on a
 * canvas; without a graphics chip its picture is handed over on the same thread, which takes no
 * time worth telling on a real device, so that is told apart.
 */
async function framesOf(page, body, limit) {
  const cdp = await page.context().newCDPSession(page);
  const events = [];
  cdp.on("Tracing.dataCollected", (chunk) => events.push(...chunk.value));
  await cdp.send("Emulation.setCPUThrottlingRate", { rate: 4 });
  await cdp.send("Tracing.start", { transferMode: "ReportEvents", traceConfig: { includedCategories: ["toplevel", "devtools.timeline", "blink", "cc"] } });
  await body(cdp);
  const done = new Promise((resolve) => cdp.once("Tracing.tracingComplete", resolve));
  await cdp.send("Tracing.end");
  await done;
  await cdp.send("Emulation.setCPUThrottlingRate", { rate: 1 });
  await cdp.detach();
  // A page that draws nothing by itself has no such event. Then it is the thread that takes part in the frames.
  const main = events.find((e) => e.name === "FireAnimationFrame") ?? events.find((e) => e.name === "WebFrameWidgetImpl::BeginMainFrame");
  assert(main, "no frame was drawn");
  const mine = events.filter((e) => e.pid === main.pid && e.tid === main.tid);
  const starts = mine.filter((e) => e.name === "WebFrameWidgetImpl::BeginMainFrame").map((e) => e.ts).sort((a, b) => a - b);
  const tasks = mine.filter((e) => e.name === "ThreadControllerImpl::RunTask" && e.dur);
  const handing = mine.filter((e) => e.name === "LayerTreeHost::DoUpdateLayers" && e.dur);
  const frames = starts.slice(0, -1).map((from, i) => {
    const to = starts[i + 1];
    const work = tasks.reduce((sum, e) => sum + (Math.max(0, Math.min(e.ts + e.dur, to) - Math.max(e.ts, from)) * (e.tdur ?? e.dur)) / e.dur, 0);
    const drawing = handing.reduce((sum, e) => (e.ts >= from && e.ts < to ? sum + (e.tdur ?? e.dur) : sum), 0);
    return { work: (work - drawing) / 1000, drawing: drawing / 1000 };
  });
  const at = (list, part) => [...list].sort((a, b) => a - b)[Math.min(list.length - 1, Math.floor(list.length * part))];
  const own = frames.map((f) => f.work);
  const round = (v) => Math.round(v * 10) / 10;
  return { frames: frames.length, median: round(at(own, 0.5)), p95: round(at(own, 0.95)), share: Math.round((100 * own.filter((v) => v < limit).length) / own.length), drawing: round(at(frames.map((f) => f.drawing), 0.5)) };
}

async function main() {
  const noBuild = process.argv.includes("--no-build");
  console.log("Starting the stand-in server ...");
  await startStandIn();
  gateway = await startGateway();
  if (!noBuild) {
    console.log("Building the site (twice: with a server, and without one) ...");
    await buildSites();
  }
  console.log("Starting the site ...");
  await startSites();
  browser = await chromium.launch(process.env.PLAYWRIGHT_CHROMIUM ? { executablePath: process.env.PLAYWRIGHT_CHROMIUM } : {});

  // ------------------------------------------------------------------------------
  console.log("\nA site without a server");
  {
    const context = await newContext();
    const page = await context.newPage();
    await test(
      "without a server the site says so plainly instead of crashing",
      async () => {
        // The front page needs no server: it says what Shelfmark is and hands over the app.
        await page.goto(`${PLAIN}/`);
        await page.getByTestId("landing").waitFor();
        equal(await page.getByTestId("not-configured").count(), 0, "complaints about the server on the front page");
        // GitHub cannot be reached from this site, so the page names no version and still offers the download.
        equal(await page.getByTestId("hero-facts").innerText(), "Android 8 or newer", "what the front page says about the app when it knows nothing");
        equal(await page.getByTestId("download-button").innerText(), "Download for Android", "the button without a version");
        equal(await page.getByTestId("slip-version").innerText(), "The newest build is on the releases page.", "the slip without a version");
        const fallback = await fetch(`${PLAIN}/download`, { redirect: "manual" });
        equal(fallback.status, 302, "the download link when GitHub cannot be asked");
        equal(fallback.headers.get("location"), "https://github.com/TRGamer-tech/shelfmark/releases", "where it leads then");
        // Everything behind the sign-in says plainly that the server is missing.
        await page.goto(`${PLAIN}/login`);
        await page.getByTestId("not-configured").waitFor();
        assert((await page.getByTestId("not-configured").innerText()).includes("The server is not configured"), "the notice is missing");
        await page.goto(`${PLAIN}/settings`);
        await page.getByTestId("not-configured").waitFor();
        const german = await newContext({ locale: "de-CH" });
        const germanPage = await german.newPage();
        await germanPage.goto(`${PLAIN}/login`);
        await germanPage.getByText("Der Server ist nicht eingerichtet").waitFor();
        await german.close();
        const keepalive = await (await fetch(`${PLAIN}/api/keepalive`)).json();
        equal(keepalive.ok, false, "keepalive without a server");
        equal(keepalive.reason, "not_configured", "keepalive without a server");
      },
      page,
    );
    await context.close();
  }

  // ------------------------------------------------------------------------------
  console.log("\nA script that gets lost");
  {
    const context = await newContext({ locale: "de-CH", viewport: PHONE });
    const page = await context.newPage();
    await test(
      "a script that gets lost is fetched anew once, and a page is never left turning its pages for ever",
      async () => {
        const lena = account("Lena");
        await signUpByApi(lena);
        const scriptsOf = async (path) => [...(await (await fetch(`${WEB}${path}`)).text()).matchAll(/<script[^>]+src="([^"]+)"/g)].map((match) => match[1]);
        // One that every page needs, and one that only the lists need.
        const [common] = await scriptsOf("/lists");
        const others = await scriptsOf("/settings");
        const own = (await scriptsOf("/lists")).find((script) => !others.includes(script));
        assert(common && own, "the page has no script to lose");

        let loads = 0;
        page.on("request", (request) => {
          if (request.isNavigationRequest() && request.frame() === page.mainFrame()) loads++;
        });
        const message = page.locator('[data-testid="lost"]:visible');
        /** Opens a page in a tab that remembers nothing, while a script is refused: the first time it is asked for, or always. */
        const openWithout = async (path, script, always) => {
          await page.unrouteAll();
          await page.goto(`${WEB}/imprint`);
          await page.evaluate(() => window.sessionStorage.clear());
          let refused = 0;
          await page.route(`**${script}`, (route) => (always || refused++ === 0 ? route.fulfill({ status: 403, body: "" }) : route.continue()));
          loads = 0;
          await page.goto(`${WEB}${path}`);
        };

        // Signed out. Refused once: the page helps itself, and nobody has to know.
        await openWithout("/login", common, false);
        await page.getByTestId("login-form").waitFor();
        equal(loads, 2, "loads of a page that lost a script once");
        equal(await message.count(), 0, "a message although the page is there");

        // Refused for good: one more try, then plain words and a button.
        await openWithout("/login", common, true);
        await message.waitFor();
        assert((await message.innerText()).includes("Diese Seite ist nicht ganz angekommen"), "the words are not in the language of the reader");
        equal(await page.locator(".waiting:visible").count(), 0, "pages that turn beside the message");
        equal(loads, 2, "loads before the reader is told");
        await page.waitForTimeout(4000);
        equal(loads, 2, "the page goes round in circles");
        await shot(page, "lost-phone");
        // The button works where nothing else does, also when it is of no use yet.
        await page.locator('[data-testid="lost-again"]:visible').click();
        await until(() => loads === 3, "the button loads the page again");
        await message.waitFor();
        await page.unrouteAll();
        await page.locator('[data-testid="lost-again"]:visible').click();
        await page.getByTestId("login-form").waitFor();
        equal(await message.count(), 0, "the message once the page is there");

        // The front page was drawn by the server. It stays, with every word on it.
        await openWithout("/de", common, true);
        await until(() => loads === 2, "the front page is loaded anew once");
        await page.waitForTimeout(3000);
        equal(loads, 2, "loads of the front page");
        assert(await page.getByTestId("landing").isVisible(), "the front page is gone");
        equal(await message.count(), 0, "a message over a page that can be read");

        // Signed in, at the shelf and at a page of its own.
        await page.unrouteAll();
        await signInOnPage(page, lena);
        await page.getByTestId("nav-shelf").waitFor();
        await openWithout("/", common, false);
        await page.getByTestId("nav-shelf").waitFor();
        equal(loads, 2, "loads of the shelf");
        await openWithout("/", common, true);
        await message.waitFor();
        await openWithout("/lists", own, true);
        await message.waitFor();
        equal(loads, 2, "loads of a page whose own script is refused");

        // Everything is there but the script of the page the reader turns to.
        await openWithout("/", own, true);
        await page.getByTestId("nav-shelf").waitFor();
        await page.getByTestId("nav-lists").click();
        await message.waitFor();
        assert(new URL(page.url()).pathname === "/lists", "the page that is missing is not the one that was asked for");
        assert(loads <= 2, `loads for a page that was turned to: ${loads}`);
        await page.unrouteAll();
        await page.locator('[data-testid="lost-again"]:visible').click();
        await page.getByTestId("lists-page").waitFor();
        equal(await message.count(), 0, "the message beside the lists");

        // A browser that runs no scripts at all is told so, in both languages.
        const bare = await browser.newContext({ javaScriptEnabled: false, viewport: PHONE });
        const still = await bare.newPage();
        for (const path of ["/lists", "/login"]) {
          await still.goto(`${WEB}${path}`);
          const told = await still.evaluate(() => {
            const seen = (element) => element.getBoundingClientRect().height > 0;
            return { turning: Array.from(document.querySelectorAll(".waiting")).filter(seen).length, words: Array.from(document.querySelectorAll(".lost")).filter(seen).map((element) => element.textContent) };
          });
          equal(told.turning, 0, `pages that turn without scripts at ${path}`);
          assert(told.words.length === 1 && told.words[0].includes("This page needs JavaScript.") && told.words[0].includes("Diese Seite braucht JavaScript."), `what is said without scripts at ${path}: ${told.words}`);
        }
        await bare.close();

        // React says in the console what it is missing. That was on purpose here.
        problems.splice(0, problems.length, ...problems.filter((problem) => !/Failed to load chunk|ChunkLoadError/.test(problem)));
      },
      page,
    );
    await context.close();
  }

  // ------------------------------------------------------------------------------
  console.log("\nThe front page");

  await test(
    "a visitor at the address of the site gets the front page, drawn by the server",
    async () => {
      // What the server sends, before any script runs: the whole page, for readers and search engines.
      const html = await (await fetch(`${WEB}/`)).text();
      for (const part of [
        "<title>Shelfmark: a reading tracker that looks like a bookshelf</title>",
        "Keep your reading",
        "on a shelf.",
        "Scan a barcode",
        "Open Library, Google Books, Apple Books, lobid, the German National Library, K10plus and swisscovery",
        "20 things to stand between the books",
        "18 themes, 9 of them dark and 9 light",
        "Import your list from Goodreads, StoryGraph or any CSV file",
        "Friends who borrow",
        "Asked at the desk",
        "MIT",
        "Download Shelfmark 1.3.0",
      ]) {
        assert(html.includes(part), `the page the server sends holds: ${part}`);
      }
      const meta = (pattern) => pattern.exec(html)?.[1] ?? "";
      assert(meta(/<meta name="description" content="([^"]+)"/).startsWith("Keep the books you have read"), "a description for search engines");
      equal(meta(/<meta property="og:title" content="([^"]+)"/), "Shelfmark: a reading tracker that looks like a bookshelf", "the title of a link preview");
      equal(meta(/<meta property="og:locale" content="([^"]+)"/), "en_GB", "the language of a link preview");
      assert(/<link rel="alternate" hrefLang="de" href="[^"]*\/de"/i.test(html), "the German page is named as the other language");
      assert(/<link rel="canonical" href="[^"]+"/.test(html), "the page names its own address");
      const picture = new URL(meta(/<meta property="og:image" content="([^"]+)"/).replaceAll("&amp;", "&"));
      const png = Buffer.from(await (await fetch(`${WEB}${picture.pathname}${picture.search}`)).arrayBuffer());
      equal(png.subarray(1, 4).toString(), "PNG", "the picture of a link preview is a picture");
      equal(`${png.readUInt32BE(16)} x ${png.readUInt32BE(20)}`, "1200 x 630", "its size");

      const context = await newContext();
      const visitor = await context.newPage();
      await visitor.goto(`${WEB}/`);
      await visitor.getByTestId("landing").waitFor();
      equal(await visitor.evaluate(() => document.documentElement.dataset.visitor), "out", "who the page takes the visitor for");
      equal(await visitor.locator("h1").innerText(), "Keep your reading\non a shelf.", "the headline");
      // What the recording of GitHub says about the newest app is on the page.
      equal(await visitor.getByTestId("hero-facts").innerText(), "Version 1.3.0, 61 MB, Android 8 or newer", "the facts under the button");
      equal(await visitor.getByTestId("download-button").innerText(), "Download Shelfmark 1.3.0", "the button of the download section");
      equal(await visitor.getByTestId("slip-version").innerText(), "1.3.0, out since 23 November 2026", "the version on the slip");
      equal(await visitor.getByTestId("slip-file").innerText(), "Shelfmark-1.3.0-debug.apk, 61 MB", "the file on the slip");
      const section = await visitor.locator("#download").innerText();
      for (const words of ["signed with the project's own key, and a phone takes an update only with the same one", "does not come from an app store", "the phone asks once", "A newer version installs over the old one", "Android 8 or newer", "Free. No ads."]) {
        assert(section.includes(words), `near the download button it says: ${words}`);
      }
      // One way to the app and one way in, in the bar at the top and next to the headline.
      for (const id of ["front-download", "hero-download", "download-button"]) equal(await visitor.getByTestId(id).getAttribute("href"), "/download", `where ${id} leads`);
      for (const id of ["front-sign-in", "hero-sign-in"]) equal(await visitor.getByTestId(id).getAttribute("href"), "/login?lang=en", `where ${id} leads`);
      deepAudit(await audit(visitor), "front page");
      // The books of the front page stand in a bookcase too, in front of the wall of the room, and each
      // paper frame has a bookcase in front of its own wall: the two walls are the only ones loaded.
      await visitor.locator(".hero-shelf .case").first().waitFor();
      equal(await visitor.locator(".hero-shelf .case").count(), 1, "the bookcase of the front page");
      await visitor.locator(".twin").scrollIntoViewIfNeeded();
      await visitor.locator(".twin-browser .case").first().waitFor();
      equal(await visitor.locator(".twin-browser .case").count(), 2, "two bookcases in the frame of the browser");
      equal(await visitor.locator(".twin-phone .case").count(), 1, "one bookcase in the frame of the phone");
      await until(
        async () => (await visitor.evaluate(() => performance.getEntriesByType("resource").filter((e) => e.name.includes("/shelf/wall-")).length)) >= 2,
        "the walls of the front page",
      );
      equal(
        await visitor.evaluate(() => [...new Set(performance.getEntriesByType("resource").map((e) => e.name).filter((name) => name.includes("/shelf/wall-") && !name.includes("normal")).map((name) => name.replace(/^.*\/shelf\//, "")))].sort().join(" ")),
        "wall-cocoa.webp wall-sage.webp",
        "the walls the front page loads",
      );
      await visitor.evaluate(() => window.scrollTo(0, 0));
      // Once the books have settled nothing on the page moves by itself: no flame flickers, nothing loops.
      const looping = await visitor.evaluate(() => Array.from(document.querySelectorAll(".landing *")).filter((element) => getComputedStyle(element).animationName !== "none" && getComputedStyle(element).animationIterationCount === "infinite").length);
      equal(looping, 0, "things on the front page that move without end");
      // Nobody is sent to the sign-in page any more.
      await visitor.waitForTimeout(700);
      equal(visitor.url(), `${WEB}/`, "the address a visitor stays on");
      await visitor.waitForTimeout(900);
      await shot(visitor, "landing-desktop");
      await shot(visitor, "landing-desktop-full", { fullPage: true, animations: "disabled" });

      await visitor.getByTestId("hero-sign-in").click();
      await visitor.getByTestId("login-form").waitFor();
      equal(await visitor.locator("h1").innerText(), "Sign in", "the page the sign-in link leads to");
      await visitor.waitForTimeout(400);
      await shot(visitor, "login");
      deepAudit(await audit(visitor), "sign-in page");
      // The name at the top leads back out.
      await visitor.getByRole("link", { name: "Shelfmark", exact: true }).click();
      await visitor.getByTestId("landing").waitFor();
      await context.close();

      const phone = await newContext({ viewport: { width: 400, height: 860 } });
      const phonePage = await phone.newPage();
      await phonePage.goto(`${WEB}/login`);
      await phonePage.getByTestId("login-form").waitFor();
      await phonePage.waitForTimeout(400);
      await shot(phonePage, "login-mobile");
      deepAudit(await audit(phonePage), "sign-in page on a phone");
      await phone.close();
    },
    null,
  );

  await test(
    "the front page in German, on a phone, with less movement, and without scripts",
    async () => {
      // A reader whose browser speaks German is taken to the German page.
      const german = await newContext({ locale: "de-CH" });
      const gp = await german.newPage();
      await gp.goto(`${WEB}/`);
      await gp.waitForURL(`${WEB}/de`);
      await gp.getByTestId("landing").waitFor();
      equal(await gp.locator("h1").innerText(), "Was du liest,\nkommt ins Regal.", "the German headline");
      equal(await gp.evaluate(() => document.documentElement.lang), "de", "the language the page says it is in");
      equal(await gp.getByTestId("hero-facts").innerText(), "Version 1.3.0, 61 MB, ab Android 8", "the facts in German");
      equal(await gp.getByTestId("front-sign-in").getAttribute("href"), "/login?lang=de", "the way in, in German");
      deepAudit(await audit(gp), "German front page");
      await gp.waitForTimeout(1500);
      await shot(gp, "landing-de");
      // Choosing English is remembered: the address of the site does not send them back.
      await gp.getByTestId("front-lang-en").click();
      await gp.waitForURL(`${WEB}/`);
      await gp.getByTestId("landing").waitFor();
      await gp.waitForTimeout(500);
      equal(gp.url(), `${WEB}/`, "the address after choosing English");
      equal(await gp.locator("h1").innerText(), "Keep your reading\non a shelf.", "the page after choosing English");
      await gp.getByTestId("front-lang-de").click();
      await gp.waitForURL(`${WEB}/de`);
      await german.close();

      const germanHtml = await (await fetch(`${WEB}/de`)).text();
      for (const part of ["<title>Shelfmark: ein Lesetagebuch, das wie ein Bücherregal aussieht</title>", 'lang="de"', "kommt ins Regal.", "7 Kataloge", "18 Designs, 9 davon dunkel und 9 hell", "An der Theke gefragt"]) {
        assert(germanHtml.includes(part), `the German page the server sends holds: ${part}`);
      }
      assert(/<meta property="og:locale" content="de_CH"/.test(germanHtml), "the language of the German link preview");

      // The German page asked for by its address stays German in any browser, and so does the sign-in behind it.
      const english = await newContext();
      const ep = await english.newPage();
      await ep.goto(`${WEB}/de`);
      await ep.getByTestId("landing").waitFor();
      equal(ep.url(), `${WEB}/de`, "the German address in an English browser");
      await ep.waitForTimeout(600);
      equal(await ep.evaluate(() => document.documentElement.lang), "de", "the language the German page says it is in, in an English browser");
      await ep.getByTestId("hero-sign-in").click();
      await ep.getByTestId("login-form").waitFor();
      equal(await ep.locator("h1").innerText(), "Anmelden", "the sign-in page after the German front page");
      await english.close();

      // Phone width: nothing wider than the screen, the bar at the top on one line, the books in several rows.
      const phone = await newContext({ viewport: PHONE });
      const pp = await phone.newPage();
      await pp.goto(`${WEB}/`);
      await pp.getByTestId("hero-shelf").locator("button.spine").first().waitFor();
      deepAudit(await audit(pp), "front page on a phone");
      assert((await pp.locator(".front-head").evaluate((head) => head.getBoundingClientRect().height)) < 90, "the bar at the top fits on one line");
      assert((await pp.getByTestId("hero-shelf").locator(".shelf-row").count()) >= 3, "the books of the hero stand in several rows on a phone");
      equal(await pp.getByTestId("hero-shelf").locator("button.spine").count(), 14, "books on the hero shelf on a phone");
      await pp.waitForTimeout(1500);
      await shot(pp, "landing-mobile-full", { fullPage: true, animations: "disabled" });
      await phone.close();

      // Less movement, when the system asks for it: nothing animates, everything works.
      const calm = await newContext({ reducedMotion: "reduce" });
      const cp = await calm.newPage();
      await cp.goto(`${WEB}/`);
      const spines = cp.getByTestId("hero-shelf").locator("button.spine");
      await spines.first().waitFor();
      await shot(cp, "landing-reduced-motion");
      const moving = await cp.evaluate(() => Array.from(document.querySelectorAll(".landing *")).filter((element) => getComputedStyle(element).animationName !== "none" || getComputedStyle(element).transitionDuration !== "0s").length);
      equal(moving, 0, "things on the front page that would move with reduced motion");
      await cp.getByTestId("hero-shelf").getByRole("button", { name: "Goals" }).click();
      assert((await cp.getByTestId("open-card").innerText()).includes("Books, pages or minutes"), "a book can still be taken off the shelf");
      // The other shelf follows without the beat in between.
      await cp.getByTestId("browser-view").selectOption("LIST");
      equal(await cp.locator('[data-testid="twin-phone"] .twin-frame').getAttribute("data-view"), "LIST", "the phone shelf follows at once with reduced motion");
      await calm.close();

      // Without scripts the page still says everything: all the cards lie open, and the download link is a plain link.
      const bare = await browser.newContext({ javaScriptEnabled: false, viewport: DESKTOP });
      const bp = await bare.newPage();
      await bp.goto(`${WEB}/`);
      equal(await bp.locator(".catalogue-card:visible").count(), 14, "cards a reader without scripts can read");
      // (Looked up by their place, not by their words: the test tool does not read inside "noscript".)
      const standIn = (selector) => bp.evaluate((css) => {
        const element = document.querySelector(css);
        return element && element.getBoundingClientRect().height > 0 ? element.textContent : null;
      }, selector);
      equal(await standIn(".shelf-plain"), "Each card below is something Shelfmark does.", "what stands where the shelf would be");
      equal(await standIn(".twin-plain"), "With scripts switched on, two shelves stand here that follow each other.", "what stands where the two shelves would be");
      equal(await bp.locator(".twin-stage:visible, .card-turn:visible, .shelf-hint:visible").count(), 0, "things that would need scripts and are shown anyway");
      equal(await bp.getByTestId("hero-download").getAttribute("href"), "/download", "the download link without scripts");
      assert(await bp.getByText("What does it cost?").isVisible(), "the questions without scripts");
      await bare.close();
    },
    null,
  );

  await test(
    "a book is taken off the shelf by mouse and by keyboard, and its card says what Shelfmark does",
    async () => {
      const context = await newContext();
      const visitor = await context.newPage();
      await visitor.goto(`${WEB}/`);
      const shelf = visitor.getByTestId("hero-shelf");
      const spines = shelf.locator("button.spine");
      await spines.first().waitFor();
      equal(await spines.count(), 14, "books on the shelf, each a button");
      equal(await shelf.locator("[data-ornament]").count(), 3, "ornaments between them");
      equal(await shelf.getByTestId("leaning").count(), 1, "the last book leans on its neighbour");
      // It is the shelf of the library itself: the same wooden board under the books.
      assert((await shelf.locator(".board").count()) >= 1, "the board the books stand on");
      // Every title can be read whole on its spine, in both languages.
      const cut = () => visitor.locator(".hero-shelf .spine-title span").evaluateAll((all) => all.filter((title) => title.scrollHeight > title.parentElement.clientHeight).map((title) => title.textContent));
      equal((await cut()).join(), "", "titles that do not fit their spine");
      const germanTab = await context.newPage();
      await germanTab.goto(`${WEB}/de`);
      await germanTab.locator(".hero-shelf button.spine").first().waitFor();
      equal((await germanTab.locator(".hero-shelf .spine-title span").evaluateAll((all) => all.filter((title) => title.scrollHeight > title.parentElement.clientHeight).map((title) => title.textContent))).join(), "", "German titles that do not fit their spine");
      await germanTab.close();
      const card = visitor.getByTestId("open-card");
      const pressed = () => shelf.locator('button.spine[aria-pressed="true"]').evaluateAll((all) => all.map((spine) => spine.getAttribute("aria-label")));
      equal((await pressed()).join(), "Scan a barcode", "the book that is off the shelf at first");
      assert((await card.innerText()).includes("A 1") && (await card.innerText()).includes("ISBN barcode"), "its card lies on the desk");
      equal(await visitor.locator(".catalogue-card:visible").count(), 1, "cards on the desk");

      // By mouse.
      await shelf.getByRole("button", { name: "Themes" }).click();
      equal((await pressed()).join(), "Themes", "the book that was clicked");
      const themes = await card.innerText();
      assert(themes.includes("B 4") && themes.includes("18 themes, 9 of them dark and 9 light"), `the card of the themes: ${themes}`);
      equal(await visitor.getByTestId("card-count").innerText(), "Card 7 of 14", "which card it is");
      await until(() => shelf.getByRole("button", { name: "Themes" }).evaluate((spine) => getComputedStyle(spine).translate === "0px -15px"), "the book stands out of the row");
      // The label on the spine and the corner of the card carry the same shelfmark.
      assert((await shelf.getByRole("button", { name: "Themes" }).locator(".spine-label").innerText()) === "B 4", "the shelfmark on the spine");
      await visitor.waitForTimeout(400);
      await shot(visitor, "landing-card");

      // Card by card, like flipping through a drawer.
      await visitor.getByTestId("card-next").click();
      assert((await card.innerText()).includes("Stars in half steps"), "the next card");
      equal((await pressed()).join(), "Stars and spice", "the book on the shelf follows the card");
      await visitor.getByTestId("card-previous").click();
      await visitor.getByTestId("card-previous").click();
      assert((await card.innerText()).includes("20 things to stand between the books"), "two cards back");

      // By keyboard: the skip link leads to the shelf, the arrows walk along the spines, Enter and Space take a book.
      await visitor.goto(`${WEB}/`);
      await spines.first().waitFor();
      await visitor.keyboard.press("Tab");
      equal(await visitor.evaluate(() => document.activeElement?.textContent), "Skip to the shelf", "the first stop of the keyboard");
      await visitor.keyboard.press("Enter");
      await visitor.keyboard.press("Tab");
      const focused = () => visitor.evaluate(() => document.activeElement?.getAttribute("aria-label"));
      equal(await focused(), "Scan a barcode", "the first book takes the focus");
      assert(await visitor.evaluate(() => getComputedStyle(document.activeElement).outlineStyle !== "none"), "the focus can be seen");
      await visitor.keyboard.press("ArrowRight");
      await visitor.keyboard.press("ArrowRight");
      equal(await focused(), "Bring your lists", "two books to the right");
      await visitor.keyboard.press("Enter");
      equal((await pressed()).join(), "Bring your lists", "Enter takes the book");
      assert((await card.innerText()).includes("Goodreads, StoryGraph or any CSV file"), "and its card is read");
      await visitor.keyboard.press("ArrowLeft");
      await visitor.keyboard.press("Space");
      equal((await pressed()).join(), "7 catalogues", "Space does the same one book to the left");
      await visitor.keyboard.press("ArrowLeft");
      await visitor.keyboard.press("ArrowLeft");
      equal(await focused(), "Friends who borrow", "left of the first book comes the last");
      await context.close();
    },
    null,
  );

  await test(
    "two shelves of one sample library follow each other: view, order and ornaments",
    async () => {
      const context = await newContext();
      const visitor = await context.newPage();
      await visitor.goto(`${WEB}/`);
      const frame = (device) => visitor.locator(`[data-testid="twin-${device}"] .twin-frame`);
      await frame("browser").locator(".spine").first().waitFor();
      await frame("phone").locator(".spine").first().waitFor();
      const titles = (device) => frame(device).locator(".spine, .cover-link").evaluateAll((all) => all.map((book) => book.getAttribute("aria-label")));
      // Books here do nothing when clicked, so they are not buttons.
      equal(await frame("browser").locator("button, a").count(), 0, "things in the sample shelf that pretend to be clickable");
      equal((await titles("browser")).join(), (await titles("phone")).join(), "both shelves hold the same books in the same order");
      // The signs of the shelves are those of the library, in the light of the frame, and there is nothing to decorate here.
      equal(await frame("phone").locator(".shelf-heading .brass-label").count(), 2, "labels in brass on the sample shelf");
      equal(await frame("phone").locator(".knob").count(), 0, "knobs on the sample shelf");
      // Side by side in the wide window, one under the other on the phone.
      const tops = (device) => frame(device).locator(".shelf-heading .brass-label").evaluateAll((all) => all.map((heading) => Math.round(heading.getBoundingClientRect().top)));
      const [wideA, wideB] = await tops("browser");
      const [narrowA, narrowB] = await tops("phone");
      assert(wideA === wideB && narrowB > narrowA + 100, `shelves side by side in the browser (${wideA}, ${wideB}), stacked on the phone (${narrowA}, ${narrowB})`);

      // The view, changed in the browser.
      await visitor.getByTestId("browser-view").selectOption("COVERS");
      equal(await frame("browser").getAttribute("data-view"), "COVERS", "the browser shelf changes at once");
      await visitor.locator('[data-testid="twin-phone"] .twin-frame[data-view="COVERS"]').waitFor();
      equal(await visitor.getByTestId("twin-said").innerText(), "Changed in the browser. The phone has followed.", "what the page says about it");
      equal(await visitor.getByTestId("phone-view").inputValue(), "COVERS", "the phone's own control shows the new view");
      assert((await frame("phone").locator(".cover").count()) === 9, "covers on the phone shelf");
      // Ornaments stand among spines only, so their buttons rest in the other views.
      assert(await visitor.getByTestId("phone-candle-left").isDisabled(), "the candle cannot be moved where it does not stand");

      // The order, changed on the phone.
      await visitor.getByTestId("phone-sort").selectOption("TITLE");
      await visitor.locator('[data-testid="twin-browser"] .twin-frame[data-sort="TITLE"]').waitFor();
      equal(await visitor.getByTestId("twin-said").innerText(), "Changed on the phone. The browser has followed.", "what the page says the other way round");
      equal((await titles("browser")).join(), "Heidi,Middlemarch,Moby-Dick,Dracula,Effi Briest,Emma,Frankenstein,Jane Eyre,Walden", "the browser shelf by title, list by list");
      await visitor.getByTestId("phone-sort").selectOption("RATING");
      await visitor.locator('[data-testid="twin-browser"] .twin-frame[data-sort="RATING"]').waitFor();
      equal((await titles("browser"))[0], "Middlemarch", "the best rated book first");
      await visitor.getByTestId("browser-view").selectOption("LIST");
      await visitor.locator('[data-testid="twin-phone"] .twin-frame[data-view="LIST"]').waitFor();
      equal(await frame("phone").locator(".book-row").count(), 9, "rows of the list on the phone");

      // An ornament, moved on the phone and put up in the browser.
      await visitor.getByTestId("phone-view").selectOption("SPINES");
      await visitor.locator('[data-testid="twin-browser"] .twin-frame[data-view="SPINES"]').waitFor();
      const candleAfter = (device) =>
        frame(device)
          .locator(".shelf-section")
          .nth(1)
          .locator(".spine, [data-ornament]")
          .evaluateAll((all) => all.findIndex((thing) => thing.getAttribute("data-ornament") === "CANDLE"));
      equal(await candleAfter("phone"), 2, "books before the candle at first");
      await visitor.getByTestId("phone-candle-right").click();
      equal(await candleAfter("phone"), 3, "books before the candle after moving it on the phone");
      await until(async () => (await candleAfter("browser")) === 3, "the candle has moved in the browser as well");
      await visitor.getByTestId("browser-candle-left").click();
      await visitor.getByTestId("browser-candle-left").click();
      await until(async () => (await candleAfter("phone")) === 1, "and back again, from the browser");
      equal(await frame("phone").locator('[data-ornament="CAT"]').count(), 0, "cats before one was put up");
      await visitor.getByTestId("browser-cat").click();
      await frame("phone").locator('[data-ornament="CAT"]').waitFor();
      equal(await visitor.getByTestId("phone-cat").innerText(), "Remove the cat", "the button on the other side knows the cat is there");
      await visitor.locator(".twin").scrollIntoViewIfNeeded();
      await visitor.waitForTimeout(500);
      await shot(visitor, "landing-two-shelves");
      await context.close();
    },
    null,
  );

  await test(
    "the download link leads to the newest app in the project's releases",
    async () => {
      gateway.seen.length = 0;
      const answer = await fetch(`${WEB}/download`, { redirect: "manual" });
      equal(answer.status, 302, "the answer of the download link");
      equal(answer.headers.get("location"), "https://github.com/TRGamer-tech/shelfmark/releases/download/v1.3.0/Shelfmark-1.3.0-debug.apk", "where it leads: the .apk of the newest release, pre-release or not");
      equal(answer.headers.get("cache-control"), "no-store", "a browser does not keep the answer");
      // Asked again right away, GitHub is not bothered a second time.
      await fetch(`${WEB}/download`, { redirect: "manual" });
      assert(gateway.seen.filter((url) => url.startsWith("/api.github.com/")).length <= 1, `how often GitHub was asked for two downloads: ${gateway.seen.join(" ")}`);
      // In a browser the link on the page is that address.
      const context = await newContext();
      const visitor = await context.newPage();
      await visitor.goto(`${WEB}/`);
      const leaving = visitor.waitForRequest((request) => request.url().startsWith("https://github.com/TRGamer-tech/shelfmark/releases/download/"));
      await visitor.getByTestId("hero-download").click().catch(() => undefined);
      assert((await leaving).url().endsWith("/Shelfmark-1.3.0-debug.apk"), "the browser is sent to the file");
      await context.close();
    },
    null,
  );

  // ------------------------------------------------------------------------------
  console.log("\nAnna, on a desktop, in English");
  const annaContext = await newContext();
  const page = await annaContext.newPage();

  await test(
    "create an account and land on an empty shelf",
    async () => {
      // A page of the library asked for by somebody who is not signed in leads to the sign-in page.
      await page.goto(`${WEB}/lists`);
      await page.getByTestId("login-form").waitFor();
      assert(page.url().endsWith("/login"), "a visitor who is not signed in is sent to the sign-in page");

      await signUp(page, anna);
      await page.getByTestId("empty-library").waitFor();
      equal(await page.getByTestId("still-life").locator("[data-ornament]").count(), 4, "the still life on the empty shelf");
      assert((await page.getByTestId("empty-library").innerText()).includes("Your shelf is still empty"), "the empty shelf says so");
      // The name given when signing up becomes the name of the library, and of the profile friends see.
      const vault = await untilVault(anna, (v) => v.prefs?.profileName === "Anna", "the name in the settings of the library");
      equal(vault.books.length, 0, "books of a new account");
      await until(async () => (await rpc(anna.session.token, "shelfmark_hello")).name === "Anna", "the name on the profile");
      await shot(page, "shelf-empty");
    },
    page,
  );

  await test(
    "somebody who is signed in finds their shelf at the address of the site and never sees the front page",
    async () => {
      const tab = await annaContext.newPage();
      await watchForFrontPage(tab);
      await tab.goto(`${WEB}/`);
      await tab.getByTestId("empty-library").waitFor();
      const seen = await frontPageSeen(tab);
      assert(seen.frames > 3, `the page was watched from its first frame: ${JSON.stringify(seen)}`);
      equal(seen.shown, 0, "frames in which the front page could be seen");
      equal(await tab.getByTestId("landing").count(), 0, "front pages left in the document once the shelf is there");
      equal(await tab.evaluate(() => document.documentElement.dataset.visitor), "in", "who the page takes Anna for");
      // The same at the German address, which has no shelf of its own.
      await tab.goto(`${WEB}/de`);
      await tab.getByTestId("empty-library").waitFor();
      equal(tab.url(), `${WEB}/`, "where the German address leads somebody who is signed in");
      equal((await frontPageSeen(tab)).shown, 0, "frames in which the German front page could be seen");
      await tab.close();
      // The watching itself works: a visitor does see the page.
      const visitors = await newContext();
      const visitor = await visitors.newPage();
      await watchForFrontPage(visitor);
      await visitor.goto(`${WEB}/`);
      await visitor.getByTestId("landing").waitFor();
      await visitor.waitForTimeout(300);
      assert((await frontPageSeen(visitor)).shown > 0, "a visitor sees the front page");
      await visitors.close();
    },
    page,
  );

  await test(
    "add a book by hand",
    async () => {
      await page.getByTestId("add-book").click();
      await page.getByTestId("add-page").waitFor();
      await page.getByTestId("manual-entry").click();
      await page.getByTestId("book-form").waitFor();
      await page.getByTestId("field-title").fill("Dracula");
      await page.getByTestId("field-authors").fill("Bram Stoker");
      await page.getByTestId("field-pages").fill("418");
      await page.getByTestId("field-year").fill("1897");
      await page.getByTestId("format-HARDCOVER").click();
      await page.getByTestId("field-genres").fill("Horror, Classics");
      await page.getByTestId("field-series").fill("Gothic");
      await page.getByTestId("field-series-position").fill("1.5");
      await page.getByTestId("save-book").click();
      await page.getByTestId("book-page").waitFor();
      equal(await page.getByTestId("book-title").innerText(), "Dracula", "the title on the book page");
      const vault = await untilVault(anna, (v) => bookOf(v, "Dracula"), "Dracula");
      const book = bookOf(vault, "Dracula");
      equal(book.authors, "Bram Stoker", "authors");
      equal(book.pageCount, 418, "pages");
      equal(book.format, "HARDCOVER", "format");
      equal(book.seriesPosition, 1.5, "series position");
      // New ids are the time in microseconds, far above the range a phone counts in.
      assert(book.id > 9e14 && Number.isSafeInteger(book.id), `the id ${book.id} is a website id`);
      // Fields that have their default value are left out, as the app does.
      assert(!("status" in book) && !("rating" in book) && !("lendable" in book), "defaults are not written");
    },
    page,
  );

  await test(
    "books for adults stay out of the search until somebody says to be 18, here and for this account alone",
    async () => {
      // What the site's own server says to anybody who asks.
      const answer = async (path) => (await fetch(`${WEB}/api/books/${path}`)).json();
      const titles = ({ results }) => results.map((book) => book.title).sort().join(" | ");
      const everybody = await answer("search?q=nights");
      equal(titles(everybody), "Night watch | Nights in Ghent", "the hits for everybody");
      equal(everybody.hidden, 1, "how many were left out");
      const all = await answer("search?q=nights&adults=1");
      equal(titles(all), "Night watch | Nights | Nights in Ghent", "the hits for adults");
      equal(all.hidden, 0, "how many were left out for them");
      equal(JSON.stringify(await answer(`isbn/${NIGHT_WATCH}`)), JSON.stringify({ book: null, hidden: 1 }), "a book for adults by its number");
      equal((await answer(`isbn/${NIGHT_WATCH}?adults=1`)).book.title, "Night watch", "the same for adults");
      const cover = `covers?title=Night+watch&authors=Lea+Brandt&isbn=${NIGHT_WATCH}`;
      equal((await answer(cover)).covers.length, 0, "covers of a book for adults");
      assert((await answer(`${cover}&adults=1`)).covers.length > 0, "the same for adults");

      const nora = account("Nora");
      await signUpByApi(nora);
      const context = await newContext();
      const np = await context.newPage();
      const kept = () => np.evaluate((id) => localStorage.getItem(`shelfmark.adults.${id}`), nora.session.id);
      const hits = async () => (await np.locator(".hit-title").allInnerTexts()).sort().join(" | ");
      const hint = np.getByTestId("adults-hidden");
      const question = np.getByTestId("age-question");
      await signInOnPage(np, nora);
      await np.getByTestId("nav-shelf").waitFor();
      await np.goto(`${WEB}/add`);
      await np.getByTestId("search-field").fill("nights");
      await np.getByTestId("search-submit").click();
      await hint.waitFor();
      equal(await hint.innerText(), "1 book for adults is hidden.", "what is said about it");
      equal(await hits(), "Night watch | Nights in Ghent", "the hits");
      await np.waitForTimeout(300);
      deepAudit(await audit(np), "a search that left out a book for adults");
      await shot(np, "adults-hidden");

      // The lookup by its number knows more about one of them than the search did: it is put away again.
      await np.getByTestId("search-result").filter({ hasText: "Night watch" }).click();
      await question.waitFor();
      equal(await question.locator("h2").innerText(), "Are you at least 18?", "the question");
      assert((await question.innerText()).includes("This book is meant for adults."), "that it is about this book");
      equal(await np.getByTestId("preview").count(), 0, "the preview of a book for adults");
      await np.waitForTimeout(300);
      deepAudit(await audit(np), "the question for the age");
      await shot(np, "adults-question");
      await question.getByRole("button", { name: "Cancel" }).click();
      await question.waitFor({ state: "detached" });
      equal(await hint.innerText(), "2 books for adults are hidden.", "what is said about both");
      equal(await hits(), "Nights in Ghent", "the hits that are left");
      equal(await kept(), null, "what the browser remembers without an answer");

      // By its number it is not "nothing found".
      await np.getByTestId("search-field").fill(NIGHT_WATCH);
      await np.getByTestId("search-submit").click();
      await hint.filter({ hasText: "1 book for adults is hidden." }).waitFor();
      equal(await np.getByTestId("search-nothing").count(), 0, "that nothing was found");
      await np.getByTestId("adults-show").click();
      await question.waitFor();
      assert(!(await question.innerText()).includes("This book is meant for adults."), "a question about no book in particular");
      await question.getByTestId("confirm").click();
      await np.getByTestId("search-result").filter({ hasText: "Night watch" }).waitFor();
      equal(await hint.count(), 0, "a word about hidden books");
      equal(await kept(), "18", "what the browser remembers");
      await np.getByTestId("search-field").fill("nights");
      await np.getByTestId("search-submit").click();
      await until(async () => (await hits()) === "Night watch | Nights | Nights in Ghent", "all of them are among the hits from now on");
      await np.getByTestId("search-result").filter({ hasText: "Night watch" }).click();
      await np.getByTestId("preview").waitFor();
      await np.waitForTimeout(400);
      equal(await question.count(), 0, "another question");

      // The settings know it. Switching it off needs no question, switching it on does, and other windows follow.
      const other = await context.newPage();
      await other.goto(`${WEB}/settings`);
      const box = (page) => page.getByTestId("adults-switch");
      await box(other).waitFor({ state: "attached" });
      await until(() => box(other).isChecked(), "the settings in another window know it");
      await np.goto(`${WEB}/settings`);
      await until(() => box(np).isChecked(), "the settings know it");
      await box(np).click();
      await until(async () => !(await box(np).isChecked()) && !(await box(other).isChecked()), "both windows have it switched off");
      equal(await kept(), null, "what the browser remembers once it is switched off");
      await box(np).click();
      await question.waitFor();
      await question.getByRole("button", { name: "Cancel" }).click();
      await question.waitFor({ state: "detached" });
      equal(await box(np).isChecked(), false, "the switch without an answer");
      await box(np).click();
      await question.getByTestId("confirm").click();
      await until(() => box(np).isChecked(), "the switch after the answer");
      equal(await kept(), "18", "what the browser remembers then");
      await np.getByTestId("search-card").scrollIntoViewIfNeeded();
      await np.waitForTimeout(300);
      deepAudit(await audit(np), "settings with the switch for books for adults");
      await shot(np, "adults-settings");
      await other.close();

      // The next reader at this computer may be younger.
      await np.getByTestId("sign-out").click();
      await np.getByTestId("login-form").waitFor();
      equal(await kept(), null, "what the browser remembers after signing out");
      await context.close();

      // In German, on a phone.
      const phone = await newContext({ locale: "de-CH", viewport: PHONE });
      const pp = await phone.newPage();
      await signInOnPage(pp, nora);
      await pp.getByTestId("nav-shelf").waitFor();
      await pp.goto(`${WEB}/add`);
      await pp.getByTestId("search-field").fill("nights");
      await pp.getByTestId("search-submit").click();
      equal(await pp.getByTestId("adults-hidden").innerText(), "1 Buch für Erwachsene ist ausgeblendet.", "what is said in German");
      await pp.waitForTimeout(300);
      deepAudit(await audit(pp), "the same on a phone");
      await shot(pp, "adults-hidden-phone");
      await pp.getByTestId("adults-show").click();
      await pp.getByTestId("age-question").waitFor();
      await pp.waitForTimeout(300);
      await shot(pp, "adults-question-phone");
      await phone.close();
    },
    null,
  );

  await test(
    "add a book through the search, with suggestions while typing",
    async () => {
      await page.goto(`${WEB}/add`);
      gateway.seen.length = 0;
      await page.getByTestId("search-field").pressSequentially("der vorl", { delay: 30 });
      await page.getByTestId("search-result").first().waitFor();
      equal(await page.getByTestId("results-heading").innerText(), "Suggestions", "the heading while typing");
      assert(gateway.seen.some((url) => url.startsWith("/openlibrary.org/search.json") && /vorl(\*|%2A)/.test(url)), "Open Library was asked with a wildcard");
      assert(gateway.seen.some((url) => url.startsWith("/lobid.org/")), "lobid was asked for suggestions");
      // The slow union catalogues are not asked on every keystroke.
      assert(!gateway.seen.some((url) => url.startsWith("/sru.k10plus.de/") || url.startsWith("/swisscovery.slsp.ch/")), "the slow catalogues were left alone");

      gateway.seen.length = 0;
      await page.getByTestId("show-all").click();
      await page.getByTestId("results-heading").filter({ hasText: "Results" }).waitFor();
      for (const host of ["openlibrary.org", "www.googleapis.com", "itunes.apple.com", "lobid.org", "services.dnb.de", "sru.k10plus.de", "swisscovery.slsp.ch"]) {
        assert(
          gateway.seen.some((url) => url.startsWith(`/${host}/`)),
          `${host} was asked in the full search`,
        );
      }
      const first = page.getByTestId("search-result").first();
      assert((await first.innerText()).includes("Der Vorleser"), "the novel itself ranks first");
      await first.click();
      await page.getByTestId("preview").waitFor();
      equal(await page.getByTestId("preview-title").innerText(), "Der Vorleser", "the preview");
      await page.getByTestId("pick-READING").click();
      await page.getByTestId("confirm-add").click();
      await page.getByTestId("book-page").waitFor();
      equal(await page.getByTestId("book-title").innerText(), "Der Vorleser", "the book that was added");
      equal(await page.getByTestId("status-READING").getAttribute("aria-checked"), "true", "the list it was put on");
      const vault = await untilVault(anna, (v) => bookOf(v, "Der Vorleser"), "Der Vorleser");
      const book = bookOf(vault, "Der Vorleser");
      equal(book.isbn, "9783257229530", "ISBN from the catalogues");
      equal(book.authors, "Bernhard Schlink", "author from the catalogues");
      equal(book.status, "READING", "status");
      equal(book.startedOn, today, "starting a book stamps the start date");
      assert(book.pageCount > 0 && book.coverUrl.startsWith("https://"), "pages and cover came along");
      await page.locator('[data-testid="book-page"] [data-testid="cover-image"]').first().waitFor();

      // By ISBN, and the book that is already there is flagged.
      await page.goto(`${WEB}/add`);
      await page.getByTestId("search-field").fill("978-3-257-22953-0");
      await page.getByTestId("search-submit").click();
      await page.getByTestId("search-result").first().waitFor();
      await page.getByTestId("already-owned").first().waitFor();
      await page.getByTestId("search-result").first().click();
      await page.getByTestId("open-existing").waitFor();
      await page.getByTestId("open-existing").click();
      await page.getByTestId("book-page").waitFor();
      equal(await page.getByTestId("book-title").innerText(), "Der Vorleser", "the existing book is opened instead of added twice");
      equal((await vaultOf(anna)).vault.books.filter((b) => b.title === "Der Vorleser").length, 1, "copies of the book");
    },
    page,
  );

  await test(
    "change status, rating and spice, and write a review",
    async () => {
      await openBook(page, anna, "Der Vorleser");
      await page.getByTestId("star4").click();
      equal(await page.getByTestId("rating-text").innerText(), "4 / 5", "four stars");
      // Tapping the same star again takes half a star off.
      await page.getByTestId("star4").click();
      equal(await page.getByTestId("rating-text").innerText(), "3.5 / 5", "three and a half stars");
      await page.getByTestId("star5").click();
      await page.getByTestId("star5").click();
      equal(await page.getByTestId("rating-text").innerText(), "4.5 / 5", "four and a half stars");
      await page.getByTestId("spice2").click();
      assert((await page.getByTestId("spice-text").innerText()).includes("2/5"), "two chillies");
      await page.getByTestId("review").fill("Quiet and hard at once.");
      await page.getByTestId("started-on").fill("2026-11-02");
      await page.getByTestId("favourite").click();
      const vault = await untilVault(anna, (v) => bookOf(v, "Der Vorleser").review === "Quiet and hard at once." && bookOf(v, "Der Vorleser").favorite === true, "the review and the heart");
      const book = bookOf(vault, "Der Vorleser");
      equal(book.rating, 4.5, "rating");
      equal(book.spice, 2, "spice");
      equal(book.startedOn, Math.floor(Date.UTC(2026, 10, 2) / 86_400_000), "the start date that was typed in");
      // Moving a book between lists follows the rules of the app.
      await page.getByTestId("status-ABANDONED").click();
      await untilVault(anna, (v) => bookOf(v, "Der Vorleser").status === "ABANDONED", "abandoned");
      await page.getByTestId("status-READING").click();
      const again = bookOf(await untilVault(anna, (v) => bookOf(v, "Der Vorleser").status === "READING", "reading again"), "Der Vorleser");
      equal(again.startedOn, book.startedOn, "a date the reader entered is never overwritten");
      // The review is still there after loading the page anew.
      await page.reload();
      await page.getByTestId("review").waitFor();
      equal(await page.getByTestId("review").inputValue(), "Quiet and hard at once.", "the review after a reload");
      await shot(page, "book", { fullPage: true });
    },
    page,
  );

  await test(
    "log reading sessions until the book is finished",
    async () => {
      const book = await openBook(page, anna, "Der Vorleser");
      await page.getByTestId("log-session").click();
      await page.getByTestId("session-dialog").waitFor();
      equal(await page.getByTestId("session-from").inputValue(), "0", "a first session starts at the beginning");
      await page.getByTestId("session-to").fill("100");
      await page.getByTestId("session-minutes").fill("50");
      await page.getByTestId("session-save").click();
      await page.getByTestId("current-page").filter({ hasText: "100" }).waitFor();
      let vault = await untilVault(anna, (v) => v.sessions?.length === 1, "the first session");
      equal(vault.sessions[0].endPage, 100, "end page");
      equal(vault.sessions[0].minutes, 50, "minutes");
      assert(!("startPage" in vault.sessions[0]), "a start page of zero is the default and is left out");
      equal(bookOf(vault, "Der Vorleser").currentPage, 100, "the bookmark");

      // The bookmark can also be set directly, behind the tab about reading.
      await page.getByTestId("tab-reading").click();
      await page.getByTestId("page-field").fill("120");
      await page.getByTestId("page-set").click();
      await page.getByTestId("current-page").filter({ hasText: "120" }).waitFor();
      await page.getByTestId("tab-overview").click();

      // Reading on past the end is not possible.
      await page.getByTestId("log-session").click();
      equal(await page.getByTestId("session-from").inputValue(), "120", "the next session starts where the bookmark is");
      await page.getByTestId("session-to").fill(String(book.pageCount + 5));
      assert(await page.getByTestId("session-save").isDisabled(), "a page beyond the last one cannot be saved");
      // Reaching the last page finishes the book.
      await page.getByTestId("session-to").fill(String(book.pageCount));
      await page.getByTestId("session-minutes").fill("95");
      await page.getByTestId("session-save").click();
      await page.locator('[data-testid="status-READ"][aria-checked="true"]').waitFor();
      vault = await untilVault(anna, (v) => bookOf(v, "Der Vorleser").status === "READ", "the finished book");
      const finished = bookOf(vault, "Der Vorleser");
      equal(finished.finishedOn, today, "finishing stamps the end date");
      equal(finished.readCount, 1, "times read");
      equal(finished.currentPage, book.pageCount, "the bookmark at the end");
      equal(await page.getByTestId("finished-on").inputValue(), isoToday, "the end date on the page");
      await page.getByTestId("tab-reading").click();
      equal(await page.getByTestId("session-row").count(), 2, "sessions listed");
    },
    page,
  );

  let holidayId = 0;
  await test(
    "create lists, put a book on one, and see it as a shelf of its own",
    async () => {
      await page.goto(`${WEB}/lists`);
      await page.getByTestId("new-list").click();
      await page.getByTestId("name-field").fill("Holiday");
      await page.getByTestId("name-save").click();
      await page.getByTestId("list-row").filter({ hasText: "Holiday" }).waitFor();
      await page.getByTestId("new-list").click();
      await page.getByTestId("name-field").fill("Some day");
      await page.getByTestId("name-save").click();
      await page.getByTestId("list-row").filter({ hasText: "Some day" }).waitFor();
      // Rename one: the three dots on its drawer have a menu.
      await page.getByTestId("list-row").filter({ hasText: "Some day" }).getByTestId("list-menu").click();
      await page.getByTestId("rename-list").click();
      await page.getByTestId("name-field").fill("Someday");
      await page.getByTestId("name-save").click();
      let vault = await untilVault(anna, (v) => v.shelves.some((s) => s.name === "Someday") && v.shelves.some((s) => s.name === "Holiday"), "both lists");
      holidayId = vault.shelves.find((s) => s.name === "Holiday").id;
      const somedayId = vault.shelves.find((s) => s.name === "Someday").id;

      // Put Dracula on the holiday list, from its own page.
      const dracula = await openBook(page, anna, "Dracula");
      await page.getByTestId(`list-chip-${holidayId}`).click();
      vault = await untilVault(anna, (v) => v.links.some((l) => l.bookId === dracula.id && l.shelfId === holidayId), "the link between book and list");

      // On the shelf every list is a shelf of its own, also the empty one, which says what it waits for.
      await page.goto(`${WEB}/`);
      await page.getByTestId(`shelf-list_${holidayId}`).waitFor();
      assert((await page.getByTestId(`shelf-list_${holidayId}`).innerText()).includes("Holiday"), "the list is a shelf");
      await page.getByTestId(`empty-shelf-list_${somedayId}`).waitFor();
      assert((await page.getByTestId(`empty-shelf-list_${somedayId}`).innerText()).includes("This shelf is still empty"), "the empty shelf has its hint");
      // The books of a list by themselves.
      await page.goto(`${WEB}/lists`);
      await page.getByTestId("list-row").filter({ hasText: "Holiday" }).getByTestId("open-list").click();
      await page.getByTestId(`shelf-list_${holidayId}`).waitFor();
      assert(page.url().includes(`list=${holidayId}`), "the list is in the address");
      equal(await page.locator('[data-testid="cover"]').count(), 1, "books on the list");

      // Delete the other list. Its books would stay.
      await page.goto(`${WEB}/lists`);
      await page.getByTestId("list-row").filter({ hasText: "Someday" }).getByTestId("list-menu").click();
      await page.getByTestId("delete-list").click();
      await page.getByTestId("confirm").click();
      vault = await untilVault(anna, (v) => v.shelves.length === 1, "one list left");
      equal(vault.books.length, 2, "the books are untouched");
    },
    page,
  );

  await test(
    "add a quote, a note and a purchase",
    async () => {
      await page.goto(`${WEB}/quotes`);
      await page.getByTestId("add-quote").click();
      await page.getByTestId("quote-book").selectOption({ label: "Der Vorleser" });
      await page.getByTestId("quote-text").fill("I revealed nothing then that I should have kept silent about.");
      await page.getByTestId("quote-page").fill("129");
      await page.getByTestId("quote-save").click();
      await page.getByTestId("quote-card").waitFor();
      equal(await page.getByTestId("quote-card").locator(".running-head-page").innerText(), "129", "the page of the quote, in the running head of its page");
      // Edit it.
      await page.getByTestId("quote-card").locator("button").first().click();
      await page.getByTestId("quote-text").fill("I revealed nothing that I should have kept silent about.");
      await page.getByTestId("quote-save").click();
      let vault = await untilVault(anna, (v) => v.quotes[0]?.text === "I revealed nothing that I should have kept silent about.", "the edited quote");
      equal(vault.quotes.length, 1, "quotes");
      equal(vault.quotes[0].page, 129, "page of the quote");
      // A second one, which is then deleted again.
      await page.getByTestId("add-quote").click();
      await page.getByTestId("quote-book").selectOption({ label: "Dracula" });
      await page.getByTestId("quote-text").fill("Listen to them, the children of the night.");
      await page.getByTestId("quote-save").click();
      await untilVault(anna, (v) => v.quotes.length === 2, "two quotes");
      await page.getByTestId("quote-card").filter({ hasText: "children of the night" }).locator("button").first().click();
      await page.getByTestId("quote-delete").click();
      await page.getByTestId("confirm").click();
      await untilVault(anna, (v) => v.quotes.length === 1, "one quote again");

      const book = await openBook(page, anna, "Der Vorleser");
      await page.getByTestId("tab-notes").click();
      await page.getByTestId("add-note").click();
      await page.getByTestId("note-title").fill("People");
      await page.getByTestId("note-text").fill("Hanna keeps the secret to the end.");
      await page.getByTestId("note-save").click();
      await page.getByTestId("note-row").waitFor();
      await page.getByTestId("tab-quotes").click();
      equal(await page.getByTestId("quote-row").count(), 1, "the quote on the page of its book");
      await page.getByTestId("tab-overview").click();
      await page.getByTestId("add-purchase").click();
      await page.getByTestId("purchase-price").fill("14.90");
      await page.getByTestId("purchase-currency").fill("CHF");
      await page.getByTestId("purchase-store").fill("Orell");
      await page.getByTestId("purchase-save").click();
      await page.getByTestId("purchase-row").waitFor();
      assert((await page.getByTestId("purchase-row").innerText()).includes("14.90 CHF"), "the price with its currency");
      vault = await untilVault(anna, (v) => v.notes?.length === 1 && v.purchases?.length === 1, "the note and the purchase");
      equal(vault.notes[0].bookId, book.id, "the note belongs to the book");
      equal(vault.purchases[0].price, 14.9, "price");
      equal(vault.purchases[0].day, today, "the day of the purchase");
    },
    page,
  );

  await test(
    "statistics, goals, calendar, recap and milestones",
    async () => {
      await page.goto(`${WEB}/stats/goals`);
      await page.getByTestId("new-goal").click();
      await page.getByTestId("goal-dialog").waitFor();
      equal(await page.getByTestId("goal-target").inputValue(), "12", "a new goal starts as twelve books a year");
      await page.getByTestId("goal-save").click();
      await page.getByTestId("goal-card").waitFor();
      equal(await page.getByTestId("goal-done").innerText(), "1 of 12 books", "progress of the goal");
      const vault = await untilVault(anna, (v) => v.goals?.length === 1, "the goal");
      equal(vault.goals[0].repeat, "YEARLY", "repeat");
      equal(vault.goals[0].target, 12, "target");
      assert("startDay" in vault.goals[0] && "endDay" in vault.goals[0], "the days of a goal are always written, the app needs them");

      await page.goto(`${WEB}/stats`);
      await page.getByTestId("year-card").waitFor();
      const inLedger = async (row) => (await page.getByTestId(`ledger-${row}`).innerText()).replace(/\s+/g, " ").trim();
      assert(/Books finished 1$/.test(await inLedger("BOOKS")), `one book finished this year: ${await inLedger("BOOKS")}`);
      const pages = bookOf(vault, "Der Vorleser").pageCount;
      // The first session read 100 pages, the second went from 120 to the end. Nobody logged the 20 between them, and they count all the same.
      assert((await inLedger("PAGES")).endsWith(` ${pages}`), `pages read this year: ${await inLedger("PAGES")}`);
      assert((await inLedger("TIME")).endsWith("2 h 25 min"), `reading time this year: ${await inLedger("TIME")}`);
      const goals = await page.getByTestId("goals-card").innerText();
      assert(goals.includes("Goal: 12 books") && goals.includes("1 of 12 books"), `the goal on the statistics page: ${goals}`);
      // The book lies in the month it was finished in.
      const month = page.getByTestId(`month-${new Date().getUTCMonth() + 1}`);
      assert((await month.getAttribute("aria-label")).endsWith(": 1 book"), `this month: ${await month.getAttribute("aria-label")}`);
      await month.click();
      equal(await page.getByTestId("month-slip").getByTestId("slip-book").count(), 1, "books on the slip of this month");
      assert((await page.getByTestId("month-slip").innerText()).includes("Der Vorleser"), "the book on the slip of this month");
      await shot(page, "stats", { fullPage: true });

      await page.getByTestId("open-calendar").click();
      await page.getByTestId("calendar-page").waitFor();
      const day = new Date().getUTCDate();
      await page.getByTestId(`day-${day}`).getByTestId("small-cover").waitFor();
      // In a wide window the slip of today hangs beside the days from the start.
      await page.getByTestId("day-card").waitFor();
      const card = await page.getByTestId("day-card").innerText();
      assert(card.includes("Der Vorleser") && card.includes("Finished"), `the day knows what was read and finished: ${card}`);
      assert((await page.getByTestId("month-summary").innerText()).includes("1 finished"), "the summary of the month");
      await page.getByTestId("heatmap").waitFor();
      await shot(page, "calendar", { fullPage: true });
      await page.getByTestId("calendar-prev").click();
      assert((await page.getByTestId("month-summary").innerText()).startsWith("0 pages"), "nothing was read the month before");

      await page.goto(`${WEB}/stats/recap`);
      await page.getByTestId("recap-numbers").waitFor();
      const numbers = await page.getByTestId("recap-numbers").innerText();
      assert(/Books finished\s+1\s/i.test(numbers) && /Sessions\s+2\s/i.test(numbers), `the month in numbers: ${numbers}`);
      assert((await page.getByTestId("reader-type").innerText()).trim().length > 3, "the kind of reader has a name");
      assert((await page.getByTestId("recap-page").innerText()).includes("14.90 CHF"), "money spent on books");
      await shot(page, "recap", { fullPage: true });
      await page.getByTestId("recap-year").click();
      equal(await page.getByTestId("recap-period").innerText(), String(new Date().getUTCFullYear()), "the recap of the year");

      await page.goto(`${WEB}/stats/milestones`);
      await page.getByTestId("milestone-BOOKS").waitFor();
      equal(await page.getByTestId("milestone-BOOKS").getByTestId("milestone-value").innerText(), "1", "books finished");
      equal(await page.getByTestId("milestone-SESSIONS").getByTestId("milestone-value").innerText(), "2", "sessions");
      equal(await page.getByTestId("milestone-REVIEWS").getByTestId("milestone-value").innerText(), "1", "reviews");
      equal(await page.getByTestId("milestone-QUOTES").getByTestId("milestone-value").innerText(), "1", "quotes");
      assert((await page.getByTestId("timeline-item").first().innerText()).includes("Book number 1 finished"), "the journey remembers the first book");
      await shot(page, "milestones", { fullPage: true });
    },
    page,
  );

  await test(
    "view, sort and motion are kept in the library, so the shelf looks the same on every device",
    async () => {
      await addByHand(page, { title: "Faust", authors: "Johann Wolfgang von Goethe", pages: 320 });
      await addByHand(page, { title: "Emma", authors: "Jane Austen", pages: 474 });
      await page.goto(`${WEB}/`);
      // A new library opens the way the app does: covers, recently added first.
      await page.getByTestId("cover-shelf").waitFor();
      await onCard(page, "view-SPINES");
      await page.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await untilVault(anna, (v) => v.prefs.viewMode === "SPINES", "the view in the settings of the library");
      await onCard(page, "sort-TITLE");
      await untilVault(anna, (v) => v.prefs.sort === "TITLE", "the sort order in the settings of the library");
      // Sorted by title, ignoring nothing here: Dracula, Emma, Faust stand in that order on the unread shelf.
      const unread = page.locator("section", { has: page.getByTestId("shelf-NONE") });
      const titles = await unread.locator('[data-testid="spine"], [data-testid="leaning"]').evaluateAll((spines) => spines.map((spine) => spine.getAttribute("aria-label")));
      equal(titles.join(", "), "Dracula, Emma, Faust", "the order on the shelf");
      // The last book of a shelf that is not full leans on its neighbour.
      equal(await unread.getByTestId("leaning").count(), 1, "leaning books on the unread shelf");
      equal(await unread.getByTestId("leaning").getAttribute("aria-label"), "Faust", "the book that leans");

      // A phone that changes the view is followed by the website: here the server is changed directly.
      const { vault, revision } = await vaultOf(anna);
      await rpc(anna.session.token, "shelfmark_vault_push", { p_payload: { ...vault, prefs: { ...vault.prefs, viewMode: "LIST", sort: "AUTHOR" } }, p_expected: revision });
      await page.evaluate(() => window.dispatchEvent(new Event("focus")));
      await page.getByTestId("book-list").waitFor();
      const rows = await page.getByTestId("book-row").evaluateAll((items) => items.map((item) => item.querySelector(".book-row-title").textContent));
      equal(rows.join(", "), "Emma, Faust, Der Vorleser, Dracula", "the list sorted by surname, as the phone asked");
      // And it survives loading the page anew, because it lives in the library and not in this browser.
      await page.reload();
      await page.getByTestId("book-list").waitFor();
      equal(await page.evaluate(() => Object.keys(localStorage).filter((key) => /view|sort|motion/i.test(key)).length), 0, "nothing about view, sort or motion is kept in the browser");
      await onCard(page, "view-SPINES");
      await page.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await onCard(page, "sort-ADDED");
      await untilVault(anna, (v) => v.prefs.viewMode === "SPINES" && !("sort" in v.prefs), "spines again, and the default order left out");
    },
    page,
  );

  await test(
    "ornaments stand between the spines and can be added, moved and removed",
    async () => {
      await page.goto(`${WEB}/`);
      await page.getByTestId("decorate-READ").click();
      await page.getByTestId("decorate-view").waitFor();
      assert(await page.getByTestId("decorate-shelf-READ").isChecked(), "the view is about the shelf its button stands on");
      await page.getByText("Nothing stands here yet. Tap something below.").waitFor();
      equal(await page.locator(".decorate-things button").count(), 20, "things to choose from");
      for (const kind of ["CANDLE", "MUG", "CAT"]) await page.getByTestId(`add-ornament-${kind}`).click();
      equal(await page.getByTestId("ornament-row").count(), 3, "ornaments in the list");
      let vault = await untilVault(anna, (v) => v.ornaments?.length === 3, "three ornaments");
      assert(
        vault.ornaments.every((o) => o.shelfKey === "READ" && o.position === 1),
        "new ornaments stand at the end of the shelf",
      );
      // Move the candle to the start of the shelf and take the mug away again.
      await page.getByTestId("ornament-row").first().getByRole("button", { name: /Move left/ }).click();
      await page.getByTestId("ornament-row").filter({ hasText: "At the start of the shelf" }).waitFor();
      await page.getByTestId("ornament-row").filter({ hasText: "Mug" }).getByRole("button", { name: /Delete/ }).click();
      vault = await untilVault(anna, (v) => v.ornaments.length === 2, "two ornaments");
      assert(!("position" in vault.ornaments.find((o) => o.kind === "CANDLE")), "position zero is the default and is left out");
      await doneDecorating(page);
      const shelf = page.locator("section", { has: page.getByTestId("shelf-READ") });
      const order = await shelf.locator(".shelf-row-spines > *").evaluateAll((things) => things.map((thing) => thing.getAttribute("data-ornament") ?? thing.getAttribute("aria-label")));
      equal(order.join(", "), "CANDLE, Der Vorleser, CAT", "what stands on the shelf, in order");
      equal(await shelf.locator('[data-ornament="CANDLE"]').getAttribute("aria-label"), "Candle", "an ornament says what it is");
      // An ornament behind the last book holds the row up: nothing leans here.
      equal(await shelf.getByTestId("leaning").count(), 0, "leaning books next to an ornament");

      // The candle lights the shelf, and its light flickers, unless the reader switched the lively
      // shelf off or the browser asks for calm. Then it burns, still.
      const lights = () =>
        page.evaluate(() => {
          const all = Array.from(document.querySelectorAll(".bookcase .light, .bookcase .glow"));
          return { lit: all.length > 0, onBook: document.querySelectorAll(".spine-body > .light").length > 0, flickering: all.filter((e) => e.getAnimations().some((a) => a.effect.getComputedTiming().iterations === Infinity)).length };
        });
      const lively = async (moves, what) => until(async () => { const now = await lights(); return now.lit && now.onBook && now.flickering > 0 === moves; }, what);
      await lively(true, "the light of the candle flickers on a lively shelf");
      await page.emulateMedia({ reducedMotion: "reduce" });
      await lively(false, "the light of the candle stands still when the browser asks for reduced motion");
      await page.emulateMedia({ reducedMotion: "no-preference" });
      await decorate(page, "mood");
      await page.getByTestId("motion").click();
      await untilVault(anna, (v) => v.prefs.motion === false, "motion switched off in the library");
      await page.goto(`${WEB}/`);
      await page.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      equal(await page.evaluate(() => document.documentElement.dataset.motion), "off", "the page knows that motion is off");
      await lively(false, "the light of the candle stands still with motion switched off");
      equal(await page.locator("canvas.scene").count(), 0, "a scene that follows the reader, with motion switched off");
      equal(await page.locator(".room .flame-frame").count() > 0, true, "the flame of a candle that stands still");
      const moving = await page.evaluate(() => Array.from(document.querySelectorAll("*")).filter((element) => getComputedStyle(element).animationName !== "none").length);
      equal(moving, 0, "things that still move with motion switched off");
      equal(await page.evaluate(() => document.getAnimations().filter((a) => a.playState === "running" && a.effect.getComputedTiming().iterations === Infinity).length), 0, "things that move without end with motion switched off");
      await decorate(page, "mood");
      await page.getByTestId("motion").click();
      await untilVault(anna, (v) => !("motion" in v.prefs), "motion on again, which is the default and left out");
    },
    page,
  );

  let uploaded = "";
  await test(
    "upload a cover picture, and see it on the shelf",
    async () => {
      // A phone photographed the cover of a book: it noted the name of its file in the book.
      const photographOnPhone = async (title, file) => {
        await waitSaved(page);
        const { vault, revision } = await vaultOf(anna);
        await rpc(anna.session.token, "shelfmark_vault_push", { p_payload: { ...vault, books: vault.books.map((b) => (b.title === title ? { ...b, coverPath: file } : b)) }, p_expected: revision });
      };
      await photographOnPhone("Dracula", "photo-dracula.jpg");
      const dracula = await openBook(page, anna, "Dracula");
      equal(dracula.coverPath, "photo-dracula.jpg", "the photo on the phone before anything is uploaded");
      await page.getByRole("link", { name: "Edit" }).click();
      await page.getByTestId("book-form").waitFor();
      // A photo as a phone takes it, far larger than a cover needs to be.
      writeFileSync(`${OUTPUT}cover-large.png`, png(1600, 2400, [110, 40, 46]));
      await page.getByTestId("cover-file").setInputFiles(`${OUTPUT}cover-large.png`);
      const picture = page.locator('[data-testid="book-form"] img[src*="/storage/v1/object/public/shelfmark-covers/"]');
      await picture.waitFor();
      uploaded = await picture.getAttribute("src");
      assert(uploaded.startsWith(`${SERVER}/storage/v1/object/public/shelfmark-covers/${anna.session.id}/`) && uploaded.endsWith(".jpg"), `the address of the picture: ${uploaded}`);
      // Nothing else in the form changed by uploading.
      equal(await page.getByTestId("field-title").inputValue(), "Dracula", "the title after uploading");
      await page.getByTestId("save-book").click();
      await page.getByTestId("book-page").waitFor();
      const vault = await untilVault(anna, (v) => bookOf(v, "Dracula").coverUrl === uploaded, "the address of the cover in the library");
      equal(bookOf(vault, "Dracula").pageCount, dracula.pageCount, "the rest of the book is untouched");
      // The phone that took the old photo would go on showing it, and upload it again over the new address.
      assert(!("coverPath" in bookOf(vault, "Dracula")), "an uploaded cover clears the name of the photo on the phone");

      // What was uploaded is a JPEG of at most 1000 pixels on the longer side, and anybody with the address can fetch it.
      const response = await fetch(uploaded);
      equal(response.status, 200, "fetching the cover without signing in");
      equal(response.headers.get("content-type"), "image/jpeg", "the kind of picture");
      const bytes = Buffer.from(await response.arrayBuffer());
      const size = jpegSize(bytes);
      assert(size && size.height === 1000 && size.width === 667, `scaled down to 667 x 1000: ${JSON.stringify(size)}`);
      assert(bytes.length < 2 * 1024 * 1024, "small enough for the server");

      // On the shelf, in every view that shows covers.
      await page.goto(`${WEB}/`);
      await onCard(page, "view-COVERS");
      const onShelf = page.locator(`[data-testid="cover-shelf"] img[src="${uploaded}"]`).first();
      await onShelf.waitFor();
      await until(() => onShelf.evaluate((img) => img.complete && img.naturalWidth === 667), "the uploaded cover is drawn on the shelf");
      await page.waitForTimeout(600);
      await shot(page, "shelf-covers", { fullPage: true });

      // A failed upload is said in a few words and changes nothing.
      await page.goto(`${WEB}/book/edit?id=${dracula.id}`);
      await page.getByTestId("book-form").waitFor();
      await page.route("**/storage/v1/object/shelfmark-covers/**", (route) => (route.request().method() === "POST" ? route.fulfill({ status: 400, contentType: "application/json", body: '{"statusCode":"413","error":"Payload too large"}' }) : route.continue()));
      await page.getByTestId("cover-file").setInputFiles(`${OUTPUT}cover-large.png`);
      await page.getByTestId("cover-problem").waitFor();
      equal(await page.getByTestId("cover-problem").innerText(), "The picture could not be uploaded.", "the words for a failed upload");
      equal(await picture.getAttribute("src"), uploaded, "the cover after a failed upload");
      await page.unroute("**/storage/v1/object/shelfmark-covers/**");
      // Somebody else's folder is closed, whatever the website would send.
      const foreign = await fetch(`${SERVER}/storage/v1/object/shelfmark-covers/00000000-0000-4000-8000-000000000000/x.jpg`, {
        method: "POST",
        headers: { apikey: KEY, Authorization: `Bearer ${anna.session.token}`, "Content-Type": "image/jpeg", "x-upsert": "true" },
        body: bytes,
      });
      assert(!foreign.ok, "writing below another account's folder is refused");

      // Picking a cover from the catalogues works from the same form, and clears the photo of the phone as well.
      await photographOnPhone("Faust", "photo-faust.jpg");
      const faust = bookOf((await vaultOf(anna)).vault, "Faust");
      await page.goto(`${WEB}/book/edit?id=${faust.id}`);
      await page.getByTestId("field-isbn").fill("9783257229530");
      await page.getByTestId("search-cover").click();
      await page.getByTestId("cover-choice").first().waitFor();
      await page.getByTestId("cover-choice").first().click();
      const chosen = await page.locator('[data-testid="book-form"] [data-testid="cover-image"]').getAttribute("src");
      assert(chosen.startsWith("https://covers.openlibrary.org/"), `a cover from the catalogues: ${chosen}`);
      await page.getByTestId("field-isbn").fill("");
      await page.getByTestId("save-book").click();
      await page.getByTestId("book-page").waitFor();
      const picked = bookOf(await untilVault(anna, (v) => bookOf(v, "Faust").coverUrl === chosen, "the cover from the catalogues"), "Faust");
      assert(!("coverPath" in picked), "a cover from the catalogues clears the name of the photo on the phone");
      // So does pasting an address.
      await photographOnPhone("Faust", "photo-faust-2.jpg");
      await page.goto(`${WEB}/book/edit?id=${faust.id}`);
      await page.getByTestId("book-form").waitFor();
      await page.getByTestId("cover-address").fill("https://example.org/faust.jpg");
      await page.getByTestId("cover-address-use").click();
      await page.getByTestId("save-book").click();
      await page.getByTestId("book-page").waitFor();
      const pasted = bookOf(await untilVault(anna, (v) => bookOf(v, "Faust").coverUrl === "https://example.org/faust.jpg", "the pasted address"), "Faust");
      assert(!("coverPath" in pasted), "a pasted address clears the name of the photo on the phone");

      // A book whose cover is only a photo on a phone gets the drawn cover here.
      await photographOnPhone("Emma", "cover_emma.jpg");
      const emma = bookOf((await vaultOf(anna)).vault, "Emma");
      await page.goto(`${WEB}/book?id=${emma.id}`);
      await page.getByTestId("book-page").waitFor();
      equal(await page.locator('[data-testid="book-page"] [data-testid="cover-image"]').count(), 0, "pictures on a book that has only a photo on the phone");
      assert((await page.locator('[data-testid="book-page"] .cloth-plate-title').innerText()).includes("Emma"), "the drawn cover carries the title");
      // Correcting something else about that book leaves its photo alone.
      await page.goto(`${WEB}/book/edit?id=${emma.id}`);
      await page.getByTestId("book-form").waitFor();
      await page.getByTestId("field-publisher").fill("John Murray");
      await page.getByTestId("save-book").click();
      await page.getByTestId("book-page").waitFor();
      const corrected = bookOf(await untilVault(anna, (v) => bookOf(v, "Emma").publisher === "John Murray", "the corrected publisher"), "Emma");
      equal(corrected.coverPath, "cover_emma.jpg", "the photo on the phone after another field was edited");
      assert(!corrected.coverUrl, "no address is invented for a photo that only the phone has");
    },
    page,
  );

  await test(
    "themes: the 18 of the app, the system setting, and one of my own",
    async () => {
      const background = () => page.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue("--bg").trim());
      await page.goto(`${WEB}/settings`);
      await page.getByTestId("theme-card").waitFor();
      equal(await page.locator('[data-testid^="theme-"][aria-pressed]').count(), 19, "the system setting and 18 themes to choose from");
      // "System" follows the browser: Paper in the light.
      equal(await background(), "#f5f1ea", "the system theme in a light browser");
      await page.emulateMedia({ colorScheme: "dark" });
      await until(async () => (await background()) === "#1f1a17", "the system theme in a dark browser is Ember");
      await page.emulateMedia({ colorScheme: "light" });

      await page.getByTestId("theme-ember").click();
      await until(async () => (await background()) === "#1f1a17", "Ember");
      await untilVault(anna, (v) => v.prefs.theme === "ember", "the theme in the library");
      await page.goto(`${WEB}/`);
      await onCard(page, "view-SPINES");
      await page.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await page.waitForTimeout(900);
      await shot(page, "shelf-dark");
      deepAudit(await audit(page), "shelf in the dark");
      // The wall behind the bookcase is the one Ember comes with, and no other is ever fetched.
      const walls = () =>
        page.evaluate(() => [...new Set(performance.getEntriesByType("resource").map((e) => e.name).filter((name) => name.includes("/shelf/wall-") && !name.includes("normal")).map((name) => name.replace(/^.*\/shelf\//, "")))].sort().join(" "));
      await until(async () => (await walls()) !== "", "the wall is loaded");
      equal(await walls(), "wall-cocoa.webp", "only the wall of Ember");
      // One wall behind all of the page, and the scene in front of it wherever the page is scrolled to.
      equal(JSON.stringify(await wallPlace(page)), JSON.stringify({ fills: true, live: true, covered: true }), "the wall behind the shelf page");

      // A theme of one's own, from four colours.
      await page.goto(`${WEB}/settings`);
      await page.getByTestId("new-theme").click();
      await page.getByTestId("theme-name").fill("Moor");
      for (const [part, hex] of [["background", "#101510"], ["card", "#1C241C"], ["accent", "#7BC47F"], ["text", "#E8F0E8"]]) {
        await page.getByTestId(`colour-${part}`).click();
        await page.getByTestId("colour-hex").fill(hex);
        await page.getByTestId("colour-ok").click();
      }
      await page.getByTestId("theme-save").click();
      await until(async () => (await background()) === "#101510", "the page in my own colours");
      const vault = await untilVault(anna, (v) => v.prefs.customThemes?.length === 1 && v.prefs.theme.startsWith("custom:"), "the theme of my own in the library");
      const mine = vault.prefs.customThemes[0];
      // Colours are stored the way Android stores them: signed 32 bit numbers with the alpha on top.
      equal(mine.background, -15723248, "the background as Android writes it");
      equal(mine.accent, -8665985, "the accent as Android writes it");
      equal(vault.prefs.theme, `custom:${mine.id}`, "the key of the theme");
      await page.goto(`${WEB}/`);
      await page.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await page.waitForTimeout(600);
      await shot(page, "shelf-own-theme");

      await page.goto(`${WEB}/settings`);
      await page.getByTestId("theme-paper").click();
      await until(async () => (await background()) === "#f5f1ea", "Paper");
      await untilVault(anna, (v) => v.prefs.theme === "paper", "Paper in the library");
      await page.goto(`${WEB}/`);
      await page.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await page.waitForTimeout(900);
      await shot(page, "shelf-light");
      await until(async () => (await walls()) !== "", "the wall is loaded");
      equal(await walls(), "wall-sage.webp", "only the wall of Paper");
      // The darkest and the lightest point of each wall picture are the ones the labels and the
      // outlines of away books are made readable on (WALL_EXTREMES in src/lib/walls.ts).
      const probe = await page.context().newPage();
      await probe.goto(`${WEB}/shelf/wall-sage.webp`);
      const written = readFileSync(new URL("../src/lib/walls.ts", import.meta.url), "utf8").match(/WALL_EXTREMES[^=]*=\s*(\{[\s\S]*?\n\});/)[1];
      const extremes = JSON.parse(written.replace(/,(\s*[\]}])/g, "$1"));
      const wallNames = Object.keys(extremes);
      equal(wallNames.length, 47, "every wall has its darkest and lightest point written down");
      const colours = ["sage", "rose", "sky", "sand", "lavender", "forest", "midnight", "plum", "cocoa", "charcoal"];
      const measured = await probe.evaluate(async (names) => {
        const out = {};
        for (const name of names) {
          const picture = new Image();
          picture.src = `/shelf/wall-${name}.webp`;
          await picture.decode();
          const canvas = document.createElement("canvas");
          canvas.width = picture.naturalWidth;
          canvas.height = picture.naturalHeight;
          const context = canvas.getContext("2d", { willReadFrequently: true });
          context.drawImage(picture, 0, 0);
          const data = context.getImageData(0, 0, canvas.width, canvas.height).data;
          const linear = (c) => (c / 255 <= 0.03928 ? c / 255 / 12.92 : ((c / 255 + 0.055) / 1.055) ** 2.4);
          let low = [Infinity, null];
          let high = [-Infinity, null];
          for (let i = 0; i < data.length; i += 4) {
            const l = 0.2126 * linear(data[i]) + 0.7152 * linear(data[i + 1]) + 0.0722 * linear(data[i + 2]);
            if (l < low[0]) low = [l, [data[i], data[i + 1], data[i + 2]]];
            if (l > high[0]) high = [l, [data[i], data[i + 1], data[i + 2]]];
          }
          out[name] = [low[1], high[1]];
        }
        return out;
      }, wallNames);
      await probe.close();
      for (const name of wallNames) {
        // Decoders may differ by a step or two in a channel.
        const near = measured[name].every((rgb, i) => rgb.every((c, k) => Math.abs(c - extremes[name][i][k]) <= 3));
        assert(near, `the ${name} wall's darkest and lightest point: measured ${JSON.stringify(measured[name])}, written ${JSON.stringify(extremes[name])}`);
      }
      // The small squares to choose a wall by are pieces of their walls (tools/wallpaper/pack_walls.py),
      // and the timber averages what the wood's colour is lifted for (TIMBER_MEAN).
      const pieces = await page.evaluate(async ([names, willow]) => {
        const load = async (src) => {
          const picture = new Image();
          picture.src = src;
          await picture.decode();
          return picture;
        };
        const pixels = (picture, sx, sy, side, size) => {
          const canvas = document.createElement("canvas");
          canvas.width = size;
          canvas.height = size;
          const context = canvas.getContext("2d", { willReadFrequently: true });
          context.imageSmoothingQuality = "high";
          context.drawImage(picture, sx, sy, side, side, 0, 0, size, size);
          return context.getImageData(0, 0, size, size).data;
        };
        const apart = {};
        for (const name of names) {
          const whole = await load(`/shelf/wall-${name}.webp`);
          const wall = pixels(whole, 180, 200, whole.naturalWidth <= 1024 ? 520 : 900, 24);
          const swatch = pixels(await load(`/shelf/swatch-${willow.includes(name) ? "willow-" : ""}${name}.webp`), 0, 0, 152, 24);
          let sum = 0;
          for (let i = 0; i < wall.length; i += 4) for (let k = 0; k < 3; k++) sum += Math.abs(wall[i + k] - swatch[i + k]);
          apart[name] = sum / ((wall.length / 4) * 3);
        }
        const timber = {};
        for (const name of ["boards", "faces", "panels"]) {
          const wood = await load(`/shelf/timber-${name}.webp`);
          const canvas = document.createElement("canvas");
          canvas.width = wood.naturalWidth;
          canvas.height = wood.naturalHeight;
          const context = canvas.getContext("2d", { willReadFrequently: true });
          context.drawImage(wood, 0, 0);
          const data = context.getImageData(0, 0, canvas.width, canvas.height).data;
          let sum = 0;
          for (let i = 0; i < data.length; i += 4) sum += data[i] + data[i + 1] + data[i + 2];
          timber[name] = sum / (data.length / 4) / 3 / 255;
        }
        return { apart, timber };
      }, [wallNames, colours]);
      for (const name of wallNames) assert(pieces.apart[name] < 10, `the swatch of ${name} is a piece of its wall (${pieces.apart[name].toFixed(1)} apart)`);
      const timberMean = Number(readFileSync(new URL("../src/lib/theme.ts", import.meta.url), "utf8").match(/TIMBER_MEAN = ([\d.]+);/)[1]);
      for (const [name, mean] of Object.entries(pieces.timber)) assert(Math.abs(mean - timberMean) < 0.02, `the timber of the ${name} averages ${mean.toFixed(3)}, TIMBER_MEAN says about ${timberMean}`);

      // Reading speed, by keyboard.
      await page.goto(`${WEB}/settings`);
      await page.getByTestId("speed").focus();
      for (let i = 0; i < 5; i++) await page.keyboard.press("ArrowRight");
      await untilVault(anna, (v) => v.prefs.minutesPerPage === 2, "two minutes a page");
      await shot(page, "settings", { fullPage: true });
    },
    page,
  );

  // ------------------------------------------------------------------------------
  console.log("\nThe bookcase and the wallpaper");
  const ivy = account("Ivy");
  const ivyContext = await newContext();
  const ivyPage = await ivyContext.newPage();
  /** The walls this page has fetched since it was loaded. */
  const wallsOf = (on) =>
    on.evaluate(() => [...new Set(performance.getEntriesByType("resource").map((e) => e.name).filter((name) => /\/shelf\/(wall|swatch)-/.test(name) && !name.includes("normal")).map((name) => name.replace(/^.*\/shelf\//, "")))].sort().join(" "));
  /** The wall that hangs, as the page has it. */
  const hanging = (on) => on.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue("--wall").trim());
  /** Saves Ivy's settings on the server, as another device of hers would. */
  const ivyPrefs = async (changes) => {
    const { vault, revision } = await vaultOf(ivy);
    await rpc(ivy.session.token, "shelfmark_vault_push", { p_payload: { ...vault, prefs: { ...vault.prefs, ...changes } }, p_expected: revision });
  };

  await test(
    "every row of books is a compartment of a bookcase in front of the wall: two bookcases on a wide screen that end at the same floor, one on a phone, and no box behind any title",
    async () => {
      await signUpByApi(ivy);
      // A library with books in every material, the jackets among them that had a light box behind their titles.
      const shelved = [
        ["Darkmouth", "Shane Hegarty", 320, "READ"],
        ["King of Greed", "Ana Huang", 480, "READ"],
        ["Middlemarch", "George Eliot", 880, "READING"],
        ["Babel", "R. F. Kuang", 545, "NONE"],
        ["The Name of the Wind", "Patrick Rothfuss", 662, "READ"],
        ["Die Verwandlung", "Franz Kafka", 96, "READ"],
        ["Der Vorleser", "Bernhard Schlink", 208, "READ"],
        ["Dracula", "Bram Stoker", 418, "NONE"],
        ["Faust", "Johann Wolfgang von Goethe", 500, "NONE"],
        ["Momo", "Michael Ende", 304, "READING"],
        ["Krabat", "Otfried Preussler", 256, "WISHLIST"],
        ["Tintenherz", "Cornelia Funke", 570, "READ"],
        ["Rebecca", "Daphne du Maurier", 410, "ABANDONED"],
      ];
      const books = shelved.map(([title, authors, pageCount, status], i) => ({ id: 7_100_000_000 + i, title, authors, pageCount, status, addedAt: 1_790_000_000_000 + i }));
      await rpc(ivy.session.token, "shelfmark_vault_push", {
        p_payload: { exportedAt: 1, books, shelves: [], links: [], quotes: [], ornaments: [{ id: 1, shelfKey: "READ", kind: "CANDLE", position: 2 }], prefs: { profileName: "Ivy", theme: "paper", viewMode: "SPINES", festive: false } },
        p_expected: 0,
      });
      const arrived = new Set();
      ivyPage.on("response", (answer) => arrived.add(new URL(answer.url()).pathname));
      await signInOnPage(ivyPage, ivy);
      await ivyPage.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await ivyPage.waitForTimeout(900);
      const build = () =>
        ivyPage.evaluate(() => {
          const box = (element) => element.getBoundingClientRect();
          const cases = Array.from(document.querySelectorAll(".bookcase .case"));
          return {
            cases: cases.map((element) => {
              const body = element.querySelector(".case-body");
              const crown = element.querySelector(".case-crown");
              const rooms = Array.from(element.querySelectorAll(".compartment"));
              return {
                top: Math.round(box(element).top),
                bottom: Math.round(box(element.querySelector(".case-plinth")).bottom),
                crownReach: Math.round(box(element).left - box(crown).left) + Math.round(box(crown).right - box(element).right),
                crown: Math.round(box(crown).height),
                side: getComputedStyle(body).paddingLeft,
                plinth: Math.round(box(element.querySelector(".case-plinth")).height),
                rooms: rooms.length,
                // Compartments of one bookcase touch: each begins where the one above ends.
                touching: rooms.every((room, i) => i === 0 || Math.abs(box(room).top - box(rooms[i - 1]).bottom) < 0.5),
                rowsAndBoards: rooms.every((room) => room.querySelectorAll(":scope > .room > .stand > .shelf-row").length === 1 && room.querySelectorAll(":scope > .board").length === 1),
                board: Math.round(box(element.querySelector(".board")).height),
                left: Math.round(box(element).left),
                right: Math.round(box(element).right),
              };
            }),
            gap: cases.length === 2 ? Math.round(box(cases[1]).left - box(cases[0]).right) : null,
            timber: getComputedStyle(document.querySelector(".board")).backgroundImage.includes("/shelf/timber-boards.webp") && getComputedStyle(document.querySelector(".board")).backgroundBlendMode.includes("multiply"),
          };
        });
      const wide = await build();
      equal(wide.cases.length, 2, "two bookcases side by side on a wide screen");
      equal(wide.gap, 24, "the wall between the two bookcases");
      equal(wide.cases[0].top, wide.cases[1].top, "both bookcases start at the same height");
      equal(wide.cases[0].bottom, wide.cases[1].bottom, "both bookcases end at the same floor");
      for (const [i, one] of wide.cases.entries()) {
        equal(`${one.crown} ${one.crownReach} ${one.side} ${one.board} ${one.plinth}`, "12 8 14px 16 22", `crown, its reach beyond the sides, side panel, board and plinth of bookcase ${i + 1}`);
        assert(one.rooms >= 2 && one.touching && one.rowsAndBoards, `the compartments of bookcase ${i + 1}: ${JSON.stringify(one)}`);
      }
      assert(wide.timber, "the boards are the timber picture multiplied with the wood");
      await until(() => arrived.has("/shelf/timber-boards.webp"), "the timber picture is loaded");
      // The name of a shelf is on a label in a brass frame at the top left of its compartment, and the knob that decorates it at the
      // top right, level with it. Each is in the middle 42 below the board above, and neither lies on a book.
      const heading = await ivyPage.evaluate(() => {
        const compartment = document.querySelector('[data-testid="shelf-READ"]').closest(".compartment");
        const room = compartment.getBoundingClientRect();
        const middle = (selector) => {
          const box = document.querySelector(selector).getBoundingClientRect();
          return [Math.round(box.left - room.left), Math.round(room.right - box.right), Math.round(box.top + box.height / 2 - room.top), box.bottom];
        };
        const label = middle('[data-testid="shelf-READ"] .brass-label');
        const knob = middle('[data-testid="decorate-READ"]');
        const books = Math.min(...Array.from(compartment.querySelectorAll(".spine, .face-out")).map((book) => book.getBoundingClientRect().top));
        return { label: [label[0], label[2]], knob: [knob[1], knob[2]], free: books - Math.max(label[3], knob[3]) > 8 };
      });
      equal(JSON.stringify(heading), JSON.stringify({ label: [-1, 42], knob: [-3, 39], free: true }), "the label and the knob of a shelf");
      equal(await ivyPage.locator('[data-testid="shelf-READ"] h2').innerText().then((words) => words.replace(/\s+/g, " ")), "Read 6", "what is on the label");
      // Every title is printed on its spine: nothing behind it has a colour, a jacket's least of all.
      const titles = await ivyPage.evaluate(() =>
        Array.from(document.querySelectorAll(".spine-title, .spine-title span, .spine-author")).filter((element) => {
          const style = getComputedStyle(element);
          return style.backgroundColor !== "rgba(0, 0, 0, 0)" || (style.backgroundImage !== "none" && style.backgroundClip !== "text") || parseFloat(style.paddingTop) > 0;
        }).length,
      );
      equal(titles, 0, "titles with a box behind them");
      // Foil is the letters themselves, never a box: its gold is cut to them.
      equal(await ivyPage.evaluate(() => Array.from(document.querySelectorAll(".bookcase *")).filter((e) => getComputedStyle(e).backgroundImage.includes("gradient") && /spine-(title|author)/.test(e.className) && getComputedStyle(e).backgroundClip !== "text").length), 0, "gold behind the letters rather than in them");
      const jackets = ivyPage.locator(".spine-jacket");
      assert((await jackets.count()) >= 4, "jackets on the shelf");
      // And as they are drawn: in the box of a jacket's title, the light pixels are the letters, not a label.
      for (let i = 0; i < (await jackets.count()); i++) {
        const spine = jackets.nth(i);
        const name = await spine.getAttribute("aria-label");
        const title = spine.locator(".spine-title");
        const picture = (await title.screenshot()).toString("base64");
        const light = await ivyPage.evaluate(async (data) => {
          const image = new Image();
          image.src = `data:image/png;base64,${data}`;
          await image.decode();
          const canvas = document.createElement("canvas");
          canvas.width = image.naturalWidth;
          canvas.height = image.naturalHeight;
          const context = canvas.getContext("2d", { willReadFrequently: true });
          context.drawImage(image, 0, 0);
          const pixels = context.getImageData(0, 0, canvas.width, canvas.height).data;
          let bright = 0;
          for (let p = 0; p < pixels.length; p += 4) if (0.2126 * pixels[p] + 0.7152 * pixels[p + 1] + 0.0722 * pixels[p + 2] > 170) bright++;
          return bright / (pixels.length / 4);
        }, picture);
        assert(light < 0.3, `${name}: ${Math.round(light * 100)} percent of its title box is light`);
      }
      // The surname at the foot is drawn, not read out: a book is still named by its title.
      assert((await ivyPage.locator(".spine-author").count()) >= 5, "surnames at the foot of the spines");
      equal(await ivyPage.locator(".spine-author", { hasText: "Ende" }).getAttribute("aria-hidden"), "true", "the surname is hidden from screen readers");
      equal(await ivyPage.locator(".spine", { has: ivyPage.locator(".spine-author", { hasText: "Ende" }) }).getAttribute("aria-label"), "Momo", "the name of the book");
      await shot(ivyPage, "bookcase-light");
      const jacketRoom = ivyPage.locator(".compartment", { has: ivyPage.locator('.spine[aria-label="Darkmouth"]') });
      await jacketRoom.screenshot({ path: `${SHOTS}bookcase-jackets.png` });
      deepAudit(await audit(ivyPage), "the bookcase");

      // Scrolling, in small steps: what stands on a board is lifted by as much as the eye sees of the
      // board in front of it, 18 deep, and nothing else of the page is laid out anew. Sideways and on
      // its board every book stays where it was.
      const seen = () =>
        ivyPage.evaluate(() => {
          const first = document.querySelector('[data-testid="shelf-READING"]');
          const high = window.innerHeight;
          return Array.from(first.closest(".case").querySelectorAll(".room")).map((room) => {
            const stand = new DOMMatrix(getComputedStyle(room.querySelector(".stand")).transform);
            const below = room.getBoundingClientRect().bottom - (112 + 0.3 * (high - 112));
            return { lift: -stand.f, wanted: below * (1 - 1192 / (1192 + 18)), below, seen: room.getBoundingClientRect().bottom > 0 && room.getBoundingClientRect().top < high, aside: stand.e };
          });
        });
      let [over, under] = [0, 0];
      for (let y = 0; y <= 700; y += 35) {
        await ivyPage.evaluate((to) => new Promise((done) => { window.scrollTo(0, to); requestAnimationFrame(() => requestAnimationFrame(done)); }), y);
        for (const room of await seen()) {
          if (!room.seen) continue;
          assert(Math.abs(room.lift - room.wanted) <= 0.5 && room.aside === 0, `the things on a board at ${y}: ${JSON.stringify(room)}`);
          if (room.below > 0) under++;
          else over++;
        }
      }
      assert(under > 10 && over > 0, `boards below the eye and above it: ${under} and ${over}`);
      await ivyPage.evaluate(() => window.scrollTo(0, 320));
      await ivyPage.waitForTimeout(500);
      await shot(ivyPage, "bookcase-perspective");
      await ivyPage.evaluate(() => window.scrollTo(0, 0));
      // With less movement every compartment is seen from an eye that stands still, whatever the page does,
      // and the stylesheet draws all of it: its faces meet at the corners.
      const calm = await newContext({ reducedMotion: "reduce" });
      const calmPage = await calm.newPage();
      await signInOnPage(calmPage, ivy);
      await calmPage.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await calmPage.waitForTimeout(600);
      const still = () =>
        calmPage.evaluate(() => ({
          scenes: document.querySelectorAll("canvas.scene").length,
          lifts: Array.from(document.querySelectorAll(".stand")).map((stand) => getComputedStyle(stand).transform).join(" "),
          corners: Array.from(document.querySelectorAll(".room")).map((room) => {
            const at = (name) => room.querySelector(`:scope > .face-${name}`)?.getBoundingClientRect();
            const [wall, floor, side] = [at("wall"), at("floor"), at("left") ?? at("right")];
            const box = room.getBoundingClientRect();
            // The wall reaches 6 of its own pixels behind the floor and the side, seen 0.865 as large; the floor 4 under the sides.
            return Math.max(Math.abs(wall.bottom - 6 * 0.865 - floor.top), Math.abs((room.querySelector(":scope > .face-left") ? wall.left + 6 * 0.865 - side.right : wall.right - 6 * 0.865 - side.left)), Math.abs(floor.bottom - box.bottom));
          }),
        }));
      const atRest = await still();
      equal(atRest.scenes, 0, "a scene that follows the reader, with less movement");
      assert(atRest.corners.length > 3 && atRest.corners.every((gap) => gap < 0.8), `the corners of the compartments: ${atRest.corners.map((gap) => gap.toFixed(2)).join(" ")}`);
      await calmPage.evaluate(() => window.scrollTo(0, 320));
      await calmPage.waitForTimeout(400);
      equal((await still()).lifts, atRest.lifts, "what stands on the boards after scrolling, with less movement");
      await shot(calmPage, "bookcase-perspective-still");
      await calm.close();

      // In the covers view the covers stand in the compartments as the spines do.
      await ivyPrefs({ viewMode: "COVERS" });
      await lookNow(ivyPage);
      await ivyPage.getByTestId("cover-shelf").waitFor();
      await ivyPage.waitForTimeout(700);
      const covers = await ivyPage.evaluate(() => Array.from(document.querySelectorAll(".cover-slot")).every((slot) => slot.closest(".compartment .stand > .shelf-row-covers")));
      assert(covers, "every cover stands in a compartment");
      await shot(ivyPage, "bookcase-covers");
      await ivyPrefs({ viewMode: "SPINES" });

      // In the dark, Ember with its own wall.
      await ivyPrefs({ theme: "ember" });
      await lookNow(ivyPage);
      await ivyPage.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await until(async () => (await hanging(ivyPage)) === 'url("/shelf/wall-cocoa.webp")', "Ember's wall");
      await ivyPage.waitForTimeout(900);
      await shot(ivyPage, "bookcase-dark");

      // On a phone one bookcase, as wide as the screen but 6 on either side.
      const phone = await newContext({ viewport: PHONE, colorScheme: "dark" });
      const phonePage = await phone.newPage();
      await signInOnPage(phonePage, ivy);
      await phonePage.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await phonePage.waitForTimeout(900);
      const narrow = await phonePage.evaluate(() => Array.from(document.querySelectorAll(".bookcase .case")).map((element) => [Math.round(element.getBoundingClientRect().left), Math.round(element.getBoundingClientRect().right)]));
      equal(JSON.stringify(narrow), JSON.stringify([[6, 354]]), "one bookcase on a phone, 6 from either edge");
      await shot(phonePage, "bookcase-dark-phone");
      deepAudit(await audit(phonePage), "the bookcase on a phone");
      await ivyPrefs({ theme: "paper" });
      await lookNow(phonePage);
      await until(async () => (await hanging(phonePage)) === 'url("/shelf/wall-sage.webp")', "Paper's wall on the phone");
      await phonePage.waitForTimeout(900);
      await shot(phonePage, "bookcase-light-phone");
      await phone.close();
    },
    ivyPage,
  );

  await test(
    "the wall is chosen at the shelf without changing the theme: it hangs at once, only its picture is loaded, and it is kept in the library",
    async () => {
      // Every picture of a wall the page asks the network for.
      const asked = [];
      ivyPage.on("request", (request) => asked.push(request.url().replace(/^.*\/shelf\//, "")));
      const wallsAsked = () => [...new Set(asked.filter((name) => name.startsWith("wall-") && !name.includes("normal")))].sort().join(" ");
      // This browser still remembers the dark theme of the pictures before: once it has seen Paper, it loads no other wall.
      await ivyPage.goto(`${WEB}/`);
      await until(async () => (await hanging(ivyPage)) === 'url("/shelf/wall-sage.webp")', "Paper's wall");
      asked.length = 0;
      await ivyPage.reload();
      await ivyPage.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await decorate(ivyPage, "wall");
      // Two headings, one choice: four wallpapers and seven other walls, each named after itself.
      const walls = ivyPage.getByRole("radiogroup", { name: "Wall", exact: true });
      const names = (group) => group.getByRole("radio").evaluateAll((all) => all.map((radio) => radio.getAttribute("aria-label")).join(", "));
      equal(await names(walls), "Willow, Marbled endpaper, Satin stripes, Forest floor, Oak panelling, Walnut panelling, Brick, Whitewashed brick, Pixel planks, Book pages, Night sky", "the names of the walls");
      equal((await walls.getByRole("heading").allTextContents()).join(", "), "Wallpaper, Other walls", "the headings of the walls");
      assert(await walls.getByRole("radio", { name: "Willow" }).isChecked(), "without a choice of her own the wall is willow");
      // The colours last, "Like the theme" first among them.
      const colours = ivyPage.getByRole("radiogroup", { name: "Colour" });
      equal(await names(colours), "Like the theme, Sage, Rose, Sky, Sand, Lavender, Forest, Midnight, Plum, Cocoa, Charcoal", "the names of the colours");
      assert(await colours.getByRole("radio", { name: "Like the theme" }).isChecked(), "without a choice of her own the colour is the theme's");
      const swatchOf = (id) => ivyPage.getByTestId(id).evaluate((radio) => radio.parentElement.querySelector(".wall-swatch-picture").style.backgroundImage.replace(/^.*\/shelf\//, "").replace(/"\)$/, ""));
      equal(await swatchOf("wallpaper-theme"), "swatch-willow-sage.webp", "the swatch of the theme shows its colour");
      equal(await swatchOf("wall-marble"), "swatch-marble-sage.webp", "a wallpaper is shown in the colour that hangs");
      equal(await swatchOf("wall-cubes"), "swatch-cubes.webp", "a wall without colours");
      // 76 and 48 pixels wide, the chosen one with its ring and its check, the names never cut off.
      const looks = await ivyPage.locator(".wall-swatch").evaluateAll((all) =>
        all.map((element) => {
          const picture = element.querySelector(".wall-swatch-picture");
          const name = element.querySelector(".wall-swatch-name");
          return { on: element.querySelector("input").checked, side: picture.offsetWidth, ring: getComputedStyle(picture, "::after").borderTopWidth, check: !!element.querySelector(".wall-swatch-check"), cut: name.scrollWidth > name.clientWidth || name.offsetHeight > 36 };
        }),
      );
      equal(looks.map((look) => look.side).join(" "), [...Array(11).fill(76), ...Array(11).fill(48)].join(" "), "the sides of the swatches");
      assert(looks.every((look) => look.ring === (look.on ? "2px" : "1px") && look.check === look.on && !look.cut) && looks.filter((look) => look.on).length === 2, `the swatches: ${JSON.stringify(looks)}`);
      await ivyPage.waitForTimeout(600);
      equal(wallsAsked(), "wall-sage.webp", "the walls that are loaded while she looks at the swatches");
      deepAudit(await audit(ivyPage), "the walls to choose from");

      // Midnight: the wall changes at once, and the library keeps it, the theme as it was.
      await colours.getByRole("radio", { name: "Midnight" }).check();
      await until(async () => (await hanging(ivyPage)) === 'url("/shelf/wall-midnight.webp")', "the midnight wall at once");
      let vault = await untilVault(ivy, (v) => v.prefs.wallpaper === "midnight", "the colour in the library");
      equal(vault.prefs.theme, "paper", "the theme stays");
      // Snow, fireworks and confetti take their colours from the wall: those of a dark wall, in a light theme.
      const festive = await ivyPage.evaluate(() => ["--snow", "--firework-gold", "--confetti-white"].map((name) => getComputedStyle(document.documentElement).getPropertyValue(name).trim()).join(" | "));
      equal(festive, "244, 247, 251 | #f2c14e | rgba(255, 255, 255, 0.9)", "the festive colours of a dark wall");
      // By keyboard: the arrows go from colour to colour and choose each.
      await colours.getByRole("radio", { name: "Midnight" }).focus();
      await ivyPage.keyboard.press("ArrowRight");
      vault = await untilVault(ivy, (v) => v.prefs.wallpaper === "plum", "the next colour, by keyboard");
      await colours.getByRole("radio", { name: "Midnight" }).check();
      await untilVault(ivy, (v) => v.prefs.wallpaper === "midnight", "midnight again");
      // Another wall: the pixel planks have one look, so there is nothing more to choose.
      await walls.getByRole("radio", { name: "Pixel planks" }).check();
      await until(async () => (await hanging(ivyPage)) === 'url("/shelf/wall-cubes.webp")', "the planks at once");
      await untilVault(ivy, (v) => v.prefs.wall === "cubes" && v.prefs.wallpaper === "midnight", "the planks in the library, and the colour kept for later");
      equal(await colours.count(), 0, "colours for a wall that has none");
      equal(wallsAsked(), "wall-cubes.webp wall-midnight.webp wall-plum.webp wall-sage.webp", "only walls that hung were loaded");

      // On the shelf only that one wall is ever fetched, and it is still there after loading the page anew.
      await doneDecorating(ivyPage);
      await ivyPage.reload();
      await ivyPage.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await until(async () => (await wallsOf(ivyPage)) !== "", "the wall is loaded after a reload");
      equal(await wallsOf(ivyPage), "wall-cubes.webp", "the one wall the shelf loads");
      equal(await ivyPage.evaluate(() => Object.keys(localStorage).filter((key) => /wall/i.test(key)).length), 0, "nothing of the wall kept apart from the library");
      // Marble, in the colour she chose before.
      await decorate(ivyPage, "wall");
      await walls.getByRole("radio", { name: "Marbled endpaper" }).check();
      await until(async () => (await hanging(ivyPage)) === 'url("/shelf/wall-marble-midnight.webp")', "marble in midnight");
      assert(await colours.getByRole("radio", { name: "Midnight" }).isChecked(), "the colour is still hers");
      equal(await swatchOf("wallpaper-rose"), "swatch-marble-rose.webp", "the colours are shown on the wallpaper that hangs");
      await walls.getByRole("radio", { name: "Willow" }).check();
      await untilVault(ivy, (v) => v.prefs.wall === "willow", "willow in the library");
      await doneDecorating(ivyPage);
      await ivyPage.waitForTimeout(900);
      await shot(ivyPage, "wallpaper-light-theme-dark-wall");

      // A wall of a newer version is shown as willow, and nothing this page saves changes the word.
      await ivyPrefs({ wall: "hologram" });
      await lookNow(ivyPage);
      await ivyPage.waitForTimeout(600);
      equal(await hanging(ivyPage), 'url("/shelf/wall-midnight.webp")', "a wall this website does not know");
      await decorate(ivyPage, "wall");
      assert(await walls.getByRole("radio", { name: "Willow" }).isChecked(), "shown as willow");
      await colours.getByRole("radio", { name: "Rose" }).check();
      await untilVault(ivy, (v) => v.prefs.wallpaper === "rose" && v.prefs.wall === "hologram", "the unknown wall is written back as it was");
      await doneDecorating(ivyPage);

      // A dark theme with a light wall, chosen on another device: the page follows.
      await ivyPrefs({ theme: "ember", wallpaper: "sage", wall: "" });
      await lookNow(ivyPage);
      await until(async () => (await hanging(ivyPage)) === 'url("/shelf/wall-sage.webp")', "the light wall in a dark theme");
      await until(async () => (await ivyPage.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue("--bg").trim())) === "#1f1a17", "Ember");
      equal(await ivyPage.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue("--snow").trim()), "143, 163, 184", "the snow of a light wall");
      await ivyPage.waitForTimeout(900);
      await shot(ivyPage, "wallpaper-dark-theme-light-wall");

      // "Like the theme" again: the theme's wall, and the setting is left out of the library.
      await decorate(ivyPage, "wall");
      await ivyPage.getByRole("radio", { name: "Like the theme" }).check();
      await until(async () => (await hanging(ivyPage)) === 'url("/shelf/wall-cocoa.webp")', "the wall of Ember again");
      await untilVault(ivy, (v) => !("wallpaper" in v.prefs), "no wallpaper of her own");
      await doneDecorating(ivyPage);

      // The settings have none of it any more, only the way to the shelf.
      asked.length = 0;
      await ivyPage.goto(`${WEB}/settings`);
      await ivyPage.getByTestId("theme-card").waitFor();
      equal(await ivyPage.locator('.wall-swatch, [data-testid="motion"], [data-testid="festive"], [data-testid="face-out-reading"]').count(), 0, "what has moved out of the settings");
      assert((await ivyPage.getByTestId("open-decorate").innerText()).includes("Wall, things on the shelves, light and mood, with the shelf in view."), "the row that leads to the shelf");
      // A theme of her own has a wallpaper of its own: the dark one starts at forest, here plum is chosen.
      await ivyPage.getByTestId("new-theme").click();
      await ivyPage.getByTestId("theme-name").fill("Heath");
      const editor = ivyPage.getByTestId("theme-editor");
      const own = editor.getByRole("radiogroup", { name: "Wallpaper" });
      equal(await own.getByRole("radio").count(), 10, "the walls in the editor, without Like the theme");
      assert(await own.getByRole("radio", { name: "Forest" }).isChecked(), "a dark theme of one's own starts at forest");
      await own.getByRole("radio", { name: "Plum" }).check();
      await editor.screenshot({ path: `${SHOTS}theme-editor-wallpaper.png` });
      deepAudit(await audit(ivyPage), "the settings with the editor of a theme");
      equal(wallsAsked(), "", "walls the settings asked for");
      await ivyPage.getByTestId("theme-save").click();
      vault = await untilVault(ivy, (v) => v.prefs.customThemes?.[0]?.wallpaper === "plum" && v.prefs.theme.startsWith("custom:"), "the theme of her own with its wallpaper");
      await until(async () => (await hanging(ivyPage)) === 'url("/shelf/wall-plum.webp")', "the wall of the theme of her own");
      // Her own choice comes first, the theme's after it. The row leads to the tab she was at last.
      await ivyPage.getByTestId("open-decorate").click();
      await ivyPage.getByTestId("decorate-view").waitFor();
      equal(await ivyPage.getByTestId("decorate-tab-wall").getAttribute("aria-selected"), "true", "the tab used last");
      await ivyPage.getByRole("radio", { name: "Rose" }).check();
      await until(async () => (await hanging(ivyPage)) === 'url("/shelf/wall-rose.webp")', "her own choice over the theme's");
      await ivyPage.getByRole("radio", { name: "Like the theme" }).check();
      await until(async () => (await hanging(ivyPage)) === 'url("/shelf/wall-plum.webp")', "the theme's own again");
      await ivyPage.getByTestId("decorate-close").click();
      await ivyPage.getByTestId("decorate-view").waitFor({ state: "detached" });
      equal(ivyPage.url(), `${WEB}/`, "the address without the view");
    },
    ivyPage,
  );

  let decorated = ivyPage;
  await test(
    "everything about how the shelf looks is changed at the shelf: a sheet on a phone, a panel on a wide screen, three tabs, by finger, mouse and keyboard, and Back closes it",
    async () => {
      const { vault, revision } = await vaultOf(ivy);
      const books = Array.from({ length: 12 }, (_, i) => ({ id: 7_200_000_000 + i, title: `Letter ${String.fromCharCode(65 + i)}`, authors: "A. Writer", pageCount: 200 + i * 40, status: "READ", addedAt: 1_790_000_100_000 + i }));
      await rpc(ivy.session.token, "shelfmark_vault_push", { p_payload: { ...vault, books: [...vault.books, ...books], shelves: [{ id: 31, name: "Summer" }], links: [{ shelfId: 31, bookId: books[0].id }], ornaments: [], prefs: { ...vault.prefs, theme: "paper" } }, p_expected: revision });
      const phoneContext = await newContext({ viewport: PHONE });
      const phone = await phoneContext.newPage();
      decorated = phone;
      await signInOnPage(phone, ivy);
      await phone.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      const view = phone.getByTestId("decorate-view");
      const boxOf = (locator) => locator.evaluate((element) => { const { top, bottom, left, right, height } = element.getBoundingClientRect(); return { top: Math.round(top), bottom: Math.round(bottom), left: Math.round(left), right: Math.round(right), height: Math.round(height) }; });
      const low = Math.round(PHONE.height * 0.46);
      const high = Math.round(PHONE.height * 0.88);
      const isAt = (height, what) => until(async () => Math.abs((await boxOf(view)).height - height) <= 1, what);

      // From the card of the shelf, at the wall. It covers the lower 46 percent, and the shelf is as bright as before.
      await cardUp(phone);
      equal((await phone.locator(".index-card .card-line").allInnerTexts()).map((line) => line.trim()).join(", "), "Select several, Decorate the shelf, Settings", "what can be done, on the card of the shelf");
      await phone.getByTestId("menu-decorate").click();
      await view.waitFor();
      equal(phone.url(), `${WEB}/?decorate`, "the view is part of the address");
      equal(await view.getAttribute("role"), "dialog", "what it is to a screen reader");
      equal(await phone.getByRole("dialog", { name: "Decorate the shelf" }).count(), 1, "its name");
      await isAt(low, "the sheet over the lower part of the screen");
      await until(async () => (await boxOf(view)).bottom === PHONE.height, "it stands on the lower edge");
      equal(await phone.getByTestId("decorate-tab-wall").getAttribute("aria-selected"), "true", "the wall first");
      equal(await phone.evaluate(() => document.activeElement.dataset.testid), "decorate-tab-wall", "the keyboard goes on from its tab");
      assert(!(await phone.getByTestId("add-book").isVisible()), "the add button is out of the way");
      equal(await phone.evaluate(() => document.querySelectorAll("dialog[open]").length), 0, "the page beside it is not locked");
      await phone.waitForTimeout(500);
      deepAudit(await audit(phone), "the wall on a phone");
      // The shelf can be used while it is open: it scrolls, and a list is chosen, and the view stays.
      await phone.mouse.move(200, 200);
      await phone.mouse.wheel(0, 300);
      await until(() => phone.evaluate(() => window.scrollY > 200), "the shelf scrolls behind the sheet");
      const scrolled = await phone.evaluate(() => window.scrollY);
      // What is inside scrolls by itself: neither the sheet nor the page moves.
      const inside = await boxOf(phone.getByTestId("decorate-contents"));
      await phone.mouse.move(200, inside.top + 60);
      await phone.mouse.wheel(0, 200);
      await until(() => phone.getByTestId("decorate-contents").evaluate((element) => element.scrollTop > 100), "the walls scroll");
      await phone.mouse.wheel(0, 5000);
      await phone.waitForTimeout(400);
      equal(`${(await boxOf(view)).height} ${await phone.evaluate(() => window.scrollY)}`, `${(await boxOf(view)).height} ${scrolled}`, "scrolling inside moves nothing else");

      // Pulled at its head: up, down, and away.
      const pull = async (by, ms) => {
        const head = await boxOf(phone.getByTestId("decorate-head"));
        const [x, y] = [150, head.top + 40];
        await phone.mouse.move(x, y);
        await phone.mouse.down();
        // A quick hand lets go while it moves, a slow one comes to rest before.
        const steps = ms === 0 ? 3 : 10;
        for (let i = 1; i <= steps; i++) {
          await phone.mouse.move(x, y + (by * i) / steps);
          if (ms > 0) await phone.waitForTimeout(ms / steps);
        }
        if (ms > 0) await phone.waitForTimeout(150);
        await phone.mouse.up();
      };
      await pull(-300, 600);
      await isAt(high, "pulled up it covers 88 percent");
      await pull(60, 600);
      await isAt(high, "let go near the top it goes back up");
      await pull(250, 0);
      await isAt(low, "thrown down from the top it is a sheet again");
      await pull(60, 600);
      await isAt(low, "let go near where it was it stays");
      // The handle does the same for whoever cannot pull.
      await phone.getByTestId("decorate-handle").focus();
      await phone.keyboard.press("Enter");
      await isAt(high, "larger, by keyboard");
      await phone.keyboard.press("Enter");
      await isAt(low, "and back, by keyboard");
      await pull(200, 600);
      await view.waitFor({ state: "detached" });
      equal(phone.url(), `${WEB}/`, "pulled down it is gone");

      // Back closes it, and the reader stays where they are on the shelf.
      await decorate(phone, "mood");
      await phone.evaluate(() => window.scrollTo(0, 500));
      await phone.waitForTimeout(300);
      await phone.goBack();
      await view.waitFor({ state: "detached" });
      await until(async () => (await phone.evaluate(() => document.activeElement.dataset.testid)) === "nav-shelf", "the focus is back at the tab of the shelf");
      await phone.waitForTimeout(300);
      equal(`${phone.url()} ${await phone.evaluate(() => window.scrollY)}`, `${WEB}/ 500`, "Back closes the view and leaves the shelf where it is");
      assert(await phone.getByTestId("add-book").isVisible(), "the add button is back");
      await phone.evaluate(() => window.scrollTo(0, 0));

      // Escape too, and the focus goes back to the button it was opened with.
      await phone.getByTestId("decorate-READING").click();
      await view.waitFor();
      await phone.keyboard.press("Escape");
      await view.waitFor({ state: "detached" });
      await until(async () => (await phone.evaluate(() => document.activeElement.dataset.testid)) === "decorate-READING", "the focus is back at the button of the shelf");

      // The things on a shelf. The shelf that is chosen is scrolled to where it can be seen.
      await phone.getByTestId("decorate-READING").click();
      assert(await phone.getByTestId("decorate-shelf-READING").isChecked(), "the shelf its button stands on");
      equal((await phone.locator(".decorate-shelves .pick").allInnerTexts()).join(", "), "Reading, Unread, Read, Wishlist, Abandoned, Summer", "the shelves that can be decorated");
      const free = PHONE.height - low;
      const inSight = (key, what) => until(async () => { const box = await boxOf(phone.getByTestId(`shelf-${key}`)); return box.top >= 0 && box.bottom <= free; }, what);
      await phone.getByTestId("decorate-shelf-list_31").check();
      await inSight("list_31", "the list of her own is scrolled into the free part");
      await phone.getByTestId("decorate-shelf-READ").check();
      await inSight("READ", "the shelf she chose is scrolled into the free part");
      // A new thing goes to the end of the shelf, where it is seen to appear, though that is three rows further down.
      await phone.getByTestId("add-ornament-CAT").click();
      await untilVault(ivy, (v) => v.ornaments?.length === 1 && v.ornaments[0].kind === "CAT" && v.ornaments[0].shelfKey === "READ", "the cat in the library");
      const cat = phone.locator('[data-shelf="READ"] [data-ornament="CAT"]');
      await until(async () => { const box = await boxOf(cat); return box.top >= 0 && box.bottom <= free; }, "the cat is seen on its shelf");
      equal(await phone.getByTestId("ornament-right").isDisabled(), true, "at the end it cannot go further");
      const position = async () => (await vaultOf(ivy)).vault.ornaments[0].position ?? 0;
      const last = await position();
      await phone.getByTestId("ornament-row").getByRole("button", { name: "Sleeping cat: Move left" }).click();
      await untilVault(ivy, (v) => v.ornaments[0].position === last - 1, "the cat one book to the left");
      await phone.waitForTimeout(900);
      deepAudit(await audit(phone), "the things on a shelf, on a phone");
      await shot(phone, "decorate-shelf-phone");
      await phone.getByRole("button", { name: "Sleeping cat: Delete" }).click();
      await untilVault(ivy, (v) => (v.ornaments ?? []).length === 0, "the cat is gone");
      await phone.getByText("Nothing stands here yet. Tap something below.").waitFor();

      // The tabs, by keyboard: one stop, the arrows go round.
      await phone.getByTestId("decorate-tab-shelf").focus();
      await phone.keyboard.press("ArrowLeft");
      equal(await phone.evaluate(() => `${document.activeElement.dataset.testid} ${document.activeElement.getAttribute("aria-selected")}`), "decorate-tab-mood true", "from the first tab to the last");
      await phone.keyboard.press("ArrowLeft");
      equal(await phone.getByTestId("decorate-tab-wall").getAttribute("aria-selected"), "true", "and on to the wall");
      equal(await phone.locator('.decorate-tabs [tabindex="0"]').count(), 1, "one stop for the tabulator");
      await phone.getByTestId("decorate-tab-mood").click();
      // The mood: a theme, what moves, which books show their front.
      const themes = phone.getByRole("radiogroup", { name: "Theme" });
      equal(await themes.getByRole("radio").count(), 19 + ((await vaultOf(ivy)).vault.prefs.customThemes ?? []).length, "the system's, eighteen, and her own");
      await themes.getByRole("radio", { name: "Forest" }).check();
      equal(await phone.getByTestId("mood-theme").innerText(), "Forest", "the name of the theme that is chosen");
      await untilVault(ivy, (v) => v.prefs.theme === "forest", "the theme in the library");
      await phone.getByTestId("face-out-reading").check();
      await until(async () => (await phone.locator('[data-shelf="READING"] .face-out').count()) > 0, "what is being read shows its cover at once");
      await phone.waitForTimeout(900);
      deepAudit(await audit(phone), "the mood, on a phone");
      await shot(phone, "decorate-mood-phone");
      await phone.getByTestId("face-out-reading").uncheck();
      await phone.getByTestId("mood-paper").check();
      await untilVault(ivy, (v) => v.prefs.theme === "paper" && !v.prefs.faceOutReading, "as it was");
      await phone.getByTestId("decorate-tab-wall").click();
      await phone.waitForTimeout(700);
      await shot(phone, "decorate-wall-phone");
      // Whoever decorates a shelf that a filter hides sees all of them again.
      await phone.getByTestId("shelf-WISHLIST").getByRole("button", { name: /^Wishlist/ }).click();
      await until(() => phone.url() === `${WEB}/?status=WISHLIST&decorate`, "the view stays open over another list");
      await phone.getByTestId("decorate-tab-shelf").click();
      await phone.getByTestId("decorate-shelf-READ").click();
      await until(() => phone.url() === `${WEB}/?decorate`, "all shelves again");
      await inSight("READ", "the shelf that was hidden");
      // In the list there is no shelf to look at, and it works all the same.
      await phone.keyboard.press("Escape");
      await view.waitFor({ state: "detached" });
      await phone.evaluate(() => window.scrollTo(0, 0));
      await onCard(phone, "view-LIST");
      await decorate(phone, "shelf");
      await phone.getByTestId("add-ornament-MUG").click();
      await untilVault(ivy, (v) => v.ornaments?.[0]?.kind === "MUG", "a mug, from the list");
      await phone.getByTestId("ornament-remove").click();
      await untilVault(ivy, (v) => (v.ornaments ?? []).length === 0, "the mug is gone");
      await doneDecorating(phone);
      await onCard(phone, "view-SPINES");
      await untilVault(ivy, (v) => (v.prefs.viewMode ?? "SPINES") !== "LIST", "spines again");
      await phoneContext.close();

      // With less movement it is there at once, without sliding.
      const calmContext = await newContext({ viewport: PHONE, reducedMotion: "reduce" });
      const calm = await calmContext.newPage();
      decorated = calm;
      await signInOnPage(calm, ivy);
      await calm.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await cardUp(calm);
      const moving = await calm.evaluate(async () => {
        document.querySelector('[data-testid="menu-decorate"]').click();
        for (let i = 0; i < 60; i++) {
          await new Promise(requestAnimationFrame);
          const sheet = document.querySelector('[data-testid="decorate-view"]');
          if (sheet) return { top: Math.round(sheet.getBoundingClientRect().top), animations: sheet.getAnimations().length };
        }
        return null;
      });
      equal(JSON.stringify(moving), JSON.stringify({ top: PHONE.height - low, animations: 0 }), "the sheet with less movement");
      await calmContext.close();

      // On a wide screen it is a panel of 380 at the right edge, and the bookcase makes room.
      decorated = ivyPage;
      await ivyPage.goto(`${WEB}/`);
      await ivyPage.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      const wide = ivyPage.getByTestId("decorate-view");
      const before = await boxOf(ivyPage.locator(".bookcase"));
      await ivyPage.getByTestId("decorate-READ").click();
      await wide.waitFor();
      await ivyPage.waitForTimeout(500);
      equal(JSON.stringify(await boxOf(wide)), JSON.stringify({ top: 0, bottom: DESKTOP.height, left: DESKTOP.width - 380, right: DESKTOP.width, height: DESKTOP.height }), "the panel");
      assert(!(await ivyPage.getByTestId("decorate-handle").isVisible()), "nothing to pull");
      const beside = await boxOf(ivyPage.locator(".bookcase"));
      assert(beside.right <= DESKTOP.width - 380 && beside.left === before.left, `the bookcase beside the panel: ${JSON.stringify(beside)}`);
      const index = await boxOf(ivyPage.locator(".index-tabs"));
      assert(index.left > 0 && index.right < DESKTOP.width - 380, `the card index beside the panel: ${JSON.stringify(index)}`);
      deepAudit(await audit(ivyPage), "the things on a shelf, on a wide screen");
      await ivyPage.getByTestId("add-ornament-LAMP").click();
      await ivyPage.waitForTimeout(2500);
      await shot(ivyPage, "decorate-shelf-wide");
      await ivyPage.getByTestId("ornament-remove").click();
      for (const tab of ["wall", "mood"]) {
        await ivyPage.getByTestId(`decorate-tab-${tab}`).click();
        await ivyPage.waitForTimeout(700);
        deepAudit(await audit(ivyPage), `the ${tab} on a wide screen`);
        await shot(ivyPage, `decorate-${tab}-wide`);
      }
      await doneDecorating(ivyPage);
      const again = await boxOf(ivyPage.locator(".bookcase"));
      equal(`${again.left} ${again.right} ${again.height}`, `${before.left} ${before.right} ${before.height}`, "the bookcase has its place back");
      await untilVault(ivy, (v) => (v.ornaments ?? []).length === 0, "the lamp is gone");
      // Where there is little room, the card index gets narrower as well.
      await ivyPage.setViewportSize({ width: 960, height: 800 });
      await decorate(ivyPage, "wall");
      const narrower = await boxOf(ivyPage.locator(".index-tabs"));
      assert(narrower.left >= 0 && narrower.right <= 960 - 380, `the card index in what room there is: ${JSON.stringify(narrower)}`);
      assert((await boxOf(ivyPage.locator(".bookcase"))).right <= 960 - 380 && (await boxOf(ivyPage.locator(".bookcase"))).left < 40, "the bookcase has all of the rest");
      await ivyPage.waitForTimeout(700);
      deepAudit(await audit(ivyPage), "the walls on a narrow wide screen");
      await doneDecorating(ivyPage);
      await ivyPage.setViewportSize(DESKTOP);
    },
    () => decorated,
  );
  await ivyContext.close();

  // ------------------------------------------------------------------------------
  console.log("\nThe light of the shelf");

  // The library of the reference pictures (tools/render/reference), so that the website, the app and
  // the reference can be laid side by side.
  const showcase = JSON.parse(readFileSync(new URL("../../tools/render/reference/showcase-vault.json", import.meta.url), "utf8"));
  /** A new account with a library of its own, signed in on a page of its own on a [day], where [burst] is held if there is one. */
  const settled = async (name, vault, options = {}, day = "2026-12-14T10:08:30Z", burst = null) => {
    const who = account(name);
    await signUpByApi(who, "Martin");
    await rpc(who.session.token, "shelfmark_vault_push", { p_payload: vault, p_expected: 0 });
    const context = await newContext(options);
    await onTheDay(context, day);
    if (burst) await context.addInitScript((held) => (window.__burst = held), burst);
    const its = await context.newPage();
    await signInOnPage(its, who);
    await its.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
    return { who, context, page: its };
  };
  /** Lets the page believe it is [day] now. Only the date: its frames and timers stay the browser's own. */
  const onTheDay = (context, day) =>
    context.addInitScript((now) => {
      const Real = Date;
      const ahead = now - Real.now();
      window.Date = class extends Real {
        constructor(...given) {
          if (given.length > 0) super(...given);
          else super(Real.now() + ahead);
        }
        static now() {
          return Real.now() + ahead;
        }
      };
    }, new Date(day).getTime());
  const dressed = (prefs) => ({ ...showcase, prefs: { ...showcase.prefs, ...prefs } });
  /** Waits until the scene is there and all lamps near the screen are lit. */
  const litUp = async (its) => {
    await until(() => its.evaluate(() => document.querySelector(".space")?.hasAttribute("data-live") && document.querySelectorAll(".bookcase .spine-body > .light").length > 0), "the light of the shelf", 20);
    await its.waitForTimeout(1200);
  };
  /** The colours of a picture at some [x, y] of it, counted in the pixels of the page, as the browser reads them on an empty page. */
  const coloursAt = async (its, picture, points) => {
    const empty = await its.context().newPage();
    const wide = its.viewportSize().width;
    const colours = await empty.evaluate(
      async ({ data, points, wide }) => {
        const image = await createImageBitmap(await (await fetch(`data:image/png;base64,${data}`)).blob());
        const pen = new OffscreenCanvas(image.width, image.height).getContext("2d");
        pen.drawImage(image, 0, 0);
        return points.map(([x, y]) => [...pen.getImageData(Math.round((x * image.width) / wide), Math.round((y * image.width) / wide), 1, 1).data].slice(0, 3));
      },
      { data: picture.toString("base64"), points, wide },
    );
    await empty.close();
    return colours;
  };
  const SAME = { viewport: { width: 411, height: 914 }, locale: "de-CH" };
  let lp0 = null;

  await test(
    "the same on both sides: the library of the reference in the frame of the app, for laying the pictures side by side",
    async () => {
      for (const theme of ["ember", "paper"]) {
        const { context, page: its } = await settled(`Same${theme}`, dressed({ theme, festive: false }), SAME);
        lp0 = its;
        await litUp(its);
        await shot(its, `same-${theme}-top`);
        await its.evaluate(() => window.scrollTo(0, 700));
        await litUp(its);
        const scrolled = await shot(its, `same-${theme}-scrolled`);
        // The top of a book that stands above the eye is not seen: beside its spine there is only its side.
        const hobbit = await its.locator(".shelf-page .spine", { hasText: "The Hobbit" }).boundingBox();
        assert(hobbit.y < 112 + 0.3 * (914 - 112 - 80), `the top of the book is above the eye: ${hobbit.y}`);
        const [[red, , blue]] = await coloursAt(its, scrolled, [[hobbit.x + hobbit.width + 3, hobbit.y + 6]]);
        assert(red > 2 * blue && red < 140, `the side of the red book is ${red} red and ${blue} blue`);
        await context.close();
      }
      // A golden willow, 0.75 seconds after it burst.
      const { context, page: its } = await settled("Samenew", dressed({ theme: "ember", festive: true }), SAME, "2026-12-31T10:08:30Z", { shell: "willow", x: 0.7, y: 0.45, t: 0.75, seed: 5 });
      lp0 = its;
      await until(() => its.evaluate(() => window.__bursts.length > 0), "the burst", 20);
      await litUp(its);
      await shot(its, "same-newyear");
      await context.close();
    },
    () => lp0,
  );

  /** Counts on a page of [context] what is worked out and what is kept: orders to the worker of the light, and the walls the graphics processor holds. */
  const counted = (context) =>
    context.addInitScript(() => {
      window.__asked = 0;
      const send = Worker.prototype.postMessage;
      Worker.prototype.postMessage = function (...what) {
        window.__asked++;
        return send.apply(this, what);
      };
      // Which wall a texture was made of: its picture is fetched, read and handed over.
      window.__walls = new Map();
      const from = new WeakMap();
      const { blob } = Response.prototype;
      Response.prototype.blob = async function () {
        const read = await blob.call(this);
        from.set(read, this.url);
        return read;
      };
      const bitmap = window.createImageBitmap;
      window.createImageBitmap = async (source, ...more) => {
        const made = await bitmap(source, ...more);
        if (from.has(source)) from.set(made, from.get(source));
        return made;
      };
      const { texImage2D, bindTexture, deleteTexture } = WebGL2RenderingContext.prototype;
      let bound = null;
      WebGL2RenderingContext.prototype.bindTexture = function (target, texture) {
        bound = texture;
        return bindTexture.call(this, target, texture);
      };
      WebGL2RenderingContext.prototype.texImage2D = function (...what) {
        const picture = what.at(-1) instanceof ImageBitmap ? (from.get(what.at(-1)) ?? "") : "";
        if (picture.includes("/shelf/wall-")) window.__walls.set(bound, picture.replace(/^.*\/shelf\/wall-|\.webp$/g, ""));
        return texImage2D.apply(this, what);
      };
      WebGL2RenderingContext.prototype.deleteTexture = function (texture) {
        window.__walls.delete(texture);
        return deleteTexture.call(this, texture);
      };
    });

  await test(
    "every wall hangs behind the shelf in the light of a candle and a lamp; only a new wall has light worked out, not the view that opens on a phone, nor the wall that hung before",
    async () => {
      const { context, page: its } = await settled("Walls", dressed({ theme: "ember", festive: false }), SAME);
      lp0 = its;
      await counted(context);
      await its.reload();
      await its.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await litUp(its);
      const asked = (on = its) => on.evaluate(() => window.__asked);
      /** Waits until all light is worked out, and says how often it was asked for. */
      const calm = async (on = its) => {
        let count = -1;
        await until(async () => { const before = count; count = await asked(on); if (before === count) return true; await on.waitForTimeout(1500); return false; }, "all light is worked out", 30);
        return count;
      };
      const held = () => its.evaluate(() => [...window.__walls.values()].join(" "));
      const wallLight = () => its.evaluate(() => performance.getEntriesByType("resource").map((e) => e.name).filter((name) => /\/shelf\/wall-.*normal/.test(name)).map((name) => name.replace(/^.*\/shelf\//, "")).join(" "));
      let known = await calm();
      assert(known > 0, "light is worked out");
      equal(await held(), "cocoa", "the wall that is kept");
      const places = () => its.evaluate(() => Array.from(document.querySelectorAll(".room, .board, .spine, .face-out")).map((e) => { const b = e.getBoundingClientRect(); return `${b.left} ${b.top + scrollY} ${b.width}`; }).join());
      const before = await places();
      await decorate(its, "wall");
      await its.waitForTimeout(1500);
      equal(await asked(), known, "light worked out because the view opened");
      equal(await places(), before, "nothing on the shelf moves because the view opened");
      await shot(its, "same-decorate-wall");
      const choose = async (kind) => {
        await its.getByTestId(`wall-${kind}`).check();
        await until(async () => (await held()) === { willow: "cocoa" }[kind] || (await held()) === kind, `only ${kind} is kept`);
      };
      await choose("cubes");
      const more = await calm();
      assert(more > known, "a new wall has its light worked out");
      equal(await wallLight(), "", "the relief of the walls is read by the worker, not by the page");
      await doneDecorating(its);
      await its.waitForTimeout(300);
      await waitSaved(its);
      await its.waitForTimeout(3200);
      await shot(its, "same-wall-cubes");
      // There and back again.
      await decorate(its, "wall");
      for (const kind of ["willow", "cubes", "willow"]) {
        await choose(kind);
        await its.waitForTimeout(1200);
        assert(await its.evaluate(() => document.querySelectorAll(".bookcase .spine-body > .light").length > 0), `light in front of ${kind}`);
      }
      equal(await asked(), more, "light worked out for a wall that hung before");
      // Whoever taps through the walls gets the last one.
      for (const kind of ["brick", "marble", "stripes", "pages"]) await its.getByTestId(`wall-${kind}`).check();
      await until(async () => (await held()) === "pages", "the last wall that was tapped");
      await calm();
      equal(await its.evaluate(() => document.querySelectorAll(".bookcase .spine-body > .light").length === new Set(Array.from(document.querySelectorAll(".bookcase .spine-body > .light")).map((e) => e.style.backgroundImage)).size), true, "no light lies there twice");
      await context.close();

      // On a wide screen the bookcase makes room for the panel. That works out its light once: not
      // again when the panel goes, nor when it comes back.
      const { context: broad, page: desk } = await settled("Broad", dressed({ theme: "ember", festive: false }));
      lp0 = desk;
      await counted(broad);
      await desk.reload();
      await desk.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await litUp(desk);
      known = await calm(desk);
      await decorate(desk, "wall");
      const narrower = await calm(desk);
      assert(narrower > known, "a narrower bookcase has its light worked out");
      for (const open of [false, true, false]) {
        if (open) await decorate(desk, "wall");
        else await doneDecorating(desk);
        await desk.waitForTimeout(1500);
        assert(await desk.evaluate(() => document.querySelectorAll(".bookcase .spine-body > .light").length > 0), `light with the panel ${open ? "open" : "closed"}`);
      }
      equal(await asked(desk), narrower, "light worked out for a width the bookcase had before");
      await broad.close();

      // Every wall as the app shows it, for laying the pictures side by side.
      for (const [name, wall, theme, wallpaper = ""] of [
        ["same-wall-pages", "pages", "paper"],
        ["wall-panelling_oak", "panelling_oak", "paper"],
        ["wall-panelling_walnut", "panelling_walnut", "ember"],
        ["wall-brick", "brick", "ember"],
        ["wall-brick_white", "brick_white", "paper"],
        ["wall-night_sky", "night_sky", "ember"],
        ["wall-marble", "marble", "paper", "sky"],
        ["wall-stripes", "stripes", "paper", "rose"],
        ["wall-forest_floor", "forest_floor", "ember", "forest"],
      ]) {
        const { context: one, page: hung } = await settled(`Hung${wall.replace("_", "")}`, dressed({ theme, wall, wallpaper, festive: false }), SAME);
        lp0 = hung;
        await litUp(hung);
        const files = await wallsOf(hung);
        equal(files, `wall-${wallpaper ? `${wall}-${wallpaper}` : wall}.webp`, `the one wall that is loaded for ${wall}`);
        await shot(hung, name);
        await one.close();
      }
      // New Year under the night sky: it takes no light and no veil, and the fireworks burn in it.
      const { context: sky, page: under } = await settled("Skyfest", dressed({ theme: "ember", wall: "night_sky", festive: true }), SAME, "2026-12-31T10:08:30Z", { shell: "willow", x: 0.7, y: 0.45, t: 0.75, seed: 5 });
      lp0 = under;
      await until(() => under.evaluate(() => window.__bursts.length > 0), "the burst", 20);
      await litUp(under);
      await shot(under, "wall-night_sky-newyear");
      await sky.close();
    },
    () => lp0,
  );

  await test(
    "lamps, a candle, a computer and fireworks light the shelf, the books and what stands beside them, in a light and a dark theme, on a wide screen and on a phone",
    async () => {
      for (const theme of ["paper", "ember"]) {
        for (const [size, options] of [["", {}], ["-phone", { viewport: { width: 411, height: 914 } }]]) {
          const { context, page: its } = await settled(`Light${theme}${size.slice(1)}`, dressed({ theme, festive: false }), options);
          lp0 = its;
          await litUp(its);
          // Every lamp is there once, and its light on more than its own compartment's wall: books, boards, ornaments.
          const what = await its.evaluate(() => ({ books: document.querySelectorAll(".spine-body > .light, .cover > .light").length, boards: document.querySelectorAll(".board > .light").length, ornaments: document.querySelectorAll(".ornament-picture > .glow").length }));
          assert(what.books >= 3 && what.boards >= 1 && what.ornaments >= 1, `what is lit: ${JSON.stringify(what)}`);
          // The light on a book is a picture as large as the lit part of it, blended as a gain: no box over a spine.
          const boxes = await its.evaluate(() => Array.from(document.querySelectorAll(".spine-body > .light")).filter((light) => getComputedStyle(light).mixBlendMode !== "color-dodge" || !getComputedStyle(light).backgroundImage.startsWith('url("blob:') || getComputedStyle(light).backgroundColor !== "rgba(0, 0, 0, 0)").length);
          equal(boxes, 0, "light on a spine that is no picture of light");
          await shot(its, `light-shelf-${theme}${size}`);
          await its.evaluate(() => window.scrollTo(0, 420));
          await litUp(its);
          await shot(its, `light-shelf-${theme}${size}-scrolled`);
          await context.close();
        }
      }
      // Fairy lights, and New Year with a burst at its best and the same moment without one.
      const best = { shell: "willow", x: 0.33, y: 0.55, t: 0.75, seed: 5 };
      const nobodySees = { ...best, x: -9, y: -9, t: 60 };
      for (const [name, theme, day, burst] of [
        ["light-fairy-ember", "ember", "2026-12-14T10:08:30Z", null],
        ["light-fairy-paper", "paper", "2026-12-14T10:08:30Z", null],
        ["light-newyear-ember", "ember", "2026-12-31T10:08:30Z", best],
        ["light-newyear-off", "ember", "2026-12-31T10:08:30Z", nobodySees],
        ["light-newyear-paper", "paper", "2026-12-31T10:08:30Z", best],
      ]) {
        const { context, page: its } = await settled(`Feast${name.replace(/[^a-z]/g, "")}`, dressed({ theme, festive: true }), {}, day, burst);
        lp0 = its;
        if (burst === best) await until(() => its.evaluate(() => window.__bursts.length > 0), "the burst", 20);
        await litUp(its);
        await shot(its, name);
        await context.close();
      }
      // With less movement the light stands still, and is there wherever the reader scrolls to.
      const { context: calm, page: quiet } = await settled("Calm", dressed({ theme: "ember", festive: false }), { viewport: { width: 411, height: 914 }, reducedMotion: "reduce" });
      lp0 = quiet;
      const lampsLit = () => quiet.evaluate(() => Array.from(document.querySelectorAll('[data-ornament="CANDLE"], [data-ornament="LAMP"], [data-ornament="COMPUTER"]')).map((lamp) => `${lamp.dataset.ornament} ${lamp.closest(".room").querySelectorAll(".light").length > 0}`));
      const lamps = (await lampsLit()).length;
      assert(lamps >= 4, `lamps on the shelf: ${lamps}`);
      for (let y = 0; y <= 2400; y += 400) {
        await quiet.evaluate((to) => window.scrollTo(0, to), y);
        await quiet.waitForTimeout(500);
      }
      await until(async () => (await lampsLit()).every((lamp) => lamp.endsWith("true")), "the light of every lamp, with less movement", 20);
      await calm.close();
      // The front page, still, in and out of the season.
      for (const [day, name] of [["2026-06-14T10:08:30Z", "light-front"], ["2026-12-31T10:08:30Z", "light-front-newyear"]]) {
        const visit = await newContext();
        await onTheDay(visit, day);
        const visitor = await visit.newPage();
        lp0 = visitor;
        await visitor.goto(`${WEB}/`);
        await until(() => visitor.evaluate(() => document.querySelectorAll('[data-testid="hero-shelf"] .spine-body > .light').length > 0), "the light of the front page's shelf", 20);
        await visitor.waitForTimeout(1200);
        equal(await visitor.evaluate(() => document.querySelectorAll("canvas.scene").length + document.getAnimations().filter((a) => a.effect.getComputedTiming().iterations === Infinity).length), 0, "things that move without end on the front page");
        await shot(visitor, name);
        await visitor.locator(".twin").scrollIntoViewIfNeeded();
        await visitor.waitForTimeout(2000);
        await shot(visitor, `${name}-twins`);
        await visit.close();
      }
    },
    () => lp0,
  );

  await test(
    "without WebGL, and while its context is taken away, the stylesheet draws the same bookcase; and the scene is drawn only when something has changed",
    async () => {
      const { who, context, page: its } = await settled("Lena", dressed({ theme: "ember", festive: false }), { ...SAME, sharpness: 0.5 });
      lp0 = its;
      await litUp(its);
      const state = () => its.evaluate(() => ({ live: document.querySelector(".space").hasAttribute("data-live"), faces: getComputedStyle(document.querySelector(".face-wall")).display, lit: document.querySelectorAll(".bookcase .light").length > 0, seen: Array.from(document.querySelectorAll("canvas.scene")).filter((canvas) => canvas.getClientRects().length > 0).length }));
      const places = () => its.evaluate(() => Array.from(document.querySelectorAll(".room, .board, .spine, .face-out, .brass-label, .knob, .case-crown")).map((e) => { const b = e.getBoundingClientRect(); return [e.className.split(" ")[0], Math.round(b.left), Math.round(b.width), Math.round(b.height)].join(" "); }).join("\n"));
      equal(JSON.stringify(await state()), JSON.stringify({ live: true, faces: "none", lit: true, seen: 1 }), "the scene");
      const before = await places();
      // A phone takes the context away while the page is in the background, and gives it back.
      await its.evaluate(() => {
        window.__lose = document.querySelector("canvas.scene").getContext("webgl2").getExtension("WEBGL_lose_context");
        window.__lose.loseContext();
      });
      await its.waitForTimeout(150);
      const lost = await state();
      equal(`${lost.live} ${lost.faces} ${lost.seen}`, "false block 0", "the stylesheet's bookcase takes over at once");
      await until(async () => (await state()).lit, "its light");
      equal(await places(), before, "places and sizes without the scene");
      await its.evaluate(() => window.__lose.restoreContext());
      await until(async () => JSON.stringify(await state()) === JSON.stringify({ live: true, faces: "none", lit: true, seen: 1 }), "the scene is back", 20);
      equal(await places(), before, "places and sizes with the scene again");

      // How often it is drawn: twelve times a second for the flame of a candle on the screen, and not at
      // all where nothing burns or another tab is in front.
      const drawn = async (ms) => {
        const from = await its.evaluate(() => (window.__drawn ??= 0));
        await its.waitForTimeout(ms);
        return (await its.evaluate(() => window.__drawn)) - from;
      };
      await context.addInitScript(() => {
        window.__asked = 0;
        const send = Worker.prototype.postMessage;
        Worker.prototype.postMessage = function (...what) {
          window.__asked++;
          return send.apply(this, what);
        };
        window.__drawn = 0;
        const viewport = WebGL2RenderingContext.prototype.viewport;
        WebGL2RenderingContext.prototype.viewport = function (...box) {
          window.__drawn++;
          return viewport.apply(this, box);
        };
      });
      await its.reload();
      await its.getByTestId("greeting").waitFor();
      await its.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await litUp(its);
      const candle = await drawn(2000);
      assert(candle > 4 && candle <= 30, `the scene is drawn ${candle} times in two seconds for a flame`);
      // The light is worked out once: not again while a flame burns, nor when the reader scrolls and comes back.
      await until(async () => { const from = await its.evaluate(() => window.__asked); await its.waitForTimeout(1500); return from > 0 && (await its.evaluate(() => window.__asked)) === from; }, "all light is worked out", 20);
      const worked = await its.evaluate(() => window.__asked);
      for (const y of [500, 900, 300, 0]) {
        await its.evaluate((to) => window.scrollTo(0, to), y);
        await its.waitForTimeout(400);
      }
      await its.waitForTimeout(1000);
      equal(await its.evaluate(() => window.__asked), worked, "light worked out again without a change");
      await setHidden(its, true);
      await its.waitForTimeout(300);
      equal(await drawn(1000), 0, "drawn while another tab is in front");
      await setHidden(its, false);
      const { revision } = await vaultOf(who);
      await rpc(who.session.token, "shelfmark_vault_push", { p_payload: { ...dressed({ theme: "ember", festive: false }), ornaments: [{ id: 1, shelfKey: "READING", kind: "GLOBE", position: 1 }] }, p_expected: revision });
      await its.reload();
      await its.getByTestId("greeting").waitFor();
      await its.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await until(() => its.evaluate(() => document.querySelector(".space").hasAttribute("data-live")), "the scene", 20);
      await its.waitForTimeout(2500);
      equal(await drawn(1500), 0, "drawn where nothing changes");
      // No lamp, no fireworks: then not even the relief of the materials is fetched.
      equal(await its.evaluate(() => performance.getEntriesByType("resource").filter((e) => e.name.includes("-normal.webp")).length), 0, "relief fetched for a shelf without a lamp");
      await context.close();

      // A browser without WebGL.
      for (const theme of ["ember", "paper"]) {
        const plain = await newContext(SAME);
        await plain.addInitScript(() => {
          const get = HTMLCanvasElement.prototype.getContext;
          HTMLCanvasElement.prototype.getContext = function (kind, ...more) {
            return /webgl/.test(kind) ? null : get.call(this, kind, ...more);
          };
        });
        await onTheDay(plain, "2026-12-14T10:08:30Z");
        const old = await plain.newPage();
        lp0 = old;
        const { revision: at } = await vaultOf(who);
        await rpc(who.session.token, "shelfmark_vault_push", { p_payload: dressed({ theme, festive: false }), p_expected: at });
        await signInOnPage(old, who);
        await old.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        await until(() => old.evaluate(() => document.querySelectorAll(".face-wall .light").length > 0 && document.querySelectorAll(".spine-body > .light").length > 0), "light without WebGL", 20);
        equal(await old.evaluate(() => `${document.querySelectorAll("canvas.scene").length} ${getComputedStyle(document.querySelector(".face-wall")).display}`), "0 block", "the stylesheet's bookcase");
        await old.waitForTimeout(1200);
        await shot(old, `same-${theme}-top-without-webgl`);
        if (theme === "ember") {
          // Every wall is there as well, with the light on it. Only the sky takes none.
          await decorate(old, "wall");
          for (const kind of ["marble", "stripes", "forest_floor", "panelling_oak", "panelling_walnut", "brick", "brick_white", "cubes", "pages", "night_sky"]) {
            await old.getByTestId(`wall-${kind}`).check();
            const file = `wall-${["marble", "stripes", "forest_floor"].includes(kind) ? `${kind}-cocoa` : kind}.webp`;
            await until(() => old.evaluate((name) => [".shelf-wall-picture", ".face-wall"].every((part) => getComputedStyle(document.querySelector(part)).backgroundImage.includes(name)), file), `${kind} without WebGL`);
            await until(() => old.evaluate((open) => (document.querySelectorAll(".face-wall .light").length === 0) === open, kind === "night_sky"), `the light on ${kind} without WebGL`, 20);
            equal(await old.evaluate(() => getComputedStyle(document.querySelector(".wall-shade")).opacity), kind === "night_sky" ? "0" : "1", `the shade on ${kind}`);
          }
          await old.getByTestId("wall-pages").check();
          await doneDecorating(old);
          await old.waitForTimeout(1500);
          await shot(old, "wall-pages-without-webgl");
        }
        await plain.close();
      }
    },
    () => lp0,
  );

  await test(
    "the relief of the materials comes after the shelf is there, only where something shines, and weighs less than 1.4 MB; the front page does without; and a slow device gets less of the fireworks, for good",
    async () => {
      const { context, page: its } = await settled("Mia", dressed({ theme: "paper", festive: true }), { keepUp: false, sharpness: 2 }, "2026-12-31T10:08:30Z");
      lp0 = its;
      await until(() => its.evaluate(() => performance.getEntriesByType("resource").filter((e) => e.name.includes("/shelf/") && e.name.includes("-normal.webp")).length > 0 || document.querySelectorAll(".spine-body > .light").length > 0), "light", 20);
      // Drawn by the processor, as large and as sharp as this, the frames take far longer than 20 ms:
      // first fewer bursts with fewer stars, then bursts that stand still.
      await until(() => its.evaluate(() => window.__bursts.some((burst) => burst.still)), "the still bursts of a slow device", 40);
      const moved = () => its.evaluate(() => window.__bursts.filter((burst) => !burst.still).length);
      const before = await moved();
      await its.waitForTimeout(4000);
      equal(await moved(), before, "bursts that move after the shelf has stepped down");
      await context.close();
      const weight = {};
      /** Notes the pictures of the shelves a browser fetches. */
      const watch = (browser) => {
        const shown = [];
        browser.on("response", async (answer) => {
          const name = new URL(answer.url()).pathname;
          if (name.startsWith("/shelf/")) shown.push([name, Number((await answer.allHeaders())["content-length"] ?? 0)]);
        });
        return shown;
      };
      const relief = (shown) => shown.filter(([name]) => name.includes("-normal.webp")).reduce((sum, [, bytes]) => sum + bytes, 0);
      // The shelf of a reader with a lamp on it, which moves and shines.
      const mia = account("Mia");
      await signUpByApi(mia);
      await rpc(mia.session.token, "shelfmark_vault_push", { p_payload: dressed({ theme: "paper", festive: false }), p_expected: 0 });
      const lively = await newContext();
      const fetched = watch(lively);
      const hers = await lively.newPage();
      lp0 = hers;
      await signInOnPage(hers, mia);
      await until(() => hers.evaluate(() => document.querySelectorAll(".spine-body > .light").length > 0), "the light of a shelf with a lamp", 20);
      weight.relief = relief(fetched);
      assert(weight.relief > 0 && weight.relief < 1.4 * 1024 * 1024, `the relief weighs ${weight.relief} bytes`);
      // The page has long been painted when the first of it is asked for.
      const when = await hers.evaluate(() => ({ paint: performance.getEntriesByName("first-contentful-paint")[0]?.startTime ?? 0, relief: Math.min(...performance.getEntriesByType("resource").filter((e) => e.name.includes("/shelf/timber-") && e.name.includes("-normal")).map((e) => e.startTime)) }));
      assert(when.relief === Infinity || when.relief >= when.paint, `the relief is asked for after ${Math.round(when.relief)} ms, the page was painted after ${Math.round(when.paint)} ms`);
      await lively.close();
      // On the front page three candles stand still. Their light falls on smooth wood.
      const visit = await newContext();
      const shown = watch(visit);
      const other = await visit.newPage();
      lp0 = other;
      await other.goto(`${WEB}/`);
      await until(() => other.evaluate(() => document.querySelectorAll('[data-testid="hero-shelf"] .spine-body > .light').length > 0), "the light of the front page", 20);
      equal(relief(shown), 0, "bytes of relief for the front page");
      weight.pictures = shown.filter(([name]) => !name.includes("-normal.webp")).reduce((sum, [, bytes]) => sum + bytes, 0);
      console.log(`      the pictures of the front page's shelves: ${Math.round(weight.pictures / 1024)} KB, the relief of a shelf with lamps: ${Math.round(weight.relief / 1024)} KB`);
      await visit.close();
    },
    () => lp0,
  );

  await test(
    "scrolling a full library with a candle and a lamp on the screen, its list, the settings, and New Year's Eve, keep to their time on a processor four times as slow",
    async () => {
      // A hundred and fifty books, a candle, a lamp and a computer among them.
      const statuses = ["READ", "READ", "READ", "NONE", "NONE", "WISHLIST", "READING"];
      const books = Array.from({ length: 150 }, (_, i) => {
        const from = showcase.books[i % showcase.books.length];
        return { ...from, id: 9_000 + i, title: i < 21 ? from.title : `${from.title} ${Math.floor(i / 21) + 1}`, status: statuses[i % 7], ownership: statuses[i % 7] === "WISHLIST" ? "NOT_OWNED" : "OWNED", faceOut: i % 23 === 5, pageCount: 120 + ((i * 137) % 900) };
      });
      const ornaments = [["READ", "CANDLE", 3], ["READ", "GLOBE", 9], ["READ", "CAT", 22], ["NONE", "LAMP", 2], ["NONE", "CLOCK", 8], ["READING", "COMPUTER", 3], ["READING", "PLANT", 6]].map(([shelfKey, kind, position], i) => ({ id: i + 1, shelfKey, kind, position }));
      const full = (festive, wall = "") => ({ ...showcase, books, ornaments, links: [], prefs: { ...showcase.prefs, theme: "ember", wall, festive } });
      for (const [name, festive, day, options, limit, wall, open, elsewhere] of [
        ["scrolling a full library, 1440 x 900", false, "2026-12-14T10:08:30Z", { viewport: DESKTOP, deviceScaleFactor: 1 }, 16.7],
        ["scrolling a full library, 411 x 914", false, "2026-12-14T10:08:30Z", { viewport: { width: 411, height: 914 } }, 16.7],
        ["scrolling in front of pixel planks, 1440 x 900", false, "2026-12-14T10:08:30Z", { viewport: DESKTOP, deviceScaleFactor: 1 }, 16.7, "cubes"],
        ["scrolling in front of pixel planks, 411 x 914", false, "2026-12-14T10:08:30Z", { viewport: { width: 411, height: 914 } }, 16.7, "cubes"],
        ["scrolling while it is decorated, 1440 x 900", false, "2026-12-14T10:08:30Z", { viewport: DESKTOP, deviceScaleFactor: 1 }, 16.7, "cubes", true],
        ["scrolling while it is decorated, 411 x 914", false, "2026-12-14T10:08:30Z", { viewport: { width: 411, height: 914 } }, 16.7, "cubes", true],
        // The books on their long sheet, and a page of slips with twenty samples of cloth.
        ["scrolling the list, 1440 x 900", false, "2026-12-14T10:08:30Z", { viewport: DESKTOP, deviceScaleFactor: 1 }, 16.7, "", false, "list"],
        ["scrolling the list, 411 x 914", false, "2026-12-14T10:08:30Z", { viewport: { width: 411, height: 914 } }, 16.7, "", false, "list"],
        ["scrolling the settings, 411 x 914", false, "2026-12-14T10:08:30Z", { viewport: { width: 411, height: 914 } }, 16.7, "", false, "settings"],
        ["New Year's Eve, 1440 x 900", true, "2026-12-31T10:08:30Z", { viewport: DESKTOP, deviceScaleFactor: 1 }, 20],
        ["New Year's Eve, 411 x 914", true, "2026-12-31T10:08:30Z", { viewport: { width: 411, height: 914 } }, 20],
      ]) {
        const { context, page: its } = await settled(`Full${name.replace(/[^a-z0-9]/gi, "")}`, full(festive, wall), { ...options, sharpness: 0.12 }, day);
        lp0 = its;
        await litUp(its);
        if (open) await decorate(its, "wall");
        if (elsewhere === "list") await onCard(its, "view-LIST");
        if (elsewhere === "settings") {
          await its.goto(`${WEB}/settings`);
          await its.getByTestId("settings-page").waitFor();
        }
        await its.waitForTimeout(3000);
        let best = null;
        for (let round = 0; round < 3 && !(best && best.share >= 95); round++) {
          const now = await framesOf(its, festive ? () => its.waitForTimeout(7000) : async (cdp) => {
            const { width, height } = options.viewport;
            for (const by of [-2200, 1900]) await cdp.send("Input.synthesizeScrollGesture", { x: open && width > 900 ? 500 : Math.min(100, width / 2), y: height / (open ? 3 : 2), yDistance: by, speed: 900, gestureSourceType: "mouse" });
          }, limit);
          if (!best || now.share > best.share) best = now;
        }
        console.log(`      ${name}, 4x: the page's own work per frame ${best.median} ms (median), ${best.p95} ms (95 %), ${best.share} % of ${best.frames} frames under ${limit} ms; handing the picture over from the processor, which a graphics chip spares: ${best.drawing} ms`);
        times.push({ name, limit, ...best });
        // The numbers are for whoever reads them: they depend on what else this machine does. What is
        // asked for here only catches a page that has become slow (before the scene it took 170 ms).
        assert(best.median < 2 * limit, `${name}: ${JSON.stringify(best)}`);
        await context.close();
      }
      writeFileSync(`${OUTPUT}frame-times.json`, `${JSON.stringify(times, null, 2)}\n`);
    },
    () => lp0,
  );

  // ------------------------------------------------------------------------------
  console.log("\nLists and statistics as furniture");

  // The library with a whole year from which app and website take the pictures of their pages.
  const wholeYear = JSON.parse(readFileSync(new URL("../../tools/render/reference/showcase-pages.json", import.meta.url), "utf8"));
  /** A new account with that library, or [vault], on the day of the pictures. */
  const withPages = async (name, { vault = wholeYear, ...options } = {}) => {
    const who = account(name);
    await signUpByApi(who, "Ivy");
    await rpc(who.session.token, "shelfmark_vault_push", { p_payload: vault, p_expected: 0 });
    const context = await newContext({ viewport: PHONE, locale: "de-CH", ...options });
    await onTheDay(context, "2026-12-26T14:49:00Z");
    const its = await context.newPage();
    await signInOnPage(its, who);
    await its.waitForURL((url) => !url.pathname.startsWith("/login"));
    await its.locator('[data-testid^="nav-"]').first().waitFor();
    return { who, context, page: its };
  };
  /** Opens [path] and waits for the page called [name]. */
  const openPage = async (its, path, name) => {
    await its.goto(`${WEB}${path}`);
    await its.getByTestId(name).waitFor();
    await its.evaluate(() => document.fonts.ready);
  };
  /** Where something is in the window. */
  const placeOf = (its, locator) => locator.evaluate((element) => (({ left, right, top, bottom }) => ({ left, right, top, bottom }))(element.getBoundingClientRect()));
  /** The words of something, with single spaces between them. */
  const wordsOf = async (locator) => (await locator.innerText()).replace(/\s+/g, " ").trim();
  let furniture = null;

  await test(
    "the lists are drawers of a card catalogue: the books being read stand in the box on top, blank drawers go on to the foot of the window, and one's own have a menu that stays on the screen",
    async () => {
      const { context, page: its, who } = await withPages("Mia");
      furniture = its;
      await openPage(its, "/lists", "lists-page");
      // All of the box is one link, and says who is in it. The front card has the author and the page.
      const box = its.getByTestId("open-READING");
      equal((await box.getByTestId("reading-card").allInnerTexts()).join(", "), "Middlemarch, Dune, Der Vorleser", "the cards in the box, the one last read in first");
      const says = await wordsOf(box);
      assert(says.includes("3 Bücher") && says.includes("George Eliot") && says.includes("S. 301 von 904"), `what stands on the box: ${says}`);
      const drawer = async (id) => wordsOf(its.getByTestId(`open-${id}`));
      equal([await drawer("NONE"), await drawer("READ"), await drawer("WISHLIST"), await drawer("ABANDONED")].join(", "), "Ungelesen 8 Bücher, Gelesen 32 Bücher, Wunschliste 4 Bücher, Abgebrochen 1 Buch", "the drawers of the library");
      equal((await its.getByTestId("open-list").allInnerTexts()).map((text) => text.replace(/\s+/g, " ").trim()).join(", "), "Fantasy 5 Bücher, Ferienlektüre 3 Bücher, Lieblinge 7 Bücher, Geschenkt 2 Bücher, Klassiker 6 Bücher, Nochmals 4 Bücher", "the reader's own drawers");
      // Drawers go on to the foot of the window, and the page is one row longer than the lists.
      const foot = await its.evaluate(() => Math.min(...Array.from(document.querySelectorAll(".drawer-pictures")).slice(-1).map((row) => row.getBoundingClientRect().bottom)));
      assert(foot >= PHONE.height, `the last row of drawers ends at ${foot}`);
      // The menus of a drawer at the left and of one at the right are on the screen, clear of the card index.
      const dock = (await placeOf(its, its.locator(".index-tabs"))).top;
      for (const i of [0, 1, 4, 5]) {
        await its.getByTestId("list-menu").nth(i).click();
        const menu = await placeOf(its, its.locator(".paper-menu"));
        assert(menu.left >= 0 && menu.right <= PHONE.width && menu.top >= 0 && menu.bottom <= dock, `the menu of drawer ${i + 1} is at ${JSON.stringify(menu)}, the card index begins at ${dock}`);
        if (i === 5) await shot(its, "furniture-lists-menu");
        await its.keyboard.press("Escape");
      }
      // A new list from the card of the page, one gets another name, one goes.
      await its.getByTestId("nav-lists").click();
      await its.getByTestId("card-new-list").click();
      await its.getByTestId("name-field").fill("Ein Name, der auf keine Karte passt, so lang ist er");
      await its.getByTestId("name-save").click();
      await untilVault(who, (v) => v.shelves.length === 7, "the seventh list");
      const long = its.getByTestId("list-row").nth(6);
      const [name, card] = [await placeOf(its, long.locator(".drawer-name")), await placeOf(its, long.locator(".drawer-label"))];
      assert(name.left >= card.left - 0.5 && name.right <= card.right + 0.5, `a long name stays on its card: ${JSON.stringify([name, card])}`);
      await its.getByTestId("list-menu").first().click();
      await its.getByTestId("rename-list").click();
      await its.getByTestId("name-field").fill("Drachen");
      await its.getByTestId("name-save").click();
      await its.getByTestId("list-menu").nth(1).click();
      await its.getByTestId("delete-list").click();
      await its.getByTestId("confirm").click();
      const vault = await untilVault(who, (v) => v.shelves.length === 6 && v.shelves.some((s) => s.name === "Drachen"), "one with another name, one gone");
      equal(vault.books.length, 48, "the books are untouched");
      deepAudit(await audit(its), "the lists on a phone");
      // The drawer leads to the shelf with its books.
      await its.getByTestId("open-list").first().click();
      await its.waitForURL((url) => url.searchParams.has("list"));
      // In a wide window the cabinet has four drawers in a row.
      await its.setViewportSize({ width: 1280, height: 900 });
      await openPage(its, "/lists", "lists-page");
      const tops = await its.getByTestId("open-list").evaluateAll((all) => all.map((each) => Math.round(each.getBoundingClientRect().top)));
      // They lie between two pixels, so one or the other is rounded up.
      equal(tops.filter((top) => Math.abs(top - tops[0]) <= 1).length, 4, `drawers beside each other in a wide window (${tops.join(", ")})`);
      deepAudit(await audit(its), "the lists in a wide window");
      await context.close();
    },
    () => furniture,
  );

  await test(
    "a tap on a month brings the books that were finished in it, a tap on a day what was read; both go with their cross, Escape, a second tap and a push downwards",
    async () => {
      const { context, page: its } = await withPages("Nora", { reducedMotion: "reduce" });
      furniture = its;
      await openPage(its, "/stats", "stats-page");
      // Every month is one thing to press, and one thing to hear.
      const months = await its.locator('[data-testid^="month-"]').evaluateAll((all) => all.map((each) => each.getAttribute("aria-label")));
      equal(months.join(", "), "Januar: 2 Bücher, Februar: 1 Buch, März: 3 Bücher, April: 1 Buch, Mai: 2 Bücher, Juni: 3 Bücher, Juli: 1 Buch, August: 4 Bücher, September: 2 Bücher, Oktober: 1 Buch, November: 2 Bücher, Dezember: 1 Buch", "the months of the year");
      equal(await its.locator(".lying").count(), 23, "books lying in the case");
      const slip = its.getByTestId("month-slip");
      const titles = async () => (await slip.getByTestId("slip-book").locator("span > span:first-child").allInnerTexts()).join(", ");
      await its.getByTestId("month-3").click();
      assert(/^MÄRZ 2026/.test(await slip.innerText()), `the stamp on the slip: ${await slip.innerText()}`);
      equal(await titles(), "Solaris, Effi Briest, Der Steppenwolf", "the books of March, in the order they were finished");
      equal(await its.getByTestId("month-3").getAttribute("aria-pressed"), "true", "the month is circled");
      // The page goes on behind it: another month takes its place.
      await its.getByTestId("month-8").click();
      equal(await titles(), "Moby-Dick, Darkmouth, Walden, Faust", "the books of August");
      await its.getByTestId("month-8").click();
      equal(await slip.count(), 0, "slips after a second tap");
      await its.getByTestId("month-1").click();
      await its.keyboard.press("Escape");
      equal(await slip.count(), 0, "slips after Escape");
      await its.getByTestId("month-1").click();
      await its.getByTestId("slip-close").click();
      equal(await slip.count(), 0, "slips after a press on the cross");
      await its.getByTestId("month-1").click();
      const head = await placeOf(its, slip.locator(".rising-head"));
      await its.mouse.move(head.left + 60, head.top + 14);
      await its.mouse.down();
      await its.mouse.move(head.left + 62, head.top + 60, { steps: 4 });
      await its.mouse.move(head.left + 62, head.top + 130, { steps: 4 });
      await its.mouse.up();
      equal(await slip.count(), 0, "slips after a push downwards");
      // A book on it opens.
      await its.getByTestId("month-12").click();
      const book = bookOf(wholeYear, "Die Verwandlung");
      equal(await slip.getByTestId("slip-book").getAttribute("href"), `/book?id=${book.id}`, "where a book on the slip leads");

      // The ledger, with the year before in its second column, and a goal that is nearly there.
      const line = (key) => wordsOf(its.getByTestId(`ledger-${key}`));
      equal(await line("BOOKS"), "Bücher beendet 23 9", "books in the ledger");
      equal(await line("PAGES"), "Seiten gelesen 9100 3052", "pages in the ledger");
      equal(await line("TIME"), "Lesezeit 154 h 51 h", "time in the ledger");
      assert((await line("RECORD")).includes("8 Tage"), `the longest streak: ${await line("RECORD")}`);
      const goals = await wordsOf(its.getByTestId("goals-card"));
      assert(goals.includes("Ziel: 24 Bücher") && goals.includes("23 von 24 Bücher") && goals.includes("Eins noch!"), `the goal below the ledger: ${goals}`);

      // The calendar, through its drawer.
      await its.getByTestId("open-calendar").click();
      await its.getByTestId("calendar-page").waitFor();
      equal(await its.getByTestId("day-26").getAttribute("aria-label"), "26. Dezember 2026, 25 Seiten · 27 min, Middlemarch", "what is said about today");
      equal(await its.getByTestId("day-4").getAttribute("aria-label"), "4. Dezember 2026", "what is said about a day without reading");
      equal(await its.getByTestId("day-card").count(), 0, "slips before a day was tapped, on a phone");
      // The light is on where somebody read, brightest on the best day of the month.
      const lights = await its.locator(".case-glow").evaluateAll((all) => all.map((each) => Number(getComputedStyle(each).opacity)));
      equal(lights.length, 19, "compartments with light in December");
      equal(Math.max(...lights).toFixed(2), "0.85", "the light of the best day");
      assert(Math.min(...lights) > 0.45 && Math.min(...lights) < 0.6, `the weakest light: ${Math.min(...lights)}`);
      await its.getByTestId("day-15").click();
      const day = await wordsOf(its.getByTestId("day-card"));
      assert(day.startsWith("15. DEZ. 2026") && day.includes("80 Seiten") && day.includes("Die Verwandlung Franz Kafka Beendet"), `the slip of the 15th: ${day}`);
      await its.getByTestId("day-4").click();
      assert((await wordsOf(its.getByTestId("day-card"))).includes("An diesem Tag nichts gelesen."), "the slip of a day without reading");
      equal(await wordsOf(its.getByTestId("month-summary")), "750 Seiten · 12 h 45 min · 1 beendet", "what the month came to");
      // The year: a hole for every day, and light behind those of the reading days.
      equal(await its.getByTestId("heatmap").getAttribute("aria-label"), "Das Jahr 2026: 189 Lesetage", "what is said about the year");
      equal(await its.getByTestId("heatmap").locator("[data-strength]").evaluateAll((all) => all.reduce((sum, path) => sum + (path.getAttribute("d").match(/M/g)?.length ?? 0), 0)), 189, "holes with light behind them");
      await its.getByTestId("calendar-prev").click();
      equal(await wordsOf(its.getByTestId("calendar-month")), "November 2026", "the month before");
      equal(await its.getByTestId("day-card").count(), 0, "the slip of a month that is gone");
      await its.getByTestId("back").click();
      await its.getByTestId("stats-page").waitFor();
      deepAudit(await audit(its), "the statistics on a phone");

      // In a wide window the slips hang on the wall beside the furniture, and today's is there from the start.
      await its.setViewportSize({ width: 1280, height: 900 });
      await openPage(its, "/stats", "stats-page");
      await its.getByTestId("month-3").click();
      const [hung, box] = [await placeOf(its, slip), await placeOf(its, its.getByTestId("year-case"))];
      assert(hung.left > box.right, `the slip hangs beside the case: ${JSON.stringify([hung, box])}`);
      await openPage(its, "/stats/calendar", "calendar-page");
      assert((await wordsOf(its.getByTestId("day-card"))).startsWith("26. DEZ. 2026"), "today's slip hangs there");
      equal(await its.getByTestId("day-card").getByTestId("slip-close").count(), 0, "it has no cross: there is always one");
      await context.close();
    },
    () => furniture,
  );

  await test(
    "the reading pass has gold for what is reached, the look back turns through months and years, and a goal is a card that opens",
    async () => {
      const { context, page: its, who } = await withPages("Olga");
      furniture = its;
      await openPage(its, "/stats/milestones", "milestones-page");
      const gold = (kind) => its.getByTestId(`milestone-${kind}`).locator('[role="img"]').evaluateAll((all) => all.map((each) => `${each.textContent.trim()}${each.dataset.reached === undefined ? "" : "*"}`).join(" "));
      equal(await gold("BOOKS"), "1* 10* 25* 50 100", "the seals for books");
      equal(await gold("SESSIONS"), "10* 50* 100* 500 1000", "the seals for sessions");
      equal(await wordsOf(its.getByTestId("milestone-STREAK").getByTestId("milestone-value")), "8 Tage", "the longest streak on the pass");
      assert((await its.getByTestId("milestone-BOOKS").innerText()).includes("Nächster Meilenstein: 50"), "what comes next is said");
      equal(await its.getByTestId("timeline-item").count(), 5, "moments on the way so far");
      equal(await wordsOf(its.getByTestId("timeline-item").first()), "Buch Nummer 25 beendet Walden 25. AUG. 2026", "the latest of them");
      deepAudit(await audit(its), "the milestones on a phone");

      await openPage(its, "/stats/recap", "recap-page");
      equal(await wordsOf(its.getByTestId("recap-period")), "Dezember 2026", "the period at first");
      equal(await its.getByTestId("reader-type").innerText(), "Feierabendleser", "the kind of reader");
      await its.getByTestId("recap-prev").click();
      equal(await wordsOf(its.getByTestId("recap-period")), "November 2026", "the month before");
      equal(await its.getByTestId("album-book").count(), 2, "books finished in November");
      await its.getByTestId("recap-year").click();
      equal(await wordsOf(its.getByTestId("recap-period")), "2026", "the year");
      equal(await its.getByTestId("album-book").count(), 12, "covers of a whole year at first");
      await its.getByTestId("album-more").click();
      equal(await its.getByTestId("album-book").count(), 23, "all of them");
      assert((await wordsOf(its.getByTestId("recap-highlights"))).includes("Längstes Buch Ulysses (987 Seiten)"), "the longest book of the year");
      deepAudit(await audit(its), "the look back on a phone");

      await openPage(its, "/stats/goals", "goals-page");
      const goal = its.getByTestId("goal-card");
      const says = await wordsOf(goal);
      assert(says.includes("24 Bücher, jedes Jahr") && says.includes("23 von 24 Bücher · 95 %") && says.includes("IM RÜCKSTAND") && says.includes("Ein Buch alle 6 Tage"), `the card of the goal: ${says}`);
      deepAudit(await audit(its), "the goals on a phone");
      // All of the card opens it.
      const at = await placeOf(its, goal);
      await its.mouse.click(at.left + 30, at.bottom - 12);
      await its.getByTestId("goal-dialog").waitFor();
      await its.getByTestId("goal-kind-PAGES").click();
      await its.getByTestId("goal-target").fill("10000");
      await its.getByTestId("goal-name").fill("Zehntausend");
      deepAudit(await audit(its), "the form of a goal");
      await its.getByTestId("goal-save").click();
      await untilVault(who, (v) => v.goals[0].kind === "PAGES" && v.goals[0].target === 10_000 && v.goals[0].name === "Zehntausend", "the goal with other words");
      assert((await wordsOf(goal)).includes("9100 von 10000 Seiten"), `pages of the goal: ${await wordsOf(goal)}`);
      equal(await goal.locator(".page-bar").count(), 1, "a large goal is a bar of pages");
      await its.getByTestId("goal-delete").click();
      await its.getByTestId("confirm").click();
      await untilVault(who, (v) => (v.goals ?? []).length === 0, "no goal left");
      assert((await its.getByTestId("goals-page").innerText()).includes("Noch keine Ziele"), "a page without goals says so");
      await context.close();
    },
    () => furniture,
  );

  await test(
    "a new library, a crowded one, a narrow phone and letters twice as large: the pages of the statistics and the lists stay in one piece",
    async () => {
      const pages = [["/lists", "lists-page"], ["/stats", "stats-page"], ["/stats/calendar", "calendar-page"], ["/stats/milestones", "milestones-page"], ["/stats/recap", "recap-page"], ["/stats/goals", "goals-page"]];
      const nothing = { ...wholeYear, books: [], sessions: [], shelves: [], links: [], quotes: [], notes: [], goals: [], purchases: [] };
      const empty = await withPages("Pia", { vault: nothing });
      furniture = empty.page;
      for (const [path, name] of pages) {
        await openPage(empty.page, path, name);
        deepAudit(await audit(empty.page), `${path} without a book`);
      }
      await openPage(empty.page, "/lists", "lists-page");
      assert((await empty.page.getByTestId("lists-page").innerText()).includes("Lege eigene Listen an"), "the hint over the blank drawers");
      await openPage(empty.page, "/stats", "stats-page");
      equal(await empty.page.locator('[data-testid="year-case"] button').count(), 0, "months to press in a year without books");
      await empty.context.close();

      // Forty books in one month: fourteen lie there, and a tag says how many more. The slip has all of them.
      const day = Math.floor(Date.UTC(2026, 4, 1) / 86_400_000);
      const more = Array.from({ length: 40 }, (_, i) => ({ id: 1000 + i, title: `Ein sehr langer Titel mit der Nummer ${i + 1}, der auf keinen Rücken passt`, authors: "Jemand", pageCount: 90 + i * 25, status: "READ", finishedOn: day + (i % 31), readCount: 1 }));
      const names = Array.from({ length: 21 }, (_, i) => ({ id: 2000 + i, name: i % 2 ? `Liste ${i + 1}` : `Donaudampfschifffahrtsgesellschaft ${i + 1}`, position: 10 + i, createdAt: 1 }));
      const crowded = { ...wholeYear, books: [...wholeYear.books.map((b, i) => (i === 3 ? { ...b, lentTo: "Bo" } : i === 4 ? { ...b, ownership: "BORROWED", borrowedFrom: "Lena" } : b)), ...more], shelves: [...wholeYear.shelves, ...names] };
      const full = await withPages("Runa", { vault: crowded, viewport: { width: 320, height: 640 }, reducedMotion: "reduce" });
      furniture = full.page;
      for (const [path, name] of pages) {
        await openPage(full.page, path, name);
        deepAudit(await audit(full.page), `${path} on a narrow phone`);
        await full.page.addStyleTag({ content: "html { font-size: 200% !important; }" });
        await full.page.waitForTimeout(200);
        deepAudit(await audit(full.page), `${path} on a narrow phone in large letters`);
      }
      await openPage(full.page, "/lists", "lists-page");
      equal([await wordsOf(full.page.getByTestId("open-lent")), await wordsOf(full.page.getByTestId("open-borrowed"))].join(", "), "Verliehen 1 Buch, Geliehen 1 Buch", "drawers for books that are lent and borrowed");
      equal(await full.page.getByTestId("list-row").count(), 27, "drawers of a reader with many lists");
      await openPage(full.page, "/stats", "stats-page");
      assert((await full.page.locator(".stack-more").innerText()) === "+28", `the tag on the highest stack: ${await full.page.locator(".stack-more").innerText()}`);
      await full.page.getByTestId("month-5").click();
      equal(await full.page.getByTestId("month-slip").getByTestId("slip-book").count(), 42, "books on the slip of May");
      // What is on it takes less than half of the window, however much that is: the case above it can still be seen.
      const slip = await placeOf(full.page, full.page.getByTestId("month-slip"));
      assert(slip.top > 640 * 0.3, `the slip leaves the case to be seen: it begins at ${slip.top}`);
      await full.context.close();
    },
    () => furniture,
  );

  await test(
    "lists, statistics, calendar, milestones, look back and goals, for laying them beside the app: by day and by night, on a phone and in a wide window",
    async () => {
      const looks = { day: { theme: "paper", wallpaper: "sage", wall: "willow" }, night: { theme: "ember", wall: "night_sky", wallpaper: "" } };
      for (const [light, prefs] of Object.entries(looks)) {
        const { context, page: its } = await withPages(`Pages${light}`, { vault: { ...wholeYear, prefs: { ...wholeYear.prefs, ...prefs } }, reducedMotion: "reduce" });
        furniture = its;
        for (const [size, viewport] of Object.entries({ phone: PHONE, wide: { width: 1280, height: 900 } })) {
          await its.setViewportSize(viewport);
          for (const [path, name] of [["/lists", "lists"], ["/stats", "stats"], ["/stats/calendar", "calendar"], ["/stats/milestones", "milestones"], ["/stats/recap", "recap"], ["/stats/goals", "goals"]]) {
            await openPage(its, path, `${name}-page`);
            equal(await its.evaluate(() => document.documentElement.dataset.light), light, `the light on ${path}`);
            // Every picture is there before it is taken.
            await its.waitForFunction(() => Array.from(document.images).every((image) => image.complete));
            await its.waitForTimeout(300);
            await shot(its, `furniture-${name}-${light}-${size}`);
          }
        }
        await context.close();
      }
    },
    () => furniture,
  );

  // ------------------------------------------------------------------------------
  console.log("\nBen, on a phone, in German");
  const benContext = await newContext({ viewport: PHONE, locale: "de-CH" });
  const benPage = await benContext.newPage();
  let benCode = "";
  // The id of the wish Anna makes for a book of Ben's. It becomes her borrowed copy.
  let annasMomo = 0;

  await test(
    "a second account, in German, on a phone-sized screen",
    async () => {
      await signUp(benPage, ben);
      await benPage.getByTestId("empty-library").waitFor();
      assert((await benPage.getByTestId("empty-library").innerText()).includes("Dein Regal ist noch leer"), "German on the empty shelf");
      equal(await benPage.evaluate(() => document.documentElement.lang), "de", "the language of the page");
      // The five places are cards in a box at the lower edge, as in the app. On a phone only the open one shows its name.
      const cards = benPage.locator(".index-tab");
      equal((await cards.allTextContents()).join(", "), "Regal, Listen, Statistik, Zitate, Freunde", "the places in the card index");
      equal((await Promise.all((await cards.all()).map((card) => card.locator(".index-name").count()))).join(""), "10000", "the names that are seen on a phone");
      deepAudit(await audit(benPage), "empty shelf on a phone");

      await addByHand(benPage, { title: "Momo", authors: "Michael Ende", pages: 304, status: "READ" });
      await benPage.getByTestId("star5").click();
      await benPage.getByTestId("star5").click();
      await benPage.getByTestId("review").fill("Zeit ist Leben.");
      await untilVault(ben, (v) => bookOf(v, "Momo")?.review === "Zeit ist Leben." && bookOf(v, "Momo").rating === 4.5, "Ben's review");
      // German words on the book page, with Swiss spelling.
      const text = await benPage.getByTestId("book-overview").innerText();
      assert(text.includes("Gelesen") && text.includes("Rezension".toUpperCase()) && text.includes("4.5 / 5"), `German on the book page: ${text.slice(0, 200)}`);
      deepAudit(await audit(benPage), "book page on a phone");

      await benPage.goto(`${WEB}/friends`);
      await benPage.getByTestId("friend-code").filter({ hasText: /^[A-Z2-9]{5}-[A-Z2-9]{5}$/ }).waitFor();
      benCode = await benPage.getByTestId("friend-code").innerText();
      // The same words as the app for a code that cannot work.
      await benPage.getByTestId("add-friend").click();
      await benPage.getByTestId("friend-code-field").fill(benCode);
      await benPage.getByTestId("friend-code-add").click();
      await benPage.getByText("Das ist dein eigener Code.").waitFor();
      await benPage.getByTestId("friend-code-field").fill("ZZZZZ-99999");
      await benPage.getByTestId("friend-code-add").click();
      await benPage.getByText("Diesen Code hat niemand. Vielleicht vertippt?").waitFor();
      await benPage.keyboard.press("Escape");
      await benPage.getByTestId("add-friend-dialog").waitFor({ state: "detached" });
      deepAudit(await audit(benPage), "friends page on a phone");
    },
    benPage,
  );

  await test(
    "exchange the friend code, see the friend's shelf, ask for a book, and get a yes with a day",
    async () => {
      await page.goto(`${WEB}/friends`);
      await page.getByTestId("friend-code").filter({ hasText: /^[A-Z2-9]{5}-[A-Z2-9]{5}$/ }).waitFor();
      await page.getByTestId("add-friend").click();
      // Typed in small letters and without the hyphen: whatever is typed is accepted.
      await page.getByTestId("friend-code-field").fill(benCode.replace("-", "").toLowerCase());
      await page.getByTestId("friend-code-add").click();
      await page.getByText("You and Ben are friends now").waitFor();
      const card = page.getByTestId("friend-card").filter({ hasText: "Ben" });
      await card.filter({ hasText: "1 book" }).waitFor();
      await shot(page, "friends", { fullPage: true });
      deepAudit(await audit(page), "friends page");

      // Ben's shelf, with what Ben shares: a rating and a review.
      await card.getByTestId("open-friend").click();
      await page.getByTestId("friend-library").waitFor();
      await page.getByTestId("cover").waitFor();
      await page.waitForTimeout(500);
      await shot(page, "friend-shelf");
      await page.getByTestId("cover").click();
      await page.getByTestId("friend-book").waitFor();
      equal(await page.getByTestId("friend-review").innerText(), "Zeit ist Leben.", "the friend's review");
      assert((await page.getByTestId("friend-book").innerText()).includes("Ben owns this book"), "who owns it");

      // Anna asks for it, with a few words.
      await page.getByTestId("loan-note-field").fill("For the holidays?");
      await page.getByTestId("ask-to-borrow").click();
      const mine = page.getByTestId("my-loan");
      await mine.locator('[data-testid="loan"][data-state="asked"]').waitFor();
      equal(await mine.getByTestId("loan-standing").innerText(), `You asked on ${enDay(today)}. Waiting for Ben.`, "how the loan stands for Anna");
      equal(await mine.getByTestId("loan-note").innerText(), "“For the holidays?”", "the note she wrote");
      equal((await mine.locator(".loan-actions button").allInnerTexts()).join(" | "), "Take the question back", "what Anna can do now");
      equal(await page.getByTestId("ask-to-borrow").count(), 0, "ways to ask a second time");
      // On the server it is one record that both of them read.
      const [asked] = await loansOf(anna);
      equal([asked.state, asked.role, asked.peerName, asked.byMe].join(" "), "asked borrower Ben true", "the loan as Anna reads it");
      equal(JSON.stringify(Object.entries(asked.book).sort()), JSON.stringify(Object.entries({ title: "Momo", authors: "Michael Ende", isbn: "", coverUrl: "", pageCount: 304, format: "UNKNOWN" }).sort()), "what was noted of the book");
      equal(asked.note, "For the holidays?", "the note");
      const benVault = (await vaultOf(ben)).vault;
      const [benSees] = await loansOf(ben);
      equal([benSees.id, benSees.state, benSees.role, benSees.peerName, benSees.byMe].join(" "), `${asked.id} asked lender Anna false`, "the same loan as Ben reads it");
      equal(benSees.bookId, bookOf(benVault, "Momo").id, "the book it is about, by its id in Ben's library");
      assert(/^[0-9a-f-]{36}$/.test(asked.id), "the id of a loan is a UUID");
      // Neither library holds a copy of it: borrow requests in the vault are a thing of the past.
      assert(!("requests" in (await vaultOf(anna)).vault) && !("requests" in benVault), "no requests in either library");

      // A friend's book can go straight onto my wishlist. It is not mine, so it is not offered to others.
      await page.getByTestId("add-to-wishlist").click();
      const wished = bookOf(await untilVault(anna, (v) => bookOf(v, "Momo"), "Momo on Anna's wishlist"), "Momo");
      equal(wished.status, "WISHLIST", "the list it went on");
      equal(wished.ownership, "NOT_OWNED", "who owns it");
      equal(wished.authors, "Michael Ende", "what came along from the friend's shelf");
      annasMomo = wished.id;
      await page.keyboard.press("Escape");

      // Ben finds something waiting: on the Friends item of the bar, on the friends page, and on the page of the loans. In German.
      await benPage.goto(`${WEB}/friends`);
      const badge = benPage.locator('[data-testid="nav-waiting"]');
      await badge.waitFor();
      equal(await badge.innerText(), "1", "what waits for Ben, on the navigation");
      equal(await benPage.getByTestId("loans-waiting").innerText(), "1 Ausleihe wartet auf dich", "the same on the friends page");
      await benPage.getByTestId("open-loans").click();
      await benPage.getByTestId("loans-page").waitFor();
      equal(benPage.url(), `${WEB}/friends/loans`, "the address of the loans");
      equal(await benPage.locator("h1").innerText(), "Ausleihen", "the headline");
      const todo = benPage.getByTestId("loans-todo");
      await todo.getByTestId("loan-card").waitFor();
      equal((await todo.locator("h2").innerText()).toLowerCase(), "wartet auf dich", "the section it is listed in");
      equal(await todo.getByTestId("loan-line").innerText(), "«Momo» für Anna", "which book, and who");
      equal(await todo.getByTestId("loan-standing").innerText(), "Anna möchte dieses Buch ausleihen.", "how the loan stands for Ben");
      equal(await todo.getByTestId("loan-note").innerText(), "«For the holidays?»", "the note Anna wrote");
      equal((await todo.locator(".loan-actions button").allInnerTexts()).join(" | "), "Ja sagen | Nein sagen", "what Ben can do now");
      deepAudit(await audit(benPage), "loans page on a phone");
      await benPage.waitForTimeout(300);
      await shot(benPage, "loans-question-phone");

      // The page of the book shows the same question, with the same buttons.
      await todo.getByTestId("loan-open-book").click();
      await benPage.getByTestId("book-page").waitFor();
      const onBook = benPage.getByTestId("book-loans");
      equal(await onBook.getByTestId("loan-standing").innerText(), "Anna möchte dieses Buch ausleihen.", "the question on the page of the book");
      // A yes comes with the day the book is wanted back by, or with no fixed date.
      await onBook.getByTestId("loan-agree").click();
      const yes = benPage.getByTestId("loan-yes-dialog");
      await yes.waitFor();
      const asks = await yes.innerText();
      assert(asks.includes("«Momo» an Anna verleihen?") && asks.includes("Das Buch ist für Anna reserviert, bis du es übergibst. Bis wann möchtest du es zurück?"), `what the yes asks: ${asks}`);
      assert(asks.includes("Bis zu einem Datum") && asks.includes("Kein festes Datum"), "the two choices");
      assert(await benPage.getByTestId("due-pick").isChecked(), "a date is what is offered first");
      equal(await benPage.getByTestId("due-date").inputValue(), iso(today + 28), "the day offered: in four weeks");
      equal(await benPage.getByTestId("due-date").getAttribute("min"), iso(today), "the earliest day that can be picked");
      // A day that has passed is no day to ask a book back by.
      await benPage.getByTestId("due-date").fill(iso(today - 1));
      assert(await benPage.getByTestId("due-confirm").isDisabled(), "a day before today cannot be confirmed");
      deepAudit(await audit(benPage), "dialog for a yes");
      await shot(benPage, "loan-yes-dialog-phone");
      await benPage.getByTestId("due-date").fill(iso(today + 14));
      await benPage.getByTestId("due-confirm").click();
      await onBook.locator('[data-testid="loan"][data-state="agreed"]').waitFor();
      equal(await onBook.getByTestId("loan-standing").innerText(), "Reserviert für Anna.", "after the yes");
      equal(await onBook.getByTestId("loan-due").innerText(), `Zurück bis ${deStamp(today + 14)}`, "the day on the loan");
      equal((await onBook.locator(".loan-actions button").allInnerTexts()).join(" | "), "Ich habe es übergeben | Datum ändern | Zusage zurücknehmen", "what Ben can do now");
      const [agreed] = await loansOf(ben);
      equal([agreed.state, agreed.dueOn, agreed.byMe].join(" "), `agreed ${today + 14} true`, "the loan on the server after the yes");
      // Reserved is not lent: the book counts as lent only once it is handed over. Lending by hand still works as it did.
      assert(!("lentTo" in bookOf((await vaultOf(ben)).vault, "Momo")), "a reserved book is not marked as lent");
      equal(await benPage.getByTestId("mark-lent").count(), 1, "the way to mark it as lent by hand");
      // But nobody else can ask for it now: Ben's shelf is published again and says so
      // ("available" is left out when it is false, as every default is).
      await until(async () => (await rpc(anna.session.token, "shelfmark_sync", { p_known: {} })).libraries[0]?.payload.library.books[0].available !== true, "the reserved book is no longer offered on Ben's shelf");

      // Anna hears of the yes while the site is open, and finds the loan on Ben's shelf.
      await lookNow(page);
      await page.locator(".toast").filter({ hasText: "Ben said yes to “Momo”" }).waitFor();
      await page.goto(`${WEB}/friends`);
      await page.getByTestId("friend-card").getByTestId("open-friend").click();
      await page.getByTestId("cover").click();
      const reserved = page.getByTestId("my-loan").locator('[data-testid="loan"][data-state="agreed"]');
      await reserved.waitFor();
      equal(await reserved.getByTestId("loan-standing").innerText(), "Ben said yes. The book is reserved for you.", "the yes at Anna's");
      equal(await reserved.getByTestId("loan-due").innerText(), `Back by ${enStamp(today + 14)}`, "the day at Anna's");
      equal(await reserved.getByTestId("loan-hint").innerText(), "Arrange the handover between you. Ben confirms it first, then you.", "who confirms the handover first");
      // The lender says first that the book was handed over: until then there is nothing for Anna to confirm.
      equal((await reserved.locator(".loan-actions button").allInnerTexts()).join(" | "), "Take the question back", "what Anna can do while it is reserved");
      equal(await page.locator('[data-testid="nav-waiting"]').count(), 0, "nothing waits for Anna");
      deepAudit(await audit(page), "a friend's book with a loan of mine");
      await page.waitForTimeout(300);
      await shot(page, "loan-reserved");
      await page.keyboard.press("Escape");
    },
    () => page,
  );

  await test(
    "the book changes hands when both have said so, stands on the borrower's shelf while it is out, and is back when both have said so",
    async () => {
      const loanId = (await loansOf(ben))[0].id;
      const momo = bookOf((await vaultOf(ben)).vault, "Momo");
      const atBens = (state) => benPage.locator(`[data-testid="loan"][data-loan="${loanId}"][data-state="${state}"]`);
      const atAnnas = (state) => page.locator(`[data-testid="loan"][data-loan="${loanId}"][data-state="${state}"]`);
      const buttons = (loan) => loan.locator(".loan-actions button").allInnerTexts().then((all) => all.join(" | "));

      // Ben says that he handed it over. That alone does not make it lent.
      await benPage.goto(`${WEB}/friends/loans`);
      await atBens("agreed").getByTestId("loan-hand").click();
      await atBens("handed").waitFor();
      equal(await atBens("handed").getByTestId("loan-standing").innerText(), "Du hast gesagt, du hast es übergeben. Warte auf die Bestätigung von Anna.", "after Ben's word");
      equal(await buttons(atBens("handed")), "Doch noch nicht übergeben | Datum ändern | Zusage zurücknehmen", "what Ben can do now");
      assert(!("lentTo" in bookOf((await vaultOf(ben)).vault, "Momo")), "handed over by one side is not lent yet");

      // Now it is Anna's turn, and the site says so wherever she is.
      await page.goto(`${WEB}/friends`);
      await page.locator(".toast").filter({ hasText: "Ben says “Momo” was handed over to you" }).waitFor();
      const annaBadge = page.locator('[data-testid="nav-waiting"]');
      await annaBadge.waitFor();
      equal(await annaBadge.innerText(), "1", "what waits for Anna, on the navigation");
      equal(await page.getByTestId("loans-waiting").innerText(), "1 loan waits for you", "the same on the friends page");
      await page.getByTestId("open-loans").click();
      await page.getByTestId("loans-todo").locator(`[data-loan="${loanId}"]`).waitFor();
      equal(await atAnnas("handed").getByTestId("loan-line").innerText(), "“Momo” from Ben", "which book, and who");
      equal(await atAnnas("handed").getByTestId("loan-standing").innerText(), "Ben says the book was handed over to you. Do you have it?", "the question to Anna");
      equal(await buttons(atAnnas("handed")), "I have it | I did not get it", "what Anna can do now");
      deepAudit(await audit(page), "loans page");
      await page.waitForTimeout(300);
      await shot(page, "loans-waiting");
      // She does not have it yet, and says so. It is reserved again, and Ben hears of it.
      await atAnnas("handed").getByTestId("loan-not_received").click();
      await atAnnas("agreed").waitFor();
      await lookNow(benPage);
      await benPage.locator(".toast").filter({ hasText: "Anna hat «Momo» nicht bekommen" }).waitFor();
      await atBens("agreed").getByTestId("loan-hand").click();
      await atBens("handed").waitFor();
      await lookNow(page);
      // The second handover is news again. It stands there once, not on top of the first, which Anna answered.
      await atAnnas("handed").waitFor();
      await page.locator(".toast").filter({ hasText: "Ben says “Momo” was handed over to you" }).first().waitFor();
      equal(await page.locator(".toast").count(), 1, "notices about the handover at Anna's");
      await atAnnas("handed").getByTestId("loan-receive").click();
      await atAnnas("on_loan").waitFor();
      // And once she has said that she has the book, the page has nothing left to say about the handover.
      equal(await page.locator(".toast").count(), 0, "notices about a handover Anna has confirmed");

      // On loan. For Anna it is listed under what she borrowed.
      await page.getByTestId("loans-borrowed").locator(`[data-loan="${loanId}"]`).waitFor();
      equal(await page.getByTestId("loans-todo").count(), 0, "things waiting for Anna");
      equal(await atAnnas("on_loan").getByTestId("loan-standing").innerText(), `Borrowed from Ben since ${enDay(today)}.`, "on loan, at Anna's");
      equal(await atAnnas("on_loan").getByTestId("loan-due").innerText(), `Back by ${enStamp(today + 14)}`, "the day");
      equal(await atAnnas("on_loan").getByTestId("loan-hint").innerText(), "When you give the book back, say so here. Ben confirms it then.", "who confirms the return first");
      equal(await buttons(atAnnas("on_loan")), "I gave it back", "what Anna can do now");
      // The book stands on her own shelf as borrowed. Her wish for it is that copy: there is no second Momo.
      const withCopy = await untilVault(anna, (v) => bookOf(v, "Momo")?.ownership === "BORROWED", "Momo on Anna's shelf as borrowed");
      const copy = bookOf(withCopy, "Momo");
      equal(withCopy.books.filter((b) => b.title === "Momo").length, 1, "copies of Momo in Anna's library");
      equal(copy.id, annasMomo, "the wish became the borrowed copy");
      equal([copy.borrowedFrom, copy.loanId, copy.status].join(" "), `Ben ${loanId} WISHLIST`, "what the copy says");
      // Its page shows the loan with its steps, in the place of the free "borrowed from" field.
      await atAnnas("on_loan").getByTestId("loan-open-book").click();
      await page.getByTestId("book-page").waitFor();
      equal(page.url(), `${WEB}/book?id=${copy.id}`, "the page of the borrowed copy");
      const onCopy = page.getByTestId("book-loans");
      equal(await onCopy.getByTestId("loan-standing").innerText(), `Borrowed from Ben since ${enDay(today)}.`, "the loan on the page of the copy");
      equal(await onCopy.getByTestId("loan-give_back").innerText(), "I gave it back", "the step Anna can take there");
      equal(await page.getByTestId("borrowed-from").count(), 0, "free fields for whom it was borrowed from");
      equal(await page.getByTestId("own-BORROWED").getAttribute("aria-checked"), "true", "what the book says about whose it is");
      assert(await page.getByTestId("own-OWNED").isDisabled(), "while the loan runs, the loan says whose book it is");
      deepAudit(await audit(page), "page of a borrowed copy");
      await page.waitForTimeout(300);
      equal(await page.locator(".toast").count(), 0, "notices on the page of the copy, about steps Anna has taken herself");
      await shot(page, "loan-borrowed-copy");
      // The copy cannot be deleted while the loan runs: the next look at the server would bring it back. The page says so.
      await askToDelete(page);
      const tied = page.getByTestId("book-in-loan");
      await tied.waitFor();
      assert((await tied.innerText()).includes("This book is part of a loan. End the loan first, then the book can be removed."), "why the borrowed copy cannot be deleted");
      equal(await page.getByTestId("confirm").count(), 0, "ways to delete it all the same");
      equal(await tied.getByTestId("to-loans").getAttribute("href"), "/friends/loans", "where the loan can be ended");
      await page.keyboard.press("Escape");
      await tied.waitFor({ state: "detached" });
      assert(bookOf((await vaultOf(anna)).vault, "Momo"), "the copy is still in Anna's library");
      // And on the shelf it stands with the others.
      await page.goto(`${WEB}/?status=WISHLIST`);
      await page.getByTestId("shelf-WISHLIST").waitFor();

      // Ben hears that she has it. Now his copy is lent: to her, since today, by this loan.
      await lookNow(benPage);
      await benPage.locator(".toast").filter({ hasText: "Anna hat «Momo» jetzt" }).waitFor();
      const lent = bookOf(await untilVault(ben, (v) => bookOf(v, "Momo").lentTo === "Anna", "Momo lent to Anna in Ben's library"), "Momo");
      equal([lent.lentSince, lent.loanId].join(" "), `${today} ${loanId}`, "since when, and by which loan");
      await benPage.getByTestId("loans-lent").locator(`[data-loan="${loanId}"]`).waitFor();
      equal(await atBens("on_loan").getByTestId("loan-standing").innerText(), `Verliehen an Anna seit ${deDay(today)}.`, "on loan, at Ben's");
      equal(await buttons(atBens("on_loan")), "Ich habe es schon zurück | Datum ändern", "what Ben can do now");
      // On the page of his book the loan stands where lending by hand was.
      await benPage.goto(`${WEB}/book?id=${momo.id}`);
      await atBens("on_loan").waitFor();
      equal(await benPage.getByTestId("lent-to").count() + (await benPage.getByTestId("returned").count()) + (await benPage.getByTestId("mark-lent").count()), 0, "controls for lending by hand while the loan has the book");
      // Nor can the lender delete the book that is out: the loan would point at nothing.
      await askToDelete(benPage);
      await benPage.getByTestId("book-in-loan").waitFor();
      assert((await benPage.getByTestId("book-in-loan").innerText()).includes("Dieses Buch gehört zu einer Ausleihe. Schliesse zuerst die Ausleihe ab, dann kann das Buch entfernt werden."), "why the lent book cannot be deleted, in German");
      await benPage.getByTestId("book-in-loan").getByRole("button", { name: "OK" }).click();
      await benPage.getByTestId("book-in-loan").waitFor({ state: "detached" });
      assert(bookOf((await vaultOf(ben)).vault, "Momo"), "the book is still in Ben's library");
      await benPage.goto(`${WEB}/`);
      await cardUp(benPage);
      assert((await benPage.getByTestId("filter-lent").innerText()).includes("Verliehen"), "a word for what is lent out");
      await cardDown(benPage);

      // Ben changes the day: no fixed date after all. Anna is told.
      await benPage.goto(`${WEB}/book?id=${momo.id}`);
      await atBens("on_loan").getByTestId("loan-set_due").click();
      const change = benPage.getByTestId("loan-due-dialog");
      await change.waitFor();
      assert((await change.innerText()).includes("Bis wann möchtest du es zurück?"), "what the dialog asks");
      equal(await benPage.getByTestId("due-date").inputValue(), iso(today + 14), "the day that stands now");
      await benPage.getByTestId("due-open").check();
      equal(await benPage.getByTestId("due-date").count(), 0, "date fields for no fixed date");
      await benPage.getByTestId("due-confirm").click();
      await benPage.locator('[data-testid="loan-due"]').filter({ hasText: "Kein festes Datum" }).waitFor();
      equal((await loansOf(ben))[0].dueOn, null, "the day on the server");
      await lookNow(page);
      await page.locator(".toast").filter({ hasText: "Ben changed the date for “Momo”" }).waitFor();

      // Time passes and the day comes. (The page offers no day in the past, so the server is told directly.)
      await act(ben, loanId, "set_due", { p_due: today });
      // On the day itself the book is due, and not late yet.
      await lookUntilShown(benPage, benPage.locator('[data-testid="loan-due"][data-late="false"]').filter({ hasText: "Heute fällig" }), "due today, at Ben's");
      const dueAtBens = benPage.locator('[data-testid="loan-due"][data-late="true"]');
      await act(ben, loanId, "set_due", { p_due: today - 2 });
      await lookUntilShown(benPage, dueAtBens.filter({ hasText: `War am ${deStamp(today - 2)} fällig` }), "late, at Ben's");
      const warning = (locator) => locator.evaluate((line) => {
        const probe = document.createElement("span");
        probe.style.color = "var(--ink-red)";
        line.parentElement.appendChild(probe);
        const same = getComputedStyle(line).color === getComputedStyle(probe).color;
        probe.remove();
        return same;
      });
      assert(await warning(dueAtBens), "what is due is written in red, at the lender's");
      await benPage.waitForTimeout(300);
      await shot(benPage, "loan-overdue-phone");
      // Both sides see it, on the page of the loans and on the book.
      await page.goto(`${WEB}/friends/loans`);
      const dueAtAnnas = page.locator('[data-testid="loan-due"][data-late="true"]');
      await dueAtAnnas.waitFor();
      equal(await dueAtAnnas.innerText(), `Was due back on ${enStamp(today - 2)}`, "the overdue loan at the borrower's");
      assert(await warning(dueAtAnnas), "in red there as well");
      await page.waitForTimeout(300);
      await shot(page, "loan-overdue");
      await page.goto(`${WEB}/book?id=${copy.id}`);
      await dueAtAnnas.waitFor();

      // Anna gives it back and says so. That alone does not end the loan.
      await atAnnas("on_loan").getByTestId("loan-give_back").click();
      await atAnnas("given_back").waitFor();
      equal(await atAnnas("given_back").getByTestId("loan-standing").innerText(), "You said you gave it back. Waiting for Ben to confirm.", "after Anna's word");
      equal(await buttons(atAnnas("given_back")), "Not given back yet", "what Anna can do now");
      equal(bookOf((await vaultOf(ben)).vault, "Momo").lentTo, "Anna", "still lent until Ben has it back");
      // Ben finds it waiting, and has not got it.
      await benPage.goto(`${WEB}/friends/loans`);
      await benPage.locator(".toast").filter({ hasText: "Anna sagt, «Momo» sei zurückgegeben" }).waitFor();
      await benPage.getByTestId("loans-todo").locator(`[data-loan="${loanId}"]`).waitFor();
      equal(await benPage.locator('[data-testid="nav-waiting"]').innerText(), "1", "what waits for Ben");
      equal(await atBens("given_back").getByTestId("loan-standing").innerText(), "Anna sagt, das Buch sei zurückgegeben. Hast du es?", "the question to Ben");
      equal(await buttons(atBens("given_back")), "Ich habe es zurück | Ich habe es nicht zurückbekommen | Datum ändern", "what Ben can do now");
      await atBens("given_back").getByTestId("loan-not_returned").click();
      await atBens("on_loan").waitFor();
      await lookNow(page);
      await page.locator(".toast").filter({ hasText: "Ben did not get “Momo” back" }).waitFor();
      await atAnnas("on_loan").getByTestId("loan-give_back").click();
      await atAnnas("given_back").waitFor();
      await lookNow(benPage);
      await atBens("given_back").getByTestId("loan-take_back").click();
      await atBens("returned").waitFor();

      // Back. Ben's copy is at home again, and can be asked for again.
      await benPage.getByTestId("loans-past").locator(`[data-loan="${loanId}"]`).waitFor();
      equal(await atBens("returned").getByTestId("loan-standing").innerText(), `Zurück von Anna seit ${deDay(today)}.`, "the loan at its end, at Ben's");
      equal(await buttons(atBens("returned")), "Weglegen", "what is left to do with it");
      equal(await atBens("returned").getByTestId("loan-due").count(), 0, "days on a loan that is over");
      const home = bookOf(await untilVault(ben, (v) => !("lentTo" in bookOf(v, "Momo")), "Momo at home in Ben's library"), "Momo");
      assert(!("loanId" in home) && !("lentSince" in home), "nothing of the loan is left on Ben's copy");
      await until(async () => (await rpc(anna.session.token, "shelfmark_sync", { p_known: {} })).libraries[0]?.payload.library.books[0].available === true, "the book is offered on Ben's shelf again");
      // Anna's copy stays with her as read and not hers, with what she noted in it.
      await lookNow(page);
      await page.locator(".toast").filter({ hasText: "Ben has “Momo” back" }).waitFor();
      const kept = bookOf(await untilVault(anna, (v) => bookOf(v, "Momo").ownership === "NOT_OWNED", "Anna's copy says: not mine"), "Momo");
      equal([kept.borrowedFrom, kept.loanId, kept.status].join(" "), `Ben ${loanId} WISHLIST`, "what the copy keeps");
      await atAnnas("returned").waitFor();
      equal(await atAnnas("returned").getByTestId("loan-standing").innerText(), `Given back to Ben on ${enDay(today)}.`, "the loan at its end, at Anna's");
      equal(await page.getByTestId("own-NOT_OWNED").getAttribute("aria-checked"), "true", "whose the copy is now");
      assert(await page.getByTestId("own-OWNED").isEnabled(), "after the return it is hers to say whose it is");
      // A loan that is over can be put away, by each side for itself.
      await atAnnas("returned").getByTestId("loan-hide").click();
      await page.getByTestId("book-loans").waitFor({ state: "detached" });
      equal((await loansOf(anna)).length, 0, "loans Anna still sees");
      equal((await loansOf(ben)).length, 1, "loans Ben still sees");
      // The loan is put away, so the copy is a book borrowed by hand like any other. Saying by
      // hand that it is hers now (she bought it) ends what the book says about the loan.
      assert(bookOf((await vaultOf(anna)).vault, "Momo").loanId, "the copy still names the loan it came in by");
      await page.getByTestId("own-OWNED").click();
      const hers = bookOf(await untilVault(anna, (v) => bookOf(v, "Momo").ownership === undefined, "Momo is Anna's own now"), "Momo");
      assert(!("loanId" in hers), "a loan ended by hand is forgotten by the book");
      // She does not keep it after all. Deleted now, it stays deleted: the loan is over.
      await askToDelete(page);
      await page.getByTestId("confirm").click();
      await untilVault(anna, (v) => !bookOf(v, "Momo"), "the copy taken off Anna's shelf");
      await lookNow(page);
      await page.waitForTimeout(600);
      assert(!bookOf((await vaultOf(anna)).vault, "Momo"), "a deleted copy does not come back after the return");

      // Ben stops sharing ratings: the review disappears from what Anna sees.
      await benPage.goto(`${WEB}/friends`);
      await benPage.getByTestId("share-ratings").click();
      await untilVault(ben, (v) => v.prefs.shareRatings === false, "ratings no longer shared");
      await until(async () => {
        const news = await rpc(anna.session.token, "shelfmark_sync", { p_known: {} });
        return news.libraries[0]?.payload.library.includesRatings === false;
      }, "the published library without ratings");
      await page.goto(`${WEB}/friends`);
      await onCard(page, "sync-now");
      await page.getByTestId("friend-card").getByTestId("open-friend").click();
      await page.getByTestId("cover").click();
      await page.getByTestId("friend-book").waitFor();
      equal(await page.getByTestId("friend-opinion").count(), 0, "the friend's opinion once they stopped sharing it");
      // After a loan that is over, the book can be asked for again.
      equal(await page.getByTestId("ask-to-borrow").count(), 1, "the way to ask again");
      await page.keyboard.press("Escape");
    },
    () => page,
  );

  await test(
    "a question taken back, a no with its reason, a yes taken back, and somebody who is told that the book went to another",
    async () => {
      const momo = bookOf((await vaultOf(ben)).vault, "Momo");
      const openMomo = async () => {
        await page.goto(`${WEB}/friends`);
        await page.getByTestId("friend-card").filter({ hasText: "Ben" }).getByTestId("open-friend").click();
        await page.getByTestId("cover").click();
        await page.getByTestId("friend-book").waitFor();
      };
      const buttons = (loan) => loan.locator(".loan-actions button").allInnerTexts().then((all) => all.join(" | "));

      // Anna asks again, and thinks better of it.
      await openMomo();
      await page.getByTestId("ask-to-borrow").click();
      const mine = page.getByTestId("my-loan");
      await mine.locator('[data-state="asked"]').waitFor();
      equal(await mine.getByTestId("loan-note").count(), 0, "notes when none was written");
      await mine.getByTestId("loan-withdraw").click();
      const last = page.getByTestId("last-loan");
      await last.locator('[data-state="withdrawn"]').waitFor();
      equal(await last.getByTestId("loan-standing").innerText(), "You took the question back.", "after taking the question back");
      equal(await buttons(last), "Put away", "what is left to do with it");
      // Asking again is possible right below.
      equal(await page.getByTestId("ask-to-borrow").count(), 1, "the way to ask again");
      await benPage.goto(`${WEB}/friends/loans`);
      const withdrawnAtBens = benPage.getByTestId("loans-past").locator('[data-state="withdrawn"]');
      await withdrawnAtBens.waitFor();
      equal(await withdrawnAtBens.getByTestId("loan-standing").innerText(), "Anna hat die Anfrage zurückgezogen.", "the question taken back, at Ben's");
      equal(await benPage.locator('[data-testid="nav-waiting"]').count(), 0, "nothing waits for Ben");
      await last.getByTestId("loan-hide").click();
      await last.waitFor({ state: "detached" });

      // She asks once more, and Ben says no, with a reason.
      await page.getByTestId("ask-to-borrow").click();
      await mine.locator('[data-state="asked"]').waitFor();
      await lookNow(benPage);
      await benPage.locator(".toast").filter({ hasText: "Anna möchte «Momo» ausleihen" }).waitFor();
      const question = benPage.getByTestId("loans-todo").locator('[data-testid="loan"]');
      await question.getByTestId("loan-decline").click();
      const no = benPage.getByTestId("loan-no-dialog");
      await no.waitFor();
      assert((await no.innerText()).includes("Anna absagen?"), "what the no asks");
      equal((await no.locator("label").innerText()).toLowerCase(), "grund (optional)", "the reason may be left out");
      await benPage.getByTestId("reason-field").fill("Das lese ich gerade selbst");
      await benPage.getByTestId("reason-confirm").click();
      const declinedAtBens = benPage.getByTestId("loans-past").locator('[data-state="declined"]');
      await declinedAtBens.waitFor();
      equal(await declinedAtBens.getByTestId("loan-standing").innerText(), "Du hast Anna abgesagt.", "the no, at Ben's");
      equal(await declinedAtBens.getByTestId("loan-reason").innerText(), "Grund: Das lese ich gerade selbst", "the reason, at Ben's");
      await lookNow(page);
      await page.locator(".toast").filter({ hasText: "Ben said no to “Momo”" }).waitFor();
      await last.locator('[data-state="declined"]').waitFor();
      equal(await last.getByTestId("loan-standing").innerText(), "Ben said no.", "the no, at Anna's");
      equal(await last.getByTestId("loan-reason").innerText(), "Reason: Das lese ich gerade selbst", "the reason, at Anna's");
      await page.waitForTimeout(300);
      await shot(page, "loan-declined");
      await last.getByTestId("loan-hide").click();
      await last.waitFor({ state: "detached" });

      // Carl is a friend of Ben's too. He talks to the server directly, as another device would.
      const response = await fetch(`${SERVER}/auth/v1/signup`, { method: "POST", headers: { apikey: KEY, "Content-Type": "application/json" }, body: JSON.stringify({ email: carl.email, password: carl.password }) });
      const session = await response.json();
      carl.session = { token: session.access_token, id: session.user.id };
      await rpc(carl.session.token, "shelfmark_hello", { p_name: "Carl" });
      await rpc(carl.session.token, "shelfmark_add_friend", { p_code: benCode });
      const ask = (who) => rpc(who.session.token, "shelfmark_loan_ask", { p_friend: ben.session.id, p_book: momo.id, p_info: { title: "Momo", authors: "Michael Ende" } });

      // While Anna still looks at the book as free, Carl asks and Ben says yes. Her question comes too late, and she is told why.
      const carls = await ask(carl);
      await act(ben, carls.id, "agree", { p_due: null });
      await page.getByTestId("ask-to-borrow").click();
      equal(await page.getByTestId("ask-problem").innerText(), "This book is reserved for somebody else or on loan.", "asking for a book that somebody else has reserved");
      equal(await page.getByTestId("my-loan").count(), 0, "loans made by a question that was refused");
      equal((await loansOf(anna)).length, 0, "loans of Anna's on the server");

      // Ben takes the yes back. The page asks first, and a reason can be given.
      await benPage.goto(`${WEB}/friends/loans`);
      const reservedForCarl = benPage.getByTestId("loans-open").locator(`[data-loan="${carls.id}"]`);
      await reservedForCarl.waitFor();
      equal(await reservedForCarl.getByTestId("loan-standing").innerText(), "Reserviert für Carl.", "the book reserved for Carl");
      equal(await reservedForCarl.getByTestId("loan-due").innerText(), "Kein festes Datum", "a yes without a day");
      await reservedForCarl.getByTestId("loan-cancel").click();
      const sure = benPage.getByTestId("loan-cancel-dialog");
      await sure.waitFor();
      assert((await sure.innerText()).includes("Zusage zurücknehmen?"), "the question before the yes is taken back");
      equal((await loansOf(carl))[0].state, "agreed", "nothing happens before Ben confirms");
      await benPage.getByTestId("reason-field").fill("Ich brauche es doch selbst");
      await benPage.getByTestId("reason-confirm").click();
      const cancelled = benPage.getByTestId("loans-past").locator(`[data-loan="${carls.id}"][data-state="cancelled"]`);
      await cancelled.waitFor();
      equal(await cancelled.getByTestId("loan-standing").innerText(), "Du hast die Zusage zurückgenommen.", "the yes taken back, at Ben's");
      const [told] = await loansOf(carl);
      equal([told.state, told.reason, told.byMe].join(" | "), "cancelled | Ich brauche es doch selbst | false", "what Carl is told");

      // Two people ask for the same book. Whoever does not get it is told that it went to somebody else. There is no waiting list.
      await until(async () => (await rpc(anna.session.token, "shelfmark_sync", { p_known: {} })).libraries[0]?.payload.library.books[0].available === true, "the book is offered on Ben's shelf again");
      await openMomo();
      await page.getByTestId("ask-to-borrow").click();
      await mine.locator('[data-state="asked"]').waitFor();
      const annas = (await loansOf(anna))[0];
      const second = await ask(carl);
      await benPage.goto(`${WEB}/friends`);
      const badge = benPage.locator('[data-testid="nav-waiting"]');
      await badge.filter({ hasText: "2" }).waitFor();
      equal(await benPage.getByTestId("loans-waiting").innerText(), "2 Ausleihen warten auf dich", "two questions wait for Ben");
      await benPage.getByTestId("open-loans").click();
      await benPage.getByTestId("loans-todo").getByTestId("loan-card").first().waitFor();
      equal(await benPage.getByTestId("loans-todo").getByTestId("loan-card").count(), 2, "questions for the same book");
      // The page of the book shows both of them.
      equal((await benPage.getByTestId("loans-todo").getByTestId("loan-line").allInnerTexts()).sort().join(" | "), "«Momo» für Anna | «Momo» für Carl", "who asked");
      await benPage.getByTestId("loans-todo").locator(`[data-loan="${second.id}"]`).getByTestId("loan-agree").click();
      await benPage.getByTestId("due-open").check();
      await benPage.getByTestId("due-confirm").click();
      await benPage.getByTestId("loans-open").locator(`[data-loan="${second.id}"][data-state="agreed"]`).waitFor();
      const passedOver = benPage.getByTestId("loans-past").locator(`[data-loan="${annas.id}"][data-state="declined"]`);
      await passedOver.waitFor();
      equal(await passedOver.getByTestId("loan-standing").innerText(), "Es ging an jemand anderen, und Anna weiss Bescheid.", "what Ben reads about the question that lost out");
      equal(await benPage.locator('[data-testid="nav-waiting"]').count(), 0, "nothing waits for Ben any more");
      await lookNow(page);
      await page.locator(".toast").filter({ hasText: "“Momo” went to somebody else" }).waitFor();
      await last.locator('[data-state="declined"]').waitFor();
      equal(await last.getByTestId("loan-standing").innerText(), "Somebody else got it. Ask again later.", "what Anna is told");
      equal(await last.getByTestId("loan-reason").count(), 0, "reasons quoted for a book that went to somebody else");
      const [taken] = await loansOf(anna);
      equal([taken.state, taken.reason].join(" "), "declined taken", "the loan on the server");
      // Ben's shelf says that the book cannot be had now, once it is published again.
      await until(async () => (await rpc(anna.session.token, "shelfmark_sync", { p_known: {} })).libraries[0]?.payload.library.books[0].available !== true, "the reserved book is not offered on Ben's shelf");
      await openMomo();
      equal(await page.getByTestId("not-available").innerText(), "This book cannot be borrowed at the moment.", "the book while somebody else has it reserved");
      equal(await page.getByTestId("ask-to-borrow").count(), 0, "ways to ask for it now");
      await page.waitForTimeout(300);
      await shot(page, "loan-taken");
      await last.getByTestId("loan-hide").click();
      await page.keyboard.press("Escape");

      // A step that is no longer possible: Carl took his question back while Ben's page still shows the yes.
      await act(carl, second.id, "withdraw");
      await benPage.getByTestId("loans-open").locator(`[data-loan="${second.id}"]`).getByTestId("loan-hand").click();
      await benPage.locator(".toast").filter({ hasText: "Das geht nicht mehr, die Ausleihe ist inzwischen weiter. So steht sie jetzt." }).waitFor();
      const gone = benPage.getByTestId("loans-past").locator(`[data-loan="${second.id}"][data-state="withdrawn"]`);
      await gone.waitFor();
      equal(await gone.getByTestId("loan-standing").innerText(), "Carl hat die Anfrage zurückgezogen.", "where the loan really stands");
      assert(!("lentTo" in bookOf((await vaultOf(ben)).vault, "Momo")), "a step that was refused changes no book");

      // A server from before the loans has no such function. The page says so in words.
      await page.route("**/rest/v1/rpc/shelfmark_loan_ask", (route) => route.fulfill({ status: 404, contentType: "application/json", body: JSON.stringify({ code: "PGRST202", message: "Could not find the function public.shelfmark_loan_ask in the schema cache" }) }));
      await until(async () => (await rpc(anna.session.token, "shelfmark_sync", { p_known: {} })).libraries[0]?.payload.library.books[0].available === true, "the book is offered on Ben's shelf again");
      await openMomo();
      await page.getByTestId("ask-to-borrow").click();
      equal(await page.getByTestId("ask-problem").innerText(), "The server is not ready for this version of the app yet.", "asking on a server without loans");
      await page.unroute("**/rest/v1/rpc/shelfmark_loan_ask");
      await page.keyboard.press("Escape");
      // And an app from before the loans is told by the server that it is too old.
      const old = await fetch(`${SERVER}/rest/v1/rpc/shelfmark_send`, { method: "POST", headers: { apikey: KEY, Authorization: `Bearer ${carl.session.token}`, "Content-Type": "application/json" }, body: JSON.stringify({ p_to: ben.session.id, p_payload: { app: "shelfmark", v: 1, type: "lend_request" } }) });
      equal(`${old.status} ${(await old.json()).message}`, "400 shelfmark:outdated", "what an old version is told when it sends a borrow request");
    },
    () => page,
  );

  await test(
    "a lender who has the book back before the borrower said so closes the loan, the old address leads to the loans, and an old file is told what it is",
    async () => {
      const momo = bookOf((await vaultOf(ben)).vault, "Momo");
      // Carl borrows Momo, and both confirm the handover. He then forgets all about it.
      const loan = await rpc(carl.session.token, "shelfmark_loan_ask", { p_friend: ben.session.id, p_book: momo.id, p_info: { title: "Momo", authors: "Michael Ende" }, p_note: "Bitte!" });
      await act(ben, loan.id, "agree", { p_due: today + 7 });
      await act(ben, loan.id, "hand");
      await act(carl, loan.id, "receive");
      // Whoever still has the address of the borrow requests is taken to the loans.
      await benPage.goto(`${WEB}/friends/requests`);
      await benPage.getByTestId("loans-page").waitFor();
      equal(benPage.url(), `${WEB}/friends/loans`, "where the old address leads");
      const out = benPage.getByTestId("loans-lent").locator(`[data-loan="${loan.id}"]`);
      await out.waitFor();
      equal(await out.getByTestId("loan-standing").innerText(), `Verliehen an Carl seit ${deDay(today)}.`, "the loan to Carl");
      equal(bookOf(await untilVault(ben, (v) => bookOf(v, "Momo").lentTo === "Carl", "Momo lent to Carl in Ben's library"), "Momo").loanId, loan.id, "the loan the book carries");
      // The book is back on Ben's shelf. Carl never said so. Ben closes the loan himself, after being asked.
      await out.getByTestId("loan-close").click();
      const sure = benPage.getByTestId("loan-close-dialog");
      await sure.waitFor();
      assert((await sure.innerText()).includes("Carl hat noch nicht gesagt, dass das Buch zurückgegeben wurde. Die Ausleihe trotzdem abschliessen?"), "the question before the loan is closed");
      equal((await loansOf(carl)).find((l) => l.id === loan.id).state, "on_loan", "nothing happens before Ben confirms");
      await sure.getByTestId("confirm").click();
      await benPage.getByTestId("loans-past").locator(`[data-loan="${loan.id}"][data-state="returned"]`).waitFor();
      await untilVault(ben, (v) => !("lentTo" in bookOf(v, "Momo")) && !("loanId" in bookOf(v, "Momo")), "Momo at home again");
      const closed = (await loansOf(carl)).find((l) => l.id === loan.id);
      equal([closed.state, String(closed.givenBackAt), closed.byMe].join(" "), "returned null false", "what Carl reads: back, without his word");
      // Ben puts away what is over. A loan both have put away is gone from the server with the next daily check.
      for (const id of (await loansOf(ben)).map((l) => l.id)) await act(ben, id, "hide");
      for (const id of (await loansOf(carl)).map((l) => l.id)) await act(carl, id, "hide");
      await rpc(ben.session.token, "shelfmark_ping");
      await benPage.getByTestId("sync-now").click();
      await benPage.getByText("Noch keine Ausleihen. Öffne das Regal von jemandem und frag nach einem Buch.").waitFor();
      equal(await benPage.getByTestId("loan-card").count(), 0, "loans left on Ben's page");

      // A file with a borrow request, as the app used to send them, cannot be opened any more. The page says where it comes from.
      await page.goto(`${WEB}/settings`);
      await page.getByTestId("backup-file").setInputFiles(`${FIXTURES}old/lend-request.json`);
      equal(await page.getByTestId("backup-problem").innerText(), "This file comes from an older version of Shelfmark. Borrowing now works between accounts, without files.", "a file with a borrow request");
      await page.getByTestId("import-file").setInputFiles(`${FIXTURES}old/lend-answer.json`);
      equal(await page.getByTestId("import-problem").innerText(), "This file comes from an older version of Shelfmark. Borrowing now works between accounts, without files.", "a file with the answer to one");
    },
    () => page,
  );

  await test(
    "what a friend publishes under another name is ignored, and a book lent to a friend stays lent when the friendship ends",
    async () => {
      // Carl becomes Anna's friend as well, and then misbehaves.
      const annaCode = (await rpc(anna.session.token, "shelfmark_hello")).code;
      await rpc(carl.session.token, "shelfmark_add_friend", { p_code: annaCode });
      // A library that claims to be Ben's.
      await rpc(carl.session.token, "shelfmark_publish", {
        p_library: { app: "shelfmark", v: 1, type: "library", library: { ownerId: ben.session.id, ownerName: "Ben", createdAt: 1, includesStatus: true, includesRatings: true, books: [{ id: 1, title: "Forged" }] } },
      });
      // An honest question does arrive: he would like to borrow Dracula.
      const dracula = bookOf((await vaultOf(anna)).vault, "Dracula");
      const loan = await rpc(carl.session.token, "shelfmark_loan_ask", { p_friend: anna.session.id, p_book: dracula.id, p_info: { title: "Dracula", authors: "Bram Stoker", pageCount: 418, format: "PAPERBACK", rating: 5 }, p_note: "For Halloween" });
      await page.goto(`${WEB}/friends`);
      await page.locator(".toast").filter({ hasText: "Carl would like to borrow “Dracula”" }).waitFor();
      const carlCard = page.getByTestId("friend-card").filter({ hasText: "Carl" });
      await carlCard.waitFor();
      assert((await carlCard.innerText()).includes("has not shared a library yet"), "a library under a false name counts for nobody");
      // The Friends item of the navigation and the friends page say that something waits.
      const badge = page.locator('[data-testid="nav-waiting"]');
      await badge.waitFor();
      equal(await badge.innerText(), "1", "what waits for Anna");
      equal(await page.getByTestId("loans-waiting").innerText(), "1 loan waits for you", "the waiting question is announced");

      // The page of her book has the question, and everything that follows from it.
      await page.goto(`${WEB}/book?id=${dracula.id}`);
      const onBook = page.getByTestId("book-loans");
      const at = (state) => onBook.locator(`[data-testid="loan"][data-loan="${loan.id}"][data-state="${state}"]`);
      await at("asked").waitFor();
      equal(await at("asked").getByTestId("loan-standing").innerText(), "Carl would like to borrow this book.", "the question on the page of the book");
      equal(await at("asked").getByTestId("loan-note").innerText(), "“For Halloween”", "the note");
      await at("asked").getByTestId("loan-agree").click();
      const yes = page.getByTestId("loan-yes-dialog");
      await yes.waitFor();
      const asks = await yes.innerText();
      assert(asks.includes("Lend “Dracula” to Carl?") && asks.includes("The book is reserved for Carl until you hand it over. When would you like it back?"), `what the yes asks: ${asks}`);
      deepAudit(await audit(page), "dialog for a yes");
      await page.waitForTimeout(300);
      await shot(page, "loan-yes-dialog");
      await page.getByTestId("due-open").check();
      await page.getByTestId("due-confirm").click();
      await at("agreed").waitFor();
      equal(await at("agreed").getByTestId("loan-standing").innerText(), "Reserved for Carl.", "after the yes");
      equal(await at("agreed").getByTestId("loan-due").innerText(), "No fixed date", "a yes without a day");
      equal(await badge.count(), 0, "nothing waits for Anna any more");
      await at("agreed").getByTestId("loan-hand").click();
      await at("handed").waitFor();
      equal(await at("handed").getByTestId("loan-standing").innerText(), "You said you handed it over. Waiting for Carl to confirm.", "after Anna's word");
      // Not handed over after all: she takes that back, and hands it over the next day.
      await at("handed").getByTestId("loan-undo_hand").click();
      await at("agreed").getByTestId("loan-hand").click();
      await at("handed").waitFor();
      assert(!("lentTo" in bookOf((await vaultOf(anna)).vault, "Dracula")), "not lent before Carl has confirmed");
      equal(await page.getByTestId("mark-lent").count(), 1, "lending by hand, while no loan has the book");
      await act(carl, loan.id, "receive");
      await lookNow(page);
      await page.locator(".toast").filter({ hasText: "Carl has “Dracula” now" }).waitFor();
      await at("on_loan").waitFor();
      equal(await at("on_loan").getByTestId("loan-standing").innerText(), `Lent to Carl since ${enDay(today)}.`, "on loan");
      equal(await page.getByTestId("mark-lent").count() + (await page.getByTestId("returned").count()), 0, "controls for lending by hand while the loan has the book");
      const lent = bookOf(await untilVault(anna, (v) => bookOf(v, "Dracula").lentTo === "Carl", "Dracula lent to Carl in Anna's library"), "Dracula");
      equal([lent.lentSince, lent.loanId].join(" "), `${today} ${loan.id}`, "since when, and by which loan");
      // What Carl's device makes of it, by the rule both clients share: a copy with an id made from the loan's id.
      equal((await loansOf(carl)).find((l) => l.id === loan.id).book.title, "Dracula", "the book as the loan names it");
      deepAudit(await audit(page), "page of a book that is out on a loan");
      await page.waitForTimeout(300);
      await shot(page, "loan-lent-book");

      // Friends can be removed again. A book that is out stays a loan: it is still in somebody else's hands.
      await page.goto(`${WEB}/friends`);
      await fromFriendMenu(page.getByTestId("friend-card").filter({ hasText: "Carl" }), "friendRemove");
      assert((await page.locator("dialog[open]").innerText()).includes("A book that is reserved or on loan stays a loan."), "what removing a friend does to loans");
      await page.getByTestId("confirm").click();
      await page.getByTestId("friend-card").filter({ hasText: "Carl" }).waitFor({ state: "detached" });
      equal((await rpc(anna.session.token, "shelfmark_sync", { p_known: {} })).friends.length, 1, "friends left");
      await page.getByTestId("open-loans").click();
      await page.getByTestId("loans-lent").locator(`[data-loan="${loan.id}"][data-state="on_loan"]`).waitFor();
      equal(bookOf((await vaultOf(anna)).vault, "Dracula").lentTo, "Carl", "the book is still lent");
    },
    page,
  );

  await test(
    "a friend without a name, a loan that vanishes with its account, and a friendship that ends with questions open",
    async () => {
      const nora = account("Nora");
      const context = await newContext();
      const np = await context.newPage();
      // Looks at the server until the page shows the news. One look may join a look that was on its way before the news.
      const lookUntil = (seen, what) =>
        until(async () => {
          await lookNow(np);
          return seen();
        }, what);
      await signUp(np, nora);
      await np.getByTestId("empty-library").waitFor();
      await addByHand(np, { title: "Heidi", authors: "Johanna Spyri" });
      await addByHand(np, { title: "Krabat", authors: "Otfried Preussler" });
      nora.session = await signIn(nora.email, nora.password);
      await until(async () => (await rpc(nora.session.token, "shelfmark_hello")).name === "Nora", "the name Nora gave herself reaches her profile");
      const noraCode = (await rpc(nora.session.token, "shelfmark_hello")).code;
      const heidi = bookOf((await vaultOf(nora)).vault, "Heidi");
      const krabat = bookOf((await vaultOf(nora)).vault, "Krabat");

      // Pia never gave herself a name. She borrows Heidi.
      const pia = account("Pia");
      await signUpByApi(pia, "");
      equal((await rpc(pia.session.token, "shelfmark_hello")).name, "", "the name of somebody who never gave one");
      await rpc(pia.session.token, "shelfmark_add_friend", { p_code: noraCode });
      const loan = await rpc(pia.session.token, "shelfmark_loan_ask", { p_friend: nora.session.id, p_book: heidi.id, p_info: { title: "Heidi", authors: "Johanna Spyri" } });
      equal(loan.peerName, "Nora", "the lender's name, for Pia");
      await act(nora, loan.id, "agree", { p_due: null });
      await act(nora, loan.id, "hand");
      await act(pia, loan.id, "receive");
      await np.goto(`${WEB}/book?id=${heidi.id}`);
      const onBook = np.getByTestId("book-loans").locator('[data-testid="loan"][data-state="on_loan"]');
      await onBook.waitFor();
      // The page speaks of somebody. The book carries a question mark: an empty name would mean that it is at home.
      equal(await onBook.getByTestId("loan-standing").innerText(), `Lent to Someone since ${enDay(today)}.`, "a loan to a friend without a name");
      const lent = bookOf(await untilVault(nora, (v) => bookOf(v, "Heidi").loanId === loan.id, "Heidi lent by the loan"), "Heidi");
      equal(lent.lentTo, "?", "the name the book carries for a friend who has none");
      equal(lent.lentSince, today, "the day the book carries");

      // The book cannot be deleted while it is out.
      await askToDelete(np);
      await np.getByTestId("book-in-loan").waitFor();
      assert((await np.getByTestId("book-in-loan").innerText()).includes("This book is part of a loan. End the loan first, then the book can be removed."), "why the book cannot be deleted");
      deepAudit(await audit(np), "the notice for a book that is part of a loan");
      await np.waitForTimeout(300);
      await shot(np, "book-in-loan");
      await np.getByTestId("book-in-loan").getByRole("button", { name: "OK" }).click();
      await np.getByTestId("book-in-loan").waitFor({ state: "detached" });

      // Pia deletes her account. The loan is gone with it: nothing on the server tells of it any more.
      await rpc(pia.session.token, "shelfmark_delete_account");
      equal((await loansOf(nora)).length, 0, "loans Nora still reads");
      await lookUntil(async () => (await np.getByTestId("book-loans").count()) === 0, "the loan leaves the page of the book");
      // The book is lent by hand again, as to somebody without Shelfmark, with the controls for that.
      equal(await np.getByTestId("lent-to").innerText(), `Lent to ? since ${enDay(today)}`, "what the book says once its loan is gone");
      equal(bookOf((await vaultOf(nora)).vault, "Heidi").loanId, loan.id, "the book still names the loan that is gone");
      // "Got it back", said by hand, ends it and empties the loan the book carried.
      await np.getByTestId("returned").click();
      const home = bookOf(await untilVault(nora, (v) => !("lentTo" in bookOf(v, "Heidi")), "Heidi at home again"), "Heidi");
      assert(!("loanId" in home) && !("lentSince" in home), "nothing of the loan is left on the book");
      await np.getByTestId("mark-lent").waitFor();
      // Now it can be deleted like any book.
      await askToDelete(np);
      await np.getByTestId("confirm").click();
      await untilVault(nora, (v) => !bookOf(v, "Heidi"), "Heidi deleted");

      // Otto is a friend with a name. He asks Nora for Krabat, and Nora asks him for a book of his.
      const otto = account("Otto");
      await signUpByApi(otto);
      await rpc(otto.session.token, "shelfmark_add_friend", { p_code: noraCode });
      const his = await rpc(otto.session.token, "shelfmark_loan_ask", { p_friend: nora.session.id, p_book: krabat.id, p_info: { title: "Krabat" } });
      const hers = await rpc(nora.session.token, "shelfmark_loan_ask", { p_friend: otto.session.id, p_book: 5, p_info: { title: "Jim Knopf" } });
      // A book somebody asked for cannot be deleted either: the question would point at nothing.
      await np.goto(`${WEB}/book?id=${krabat.id}`);
      await np.getByTestId("book-loans").locator('[data-state="asked"]').waitFor();
      await askToDelete(np);
      await np.getByTestId("book-in-loan").waitFor();
      equal(await np.getByTestId("confirm").count(), 0, "ways to delete a book somebody asked for");
      await np.keyboard.press("Escape");
      await np.getByTestId("book-in-loan").waitFor({ state: "detached" });

      // Nora ends the friendship. Her own question is taken back, Otto's is answered with a no.
      await np.goto(`${WEB}/friends`);
      const card = np.getByTestId("friend-card").filter({ hasText: "Otto" });
      await card.waitFor();
      await fromFriendMenu(card, "friendRemove");
      assert((await np.locator("dialog[open]").innerText()).includes("Questions nobody answered yet end with it."), "what ending a friendship does to open questions");
      await np.getByTestId("confirm").click();
      await card.waitFor({ state: "detached" });
      const ottos = await loansOf(otto);
      const asOttoReads = (id) => {
        const found = ottos.find((l) => l.id === id);
        return `${found?.state} ${found?.byMe}`;
      };
      equal(asOttoReads(his.id), "declined false", "Otto's question, as Otto reads it");
      equal(asOttoReads(hers.id), "withdrawn false", "Nora's question, as Otto reads it");
      await np.getByTestId("open-loans").click();
      const past = np.getByTestId("loans-past");
      await past.locator(`[data-loan="${his.id}"][data-state="declined"]`).waitFor();
      equal(await past.locator(`[data-loan="${his.id}"]`).getByTestId("loan-standing").innerText(), "You said no to Otto.", "what Nora reads about Otto's question");
      equal(await past.locator(`[data-loan="${hers.id}"]`).getByTestId("loan-standing").innerText(), "You took the question back.", "what Nora reads about her own");
      equal(await np.locator('[data-testid="nav-waiting"]').count(), 0, "nothing waits for Nora");

      // The other way round. Paul ends the friendship while a question of his and one of Nora's are open:
      // his is taken back, hers is answered with a no, and Nora is told both.
      const paul = account("Paul");
      await signUpByApi(paul);
      await rpc(paul.session.token, "shelfmark_add_friend", { p_code: noraCode });
      const pauls = await rpc(paul.session.token, "shelfmark_loan_ask", { p_friend: nora.session.id, p_book: krabat.id, p_info: { title: "Krabat" } });
      const noras = await rpc(nora.session.token, "shelfmark_loan_ask", { p_friend: paul.session.id, p_book: 7, p_info: { title: "Tintenherz" } });
      const waiting = np.getByTestId("loans-todo").locator(`[data-loan="${pauls.id}"][data-state="asked"]`);
      await lookUntil(async () => (await waiting.count()) === 1, "Paul's question on Nora's page");
      await np.getByTestId("loans-open").locator(`[data-loan="${noras.id}"][data-state="asked"]`).waitFor();
      await rpc(paul.session.token, "shelfmark_remove_friend", { p_friend: nora.session.id });
      const told = np.locator(".toast").filter({ hasText: "Paul said no to “Tintenherz”" });
      await lookUntil(async () => (await told.count()) === 1, "Nora is told that her question was answered with a no");
      await np.locator(".toast").filter({ hasText: "Paul no longer asks for “Krabat”" }).waitFor();
      equal(await past.locator(`[data-loan="${noras.id}"]`).getByTestId("loan-standing").innerText(), "Paul said no.", "Nora's question after Paul ended the friendship");
      equal(await past.locator(`[data-loan="${pauls.id}"]`).getByTestId("loan-standing").innerText(), "Paul took the question back.", "Paul's question after he ended the friendship");
      equal(await np.locator('[data-testid="nav-waiting"]').count(), 0, "nothing waits for Nora after that either");

      // With the questions gone, the book can be deleted.
      await np.goto(`${WEB}/book?id=${krabat.id}`);
      await np.getByTestId("book-overview").waitFor();
      await askToDelete(np);
      await np.getByTestId("confirm").click();
      await untilVault(nora, (v) => v.books.length === 0, "Krabat deleted");
      await context.close();
    },
    null,
  );

  await test(
    "each step of a loan is announced once, and not at all once the reader has acted on it",
    async () => {
      // Rita reads in a browser. Lars lends, and talks to the server as his phone would.
      const rita = account("Rita");
      const lars = account("Lars");
      await signUpByApi(rita);
      await signUpByApi(lars);
      await rpc(rita.session.token, "shelfmark_add_friend", { p_code: (await rpc(lars.session.token, "shelfmark_hello")).code });
      const loan = await rpc(rita.session.token, "shelfmark_loan_ask", { p_friend: lars.session.id, p_book: 1, p_info: { title: "Tschick", authors: "Wolfgang Herrndorf" } });
      const context = await newContext();
      const rp = await context.newPage();
      await signInOnPage(rp, rita);
      await rp.getByTestId("empty-library").waitFor();
      await rp.goto(`${WEB}/friends/loans`);
      const card = (state, on = rp) => on.locator(`[data-testid="loan"][data-loan="${loan.id}"][data-state="${state}"]`);
      await card("asked").waitFor();
      const notices = rp.locator(".toast");
      const said = (words) => notices.filter({ hasText: words });
      /** Looks at the server until the page shows what happened there. One look may join a look that was on its way before the news. */
      const shows = (check, what, on = rp) =>
        until(async () => {
          await lookNow(on);
          return check();
        }, what);
      const stands = (state) => shows(async () => (await card(state).count()) === 1, `the loan stands as ${state}`);
      const dueSays = (words, on = rp) => shows(async () => (await on.getByTestId("loan-due").innerText()) === words, `the day reads: ${words}`, on);
      const settle = () => rp.waitForTimeout(700);
      equal(await notices.count(), 0, "news on the first look after signing in");

      // Lars says yes. Rita is told once, however often and from wherever her browser looks.
      await act(lars, loan.id, "agree", { p_due: today + 14 });
      await stands("agreed");
      await said("Lars said yes to “Tschick”").waitFor();
      await rp.evaluate(() => {
        for (let i = 0; i < 5; i++) window.dispatchEvent(new Event("focus"));
      });
      await rp.getByTestId("sync-now").click();
      await rp.locator('[data-testid="nav-friends"]').click();
      await rp.getByTestId("open-loans").click();
      await card("agreed").waitFor();
      await lookNow(rp);
      await settle();
      equal(await said("Lars said yes").count(), 1, "times the yes is announced");
      equal(await notices.count(), 1, "notices on the page");
      // A second window of the same browser has nothing to add: the browser was told already.
      const second = await context.newPage();
      await second.goto(`${WEB}/friends/loans`);
      await card("agreed", second).waitFor();
      await second.waitForTimeout(700);
      equal(await second.locator(".toast").count(), 0, "news in a second window about what the first one told");
      // Once the notice has gone, no later look brings it back, and no reload either.
      await said("Lars said yes").waitFor({ state: "detached", timeout: 9000 });
      await lookNow(rp);
      await settle();
      equal(await notices.count(), 0, "the yes, announced again by a later look");
      await rp.reload();
      await card("agreed").waitFor();
      await settle();
      equal(await notices.count(), 0, "the yes, announced again after a reload");

      // Two looks that race. The second window asks first and gets its answer last: an answer
      // from before Lars changed the day, arriving after the first window told of the change.
      let release;
      const held = new Promise((resolve) => (release = resolve));
      let asked;
      const fetched = new Promise((resolve) => (asked = resolve));
      await second.route("**/rest/v1/rpc/shelfmark_sync", async (route) => {
        const response = await route.fetch();
        asked();
        await held;
        await route.fulfill({ response });
      });
      await lookNow(second);
      await fetched;
      await act(lars, loan.id, "set_due", { p_due: today + 21 });
      await dueSays(`Back by ${enStamp(today + 21)}`);
      await said("Lars changed the date for “Tschick”").waitFor();
      equal(await notices.count(), 1, "times the new day is announced");
      await said("Lars changed the date").waitFor({ state: "detached", timeout: 9000 });
      release();
      await second.waitForTimeout(500);
      await second.unroute("**/rest/v1/rpc/shelfmark_sync");
      await lookNow(rp);
      await settle();
      equal(await notices.count(), 0, "old news made new again by an answer that came in late");
      equal(await card("agreed").getByTestId("loan-due").innerText(), `Back by ${enStamp(today + 21)}`, "the day the first window shows after that");
      // The second window catches up with its next look, and has nothing to announce either.
      await dueSays(`Back by ${enStamp(today + 21)}`, second);
      await second.waitForTimeout(400);
      equal(await second.locator(".toast").count(), 0, "news in the second window about what the first one told");
      await second.close();

      // Lars says he handed the book over. Rita is told, and answers that she did not get it:
      // the notice is about a question she has answered, and goes at once.
      await act(lars, loan.id, "hand");
      await stands("handed");
      await said("Lars says “Tschick” was handed over to you").waitFor();
      equal(await notices.count(), 1, "times the handover is announced");
      await card("handed").getByTestId("loan-not_received").click();
      await card("agreed").waitFor();
      equal(await notices.count(), 0, "notices about a step the reader has answered");
      // He hands it over again. That is news again, and stands there once, not on top of the first.
      await act(lars, loan.id, "hand");
      await stands("handed");
      await said("Lars says “Tschick” was handed over to you").first().waitFor();
      await settle();
      equal(await said("was handed over to you").count(), 1, "times the second handover is announced");
      // Then he changes the day. The latest step of a loan takes the place of the one before.
      await act(lars, loan.id, "set_due", { p_due: null });
      await dueSays("No fixed date");
      await said("Lars changed the date for “Tschick”").waitFor();
      equal(await notices.count(), 1, "notices about one loan");
      // Rita has the book and says so. Nothing is left to announce about it.
      await card("handed").getByTestId("loan-receive").click();
      await card("on_loan").waitFor();
      equal(await notices.count(), 0, "notices about a loan the reader has just acted on");
      await lookNow(rp);
      await settle();
      equal(await notices.count(), 0, "notices after the look that follows her step");

      // The same when she acts somewhere else. She gives the book back here, Lars says he did not get it ...
      await card("on_loan").getByTestId("loan-give_back").click();
      await card("given_back").waitFor();
      await act(lars, loan.id, "not_returned");
      await stands("on_loan");
      await said("Lars did not get “Tschick” back").waitFor();
      // ... and she answers on her phone. The notice in the browser is about something she has dealt with.
      await act(rita, loan.id, "give_back");
      await stands("given_back");
      equal(await notices.count(), 0, "notices about a step the reader answered on another device");
      // What Lars does next is news again.
      await act(lars, loan.id, "take_back");
      await stands("returned");
      await said("Lars has “Tschick” back").waitFor();
      await settle();
      equal(await notices.count(), 1, "times the return is announced");
      await context.close();
    },
    null,
  );

  await test(
    "a friend who comes by my code is announced once, with a way to the friends page, and whoever I add myself is not",
    async () => {
      const uma = account("Uma");
      const context = await newContext();
      const up = await context.newPage();
      await signUp(up, uma);
      await up.getByTestId("empty-library").waitFor();
      uma.session = await signIn(uma.email, uma.password);
      const code = (await rpc(uma.session.token, "shelfmark_hello")).code;
      const notices = up.locator(".toast");
      const friendsOf = async (who) => (await rpc(who.session.token, "shelfmark_sync", { p_known: {} })).friends;
      const cardOf = (name, on = up) => on.getByTestId("friend-card").filter({ hasText: name });
      /** Looks at the server until the page shows what happened there. One look may join a look that was on its way before the news. */
      const shows = (check, what, on = up) =>
        until(async () => {
          await lookNow(on);
          return check();
        }, what);
      const settle = (on = up) => on.waitForTimeout(700);
      const joins = async (name) => {
        const who = account(name);
        await signUpByApi(who);
        await rpc(who.session.token, "shelfmark_add_friend", { p_code: code });
        return who;
      };

      // Wim types Uma's code into his phone. Nobody asks Uma, so she is told. She is on her shelf when it happens.
      const wim = await joins("Wim");
      const news = notices.filter({ hasText: "Wim is now your friend" });
      await shows(async () => (await news.count()) === 1, "Uma is told that Wim joined");
      equal(await news.locator(".toast-detail").innerText(), "Somebody used your friend code. If you do not know them, remove them under Friends.", "what to make of it");
      equal(await news.getAttribute("href"), "/friends", "where the notice leads");
      deepAudit(await audit(up), "shelf with the notice about a friend who joined");
      await up.waitForTimeout(300);
      await shot(up, "friend-joined");
      // However often and from wherever her browser looks, it is said once.
      await up.evaluate(() => {
        for (let i = 0; i < 5; i++) window.dispatchEvent(new Event("focus"));
      });
      await settle();
      equal(await notices.count(), 1, "times Wim is announced");
      const second = await context.newPage();
      await second.goto(`${WEB}/friends`);
      await cardOf("Wim", second).waitFor();
      await settle(second);
      equal(await second.locator(".toast").count(), 0, "news in a second window about a friend the first one announced");
      // The notice is the way to the friends page, and following it takes it away.
      await news.click();
      await up.getByTestId("friends-page").waitFor();
      await cardOf("Wim").waitFor();
      equal(await notices.count(), 0, "the notice after it was followed");
      await lookNow(up);
      await settle();
      equal(await notices.count(), 0, "Wim, announced again by a later look");
      await up.reload();
      await cardOf("Wim").waitFor();
      await settle();
      equal(await notices.count(), 0, "Wim, announced again after a reload");
      // The server says who came by whose code, for both sides, and since when.
      equal((await friendsOf(uma)).map((f) => `${f.name} ${f.joined}`).join(), "Wim true", "Wim came by Uma's code");
      equal((await friendsOf(wim)).map((f) => `${f.name} ${f.joined}`).join(), "Uma false", "Uma did not come by Wim's");
      assert(Math.abs((await friendsOf(uma))[0].since - Date.now()) < 600_000, "since when they are friends");

      // Whoever Uma adds herself is no news to her. Xena, whose code she types in, is the one who is told.
      const xena = account("Xena");
      await signUpByApi(xena);
      await up.getByTestId("add-friend").click();
      await up.getByTestId("friend-code-field").fill((await rpc(xena.session.token, "shelfmark_hello")).code);
      await up.getByTestId("friend-code-add").click();
      await cardOf("Xena").waitFor();
      await notices.filter({ hasText: "You and Xena are friends now" }).waitFor();
      await lookNow(up);
      await settle();
      equal(await notices.filter({ hasText: "is now your friend" }).count(), 0, "news about a friend Uma added herself");
      equal((await friendsOf(xena)).map((f) => `${f.name} ${f.joined}`).join(), "Uma true", "Uma came by Xena's code");
      // The second window did not see her type the code, and has nothing to announce either.
      await shows(async () => (await cardOf("Xena", second).count()) === 1, "Xena in the second window", second);
      await settle(second);
      equal(await second.locator(".toast").count(), 0, "news in the second window about a friend Uma added in the first");

      // Two looks that race. The second window asks before Yan comes and gets its answer after
      // the first window announced him: nothing is taken from an answer that old.
      let release;
      const held = new Promise((resolve) => (release = resolve));
      let fetched;
      const asked = new Promise((resolve) => (fetched = resolve));
      await second.route("**/rest/v1/rpc/shelfmark_sync", async (route) => {
        const response = await route.fetch();
        fetched();
        await held;
        await route.fulfill({ response });
      });
      await lookNow(second);
      await asked;
      await joins("Yan");
      const yan = notices.filter({ hasText: "Yan is now your friend" });
      await shows(async () => (await yan.count()) === 1, "Uma is told that Yan joined");
      // Seen, and put away by following it.
      await yan.click();
      await cardOf("Yan").waitFor();
      equal(await notices.filter({ hasText: "is now your friend" }).count(), 0, "the notice about Yan after it was followed");
      release();
      await second.waitForTimeout(500);
      await second.unroute("**/rest/v1/rpc/shelfmark_sync");
      await lookNow(up);
      await settle();
      equal(await notices.filter({ hasText: "is now your friend" }).count(), 0, "Yan, announced again after an answer that came in late");
      await shows(async () => (await cardOf("Yan", second).count()) === 1, "Yan in the second window", second);
      await settle(second);
      equal(await second.locator(".toast").count(), 0, "news in the second window about a friend the first one announced");
      await second.close();

      // A friend who is removed and comes back by the code is news again.
      await fromFriendMenu(cardOf("Wim"), "friendRemove");
      await up.getByTestId("confirm").click();
      await cardOf("Wim").waitFor({ state: "detached" });
      await rpc(wim.session.token, "shelfmark_add_friend", { p_code: code });
      await shows(async () => (await news.count()) === 1, "Wim, who came back, is announced");
      await news.click();
      await cardOf("Wim").waitFor();

      // The first look after signing in tells no news: whoever is there then is taken as seen.
      await up.goto(`${WEB}/settings`);
      await up.getByTestId("sign-out").click();
      await up.getByTestId("login-form").waitFor();
      await joins("Vic");
      await signInOnPage(up, uma);
      await up.getByTestId("empty-library").waitFor();
      await up.goto(`${WEB}/friends`);
      await cardOf("Vic").waitFor();
      await settle();
      equal(await notices.count(), 0, "news on the first look after signing in");
      // Whoever comes after that look is news.
      await joins("Zora");
      await shows(async () => (await notices.filter({ hasText: "Zora is now your friend" }).count()) === 1, "Zora, who came after the first look, is announced");
      await context.close();
    },
    null,
  );

  await test(
    "the website asks for notifications only when its button is pressed: never at page load, and never a visitor",
    async () => {
      const asked = (page) => page.evaluate(() => window.__notify.asked);
      const offers = async (page) => (await page.getByTestId("notify-card").count()) + (await page.getByTestId("notify-blocked").count());

      // A visitor who is not signed in: nothing is offered and nothing is asked, on no page.
      const visitor = await newContext();
      const vp = await visitor.newPage();
      for (const path of ["/", "/de", "/login", "/reset", "/confirmed", "/privacy", "/imprint", "/friends", "/friends/loans"]) {
        await vp.goto(`${WEB}${path}`);
        await vp.waitForTimeout(300);
        equal(await offers(vp), 0, `an offer of notifications to a visitor on ${path}`);
        equal(await asked(vp), 0, `questions to a visitor's browser on ${path}`);
      }
      equal((await notified(vp)).length, 0, "notifications for a visitor");
      await visitor.close();

      // Abel is signed in, and his browser was never asked.
      const abel = account("Abel");
      const context = await newContext();
      const ap = await context.newPage();
      await signUp(ap, abel);
      await ap.getByTestId("empty-library").waitFor();
      // Nothing about it where there is no news to speak of, and no question out of the blue anywhere.
      for (const path of ["/", "/lists", "/stats", "/quotes", "/settings", "/add"]) {
        await ap.goto(`${WEB}${path}`);
        await ap.locator("main#content h1").first().waitFor();
        equal(await offers(ap), 0, `an offer of notifications on ${path}`);
        equal(await asked(ap), 0, `questions to the browser on ${path}`);
      }
      // The friends page has a card that says what it is for, and what it can and cannot do.
      await ap.goto(`${WEB}/friends`);
      const card = ap.getByTestId("notify-card");
      await card.waitFor();
      equal(await card.locator("h2").innerText(), "NOTIFICATIONS", "the title of the card, as cards write their titles");
      equal(
        await card.locator("p").innerText(),
        "Your browser can show a notification when a friend asks for a book, answers, joins by your code, or when a book is due. It does so while Shelfmark is open in a tab that is not in front. With no tab open nothing can be told: there is no push service.",
        "what the card says",
      );
      equal((await card.locator("button").allInnerTexts()).join(" | "), "Not now | Allow notifications", "the words of the card, the one that goes ahead last");
      equal(await asked(ap), 0, "questions to the browser before any click");
      deepAudit(await audit(ap), "friends page with the card about notifications");
      await ap.waitForTimeout(300);
      await shot(ap, "notify-card", { fullPage: true });
      // The reader closes the browser's question without an answer: the card stays, and nothing is remembered as a no.
      await ap.getByTestId("notify-allow").click();
      await until(async () => (await asked(ap)) === 1, "the browser is asked once the button is pressed");
      await ap.waitForTimeout(300);
      equal(await offers(ap), 1, "the card after a question that was closed without an answer");
      equal(await ap.getByTestId("notify-blocked").count(), 0, "a line about a no that was never said");
      // The loans page has the same card.
      await ap.getByTestId("open-loans").click();
      await ap.getByTestId("loans-page").waitFor();
      await ap.getByTestId("notify-card").waitFor();
      // "Not now" puts it away, on both pages, for this browser.
      await ap.getByTestId("notify-later").click();
      equal(await offers(ap), 0, "the card on the loans page after Not now");
      await ap.goto(`${WEB}/friends`);
      await ap.getByTestId("friends-page").waitFor();
      await ap.getByTestId("friend-code").waitFor();
      equal(await offers(ap), 0, "the card on the friends page after Not now");
      equal(await ap.evaluate(() => localStorage.getItem("shelfmark.notify")), "later", "what the browser keeps about it");
      equal(await asked(ap), 0, "questions to the browser on a page that was put away");
      // That is about the browser, not the account: it stays when Abel signs out.
      await ap.goto(`${WEB}/settings`);
      await ap.getByTestId("sign-out").click();
      await ap.getByTestId("login-form").waitFor();
      equal(await ap.evaluate(() => localStorage.getItem("shelfmark.notify")), "later", "the card stays put away after signing out");
      await context.close();

      // In another browser, in German, Abel presses the button and says no when the browser asks.
      const refusing = await newContext({ locale: "de-CH", viewport: PHONE });
      const rp = await refusing.newPage();
      await signInOnPage(rp, abel);
      await rp.getByTestId("empty-library").waitFor();
      await rp.goto(`${WEB}/friends`);
      const karte = rp.getByTestId("notify-card");
      await karte.waitFor();
      equal(
        await karte.locator("p").innerText(),
        "Dein Browser kann eine Mitteilung zeigen, wenn jemand nach einem Buch fragt, antwortet, über deinen Code dazukommt oder wenn ein Buch fällig ist. Das tut er, solange Shelfmark in einem Tab offen ist, der nicht im Vordergrund ist. Ist kein Tab offen, kann nichts gemeldet werden: Einen Push-Dienst gibt es nicht.",
        "what the card says, in German",
      );
      equal((await karte.locator("button").allInnerTexts()).join(" | "), "Nicht jetzt | Mitteilungen erlauben", "the words, in German");
      deepAudit(await audit(rp), "friends page with the card, in German on a phone");
      await rp.evaluate(() => {
        window.__notify.answer = "denied";
      });
      await rp.getByTestId("notify-allow").click();
      const line = rp.getByTestId("notify-blocked");
      await line.waitFor();
      equal(await asked(rp), 1, "questions to the browser after one click");
      equal(await karte.count(), 0, "the card after a no");
      equal(
        `${await line.locator("h2").innerText()} | ${await line.locator("p").innerText()}`,
        "MITTEILUNGEN SIND AUS | Dein Browser soll sie für diese Website nicht zeigen. Ändern kannst du das im Browser, in den Einstellungen für diese Website: meist über das Symbol neben der Adresse.",
        "the slip that says where to change a no",
      );
      deepAudit(await audit(rp), "friends page with the line about a no");
      await rp.waitForTimeout(300);
      await shot(rp, "notify-blocked", { fullPage: true });
      // The no is the browser's to remember. The line is there again after a reload, and nothing is asked a second time.
      await rp.reload();
      await line.waitFor();
      equal(await asked(rp), 0, "questions to the browser after a no");
      // Nothing is shown by a browser that said no, in front or not.
      await setHidden(rp, true);
      await lookNow(rp);
      await rp.waitForTimeout(500);
      equal((await notified(rp)).length, 0, "notifications after a no");
      await setHidden(rp, false);
      // "OK" puts the line away.
      await rp.getByTestId("notify-put-away").click();
      equal(await offers(rp), 0, "the line after OK");
      await refusing.close();

      // A browser that was told no in its own settings, before the website ever asked: the line, and no question.
      const blocked = await newContext({ notifications: "denied" });
      const bp = await blocked.newPage();
      await signInOnPage(bp, abel);
      await bp.getByTestId("empty-library").waitFor();
      await bp.goto(`${WEB}/friends/loans`);
      await bp.getByTestId("notify-blocked").waitFor();
      equal(
        `${await bp.getByTestId("notify-blocked").locator("h2").innerText()} | ${await bp.getByTestId("notify-blocked").locator("p").innerText()}`,
        "NOTIFICATIONS ARE OFF | Your browser was told not to show them for this website. You can change that in the browser, in the settings for this website: usually through the icon next to the address.",
        "the line, in English",
      );
      equal(await bp.getByTestId("notify-card").count(), 0, "a card for a browser that said no");
      equal(await asked(bp), 0, "questions to a browser that said no");
      await blocked.close();

      // A browser that has no notifications at all is offered nothing.
      const without = await newContext({ notifications: "none" });
      const wp = await without.newPage();
      await signInOnPage(wp, abel);
      await wp.getByTestId("empty-library").waitFor();
      for (const path of ["/friends", "/friends/loans"]) {
        await wp.goto(`${WEB}${path}`);
        await wp.locator("main#content h1").first().waitFor();
        await wp.waitForTimeout(300);
        equal(await offers(wp), 0, `an offer on ${path} in a browser without notifications`);
      }
      await without.close();

      // A browser that allowed them already has nothing to be asked.
      const allowed = await newContext({ notifications: "granted" });
      const gp = await allowed.newPage();
      await signInOnPage(gp, abel);
      await gp.getByTestId("empty-library").waitFor();
      await gp.goto(`${WEB}/friends`);
      await gp.getByTestId("friend-code").waitFor();
      await gp.waitForTimeout(300);
      equal(await offers(gp), 0, "an offer in a browser that allowed notifications");
      equal(await asked(gp), 0, "questions to a browser that allowed notifications");
      equal((await notified(gp)).length, 0, "notifications without news");
      await allowed.close();
    },
    null,
  );

  await test(
    "once allowed, news that comes while the page is not in front is shown by the browser: one per loan, gone when it is dealt with, and never on top of the notice in the page",
    async () => {
      const dan = account("Dan");
      const bea = account("Bea");
      await signUpByApi(bea);
      const context = await newContext();
      const dp = await context.newPage();
      await signUp(dp, dan);
      await dp.getByTestId("empty-library").waitFor();
      dan.session = await signIn(dan.email, dan.password);
      const dansCode = (await rpc(dan.session.token, "shelfmark_hello")).code;
      await rpc(dan.session.token, "shelfmark_add_friend", { p_code: (await rpc(bea.session.token, "shelfmark_hello")).code });
      // Two books of Bea's that Dan asked for.
      const knopf = await rpc(dan.session.token, "shelfmark_loan_ask", { p_friend: bea.session.id, p_book: 1, p_info: { title: "Jim Knopf" } });
      const welle = await rpc(dan.session.token, "shelfmark_loan_ask", { p_friend: bea.session.id, p_book: 2, p_info: { title: "Die Welle" } });
      await dp.goto(`${WEB}/friends/loans`);
      const loanCard = (loan, state, on = dp) => on.locator(`[data-testid="loan"][data-loan="${loan.id}"][data-state="${state}"]`);
      await loanCard(knopf, "asked").waitFor();
      const all = () => notified(dp);
      const up = () => notified(dp, true);
      const tagsUp = async () => (await up()).map((n) => n.tag).sort().join(" ");
      const notices = dp.locator(".toast");
      /** Looks at the server until something shows. One look may join a look that was on its way before the news. */
      const shows = (check, what, on = dp) =>
        until(async () => {
          await lookNow(on);
          return check();
        }, what);
      const click = (tag) => dp.evaluate((wanted) => window.__notify.told.find((n) => n.tag === wanted && !n.closed).click(), tag);

      // He allows notifications, by the button of the card.
      await dp.evaluate(() => {
        window.__notify.answer = "granted";
      });
      await dp.getByTestId("notify-allow").click();
      await notices.filter({ hasText: "Notifications are on. Your browser shows them while Shelfmark is open in a tab that is not in front." }).waitFor();
      equal(await dp.getByTestId("notify-card").count(), 0, "the card once notifications are allowed");
      equal(await dp.evaluate(() => window.__notify.asked), 1, "questions to the browser");

      // While the page is in front the notice in the page is enough: nothing is told twice.
      await act(bea, knopf.id, "agree", { p_due: today + 14 });
      await shows(async () => (await loanCard(knopf, "agreed").count()) === 1, "the yes arrives");
      const yes = notices.filter({ hasText: "Bea said yes to “Jim Knopf”" });
      await yes.waitFor();
      equal(await yes.getAttribute("href"), "/friends/loans", "where the notice about a loan leads");
      equal((await all()).length, 0, "notifications of the browser while the page is in front");

      // Dan goes to another tab. What Bea does now, the browser tells.
      await setHidden(dp, true);
      await act(bea, knopf.id, "hand");
      await shows(async () => (await all()).length === 1, "the browser tells of the handover");
      equal(JSON.stringify((await all())[0]), JSON.stringify({ title: "Bea says “Jim Knopf” was handed over to you", body: "Open Shelfmark to confirm.", tag: `loan:${knopf.id}`, lang: "en" }), "the notification about a step that waits for Dan");
      // The same news is not told again by the next look.
      await lookNow(dp);
      await dp.waitForTimeout(600);
      equal((await all()).length, 1, "notifications after another look");
      // The next step of the same loan takes the place of the one before.
      await act(bea, knopf.id, "set_due", { p_due: today + 21 });
      await shows(async () => (await all()).length === 2, "the browser tells of the new day");
      equal((await up()).map((n) => n.title).join(" | "), "Bea changed the date for “Jim Knopf”", "what is up: one notification per loan");
      equal((await up())[0].body, "", "news that asks for nothing has no second line");
      // Another loan stands next to it.
      await act(bea, welle.id, "agree", { p_due: today });
      await shows(async () => (await up()).length === 2, "the browser tells of the other loan");
      // And so does a friend who joins.
      const cleo = account("Cleo");
      await signUpByApi(cleo);
      await rpc(cleo.session.token, "shelfmark_add_friend", { p_code: dansCode });
      await shows(async () => (await up()).length === 3, "the browser tells of the friend who joined");
      equal(
        JSON.stringify((await up()).find((n) => n.tag === `friend:${cleo.session.id}`)),
        JSON.stringify({ title: "Cleo is now your friend", body: "Somebody used your friend code. If you do not know them, remove them under Friends.", tag: `friend:${cleo.session.id}`, lang: "en" }),
        "the notification about a friend who joined",
      );

      // A book that is due. Bea hands the second book over, Dan confirms on his phone, and it is wanted back today.
      await act(bea, welle.id, "hand");
      await shows(async () => (await up()).some((n) => n.title === "Bea says “Die Welle” was handed over to you"), "the browser tells of the second handover");
      await act(dan, welle.id, "receive");
      await shows(async () => (await up()).some((n) => n.tag === `due:${welle.id}`), "the browser reminds of the book that is due");
      equal(JSON.stringify((await up()).find((n) => n.tag === `due:${welle.id}`)), JSON.stringify({ title: "“Die Welle” is due back to Bea", body: "Due back today", tag: `due:${welle.id}`, lang: "en" }), "the reminder");
      // Dan answered the handover himself, on the phone: the notification about it went with that.
      equal(await tagsUp(), [`due:${welle.id}`, `friend:${cleo.session.id}`, `loan:${knopf.id}`].sort().join(" "), "what is up now");
      // A reminder is given once for the day the book is due on.
      const told = (await all()).length;
      await lookNow(dp);
      await dp.waitForTimeout(600);
      await lookNow(dp);
      await dp.waitForTimeout(600);
      equal((await all()).length, told, "notifications after two more looks");

      // A click on a notification leads to the page it is about, and closes it. Dan was on his shelf.
      await dp.locator('[data-testid="nav-shelf"]').click();
      // The book he borrowed stands there: his copy of it came with the loan.
      await dp.getByTestId("greeting").waitFor();
      await click(`friend:${cleo.session.id}`);
      await dp.getByTestId("friends-page").waitFor();
      equal(new URL(dp.url()).pathname, "/friends", "where the notification about a friend leads");
      await click(`loan:${knopf.id}`);
      await dp.getByTestId("loans-page").waitFor();
      equal(new URL(dp.url()).pathname, "/friends/loans", "where the notification about a loan leads");
      equal(await tagsUp(), `due:${welle.id}`, "what is up after two clicks");

      // Back in front. What the browser still had up goes, and the page says it instead, once.
      await setHidden(dp, false);
      equal((await up()).length, 0, "notifications of the browser once the page is in front");
      const reminder = notices.filter({ hasText: "“Die Welle” is due back to Bea" });
      await reminder.waitFor();
      equal(await reminder.locator(".toast-detail").innerText(), "Due back today", "the second line of the reminder in the page");
      // What Dan followed from the browser is not said again by the page.
      equal(await notices.filter({ hasText: "Cleo is now your friend" }).count(), 0, "the notice about a friend whose notification Dan followed");
      equal(await notices.filter({ hasText: "Jim Knopf" }).count(), 0, "the notice about a loan whose notification Dan followed");
      deepAudit(await audit(dp), "loans page with a reminder");
      await dp.waitForTimeout(300);
      await shot(dp, "loan-due-notice");

      // A notification goes when Dan deals with what it is about on another device.
      await setHidden(dp, true);
      await act(bea, knopf.id, "set_due", { p_due: null });
      await shows(async () => (await up()).some((n) => n.tag === `loan:${knopf.id}`), "a notification about the first loan");
      await act(dan, knopf.id, "receive");
      await shows(async () => !(await up()).some((n) => n.tag === `loan:${knopf.id}`), "the notification goes when Dan answers on his phone");

      // With another tab of Shelfmark in front, that tab tells the news in its page, and the tab behind keeps quiet.
      const front = await context.newPage();
      await front.goto(`${WEB}/friends/loans`);
      await loanCard(welle, "on_loan", front).waitFor();
      const before = (await all()).length;
      await act(bea, welle.id, "set_due", { p_due: today + 3 });
      await lookNow(dp);
      await dp.waitForTimeout(800);
      await lookNow(dp);
      await dp.waitForTimeout(400);
      equal((await all()).length, before, "notifications from a tab behind while another tab is in front");
      const inFront = front.locator(".toast").filter({ hasText: "Bea changed the date for “Die Welle”" });
      await shows(async () => (await inFront.count()) === 1, "the tab in front tells the news in its page", front);
      equal((await notified(front)).length, 0, "notifications of the browser from the tab in front");
      await front.close();

      // The permission is the browser's. Taken back there, nothing more is shown.
      await dp.evaluate(() => localStorage.setItem("e2e.notifications", "denied"));
      await act(bea, welle.id, "set_due", { p_due: today + 5 });
      await lookNow(dp);
      await dp.waitForTimeout(800);
      equal((await all()).length, before, "notifications after the permission was taken back");
      // In front again, the page says so where it offered them, and tells the news itself.
      await setHidden(dp, false);
      await dp.getByTestId("notify-blocked").waitFor();
      await shows(async () => (await notices.filter({ hasText: "Bea changed the date for “Die Welle”" }).count()) === 1, "the page tells what the browser no longer may");
      await context.close();
    },
    null,
  );

  await test(
    "the friend code can be copied and replaced",
    async () => {
      await annaContext.grantPermissions(["clipboard-read", "clipboard-write"], { origin: WEB });
      await page.goto(`${WEB}/friends`);
      await page.getByTestId("friend-code").filter({ hasText: /^[A-Z2-9]{5}-[A-Z2-9]{5}$/ }).waitFor();
      const before = await page.getByTestId("friend-code").innerText();
      await page.getByTestId("copy-code").click();
      await page.getByText("Code copied").waitFor();
      equal(await page.evaluate(() => navigator.clipboard.readText()), before, "the code in the clipboard");
      await page.getByTestId("code-menu").click();
      await page.getByTestId("new-code").click();
      await page.getByTestId("confirm").click();
      await until(async () => (await page.getByTestId("friend-code").innerText()) !== before, "a new code on the page");
      const after = await page.getByTestId("friend-code").innerText();
      equal((await rpc(anna.session.token, "shelfmark_hello")).code, after.replace("-", ""), "the new code on the server");
      // The name friends see can be changed here too.
      await page.getByTestId("change-name").click();
      await page.getByTestId("name-field").fill("Anna B.");
      await page.getByTestId("name-save").click();
      await until(async () => (await rpc(anna.session.token, "shelfmark_hello")).name === "Anna B.", "the new name on the profile");
      await page.getByTestId("change-name").click();
      await page.getByTestId("name-field").fill("Anna");
      await page.getByTestId("name-save").click();
      await until(async () => (await rpc(anna.session.token, "shelfmark_hello")).name === "Anna", "the old name again");
    },
    page,
  );

  await test(
    "two tabs change the same book at the same time and neither change is lost",
    async () => {
      const dracula = await openBook(page, anna, "Dracula");
      const second = await annaContext.newPage();
      await second.goto(`${WEB}/book?id=${dracula.id}`);
      await second.getByTestId("book-page").waitFor();
      let conflicts = 0;
      const watch = (tab) =>
        tab.on("response", async (response) => {
          if (!isSave(response.url()) || response.status() !== 400) return;
          if ((await response.text().catch(() => "")).includes("shelfmark:conflict")) conflicts++;
        });
      watch(page);
      watch(second);
      const click = (tab, id) => tab.evaluate((testId) => document.querySelector(`[data-testid="${testId}"]`).click(), id);
      // Both tabs hold the same revision. One save wins, the other is refused and has to start over.
      const rounds = [
        ["star5", "spice2", (b) => b.rating === 5 && b.spice === 2],
        ["star3", "spice4", (b) => b.rating === 3 && b.spice === 4],
        ["star2", "spice1", (b) => b.rating === 2 && b.spice === 1],
      ];
      for (const [star, spice, check] of rounds) {
        await Promise.all([click(page, star), click(second, spice)]);
        await untilVault(anna, (v) => check(bookOf(v, "Dracula")), `both ${star} and ${spice} on the server`);
        await waitSaved(page);
        await waitSaved(second);
        if (conflicts > 0) break;
        // Both tabs have to be at the same revision again before the next round.
        for (const tab of [page, second]) await tab.evaluate(() => window.dispatchEvent(new Event("focus")));
        await page.waitForTimeout(500);
      }
      assert(conflicts > 0, "a save was refused because the other tab was first, which is the case this test is about");
      // Typing while the other tab saves: the words survive the conflict too.
      await page.evaluate(() => window.dispatchEvent(new Event("focus")));
      await second.evaluate(() => window.dispatchEvent(new Event("focus")));
      await page.waitForTimeout(500);
      const before = conflicts;
      await page.getByTestId("review").pressSequentially("Fangs.", { delay: 20 });
      await click(second, "own-BORROWED");
      const both = await untilVault(anna, (v) => bookOf(v, "Dracula").review === "Fangs." && bookOf(v, "Dracula").ownership === "BORROWED", "the typed review and the other tab's change");
      equal(bookOf(both, "Dracula").review, "Fangs.", "what was typed");
      assert(conflicts >= before, "conflicts are counted");
      await click(second, "own-OWNED");
      await untilVault(anna, (v) => !("ownership" in bookOf(v, "Dracula")), "owned again");
      // Each tab shows the other's change once it looks at the server again.
      await page.evaluate(() => window.dispatchEvent(new Event("focus")));
      await page.locator('[data-testid="own-OWNED"][aria-checked="true"]').waitFor();
      await second.evaluate(() => window.dispatchEvent(new Event("focus")));
      await until(async () => (await second.getByTestId("review").inputValue()) === "Fangs.", "the review in the other tab");
      await second.close();
    },
    page,
  );

  await test(
    "without a connection the page says so, keeps what was typed, and saves later",
    async () => {
      await openBook(page, anna, "Dracula");
      await page.route((url) => isSave(url.href), (route) => route.abort());
      await page.getByTestId("review").fill("Fangs. Written on a train, in a tunnel.");
      const state = page.locator('[data-testid="save-state"]:visible');
      await page.locator('[data-testid="save-state"][data-state="error"]:visible').waitFor();
      assert((await state.innerText()).includes("Could not save"), "the page says that it could not save");
      // Nothing is lost meanwhile: the words are on the page, and a second change joins the queue.
      await page.getByTestId("spice5").click();
      equal(await page.getByTestId("review").inputValue(), "Fangs. Written on a train, in a tunnel.", "what was typed");
      assert(!bookOf((await vaultOf(anna)).vault, "Dracula").review.includes("tunnel"), "the server has not seen it yet");
      await page.unrouteAll({ behavior: "ignoreErrors" });
      await state.getByRole("button", { name: "Try again" }).click();
      const vault = await untilVault(anna, (v) => bookOf(v, "Dracula").review === "Fangs. Written on a train, in a tunnel." && bookOf(v, "Dracula").spice === 5, "both changes, once the connection is back");
      assert(vault, "saved");
      await page.locator('[data-testid="save-state"][data-state="saved"]:visible, [data-testid="save-state"][data-state="idle"]:visible').waitFor();
    },
    page,
  );

  await test(
    "search and filter within the library",
    async () => {
      await page.goto(`${WEB}/`);
      await page.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await onCard(page, "filter-READ");
      await page.waitForURL(/status=READ/);
      equal(await page.locator('[data-testid="spine"], [data-testid="leaning"]').count(), 1, "books on the read list");
      await onCard(page, "filter-all");
      await page.getByTestId("greeting").waitFor();
      assert(/Anna/.test(await page.getByTestId("greeting").innerText()), "the greeting knows the name");
      assert((await page.getByTestId("greeting").innerText()).includes("4 books on your shelves"), "and how many books there are");
      await search(page, "stoker");
      equal(await page.getByTestId("book-count").innerText(), "1 book", "books that match the search");
      // While the card is down the note on the wall says what was searched for.
      assert((await page.getByTestId("shelf-found").innerText()).includes("stoker"), "the words on the note");
      await search(page, "nothing like this");
      await page.getByTestId("nothing-matches").waitFor();
      // Its cross shows everything again, whatever was left out before.
      await onCard(page, "filter-READ");
      assert((await page.getByTestId("shelf-found").innerText()).includes("Read"), "the list on the note");
      await page.getByTestId("show-all").click();
      await page.getByTestId("greeting").waitFor();
      equal(page.url(), `${WEB}/`, "the address of all books");
      // Sorting by rating puts the best rated first.
      await onCard(page, "view-LIST");
      await onCard(page, "sort-RATING");
      const best = (await vaultOf(anna)).vault.books.slice().sort((a, b) => (b.rating ?? 0) - (a.rating ?? 0))[0].title;
      await until(async () => (await page.getByTestId("book-row").first().innerText()).includes(best), `the best rated book first (${best})`);
      await onCard(page, "sort-ADDED");
      await onCard(page, "view-SPINES");
      await waitSaved(page);
    },
    page,
  );

  await test(
    "a backup can be downloaded and brought back",
    async () => {
      await page.goto(`${WEB}/settings`);
      const [download] = await Promise.all([page.waitForEvent("download"), page.getByTestId("backup-download").click()]);
      const path = `${OUTPUT}backup.json`;
      await download.saveAs(path);
      assert(/^shelfmark-backup-\d{4}-\d{2}-\d{2}\.json$/.test(download.suggestedFilename()), `the name of the file: ${download.suggestedFilename()}`);
      const { readFileSync } = await import("node:fs");
      const file = JSON.parse(readFileSync(path, "utf8"));
      // The envelope of the app's own backup.
      equal(Object.keys(file).join(","), "app,v,type,backup", "the parts of the file");
      equal(file.app, "shelfmark", "app");
      equal(file.v, 1, "version");
      equal(file.type, "backup", "type");
      equal(file.backup.books.length, 4, "books in the backup");
      equal(file.backup.prefs.profileName, "Anna", "the settings travel in the backup");

      // Lose a book, then restore.
      const faust = bookOf(file.backup, "Faust");
      await page.goto(`${WEB}/book?id=${faust.id}`);
      await askToDelete(page);
      assert((await page.locator("dialog[open]").innerText()).includes("quotes, notes, purchases and reading sessions"), "deleting names what goes with the book");
      await page.getByTestId("confirm").click();
      await page.waitForURL(`${WEB}/`);
      await untilVault(anna, (v) => v.books.length === 3, "one book fewer");
      await page.goto(`${WEB}/settings`);
      // Something that is no backup is refused in words.
      writeFileSync(`${OUTPUT}not-a-backup.json`, JSON.stringify({ hello: "there" }));
      await page.getByTestId("backup-file").setInputFiles(`${OUTPUT}not-a-backup.json`);
      equal(await page.getByTestId("backup-problem").innerText(), "This is not a Shelfmark backup.", "a wrong file");
      await page.getByTestId("backup-file").setInputFiles(path);
      await page.getByTestId("restore-dialog").waitFor();
      assert((await page.getByTestId("restore-dialog").innerText()).includes("replaces your current books"), "restoring asks first and says what it does");
      await page.getByTestId("confirm").click();
      const restored = await untilVault(anna, (v) => v.books.length === 4, "all four books again");
      assert(bookOf(restored, "Faust"), "the lost book is back");
      equal(restored.quotes.length, 1, "quotes after restoring");
      equal(restored.sessions.length, 2, "sessions after restoring");
      // The book that is out on a loan came back with what the loan wrote on it.
      equal(bookOf(restored, "Dracula").lentTo, "Carl", "who has the lent book, after restoring");
      assert(bookOf(restored, "Dracula").loanId, "the loan it carries, after restoring");
      assert(!("requests" in restored), "borrow requests are no part of a library any more");
    },
    page,
  );

  await test(
    "every page can be used by keyboard and names its controls",
    async () => {
      const dracula = bookOf((await vaultOf(anna)).vault, "Dracula");
      for (const path of ["/", `/book?id=${dracula.id}`, `/book/edit?id=${dracula.id}`, "/add", "/add/manual", "/add/cart", "/lists", "/quotes", "/stats", "/stats/goals", "/stats/calendar", "/stats/recap", "/stats/milestones", "/friends", "/friends/loans", "/settings"]) {
        await page.goto(`${WEB}${path}`);
        await page.locator("main#content h1").first().waitFor();
        await page.waitForTimeout(250);
        deepAudit(await audit(page), path);
      }
      // The first stop of the Tab key is a way past the menu.
      await page.goto(`${WEB}/`);
      await page.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await page.keyboard.press("Tab");
      equal(await page.evaluate(() => document.activeElement.className), "skip-link", "where the Tab key lands first");
      await page.keyboard.press("Tab");
      // Whatever has the focus shows it.
      const outline = await page.evaluate(() => getComputedStyle(document.activeElement).outlineStyle);
      assert(outline !== "none", `the focused link has a visible outline (${outline})`);
      // A book on the shelf is a real link, reachable and usable by keyboard.
      const spine = page.locator('[data-testid="spine"], [data-testid="leaning"]').first();
      equal(await spine.evaluate((element) => element.tagName), "A", "a spine is a link");
      await spine.focus();
      await page.keyboard.press("Enter");
      await page.getByTestId("book-page").waitFor();
      await openBook(page, anna, "Dracula");
      // Dialogs keep the keyboard inside and close with Escape.
      await page.getByTestId("book-menu").focus();
      await page.keyboard.press("Enter");
      await page.getByTestId("delete-book").focus();
      await page.keyboard.press("Enter");
      await page.locator("dialog[open]").waitFor();
      assert(await page.evaluate(() => document.querySelector("dialog[open]").contains(document.activeElement)), "the focus is inside the dialog");
      await page.keyboard.press("Escape");
      await page.locator("dialog[open]").waitFor({ state: "detached" });
      equal(await page.evaluate(() => document.activeElement.getAttribute("data-testid")), "book-menu", "the focus goes back to where it came from");
      // Within the tabs of a book the arrow keys move from one to the next.
      await page.getByTestId("tab-overview").focus();
      await page.keyboard.press("ArrowRight");
      await page.getByTestId("book-reading").waitFor();
      equal(await page.evaluate(() => document.activeElement.getAttribute("data-testid")), "tab-reading", "the tab the arrow key moved to");
      await page.keyboard.press("ArrowLeft");
      await page.getByTestId("book-overview").waitFor();
      // Stars can be given by keyboard.
      await page.getByTestId("star1").focus();
      await page.keyboard.press("Enter");
      await untilVault(anna, (v) => bookOf(v, "Dracula").rating === 1, "a star given by keyboard");
      await page.getByTestId("star4").click();
      await untilVault(anna, (v) => bookOf(v, "Dracula").rating === 4, "four stars");
    },
    page,
  );

  await test(
    "sign out and in again and find everything still there",
    async () => {
      await page.goto(`${WEB}/settings`);
      await page.getByTestId("account-card").waitFor();
      assert((await page.getByTestId("account-card").innerText()).includes(anna.email), "the settings say who is signed in");
      await page.getByTestId("sign-out").click();
      await page.getByTestId("login-form").waitFor();
      equal(await page.evaluate(() => Object.keys(localStorage).filter((key) => key.startsWith("shelfmark.auth")).length), 0, "nothing of the sign-in stays in the browser");
      // The wrong password is answered with the words of the app.
      await page.getByTestId("email").fill(anna.email);
      await page.getByTestId("password").fill("not the password");
      await page.getByTestId("submit").click();
      equal(await page.getByTestId("login-problem").innerText(), "E-mail or password is not right.", "a wrong password");
      await page.getByTestId("password").fill(anna.password);
      await page.getByTestId("submit").click();
      await page.getByTestId("greeting").waitFor();
      assert((await page.getByTestId("greeting").innerText()).includes("4 books on your shelves"), "the books are there");
      await page.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await page.getByTestId(`shelf-list_${holidayId}`).waitFor();
      equal(await page.locator('[data-ornament="CANDLE"]').count(), 1, "the candle is still on its shelf");
      await page.goto(`${WEB}/quotes`);
      await page.getByTestId("quote-card").waitFor();
      // The loans are on the server, so they are there after signing in again. A browser that
      // was signed out remembers nothing of them, and so has no news to tell: this is how things stand.
      await page.goto(`${WEB}/friends/loans`);
      await page.getByTestId("loans-lent").getByTestId("loan-card").waitFor();
      equal(await page.getByTestId("loan-card").count(), 1, "loans after signing in again");
      equal(await page.getByTestId("loan-line").innerText(), "“Dracula” for Carl", "the loan that is still running");
      equal(await page.locator(".toast").count(), 0, "notices about loans that are no news");
    },
    page,
  );

  await test(
    "on a phone-sized screen Anna's shelf fits and looks like the app",
    async () => {
      const phone = await newContext({ viewport: PHONE });
      const phonePage = await phone.newPage();
      await signInOnPage(phonePage, anna);
      await phonePage.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      await phonePage.waitForTimeout(900);
      await shot(phonePage, "shelf-mobile");
      await shot(phonePage, "shelf-mobile-full", { fullPage: true });
      deepAudit(await audit(phonePage), "shelf on a phone");
      // The wall fills the screen, and the scene covers it wherever the page is scrolled to.
      equal(JSON.stringify(await wallPlace(phonePage)), JSON.stringify({ fills: true, live: true, covered: true }), "the wall on a phone");
      // The spines are packed into rows that fit the narrow screen.
      const overflow = await phonePage.evaluate(() => Array.from(document.querySelectorAll(".shelf-row-spines")).filter((row) => row.scrollWidth > row.clientWidth + 1).length);
      equal(overflow, 0, "shelf rows wider than the screen");
      for (const path of ["/stats", "/friends", "/settings", "/lists", "/quotes", "/add"]) {
        await phonePage.goto(`${WEB}${path}`);
        await phonePage.locator("main#content h1").first().waitFor();
        await phonePage.waitForTimeout(250);
        deepAudit(await audit(phonePage), `${path} on a phone`);
      }
      const dracula = bookOf((await vaultOf(anna)).vault, "Dracula");
      await phonePage.goto(`${WEB}/book?id=${dracula.id}`);
      await phonePage.getByTestId("book-page").waitFor();
      await phonePage.waitForTimeout(400);
      await shot(phonePage, "book-mobile");
      await phone.close();

      // And on a desktop the width is used: all five names in the card index, and shelves side by side.
      await page.goto(`${WEB}/`);
      await page.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
      equal((await page.locator(".index-tab .index-name").allTextContents()).join(", "), "Shelf, Lists, Stats, Quotes, Friends", "the names in the card index");
      const columns = await page.locator(".bookcase").evaluate((bookcase) => getComputedStyle(bookcase).gridTemplateColumns.split(" ").length);
      equal(columns, 2, "bays of the bookcase side by side");
      await page.waitForTimeout(600);
      await shot(page, "shelf-desktop", { fullPage: true });
    },
    page,
  );

  // ------------------------------------------------------------------------------
  console.log("\nAccounts");

  await test(
    "a new account that has to confirm its e-mail address is told so clearly",
    async () => {
      const context = await newContext();
      // This browser talks to a server on which new accounts have to confirm their address.
      await context.route(`${SERVER}/**`, (route) => route.continue({ url: route.request().url().replace(`:${SERVER_PORT}/`, `:${CONFIRM_PORT}/`) }));
      const fresh = account("Dora");
      const freshPage = await context.newPage();
      await signUp(freshPage, fresh);
      const notice = freshPage.getByTestId("confirm-notice");
      await notice.waitFor();
      const text = await notice.innerText();
      assert(text.includes("Confirm your e-mail address") && text.includes(fresh.email), `the notice says what to do: ${text}`);
      assert(freshPage.url().endsWith("/login"), "nobody is signed in yet");
      // The mail did not arrive: it can be asked for again.
      const resent = freshPage.waitForRequest((request) => request.url().includes("/auth/v1/resend") && request.method() === "POST");
      await notice.getByRole("button", { name: "Send the mail again" }).click();
      const resend = await resent;
      equal(JSON.parse(resend.postData()).email, fresh.email, "whose mail is sent again");
      equal(JSON.parse(resend.postData()).type, "signup", "which mail is sent again");
      equal((await resend.response()).status(), 200, "the server's answer to sending the mail again");
      equal(await freshPage.getByTestId("login-notice").innerText(), "The mail was sent again.", "the notice after sending again");
      // Trying to sign in before confirming gives the same clear notice, not a bare error.
      await freshPage.getByTestId("password").fill(fresh.password);
      await freshPage.getByTestId("submit").click();
      await notice.waitFor();
      equal(await freshPage.getByTestId("login-problem").count(), 0, "no scolding for an address that is not confirmed yet");
      assert(freshPage.url().endsWith("/login"), "still not signed in");
      // The link in the mail is clicked.
      await fetch(`${CONFIRM_SERVER}/auth/v1/dev/confirm`, { method: "POST", headers: { apikey: KEY, "Content-Type": "application/json" }, body: JSON.stringify({ email: fresh.email }) });
      await freshPage.getByTestId("submit").click();
      await freshPage.getByTestId("empty-library").waitFor();
      // The name typed in before confirming was kept for this moment.
      await untilVault(fresh, (v) => v.prefs?.profileName === "Dora", "the name given at sign-up");
      await freshPage.goto(`${WEB}/settings`);
      await freshPage.getByTestId("sign-out").click();
      await freshPage.getByTestId("login-form").waitFor();
      // Somebody signs up with an address that has an account already. Such a server does not
      // give away who has an account: it answers as if a mail went out, with nobody signed in.
      const again = await context.newPage();
      const answered = again.waitForResponse((response) => response.url().includes("/auth/v1/signup"));
      await signUp(again, { ...fresh, name: "Somebody Else", password: "another-password-9" });
      const answer = await answered;
      equal(answer.status(), 200, "the server's answer for an address that is taken");
      assert(!("access_token" in (await answer.json())), "that answer signs nobody in");
      await again.getByTestId("confirm-notice").waitFor();
      assert((await again.getByTestId("confirm-notice").innerText()).includes(fresh.email), "the same notice as for a new address");
      equal(await again.getByTestId("login-problem").count(), 0, "nothing is given away about the address");
      assert(again.url().endsWith("/login"), "and nobody is signed in");
      equal(await again.evaluate(() => Object.keys(localStorage).filter((key) => key.startsWith("shelfmark.auth")).length), 0, "no sign-in is kept in the browser");
      // The account is what it was: its password still opens it, and the name typed in by the other person is not taken over.
      await again.getByTestId("password").fill(fresh.password);
      await again.getByTestId("submit").click();
      await again.getByTestId("empty-library").waitFor();
      await waitSaved(again);
      equal((await vaultOf(fresh)).vault.prefs.profileName, "Dora", "the name of the account after somebody else tried to sign up with its address");
      await context.close();

      // A server that lets new accounts in at once says plainly that the address is taken.
      const plain = await newContext();
      const taken = await plain.newPage();
      await signUp(taken, { ...anna, password: "another-password-9" });
      equal(await taken.getByTestId("login-problem").innerText(), "There is an account for this address already. Sign in instead.", "an address that is taken");
      await plain.close();
    },
    null,
  );

  await test(
    "the link in a confirmation mail leads to a page of its own that says what happened, and Back does not play it again",
    async () => {
      const context = await newContext();
      // This browser talks to a server on which new accounts have to confirm their address.
      await context.route(`${SERVER}/**`, (route) => route.continue({ url: route.request().url().replace(`:${SERVER_PORT}/`, `:${CONFIRM_PORT}/`) }));
      const fay = account("Fay");
      const first = await context.newPage();
      // Signing up names the confirmation page as the place the link in the mail is to lead to.
      const asked = first.waitForRequest((request) => request.url().includes("/auth/v1/signup") && request.method() === "POST");
      await signUp(first, fay);
      equal(new URL((await asked).url()).searchParams.get("redirect_to"), `${WEB}/confirmed`, "where the confirmation mail is to lead");
      await first.getByTestId("confirm-notice").waitFor();
      // So does "send the mail again".
      const resent = first.waitForRequest((request) => request.url().includes("/auth/v1/resend") && request.method() === "POST");
      await first.getByTestId("confirm-notice").getByRole("button", { name: "Send the mail again" }).click();
      equal(new URL((await resent).url()).searchParams.get("redirect_to"), `${WEB}/confirmed`, "where the mail that is sent again is to lead");

      // The click in the mail: Supabase confirms the address and sends the browser to that page,
      // with a sign-in behind the "#". The stand-in hands out that address.
      const { link } = await (await post(CONFIRM_SERVER, "/auth/v1/dev/confirm", { email: fay.email, redirect_to: `${WEB}/confirmed` })).json();
      assert(link.startsWith(`${WEB}/confirmed#access_token=`) && link.endsWith("&type=signup"), `where the click in the mail leads: ${link.slice(0, 56)}`);
      const mail = await context.newPage();
      await watchForFrontPage(mail);
      // The reader was somewhere else before the click.
      await mail.goto(`${WEB}/imprint`);
      await mail.getByTestId("legal-imprint").waitFor();
      const before = await mail.evaluate(() => history.length);
      await mail.goto(link);
      const card = mail.getByTestId("confirmed-card");
      await card.waitFor();
      equal(await card.getAttribute("data-state"), "confirmed-in", "what the slip is about");
      equal(await mail.locator("h1").innerText(), "Your e-mail address is confirmed", "the headline");
      const words = await card.innerText();
      assert(words.includes(`You are signed in on this device, as ${fay.email}.`), `the slip says that this device is signed in: ${words}`);
      // The same page has to serve somebody who signed up in the Android app and opened the mail wherever it arrived.
      assert(words.includes("Did you create your account in the Android app?"), "the slip speaks to those who came from the app");
      assert(words.includes("Go back to the app. It signs you in by itself when you return. If it does not, tap “Sign in” there."), "and says what to do there");
      equal(await mail.getByTestId("confirmed-open").innerText(), "Open my shelf", "the one thing to do");
      equal(await mail.getByTestId("confirmed-sign-in").count(), 0, "sign-in buttons for somebody who is signed in");
      equal(await mail.locator(".receipt .leather").count(), 1, "primary actions on the slip");
      equal(mail.url(), `${WEB}/confirmed`, "nothing of the link stays in the address");
      equal(await mail.evaluate(() => history.length), before + 1, "entries in the history after the click in the mail");
      const seen = await frontPageSeen(mail);
      assert(seen.frames > 3, "the page was watched from its first frame");
      equal(seen.shown, 0, "frames in which the front page could be seen on the way");
      equal(seen.signIn, 0, "frames in which the sign-in page could be seen on the way");
      equal(await mail.evaluate(() => document.documentElement.dataset.world), "front", "the look of the page");
      equal(await mail.title(), "Your e-mail address is confirmed - Shelfmark", "the title of the page");
      deepAudit(await audit(mail), "confirmation page");
      await mail.waitForTimeout(400);
      await shot(mail, "confirmed-page");

      // Back leads to where the reader was before the click, not into the link again.
      await mail.goBack();
      await mail.getByTestId("legal-imprint").waitFor();
      equal(mail.url(), `${WEB}/imprint`, "where Back leads");
      // Forward again there is the page without its link: signed in, and nothing left to confirm.
      await mail.goForward();
      await card.waitFor();
      equal(mail.url(), `${WEB}/confirmed`, "the address going forward again");
      equal(await card.getAttribute("data-state"), "plain-in", "the slip without a link, signed in");
      equal(await mail.locator("h1").innerText(), "You are signed in", "its headline");
      assert((await card.innerText()).includes(`This device is signed in as ${fay.email}. There is nothing left to confirm.`), "what it says");
      equal(await mail.getByTestId("confirmed-app").count(), 0, "words about the app when no link was opened");

      // "Open my shelf" opens it, without the front page on the way. The shelf has no notice of its own any more.
      await mail.getByTestId("confirmed-open").click();
      await mail.getByTestId("empty-library").waitFor();
      equal(mail.url(), `${WEB}/`, "where the shelf is");
      assert(!(await mail.title()).includes("confirm"), `the title of the shelf says nothing of a confirmation: ${await mail.title()}`);
      equal((await frontPageSeen(mail)).shown, 0, "frames in which the front page could be seen on the way to the shelf");
      equal(await mail.getByTestId("confirmed-notice").count(), 0, "confirmation notices on the shelf");
      // The name given when signing up is put into the new library.
      await untilVault(fay, (v) => v.prefs?.profileName === "Fay", "the name given at sign-up");

      // The link clicked a second time. Supabase then says it is used up. Whoever is signed in is told so, and that they are.
      const twice = await context.newPage();
      await watchForFrontPage(twice);
      await twice.goto(`${WEB}/confirmed${USED_UP}`);
      const second = twice.getByTestId("confirmed-card");
      await second.waitFor();
      equal(await second.getAttribute("data-state"), "stale-in", "the slip after a used link, signed in");
      equal(await twice.locator("h1").innerText(), "This link does not work any more", "its headline");
      assert((await second.innerText()).includes(`It was used before, or it is too old. You are signed in on this device all the same, as ${fay.email}.`), "what it says");
      equal(await twice.getByTestId("confirmed-open").count(), 1, "the way to the shelf");
      equal(twice.url(), `${WEB}/confirmed`, "the address after a used link");
      equal((await frontPageSeen(twice)).signIn, 0, "frames in which the sign-in page could be seen");
      await context.close();
    },
    null,
  );

  await test(
    "a confirmation link that lands on the address of the site itself is taken on to the confirmation page, here in German on a phone",
    async () => {
      // An account made in the Android app: no browser has seen the website for it. Older versions
      // of the app name no page for the mail to lead to, so Supabase sends the click to the site itself.
      const hana = account("Hana");
      const made = await post(CONFIRM_SERVER, "/auth/v1/signup", { email: hana.email, password: hana.password });
      equal(made.status, 200, "Hana's account");
      assert(!("access_token" in (await made.json())), "nobody is signed in before the address is confirmed");
      const { link } = await (await post(CONFIRM_SERVER, "/auth/v1/dev/confirm", { email: hana.email, redirect_to: `${WEB}/` })).json();
      assert(link.startsWith(`${WEB}/#access_token=`) && link.endsWith("&type=signup"), `where the click in the mail leads: ${link.slice(0, 48)}`);

      const context = await newContext({ viewport: PHONE, locale: "de-CH" });
      await context.route(`${SERVER}/**`, (route) => route.continue({ url: route.request().url().replace(`:${SERVER_PORT}/`, `:${CONFIRM_PORT}/`) }));
      const mail = await context.newPage();
      await watchForFrontPage(mail);
      await mail.goto(`${WEB}/de/datenschutz`);
      await mail.getByTestId("legal-privacy").waitFor();
      const before = await mail.evaluate(() => history.length);
      await mail.goto(link);
      const card = mail.getByTestId("confirmed-card");
      await card.waitFor();
      equal(mail.url(), `${WEB}/confirmed`, "the address the reader ends up at");
      equal(await card.getAttribute("data-state"), "confirmed-in", "what the slip is about");
      equal(await mail.locator("h1").innerText(), "Deine E-Mail-Adresse ist bestätigt", "the headline, in the language of the browser");
      const words = await card.innerText();
      assert(words.includes(`Du bist auf diesem Gerät angemeldet, als ${hana.email}.`), `the slip says that this device is signed in: ${words}`);
      assert(words.includes("Hast du dein Konto in der Android-App erstellt?") && words.includes("Geh zurück in die App. Sie meldet dich von selbst an, sobald du zurückkommst. Falls nicht, tippe dort auf «Anmelden»."), "and what to do in the app");
      equal(await mail.getByTestId("confirmed-open").innerText(), "Mein Regal öffnen", "the one thing to do");
      equal(await mail.evaluate(() => document.documentElement.lang), "de", "the language the page says it is in");
      const seen = await frontPageSeen(mail);
      assert(seen.frames > 3, "the page was watched from its first frame");
      equal(seen.shown, 0, "frames in which the front page could be seen on the way");
      equal(seen.signIn, 0, "frames in which the sign-in page could be seen on the way");
      // The entry of the link was replaced, twice over: by the clean address, then by the confirmation page.
      equal(await mail.evaluate(() => history.length), before + 1, "entries in the history after the click in the mail");
      deepAudit(await audit(mail), "confirmation page on a phone, in German");
      await mail.waitForTimeout(400);
      await shot(mail, "confirmed-page-phone-de");
      // The other language is one tap away, as on the sign-in page.
      await mail.getByTestId("lang-en").click();
      equal(await mail.locator("h1").innerText(), "Your e-mail address is confirmed", "the headline in English");
      await mail.getByTestId("lang-de").click();
      // Back leads to where the reader was before the click, not into the link again.
      await mail.goBack();
      await mail.getByTestId("legal-privacy").waitFor();
      equal(mail.url(), `${WEB}/de/datenschutz`, "where Back leads");
      // A reload of the confirmation page finds no link either.
      await mail.goto(`${WEB}/confirmed`);
      await card.waitFor();
      equal(await card.getAttribute("data-state"), "plain-in", "the slip after the link is gone");
      await context.close();
    },
    null,
  );

  await test(
    "confirmed without a sign-in, a link that is used up, and the confirmation page opened by itself: each says what to do",
    async () => {
      const made = (type) => `#access_token=made.up.token&expires_in=3600&refresh_token=nothing&token_type=bearer&type=${type}`;
      // An account whose address is confirmed, to sign in with further down.
      const ida = account("Ida");
      equal((await post(SERVER, "/auth/v1/signup", { email: ida.email, password: ida.password })).status, 200, "Ida's account");

      // A confirmation link whose sign-in does not take. Supabase only hands such a link out
      // once the address is confirmed, so the page says so, and the way on is to sign in.
      const cold = await newContext();
      const lost = await cold.newPage();
      await watchForFrontPage(lost);
      await lost.goto(`${WEB}/confirmed${made("signup")}`);
      const lostCard = lost.getByTestId("confirmed-card");
      await lostCard.waitFor();
      equal(await lostCard.getAttribute("data-state"), "confirmed-out", "the slip after a confirmation without a sign-in");
      equal(await lost.locator("h1").innerText(), "Your e-mail address is confirmed", "the same headline");
      const lostWords = await lostCard.innerText();
      assert(lostWords.includes("You can sign in now, with your e-mail address and your password."), `what it says: ${lostWords}`);
      assert(lostWords.includes("Did you create your account in the Android app?") && lostWords.includes("Go back to the app."), "the same words about the app");
      equal(await lost.getByTestId("confirmed-sign-in").innerText(), "Sign in", "the one thing to do");
      equal(await lost.getByTestId("confirmed-open").count(), 0, "ways to a shelf for somebody who is not signed in");
      equal(lost.url(), `${WEB}/confirmed`, "nothing of the link stays in the address");
      equal((await frontPageSeen(lost)).signIn, 0, "frames in which the sign-in page could be seen");
      // The same link on the address of the site itself.
      const lostAtRoot = await cold.newPage();
      await watchForFrontPage(lostAtRoot);
      await lostAtRoot.goto(`${WEB}/${made("signup")}`);
      await lostAtRoot.getByTestId("confirmed-card").waitFor();
      equal(lostAtRoot.url(), `${WEB}/confirmed`, "where it is taken on to");
      equal(await lostAtRoot.getByTestId("confirmed-card").getAttribute("data-state"), "confirmed-out", "the slip");
      const lostSeen = await frontPageSeen(lostAtRoot);
      equal(lostSeen.shown, 0, "frames in which the front page could be seen on the way");
      equal(lostSeen.signIn, 0, "frames in which the sign-in page could be seen on the way");
      // "Sign in" leads to the sign-in page, which has nothing to add.
      await lostAtRoot.getByTestId("confirmed-sign-in").click();
      await lostAtRoot.getByTestId("login-form").waitFor();
      equal(lostAtRoot.url(), `${WEB}/login`, "where the button leads");
      equal(await lostAtRoot.getByTestId("login-notice").count(), 0, "notices on the sign-in page after the confirmation page said it all");
      await cold.close();

      // A link that does not work any more, in a browser where nobody is signed in.
      const elsewhere = await newContext();
      const stale = await elsewhere.newPage();
      await watchForFrontPage(stale);
      await stale.goto(`${WEB}/confirmed${USED_UP}`);
      const staleCard = stale.getByTestId("confirmed-card");
      await staleCard.waitFor();
      equal(await staleCard.getAttribute("data-state"), "stale-out", "the slip after a link that is used up");
      equal(await stale.locator("h1").innerText(), "This link does not work any more", "the headline");
      const staleWords = await staleCard.innerText();
      // What that usually means: it was used already, and then the address is confirmed.
      assert(staleWords.includes("Most of the time that means it was used already. Some mail programs open the links in a mail before you do, to check them. Your address is confirmed then, and you can sign in."), `what it usually means: ${staleWords}`);
      // And how to have the mail sent again.
      assert(staleWords.includes("If signing in tells you to confirm your address first, the link had grown too old instead. The sign-in page then offers to send the mail again."), "how to get the mail again");
      assert(staleWords.includes("Were you after a new password? Choose “Forgot the password?” on the sign-in page for a fresh mail."), "and what to do when the link was one for a password");
      assert(!staleWords.includes("Your e-mail address is confirmed"), "no claim that this address is confirmed");
      equal(await stale.getByTestId("confirmed-sign-in").innerText(), "Sign in", "the one thing to do");
      equal(await stale.locator(".receipt .leather").count(), 1, "primary actions on the slip");
      equal(await stale.locator(".receipt-stamp").count(), 0, "stamps on a slip that confirms nothing");
      equal(stale.url(), `${WEB}/confirmed`, "nothing of the link stays in the address");
      equal(await stale.title(), "This link does not work any more - Shelfmark", "the title of the page");
      deepAudit(await audit(stale), "confirmation page after a stale link");
      await stale.waitForTimeout(400);
      await shot(stale, "confirmed-stale");

      // The same on the address of the site itself, where a mail from an older app leads. Nobody sees the front page or the sign-in page on the way.
      const staleAtRoot = await elsewhere.newPage();
      await watchForFrontPage(staleAtRoot);
      await staleAtRoot.goto(`${WEB}/privacy`);
      await staleAtRoot.getByTestId("legal-privacy").waitFor();
      await staleAtRoot.goto(`${WEB}/${USED_UP}`);
      await staleAtRoot.getByTestId("confirmed-card").waitFor();
      equal(staleAtRoot.url(), `${WEB}/confirmed`, "where a stale link on the address of the site is taken on to");
      equal(await staleAtRoot.getByTestId("confirmed-card").getAttribute("data-state"), "stale-out", "the slip");
      const staleSeen = await frontPageSeen(staleAtRoot);
      assert(staleSeen.frames > 3, "the page was watched from its first frame");
      equal(staleSeen.shown, 0, "frames in which the front page could be seen on the way");
      equal(staleSeen.signIn, 0, "frames in which the sign-in page could be seen on the way");
      await staleAtRoot.goBack();
      await staleAtRoot.getByTestId("legal-privacy").waitFor();
      equal(staleAtRoot.url(), `${WEB}/privacy`, "where Back leads after a stale link");
      // Some versions of the server say it behind the "?" as well. Nothing of that stays either.
      await staleAtRoot.goto(`${WEB}/?error=access_denied&error_code=otp_expired&error_description=Email+link+is+invalid+or+has+expired${USED_UP}`);
      await staleAtRoot.getByTestId("confirmed-card").waitFor();
      equal(staleAtRoot.url(), `${WEB}/confirmed`, "the address after a failure that was said twice");
      // "The address is confirmed then, and you can sign in": it is, so that works.
      await staleAtRoot.getByTestId("confirmed-sign-in").click();
      await staleAtRoot.getByTestId("login-form").waitFor();
      equal(await staleAtRoot.getByTestId("login-notice").count(), 0, "notices on the sign-in page");
      await staleAtRoot.getByTestId("email").fill(ida.email);
      await staleAtRoot.getByTestId("password").fill(ida.password);
      await staleAtRoot.getByTestId("submit").click();
      await staleAtRoot.getByTestId("empty-library").waitFor();
      equal(await staleAtRoot.getByTestId("confirmed-notice").count(), 0, "confirmation notices after an ordinary sign-in");

      // Opened without any link, by somebody who is signed in: it says so and offers the shelf.
      const direct = await elsewhere.newPage();
      await direct.goto(`${WEB}/confirmed`);
      const directCard = direct.getByTestId("confirmed-card");
      await directCard.waitFor();
      equal(await directCard.getAttribute("data-state"), "plain-in", "the slip without a link, signed in");
      equal(await direct.locator("h1").innerText(), "You are signed in", "its headline");
      assert((await directCard.innerText()).includes(`This device is signed in as ${ida.email}.`), "who is signed in");
      await direct.getByTestId("confirmed-open").click();
      await direct.getByTestId("empty-library").waitFor();
      await elsewhere.close();

      // Opened without any link, by a visitor: a few neutral words and the way to sign in.
      const nobody = await newContext();
      const visitor = await nobody.newPage();
      await watchForFrontPage(visitor);
      await visitor.goto(`${WEB}/confirmed`);
      const plainCard = visitor.getByTestId("confirmed-card");
      await plainCard.waitFor();
      equal(await plainCard.getAttribute("data-state"), "plain-out", "the slip without a link, signed out");
      equal(await visitor.locator("h1").innerText(), "Confirming your e-mail address", "its headline");
      assert((await plainCard.innerText()).includes("The link in the confirmation mail leads to this page. Opened without it, there is nothing to confirm here. If you have an account already, sign in."), "what it says");
      equal(await visitor.getByTestId("confirmed-app").count(), 0, "words about the app when no link was opened");
      equal(await visitor.locator(".receipt-stamp").count(), 0, "stamps on a slip that confirms nothing");
      equal(visitor.url(), `${WEB}/confirmed`, "a visitor is not sent away from it");
      equal((await frontPageSeen(visitor)).signIn, 0, "frames in which the sign-in page could be seen");
      deepAudit(await audit(visitor), "confirmation page opened by itself");
      await visitor.getByTestId("confirmed-sign-in").click();
      await visitor.getByTestId("login-form").waitFor();
      await nobody.close();

      // A link that was simply too old: the address is not confirmed, the sign-in is refused, and
      // the sign-in page offers to send the mail again, as the confirmation page said it would.
      const waiting = await newContext();
      await waiting.route(`${SERVER}/**`, (route) => route.continue({ url: route.request().url().replace(`:${SERVER_PORT}/`, `:${CONFIRM_PORT}/`) }));
      const jo = account("Jo");
      equal((await post(CONFIRM_SERVER, "/auth/v1/signup", { email: jo.email, password: jo.password })).status, 200, "Jo's account");
      const late = await waiting.newPage();
      await late.goto(`${WEB}/${USED_UP}`);
      await late.getByTestId("confirmed-sign-in").click();
      await late.getByTestId("email").fill(jo.email);
      await late.getByTestId("password").fill(jo.password);
      await late.getByTestId("submit").click();
      const offer = late.getByTestId("confirm-notice");
      await offer.waitFor();
      assert((await offer.innerText()).includes("Confirm your e-mail address"), "the sign-in page says that the address is not confirmed");
      const resent = late.waitForRequest((request) => request.url().includes("/auth/v1/resend") && request.method() === "POST");
      await offer.getByRole("button", { name: "Send the mail again" }).click();
      const resend = await resent;
      equal(JSON.parse(resend.postData()).email, jo.email, "whose mail is sent again");
      equal(new URL(resend.url()).searchParams.get("redirect_to"), `${WEB}/confirmed`, "where that mail is to lead");
      await waiting.close();
    },
    null,
  );

  await test(
    "the other links a mail can carry keep their ways, and none of them ends in silence",
    async () => {
      const made = (type) => `#access_token=made.up.token&expires_in=3600&refresh_token=nothing&token_type=bearer&type=${type}`;
      const kim = account("Kim");
      equal((await post(SERVER, "/auth/v1/signup", { email: kim.email, password: kim.password })).status, 200, "Kim's account");
      // Links whose sign-in does not take: the sign-in page says what became of them.
      const cold = await newContext();
      const change = await cold.newPage();
      await watchForFrontPage(change);
      await change.goto(`${WEB}/${made("email_change")}`);
      equal(await change.getByTestId("login-notice").innerText(), "Your new e-mail address is confirmed. Sign in with it.", "a change of address without a sign-in");
      equal((await frontPageSeen(change)).shown, 0, "frames in which the front page could be seen on the way to the sign-in page");
      equal(change.url(), `${WEB}/login`, "nothing of the link stays in the address");
      const half = await cold.newPage();
      await half.goto(`${WEB}/#message=Confirmation+link+accepted.+Please+proceed+to+confirm+link+sent+to+the+other+email`);
      equal(await half.getByTestId("login-notice").innerText(), "That link was accepted. One step is left: open the link in the mail that went to your other address.", "the first half of a change of address");
      const magic = await cold.newPage();
      await magic.goto(`${WEB}/${made("magiclink")}`);
      equal(await magic.getByTestId("login-notice").innerText(), FRONT_LINK_FAILED, "a sign-in link that did not work");
      equal(await magic.getByTestId("confirmed-card").count(), 0, "confirmation pages for a link that confirms nothing");
      await cold.close();

      // The same kinds with a sign-in that does take, as the stand-in hands them out for Kim.
      const working = async (type) => (await (await post(SERVER, "/auth/v1/dev/recovery", { email: kim.email, redirect_to: `${WEB}/` })).json()).link.replace("type=recovery", `type=${type}`);
      const warm = await newContext();
      const signedIn = await warm.newPage();
      await signedIn.goto(`${WEB}/imprint`);
      await signedIn.goto(await working("magiclink"));
      await signedIn.getByTestId("empty-library").waitFor();
      await signedIn.getByText("You are signed in.", { exact: true }).waitFor();
      equal(signedIn.url(), `${WEB}/`, "the sign-in does not stay in the address");
      equal(await signedIn.getByTestId("confirmed-card").count(), 0, "confirmation pages after a plain sign-in link");
      // No link of any kind is played again by the Back button.
      await signedIn.goBack();
      await signedIn.getByTestId("legal-imprint").waitFor();
      equal(signedIn.url(), `${WEB}/imprint`, "where Back leads after a sign-in link");
      await warm.close();
      const moved = await newContext();
      const newAddress = await moved.newPage();
      await newAddress.goto(await working("email_change"));
      await newAddress.getByText("Your new e-mail address is confirmed.", { exact: true }).waitFor();
      await moved.close();
      // Somebody invited has no password yet, so they are taken to choose one.
      const invited = await newContext();
      const guest = await invited.newPage();
      await guest.goto(await working("invite"));
      await guest.getByTestId("new-password").waitFor();
      assert(guest.url().startsWith(`${WEB}/reset`), `where an invitation leads: ${guest.url()}`);
      await invited.close();
    },
    null,
  );

  await test(
    "the imprint and the privacy notice: plain pages in two languages that name who answers and talk to nobody",
    async () => {
      // What the server sends, before any script runs: the whole text.
      const drawn = {
        "/imprint": [
          "<title>Imprint - Shelfmark</title>",
          "private, non-commercial project and open source under the MIT licence",
          'href="https://github.com/TRGamer-tech/shelfmark"',
          'href="mailto:martin@schmidtbit.ch"',
          "Whoever is named under Contact answers for what this website says.",
          "Open Library, Google Books, Apple Books, lobid, the German National Library, K10plus and swisscovery",
          "can be incomplete or wrong",
          'href="/privacy"',
        ],
        "/privacy": [
          "<title>Privacy notice - Shelfmark</title>",
          "As of 2 January 2027",
          'href="mailto:martin@schmidtbit.ch"',
          "Vercel (Vercel Inc., USA)",
          "Shelfmark itself sets no cookies.",
          "Supabase (Supabase Inc., USA)",
          "to 7 catalogues: Open Library, Google Books, Apple Books, lobid, the German National Library, K10plus and swisscovery",
          "GitHub (GitHub Inc., USA)",
          "Infomaniak (Infomaniak Network SA, Switzerland), where the mail of this website is hosted, delivers them.",
          "According to Google, ML Kit sends usage and diagnostic figures about itself to Google.",
          "Federal Data Protection and Information Commissioner (FDPIC)",
          "General Data Protection Regulation of the EU (GDPR)",
          'href="/imprint"',
        ],
        "/de/impressum": ["<title>Impressum - Shelfmark</title>", "privates, nicht kommerzielles Projekt und Open Source unter der MIT-Lizenz", 'href="mailto:martin@schmidtbit.ch"', "Deutsche Nationalbibliothek", 'href="/de/datenschutz"'],
        "/de/datenschutz": [
          "<title>Datenschutzerklärung - Shelfmark</title>",
          "Stand: 2. Januar 2027",
          "Shelfmark selbst setzt keine Cookies.",
          "an 7 Kataloge: Open Library, Google Books, Apple Books, lobid, Deutsche Nationalbibliothek, K10plus und swisscovery",
          "Laut Google sendet das ML Kit Nutzungs- und Diagnosezahlen über sich selbst an Google.",
          "Infomaniak (Infomaniak Network SA, Schweiz), wo die Mails dieser Website liegen, stellt sie zu.",
          "Eidgenössischen Datenschutz- und Öffentlichkeitsbeauftragten (EDÖB)",
          "Datenschutz-Grundverordnung der EU (DSGVO)",
          'href="/de/impressum"',
        ],
        // Google Play links to these two: how to delete an account, without the app.
        "/delete-account": ["<title>Delete your account - Shelfmark</title>", "tap “Delete account”", 'href="/login"', 'href="mailto:martin@schmidtbit.ch"', "every cover photo you uploaded", 'href="/privacy"'],
        "/de/konto-entfernen": ["<title>Konto löschen - Shelfmark</title>", "tippe auf «Konto löschen»", 'href="/login"', 'href="mailto:martin@schmidtbit.ch"', "alle Cover-Fotos, die du hochgeladen hast", 'href="/de/datenschutz"'],
        // What has no place among friends. An account comes with it, and the app leads here as well.
        "/rules": ["<title>House rules - Shelfmark</title>", "With an account you accept them.", "What has no place here", "Pretending to be somebody else.", "Blocking somebody", "Reporting something", 'href="mailto:martin@schmidtbit.ch"', 'href="/privacy"'],
        "/de/regeln": ["<title>Hausregeln - Shelfmark</title>", "Mit einem Konto nimmst du sie an.", "Was hier nichts verloren hat", "Sich als jemand anderes ausgeben.", "Jemanden blockieren", "Etwas melden", 'href="mailto:martin@schmidtbit.ch"', 'href="/de/datenschutz"'],
      };
      for (const base of [WEB, PLAIN]) {
        for (const [path, parts] of Object.entries(drawn)) {
          const answer = await fetch(`${base}${path}`);
          equal(answer.status, 200, `the answer of the server for ${base}${path}`);
          const html = (await answer.text()).replaceAll("&#x27;", "'");
          for (const part of parts) assert(html.includes(part), `${base}${path} as the server sends it holds: ${part}`);
          // Name and postal address are not filled in yet, so none is shown, and none is made up.
          assert(!html.includes('data-testid="operator-line"'), `${path} shows no name or postal address`);
          equal(answer.headers.get("set-cookie"), null, `cookies the server sets with ${path}`);
        }
      }
      // Each page names its other language to search engines.
      const english = await (await fetch(`${WEB}/privacy`)).text();
      // Every page carries the icon of the app: for a tab, for a start page, and for a home screen.
      for (const [icon, link] of [["/icon-small.png", 'rel="icon" href="/icon-small.png"'], ["/icon.png", 'rel="icon" href="/icon.png"'], ["/apple-icon.png", 'rel="apple-touch-icon" href="/apple-icon.png"']]) {
        const answer = await fetch(`${WEB}${icon}`);
        equal(`${answer.status} ${answer.headers.get("content-type")}`, "200 image/png", icon);
        assert(english.includes(link), `the page names ${icon}`);
      }
      assert(/<link rel="alternate" hrefLang="de" href="[^"]*\/de\/datenschutz"/i.test(english), "the German notice is named as the other language");

      // Somebody opens the privacy notice from a link, in a browser that has never seen the site.
      const context = await newContext({ peeps: true });
      const page = await context.newPage();
      const asked = [];
      page.on("request", (request) => asked.push(request.url()));
      await page.goto(`${WEB}/privacy`);
      await page.getByTestId("legal-privacy").waitFor();
      equal(await page.locator("h1").innerText(), "Privacy notice", "the headline");
      equal(await page.getByTestId("as-of").innerText(), "As of 2 January 2027", "the day the notice is from");
      equal(await page.getByTestId("operator").innerText(), "E-mail: martin@schmidtbit.ch", "who answers, as far as it is filled in");
      equal(await page.evaluate(() => document.documentElement.lang), "en", "the language the page says it is in");
      equal(await page.evaluate(() => document.documentElement.dataset.world), "front", "the look of the page");
      // It is organised by the reader's questions, and each of them is a way into the text.
      const questions = await page.locator(".legal-contents a").allInnerTexts();
      equal(questions.length, 12, "questions the notice answers");
      equal(questions.join(" | "), (await page.locator(".sheet h2").allInnerTexts()).join(" | "), "the list of questions is the list of sections");
      for (const question of ["What happens when I just look at this website?", "What does the website keep in my browser?", "What do friends see?", "What is kept when I lend or borrow a book?", "What about the Android app?", "How long is it kept, and how do I delete it?", "What are my rights?"]) {
        assert(questions.includes(question), `the notice answers: ${question}`);
      }
      deepAudit(await audit(page), "privacy notice");
      await page.waitForTimeout(300);
      await shot(page, "privacy", { fullPage: true, animations: "disabled" });
      await page.getByRole("link", { name: "What do friends see?" }).click();
      equal(page.url(), `${WEB}/privacy#friends`, "where a question leads");
      const topOf = () => page.locator("#friends").evaluate((section) => section.getBoundingClientRect().top);
      await until(async () => (await topOf()) >= 0 && (await topOf()) < 200, "the answer comes to the top of the window");
      // The page is what it says: it talks to nobody but the site, and leaves nothing behind.
      await page.waitForTimeout(600);
      const elsewhere = asked.filter((url) => !url.startsWith(`${WEB}/`));
      equal(elsewhere.join(" "), "", "requests the privacy notice sent anywhere but to the site");
      equal(await page.evaluate(() => Object.keys(localStorage).join(" ") + Object.keys(sessionStorage).join(" ")), "", "what reading the notice leaves in the browser");
      equal((await context.cookies()).length, 0, "cookies after reading the notice");

      // The language switch leads to the same page in the other language, and remembers the choice.
      await page.getByTestId("front-lang-de").click();
      await page.getByTestId("legal-privacy").waitFor();
      equal(page.url(), `${WEB}/de/datenschutz`, "the address of the German notice");
      equal((await page.locator("h1").innerText()).replaceAll(String.fromCharCode(0xad), ""), "Datenschutzerklärung", "its headline");
      equal(await page.getByTestId("as-of").innerText(), "Stand: 2. Januar 2027", "the day, in German");
      equal(await page.getByTestId("operator").innerText(), "E-Mail: martin@schmidtbit.ch", "who answers");
      equal(await page.evaluate(() => document.documentElement.lang), "de", "the language the page says it is in");
      equal(await page.evaluate(() => localStorage.getItem("shelfmark.lang")), "de", "the choice of language is remembered");
      equal(await page.locator(".legal-contents a").count(), 12, "questions the German notice answers");
      deepAudit(await audit(page), "privacy notice in German");
      await page.waitForTimeout(300);
      await shot(page, "privacy-de", { fullPage: true, animations: "disabled" });
      // From the notice to the imprint and back, staying in the language.
      await page.locator(".front-foot").getByTestId("link-imprint").click();
      await page.getByTestId("legal-imprint").waitFor();
      equal(page.url(), `${WEB}/de/impressum`, "the address of the German imprint");
      equal(await page.locator("h1").innerText(), "Impressum", "its headline");
      await page.getByTestId("front-lang-en").click();
      await page.getByTestId("legal-imprint").waitFor();
      equal(page.url(), `${WEB}/imprint`, "the address of the English imprint");
      equal(await page.locator("h1").innerText(), "Imprint", "its headline");
      const imprint = await page.locator(".sheet").innerText();
      for (const part of ["What Shelfmark is", "Contact", "E-mail: martin@schmidtbit.ch", "Who answers for the content", "Book data and covers", "github.com/TRGamer-tech/shelfmark"]) assert(imprint.includes(part), `the imprint holds: ${part}`);
      equal(await page.getByTestId("operator-line").count(), 0, "lines with a name or a postal address while none is filled in");
      equal(await page.locator(".legal-contents").count(), 0, "lists of questions on a page that short");
      deepAudit(await audit(page), "imprint");
      await page.waitForTimeout(300);
      await shot(page, "imprint");
      // From there to the house rules, in both languages, and on to the notice. No page leads to itself.
      await page.locator(".front-foot").getByTestId("link-rules").click();
      await page.getByTestId("legal-rules").waitFor();
      equal(page.url(), `${WEB}/rules`, "the address of the house rules");
      equal(await page.locator("h1").innerText(), "House rules", "their headline");
      equal(await page.getByTestId("as-of").count(), 0, "a day on the house rules: only the notice has one");
      equal(await page.locator(".front-foot").getByTestId("link-rules").count(), 0, "links from the house rules to themselves");
      equal((await page.locator(".sheet h2").allInnerTexts()).join(" | "), "What has no place here | Blocking somebody | Reporting something", "what they are about");
      deepAudit(await audit(page), "house rules");
      await page.waitForTimeout(300);
      await shot(page, "rules", { fullPage: true });
      await page.getByTestId("front-lang-de").click();
      await page.getByTestId("legal-rules").waitFor();
      equal(page.url(), `${WEB}/de/regeln`, "the address of the German house rules");
      equal(await page.locator("h1").innerText(), "Hausregeln", "their headline");
      await page.getByTestId("front-lang-en").click();
      await page.getByTestId("legal-rules").waitFor();
      await page.locator(".front-foot").getByTestId("link-privacy").click();
      await page.getByTestId("legal-privacy").waitFor();
      equal(page.url(), `${WEB}/privacy`, "the house rules lead to the notice");
      await page.locator(".front-foot").getByTestId("link-imprint").click();
      await page.getByTestId("legal-imprint").waitFor();
      await page.getByRole("link", { name: "privacy notice" }).click();
      await page.getByTestId("legal-privacy").waitFor();
      equal(page.url(), `${WEB}/privacy`, "the imprint leads to the notice");
      // The name at the top leads out to the front page.
      await page.getByRole("link", { name: "Shelfmark", exact: true }).click();
      await page.getByTestId("landing").waitFor();
      equal((await context.cookies()).length, 0, "cookies after all of this");
      await context.close();

      // On a phone, in both languages: nothing is wider than the window, the long German word included.
      const phone = await newContext({ viewport: PHONE });
      const small = await phone.newPage();
      for (const path of ["/privacy", "/de/datenschutz", "/imprint", "/de/impressum", "/rules", "/de/regeln", "/delete-account", "/de/konto-entfernen"]) {
        await small.goto(`${WEB}${path}`);
        await small.locator(".sheet").waitFor();
        deepAudit(await audit(small), `${path} on a phone`);
        if (path === "/de/regeln") await shot(small, "rules-de-phone", { fullPage: true });
      }
      await shot(small, "delete-account-phone", { fullPage: true });
      await small.goto(`${WEB}/de/datenschutz`);
      await small.waitForTimeout(300);
      await shot(small, "privacy-de-phone");
      await phone.close();

      // Without scripts the text is all there, in the look of the page.
      const plain = await browser.newContext({ viewport: DESKTOP, javaScriptEnabled: false });
      const still = await plain.newPage();
      await still.goto(`${WEB}/de/datenschutz`);
      assert(await still.locator(".sheet h2").first().isVisible(), "the text can be read without scripts");
      equal(await still.locator(".sheet section").count(), 12, "sections of the notice without scripts");
      equal(await still.locator(".legal").evaluate((element) => getComputedStyle(element).backgroundColor), "rgb(42, 29, 23)", "the dark wood of the room, without scripts");
      equal(await still.locator(".legal").getAttribute("lang"), "de", "the language of the text is said without scripts as well");
      await plain.close();
    },
    null,
  );

  await test(
    "the imprint, the privacy notice and the house rules are one step away from the front page, the sign-in page, the sign-up form, the settings and every page before the sign-in",
    async () => {
      const context = await newContext();
      const page = await context.newPage();
      const footOf = async (scope) => (await Promise.all(["imprint", "privacy", "rules"].map((kind) => page.locator(scope).getByTestId(`link-${kind}`).getAttribute("href")))).join(" ");
      // The foot of the front page, in each language.
      await page.goto(`${WEB}/`);
      await page.getByTestId("landing").waitFor();
      equal(await footOf(".front-foot"), "/imprint /privacy /rules", "the foot of the front page");
      equal(await page.locator(".front-foot").getByTestId("link-imprint").innerText(), "Imprint", "the word for the imprint");
      equal(await page.locator(".front-foot").getByTestId("link-privacy").innerText(), "Privacy", "the word for the privacy notice");
      equal(await page.locator(".front-foot").getByTestId("link-rules").innerText(), "House rules", "the word for the house rules");
      await page.goto(`${WEB}/de`);
      await page.getByTestId("landing").waitFor();
      equal(await footOf(".front-foot"), "/de/impressum /de/datenschutz /de/regeln", "the foot of the German front page");
      equal(await page.locator(".front-foot").getByTestId("link-privacy").innerText(), "Datenschutz", "the German word for the privacy notice");
      await page.locator(".front-foot").getByTestId("link-imprint").click();
      await page.getByTestId("legal-imprint").waitFor();
      equal(page.url(), `${WEB}/de/impressum`, "where the foot of the German front page leads");

      // The foot of the sign-in page, of the page for a new password, of the confirmation page and of a page that does not exist.
      await page.goto(`${WEB}/login?lang=en`);
      await page.getByTestId("login-form").waitFor();
      equal(await footOf(".desk-foot"), "/imprint /privacy /rules", "the foot of the sign-in page");
      for (const [path, mark] of [
        ["/reset", "reset-box"],
        ["/confirmed", "confirmed-card"],
        ["/no/such/page", "not-found"],
      ]) {
        await page.goto(`${WEB}${path}`);
        await page.getByTestId(mark).waitFor();
        equal(await footOf(".desk-foot"), "/imprint /privacy /rules", `the foot of ${path}`);
      }
      await page.goto(`${WEB}/login`);
      await page.locator(".desk-foot").getByTestId("link-imprint").click();
      await page.getByTestId("legal-imprint").waitFor();
      equal(page.url(), `${WEB}/imprint`, "where the foot of the sign-in page leads");
      await page.goBack();
      await page.getByTestId("login-form").waitFor();

      // The form for a new account says in one sentence what an account stores, with the way to the notice. No box to tick.
      equal((await page.getByTestId("signup-privacy").count()) + (await page.getByTestId("rulesLink").count()), 0, "the sentences are for those who create an account");
      await page.getByTestId("mode-up").click();
      const typed = `leo.${stamp}@example.org`;
      await page.getByTestId("email").fill(typed);
      await page.getByTestId("password").fill("not-sent-anywhere-1");
      equal(await page.getByTestId("signup-privacy").innerText(), "Creating an account stores your e-mail address and your library on the server. The privacy notice says what exactly.", "the sentence on the form for a new account");
      equal(await page.getByTestId("signup-privacy-link").getAttribute("href"), "/privacy", "where its link leads");
      // Next to it the house rules, which come with the account.
      equal(await page.getByTestId("rules-line").innerText(), "With an account you accept the house rules. They say what has no place among friends. Read the house rules", "the sentence about the house rules");
      equal(await page.getByTestId("rulesLink").getAttribute("href"), "/rules", "where its link leads");
      equal(await page.locator('[data-testid="login-form"] input[type="checkbox"]').count(), 0, "boxes to tick on the form");
      deepAudit(await audit(page), "form for a new account");
      await page.waitForTimeout(300);
      await shot(page, "signup-privacy-line");
      // The notice opens next to the form, so that what was typed in is still there afterwards.
      const [notice] = await Promise.all([context.waitForEvent("page"), page.getByTestId("signup-privacy-link").click()]);
      await notice.getByTestId("legal-privacy").waitFor();
      equal(notice.url(), `${WEB}/privacy`, "the page the sentence leads to");
      await notice.close();
      const [rules] = await Promise.all([context.waitForEvent("page"), page.getByTestId("rulesLink").click()]);
      await rules.getByTestId("legal-rules").waitFor();
      equal(rules.url(), `${WEB}/rules`, "the page the sentence about the house rules leads to");
      await rules.close();
      equal(await page.getByTestId("email").inputValue(), typed, "the address typed in before reading the notice");
      equal(await page.getByTestId("password").inputValue(), "not-sent-anywhere-1", "the password typed in before reading the notice");
      // In German the sentence and every link lead to the German pages.
      await page.getByTestId("lang-de").click();
      equal(await page.getByTestId("signup-privacy").innerText(), "Mit einem Konto werden deine E-Mail-Adresse und deine Bibliothek auf dem Server gespeichert. Was genau, steht in der Datenschutzerklärung.", "the sentence in German");
      equal(await page.getByTestId("signup-privacy-link").getAttribute("href"), "/de/datenschutz", "where its link leads in German");
      equal(await page.getByTestId("rules-line").innerText(), "Mit dem Konto nimmst du die Hausregeln an. Sie sagen, was unter Freunden nichts verloren hat. Hausregeln lesen", "the sentence about the house rules in German");
      equal(await page.getByTestId("rulesLink").getAttribute("href"), "/de/regeln", "where its link leads in German");
      equal(await footOf(".desk-foot"), "/de/impressum /de/datenschutz /de/regeln", "the foot of the German sign-in page");
      equal(await page.locator(".desk-foot").getByTestId("link-imprint").innerText(), "Impressum", "the German word for the imprint");
      await page.getByTestId("lang-en").click();

      // The settings of the library end with the same three links. From there the name at the top leads back to the shelf.
      const max = account("Max");
      equal((await post(SERVER, "/auth/v1/signup", { email: max.email, password: max.password })).status, 200, "Max's account");
      await signInOnPage(page, max);
      await page.getByTestId("empty-library").waitFor();
      await page.goto(`${WEB}/settings`);
      await page.getByTestId("settings-page").waitFor();
      equal(await footOf('[data-testid="legal-row"]'), "/imprint /privacy /rules", "the last row of the settings");
      equal(await page.getByTestId("legal-row").evaluate((row) => row.parentElement === Array.from(document.querySelectorAll('[data-testid="settings-page"] .paper-slip')).at(-1) && row.nextElementSibling === null), true, "the row stands at the end of the settings");
      await page.getByTestId("legal-row").getByTestId("link-privacy").click();
      await page.getByTestId("legal-privacy").waitFor();
      equal(page.url(), `${WEB}/privacy`, "where the settings lead");
      await watchForFrontPage(page);
      await page.getByRole("link", { name: "Shelfmark", exact: true }).click();
      await page.getByTestId("empty-library").waitFor();
      equal((await frontPageSeen(page)).shown, 0, "frames in which the front page could be seen on the way back to the shelf");
      // Signed in and after all of that: still no cookie.
      equal((await context.cookies()).length, 0, "cookies after signing in and looking around");
      await context.close();
    },
    null,
  );

  await test(
    "an address that leads nowhere says so, to a visitor and to somebody signed in",
    async () => {
      const context = await newContext();
      const visitor = await context.newPage();
      const answer = await visitor.goto(`${WEB}/no/such/page`);
      equal(answer.status(), 404, "the answer of the server for a page that does not exist");
      await visitor.getByTestId("not-found").waitFor();
      equal(await visitor.locator("h1").innerText(), "Nothing stands here.", "the headline");
      // The books on its shelf spell out what happened.
      const spines = visitor.locator('[data-testid="not-found"] .spine');
      await spines.first().waitFor();
      equal((await spines.evaluateAll((all) => all.map((spine) => spine.getAttribute("aria-label")))).join(" "), "This page is out on loan", "what the spines say, read along the shelf");
      assert((await visitor.getByTestId("not-found").innerText()).includes("a gap on the shelf"), "the words under it");
      equal(visitor.url(), `${WEB}/no/such/page`, "nobody is sent to the sign-in page for a page that does not exist");
      deepAudit(await audit(visitor), "missing page");
      await visitor.waitForTimeout(900);
      await shot(visitor, "not-found");
      await visitor.getByRole("link", { name: "To the entrance" }).click();
      await visitor.getByTestId("landing").waitFor();
      await context.close();
      // Somebody signed in gets the same page, and the way out leads to their shelf.
      const tab = await annaContext.newPage();
      await tab.goto(`${WEB}/no/such/page`);
      await tab.getByTestId("not-found").waitFor();
      await tab.getByRole("link", { name: "To the entrance" }).click();
      await tab.getByTestId("greeting").waitFor();
      await tab.close();
    },
    null,
  );

  await test(
    "forgot the password: the link in the mail sets a new one, and only the new one signs in",
    async () => {
      // Erin has an account and no idea what its password was.
      const erin = account("Erin");
      const post = (path, body) => fetch(`${SERVER}${path}`, { method: "POST", headers: { apikey: KEY, "Content-Type": "application/json" }, body: JSON.stringify(body) });
      equal((await post("/auth/v1/signup", { email: erin.email, password: erin.password })).status, 200, "Erin's account");
      // What the stand-in server hands out is the address the link in the mail ends up at.
      const linkTo = async (target) => (await (await post("/auth/v1/dev/recovery", { email: erin.email, redirect_to: target })).json()).link;
      const refused = async (password) => {
        try {
          await signIn(erin.email, password);
          return false;
        } catch {
          return true;
        }
      };

      const context = await newContext();
      const visitor = await context.newPage();
      await visitor.goto(`${WEB}/login`);
      await visitor.getByTestId("forgot").click();
      await visitor.getByTestId("email").fill(erin.email);
      const asked = visitor.waitForRequest((request) => request.url().includes("/auth/v1/recover") && request.method() === "POST");
      await visitor.getByTestId("submit").click();
      const request = await asked;
      // The link in the mail is to lead to the page of this site that sets the new password.
      assert(decodeURIComponent(request.url()).includes(`redirect_to=${WEB}/reset`), `where the link will lead: ${request.url()}`);
      equal(JSON.parse(request.postData()).email, erin.email, "whose password");
      equal(await visitor.getByTestId("login-notice").innerText(), "If there is an account with this address, a mail with a link for a new password is on its way.", "the notice");
      // That page opened without a link says so in words, with a way back.
      await visitor.goto(`${WEB}/reset`);
      await visitor.getByTestId("reset-invalid").waitFor();
      await visitor.getByRole("link", { name: "Back to signing in" }).click();
      await visitor.getByTestId("login-form").waitFor();

      // The link is opened, in a tab of its own as a mail program does.
      const link = await linkTo(`${WEB}/reset`);
      assert(link.startsWith(`${WEB}/reset#access_token=`) && link.includes("type=recovery"), `the link in the mail: ${link.slice(0, 60)}`);
      const mail = await context.newPage();
      await mail.goto(link);
      await mail.getByTestId("new-password").waitFor();
      assert((await mail.getByTestId("reset-box").innerText()).includes(erin.email), "the page says whose password is set");
      assert(!mail.url().includes("access_token"), `the sign-in does not stay in the address: ${mail.url()}`);
      await mail.getByTestId("new-password").fill("short");
      assert(await mail.getByTestId("reset-save").isDisabled(), "a password that is too short cannot be saved");
      const first = "a-new-password-1";
      const changed = mail.waitForResponse((response) => response.url().endsWith("/auth/v1/user") && response.request().method() === "PUT");
      await mail.getByTestId("new-password").fill(first);
      await mail.getByTestId("reset-save").click();
      const change = await changed;
      equal(change.status(), 200, "the server's answer to the new password");
      equal(JSON.parse(change.request().postData()).password, first, "the new password is what was sent");
      await mail.getByTestId("reset-done").waitFor();
      await mail.getByRole("link", { name: "To the shelf" }).click();
      await mail.getByTestId("empty-library").waitFor();

      // Signed out again, the old password is refused and the new one opens the account.
      await mail.goto(`${WEB}/settings`);
      await mail.getByTestId("sign-out").click();
      await mail.getByTestId("login-form").waitFor();
      await mail.getByTestId("email").fill(erin.email);
      await mail.getByTestId("password").fill(erin.password);
      await mail.getByTestId("submit").click();
      equal(await mail.getByTestId("login-problem").innerText(), "E-mail or password is not right.", "the old password after it was replaced");
      assert(mail.url().endsWith("/login"), "the old password signs nobody in");
      await mail.getByTestId("password").fill(first);
      await mail.getByTestId("submit").click();
      await mail.getByTestId("empty-library").waitFor();
      assert(await refused(erin.password), "the server refuses the old password");
      await context.close();

      // A mail asked for in the Android app names no page, so its link leads to the address
      // of the site itself. The reader is taken to the new password from there as well.
      const second = "another-password-2";
      const other = await newContext();
      const fromApp = await other.newPage();
      const library = [];
      fromApp.on("request", (r) => {
        if (r.url().includes("/rest/v1/rpc/shelfmark_vault_")) library.push(r.url());
      });
      const rootLink = await linkTo(`${WEB}/`);
      assert(rootLink.startsWith(`${WEB}/#access_token=`), `the link of a mail asked for in the app: ${rootLink.slice(0, 50)}`);
      await fromApp.goto(`${WEB}/imprint`);
      const entries = await fromApp.evaluate(() => history.length);
      await fromApp.goto(rootLink);
      await fromApp.getByTestId("new-password").waitFor();
      assert(fromApp.url().startsWith(`${WEB}/reset`) && !fromApp.url().includes("access_token"), `where the reader was taken: ${fromApp.url()}`);
      // The link took one entry in the history and left nothing of itself in it: Back would not play it again.
      equal(await fromApp.evaluate(() => history.length), entries + 1, "entries in the history after the link of a password mail");
      assert((await fromApp.getByTestId("reset-box").innerText()).includes(erin.email), "whose password is set, coming from the address of the site");
      equal(library.length, 0, "the library is not opened on the way to the new password");
      await fromApp.getByTestId("new-password").fill(second);
      await fromApp.getByTestId("reset-save").click();
      await fromApp.getByTestId("reset-done").waitFor();
      await fromApp.getByRole("link", { name: "To the shelf" }).click();
      await fromApp.getByTestId("empty-library").waitFor();
      await signIn(erin.email, second);
      assert((await refused(first)) && (await refused(erin.password)), "both earlier passwords are refused");

      await other.close();

      // A link that is too old: Supabase says so behind the "#". On the page for a new password,
      // where a mail asked for on the website leads, that page says so itself, with a way back.
      const stranger = await newContext();
      const stale = await stranger.newPage();
      await stale.goto(`${WEB}/reset${USED_UP}`);
      await stale.getByTestId("reset-invalid").waitFor();
      equal(await stale.getByTestId("reset-invalid").innerText(), "This link does not work any more. Ask for a new one.", "an expired link on the page for a new password");
      equal(stale.url(), `${WEB}/reset`, "nothing of the expired link stays in the address");
      equal(await stale.getByTestId("confirmed-card").count(), 0, "confirmation pages for a link that was one for a password");
      // On the address of the site itself, where a mail asked for in the app leads, nobody can tell
      // what kind of link it was. The page it is taken to says what to do for a password as well.
      await stale.goto(`${WEB}/${USED_UP}`);
      await stale.getByTestId("confirmed-card").waitFor();
      equal(stale.url(), `${WEB}/confirmed`, "where an expired link on the address of the site leads");
      assert((await stale.getByTestId("confirmed-more").innerText()).includes("Were you after a new password? Choose “Forgot the password?” on the sign-in page for a fresh mail."), "what to do when it was a link for a password");
      // The sign-in page has nothing to add, then or later.
      await stale.getByTestId("confirmed-sign-in").click();
      await stale.getByTestId("login-form").waitFor();
      equal(await stale.getByTestId("login-notice").count(), 0, "notices on the sign-in page after the page that explained the link");
      await stale.getByTestId("forgot").click();
      equal(await stale.locator("h1").innerText(), "Forgot the password?", "the way to a fresh mail is where the page said");
      // And a sign-in somebody made up opens nothing.
      const forged = await stranger.newPage();
      await forged.goto(`${WEB}/#access_token=made.up.token&expires_in=3600&refresh_token=nothing&token_type=bearer&type=recovery`);
      await forged.getByTestId("login-form").waitFor();
      equal(await forged.getByTestId("login-notice").innerText(), FRONT_LINK_FAILED, "a made-up link");
      equal(await forged.evaluate(() => Object.keys(localStorage).filter((key) => key.startsWith("shelfmark.auth")).length), 0, "a made-up link signs nobody in");
      // It is said once, not on every later visit of the sign-in page.
      await forged.goto(`${WEB}/login`);
      await forged.getByTestId("login-form").waitFor();
      equal(await forged.getByTestId("login-notice").count(), 0, "the notice about the link on a later visit");
      await forged.goto(`${WEB}/reset#access_token=made.up.token&expires_in=3600&refresh_token=nothing&token_type=bearer&type=recovery`);
      await forged.getByTestId("reset-invalid").waitFor();
      await stranger.close();
    },
    null,
  );

  await test(
    "the catalogue routes and the daily check answer as they should",
    async () => {
      const search = await (await fetch(`${WEB}/api/books/search?q=der+vorleser+schlink&lang=de`)).json();
      equal(search.results[0].title, "Der Vorleser", "the first result");
      equal(search.results[0].isbn, "9783257229530", "its ISBN");
      assert(search.results[0].authors.includes("Bernhard Schlink"), "its author");
      // One catalogue knows the pages, another the blurb: the merged record has both.
      assert(search.results[0].pageCount > 0 && search.results[0].description.startsWith("Sie ist reizbar"), "what several catalogues know is merged");
      equal((await (await fetch(`${WEB}/api/books/search?q=`)).json()).results.length, 0, "an empty search");

      const byIsbn = await fetch(`${WEB}/api/books/isbn/978-3-257-22953-0?lang=de`);
      equal(byIsbn.status, 200, "a known ISBN");
      const { book } = await byIsbn.json();
      equal(book.title, "Der Vorleser", "the book");
      equal(book.format, "PAPERBACK", "its binding, from the edition record");
      equal(book.subtitle, "Roman", "its subtitle, which only some catalogues know");
      equal((await fetch(`${WEB}/api/books/isbn/12345`)).status, 400, "something that is no ISBN");

      const covers = await (await fetch(`${WEB}/api/books/covers?title=Der+Vorleser&authors=Bernhard+Schlink&isbn=9783257229530`)).json();
      assert(covers.covers.includes("https://covers.openlibrary.org/b/isbn/9783257229530-L.jpg?default=false"), `covers by ISBN: ${JSON.stringify(covers)}`);
      assert(covers.covers.length >= 2, "and from the catalogues");
      equal((await (await fetch(`${WEB}/api/books/covers`)).json()).covers.length, 0, "covers of nothing");

      const before = (await rpc(anna.session.token, "shelfmark_hello")).id && Date.now();
      const keepalive = await fetch(`${WEB}/api/keepalive`);
      equal(keepalive.status, 200, "the daily check");
      const body = await keepalive.json();
      equal(body.ok, true, "the server answered the daily check");
      assert(body.time >= before - 5000, "with its own time");
      // The browser said hello once today as well, and remembers that it did.
      equal(await page.evaluate(() => localStorage.getItem("shelfmark.ping")), String(today), "the day of the last check from this browser");
    },
    null,
  );

  await test(
    "what the website wrote is kept for the Android app to read",
    async () => {
      // One book turned face out, and one on a list of hers, so that the app reads these fields too.
      const before = (await vaultOf(anna)).vault;
      const turned = bookOf(before, "Dracula") ?? before.books[0];
      await page.goto(`${WEB}/book?id=${turned.id}`);
      await page.getByTestId("face-out-switch").check();
      await untilVault(anna, (v) => v.books.some((b) => b.faceOut === true), "a book face out");
      const [listed] = before.links;
      await page.goto(`${WEB}/book?id=${listed.bookId}`);
      await page.getByTestId(`face-out-switch-${listed.shelfId}`).check();
      await untilVault(anna, (v) => v.links.some((l) => l.faceOut === true), "a book face out on a list");
      await waitSaved(page);
      const { vault } = await vaultOf(anna);
      const rated = vault.books.find((b) => b.rating > 0 && b.review && b.startedOn && b.finishedOn);
      assert(vault.books.length >= 2 && rated, "two books, one of them rated, reviewed and dated");
      assert(vault.shelves.length >= 1 && vault.links.some((l) => vault.shelves.some((s) => s.id === l.shelfId)), "a list with a book on it");
      for (const part of ["quotes", "sessions", "notes", "purchases", "goals", "ornaments"]) assert(vault[part]?.length >= 1, `at least one of ${part}`);
      // Borrow requests are gone from the library. What a loan between friends leaves in it is on the book.
      assert(!("requests" in vault), "no requests in the document");
      const lent = vault.books.find((b) => b.loanId);
      assert(lent && lent.lentTo === "Carl" && Number.isSafeInteger(lent.lentSince) && /^[0-9a-f-]{36}$/.test(lent.loanId), "a book that is out on a loan, with who has it, since when, and the loan");
      assert(vault.prefs && vault.prefs.profileName === "Anna" && vault.prefs.viewMode === "SPINES", "the settings");
      assert(vault.books.some((b) => b.faceOut === true) && vault.links.every((l) => typeof l.faceOut === "boolean"), "a book that stands face out, and a word about it for every place on a list");
      const text = JSON.stringify(vault, null, 2) + "\n";
      // The app reads strictly: a null where it expects a value, or a missing field without a default, and it reads nothing.
      assert(!/\bnull\b/.test(text), "no nulls in the document");
      for (const book of vault.books) assert(typeof book.title === "string" && Number.isSafeInteger(book.id), "books have a title and a whole number as id");
      for (const goal of vault.goals) for (const key of ["target", "startDay", "endDay"]) assert(key in goal, `a goal has ${key}`);
      for (const theme of vault.prefs.customThemes) for (const key of ["id", "name", "background", "card", "accent", "text"]) assert(Number.isInteger(theme[key]) || typeof theme[key] === "string", `a theme has ${key}`);
      writeFileSync(`${WEB_DIR}e2e/fixtures/vault-from-web.json`, text);
    },
    page,
  );

  // ------------------------------------------------------------------------------
  console.log("\nThe reading timer, and lists from other apps");

  await test(
    "the reading timer counts through other pages and a reload, and what it measured is logged",
    async () => {
      const tess = account("Tess");
      const context = await newContext();
      const tp = await context.newPage();
      await signUp(tp, tess);
      await tp.getByTestId("empty-library").waitFor();
      await addByHand(tp, { title: "Middlemarch", authors: "George Eliot", pages: 880, status: "READING" });
      await addByHand(tp, { title: "Silas Marner", authors: "George Eliot", pages: 200, status: "READING" });
      const library = (await vaultOf(tess)).vault;
      const book = bookOf(library, "Middlemarch");
      const other = bookOf(library, "Silas Marner");
      const key = `shelfmark.timer.${tess.session.id}`;
      const stored = () => tp.evaluate((name) => JSON.parse(localStorage.getItem(name)), key);
      const clock = () => tp.getByTestId("timer-clock").innerText();
      const line = tp.locator('[data-testid="timer-line"]:visible');

      // The stopwatch is reached from the book, next to "Log session".
      await tp.goto(`${WEB}/book?id=${book.id}`);
      await tp.getByTestId("book-page").waitFor();
      await tp.getByTestId("tab-reading").click();
      equal(await tp.getByTestId("open-timer").innerText(), "Reading timer", "the name of the way to the timer");
      await tp.getByTestId("open-timer").click();
      await tp.getByTestId("timer-page").waitFor();
      equal(await tp.getByTestId("timer-book").innerText(), "Middlemarch", "whose timer this is");
      equal(await clock(), "00:00:00", "the clock before the start");
      assert((await tp.getByTestId("timer-discard").isDisabled()) && (await tp.getByTestId("timer-stop").isDisabled()), "nothing to discard or to log before the start");
      equal(await tp.getByTestId("timer-toggle").innerText(), "Start", "the leather label before the start");
      equal(await stored(), null, "nothing is kept before the start");
      deepAudit(await audit(tp), "timer page");

      // Start.
      const before = Date.now();
      await tp.getByTestId("timer-toggle").click();
      await until(async () => (await clock()) >= "00:00:02", "the clock counts");
      equal(await tp.getByTestId("timer-toggle").innerText(), "Pause", "the leather label while it runs");
      const running = await stored();
      assert(running.bookId === book.id && running.runningSince >= before && running.startedAt === running.runningSince && running.accumulatedSeconds === 0, `what the browser keeps: ${JSON.stringify(running)}`);

      // It goes on counting on other pages, and a line in the frame of the site says so and leads back.
      await tp.goto(`${WEB}/`);
      await line.waitFor();
      assert((await line.innerText()).includes("Middlemarch"), "the line names the book");
      const first = (await line.innerText()).match(/\d\d:\d\d:\d\d/)[0];
      assert(first >= "00:00:02", `the clock was not set back by loading another page: ${first}`);
      await until(async () => (await line.innerText()).match(/\d\d:\d\d:\d\d/)[0] > first, "the clock in the line counts");
      await tp.locator('[data-testid="nav-stats"]:visible').click();
      await tp.waitForURL(/\/stats$/);
      await tp.locator("main#content h1").first().waitFor();
      await line.waitFor();
      await shot(tp, "timer-line");
      await tp.setViewportSize(PHONE);
      await line.waitFor();
      deepAudit(await audit(tp), "a page with the timer line on a phone");
      await tp.goto(`${WEB}/`);
      await line.waitFor();
      await tp.waitForTimeout(500);
      await shot(tp, "timer-line-mobile");
      await tp.setViewportSize(DESKTOP);
      await line.click();
      await tp.getByTestId("timer-page").waitFor();
      assert(tp.url().endsWith(`/book/timer?id=${book.id}`), `where the line leads: ${tp.url()}`);
      equal(await line.count(), 0, "lines on the timer page of the book itself");

      // Pause: the clock stands still, also through a reload. Going on adds to what was counted.
      await tp.getByTestId("timer-toggle").click();
      equal(await tp.getByTestId("timer-toggle").innerText(), "Start", "the leather label while paused");
      const paused = await clock();
      assert(paused >= "00:00:03", `what was counted before the pause: ${paused}`);
      await tp.waitForTimeout(1300);
      equal(await clock(), paused, "the clock during a pause");
      equal((await stored()).runningSince, null, "a paused timer has no running start");
      await tp.reload();
      await tp.getByTestId("timer-page").waitFor();
      equal(await clock(), paused, "the paused clock after a reload");
      await tp.getByTestId("timer-toggle").click();
      await until(async () => (await clock()) > paused, "the clock goes on");

      // The reader reads on for 25 minutes. The test cannot wait that long, so the start is moved back instead.
      await tp.evaluate(
        ([name, minutes]) => {
          const timer = JSON.parse(localStorage.getItem(name));
          timer.runningSince -= minutes * 60_000;
          timer.startedAt -= minutes * 60_000;
          localStorage.setItem(name, JSON.stringify(timer));
        },
        [key, 25],
      );
      await tp.reload();
      await tp.getByTestId("timer-page").waitFor();
      await until(async () => (await clock()).startsWith("00:25:"), "the clock 25 minutes on");
      await tp.waitForTimeout(300);
      await shot(tp, "timer");
      const startedAt = (await stored()).startedAt;

      // There is one timer. The page of another book starts from nothing and points at the one that runs.
      await tp.goto(`${WEB}/book/timer?id=${other.id}`);
      await tp.getByTestId("timer-page").waitFor();
      equal(await clock(), "00:00:00", "the clock of a book without a timer");
      assert((await line.innerText()).includes("Middlemarch"), "the running timer is pointed at");
      await line.click();
      await until(async () => (await clock()).startsWith("00:25:"), "back at the running timer");

      // Stop and log: the form the site has for sessions, with the minutes filled in.
      await tp.getByTestId("timer-stop").click();
      await tp.getByTestId("session-dialog").waitFor();
      equal(await tp.getByTestId("session-minutes").inputValue(), "25", "the minutes the timer measured");
      equal(await tp.getByTestId("session-from").inputValue(), "0", "the page the session starts on");
      await tp.getByTestId("session-to").fill("42");
      await tp.getByTestId("session-save").click();
      await tp.getByTestId("book-page").waitFor();
      const logged = await untilVault(tess, (v) => v.sessions?.length === 1, "the session in the library");
      const [session] = logged.sessions;
      equal(session.bookId, book.id, "the book of the session");
      equal(session.minutes, 25, "its minutes");
      equal(session.startPage ?? 0, 0, "where it started");
      equal(session.endPage, 42, "where it ended");
      equal(session.startedAt, startedAt, "the session starts when the timer was started");
      equal(bookOf(logged, "Middlemarch").currentPage, 42, "the page the book is on now");
      // The timer is gone, and nothing of it was ever part of the library.
      equal(await tp.evaluate((name) => localStorage.getItem(name), key), null, "what the browser keeps after logging");
      equal(await tp.locator('[data-testid="timer-line"]').count(), 0, "timer lines after logging");
      assert(!/runningSince|accumulatedSeconds/.test(JSON.stringify(logged)), "the timer is not in the library");

      // Discard throws a timer away without a trace.
      await tp.getByTestId("tab-reading").click();
      equal(await tp.getByTestId("session-row").count(), 1, "sessions on the book page");
      await tp.getByTestId("open-timer").click();
      await tp.getByTestId("timer-toggle").click();
      await until(async () => (await clock()) >= "00:00:01", "the second timer counts");
      await tp.getByTestId("timer-discard").click();
      equal(await clock(), "00:00:00", "the clock after discarding");
      equal(await stored(), null, "what the browser keeps after discarding");
      await waitSaved(tp);
      equal((await vaultOf(tess)).vault.sessions.length, 1, "sessions after a discarded timer");
      await context.close();
    },
    null,
  );

  await test(
    "lists from Goodreads and StoryGraph are imported after a preview, each as one save, and never twice",
    async () => {
      const gina = account("Gina");
      const context = await newContext();
      const gp = await context.newPage();
      await signUp(gp, gina);
      await gp.getByTestId("empty-library").waitFor();
      // Dune is here already, with Gina's own opinion of it, and so is a list.
      await addByHand(gp, { title: "Dune", authors: "Frank Herbert" });
      const start = await vaultOf(gina);
      const mine = bookOf(start.vault, "Dune");
      await rpc(gina.session.token, "shelfmark_vault_push", {
        p_payload: { ...start.vault, books: start.vault.books.map((b) => (b.id === mine.id ? { ...b, rating: 3, review: "My own words" } : b)), shelves: [{ id: 21, name: "Sci-Fi", position: 0, createdAt: 1 }] },
        p_expected: start.revision,
      });
      const saves = [];
      gp.on("request", (r) => {
        if (isSave(r.url())) saves.push(r.url());
      });
      const choose = async (file) => {
        await gp.getByTestId("import-file").setInputFiles(file);
      };
      const text = (id) => gp.getByTestId(id).innerText();

      await gp.goto(`${WEB}/settings`);
      await gp.getByTestId("import-card").waitFor();
      assert((await text("import-card")).includes("Goodreads, StoryGraph or any CSV list"), "the card says what it is for");
      equal(await text("import-csv"), "Choose CSV file", "the button");

      // ---- Goodreads ----
      await choose(`${FIXTURES}goodreads_export.csv`);
      const dialog = gp.getByTestId("import-dialog");
      await dialog.waitFor();
      assert((await dialog.innerText()).includes("Import from Goodreads"), "the kind of list is recognised");
      equal(await text("import-found"), "3 books found in the file", "books found");
      assert((await text("import-new")).startsWith("2 new books"), `new books: ${await text("import-new")}`);
      assert((await text("import-known")).startsWith("1 book is already here and only gets its gaps filled"), `known books: ${await text("import-known")}`);
      await gp.getByTestId("import-new").locator("summary").click();
      assert((await text("import-new")).includes("Der Vorleser") && (await text("import-new")).includes("Momo") && !(await text("import-new")).includes("Dune"), "which books are new");
      await gp.getByTestId("import-known").locator("summary").click();
      assert((await text("import-known")).includes("Dune"), "which book is skipped as already there");
      equal(await text("import-lists"), "New lists: favorites", "the list that will be created");
      const columns = await text("import-columns");
      for (const column of ["Title", "Author", "ISBN13", "My Rating", "Exclusive Shelf", "Bookshelves", "Date Read"]) assert(columns.includes(column), `the column ${column} is recognised: ${columns}`);
      assert((await text("import-ignored")).includes("Average Rating") && !columns.includes("Average Rating"), "what is not used is said too");
      deepAudit(await audit(gp), "import preview");
      await gp.waitForTimeout(300);
      await shot(gp, "import-preview");
      // Nothing is saved before the reader says so.
      equal(saves.length, 0, "saves before the import is confirmed");
      equal((await vaultOf(gina)).vault.books.length, 1, "books before the import is confirmed");

      await gp.getByTestId("import-confirm").click();
      await gp.getByTestId("import-done-dialog").waitFor();
      equal(await text("import-added"), "2 books added", "what was added");
      equal(await text("import-completed"), "1 existing book completed", "what was completed");
      const first = await untilVault(gina, (v) => v.books.length === 3, "the books of the Goodreads list");
      await waitSaved(gp);
      equal(saves.length, 1, "the whole import is one save");
      equal((await vaultOf(gina)).vault.books.length, 3, "and that save holds all of it");
      const dune = bookOf(first, "Dune");
      equal(dune.id, mine.id, "the book that was here is the same book");
      equal(dune.rating, 3, "Gina's own stars stay");
      equal(dune.review, "My own words", "and so does their review");
      equal(dune.isbn, "9780441172719", "the ISBN the file knew is filled in");
      equal(dune.pageCount, 896, "and the pages");
      // It had only been put on the shelf. That it was read, and when, is what the list knew.
      equal(dune.status, "READ", "the state of a book nobody had said anything about");
      assert(dune.finishedOn !== null && dune.readCount === 1, `the day it was finished on comes with the reading: ${dune.finishedOn}, ${dune.readCount}`);
      const vorleser = bookOf(first, "Der Vorleser");
      equal(vorleser.status, "WISHLIST", "wanted but not owned is a wish");
      equal(vorleser.ownership, "NOT_OWNED", "and not owned");
      equal(vorleser.lendable, false, "nothing to lend there");
      const momo = bookOf(first, "Momo");
      equal(momo.status, "READING", "the state of a book that is being read");
      equal(momo.authors, "Michael Ende, Lucas Zwirner, Marcel Dzama", "all authors");
      for (const b of [vorleser, momo]) assert(b.id > 9e14 && Number.isSafeInteger(b.id), `the id ${b.id} is a website id`);
      assert(vorleser.id !== momo.id, "every book its own id");
      equal(first.shelves.map((s) => s.name).sort().join(","), "Sci-Fi,favorites", "the list that was there is used again, the other is new");
      equal(first.links.filter((l) => l.bookId === dune.id).length, 2, "Dune is on both lists");
      equal(first.links.length, 2, "and nothing else is on a list");
      assert(!/\bnull\b/.test(JSON.stringify(first)), "no nulls in the document after an import");

      // The done notice offers the covers, which such lists rarely bring. Not now.
      assert((await gp.getByTestId("import-done-dialog").innerText()).includes("Shelfmark can look them up now"), "covers are offered");
      await gp.getByTestId("import-done-close").click();
      await gp.getByTestId("import-done-dialog").waitFor({ state: "detached" });

      // The same file again: everything is known, nothing is added and nothing is saved.
      await choose(`${FIXTURES}goodreads_export.csv`);
      await dialog.waitFor();
      equal(await text("import-new"), "0 new books", "new books the second time");
      assert((await text("import-known")).startsWith("3 books are already here and only get their gaps filled"), "known books the second time");
      equal(await gp.getByTestId("import-lists").count(), 0, "lists to create the second time");
      await gp.getByTestId("import-confirm").click();
      await gp.getByTestId("import-done-dialog").waitFor();
      equal(await text("import-added"), "0 books added", "added the second time");
      equal(await text("import-completed"), "0 existing books completed", "completed the second time");
      await gp.getByTestId("import-done-close").click();
      await gp.waitForTimeout(800);
      equal(saves.length, 1, "saves after importing the same file again");
      const second = await vaultOf(gina);
      equal(second.vault.books.length, 3, "books after importing the same file again");
      equal(second.vault.shelves.length, 2, "lists after importing the same file again");

      // ---- StoryGraph ----
      await choose(`${FIXTURES}storygraph_export.csv`);
      await dialog.waitFor();
      assert((await dialog.innerText()).includes("Import from StoryGraph"), "the other kind of list is recognised");
      equal(await text("import-found"), "4 books found in the file", "books found in the StoryGraph list");
      assert((await text("import-new")).startsWith("4 new books"), "new books in the StoryGraph list");
      equal(await text("import-known"), "0 books are already here and only get their gaps filled", "known books in the StoryGraph list");
      assert((await text("import-columns")).includes("Read Status") && (await text("import-ignored")).includes("Moods"), "its columns");
      await gp.getByTestId("import-confirm").click();
      await gp.getByTestId("import-done-dialog").waitFor();
      equal(await text("import-added"), "4 books added", "added from StoryGraph");
      equal(await text("import-completed"), "0 existing books completed", "completed from StoryGraph");
      await gp.getByTestId("import-done-close").click();
      const third = await untilVault(gina, (v) => v.books.length === 7, "the books of both lists");
      await waitSaved(gp);
      equal(saves.length, 2, "the second import is one save as well");
      const hobbit = bookOf(third, "The Hobbit");
      equal(hobbit.status, "READ", "a book that was read");
      equal(hobbit.rating, 4.5, "half stars");
      equal(hobbit.finishedOn - hobbit.startedOn, 17, "from the 3rd to the 20th of January");
      equal(hobbit.review, "Cosy.", "the review without its markup");
      equal(bookOf(third, "Project Hail Mary").format, "AUDIOBOOK", "an audiobook");
      equal(bookOf(third, "Piranesi").status, "ABANDONED", "a book that was given up");
      equal(bookOf(third, "Piranesi").rating, 2.25, "quarter stars are kept as they are");
      equal(bookOf(third, "Babel").status, "WISHLIST", "a wish");
      await choose(`${FIXTURES}storygraph_export.csv`);
      await dialog.waitFor();
      equal(await text("import-new"), "0 new books", "new books when the StoryGraph list comes again");
      await gp.getByTestId("import-confirm").click();
      await gp.getByTestId("import-done-dialog").waitFor();
      equal(await text("import-added"), "0 books added", "added when the StoryGraph list comes again");
      await gp.getByTestId("import-done-close").click();
      await gp.waitForTimeout(800);
      equal(saves.length, 2, "saves after the StoryGraph list came again");
      equal((await vaultOf(gina)).vault.books.length, 7, "books after the StoryGraph list came again");

      // On the shelf: a shelf for every state the lists brought, and the two lists. Nothing is unread any more: Dune was read, says the list.
      await gp.goto(`${WEB}/`);
      await gp.getByTestId("greeting").waitFor();
      assert((await text("greeting")).includes("7 books on your shelves"), `the greeting: ${await text("greeting")}`);
      for (const shelf of ["READING", "READ", "WISHLIST", "ABANDONED", "list_21", `list_${third.shelves.find((s) => s.name === "favorites").id}`]) await gp.getByTestId(`shelf-${shelf}`).waitFor();
      for (const title of ["Dune", "Der Vorleser", "Momo", "The Hobbit", "Project Hail Mary", "Piranesi", "Babel"]) {
        // A wish is not the reader's, so it stands there away, and its name says so after the title.
        assert((await gp.locator(`.bookcase [aria-label="${title}"], .bookcase [aria-label^="${title}, "]`).count()) >= 1, `${title} stands on a shelf`);
      }
      await gp.waitForTimeout(600);
      await shot(gp, "shelf-imported", { fullPage: true });

      // The covers such lists do not bring are looked up for the whole library at once.
      await gp.goto(`${WEB}/settings`);
      equal(await text("find-covers"), "Find missing covers", "the button for the covers");
      await gp.getByTestId("find-covers").click();
      await gp.getByText(/^\d+ covers? found$/).waitFor();
      equal(await text("find-covers"), "Find missing covers", "the button once the search is over");
      const covered = await untilVault(gina, (v) => Boolean(bookOf(v, "Der Vorleser").coverUrl), "covers in the library");
      await waitSaved(gp);
      // Every book that has an ISBN gets a cover from the catalogues. Without one, the title has to match, and here it does not.
      for (const title of ["Dune", "Der Vorleser", "The Hobbit", "Project Hail Mary", "Babel"]) assert(/^https:\/\//.test(bookOf(covered, title).coverUrl ?? ""), `${title} has a cover now`);
      for (const title of ["Momo", "Piranesi"]) assert(!bookOf(covered, title).coverUrl, `${title} still has none`);
      equal(saves.length, 3, "the covers that were found are one more save, not one each");

      // ---- what is no list of books ----
      writeFileSync(`${OUTPUT}sentence.csv`, "just a sentence, with a comma\n");
      await choose(`${OUTPUT}sentence.csv`);
      assert((await text("import-problem")).startsWith("No list of books was found in this file."), "a file without a title column");
      writeFileSync(`${OUTPUT}archive.zip`, Buffer.from([0x50, 0x4b, 0x03, 0x04, 0x14, 0, 0, 0, 0, 0]));
      await choose(`${OUTPUT}archive.zip`);
      assert((await text("import-problem")).startsWith("This is a zip file."), "a zip file");
      // A list as a spreadsheet on Windows saves it: semicolons, and umlauts that are no UTF-8.
      writeFileSync(`${OUTPUT}liste.csv`, Buffer.from("Titel;Autor;Seiten;Status\r\nDer Schwarm;Frank Sch\u00e4tzing;987;Gelesen\r\n", "latin1"));
      await choose(`${OUTPUT}liste.csv`);
      await dialog.waitFor();
      equal(await gp.getByTestId("import-problem").count(), 0, "the earlier complaint is gone");
      assert((await dialog.innerText()).includes("Import from CSV"), "any list with a title column");
      assert((await text("import-columns")).includes("Titel, Autor, Seiten, Status"), "German column names");
      await gp.getByTestId("import-confirm").click();
      await gp.getByTestId("import-done-dialog").waitFor();
      equal(await text("import-added"), "1 book added", "one book, in the singular");
      await gp.getByTestId("import-done-close").click();
      const last = await untilVault(gina, (v) => bookOf(v, "Der Schwarm"), "the book from the German list");
      equal(bookOf(last, "Der Schwarm").authors, "Frank Sch\u00e4tzing", "the umlaut survived");
      equal(bookOf(last, "Der Schwarm").status, "READ", "the German word for read");
      await context.close();
    },
    null,
  );

  await test(
    "a library the website cannot read is not opened and never replaced, and a word it does not know passes through untouched",
    async () => {
      const push = (who, document, expected) => rpc(who.session.token, "shelfmark_vault_push", { p_payload: document, p_expected: expected });
      const onServer = (who) => rpc(who.session.token, "shelfmark_vault_pull", { p_known: 0 });
      // The same thing whatever order its fields are written in.
      const canon = (value) => JSON.stringify(value, (key, part) => (part && typeof part === "object" && !Array.isArray(part) ? Object.fromEntries(Object.entries(part).sort(([a], [b]) => (a < b ? -1 : 1))) : part));

      // A library as a newer version of the app could write it: with words nobody here has
      // heard of, wherever a fixed set is expected, and with fields this website does not know.
      const future = {
        exportedAt: 5,
        books: [
          { id: 1, title: "Paused", authors: "A. Writer", pageCount: 200, format: "COMIC", status: "PAUSED", ownership: "LIBRARY", mood: "bright" },
          { id: 2, title: "Plain", authors: "B. Writer", status: "READ" },
        ],
        shelves: [{ id: 3, name: "Later" }],
        links: [{ bookId: 1, shelfId: 3 }],
        quotes: [],
        goals: [{ id: 4, kind: "CHAPTERS", target: 30, startDay: today - 10, endDay: today + 10, repeat: "QUARTERLY" }],
        ornaments: [
          { id: 5, shelfKey: "READ", kind: "TEAPOT", position: 1 },
          { id: 6, shelfKey: "attic", kind: "ROBOT" },
        ],
        prefs: { profileName: "Quin", theme: "aurora", viewMode: "GRID", sort: "COLOUR" },
        shelfColour: "oak",
      };
      const quin = account("Quin");
      await signUpByApi(quin);
      await push(quin, future, 0);
      // Rosa is a friend, and sees what Quin's website shows to friends.
      const rosa = account("Rosa");
      await signUpByApi(rosa);
      await rpc(rosa.session.token, "shelfmark_add_friend", { p_code: (await rpc(quin.session.token, "shelfmark_hello")).code });
      const shelfForRosa = async () => (await rpc(rosa.session.token, "shelfmark_sync", { p_known: {} })).libraries[0]?.payload.library.books ?? [];

      const context = await newContext();
      const qp = await context.newPage();
      await signInOnPage(qp, quin);
      await qp.getByTestId("greeting").waitFor();
      // A view nobody here knows is drawn as the usual one.
      await qp.getByTestId("cover-shelf").first().waitFor();
      await until(async () => (await shelfForRosa()).length === 2, "Quin's shelf, as a friend sees it");
      equal((await shelfForRosa()).map((b) => `${b.status} ${b.ownership ?? "OWNED"} ${b.format ?? "UNKNOWN"}`).join(", "), "PAUSED LIBRARY COMIC, READ OWNED UNKNOWN", "the words a friend is shown");
      // Every page that shows such a thing copes with it. What a page chokes on, the browser reports.
      for (const path of ["/", "/lists", "/stats", "/stats/goals", "/stats/recap", "/stats/milestones", "/settings", "/book?id=1", "/book/edit?id=1"]) {
        await qp.goto(`${WEB}${path}`);
        await qp.locator("main#content h1").first().waitFor();
        await qp.waitForTimeout(250);
      }
      // Looking changed nothing.
      equal((await onServer(quin)).revision, 1, "saves made by looking at a library with unknown words");

      // The reader corrects the book and rates it, gives the goal another target and themselves another name.
      await qp.getByTestId("field-publisher").fill("Press");
      await qp.getByTestId("save-book").click();
      await qp.getByTestId("book-page").waitFor();
      await qp.getByTestId("star4").click();
      await waitSaved(qp);
      // They read in it, too. That moves the bookmark, and leaves alone a status nobody here knows:
      // a book that is "not started" would count as being read from here on, this one is something else.
      await qp.getByTestId("tab-reading").click();
      await qp.getByTestId("log-session-reading").click();
      await qp.getByTestId("session-to").fill("50");
      await qp.getByTestId("session-minutes").fill("30");
      await qp.getByTestId("session-save").click();
      await waitSaved(qp);
      await qp.goto(`${WEB}/stats/goals`);
      await qp.getByTestId("goal-card").locator("button.entry-button").click();
      await qp.getByTestId("goal-target").fill("40");
      await qp.getByTestId("goal-save").click();
      await qp.goto(`${WEB}/settings`);
      await qp.getByTestId("profile-name-field").fill("Quin Q.");
      await qp.getByTestId("profile-name-field").blur();
      await untilVault(quin, (v) => v.prefs.profileName === "Quin Q." && v.books[0].rating === 4 && v.books[0].publisher === "Press" && v.books[0].currentPage === 50 && v.goals[0].target === 40, "the five changes saved");
      await waitSaved(qp);
      const after = (await onServer(quin)).payload;
      const expected = structuredClone(future);
      Object.assign(expected.books[0], { rating: 4, publisher: "Press", currentPage: 50 });
      expected.goals[0].target = 40;
      expected.prefs.profileName = "Quin Q.";
      // Everything else is what it was, word for word: nothing was turned into a word this website knows.
      for (const part of ["shelves", "links", "quotes", "goals", "ornaments", "prefs", "shelfColour"]) equal(canon(after[part]), canon(expected[part]), `${part} as the website saved them`);
      const paused = { ...after.books[0] };
      delete paused.updatedAt;
      equal(canon(paused), canon(expected.books[0]), "the book with the words this website does not know");
      equal(canon(after.books[1]), canon(expected.books[1]), "the book nobody touched");
      equal(after.sessions.length, 1, "the reading session");
      equal(Object.keys(after).sort().join(","), "books,exportedAt,goals,links,ornaments,prefs,quotes,sessions,shelfColour,shelves", "the parts of the library as the website saved it");

      // While the site is open, another device with a newer app saves in a format this website does not know.
      // The reader, who cannot know, rates the book once more: that save meets the other one.
      await qp.goto(`${WEB}/book?id=1`);
      await qp.getByTestId("book-page").waitFor();
      const revision = (await onServer(quin)).revision;
      const newer = { ...after, format: 2, volumes: [1, 2, 3] };
      await push(quin, newer, revision);
      await qp.getByTestId("star5").click();
      const closed = qp.getByTestId("load-failed");
      await closed.waitFor();
      equal(await closed.getAttribute("data-problem"), "newer", "why the library was closed");
      equal(await closed.locator("h1").innerText(), "Your library was not opened", "the headline");
      equal(await qp.getByTestId("load-problem").innerText(), "It was last saved by a newer version of Shelfmark than this website knows. The website needs an update before it can open it. Nothing was changed.", "what the page says");
      deepAudit(await audit(qp), "page for a library that was not opened");
      await qp.waitForTimeout(300);
      await shot(qp, "library-not-opened");
      // The message stays, after asking again and on every page of the library, and nothing is written.
      await qp.getByRole("button", { name: "Try again" }).click();
      await qp.waitForTimeout(500);
      await closed.waitFor();
      equal(await closed.getAttribute("data-problem"), "newer", "the reason after asking again");
      await qp.goto(`${WEB}/book?id=1`);
      await closed.waitFor();
      equal(await qp.getByTestId("book-page").count(), 0, "pages of a library that is not open");
      await qp.goto(`${WEB}/friends`);
      await closed.waitFor();
      await qp.waitForTimeout(800);
      const untouched = await onServer(quin);
      equal(untouched.revision, revision + 1, "the revision after the library became unreadable");
      equal(canon(untouched.payload), canon(newer), "the library of the newer version, as it was left");
      // Friends are not shown an empty shelf in its place either.
      equal((await shelfForRosa()).length, 2, "books a friend still sees");

      // A damaged library: the same, in other words. Here in German, for somebody who signs in fresh.
      const damaged = { ...after, books: "lost" };
      await push(quin, damaged, revision + 1);
      const german = await newContext({ locale: "de-CH" });
      const gp = await german.newPage();
      await signInOnPage(gp, quin);
      const kaputt = gp.getByTestId("load-failed");
      await kaputt.waitFor();
      equal(await kaputt.getAttribute("data-problem"), "unreadable", "why the library was not opened");
      equal(await kaputt.locator("h1").innerText(), "Deine Bibliothek wurde nicht geöffnet", "the headline, in German");
      equal(await gp.getByTestId("load-problem").innerText(), "Sie lässt sich nicht lesen: Sie ist beschädigt oder so geschrieben, wie es diese Website nicht kennt. Es wurde nichts verändert, und von hier aus wird nichts darüber geschrieben.", "what the page says, in German");
      await gp.waitForTimeout(800);
      equal(canon((await onServer(quin)).payload), canon(damaged), "the damaged library, as it was left");
      equal((await onServer(quin)).revision, revision + 2, "the revision of the damaged library");
      // Signing out still works from there. At the address of the site that leads to the front page.
      await gp.getByRole("button", { name: "Abmelden" }).click();
      await gp.getByTestId("landing").waitFor();
      equal(await gp.evaluate(() => Object.keys(localStorage).filter((key) => key.startsWith("shelfmark.auth")).length), 0, "nothing of the sign-in stays in the browser");
      await german.close();

      // Once the library can be read again, asking again opens it.
      await push(quin, after, revision + 2);
      await qp.getByRole("button", { name: "Try again" }).click();
      await qp.getByTestId("friends-page").waitFor();
      // The same when it happens while the site is only looked at: the next look at the server closes the library ...
      const halfWritten = { ...after, books: [{ id: 1, title: "Paused", pageCount: "many" }] };
      await push(quin, halfWritten, revision + 3);
      await lookUntilShown(qp, closed, "the library that can no longer be read is closed");
      equal(await closed.getAttribute("data-problem"), "unreadable", "why the library was closed while it was looked at");
      await qp.waitForTimeout(600);
      equal(canon((await onServer(quin)).payload), canon(halfWritten), "the half-written library, as it was left");
      equal((await onServer(quin)).revision, revision + 4, "the revision of the half-written library");
      // ... and the look after it was repaired opens it again, without anybody pressing anything.
      await push(quin, after, revision + 4);
      await lookUntilShown(qp, qp.getByTestId("friends-page"), "the library is open again");
      await qp.goto(`${WEB}/`);
      await qp.getByTestId("greeting").waitFor();
      assert((await qp.getByTestId("greeting").innerText()).includes("Quin Q."), "the library is open again");

      // A backup file is held to the same: a newer or damaged one is not restored as what could be made of it.
      await qp.goto(`${WEB}/settings`);
      writeFileSync(`${OUTPUT}backup-newer.json`, JSON.stringify({ app: "shelfmark", v: 1, type: "backup", backup: newer }));
      await qp.getByTestId("backup-file").setInputFiles(`${OUTPUT}backup-newer.json`);
      equal(await qp.getByTestId("backup-problem").innerText(), "This file comes from a newer version of Shelfmark. Please update the app.", "a backup in a newer format");
      writeFileSync(`${OUTPUT}backup-damaged.json`, JSON.stringify({ app: "shelfmark", v: 1, type: "backup", backup: halfWritten }));
      await qp.getByTestId("backup-file").setInputFiles(`${OUTPUT}backup-damaged.json`);
      await until(async () => (await qp.getByTestId("backup-problem").innerText()) === "This is not a Shelfmark backup.", "a damaged backup is refused");
      equal(await qp.getByTestId("restore-dialog").count(), 0, "offers to restore what cannot be read");
      await context.close();
    },
    null,
  );

  await test(
    "a cover picture goes with its book: when the book is deleted, when it gets another cover, and with the account at the latest",
    async () => {
      const sven = account("Sven");
      const context = await newContext();
      const sp = await context.newPage();
      await signUp(sp, sven);
      await sp.getByTestId("empty-library").waitFor();
      sven.session = await signIn(sven.email, sven.password);
      const answers = async (address) => (await fetch(address)).status;
      const gone = (address, what) => until(async () => (await answers(address)) !== 200, what);
      /** What the server says is in Sven's folder. */
      const folder = async () => {
        const listed = await fetch(`${SERVER}/storage/v1/object/list/shelfmark-covers`, {
          method: "POST",
          headers: { apikey: KEY, Authorization: `Bearer ${sven.session.token}`, "Content-Type": "application/json" },
          body: JSON.stringify({ prefix: sven.session.id, limit: 100, offset: 0 }),
        });
        return (await listed.json()).map((entry) => entry.name);
      };
      const nameOf = (address) => address.split("/").pop();
      let colour = 40;
      /** Uploads a picture in the form that is open, and returns the address the form shows for it. */
      const upload = async (shownBefore = null) => {
        writeFileSync(`${OUTPUT}cover-sven.png`, png(300, 450, [colour, 90, 120]));
        colour += 30;
        await sp.getByTestId("cover-file").setInputFiles(`${OUTPUT}cover-sven.png`);
        const picture = sp.locator('[data-testid="book-form"] img[src*="/storage/v1/object/public/shelfmark-covers/"]');
        await until(async () => (await picture.count()) === 1 && (await picture.getAttribute("src")) !== shownBefore, "the uploaded picture in the form");
        return picture.getAttribute("src");
      };
      const edit = async (title) => {
        await sp.goto(`${WEB}/book/edit?id=${bookOf((await vaultOf(sven)).vault, title).id}`);
        await sp.getByTestId("book-form").waitFor();
      };
      const save = async () => {
        await sp.getByTestId("save-book").click();
        await sp.getByTestId("book-page").waitFor();
        await waitSaved(sp);
      };
      const remove = async () => {
        await askToDelete(sp);
        await sp.getByTestId("confirm").click();
      };

      // A book gets a picture.
      await addByHand(sp, { title: "Ronja", authors: "Astrid Lindgren" });
      await edit("Ronja");
      const first = await upload();
      await save();
      await untilVault(sven, (v) => bookOf(v, "Ronja").coverUrl === first, "the first picture in the library");
      equal(await answers(first), 200, "the picture while its book shows it");
      equal((await folder()).join(), nameOf(first), "what is in the folder of the account");
      // Nobody else is told what is in that folder.
      const tilda = account("Tilda");
      await signUpByApi(tilda);
      const asTilda = await fetch(`${SERVER}/storage/v1/object/list/shelfmark-covers`, {
        method: "POST",
        headers: { apikey: KEY, Authorization: `Bearer ${tilda.session.token}`, "Content-Type": "application/json" },
        body: JSON.stringify({ prefix: sven.session.id, limit: 100, offset: 0 }),
      });
      equal(JSON.stringify(await asTilda.json()), "[]", "what another account is told about the folder");

      // The book gets another cover: the old picture is removed once that is saved, the new one is there.
      await edit("Ronja");
      const second = await upload(first);
      assert(second !== first, "another upload has another address");
      equal(await answers(first), 200, "the old picture while the change is not saved");
      await save();
      await untilVault(sven, (v) => bookOf(v, "Ronja").coverUrl === second, "the second picture in the library");
      await gone(first, "the address of the replaced picture stops answering");
      equal(await answers(second), 200, "the new picture");

      // A picture that was uploaded and then not used is not left behind either.
      await edit("Ronja");
      const unused = await upload(second);
      equal(await answers(unused), 200, "the picture that is only in the form");
      // A new picture is something that would be lost, so the form asks.
      await sp.getByTestId("back").click();
      await sp.getByTestId("discard-dialog").getByTestId("confirm").click();
      await sp.getByTestId("book-page").waitFor();
      await gone(unused, "the address of the picture that was never saved stops answering");
      equal(await answers(second), 200, "the cover the book still shows");
      equal(bookOf((await vaultOf(sven)).vault, "Ronja").coverUrl, second, "the cover in the library after leaving the form");

      // Another book shows the same picture, by its address. Deleting one of the two leaves it.
      await addByHand(sp, { title: "Ronja, second copy", authors: "Astrid Lindgren" });
      await edit("Ronja, second copy");
      await sp.getByTestId("cover-address").fill(second);
      await sp.getByTestId("cover-address-use").click();
      await save();
      await untilVault(sven, (v) => v.books.filter((b) => b.coverUrl === second).length === 2, "two books with the same picture");
      await remove();
      await untilVault(sven, (v) => v.books.length === 1, "one of the two deleted");
      await sp.waitForTimeout(800);
      equal(await answers(second), 200, "a picture another book still shows");
      // The last book that shows it is deleted: now the picture goes.
      await openBook(sp, sven, "Ronja");
      await remove();
      await untilVault(sven, (v) => v.books.length === 0, "the book deleted");
      await gone(second, "the address of the picture stops answering once its book is deleted");
      equal((await folder()).length, 0, "pictures left in the folder of the account");

      // A picture that cannot be removed does not stop its book from being deleted.
      await addByHand(sp, { title: "Emil", authors: "Erich Kaestner" });
      await edit("Emil");
      const stuck = await upload();
      await save();
      await untilVault(sven, (v) => bookOf(v, "Emil").coverUrl === stuck, "the picture of the third book");
      await sp.route("**/storage/v1/object/shelfmark-covers/**", (route) => (route.request().method() === "DELETE" ? route.abort() : route.continue()));
      await remove();
      await untilVault(sven, (v) => v.books.length === 0, "the book is deleted although its picture could not be removed");
      await sp.getByTestId("empty-library").waitFor();
      await sp.waitForTimeout(600);
      equal(await answers(stuck), 200, "the picture that could not be removed");
      await sp.unroute("**/storage/v1/object/shelfmark-covers/**");

      // The account is deleted. No book names that picture any more, but the folder is asked what it holds, and everything in it goes.
      const asked = [];
      sp.on("request", (r) => {
        if (r.url().endsWith("/storage/v1/object/list/shelfmark-covers")) asked.push(`list ${r.postData()}`);
        if (r.method() === "DELETE" && r.url().includes("/storage/v1/object/shelfmark-covers/")) asked.push(`remove ${nameOf(r.url())}`);
        if (r.url().endsWith("/rest/v1/rpc/shelfmark_delete_account")) asked.push("account");
      });
      await sp.goto(`${WEB}/settings`);
      await sp.getByTestId("delete-account").click();
      await sp.getByTestId("delete-account-check").check();
      await sp.getByTestId("delete-account-confirm").click();
      await sp.getByTestId("login-notice").waitFor();
      equal(await sp.getByTestId("login-notice").innerText(), "Your account is deleted.", "the notice after deleting");
      equal(asked.join(" | "), `list ${JSON.stringify({ prefix: sven.session.id, limit: 100, offset: 0 })} | remove ${nameOf(stuck)} | account`, "what was asked of the server, in this order");
      assert((await answers(stuck)) !== 200, "the picture of a book that was removed earlier no longer answers once the account is deleted");
      await context.close();
    },
    null,
  );

  await test(
    "earlier versions of the library are listed in the settings, one is brought back, and that is taken back again",
    async () => {
      const push = (who, document, expected) => rpc(who.session.token, "shelfmark_vault_push", { p_payload: document, p_expected: expected });
      const history = async (who) => (await rpc(who.session.token, "shelfmark_vault_history")).versions;
      const libraryOf = (titles, name) => ({ exportedAt: 1, books: titles.map((title, index) => ({ id: index + 1, title, authors: "Somebody" })), shelves: [], links: [], quotes: [], prefs: { profileName: name } });

      // Edda's library as her phone saved it: three books first, and then, by a slip, only one of them.
      const edda = account("Edda");
      await signUpByApi(edda);
      await push(edda, libraryOf(["Heidi", "Krabat", "Momo"], "Edda"), 0);
      await push(edda, libraryOf(["Momo"], "Edda"), 1);
      equal(JSON.stringify((await history(edda)).map((v) => [v.revision, v.books])), "[[1,3]]", "what the server kept when the second save replaced the first");
      const kept = (await history(edda))[0];

      const context = await newContext();
      const page = await context.newPage();
      await signInOnPage(page, edda);
      await page.getByTestId("greeting").waitFor();
      await page.goto(`${WEB}/settings`);
      const card = page.getByTestId("history-card");
      await card.waitFor();
      equal(await card.locator("h2").innerText(), "EARLIER VERSIONS", "the title of the section");
      assert((await card.locator("p").first().innerText()).startsWith("The server keeps up to ten earlier versions of your library"), "what the section says");
      const rows = card.getByTestId("version");
      await rows.first().waitFor();
      const listed = async () => rows.evaluateAll((items) => items.map((item) => `${item.dataset.revision}:${item.dataset.books}`).join(" "));
      equal(await listed(), "1:3", "the versions in the list");
      // Date and time, and how many books it held.
      const when = new Intl.DateTimeFormat("en-GB", { dateStyle: "medium", timeStyle: "short", timeZone: "UTC" }).format(new Date(kept.at));
      equal((await rows.first().innerText()).replace(/\s+/g, " "), `${when} 3 books Bring back`, "a version in the list");
      deepAudit(await audit(page), "settings with earlier versions");
      await card.scrollIntoViewIfNeeded();
      await page.waitForTimeout(300);
      await shot(page, "history");

      // Edda adds a book here. That save is less than an hour after the last version was kept, so the list stays as it is.
      await addByHand(page, { title: "Tschick", authors: "Wolfgang Herrndorf" });
      await untilVault(edda, (v) => v.books.length === 2, "the book added on the website");
      await page.goto(`${WEB}/settings`);
      await rows.first().waitFor();
      equal(await listed(), "1:3", "the versions after a save within the hour");

      // She brings the library with three books back. It asks first, and says what happens.
      await rows.first().getByTestId("version-restore").click();
      const dialog = page.getByTestId("history-restore-dialog");
      await dialog.waitFor();
      const question = await dialog.innerText();
      assert(question.includes(`Bring back the library of ${when}?`), `the question: ${question}`);
      assert(question.includes("It replaces your library on every device. What you have now is kept as an earlier version."), "what bringing back does");
      deepAudit(await audit(page), "question before bringing a version back");
      await dialog.getByTestId("confirm").click();
      await page.locator(".toast").filter({ hasText: `The library of ${when} is back.` }).waitFor();
      // The page shows the restored library at once, without a reload: the shelf is one click away.
      const restored = await untilVault(edda, (v) => v.books.length === 3, "three books on the server again");
      equal(restored.books.map((b) => b.title).join(", "), "Heidi, Krabat, Momo", "the library that is back");
      await page.locator('[data-testid="nav-shelf"]').click();
      await page.getByTestId("greeting").waitFor();
      assert((await page.getByTestId("greeting").innerText()).includes("3 books"), `the shelf after bringing back: ${await page.getByTestId("greeting").innerText()}`);
      // What she had before is kept in turn, with the book she added: nothing is lost by bringing something back.
      await cardUp(page);
      await page.getByTestId("index-card").getByRole("link", { name: "Settings" }).click();
      await until(async () => (await listed()) === "3:2 1:3", "the list after bringing back");
      equal(JSON.stringify((await history(edda)).map((v) => [v.revision, v.books])), "[[3,2],[1,3]]", "what the server keeps now");

      // And she takes that back again: the library with the book she added.
      await rows.first().getByTestId("version-restore").click();
      await dialog.getByTestId("confirm").click();
      const again = await untilVault(edda, (v) => v.books.length === 2, "two books on the server again");
      equal(again.books.map((b) => b.title).sort().join(", "), "Momo, Tschick", "the library after taking it back");
      await until(async () => (await listed()).startsWith("4:3 3:2"), "the list after taking it back");

      // A change that is not saved yet is not thrown away by bringing a version back: nothing is brought back until it is saved.
      await page.route((url) => isSave(url.href), (route) => route.abort());
      await page.getByTestId("profile-name-field").fill("Edda E.");
      await page.getByTestId("profile-name-field").blur();
      await page.locator('[data-testid="save-state"][data-state="error"]:visible').waitFor();
      const revisionBefore = (await vaultOf(edda)).revision;
      await rows.first().getByTestId("version-restore").click();
      await dialog.getByTestId("confirm").click();
      const problem = card.getByTestId("history-problem");
      await problem.waitFor();
      equal(await problem.innerText(), "Your last changes could not be saved yet, so nothing was brought back: they would have been lost. Try again once they are saved.", "why nothing was brought back");
      equal((await vaultOf(edda)).revision, revisionBefore, "the revision on the server after a refused try");
      equal(await page.getByTestId("profile-name-field").inputValue(), "Edda E.", "what Edda typed is still there");
      // Once the change is saved, it works, and the change is in the version that is kept in turn.
      await page.unrouteAll({ behavior: "ignoreErrors" });
      await untilVault(edda, (v) => v.prefs.profileName === "Edda E.", "the change is saved once the connection is back", 20);
      await waitSaved(page);
      const withName = (await vaultOf(edda)).revision;
      await rows.first().getByTestId("version-restore").click();
      await dialog.getByTestId("confirm").click();
      await untilVault(edda, (v) => v.books.length === 3, "the three books once more");
      equal(await problem.count(), 0, "the problem after it worked");
      await until(async () => (await listed()).startsWith(`${withName}:2 `), "the version with the last change is kept, and listed first");
      await rows.first().getByTestId("version-restore").click();
      await dialog.getByTestId("confirm").click();
      const named = await untilVault(edda, (v) => v.books.length === 2, "back to the library with the last change");
      equal(named.prefs.profileName, "Edda E.", "the change that was saved before bringing a version back");
      await until(async () => (await page.getByTestId("profile-name-field").inputValue()) === "Edda E.", "the page shows the name again");

      // A version that is no longer kept, because it was tidied away since the list was shown.
      await page.route("**/rest/v1/rpc/shelfmark_vault_restore", (route) => route.fulfill({ status: 400, contentType: "application/json", body: JSON.stringify({ code: "P0001", message: "shelfmark:unknown_version" }) }));
      await rows.first().getByTestId("version-restore").click();
      await dialog.getByTestId("confirm").click();
      await problem.waitFor();
      equal(await problem.innerText(), "The server no longer keeps this version.", "a version that is gone");
      await page.unroute("**/rest/v1/rpc/shelfmark_vault_restore");
      // Never more than ten are kept, and the newest stands first.
      const versions = await history(edda);
      assert(versions.length <= 10 && versions.every((v, i) => i === 0 || versions[i - 1].revision > v.revision), `the versions the server keeps: ${JSON.stringify(versions)}`);

      // A server from before earlier versions were kept says so in place of the list.
      await page.route("**/rest/v1/rpc/shelfmark_vault_history", (route) =>
        route.fulfill({ status: 404, contentType: "application/json", body: JSON.stringify({ code: "PGRST202", message: "Could not find the function public.shelfmark_vault_history in the schema cache" }) }),
      );
      await page.reload();
      const unavailable = page.getByTestId("history-unavailable");
      await unavailable.waitFor();
      equal(await unavailable.innerText(), "This server does not keep earlier versions yet.", "a server without earlier versions");
      equal(await rows.count(), 0, "versions listed by a server that keeps none");
      await context.close();

      // A new account has none yet, and is told when the first one will be there. Here in German, on a phone.
      const finn = account("Finn");
      const german = await newContext({ locale: "de-CH", viewport: PHONE });
      const fp = await german.newPage();
      await signUp(fp, finn);
      await fp.getByTestId("empty-library").waitFor();
      await fp.goto(`${WEB}/settings`);
      const karte = fp.getByTestId("history-card");
      await karte.waitFor();
      equal(await karte.locator("h2").innerText(), "FRÜHERE STÄNDE", "the title, in German");
      equal(await karte.getByTestId("history-empty").innerText(), "Noch keine früheren Stände. Der erste wird bei deiner nächsten Änderung aufbewahrt.", "no versions yet, in German");
      deepAudit(await audit(fp), "settings without earlier versions, in German on a phone");
      // The next change keeps the first one.
      await addByHand(fp, { title: "Heidi", authors: "Johanna Spyri" });
      await fp.goto(`${WEB}/settings`);
      await karte.getByTestId("version").first().waitFor();
      equal(await karte.getByTestId("version").first().getByTestId("version-restore").innerText(), "Zurückholen", "the button, in German");
      await german.close();
    },
    null,
  );

  await test(
    "delete the account, after a confirmation that names what goes, and its pictures with it",
    async () => {
      const context = await newContext();
      const zedPage = await context.newPage();
      await signUp(zedPage, zed);
      await zedPage.getByTestId("empty-library").waitFor();
      await addByHand(zedPage, { title: "Goodbye", authors: "Zed" });
      zed.session = await signIn(zed.email, zed.password);
      // The book carries a picture Zed uploaded. It has to go with the account.
      const goodbye = bookOf((await vaultOf(zed)).vault, "Goodbye");
      await zedPage.goto(`${WEB}/book/edit?id=${goodbye.id}`);
      await zedPage.getByTestId("book-form").waitFor();
      writeFileSync(`${OUTPUT}cover-zed.png`, png(300, 450, [60, 70, 120]));
      await zedPage.getByTestId("cover-file").setInputFiles(`${OUTPUT}cover-zed.png`);
      const picture = zedPage.locator('[data-testid="book-form"] img[src*="/storage/v1/object/public/shelfmark-covers/"]');
      await picture.waitFor();
      const address = await picture.getAttribute("src");
      assert(address.startsWith(`${SERVER}/storage/v1/object/public/shelfmark-covers/${zed.session.id}/`), `the address of Zed's picture: ${address}`);
      await zedPage.getByTestId("save-book").click();
      await zedPage.getByTestId("book-page").waitFor();
      await untilVault(zed, (v) => bookOf(v, "Goodbye").coverUrl === address, "the address of Zed's cover in their library");
      equal((await fetch(address)).status, 200, "the picture while the account exists");
      const steps = [];
      let removal = null;
      zedPage.on("request", (r) => {
        if (r.method() === "DELETE" && r.url().includes("/storage/v1/object/shelfmark-covers/")) {
          steps.push("picture");
          removal = r;
        }
        if (r.url().endsWith("/rest/v1/rpc/shelfmark_delete_account")) steps.push("account");
      });
      await zedPage.goto(`${WEB}/settings`);
      await zedPage.getByTestId("delete-account").click();
      const dialog = zedPage.getByTestId("delete-account-dialog");
      await dialog.waitFor();
      const text = await dialog.innerText();
      for (const word of ["library", "books", "lists", "quotes", "friends", "cannot be undone", zed.email]) assert(text.includes(word), `the confirmation names: ${word}`);
      assert(await zedPage.getByTestId("delete-account-confirm").isDisabled(), "nothing is deleted before the box is ticked");
      await zedPage.getByTestId("delete-account-check").check();
      await zedPage.getByTestId("delete-account-confirm").click();
      await zedPage.getByTestId("login-notice").waitFor();
      equal(await zedPage.getByTestId("login-notice").innerText(), "Your account is deleted.", "the notice after deleting");
      // The picture was removed first, while there was still somebody allowed to remove it.
      equal(steps.join(", "), "picture, account", "what was asked of the server, in this order");
      equal(removal.url(), address.replace("/object/public/", "/object/"), "which picture was removed");
      equal(removal.headers().apikey, KEY, "the key of the project goes along");
      assert(/^Bearer .+\..+\..+$/.test(removal.headers().authorization ?? ""), "and so does Zed's sign-in");
      assert((await fetch(address)).status !== 200, "the address of the picture no longer answers");
      // The sign-in is gone with everything else.
      await zedPage.getByTestId("email").fill(zed.email);
      await zedPage.getByTestId("password").fill(zed.password);
      await zedPage.getByTestId("submit").click();
      equal(await zedPage.getByTestId("login-problem").innerText(), "E-mail or password is not right.", "signing in to a deleted account");
      await context.close();

      // A picture that cannot be removed does not keep anybody from leaving.
      const yuri = account("Yuri");
      const created = await (await fetch(`${SERVER}/auth/v1/signup`, { method: "POST", headers: { apikey: KEY, "Content-Type": "application/json" }, body: JSON.stringify({ email: yuri.email, password: yuri.password }) })).json();
      yuri.session = { token: created.access_token, id: created.user.id };
      await rpc(yuri.session.token, "shelfmark_hello", { p_name: "Yuri" });
      const file = `${SERVER}/storage/v1/object/shelfmark-covers/${yuri.session.id}/kept.jpg`;
      const stored = await fetch(file, { method: "POST", headers: { apikey: KEY, Authorization: `Bearer ${yuri.session.token}`, "Content-Type": "image/png", "x-upsert": "true" }, body: COVER_PNG });
      equal(stored.status, 200, "Yuri's picture is on the server");
      const kept = file.replace("/object/", "/object/public/");
      await rpc(yuri.session.token, "shelfmark_vault_push", { p_payload: { exportedAt: 1, books: [{ id: 1, title: "Stuck", coverUrl: kept }], shelves: [], links: [], quotes: [] }, p_expected: 0 });
      const second = await newContext();
      const yuriPage = await second.newPage();
      await yuriPage.route("**/storage/v1/object/shelfmark-covers/**", (route) => (route.request().method() === "DELETE" ? route.abort() : route.continue()));
      await signInOnPage(yuriPage, yuri);
      await yuriPage.getByTestId("greeting").waitFor();
      await yuriPage.goto(`${WEB}/settings`);
      await yuriPage.getByTestId("delete-account").click();
      await yuriPage.getByTestId("delete-account-check").check();
      await yuriPage.getByTestId("delete-account-confirm").click();
      await yuriPage.getByTestId("login-notice").waitFor();
      equal(await yuriPage.getByTestId("login-notice").innerText(), "Your account is deleted.", "the account goes although its picture could not be removed");
      let gone = false;
      try {
        await signIn(yuri.email, yuri.password);
      } catch {
        gone = true;
      }
      assert(gone, "Yuri's sign-in is gone");
      await second.close();
    },
    null,
  );

  // ------------------------------------------------------------------------------
  console.log("\nBooks that are away, and the book cart");
  {
    /**
     * How a book on the page is drawn: whether it is away, what it says, whether its
     * outline is dashed in the colour of the theme for it, and how much of its picture
     * can be seen.
     */
    const drawn = (locator) =>
      locator.evaluate((element) => {
        // On paper it is another colour than on the wall.
        const probe = document.createElement("span");
        probe.style.color = "var(--away)";
        element.parentElement.append(probe);
        const line = getComputedStyle(probe).color;
        probe.remove();
        const style = getComputedStyle(element);
        const picture = element.querySelector(".spine-body, .cover, .cloth-plate");
        return {
          away: element.classList.contains("away"),
          words: element.getAttribute("data-away"),
          dashed: style.outlineStyle === "dashed" && style.outlineColor === line,
          bare: style.outlineColor === "rgba(0, 0, 0, 0)",
          seen: Number(getComputedStyle(picture).opacity),
        };
      });
    /** Waits until a book is drawn away (45 percent of it seen, a dashed outline) or as usual, the fade included. */
    const awayIs = (locator, away, what) =>
      until(async () => {
        const look = await drawn(locator);
        return away ? look.away && look.dashed && Math.abs(look.seen - 0.45) < 0.001 : !look.away && look.bare && look.seen === 1;
      }, `${what} ${away ? "is drawn away" : "is drawn as usual"}`);
    /** Text that is exactly this, for finding a book by its title. */
    const exactly = (text) => new RegExp(`^${text.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}$`);

    // Lou lends, Vera borrows. Both read in a browser, and act on the loan as their phones would.
    const lou = account("Lou");
    const vera = account("Vera");
    let loan = null;
    let louContext = null;
    let lp = null;
    const louSpine = (name) => lp.locator(`.bookcase [aria-label="${name}"]`);

    await test(
      "a book that is away stands see-through with a dashed outline: lent by a loan or by hand, or given back unfinished, wherever the shelf is drawn",
      async () => {
        await signUpByApi(lou);
        await signUpByApi(vera);
        await rpc(vera.session.token, "shelfmark_add_friend", { p_code: (await rpc(lou.session.token, "shelfmark_hello")).code });
        await rpc(lou.session.token, "shelfmark_vault_push", {
          p_payload: {
            exportedAt: 1,
            books: [
              { id: 101, title: "Momo", authors: "Michael Ende", pageCount: 304, status: "READ", readCount: 1, currentPage: 304, startedOn: today - 12, finishedOn: today, addedAt: 1, updatedAt: 1 },
              { id: 102, title: "Emma", authors: "Jane Austen", pageCount: 474, addedAt: 2, updatedAt: 2 },
              { id: 103, title: "Dune", authors: "Frank Herbert", pageCount: 896, status: "READING", currentPage: 120, startedOn: today - 9, addedAt: 3, updatedAt: 3 },
              { id: 104, title: "Heidi", authors: "Johanna Spyri", pageCount: 250, status: "READ", readCount: 1, currentPage: 250, finishedOn: today - 20, addedAt: 4, updatedAt: 4 },
              { id: 105, title: "Krabat", authors: "Otfried Preussler", pageCount: 320, addedAt: 5, updatedAt: 5 },
              // Borrowed from Lena by hand, and given back before Lou finished it. It is the book Lou read in last.
              { id: 106, title: "The Hobbit", authors: "J. R. R. Tolkien", pageCount: 310, ownership: "NOT_OWNED", borrowedFrom: "Lena", status: "READING", currentPage: 90, startedOn: today - 30, addedAt: 6, updatedAt: 6 },
            ],
            shelves: [{ id: 31, name: "Classics", position: 0, createdAt: 1 }],
            links: [
              { bookId: 102, shelfId: 31 },
              { bookId: 104, shelfId: 31 },
            ],
            quotes: [],
            prefs: { viewMode: "SPINES", profileName: "Lou" },
          },
          p_expected: 0,
        });
        // Vera borrows Momo, and has it.
        loan = await rpc(vera.session.token, "shelfmark_loan_ask", { p_friend: lou.session.id, p_book: 101, p_info: { title: "Momo", authors: "Michael Ende", pageCount: 304 } });
        await act(lou, loan.id, "agree", { p_due: today + 14 });
        await act(lou, loan.id, "hand");
        await act(vera, loan.id, "receive");

        louContext = await newContext();
        lp = await louContext.newPage();
        await signInOnPage(lp, lou);
        await lp.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        // The first look at the server writes the loan on Lou's book.
        await untilVault(lou, (v) => bookOf(v, "Momo").lentTo === "Vera" && bookOf(v, "Momo").loanId === loan.id, "Momo lent to Vera by the loan");
        await awayIs(louSpine("Momo, Lent to Vera"), true, "Momo, out on a loan");

        // Emma is lent by hand, to somebody without Shelfmark. Her page says so under the title, and her cover steps back.
        await openBook(lp, lou, "Emma");
        await awayIs(lp.getByTestId("book-cover"), false, "Emma's cover while she is at home");
        await lp.getByTestId("mark-lent").click();
        await lp.getByTestId("name-field").fill("Bo");
        await lp.getByTestId("name-save").click();
        await awayIs(lp.getByTestId("book-cover"), true, "the cover on Emma's page");
        equal(await lp.getByTestId("away-words").innerText(), "Lent to Bo", "what Emma's page says");
        equal(await lp.getByTestId("book-cover").getAttribute("data-away"), "Lent to Bo", "what the cover says");
        await untilVault(lou, (v) => bookOf(v, "Emma").lentTo === "Bo", "Emma lent to Bo");

        // On the shelf: spines. Emma stands on the shelf of unread books and on Lou's own list, away on both.
        await lp.goto(`${WEB}/`);
        await lp.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        equal(await louSpine("Emma, Lent to Bo").count(), 2, "Emma, away on the shelf of her status and on the list Classics");
        for (let i = 0; i < 2; i++) await awayIs(louSpine("Emma, Lent to Bo").nth(i), true, `Emma on shelf ${i + 1}`);
        await awayIs(louSpine("Momo, Lent to Vera"), true, "Momo");
        await awayIs(louSpine("The Hobbit, Given back to Lena, not finished"), true, "The Hobbit, borrowed by hand and given back");
        for (const title of ["Dune", "Heidi", "Krabat"]) await awayIs(louSpine(title).first(), false, title);
        // The book Lou reads in is the first card of the shelf, and it is away too.
        await awayIs(lp.getByTestId("continue-reading"), true, "the book being read");
        equal(await lp.getByTestId("continue-reading").getByTestId("away-words").innerText(), "Given back to Lena, not finished", "what the card says");
        // With motion on and no wish for less of it, the change fades.
        assert((await lp.locator(".bookcase .spine-body").first().evaluate((element) => getComputedStyle(element).transitionProperty)).includes("opacity"), "the picture of a spine fades");

        // Covers.
        await onCard(lp, "view-COVERS");
        await lp.getByTestId("cover-shelf").waitFor();
        await awayIs(louSpine("Momo, Lent to Vera"), true, "Momo's cover");
        await awayIs(louSpine("The Hobbit, Given back to Lena, not finished"), true, "the cover of The Hobbit");
        await awayIs(louSpine("Dune").first(), false, "Dune's cover");

        // The list: the cover is see-through, the words keep their full contrast.
        await onCard(lp, "view-LIST");
        await lp.getByTestId("book-list").waitFor();
        const row = (title) => lp.getByTestId("book-row").filter({ has: lp.locator(".book-row-title", { hasText: exactly(title) }) });
        for (const title of ["Momo", "Emma", "The Hobbit"]) await awayIs(row(title), true, `${title} in the list`);
        for (const title of ["Dune", "Heidi", "Krabat"]) await awayIs(row(title), false, `${title} in the list`);
        const words = await row("Momo").evaluate((element) => {
          const full = (node) => {
            for (let at = node; at && at !== element.parentElement; at = at.parentElement) if (Number(getComputedStyle(at).opacity) !== 1) return false;
            return true;
          };
          return { title: full(element.querySelector(".book-row-title")), authors: full(element.querySelector(".book-row-authors")), said: full(element.querySelector(".away-words")), text: element.querySelector(".away-words").textContent };
        });
        assert(words.title && words.authors && words.said, `the words of an away row are not see-through: ${JSON.stringify(words)}`);
        equal(words.text, "Lent to Vera", "the words in the row");

        // Search and filters.
        await search(lp, "emma");
        await awayIs(row("Emma"), true, "Emma found by the search");
        equal(await lp.getByTestId("book-row").count(), 1, "rows the search found");
        await search(lp, "");
        await onCard(lp, "filter-lent");
        await lp.getByTestId("book-count").filter({ hasText: "2 books" }).waitFor();
        for (const title of ["Momo", "Emma"]) await awayIs(row(title), true, `${title} among the books lent out`);
        await onCard(lp, "filter-list_31");
        await awayIs(row("Emma"), true, "Emma on the list Classics");
        await awayIs(row("Heidi"), false, "Heidi on the list Classics");

        // Statistics, calendar, recap and milestones tell what happened, and draw every book as usual.
        for (const path of ["/stats", "/stats/calendar", "/stats/recap", "/stats/milestones"]) {
          await lp.goto(`${WEB}${path}`);
          await lp.locator("main#content h1").first().waitFor();
          await lp.waitForTimeout(250);
          equal(await lp.locator(".away, [data-away]").count(), 0, `books drawn away on ${path}`);
        }
        // Momo, read this month and lent now, is in the recap like any book.
        await lp.goto(`${WEB}/stats/recap`);
        await lp.locator('a[aria-label="Momo"]').first().waitFor();
        deepAudit(await audit(lp), "the recap");
      },
      () => lp,
    );

    await test(
      "the shelf with books that are away, in spines, covers and list, in a light and a dark theme",
      async () => {
        const dark = await newContext({ colorScheme: "dark", reducedMotion: "reduce" });
        const dp = await dark.newPage();
        await signInOnPage(dp, lou);
        await dp.getByTestId("greeting").waitFor();
        // The library follows the system here: one look at the page says whether it is dark.
        const ground = await dp.evaluate(() => getComputedStyle(document.body).backgroundColor);
        const [r, g, b] = ground.match(/\d+/g).map(Number);
        assert(r + g + b < 200, `the dark theme is on: ${ground}`);
        for (const [page, theme] of [
          [lp, "light"],
          [dp, "dark"],
        ]) {
          for (const view of ["SPINES", "COVERS", "LIST"]) {
            await page.goto(`${WEB}/`);
            await page.getByTestId("greeting").waitFor();
            await onCard(page, `view-${view}`);
            await page.getByTestId(view === "SPINES" ? "spine-shelf" : view === "COVERS" ? "cover-shelf" : "book-list").waitFor();
            const momo = view === "LIST" ? page.getByTestId("book-row").filter({ has: page.locator(".book-row-title", { hasText: exactly("Momo") }) }) : page.locator('.bookcase [aria-label="Momo, Lent to Vera"]');
            await awayIs(momo, true, `Momo in the ${view.toLowerCase()} of the ${theme} theme`);
            // All of them are in front of the painted wall: the bookcase, and the sheet of the list that is pinned to it.
            equal(await page.locator(".shelf-wall").count(), 1, `the wall in the ${view.toLowerCase()} of the ${theme} theme`);
            await page.waitForTimeout(500);
            await shot(page, `away-${view.toLowerCase()}-${theme}`);
          }
        }
        // Less movement was asked for in the dark browser: the change between away and here does not fade there.
        await onCard(dp, "view-SPINES");
        await dp.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        equal(await dp.locator(".bookcase .spine-body").first().evaluate((element) => getComputedStyle(element).transitionDuration), "0s", "how long the change of a spine takes with less movement");
        await dark.close();
      },
      () => lp,
    );

    await test(
      "the borrower's copy given back unfinished is away in every status but read, and marking it read makes it solid",
      async () => {
        const veraContext = await newContext({ viewport: PHONE });
        const vp = await veraContext.newPage();
        await signInOnPage(vp, vera);
        const copy = bookOf(await untilVault(vera, (v) => bookOf(v, "Momo")?.ownership === "BORROWED", "Vera's copy of Momo"), "Momo");
        await vp.goto(`${WEB}/book?id=${copy.id}`);
        await vp.getByTestId("book-page").waitFor();
        // While Vera has it, it is hers to read: solid.
        await awayIs(vp.getByTestId("book-cover"), false, "Vera's copy while she has it");

        // Vera gives it back. Until Lou says she has it, it is still lent on Lou's shelf.
        await act(vera, loan.id, "give_back");
        await lp.goto(`${WEB}/`);
        await onCard(lp, "view-SPINES");
        await lp.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        await lookNow(lp);
        await lp.waitForTimeout(700);
        await awayIs(louSpine("Momo, Lent to Vera"), true, "Momo, given back but not yet taken back");
        await act(lou, loan.id, "take_back");
        await until(async () => {
          await lookNow(lp);
          return (await louSpine("Momo").count()) > 0;
        }, "Momo home on Lou's shelf");
        await awayIs(louSpine("Momo"), false, "Momo, back at home");

        // Vera's copy stays in her library, not hers, with the name of whom she gave it back to.
        await until(async () => {
          await lookNow(vp);
          return (await vp.getByTestId("away-words").count()) > 0;
        }, "Vera's copy is given back");
        await awayIs(vp.getByTestId("book-cover"), true, "Vera's copy, given back unread");
        equal(await vp.getByTestId("away-words").innerText(), "Given back to Lou, not finished", "what Vera's copy says");
        const back = bookOf((await vaultOf(vera)).vault, "Momo");
        equal(back.ownership, "NOT_OWNED", "Vera's copy is not hers");
        equal(back.loanId, loan.id, "and keeps the loan");
        equal(back.borrowedFrom, "Lou", "and whom it came from");
        // Away in every status but read.
        for (const status of ["READING", "ABANDONED", "WISHLIST", "NONE"]) {
          await vp.getByTestId(`status-${status}`).click();
          await untilVault(vera, (v) => (bookOf(v, "Momo").status ?? "NONE") === status, `Vera's copy is ${status}`);
          await awayIs(vp.getByTestId("book-cover"), true, `Vera's copy, ${status}`);
        }
        await shot(vp, "away-book-phone");
        // Read: solid like every other book.
        await vp.getByTestId("status-READ").click();
        await awayIs(vp.getByTestId("book-cover"), false, "Vera's copy, read");
        equal(await vp.getByTestId("away-words").count(), 0, "words about being away once it is read");
        await untilVault(vera, (v) => bookOf(v, "Momo").status === "READ", "Vera's copy is read");
        await vp.goto(`${WEB}/`);
        await vp.getByTestId("greeting").waitFor();
        await awayIs(vp.locator('.bookcase [aria-label="Momo"]'), false, "Momo on Vera's shelf, read");
        // Picked up again, it is away again.
        await vp.goto(`${WEB}/book?id=${copy.id}`);
        await vp.getByTestId("status-READING").click();
        await awayIs(vp.getByTestId("book-cover"), true, "Vera's copy, read again from the start");
        await veraContext.close();
        await louContext.close();
      },
      () => lp,
    );

    // Cora fills a book cart.
    const cora = account("Cora");
    let coraContext = null;
    let cp = null;
    /** What the browser keeps of Cora's cart, read back. */
    const kept = async () => JSON.parse((await cp.evaluate((id) => window.localStorage.getItem(`shelfmark.cart.${id}`), cora.session.id)) ?? "null");
    const cartItem = (title) => cp.getByTestId("cart-item").filter({ has: cp.locator('[data-testid="cart-item-title"]', { hasText: exactly(title) }) });

    await test(
      "the book cart: three books from the search onto the cart, one set apart, all shelved with one save, each with its status, ownership and lists",
      async () => {
        await signUpByApi(cora);
        await rpc(cora.session.token, "shelfmark_vault_push", {
          p_payload: {
            exportedAt: 1,
            books: [{ id: 201, title: "Altes Buch ohne Code", authors: "Erika Muster", addedAt: 1, updatedAt: 1 }],
            shelves: [
              { id: 41, name: "Holiday", position: 0, createdAt: 1 },
              { id: 42, name: "Series", position: 1, createdAt: 2 },
            ],
            links: [],
            quotes: [],
          },
          p_expected: 0,
        });
        coraContext = await newContext();
        cp = await coraContext.newPage();
        await signInOnPage(cp, cora);
        await cp.getByTestId("greeting").waitFor();
        await waitSaved(cp);
        const saves = [];
        cp.on("request", (r) => {
          if (isSave(r.url())) saves.push(r.url());
        });
        equal(await cp.getByTestId("nav-cart-count").count(), 0, "a cart counted in the navigation while it is empty");
        await cp.getByTestId("add-book").click();
        await cp.getByTestId("add-page").waitFor();
        equal(await cp.getByTestId("cart-open").count(), 0, "the bar of the cart while it is empty");
        await cp.getByTestId("search-field").fill("vorleser");
        await cp.getByTestId("search-submit").click();
        await cp.getByTestId("results-heading").filter({ hasText: "Results" }).waitFor();
        const row = (title) => cp.getByTestId("result-row").filter({ has: cp.locator(".hit-title", { hasText: exactly(title) }) });
        const toggle = (title) => row(title).getByTestId("cart-toggle");
        const said = () => cp.getByTestId("cart-said").textContent();

        // Every result has the button, and it says what it does and to which book.
        equal(await cp.getByTestId("cart-toggle").count(), await cp.getByTestId("result-row").count(), "results with a button for the cart");
        equal(await toggle("Der Vorleser").getAttribute("title"), "Put on the cart", "the button");
        equal(await toggle("Der Vorleser").getAttribute("aria-label"), "Put on the cart: Der Vorleser", "the button, as a screen reader hears it");
        await toggle("Der Vorleser").click();
        equal(await toggle("Der Vorleser").getAttribute("aria-pressed"), "true", "the button of a book on the cart");
        equal(await toggle("Der Vorleser").getAttribute("aria-label"), "On the cart: Der Vorleser", "what it says then");
        equal(await said(), "1 book on the cart", "what a screen reader is told");
        // The same button takes it off, and puts it back.
        await toggle("Der Vorleser").click();
        equal(await toggle("Der Vorleser").getAttribute("aria-pressed"), "false", "the button once the book is off the cart");
        equal(await said(), "0 books on the cart", "what a screen reader is told then");
        equal(await cp.getByTestId("cart-open").count(), 0, "the bar of an empty cart");
        await toggle("Der Vorleser").click();
        // By keyboard.
        await toggle("Der Vorleser von Bernhard Schlink").focus();
        await cp.keyboard.press("Enter");
        equal(await toggle("Der Vorleser von Bernhard Schlink").getAttribute("aria-pressed"), "true", "a book put on the cart by keyboard");
        // A result that is opened still offers to add it straight away, and the cart beside that.
        await row("Der Vorleser von Bernhard Schlink (Lektürehilfe)").getByTestId("search-result").click();
        await cp.getByTestId("preview").waitFor();
        equal(await cp.getByTestId("confirm-add").innerText(), "Add", "adding straight onto the shelf");
        equal(await cp.getByTestId("preview-cart").innerText(), "Put on the cart", "the cart in the preview");
        await cp.getByTestId("preview-cart").click();
        await cp.getByTestId("preview").waitFor({ state: "detached" });
        equal(await toggle("Der Vorleser von Bernhard Schlink (Lektürehilfe)").getAttribute("aria-pressed"), "true", "the book put on the cart from its preview");
        // A book that is on the shelf already goes onto the cart as well.
        await toggle("Altes Buch ohne Code").click();
        equal(await said(), "4 books on the cart", "what a screen reader is told");
        equal(await cp.getByTestId("cart-bar-count").innerText(), "4", "the flag on the way to the cart");
        assert((await cp.getByTestId("cart-open").textContent()).includes("4 books on the cart"), "and what it says to a screen reader");
        equal(await cp.getByTestId("nav-cart-count").count(), 0, "the same count on the tab of the shelf, on the page that has it already");
        equal(saves.length, 0, "saves while books go onto the cart");
        deepAudit(await audit(cp), "the search with books on the cart");
        await shot(cp, "cart-search");

        await cp.getByTestId("cart-open").click();
        await cp.getByTestId("cart-page").waitFor();
        equal(await cp.getByTestId("cart-item").count(), 4, "books on the cart");
        equal(await cartItem("Altes Buch ohne Code").getByTestId("cart-already-here").innerText(), "Already on your shelf", "the book that is here already");
        equal(await cp.getByTestId("cart-left-out").innerText(), "1 book is already on your shelf and is left out", "what is left out");
        equal(await cp.getByTestId("cart-shelve").innerText(), "Shelve all 3 books", "the button that shelves");
        // For every book: read, mine, on the list Holiday.
        await cp.getByTestId("cart-all-status-READ").click();
        await cp.getByTestId("cart-all-list-41").click();
        equal(await cartItem("Der Vorleser").getByTestId("cart-item-settings").innerText(), "Read · I own it · Holiday", "how a book will be shelved");
        // One book is set apart, by keyboard: borrowed, being read, on the list Series alone.
        const apart = cartItem("Der Vorleser von Bernhard Schlink");
        await apart.getByTestId("cart-item-open").focus();
        await cp.keyboard.press("Enter");
        equal(await apart.getByTestId("cart-item-open").getAttribute("aria-expanded"), "true", "the book that was opened");
        equal(await apart.getByTestId("cart-one-status-READ").getAttribute("aria-checked"), "true", "an opened book starts from the settings for all");
        await apart.getByTestId("cart-one-status-READING").click();
        await apart.getByTestId("cart-one-own-BORROWED").click();
        await apart.getByTestId("cart-one-list-41").click();
        await apart.getByTestId("cart-one-list-42").click();
        equal(await apart.getByTestId("cart-item-own").innerText(), "Set apart", "the mark of a book with settings of its own");
        equal(await apart.getByTestId("cart-item-settings").innerText(), "Reading · Borrowed · Series", "how it will be shelved");
        // What is set for all afterwards reaches the others and leaves it as it is.
        await cp.getByTestId("cart-all-list-42").click();
        equal(await cartItem("Der Vorleser").getByTestId("cart-item-settings").innerText(), "Read · I own it · Holiday · Series", "a book that goes with the rest");
        equal(await apart.getByTestId("cart-item-settings").innerText(), "Reading · Borrowed · Series", "the book set apart");
        deepAudit(await audit(cp), "the book cart");
        await cp.waitForTimeout(300);
        await shot(cp, "cart", { fullPage: true });

        // A reload: the cart is still full, set as it was.
        await cp.reload();
        await cp.getByTestId("cart-page").waitFor();
        equal(await cp.getByTestId("cart-item").count(), 4, "books on the cart after a reload");
        equal(await apart.getByTestId("cart-item-settings").innerText(), "Reading · Borrowed · Series", "the book set apart, after a reload");
        equal(await apart.getByTestId("cart-item-own").count(), 1, "still set apart after a reload");
        equal(await cartItem("Der Vorleser").getByTestId("cart-item-settings").innerText(), "Read · I own it · Holiday · Series", "the settings for all, after a reload");
        equal(saves.length, 0, "saves before shelving");

        await cp.getByTestId("cart-shelve").click();
        await cp.getByTestId("greeting").waitFor();
        await cp.locator(".toast").filter({ hasText: "3 books shelved" }).waitFor();
        const shelved = await untilVault(cora, (v) => v.books.length === 4, "the three books on Cora's shelf");
        await waitSaved(cp);
        // Long enough for a second save to show, should there be one.
        await cp.waitForTimeout(1200);
        equal(saves.length, 1, "saves for shelving the whole cart");
        equal((await vaultOf(cora)).vault.books.length, 4, "books after that one save");
        const vorleser = bookOf(shelved, "Der Vorleser");
        const apartBook = bookOf(shelved, "Der Vorleser von Bernhard Schlink");
        const guide = bookOf(shelved, "Der Vorleser von Bernhard Schlink (Lektürehilfe)");
        for (const b of [vorleser, guide]) {
          equal(b.status, "READ", `${b.title}: status`);
          assert(!("ownership" in b), `${b.title} is owned, which is left out as the default`);
          equal(b.finishedOn, today, `${b.title}: finished today`);
        }
        equal(apartBook.status, "READING", "the book set apart: status");
        equal(apartBook.ownership, "BORROWED", "the book set apart: ownership");
        equal(apartBook.startedOn, today, "the book set apart: started today");
        const listsOf = (b) =>
          shelved.links
            .filter((l) => l.bookId === b.id)
            .map((l) => l.shelfId)
            .sort()
            .join(",");
        equal(listsOf(vorleser), "41,42", "the lists of Der Vorleser");
        equal(listsOf(guide), "41,42", "the lists of the guide");
        equal(listsOf(apartBook), "42", "the lists of the book set apart");
        equal(shelved.books.filter((b) => b.title === "Altes Buch ohne Code").length, 1, "the book that was here already is not here twice");
        equal(vorleser.isbn, "9783257229530", "what the catalogue knew came along");
        for (const b of [vorleser, apartBook, guide]) assert(b.id > 9e14 && Number.isSafeInteger(b.id) && /^https:\/\//.test(b.coverUrl), `${b.title} has a website id and its cover`);
        equal(new Set([vorleser.id, apartBook.id, guide.id]).size, 3, "every book its own id");
        // The cart is empty, and nothing counts it any more.
        equal(await cp.getByTestId("nav-cart-count").count(), 0, "the count in the navigation once the cart is shelved");
        // How the books were shelved is kept for the next pile, as on the phone.
        equal(JSON.stringify(await kept()), JSON.stringify({ forAll: { status: "READ", ownership: "OWNED", listIds: [41, 42] }, items: [] }), "what the browser keeps of a shelved cart");
        await cp.goto(`${WEB}/add/cart`);
        const empty = await cp.getByTestId("cart-empty").innerText();
        assert(empty.includes("The cart is empty. Search for books or type them in, put them on the cart, and shelve them all at once."), `the empty cart: ${empty}`);
        equal(await cp.getByTestId("cart-empty").getByRole("link").innerText(), "Search online", "the way on from an empty cart");
      },
      () => cp,
    );

    await test(
      "the book cart takes a book by ISBN and one typed in, counts them on the way to the add page, keeps them through a reload, and is emptied after a question",
      async () => {
        await cp.goto(`${WEB}/add`);
        await cp.getByTestId("search-field").fill("978-3-257-22953-0");
        await cp.getByTestId("search-submit").click();
        await cp.getByTestId("search-result").first().waitFor();
        // Der Vorleser is on Cora's shelf since the cart. The search says so, and the cart takes it all the same.
        await cp.getByTestId("already-owned").waitFor();
        await cp.getByTestId("cart-toggle").first().click();
        equal(await cp.getByTestId("cart-bar-count").innerText(), "1", "the flag after the ISBN");
        // Typed in by hand, with a list chosen where it is typed in. The search is emptied first, or its ISBN would be the new book's.
        await cp.getByTestId("search-field").fill("");
        await cp.getByTestId("manual-entry").click();
        await cp.getByTestId("book-form").waitFor();
        equal(await cp.getByTestId("cart-open").innerText(), "1 book on the cart", "the way to the cart on the page for typing a book in");
        await cp.getByTestId("field-title").fill("Ferientagebuch");
        await cp.getByTestId("field-authors").fill("Cora Example");
        await cp.getByTestId("field-pages").fill("120");
        await cp.getByTestId("pick-WISHLIST").click();
        equal(await cp.getByTestId("manual-cart").innerText(), "Put on the cart", "the button of the form");
        await cp.getByTestId("manual-cart").click();
        // Back at the search, for the next book, and told where this one went.
        await cp.getByTestId("add-page").waitFor();
        await cp.locator(".toast").filter({ hasText: "On the cart: Ferientagebuch" }).waitFor();
        equal(await cp.getByTestId("cart-bar-count").innerText(), "2", "the flag after typing a book in");
        equal(await cp.getByTestId("cart-said").textContent(), "2 books on the cart", "what a screen reader is told");
        equal((await vaultOf(cora)).vault.books.length, 4, "books on the shelf while two wait on the cart");

        // On every other page the tab of the shelf counts the cart, on a flag. A reload changes nothing.
        await cp.goto(`${WEB}/lists`);
        equal(await cp.getByTestId("nav-cart-count").innerText(), "2", "the flag on the tab of the shelf");
        assert((await cp.getByTestId("nav-shelf").textContent()).includes("2 books on the cart"), "the same in words");
        await cp.goto(`${WEB}/`);
        await cp.getByTestId("greeting").waitFor();
        equal(await cp.getByTestId("nav-cart-count").innerText(), "2", "the flag on the shelf");
        await cp.reload();
        await cp.getByTestId("greeting").waitFor();
        equal(await cp.getByTestId("nav-cart-count").innerText(), "2", "the flag after a reload");
        assert((await cp.getByTestId("add-book").textContent()).includes("2 books on the cart"), "the add button says it in words");
        await cp.getByTestId("add-book").click();
        await cp.getByTestId("cart-open").click();
        await cp.getByTestId("cart-page").waitFor();
        equal(await cp.getByTestId("cart-item").count(), 2, "books on the cart");
        // Its list is the one chosen in the form, the rest is as for all.
        equal(await cartItem("Ferientagebuch").getByTestId("cart-item-settings").innerText(), "Wishlist · Not mine · Holiday · Series", "the book typed in, with the list chosen for it");
        equal(await cartItem("Der Vorleser").getByTestId("cart-item-settings").innerText(), "Read · I own it · Holiday · Series", "the book by ISBN, as for all since the last pile");
        equal(await cartItem("Ferientagebuch").getByTestId("cart-item-own").count(), 1, "set apart by what was chosen in the form");
        equal(await cartItem("Der Vorleser").getByTestId("cart-already-here").count(), 1, "the book that is on the shelf already");
        equal(await cp.getByTestId("cart-shelve").innerText(), "Shelve 1 book", "the button while it is left out");
        // Wanted all the same.
        await cartItem("Der Vorleser").getByTestId("cart-anyway").check();
        equal(await cp.getByTestId("cart-shelve").innerText(), "Shelve all 2 books", "the button once it is wanted twice");
        equal(await cp.getByTestId("cart-left-out").count(), 0, "books left out");
        // A book set apart goes with the rest again.
        await cartItem("Ferientagebuch").getByTestId("cart-item-open").click();
        await cartItem("Ferientagebuch").getByTestId("cart-like-rest").click();
        equal(await cartItem("Ferientagebuch").getByTestId("cart-item-own").count(), 0, "the book that goes with the rest again");
        equal(await cartItem("Ferientagebuch").getByTestId("cart-item-settings").innerText(), "Read · I own it · Holiday · Series", "and how it will be shelved then");
        // Taken off one by one, and the rest after a question.
        await cartItem("Der Vorleser").getByTestId("cart-take-off").click();
        equal(await cp.getByTestId("cart-item").count(), 1, "books on the cart after taking one off");
        equal(await cp.getByTestId("cart-said").textContent(), "1 book on the cart", "what a screen reader is told");
        await cp.getByTestId("cart-clear").click();
        const question = cp.getByTestId("cart-clear-dialog");
        await question.waitFor();
        assert((await question.innerText()).includes("Take every book off the cart?"), "the question");
        await question.getByRole("button", { name: "Cancel" }).click();
        await question.waitFor({ state: "detached" });
        equal(await cp.getByTestId("cart-item").count(), 1, "books on the cart after saying no");
        await cp.getByTestId("cart-clear").click();
        await question.getByTestId("confirm").click();
        await cp.getByTestId("cart-empty").waitFor();
        equal(await cp.getByTestId("nav-cart-count").count(), 0, "the count in the navigation of an empty cart");
        equal((await kept()).items.length, 0, "books the browser keeps of an emptied cart");
        equal((await vaultOf(cora)).vault.books.length, 4, "books on the shelf after emptying the cart");

        // On a phone there is no card index on the page to add books, and the way to the cart says how many wait.
        const phone = await newContext({ viewport: PHONE });
        const pp = await phone.newPage();
        await signInOnPage(pp, cora);
        await pp.getByTestId("greeting").waitFor();
        await pp.goto(`${WEB}/add`);
        await pp.getByTestId("search-field").fill("vorleser");
        await pp.getByTestId("search-submit").click();
        await pp.getByTestId("results-heading").filter({ hasText: "Results" }).waitFor();
        for (const index of [1, 2, 4]) await pp.getByTestId("cart-toggle").nth(index).click();
        equal(await pp.getByTestId("cart-bar-count").innerText(), "3", "the flag on the way to the cart");
        equal(await pp.locator(".index-tab").first().isVisible(), false, "a card index on a page behind the shelf, on a phone");
        deepAudit(await audit(pp), "the search on a phone");
        await pp.waitForTimeout(300);
        await shot(pp, "cart-search-phone");
        await pp.getByTestId("cart-open").click();
        await pp.getByTestId("cart-page").waitFor();
        await pp.getByTestId("cart-item-open").first().click();
        deepAudit(await audit(pp), "the cart on a phone");
        await pp.waitForTimeout(300);
        await shot(pp, "cart-phone", { fullPage: true });
        // Signing out takes the cart along.
        await pp.goto(`${WEB}/settings`);
        await pp.getByTestId("sign-out").click();
        await pp.getByTestId("login-form").waitFor();
        equal(await pp.evaluate((id) => window.localStorage.getItem(`shelfmark.cart.${id}`), cora.session.id), null, "the cart after signing out");
        await phone.close();
        await coraContext.close();
      },
      () => cp,
    );
  }

  // ------------------------------------------------------------------------------
  console.log("\nBooks face out, and the festive season");
  {
    const shelfBook = (page, name) => page.locator(`.bookcase [aria-label="${name}"]`);
    const notice = (page, words) => page.locator(".toast").filter({ hasText: words });
    /** The books of the spine view in the order they stand, each with how it stands and whether it leans. */
    const standing = (page) =>
      page.evaluate(() =>
        Array.from(document.querySelectorAll('.bookcase [data-testid="spine"], .bookcase [data-testid="leaning"], .bookcase [data-testid="face-out"]')).map((element) => ({
          name: element.getAttribute("aria-label"),
          kind: element.getAttribute("data-testid"),
          before: element.previousElementSibling?.getAttribute("data-testid") ?? null,
          rotate: getComputedStyle(element).rotate,
          width: element.getBoundingClientRect().width,
          height: element.getBoundingClientRect().height,
        })),
      );

    // Wren turns books around.
    const wren = account("Wren");
    let wrenContext = null;
    let wp = null;

    await test(
      "a book turned to show its cover stands face out among the spines: from its page, from the shelf by mouse and by keyboard, and books being read by a setting",
      async () => {
        await signUpByApi(wren);
        const books = [
          ["Heidi", "Johanna Spyri", 250, "READ", { finishedOn: today - 30 }],
          ["Momo", "Michael Ende", 304, "READ", { finishedOn: today - 20 }],
          ["The Hobbit", "J. R. R. Tolkien", 310, "READ", { format: "HARDCOVER", finishedOn: today - 10 }],
          ["Emma", "Jane Austen", 474, "NONE", {}],
          ["Krabat", "Otfried Preussler", 320, "NONE", {}],
          ["Babel", "R. F. Kuang", 545, "NONE", {}],
          ["Dune", "Frank Herbert", 896, "READING", { currentPage: 120, startedOn: today - 9 }],
        ].map(([title, authors, pageCount, status, more], i) => ({ id: 300 + i, title, authors, pageCount, status, addedAt: 10 - i, updatedAt: 10 - i, ...more }));
        await rpc(wren.session.token, "shelfmark_vault_push", { p_payload: { exportedAt: 1, books, shelves: [], links: [], quotes: [], prefs: { viewMode: "SPINES", profileName: "Wren" } }, p_expected: 0 });
        wrenContext = await newContext();
        wp = await wrenContext.newPage();
        await signInOnPage(wp, wren);
        await wp.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        equal(await wp.locator('.bookcase [data-testid="face-out"]').count(), 0, "books face out at first");

        // On its page: a switch that says what it does.
        await openBook(wp, wren, "Momo");
        const turnSwitch = wp.getByTestId("face-out-switch");
        equal(await turnSwitch.isChecked(), false, "the switch of a book that shows its spine");
        assert((await wp.getByTestId("book-overview").innerText()).replace(/\s*\n\s*/g, " | ").includes("SHOW THE COVER | Read | In the spine view this book stands with its cover to the front. Every shelf has a say of its own."), "the box and its hint");
        equal(await wp.getByTestId("face-out-shelves").count(), 0, "switches for a book that is on no list: one is enough");
        await turnSwitch.check();
        await untilVault(wren, (v) => bookOf(v, "Momo").faceOut === true, "Momo face out on the server");
        await wp.goto(`${WEB}/`);
        await wp.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        equal(await shelfBook(wp, "Momo").getAttribute("data-testid"), "face-out", "Momo on the shelf");
        // As tall as its spine would be and as wide as a cover of that height, upright, with its cover.
        const momo = (await standing(wp)).find((b) => b.name === "Momo");
        assert(Math.abs(momo.height / momo.width - 1.5) < 0.03, `Momo stands as a cover: ${momo.width} x ${momo.height}`);
        equal(momo.rotate, "none", "Momo stands upright");
        equal(await shelfBook(wp, "Momo").locator(".cover").count(), 1, "the cover of Momo");
        // The others keep their spines, and nobody leans on a cover.
        for (const book of await standing(wp)) {
          if (book.name !== "Momo") assert(book.kind !== "face-out", `${book.name} shows its spine`);
          if (book.kind === "leaning") equal(book.before, "spine", `what ${book.name} leans on`);
          if (book.kind === "face-out") equal(book.rotate, "none", `${book.name} stands upright`);
        }

        // From the shelf, by mouse: the context menu turns a book, and says so, and on which shelf.
        await shelfBook(wp, "Emma").click({ button: "right" });
        await notice(wp, "Shows its cover in “Unread”").waitFor();
        equal(await shelfBook(wp, "Emma").getAttribute("data-testid"), "face-out", "Emma after a right click");
        await untilVault(wren, (v) => bookOf(v, "Emma").faceOut === true, "Emma face out on the server");
        await wp.waitForTimeout(900);
        await shelfBook(wp, "Emma").click({ button: "right" });
        await notice(wp, "Shows its spine in “Unread”").waitFor();
        assert(["spine", "leaning"].includes(await shelfBook(wp, "Emma").getAttribute("data-testid")), "Emma shows her spine again");
        await untilVault(wren, (v) => !("faceOut" in bookOf(v, "Emma")), "Emma's spine on the server, the default left out");
        equal(wp.url(), `${WEB}/`, "a right click does not open the book");

        // By keyboard: the context menu key, and Shift+F10. The focus stays on the book.
        const focused = () => wp.evaluate(() => document.activeElement?.getAttribute("aria-label"));
        await shelfBook(wp, "Krabat").focus();
        await wp.keyboard.press("ContextMenu");
        await until(async () => (await shelfBook(wp, "Krabat").getAttribute("data-testid")) === "face-out", "Krabat turned by the context menu key");
        await until(async () => (await focused()) === "Krabat", "the focus stays on Krabat");
        await wp.waitForTimeout(900);
        await wp.keyboard.press("Shift+F10");
        await until(async () => (await shelfBook(wp, "Krabat").getAttribute("data-testid")) !== "face-out", "Krabat turned back by Shift+F10");
        await until(async () => (await focused()) === "Krabat", "the focus stays on Krabat after turning back");
        equal(wp.url(), `${WEB}/`, "the keys do not open the book");
        await untilVault(wren, (v) => !("faceOut" in bookOf(v, "Krabat")), "Krabat's spine on the server");

        // The covers and the list do not change: the one shows every book face out, the other none.
        for (const [view, shelf] of [
          ["COVERS", "cover-shelf"],
          ["LIST", "book-list"],
        ]) {
          await onCard(wp, `view-${view}`);
          await wp.getByTestId(shelf).waitFor();
          equal(await wp.locator('[data-testid="face-out"]').count(), 0, `books face out in the ${view.toLowerCase()} view`);
        }
        await onCard(wp, "view-SPINES");
        await wp.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();

        // The books being read show their cover, by a switch at the shelf.
        await decorate(wp, "mood");
        const reading = wp.getByTestId("face-out-reading");
        equal(await reading.isChecked(), false, "the setting at first");
        assert((await wp.locator(".tick-line").filter({ has: reading }).innerText()).includes("Show what I am reading with its cover\nIn the spine view, books you are reading stand with their cover to the front."), "the setting and its hint");
        await reading.check();
        await untilVault(wren, (v) => v.prefs?.faceOutReading === true, "the setting on the server");
        await wp.goto(`${WEB}/`);
        await wp.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        equal(await shelfBook(wp, "Dune").getAttribute("data-testid"), "face-out", "Dune, being read");
        // Turned by the setting, the book cannot be turned back on its own: its page says why, the shelf leaves it.
        await shelfBook(wp, "Dune").click({ button: "right" });
        await wp.waitForTimeout(600);
        equal(await notice(wp, "in “Reading”").count(), 0, "a notice for a book the setting turns");
        equal(await shelfBook(wp, "Dune").getAttribute("data-testid"), "face-out", "Dune after a right click");
        await openBook(wp, wren, "Dune");
        equal(await wp.getByTestId("face-out-switch").isChecked(), true, "the switch of a book the setting turns");
        equal(await wp.getByTestId("face-out-switch").isDisabled(), true, "and it cannot be changed there");
        assert((await wp.getByTestId("book-overview").innerText()).includes("In the spine view, books you are reading stand with their cover to the front."), "the page says why");
        // Switched off again: at once, with the shelf in view.
        await wp.goto(`${WEB}/`);
        await decorate(wp, "mood");
        equal(await wp.getByTestId("face-out-reading").isChecked(), true, "the switch at the shelf");
        await wp.getByTestId("face-out-reading").uncheck();
        await until(async () => (await shelfBook(wp, "Dune").getAttribute("data-testid")) !== "face-out", "Dune shows its spine again");
        await untilVault(wren, (v) => !("faceOutReading" in (v.prefs ?? {})), "the setting off on the server, left out");
        await doneDecorating(wp);

        // Another device turns a book. The shelf shows it the next time it looks at the server.
        const { vault, revision } = await vaultOf(wren);
        await rpc(wren.session.token, "shelfmark_vault_push", { p_payload: { ...vault, books: vault.books.map((b) => (b.title === "Babel" ? { ...b, faceOut: true } : b)) }, p_expected: revision });
        await until(async () => {
          await lookNow(wp);
          return (await shelfBook(wp, "Babel").getAttribute("data-testid")) === "face-out";
        }, "Babel, turned on another device");
        deepAudit(await audit(wp), "the shelf with books face out");
        await wp.waitForTimeout(500);
        await shot(wp, "face-out");
      },
      () => wp,
    );

    await test(
      "on a touch screen a long press turns a book face out, and does not open it",
      async () => {
        const phone = await newContext({ viewport: PHONE, hasTouch: true, isMobile: true });
        const pp = await phone.newPage();
        await signInOnPage(pp, wren);
        await pp.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        const press = async (name, ms) => {
          const target = shelfBook(pp, name);
          await target.scrollIntoViewIfNeeded();
          const box = await target.boundingBox();
          const at = { pointerType: "touch", isPrimary: true, pointerId: 7, clientX: box.x + box.width / 2, clientY: box.y + box.height / 2 };
          await target.dispatchEvent("pointerdown", at);
          await pp.waitForTimeout(ms);
          await target.dispatchEvent("pointerup", at);
        };
        // A short tap turns nothing.
        await press("Heidi", 150);
        await pp.waitForTimeout(700);
        assert((await shelfBook(pp, "Heidi").getAttribute("data-testid")) !== "face-out", "Heidi after a tap");
        // A finger that rests turns it.
        await press("Heidi", 800);
        await notice(pp, "Shows its cover in “Read”").waitFor();
        equal(await shelfBook(pp, "Heidi").getAttribute("data-testid"), "face-out", "Heidi after a long press");
        await untilVault(wren, (v) => bookOf(v, "Heidi").faceOut === true, "Heidi face out on the server");
        deepAudit(await audit(pp), "the shelf with books face out on a phone");
        await pp.waitForTimeout(500);
        await shot(pp, "face-out-phone");
        await phone.close();
        // The other window of Wren follows.
        await until(async () => {
          await lookNow(wp);
          return (await shelfBook(wp, "Heidi").getAttribute("data-testid")) === "face-out";
        }, "Heidi face out in the other window");
        await wrenContext.close();
      },
      () => wp,
    );

    // Noel's shelf in the festive season. The day is set in the browser: the season is decided from it.
    const noel = account("Noel");
    let festiveContext = null;
    let np = null;
    const onDay = async (iso, path = "/") => {
      await festiveContext.clock.setFixedTime(new Date(`${iso}T09:00:00Z`));
      await np.goto(`${WEB}${path}`);
      if (path === "/") await np.getByTestId("greeting").waitFor();
    };
    const greetingOf = async (page) => (await page.locator('[data-testid="greeting"] h2').innerText()).trim();
    /** What there is of the season on the page: boards with lights, how the bulbs move, the snow, the fireworks and the confetti. */
    const season = (page) =>
      page.evaluate(() => {
        const bulbs = Array.from(document.querySelectorAll(".fairy-bulb"));
        const snow = document.querySelector(".snow");
        const endless = (e) => e.getAnimations().filter((a) => a.effect.getComputedTiming().iterations === Infinity);
        const groups = Array.from(document.querySelectorAll(".fairy-group"));
        const periods = groups.flatMap((group) => endless(group).map((a) => a.effect.getComputedTiming().duration / 1000));
        return {
          boards: document.querySelectorAll(".board").length,
          lit: document.querySelectorAll(".board > .fairy-lights").length,
          bulbs: bulbs.length,
          // The bulbs of a board breathe in two groups, each in a time of its own.
          twinkling: bulbs.filter((b) => endless(b.parentElement).length === 1).length,
          quickest: Math.min(...periods),
          inStep: groups.some((group, i) => i > 0 && group.parentElement === groups[i - 1].parentElement && endless(group)[0]?.effect.getComputedTiming().duration === endless(groups[i - 1])[0]?.effect.getComputedTiming().duration),
          snow: snow ? getComputedStyle(snow).display : null,
          falling: Array.from(document.querySelectorAll(".flake")).filter((f) => getComputedStyle(f).animationName.startsWith("snowfall")).length,
          walls: document.querySelectorAll(".shelf-wall").length,
          snows: document.querySelectorAll(".snow").length,
          dust: document.querySelectorAll(".dust").length,
          bursts: window.__bursts.filter((burst) => !burst.still).length,
          stillBursts: document.querySelectorAll(".room > .sparks").length,
          confetti: document.querySelectorAll(".face-floor > .confetti").length,
          pieces: document.querySelectorAll(".confetto").length,
          hidden: Array.from(document.querySelectorAll(".fairy-lights, .snow, .confetti, .sparks, .scene")).every((e) => e.getAttribute("aria-hidden") === "true" && getComputedStyle(e).pointerEvents === "none"),
          focusable: document.querySelectorAll(
            [".fairy-lights", ".snow", ".confetti"].flatMap((layer) => [`${layer} a`, `${layer} button`, `${layer} [tabindex]`, `${layer} svg:not([focusable="false"])`]).join(", "),
          ).length,
          // No bulb on a book: every bulb lies below every book of its shelf.
          onBooks: bulbs.filter((bulb) => {
            const r = bulb.getBoundingClientRect();
            return Array.from(document.querySelectorAll(".spine, .face-out, .cover-link")).some((book) => {
              const s = book.getBoundingClientRect();
              return r.left < s.right && r.right > s.left && r.top < s.bottom && r.bottom > s.top;
            });
          }).length,
        };
      });

    await test(
      "in the festive season the boards have fairy lights that twinkle slowly and out of step, snow falls over the wall and behind the shelves, and some days have a greeting of their own",
      async () => {
        await signUpByApi(noel);
        const books = ["Heidi", "Momo", "Krabat", "Emma", "Dune", "Babel", "The Hobbit", "Der Vorleser"].map((title, i) => ({ id: 400 + i, title, authors: "Somebody", pageCount: 200 + i * 40, status: i < 3 ? "READ" : i === 4 ? "READING" : "NONE", addedAt: 10 - i, updatedAt: 10 - i }));
        books[1].faceOut = true;
        await rpc(noel.session.token, "shelfmark_vault_push", {
          p_payload: { exportedAt: 1, books, shelves: [{ id: 51, name: "Winter", position: 0, createdAt: 1 }], links: [{ bookId: 401, shelfId: 51 }], quotes: [], prefs: { viewMode: "SPINES", profileName: "Noel" } },
          p_expected: 0,
        });
        festiveContext = await newContext();
        await festiveContext.clock.setFixedTime(new Date("2025-12-24T09:00:00Z"));
        np = await festiveContext.newPage();
        await signInOnPage(np, noel);
        await np.getByTestId("greeting").waitFor();
        await np.waitForTimeout(400);
        equal(await greetingOf(np), "Merry Christmas, Noel", "the greeting on 24 December");
        let now = await season(np);
        assert(now.boards > 0 && now.lit === now.boards, `every board has its lights: ${now.lit} of ${now.boards}`);
        assert(now.bulbs >= now.boards * 5, `bulbs on the boards: ${now.bulbs}`);
        equal(now.twinkling, now.bulbs, "bulbs that twinkle");
        assert(now.quickest >= 2.6, `no bulb changes more than twice a second: the quickest twinkle takes ${now.quickest} s`);
        // They light the shelf: the edge of every board, and what stands under it.
        await until(() => np.evaluate(() => document.querySelectorAll(".board > .light").length > 0), "the light of the bulbs on a board");
        equal(now.inStep, false, "two bulbs side by side in step");
        equal(now.snow, "block", "the snow");
        // The snow falls over all of the wall behind the page: 36 flakes on a wide screen.
        equal(now.walls, 1, "the wall");
        equal(now.snows, 1, "the snow");
        assert(now.falling >= 30, `flakes falling: ${now.falling}`);
        equal(now.dust, 0, "dust in the season");
        equal(now.hidden, true, "lights and snow are hidden from screen readers and from the pointer");
        equal(now.focusable, 0, "something in the decoration that takes the focus");
        equal(now.onBooks, 0, "bulbs on a book");
        // The snow falls in front of the wall and behind the shelves: it is as large as the wall, comes
        // after it and before the page's content, and nothing lifts it above anything.
        const behind = await np.evaluate(() => {
          const wall = document.querySelector(".shelf-wall");
          const snow = document.querySelector(".snow-wall");
          const shelves = document.querySelector(".bookcase");
          const a = wall.getBoundingClientRect();
          const b = snow.getBoundingClientRect();
          return {
            same: Math.abs(a.left - b.left) < 1 && Math.abs(a.top - b.top) < 1 && Math.abs(a.width - b.width) < 1 && Math.abs(a.height - b.height) < 1,
            order: !!(wall.compareDocumentPosition(snow) & Node.DOCUMENT_POSITION_FOLLOWING) && !!(snow.compareDocumentPosition(shelves) & Node.DOCUMENT_POSITION_FOLLOWING),
            lifted: [wall, snow].some((e) => getComputedStyle(e).zIndex !== "auto"),
          };
        });
        equal(JSON.stringify(behind), JSON.stringify({ same: true, order: true, lifted: false }), "the snow in front of the wall and behind the shelves");
        // In the covers view the boards have their lights too.
        await onCard(np, "view-COVERS");
        await np.getByTestId("cover-shelf").waitFor();
        // The boards of the covers view can come a frame after the shelf itself.
        await np.waitForFunction(() => document.querySelectorAll(".board").length > 0, null, { timeout: 5000 }).catch(() => {});
        now = await season(np);
        assert(now.boards > 0 && now.lit === now.boards && now.onBooks === 0, `lights in the covers view: ${JSON.stringify(now)}`);
        // The covers view has the same wall, and the same snow over it.
        equal(now.walls, 1, "the wall of the covers view");
        equal(await np.locator(".snow.snow-wall").count(), 1, "the snow on the wall of the covers view");
        await onCard(np, "view-SPINES");
        await np.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        deepAudit(await audit(np), "the festive shelf");
        await np.waitForTimeout(1200);
        await shot(np, "festive-light");
        // The switch is at the shelf during the season.
        await decorate(np, "mood");
        const festiveSwitch = np.getByTestId("festive");
        equal(await festiveSwitch.isChecked(), true, "the festive switch");
        assert((await np.locator(".tick-line").filter({ has: festiveSwitch }).innerText()).startsWith("Festive decoration\nFairy lights on the shelves from the first Sunday of Advent until Christmas, then a little snow"), "the switch and its hint");

        // The days with a greeting of their own, and the days around the season.
        await onDay("2025-12-26");
        equal(await greetingOf(np), "Merry Christmas, Noel", "the greeting on 26 December");
        now = await season(np);
        assert(now.boards > 0 && now.lit === now.boards && now.bulbs > 0, `26 December, the last day of the lights: ${JSON.stringify(now)}`);
        // From 27 December the Christmas things are gone and the snow stays, until 30 December and again from 2 to 6 January.
        for (const winter of ["2025-12-27", "2025-12-30", "2026-01-02", "2026-01-06"]) {
          await onDay(winter);
          assert(!/Christmas|Happy/.test(await greetingOf(np)), `${winter}: the greeting of every day`);
          now = await season(np);
          equal(now.bulbs + now.lit, 0, `lights on ${winter}`);
          equal(now.snow, "block", `snow on ${winter}`);
          assert(now.falling >= 30, `flakes falling on ${winter}: ${now.falling}`);
          equal(now.bursts + now.stillBursts + now.confetti, 0, `fireworks and confetti on ${winter}`);
          equal(now.dust, 0, `dust on ${winter}`);
        }
        await onDay("2025-12-28");
        await np.waitForTimeout(1200);
        await shot(np, "winter-light");
        await onDay("2025-12-31");
        equal(await greetingOf(np), "Happy New Year's Eve, Noel", "the greeting on 31 December");
        await onDay("2026-01-01");
        equal(await greetingOf(np), "Happy New Year, Noel", "the greeting on 1 January");
        await onDay("2026-01-07");
        now = await season(np);
        equal(now.bulbs + now.lit, 0, "lights on 7 January");
        equal(now.snow, null, "snow on 7 January");
        equal(now.bursts + now.stillBursts + now.confetti, 0, "fireworks and confetti on 7 January");
        equal(now.dust, 1, "the dust is back on 7 January");
        await decorate(np, "mood");
        await np.getByTestId("motion").waitFor();
        equal(await np.getByTestId("festive").count(), 0, "the festive switch after the season");
        await onDay("2025-11-29");
        equal((await season(np)).bulbs, 0, "lights on the day before the first Sunday of Advent");
        await onDay("2025-11-30");
        assert((await season(np)).bulbs > 0, "lights on the first Sunday of Advent");
        await onDay("2026-11-28");
        equal((await season(np)).bulbs, 0, "lights before Advent of the next year");
        await onDay("2026-11-29");
        assert((await season(np)).bulbs > 0, "lights on the first Sunday of Advent of the next year");
      },
      () => np,
    );

    /** The light of the bursts in the air, as the browser plays it: how long each lasts, how often, and how old it is, in seconds. */
    const inTheAir = (page) =>
      page.evaluate(() => ({
        bursts: window.__bursts.map(({ shell, x, y, at, still }) => ({ shell, x, y, at, still })),
        lights: document
          .getAnimations()
          .filter((a) => a.playState === "running" && /light|glow/.test(a.effect.target.className) && a.effect.getComputedTiming().iterations === 1 && a.effect.getComputedTiming().duration > 1500)
          .map((a) => {
            const { duration } = a.effect.getComputedTiming();
            const frames = a.effect.getKeyframes().map((frame) => ({ at: (frame.computedOffset * duration) / 1000, opacity: Number(frame.opacity) }));
            const peak = frames.findIndex((frame) => frame.opacity === Math.max(...frames.map((f) => f.opacity)));
            return { burn: duration / 1000, once: frames.slice(1).every((frame, i) => (i < peak ? frame.opacity >= frames[i].opacity : frame.opacity <= frames[i].opacity)), ends: frames[frames.length - 1].opacity };
          }),
      }));

    await test(
      "on New Year's Eve and New Year's Day the festive shelf has fireworks between the wall and the books that light the shelf, and confetti on every board, and no fairy lights",
      async () => {
        await onDay("2025-12-31");
        let now = await season(np);
        equal(now.bulbs + now.lit, 0, "lights on 31 December");
        equal(now.snow, "block", "snow on 31 December");
        // Confetti on every board, about twenty pieces on 360 pixels of it.
        assert(now.boards > 0 && now.confetti === now.boards, `confetti on every board: ${now.confetti} of ${now.boards}`);
        const lengths = await np.evaluate(() => Array.from(document.querySelectorAll(".face-floor > .confetti")).map((c) => [Number(c.getAttribute("width")), c.querySelectorAll(".confetto").length]));
        for (const [length, pieces] of lengths) equal(pieces, Math.max(6, Math.round((20 * length) / 360)), `pieces of confetti on a board of ${length} pixels`);
        equal(now.hidden, true, "fireworks and confetti are hidden from screen readers and from the pointer");
        equal(now.focusable, 0, "something in the decoration that takes the focus");
        // The confetti lies on the floor of its compartment, which comes before what stands on it.
        equal(await np.evaluate(() => Array.from(document.querySelectorAll(".confetti")).every((c) => !!(c.compareDocumentPosition(c.closest(".room").querySelector(".stand")) & Node.DOCUMENT_POSITION_FOLLOWING))), true, "the books stand in front of the confetti");
        // One burst after the other, never two within 1.2 seconds and never more than three at once, each at
        // a place of its own. Each lights the shelf around it: up once, then only ever weaker until it is out.
        const burns = { willow: 3.4, peony: 1.7, crown: 2.3 };
        let lit = 0;
        let air = { bursts: [], lights: [] };
        for (let i = 0; i < 90 && (air.bursts.length < 5 || i < 60); i++) {
          air = await inTheAir(np);
          lit = Math.max(lit, air.lights.length);
          for (const light of air.lights) assert(Object.values(burns).includes(light.burn) && light.once && light.ends === 0, `the light of a burst: ${JSON.stringify(light)}`);
          await np.waitForTimeout(150);
        }
        assert(air.bursts.length >= 4, `bursts in nine seconds: ${air.bursts.length}`);
        assert(lit >= 3, `faces, books and ornaments lit by a burst: ${lit}`);
        air.bursts.forEach((burst, i) => {
          equal(burst.still, false, "a burst that stands still on a lively shelf");
          if (i > 0) assert(burst.at - air.bursts[i - 1].at >= 1.19, `two bursts within ${(burst.at - air.bursts[i - 1].at).toFixed(2)} seconds`);
          const atOnce = air.bursts.slice(0, i + 1).filter((other) => other.at + burns[other.shell] > burst.at).length;
          assert(atOnce <= 3, `bursts at once: ${atOnce}`);
        });
        assert(new Set(air.bursts.map((b) => `${Math.round(b.x)},${Math.round(b.y)}`)).size >= 2, "the bursts come at changing places");
        deepAudit(await audit(np), "the shelf on New Year's Eve");
        // A picture of a moment with a burst at its best.
        await until(async () => (await np.evaluate(() => Math.min(...window.__bursts.map((b) => Math.abs(performance.now() / 1000 - b.at - 0.55))))) < 0.25, "a burst in full bloom");
        await np.screenshot({ path: `${SHOTS}new-year-light.png` });
        // The covers view has the same fireworks, and confetti on its boards.
        await onCard(np, "view-COVERS");
        await np.getByTestId("cover-shelf").waitFor();
        await np.waitForFunction(() => document.querySelectorAll(".board").length > 0, null, { timeout: 5000 }).catch(() => {});
        await np.waitForTimeout(300);
        now = await season(np);
        assert(now.boards > 0 && now.confetti === now.boards && now.lit === 0, `the covers view on 31 December: ${JSON.stringify(now)}`);
        const sofar = now.bursts;
        await until(async () => (await season(np)).bursts > sofar, "bursts in the covers view");
        // The list has no wall, and so no fireworks and no boards to lie on.
        await onCard(np, "view-LIST");
        await np.getByTestId("book-list").waitFor();
        await np.waitForTimeout(400);
        const before = (await season(np)).bursts;
        await np.waitForTimeout(3000);
        now = await season(np);
        equal(now.bursts - before + now.stillBursts + now.confetti, 0, "fireworks and confetti in the list");
        await onCard(np, "view-SPINES");
        await np.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        await waitSaved(np);
        // Other pages have no wall and no fireworks.
        await onDay("2025-12-31", "/settings");
        await np.getByTestId("theme-card").waitFor();
        await np.waitForTimeout(1500);
        equal((await season(np)).bursts + (await np.locator(".sparks, .confetti, .scene").count()), 0, "fireworks on the settings page");
        // New Year's Day is the same.
        await onDay("2026-01-01");
        await until(async () => (await season(np)).bursts > 0, "fireworks on 1 January");
        now = await season(np);
        assert(now.confetti === now.boards && now.boards > 0 && now.lit === 0 && now.snow === "block", `1 January: ${JSON.stringify(now)}`);
      },
      () => np,
    );

    await test(
      "the festive decoration can be switched off, keeps still without movement, and the front page has its lights in the season only",
      async () => {
        // Switched off: no lights, no snow, the greeting of every day. The account remembers it.
        await onDay("2025-12-24");
        await decorate(np, "mood");
        await np.getByTestId("festive").uncheck();
        await untilVault(noel, (v) => v.prefs?.festive === false, "the switch off on the server");
        await onDay("2025-12-24");
        let now = await season(np);
        equal(now.bulbs + now.lit, 0, "lights with the switch off");
        equal(now.snow, null, "snow with the switch off");
        assert(!/Christmas/.test(await greetingOf(np)), "the greeting with the switch off");
        await onDay("2025-12-31");
        now = await season(np);
        equal(now.bulbs + now.lit + now.bursts + now.stillBursts + now.confetti, 0, "lights, fireworks and confetti on 31 December with the switch off");
        equal(now.snow, null, "snow on 31 December with the switch off");
        assert(!/Happy/.test(await greetingOf(np)), "the greeting on 31 December with the switch off");
        await onDay("2025-12-24");
        await decorate(np, "mood");
        await np.getByTestId("festive").check();
        await untilVault(noel, (v) => !("festive" in (v.prefs ?? {})), "the switch on again, the default left out");
        // The lively shelf switched off: the lights glow without twinkling, and no snow falls.
        await np.getByTestId("motion").uncheck();
        await waitSaved(np);
        await onDay("2025-12-24");
        now = await season(np);
        assert(now.bulbs > 0 && now.twinkling === 0, `lights on a still shelf: ${JSON.stringify(now)}`);
        equal(now.snow, "none", "snow on a still shelf");
        equal(now.falling, 0, "flakes falling on a still shelf");
        // On New Year's Eve the bursts of a still shelf stand still, each at its best, and light the shelf like
        // lamps; the confetti lies on the boards.
        await onDay("2025-12-31");
        await until(async () => (await season(np)).stillBursts >= 2, "bursts that stand still");
        await until(() => np.evaluate(() => document.querySelectorAll(".face-wall .light").length > 0), "their light on the wall");
        now = await season(np);
        equal(now.bursts, 0, "moving bursts on a still shelf");
        equal((await inTheAir(np)).lights.length, 0, "light that comes and goes on a still shelf");
        assert(now.boards > 0 && now.confetti === now.boards, `confetti on a still shelf: ${JSON.stringify(now)}`);
        await onDay("2025-12-24");
        await decorate(np, "mood");
        await np.getByTestId("motion").check();
        await waitSaved(np);
        await festiveContext.close();

        // Less movement asked for by the system, in a dark theme.
        const still = await newContext({ colorScheme: "dark", reducedMotion: "reduce" });
        await still.clock.setFixedTime(new Date("2025-12-25T09:00:00Z"));
        const sp = await still.newPage();
        await signInOnPage(sp, noel);
        await sp.getByTestId("greeting").waitFor();
        equal(await greetingOf(sp), "Merry Christmas, Noel", "the greeting on 25 December");
        now = await season(sp);
        assert(now.bulbs > 0 && now.twinkling === 0, `lights with less movement: ${JSON.stringify(now)}`);
        equal(now.snow, "none", "snow with less movement");
        await sp.waitForTimeout(500);
        await shot(sp, "festive-dark");
        // On New Year's Eve with less movement asked for: still bursts, and nothing of them moves.
        await still.clock.setFixedTime(new Date("2025-12-31T09:00:00Z"));
        await sp.reload();
        await sp.getByTestId("greeting").waitFor();
        await until(async () => (await season(sp)).stillBursts >= 2, "still bursts with less movement");
        await until(() => sp.evaluate(() => document.querySelectorAll(".face-wall .light").length > 0), "the light of the still bursts");
        now = await season(sp);
        assert(now.bursts === 0 && now.confetti === now.boards && now.boards > 0 && now.lit === 0, `New Year's Eve with less movement: ${JSON.stringify(now)}`);
        equal(await sp.evaluate(() => document.getAnimations().filter((a) => a.playState === "running" && a.effect.getComputedTiming().iterations === Infinity).length), 0, "things that move with less movement");
        // Drawn, not only there: every canvas has something on it.
        const drawn = await sp.evaluate(() => Array.from(document.querySelectorAll(".sparks")).map((canvas) => canvas.getContext("2d").getImageData(0, 0, canvas.width, canvas.height).data.some((v) => v > 40)));
        assert(drawn.length > 0 && drawn.some(Boolean), `the still bursts are drawn: ${JSON.stringify(drawn)}`);
        await shot(sp, "new-year-dark");
        await still.close();

        // The front page: the server draws no lights, the browser adds them in the season.
        const html = await (await fetch(`${WEB}/`)).text();
        assert(!html.includes("fairy-lights"), "lights in the page the server drew");
        const visit = await newContext();
        await visit.clock.setFixedTime(new Date("2025-12-24T09:00:00Z"));
        const vp = await visit.newPage();
        await vp.goto(`${WEB}/`);
        await vp.getByTestId("hero-shelf").waitFor();
        await vp.locator('[data-testid="hero-shelf"] .fairy-lights').first().waitFor();
        now = await season(vp);
        assert(now.lit >= 1 && now.lit === now.boards, `lights on the boards of the front page: ${now.lit} of ${now.boards}`);
        // Once the books have settled, in the paper frames as well.
        await until(async () => (await season(vp)).onBooks === 0, "no bulb on a book of the front page");
        // Nothing on the front page moves without end: there the lights glow.
        equal(now.twinkling, 0, "bulbs that twinkle on the front page");
        deepAudit(await audit(vp), "the front page in the season");
        await vp.evaluate(() => document.querySelector('[data-testid="hero-shelf"] .board').scrollIntoView({ block: "center" }));
        await vp.waitForTimeout(1500);
        await shot(vp, "festive-front");
        // From 27 December the front page has nothing of it, until New Year's Eve.
        await visit.clock.setFixedTime(new Date("2025-12-28T09:00:00Z"));
        await vp.reload();
        await vp.getByTestId("hero-shelf").waitFor();
        await vp.waitForTimeout(600);
        equal(await vp.locator(".fairy-lights, .sparks, .confetti").count(), 0, "lights, fireworks and confetti on the front page on 28 December");
        // On New Year's Eve bursts stand still in its shelf and in each paper frame, and confetti lies on the
        // boards. Nothing of it moves.
        assert(!html.includes("sparks") && !html.includes("confetti"), "fireworks in the page the server drew");
        await visit.clock.setFixedTime(new Date("2025-12-31T09:00:00Z"));
        await vp.reload();
        await vp.getByTestId("hero-shelf").waitFor();
        await vp.locator('[data-testid="hero-shelf"] .sparks').first().waitFor({ state: "attached" });
        await vp.waitForTimeout(600);
        now = await season(vp);
        equal(now.bulbs + now.lit, 0, "lights on the front page on 31 December");
        equal(now.bursts, 0, "moving bursts on the front page");
        await vp.locator(".twin").scrollIntoViewIfNeeded();
        for (const device of ["browser", "phone"]) await until(async () => (await vp.locator(`[data-testid="twin-${device}"] .sparks`).count()) > 0, `still bursts in the ${device} frame`);
        now = await season(vp);
        assert(now.boards > 0 && now.confetti === now.boards, `confetti on every board of the front page: ${now.confetti} of ${now.boards}`);
        equal(now.hidden, true, "fireworks and confetti of the front page are hidden from screen readers and from the pointer");
        equal(now.focusable, 0, "something in the front page's decoration that takes the focus");
        // Three on the shelf of the hero, side by side in the gaps between its books.
        const hero = await vp.evaluate(() => window.__bursts.filter((b) => b.still).slice(0, 3).map((b) => b.shell));
        equal(hero.join(" "), "willow peony crown", "the still bursts of the front page");
        const looping = await vp.evaluate(() => document.getAnimations().filter((a) => a.effect.getComputedTiming().iterations === Infinity).length);
        equal(looping, 0, "things on the front page that move without end on New Year's Eve");
        deepAudit(await audit(vp), "the front page on New Year's Eve");
        await vp.evaluate(() => document.querySelector('[data-testid="hero-shelf"] .board').scrollIntoView({ block: "center" }));
        await vp.waitForTimeout(1500);
        await shot(vp, "new-year-front");
        await visit.clock.setFixedTime(new Date("2026-01-07T09:00:00Z"));
        await vp.reload();
        await vp.getByTestId("hero-shelf").waitFor();
        await vp.waitForTimeout(600);
        equal(await vp.locator(".fairy-lights, .sparks, .confetti").count(), 0, "lights, fireworks and confetti on the front page on 7 January");
        await visit.close();
      },
      () => np,
    );
  }

  // ------------------------------------------------------------------------------
  console.log("\nThe card index");
  {
    let cp0 = null;
    const nele = account("Nele");
    const books = ["Dune", "Heidi", "Momo", "Krabat", "Emma"].map((title, i) => ({ id: 601 + i, title, authors: "Somebody", pageCount: 300, status: i < 2 ? "READ" : "NONE", addedAt: i + 1, updatedAt: i + 1 }));
    /** Where the card and its tab are, whether it is up, and what the browser's history and focus have to do with it. */
    const index = (page) =>
      page.evaluate(() => {
        const [index, card, tab] = [".index", ".index-card", ".index-tab[data-on]"].map((selector) => document.querySelector(selector));
        const [box, on] = [card.getBoundingClientRect(), tab.getBoundingClientRect()];
        return { up: index.hasAttribute("data-up"), there: getComputedStyle(card).visibility === "visible", over: Math.round(on.bottom - box.top), left: Math.round(box.left), wide: Math.round(box.width), expanded: tab.getAttribute("aria-expanded"), steps: history.length, focus: document.activeElement.dataset.testid ?? document.activeElement.tagName };
      });
    const isDown = (page, what) => until(async () => { const { up, there } = await index(page); return !up && !there; }, what);
    /** Takes hold of something and pulls it [by] pixels, up or down. */
    const pull = async (page, locator, by, ms = 120) => {
      const box = await locator.boundingBox();
      const [x, y] = [box.x + box.width / 2, box.y + 20];
      await page.mouse.move(x, y);
      await page.mouse.down();
      for (let i = 1; i <= 8; i++) {
        await page.mouse.move(x, y + (by * i) / 8);
        await page.waitForTimeout(ms / 8);
      }
      await page.mouse.up();
    };

    await test(
      "the card of the open page comes up with a tap, a pull or a key and goes back in as many ways, holds what the bars held, and is a step in the history of its own",
      async () => {
        await signUpByApi(nele);
        await rpc(nele.session.token, "shelfmark_vault_push", { p_payload: { exportedAt: 1, books, shelves: [{ id: 61, name: "Summer", position: 0, createdAt: 1 }], links: [{ bookId: 603, shelfId: 61 }], quotes: [], prefs: { profileName: "Nele", viewMode: "SPINES", festive: false } }, p_expected: 0 });
        const small = await newContext({ viewport: PHONE });
        const phone = await small.newPage();
        cp0 = phone;
        await signInOnPage(phone, nele);
        await phone.getByTestId("greeting").waitFor();
        const tab = phone.getByTestId("nav-shelf");
        const before = await index(phone);
        assert(!before.up && !before.there && before.expanded === "false", `the card at first: ${JSON.stringify(before)}`);
        equal(await phone.getByTestId("library-search").count(), 0, "what is on a card that is down is not on the page");

        // A tap: the tab rises with the card, 4 over its edge, and the card has 6 free at both sides.
        await tab.click();
        await phone.waitForTimeout(400);
        let now = await index(phone);
        equal(JSON.stringify([now.up, now.there, now.over, now.left, now.wide, now.expanded]), JSON.stringify([true, true, 4, 6, PHONE.width - 12, "true"]), "the card that is up");
        equal(now.steps, before.steps + 1, "one more step in the history");
        for (const id of ["library-search", "filter-all", "filter-READ", "filter-list_61", "view-SPINES", "sort-ADDED", "menuSelect", "menu-decorate"]) equal(await phone.getByTestId(id).count(), 1, `${id} on the card`);
        equal((await phone.getByTestId("filter-READ").innerText()).replace(/\s+/g, " "), "Read 2", "a filter with its number");
        equal(await phone.getByRole("radiogroup", { name: "Show" }).getByRole("radio", { checked: true }).innerText().then((words) => words.replace(/\s+/g, " ")), "All 5", "the one that is on, circled");
        deepAudit(await audit(phone), "the card of the shelf on a phone");
        await shot(phone, "index-card-phone");
        // Back pushes it back and leads nowhere else, and so do the tab, a tap beside it and a pull at the tab.
        await phone.goBack();
        await isDown(phone, "Back pushes the card back");
        equal(phone.url(), `${WEB}/`, "the page after Back");
        await tab.click();
        await cardDown(phone);
        await cardUp(phone);
        await phone.mouse.click(180, 40);
        await isDown(phone, "a tap beside it");
        await pull(phone, tab, -260);
        await until(async () => (await index(phone)).up, "pulled up by its tab");
        await phone.waitForTimeout(300);
        // Let go of, it glides the rest of the way.
        await phone.evaluate(() => window.addEventListener("pointerup", () => requestAnimationFrame(() => (window.__glides = document.querySelector(".index-card").getAnimations().length > 0)), { once: true }));
        await pull(phone, tab, 300);
        await phone.waitForFunction(() => window.__glides !== undefined);
        equal(await phone.evaluate(() => window.__glides), true, "the card glides on where a hand lets go of it");
        await isDown(phone, "pushed down by its tab");
        await pull(phone, tab, -24, 500);
        await isDown(phone, "a little and slowly is not enough");

        // The browser takes the step of a card back in its own time. One that is pulled up again before that stays up all the same.
        const slowBack = () =>
          phone.evaluate(() => {
            const back = window.history.back.bind(window.history);
            window.history.back = () => {
              window.history.back = back;
              window.setTimeout(back, 500);
            };
          });
        await slowBack();
        for (let i = 0; i < 3; i++) await tab.click();
        await phone.waitForTimeout(900);
        now = await index(phone);
        assert(now.up && now.there, `the card after three quick taps: ${JSON.stringify(now)}`);
        await phone.goBack();
        await isDown(phone, "Back pushes it back after that as well");
        equal(phone.url(), `${WEB}/`, "and leads nowhere else");

        // Whoever says what the shelf is to show wants to see it: the card goes back by itself, and what was asked for begins
        // at its top, where the note says what it is.
        await phone.evaluate(() => window.scrollTo(0, 400));
        await cardUp(phone);
        await phone.getByTestId("filter-READ").click();
        await isDown(phone, "a filter pushes the card back");
        await phone.waitForURL(`${WEB}/?status=READ`);
        equal(await phone.evaluate(() => window.scrollY), 0, "where the page is then");
        assert((await phone.getByTestId("shelf-found").innerText()).startsWith("Read"), "the note says which list it is");
        for (const [choice, comes] of [["view-LIST", "book-list"], ["sort-TITLE", "book-list"], ["view-SPINES", "spine-shelf"], ["sort-ADDED", "spine-shelf"]]) {
          await cardUp(phone);
          await phone.getByTestId(choice).click();
          await isDown(phone, `${choice} pushes the card back`);
          await phone.getByTestId(comes).waitFor();
        }
        await cardUp(phone);
        await phone.getByTestId("library-search").fill("dune");
        assert((await index(phone)).up, "the card stays up while one types");
        await phone.keyboard.press("Enter");
        await isDown(phone, "Enter pushes the card back");
        equal(await phone.getByTestId("book-count").innerText(), "1 book", "what was found");
        await search(phone, "");
        await onCard(phone, "filter-list_61");
        await phone.waitForURL(`${WEB}/?list=61`);
        assert((await phone.getByTestId("shelf-found").innerText()).startsWith("Summer"), "the note says which list it is");
        // Of two quick choices the second one counts, however slow the browser is.
        await cardUp(phone);
        await phone.waitForTimeout(300);
        await slowBack();
        await phone.evaluate(async () => {
          for (const choice of ["filter-NONE", "filter-list_61"]) {
            document.querySelector(`[data-testid="${choice}"]`).click();
            await new Promise((done) => setTimeout(done, 40));
          }
        });
        await phone.waitForTimeout(900);
        equal(phone.url(), `${WEB}/?list=61`, "the list that was chosen last");
        await phone.goBack();
        await phone.waitForURL(`${WEB}/?status=NONE`);
        await phone.goBack();
        await phone.waitForURL(`${WEB}/?list=61`);
        // Each list is a step in the history, the card is none any more.
        await phone.goBack();
        await phone.waitForURL(`${WEB}/?status=READ`);
        await phone.goBack();
        await phone.waitForURL(`${WEB}/`);
        await phone.getByTestId("greeting").waitFor();

        // A page behind the shelf has a ribbon and no index on a phone. One Back leads from it to the shelf, not to a card.
        await cardUp(phone);
        await phone.getByTestId("card-settings").click();
        await phone.getByTestId("settings-page").waitFor();
        equal(await phone.locator(".index-tab").first().isVisible(), false, "the card index behind another page, on a phone");
        // The ribbon winds itself up when words pass below it: 48 of its 76 are left to press, and at the top it falls down again.
        const ribbon = () => phone.getByTestId("back").evaluate((element) => element.getBoundingClientRect().height);
        equal(await ribbon(), 76, "how far the ribbon hangs down");
        await phone.evaluate(() => window.scrollTo(0, 120));
        await until(async () => (await ribbon()) === 48, "the ribbon winds itself up");
        await phone.waitForTimeout(250);
        await shot(phone, "ribbon-wound-up");
        await phone.evaluate(() => window.scrollTo(0, 0));
        await until(async () => (await ribbon()) === 76, "it falls down again");
        await phone.goBack();
        await phone.getByTestId("greeting").waitFor();
        assert(!(await index(phone)).there, "the card once one is back");
        await phone.goto(`${WEB}/add`);
        await phone.getByTestId("add-page").waitFor();
        await phone.getByTestId("back").click();
        await phone.getByTestId("greeting").waitFor();
        await small.close();

        // In a wide window: the key "/" pulls it up with the cursor in the search line, all five names are seen, on every page.
        const broad = await newContext();
        const wide = await broad.newPage();
        cp0 = wide;
        await signInOnPage(wide, nele);
        await wide.getByTestId("greeting").waitFor();
        await wide.keyboard.press("/");
        await until(async () => (await index(wide)).focus === "library-search", "the cursor is in the search line");
        await wide.waitForTimeout(300);
        now = await index(wide);
        equal(`${now.up} ${now.wide} ${now.over}`, "true 460 4", "the card in a wide window");
        await wide.keyboard.type("mo/");
        equal(await wide.getByTestId("library-search").inputValue(), "mo/", "a / that is typed is a letter");
        await wide.keyboard.press("Backspace");
        // Enter has seen enough of the card: what was found is on the shelf.
        await wide.keyboard.press("Enter");
        await isDown(wide, "Enter puts it back");
        equal(await wide.getByTestId("book-count").innerText(), "1 book", "what was found");
        equal((await index(wide)).focus, "nav-shelf", "the keyboard goes on from the tab");
        await wide.keyboard.press("Enter");
        await until(async () => (await index(wide)).focus === "index-card", "with a key one goes on from the card");
        await wide.keyboard.press("Escape");
        await isDown(wide, "Escape puts it back");
        await wide.getByTestId("show-all").click();
        await wide.getByTestId("greeting").waitFor();
        await wide.goto(`${WEB}/settings`);
        await wide.getByTestId("settings-page").waitFor();
        equal((await wide.locator(".index-tab .index-name").allTextContents()).join(" "), "Shelf Lists Stats Quotes Friends", "the names in the index, on a page behind another");
        equal(await wide.locator(".index-tab[data-on]").count(), 0, "a tab of the settings");
        equal(await wide.getByTestId("back").count(), 1, "the ribbon");
        await wide.getByTestId("nav-lists").click();
        await wide.waitForURL(`${WEB}/lists`);
        await broad.close();
      },
      () => cp0,
    );

    await test(
      "the first two times the site is opened the card of the shelf looks out of the index for a moment, and never where nothing is to move",
      async () => {
        const context = await newContext({ viewport: PHONE, peeps: true });
        const page = await context.newPage();
        cp0 = page;
        const lift = () => page.evaluate(() => { const { bottom } = document.querySelector(".index-tab[data-on]").getBoundingClientRect(); return Math.round(innerHeight - 16 - bottom); });
        const counted = () => page.evaluate(() => window.localStorage.getItem("shelfmark.card"));
        /** How far the card came out at most within [ms]. */
        const highest = async (ms) => {
          const end = Date.now() + ms;
          let most = 0;
          while (Date.now() < end) {
            most = Math.max(most, await lift());
            await page.waitForTimeout(40);
          }
          return most;
        };
        await signInOnPage(page, nele);
        await page.getByTestId("greeting").waitFor();
        equal(await highest(3500), 40, "how far it looks out the first time");
        equal(`${await counted()} ${await lift()}`, "1 0", "counted in this browser, and back in the index");
        equal(await page.evaluate(() => document.querySelector(".index").hasAttribute("data-shown")), false, "nothing of it is left on the page");
        // Not again on the same visit, wherever the reader has been meanwhile.
        await page.getByTestId("nav-lists").click();
        await page.waitForURL(`${WEB}/lists`);
        await page.getByTestId("nav-shelf").click();
        await page.getByTestId("greeting").waitFor();
        equal(await highest(1500), 0, "how far it looks out later on");
        await page.reload();
        await page.getByTestId("greeting").waitFor();
        await until(async () => (await lift()) === 40, "the second time");
        // A hand that takes it meanwhile has it.
        await page.getByTestId("nav-shelf").click();
        await page.waitForTimeout(2600);
        equal(await page.locator(".index[data-up]").count(), 1, "the card stays up for whoever tapped its tab");
        await page.reload();
        await page.getByTestId("greeting").waitFor();
        equal(await highest(1800), 0, "how far it looks out the third time");
        equal(await counted(), "2", "what the browser keeps");
        await context.close();
        // With less movement never.
        const calm = await newContext({ viewport: PHONE, peeps: true, reducedMotion: "reduce" });
        const still = await calm.newPage();
        cp0 = still;
        await signInOnPage(still, nele);
        await still.getByTestId("greeting").waitFor();
        await still.waitForTimeout(1500);
        equal(await still.evaluate(() => window.localStorage.getItem("shelfmark.card")), null, "what is counted where nothing is to move");
        await calm.close();
      },
      () => cp0,
    );
  }

  // ------------------------------------------------------------------------------
  console.log("\nThe pages of the shelf, for laying them beside the app");
  {
    let fp0 = null;
    // The library with a whole year from which app and website take the pictures of their pages.
    const ivys = JSON.parse(readFileSync(new URL("../../tools/render/reference/showcase-pages.json", import.meta.url), "utf8"));
    const DAY = "2026-12-26T14:49:00Z";
    const WIDE_WINDOW = { width: 1280, height: 900 };
    /** An account with [vault], signed in, and a friend who has the same books. */
    const withFriend = async (name, vault, options) => {
      const [who, anna] = [account(name), account(`Annabel${name}`)];
      await signUpByApi(who, "Ivy");
      await signUpByApi(anna, "Annabel");
      await rpc(who.session.token, "shelfmark_vault_push", { p_payload: vault, p_expected: 0 });
      const books = vault.books.map((book, i) => ({ id: book.id, title: book.title, authors: book.authors, status: book.status, pages: book.pageCount, format: book.format, ownership: book.ownership ?? "OWNED", available: (book.ownership ?? "OWNED") === "OWNED" && i % 3 !== 1, rating: book.rating ?? 0, review: book.review ?? "", startedOn: book.startedOn, finishedOn: book.finishedOn, shelves: i % 5 === 0 ? ["Krimis"] : [] }));
      await rpc(anna.session.token, "shelfmark_publish", { p_library: { app: "shelfmark", v: 1, type: "library", library: { ownerId: anna.session.id, ownerName: "Annabel", createdAt: 1, includesStatus: true, includesRatings: true, books } } });
      await rpc(who.session.token, "shelfmark_add_friend", { p_code: (await rpc(anna.session.token, "shelfmark_hello")).code });
      const context = await newContext({ viewport: PHONE, locale: "de-CH", reducedMotion: "reduce", ...options });
      await onTheDay(context, DAY);
      const page = await context.newPage();
      fp0 = page;
      await signInOnPage(page, who);
      await page.getByTestId("greeting").waitFor();
      return { who, context, page, friend: `/friends/library?id=${anna.session.id}` };
    };
    /** Opens [path] and waits for [name] on it, its fonts and its pictures. */
    const open = async (page, path, name) => {
      await page.goto(`${WEB}${path}`);
      await page.getByTestId(name).first().waitFor();
      await page.evaluate(() => document.fonts.ready);
      await page.waitForFunction(() => Array.from(document.images).every((image) => image.complete || image.loading === "lazy"));
    };
    /** Words on covers of cloth that go on in another line without a hyphen, or are cut off at the side. */
    const brokenWords = (page) =>
      page.evaluate(() =>
        Array.from(document.querySelectorAll(".cover-title")).flatMap((title) => {
          const text = title.firstChild;
          const box = title.getBoundingClientRect();
          return Array.from(text?.data.matchAll(/[^\s-]+-?/g) ?? [])
            .filter((word) => {
              const range = document.createRange();
              range.setStart(text, word.index);
              range.setEnd(text, word.index + word[0].length);
              const parts = Array.from(range.getClientRects()).filter((part) => part.width > 0);
              return new Set(parts.map((part) => Math.round(part.top))).size > 1 || parts.some((part) => part.right > box.right + 1 || part.left < box.left - 1);
            })
            .map((word) => `${word[0]} in ${text.data}`);
        }),
      );
    /** Looks for books and puts two of them on the cart, if they are not on it. */
    const found = async (page) => {
      await open(page, "/add", "add-page");
      await page.getByTestId("search-field").fill("vorleser");
      await page.getByTestId("search-submit").click();
      await page.getByTestId("results-heading").filter({ hasText: "Ergebnisse" }).waitFor();
      for (const index of [1, 2]) {
        const toggle = page.getByTestId("cart-toggle").nth(index);
        if ((await toggle.getAttribute("aria-pressed")) === "false") await toggle.click();
      }
      await page.evaluate(() => document.activeElement?.blur());
    };

    await test(
      "shelf, card, decorating, several books, settings, adding, cart, editing and the library of a friend: by day and by night, on a phone and in a wide window",
      async () => {
        const looks = { day: { theme: "paper", wallpaper: "sage", wall: "willow" }, night: { theme: "ember", wall: "night_sky", wallpaper: "" } };
        const dune = ivys.books.find((book) => book.title === "Dune").id;
        for (const [light, prefs] of Object.entries(looks)) {
          const { context, page, friend } = await withFriend(`Frame${light}`, { ...ivys, prefs: { ...ivys.prefs, ...prefs } });
          for (const [size, viewport] of Object.entries({ phone: PHONE, wide: WIDE_WINDOW })) {
            await page.setViewportSize(viewport);
            /** One page as it is now: it is in the right light and in one piece, and its picture. */
            const take = async (name, options) => {
              await page.waitForTimeout(350);
              equal(await page.evaluate(() => document.documentElement.dataset.light), light, `the light of ${name}`);
              deepAudit(await audit(page), `${name} (${light}, ${size})`);
              equal((await brokenWords(page)).join(", "), "", `broken words on the covers of ${name} (${light}, ${size})`);
              await shot(page, `frame-${name}-${light}-${size}`, options);
            };
            await open(page, "/", "spine-shelf");
            await until(() => page.evaluate(() => document.querySelectorAll(".bookcase .light").length > 0), "the light of the shelf", 20);
            await page.waitForTimeout(900);
            await take("shelf");
            await cardUp(page);
            await take("shelf-card");
            await cardDown(page);
            for (const [view, name, shelf] of [["COVERS", "covers", "cover-shelf"], ["LIST", "list", "book-list"], ["SPINES", "filtered", "spine-shelf"]]) {
              await onCard(page, `view-${view}`);
              if (name === "filtered") await onCard(page, "filter-NONE");
              await page.getByTestId(shelf).waitFor();
              await page.waitForTimeout(900);
              await take(`shelf-${name}`);
            }
            await cardUp(page);
            await page.getByTestId("menuSelect").click();
            await page.getByTestId("selectBar").waitFor();
            for (const index of [1, 3]) await page.locator(".bookcase a.spine").nth(index).click();
            await take("several");
            await page.getByTestId("selectShow").click();
            await take("several-show");
            await page.getByTestId("selectEnd").click();
            await page.getByTestId("selectBar").waitFor({ state: "detached" });
            for (const tab of ["wall", "shelf", "mood"]) {
              await decorate(page, tab);
              await take(`decorate-${tab}`);
            }
            await doneDecorating(page);

            await open(page, "/settings", "settings-page");
            await take("settings");
            await take("settings-whole", { fullPage: true });
            await page.getByTestId("new-theme").click();
            await page.getByTestId("theme-name").waitFor();
            await take("theme");
            await page.getByTestId("colour-accent").click();
            await page.getByTestId("colour-hex").waitFor();
            await take("theme-colour");
            await page.keyboard.press("Escape");
            await page.keyboard.press("Escape");
            await open(page, "/add", "add-page");
            await take("add");
            await found(page);
            await take("add-found");
            await page.getByTestId("search-result").nth(1).click();
            await page.getByTestId("preview").waitFor();
            await take("add-preview");
            await page.keyboard.press("Escape");
            await page.getByTestId("cart-open").click();
            await page.getByTestId("cart-list").waitFor();
            await take("cart");
            await open(page, `/book/edit?id=${dune}`, "book-form");
            await take("edit");
            await open(page, "/add/manual", "book-form");
            await take("edit-new", { fullPage: true });

            await open(page, friend, "cover");
            await page.waitForTimeout(900);
            await take("friend");
            await cardUp(page);
            await take("friend-card");
            await page.getByTestId("friend-filter-available").click();
            await cardDown(page);
            await take("friend-filtered");
            await page.getByTestId("cover").nth(1).click();
            await page.getByTestId("friend-book").waitFor();
            await take("friend-book");
          }
          await context.close();
        }
      },
      () => fp0,
    );

    await test(
      "signing in, a new account, a forgotten and a new password, and a confirmed address lie on the desk by night, on a phone and in a wide window",
      async () => {
        const post = (path, body) => fetch(`${SERVER}${path}`, { method: "POST", headers: { apikey: KEY, "Content-Type": "application/json" }, body: JSON.stringify(body) });
        const lena = account("Lena");
        equal((await post("/auth/v1/signup", { email: lena.email, password: lena.password })).status, 200, "Lena's account");
        for (const [size, viewport] of Object.entries({ phone: PHONE, wide: WIDE_WINDOW })) {
          // Whatever the device says: it is evening in the library before one is in it.
          const context = await newContext({ viewport, locale: "de-CH", reducedMotion: "reduce", colorScheme: size === "phone" ? "light" : "dark" });
          const page = await context.newPage();
          fp0 = page;
          const take = async (name) => {
            await page.evaluate(() => document.fonts.ready);
            await page.waitForTimeout(300);
            equal(await page.locator(".desk").first().getAttribute("data-light"), "night", `the light of ${name}`);
            deepAudit(await audit(page), `${name} (${size})`);
            await shot(page, `frame-${name}-${size}`);
          };
          await open(page, "/login", "login-form");
          await take("sign-in");
          await page.getByTestId("mode-up").click();
          await take("sign-up");
          await page.getByTestId("mode-in").click();
          await page.getByTestId("forgot").click();
          await take("forgot");
          const { link } = await (await post("/auth/v1/dev/recovery", { email: lena.email, redirect_to: `${WEB}/reset` })).json();
          await page.goto(link);
          await page.getByTestId("new-password").waitFor();
          await take("new-password");
          await open(page, "/confirmed", "confirmed-card");
          await take("confirmed");
          await context.close();
        }
      },
      () => fp0,
    );

    await test(
      "very long names, a crowded library, a narrow phone and letters twice as large: the pages of the shelf stay in one piece",
      async () => {
        const long = "Die unglaubliche Geschichte vom Donaudampfschifffahrtsgesellschaftskapitän und seiner Verwandlung in einen Wüstenplaneten";
        const crowded = {
          ...ivys,
          books: [
            ...ivys.books.map((book, i) => (i === 0 ? { ...book, title: long, authors: "Annemarie-Friederike von Donnersmarck-Hohenlohe, Bartholomäus Oberschwarzwälder" } : i === 1 ? { ...book, title: "Donaudampfschifffahrtsgesellschaft", faceOut: true } : book)),
            ...Array.from({ length: 180 }, (_, i) => ({ id: 5000 + i, title: `Band ${i + 1} der gesammelten Werke`, authors: "Somebody Else", pageCount: 120 + ((i * 37) % 700), status: i % 2 ? "READ" : "NONE", addedAt: 1, updatedAt: 1 })),
          ],
          shelves: [...ivys.shelves, ...Array.from({ length: 24 }, (_, i) => ({ id: 6000 + i, name: i % 6 === 0 ? `Bücher, die ich mit den Kindern im Sommer am See lesen möchte (${i})` : `Liste ${i}`, position: 100 + i, createdAt: 1 }))],
          prefs: { ...ivys.prefs, theme: "paper", profileName: "Annemarie-Friederike von Donnersmarck" },
        };
        const { context, page, friend } = await withFriend("Crowded", crowded, { viewport: { width: 320, height: 640 } });
        const everyPage = async (what) => {
          const inOnePiece = async (where) => {
            await page.waitForTimeout(300);
            deepAudit(await audit(page), `${where} (${what})`);
            equal((await brokenWords(page)).join(", "), "", `broken words on the covers of ${where} (${what})`);
          };
          await open(page, "/", "spine-shelf");
          await inOnePiece("the shelf");
          await cardUp(page);
          // More than fits is on the card: then it leaves something of the page to be seen, and scrolls.
          const card = await page.getByTestId("index-card").boundingBox();
          assert(card.y >= 80 && card.height <= 640 - 100, `the card of a crowded library: ${JSON.stringify(card)}`);
          await page.getByTestId("card-settings").scrollIntoViewIfNeeded();
          assert(await page.getByTestId("card-settings").isVisible(), "the last line of the card can be reached");
          await inOnePiece("the card of the shelf");
          await shot(page, `crowded-card-${what}`);
          await cardDown(page);
          for (const [view, shelf] of [["COVERS", "cover-shelf"], ["LIST", "book-list"], ["SPINES", "spine-shelf"]]) {
            await onCard(page, `view-${view}`);
            await page.getByTestId(shelf).waitFor();
            await inOnePiece(`the shelf (${view})`);
            await shot(page, `crowded-${view.toLowerCase()}-${what}`);
          }
          await cardUp(page);
          await page.getByTestId("menuSelect").click();
          await page.getByTestId("selectBar").waitFor();
          await inOnePiece("the card for several books");
          await shot(page, `crowded-several-${what}`);
          await page.getByTestId("selectEnd").click();
          for (const tab of ["wall", "shelf", "mood"]) {
            await decorate(page, tab);
            await inOnePiece(`decorating, ${tab}`);
          }
          await doneDecorating(page);
          for (const [path, name] of [["/settings", "settings-page"], ["/add", "add-page"], ["/add/cart", "cart-empty"], ["/add/manual", "book-form"], [`/book/edit?id=${crowded.books[0].id}`, "book-form"], [friend, "cover"]]) {
            await open(page, path, name);
            await inOnePiece(path);
            await shot(page, `crowded-${name}-${what}`);
          }
        };
        await everyPage("320 wide");
        await context.addInitScript(() => document.addEventListener("DOMContentLoaded", () => document.head.append(Object.assign(document.createElement("style"), { textContent: "html { font-size: 200% !important; }" }))));
        await everyPage("in large letters");
        await context.close();
      },
      () => fp0,
    );
  }

  // ------------------------------------------------------------------------------
  console.log("\nSeveral books at once, and a cover per shelf");
  let sp0 = null;
  {
    const notice = (page, words) => page.locator(".toast").filter({ hasText: words });
    /** A book on one of the shelves of the bookcase, by the key of the shelf: a status, or list_ and an id. Its name can go on with who has it. */
    const on = (page, shelf, name) => page.locator(`.bookcase [data-shelf="${shelf}"] [aria-label^="${name}"]`);
    /** An account with a library of its own, on a page that shows its shelf. */
    const shelfOf = async (name, vault, options = {}) => {
      const who = account(name);
      await signUpByApi(who);
      await rpc(who.session.token, "shelfmark_vault_push", { p_payload: { exportedAt: 1, shelves: [], links: [], quotes: [], ...vault }, p_expected: 0 });
      const context = await newContext(options);
      const page = await context.newPage();
      sp0 = page;
      await signInOnPage(page, who);
      await page.getByTestId("greeting").waitFor();
      return { who, context, page };
    };
    const startChoosing = async (page) => {
      await cardUp(page);
      await page.getByTestId("menuSelect").click();
      await page.getByTestId("selectBar").waitFor();
    };
    const showAs = async (page, view) => {
      await onCard(page, `view-${view}`);
      await page.getByTestId({ SPINES: "spine-shelf", COVERS: "cover-shelf", LIST: "book-list" }[view]).first().waitFor();
    };
    const theCount = (page) => page.getByTestId("selectCount").innerText();
    const marks = (page) => page.evaluate(() => Array.from(document.querySelectorAll('[data-testid^="chosen_"]')).map((mark) => mark.dataset.testid.slice("chosen_".length)).sort().join(" "));

    const MOMO = 703;
    const FANTASY = 801;
    const SUMMER = 802;
    /** A small library. What is left out is what the app leaves out: the books without a status are unread. */
    const small = () => ({
      books: [
        { id: 701, title: "Dune", authors: "Frank Herbert", pageCount: 896, status: "READING", currentPage: 120, startedOn: today - 9, addedAt: 1, updatedAt: 9 },
        { id: 702, title: "Heidi", authors: "Johanna Spyri", pageCount: 250, status: "READ", currentPage: 250, finishedOn: today - 30, readCount: 1, addedAt: 2, updatedAt: 8 },
        { id: MOMO, title: "Momo", authors: "Michael Ende", pageCount: 304, addedAt: 3, updatedAt: 7 },
        { id: 704, title: "Krabat", authors: "Otfried Preussler", pageCount: 320, addedAt: 4, updatedAt: 6 },
        { id: 705, title: "Emma", authors: "Jane Austen", pageCount: 474, favorite: true, addedAt: 5, updatedAt: 5 },
        { id: 706, title: "Babel", authors: "R. F. Kuang", pageCount: 545, status: "WISHLIST", ownership: "NOT_OWNED", addedAt: 6, updatedAt: 4 },
        { id: 707, title: "The Hobbit", authors: "J. R. R. Tolkien", pageCount: 310, status: "READ", currentPage: 310, finishedOn: today - 10, readCount: 1, addedAt: 7, updatedAt: 3 },
      ],
      shelves: [
        { id: FANTASY, name: "Fantasy", position: 0, createdAt: 1 },
        { id: SUMMER, name: "Summer", position: 1, createdAt: 2 },
      ],
      links: [
        { bookId: MOMO, shelfId: FANTASY, faceOut: false },
        { bookId: 704, shelfId: FANTASY, faceOut: false },
        { bookId: MOMO, shelfId: SUMMER, faceOut: true },
      ],
      prefs: { viewMode: "SPINES", profileName: "Mira", festive: false },
    });

    await test(
      "several books are chosen with a tap each, in every view and on every shelf they stand on, and nothing opens until it ends",
      async () => {
        const { who, context, page } = await shelfOf("Mira", small());
        // The first thing to do on the card of the shelf.
        await cardUp(page);
        equal(await page.locator(".index-card .card-line").first().getAttribute("data-testid"), "menuSelect", "the first line of the card");
        equal(await page.getByTestId("menuSelect").innerText(), "Select several", "what it says");
        await page.getByTestId("menuSelect").click();
        const bar = page.getByTestId("selectBar");
        await bar.waitFor();
        equal(page.url(), `${WEB}/?select`, "the address while books are chosen");
        equal(await theCount(page), "0 selected", "the count at first");
        equal((await bar.getByRole("button").allInnerTexts()).join(" "), "List Ownership Favourite Delete", "what can be done to the books");
        for (const button of await bar.getByRole("button").all()) equal(await button.isDisabled(), true, "a button while nothing is chosen");
        equal(await page.getByTestId("add-book").count(), 0, "the button that adds a book makes way");
        // The card index makes way for one card that lies above everything on the page, with how many there are on its tab.
        equal(`${await page.locator("a.index-tab").count()} ${await page.locator(".index-tab").count()}`, "0 1", "the tabs while books are chosen");
        await page.waitForTimeout(300);
        const place = await bar.evaluate((element) => {
          const box = element.getBoundingClientRect();
          const card = element.closest(".index-card").getBoundingClientRect();
          return { top: document.elementFromPoint(box.left + box.width / 2, box.top + 8)?.closest('[data-testid="selectBar"]') === element, wide: card.width, whole: box.bottom < window.innerHeight - 18 };
        });
        equal(JSON.stringify(place), JSON.stringify({ top: true, wide: 460, whole: true }), "the card on a wide screen");

        // A tap chooses the book on every shelf it stands on, and says so. It is pulled out and marked.
        await on(page, "NONE", "Momo").click();
        equal(await theCount(page), "1 selected", "the count after one book");
        equal(await marks(page), `${MOMO} ${MOMO} ${MOMO}`, "Momo is marked on its three shelves");
        for (const shelf of ["NONE", `list_${FANTASY}`, `list_${SUMMER}`]) {
          equal(await on(page, shelf, "Momo").getAttribute("role"), "checkbox", `Momo on ${shelf} is a box to tick`);
          equal(await on(page, shelf, "Momo").getAttribute("aria-checked"), "true", `Momo on ${shelf} says that it is chosen`);
        }
        await until(async () => (await on(page, "NONE", "Momo").evaluate((book) => getComputedStyle(book).translate)) === "0px -10px", "Momo is pulled out by a finger's width");
        // The mark: 22 pixels across, at the middle of its upper edge, and upright on a book that leans, as Momo does here.
        equal(await on(page, "NONE", "Momo").getAttribute("data-testid"), "leaning", "how Momo stands among the unread books");
        const mark = await on(page, "NONE", "Momo").evaluate((book) => {
          const sign = book.querySelector(".chosen-mark");
          const seen = sign.getBoundingClientRect();
          return [Math.round(seen.width * 10) / 10, Math.round(seen.height * 10) / 10, Math.abs(sign.offsetLeft + sign.offsetWidth / 2 - book.offsetWidth / 2) <= 1, sign.offsetTop].join(" ");
        });
        equal(mark, "22 22 true 0", "the mark of a chosen book");
        equal(await on(page, "NONE", "Krabat").getAttribute("aria-checked"), "false", "Krabat says that it is not chosen");
        // Nothing opens and nothing turns: not a book, not a shelf, not what is being read.
        await on(page, `list_${FANTASY}`, "Krabat").click({ button: "right" });
        await page.getByTestId("continue-reading").click({ force: true });
        for (const heading of await page.locator(".bookcase .shelf-heading button").all()) equal(await heading.isDisabled(), true, "the name of a shelf, or its flower");
        await page.waitForTimeout(300);
        equal(page.url(), `${WEB}/?select`, "where the page is after all of these taps");
        equal(await on(page, `list_${FANTASY}`, "Krabat").getAttribute("data-testid"), "spine", "Krabat after a right click");
        // By keyboard: the space bar ticks a box, on whichever shelf.
        await on(page, `list_${FANTASY}`, "Krabat").focus();
        await page.keyboard.press("Space");
        equal(await theCount(page), "2 selected", "the count after the space bar");
        equal(await on(page, "NONE", "Krabat").getAttribute("aria-checked"), "true", "Krabat on the shelf it was not ticked on");
        await page.keyboard.press("Enter");
        equal(await theCount(page), "1 selected", "the count after Enter let it go");
        for (const button of await bar.getByRole("button").all()) equal(await button.isDisabled(), false, "a button once a book is chosen");
        deepAudit(await audit(page), "the shelf while books are chosen");

        // All that can be seen, and none of it. What is out of sight stays chosen.
        await onCard(page, "filter-READ");
        await page.getByTestId("book-count").waitFor();
        equal(page.url(), `${WEB}/?status=READ&select`, "the address of a list while books are chosen");
        equal(await theCount(page), "1 selected", "Momo, out of sight");
        equal(await page.getByTestId("selectAll").innerText(), "All", "the button for all");
        await page.getByTestId("selectAll").click();
        equal(await theCount(page), "3 selected", "both books that were read, and Momo");
        equal(await page.getByTestId("selectAll").innerText(), "None", "the button once all that can be seen are chosen");
        await page.getByTestId("selectAll").click();
        equal(await theCount(page), "1 selected", "Momo again, alone");
        // A search shows other books. What is chosen stays so.
        await onCard(page, "filter-all");
        await search(page, "emma");
        await page.getByTestId("book-count").waitFor();
        await page.getByTestId("selectAll").click();
        equal(await theCount(page), "2 selected", "Emma, found by a search, and Momo");
        await page.getByTestId("show-all").click();
        await page.getByTestId("greeting").waitFor();
        equal(await marks(page), `${MOMO} ${MOMO} ${MOMO} 705`, "the marks after the search");

        // The covers and the list go on with it.
        await showAs(page, "COVERS");
        equal(await marks(page), `${MOMO} ${MOMO} ${MOMO} 705`, "the marks on the covers");
        await until(async () => (await page.locator(".cover-link[aria-checked=true]").first().evaluate((book) => getComputedStyle(book).translate)) === "0px -10px", "a cover is pulled out as well");
        await on(page, "READ", "Heidi").click();
        equal(await theCount(page), "3 selected", "the count after a tap on a cover");
        await showAs(page, "LIST");
        equal(await marks(page), `702 ${MOMO} 705`, "the marks in the list, where each book has one row");
        const tint = await page.evaluate(() => {
          const of = (row) => getComputedStyle(row).backgroundColor;
          return of(document.querySelector('.book-row[aria-checked="true"]')) !== of(document.querySelector('.book-row[aria-checked="false"]'));
        });
        equal(tint, true, "the rows of the chosen books have a colour of their own");
        await page.locator(".book-row", { hasText: "Heidi" }).click();
        equal(await theCount(page), "2 selected", "the count after a tap on a row");
        deepAudit(await audit(page), "the list while books are chosen");
        await showAs(page, "SPINES");

        // Escape ends it, and so does Back, and the cross. Nothing is chosen the next time.
        await page.keyboard.press("Escape");
        await bar.waitFor({ state: "detached" });
        equal(page.url(), `${WEB}/`, "the address afterwards");
        await page.getByTestId("add-book").waitFor();
        equal(await marks(page), "", "marks afterwards");
        equal(await on(page, "NONE", "Momo").getAttribute("role"), null, "Momo is a link again");
        await startChoosing(page);
        equal(await theCount(page), "0 selected", "the count of a new start");
        await on(page, "NONE", "Emma").click();
        await page.goBack();
        await bar.waitFor({ state: "detached" });
        equal(page.url(), `${WEB}/`, "where Back leads");
        await startChoosing(page);
        await page.getByTestId("selectEnd").click();
        await bar.waitFor({ state: "detached" });
        // Then a tap opens a book, as ever. Nothing of all this was saved.
        await on(page, "NONE", "Emma").click();
        await page.getByTestId("book-page").waitFor();
        equal(bookOf((await vaultOf(who)).vault, "Emma").updatedAt, 5, "when Emma was last changed");
        await context.close();
      },
      () => sp0,
    );

    await test(
      "what is done to several books is one save, and can be taken back: their list, lists of one's own, whose they are, favourites; deleting asks first and leaves alone what is on loan",
      async () => {
        const mira = await shelfOf("Miriam", small());
        const { who, page, context } = mira;
        const saved = async () => {
          await waitSaved(page);
          return vaultOf(who);
        };
        /** Chooses books on the shelves they stand on first, by [shelf, title]. */
        const choose = async (...books) => {
          await startChoosing(page);
          for (const [shelf, title] of books) await on(page, shelf, title).click();
        };
        /** Does something and says what the server has afterwards. It has to be one save. */
        const once = async (what, body) => {
          const { revision } = await saved();
          await body();
          await until(async () => (await vaultOf(who)).revision > revision, `${what} is saved`);
          const after = await saved();
          equal(after.revision, revision + 1, `saves for ${what}`);
          return after.vault;
        };
        const listsOf = (vault, title) => vault.links.filter((link) => link.bookId === bookOf(vault, title).id).map((link) => `${vault.shelves.find((shelf) => shelf.id === link.shelfId).name}:${link.faceOut}`).sort().join(" ");

        // To another list: a tap, and it is done, as the page of each book would do it.
        await choose(["NONE", "Momo"], ["NONE", "Krabat"]);
        await page.getByTestId("selectList").click();
        const sheet = page.getByTestId("selectSheet");
        equal((await sheet.locator('[data-testid^="selectStatus_"]').allInnerTexts()).join(" "), "Wishlist Unread Reading Read Abandoned", "the lists every library has, in the order of the page of a book");
        equal(await page.getByTestId("selectStatus_NONE").getAttribute("aria-checked"), "true", "the list both of them are on");
        deepAudit(await audit(page), "the lists for several books");
        const before = (await vaultOf(who)).vault;
        let vault = await once("moving two books", () => page.getByTestId("selectStatus_READING").click());
        equal([bookOf(vault, "Momo"), bookOf(vault, "Krabat")].map((book) => `${book.status} ${book.startedOn}`).join(", "), `READING ${today}, READING ${today}`, "both are being read since today");
        await page.getByTestId("selectBar").waitFor({ state: "detached" });
        await notice(page, "Moved 2 books to “Reading”.").waitFor();
        vault = await once("taking it back", () => page.getByTestId("notice-action").click());
        for (const title of ["Momo", "Krabat"]) {
          const [{ updatedAt: a, ...was }, { updatedAt: b, ...is }] = [bookOf(before, title), bookOf(vault, title)];
          equal(JSON.stringify(is), JSON.stringify(was), `${title} as it was before`);
          assert(b >= a, `${title} was changed last by taking it back`);
        }
        equal(await notice(page, "Moved 2 books").count(), 0, "the notice after its button was pressed");

        // On lists of one's own: a box is half where only one of them is on the list.
        await choose(["NONE", "Momo"], ["NONE", "Krabat"]);
        await page.getByTestId("selectList").click();
        const box = (id) => page.getByTestId(`selectOnList_${id}`).evaluate((input) => (input.indeterminate ? "half" : input.checked ? "on" : "off"));
        equal(`${await box(FANTASY)} ${await box(SUMMER)}`, "on half", "the boxes at first");
        equal(await page.getByTestId("selectSave").isDisabled(), true, "nothing to save yet");
        await page.getByTestId(`selectOnList_${SUMMER}`).click();
        equal(await box(SUMMER), "on", "a half box after one tap");
        await page.getByTestId(`selectOnList_${SUMMER}`).click();
        equal(await box(SUMMER), "off", "after two");
        await page.getByTestId(`selectOnList_${SUMMER}`).click();
        equal(await box(SUMMER), "half", "after three it is as it was");
        equal(await page.getByTestId("selectSave").isDisabled(), true, "nothing to save again");
        await page.getByTestId(`selectOnList_${FANTASY}`).click();
        await page.getByTestId("select-new-list").click();
        await page.getByTestId("name-field").fill("Holiday");
        await page.getByTestId("name-save").click();
        await sheet.getByText("Holiday").waitFor();
        await page.waitForTimeout(250);
        await shot(page, "select-lists");
        vault = await once("the lists of two books", () => page.getByTestId("selectSave").click());
        await notice(page, "Changed the lists of 2 books.").waitFor();
        equal(`${listsOf(vault, "Momo")} | ${listsOf(vault, "Krabat")}`, "Holiday:false Summer:true | Holiday:false", "their lists: off Fantasy, on Holiday with their spines, the half box as it was");
        vault = await once("taking the lists back", () => page.getByTestId("notice-action").click());
        equal(`${listsOf(vault, "Momo")} | ${listsOf(vault, "Krabat")}`, "Fantasy:false Summer:true | Fantasy:false", "their lists as they were");
        equal(vault.shelves.map((shelf) => shelf.name).join(" "), "Fantasy Summer", "the list that was made for it is gone again");

        // Favourites: all of them, or none when all of them are.
        await choose(["NONE", "Momo"], ["NONE", "Emma"]);
        equal(await page.getByTestId("selectFavourite").getAttribute("aria-pressed"), "false", "the heart of a favourite and another book");
        vault = await once("two favourites", () => page.getByTestId("selectFavourite").click());
        await notice(page, "2 books are favourites now.").waitFor();
        equal(vault.books.filter((book) => book.favorite).map((book) => book.title).join(" "), "Momo Emma", "favourites");
        vault = await once("taking the hearts back", () => page.getByTestId("notice-action").click());
        equal(vault.books.filter((book) => book.favorite).map((book) => book.title).join(" "), "Emma", "Emma was one before and stays one");
        await choose(["NONE", "Emma"]);
        equal(await page.getByTestId("selectFavourite").getAttribute("aria-pressed"), "true", "the heart when all of them are favourites");
        vault = await once("no favourite any more", () => page.getByTestId("selectFavourite").click());
        await notice(page, "1 book is no longer a favourite.").waitFor();
        equal(vault.books.filter((book) => book.favorite).length, 0, "favourites left");

        // Whose they are. Heidi is with Nils, by a loan between friends: she is left alone.
        const nils = account("Nils");
        await signUpByApi(nils);
        await rpc(nils.session.token, "shelfmark_add_friend", { p_code: (await rpc(who.session.token, "shelfmark_hello")).code });
        const loan = await rpc(nils.session.token, "shelfmark_loan_ask", { p_friend: who.session.id, p_book: 702, p_info: { title: "Heidi" } });
        await act(who, loan.id, "agree", { p_due: null });
        await act(who, loan.id, "hand");
        await act(nils, loan.id, "receive");
        await until(async () => {
          await lookNow(page);
          return bookOf((await vaultOf(who)).vault, "Heidi").lentTo === "Nils";
        }, "Heidi is with Nils");
        await choose(["READ", "Heidi"], ["READ", "The Hobbit"], ["WISHLIST", "Babel"]);
        await page.getByTestId("selectOwnership").click();
        equal((await sheet.locator('[data-testid^="selectOwn_"]').allInnerTexts()).join(" | "), "I own it | Borrowed | Not mine", "the three there are");
        equal(await sheet.locator('[aria-pressed="true"]').count(), 0, "chips that are lit where the books differ");
        vault = await once("whose the books are", () => page.getByTestId("selectOwn_NOT_OWNED").click());
        await notice(page, "1 is part of a loan and stayed as it was.").waitFor();
        assert((await notice(page, "2 books: Not mine").count()) === 1, "how many it was about");
        equal(["Heidi", "The Hobbit", "Babel"].map((title) => bookOf(vault, title).ownership ?? "OWNED").join(" "), "OWNED NOT_OWNED NOT_OWNED", "whose they are now");
        vault = await once("taking that back", () => page.getByTestId("notice-action").click());
        equal(["Heidi", "The Hobbit", "Babel"].map((title) => bookOf(vault, title).ownership ?? "OWNED").join(" "), "OWNED OWNED NOT_OWNED", "whose they were");

        // Deleting asks, and cannot be taken back. A book that is out on a loan cannot go.
        await choose(["READ", "Heidi"], ["NONE", "Momo"], ["NONE", "Krabat"]);
        await page.getByTestId("selectDelete").click();
        const question = page.getByTestId("select-delete-dialog");
        const words = await question.innerText();
        assert(words.includes("Delete 3 books?") && words.includes("They disappear from every list, with their quotes, notes and reading sessions. This cannot be undone."), `the question: ${words}`);
        await question.getByRole("button", { name: "Cancel" }).click();
        await question.waitFor({ state: "detached" });
        equal(await theCount(page), "3 selected", "still chosen after saying no");
        await page.getByTestId("selectDelete").click();
        vault = await once("deleting two books", () => question.getByTestId("confirm").click());
        await notice(page, "Deleted 2 books.").waitFor();
        await notice(page, "1 is part of a loan and stayed as it was.").waitFor();
        equal(await page.getByTestId("notice-action").count(), 0, "ways to take it back");
        equal(vault.books.map((book) => book.title).join(" "), "Dune Heidi Emma Babel The Hobbit", "books that are left");
        equal(vault.links.length, 0, "places on lists of books that are gone");
        await context.close();
      },
      () => sp0,
    );

    await test(
      "choosing books works out no light, sends no picture and moves nothing else; the depth goes along with a book, with WebGL and without it, and at once where nothing is to move",
      async () => {
        const { context, page: its } = await settled("Selma", dressed({ theme: "ember", festive: false }), { ...SAME, sharpness: 2 });
        sp0 = its;
        await litUp(its);
        await startChoosing(its);
        await its.waitForTimeout(1500);
        await its.evaluate(() => {
          window.__asked = 0;
          window.__sent = 0;
          const send = Worker.prototype.postMessage;
          Worker.prototype.postMessage = function (...what) {
            window.__asked++;
            return send.apply(this, what);
          };
          const { texImage2D } = WebGL2RenderingContext.prototype;
          WebGL2RenderingContext.prototype.texImage2D = function (...what) {
            window.__sent++;
            return texImage2D.apply(this, what);
          };
          // Which books React draws anew: their elements change, or what is in them.
          window.__touched = new Set();
          new MutationObserver((changes) => {
            for (const { target } of changes) {
              const book = target.closest?.(".spine, .face-out");
              if (book) window.__touched.add(book.getAttribute("aria-label"));
            }
          }).observe(document.querySelector(".bookcase"), { subtree: true, childList: true, attributes: true, attributeFilter: ["aria-checked", "class", "href"] });
        });
        // The side of a book is seen beside its spine: dark red here. The scene draws it, not the page.
        const hobbit = its.locator(".shelf-page .spine", { hasText: "The Hobbit" });
        await its.evaluate(() => window.scrollTo(0, 700));
        // The shelves that came into sight have their light worked out. From then on nothing is counted but the choosing.
        let calm = -1;
        await until(async () => {
          const before = calm;
          calm = await its.evaluate(() => window.__asked);
          if (before === calm) return true;
          await its.waitForTimeout(1500);
          return false;
        }, "the light of the shelves in sight", 30);
        await its.evaluate(() => {
          [window.__asked, window.__sent] = [0, 0];
          window.__touched.clear();
        });
        const box = await hobbit.boundingBox();
        /** How far up the side of the book reaches, in pixels above its foot as the page has it: the first row of its colour. */
        const sideTop = async (page = its, around = box) => {
          const picture = await page.screenshot();
          const rows = Array.from({ length: 40 }, (_, i) => around.y - 24 + i);
          const colours = await coloursAt(page, picture, rows.map((y) => [around.x + around.width + 3, y]));
          // Redder than any wood around it.
          return rows[colours.findIndex(([red, green]) => red > 2.2 * green)] ?? null;
        };
        const at = await sideTop();
        assert(at !== null, "the side of the red book is found beside its spine");
        await hobbit.click();
        await its.waitForTimeout(500);
        const pulled = await sideTop();
        assert(pulled !== null && Math.abs(at - pulled - 10) <= 1.5, `the side of the book went up by ${at - pulled} pixels with its spine`);
        await shot(its, "select-pulled-out");
        await hobbit.click();
        await its.waitForTimeout(500);
        assert(Math.abs((await sideTop()) - at) <= 1, "and down again with it");
        const known = await its.evaluate(() => ({ asked: window.__asked, sent: window.__sent, touched: [...window.__touched].join() }));
        equal(JSON.stringify(known), JSON.stringify({ asked: 0, sent: 0, touched: "The Hobbit" }), "light worked out, pictures sent, and books drawn anew");
        await context.close();

        // Without WebGL the stylesheet draws the depth of the book. Less movement asked for: it is there at once.
        const plain = await newContext({ ...SAME, reducedMotion: "reduce" });
        await plain.addInitScript(() => {
          const get = HTMLCanvasElement.prototype.getContext;
          HTMLCanvasElement.prototype.getContext = function (kind, ...more) {
            return /webgl/.test(kind) ? null : get.call(this, kind, ...more);
          };
        });
        await onTheDay(plain, "2026-12-14T10:08:30Z");
        const old = await plain.newPage();
        sp0 = old;
        const sven = account("Sven");
        await signUpByApi(sven);
        await rpc(sven.session.token, "shelfmark_vault_push", { p_payload: dressed({ theme: "ember", festive: false }), p_expected: 0 });
        await signInOnPage(old, sven);
        await old.locator('.shelf-page [data-testid="spine-shelf"]').waitFor();
        await until(() => old.evaluate(() => document.querySelectorAll(".face-wall .light").length > 0), "light without WebGL", 20);
        await startChoosing(old);
        const planes = () => old.evaluate(() => Array.from(document.querySelectorAll(".depth .plane-pulled")).length);
        equal(await planes(), 0, "planes that are pulled out at first");
        const book = old.locator(".shelf-page .spine", { hasText: "The Hobbit" });
        await book.click();
        const moved = await old.evaluate(() => {
          const spine = document.querySelector('.shelf-page .spine[aria-checked="true"]');
          return { translate: getComputedStyle(spine).translate, moving: document.getAnimations().filter((a) => a.playState === "running" && a.effect.target.closest?.(".bookcase") && a.effect.getComputedTiming().duration > 1).length };
        });
        equal(JSON.stringify(moved), JSON.stringify({ translate: "0px -10px", moving: 0 }), "the book at once where nothing is to move");
        assert((await planes()) > 0, "the planes of the book are pulled out with it");
        await old.waitForTimeout(400);
        await shot(old, "select-without-webgl");
        await book.click();
        equal(await planes(), 0, "planes that are pulled out after it was let go");
        await plain.close();
      },
      () => sp0,
    );

    await test(
      "choosing books on a phone, on a wide screen and in German, light and dark: the card that stands at the lower edge, the marks, the sheets",
      async () => {
        // Of the four books that are chosen below, Dune, Middlemarch, Babel and Emma, one list has all, one has two and one has none.
        const lists = {
          shelves: ["Lieblinge", "Fantasy", "Ferien"].map((name, i) => ({ id: 850 + i, name, position: i, createdAt: i + 1 })),
          links: [[850, 2, 3, 6, 8], [851, 2, 4, 6], [852, 11]].flatMap(([shelfId, ...books]) => books.map((bookId) => ({ bookId, shelfId, faceOut: false }))),
        };
        for (const theme of ["paper", "ember"]) {
          const { context, page: its } = await settled(`Several${theme}`, { ...dressed({ theme, festive: false }), ...lists }, SAME);
          sp0 = its;
          await litUp(its);
          await startChoosing(its);
          equal(await its.getByTestId("selectCount").innerText(), "0 ausgewählt", "the count in German");
          equal((await its.getByTestId("selectBar").getByRole("button").allInnerTexts()).join(" "), "Liste Besitz Favorit Löschen", "what can be done, in German");
          // The card stands at the lower edge, 6 from both sides, its tab with the count over it, and the last shelf can be scrolled free of it.
          await its.waitForTimeout(400);
          const [card, tab] = await Promise.all([its.getByTestId("index-card").boundingBox(), its.locator(".index-tab").boundingBox()]);
          assert(card.x === 6 && card.width === SAME.viewport.width - 12 && Math.abs(tab.y + tab.height - card.y - 4) <= 1, `the card at the lower edge: ${JSON.stringify([card, tab])}`);
          await its.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
          await its.waitForTimeout(300);
          const floor = await its.locator(".case-plinth").first().boundingBox();
          assert(floor.y + floor.height <= tab.y, `the foot of the bookcase above the card: ${JSON.stringify([floor, tab])}`);
          await its.evaluate(() => window.scrollTo(0, 0));
          const some = its.locator(".shelf-page .bookcase a.spine, .shelf-page .bookcase a.face-out");
          for (const index of [0, 1, 4, 6]) await some.nth(index).click();
          await its.evaluate(() => window.scrollTo(0, 260));
          await its.waitForTimeout(900);
          // The count stays in sight while the page is scrolled.
          equal(await its.getByTestId("selectCount").innerText(), "4 ausgewählt", "the count after four books");
          await shot(its, `select-spines-${theme}`);
          deepAudit(await audit(its), "choosing books on a phone");
          await its.getByTestId("selectList").click();
          await its.getByTestId("selectSheet").waitFor();
          equal(await its.evaluate(() => Array.from(document.querySelectorAll('[data-testid^="selectOnList_"]')).map((box) => (box.indeterminate ? "half" : box.checked ? "on" : "off")).join(" ")), "on half off", "the boxes of the three lists");
          await its.waitForTimeout(400);
          await shot(its, `select-sheet-list-${theme}`);
          await its.keyboard.press("Escape");
          await its.getByTestId("selectSheet").waitFor({ state: "detached" });
          equal(await its.getByTestId("selectBar").count(), 1, "Escape closes the sheet, not the choosing");
          await its.getByTestId("selectOwnership").click();
          await its.getByTestId("selectSheet").waitFor();
          await its.waitForTimeout(400);
          await shot(its, `select-sheet-ownership-${theme}`);
          await its.keyboard.press("Escape");
          await its.getByTestId("selectSheet").waitFor({ state: "detached" });
          await showAs(its, "COVERS");
          await its.evaluate(() => window.scrollTo(0, 260));
          await its.waitForTimeout(1500);
          await shot(its, `select-covers-${theme}`);
          await showAs(its, "LIST");
          // Lines that are chosen and rows that are not, side by side.
          await its.locator('.book-row[aria-checked="true"]').first().evaluate((row) => row.scrollIntoView({ block: "center" }));
          await its.waitForTimeout(500);
          await shot(its, `select-list-${theme}`);
          await context.close();
          const { context: broad, page: desk } = await settled(`Wide${theme}`, { ...dressed({ theme, festive: false }), ...lists }, { locale: "de-CH" });
          sp0 = desk;
          await litUp(desk);
          await startChoosing(desk);
          for (const index of [0, 2, 3, 7, 9]) await desk.locator(".shelf-page .bookcase a.spine, .shelf-page .bookcase a.face-out").nth(index).click();
          await desk.waitForTimeout(900);
          await shot(desk, `select-wide-${theme}`);
          deepAudit(await audit(desk), "choosing books on a wide screen");
          await broad.close();
        }
      },
      () => sp0,
    );

    await test(
      "a book shows its cover on one shelf and its spine on another, from the shelf and from its page, and a library from before looks as it did",
      async () => {
        // What the app wrote before lists had a say: no word on the links of Krabat and Dune. Krabat shows its
        // cover, and Dune is being read, with the setting for that. So both do on their list as well.
        const before = small();
        const vault = {
          ...before,
          books: before.books.map((book) => (book.title === "Krabat" ? { ...book, faceOut: true } : book)),
          links: [
            { bookId: MOMO, shelfId: FANTASY, faceOut: false },
            { bookId: 704, shelfId: FANTASY },
            { bookId: 701, shelfId: FANTASY },
          ],
          prefs: { ...before.prefs, faceOutReading: true },
        };
        const { who, context, page } = await shelfOf("Vera", vault);
        const fantasy = `list_${FANTASY}`;
        const stands = async (shelf, name) => ((await on(page, shelf, name).getAttribute("data-testid")) === "face-out" ? "cover" : "spine");
        const linkOf = (document, bookId, shelfId = FANTASY) => document.links.find((link) => link.bookId === bookId && link.shelfId === shelfId);
        const both = async (shelf, name) => `${await stands(shelf, name)} ${await stands(fantasy, name)}`;
        equal(`${await both("NONE", "Momo")}, ${await both("NONE", "Krabat")}, ${await both("READING", "Dune")}`, "spine spine, cover cover, cover cover", "how the books stand at first");

        // From the shelf: turned where the pointer is, and nowhere else. The notice names the shelf.
        await on(page, "NONE", "Momo").click({ button: "right" });
        await notice(page, "Shows its cover in “Unread”").waitFor();
        equal(await both("NONE", "Momo"), "cover spine", "Momo with its cover among the unread books");
        let now = await untilVault(who, (v) => bookOf(v, "Momo").faceOut === true, "Momo turned");
        equal(linkOf(now, MOMO).faceOut, false, "what is written down for Momo on the list");
        // Krabat goes back to its spine among the unread books. On its list it stays as it was seen.
        await on(page, "NONE", "Krabat").click({ button: "right" });
        await notice(page, "Shows its spine in “Unread”").waitFor();
        equal(await both("NONE", "Krabat"), "spine cover", "Krabat with its cover on the list only");
        now = await untilVault(who, (v) => !("faceOut" in bookOf(v, "Krabat")), "Krabat turned back");
        equal(linkOf(now, 704).faceOut, true, "what is written down for Krabat on the list, where nothing was before");
        // On a list the setting for what is being read can be overruled, on the shelf "Reading" not.
        await on(page, fantasy, "Dune").click({ button: "right" });
        await notice(page, "Shows its spine in “Fantasy”").waitFor();
        equal(await both("READING", "Dune"), "cover spine", "Dune with its spine on the list only");
        now = await untilVault(who, (v) => linkOf(v, 701).faceOut === false, "Dune turned on the list");
        equal("faceOut" in bookOf(now, "Dune"), false, "nothing is written down for Dune itself");
        await page.waitForTimeout(600);
        await on(page, "READING", "Dune").click({ button: "right" });
        await page.waitForTimeout(400);
        equal(await notice(page, "in “Reading”").count(), 0, "a notice for a book the setting turns");
        deepAudit(await audit(page), "a shelf with a cover per shelf");

        // On its page: a switch per shelf, its status first.
        await openBook(page, who, "Momo");
        const switches = page.getByTestId("face-out-shelves");
        equal((await switches.innerText()).replace(/\s*\n\s*/g, " | "), "SHOW THE COVER | Unread | Fantasy | In the spine view this book stands with its cover to the front. Every shelf has a say of its own.", "the boxes and what is said about them");
        equal(`${await page.getByTestId("face-out-switch").isChecked()} ${await page.getByTestId(`face-out-switch-${FANTASY}`).isChecked()}`, "true false", "the two switches");
        deepAudit(await audit(page), "a book page with a switch per shelf");
        await page.getByTestId(`face-out-switch-${FANTASY}`).check();
        await page.getByTestId("face-out-switch").uncheck();
        now = await untilVault(who, (v) => linkOf(v, MOMO).faceOut === true && !("faceOut" in bookOf(v, "Momo")), "Momo the other way round");
        // On another list it starts with its spine.
        await page.getByTestId(`list-chip-${SUMMER}`).click();
        await page.getByTestId(`face-out-switch-${SUMMER}`).waitFor();
        equal(await page.getByTestId(`face-out-switch-${SUMMER}`).isChecked(), false, "the switch of a list the book was just put on");
        now = await untilVault(who, (v) => linkOf(v, MOMO, SUMMER) !== undefined, "Momo on another list");
        equal(linkOf(now, MOMO, SUMMER).faceOut, false, "what is written down for a new place on a list");
        // The switch for what is being read is off limits, the one of the list is not. A book on no list has one switch.
        await openBook(page, who, "Dune");
        equal(`${await page.getByTestId("face-out-switch").isChecked()} ${await page.getByTestId("face-out-switch").isDisabled()} ${await page.getByTestId(`face-out-switch-${FANTASY}`).isChecked()} ${await page.getByTestId(`face-out-switch-${FANTASY}`).isDisabled()}`, "true true false false", "the switches of a book the setting turns");
        await openBook(page, who, "Emma");
        equal(`${await page.getByTestId("face-out-shelves").count()} ${await page.getByTestId("face-out-switch").count()}`, "0 1", "the switch of a book on no list");
        await page.goto(`${WEB}/`);
        await page.getByTestId("greeting").waitFor();
        equal(await both("NONE", "Momo"), "spine cover", "Momo on the shelves after all of it");
        await context.close();

        // The same on a phone in German, light and dark, for the pictures.
        for (const theme of ["paper", "ember"]) {
          const { who: dora, context: small, page: its } = await shelfOf(`Dora${theme}`, { ...vault, books: vault.books.map((book) => (book.title === "Momo" ? { ...book, faceOut: true } : book)), prefs: { ...vault.prefs, theme, profileName: "Dora" } }, SAME);
          await its.waitForTimeout(1500);
          await on(its, `list_${FANTASY}`, "Momo").scrollIntoViewIfNeeded();
          await its.waitForTimeout(700);
          await shot(its, `face-out-per-shelf-${theme}`);
          await openBook(its, dora, "Momo");
          await its.getByTestId("face-out-shelves").scrollIntoViewIfNeeded();
          await its.evaluate(() => window.scrollBy(0, 220));
          await its.waitForTimeout(400);
          await shot(its, `face-out-switches-${theme}`);
          await small.close();
        }
      },
      () => sp0,
    );

    await test(
      "the note on the wall scrolls away with the page: nothing stands still in front of the shelves, on a phone and on a wide screen, on one's own shelf and on a friend's",
      async () => {
        const lea = account("Lea");
        await signUpByApi(lea);
        // Three times the books, so that there is something to scroll on a wide screen as well.
        const many = [0, 1000, 2000].flatMap((more) => showcase.books.map((book) => ({ ...book, id: book.id + more })));
        for (const [theme, options] of [["paper", SAME], ["ember", SAME], ["paper", { locale: "de-CH" }], ["ember", { locale: "de-CH" }]]) {
          const wide = options === SAME ? "" : "-wide";
          const { who, context, page: its } = await settled(`Strip${theme}${wide ? "wide" : ""}`, { ...dressed({ theme, festive: false }), books: many }, options);
          sp0 = its;
          await litUp(its);
          // The friend whose shelf is looked at has the same books.
          await rpc(lea.session.token, "shelfmark_publish", {
            p_library: { app: "shelfmark", v: 1, type: "library", library: { ownerId: lea.session.id, ownerName: "Lea", createdAt: 1, includesStatus: true, includesRatings: true, books: many.map((book) => ({ id: book.id, title: book.title, authors: book.authors, status: book.status ?? "NONE", pages: book.pageCount })) } },
          });
          await rpc(who.session.token, "shelfmark_add_friend", { p_code: (await rpc(lea.session.token, "shelfmark_hello")).code });
          for (const [where, path, ready] of [
            ["own", "/", "greeting"],
            ["friend", `/friends/library?id=${lea.session.id}`, "cover-shelf"],
          ]) {
            await its.goto(`${WEB}${path}`);
            await its.getByTestId(ready).first().waitFor();
            await until(() => its.evaluate(() => document.querySelector(".space").hasAttribute("data-live")), "the scene", 20);
            await its.waitForTimeout(900);
            /** Where the note and the bookcase are, and whether anything stands still over the wall while the page scrolls. */
            const places = () =>
              its.evaluate(() => {
                const top = (selector) => document.querySelector(selector).getBoundingClientRect().top;
                const still = Array.from(document.querySelectorAll("main#content *")).filter((element) => {
                  const { position, display, pointerEvents } = getComputedStyle(element);
                  if ((position !== "sticky" && position !== "fixed") || display === "none" || pointerEvents === "none" || element.closest(".page-action, .way-back, .save-state, dialog, .space-scene")) return false;
                  const box = element.getBoundingClientRect();
                  return box.width > 0 && box.height > 0 && box.top < 200;
                });
                return { note: top("main#content .wall-note"), shelves: top(".bookcase"), still: still.map((element) => element.className) };
              });
            const before = await places();
            assert(before.note < before.shelves, "the note hangs above the bookcase");
            // Half a shelf further on: as far as the first row of books is high.
            await its.evaluate((by) => window.scrollTo(0, by), before.shelves + 90);
            await its.waitForTimeout(900);
            const by = await its.evaluate(() => window.scrollY);
            assert(by > before.note + 60, `the page can be scrolled past the note: ${by}`);
            const after = await places();
            assert(Math.abs(before.note - after.note - by) < 1 && Math.abs(before.shelves - after.shelves - by) < 1, `note and shelves scroll by the same way: ${JSON.stringify([before, after, by])}`);
            equal(after.still.join(" "), "", `what stands still over the wall (${where})`);
            await shot(its, `note-scrolled-${where}${wide}-${theme}`);
          }
          await context.close();
        }
      },
      () => sp0,
    );
  }

  // ------------------------------------------------------------------------------
  console.log("\nBlocking and reporting");
  {
    const notice = (page, words) => page.locator(".toast").filter({ hasText: words });
    let bp = null;
    /** What a friend publishes of their shelf: a [review] of one book, and a [list] another one is on. */
    const shelfOf = (who, [review, list]) => ({
      app: "shelfmark",
      v: 1,
      type: "library",
      library: {
        ownerId: who.session.id,
        ownerName: who.name,
        createdAt: 1,
        includesStatus: true,
        includesRatings: true,
        books: [
          { id: 71, title: "Krabat", authors: "Otfried Preussler", review, rating: 1, status: "READ", available: true },
          { id: 72, title: "Momo", authors: "Michael Ende", status: "NONE", shelves: [list], available: true },
          { id: 73, title: "Emma", authors: "Jane Austen", status: "NONE", available: true },
        ],
      },
    });
    /** Two friends: [name] is signed in on a page and has a few books, [other] talks to the server and shares a shelf. */
    const twoFriends = async (name, other, options = {}, prefs = {}, words = ["Awful, and so are you.", "Losers"]) => {
      const [me, them] = [account(name), account(other)];
      await signUpByApi(me);
      await signUpByApi(them);
      const books = ["Heidi", "Dracula", "Walden", "Medea"].map((title, i) => ({ id: 900 + i, title, authors: "Somebody", addedAt: i + 1, updatedAt: i + 1 }));
      await rpc(me.session.token, "shelfmark_vault_push", { p_payload: { exportedAt: 1, books, shelves: [], links: [], quotes: [], prefs: { profileName: name, ...prefs } }, p_expected: 0 });
      await rpc(them.session.token, "shelfmark_publish", { p_library: shelfOf(them, words) });
      await rpc(them.session.token, "shelfmark_add_friend", { p_code: (await rpc(me.session.token, "shelfmark_hello")).code });
      const context = await newContext(options);
      const page = await context.newPage();
      bp = page;
      await signInOnPage(page, me);
      await page.getByTestId("greeting").waitFor();
      return { me, them, context, page };
    };
    const ask = (from, whom, book, title, note = "") => rpc(from.session.token, "shelfmark_loan_ask", { p_friend: whom.session.id, p_book: book, p_info: { title }, ...(note === "" ? {} : { p_note: note }) });
    /** Lets the server answer one of its functions as [answer] says, until the function that is given back is called. */
    const instead = async (page, name, answer) => {
      const url = `**/rest/v1/rpc/${name}`;
      await page.route(url, async (route) => {
        try {
          await answer(route);
        } catch {
          // The page has gone to another address in the meantime, and wants no answer any more.
        }
      });
      return () => page.unroute(url);
    };
    const OLD_SERVER = (route) => route.fulfill({ status: 404, contentType: "application/json", body: JSON.stringify({ code: "PGRST202", message: "Could not find the function in the schema cache" }) });

    await test(
      "somebody is blocked from the friends page or from their shelf: the friendship ends, their shelf goes, there is a new friend code, a book that is out stays a loan, and it can be taken back",
      async () => {
        const { me: ida, them: udo, context, page } = await twoFriends("Ida", "Udo");
        // Udo has a book of hers, and has asked for another one, with a note.
        const out = await ask(udo, ida, 900, "Heidi", "Now, please");
        await act(ida, out.id, "agree", { p_due: null });
        await act(ida, out.id, "hand");
        await act(udo, out.id, "receive");
        const open = await ask(udo, ida, 901, "Dracula", "Give it here");
        await page.goto(`${WEB}/friends`);
        const card = page.getByTestId("friend-card").filter({ hasText: "Udo" });
        await card.waitFor();
        equal(await page.getByTestId("blockedPeople").count(), 0, "a list of people while nobody is blocked");
        const code = (await rpc(ida.session.token, "shelfmark_hello")).code;
        const shown = async () => (await page.getByTestId("friend-code").innerText()).replace(/[^A-Z0-9]/g, "");
        equal(await shown(), code, "her friend code");

        // The menu: three things, by mouse and by keyboard. Escape closes it.
        const menu = card.getByTestId("friendMenu");
        equal(await menu.getAttribute("aria-label"), "More: Udo", "the name of the menu");
        await menu.click();
        equal(await menu.getAttribute("aria-expanded"), "true", "the button of the open menu");
        equal((await card.locator(".menu-item").allInnerTexts()).join(" "), "Remove Block Report", "what is in the menu");
        deepAudit(await audit(page), "the menu of a friend");
        await page.keyboard.press("Escape");
        equal(await card.locator(".menu").count(), 0, "the menu after Escape");

        // Blocking asks first, and says what follows.
        await fromFriendMenu(card, "friendBlock");
        const question = page.getByTestId("blockDialog");
        await question.waitFor();
        const words = await question.innerText();
        for (const part of ["Block Udo?", "Your connection ends, and Udo cannot connect with you again.", "You get a new friend code for that.", "Udo is not told.", "A book that is on loan stays on loan."]) assert(words.includes(part), `the question holds: ${part} (${words})`);
        deepAudit(await audit(page), "the question before blocking");
        await question.getByRole("button", { name: "Cancel" }).click();
        await question.waitFor({ state: "detached" });
        equal(await card.count(), 1, "Udo after saying no");
        // A server from before that does not know it, and one that cannot be reached: the question stays and says why.
        await fromFriendMenu(card, "friendBlock");
        let undo = await instead(page, "shelfmark_block", OLD_SERVER);
        await page.getByTestId("blockConfirm").click();
        await page.getByTestId("block-problem").waitFor();
        equal(await page.getByTestId("block-problem").innerText(), "The server is not ready for this version of the app yet.", "what is said about a server from before");
        await undo();
        undo = await instead(page, "shelfmark_block", (route) => route.abort());
        await page.getByTestId("blockConfirm").click();
        await until(async () => (await page.getByTestId("block-problem").innerText()) === "No connection to the server.", "what is said without a connection");
        await undo();
        // A look at the server that is on its way meanwhile still has him as a friend, and the old code.
        let release;
        const held = new Promise((resolve) => (release = resolve));
        let fetched;
        const asked = new Promise((resolve) => (fetched = resolve));
        undo = await instead(page, "shelfmark_sync", async (route) => {
          const response = await route.fetch();
          fetched();
          await held;
          await route.fulfill({ response });
        });
        await lookNow(page);
        await asked;
        await page.getByTestId("blockConfirm").click();
        await notice(page, "Udo is blocked.").waitFor();
        await question.waitFor({ state: "detached" });

        // The page is right at once: no friend, a new code, and whom she blocked.
        equal(await card.count(), 0, "Udo's card");
        const fresh = await shown();
        assert(fresh !== code && fresh.length === code.length, `a new friend code: ${code}, ${fresh}`);
        // What that look brings changes nothing of it any more.
        release();
        for (let i = 0; i < 10; i++) {
          equal(`${await card.count()} ${await shown()}`, `0 ${fresh}`, "Udo's card and her code while the look from before comes in");
          await page.waitForTimeout(80);
        }
        await undo();
        equal(fresh, (await rpc(ida.session.token, "shelfmark_hello")).code, "the code on the page is the one of the server");
        const list = page.getByTestId("blockedPeople");
        equal((await list.innerText()).replace(/\s*\n\s*/g, " | "), "BLOCKED | These people cannot connect with you. | Udo | Unblock", "the list at the end of the page");
        assert(await list.evaluate((slip) => slip.nextElementSibling.querySelector('[data-testid="rules-line"]') !== null && slip.nextElementSibling.nextElementSibling === null), "it stands at the end of the page, before the house rules");
        deepAudit(await audit(page), "the friends page with somebody blocked");
        await page.goto(`${WEB}/friends/library?id=${udo.session.id}`);
        await page.getByTestId("friend-library").waitFor();
        await page.waitForTimeout(800);
        equal(await page.locator(".bookcase").count(), 0, "Udo's shelf");
        equal(await page.getByTestId("friendMenu").count(), 0, "a menu for somebody who is no friend");
        // The question nobody answered is over and gone from her list, the book that is out stays a loan, and nothing Udo wrote is to be read.
        await page.goto(`${WEB}/friends/loans`);
        await page.getByTestId("loans-lent").locator(`[data-loan="${out.id}"][data-state="on_loan"]`).waitFor();
        equal(await page.locator(`[data-loan="${open.id}"]`).count(), 0, "a question of his that is over");
        assert((await page.getByTestId("loans-lent").innerText()).includes("Udo"), "his name on the loan that goes on");
        equal(`${await page.getByTestId("loan-note").count()} ${await page.getByTestId("friendReport").count()}`, "0 0", "words of his, and buttons to report them");
        // Neither can add the other. Udo is not told, Ida is.
        const refused = await rpc(udo.session.token, "shelfmark_add_friend", { p_code: fresh }).then(() => "", (error) => error.message);
        assert(refused.includes("unknown_code"), `what Udo gets for her new code: ${refused}`);
        const his = (await rpc(udo.session.token, "shelfmark_hello")).code;
        await page.goto(`${WEB}/friends`);
        await page.getByTestId("blockedPeople").waitFor();
        await page.getByTestId("add-friend").click();
        await page.getByTestId("friend-code-field").fill(his);
        const adding = page.getByTestId("add-friend-dialog");
        equal(await adding.getByTestId("rules-line").innerText(), "Among friends the house rules apply. Read the house rules", "the sentence about the house rules");
        equal(await adding.getByTestId("rulesLink").getAttribute("href"), "/rules", "where its link leads");
        await page.getByTestId("friend-code-add").click();
        await page.getByTestId("add-friend-dialog").getByRole("alert").waitFor();
        assert((await page.getByTestId("add-friend-dialog").innerText()).includes("You have blocked this person. Take that back first, further down on this page."), "why Udo cannot be added");
        await page.keyboard.press("Escape");

        // Taken back: it takes a code to be friends again.
        await page.getByTestId(`unblock_${udo.session.id}`).click();
        await notice(page, "Udo is no longer blocked. It takes a code to be friends again.").waitFor();
        await page.getByTestId("blockedPeople").waitFor({ state: "detached" });
        equal((await rpc(ida.session.token, "shelfmark_sync", { p_known: {} })).blocked.length, 0, "people she blocked, as the server has them");
        await page.getByTestId("add-friend").click();
        await page.getByTestId("friend-code-field").fill(his);
        await page.getByTestId("friend-code-add").click();
        await card.waitFor();

        // The same things stand on the card with the friend's name on their shelf. Blocked from there, the page leads back to the friends.
        await page.goto(`${WEB}/friends/library?id=${udo.session.id}`);
        await page.getByTestId("cover").first().waitFor();
        await fromFriendCard(page, "friendBlock");
        await page.getByTestId("blockConfirm").click();
        await page.waitForURL(`${WEB}/friends`);
        await page.getByTestId(`unblock_${udo.session.id}`).waitFor();
        await notice(page, "Udo is blocked.").waitFor();
        // Another window of hers has it from the server.
        const other = await context.newPage();
        await other.goto(`${WEB}/friends`);
        await other.getByTestId("blockedPeople").waitFor();
        await context.close();
      },
      () => bp,
    );

    await test(
      "a person, a review and a loan can be reported where words of the other side are to be read, with a reason, and blocked in the same go; what fails stays as it was filled in",
      async () => {
        const { me: eva, them: rolf, context, page } = await twoFriends("Eva", "Rolf");
        const sent = [];
        page.on("request", (request) => {
          if (/shelfmark_(report|block)$/.test(request.url())) sent.push([request.url().replace(/^.*shelfmark_/, ""), request.postDataJSON()]);
        });
        const reasons = ["abuse", "hate", "sexual", "spam", "impostor", "other"];
        const dialog = page.getByTestId("reportDialog");

        // The person, from the menu. Nothing is chosen at first, and without a reason nothing can be sent.
        await page.goto(`${WEB}/friends`);
        const card = page.getByTestId("friend-card");
        await card.waitFor();
        await fromFriendMenu(card, "friendReport");
        await dialog.waitFor();
        equal(await dialog.locator("h2").innerText(), "Report Rolf", "the title");
        equal((await dialog.getByRole("radio").allInnerTexts()).join(" | "), "Insults or harassment | Hate or threats | Sexual content | Spam or fraud | Pretends to be somebody else | Something else", "the reasons");
        for (const reason of reasons) equal(await page.getByTestId(`reportReason_${reason}`).isChecked(), false, `the reason ${reason} at first`);
        equal(await page.getByTestId("reportSend").isDisabled(), true, "the button without a reason");
        equal(await page.getByTestId("reportBlockToo").isChecked(), true, "blocking in the same go is proposed");
        assert((await dialog.innerText()).includes("Your report goes to the person who runs Shelfmark, together with what you see here. Rolf is not told."), "who reads it");
        equal(await page.getByTestId("reportWords").getAttribute("maxlength"), "1000", "how much can be written");
        deepAudit(await audit(page), "the dialog to report");
        await page.getByTestId("reportReason_spam").check();
        await page.getByTestId("reportWords").fill("  He sells things.  ");
        // A click beside it does not throw away what was written.
        await page.mouse.click(5, 5);
        await page.waitForTimeout(200);
        equal(await dialog.count(), 1, "the dialog after a click beside it");
        await page.getByTestId("reportBlockToo").uncheck();
        // The server cannot be reached: everything stays, with the reason why.
        let undo = await instead(page, "shelfmark_report", (route) => route.abort());
        await page.getByTestId("reportSend").click();
        await page.getByTestId("report-problem").waitFor();
        equal(`${await page.getByTestId("reportReason_spam").isChecked()} ${await page.getByTestId("reportWords").inputValue()} ${await page.getByTestId("reportBlockToo").isChecked()}`, "true   He sells things.   false", "what was filled in, after it failed");
        await undo();
        undo = await instead(page, "shelfmark_report", OLD_SERVER);
        await page.getByTestId("reportSend").click();
        await until(async () => (await page.getByTestId("report-problem").innerText()) === "The server is not ready for this version of the app yet.", "what is said about a server from before");
        await undo();
        sent.length = 0;
        await page.getByTestId("reportSend").click();
        await notice(page, "Thank you. We will look into it.").waitFor();
        await dialog.waitFor({ state: "detached" });
        equal(JSON.stringify(sent), JSON.stringify([["report", { p_person: rolf.session.id, p_reason: "spam", p_words: "He sells things." }]]), "what was sent");
        equal(await card.count(), 1, "Rolf is still a friend");

        // A book on his shelf: where there is a review, or the name of a list. Not where there are no words of his.
        await page.goto(`${WEB}/friends/library?id=${rolf.session.id}`);
        await page.getByTestId("cover").first().waitFor();
        const sheet = page.getByTestId("friend-book");
        const openHis = async (title) => {
          await page.locator(`.bookcase [aria-label^="${title}"]`).first().click();
          await sheet.waitFor();
        };
        const close = async () => {
          await page.keyboard.press("Escape");
          await sheet.waitFor({ state: "detached" });
        };
        await openHis("Emma");
        equal(await sheet.getByTestId("friendReport").count(), 0, "a button to report where he wrote nothing");
        await close();
        await openHis("Momo");
        equal(await sheet.getByTestId("friendReport").count(), 1, "a button to report the name of a list");
        await close();
        await openHis("Krabat");
        // It stands below what he thinks of the book.
        const [opinion, button] = await Promise.all([page.getByTestId("friend-opinion").boundingBox(), sheet.getByTestId("friendReport").boundingBox()]);
        assert(button.y >= opinion.y + opinion.height - 1, "the button stands below his opinion");
        await sheet.getByTestId("friendReport").click();
        await dialog.waitFor();
        equal(await dialog.locator("h2").innerText(), "Report “Krabat” on the shelf of Rolf", "the title for a book");
        await page.getByTestId("reportReason_abuse").check();
        // Escape closes the dialog and leaves the book open.
        await page.keyboard.press("Escape");
        await dialog.waitFor({ state: "detached" });
        equal(await sheet.count(), 1, "the book after the dialog was closed");

        // Loans. He asks for a book with a note: that can be reported, and blocking is proposed. A question of
        // hers without an answer has no words of his.
        const question = await ask(rolf, eva, 900, "Heidi", "Or else");
        const hers = await ask(eva, rolf, 73, "Emma", "Please");
        const loanAt = (id) => page.locator(`[data-testid="loan"][data-loan="${id}"]`);
        await page.goto(`${WEB}/friends/loans`);
        await loanAt(question.id).getByTestId("friendReport").waitFor();
        equal(await loanAt(hers.id).getByTestId("friendReport").count(), 0, "a button to report her own words");
        // It stands at the foot of the loan.
        assert(await loanAt(question.id).getByTestId("friendReport").evaluate((element) => element.closest('[data-testid="loan"]').lastElementChild === element), "the button stands at the foot of the loan");
        await loanAt(question.id).getByTestId("friendReport").click();
        await dialog.waitFor();
        equal(await dialog.locator("h2").innerText(), "Report the loan with Rolf", "the title for a loan");
        equal(await page.getByTestId("reportBlockToo").isChecked(), true, "the proposal for a question nobody answered");
        await page.keyboard.press("Escape");
        await dialog.waitFor({ state: "detached" });
        // He says no to hers, with a reason: those are words of his. "Somebody else got it" is a word of the server.
        await act(rolf, hers.id, "decline", { p_reason: "Not for you" });
        // And once the book is out, blocking is not proposed: they have to find a way to give it back.
        await act(eva, question.id, "agree", { p_due: null });
        await act(eva, question.id, "hand");
        await act(rolf, question.id, "receive");
        await lookUntilShown(page, loanAt(question.id).and(page.locator('[data-state="on_loan"]')), "the book is with Rolf");
        await loanAt(hers.id).getByTestId("friendReport").waitFor();
        await loanAt(question.id).getByTestId("friendReport").click();
        equal(await page.getByTestId("reportBlockToo").isChecked(), false, "the proposal while a book is out");
        await page.getByTestId("reportReason_hate").check();
        // The answer takes its time: the button waits with it, and a second press sends nothing.
        let release;
        const held = new Promise((resolve) => (release = resolve));
        undo = await instead(page, "shelfmark_report", async (route) => {
          await held;
          await route.continue();
        });
        sent.length = 0;
        await page.getByTestId("reportSend").click();
        await until(() => page.getByTestId("reportSend").isDisabled(), "the button waits");
        // Nor can it be called back: the dialog waits with it, however often Escape is pressed.
        for (let i = 0; i < 3; i++) await page.keyboard.press("Escape");
        await page.waitForTimeout(200);
        assert(await dialog.isVisible(), "the dialog while the report is on its way");
        release();
        await dialog.waitFor({ state: "detached" });
        await undo();
        equal(JSON.stringify(sent), JSON.stringify([["report", { p_person: rolf.session.id, p_reason: "hate", p_words: "", p_loan: question.id }]]), "what was sent about the loan");

        // The review, and Rolf is blocked in the same go: first the report, then the block. The block fails the first
        // time. The dialog says so, and pressed again it does not send the report a second time.
        await page.goto(`${WEB}/friends/library?id=${rolf.session.id}`);
        await page.getByTestId("cover").first().waitFor();
        await openHis("Krabat");
        await sheet.getByTestId("friendReport").click();
        await page.getByTestId("reportReason_abuse").check();
        undo = await instead(page, "shelfmark_block", (route) => route.abort());
        sent.length = 0;
        await page.getByTestId("reportSend").click();
        await page.getByTestId("report-problem").waitFor();
        await undo();
        await page.getByTestId("reportSend").click();
        await page.waitForURL(`${WEB}/friends`);
        await notice(page, "Rolf is blocked.").waitFor();
        await page.getByTestId(`unblock_${rolf.session.id}`).waitFor();
        equal(JSON.stringify(sent), JSON.stringify([["report", { p_person: rolf.session.id, p_reason: "abuse", p_words: "", p_book: 71 }], ["block", { p_person: rolf.session.id }], ["block", { p_person: rolf.session.id }]]), "what was sent about the review");
        await context.close();
      },
      () => bp,
    );

    await test(
      "whoever runs the server is told once when a report waits, and the friends page has a line about it; nobody else hears of any",
      async () => {
        const { context, page } = await twoFriends("Olga", "Pete");
        const line = page.getByTestId("reportsWaiting");
        const told = notice(page, "waiting");
        await page.goto(`${WEB}/friends`);
        await page.getByTestId("friend-card").waitFor();
        equal(`${await line.count()} ${await told.count()}`, "0 0", "what somebody who does not run the server is told");
        // The server says it to those in its table of operators alone. Here its answer is written for her.
        let waiting = 2;
        await context.route("**/rest/v1/rpc/shelfmark_sync", async (route) => {
          try {
            // Asked without the mark of the last answer: the server does not know of these reports, and would say that nothing is new.
            const response = await route.fetch({ postData: JSON.stringify({ ...route.request().postDataJSON(), p_tag: undefined }) });
            await route.fulfill({ response, json: { ...(await response.json()), reports: waiting } });
          } catch {
            // The page has gone to another address in the meantime, and wants no answer any more.
          }
        });
        await lookNow(page);
        await line.waitFor();
        equal(await line.innerText(), "2 reports are waiting. You find it in Supabase, table shelfmark.reports.", "the line on the friends page");
        assert(await line.evaluate((element) => document.querySelector('[data-testid="friends-page"] .paper-slip') === element), "it is the first slip on the page");
        await notice(page, "2 reports are waiting").waitFor();
        equal(await told.count(), 1, "notices about it");
        deepAudit(await audit(page), "the friends page of whoever runs the server");
        // On the shelf there is no line, and the same two are not told again, not after a reload either.
        await page.goto(`${WEB}/`);
        await page.getByTestId("greeting").waitFor();
        await lookNow(page);
        await page.waitForTimeout(900);
        equal(`${await line.count()} ${await told.count()}`, "0 0", "after they were told");
        // One more is news, and leads to the friends page.
        waiting = 3;
        await until(async () => {
          await lookNow(page);
          return (await notice(page, "3 reports are waiting").count()) === 1;
        }, "the third one is told");
        assert((await notice(page, "3 reports are waiting").innerText()).includes("You find it in Supabase, table shelfmark.reports."), "where they are found");
        await notice(page, "3 reports are waiting").click();
        await line.waitFor();
        equal(page.url(), `${WEB}/friends`, "where the notice leads");
        // All of them are dealt with: the line goes.
        waiting = 0;
        await until(async () => {
          await lookNow(page);
          return (await line.count()) === 0;
        }, "the line goes once none is left");
        await context.close();
      },
      () => bp,
    );

    await test(
      "blocking and reporting on a phone in German, light and dark: the menu, both dialogs and whom one has blocked",
      async () => {
        for (const theme of ["paper", "ember"]) {
          const { me, them, context, page } = await twoFriends(`Jana${theme}`, `Kurt${theme}`, SAME, { theme, profileName: "Jana" }, ["Grauenhaft, und du auch.", "Versager"]);
          await rpc(them.session.token, "shelfmark_hello", { p_name: "Kurt" });
          await ask(them, me, 902, "Walden", "Gib her, sonst passiert was.");
          await page.goto(`${WEB}/friends`);
          const card = page.getByTestId("friend-card");
          await card.waitFor();
          await page.locator(".toast").first().waitFor();
          await until(async () => (await page.locator(".toast").count()) === 0, "the news is over", 25);
          await card.scrollIntoViewIfNeeded();
          await card.getByTestId("friendMenu").click();
          equal((await card.locator(".menu-item").allInnerTexts()).join(" "), "Entfernen Blockieren Melden", "the menu in German");
          // All of it can be seen: nothing of it lies behind the card index.
          const [menu, nav] = await Promise.all([card.locator(".menu").boundingBox(), page.locator(".index-tab[data-on]").boundingBox()]);
          assert(menu.y >= 0 && menu.y + menu.height <= nav.y, `the menu above the card index: ${JSON.stringify([menu, nav])}`);
          await page.waitForTimeout(250);
          await shot(page, `friend-menu-${theme}`);
          await page.getByTestId("friendBlock").click();
          await page.waitForTimeout(400);
          await shot(page, `block-dialog-${theme}`);
          deepAudit(await audit(page), "the question before blocking, in German");
          await page.keyboard.press("Escape");
          await fromFriendMenu(card, "friendReport");
          await page.getByTestId("reportReason_abuse").check();
          await page.getByTestId("reportWords").fill("Er schreibt mir jeden Tag so etwas.");
          await page.waitForTimeout(400);
          await shot(page, `report-dialog-${theme}`);
          deepAudit(await audit(page), "the dialog to report, in German");
          await page.keyboard.press("Escape");
          // His words on a loan, and his shelf with the card that has his name on its tab.
          await page.goto(`${WEB}/friends/loans`);
          await page.getByTestId("friendReport").waitFor();
          await page.waitForTimeout(300);
          await shot(page, `report-loan-${theme}`);
          await page.goto(`${WEB}/friends/library?id=${them.session.id}`);
          await page.getByTestId("cover").first().waitFor();
          await page.waitForTimeout(1500);
          await cardUp(page);
          await page.waitForTimeout(400);
          await shot(page, `friend-library-card-${theme}`);
          deepAudit(await audit(page), "the card of a friend on their shelf");
          await cardDown(page);
          await page.locator('.bookcase [aria-label^="Krabat"]').first().click();
          await page.getByTestId("friend-book").getByTestId("friendReport").waitFor();
          await page.waitForTimeout(400);
          await shot(page, `report-review-${theme}`);
          await page.keyboard.press("Escape");
          await fromFriendCard(page, "friendBlock");
          await page.getByTestId("blockConfirm").click();
          await page.waitForURL(`${WEB}/friends`);
          await page.getByTestId("blockedPeople").waitFor();
          await until(async () => (await page.locator(".toast").count()) === 0, "the notice is over", 25);
          await page.getByTestId("blockedPeople").scrollIntoViewIfNeeded();
          await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
          await page.waitForTimeout(300);
          await shot(page, `blocked-people-${theme}`);
          deepAudit(await audit(page), "whom one has blocked, in German");
          await context.close();
        }
      },
      () => bp,
    );
  }

  await pageTests({ account, signUpByApi, signInOnPage, newContext, until, cardUp, search, lookNow, problems, shot });
  await paperTests({ account, signUpByApi, signInOnPage, newContext, shot, audit, deepAudit, until, lookNow, act, cardUp });
  await visitTests({ account, signUpByApi, signInOnPage, newContext, until, waitSaved, lookNow, addByHand, askToDelete });

  await benContext.close();
  await annaContext.close();
}

/** Turns what the audit found into a failure that names the page. */
function deepAudit(found, where) {
  if (found.length > 0) throw new Error(`Accessibility on ${where}:\n${found.join("\n")}`);
}

let failed = false;
try {
  await main();
} catch (error) {
  failed = true;
  console.error(`\nThe run could not be completed: ${error?.stack ?? error}`);
} finally {
  await browser?.close().catch(() => undefined);
  gateway?.close();
  stopAll();
}

const passed = results.filter((r) => r.ok).length;
const broken = results.filter((r) => !r.ok);
console.log(`\n${results.length} tests, ${passed} passed, ${broken.length} failed${leftOut > 0 ? `, ${leftOut} left out by --only` : ""}`);
if (problems.length > 0) {
  console.log(`\nThe browsers reported ${problems.length} error(s) of their own:`);
  for (const problem of Array.from(new Set(problems)).slice(0, 20)) console.log(`  ${problem}`);
}
process.exit(failed || broken.length > 0 || problems.length > 0 ? 1 : 0);
