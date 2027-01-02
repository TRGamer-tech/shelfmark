// The imprint, the privacy notice, the page about deleting an account and the house rules: who is
// named on them, that both languages say the same things, and that what they say about the code is
// what the code says.

import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import type { Block, LegalPage, LegalTexts } from "../src/i18n/legal.ts";
import { STRINGS } from "../src/i18n/index.ts";
import { LEGAL } from "../src/i18n/legal.ts";
import { catalogueCount } from "../src/lib/catalogue/index.ts";
import { LEGAL_PATHS, PRIVACY_AS_OF, legalLangOf } from "../src/lib/legal.ts";
import { OPERATOR, operatorBlock } from "../src/lib/operator.ts";

const read = (path: string) => readFileSync(fileURLToPath(new URL(path, import.meta.url)), "utf8");

/** Every string in a tree of texts, with the path that leads to it. */
function strings(value: unknown, path = ""): [string, string][] {
  if (typeof value === "string") return [[path, value]];
  if (Array.isArray(value)) return value.flatMap((item, index) => strings(item, `${path}[${index}]`));
  if (typeof value === "object" && value !== null) return Object.entries(value).flatMap(([key, item]) => strings(item, path === "" ? key : `${path}.${key}`));
  return [];
}

const textOf = (page: LegalPage) =>
  strings(page)
    .map(([, text]) => text)
    .join("\n");

test("the name and the postal address of whoever runs the site appear only when they are filled in", () => {
  // Nothing filled in: the e-mail address alone.
  assert.deepEqual(operatorBlock({ name: "", address: [], email: "desk@shelf.example" }), { lines: [], email: "desk@shelf.example" });
  assert.deepEqual(operatorBlock({ name: "  ", address: ["", "   "], email: " desk@shelf.example " }), { lines: [], email: "desk@shelf.example" });
  // A name without an address, and the other way round.
  assert.deepEqual(operatorBlock({ name: "Ada Example", address: [], email: "desk@shelf.example" }).lines, ["Ada Example"]);
  assert.deepEqual(operatorBlock({ name: "", address: ["Shelf Lane 1", "1234 Booktown"], email: "desk@shelf.example" }).lines, ["Shelf Lane 1", "1234 Booktown"]);
  // Both: the name first, then the address line by line, and empty lines left out.
  assert.deepEqual(operatorBlock({ name: "Ada Example", address: ["Shelf Lane 1", "", " 1234 Booktown "], email: "desk@shelf.example" }), {
    lines: ["Ada Example", "Shelf Lane 1", "1234 Booktown"],
    email: "desk@shelf.example",
  });
});

test("as it stands the site names an e-mail address and nothing that was made up", () => {
  assert.equal(OPERATOR.email, "martin@schmidtbit.ch");
  assert.equal(OPERATOR.name, "");
  assert.deepEqual(OPERATOR.address, []);
  assert.deepEqual(operatorBlock(), { lines: [], email: "martin@schmidtbit.ch" });
});

test("each of these pages has an address in each language, and they are told apart by it", () => {
  assert.deepEqual(LEGAL_PATHS, {
    en: { imprint: "/imprint", privacy: "/privacy", removal: "/delete-account", rules: "/rules" },
    de: { imprint: "/de/impressum", privacy: "/de/datenschutz", removal: "/de/konto-entfernen", rules: "/de/regeln" },
  });
  // The Android app leads to the last two of them by these very addresses.
  assert.equal(legalLangOf("/rules"), "en");
  assert.equal(legalLangOf("/de/regeln/"), "de");
  // Each has a page of its own, in either language.
  for (const lang of ["en", "de"] as const) {
    for (const [kind, path] of Object.entries(LEGAL_PATHS[lang])) assert.match(read(`../src/app${path}/page.tsx`), new RegExp(`<LegalPage lang="${lang}" kind="${kind}" />`), path);
  }
  assert.equal(legalLangOf("/delete-account"), "en");
  assert.equal(legalLangOf("/de/konto-entfernen"), "de");
  assert.equal(legalLangOf("/imprint"), "en");
  assert.equal(legalLangOf("/privacy/"), "en");
  assert.equal(legalLangOf("/de/impressum"), "de");
  assert.equal(legalLangOf("/de/datenschutz"), "de");
  for (const path of ["/", "/de", "/login", "/confirmed", "/de/privacy", "/impressum", "/privacy/more"]) assert.equal(legalLangOf(path), null, path);
});

test("both languages say the same things, section by section", () => {
  const shape = (texts: LegalTexts) =>
    (["imprint", "privacy", "removal", "rules"] as const).map((kind) =>
      texts[kind].sections.map((section) => [section.id, section.blocks.map((block: Block) => ("operator" in block ? "operator" : "list" in block ? `list of ${block.list.length}` : "p"))]),
    );
  assert.deepEqual(shape(LEGAL.de), shape(LEGAL.en));
  const paths = (texts: LegalTexts) =>
    strings(texts)
      .map(([path]) => path)
      .sort();
  assert.deepEqual(paths(LEGAL.de), paths(LEGAL.en));
  for (const [path, text] of [...strings(LEGAL.en), ...strings(LEGAL.de)]) assert.notEqual(text.trim(), "", `${path} is empty`);
  // The same marks in the same places: a link or a number must not get lost in translation.
  const marks = (text: string) => (text.match(/\{\w+/g) ?? []).sort().join(" ");
  const english = strings(LEGAL.en);
  for (const [index, [path, text]] of strings(LEGAL.de).entries()) assert.equal(marks(text), marks(english[index][1]), path);
  // Section ids are what the list of questions links to.
  for (const lang of ["en", "de"] as const) {
    for (const kind of ["imprint", "privacy", "removal", "rules"] as const) {
      const ids = LEGAL[lang][kind].sections.map((section) => section.id);
      assert.equal(new Set(ids).size, ids.length, `${lang} ${kind}: every section has its own id`);
      for (const id of ids) assert.match(id, /^[a-z]+$/);
    }
  }
});

test("only marks the page knows are used, and whoever answers is named through the one place that holds them", () => {
  for (const lang of ["en", "de"] as const) {
    for (const [path, text] of strings(LEGAL[lang])) {
      for (const mark of text.match(/\{[^}]*\}/g) ?? []) assert.match(mark, /^\{(email|repository|count|(privacy|imprint|removal|rules|signin)\|[^}]+)\}$/, `${lang} ${path}`);
      // The address is never written into a text: it comes from lib/operator.ts.
      assert.ok(!text.includes("@"), `${lang} ${path} holds an address`);
    }
    for (const kind of ["imprint", "privacy"] as const) {
      const blocks = LEGAL[lang][kind].sections.flatMap((section) => section.blocks);
      assert.ok(blocks.some((block) => "operator" in block), `${lang} ${kind} says who answers`);
    }
  }
});

test("every catalogue the code asks is named, on both pages and in both languages", () => {
  const named = {
    en: ["Open Library", "Google Books", "Apple Books", "lobid", "German National Library", "K10plus", "swisscovery"],
    de: ["Open Library", "Google Books", "Apple Books", "lobid", "Deutsche Nationalbibliothek", "K10plus", "swisscovery"],
  };
  for (const lang of ["en", "de"] as const) {
    // As many names as the code has catalogues: one more of them means one more name here and on the pages.
    assert.equal(named[lang].length, catalogueCount());
    for (const name of named[lang]) {
      assert.ok(textOf(LEGAL[lang].imprint).includes(name), `${lang} imprint names ${name}`);
      assert.ok(textOf(LEGAL[lang].privacy).includes(name), `${lang} privacy notice names ${name}`);
    }
    // The number itself is filled in from the code, not written out.
    assert.ok(textOf(LEGAL[lang].privacy).includes("{count} "));
    assert.ok(!/\b(seven|sieben|7)\b/.test(textOf(LEGAL[lang].privacy)));
  }
});

test("the privacy notice keeps to what was asked of it", () => {
  for (const lang of ["en", "de"] as const) {
    const text = textOf(LEGAL[lang].privacy);
    // The three companies, and where they are.
    for (const name of ["Vercel Inc., USA", "Supabase Inc., USA", "GitHub Inc., USA"]) assert.ok(text.includes(name), `${lang}: ${name}`);
    // The fourth delivers the mails, and has the mailbox of whoever runs the site.
    const mail = textOf({ ...LEGAL[lang].privacy, sections: LEGAL[lang].privacy.sections.filter((section) => section.id === "mail") });
    assert.ok(mail.includes(lang === "de" ? "Infomaniak Network SA, Schweiz" : "Infomaniak Network SA, Switzerland"), `${lang}: who delivers the mails`);
    assert.ok(mail.includes("{email}"), `${lang}: what becomes of a mail to whoever runs the site`);
    // No region of a server is named: it is not known.
    assert.ok(!/Frankfurt|Ireland|Irland|Zurich|Zürich|eu-|us-east|us-west|region|Region/.test(text), `${lang}: a region`);
    // No certificates, contracts or safeguards are claimed.
    assert.ok(!/certif|zertifi|Standard Contractual|Standardvertrags|adequacy|Angemessenheit|Privacy Framework|ISO 27|SOC 2/i.test(text), `${lang}: a safeguard`);
    // The laws are named, without paragraph numbers.
    assert.ok(!/§|\bArt\.|\bArticle \d|\bArtikel \d/.test(text), `${lang}: a paragraph number`);
    assert.ok(text.includes(lang === "de" ? "EDÖB" : "FDPIC"));
    assert.ok(text.includes(lang === "de" ? "DSGVO" : "GDPR"));
  }
  assert.ok(textOf(LEGAL.en.privacy).includes("According to Google, ML Kit sends usage and diagnostic figures about itself to Google."));
  assert.equal(PRIVACY_AS_OF, "2027-01-02");
});

test("the page about deleting an account names the buttons as the app and the website do, and all that goes", () => {
  for (const lang of ["en", "de"] as const) {
    const text = textOf(LEGAL[lang].removal);
    // Google Play asks that the app is named, and that the way to delete can be found at once.
    assert.ok(text.includes("Shelfmark"), lang);
    assert.deepEqual(LEGAL[lang].removal.sections.slice(0, 2).map((section) => section.id), ["app", "web"]);
    for (const key of ["account_title", "account_delete", "account_delete_confirm"] as const) assert.ok(text.includes(STRINGS[lang][key]), `${lang}: ${key}`);
    // And the privacy notice leads there.
    assert.ok(textOf(LEGAL[lang].privacy).includes("{removal|"), lang);
  }
});

test("the house rules say what has no place among friends and what to do about it, with the words of the buttons, and only what the code does", () => {
  for (const lang of ["en", "de"] as const) {
    const page = LEGAL[lang].rules;
    const text = textOf(page);
    assert.equal(page.title, STRINGS[lang].rules_title);
    assert.deepEqual(page.sections.map((section) => section.id), ["no", "block", "report"]);
    // Every reason there is to report something is one the rules speak of, in as many points.
    const points = page.sections[0].blocks.find((block): block is { list: string[] } => "list" in block)!.list;
    assert.equal(points.length, 6);
    // Where it is done: the page is called what the navigation calls it, and the one who runs the site can be written to.
    assert.ok(lang === "de" ? text.includes(`«${STRINGS.de.tab_friends}»`) : text.includes("friends page"), lang);
    assert.ok(text.includes("{email}"), lang);
    // An account comes with them, and the sentence at the button that makes one says so too.
    assert.match(page.lead, lang === "de" ? /Mit einem Konto nimmst du sie an\./ : /With an account you accept them\./);
    assert.match(STRINGS[lang].rules_account, lang === "de" ? /nimmst du die Hausregeln an/ : /you accept the house rules/);
  }
  // Books are what this is about: what is written in one is nobody's offence.
  assert.ok(textOf(LEGAL.en.rules).includes("Books are books."));
});

test("the notice says what blocking and reporting keep, for how long, and who reads it", () => {
  const sentences = {
    en: [
      // shelfmark.blocks: the name from then, and nothing said to the one who is blocked.
      "Whom you have blocked, with their name at that moment and the day. They are not told.",
      // shelfmark.reports, and the housekeeping of shelfmark_ping.
      "who reported whom, the reason, what you wrote, and what there was to see (the name, the review or the note)",
      "Only the person who runs Shelfmark reads it. It is deleted 90 days after it was dealt with, and when either of the two accounts is deleted.",
    ],
    de: [
      "Wen du blockiert hast, mit dem Namen von damals und dem Tag. Die Person erfährt es nicht.",
      "wer wen gemeldet hat, der Grund, was du dazu schreibst und was zu sehen war (der Name, die Rezension oder die Notiz)",
      "Das liest nur die Person, die Shelfmark betreibt. Es wird 90 Tage nach der Bearbeitung gelöscht, und auch, wenn eines der beiden Konten gelöscht wird.",
    ],
  };
  for (const lang of ["en", "de"] as const) {
    const kept = LEGAL[lang].privacy.sections.find((section) => section.id === "account")!.blocks.find((block): block is { list: string[] } => "list" in block)!.list;
    for (const sentence of sentences[lang]) assert.ok(kept.some((entry) => entry.includes(sentence)), `${lang}: ${sentence}`);
    // They stand after the point about friends.
    const at = (word: string) => kept.findIndex((entry) => entry.includes(word));
    assert.equal(at(sentences[lang][0]), at(lang === "de" ? "Mit wem du befreundet bist" : "Who your friends are") + 1);
    assert.equal(at(sentences[lang][1]), at(sentences[lang][0]) + 1);
  }
  // And with the account it goes, as the page about deleting one says.
  assert.ok(textOf(LEGAL.en.removal).includes("your loans, your connections to friends, whom you blocked and what you reported."));
  assert.ok(textOf(LEGAL.de.removal).includes("deine Ausleihen, deine Verbindungen zu Freunden, wen du blockiert und was du gemeldet hast."));
});

test("the notice says what a loan between friends keeps, and nothing of the borrow requests that are gone", () => {
  for (const lang of ["en", "de"] as const) {
    const privacy = LEGAL[lang].privacy;
    const loans = privacy.sections.find((section) => section.id === "loans");
    assert.ok(loans, `${lang}: a section about loans`);
    const said = strings(loans).map(([, text]) => text).join("\n");
    // What the record on the server holds (the table shelfmark.loans), and how long.
    for (const word of lang === "de" ? ["ISBN", "Cover-Adresse", "Nachricht", "Zeitpunkt jedes Schritts", "Grund", "weglegen", "eines der beiden Konten gelöscht"] : ["ISBN", "cover address", "note", "moment of each step", "reason", "put away", "one of the two accounts is deleted"]) {
      assert.ok(said.includes(word), `${lang}: ${word}`);
    }
    // A book on loan appears in the borrower's library.
    assert.ok(said.includes(lang === "de" ? "in der eigenen Bibliothek der Person, die es ausleiht" : "in the borrower's own library"), lang);
    // Borrow requests were messages that were deleted once fetched, or after 90 days. No sentence says that any more: 90 days are what a report is kept, and nothing else.
    const whole = textOf(privacy);
    assert.ok(!/borrow request|Ausleih-Anfrage|as soon as the receiving device|sobald das empfangende Gerät/.test(whole), `${lang}: a sentence about borrow requests`);
    assert.equal(whole.match(/\b90\b/g)?.length, 1, `${lang}: a time of 90 days for something else than a report`);
  }
});

test("the notice says when an uploaded picture goes, and what the end of a friendship does to loans", () => {
  const sentences = {
    en: [
      // Pictures go when nothing shows them any more (lib/supabase/covers.ts, droppedCoverFiles), and all of them with the account.
      "A picture is removed once neither your library nor one of its earlier versions shows it any more.",
      "every cover photo you uploaded",
      // A removal that fails is not reported to the reader, so the notice has to say that it can happen.
      "Should a cover photo not let itself be removed, with its book or with the account, nothing tells you",
      // shelfmark_remove_friend ends the open questions and deletes no record.
      "Removing a friend deletes no loan: questions nobody answered yet end with it, and a book that is reserved or out stays a loan until it is back.",
    ],
    de: [
      "Ein Bild wird entfernt, sobald weder deine Bibliothek noch einer ihrer früheren Stände es zeigt.",
      "alle Cover-Fotos, die du hochgeladen hast",
      "Lässt sich ein Cover-Foto einmal nicht entfernen, mit seinem Buch oder mit dem Konto, sagt dir das niemand",
      "Wer eine Freundschaft beendet, löscht damit keine Ausleihe: Fragen, auf die noch niemand geantwortet hat, enden damit, und ein Buch, das reserviert oder unterwegs ist, bleibt eine Ausleihe, bis es zurück ist.",
    ],
  };
  for (const lang of ["en", "de"] as const) {
    const whole = textOf(LEGAL[lang].privacy);
    for (const sentence of sentences[lang]) assert.ok(whole.includes(sentence), `${lang}: ${sentence}`);
  }
});

test("the notice says what the server keeps of earlier versions and of who joined, and how notifications are made", () => {
  const sentences = {
    en: [
      // shelfmark.vault_history: ten at most, listed and brought back by the owner only, gone with the account.
      "Up to ten earlier versions of that library",
      "Only you can list them and bring one back.",
      "What you delete from your library can therefore still be in an earlier version",
      "removes your library and its earlier versions",
      // shelfmark.friendships.joined and created_at.
      "whether they came by your code or you by theirs",
      "the app and the website tell you when somebody joined that way",
      // No push service: the browser makes the notification from what the open page finds.
      "Nothing is sent to a push service, so nothing can be told while no tab of Shelfmark is open.",
      "the website asks only when you press the button for it",
      "that you put the card about notifications away",
    ],
    de: [
      "Bis zu zehn frühere Stände dieser Bibliothek",
      "Nur du kannst sie auflisten und einen zurückholen.",
      "kann darum noch in einem früheren Stand stehen",
      "entfernt deine Bibliothek und ihre früheren Stände",
      "ob die Person über deinen Code dazugekommen ist oder du über ihren",
      "darum sagen dir App und Website, wenn jemand so dazugekommen ist",
      "An einen Push-Dienst wird nichts geschickt, darum kann nichts gemeldet werden, solange kein Tab von Shelfmark offen ist.",
      "die Website fragt nur, wenn du den Knopf dafür drückst",
      "dass du die Karte zu den Mitteilungen weggelegt hast",
    ],
  };
  for (const lang of ["en", "de"] as const) {
    const whole = textOf(LEGAL[lang].privacy);
    for (const sentence of sentences[lang]) assert.ok(whole.includes(sentence), `${lang}: ${sentence}`);
  }
  // No company is named for notifications: there is none between the browser and the reader.
  assert.ok(!/Firebase|FCM|APNs|Web Push|OneSignal/i.test(textOf(LEGAL.en.privacy) + textOf(LEGAL.de.privacy)));
  assert.equal(PRIVACY_AS_OF, "2027-01-02");
});

test("what the notice says about the browser is what the code keeps there", () => {
  // Every key the website writes into the storage of the browser, found in its own code.
  const sources = ["../src/lib/adults.ts", "../src/lib/supabase/api.ts", "../src/lib/supabase/here.ts", "../src/lib/visitor.ts", "../src/components/i18n.tsx", "../src/components/Providers.tsx", "../src/components/theme.tsx", "../src/lib/palette.ts", "../src/components/timer.tsx", "../src/components/cart.tsx", "../src/components/library.tsx", "../src/components/telling.tsx", "../src/components/auth.tsx", "../src/app/login/page.tsx", "../src/app/settings/page.tsx", "../src/components/AppShell.tsx"];
  const keys = new Set<string>();
  for (const path of sources) for (const match of read(path).matchAll(/["`](shelfmark\.[a-z]+)/g)) keys.add(match[1]);
  // One entry of the notice for each of them. A new key means a new sentence there.
  assert.deepEqual([...keys].sort(), ["shelfmark.adults", "shelfmark.auth", "shelfmark.card", "shelfmark.cart", "shelfmark.lang", "shelfmark.last", "shelfmark.loans", "shelfmark.name", "shelfmark.notice", "shelfmark.notify", "shelfmark.palette", "shelfmark.ping", "shelfmark.published", "shelfmark.theme", "shelfmark.timer"]);
  const section = LEGAL.en.privacy.sections.find((s) => s.id === "browser");
  const list = section?.blocks.find((block): block is { list: string[] } => "list" in block);
  // Language, daily check, sign-in, whose it was last, theme (two keys), timer, book cart, books for adults, news told (loans, friends, due
  // books), fingerprint of what was shared, name, the card of the shelf, the card about notifications: thirteen entries, and the note for the
  // next page as a sentence. The fourteenth is the library itself, which lies in the database of the browser (lib/kept.ts).
  assert.equal(list?.list.length, 14);
  // What is remembered of the news is one entry of the browser (lib/news.ts, NewsMemory), and the notice names its three
  // parts. The fourth, how many reports wait, is only ever there for whoever runs the site, who wrote the notice.
  const told = list?.list.find((entry) => entry.includes("loans stood")) ?? "";
  for (const part of ["which friends it has seen", "that they are due"]) assert.ok(told.includes(part), part);
  // What goes with the sign-in when the reader signs out is what the notice says goes.
  const signOut = /const signOut = [\s\S]*?\}, \[client\]\);/.exec(read("../src/components/auth.tsx"))?.[0] ?? "";
  for (const key of ["shelfmark.published", "shelfmark.timer", "shelfmark.loans", "shelfmark.cart", "adultsKey(id)", "forgetKept()"]) assert.ok(signOut.includes(key), `signing out removes ${key}`);
  assert.equal(list?.list.filter((entry) => entry.includes("Signing out removes")).length, 7);
  // Deleting the account takes the same with it, also when the sign-in can no longer be asked whose it is.
  const deleting = /const deleteAccount = [\s\S]*?\n {2}\};/.exec(read("../src/app/settings/page.tsx"))?.[0] ?? "";
  for (const key of ["shelfmark.published", "shelfmark.loans", "adultsKey(user.id)", "forgetLast("]) assert.ok(deleting.includes(key), `deleting the account removes ${key}`);
  // The book cart stays in the browser (components/cart.tsx), and the notice says so in both languages.
  const cart = list?.list.find((entry) => entry.includes("book cart")) ?? "";
  assert.ok(cart.includes("None of it goes to your account."), cart);
  const german = LEGAL.de.privacy.sections.find((s) => s.id === "browser")?.blocks.find((block): block is { list: string[] } => "list" in block);
  assert.ok(german?.list.some((entry) => entry.includes("Bücherwagen") && entry.includes("Nichts davon geht an dein Konto.")));
  // No cookie is set anywhere in the code of the website.
  for (const path of [...sources, "../src/lib/visitor.ts", "../src/app/layout.tsx", "../src/app/download/route.ts", "../src/app/api/keepalive/route.ts", "../src/app/api/books/search/route.ts"]) {
    assert.ok(!/cookie/i.test(read(path)), `${path} speaks of cookies`);
  }
  // Cover pictures are asked for without saying which page they are for.
  for (const path of ["../src/components/BookCover.tsx", "../src/components/BookForm.tsx"]) {
    for (const tag of read(path).match(/<img [^>]*>/g) ?? []) assert.ok(tag.includes('referrerPolicy="no-referrer"'), `${path}: ${tag}`);
  }
});

test("the texts follow the writing rules of the project", () => {
  // Written as numbers, so that this file does not hold the characters it forbids.
  const forbidden = new RegExp(`[${String.fromCharCode(0xdf, 0x2014)}]`);
  for (const [path, text] of [...strings(LEGAL.en), ...strings(LEGAL.de)]) assert.ok(!forbidden.test(text), path);
  // German is written with its umlauts, and the Swiss way where the sharp s would stand.
  const german = textOf(LEGAL.de.privacy);
  for (const word of ["gelöscht", "Bücher", "für", "ausser", "aussen"]) assert.ok(german.includes(word), word);
});
