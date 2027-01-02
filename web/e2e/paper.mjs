// The pages of paper: a book and its timer, the quotes, the friends and the loans (tools/render/reference/PAGES.md).
// What each of them does stands in the tests of run.mjs, which runs these as well. Here is what is new about them
// since they are things out of a library, and their pictures by day and by night, taken with the library all pictures
// of app and website are taken with.

import { readFileSync } from "node:fs";
import { WEB, assert, equal, rpc, test, untilVault, vaultOf } from "./lib.mjs";

const SHOWCASE = JSON.parse(readFileSync(new URL("../../tools/render/reference/showcase-pages.json", import.meta.url), "utf8"));
/** The clock of all pictures. */
const NOW = new Date("2026-12-26T14:49:00Z");
const day = (text) => Math.round(Date.parse(`${text}T00:00:00Z`) / 86_400_000);
const DUNE = 2;

/** [tools] are those of run.mjs: accounts, browsers, pictures, and what looks at the pages for whoever cannot see them. */
export async function paperTests(tools) {
  const { account, signUpByApi, signInOnPage, newContext, shot, audit, deepAudit, until, lookNow, act, cardUp } = tools;
  console.log("\nThe pages of paper");
  let open = null;

  /** Somebody with a [vault] of their own, signed in on a page. */
  const reader = async (name, vault, options = {}, before) => {
    const who = account(name);
    await signUpByApi(who);
    const { prefs, ...rest } = vault;
    await rpc(who.session.token, "shelfmark_vault_push", { p_payload: { exportedAt: 1, books: [], shelves: [], links: [], quotes: [], ...rest, prefs: { profileName: name, ...prefs } }, p_expected: 0 });
    await before?.(who);
    const context = await newContext(options);
    const page = await context.newPage();
    open = page;
    await signInOnPage(page, who);
    await page.locator('[data-testid="greeting"], [data-testid="empty-library"]').first().waitFor();
    return { who, context, page };
  };
  const befriend = async (one, other) => rpc(one.session.token, "shelfmark_add_friend", { p_code: (await rpc(other.session.token, "shelfmark_hello")).code });
  /** A book that is out: [from] lends it [to] somebody, who has it now, and wants it back by a day, or by none. */
  const lend = async (from, to, book, title, dueOn) => {
    const loan = await rpc(to.session.token, "shelfmark_loan_ask", { p_friend: from.session.id, p_book: book, p_info: { title } });
    await act(from, loan.id, "agree", { p_due: dueOn });
    await act(from, loan.id, "hand");
    await act(to, loan.id, "receive");
    return loan;
  };
  /** The pictures of the papers and the typefaces are there, and nothing moves any more. */
  const settled = async (page) => {
    await page.evaluate(() => document.fonts.ready);
    await page.waitForLoadState("networkidle").catch(() => undefined);
    await until(async () => (await page.locator(".toast").count()) === 0, "nothing is said in passing any more", 25);
    await page.waitForTimeout(400);
  };
  /** Where something is on the page, in whole pixels: left, top, width, height. */
  const placeOf = (locator) =>
    locator.evaluate((element) => {
      const { left, top, width, height } = element.getBoundingClientRect();
      return [left, top + window.scrollY, width, height].map(Math.round).join(" ");
    });

  await test(
    "the pages of paper by day and by night, on a phone and in a wide window, with the library of the reference: they lie where the approved pictures have them",
    async () => {
      for (const theme of ["paper", "ember"]) {
        const [anna, jonas] = [account(`Anna${theme}`), account(`Jonas${theme}`)];
        const loans = [];
        const { who, context, page } = await reader(`Ivy${theme}`, { ...SHOWCASE, prefs: { ...SHOWCASE.prefs, theme, festive: false } }, { viewport: { width: 360, height: 780 }, deviceScaleFactor: 3, locale: "de-CH" }, async (ivy) => {
          for (const [friend, name] of [[anna, "Anna"], [jonas, "Jonas"]]) {
            await signUpByApi(friend, name);
            const books = Array.from({ length: name === "Anna" ? 48 : 131 }, (_, i) => ({ id: i + 1, title: SHOWCASE.books[i % 48].title, authors: SHOWCASE.books[i % 48].authors, available: true }));
            await rpc(friend.session.token, "shelfmark_publish", { p_library: { app: "shelfmark", v: 1, type: "library", library: { ownerId: friend.session.id, ownerName: name, createdAt: 1, includesStatus: false, includesRatings: false, books } } });
            await befriend(friend, ivy);
          }
          loans.push(await lend(jonas, ivy, 42, "Stiller", day("2026-12-23")), await lend(ivy, anna, 10, "Babel", day("2027-01-14")));
        });
        // The friends, the code and the loans of the pictures are older than this test.
        const since = { Anna: Date.parse("2026-05-03T10:00:00Z"), Jonas: Date.parse("2026-11-08T10:00:00Z") };
        const handed = { [loans[0].id]: Date.parse("2026-11-25T10:00:00Z"), [loans[1].id]: Date.parse("2026-12-10T10:00:00Z") };
        await context.route("**/rest/v1/rpc/shelfmark_sync", async (route) => {
          try {
            // Without the mark of the last answer, or the server only says that nothing is new.
            const response = await route.fetch({ postData: JSON.stringify({ ...route.request().postDataJSON(), p_tag: undefined }) });
            const answer = await response.json();
            for (const friend of answer.friends) friend.since = since[friend.name];
            for (const loan of answer.loans) loan.receivedAt = handed[loan.id];
            await route.fulfill({ response, json: { ...answer, code: "K7PQM3XTRA" } });
          } catch {
            // The page has gone to another address in the meantime, and wants no answer any more.
          }
        });
        await page.clock.setFixedTime(NOW);

        const pages = [
          ["book", `/book?id=${DUNE}`],
          ["book-reading", `/book?id=${DUNE}`, "tab-reading"],
          ["book-notes", `/book?id=${DUNE}`, "tab-notes"],
          ["book-quotes", "/book?id=21", "tab-quotes"],
          ["quotes", "/quotes"],
          ["friends", "/friends"],
          ["loans", "/friends/loans"],
          ["timer", `/book/timer?id=${DUNE}`],
        ];
        const timer = `shelfmark.timer.${who.session.id}`;
        for (const [name, path, tab] of pages) {
          if (name === "timer") {
            await page.evaluate(([key, book, now]) => localStorage.setItem(key, JSON.stringify({ bookId: book, runningSince: now - 1524_000, accumulatedSeconds: 0, startedAt: now - 1524_000, startPage: 301 })), [timer, DUNE, NOW.getTime()]);
          }
          await page.goto(`${WEB}${path}`);
          await page.locator(".scene-page").waitFor();
          if (tab) await page.getByTestId(tab).click();
          await settled(page);
          await shot(page, `paper-${name}-${theme}`);
          deepAudit(await audit(page), `${name}, ${theme}, on a phone`);

          if (name === "book") {
            // The upper edge of the page lies 44 below the line the pictures have for the status bar. Without one that line is 12 below the edge of the window.
            equal(await placeOf(page.getByTestId("tab-overview")), "60 21 68 36", "the open tab");
            equal(await placeOf(page.getByTestId("tab-notes")), "273 26 68 30", "a closed tab");
            equal(await placeOf(page.getByTestId("book-cover")), "58 72 98 147", "the plate");
            const title = await page.getByTestId("book-title").evaluate((h1) => `${getComputedStyle(h1).fontSize} ${Math.round(h1.getBoundingClientRect().left)}`);
            equal(title, "40px 170", "the title beside it");
            // From here on down every part of the page begins where the approved picture has it, 16 higher for the status bar.
            const tops = await page.locator('[data-testid="book-overview"] .small-heading').evaluateAll((all) => all.slice(0, 6).map((heading) => [heading.textContent, Math.round(heading.getBoundingClientRect().top + window.scrollY)]));
            for (const [heading, top] of [["Liste", 242], ["Fortschritt", 340], ["Bewertung", 432], ["Rezension", 502], ["Begonnen", 618], ["Cover zeigen", 698]]) {
              const found = tops.find(([words]) => words === heading);
              assert(found && Math.abs(found[1] - top) <= 2, `where "${heading}" stands: ${JSON.stringify(tops)}, and ${top} in the picture`);
            }
          }
          if (name === "quotes") {
            const pens = await page.locator('[data-testid="quote-card"] .cutting-flag').evaluateAll((flags) => flags.map((flag) => flag.style.getPropertyValue("--flag")));
            equal(pens.length, 4, "cuttings");
            equal(new Set(pens).size, 4, `flags in four colours: ${pens}`);
            // The number of the page and the name of the book stand on one line.
            const heads = await page.locator(".running-head").evaluateAll((all) => all.map((head) => Array.from(head.children, (part) => part.getBoundingClientRect()).map((box) => box.top + box.height / 2)));
            for (const [number, book] of heads) assert(Math.abs(number - book) < 3, `the running heads: ${JSON.stringify(heads)}`);
            // 318 to 326 wide on this phone, however it is turned.
            for (const cutting of await page.getByTestId("quote-card").all()) {
              const wide = await cutting.evaluate((element) => element.offsetWidth);
              assert(wide >= 318 && wide <= 326, `the width of a cutting: ${wide}`);
            }
          }
          if (name === "friends") {
            const cards = await page.getByTestId("friend-card").evaluateAll((all) => all.map((card) => [card.offsetHeight, card.innerText.replace(/\s*\n\s*/g, " ")].join(" ")));
            equal(cards.join(" | "), "66 Anna 48 Bücher SEIT MAI 2026 | 66 Jonas 131 Bücher SEIT NOV 2026", "the cards of the friends");
            equal(await page.getByTestId("friend-code").innerText(), "K7PQM-3XTRA", "the code on one's own card");
            equal(await page.locator(".loan-pocket .due-slip-lines").evaluate((slip) => slip.textContent), "BuchBeiZurück bisStillermir23. Dez. 2026BabelAnna14. Jan. 2027", "what stands on the due date slip");
            equal(await page.locator(".pocket").evaluate((pocket) => pocket.textContent), "Ausleihen1 Buch bei dir, 1 bei Freunden", "what stands on the pocket");
          }
          if (name === "loans") {
            equal((await page.getByTestId("loan-due").allInnerTexts()).join(" | "), "Zurück bis 14. JAN. 2027 | War am 23. DEZ. 2026 fällig", "the days on the slips of the loans");
          }
          if (name === "timer") equal(await page.getByTestId("timer-clock").innerText(), "00:25:24", "the time in its frame");

          await page.setViewportSize({ width: 1440, height: 900 });
          await settled(page);
          await shot(page, `paper-${name}-${theme}-wide`, { scale: "css" });
          deepAudit(await audit(page), `${name}, ${theme}, in a wide window`);
          await page.setViewportSize({ width: 360, height: 780 });
        }
        await context.close();
      }
    },
    () => open,
  );

  await test(
    "a quote is cut out of the page it stood on: found from the card of the page, handed on, thrown away, and it leads to its book",
    async () => {
      const { who, context, page } = await reader("Quinn", SHOWCASE);
      await context.grantPermissions(["clipboard-read", "clipboard-write"], { origin: WEB });
      await page.goto(`${WEB}/quotes`);
      const cards = page.getByTestId("quote-card");
      const books = () => cards.locator(".running-head-book").allTextContents();
      await cards.nth(3).waitFor();
      equal((await books()).join(" | "), "Der Prozess · Franz Kafka | Wuthering Heights · Emily Brontë | Moby-Dick · Herman Melville | Die Verwandlung · Franz Kafka", "the cuttings, the latest first");
      // The number of a page stands at its outer side: odd pages are the right-hand ones.
      equal((await cards.locator(".running-head").evaluateAll((all) => all.map((head) => `${head.querySelector(".running-head-page").textContent} ${head.dataset.side}`))).join(" | "), "7 right | 82 left | 61 right | 5 right", "the numbers of the pages");
      equal(await cards.first().locator('.scrap:not([aria-hidden="true"])').count(), 0, "scraps of the lines around it that are read aloud");
      // In a wide window they lie in columns, filled one after the other.
      equal(await page.locator(".cuttings-column").count(), 3, "columns in a wide window");

      // Searching is on the card of the page. While the card is down a slip says what is searched for.
      await cardUp(page);
      await page.getByTestId("quote-search").fill("franz kafka gregor");
      await page.keyboard.press("Enter");
      await page.locator(".index-card-inside").waitFor({ state: "detached" });
      const note = page.getByTestId("quotes-searched");
      assert((await note.innerText()).replace(/\s+/g, " ").includes("franz kafka gregor") && (await note.innerText()).includes("1 quote"), `the slip about the search: ${await note.innerText()}`);
      equal((await books()).join(), "Die Verwandlung · Franz Kafka", "what was found");
      await page.getByTestId("quotes-search-clear").click();
      await note.waitFor({ state: "detached" });
      equal(await cards.count(), 4, "cuttings once the search is over");

      // What can be done with one of them is behind its three dots.
      const first = cards.first();
      await first.getByTestId("quote-menu").click();
      equal((await first.locator(".menu-item").allInnerTexts()).join(", "), "Edit, Open the book, Share, Delete", "what can be done with a quote");
      deepAudit(await audit(page), "the menu of a quote");
      // A browser that cannot hand on anything has it copied.
      await page.evaluate(() => Object.defineProperty(navigator, "share", { value: undefined, configurable: true }));
      await first.getByTestId("quote-share").click();
      await page.locator(".toast").filter({ hasText: "Quote copied" }).waitFor();
      const copied = await page.evaluate(() => navigator.clipboard.readText());
      assert(copied.includes("Jemand musste Josef K. verleumdet haben") && copied.endsWith("Franz Kafka, Der Prozess"), `what was copied: ${copied}`);
      await first.getByTestId("quote-menu").click();
      await first.getByTestId("quote-remove").click();
      await page.getByTestId("confirm").click();
      await until(async () => (await cards.count()) === 3, "the cutting is gone");
      equal((await untilVault(who, (v) => v.quotes.length === 3, "one quote less")).quotes.some((quote) => quote.bookId === 21), false, "the quote that was deleted");
      await cards.first().getByTestId("quote-menu").click();
      await cards.first().getByTestId("quote-open-book").click();
      await page.getByTestId("book-page").waitFor();
      equal(page.url(), `${WEB}/book?id=27`, "where the quote from Wuthering Heights leads");
      await context.close();

      // Without a book there is nothing to cut a quote out of: the highlighter cannot be pressed, and says why.
      const empty = await reader("Quade", {});
      await empty.page.goto(`${WEB}/quotes`);
      await empty.page.getByTestId("add-quote").waitFor();
      equal(`${await empty.page.getByTestId("add-quote").isDisabled()} ${await empty.page.getByTestId("add-quote").getAttribute("title")}`, "true Add a book first", "the highlighter in a library without books");
      deepAudit(await audit(empty.page), "the quotes of a library without books");
      await empty.context.close();
    },
    () => open,
  );

  await test(
    "the pocket on the friends page holds the due date slip: four loans at most, the nearest day first, what is late in red, and on a flag what waits for an answer",
    async () => {
      const today = Math.floor(Date.now() / 86_400_000);
      const [max, nil] = [account("Max"), account("Nil")];
      const loans = {};
      const { who, context, page } = await reader("Ines", { books: [{ id: 1, title: "Momo", addedAt: 1 }, { id: 2, title: "Krabat", addedAt: 2 }, { id: 3, title: "Heidi", addedAt: 3 }, { id: 4, title: "Emma", addedAt: 4 }] }, {}, async (ines) => {
        for (const friend of [max, nil]) {
          await signUpByApi(friend, friend === nil ? "" : friend.name);
          await befriend(friend, ines);
        }
      });
      const pocket = page.getByTestId("open-loans");
      const lines = async () => {
        const cells = await page.locator(".due-slip-lines").evaluate((slip) => Array.from(slip.children).filter((cell) => !cell.matches(".due-slip-head, .due-slip-rest")).map((cell) => cell.innerText.trim()));
        return Array.from({ length: cells.length / 3 }, (_, i) => cells.slice(3 * i, 3 * i + 3).join(", ")).join(" | ");
      };
      await page.goto(`${WEB}/friends`);
      await page.getByTestId("friend-card").nth(1).waitFor();
      equal(await pocket.innerText(), "LOANS\nNothing lent, nothing borrowed", "an empty pocket");
      equal(await page.locator(".due-slip").count(), 0, "slips in an empty pocket");

      loans.momo = await lend(who, max, 1, "Momo", today + 20);
      loans.krabat = await lend(who, nil, 2, "Krabat", null);
      loans.heidi = await lend(who, max, 3, "Heidi", today - 1);
      loans.tschick = await lend(max, who, 9, "Tschick", today + 3);
      loans.stiller = await lend(max, who, 10, "Stiller", today + 40);
      const stamp = (offset) => {
        const at = new Date((today + offset) * 86_400_000);
        return `${at.getUTCDate()} ${"JAN FEB MAR APR MAY JUN JUL AUG SEP OCT NOV DEC".split(" ")[at.getUTCMonth()]} ${at.getUTCFullYear()}`;
      };
      await until(async () => {
        await lookNow(page);
        return (await page.locator(".loan-pocket").getAttribute("data-lines")) === "4";
      }, "four of the five loans on the slip", 20);
      equal(await lines(), `Heidi, Max, ${stamp(-1)} | Tschick, me, ${stamp(3)} | Momo, Max, ${stamp(20)} | Stiller, me, ${stamp(40)}`, "the slip, the nearest day first");
      equal(await page.locator(".due-slip .stamp-red:not(.due-slip-late)").innerText(), stamp(-1), "the one day in red");
      equal(await page.locator(".due-slip-late").innerText(), "OVERDUE", "the stamp across the slip");
      equal(await page.locator(".pocket-inside").innerText(), "2 books with you, 3 with friends", "the sum on the pocket");
      // A screen reader hears the same in sentences, not as a table without heads.
      const heard = await pocket.evaluate((link) => document.getElementById(link.getAttribute("aria-describedby")).textContent);
      assert(heard.startsWith("“Heidi” for Max: Was due back on ") && heard.includes("“Tschick” from Max: Back by "), `what a screen reader hears: ${heard}`);
      // The one without a day comes on once there is room for it, with a dash. Nobody gave a name for Nil.
      await act(max, loans.heidi.id, "give_back");
      await act(who, loans.heidi.id, "take_back");
      await until(async () => {
        await lookNow(page);
        return (await page.locator(".due-slip-lines").innerText()).includes("Krabat");
      }, "the loan without a day", 20);
      equal(await lines(), `Tschick, me, ${stamp(3)} | Momo, Max, ${stamp(20)} | Stiller, me, ${stamp(40)} | Krabat, Someone, `, "the slip once nothing is late any more");
      equal(await page.locator(".due-slip-dash").count(), 1, "dashes for a loan without a day");
      equal(await page.locator(".due-slip-late").count(), 0, "stamps across a slip on which nothing is late");
      equal(await page.getByTestId("loans-waiting").count(), 0, "flags while nothing waits");
      await rpc(max.session.token, "shelfmark_loan_ask", { p_friend: who.session.id, p_book: 4, p_info: { title: "Emma" } });
      await until(async () => {
        await lookNow(page);
        return (await page.locator(".count-flag").count()) === 1;
      }, "a flag for the question", 20);
      equal(await page.locator(".count-flag").innerText(), "1", "the number on the flag");
      deepAudit(await audit(page), "the friends page with a full pocket");
      await page.waitForTimeout(300);
      await shot(page, "paper-pocket");
      await pocket.click();
      await page.getByTestId("loans-page").waitFor();
      // Two dividers with one slip each stand beside each other, one with more of them goes across.
      const lefts = await page.locator(".loan-sections > section").evaluateAll((all) => all.map((section) => `${section.dataset.testid} ${section.querySelectorAll('[data-testid="loan-card"]').length} ${Math.round(section.offsetWidth / 100)}`));
      equal(lefts.join(" | "), "loans-todo 1 4 | loans-lent 2 8 | loans-borrowed 2 8 | loans-past 1 4", "the dividers, how many slips each has, and how wide it is");
      await context.close();
    },
    () => open,
  );

  await test(
    "a book lies open: its status can be taken back, its days are stamps to write anew, a tap on its pages logs a session, and a wide window has both pages",
    async () => {
      const long = "A sentence that goes on for a while and says little. ".repeat(12).trim();
      const { who, context, page } = await reader("Isa", { ...SHOWCASE, books: SHOWCASE.books.map((book) => (book.id === 10 ? { ...book, description: long } : book)) }, { viewport: { width: 360, height: 780 } });
      const dune = () => vaultOf(who).then(({ vault }) => vault.books.find((book) => book.id === DUNE));
      await page.goto(`${WEB}/book?id=${DUNE}`);
      await page.getByTestId("book-page").waitFor();
      equal((await page.getByRole("tab").evaluateAll((all) => all.map((tab) => tab.getAttribute("aria-label") ?? tab.textContent))).join(", "), "Overview, Reading, Quotes, Notes (2)", "the four tabs, with what is behind them");
      equal(await page.getByTestId("ex-libris").innerText().then((words) => words.replace(/\s+/g, " ")), "EX LIBRIS Ivy", "whose book it is");

      // One tap on a list finishes a book, or starts it again. For a moment that can be taken back.
      const before = await dune();
      await page.getByTestId("status-READ").click();
      await untilVault(who, (v) => v.books.find((book) => book.id === DUNE).status === "READ", "Dune finished by a tap");
      const said = page.locator(".toast").filter({ hasText: "Moved to “Read”." });
      await said.getByTestId("notice-action").click();
      const back = (await untilVault(who, (v) => v.books.find((book) => book.id === DUNE).status === "READING", "the tap taken back")).books.find((book) => book.id === DUNE);
      equal(["currentPage", "startedOn", "finishedOn", "readCount"].map((key) => back[key]).join(), ["currentPage", "startedOn", "finishedOn", "readCount"].map((key) => before[key]).join(), "what the status had changed with it");

      // The day it was begun is a stamp. The field for it lies over it, and shows itself to whoever writes in it.
      const started = page.getByTestId("started-on");
      const place = page.locator(".stamped-day-place").first();
      equal(await page.getByLabel("Started").getAttribute("data-testid"), "started-on", "the name of the field");
      equal(await place.locator(".stamp").innerText(), "5 DEC 2026", "the day as a stamp");
      equal(await started.evaluate((field) => getComputedStyle(field).opacity), "0", "the field while nobody writes in it");
      await page.getByTestId("review").focus();
      await page.keyboard.press("Tab");
      equal(await page.evaluate(() => document.activeElement.dataset.testid), "started-on", "where the keyboard goes after the review");
      equal(`${await started.evaluate((field) => getComputedStyle(field).opacity)} ${await place.locator(".stamp").evaluate((stamp) => getComputedStyle(stamp).visibility)}`, "1 hidden", "the field and the stamp while it is written in");
      await started.fill("2026-12-01");
      await untilVault(who, (v) => v.books.find((book) => book.id === DUNE).startedOn === day("2026-12-01"), "the new day");
      await started.blur();
      equal(await place.locator(".stamp").innerText(), "1 DEC 2026", "the new stamp, once it is written");
      equal(await page.getByTestId("finished-on").count(), 0, "a day it was finished, while it is being read");

      // A tap on the pages that are read writes down how much further one got.
      equal((await page.getByTestId("log-session").innerText()).replace(/\s+/g, " "), "Page 301 of 896 33 % Log session", "the bar of the pages");
      await page.getByTestId("log-session").click();
      await page.getByTestId("session-dialog").waitFor();
      equal(await page.getByTestId("session-from").inputValue(), "301", "where the session begins");
      await page.keyboard.press("Escape");

      // The sessions are a table. Each can be struck out, after a question.
      await page.getByTestId("tab-reading").click();
      const sittings = page.getByTestId("session-row");
      equal(await sittings.count(), 6, "sessions with Dune");
      assert((await sittings.first().innerText()).replace(/\s+/g, " ").includes("264 to 301 37 pages 40 min"), `the latest session: ${await sittings.first().innerText()}`);
      assert(/^About .+ left$/.test(await page.getByTestId("time-left").innerText()), "how long the rest will take");
      await sittings.first().getByTestId("session-delete").click();
      await page.getByTestId("confirm").click();
      await until(async () => (await sittings.count()) === 5, "a session less");

      // A quote is marked on the page itself, and a note is a slip stuck into it. Both are opened with a tap.
      await page.getByTestId("tab-quotes").click();
      await page.getByTestId("add-quote").click();
      await page.getByTestId("quote-text").fill("Fear is the mind-killer.");
      await page.getByTestId("quote-page").fill("12");
      await page.getByTestId("quote-save").click();
      await page.getByTestId("quote-row").waitFor();
      equal(await page.getByTestId("quote-row").locator(".marked").innerText(), "Fear is the mind-killer.", "the marked passage");
      equal(await page.getByRole("tab", { name: "Quotes (1)" }).count(), 1, "the number on the tab");
      await page.getByTestId("tab-notes").click();
      equal(await page.getByTestId("note-row").count(), 2, "slips stuck into the book");
      await page.getByTestId("note-row").first().click();
      equal(await page.getByTestId("note-text").inputValue(), "Karte vorne im Buch benutzen!", "the latest note, to be changed");
      await page.keyboard.press("Escape");

      // A long blurb is cut, and the word that shows the rest is only there when there is a rest.
      equal(await page.getByTestId("blurb-more").count(), 0, "a way to see more of nothing");
      await page.goto(`${WEB}/book?id=10`);
      const blurb = page.getByTestId("blurb");
      await blurb.waitFor();
      const cut = await blurb.evaluate((text) => text.clientHeight);
      await page.getByTestId("blurb-more").click();
      assert((await blurb.evaluate((text) => text.clientHeight)) > 1.5 * cut, "the whole blurb is longer");
      equal(await page.getByTestId("blurb-more").count(), 0, "the word once everything is shown");

      // In a wide window both pages are there, and what is on the second one stands beside the first.
      await page.setViewportSize({ width: 1440, height: 900 });
      await page.goto(`${WEB}/book?id=${DUNE}`);
      await page.getByTestId("book-page").waitFor();
      const beside = () => page.locator(".two-pages").evaluate((pages) => Array.from(pages.children).map((one) => Math.round(one.getBoundingClientRect().left)));
      equal((await beside()).join(), "242,764", "where the two pages begin");
      equal(await page.locator(".two-pages > :last-child .small-heading").first().innerText(), "SHOW THE COVER", "what the right page begins with");
      await page.getByTestId("tab-notes").click();
      equal((await page.locator(".two-pages > *").evaluateAll((all) => all.map((one) => one.querySelectorAll("button").length))).join(), "2,1", "the blank slip and the notes, the left page first");
      // In one that is not wide enough for both there is the right one, as on a phone.
      await page.setViewportSize({ width: 900, height: 800 });
      await until(async () => (await page.locator(".two-pages > *").count()) === 1, "one page in a narrower window");
      await context.close();
    },
    () => open,
  );

  await test(
    "the timer asks before it drops the time it holds for another book",
    async () => {
      const { who, context, page } = await reader("Timo", SHOWCASE);
      const clock = () => page.getByTestId("timer-clock").innerText();
      const kept = () => page.evaluate((key) => JSON.parse(localStorage.getItem(key))?.bookId, `shelfmark.timer.${who.session.id}`);
      await page.goto(`${WEB}/book/timer?id=${DUNE}`);
      await page.getByTestId("timer-toggle").click();
      await until(async () => (await clock()) >= "00:00:01", "the clock counts for Dune");
      await page.goto(`${WEB}/book/timer?id=10`);
      await page.getByTestId("timer-line").waitFor();
      await page.getByTestId("timer-toggle").click();
      const question = page.locator("dialog[open]");
      assert(/The timer is at 00:0\d:\d\d for “Dune”\./.test(await question.innerText()), `what is asked: ${await question.innerText()}`);
      deepAudit(await audit(page), "the question before a timer is dropped");
      await question.getByRole("button", { name: "Cancel" }).click();
      equal(`${await clock()} ${await kept()}`, `00:00:00 ${DUNE}`, "the clock here and the book the timer is for, after a no");
      await page.getByTestId("timer-toggle").click();
      await page.getByTestId("confirm").click();
      await until(async () => (await clock()) >= "00:00:01", "the clock counts here");
      equal(await kept(), 10, "the book the timer is for now");
      await context.close();
    },
    () => open,
  );

  await test(
    "on a narrow phone, with letters twice as large and with names that do not end, nothing on the pages of paper is wider than the page",
    async () => {
      const max = account("Maximiliane");
      const title = "Donaudampfschifffahrtsgesellschaftskapitänsmützenabzeichen";
      const books = [
        { id: 1, title, subtitle: "Ein Untertitel, der auch nicht gerade kurz ist", authors: "Hubertus Freiherr von Hinterwaldhausen, Kunigunde Unterwaldhausen", pageCount: 1200, status: "READING", currentPage: 800, format: "HARDCOVER", language: "de", startedOn: day("2026-01-01"), publisher: "Verlagsgesellschaft Oberunterwaldhausen", addedAt: 1 },
        { id: 2, title: "Emma", authors: "Jane Austen", addedAt: 2, lentTo: "Tante Rosmarie Oberunterwaldhausen", lentSince: day("2026-11-01") },
      ];
      const shelves = [{ id: 11, name: "Bücher, die ich unbedingt noch vor dem Sommer lesen will", position: 0, createdAt: 1 }];
      const vault = { books, shelves, links: [{ bookId: 1, shelfId: 11 }], quotes: [{ id: 1, bookId: 1, page: 1199, text: `${title} und noch ein paar Worte dazu.`, note: "Atemberaubend!", createdAt: 1 }], sessions: [{ id: 1, bookId: 1, startedAt: 1, startPage: 0, endPage: 800, minutes: 1290 }], notes: [{ id: 1, bookId: 1, title, text: title, createdAt: 1 }] };
      const { context, page } = await reader("Hildegard", { ...vault, prefs: { profileName: "Hildegard Zurbriggen-Aebischer von Oberunterwaldhausen" } }, { viewport: { width: 320, height: 640 }, locale: "de-CH" }, async (hildegard) => {
        await signUpByApi(max, "Maximiliane von und zu Hohenstaufen-Oberwil");
        await befriend(max, hildegard);
        await lend(hildegard, max, 1, title, day("2026-01-01"));
      });
      for (const letters of ["100%", "200%"]) {
        await context.addInitScript((size) => document.addEventListener("DOMContentLoaded", () => (document.documentElement.style.fontSize = size)), letters);
        for (const [path, ...tabs] of [["/book?id=1", "tab-reading", "tab-quotes", "tab-notes"], ["/book?id=2"], ["/book/timer?id=1"], ["/quotes"], ["/friends"], ["/friends/loans"]]) {
          await page.goto(`${WEB}${path}`);
          await page.locator(".scene-page").waitFor();
          await page.waitForTimeout(250);
          deepAudit(await audit(page), `${path} on a narrow phone, with letters of ${letters}`);
          for (const tab of tabs) {
            await page.getByTestId(tab).click();
            deepAudit(await audit(page), `${path}, ${tab}, on a narrow phone, with letters of ${letters}`);
          }
        }
      }
      // A title gets smaller before one of its words is broken, and this one is longer than any size allows.
      await page.goto(`${WEB}/book?id=2`);
      equal(await page.getByTestId("book-title").evaluate((h1) => h1.style.hyphens), "manual", "a short title stays whole");
      await page.goto(`${WEB}/book?id=1`);
      equal(await page.getByTestId("book-title").evaluate((h1) => h1.style.hyphens), "", "one that fits in no size is parted");
      await context.close();
    },
    () => open,
  );
}
