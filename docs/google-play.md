# Shelfmark on Google Play

What to do in the [Play Console](https://play.google.com/console), in order, with everything ready
to copy. The names of the menus are those of the English console, the German ones in brackets.
Google moves them around now and then.

What is uploaded is `Shelfmark-x.y.z-google-play.aab` from the
[release](https://github.com/TRGamer-tech/shelfmark/releases) of the version. Every version needs a
higher `versionCode` than the one before it.

## 1. Create the app

**Create app** (App erstellen):

| Field | Answer |
| --- | --- |
| App name | `Shelfmark: Your Bookshelf` |
| Default language | English (United States) |
| App or game | App |
| Free or paid | Free |
| Automatic protection (Automatischer Schutz) | Turn it off. It sends people who have the app from somewhere else to Google Play, which makes no sense for an open source app that is on GitHub as well |

## 2. The signing key, before anything is uploaded

Google signs the app that people install. By default it makes a key of its own for that. Then nobody
who has the app from GitHub could update from Google Play, or the other way round: Android refuses an
update with another signature. With the key the project has, both are the same app.

**Protected with Play > Play Store protection > Manage Play app signing > Change key**
(Mit Google Play geschützt > Google Play Store-Schutz > Play App-Signatur verwalten > Schlüssel ändern)

1. Choose to provide a copy of your own app signing key (Kopie deines App-Signaturschlüssels bereitstellen).
2. Download the PEPK tool and the encryption key the page offers.
3. Run the command the page shows with the keystore of the project (alias `shelfmark`; the password of the
   key is the one of the keystore), and upload the zip it writes. It takes the file itself: GitHub has it as
   the secret `SHELFMARK_KEYSTORE_BASE64`, but never hands a secret back.
4. Leave the optional upload key alone. The bundles from GitHub are signed with this same key.

This has to happen before the first release to an open test or to production. After that the key is
fixed. Testers who have the app already would have to install it anew.

To check it: the page shows the SHA-256 of the app signing key. It has to be
`2F:94:53:BE:3C:68:84:67:2F:9A:54:34:7B:4F:6D:05:4E:1D:C5:DF:A4:51:A3:F0:A2:5D:34:D8:1D:75:FD:DD`.

**Without a copy of that file** leave this step out and let Google make a key. Everything works all the
same, and the bundles from GitHub can still be uploaded. Only people who have the app from GitHub have
to remove it once before they install it from Google Play. With an account their library comes back by
itself, without one they save a backup first (settings, backup).

## 3. App content (App-Inhalte)

| Question | Answer |
| --- | --- |
| Privacy policy | `https://shelfmark.schmidtbit.ch/privacy` |
| Ads | No ads |
| App access | Some of it is restricted, see below |
| Content rating | Category "All other app types" (Alle anderen App-Typen). Everything no, but: users can interact, and they can share what they write with each other, only with people who have their code. They can block and report each other, and there are [house rules](https://shelfmark.schmidtbit.ch/rules). Covers and blurbs come from the catalogues, so there is content that is not part of the download, see below. No location, no purchases in the app |
| Target audience | 13 to 15, 16 to 17, 18 and over. Not below 13, or the rules for families apply |
| News app | No |
| Data safety | See below |
| Advertising ID | No |
| Government app, financial features, health | No, none, none |

**Content rating, online content (Online-Inhalte).** The questions are about what a cover or a blurb out of
seven catalogues may show. Violence, sexuality, strong language and drugs: **yes**, in pictures and in words, but
it is never what the app is for. Pornographic: **no**. Gambling and the rest: no. Books for adults are left out of
the search until somebody says to be 18, but whoever is 18 can switch them on, so the answers are the same with
and without them.

**App access.** Make an account in the app for the reviewers, with an address of your own, and put a
few books on its shelf. Then enter its address and password there, with this text:

> The app opens with the sign-in page. "Continue without an account" gives access to everything
> except sync and friends. This account can be used to try those as well. Books for adults are left
> out of the search. Settings, Book search shows them after a question for the age.

**Data safety (Datensicherheit).** What the app really sends, as the
[privacy notice](https://shelfmark.schmidtbit.ch/privacy) says it:

- Does the app collect or share user data: **yes**. Encrypted in transit: **yes**.
- Accounts: with **user name and password** (the user name is the e-mail address).
- Link for deleting the account: `https://shelfmark.schmidtbit.ch/delete-account`
- Can data be deleted without deleting the account: **yes**, same link.
- Is the data processed ephemerally (sitzungsspezifisch): **no**, for every type. It is stored, or it goes
  to services whose storage nobody here controls.

| Data type | Collected | Shared | Optional | Purpose |
| --- | --- | --- | --- | --- |
| Name | yes | no | yes | App functionality, account management |
| Email address | yes | no | yes | App functionality, account management |
| User IDs | yes | no | yes | App functionality, account management |
| Purchase history (the price and the shop a reader notes for a book) | yes | no | yes | App functionality |
| Contacts (who is friends with whom, the address book is never read) | yes | no | yes | App functionality |
| Other in-app messages (the note with a loan request) | yes | no | yes | App functionality |
| Photos (covers you photograph) | yes | no | yes | App functionality |
| In-app search history (a search asks the book catalogues) | yes | no | yes | App functionality |
| Other user-generated content (books, reviews, quotes, notes) | yes | no | yes | App functionality |
| Diagnostics (Google's ML Kit about itself) | yes | no | no | Analytics |
| Device or other IDs (Google's ML Kit, one per installation) | yes | no | no | Analytics |

"Shared" is no, because Supabase and Vercel work on the project's behalf, and because a search or a
friend's look at a shelf is something the reader starts. The last two lines are what Google itself
[says about ML Kit](https://developers.google.com/ml-kit/android-data-disclosure).

## 4. Store listing (Store-Eintrag)

Category **Books & Reference** (Bücher & Nachschlagewerke), contact `martin@schmidtbit.ch`, website
`https://shelfmark.schmidtbit.ch`. Add German (de-DE) as a translation. Icon, feature graphic and eight
screenshots for each language belong to it.

### English

Title: `Shelfmark: Your Bookshelf`

Short description:

> Your books on a shelf that looks real. With a reading diary, quotes and stats.

Full description:

```text
Shelfmark is a reading tracker that looks like a real bookshelf. Put your books on it, rate them, note what you are reading, and find the same shelf on every device.

A SHELF YOU WANT TO TOUCH
- Spines of cloth, leather and paper, boards with grain, and light that behaves like light: a candle or a lamp lights up the books next to it.
- Twenty things to put in between, from a sleeping cat to an old computer.
- Eleven walls: wallpaper in ten colours, wood, brick, book pages, the night sky.
- 18 themes, light and dark, or one of your own from four colours.
- The other pages are places too: a card catalogue for your lists, a type case as calendar, an open book for every title.

ADDING BOOKS
- Scan the barcode, search by title or author, or type a book in.
- Seven catalogues are asked at once.
- Bring your list along from Goodreads, StoryGraph or any CSV file.

READING
- Stars, reviews, a spice level, reading sessions with a timer.
- Take a photo of a page and keep the quote: the text is read on your phone.
- Goals, statistics, a reading calendar, and a look back at every month and year.

FRIENDS
- Show friends your shelf and lend each other books. Only people with your code can see it, and you can block or report anybody.

AN ACCOUNT ONLY IF YOU WANT ONE
- Without one, everything stays on your phone.
- With one, your library is the same on every phone and in the browser, at shelfmark.schmidtbit.ch.

No ads and no purchases. Shelfmark is open source: github.com/TRGamer-tech/shelfmark
```

### Deutsch

Titel: `Shelfmark: Dein Bücherregal`

Kurzbeschreibung:

> Deine Bücher auf einem Regal, das echt aussieht. Mit Lesetagebuch und Zitaten.

Vollständige Beschreibung:

```text
Shelfmark ist ein Lesetagebuch, das wie ein echtes Bücherregal aussieht. Du stellst deine Bücher hinein, bewertest sie, hältst fest, was du gerade liest, und findest dasselbe Regal auf jedem Gerät.

EIN REGAL ZUM ANFASSEN
- Buchrücken aus Stoff, Leder und Papier, Bretter mit Maserung und Licht, das sich wie Licht verhält: Eine Kerze oder eine Lampe beleuchtet die Bücher daneben.
- Zwanzig Dinge für dazwischen, von der schlafenden Katze bis zum alten Computer.
- Elf Wände: Tapete in zehn Farben, Holz, Backstein, Buchseiten, der Nachthimmel.
- 18 Designs, hell und dunkel, oder ein eigenes aus vier Farben.
- Auch die anderen Seiten sind Orte: ein Zettelkasten für deine Listen, ein Setzkasten als Kalender, für jeden Titel ein aufgeschlagenes Buch.

BÜCHER ERFASSEN
- Barcode scannen, nach Titel oder Autor suchen oder von Hand eintragen.
- Sieben Kataloge werden gleichzeitig gefragt.
- Nimm deine Liste aus Goodreads, StoryGraph oder einer CSV-Datei mit.

LESEN
- Sterne, Rezensionen, Spice-Level, Lesesitzungen mit Timer.
- Fotografiere eine Seite und behalte das Zitat: Der Text wird auf dem Handy erkannt.
- Ziele, Statistik, ein Lesekalender und Rückblicke auf jeden Monat und jedes Jahr.

FREUNDE
- Zeig Freunden dein Regal, und leiht einander Bücher aus. Nur wer deinen Code hat, sieht es, und du kannst jeden blockieren oder melden.

EIN KONTO NUR, WENN DU WILLST
- Ohne Konto bleibt alles auf deinem Handy.
- Mit Konto ist deine Bibliothek auf jedem Handy und im Browser dieselbe: shelfmark.schmidtbit.ch

Keine Werbung und keine Käufe. Shelfmark ist Open Source: github.com/TRGamer-tech/shelfmark
```

## 5. Test, then production

**A personal developer account made after 13 November 2023** has to run a closed test first: at least
12 testers who stay in it for 14 days without a break. An account of an organisation can skip this and
go to production at once.

1. **Test and release > Testing > Closed testing** (Testen und veröffentlichen > Test > Geschlossener
   Test): create a list with the Google addresses of the testers and choose the countries.
2. **Create new release** (Neuen Release erstellen), upload the `.aab`, paste the release notes below,
   and send it to Google for review.
3. When it is approved, the page **Testers** has a link. Every tester opens it, agrees and installs the
   app from Google Play.
4. After 14 days the dashboard offers **Apply for production** (Produktionszugriff beantragen). Google
   asks how the test went and what was changed because of it.
5. **Production > Create new release**, the same or a newer `.aab`, countries, done.

Release notes for 2.0.2, the first version everybody can get:

```text
<en-US>
The first version on Google Play: a real bookcase with light and shadows, and every other page is a place in a library, from the card catalogue to the open book. Put your books on it, photograph quotes right out of them, lend books to friends.
</en-US>
<de-DE>
Die erste Version bei Google Play: ein richtiges Regal mit Licht und Schatten, und jede andere Seite ist ein Ort in einer Bibliothek, vom Zettelkasten bis zum aufgeschlagenen Buch. Stell deine Bücher hinein, fotografiere Zitate direkt aus dem Buch und leih Freunden Bücher aus.
</de-DE>
```

Release notes for 2.1.0:

```text
<en-US>
Everything was gone through. Two devices at once both keep what they did. A library that gets lost on the phone comes back from your account. Backups come back whatever their size. Lists from other apps keep umlauts, dates and volumes. What you typed is still there when you turn the phone. A finished book counts with all its pages. The scanner goes on while books are looked up, and the shelf scrolls smoother and saves battery.
</en-US>
<de-DE>
Alles wurde durchgesehen. Zwei Geräte gleichzeitig: Beide Änderungen bleiben. Geht die Bibliothek auf dem Handy verloren, kommt sie aus dem Konto zurück. Backups kommen in jeder Grösse zurück. Listen aus anderen Apps behalten Umlaute, Daten und Bände. Getipptes ist noch da, wenn du das Handy drehst. Ein beendetes Buch zählt mit allen Seiten. Der Scanner macht weiter, während Bücher gesucht werden, und das Regal scrollt ruhiger und braucht weniger Strom.
</de-DE>
```

## What Google may ask about

Friends see each other's reviews and can send a note with a loan request. For content by users the
[policy](https://support.google.com/googleplay/android-developer/answer/9876937) wants rules, a way to
report it and a way to block people. All three are there: the menu of a friend and of a loan has "Report"
and "Block", and the [house rules](https://shelfmark.schmidtbit.ch/rules) are linked where an account is made
and where a friend is added. Reports arrive on the server, and the app tells the operator about them
([`supabase/README.md`](../supabase/README.md), "Blocking and reporting").

The search shows titles and covers of any book in seven catalogues. For apps with a catalogue the
[policy](https://support.google.com/googleplay/android-developer/answer/9878810) wants minors kept away from
titles with sexual content. Shelfmark leaves out what a catalogue files under erotica, what a publisher
recommends from 18 on and what says so in its title or blurb, tells the reader how many books that were, and shows
them only after somebody said to be 18. No rule finds every such book: if one slips through, its title belongs into
`web/test/fixtures/adult-cases.json`, which the app and the website are tested with.

The console may also note that debug symbols are missing for the native code. That code belongs to
Android's and Google's own libraries, and the note does not hold anything up.

## Every version after that

Merging a higher `versionName` and `versionCode` into `main` publishes a release on GitHub with both files, once all tests have passed. Upload its
`.aab` under **Production > Create new release**.
