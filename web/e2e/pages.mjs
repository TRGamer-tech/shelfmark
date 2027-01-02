// What the pages do when something does not go as it should: when a page is left with something in it that is not saved, when
// there is no connection, when something breaks. And what they say to whoever goes through them with the keyboard or hears them.

import { readFileSync, readdirSync } from "node:fs";
import { brotliCompressSync } from "node:zlib";
import { KEY, SERVER, WEB, WEB_DIR, assert, equal, rpc, test, untilVault, vaultOf } from "./lib.mjs";

/** [tools] are those of run.mjs: accounts, browsers, and the card of a page. */
export async function pageTests(tools) {
  const { account, signUpByApi, signInOnPage, newContext, until, cardUp, search, lookNow, problems, shot } = tools;
  console.log("\nWhat can go wrong on a page");
  let open = null;

  const book = (id, title, more = {}) => ({ id, title, authors: "Somebody", status: "READ", addedAt: id, updatedAt: id, pageCount: 200 + ((id * 37) % 500), ...more });
  const SOME = [book(1, "Dune", { authors: "Frank Herbert" }), book(2, "Dracula", { authors: "Bram Stoker", status: "READING" }), book(3, "Emma", { authors: "Jane Austen" }), book(4, "Heidi", { authors: "Johanna Spyri", status: "NONE" })];
  /** Somebody with these [books], signed in on a page. */
  const reader = async (name, books = SOME, options = {}, rest = {}) => {
    const who = account(name);
    await signUpByApi(who);
    const { prefs, ...more } = rest;
    await rpc(who.session.token, "shelfmark_vault_push", { p_payload: { exportedAt: 1, books, shelves: [], links: [], quotes: [], ...more, prefs: { profileName: name, festive: false, ...prefs } }, p_expected: 0 });
    const context = await newContext(options);
    const page = await context.newPage();
    open = page;
    await signInOnPage(page, who);
    await page.getByTestId("greeting").waitFor();
    return { who, context, page };
  };
  // A save goes as a whole or, when little was changed, as that.
  const PUSH = /\/rest\/v1\/rpc\/shelfmark_vault_(push|patch)$/;
  /** Waits until the page has nothing more to save. */
  const saved = (page) => page.locator('[data-testid="save-state"][data-state="saved"], [data-testid="save-state"][data-state="idle"]').first().waitFor({ state: "attached" });
  /** The test id, or else the words, of what has the keyboard. */
  const focused = (page) => page.evaluate(() => document.activeElement?.dataset.testid ?? document.activeElement?.textContent ?? "");
  const question = (page) => page.getByTestId("discard-dialog");
  const shelfThere = (page) => page.getByTestId("greeting").waitFor();
  /** From the shelf to the settings without loading anything anew. */
  const toSettings = async (page) => {
    await cardUp(page);
    await page.getByTestId("card-settings").click();
    await page.getByTestId("settings-page").waitFor();
  };
  const ratingOf = async (who, id) => (await vaultOf(who)).vault.books.find((b) => b.id === id).rating ?? 0;

  await test(
    "signing out with something that is not saved asks first, a save that failed says why, and a slider that was pushed is not lost",
    async () => {
      const { who, context, page } = await reader("Una");
      await page.route(PUSH, (route) => route.abort());
      await page.goto(`${WEB}/book?id=1`);
      await page.getByTestId("star4").click();
      const state = page.locator('[data-testid="save-state"][data-state="error"]');
      await state.waitFor();
      assert((await state.innerText()).includes("No connection to the server."), `why it was not saved: ${await state.innerText()}`);
      await page.getByTestId("nav-shelf").click();
      await shelfThere(page);
      await toSettings(page);
      await page.getByTestId("sign-out").click();
      const asks = page.getByTestId("unsaved-dialog");
      await asks.waitFor();
      await page.keyboard.press("Escape");
      await asks.waitFor({ state: "detached" });
      await page.getByTestId("settings-page").waitFor();
      equal(await ratingOf(who, 1), 0, "the server has not seen the stars yet");
      // The connection is back. What waited is saved first, and nothing is asked. The slider was let go of a moment ago.
      await page.unroute(PUSH);
      await page.getByTestId("speed").fill("4.2");
      await page.getByTestId("sign-out").click();
      await page.getByTestId("login-form").waitFor();
      await untilVault(who, (v) => v.books.find((b) => b.id === 1).rating === 4 && v.prefs.minutesPerPage === 4.2, "the stars and the speed, saved before the sign-in was given up");

      // And whoever means it goes without.
      await signInOnPage(page, who);
      await shelfThere(page);
      await page.route(PUSH, (route) => route.abort());
      await page.goto(`${WEB}/book?id=3`);
      await page.getByTestId("star2").click();
      await state.waitFor();
      await page.getByTestId("nav-shelf").click();
      await shelfThere(page);
      await toSettings(page);
      await page.getByTestId("sign-out").click();
      await asks.getByTestId("confirm").click();
      await page.getByTestId("login-form").waitFor();
      await context.close();
    },
    () => open,
  );

  await test(
    "once the deletion of an account has begun nothing says that it was stopped, and the dialog says when it did not work",
    async () => {
      const { context, page } = await reader("Vera");
      let answer = null;
      await page.route("**/rest/v1/rpc/shelfmark_delete_account", (route) => (answer = route));
      await page.goto(`${WEB}/settings`);
      await page.getByTestId("delete-account").click();
      const dialog = page.getByTestId("delete-account-dialog");
      await dialog.getByTestId("delete-account-check").check();
      await dialog.getByTestId("delete-account-confirm").click();
      await until(() => answer !== null, "the server is asked to delete the account");
      assert(await dialog.getByRole("button", { name: "Cancel" }).isDisabled(), "a word to cancel what cannot be cancelled");
      for (const key of ["Escape", "Escape"]) await page.keyboard.press(key);
      await dialog.getByRole("button", { name: "Close" }).click();
      await page.mouse.click(4, 4);
      await page.waitForTimeout(300);
      assert(await dialog.isVisible(), "the dialog is gone while the account is being deleted");
      await answer.fulfill({ status: 500, contentType: "application/json", body: JSON.stringify({ message: "down" }) });
      await dialog.locator(".problem").waitFor();
      await dialog.getByRole("button", { name: "Cancel" }).click();
      await dialog.waitFor({ state: "detached" });
      await context.close();
    },
    () => open,
  );

  await test(
    "a day is written into its field with the keyboard, digit by digit, and is saved once",
    async () => {
      const { who, context, page } = await reader("Wim");
      let pushes = 0;
      page.on("request", (request) => (pushes += PUSH.test(request.url()) ? 1 : 0));
      await page.goto(`${WEB}/book?id=1`);
      const field = page.getByTestId("started-on");
      const startedOn = async () => (await vaultOf(who)).vault.books.find((b) => b.id === 1).startedOn;
      await field.focus();
      // Some browsers want the day first and some the month. Here both are the same.
      await page.keyboard.type("05052025", { delay: 120 });
      equal(await field.inputValue(), "2025-05-05", "what the field holds once the year is written");
      await untilVault(who, (v) => v.books.find((b) => b.id === 1).startedOn === Date.parse("2025-05-05") / 86_400_000, "the day in the library");
      equal(pushes, 1, "saves for one day");
      // Half a year is no day: on leaving the field the book has the one it had.
      await page.getByTestId("review").focus();
      await field.focus();
      await page.keyboard.type("060620", { delay: 60 });
      await page.getByTestId("review").focus();
      await page.waitForTimeout(900);
      equal(await field.inputValue(), "2025-05-05", "the field after half a year was written into it");
      equal(await startedOn(), Date.parse("2025-05-05") / 86_400_000, "the day in the library after that");
      // A day out of the calendar is there at once, and an emptied field takes the day away.
      await field.fill("2024-12-24");
      equal(await page.locator(".stamped-day .stamp").first().textContent(), "24 Dec 2024", "the stamp for a day out of the calendar");
      await field.fill("");
      // A library does not write down what is not there.
      await untilVault(who, (v) => (v.books.find((b) => b.id === 1).startedOn ?? null) === null, "no day");
      await context.close();
    },
    () => open,
  );

  await test(
    "a form that was filled in is not left without a question: not by its ribbon, not by Cancel, a tab or Back; and nothing is asked where nothing was written",
    async () => {
      const { context, page } = await reader("Xaver", SOME, { viewport: { width: 1280, height: 800 } });
      const title = page.getByTestId("field-title");
      const begin = async () => {
        await page.goto(`${WEB}/`);
        await shelfThere(page);
        await page.getByTestId("add-book").click();
        await page.getByTestId("manual-entry").click();
        await title.waitFor();
      };
      // Nothing was written: every way out is open.
      await begin();
      await page.goBack();
      await page.getByTestId("add-page").waitFor();

      for (const [way, go, arrives] of [
        ["the ribbon", () => page.getByTestId("back").click(), "add-page"],
        ["Cancel", () => page.getByTestId("book-form").getByRole("link", { name: "Cancel" }).click(), "add-page"],
        ["a tab of the index", () => page.getByTestId("nav-lists").click(), "lists-page"],
        ["Back", () => page.goBack(), "add-page"],
      ]) {
        await begin();
        await title.fill("A book nobody knows");
        await go();
        await question(page).waitFor();
        await page.keyboard.press("Escape");
        await question(page).waitFor({ state: "detached" });
        equal(await title.inputValue(), "A book nobody knows", `what was written, after ${way} and "Keep editing"`);
        equal(new URL(page.url()).pathname, "/add/manual", `where one is, after ${way} and "Keep editing"`);
        await go();
        await question(page).getByTestId("confirm").click();
        await page.getByTestId(arrives).waitFor();
      }

      // What is written and taken back again is nothing that could be lost.
      await begin();
      await title.fill("A");
      await title.fill("");
      await page.goBack();
      await page.getByTestId("add-page").waitFor();
      equal(await question(page).count(), 0, "a question about nothing");
      await context.close();
    },
    () => open,
  );

  await test(
    "Back pressed twice, a reload and closing the tab take nothing that was written, in a form and in a dialog, and one yes is enough",
    async () => {
      const { context, page } = await reader("Xenia", SOME, { viewport: { width: 1280, height: 800 } });
      const back = () => page.evaluate(() => window.history.back());
      const settled = () => page.waitForTimeout(400);
      // A form.
      await page.goto(`${WEB}/add`);
      await page.getByTestId("manual-entry").click();
      const title = page.getByTestId("field-title");
      await title.waitFor();
      await title.click();
      await page.keyboard.type("Written by hand");
      await back();
      await question(page).waitFor();
      // Again, before anything was answered: the form is still there, and so is the question.
      await page.keyboard.press("Shift");
      await back();
      await settled();
      equal(new URL(page.url()).pathname, "/add/manual", "where one is after Back was pressed twice");
      await question(page).getByRole("button", { name: "Keep editing" }).click();
      equal(await title.inputValue(), "Written by hand", "what was written, after Back was pressed twice");
      const asked = [];
      page.on("dialog", (dialog) => {
        asked.push(dialog.type());
        void dialog.dismiss();
      });
      await page.evaluate(() => window.location.reload()).catch(() => undefined);
      await settled();
      equal(asked.join(), "beforeunload", "the browser asks before the page is loaded anew");
      equal(await title.inputValue(), "Written by hand", "what was written, after staying");
      // One yes, and nobody asks a second time.
      await back();
      await question(page).getByTestId("confirm").click();
      await page.getByTestId("add-page").waitFor();
      equal(asked.length, 1, "questions of the browser after the reader has said yes");

      // A dialog: Back belongs to it, as in the app.
      await page.goto(`${WEB}/`);
      await shelfThere(page);
      await page.getByRole("link", { name: /Dune/ }).first().click();
      await page.getByTestId("tab-quotes").click();
      await page.getByTestId("add-quote").click();
      const dialog = page.getByTestId("quote-dialog");
      await dialog.waitFor();
      await page.keyboard.type("Fear is the mind-killer.");
      await back();
      await question(page).waitFor();
      await question(page).getByRole("button", { name: "Keep editing" }).click();
      equal(await page.getByTestId("quote-text").inputValue(), "Fear is the mind-killer.", "what was written in the dialog, after Back");
      await page.evaluate(() => window.location.reload()).catch(() => undefined);
      await settled();
      equal(asked.length, 2, "the browser asks about the dialog as well");
      await page.getByTestId("quote-text").click();
      await back();
      await question(page).getByTestId("confirm").click();
      await dialog.waitFor({ state: "detached" });
      equal(new URL(page.url()).pathname, "/book", "where one is when the dialog is closed by Back");
      // Where Back leads to a page that was loaded by itself the browser lets nobody hold it, and asks.
      await page.goto(`${WEB}/quotes`);
      await page.goto(`${WEB}/book?id=1`);
      await page.getByTestId("tab-quotes").click();
      await page.getByTestId("add-quote").click();
      await dialog.waitFor();
      await page.keyboard.type("I must not fear.");
      await back();
      await settled();
      equal(asked.length, 3, "questions of the browser when Back leads out of the site");
      equal(await page.getByTestId("quote-text").inputValue(), "I must not fear.", "what was written, after that");
      await context.close();
    },
    () => open,
  );

  await test(
    "a form stays when another device deletes its book, and saving it puts the book back",
    async () => {
      const { who, context, page } = await reader("Yves");
      await page.goto(`${WEB}/book/edit?id=1`);
      const title = page.getByTestId("field-title");
      await title.fill("Dune, corrected");
      const { vault, revision } = await vaultOf(who);
      await rpc(who.session.token, "shelfmark_vault_push", { p_payload: { ...vault, books: vault.books.filter((b) => b.id !== 1) }, p_expected: revision });
      await lookNow(page);
      await page.waitForTimeout(600);
      equal(await title.inputValue(), "Dune, corrected", "what was written, after the book was deleted elsewhere");
      await page.getByTestId("save-book").click();
      await page.getByTestId("book-page").waitFor();
      await untilVault(who, (v) => v.books.length === 4 && v.books.find((b) => b.title === "Dune, corrected")?.authors === "Frank Herbert", "the book, back with what was written");
      await context.close();
    },
    () => open,
  );

  await test(
    "a book is saved once however often Save is pressed, and Back leads to where its form was opened and not to the form",
    async () => {
      const { who, context, page } = await reader("Yann");
      // The page of the book takes a while to come.
      await page.route(/\/book\?.*_rsc|\/book\/?\?_rsc|\/book\.txt/, async (route) => {
        await new Promise((resolve) => setTimeout(resolve, 1500));
        await route.continue();
      });
      await page.getByTestId("add-book").click();
      await page.getByTestId("search-field").fill("night");
      await page.getByTestId("results-heading").waitFor();
      await page.getByTestId("manual-entry").click();
      await page.getByTestId("field-title").fill("Once is enough");
      await page.evaluate(() => {
        const form = document.querySelector('[data-testid="book-form"]');
        for (let i = 0; i < 3; i++) form.requestSubmit();
      });
      await page.getByTestId("book-page").waitFor();
      await saved(page);
      const { vault } = await vaultOf(who);
      equal(vault.books.filter((b) => b.title === "Once is enough").length, 1, "copies of a book that was saved three times in a row");
      // Back to the search, with what was searched for and what was found.
      await page.goBack();
      await page.getByTestId("add-page").waitFor();
      equal(await page.getByTestId("search-field").inputValue(), "night", "the words of the search after Back");
      assert((await page.getByTestId("result-row").count()) > 0, "what was found is gone");
      assert(/^\d+ suggestions?$/.test((await page.locator('.add-page [role="status"]').innerText()).trim()), `what is said of it: ${await page.locator('.add-page [role="status"]').innerText()}`);
      equal(await page.locator(".hits[aria-live]").count(), 0, "a list that is read out from end to end");

      // A book that is deleted is not come back to either.
      await page.goto(`${WEB}/`);
      await shelfThere(page);
      await page.getByTestId("nav-lists").click();
      await page.getByTestId("lists-page").waitFor();
      const id = vault.books.find((b) => b.title === "Once is enough").id;
      await page.evaluate((to) => window.history.pushState(null, "", to), `/book?id=${id}`).catch(() => undefined);
      await page.goto(`${WEB}/book?id=${id}`);
      await page.getByTestId("book-menu").click();
      await page.getByTestId("delete-book").click();
      await page.evaluate(() => {
        window.__missing = 0;
        new MutationObserver(() => (window.__missing += document.querySelector('[data-testid="book-missing"]') ? 1 : 0)).observe(document.body, { childList: true, subtree: true });
      });
      await page.getByTestId("confirm").click();
      await shelfThere(page);
      equal(await page.evaluate(() => window.__missing), 0, "moments in which the page said that the book is not in the library");
      await context.close();
    },
    () => open,
  );

  await test(
    "what is written in a dialog is not lost by Escape or the cross, its field has the keyboard from the start, and a menu gives it back",
    async () => {
      const { who, context, page } = await reader("Zoe");
      await page.goto(`${WEB}/book?id=1`);
      await page.getByTestId("tab-quotes").click();
      await page.getByTestId("add-quote").click();
      const dialog = page.getByTestId("quote-dialog");
      await dialog.waitFor();
      equal(await focused(page), "quote-text", "where the keyboard is in a dialog with a field");
      await page.keyboard.type("Fear is the mind-killer.");
      for (const leave of [() => page.keyboard.press("Escape"), () => dialog.getByRole("button", { name: "Close" }).first().click()]) {
        await leave();
        await question(page).waitFor();
        await question(page).getByRole("button", { name: "Keep editing" }).click();
        await question(page).waitFor({ state: "detached" });
        equal(await page.getByTestId("quote-text").inputValue(), "Fear is the mind-killer.", "what was written");
      }
      // Escape again and again: a browser then closes a dialog without asking. The question is there, and lies on top.
      for (let i = 0; i < 4; i++) await page.keyboard.press("Escape");
      await page.waitForTimeout(200);
      assert(await dialog.isVisible(), "the dialog is gone with what was written in it");
      if (await question(page).count()) await question(page).getByRole("button", { name: "Keep editing" }).click();
      await page.keyboard.press("Escape");
      await question(page).getByTestId("confirm").click();
      await dialog.waitFor({ state: "detached" });

      // Nothing was written: it goes at once.
      await page.getByTestId("add-quote").click();
      await dialog.waitFor();
      await page.keyboard.press("Escape");
      await dialog.waitFor({ state: "detached" });
      equal(await question(page).count(), 0, "a question about an empty slip");

      // A name, and what was paid for a book, with a mark between the thousands.
      await page.getByTestId("tab-overview").click();
      await page.getByTestId("new-list-chip").click();
      equal(await focused(page), "name-field", "where the keyboard is for a new name");
      await page.keyboard.type("By the sea");
      await page.keyboard.press("Escape");
      await question(page).getByTestId("confirm").click();
      await page.getByTestId("add-purchase").click();
      equal(await focused(page), "purchase-price", "where the keyboard is for a price");
      await page.keyboard.type("1,234.50");
      await page.mouse.click(4, 4);
      assert(await page.getByTestId("purchase-dialog").isVisible(), "a click beside the slip took the price away");
      await page.getByTestId("purchase-save").click();
      await untilVault(who, (v) => v.purchases?.[0]?.price === 1234.5, "the price as it was written");

      // Escape closes a menu, and the keyboard is on its button again.
      await page.getByTestId("book-menu").focus();
      await page.keyboard.press("Enter");
      await page.keyboard.press("Tab");
      equal(await focused(page), "delete-book", "the line of the menu that has the keyboard");
      await page.keyboard.press("Escape");
      equal(await focused(page), "book-menu", "where the keyboard is after the menu");
      await context.close();
    },
    () => open,
  );

  await test(
    "without a connection the tabs and the books still open, and a page that was never fetched is waited for instead of leaving the site",
    async () => {
      const { who, context, page } = await reader("Abel");
      // The pages around the shelf are fetched ahead while it has nothing else to do.
      await page.waitForTimeout(3000);
      await page.waitForLoadState("networkidle");
      await page.evaluate(() => (window.__same = true));
      await context.setOffline(true);
      for (const tab of ["lists", "stats", "quotes", "friends", "shelf"]) {
        await page.getByTestId(`nav-${tab}`).click();
        await page.waitForURL(`${WEB}${tab === "shelf" ? "/" : `/${tab}`}`, { timeout: 8000 });
      }
      await shelfThere(page);
      await page.locator('.bookcase a[href="/book?id=3"]').first().click();
      await page.getByTestId("book-page").waitFor();
      await page.getByTestId("star5").click();
      // Nobody has asked for this one yet.
      await page.getByTestId("edit-book").click();
      await page.waitForTimeout(1500);
      assert(await page.evaluate(() => window.__same === true), "the site was left for a page of the browser");
      assert(await page.getByTestId("book-page").isVisible(), "the book is gone");
      await context.setOffline(false);
      await page.getByTestId("book-form").waitFor({ timeout: 20_000 });
      assert(await page.evaluate(() => window.__same === true), "the page was loaded anew");
      await untilVault(who, (v) => v.books.find((b) => b.id === 3).rating === 5, "the stars given without a connection", 25);
      await context.close();
      problems.splice(0, problems.length, ...problems.filter((problem) => !/ERR_INTERNET_DISCONNECTED|Failed to fetch/.test(problem)));
    },
    () => open,
  );

  await test(
    "an error while the shelf or the frame of the site is drawn leaves a slip behind, with the ways that are left, in German too",
    async () => {
      const { context, page } = await reader("Bela", SOME, { locale: "de-CH" });
      // What the compartments of a shelf are told apart by is written down while they are drawn. Here that fails.
      await context.addInitScript(() => {
        const write = JSON.stringify;
        JSON.stringify = (value, ...rest) => {
          if (window.sessionStorage.getItem("break") === "shelf" && value && typeof value === "object" && "things" in value && "eye" in value) throw new Error("a shelf that breaks");
          return write(value, ...rest);
        };
        const get = URLSearchParams.prototype.get;
        URLSearchParams.prototype.get = function (name) {
          if (window.sessionStorage.getItem("break") === "site" && name === "lang") throw new Error("a site that breaks");
          return get.call(this, name);
        };
      });
      await page.evaluate(() => window.sessionStorage.setItem("break", "shelf"));
      await page.goto(`${WEB}/`);
      const slip = page.getByTestId("broken");
      await slip.waitFor();
      assert((await slip.innerText()).includes("liess sich nicht zeichnen"), `what is said: ${await slip.innerText()}`);
      await shot(page, "broken-shelf");
      // The card index around the shelf is still there, and so are the settings.
      await page.getByTestId("nav-lists").click();
      await page.getByTestId("lists-page").waitFor();
      await page.getByTestId("nav-shelf").click();
      await slip.getByRole("link", { name: "Zu den Einstellungen" }).click();
      await page.getByTestId("settings-page").waitFor();
      await page.evaluate(() => window.sessionStorage.setItem("break", "site"));
      await page.goto(`${WEB}/lists`);
      await slip.waitFor();
      await page.evaluate(() => window.sessionStorage.removeItem("break"));
      await slip.getByTestId("lost-again").click();
      await page.getByTestId("lists-page").waitFor();
      await context.close();
      problems.splice(0, problems.length, ...problems.filter((problem) => !/that breaks|Minified React error/.test(problem)));
    },
    () => open,
  );

  await test(
    "every page says in its title which one it is, the button of a page comes before its books, and a search says how many it left",
    async () => {
      for (const [lang, locale, titles] of [
        ["en", "en-GB", { "/lists": "Lists", "/quotes": "Quotes", "/friends": "Friends", "/settings": "Settings", "/book?id=1": "Dune" }],
        ["de", "de-CH", { "/lists": "Listen", "/quotes": "Zitate", "/friends": "Freunde", "/settings": "Einstellungen", "/book?id=1": "Dune" }],
      ]) {
        const { context, page } = await reader(`Cleo${lang}`, SOME, { locale });
        equal(await page.title(), "Shelfmark", "the title of the shelf");
        for (const [path, title] of Object.entries(titles)) {
          await page.goto(`${WEB}${path}`);
          await until(async () => (await page.title()) === `${title} - Shelfmark`, `the title of ${path} in ${lang}: ${await page.title()}`);
        }
        // From one to the next without loading anything anew, and read out by the part of the framework that is there for it.
        await page.goto(`${WEB}/`);
        await shelfThere(page);
        await page.getByTestId("nav-lists").click();
        await until(async () => (await page.title()) === `${titles["/lists"]} - Shelfmark`, "the title after a tap on a tab");
        await until(() => page.evaluate((words) => document.querySelector("next-route-announcer")?.shadowRoot?.textContent === words, `${titles["/lists"]} - Shelfmark`), "the title is read out");
        if (lang === "en") {
          await page.getByTestId("nav-shelf").click();
          await shelfThere(page);
          const order = await page.evaluate(() => {
            const all = [...document.querySelectorAll("main a[href], main button")];
            return [all.findIndex((each) => each.dataset.testid === "add-book"), all.findIndex((each) => each.closest(".bookcase"))];
          });
          assert(order[0] >= 0 && order[0] < order[1], `"Add a book" is at ${order[0]}, the first book at ${order[1]}`);
          await cardUp(page);
          await page.getByTestId("library-search").fill("d");
          await until(async () => (await page.getByTestId("search-status").innerText()) === "3 books", "how many books are left is said");
          await page.getByTestId("library-search").fill("dxq");
          await until(async () => (await page.getByTestId("search-status").innerText()) === "No books here.", `that nothing is left: ${await page.getByTestId("search-status").innerText()}`);
        }
        await context.close();
      }
    },
    () => open,
  );

  await test(
    "Back finds the shelf and the book as they were left: the words of the search, and the part that was open",
    async () => {
      const { context, page } = await reader("Dora");
      await search(page, "emma");
      const words = async () => {
        await cardUp(page);
        return page.getByTestId("library-search").inputValue();
      };
      await page.getByTestId("shelf-found").waitFor();
      await page.locator('.bookcase a[href="/book?id=3"]').first().click();
      await page.getByTestId("book-page").waitFor();
      await page.getByTestId("tab-reading").click();
      await page.getByTestId("open-timer").click();
      await page.getByTestId("timer-toggle").waitFor();
      await page.goBack();
      await page.getByTestId("book-reading").waitFor();
      await page.goBack();
      await page.getByTestId("shelf-found").waitFor();
      equal(await page.locator(".bookcase a").count(), 1, "books after going back to a search");
      equal(await words(), "emma", "the words of the search after going back");
      // A tap on the tab of the shelf begins anew, and so does another book.
      await page.keyboard.press("Escape");
      await page.getByTestId("nav-lists").click();
      await page.getByTestId("nav-shelf").click();
      await shelfThere(page);
      equal(await words(), "", "the words of the search after a tap on the tab");
      await page.keyboard.press("Escape");
      await page.goto(`${WEB}/book?id=1`);
      await page.getByTestId("book-overview").waitFor();
      await context.close();
    },
    () => open,
  );

  await test(
    "the frame of the browser keeps the colour of the theme from page to page",
    async () => {
      const { context, page } = await reader("Egon", SOME, {}, { prefs: { theme: "ember" } });
      const frame = () => page.evaluate(() => [...document.querySelectorAll('meta[name="theme-color"]')].map((meta) => meta.content).join());
      const wanted = await page.evaluate(() => document.documentElement.style.getPropertyValue("--bg").trim());
      assert(/^#/.test(wanted) || wanted !== "", "no colour to compare with");
      equal(await frame(), wanted, "the colour at the shelf");
      for (const tab of ["lists", "stats", "shelf"]) {
        await page.getByTestId(`nav-${tab}`).click();
        await page.waitForURL(`${WEB}${tab === "shelf" ? "/" : `/${tab}`}`);
        await page.waitForTimeout(300);
        equal(await frame(), wanted, `the colour after a tap on ${tab}`);
      }
      await context.close();
    },
    () => open,
  );

  await test(
    "a friend's shelf is not drawn again for the slip of a book, a wish is added once, and a friend code is found in a whole message",
    async () => {
      const mine = [...SOME, book(9, "Middlemarch", { authors: "George Eliot", status: "WISHLIST", ownership: "NOT_OWNED" })];
      const { who, context, page } = await reader("Fritz", mine);
      const friend = account("Gerd");
      await signUpByApi(friend);
      const shared = [["Emma", "Jane Austen"], ["Middlemarch", "George Eliot"], ["Walden", "Henry David Thoreau"]].map(([title, authors], i) => ({ id: i + 1, title, authors, available: true }));
      await rpc(friend.session.token, "shelfmark_publish", { p_library: { app: "shelfmark", v: 1, type: "library", library: { ownerId: friend.session.id, ownerName: "Gerd", createdAt: 1, includesStatus: false, includesRatings: false, books: shared } } });
      const { code } = await rpc(friend.session.token, "shelfmark_hello");
      const shown = `${code.slice(0, 5)}-${code.slice(5)}`;

      // The message as it is sent, with other words around it, out of the clipboard: the field has room for one line only.
      await page.goto(`${WEB}/friends`);
      await page.getByTestId("add-friend").click();
      const field = page.getByTestId("friend-code-field");
      await field.waitFor();
      equal(await focused(page), "friend-code-field", "where the keyboard is for a code");
      await field.evaluate((input, text) => {
        const clip = new DataTransfer();
        clip.setData("text", text);
        input.dispatchEvent(new ClipboardEvent("paste", { clipboardData: clip, bubbles: true, cancelable: true }));
      }, `Hello Fritz!\nAdd me in Shelfmark, this is Gerd. My friend code: ${shown}\nSee you`);
      equal(await field.inputValue(), shown, "the code out of a message");
      await page.getByTestId("friend-code-add").click();
      await page.getByTestId("open-friend").waitFor();
      await lookNow(page);
      await page.goto(`${WEB}/friends/library?id=${friend.session.id}`);
      await page.getByTestId("cover").first().waitFor();

      // Each compartment is told apart by what stands in it, which is written down whenever it is drawn.
      await page.waitForTimeout(1500);
      await page.evaluate(() => {
        window.__drawn = 0;
        const write = JSON.stringify;
        JSON.stringify = (value, ...rest) => {
          if (value && typeof value === "object" && "things" in value && "eye" in value) window.__drawn++;
          return write(value, ...rest);
        };
      });
      const wish = page.getByTestId("add-to-wishlist");
      for (const [title, says] of [["Emma", "Already in your library"], ["Middlemarch", "On your wishlist"], ["Walden", "Add to my wishlist"]]) {
        await page.locator(`.bookcase [aria-label^="${title}"]`).first().click();
        await page.getByTestId("friend-book").waitFor();
        equal((await wish.innerText()).trim(), says, `what the slip of ${title} says`);
        if (title === "Walden") await wish.click();
        else assert(await wish.isDisabled(), `${title} could be added a second time`);
        await page.keyboard.press("Escape");
        await page.getByTestId("friend-book").waitFor({ state: "detached" });
      }
      equal(await page.evaluate(() => window.__drawn), 0, "compartments drawn again for three slips");
      await page.locator('.bookcase [aria-label^="Walden"]').first().click();
      equal((await wish.innerText()).trim(), "On your wishlist", "what the slip says the second time");
      const { vault } = await vaultOf(who);
      equal(vault.books.filter((b) => b.title === "Walden").length, 1, "copies of a book that was wished for");
      await context.close();
    },
    () => open,
  );

  await test(
    "a window whose width is no whole number of pixels draws the shelf no more often than any other",
    async () => {
      const times = [];
      for (const width of ["390px", "390.43px", "390.71px"]) {
        const { context, page } = await reader(`Ines${width}`, SOME, { viewport: { width: 420, height: 780 } });
        await context.addInitScript((wide) => {
          new MutationObserver((_, watch) => {
            if (!document.documentElement) return;
            document.documentElement.style.width = wide;
            watch.disconnect();
          }).observe(document, { childList: true });
          window.__drawn = 0;
          const write = JSON.stringify;
          JSON.stringify = (value, ...rest) => {
            if (value && typeof value === "object" && "things" in value && "eye" in value) window.__drawn++;
            return write(value, ...rest);
          };
        }, width);
        await page.reload();
        await shelfThere(page);
        await page.waitForTimeout(1500);
        times.push(await page.evaluate(() => window.__drawn / document.querySelectorAll(".bookcase .room").length));
        await context.close();
      }
      equal(times[1], times[0], "how often a compartment is drawn at 390.43 pixels");
      equal(times[2], times[0], "how often a compartment is drawn at 390.71 pixels");
    },
    () => open,
  );

  await test(
    "a library of two thousand books is drawn where the reader is: the page is as long as all of it, no book is missing, and nobody sees where it ends",
    async () => {
      const statuses = ["READ", "READ", "READ", "NONE", "WISHLIST"];
      const words = "The Shadow of Winter and a Long Way Home Through Rivers Mountains Glass Silver Night Garden Letters Stone Bird Light".split(" ");
      const many = Array.from({ length: 2000 }, (_, i) => book(i + 1, `${Array.from({ length: 2 + (i % 6) }, (_, k) => words[(i * 7 + k * 13) % words.length]).join(" ")} ${i}`, { authors: `Author Name ${i % 400}`, status: statuses[i % 5], rating: i % 6, lentTo: i % 90 === 7 ? "Bo" : "", faceOut: i % 40 === 3 }));
      const ornaments = [["READ", "CANDLE", 2], ["READ", "CAT", 700], ["NONE", "GLOBE", 30]].map(([shelfKey, kind, position], i) => ({ id: i + 1, shelfKey, kind, position }));
      for (const [view, viewport, most] of [["SPINES", { width: 1440, height: 900 }, 11_000], ["COVERS", { width: 390, height: 844 }, 9000], ["LIST", { width: 1440, height: 900 }, 16_500], ["LIST", { width: 390, height: 844 }, 15_000]]) {
        const where = `${view} at ${viewport.width}`;
        const { context, page } = await reader(`Hugo${view}${viewport.width}`, many, { viewport, deviceScaleFactor: 1, sharpness: 0.2 }, { ornaments, prefs: { viewMode: view, sort: "ADDED" } });
        await page.evaluate(() => document.fonts.ready);
        await page.waitForTimeout(1500);
        const all = view === "LIST" ? ".book-row" : ".bookcase a";
        const far = view === "LIST" ? ".far-row" : ".far-book";
        const seen = await page.evaluate(() => ({ elements: document.querySelectorAll("*").length, high: document.documentElement.scrollHeight }));
        console.log(`      two thousand books, ${where}: ${seen.elements} elements`);
        equal(await page.locator(all).count(), 2000, `books that can be reached (${where})`);
        assert(seen.elements < most, `${seen.elements} elements for two thousand books (${where})`);
        // Wherever one jumps to, in the next frame there is nothing on the screen that is not drawn.
        for (const share of [0.02, 0.1, 0.5, 0.93, 1, 0.3, 0]) {
          const missing = await page.evaluate(
            ([to, far]) =>
              new Promise((done) => {
                window.scrollTo(0, to * document.documentElement.scrollHeight);
                requestAnimationFrame(() => setTimeout(() => done([...document.querySelectorAll(far)].filter((each) => (({ top, bottom }) => bottom > 0 && top < window.innerHeight)(each.getBoundingClientRect())).length), 0));
              }),
            [share, far],
          );
          equal(missing, 0, `books that are not drawn on the screen after a jump to ${share} (${where})`);
        }
        // On paper all of it is drawn, and it is exactly as long as it was said to be.
        const printed = await page.evaluate((far) => {
          window.dispatchEvent(new Event("beforeprint"));
          return new Promise((done) => requestAnimationFrame(() => requestAnimationFrame(() => done({ far: document.querySelectorAll(far).length, high: document.documentElement.scrollHeight }))));
        }, far);
        equal(JSON.stringify(printed), JSON.stringify({ far: 0, high: seen.high }), `the page with everything on it (${where})`);
        await page.evaluate(() => window.dispatchEvent(new Event("afterprint")));

        // The keyboard gets to a book that is far away, and stays on it when it is drawn.
        const kept = await page.evaluate(
          ([all, far]) =>
            new Promise((done) => {
              const one = [...document.querySelectorAll(all)][1500];
              const before = one.matches(far);
              one.focus();
              setTimeout(() => done({ before, after: one.matches(far), same: document.activeElement === one, label: one.getAttribute("href") }), 500);
            }),
          [all, far],
        );
        assert(kept.before && !kept.after && kept.same, `a book far away that gets the keyboard (${where}): ${JSON.stringify(kept)}`);
        // Back stands where it was left.
        const stood = await page.evaluate(() => window.scrollY);
        await page.keyboard.press("Enter");
        await page.getByTestId("book-page").waitFor();
        await page.goBack();
        await page.locator(all).first().waitFor({ state: "attached" });
        await until(async () => Math.abs((await page.evaluate(() => window.scrollY)) - stood) < 2, `where the page stands after going back (${where}): ${await page.evaluate(() => window.scrollY)} instead of ${stood}`, 5);
        // A letter in the search draws what is on the screen anew, not the library.
        if (view === "SPINES") {
          await page.evaluate(() => {
            window.__drawn = 0;
            const write = JSON.stringify;
            JSON.stringify = (value, ...rest) => {
              if (value && typeof value === "object" && "things" in value && "eye" in value) window.__drawn++;
              return write(value, ...rest);
            };
          });
          await cardUp(page);
          await page.getByTestId("library-search").fill("w");
          await page.getByTestId("shelf-found").waitFor();
          await page.waitForTimeout(1000);
          const drawn = await page.evaluate(() => window.__drawn);
          assert(drawn > 0 && drawn < 90, `compartments drawn for a letter: ${drawn}`);
        }
        await context.close();
      }
    },
    () => open,
  );

  await test(
    "three thousand quotes are drawn where the reader is: a search finds all of them and moves none to another column, the keyboard stays, and Back stands where it was left",
    async () => {
      const words = "The Shadow of Winter and a Long Way Home Through Rivers Mountains Glass Silver Night Garden Letters Stone Bird Light".split(" ");
      const some = (i, least, more) => Array.from({ length: least + ((i * 7) % more) }, (_, k) => words[(i * 11 + k * 5) % words.length]).join(" ");
      const books = Array.from({ length: 300 }, (_, i) => book(i + 1, `${some(i, 2, 6)} ${i}`, { authors: `Author Name ${i % 90}` }));
      const quotes = Array.from({ length: 3000 }, (_, i) => ({ id: i + 1, bookId: 1 + (i % 300), text: `${some(i, 12, 45)} ${i === 1207 ? "quincunx" : i}.`, page: i % 300, note: i % 3 ? "" : some(i, 4, 9), createdAt: 1_700_000_000_000 + i }));
      for (const viewport of [{ width: 1440, height: 900 }, { width: 390, height: 844 }]) {
        const where = `at ${viewport.width}`;
        const { context, page } = await reader(`Quinn${viewport.width}`, books, { viewport, deviceScaleFactor: 1 }, { quotes });
        await page.getByTestId("nav-quotes").click();
        await page.getByTestId("quote-card").first().waitFor();
        await page.evaluate(() => document.fonts.ready);
        await page.waitForTimeout(1000);
        const seen = await page.evaluate(() => ({ elements: document.querySelectorAll("*").length, drawn: document.querySelectorAll(".cutting").length, places: document.querySelectorAll(".cutting-place").length, columns: document.querySelectorAll(".cuttings-column").length, high: document.documentElement.scrollHeight }));
        console.log(`      three thousand quotes, ${where}: ${JSON.stringify(seen)}`);
        equal(seen.places, 3000, `places for all quotes (${where})`);
        equal(seen.columns, viewport.width > 1100 ? 3 : 1, `columns (${where})`);
        assert(seen.drawn > 3 && seen.drawn < 130, `${seen.drawn} quotes are drawn (${where})`);
        // Whoever hears the page is told how many there are.
        assert((await page.getByTestId("quotes-page").ariaSnapshot()).includes("3000 quotes"), `how many quotes there are, for the ear (${where})`);
        // Wherever one jumps to, in the next frame there is nothing on the screen that is not drawn.
        const jump = (share) =>
          page.evaluate(
            (to) =>
              new Promise((done) => {
                window.scrollTo(0, to * document.documentElement.scrollHeight);
                requestAnimationFrame(() => setTimeout(() => done([...document.querySelectorAll(".cutting-place")].filter((each) => !each.querySelector(".cutting") && (({ top, bottom }) => bottom > 0 && top < window.innerHeight)(each.getBoundingClientRect())).length), 0));
              }),
            share,
          );
        for (const share of [0.02, 0.1, 0.5, 0.93, 1, 0.3, 0]) equal(await jump(share), 0, `quotes that are not drawn on the screen after a jump to ${share} (${where})`);

        // What has the keyboard stays, however far one looks around.
        await page.getByTestId("quote-card").nth(2).locator(".cutting-open").focus();
        await page.evaluate(() => (window.__held = document.activeElement));
        await jump(0.6);
        await page.waitForTimeout(300);
        assert(await page.evaluate(() => document.activeElement === window.__held && window.__held.isConnected), `the quote that has the keyboard (${where})`);

        // Back stands where it was left, with the same quote in the same place.
        await jump(0.4);
        await page.waitForTimeout(600);
        const placed = () =>
          page.evaluate(() => {
            const one = [...document.querySelectorAll(".cutting")].find((each) => each.getBoundingClientRect().top >= 0);
            return one && { words: one.querySelector(".marked").textContent, top: Math.round(one.getBoundingClientRect().top) };
          });
        const left = await placed();
        await page.getByTestId("quote-card").filter({ hasText: left.words }).getByRole("button", { name: /^More/ }).click();
        await page.getByTestId("quote-open-book").click();
        await page.getByTestId("book-page").waitFor();
        await page.goBack();
        await page.getByTestId("quote-card").first().waitFor();
        const back = async () => (({ words, top }) => words === left.words && Math.abs(top - left.top) < 2)(await placed());
        await until(back, `where the page stands after going back (${where}): ${JSON.stringify(await placed())} instead of ${JSON.stringify(left)}`, 5);

        // A letter more takes away what does not fit. What fits stays in its column.
        await cardUp(page);
        const columnOf = (wanted) => page.evaluate((wanted) => [...document.querySelectorAll(".cuttings-column")].findIndex((column) => [...column.querySelectorAll(".marked")].some((each) => each.textContent === wanted)), wanted);
        const places = [];
        for (const typed of ["q", "qui", "quincunx"]) {
          await page.getByTestId("quote-search").fill(typed);
          await page.waitForFunction((typed) => document.querySelector('[data-testid="quotes-searched"]')?.textContent?.startsWith(typed), typed);
          places.push(await columnOf(quotes[1207].text));
        }
        equal(await page.locator(".cutting").count(), 1, `quotes that fit (${where})`);
        assert((await page.getByTestId("quotes-searched").innerText()).includes("1 quote"), `how many were found (${where})`);
        equal(new Set(places).size, 1, `columns the quote was in while one typed (${where}): ${places}`);
        await context.close();
      }
    },
    () => open,
  );

  await test(
    "whoever only reads the front page or the plain pages around it loads nothing of the library, and search engines find these pages and no others",
    async () => {
      const visit = await newContext();
      const page = await visit.newPage();
      open = page;
      const weigh = async (path) => {
        const scripts = new Map();
        const asked = [];
        const note = (request) => {
          const { pathname } = new URL(request.url());
          asked.push(pathname);
          if (request.resourceType() === "script" || pathname.endsWith(".js")) scripts.set(pathname, 0);
        };
        page.on("request", note);
        await page.goto(`${WEB}${path}`);
        await page.waitForLoadState("networkidle");
        await page.waitForTimeout(1500);
        page.off("request", note);
        let [bytes, text] = [0, ""];
        for (const name of scripts.keys()) {
          const file = readFileSync(`${WEB_DIR}/.next-e2e/${name.replace("/_next/", "")}`);
          bytes += brotliCompressSync(file).length;
          text += file.toString("utf8");
        }
        return { kb: Math.round(bytes / 1000), text, asked };
      };
      const front = await weigh("/");
      const plain = await weigh("/privacy");
      console.log(`      scripts of the front page: ${front.kb} kB packed, of the privacy notice: ${plain.kb} kB`);
      for (const [name, { text, asked }] of [["the front page", front], ["the privacy notice", plain]]) {
        for (const word of ["GoTrue", "shelfmark_sync", "decorate-view", "settings-page", "Lesesitzung"]) assert(!text.includes(word), `${name} loads the part of the library with "${word}" in it`);
        equal(asked.filter((path) => path.includes("-normal.webp")).join(), "", `reliefs of wood and paper that ${name} loads`);
      }
      // The framework alone is 114. What these are to catch is the library, which would be 100 more.
      assert(plain.kb < 140, `the privacy notice loads ${plain.kb} kB of scripts`);
      assert(front.kb < 225, `the front page loads ${front.kb} kB of scripts`);
      // The shelves on the front page have their few texts all the same, in every view.
      for (const view of ["SPINES", "COVERS", "LIST"]) {
        await page.goto(`${WEB}/`);
        await page.getByTestId("browser-view").selectOption(view);
        await page.waitForTimeout(700);
        const raw = await page.evaluate(() => [...document.querySelectorAll("[aria-label], [title]")].flatMap((each) => [each.getAttribute("aria-label"), each.getAttribute("title")]).filter((words) => words && /^[a-z]+(_[a-z]+)+$/.test(words)));
        equal(raw.join(), "", `texts that are missing on the front page (${view})`);
      }
      const robots = await (await fetch(`${WEB}/robots.txt`)).text();
      for (const path of ["/book", "/settings", "/friends"]) assert(robots.includes(`Disallow: ${path}\n`), `robots.txt says nothing of ${path}`);
      equal((await fetch(`${WEB}/sitemap.xml`)).status, 200, "the map of the site");
      await visit.close();
    },
    () => open,
  );

  await test(
    "what was chosen where a book was found goes along to its form, a friend code is not handed on without a name, and a workbook of Excel is no backup",
    async () => {
      const { who, context, page } = await reader("Hilda", SOME, {}, { prefs: { profileName: "" }, shelves: [{ id: 5, name: "Holiday", position: 0, createdAt: 1 }] });
      await page.getByTestId("add-book").click();
      // While the catalogues are asked, a screen reader hears that, and nothing about friends.
      const said = page.locator('.add-page [role="status"]');
      await page.evaluate(() => {
        window.__said = new Set();
        const line = document.querySelector('.add-page [role="status"]');
        new MutationObserver(() => window.__said.add(line.textContent.trim())).observe(line, { childList: true, characterData: true, subtree: true });
      });
      await page.getByTestId("search-field").fill("vorleser");
      await page.getByTestId("search-result").first().waitFor();
      await until(async () => /^\d+ suggestions?$/.test((await said.innerText()).trim()), "what was found is not said");
      const heard = await page.evaluate(() => [...window.__said]);
      assert(heard.includes("Searching the catalogues..."), `what is said while the catalogues are asked: ${heard.join(" | ")}`);

      // "Read" and a list of her own, and then the form.
      await page.getByTestId("search-result").first().click();
      await page.getByTestId("pick-READ").click();
      await page.getByTestId("pick-list-5").click();
      const title = await page.getByTestId("preview-title").innerText();
      await page.getByTestId("edit-first").click();
      await page.getByTestId("book-form").waitFor();
      equal(await page.getByTestId("pick-READ").getAttribute("aria-checked"), "true", "the list that was chosen, in the form");
      await page.getByTestId("book-form").getByRole("button", { name: "Save", exact: true }).click();
      await page.getByTestId("book-page").waitFor();
      await saved(page);
      const { vault } = await vaultOf(who);
      const added = vault.books.find((each) => each.title === title);
      equal(added?.status, "READ", "the list the book went onto");
      assert(vault.links.some((link) => link.bookId === added.id && link.shelfId === 5), "the book is not on the list that was ticked");

      // The code: whoever gets it is told whose it is.
      await page.addInitScript(() => {
        window.__handed = [];
        Object.defineProperty(navigator, "share", { configurable: true, value: async ({ text }) => void window.__handed.push(text) });
      });
      await page.goto(`${WEB}/friends`);
      await page.getByTestId("friend-code").filter({ hasText: /\w{5}-\w{5}/ }).waitFor();
      await page.getByTestId("share-code").click();
      await page.getByTestId("name-save").waitFor();
      equal((await page.evaluate(() => window.__handed)).length, 0, "messages before there is a name");
      await page.getByRole("dialog").locator("input").fill("Hilda");
      await page.getByTestId("name-save").click();
      await until(async () => (await page.evaluate(() => window.__handed)).length === 1, "the code was not handed on after the name");
      assert((await page.evaluate(() => window.__handed[0])).includes("this is Hilda."), `the message: ${await page.evaluate(() => window.__handed[0])}`);

      // A workbook is told what to do with it, and is not sent to the app.
      await page.goto(`${WEB}/settings`);
      await page.getByTestId("import-file").setInputFiles({ name: "Books.xlsx", mimeType: "application/octet-stream", buffer: Buffer.from("PK\u0003\u0004....[Content_Types].xml....xl/workbook.xml....") });
      await page.getByTestId("import-problem").waitFor();
      const why = await page.getByTestId("import-problem").innerText();
      assert(why.includes("File > Save as > CSV"), `what is said of a workbook: ${why}`);
      await context.close();
    },
    () => open,
  );

  await test(
    "a browser that cannot read the scripts of the site is told at once that it is too old, and the build holds nothing that Safari 15 cannot read",
    async () => {
      const folder = `${WEB_DIR}/.next-e2e/static`;
      const scripts = readdirSync(folder, { recursive: true }).filter((name) => name.endsWith(".js"));
      assert(scripts.length > 20, `only ${scripts.length} scripts looked at`);
      for (const name of scripts) {
        // An expression that looks behind, and a block that belongs to a class. With either of them the whole script is refused.
        const sign = /\(\?<[=!]|\bstatic\s*\{/.exec(readFileSync(`${folder}/${name}`, "utf8"));
        assert(!sign, `${name} holds "${sign?.[0]}"`);
      }
      const visit = await newContext({ locale: "de-CH" });
      const page = await visit.newPage();
      open = page;
      let broken = "";
      await page.route("**/_next/static/chunks/*.js", (route) => {
        const { pathname } = new URL(route.request().url());
        if (broken === "" && !pathname.includes("turbopack")) broken = pathname;
        return pathname === broken ? route.fulfill({ contentType: "application/javascript", body: "(globalThis.TURBOPACK ||= []).push(/(?<=a/);" }) : route.continue();
      });
      let loads = 0;
      page.on("load", () => loads++);
      await page.goto(`${WEB}/login`);
      // Not after the twenty seconds a page that is stuck is given.
      await page.getByText("Dieser Browser ist zu alt für Shelfmark.").waitFor({ timeout: 6000 });
      assert(!(await page.getByText("Vielleicht ist die Verbindung schwach.").first().isVisible()), "the connection is blamed all the same");
      equal(await page.getByTestId("lost-again").filter({ visible: true }).count(), 0, "buttons to load the page again");
      await page.waitForTimeout(2500);
      equal(loads, 1, "how often the page was loaded");
      problems.splice(0, problems.length, ...problems.filter((problem) => !/Invalid regular expression/.test(problem)));
      await visit.close();
    },
    () => open,
  );

  await test(
    "a browser that is old but not too old, as Safari 15.4 is, draws every page of the library",
    async () => {
      const { context, page } = await reader("Pavel");
      // Whatever came after it is taken away before the first script of a page runs. What it cannot read at all is looked for in the test before.
      await context.addInitScript(() => {
        for (const [owner, names] of [
          [AbortSignal, "timeout any"],
          [window, "OffscreenCanvas requestIdleCallback cancelIdleCallback navigation scheduler cookieStore trustedTypes CompressionStream DecompressionStream"],
          [Array, "fromAsync"],
          [Array.prototype, "toSorted toReversed toSpliced with"],
          [Object, "groupBy"],
          [Map, "groupBy"],
          [Promise, "withResolvers try"],
          [URL, "canParse parse"],
          [Response, "json"],
          [Set.prototype, "union intersection difference symmetricDifference isSubsetOf isSupersetOf isDisjointFrom"],
          [String.prototype, "isWellFormed toWellFormed"],
          [Element.prototype, "checkVisibility"],
          [HTMLElement.prototype, "showPopover hidePopover togglePopover"],
          [Document.prototype, "startViewTransition adoptedStyleSheets"],
          [Navigator.prototype, "userActivation"],
        ])
          for (const name of names.split(" ")) delete owner[name];
      });
      await page.goto(`${WEB}/`);
      await shelfThere(page);
      equal(await page.evaluate(() => [typeof AbortSignal.timeout, typeof window.OffscreenCanvas, typeof window.navigation].join()), "undefined,undefined,undefined", "what this browser does not have");
<<<<<<< HEAD
      await page.getByText("Dracula").first().waitFor();
=======
      await page.locator('.bookcase a[href="/book?id=2"]').first().waitFor();
>>>>>>> work/web3
      for (const path of ["/book?id=1", "/book/edit?id=1", "/add", "/add/manual", "/add/cart", "/lists", "/quotes", "/stats", "/stats/calendar", "/stats/goals", "/stats/recap", "/friends", "/friends/loans", "/settings"]) {
        await page.goto(`${WEB}${path}`);
        await page.locator("#content h1").first().waitFor({ state: "attached" });
        equal(await page.locator('[data-testid="lost"], [data-testid="broken"]').filter({ visible: true }).count(), 0, `slips in place of ${path}`);
      }
      await context.close();
    },
    () => open,
  );

  await test(
    "a link that signs in somebody else asks first and names both, and a sign-in of a kind nobody sent for is not taken",
    async () => {
      const { who: yara, context, page } = await reader("Yara");
      const zeno = account("Zeno");
      await signUpByApi(zeno);
      /** Follows a link as a mail has it. The page before it is another one: a browser that is there already would not load it anew. */
      const follow = async ({ email }, kind) => {
        const answer = await fetch(`${SERVER}/auth/v1/dev/recovery`, { method: "POST", headers: { apikey: KEY, "Content-Type": "application/json" }, body: JSON.stringify({ email, redirect_to: `${WEB}/` }) });
        const { link } = await answer.json();
        await page.goto(`${WEB}/imprint`);
        await page.goto(link.replace("&type=recovery", kind));
      };
      const wiped = () => assert(!page.url().includes("_token"), `the sign-in stays in the address: ${page.url()}`);
      const asks = page.getByTestId("link-question");

      await follow(zeno, "");
      await shelfThere(page);
<<<<<<< HEAD
      await page.getByText("Dracula").first().waitFor();
=======
      await page.locator('.bookcase a[href="/book?id=2"]').first().waitFor();
>>>>>>> work/web3
      wiped();
      equal(await asks.count(), 0, "questions about a link that is not taken");

      await follow(zeno, "&type=magiclink");
      await asks.waitFor();
      wiped();
      const words = await asks.innerText();
      assert(words.includes(`This link signs you in as ${zeno.email}.`) && words.includes(`You are signed in on this device, as ${yara.email}.`), `what is asked: ${words}`);
      await shot(page, "link-question");
      await page.getByTestId("link-no").click();
      await shelfThere(page);
<<<<<<< HEAD
      await page.getByText("Dracula").first().waitFor();
=======
      await page.locator('.bookcase a[href="/book?id=2"]').first().waitFor();
>>>>>>> work/web3

      await follow(zeno, "&type=magiclink");
      await page.getByTestId("link-yes").click();
      await page.getByTestId("empty-library").waitFor();
      await page.getByText("You are signed in.", { exact: true }).waitFor();
      await page.getByText(zeno.email, { exact: true }).waitFor();

      // Nobody is signed in any more, and the last one was Zeno. The link for a new password of Yara takes one tap more, and that is all.
      await page.goto(`${WEB}/settings`);
      await page.getByTestId("sign-out").click();
      await page.getByTestId("login-form").waitFor();
      await follow(yara, "&type=recovery");
      await asks.waitFor();
      assert((await asks.innerText()).includes("Somebody else was signed in here last."), "what is asked where nobody is signed in");
      await page.getByTestId("link-yes").click();
      await page.getByTestId("new-password").waitFor();
      assert((await page.getByTestId("reset-box").innerText()).includes(yara.email), "whose password is set");
      // And her own link again asks nothing: she was here last.
      await follow(yara, "&type=recovery");
      await page.getByTestId("new-password").waitFor();
      equal(await asks.count(), 0, "questions about one's own link");
      await context.close();
    },
    () => open,
  );

  await test(
    "a page the browser has translated stays whole when another theme or a month is chosen",
    async () => {
      const day = Math.floor(Date.now() / 86_400_000);
      const { context, page } = await reader("Nadia", [1, 2, 3].map((id) => book(id, `Book ${id}`, { finishedOn: day - 1, readCount: 1 })));
      /** What the translation of a browser does to a page: every text is taken out, and another one stands there in an element of its own. */
      const translate = () =>
        page.evaluate(() => {
          const walker = document.createTreeWalker(document.querySelector("#content"), NodeFilter.SHOW_TEXT);
          const texts = [];
          while (walker.nextNode()) if (walker.currentNode.data.trim() !== "") texts.push(walker.currentNode);
          for (const text of texts) {
            const font = document.createElement("font");
            font.append(`${text.data} (fr)`);
            text.replaceWith(font);
          }
          return texts.length;
        });
      for (const [path, ready, choice] of [
        ["/settings", "theme-card", '[data-testid="theme-card"] button[aria-pressed="false"]'],
        ["/stats", "year-case", 'button[data-testid^="month-"][aria-pressed="false"]'],
      ]) {
        await page.goto(`${WEB}${path}`);
        await page.locator(choice).first().waitFor();
        assert((await translate()) > 10, `${ready}: nothing to translate`);
        const chosen = await page.locator(choice).first().getAttribute("data-testid");
        await page.getByTestId(chosen).click();
        await page.locator(`[data-testid="${chosen}"][aria-pressed="true"]`).waitFor();
        await page.waitForTimeout(400);
        equal(await page.locator('[data-testid="lost"], [data-testid="broken"]').filter({ visible: true }).count(), 0, `slips in place of ${path}`);
        assert(await page.getByTestId(chosen).isVisible(), `${path} is gone after ${chosen}`);
      }
      await context.close();
    },
    () => open,
  );
}
