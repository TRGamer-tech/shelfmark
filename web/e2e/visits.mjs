// What goes over the line on a visit, what the browser keeps for the next one, and what becomes of a visit that is
// interrupted (lib/sync.ts, lib/kept.ts, components/library.tsx, components/auth.tsx).

import { COVER_PNG, KEY, SERVER, WEB, assert, equal, rpc, test, untilVault } from "./lib.mjs";

const BOOKS = 300;
const shelfOf = (word) =>
  Array.from({ length: BOOKS }, (_, i) => ({
    id: 1_000_000 + i,
    title: `${word} ${String(i).padStart(3, "0")}`,
    authors: `Author ${i % 40}`,
    description: "A word of the blurb. ".repeat(40),
    addedAt: 1_700_000_000_000 + i,
    updatedAt: 1_700_000_000_000 + i,
  }));
const vaultWith = (books) => ({ exportedAt: 1, books, shelves: [], links: [], quotes: [] });

/** Notes what every question to the server costs, in signs up and down. */
function meter(page) {
  const calls = [];
  page.on("response", async (response) => {
    const name = /\/rpc\/(shelfmark_\w+)/.exec(response.url())?.[1];
    if (!name || response.request().method() !== "POST") return;
    const call = { name, up: (response.request().postData() ?? "").length, down: 0, text: "" };
    calls.push(call);
    call.text = await response.text().catch(() => "");
    call.down = call.text.length;
  });
  const of = (name) => calls.filter((call) => call.name === `shelfmark_${name}`);
  return { of, last: (name) => of(name).at(-1), down: () => calls.reduce((sum, call) => sum + call.down, 0), up: () => calls.reduce((sum, call) => sum + call.up, 0), clear: () => calls.splice(0) };
}

/** What the browser keeps of the library and of the shelves of friends: one key for each. */
const keptKeys = (page) =>
  page.evaluate(
    () =>
      new Promise((resolve, reject) => {
        const opening = indexedDB.open("shelfmark");
        opening.onerror = () => reject(opening.error);
        opening.onupgradeneeded = () => opening.transaction.abort();
        opening.onsuccess = () => {
          const asked = opening.result.transaction("kept").objectStore("kept").getAllKeys();
          asked.onsuccess = () => {
            resolve(asked.result.map((key) => key.slice(1).join(" ")));
            opening.result.close();
          };
        };
      }).catch(() => []),
  );

const EXPIRED = { status: 401, contentType: "application/json", headers: { "Access-Control-Allow-Origin": "*" }, body: JSON.stringify({ code: "PGRST303", message: "JWT expired", details: null, hint: null }) };
const ENDED = { status: 400, contentType: "application/json", headers: { "Access-Control-Allow-Origin": "*" }, body: JSON.stringify({ code: 400, error_code: "refresh_token_not_found", msg: "Invalid Refresh Token: Refresh Token Not Found" }) };

export async function visitTests({ account, signUpByApi, signInOnPage, newContext, until, waitSaved, lookNow, addByHand, askToDelete }) {
  let page;
  // An older server knows only whole libraries. Everything works there as it did, only without what this saves.
  const { schema } = await (await fetch(`${SERVER}/rest/v1/rpc/shelfmark_ping`, { method: "POST", headers: { apikey: KEY, "Content-Type": "application/json" }, body: "{}" })).json();
  const inParts = schema >= 6;

  await test(
    "a second visit only asks what is new, a star is a kilobyte, and signing out leaves nothing of the library in the browser",
    async () => {
      const [vera, will] = [account("Vera"), account("Will")];
      await signUpByApi(vera);
      await signUpByApi(will);
      await rpc(vera.session.token, "shelfmark_vault_push", { p_payload: vaultWith(shelfOf("Volume")), p_expected: 0 });
      const library = { ownerId: will.session.id, ownerName: "Will", createdAt: 1, includesStatus: true, includesRatings: true, books: shelfOf("Tome").map(({ addedAt: _a, updatedAt: _u, ...shared }) => ({ ...shared, status: "READ" })) };
      const published = await rpc(will.session.token, "shelfmark_publish", { p_library: { app: "shelfmark", v: 1, type: "library", library } });
      await rpc(vera.session.token, "shelfmark_add_friend", { p_code: (await rpc(will.session.token, "shelfmark_hello")).code });

      const context = await newContext();
      page = await context.newPage();
      const line = meter(page);
      await signInOnPage(page, vera);
      await page.getByTestId("cover").first().waitFor();
      await until(async () => (await keptKeys(page)).length === 2, "the library and the shelf of the friend are kept");
      equal((await keptKeys(page)).sort().join(", "), `library, shelf ${will.session.id}`, "what the browser keeps");
      assert(line.last("vault_pull").down > 200_000, `the first visit fetches the library: ${line.last("vault_pull").down}`);
      await until(() => line.of("publish").length === 1, "friends get the shelf once");
      const first = line.down();

      // The second visit: everything is here already, and the server says so.
      line.clear();
      await page.reload();
      await page.getByTestId("cover").first().waitFor();
      equal(await page.getByTestId("cover").count(), BOOKS, "books on the shelf");
      await until(() => line.last("sync")?.down > 0, "the page looks for news");
      equal(JSON.parse(line.last("vault_pull").text).payload, null, "the library is not fetched again");
      assert(line.down() < 3_000, `the second visit fetches next to nothing: ${line.down()} after ${first}`);

      // A star goes to the server and to friends as one book.
      await page.goto(`${WEB}/book?id=1000007`);
      await page.getByTestId("book-page").waitFor();
      await until(() => line.of("sync").length > 1, "the page looks for news again");
      line.clear();
      await page.getByTestId("star4").click();
      await waitSaved(page);
      await until(() => line.of(inParts ? "publish_patch" : "publish").length === 1, "friends are told of the star");
      equal(line.of("vault_push").length + line.of("publish").length, inParts ? 0 : 2, "what goes as a whole");
      if (inParts) assert(line.up() < 5_000, `what a star costs: ${line.up()}`);
      const { payload } = await rpc(vera.session.token, "shelfmark_vault_pull", { p_known: 0 });
      equal(payload.books.length, BOOKS, "the library on the server is whole");
      equal(payload.books[7].rating, 4, "the star is on the server");
      const seen = (await rpc(will.session.token, "shelfmark_sync", { p_known: {} })).libraries[0].payload.library;
      equal(seen.books.length, BOOKS, "the shelf friends see is whole");
      equal(seen.books[7].rating, 4, "the star is on it");

      // A star of the friend comes as one book as well, and a look that finds nothing is a few words.
      line.clear();
      const starred = { ...library.books[3], rating: 5 };
      if (inParts) await rpc(will.session.token, "shelfmark_publish_patch", { p_at: published.at, p_set: { books: [starred] }, p_gone: {}, p_rest: {} });
      else await rpc(will.session.token, "shelfmark_publish", { p_library: { app: "shelfmark", v: 1, type: "library", library: { ...library, books: library.books.map((each) => (each.id === starred.id ? starred : each)) } } });
      await until(async () => {
        await lookNow(page);
        return line.of("sync").some((call) => call.text.includes(inParts ? '"patches"' : '"rating"'));
      }, "what changed on the shelf of the friend comes");
      if (inParts) {
        assert(line.down() < 8_000, `what a star of a friend costs: ${line.down()}`);
        await until(async () => {
          await lookNow(page);
          return line.last("sync").text.includes('"same"');
        }, "the server says that nothing is new");
        assert(line.last("sync").down < 200, `what nothing costs: ${line.last("sync").text}`);
      }
      await page.goto(`${WEB}/friends/library?id=${will.session.id}`);
      await page.getByTestId("cover").first().waitFor();
      equal(await page.getByTestId("cover").count(), BOOKS, "books on the shelf of the friend");

      await page.goto(`${WEB}/settings`);
      await page.getByTestId("sign-out").click();
      await page.getByTestId("login-form").waitFor();
      equal((await keptKeys(page)).length, 0, "what the browser keeps after signing out");
      equal(await page.evaluate(() => Object.keys(localStorage).filter((key) => /published|loans|auth/.test(key)).length), 0, "what its storage has");
      await context.close();
    },
    () => page,
  );

  await test(
    "a sign-in that ran out is renewed in the middle of an edit, and one that was ended keeps the edit until the reader is back",
    async () => {
      const yara = account("Yara");
      await signUpByApi(yara);
      await rpc(yara.session.token, "shelfmark_vault_push", { p_payload: vaultWith(shelfOf("Volume").slice(0, 3)), p_expected: 0 });
      const context = await newContext();
      page = await context.newPage();
      await signInOnPage(page, yara);
      await page.getByTestId("cover").first().waitFor();
      await page.goto(`${WEB}/book?id=1000001`);
      await page.getByTestId("book-page").waitFor();
      let refusals = 1;
      await page.route("**/rest/v1/rpc/shelfmark_vault_*", (route) => (route.request().method() === "POST" && refusals-- > 0 ? route.fulfill(EXPIRED) : route.continue()));
      await page.getByTestId("star3").click();
      await untilVault(yara, (vault) => vault.books[1].rating === 3, "the star given while the sign-in ran out");
      await waitSaved(page);
      await page.getByTestId("book-page").waitFor();

      // Now the sign-in was ended elsewhere, with a new password for instance.
      refusals = Infinity;
      await page.route("**/auth/v1/token?grant_type=refresh_token", (route) => (route.request().method() === "POST" ? route.fulfill(ENDED) : route.continue()));
      await page.getByTestId("review").fill("A long review, just typed.");
      await page.getByTestId("review").blur();
      await page.getByTestId("login-form").waitFor();
      assert((await page.locator("main, body").first().innerText()).includes("Your sign-in ended before everything was saved."), "the sign-in page says what happened");
      await page.unroute("**/rest/v1/rpc/shelfmark_vault_*");
      await page.unroute("**/auth/v1/token?grant_type=refresh_token");
      await page.getByTestId("email").fill(yara.email);
      await page.getByTestId("password").fill(yara.password);
      await page.getByTestId("submit").click();
      await untilVault(yara, (vault) => vault.books[1].review === "A long review, just typed.", "what was typed before the sign-in ended");
      await context.close();
    },
    () => page,
  );

  await test(
    "the friend code comes with the next look when the very first question failed",
    async () => {
      const xaver = account("Xaver");
      await signUpByApi(xaver);
      const { code } = await rpc(xaver.session.token, "shelfmark_hello");
      const context = await newContext();
      page = await context.newPage();
      await page.route("**/rest/v1/rpc/shelfmark_hello", (route) => route.abort());
      await signInOnPage(page, xaver);
      await page.getByTestId("empty-library").waitFor();
      await page.getByTestId("nav-friends").click();
      await until(async () => (await page.getByTestId("friend-code").innerText()).includes(`${code.slice(0, 5)}-${code.slice(5)}`), "the friend code is shown");
      await context.close();
    },
    () => page,
  );

  await test(
    "a tab that does not know a book yet does not stop the timer of another tab",
    async () => {
      const ugo = account("Ugo");
      await signUpByApi(ugo);
      const context = await newContext();
      const other = await context.newPage();
      await signInOnPage(other, ugo);
      await other.getByTestId("empty-library").waitFor();
      page = await context.newPage();
      await addByHand(page, { title: "Momo", authors: "Michael Ende", pages: 300 });
      const id = new URL(page.url()).searchParams.get("id");
      await page.goto(`${WEB}/book/timer?id=${id}`);
      await page.getByTestId("timer-toggle").click();
      const timer = (of) => of.evaluate((key) => JSON.parse(localStorage.getItem(key)), `shelfmark.timer.${ugo.session.id}`);
      await until(async () => (await timer(page))?.bookId === Number(id), "the timer runs");
      await page.waitForTimeout(1500);
      equal((await timer(other))?.bookId, Number(id), "the timer after the other tab heard of it");
      await context.close();
    },
    () => page,
  );

  await test(
    "without a connection nobody is signed out, and the shelf comes once the server can be reached",
    async () => {
      const tina = account("Tina");
      await signUpByApi(tina);
      const context = await newContext();
      page = await context.newPage();
      await signInOnPage(page, tina);
      await page.getByTestId("empty-library").waitFor();
      // An hour later, on a train: the sign-in has to be renewed first, and nobody answers.
      await page.evaluate(() => {
        const session = JSON.parse(localStorage.getItem("shelfmark.auth"));
        localStorage.setItem("shelfmark.auth", JSON.stringify({ ...session, expires_at: Math.floor(Date.now() / 1000) - 60 }));
      });
      await page.route("**/auth/v1/token?grant_type=refresh_token", (route) => route.abort());
      await page.reload();
      await page.getByTestId("unreachable").waitFor({ timeout: 15_000 });
      equal(await page.getByTestId("login-form").count(), 0, "nobody is asked to sign in");
      assert((await page.evaluate(() => localStorage.getItem("shelfmark.auth"))) !== null, "the sign-in is still there");
      await page.unroute("**/auth/v1/token?grant_type=refresh_token");
      await until(async () => {
        if ((await page.getByTestId("ask-again").count()) > 0) await page.getByTestId("ask-again").click({ timeout: 1000 }).catch(() => undefined);
        return (await page.getByTestId("empty-library").count()) > 0;
      }, "the shelf comes back", 60);
      await context.close();
    },
    () => page,
  );

  await test(
    "a picture that an earlier version of the library still shows stays, and any other one goes with its book",
    async () => {
      const sela = account("Sela");
      await signUpByApi(sela);
      const upload = async (file) => {
        const sent = await fetch(`${SERVER}/storage/v1/object/shelfmark-covers/${sela.session.id}/${file}`, { method: "POST", headers: { apikey: KEY, Authorization: `Bearer ${sela.session.token}`, "Content-Type": "image/jpeg" }, body: COVER_PNG });
        assert(sent.ok, `the picture is uploaded: ${sent.status}`);
        return `${SERVER}/storage/v1/object/public/shelfmark-covers/${sela.session.id}/${file}`;
      };
      const answers = async (address) => (await fetch(address)).status;
      const [old, fresh] = [await upload("old.jpg"), await upload("fresh.jpg")];
      const books = shelfOf("Volume").slice(0, 3);
      const save = (list, expected) => rpc(sela.session.token, "shelfmark_vault_push", { p_payload: vaultWith(list), p_expected: expected });
      await save([{ ...books[0], coverUrl: old }, books[1], books[2]], 0);
      // The second save keeps the first as an earlier version, and for an hour no other one.
      await save([{ ...books[0], coverUrl: old }, { ...books[1], coverUrl: fresh }, books[2]], 1);
      const context = await newContext();
      page = await context.newPage();
      await signInOnPage(page, sela);
      await page.getByTestId("cover").first().waitFor();
      for (const id of [books[0].id, books[1].id]) {
        await page.goto(`${WEB}/book?id=${id}`);
        await page.getByTestId("book-page").waitFor();
        await askToDelete(page);
        await page.getByTestId("confirm").click();
        await untilVault(sela, (vault) => !vault.books.some((each) => each.id === id), "the book is deleted");
      }
      if (inParts) await until(async () => (await answers(fresh)) !== 200, "the picture that nothing shows any more is gone");
      else {
        // A server that cannot say what its earlier versions show keeps every picture.
        await page.waitForTimeout(1500);
        equal(await answers(fresh), 200, "the picture an older server cannot speak for");
      }
      equal(await answers(old), 200, "the picture the earlier version shows");
      // The version is brought back, and the book has its picture again.
      await page.goto(`${WEB}/settings`);
      await rpc(sela.session.token, "shelfmark_vault_restore", { p_revision: 1 });
      await untilVault(sela, (vault) => vault.books[0].coverUrl === old, "the earlier version is back");
      equal(await answers(old), 200, "its picture");
      await context.close();
    },
    () => page,
  );

  await test("pictures and letters may be kept, and every answer of the site is kept safe", async () => {
    const headers = async (path) => (await fetch(`${WEB}${path}`)).headers;
    for (const path of ["/", "/login", "/fonts/lato_bold.ttf"]) {
      const sent = await headers(path);
      equal(sent.get("x-content-type-options"), "nosniff", `no guessing at ${path}`);
      equal(sent.get("x-frame-options"), "SAMEORIGIN", `no frames around ${path}`);
    }
    assert((await headers("/fonts/lato_bold.ttf")).get("cache-control").includes("max-age=31536000"), "letters are kept for a year");
    assert((await headers("/icon.png")).get("cache-control").includes("max-age=0"), "what is not named is asked for as ever");
  });
}
