# The Shelfmark server

A Supabase project, used for three things: signing in, keeping a library in step between
phone and website, and friends. `schema.sql` is all of it. This page is the contract that
the Android app (`app/`) and the website (`web/`) are written against.

## Signing in

Supabase Auth with e-mail and password. Every request carries the project's publishable
key in the header `apikey`. A signed-in caller adds `Authorization: Bearer <access token>`.
The user id of the account (`auth.uid()`) is the person's id everywhere: in the library
shared with friends, in loans, in the list of friends.

## Functions

All calls are `POST /rest/v1/rpc/<name>` with a JSON object of named arguments. All of
them answer with a JSON object. All but the first need a signed-in caller and act for that
caller only. A refusal is HTTP 400 with `{"code": "P0001", "message": "shelfmark:<reason>"}`.

| Function | Arguments | Answer | Refusals |
| --- | --- | --- | --- |
| `shelfmark_ping` | none | `{ok, schema, time}` | none. Works without signing in. The daily check |
| `shelfmark_hello` | `p_name?` | `{id, code, name}` | Creates the profile on first use, sets the name when given |
| `shelfmark_new_code` | none | `{code}` | |
| `shelfmark_add_friend` | `p_code` | `{id, name}` | `unknown_code`, `own_code`, `blocked`, `full` |
| `shelfmark_remove_friend` | `p_friend` | `{ok}` | |
| `shelfmark_block` | `p_person` | `{ok, code}` | `unknown_person` |
| `shelfmark_unblock` | `p_person` | `{ok}` | |
| `shelfmark_report` | `p_person`, `p_reason`, `p_words?`, `p_book?`, `p_loan?` | `{ok}` | `unknown_person`, `unknown_loan`, `invalid`, `full` |
| `shelfmark_publish` | `p_library` | `{at}` | `bad_request`, `too_large` |
| `shelfmark_loan_ask` | `p_friend`, `p_book`, `p_info?`, `p_note?` | a loan | `not_friends`, `invalid`, `taken`, `full` |
| `shelfmark_loan_act` | `p_loan`, `p_action`, `p_due?`, `p_reason?` | a loan | `unknown_loan`, `not_allowed`, `taken`, `invalid` |
| `shelfmark_publish_patch` | `p_at`, `p_set?`, `p_gone?`, `p_rest?` | `{at, holds}` | `conflict`, `bad_request`, `too_large` |
| `shelfmark_sync` | `p_known?`, `p_tag?`, `p_parts?` | `{id, code, name, time, friends, libraries, loans, blocked, messages, vault, shared, schema, tag, reports?}` or `{same, tag, time}` | |
| `shelfmark_send` | | | always `outdated` |
| `shelfmark_vault_pull` | `p_known?`, `p_patches?` | `{revision, at, payload}`, or with `payload: null` and `{patches, holds}` | |
| `shelfmark_vault_push` | `p_payload`, `p_expected?` | `{revision, at}` | `conflict`, `bad_request`, `too_large` |
| `shelfmark_vault_patch` | `p_expected`, `p_set?`, `p_gone?`, `p_rest?` | `{revision, at, holds}` | `conflict`, `bad_request`, `too_large` |
| `shelfmark_covers_shown` | | `{names: [...]}` | |
| `shelfmark_vault_history` | | `{versions: [{revision, at, books}]}` | |
| `shelfmark_vault_restore` | `p_revision` | `{revision, at}` | `unknown_version` |
| `shelfmark_delete_account` | none | `{ok, login_kept}` | |

Every one of them refuses with `signed_out` when nobody is signed in (or with HTTP 401
"permission denied for function" when the request carries no user at all).

Times are milliseconds since 1970. Friend codes are ten characters from
`ABCDEFGHJKLMNPQRSTUVWXYZ23456789`, shown to people as `ABCDE-FGHJK`. Whatever is typed in
is accepted in any case and with any punctuation.

`shelfmark_sync` answers with:

- `libraries`: `[{owner, at, payload}]`, the shared libraries of friends that are newer
  than the caller has. `p_known` maps a friend's id to the `at` of the copy the caller
  holds. A caller that keeps nothing passes `{}` and gets all of them, twenty at a time: whoever
  gets twenty asks again for the rest.
- `friends`: `[{id, name, joined, since}]`. `joined` is true on the side of the one whose
  friend code was typed in: this friend came by my code. `since` is when, in milliseconds.
  See [Friends who join](#friends-who-join).
- `loans`: every loan the caller is part of and has not put away, the newest question
  first. See [Loans](#loans).
- `blocked`: `[{id, name, at}]`, whom the caller has blocked. See
  [Blocking and reporting](#blocking-and-reporting).
- `reports`: how many reports are waiting, only for whoever runs the server. Everybody else
  does not get the field at all.
- `vault`: the revision the caller's own library has, so nobody has to ask for it. `shared`:
  when the part of it that friends see was published last, by whichever device.
- `schema`: what the server can do, the same number as `shelfmark_ping` says. See
  [Saving what changed](#saving-what-changed).
- `tag`: a mark of this very answer. A caller that names it the next time (`p_tag`) gets
  `{same: true, tag, time}` and nothing else as long as nothing is new, which is about 80 bytes
  for most of the looks there are: one a minute while an app is open, four an hour while it is
  not. Everything counts as new that is in the answer, the own library among it.
- `messages`: always `[]`. A leftover of the mailbox that borrow requests used to travel
  through, like `p_ack`, which is ignored, and `shelfmark_send`, which only says `outdated`
  so that a version of the app from before explains itself.

## The vault: one library on every device

`payload` of the vault is the whole library of an account as one JSON document. It is the
same document as a backup of the app, the class `BackupPayload` in
`app/src/main/java/ch/schmidtbit/shelfmark/data/share/SharePayloads.kt`, whose parts are
the classes in `data/model/Models.kt`: `books`, `shelves`, `links`, `quotes`, `sessions`,
`notes`, `goals`, `purchases`, `ornaments` and `prefs`. Fields that have their
default value are left out by the app, so a reader fills in the defaults. The website keeps
fields it does not know when it writes a document back. The app does not, so a new field
is taught to the app first.

`prefs` is everything that makes the shelf look the way its owner left it, so that it looks
the same on every device: `profileName`, `shareStatus` and `shareRatings` (what friends may
see), `minutesPerPage`, `theme` (a theme key, `system`, or `custom:<id>`), `customThemes`,
`viewMode` (`COVERS`, `SPINES` or `LIST`), `sort` (`ADDED`, `TITLE`, `AUTHOR` or `RATING`),
`motion` (the lively shelf on or off), `faceOutReading` (books being read stand with their
cover to the front, see [Face out](#face-out); default `false`), `festive` (the festive
decoration, see [The festive season](#the-festive-season); default `true`) and `wallpaper`
(the colour of the wallpaper behind the shelves, see [The wall](#the-wall); default `""`, which
means the colour the theme comes with), `wall` (the kind of wall; default `""`, which means
the willow wallpaper). A custom theme in `customThemes` may carry its own
`wallpaper` as well. Ornaments and lists are part of the library itself.

## The wall

`prefs.wall` says what hangs or stands behind the shelves:

| Key | What it is | Colours |
|---|---|---|
| `""` or `willow` | wallpaper with willow boughs | the ten below |
| `marble` | marbled endpaper | the ten below |
| `stripes` | satin stripes | the ten below |
| `forest_floor` | mushrooms, snails, moths | the ten below |
| `panelling_oak`, `brick_white`, `pages` | oak boards, whitewashed brick, pages of old books | its own, light |
| `panelling_walnut`, `brick`, `cubes`, `night_sky` | walnut boards, brick, pixel planks, no wall but the sky | its own, dark |

An unknown key (from a newer version) is shown as the willow wallpaper and kept as it is. The
pictures and their relief are painted by `tools/wallpaper/make_wall.py` and `make_walls.py`;
`web/public/shelf/walls.json` lists them with their sizes. The night sky takes no light and no
shadow, everything else does (see [Light on the shelf](#light-on-the-shelf)).

A wallpaper comes in ten colours, five light and five dark:

| Key | Light or dark |
|---|---|
| `sage`, `rose`, `sky`, `sand`, `lavender` | light |
| `forest`, `midnight`, `plum`, `cocoa`, `charcoal` | dark |

Which colour a wallpaper has, the first that applies:

1. `prefs.wallpaper`, when it is one of the keys above.
2. With a custom theme as `prefs.theme`: that theme's own `wallpaper`, when it is one of the
   keys; otherwise `sage` for a light custom theme and `forest` for a dark one (light means
   its background is lighter than its text).
3. The wall the theme comes with:

| Theme | Wall | Theme | Wall |
|---|---|---|---|
| `paper` | `sage` | `ember` | `cocoa` |
| `peach` | `sand` | `forest` | `forest` |
| `lavender` | `lavender` | `midnight` | `midnight` |
| `rose` | `rose` | `plum` | `plum` |
| `slate` | `sky` | `deepsea` | `midnight` |
| `sage` | `sage` | `ocean` | `forest` |
| `sky` | `sky` | `mocha` | `cocoa` |
| `sand` | `sand` | `cocoa` | `cocoa` |
| `mint` | `sage` | `graphite` | `charcoal` |

`system` follows the light or dark theme it stands for at that moment. An unknown key (from
a newer version) is treated like `""`. Snow, fireworks and confetti take their light or dark
colours from the wall, not from the theme, so they always show on it.

Saving works by revision:

1. `shelfmark_vault_pull(p_known)` answers with the current `revision`. The `payload` is
   `null` when `p_known` is that revision already. An account that never saved has
   revision 0.
2. `shelfmark_vault_push(p_payload, p_expected)` saves only if the vault is still at
   revision `p_expected`, and answers with the new one. Otherwise it refuses with
   `conflict`: fetch, apply the change again to what came back, and save again.

### Saving what changed

Most saves change one book, and a library has hundreds. A server that says `schema: 6` or more
takes and gives the change alone. An older one refuses what it does not know with `PGRST202`
("could not find the function"), so a client sends `p_tag`, `p_parts`, `p_patches` and patches only
after an answer that had that number, and goes back to whole saves when it is refused all the
same.

A change is three things, and the same three everywhere:

- `p_set`: by the name of the list, the entries that are new or different, each as a whole.
- `p_gone`: by the name of the list, the ids of the entries that are gone.
- `p_rest`: every other field that changed, as a whole. `links` are in here (they have no id of
  their own), `prefs`, and `exportedAt`.

`shelfmark_vault_patch(p_expected, ...)` puts them onto the library at revision `p_expected` and
answers with the new revision, or refuses with `conflict` like a whole save. `holds` says how
many entries each list has now. A client whose own library has other numbers than that (an
empty list may be left out on one side) saves the whole library on top of the new revision:
something differed that neither side knew of.

`shelfmark_vault_pull(p_known, p_patches: true)` answers with `patches`, the oldest first, each
`{set, gone, rest}`, when every save since `p_known` was made like that and all of them together
weigh less than the library. They are put one after the other onto the library as it was at
revision `p_known`. This server makes one patch of them: what was changed since, as it is now, so
that nothing that was written and taken back in between goes out. Otherwise `payload` is the whole
library as always.

`shelfmark_publish_patch(p_at, ...)` does the same for what friends see. The lists and fields
are those of `library` in the document, and `p_at` is what the last publish answered. It reaches
the friends the same way: with `p_parts: true`, `shelfmark_sync` names a library the caller has
from before those changes as `{owner, at, patches, holds}`, without a `payload`. They are put onto
the books of that friend that are there, and when those are not as many afterwards as `holds`
says, the caller names `0` for this friend the next time and gets the whole library.

A client sends a change when it is much lighter than the whole, half of it at most, and the
whole library otherwise. A star is about one kilobyte this way, in a library of 300 books in
place of 350, in one of 2,000 in place of 2,350.

Ids of new books, lists, quotes and so on are numbers that fit a JavaScript number and
must not collide between devices. The website uses `Date.now() * 1000 + (0..999)`. A phone
counts up from a range of its own, below 9e14.

Days (`startedOn`, `finishedOn`, `day`, `lentSince`, goal days) are days since 1970-01-01
in local time (`LocalDate.toEpochDay`). Moments (`addedAt`, `createdAt`, `startedAt`,
`updatedAt`) are milliseconds since 1970.

**A library a client cannot read is never replaced.** A document that is damaged, has a
shape the client does not know, or names a `format` higher than the client knows (a
document without `format` is format 1, and so is everything written today) stops the sync
on that device: the client says that it needs an update, and writes nothing over the
document, neither its own library nor an empty one. "No document yet" (revision 0) is the
only case in which a client writes without having read.

A word the client does not know where a fixed set is expected (an ornament, a format, a
status that a newer version invented) has to come back the way it came. A client that can
keep it as it is and write it back unchanged does that (the website does). A client that
would have to turn it into something else, or drop the entry, stops instead, as for a
document it cannot read (the Android app does, its words are fixed types).

**Earlier versions.** When a save replaces a library, the server keeps the version it
replaced, unless it kept one within the last hour. It holds on to the five newest, and
beyond those to the last one of each of the five most recent days that have any: ten at
most. `shelfmark_vault_history()` lists them (which revision, when it was saved, how many
books, never the documents themselves). `shelfmark_vault_restore(p_revision)` makes one
the library again, as a new revision, and keeps the one it replaces in turn. Every device
then takes the restored library over like any other change from elsewhere. A server from
before this has neither function, and a client says so instead of offering the list.
`shelfmark_ping` answers `schema: 4` on a server that has them. Together they weigh no more than
20 MB, the newest one is always kept.

## Cover photos

A cover that was photographed is uploaded, so that it has an address every device and
every friend can show. Afterwards it is an ordinary `coverUrl`.

- Upload: `POST /storage/v1/object/shelfmark-covers/<user id>/<file name>` with `apikey`,
  `Authorization: Bearer <access token>`, `Content-Type: image/jpeg` (or png, webp),
  `x-upsert: true`, and the picture as the body. At most 2 MB, so clients scale a photo
  down first (the app: 1000 pixels on the longer side, JPEG).
- Its address: `/storage/v1/object/public/shelfmark-covers/<user id>/<file name>`. It needs
  no sign-in, but nobody can guess it.
- Remove: `DELETE /storage/v1/object/shelfmark-covers/<user id>/<file name>`.

Everybody can write below their own user id only. In a book, `coverPath` is the name of the
picture's file on the phone that took it (it means nothing anywhere else), and `coverUrl`
is what everybody shows. Whoever gives a book another cover, from a catalogue or by an
upload of its own, clears `coverPath`: otherwise the phone that still has the old photo
would go on showing it, and upload it again.

A picture is removed from the storage when nothing shows it any more: when its book is
deleted or gets another cover, no other book of the library uses the same address, and none of
the [earlier versions](#the-vault-one-library-on-every-device) the server keeps shows it, because
those can be brought back. `shelfmark_covers_shown()` names the pictures in the caller's own
folder that the library or one of those versions shows. A client removes what is not among them.
With a server that has no such function it removes nothing. What only an earlier version showed
is removed once that version is no longer kept: the app looks the folder through once a week, and
takes off what nothing showed the week before either.

The picture of somebody else's book (a borrowed one, a wish from a friend's shelf) lies in the
folder of that friend, who may remove it. The app copies it into the reader's own folder.

Before an account is deleted the client lists the account's own folder
(`POST /storage/v1/object/list/shelfmark-covers` with `{"prefix": "<user id>"}`) and removes
everything in it, also the pictures of books that are long gone, while it is still allowed to.

## What friends get

After a save that changes it, the client also publishes the part of the library that
friends may see: an envelope `{app: "shelfmark", v: 1, type: "library", library: {...}}`
as built by `ShareCodec.buildLibrary` (same file as above). `library.ownerId` has to be
the caller's user id, a client ignores a library whose `ownerId` is not the friend it
came from. Reading status, lists, ratings and reviews are only included when
`prefs.shareStatus` and `prefs.shareRatings` say so.

The name friends see lives in two places, the profile on the server and
`prefs.profileName` in the vault. The vault is the one that counts: a client that sees them
differ calls `shelfmark_hello(p_name)` with the name from the vault.

A book is `available` to friends when it is owned, may be lent (`lendable`), is not lent
by hand (`lentTo` is empty), is not away (see [Books that are away](#books-that-are-away)),
and no loan of it is `agreed`, `handed`, `on_loan` or `given_back`. A client publishes again when a loan changes that.

## Face out

In the spine view every book shows its spine. A book can be turned to show its **cover**
instead, the way a bookshop puts a book it likes face out between the others. A book stands
on more than one shelf: on the one of its status, and on every list of one's own it is on.
**Each of these places has a say of its own**, so a book can show its cover among the unread
ones and its spine on the list "Fantasy":

- `faceOut` on the **book** is about the shelf of its status (`true`, default `false`, left
  out when `false`). With `prefs.faceOutReading` every book that is `READING` stands face out
  on the shelf "Reading" as well, whatever its own `faceOut` says.
- `faceOut` on the **link** (`links[]`, a book on a list) is about that list: `true` or
  `false`, both written out. A link without it was made before lists had a say, or by an
  older version of the app: there the book stands as it does on the shelf of its status.

Turning a book changes one place and no other. So before `faceOut` of a book changes, every
link of it that has none gets the value that is shown at that moment (the shelf of its status,
`prefs.faceOutReading` included), and only then the book is turned. A book that is put on a list starts
there with its spine: the new link says `false`. Where books are shown without a shelf (the
results of a search, the books that are lent out), they stand as on the shelf of their status.
A book is moved to another status with its `faceOut`.

`prefs.faceOutReading` cannot be overruled by turning the book on the shelf "Reading": there it
is not on offer. On a list of one's own it always is.

- A book that stands face out takes the width of its cover on the shelf and does not lean;
  the books next to it keep their spines and lean as before.
- It is drawn as everywhere else: its cover picture, or the drawn cover, with the ribbon
  of its list, and away when it is away.
- Only the spine view knows it. The cover view shows every book face out anyway, the list
  shows none.
- The reader turns a book on its page ("Show the cover on the shelf": one switch, or one per
  shelf when the book is on lists as well) and, in the app, by a long press on the spine or the
  cover on the shelf, for the shelf it stands on; the website offers the same from the book's
  spine with the context key and in its menu.

## The festive season

From the first Sunday of Advent (the fourth Sunday before 25 December) until 6 January,
both included, the shelf is festive. The season has three phases, decided from the reader's
own calendar day each time a page is drawn; nothing is stored about it, so on 7 January it
is all gone again by itself.

| Phase | Days | What the shelf shows |
|---|---|---|
| `christmas` | first Sunday of Advent to 26 December | fairy lights along the front edge of every shelf board, and snow |
| `newYear` | 31 December and 1 January | fireworks on the wall behind the shelves, confetti on the boards, and snow |
| `winter` | 27 to 30 December, 2 to 6 January | snow only |

The snow drifts where the dust drifts the rest of the year. On a few days there is a
greeting of the day instead of the usual one: 24 to 26 December "Merry Christmas",
31 December "Happy New Year's Eve", 1 January "Happy New Year".
`supabase/samples/festive-season.json` holds days with their phase and greeting; both
clients test their rule against it.

- `prefs.festive` switches all of it off and on for the account. The switch is shown in the
  settings only during the season.
- The lights twinkle slowly (no light changes more than twice a second, and never all at
  once) and the snow falls slowly. The fireworks are real shells (willow, peony, crown) that
  light the shelf: at most three burst at once and two never start within 1.2 seconds of each
  other, so there are always fewer than three flashes in a second. In this phase the room is
  dark, as at midnight, so that their light shows.
- With the lively shelf off or with less movement asked for by the system, the lights glow
  without twinkling, no snow falls, and three bursts stand still.
- Confetti lies still on the boards, between and behind the books.
- It is decoration: a screen reader does not hear it, nothing can be tapped, and it never
  covers a book or its words (the fireworks are on the wall, behind books and labels).
- The website's front page shows the lights on its shelf in the `christmas` phase and a few
  still bursts and the confetti in the `newYear` phase, without a switch and without movement.

## Light on the shelf

A candle, a lamp, the fairy lights and the fireworks light what stands around them, in the app
and on the website alike. How, and with which numbers, is written down in
[tools/render/reference](../tools/render/reference/README.md); both clients test against the
`light-cases.json` there. The ornaments are pictures rendered once per direction of light by
`tools/render/ornaments.py`. None of this is stored in the library.

## Books that are away

A book that is not in the reader's hands is drawn **away**: see-through (about 45 percent)
with a dashed outline, like the outline left where something used to stand. Both clients
decide it the same way, from the book alone, in this order:

1. **Lent:** `lentTo` is not blank. That is a book lent by hand and a book whose loan is
   `on_loan` or `given_back` (the rules above write `lentTo`), in every list. It is solid
   again once it is back, that is once `lentTo` is empty.
2. **Read:** a book that is `READ` and not lent is solid, whoever owns it. That is what
   marking a book read does: it was read, it belongs to the reader's shelf.
3. **Given back, not finished:** `ownership` is `NOT_OWNED` and the book was borrowed
   (`loanId` or `borrowedFrom` is not blank).
4. **Not mine:** `ownership` is `NOT_OWNED` and the book was never borrowed (a wish, a copy
   from the library, a book read somewhere else), or the book is on the wishlist while it
   says it is owned (`WISHLIST` with `OWNED`, which a move to the wishlist leaves behind: a
   wish is not on the shelf, whatever the ownership says).
5. Everything else is here: an owned book in any list but the wishlist, and a borrowed book
   (`BORROWED`) in every list, since the reader has it.

[`samples/away-cases.json`](samples/away-cases.json) holds every combination of list,
ownership, lending and past borrowing with the answer, and both clients are tested against
it.

Away is drawn wherever the library stands on a shelf: spines, covers and list, the shelves
of the reader's own lists, search and filters, the book that is being read on the shelf's
first card, and the cover on the book page. Statistics, calendar, recaps and milestones tell
what happened and draw every book as usual. The words are said as well, for a screen reader
and next to the book where there is room: `book_away_lent` ("Lent to Bo"),
`book_away_returned` ("Given back to Lena, not finished") and `ownership_not_owned` ("Not
mine"). Text stays readable: in the list the cover is see-through, the title and author are
not.

A book that is away is not available to friends either: `available` in what is shared also
needs the book not to be away (a wish that says it is owned was offered for borrowing before).

## Friends who join

Whoever types in a friend code is connected at once, and the owner of the code is not
asked. So the owner is told: a friend in `friends` with `joined: true` whom this device has
not seen before is news ("Anna is now your friend", with the hint that she can be removed).
The one who typed the code is not told, they did it themselves. As with loans, the first
look after signing in tells no news: everybody who is there then is taken as seen.

## Blocking and reporting

Friends read each other's words: a name, the names of lists, reviews, the note of a question
for a book and the reason of a no. What has no place there is written down in the house rules
of the website (`/rules`, `/de/regeln`), which come with an account. Whoever meets it can do two
things, both on the friends page, at a book on a friend's shelf and at a loan. Neither works
for a friend whose library came as a file: there is nobody on the server to act on, and
removing them is enough.

**Blocking** (`shelfmark_block`) ends the friendship for both sides like
`shelfmark_remove_friend`, and keeps it ended:

- Neither can add the other by a code. The one who was blocked gets `unknown_code`, as if
  nobody had that code, and is told nothing. The one who blocked gets `blocked`.
- The caller gets a new friend code (`code` in the answer), so that the old one does not let
  the same person in with another account.
- A loan that is `agreed`, `handed`, `on_loan` or `given_back` goes on, because a book is in
  somebody's hands. In what the caller gets of it (`shelfmark_sync`, `shelfmark_loan_act`) the
  words of the blocked person are empty, and their name is the one from before the block.
- Every loan between the two that is over is put away for the caller, the questions among them
  that end with the friendship: nothing of the person is left on the page of the loans.
- The client removes their shelf from the device, like after removing a friend.
- `blocked` in the answer of `shelfmark_sync` lists them. The friends page shows that list, and
  offers to take a block back (`shelfmark_unblock`). After that it takes a code to be friends again.

**Reporting** (`shelfmark_report`) hands something to the person who runs the server. `p_reason`
is one of `abuse`, `hate`, `sexual`, `spam`, `impostor`, `other`, `p_words` what the reporter
writes about it (at most 1000 characters). It is about the person, or with `p_book` about a book
on their shelf (its id in their library), or with `p_loan` about a loan between the two. The
server notes down by itself what there was to see: the name, the review, the note. The one who
is reported is not told. The same thing reported twice is one report. Clients offer to block the
person in the same go: first the report, then the block.

**For whoever runs the server.** Reports are rows of `shelfmark.reports`, to be read in the
dashboard (Table Editor, schema `shelfmark`) or with

```sql
select r.created_at, r.kind, r.reason, r.words, r.seen, r.person_id, u.email
from shelfmark.reports r join auth.users u on u.id = r.person_id
where r.closed_at is null order by r.created_at;
```

To be told by the app and the website when one is waiting, enter your own account once:

```sql
insert into shelfmark.operators (user_id) select id from auth.users where email = 'you@example.org' on conflict do nothing;
```

An account that breaks the rules, or whose owner cannot sign in any more and asks for it, is deleted by
hand: first its photographed covers (Storage, `shelfmark-covers`, the folder named like the id of the
account), then the account itself (Authentication, Users). The rows of the tables go with it, the
files do not. This names the folders that were left behind; remove them in the dashboard and not by
SQL, which takes the row and leaves the file:

```sql
select distinct (storage.foldername(o.name))[1] from storage.objects o where o.bucket_id = 'shelfmark-covers'
and not exists (select 1 from auth.users u where u.id::text = (storage.foldername(o.name))[1]);
```

Supabase can write its log of sign-ins into the database (Authentication, Audit Logs, "Write audit logs
to the database"). Switch that off: the log keeps the e-mail addresses of accounts that are gone, and
with a phone that signs in again every hour it fills a free project in months.

When a report is dealt with, close it: `update shelfmark.reports set closed_at = now()
where id = '...';`. The daily check deletes it 90 days later. A report also goes when the account of
either side is deleted.

## Notifications

There is no push service. The Android app looks for news every minute while it is open
and about every quarter of an hour in the background (Android decides when exactly), and
shows a notification for loan news, for a book that is due and for a friend who joined, and for
reports that are waiting if the account runs the server.
The website looks every minute while a tab is open, and, if the reader allowed it, shows
the same news as a notification of the browser while the tab is not the one in front.
With no tab open the website tells nothing until it is opened again.

## Loans

A loan is one record on the server that lender and borrower both read. Neither keeps a
copy that could differ: what a client shows is what the last `shelfmark_sync` said.
`shelfmark_ping` answers `schema: 3` or higher on a server that has loans, and 5 on one that knows
blocking and reporting.

```json
{ "id": "uuid", "role": "lender | borrower", "peer": "uuid", "peerName": "Anna",
  "bookId": 1795439271489008,
  "book": { "title": "", "authors": "", "isbn": "", "coverUrl": "", "pageCount": 0, "format": "UNKNOWN" },
  "note": "", "state": "asked", "reason": "", "dueOn": null,
  "askedAt": 0, "agreedAt": null, "handedAt": null, "receivedAt": null, "givenBackAt": null,
  "closedAt": null, "updatedAt": 0, "byMe": true }
```

- `bookId` is the id of the book in the **lender's** library, `book` what the borrower saw
  of it when asking. `peer` and `peerName` are the other person.
- Moments are milliseconds since 1970. `dueOn` is a day, counted like `startedOn` in the
  vault (days since 1 January 1970), or `null` for "no fixed date".
- `byMe` says whether the last step was the caller's own.

**The life of a loan.** `shelfmark_loan_ask(p_friend, p_book, p_info, p_note)` starts one
in `asked` (asking again for the same book returns the open one; `taken` when the book is
reserved or out). Every further step is `shelfmark_loan_act(p_loan, p_action, ...)`:

| Who | `p_action` | From | To | |
| --- | --- | --- | --- | --- |
| lender | `agree` | `asked` | `agreed` | `p_due`: back by this day, `null` for no fixed date. Others who asked for the book are `declined` with reason `taken` |
| lender | `decline` | `asked` | `declined` | `p_reason`, optional |
| lender | `cancel` | `agreed`, `handed` | `cancelled` | the yes taken back, `p_reason` optional |
| lender | `hand` | `agreed` | `handed` | "I handed it over" |
| lender | `undo_hand` | `handed` | `agreed` | |
| borrower | `receive` | `handed` | `on_loan` | "I have it" |
| borrower | `not_received` | `handed` | `agreed` | "I did not get it" |
| borrower | `give_back` | `on_loan` | `given_back` | "I gave it back" |
| borrower | `undo_give_back` | `given_back` | `on_loan` | |
| lender | `take_back` | `given_back` | `returned` | "I have it back" |
| lender | `not_returned` | `given_back` | `on_loan` | "I did not get it back" |
| lender | `close` | `on_loan` | `returned` | the book is back and the borrower never said so |
| lender | `set_due` | `agreed`, `handed`, `on_loan`, `given_back` | same | `p_due`: another day, or `null` |
| borrower | `withdraw` | `asked`, `agreed` | `withdrawn` | |
| either | `hide` | a loan that is over | same | put away, for the caller only |
| borrower | `hide` | `given_back`, a week after it | same | done with it, also when the lender never says that it is back. `not_returned` brings it back. From `schema: 7` on |

Handing over takes the lender first and then the borrower; giving back the borrower first
and then the lender. Everything else is refused with `not_allowed`: the loan has moved on,
and the client syncs to show where it stands. `returned`, `declined`, `withdrawn` and
`cancelled` are the end of a loan.

**The books follow the loans.** After every sync a client brings the library (the vault)
in line with the loans. Both clients do exactly this, and doing it twice changes nothing:

- *I am the lender* and the loan is `on_loan` or `given_back`: my book `bookId`, unless its
  `loanId` is this loan already, gets `lentTo = peerName`, `lentSince = the day of
  receivedAt`, `loanId = loan.id`.
- *I am the lender* and the loan is in any other state: my book whose `loanId` is this
  loan gets `lentTo = ""`, `lentSince = null`, `loanId = ""`.
- *I am the borrower* and the loan is `on_loan` or `given_back`: my copy of the book has
  `ownership = BORROWED`, `borrowedFrom = peerName`, `loanId = loan.id`. My copy is, in
  this order: the book whose `loanId` is this loan; the book with the id `loanBookId(loan.id)`;
  a book of mine that is the same book (same ISBN, or same title and first author) and
  `NOT_OWNED`, a wish for instance. Where several books of my library share title and first
  author but have different ISBNs, these are the volumes of a series, and only the same
  ISBN counts. If there is none, the client adds one with the id
  `loanBookId(loan.id)`, the fields of `loan.book` (and whatever more the friend's shared
  library says about `bookId`), `status = NONE`, `addedAt = receivedAt`.
- *I am the borrower* and the loan is `returned`: the book whose `loanId` is this loan and
  which is still `BORROWED` becomes `NOT_OWNED`. It keeps `loanId` and `borrowedFrom`,
  with everything the reader noted in it: read, not mine.
- `loanBookId(id)`: the first 13 hexadecimal digits of the loan's id, dashes left out,
  read as a number (0 becomes 1). Two devices of one account that both see the loan make
  the same book, and the vault knows it is one. For tests on both sides:
  `3f2a9c1e-7b4d-4e8a-9c0d-112233445566` gives `1111235846714580`,
  `0000000a-bcde-4f01-8234-56789abcdef0` gives `11259364`,
  `ffffffff-ffff-4fff-8fff-ffffffffffff` gives `4503599627370484`, and
  `9B1DEB4D-3B7D-4BAD-9BDD-2B0D7B3DCB6D` (capitals count the same) gives `2728844865026004`.

`loanId` is a field of a book in the vault, empty by default. A book with a `loanId`
whose loan the client knows shows that loan and its steps. With no such loan (the other
account is gone, or the loan was put away) it is a book lent or borrowed by hand again,
as for somebody without Shelfmark: `lentTo` and `borrowedFrom` are still typed freely.

Three things follow from that, in both clients:

- A friend who never gave themselves a name has an empty `peerName`. An empty `lentTo`
  means "at home", so the rules above write `?` in its place, for `lentTo` and
  `borrowedFrom` alike.
- Whatever ends a loan by hand on a book that has no known loan ("Got it back", another
  ownership) empties `loanId` too.
- A book that is part of a known loan which is not over cannot be deleted: as the
  borrower's copy the next sync would bring it back, and as the lender's book the loan
  would point at nothing. The client says to end the loan first.

A friendship that ends takes the open questions with it: those of the one who ended it
become `withdrawn`, those of the other `declined`. A book that is reserved or on loan
stays a loan.

**News and reminders.** A loan whose `updatedAt` is newer than what this device last saw
and whose `byMe` is `false` is news: the other side did something. Waiting for the reader's
own tap are, as lender, `asked` and `given_back`, and as borrower, `handed`. A loan that
is `on_loan` with a `dueOn` that is today or past is due: both clients show it, and the
phone says so once per loan and day it was due on. For the lender `given_back` is due as
well, for the borrower it is not: they have done what they could.

**What is gone.** Borrow requests used to be envelopes of type `lend_request` and
`lend_answer`, passed through `shelfmark_send` and kept in the vault as `requests`. A
client no longer writes or reads any of it. A vault that still carries `requests` is
read without them, and a file of one of those two types is answered with "from an older
version". Showing a shelf as a file still works; borrowing needs both sides signed in.

## Trying it without Supabase

```sh
createdb shelfmark_dev
psql -d shelfmark_dev -v ON_ERROR_STOP=1 -f supabase/local.sql -f supabase/schema.sql
psql -d shelfmark_dev -v ON_ERROR_STOP=1 -f supabase/test.sql     # the whole story, in SQL
python3 supabase/dev_server.py --dsn "dbname=shelfmark_dev" --port 54330
```

`local.sql` is the small part of Supabase that `schema.sql` relies on (the two roles and
`auth.uid()`), and must never be run on a real project. `dev_server.py` answers the
sign-in calls and the function calls the way Supabase does, including a mode in which new
accounts have to confirm their e-mail address (`--confirm-email`).

No mail is sent by it. Two calls that Supabase does not have stand in for the links in the
mails: `POST /auth/v1/dev/confirm` and `POST /auth/v1/dev/recovery`, each with
`{"email", "redirect_to"}`, answer with the address such a link ends up at once Supabase
has checked it: the page named in `redirect_to`, with a sign-in of the kind `signup` or
`recovery` behind the `#`. A client has to take that sign-in and tell the person what
happened, on whatever page it arrives.
