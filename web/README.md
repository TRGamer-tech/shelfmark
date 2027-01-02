# Shelfmark on the web

The website of Shelfmark. A visitor finds a front page that says what Shelfmark is, hands
over the Android app and leads to the sign-in. Signed in, the library you keep on your
phone is in your browser: same shelves, same lists, same themes and ornaments, because
both show the same document, kept in a Supabase project (see `../supabase/README.md`,
which is the contract this site is written against).

It is a Next.js app (App Router, React, TypeScript, plain CSS). Runtime dependencies are
`next`, `react`, `react-dom` and `@supabase/supabase-js`, nothing else.

## How it is built

- The front page (`/`, and `/de` in German), the imprint, the privacy notice and the
  house rules are drawn by the server and read without scripts. Everything of the library
  is drawn in the browser after signing in. Those pages are static, and the server only answers the
  book search (`/api/books/...`), the download link (`/download`) and the daily check
  (`/api/keepalive`).
- The address of the site itself serves two pages: the front page for a visitor and the
  shelf for somebody who is signed in. A small script in the head decides which, before
  the first paint, from whether this browser remembers a sign-in (`src/lib/visitor.ts`),
  so that nobody sees the front page flash by on the way to their shelf.
  `src/components/Entrance.tsx` then keeps the two apart. Everything behind the sign-in
  (`src/components/Providers.tsx`) is fetched from there, and only for somebody who is signed in
  or about to be: who reads the front page or the imprint loads nothing of the library.
- A script that gets lost on the way (a weak connection, a proxy that refuses it, a site that was
  published anew a moment ago) would leave the reader before a first screen that never ends. A
  watch in the head (`src/lib/arrival.ts`) loads such a page anew, once in five minutes at the
  most. If that does not help, a slip of paper says so, with a button (`src/components/Lost.tsx`);
  the same slip stands on a page that could not be drawn (`src/app/error.tsx`). What the frame of
  the site draws itself, the shelf above all, has nets of its own (`Providers.tsx`, `src/app/global-error.tsx`).
- The site is built for the browsers named under `browserslist` in `package.json`, the oldest of them
  Safari 15.4, which is the last one of many an iPhone. A browser that cannot read one of the scripts
  is told by the same watch that it is too old. No setting of the build takes an expression that looks
  behind out of a script, so `npm run lint` refuses it. What a browser of that age does not have is
  asked for before it is used, or done without (`src/lib/within.ts`).
- Without a connection the site is not left. The frames of the pages are fetched ahead and kept for a
  day, and what was never fetched is waited for (`next.config.ts`).
- A long shelf is drawn only around the screen (`src/components/nearby.tsx`). A compartment or a line far
  from it has its height and a plain link for each book, so that the page is as long as all of it, and
  keyboard, screen reader and the search of the browser find every book.
- The pages before the sign-in (`src/components/landing/`, `FrontDesk.tsx`,
  `Confirmed.tsx`, `src/components/legal/`, `src/app/front.css`) look the same for
  everybody: the app's Cocoa theme as the room and its Paper theme for what is read or
  filled in. The two shelves on the front page are the shelves of the library
  (`Shelves.tsx`), not pictures of them.
- The link of a mail is understood wherever it lands (`src/lib/supabase/links.ts`,
  `src/components/auth.tsx`). The site reads what stands behind the `#` itself, wipes it
  from the address by replacing the entry in the history, and only then takes the
  sign-in, so that neither a reload nor the Back button plays a link again. The link of a
  confirmation mail, and any link that does not work any more, ends on `/confirmed`.
  Anybody can send a link that carries a sign-in of their own. So only the kinds the server sends
  are taken, and where somebody else is signed in, or was the last time, the page asks first
  (`src/lib/supabase/here.ts`, `LinkQuestion.tsx`).
- The imprint (`/imprint`, `/de/impressum`), the privacy notice (`/privacy`,
  `/de/datenschutz`), the page about deleting an account (`/delete-account`,
  `/de/konto-entfernen`) and the house rules (`/rules`, `/de/regeln`) take their words from
  `src/i18n/legal.ts`. The app links to them as well, so their addresses stay. Whoever runs the site is
  named in one file, `src/lib/operator.ts`: an e-mail address, and a name and a postal
  address that are shown once they are filled in. The privacy notice says only what the
  code does, and tests hold some of it against the code (which entries the site keeps in
  the browser, that no cookie is set, which catalogues are asked). Whoever changes what
  is stored or sent changes the sentence about it, in both languages, and the date in
  `src/lib/legal.ts`.
- `src/lib` holds the logic, free of React and tested by itself: the library document and
  its defaults (`model.ts`), every change a reader can make (`mutations.ts`), what is done to
  several books at once (`several.ts`), saving by
  revision with the conflict path (`sync.ts`), what changed between two documents
  (`patches.ts`), what the browser keeps for the next visit (`kept.ts`), whether two records
  are the same book (`sameBook.ts`), what friends get (`share.ts`, `social.ts`),
  loans between friends (`loans.ts`), what can be reported (`report.ts`), what is news and how the reader is told (`news.ts`,
  `notices.ts`, `browserNotices.ts`), the earlier versions the server keeps (`history.ts`),
  statistics (`stats.ts`, `insights.ts`), the shelf (`shelf.ts`), which books are away
  (`away.ts`), the book cart (`cart.ts`), the festive season (`festive.ts`,
  `fireworks.ts`), themes (`theme.ts`) and the walls behind the shelves (`walls.ts`), the
  bookcase (`wood.ts`, `room.ts`), its ornaments (`ornaments.ts`) and its light (`light.ts`,
  `lightwork.ts`, `roomlights.ts`),
  the seven book catalogues (`catalogue/`), lists of books from other apps
  (`csvImport.ts`) and the reading timer (`timer.ts`). Most of it is a port of the Kotlin
  code of the app, file by file, and says so at the top.
- `src/components/library.tsx` keeps the library in memory. Every change goes through
  its `mutate`: shown at once, saved right after, applied again to the fresh document
  when another device saved in between.
- Only what changed goes over the line, from and to a server that can do that
  (`../supabase/README.md`, "Saving what changed"). The entries of the library are never
  changed in place, so what did not change is the same object in the document before and
  after, and a star is found without comparing thousands of books. Where the two sides do not
  come to the same number of entries, the whole library is sent or fetched once. To an older
  server the store speaks as ever: `test/sync.test.ts` tells every story to both kinds.
- The browser keeps the library and the shelves of friends in its database (IndexedDB), for
  one account and until it signs out. They are the ground for the question "is there anything
  newer than this?", and nothing of them is shown before the server has answered it.
- A library the website cannot read is never replaced (`../supabase/README.md`, the
  paragraph of that name). `inspectVault` in `model.ts` reads strictly what the server
  holds: a document that is no object, misses a field the app has no default for, holds
  a value of the wrong kind, or names a `format` higher than `VAULT_FORMAT` is not
  opened. The store (`sync.ts`) then stops, on the first fetch, on a later look and in
  the middle of a save alike: the page says that the website needs an update or that
  the library is damaged, and nothing is written until the document can be read again.
  An account that never saved anything (revision 0) is the one case in which the
  website writes without having read. A word the website does not know where the app
  has a fixed set (a status, an ownership, a format, an ornament, the kind or the
  rhythm of a goal, a view, an order, a theme) does not stop anything: it is kept as
  the text it is and written back unchanged, like a field the website does not know.
  Where such a word is shown, the page falls back to the usual picture without
  touching the word. A backup file is read by the same rules.
- A loan between friends is one record on the server that lender and borrower both read
  (`../supabase/README.md`, "Loans"). The website keeps no copy of it: what it shows is
  what the last look at the server said. After every such look `followLoans` brings the
  books in line with the loans, through `mutate` like any edit: a book that is out
  carries who has it, and a book that came in stands on the borrower's shelf. The Android
  app does exactly the same, and tests on both sides use the same values. Which books
  can be asked for is published again whenever a loan changes it. The one piece
  (`src/components/Loans.tsx`) that shows how a loan stands, with exactly the steps the
  server allows from there, is used on the page of the loans, on the page of a book and
  on a friend's shelf. Three edges, as the contract has them: a friend without a name
  stands on a book as `?` (an empty name would mean that the book is at home), whatever
  ends a loan by hand on a book whose loan the server no longer tells of empties
  `loanId` too, and a book that is part of a loan which is not over cannot be deleted.
- `src/i18n/app-en.ts` and `app-de.ts` are the texts of the Android app, converted once
  with `node scripts/convert-strings.mjs`. `web-en.ts` and `web-de.ts` add what only the
  website needs. Run the script again when the app's `strings.xml` changed.
- Fonts (Playfair Display, Lato, EB Garamond, Caveat, Courier Prime, Reenie Beanie) are in `public/fonts` with their licence texts.

## Environment variables

| Variable | What it is |
| --- | --- |
| `NEXT_PUBLIC_SUPABASE_URL` | Address of the Supabase project on which `supabase/schema.sql` has been run |
| `NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY` | The publishable key of that project |
| `NEXT_PUBLIC_SUPABASE_PUBLISHABLE_DEFAULT_KEY`, `NEXT_PUBLIC_SUPABASE_ANON_KEY` | Other names for the same key. The first of the three that is set is used |
| `GOOGLE_BOOKS_API_KEY` | Optional, server side only. Google Books often refuses searches without a key |
| `NEXT_PUBLIC_SITE_URL` | Optional. The address of the site, for the addresses in link previews. On Vercel it is known without this |
| `SHELFMARK_GITHUB_API` | Optional, server side only. Asked instead of `https://api.github.com` for the releases of the app. The tests point it at a recording |

Only the publishable key is used. It is meant to be public: what a caller may do is
decided by the server for the signed-in account. The values are read when the site is
built. Built without them, the site shows a plain page that says the server is not
configured. `.env.example` lists them.

## Running it locally

Node 22 and npm. Then, against the stand-in for Supabase that comes with the repository
(it needs Python with psycopg2 and a local PostgreSQL):

```sh
createdb shelfmark_web
psql -d shelfmark_web -v ON_ERROR_STOP=1 -f ../supabase/local.sql -f ../supabase/schema.sql
python3 ../supabase/dev_server.py --dsn "dbname=shelfmark_web" --port 54340 &

npm install
NEXT_PUBLIC_SUPABASE_URL=http://127.0.0.1:54340 \
NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY=sb_publishable_local_development \
npm run dev
```

Open http://localhost:3000, create an account, add a book. Against a real project, put
its address and key into `.env.local` instead.

## Testing

```sh
npm test         # unit tests of everything in src/lib (Node's own test runner, no extra packages)
npm run lint     # the writing rules of the project, and the type check
npm run build    # must also pass with no variable set
npm run e2e      # the built site in a real browser
```

`npm test` covers the defaults and the round trip of the contract samples
(`test/fixtures/samples`, copies of `../supabase/samples` that are compared with the
originals when those are there), `buildLibrary` against the two library samples to the
byte, the status rules, statistics, calendar, recap and milestones (the cases of the
app's Kotlin tests), ISBNs, the catalogue parsers against recorded answers, saving with
conflicts against a server in memory, a library that cannot be read (what stops the
sync, what passes through untouched, and that nothing is written over it), what another
cover does to a book, which pictures a save leaves without a book and the requests for
uploaded pictures, loans between friends (who may take which step, what is news and
that it is told once, what waits and what is due, how the books follow the loans, with
the values the app is tested with as well), friends who join and books that are due
(told once, never from an answer that comes in late), blocking and reporting (what is sent,
where the other side wrote something, when blocking is proposed, and that only whoever runs
the server hears of a report), the notices at the foot of the
page, notifications of the browser (when the reader is asked, what goes to the
browser and what stays in the page, one per loan, what a click leads to, against a
stand-in for the browser), earlier versions of the library, what the address says after every kind of mail link and where
each kind leads, the script that decides between front page and shelf, picking the newest
release of the app, the words, numbers and colours of the front page, the imprint, the
privacy notice and the house rules (who is named on them, and what they say about the code),
the reading timer, which books are away (every case of the contract, the loans that move a book in
and out of it, and that its outline can be seen in every theme), the book cart (putting
books on it and off, the settings for all and for one, books that stand on the shelf
already, shelving as one change, and what the browser keeps of it, also when it is
damaged), books that stand face out (the rule, for each shelf by itself and for libraries
from before that, their size, that they never lean and nobody
leans on them), several books at once (which are chosen, that every deed is one change that
can be made again on a fresh document, and that taking it back leaves alone what happened in
the meantime), how far a chosen book is pulled out and what is seen of it then, the festive season and its three phases against the table of the
contract (`test/fixtures/samples/festive-season.json`), with its lights, snow and
fireworks kept still where no movement is wanted, the plan of the fireworks (never more
than three bursts at once, never two within 1.2 seconds), how the light of a burst rises
and fades, what a slow device gets, and the confetti of a board, the bookcase (the material
of every spine against `test/fixtures/samples/spine-styles.json`, that every title can be
read and none stands on a box, how a title and a surname share a spine, the measures of
the bookcase and that the stylesheet has the same ones, how the shelves are shared out
between two bookcases, where the timber is cut, which tops and sides of the books are
seen, the walls against `public/shelf/walls.json` and the wall of every theme against the
table of the contract, `test/fixtures/theme-walls.json`, which wall hangs, that only that
one is loaded, that the words on the labels and the outline of a book that is away can be
read on every point of every wall in every theme, also in the dark of New Year and in the
light of a burst, and that snow and confetti take their colours from the wall), decorating
the shelf (which shelves there are to decorate, that every wall has its picture, its relief,
its swatch and its names, the measures of the view, and that nothing it changes is anywhere
else as well), the ornaments against `public/shelf/orn/ornaments.json`, the light against the answers of the
reference (`test/fixtures/light-cases.json`, a copy of `../tools/render/reference`), what a
lamp does to the books beside it, the pages of paper against the cases the app has as well
(`test/fixtures/paper-cases.json`: where a cutting lies and in which colour, what a stamp says,
what stands on the due-date slip), and the texts. The
importer of lists from other apps is tested with the cases of
the app's Kotlin test on the same two files (`test/fixtures/goodreads_export.csv` and
`storygraph_export.csv`, copies of the app's test fixtures that are compared with the
originals when those are there), so that the phone and the website read a list alike.
`test/fixtures/old` holds files as they were written before loans were kept on the
server (a borrow request, its answer, a library that carries requests): the contract
no longer has samples of them, and the website still has to read them for what they are.

`npm run e2e` needs Playwright with Chromium installed once for the machine (not as a
dependency of this project: `npm install -g playwright`, with `NODE_PATH` pointing at the
global modules) and a PostgreSQL with the schema loaded as above. It then does the rest
by itself: starts the stand-in server twice (port 54340, and 54341 in the mode where new
accounts confirm their e-mail address), builds the site twice (with a server into
`.next-e2e`, without one into `.next-plain`), starts both (ports 3210 and 3211) and a
small server that answers for the seven catalogues and for GitHub's list of releases
from recorded answers (port 3212). The second site cannot reach GitHub at all, which is
how the download link and the front page are tested without it.
Set `SHELFMARK_E2E_DSN` if the database is not
`host=127.0.0.1 port=54329 user=postgres dbname=shelfmark_web`. `npm run e2e -- --no-build`
reuses the last build, and `npm run e2e -- --only=timer` runs only the tests whose name
holds that word, `--only=timer|cart` those of both (for tests that stand on their own: most
build on the ones before them). `SHELFMARK_E2E_PORTS=10` adds ten to every port, so that several
runs can go side by side, each in a checkout and with a database of its own.
Every test browser gets a stand-in for the notifications of the browser, which notes what would
be shown instead of showing it, and a way to take a page out of sight: a test browser
does neither by itself. A stand-in server that already answers on one of the two ports is
used as it is, so stop an old one after `supabase/dev_server.py` changed. The links of
mails are played with the helpers of the stand-in (`/auth/v1/dev/confirm`,
`/auth/v1/dev/recovery`), which hand out what the link in a real mail would lead to.

The bookcase is drawn with WebGL. A test machine without a graphics chip draws it with the
processor, which takes long, so the tests have it drawn coarsely and only the pictures
sharply. The page listens to four words on `window` for that, which nobody else sets:
`__sceneSharpness` (points a pixel), `__keepUp` (the fireworks do not step down for a slow
device), `__burst` (one burst, held at a moment) and `__bursts` (a list the page notes its
bursts in). One test measures the frames of a full library while it scrolls, also in front of
another wall and while it is decorated, and on New Year's Eve, with the processor slowed down
four times, and leaves the numbers in
`e2e/output/frame-times.json`: the work of the page itself, and apart from it the time it
takes to hand over the picture the processor drew, which a graphics chip spares. The
pictures `same-*` and `wall-*` show the library of
`../tools/render/reference/showcase-vault.json` in the frame of the app's own pictures of it
(`same-*`, `160_wall_*` and `161_new_year_night_sky` among those its tests leave in
`app/build/outputs/roborazzi`), to be laid side by side. What is new about a book, its timer, the
quotes, the friends and the loans is tested in `e2e/paper.mjs`, which `run.mjs` runs near the end. What a page
does when something goes wrong (nothing is saved, no connection, an error), what it says to whoever
hears it, and how much it loads is in `e2e/pages.mjs`. The
pictures `paper-*` show `../tools/render/reference/showcase-pages.json` on 26 December 2026, like
the app's `paper_*`. What goes over the line on a visit, what the browser keeps for the next one, and
what becomes of an edit when the sign-in ends is tested after that, in `e2e/visits.mjs`. Those
tests know both kinds of server: with one that only takes whole libraries they ask for less.

The run leaves pictures in `e2e/screenshots` and the library of its test account, as the
server holds it, in `e2e/fixtures/vault-from-web.json`. A test of the Android app reads
that file to prove that the app understands what the website writes.

## Deploying on Vercel

- Root directory: `web`. Framework: Next.js. Build and install commands: the defaults.
- Environment variables: the ones above. The Supabase integration of Vercel sets them
  by itself.
- `vercel.json` asks for a cron job that calls `/api/keepalive` once a day. A free
  Supabase project is put to sleep when its database sees no activity for a week, and
  this is that activity. Every browser that opens the site says hello once a day as well.
- In the Supabase project: run `supabase/schema.sql`, and under Authentication, URL
  configuration, set the site URL to the address of the website and allow
  `https://<your site>/**` as a redirect. The site names two pages for the links in its
  mails to lead to: `/confirmed` for a confirmation mail and `/reset` for a "forgot
  password" mail. The site URL must be an address anybody can open, not one that Vercel
  protects with a login of its own.
- `/confirmed` says what the link of a confirmation mail did: the address is confirmed
  and this device is signed in, or it is confirmed and the way on is to sign in. The same
  words serve somebody who made the account in the Android app. A link that is too old
  or was used before lands there as well and is told what that usually means. A mail that
  names no page, as older versions of the app send them, leads to the site URL itself,
  and the site takes the reader on to `/confirmed` or `/reset` from there.
- `src/lib/operator.ts` says who runs the site. The imprint and the privacy notice show
  the e-mail address alone until a name and a postal address are filled in there. The house
  rules promise that every report is looked at: `../supabase/README.md`, "Blocking and
  reporting", says how to be told of them and where they are read.
- `/download` redirects to the newest `.apk` among the releases of the project on
  GitHub, pre-releases included, and to the list of releases when GitHub cannot be
  asked. The front page names the version and size from the same answer, which is kept
  for five minutes in one place for both, and speaks without them when it knows nothing.
  The build needs no network.

## What the website leaves to the phone

The website does what the app does, with these exceptions:

- Scanning a barcode with the camera. On the website an ISBN is typed or pasted.
- Reading a quote off a page with the camera (text recognition). On the website a quote
  is typed or pasted.
- Zip files. The backup the phone saves is a zip that also holds the photos of covers,
  and some apps export their lists as a zip of tables. The website saves and restores a
  backup as one `.json` file, which the phone reads as well, and imports a list as one
  `.csv` file. It says so when it is given a zip.
- The library file of the desktop Shelfmark, which the phone accepts as a backup.
- Telling the reader anything while no tab of the site is open. There is no push
  service: the phone looks in the background and shows a notification, the website
  can only do that from an open tab (see "Notifications" below). What happened in the
  meantime is said the next time the site is open.
- "Which library counts?", with its choice to merge. That question comes up when a
  phone that already holds books signs in to an account that holds others. The website
  has no library before signing in, so there is never a second one to choose or merge.

## Notes

- The pages are places (`../tools/render/reference/PAGES.md`, which the app follows as well;
  `src/components/paper/`, `src/app/paper.css`). No page has a bar. Things lie on a desk or hang
  in front of the wall, and the way around is a card index at the lower edge (`frame.tsx`): five
  tabs, and a tap on the tab of the open page, a pull at it or the key `/` pulls up its card.
  What the bars held stands there, and each page puts it there itself (`IndexCard`). While a card
  is up it is one more step in the history, so Back puts it down; whoever chooses on it what the
  shelf is to show finds it put back and the shelf at its top. The first two times the site is
  opened in a browser the card of the shelf looks out of the box for a moment (`shelfmark.card`).
  A page behind one of the five has a ribbon as its way back, which winds itself up when words
  pass below it, and on a phone no index. A dark theme is the night: the papers lie under a lamp,
  the desk is walnut (`data-light`), and leather and ribbon have the colour of the theme
  (`bindingOf` in `src/lib/paper.ts`). The pictures in `public/library` and the places on them
  (`src/lib/parts.ts`) come from `../tools/render/pack_library.py`. A paper is a grey texture
  multiplied with a colour in its own background, white pieces get their colour once on a canvas
  (`tint.ts`), and nothing is blurred, masked or turned anew while a page scrolls.
- A book without a picture has a cover of cloth with its title printed on it
  (`src/lib/coverPrint.ts`, the same rules as in the app). The title gets smaller until its
  longest word fits, and only a word that does not fit even then is parted, with a hyphen and
  where one would when speaking.
- The page of a book is the book, lying open (`/book`, `src/components/paper/openbook.tsx`): on a
  phone its right-hand page with four paper tabs behind it, from 1100 pixels on both pages, and
  what flows begins on the left one. The cover is a plate beside the title, which gets smaller
  until it takes three lines and none of its words is broken. The days are stamps: the date field
  of the browser lies over each of them, and is only seen by whoever writes in it with the
  keyboard. A tap on the pages that are read logs a session, a status that was changed can be
  taken back for a moment, and "Ex Libris" has the name of the reader's profile.
- Quotes are cuttings from the pages of their books, and friends are library cards. How a cutting
  is cut, marked and turned comes from its id, so it always looks the same, and as in the app
  (`src/lib/cuttings.ts`, `src/lib/paper.ts`). The loans look out of a pocket on the friends page
  on a due-date slip: four at most, the nearest day first (`src/lib/dueslip.ts`). Date stamps have
  months of three letters of their own (`src/lib/stamps.ts`), whatever a browser would write. The
  styles of all these pages are in `src/app/paper-pages.css`.
- The reading timer (`/book/timer`, reached from the "Reading" tab of a book) is kept in the
  storage of the browser, one per account: which book, when it was started, and what was counted
  before the last pause. It goes on through other pages, a reload and a closed tab, and a strip
  of paper behind the tabs of the card index, or at the lower edge of a page without one, leads
  back to it. It is not part of the library, a stopwatch on one screen means nothing on another.
  "Stop and log" opens the form for a reading session with the minutes filled in. There is one
  timer: starting it for another book asks first, because the time it holds would be lost.
- Books that are away (`../supabase/README.md`, "Books that are away"; `src/lib/away.ts`).
  A book that is lent, by a loan or by hand, and a borrowed book that was given back
  before it was finished stand see-through with a dashed outline in the colour `--away`,
  which every theme works out so that it can be seen on the page, on a card and on the
  shelf. Spines, covers, the list, the shelves of the reader's own lists, search and
  filters, the card of the book being read and the cover on the book page draw it so;
  statistics, calendar, recap and milestones do not. Only the picture is see-through: in
  the list the title and the author keep their contrast. The words ("Lent to Bo") are
  part of the name of a spine or a cover, and written next to the book where there is
  room. The change between away and here fades, unless the reader turned the lively
  shelf off or the system asks for less movement.
- The book cart (`/add/cart`, `src/lib/cart.ts`, `src/components/cart.tsx`). Every search
  result, a book found by its ISBN and a book typed in by hand can go onto the cart instead of
  straight onto the shelf. On the cart, status, ownership and the reader's own lists are set for
  all books at once, and a book that is opened and changed keeps its own settings from then on
  (a list chosen where the book was found or typed in counts as such a change). A book that
  stands on the shelf already, by the rule of the import below, is marked and left out unless it
  is wanted all the same. Shelving is one change to the library and so one save. The covers that
  are missing are looked for afterwards and saved together. Shelving or emptying the cart takes
  the books off it and leaves the settings for all as they were, for the next pile, as the app
  does. The cart is kept in the storage of the browser, one per account (`shelfmark.cart.<user
  id>`), never on the server, and goes when the reader signs out. While it holds books, a
  leather label on the page to add books leads to it and counts them, and on every other page a
  small flag on the tab of the shelf does. A picture uploaded for a book typed in by hand goes
  onto the cart with it, and is taken off the server when the book leaves the cart without being
  shelved.
- Face out (`../supabase/README.md`, "Face out"). In the spine view a book can show its
  cover instead of its spine: as tall as its spine would be and as wide as a cover of that
  height, upright, and nobody leans on it. Every shelf it stands on has a say of its own
  (`faceOut` on the book for the shelf of its status, on the link for a list): it can show its
  cover among the unread books and its spine on a list. It is turned on its page ("Show the
  cover", with a box to tick for every shelf it stands on, that of its status first), and on
  the shelf, for that shelf alone, by its context menu: a right click, the context menu key or
  Shift+F10 on a book that has the focus (the focus stays on it), or a long press on a
  touch screen. A notice says which way it turned, and where. A link from before lists had a
  say follows the shelf of the status until the book is turned there; then what was seen on
  the list is written down first (`setFaceOut` in `mutations.ts`), so that nothing else on the
  shelves moves. "Show what I am reading with its cover", under "Decorate the shelf", turns
  every book on the shelf "Reading"; there such a book is not turned back by itself, and its
  page says why. The cover view and the list do not change.
- Several books at once (`src/lib/several.ts`, `src/components/choosing.tsx`, `Selecting.tsx`).
  "Select several" is the first thing to do on the card of the shelf. Then a tap on a book, or
  the space bar, chooses it or lets it go, on every shelf it stands on and in every view, and
  opens nothing; what stands on the shelf, the names of the shelves and "Continue reading" rest.
  Filters, search, view and order go on working ("Show" unfolds them), and what is chosen stays
  chosen when it is out of sight. A card that stands at the foot in place of the card index,
  with how many they are on its tab, moves the books to another list, puts them on lists of
  one's own (a box is half where only some of them are on the list, and changes nothing unless
  it is touched), says whose they are, makes them favourites, or deletes them after a question.
  Each of these is one change and one save, and a notice offers to take it back, all but
  deleting. A book that is out on a loan is left alone where the page of the book would not let
  it be changed either, and the notice says how many. It is part of the address (`/?select`), so
  Back ends it, as Escape and the cross do. There is no long press to begin it: on the website
  that turns a book, or belongs to the browser. What is chosen is kept beside the state of the
  page, and each book asks for itself whether it is among it, so a tap draws that book anew and
  nothing else. A chosen book is pulled out of its row by ten pixels (`PULLED` in `room.ts`). It
  is no part of what the light is worked out from: the scene lifts the planes of that one book,
  on the clock of its CSS transition, and keeps every light and picture it has (`pull` in
  `Space.tsx` and `scene.ts`); without WebGL a class of the stylesheet does the same.
- The festive season (`../supabase/README.md`, "The festive season"; `src/lib/festive.ts`). From
  the first Sunday of Advent to 6 January, decided in the browser from the reader's own calendar
  day each time the shelf is drawn and stored nowhere, snow falls over the painted wall and
  behind the shelves (in the list behind the sheet). The season has three phases. Until 26
  December every board carries a string of fairy lights below the books, which light the board
  and what stands under it, and breathe slowly in two groups that are never in step. On 31
  December and 1 January the room is dark and fireworks burst in the bookcase
  (`src/components/Fireworks.tsx`, `src/lib/fireworks.ts`), between the wall and the books: real
  shells, a golden willow, a peony and a crown, whose stars fly out, slow down and fall. Each is
  placed in a gap between the books and lights the wall, the wood, the books and what stands
  beside them, and they throw their shadows. Its light is worked out before it bursts; then only
  its strength changes. There are never more than three at once and never two within 1.2
  seconds, so that nothing flashes. Confetti lies still on every board, the same on every visit.
  On the other days (27 to 30 December, 2 to 6 January) there is only the snow. 24 to 26
  December, 31 December and 1 January greet the reader with a greeting of their own. With the
  lively shelf off or less movement asked for the bulbs glow, no snow falls and the bursts stand
  still, each at its best moment, and light the shelf as lamps do. On a device whose frames take
  longer than 20 milliseconds the fireworks step down: first two bursts with half their stars,
  then bursts that stand still, then light without glints, and never up again in the same visit.
  It is all decoration, hidden from screen readers and from the pointer. "Festive decoration"
  under "Decorate the shelf" switches it off for the account and is only there during the
  season. The front page's shelves are festive too, without movement, as everything there stands
  still once the books have settled. The server draws none of it, the browser adds it on the
  days of the season.
- The bookcase (`src/lib/shelf.ts`, `src/lib/wood.ts`, `src/components/Shelves.tsx`, "the
  bookcase" in `src/app/globals.css`). Wherever books stand on shelves (the spine and the cover
  view, a friend's library, the front page and its two frames) they stand in a wooden bookcase:
  every row of books is a compartment, with its name on a label in a brass frame at the top left
  and the brass knob that decorates it at the top right, and the compartments of one column
  touch and make one bookcase, with a crown on top, side panels down to the floor and a plinth
  at the foot. In a window from 600 pixels on, the shelves of the library stand in two bookcases
  24 pixels apart, the shorter filled up with empty compartments so that both end at the same
  floor; on a phone the bookcase is as wide as the screen but 6 pixels on either side. The back
  is open: the wall is seen through every compartment, darker inside. The wood is three pictures
  of timber, `public/shelf/timber-*.webp`, multiplied with the wood of the theme and cut at a
  place of its own for every board (`cutsOf`). Each spine is cloth, leather, a paperback or in a
  jacket, from its title, the same as in the app (`../supabase/samples/spine-styles.json`):
  round, with its title printed on the spine or stamped in foil and never on a label, and the
  surname of its author at the foot where the title still fits beside it. Where two books touch
  there is a crease.
- The space of the bookcase (`src/lib/room.ts`, `src/components/Space.tsx`, `scene.ts`). Every
  number of it is from `../tools/render/reference/README.md`, which the app follows as well. A
  compartment is an open box 186 pixels deep, seen from an eye 1192 in front of it, in the
  middle of the shelf area and 112 pixels below the top of the window plus 0.30 of its height,
  as a grown-up stands before a shelf. The wall, the wood behind the front edges, the tops and
  the sides of the books and their shadows are drawn on one canvas with WebGL, behind the page;
  the fronts of the boards, the books, the ornaments and the labels are ordinary elements in
  front of it, so that they can be read, clicked and heard as before. While the page scrolls the
  canvas is drawn anew and every row is lifted a little by its transform, and nothing is laid
  out or rendered by React. It is drawn only when something has changed, never while another tab
  is in front, and stays on the page while it scrolls, so that a board and the books on it
  cannot come apart. Without WebGL, for as long as a phone has taken its context away, with the
  lively shelf off, with less movement asked for and on the front page, the stylesheet draws the
  same bookcase with the same measures ("the bookcase" in `src/app/globals.css`), seen from an
  eye that stands still.
- The light of the bookcase (`src/lib/light.ts`, `lightwork.ts`, `roomlights.ts`,
  `src/components/lighthouse.ts`, `light.worker.ts`). A candle, a lamp, the old computer, the
  fairy lights and the fireworks are light sources: they light the wall, the wood, the books
  and the ornaments around them, with the relief of each material (`*-normal.webp`), glints,
  and the shadows of what stands in between. The light of a compartment is worked out once,
  in a worker, one picture for every face and every book, and laid over it as a gain
  (`color-dodge`); it is worked out again only when the shelf, the theme, the wall or a lamp
  changes, and not for the wall or the width it had just before: the light that was taken away
  last is kept for a while. A flame flickers and a burst fades by the opacity of its pictures alone. The
  compartments near the screen come first, those further away while the page rests, and there
  are never more than 24 MB of it. The relief is fetched after the first paint and only where
  something shines. Where there is no worker the page does the work in its idle moments.
  While the page scrolls nothing else on the shelf moves: dust, snow, flicker and the cursor
  of the computer go on when it stands still.
- The ornaments (`src/lib/ornaments.ts`, `src/components/Ornaments.tsx`) are pictures, rendered
  by `../tools/render` and listed in `public/shelf/orn/ornaments.json`: each once in the light
  of the room and once for every side a lamp can stand on. The tea steams, the cat breathes,
  the cursor of the computer blinks, the clock tells the time, and the sand of the hourglass
  runs while the reading timer does.
- The wall (`../supabase/README.md`, "The wall"; `src/lib/walls.ts`). Behind the shelf in all of
  its views, and behind a friend's library, hangs a wall. There are eleven kinds, all described
  in one place with their picture, their relief, the size of a tile and whether they are light
  or dark: four wallpapers in ten colours each, and seven walls with a look of their own. They
  are painted by `../tools/wallpaper` (`public/shelf/walls.json`). Without a choice it is willow
  in the colour of the theme. The kind the reader chooses is `prefs.wall`, the colour of a
  wallpaper `prefs.wallpaper`, both saved and synced like every other setting; a theme of one's
  own can come with a colour of its own (the theme editor). A kind from a newer version is shown
  as willow and written back as it was. The browser loads only the wall that hangs, and its
  relief only where a lamp shines on it; a new one fades in over 200 milliseconds, after which
  the old one is let go. The wall is as far behind the front of the bookcase as the bookcase is
  deep, so it is seen smaller, and moves slower while a lively shelf scrolls. The night sky is
  no wall: no light falls on it, no shadow and no veil, and the fireworks of New Year burn in it
  at full strength. Words stand on paper, so that they can be read over every point of every
  wall: the greeting, and what is shown when it is not everything, on a note that is pinned
  above the shelves, the books of the list on a sheet. Snow and confetti take their light or
  dark colours from the wall, not from the theme.
- Decorating the shelf (`src/components/DecorateView.tsx`, `WallSwatches.tsx`;
  `../tools/render/reference/DECORATE.md`, which the app follows as well). Everything that
  changes how the shelf looks is in one view, with the shelf in sight, and each tap changes it
  at once. It has three tabs: what stands on a shelf, the wall, and the mood (the theme, whether
  anything moves, whether books being read show their cover, the festive season). The flower on
  every shelf opens it for that shelf, a line on the card of the shelf at the wall, and a row in
  the settings at the tab used last. On a phone it is a card with three tabs of paper over the
  lower 46 percent of the screen, which gets larger or goes when it is pulled at its head; from
  900 pixels on a panel of 380 at the right edge, beside which the bookcase makes room. Nothing
  is darkened or locked: the shelf scrolls, and a shelf that is decorated is scrolled to where
  it can be seen. It is part of the address (`/?decorate`), so Back closes it, as Escape does.
  The walls are chosen by small squares (`public/shelf/swatch-*.webp`), never by the walls
  themselves. Opening it works out no light on a phone, and the shelves are not drawn again for
  anything that does not change them (`ShelvedBooks` in `ShelfPage.tsx`).
- Lists from other apps are imported in the settings ("Import from other apps"): a
  Goodreads or StoryGraph export, or any CSV with a title column. The file is read in
  the browser. A preview says how many books were found, which are new, which are here
  already and only get their gaps filled, which lists will be created and which columns
  were understood. The import is one change to the library and so one save. "Find
  missing covers" then asks the catalogues for every book without a cover and saves what
  it finds ten books at a time.
- Loans (`/friends/loans`; the old address `/friends/requests` leads there): what waits for the
  reader's word, what is on its way, what is lent out, what is borrowed, and what is over. A
  flag on the tab of the friends counts what waits. A yes comes with the day the book is wanted
  back by, or with no fixed date. A page that asks for a step the loan has moved past says so
  and shows where the loan stands. What a browser last saw of each loan is kept in its storage
  (`shelfmark.loans.<user id>`), with the server's time of the answer that said so, and goes
  when the reader signs out. From that the page tells what is new (`takeLoanAnswer` in
  `src/lib/loans.ts`): a step of the other side is announced once per browser, in the window
  that sees it first, and never by the first look after signing in. An answer that is older than
  what the browser has seen already (two looks that crossed, in one window or in two) changes
  nothing, or the news told in between would be new again. There is one notice per loan
  (`src/lib/notices.ts`): the next step takes the place of the one before, and the notice goes
  when the reader answers it, here or on another device, as the notifications of the app do. A
  book that is due is told once for the day it was due on, to the lender and to the borrower, as
  the phone reminds. Borrow requests as they were before, kept in the library and sent as
  messages or files, are gone: a library that still carries them is read and written without
  them, and such a file is told that it comes from an older version.
- A friend who joins is news (`../supabase/README.md`, "Friends who join"). Whoever
  types in a friend code is connected at once and its owner is never asked, so the
  owner is told: a friend the server marks as `joined` whom this browser has not seen
  before is announced once, with the hint that they can be removed and a way to the
  friends page. Whoever the reader added themselves is not, and the first look after
  signing in tells nobody. Which friends a browser has seen is kept with what it saw
  of the loans, under the same rules (`src/lib/news.ts`): once per browser, and an
  answer that comes in late changes nothing.
- Blocking and reporting (`../supabase/README.md`, "Blocking and reporting";
  `src/lib/report.ts`, `src/components/FriendMenu.tsx`). A friend can be removed, blocked and
  reported from the menu on their card, and from the card with their name on their shelf.
  Something they wrote can also be reported where it is read: a review or the name of a list in
  the sheet of a book of theirs, a note or a reason at the foot of a loan. A report needs one of
  six reasons and offers to block the person in the same go, but not while a book of one of the
  two is out. First the report is sent, then the person is blocked; what fails is said in the
  dialog, which stays as it was filled in. After a block the page is right at once, without
  waiting for a look at the server: the friend and their shelf are gone, and the friend code is
  the new one. Whom one has blocked stands at the end of the friends page, with the way back.
  Whoever runs the server is told of reports that wait, by a notice like other news and by a
  line on the friends page; nobody else is told that there is such a thing. How many were told
  is kept with the rest of the news (`reports` in `NewsMemory`), in the browser of that one
  person only. The house rules (`/rules`, `/de/regeln`) are linked where an account is made and
  where a friend is added.
- Notifications (`src/lib/browserNotices.ts`, `src/components/telling.tsx`). Every
  piece of news is a notice at the foot of the page. A notice that was put up while
  the page could not be seen waits there for the reader: its time only runs while the
  page is in front. If the reader allowed it, the browser also shows a notification
  for news that comes while the page is not in front: one per loan (the next step
  takes the place of the one before, by the tag), one per friend, one per book that is
  due. A click on it brings the tab to the front on the loans or the friends page. It
  goes when what it is about is dealt with, here or on another device, and when the
  page comes to the front, where the notice says the same. While the page is in front
  nothing goes to the browser, so nothing is told twice. The site asks for the
  permission only from the button of a card on the friends page and on the loans
  page, never at page load and never a visitor. "Not now" puts the card away for the
  browser (`shelfmark.notify`), a no in the browser leaves a line that says where to
  change it, and a browser that cannot show notifications to a page is offered
  nothing. A tab that is not in front looks at the server every minute only when it
  could tell the browser, and only while no other tab of Shelfmark is in front (the
  tab in front holds a lock the others can see): that one finds the news itself. With
  no tab open nothing is told.
- Earlier versions (`../supabase/README.md`, "Earlier versions"; `src/lib/history.ts`,
  `src/components/HistoryCard.tsx`). The settings list the up to ten versions the
  server keeps, with the day, the time and the number of books, and bring one back
  after a question. What the reader changed last is saved first: the server keeps
  the library it replaces as an earlier version, and only what was saved is in it. If
  that cannot be saved, nothing is brought back, and the page says why. Afterwards the
  library is read again at once, and the books follow the loans as they stand today.
  A server without the two functions is told from one that keeps none yet. Pictures
  are not brought back: an uploaded cover that was removed with its book stays removed,
  and the book that is back shows the drawn cover.
- The book search routes need no sign-in. They can only ask the seven catalogues the
  questions the app asks, so they are of little use to anybody else, but they are open.
- Pictures of covers are loaded by the browser straight from wherever the catalogue
  keeps them, without a referrer. On the books of other people they come only from the places in
  `src/lib/theirCovers.ts` (the same as in the app): any other address would tell a friend who looks
  at their shelf, when and from where.
- A cover that is uploaded goes to the storage of the Supabase project, below a folder
  named after the account (`src/lib/supabase/covers.ts`). Giving a book another cover
  clears the name of the photo a phone may have taken of it (`coverPath`). A picture
  goes with its book: after every save the pictures of this account that some book
  showed before and no book shows now are removed from the storage, which is what
  happens when a book is deleted or gets another cover. A picture another book still
  shows stays. A picture uploaded in the form of a book and then not saved is removed
  when the form is left. Before an account is deleted its folder is listed, page by
  page, and everything in it is removed, also what no book names any more. A removal
  that fails is never a reason not to delete the book or the account.
