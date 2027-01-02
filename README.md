<img src="web/public/icon.png" width="96" align="right" alt="The icon of the app: three books on an oak board">

# Shelfmark

A personal library and reading tracker that tries to feel like a real bookshelf: an Android
app, and a website that shows the same shelf in a browser. No ads. The app asks you to sign
in when it is first opened, because one account is what puts the same shelf on every device.
It also works without one: then your books simply stay on your phone. The interface is
available in English and German.

- `app/`: the Android app (Kotlin, Jetpack Compose). It can import the library file of the
  older desktop Shelfmark.
- `web/`: the website (Next.js), for hosting on Vercel.
- `supabase/`: the server both of them talk to, a Supabase project.

<p>
  <img src="docs/screenshots/shelf_day.webp" width="23%" alt="The shelf by day: books, a candle and a globe in a bookcase of oak, in front of wallpaper with willow">
  <img src="docs/screenshots/lists_day.webp" width="23%" alt="The lists are the drawers of a card catalogue">
  <img src="docs/screenshots/book_day.webp" width="23%" alt="A book is an open book, with its status, progress, rating and review">
  <img src="docs/screenshots/quotes_day.webp" width="23%" alt="Quotes are cuttings on a desk, marked with a pen">
</p>
<p>
  <img src="docs/screenshots/shelf_night.webp" width="23%" alt="The shelf by night, in front of the night sky">
  <img src="docs/screenshots/calendar_night.webp" width="23%" alt="The reading calendar is a printer's type case, lit where something was read">
  <img src="docs/screenshots/friends_day.webp" width="23%" alt="Friends are library cards, with a slip for what is lent">
  <img src="docs/screenshots/milestones_night.webp" width="23%" alt="Milestones are seals of gold foil in a reading pass">
</p>

## What it does

**Adding books**

- Scan the ISBN barcode on the back of a book with the camera, several books in a row if you like.
- Search by title, author or ISBN. Suggestions appear while you type, which is what you want
  for old editions that have no barcode.
- Seven catalogues are asked at once (see [Book data](#book-data)), so a book missing from one
  is usually found in another.
- Books for adults stay out of the search, with a line that says how many there were. Whoever is
  18 can switch them on (Settings > Book search).
- Enter a book completely by hand when no catalogue knows it.
- Many books at once: put them on the **book cart** from the search, the scanner or by hand
  (the scanner can put every book it finds straight onto the cart), set list, ownership and
  your own lists for all of them or for each one, and shelve them all with one tap. Seven
  Harry Potter volumes are one search and seven taps, not seven searches.
- Per book: title, author, pages, format (hardcover, paperback, e-book, audiobook), blurb,
  publisher, year, language, series, genres, tags and a cover.
- Covers: a book that arrives without one gets a search in the background. **Search cover
  online** on the edit page shows every cover the catalogues have for you to pick from, or
  photograph it yourself.
- Import your list from Goodreads, StoryGraph or any CSV file (Settings > Import from other
  apps). Books you already have are not duplicated, they only gain what was missing.

**A library, not a row of screens**

- Every page is a place: your lists are a card catalogue, the statistics the books of the year lying
  in their months, the calendar a printer's type case with light where you read, the quotes
  cuttings on a desk, your friends library cards, a book an open book, and the milestones a pass
  with seals of gold foil.
- There are no bars at the top and bottom. Five index cards stand at the lower edge. Tap the one
  of the open page and it comes up with search, filters, view and settings. A ribbon leads back.
- Wood, brass, leather and paper are rendered from models in [`tools/render`](tools/render). How
  they go together, on a phone and in a wide window, is written down in
  [`PAGES.md`](tools/render/reference/PAGES.md), which the app and the website both follow.

**The shelf**

- Built-in lists: Wishlist, Unread, Reading, Read, Abandoned. Moving a book between them keeps
  the start and finish dates up to date.
- A book that is not in your hands stands see-through with a dashed outline: one you lent out,
  one you borrowed and gave back before you finished it, and one that is not yours (a wish,
  a library copy). Marked as read, it is solid; lent out, it stays see-through until it is back.
- As many lists of your own as you like. Each one is a shelf of its own below the built-in
  ones, also while it is still empty.
- Book spines on wooden boards, covers, or a plain list. Books without a cover picture get a
  drawn cloth cover, so every book looks like a book.
- The shelves are one wooden bookcase with real depth, seen from the eye level of a grown
  adult: you look down on the lower boards and up under the higher ones. Spines come in cloth,
  leather, paperback and dust jacket and carry the author's name at the foot. Wood, bindings
  and walls have a relief that catches the light.
- Light behaves like light: candle, lamp, the old computer, fairy lights and fireworks light
  up the boards, the wall and the books next to them, and cast shadows. It is worked out once
  when something on the shelf changes, not while you scroll, so the shelf stays fast.
- Eleven walls to stand it in front of: wallpaper with willow, marbled paper, satin stripes or
  forest floor in ten colours each, or oak or walnut panelling, brick, whitewashed brick, pixel
  planks, book pages or the night sky. Every theme comes with its wallpaper colour, and the
  wall can be chosen on its own.
- **Decorate the shelf** is the one place for all of that: things on the shelves, wall and mood,
  with the shelf in view and changing while you choose. The flower on every shelf opens it.
- Between the spines, single books can stand face out, the way a bookshop shows a book it
  likes: turn one on its page or with a long press on the shelf, or let every book you are
  reading show its cover. Each shelf has its own say: the cover in "Unread", the spine in "Fantasy".
- Several books at once: choose them on the shelf and set list, ownership and favourites for all
  of them, or delete them. All but deleting can be undone.
- From the first Sunday of Advent to 6 January the shelf is festive: fairy lights along the
  boards until 26 December, a little snow all season, fireworks behind the shelves and
  confetti on the boards on New Year's Eve and New Year's Day, and a greeting on the holidays. It can be
  switched off, and it packs itself away on 7 January.
- It lives a little: candles flicker and dust drifts in the lamplight, books settle into
  place and rise under your finger, and the last book of a shelf that is not full leans on its
  neighbour.
- Twenty things to put between the books, among them a candle, tea that steams, a clock that
  tells the time, a sleeping cat, an hourglass, an old computer and a paper crane.
- The shelf greets you and offers the book you are reading.
- All movement can be switched off (Decorate the shelf > Mood), and is off where the phone
  has animations disabled.
- 18 themes in light and dark, or build your own from four colours.

**Reading**

- Star rating in half steps, a spice level from one to five chillies, a review with the dates
  you started and finished.
- Reading sessions with progress and an estimate of the time left. A timer is there for
  those who want one, on the Reading tab of a book.
- Quotes: photograph the page of an open book. Its paper is pulled flat before it is read, all of
  it on the phone. Or paste from the clipboard, or share selected text from an e-book reader
  straight into Shelfmark.
- Notes, goals (books, pages or minutes, once or repeating), statistics and reading streaks.
- A calendar with the covers of what you read each day and a heatmap of the year.
- Recaps of every month and year: what you finished, your best day, favourite authors,
  when you read most, what you spent.
- Milestones for books, pages, sessions, hours, reviews, quotes, streaks and long books.
- A purchase log per book: price, shop and date.

**One library, everywhere**

- Sign in with e-mail and password, right when the app is first opened or later in the
  settings, and your library is kept in step with your account: a change made on the website
  or on another phone arrives by itself, a change made here goes there a few seconds later.
- Signing in on a new phone brings the whole library with it, name and looks included, so
  there is nothing to set up twice.
- The shelf looks the same on every device: lists, ornaments, the theme and your own themes,
  the view, the sort order and the movement switch belong to the account. A cover you
  photographed is uploaded, so it shows everywhere too.
- When two devices changed things while the other was not looking, both sets of changes are
  kept, book by book.
- Safety nets: a library a device cannot read (a newer version wrote it) is never overwritten,
  and a sync never runs over what you did while it was fetching.
- When the first sign-in on a phone finds books on the phone and on the account, you choose:
  put both together, or go on with one of them. What is replaced is kept as a backup.
- The server keeps up to ten earlier versions of your library (a few from the last hours, one
  for each of the last days). The settings list them and bring one back on every device.
- Android's own cloud backup is switched off for Shelfmark, so that "without an account
  everything stays on this device" is true. The backup in the settings and the account are the
  ways to move a library.
- The same library in a browser, on the website, with the same sign-in. The website does
  what the app does, reading timer and import from other apps included. What it leaves to the
  phone is what needs a phone: the camera (scanning a barcode, reading a quote off a page),
  zip backups with the cover photos in them, and notifications. The list is in
  [`web/README.md`](web/README.md).

**Friends**

- You choose what friends see: only what you own, or also your reading status, lists, ratings
  and reviews.
- Per book: whether you own it, borrowed it, or do not have it, and whether friends may ask
  for it.
- A friend can ask to borrow a book that is available, and from there a loan has a life that
  both of you see, see [Borrowing](#borrowing).
- A shelf can also be shown to somebody without an account, as a small file sent through any
  messenger. Borrowing needs both sides signed in.
- You can block people and report what they write. Whoever is blocked no longer sees your shelf and
  cannot come back with your old code. The house rules are a page of the website.

## How sharing works

Signed in, the Friends tab shows your friend code, like `ZJ242-5U97E`. Whoever enters your
code is your friend, and you are theirs. You are told when that happens, and can remove
somebody you do not know. From then on your shared shelf is kept up to date for them. For somebody without an account, **Share my library** makes a small `.shelfmark.json`
file to send through the messenger you already use; they open it with Shelfmark and can
browse your shelf.

## Borrowing

A loan is one record that lender and borrower both see, in the app and on the website. It
moves in steps, and each step changes something real:

| Step | Who | What changes |
| --- | --- | --- |
| Asks | borrower | The lender finds the question on the book itself and under **Loans** |
| Says yes | lender | The book is **reserved**: nobody else can ask for it. The lender names a day it is wanted back by, or no fixed date |
| Handed over | lender, then borrower | Once both said so, the book is **lent**, and it stands on the borrower's own shelf as borrowed, ready to be read and rated |
| Given back | borrower, then lender | Once both said so, the book is free again. The borrower keeps their copy as "read, not mine", with rating, notes and quotes |

- Either side can step back as long as the book has not changed hands: the borrower takes the
  question back, the lender says no (with a reason, if they like) or takes the yes back.
- If two friends ask for the same book, the second is told that somebody else got it and can
  ask again later.
- The day can be changed by the lender at any time. When it has come, both are reminded.
- Handover and return each take both people on purpose: nobody can claim to have given a book
  back that the lender does not have. A lender who has the book back while the borrower never
  said so can close the loan alone.
- News arrives by itself: the app looks every minute while it is open and about every quarter
  of an hour in the background, with a notification. The website does the same while it is
  open in a tab, with a notification of the browser if you allow it.
- Lending to somebody who does not use Shelfmark still works by hand: **Mark as lent out** on
  the book, with any name.

## The server

The server is a [Supabase](https://supabase.com) project. The free plan is enough for a few hundred
readers: a library of 300 books takes one to two megabytes there with its earlier versions, and the
plan has 500. Whoever
builds the app and hosts the website decides which project they talk to. The contract between
the three parts is written down in [`supabase/README.md`](supabase/README.md).

**Setting it up**

1. Create a project at supabase.com.
2. Open the **SQL editor**, paste the whole of [`supabase/schema.sql`](supabase/schema.sql) and
   run it. Run it again whenever that file changed, it keeps all data.
3. **Authentication > Sign In / Providers**: switch off **Confirm email** as long as there is no
   mail service of your own (see below). It is one of the
   switches for signing up at the top of that page (older dashboards have it inside the panel
   of the Email provider). With it on, a new account has to open a link in a mail first, and
   the mail service that comes with Supabase sends very few mails, and only to members of
   your own Supabase organisation: after about two sign-ups in an hour nobody can create an
   account any more, and is told that the server may send no more mails. With a mail service
   of your own switch it on again: then nobody can sign up with an address that is not theirs,
   and nobody finds out which addresses have an account here. The apps cope with
   either setting: with it on, the link in the mail leads to the page `/confirmed` of the
   website, and the Android app signs in by itself when its owner comes back to it.
4. **Authentication > URL Configuration**: set **Site URL** to the address of the website,
   and add `https://<your site>/**` under **Redirect URLs**, once for every address the site
   is reached at (Vercel gives a project more than one). The links in the mails lead there:
   to the page for a new password, and to the page that says an address is confirmed. An
   address that is not on the list is replaced by the Site URL. Make sure the Site URL is an
   address everybody can open: the Supabase integration of Vercel can set it to an address
   of the project that Vercel keeps behind its own login.
5. From the project's settings take the **project URL** (`https://xxxxxxxx.supabase.co`) and
   the **publishable key** (the public one, `sb_publishable_...`, never the secret one), and
   give both to the app and to the website, see [Build](#build) and [The website](#the-website).

"Forgot the password" needs mail that actually arrives. For people outside your Supabase
organisation that means setting up a mail service of your own under **Authentication >
Emails > SMTP Settings**, and naming it in the privacy notice (`web/src/i18n/legal.ts`, section
"mail"). Without one, a password can still be reset by hand in the dashboard
(**Authentication > Users**).

**What it stores, and who can read it**

- Per account: the whole library as one document (only its owner ever gets it), a name, a
  friend code, and the part of the library the person chose to share.
- Loans between friends: which book, the two people, a note, the day it is wanted back by
  and when each step happened. A loan stays until both have put it away or one of the two
  accounts is deleted.
- Whom you have blocked. Reports: who reported whom, why, and a copy of what it was about, for
  whoever runs the server. A report that was dealt with is deleted after 90 days.
- Up to ten earlier versions of each library, which only its owner can list and bring back.
- Cover photos, in a storage bucket. Everybody can write below their own user id only.
  Reading a picture needs its full address, which nobody can guess, and no sign-in, so that
  friends can see the covers of a shared shelf. A picture is removed when no book shows it
  any more.
- The tables live in a schema the Supabase Data API does not expose, with row level security
  on and no policies. The apps can only call the functions `public.shelfmark_*`, and each of
  them works for the signed-in caller and nobody else.
- The publishable key is in every copy of the app and in the website, and is not a secret.
  Without a sign-in it opens one thing: the daily check below.
- Deleting the account, in the app or on the website, removes all of this.

**Keeping a free project awake.** Supabase pauses a free project when its database sees no
activity for a week. So there is a daily check that writes one timestamp: from the app (a
job in the background, and whenever it is opened), from the website (a scheduled job on
Vercel), and from inside the database where it has the `pg_cron` extension. The check sends
nothing about anybody and needs no sign-in. Supabase does not publish how much activity is
enough, so this is the sensible thing to do, not a guarantee.

**Trying it without Supabase.** [`supabase/dev_server.py`](supabase/dev_server.py) answers
the same calls on top of a local PostgreSQL, sign-in and cover photos included, and
[`supabase/test.sql`](supabase/test.sql) plays the whole story against the functions. A debug
build of the app may talk plain HTTP to `10.0.2.2` and `localhost` for that, and to nothing
else.

## The website

`web/` is the same library in a browser, for the same accounts: a Next.js app made for
[Vercel](https://vercel.com). How to run and test it locally is in
[`web/README.md`](web/README.md).

A visitor who is not signed in gets a front page that says what Shelfmark does, on a shelf
whose books are its features, with the download of the app and the sign-in. Somebody who is
signed in gets their shelf at the same address. `/download` always leads to the newest APK
of the [releases](https://github.com/TRGamer-tech/shelfmark/releases).

The site has an imprint, a privacy notice and house rules in both languages (`/imprint`, `/privacy`,
`/rules`, `/de/impressum`, `/de/datenschutz`, `/de/regeln`). The privacy notice says what the code
does, so it has to change with the code. **If you host Shelfmark yourself, they are yours to answer for:**
put your own contact into [`web/src/lib/operator.ts`](web/src/lib/operator.ts) (e-mail, and
name and postal address where the law of your country asks for them), and read the notice
against your own setup, for example if mails go through a mail service of your own.

<p>
  <img src="docs/screenshots/web_front_page.webp" width="84%" alt="The front page of the website: a shelf whose books are what Shelfmark does">
</p>
<p>
  <img src="docs/screenshots/web_shelf.webp" width="62%" alt="The shelf on the website in a wide window">
  <img src="docs/screenshots/web_shelf_phone_width.webp" width="20%" alt="The same shelf of the same account in a narrow window, by night">
</p>

**Putting it on Vercel**

1. In Vercel: **Add New > Project**, import this repository from GitHub.
2. Set **Root Directory** to `web`. The framework is recognised as Next.js. Leave the build
   settings as they are.
3. Give it the two values of the Supabase project as environment variables:
   `NEXT_PUBLIC_SUPABASE_URL` and `NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY`. With the Supabase
   integration of Vercel installed, connecting the Supabase project to this Vercel project
   sets them for you (older setups get `NEXT_PUBLIC_SUPABASE_ANON_KEY` instead, which works
   as well).
4. Deploy. Then put the address Vercel gave the site (`https://<name>.vercel.app`, or your own
   domain) into Supabase as the **Site URL**, and the same address followed by `/**` as a
   **Redirect URL** (step 4 above).
5. Optional: add that address to this repository as the secret `SHELFMARK_WEBSITE_URL`, and
   the app shows a link to the website in its settings from the next release on.

Every push to `main` deploys the website again. The scheduled daily check is set up by
`web/vercel.json` and needs nothing from you.

## Install

Take the APK from the [releases page](https://github.com/TRGamer-tech/shelfmark/releases), copy
it to the phone and open it. Android asks once whether it may install apps from that source.
The file is `Shelfmark-x.y.z.apk`. The other one, `Shelfmark-x.y.z-google-play.aab`, is for the
upload to Google Play, no phone can install it. Versions before 2.0.0 were debug builds.

**Updating.** Install the new APK over the old one, your library stays. That works between
all builds from the releases page, because they are signed with the same key, and because the
database is migrated step by step (the schemas of every version are kept in `app/schemas`).
The one thing Android refuses is going back to an older version.

If the older Shelfmark (the one built from the desktop version) is installed, export your
library there first, uninstall it, then install this one and import the export under
**Settings > Backup > Restore or import**. The two cannot be installed over each other unless
they are signed with the same key.

## Build

You need a JDK (17 or newer) and the Android SDK (platform 37.2, build-tools 37).

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk
```

**Server.** The address and the publishable key of the Supabase project come from
`local.properties`:

```properties
shelfmark.serverUrl=https://xxxxxxxx.supabase.co
shelfmark.serverKey=sb_publishable_...
shelfmark.websiteUrl=https://<name>.vercel.app
```

or from `-P` properties of the same names, or from the environment (`SHELFMARK_SUPABASE_URL`,
`SHELFMARK_SUPABASE_KEY`, `SHELFMARK_WEBSITE_URL`). Without the first two the app is built
without a server: no accounts, friends exchange files. The website address is optional and
only adds a link to it in the settings.

**Signing.** Android only installs an update over an earlier version that was signed with the
same key, so debug and release builds both use one stable key when it is available. Put a
`keystore.properties` next to `settings.gradle.kts`:

```properties
storeFile=/path/to/your.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

or set `SHELFMARK_KEYSTORE_FILE` and `SHELFMARK_KEYSTORE_PASSWORD` in the environment. Without
either, both builds are signed with the debug key of your machine: they work, but only update
each other. Keep the keystore and the properties file private. They are listed in `.gitignore`.

**Releases.** Merging into `main` publishes a release by itself: the release workflow builds
the optimised app, creates the tag `v<versionName>` and attaches two files to a GitHub release, once
the tests of the app, the website and the server have passed (`.github/workflows/tests.yml`):
the APK for phones and the bundle for [Google Play](docs/google-play.md). A
version is published once, so raise `versionName` and `versionCode` in `app/build.gradle.kts`
with every change to the app. A merge that leaves the version alone (documentation, say)
builds nothing and says so in its run. The workflow can also be started by hand (**Actions >
Release > Run workflow** on `main`) or by pushing such a tag. It reads these repository secrets
(Settings > Secrets and variables > Actions):

| Secret | What it is |
| --- | --- |
| `SHELFMARK_KEYSTORE_BASE64` | The keystore file, base64 encoded. Without it nothing is built |
| `SHELFMARK_KEYSTORE_PASSWORD` | Its password |
| `SHELFMARK_SUPABASE_URL` | The address of the server. Optional in a fork |
| `SHELFMARK_SUPABASE_KEY` | The publishable key of the server. Optional in a fork |
| `SHELFMARK_WEBSITE_URL` | The address of the website, for the link in the app. Optional |

Notes for a release go into `docs/releases/<tag>.md`.

**Pictures.** Everything on the shelf is made by scripts in this repository, so anyone can make
it again or change it: `tools/render` builds the things, timber, bindings and the icon with
[Blender](https://www.blender.org) as a Python module, each thing lit from several sides so
that the app and the website can mix the light themselves; `tools/wallpaper` paints the walls
from fixed seeds. The rules both sides follow for light and perspective, with pictures to
compare against, are in [`tools/render/reference`](tools/render/reference/README.md).

**Reading a page.** A text recogniser expects a flat sheet, and an open book is none.
[`Ocr.kt`](app/src/main/java/ch/schmidtbit/shelfmark/ui/camera/Ocr.kt) therefore reads a photo
twice. The first time says where the print is and which way up.
[`PageBend.kt`](app/src/main/java/ch/schmidtbit/shelfmark/util/PageBend.kt) then measures from
the lines themselves how the paper bends, [`FlatPage.kt`](app/src/main/java/ch/schmidtbit/shelfmark/ui/camera/FlatPage.kt)
draws the page flat, and that is what gets read.
[`PageText.kt`](app/src/main/java/ch/schmidtbit/shelfmark/util/PageText.kt) puts the pieces into
rows and the pages into their order, [`OcrText.kt`](app/src/main/java/ch/schmidtbit/shelfmark/util/OcrText.kt)
mends parted words and signs, and [`Letters.kt`](app/src/main/java/ch/schmidtbit/shelfmark/util/Letters.kt)
knows where a c has to be an e that lost its bar. Its tables are counted in free books by
[`tools/letters`](tools/letters/letters.py).

**Changing the database.** Raise the version in `AppDatabase` and add a migration (an
`AutoMigration` is enough for new tables and columns). `MigrationTest` opens a database of the
first version with the current code and has to keep passing.

## Tests

```sh
./gradlew testDebugUnitTest
```

The suite covers the catalogue clients (against recorded responses), barcode decoding, the
sharing a shelf and whole loans between simulated phones (against a server rebuilt in
memory), keeping one library in step between several devices, backup and import (Goodreads, StoryGraph, CSV, the desktop Shelfmark), the
database migrations, statistics, calendar, recaps, milestones and goals. It also drives the
real screens (in German) and writes screenshots to `app/build/outputs/roborazzi`.

- `SHELFMARK_LIVE=1 ./gradlew testDebugUnitTest --tests '*LiveCatalogueTest'` talks to the real
  catalogues.
- `SHELFMARK_SERVER_URL=http://127.0.0.1:54330 SHELFMARK_SERVER_KEY=sb_publishable_local_development ./gradlew testDebugUnitTest --tests '*LiveServerTest'`
  plays the account, sync and friend stories against a real database, through
  `supabase/dev_server.py`. Not for a real project: the accounts are made up.
- The website has its own tests, see `web/README.md`.
- Maven Central rate-limits the large Robolectric jars per IP address. If the download is
  refused, point that one test dependency at a mirror:
  `-Pshelfmark.robolectricMirror=https://maven-central.storage-download.googleapis.com/maven2/`

## Book data

Every search and every scan asks all of these at once and merges the answers. None of them
needs an account.

| Catalogue | Good for |
| --- | --- |
| [Open Library](https://openlibrary.org) | The widest general catalogue, with covers and blurbs |
| Google Books | Blurbs and covers, when it answers. It often refuses requests that come without a key, which is why it is only one of seven |
| Apple Books | Recent titles with large covers |
| [lobid](https://lobid.org) (hbz) | German-language books, quick suggestions while typing |
| [Deutsche Nationalbibliothek](https://www.dnb.de) | Everything published in Germany since 1913, and covers by ISBN |
| [K10plus](https://www.bszgbv.de/services/k10plus/) | The union catalogue of German academic libraries, old and rare editions |
| [swisscovery](https://swisscovery.slsp.ch) | Swiss libraries, Swiss publishers |

Cover pictures also come from the Open Library and DNB cover services, which answer by ISBN.

A book counts as one for adults when a catalogue files it under erotica, when its publisher
recommends it from 18 on, or when its title or blurb says so. The rule is the same in the app
([`AdultBooks.kt`](app/src/main/java/ch/schmidtbit/shelfmark/data/remote/AdultBooks.kt)) and on the
website ([`adult.ts`](web/src/lib/catalogue/adult.ts)), and both are tested against the same
[cases](web/test/fixtures/adult-cases.json).

## Not here yet

- A sort order per shelf, and the timer alarm of the desktop Shelfmark.
- News from friends the moment it happens. The app looks for it every minute while it is
  open and about every quarter of an hour in the background, which is what works without a
  push service. The website can only tell while it is open in a tab.
- Signing in with Google, Apple or a link by mail. It is e-mail and password.

## Licences

Code: MIT, see [LICENSE](LICENSE). Fonts: Playfair Display, Lato, EB Garamond, Caveat, Courier
Prime and Reenie Beanie under the SIL Open Font License, see [licenses](licenses). Text recognition uses Google ML Kit, which is free to use but
not open source.
