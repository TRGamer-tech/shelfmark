# The pages as things out of a library

Every page is a place, not a screen with a bar at the top and one at the bottom. The owner's words:
"make the rest of the pages more realistic and book themed", "make sure the buttons don't feel out of
place", "get rid of those ugly old header and footer, they disturb our realistic design", and then,
about the pictures in `pages/`: "build them exactly like the mockups, and don't forget the website".
So the pictures win over this text. App and website look the same.

All sizes are dp in the app and px on the website, for a screen 360 wide. The pieces come from
`../library.py` (furniture, books, brass, leather, the open book), `../papers.py` (paper and ink)
and `tools/fonts/make_fonts.py`; `../pack_library.py` puts them into both clients and writes the measured
places next to them (`Parts.kt`, `parts.ts`), in dp from the upper left corner of each piece. Never
measure a place by eye, take it from there.

## 1. Where a page stands

- **In front of the wall**: shelf, lists, statistics, calendar. The wall is the one the reader chose, it
  scrolls with the furniture.
- **On the desk**: everything else. `desk` is a tile of 720 by 682.67 and closes on all sides. It scrolls
  with the papers.
- Day pieces belong to light themes, night pieces to dark ones: the same rule as for the wood of the shelves.
- The scene fills the whole screen, under the status bar and under the bar for gestures. No page has a
  title bar. Its name is still there for screen readers: a heading, visible where the page has a title of
  its own (section 7), else hidden.
- **Light**: over every scene except the shelf (which has its own light) lies one fixed overlay, under the
  dock and the ribbon, that takes no taps. Night: a warm pool from the upper left,
  `radial(130% 90% at 24% 6%, rgba(255,196,120,.10), rgba(20,10,4,0) 38%, rgba(14,8,5,.17) 80%, rgba(10,6,4,.29))`.
  Day: `radial(140% 100% at 18% 0%, rgba(255,255,255,.16), rgba(255,255,255,0) 40%, rgba(70,40,15,.14))`.
- **Status bar** (app): icons dark on oak and on light walls, white on walnut and on dark walls (mean
  luminance of the wall below 0.4). So that they stay readable when paper passes below them, a shade that
  belongs to the room lies over the top edge: night rgba(20,10,4,.72) at the top, .5 at the lower edge of the
  status bar, 0 another 20 below; by day the same with rgba(255,248,235,.55 / .35 / 0).
- **Furniture** is drawn at one scale for the whole piece: width of the screen / 360, at most 1.25. Type on it
  grows with it. In wider windows it stands in the middle.

## 2. The card index: the way around

- Five cards with tabs stand in a box at the lower edge: shelf (cream), lists (sage), statistics (blue), quotes
  (ochre), friends (rose). 13 free at both sides, 4 between the tabs. A tab is 50 wide and 40 high, the one of
  the open page 118 by 52 with its name (Playfair 700, 15.5) and a small chevron that points up; both widths
  grow with the screen. Radius 9 at the top. The tabs stand 16 above the lower edge; in front of them the edges
  of more cards (9 high, 9 above the lower edge), in front of those the wooden rim `rim`, 12 high, which goes on
  below the bar for gestures.
- Paper of the tabs: `#e8d2a2 #c1c691 #b0bdb2 #e5bc6c #dea784`, at night `#dab980 #b6af73 #a6a78c #d7a656 #d19369`.
  Ink on them `#3a2c20`, on the open one `#2a1c10`.
- Only the five main pages have it. A page behind them has the ribbon (section 3) instead. In windows of 840 and
  more there is room: there the dock stands on every page of the website, in the middle, 640 wide, all five
  names showing.
- **The card of the open page.** A tap on its own tab, or a swipe up from it, pulls the card up: the tab rises, the
  chevron turns, the card comes with it (6 free at both sides, radius 8, the colour of its tab, 220 ms, at once
  without gentle movement). It is as high as what is on it, at most the screen minus 120, then it scrolls. Down
  again: the tab, a swipe down, a tap beside it, Back, Escape. The page behind is not covered by a veil, only
  darkened by 18 %. On the card stands what the bars used to hold:
  - Shelf: the search line; "Zeigen" with every filter and its number; "Ansicht"; "Sortieren nach"; then, as
    lines with an icon, `select_books`, `decorate_title`, `settings_title`.
  - Lists: `lists_new`, `settings_title`. Statistics: `calendar_title`, `recap_title`, `milestones_title`,
    `goals_manage`, `settings_title`. Quotes: the search line, `quote_add`, `settings_title`. Friends:
    `server_add_friend`, `loans_title`, `friends_open_file`, `server_sync_now` with the time of the last one,
    `settings_title`.
  - Headings on a card: Garamond 600, 11, spaced 2, capitals. Words to choose from: Garamond 500, 17, lines 29
    high, 17 between them, the number behind them typed at 11.5. The chosen one is **circled in red pencil**.
    Lines to tap: 40 high (48 for the finger), Garamond 500, 17, icon 21 in `cardHead`, a ruled blue line below.
- A filter that is on, or words searched for, are said on the page while the card is down: the pinned note at the
  top (section 6) then says the name and the number, and has a cross that shows everything again.
- Things to know sit on a tab as a small paper flag at its upper right corner, `stampRed` with white figures, 16
  high: loans that wait for an answer (friends), books in the cart (shelf).
- **Several books**: while selecting, the dock makes way for one card with one tab that says how many, with a
  cross; on the card the word for all or none and four things to do, icon over word. No bars.
- **The library of a friend** has filters too but is a page behind another: it has the ribbon, and one single tab
  with the friend's name whose card holds the filters and what one can do with a friend.
- A book being timed: a strip of paper, 34 high, stands behind the tabs and looks out above them (on pages
  without the dock at the lower edge), typed: title and running time. A tap opens the timer.

## 3. The ribbon: the way back

The silk ribbon `ribbon` in the colour of the binding (section 5), 50 by 76, hangs from the lower edge of the
status bar, 4 from the left, and stays there while the page scrolls. The arrow (23, gold `#f3d491`) lies in its
marked place, the brass `tack` at 0.72 in its own. The first thing on such a page leaves 62 free at the left.

## 4. Papers

A paper is a grey texture (`paper_fine` for slips and cards, `paper_book` for pages of books, `paper_rough` for
pockets; a tile of 360 by 400) multiplied with a colour:

| | white | book | card | manila |
|---|---|---|---|---|
| day | `#f9f6ee` | `#f5eedc` | `#f3e8ce` | `#debe8a` |
| night, under a lamp | `#d4c199` | `#d0bb8d` | `#cfb684` | `#bd9559` |

- Over it light from the upper left: 135 degrees, white .28 to 0 at 26 %, nothing until 66 %, rgba(80,50,20,.10) at
  the end. Corners: slips 2, cards 9, tabs 9.
- Its shadow is three: 0 .6 blur .5 rgba(30,15,5,.55); 1.5 3 blur 3 at .34; 4 9 blur 11 at .26.
- Slips and cards that lie about are turned by up to one degree, each always by the same (from its id: tilt =
  ((|hash| mod 21) - 10) / 10 x 0.9 degrees, `hash` is the one that colours a book). Paper to write on or with
  more than one thing to tap lies straight.
- What is pinned has a brass `tack` of 15 in the middle of its upper edge, or two at its corners.

**Ink**, day / night, at least 4.5:1 on every paper it is used on:

| ink | day | night | for |
|---|---|---|---|
| `ink` | `#241c16` | `#241c16` | print |
| `soft` | `#54463a` | `#3c3027` | second line |
| `faint` | `#75604b` | `#423429` | small headings, labels. By night both are darker than in the pictures: the light of the room dims the lower right of a page |
| `cardHead` | `#8a5a3c` | `#623f29` | headings and icons on cards |
| `hand` | `#1f3566` | `#1f3566` | written with a pen |
| `handOld` | `#59657e` | `#414655` | the same, last year |
| `red` | `#a5341f` | `#7f2918` | words to tap, things to mind |
| `pencil` | `#c0352a` at .85 | `#a32a20` at .9 | circles, ticks, underlines |
| `green` | `#1c5a4b` | `#1b4f41` | titles of printed forms |
| `stamp`, `stampRed`, `stampBlue` | `#5a2d86` `#c0271d` `#2f5d9a` | `#5a2d86` `#891e15` `#284773` | rubber stamps |
| `lead` | `#50505a` | `#48464e` | pencil notes |

On the wood itself: day `#4a280c` with a light edge below (0 .8 rgba(255,240,215,.75)), night `#ffecd2` with a dark one
above (0 -.7 rgba(30,12,4,.75)).

**Type.** Garamond is print, Playfair is what stands on covers, tabs, plates and leather, Typed (Courier Prime) is
what the library fills in, Hand (Caveat) is what the reader writes, Pencil (Reenie Beanie) their notes beside a
text. So a list that is always there has a typed label and one of the reader's own a handwritten one, everywhere.
Small headings: Garamond 600, 11.5, spaced 2, capitals, `faint`. The reader's letter size counts as before; on
labels of a fixed size it counts up to 1.3, and what does not fit gets smaller by steps down to 0.75, then an
ellipsis.

**Drawn by hand**, the same on both sides. Chance comes from `next()`: s = s x 16807 mod 2147483647, r = s / 2147483647,
starting with s = |hash(id)| mod 2147483646 + 1.

- Circle in red pencil: `M12 6C28 .5 60 0 73 7c11 6.5 5 16-14 19.5C40 30 10 29.5 4 20-.5 12 12 4.5 34 3.2c9-.6 18-.4 26 .8` in
  a box of 82 by 30, stretched to the word plus 17, 9 to its left, 29 high; line 1.9, round ends, not stretched.
- Tick box: a square of 13.5, line 1.1 in `ink` at .8, the tick `M3.5 9.5c1.5 1.8 2.6 3.2 3.6 5C9 9.5 12 5 17.5 1.5` 2 thick
  in pencil, in a box of 19. The word stands beside it, both are the target.
- Tally marks: four strokes 5 apart and a fifth across them, then 9 on; line 1.5 in `hand`; stroke i goes from
  (x + r, 2 + 2r) to (x + 2r, 16 + 2r), the fifth from (x - 21 + 2r, 13 + 2r) to (x + 1 + 2r, 4 + 2r), r between -.5 and .5.
  Up to 30, above that the number written.
- Marker strokes: one per line of text, 4 above the baseline box's top edge to 3 above its lower edge, 3 to 7 beyond the
  words at both ends, a little askew, multiplied with the paper at .74, a darker end where the pen stopped.
- Rubber stamps: Typed 700, multiplied, masked with `ink` (128 by 128, white is ink), turned by 1 to 4 degrees.
- The pages of a book as a bar (progress): 13 to 25 high, the cut edge of the pages (lines every 1.9 and 3.4), framed
  1.8 to 2.5 in the colour of the cover, the read part darker, a red ribbon hanging out at the place, the page number
  below, behind the ribbon.

## 5. What to press

A button is a thing that belongs where it lies. It gives way when pressed: 1 down, its shadow half as long.

| Thing | For | Look |
|---|---|---|
| title label of a spine, red leather | the main action of a page or form: add a book, save, sign in, put away | `leather` with `leather_gold`, 210 by 66 with its shadow, longer in the middle; Playfair 700, 16, gold `#f0cd7c`, an icon of 22 before it |
| highlighter | add a quote | `marker` with the word on its barrel, Lato 700, 14.5, a plus on the cap |
| brass plate | new list, other small actions on wood | `press`, Playfair 700, 13, `#2b1c07`, engraved |
| brass knob | decorate a shelf | `knob` with the flower, 62 |
| blank card with a red pencil plus | add a friend | section 6 |
| a word underlined in red pencil | everything on paper that used to be a text button or an outlined one | Garamond 600, 16, `red`, the line drawn by hand 1.6 thick |
| words, one circled | chips | section 2 |
| tick box | switches and boxes | section 4 |
| a ruled line | text fields | label above it in Lato 9.5 capitals `faint`; what is written typed (15, `ink`), in reviews and notes by hand (21 on lines of 27); the line blue, 1.6 and red pencil while writing |

- The binding is the colour of leather and ribbon, by theme: red (126,29,25) for ember, paper, peach, cocoa, mocha,
  sand; green (30,78,52) for forest, sage; teal (14,84,78) for mint; petrol (16,78,88) for ocean; night blue
  (28,44,92) for midnight, deepsea; blue (24,72,124) for sky, slate; plum (76,38,104) for plum, lavender; rose
  (134,32,66) for rose; coal (54,52,58) for graphite. A theme of one's own: the hue of its accent at saturation .6
  and lightness .27, coal when the accent is nearly grey. The pieces are white and get multiplied so that their
  mean is that colour.
- The main button hangs over the page at the lower right (4 from the right, 62 above the lower edge over the dock,
  16 without it, above the keyboard while one is open).
- **Dialogs** are a white slip of paper, held by a tack, 312 wide, over the page darkened by 45 %: title Playfair 20,
  text Garamond 16 on 22, the actions as words at the lower right, the one that goes ahead in `red` and underlined.
- **Sheets from below** are a card pulled up like the one of the dock, without a tab, in cream.
- **Menus** are a slip of card stock with a line per entry, Garamond 17, 48 high, ruled.
- **Messages that pass** are a white slip that slides up over the dock, typed 13, with their action in `red`.
- Waiting: the pages of a small book turning, or the bar of pages filling up when the amount is known.

## 6. The pages of the mock-ups

**Shelf** (`pages/shelf`, `pages/shelf-card`). The note is pinned to the wall: 312 wide, 24 below the status bar, white, turned
by -.8, a tack in the middle. Greeting by hand 31, number of books typed 12.5, a line, then the book to go on with: its
cover 52 by 78, "Weiterlesen" in red small capitals, title Garamond 600, 22, its pages as a bar, "Seite 301 von 904".
Without a book to go on with the note ends at the line. It is part of the scroll, 44 above the crown. Every
heading is a label in a brass frame (`holder`: name typed 15, number 13, chevron), longer names make it
longer up to the knob beside it, which decorates the shelf. The labels in a row above the shelves are gone.
In the view as a list the books stand on one long ruled sheet pinned to the wall, 64 per line.
An empty library: the still life on the board as before, the words on a pinned note.

**Lists** (`pages/lists`). The card catalogue. `cat_top` (the box of the books being read with 0 to 3 tabs, title on each tab
typed 11.5, author and page on the front card, "Am Lesen" on its label), 32 below the status bar; the drawers begin 147
below its upper edge and are drawn before it, so that its shadow falls on them. `cat_row` holds two: 0 is the first row
under the crown, 2 the first under the strip, otherwise 1, 3, 4, 5 in turn. `cat_strip` between the lists that are always
there and one's own: the plate `lists_custom` and the plate to press `lists_new`. Below it one's own, handwritten 21, with
the three dots; blank drawers fill the row and go on until the screen is full. `side_left` and `side_right` run down at x 5
and 340 of 360. The library's drawers: unread, read, wishlist, abandoned. Without lists of one's own the hint is on a
slip pinned over the first blank drawers. Wide: `cat2_top` over two rows side by side.

**Quotes** (`pages/quotes`). Cuttings from the pages of books: book paper, 318 to 326 wide, 10 apart, cut a little askew
(section 4, no point more than 3.5 off), turned. At the upper and lower edge the scissors left a scrap of the
neighbouring lines (6 and 12 high, not for screen readers). Running head: the page number at the outer side, book and author in
small capitals. The quote in Garamond 18 on 25, justified, hyphens, marked in one of four colours (yellow `#ffe24a`, pink
`#ff9ec4`, green `#8fe0c0`, orange `#ffbe6b`, by |hash(id)| mod 4), a flag of the same colour stuck to the right edge.
Below it the note in pencil 21 and the three dots (edit, share, delete). Wide: in columns.

**Statistics** (`pages/stats`). `year_case` 2 below the status bar: the year in the crown, every book finished this year lies on the
board of its month, the first at the bottom. `lying_k` is picked by pages (under 150, 250, 400, 550, 750, more; unknown: the third)
and by the material of its spine (0 to 5 cloth, 6 to 11 leather; paperbacks: cloth), coloured like its spine, the title in Playfair
on its marked place, `lying_gold_k` over it, up to 2.2 to the side. First `lying_shadow` for every stack, its `foot` on the board, its left
edge where that of the books is, cut off at the upright (340 of 360); then the books. Every book but the lowest darkens the one below it by a
line of 1.2 (black at .3, running out downwards). Stacks higher than 92 are pressed together evenly; at
most 14 are drawn, then a paper tag says how many more. A tap on a month shows its books on a slip (as in the calendar). The three
drawers: calendar, recap, milestones. Below it `year_panel`, repeated, and on it, pinned: the ledger of the year on ruled paper with a
red margin (this year and last year in two columns, by hand; the goals as tally marks, or as a bar of pages above 30;
"Eins noch!"; `goals_manage`), then slips for pages per month and per weekday (columns hatched in pencil on squared
paper), authors, genres, formats, ratings (tally marks), the library (typed). Wide: the slips hang on the wall beside the case.

**Calendar** (`pages/calendar`). `case_head` 6 below the status bar: the month on its label with two arrows, the days of the week
on the rail. A `case_row` per week (0, 1, 2, 0, 1, 2), with `side_left` and `side_right` beside it. On a day somebody read its
compartment is lit: `case_glow` added with an opacity of .45 + .40 x amount / most of the month, and the book stands in it: the cover 30
wide, 44 high, on the floor mark, with its shadow; a second one looks out behind it, 6 to the right. The number stands on the board: `no reading`
at .9, today on a small plate of brass, the chosen day circled. `case_foot`: the sum of the month on its label, the year as holes,
one per day, columns are weeks, lit from behind on reading days in four strengths (`#8a5426 #c98237 #ffbf66 #fff0c4`), the
number of reading days and the scale below. A tap on a day brings its slip: the date as a stamp, pages and time, its books to
tap. Phone: the slip slides up from below; wide: pinned beside the case.

**Friends** (`pages/friends`). One's own library card: 328 wide, green band with `friends_card_title`, name by hand 29, `server_your_code`, the code
typed 21, the same code as a real bar code (Code 39, narrow to wide 1 to 2), copy, share, and in its menu a new code.
The blank card: a red pencil plus in a circle and `server_add_friend` by hand on a dotted line. A card per friend, 66 high: a band in their
colour at the left, name by hand 28, number of books typed, stamped since when, the three dots. The loans: the slip with
the stamped dates (up to four, the nearest first, "mir" is the reader; what is late in red and with a stamp that covers
nothing) looks out of a pocket of manila card with `loans_title` and how many are here and there; a tap opens the loans.
Below: what friends may see (tick boxes), notifications, the file to share, people one has blocked, the house rules, each on a white slip.
Signed out, the first card is the form for a library card: e-mail, password, the leather label `account_sign_in`, the word `account_sign_up`.

**Book** (`pages/book`). The open book lies on the desk and fills the screen: `open_top` 34 below the status bar (the page itself begins 10 lower), `open_body` repeated below it
as long as the page is. Both have their fold 29 from the left; for other widths 60 at the left and 40 at the right stay, the middle
is stretched. Four paper tabs stand up behind the page: overview (white), reading (sage), quotes (ochre), notes (rose), 68 by 30, the open one 36 high.
Text runs from 58 to 28 before the right edge. The cover as a plate, 98 by 147; title Garamond 600, 40 on 40 (smaller down to 24 until it takes at most
three lines), author italic 18, a short line, publisher, year, pages, format 13.5; heart, pencil and three dots printed on the page.
Then: the list (words, one circled), progress (bar of pages, 25 high), rating (stars of gold foil and chillies of red foil 27 and 19, the empty ones pressed
in blind), the review by hand on lines, the dates as stamps, "Ex Libris" with the reader's name, where the cover shows (a tick box per shelf), ownership, lists,
details as in a catalogue, the blurb. Reading: the sessions as a ruled table. Quotes: marked passages. Notes: slips of paper stuck to the page, by hand.
Wide (1100 and more): `open2` with both pages, the second half of the sections on the right one.

**Milestones** (`pages/milestones`). "Lesepass": a printed form with a green double frame, a row per kind: its name, the number by hand, five seals of 58.
Reached: `seal` (gold foil); not yet: `blind` (pressed in, drawn over the paper). Their number in Playfair. Below the rows, on a second
sheet, the way so far as a list with stamped dates.

## 7. The pages without a mock-up

The same paper, only calmer: everything lies straight. A page is a column of white slips on the desk, 14 free at both
sides, 14 between them, 18 inside; each old card is one slip with its small heading. The first one carries the
title of the page: Playfair 700, 27, `green`, 62 from the left to make room for the ribbon.

- **Recap**: a page out of a diary (book paper): month or year circled, the time with two arrows, what kind of reader this was by hand, the
  numbers as a ledger, the finished books as covers held by paper corners, the highlights.
- **Goals**: a card per goal, tally marks or bar of pages, `goal_ahead` or `goal_behind` as a stamp. New goal: the leather label.
- **Loans**: a slip per loan with its cover, who, the due date as a stamp, the answers as words, the one that is expected as leather.
- **Adding a book**: three lines on a pulled card. Searching: a card with the search line, below it the hits as catalogue cards (cover 44 by 66, title
  Garamond 600, 17, author italic, the rest typed), a red pencil plus in a circle puts one on the cart, a tick says that it is there.
  The cart: its books on slips, `cart_shelve` as leather. Scanning: the picture fills the screen, only the ribbon and slips lie on it.
- **Editing a book, a quote, a goal, a purchase**: a form of ruled lines; saving is the leather label.
- **The timer**: the running time large in a brass frame, the cover beside it, start and pause as leather, the rest as words.
- **Settings**: a slip per section. The themes as swatches of bookbinder's cloth, the walls as samples of wallpaper, as they are.
- **Decorating**: the panel is a pulled card; its three tabs are paper tabs. What it does stays as in DECORATE.md.
- **The first start, signing in, a new password**: the form for a library card.

## 8. Wide windows (website, 840 and more)

There is no picture for them, so here is what they look like. The scene fills the window, furniture and papers keep
the size they have on a phone (scale 1 to 1.15) and there is more of them side by side, in the middle of the window.
Nothing gets stretched, no sidebar comes back.

- The dock stands in the middle, 640 wide, with all five names, on every page; its rim runs across the window. The
  card that is pulled up is 460 wide above its tab. The key `/` pulls it up and puts the cursor into the search line.
- The ribbon hangs from the upper edge of the window, 24 from the left; from 1100 on it hangs at the left edge of the content.
- **Shelf**: note at the upper left over the first bookcase, the bookcases beside each other as before, the leather label at
  the lower right corner of the window, 24 from both edges.
- **Lists**: the catalogue is two units wide (`cat2_top` over rows of four drawers, the uprights at both ends, one between the units).
- **Statistics**: the case at the left, its door goes down to the floor and stays empty; beside it, 32 away, the slips are pinned to
  the wall in one column (from 840) or two (from 1100).
- **Calendar**: the case at 1.15, the slip of the chosen day (today at first) pinned to the wall beside it, 320 wide.
- **Quotes**: two columns of cuttings, three from 1100, filled one after the other so that the order stays readable; the highlighter
  at the lower right corner.
- **Friends**: at the left one's own card, the blank card and the loans, at the right the cards of the friends; from 1200 a third column
  with the white slips, below 1200 they go on below the right column.
- **Book**: from 1100 the open book with both pages (`open2`, 1040 wide): on the left page the plate and title, list, progress, rating, review
  and dates, on the right one where the cover shows, ownership, lists, details, blurb. The other tabs begin on the left page and go on on
  the right one. Below 1100 the one page as on a phone, 560 wide in the middle, with its fold and the page before it.
- **Milestones**: the pass is 720 wide with its rows in two columns, the way so far on its sheet beside it from 1200, else below.
- **Pages without a mock-up**: slips in two columns of 380, forms in one of 460. A dialog stays 312 to 420 wide.

## 9. What must survive

Every function, every text, every name a screen reader says, every tag of a test. 48 for a finger. 4.5:1 for text.
Gentle movement off means none. Nothing of this may make scrolling slower than the shelf is: pictures are decoded once at the size they are drawn,
nothing is blurred, masked or turned anew while it scrolls, long lists stay lazy.
