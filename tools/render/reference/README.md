# The light of the shelf

This is the reference the app and the website are built from. The owner's words for it: "almost
hyper realistic but still fast", "any light source should behave like one", "it should LOOK like
you can TOUCH it", "we are looking at a shelf from the perspective of a grown adult".

- `light.js`: pure functions with all the numbers. Port these.
- `light-cases.json` (written by `cases.cjs`): what they must answer. Test against it.
- `scene.js` and `index.html`: how they are used, as one still picture. It may be slow, the
  clients may not (section 8). Options: `?mode=candle|lights|newyear&dark=1&wall=cocoa&t=0.75`,
  `power=0` New Year without the bursts, `relief=0` without normal maps, `rows=1` the second set.
- `pictures/`: what it looks like. When in doubt, the pictures win.

Where the reference simplifies (its own rows, no headings, no covers), the client's real shelf
stays: headings on paper labels, see-through books, covers, face-out books, leaning, tap targets,
accessibility, contrast rules, no filled box behind or below a title.

## The same on both sides

The app and the website must look the same, and stay fast. `showcase-vault.json` is one library
(21 books, 11 objects) in the format of the vault. Both clients load it and take the same
pictures, 411 dp wide and 914 high at 2 pixels per dp, clock set to 14 December 2026 10:08:30
(outside every greeting; `festive` is off in it), time of the flame 0, seeds as in the code:

| Name | Theme | What |
|---|---|---|
| `same-ember-top`, `same-ember-scrolled` | ember | spine view, at the top and scrolled by 700 dp |
| `same-paper-top`, `same-paper-scrolled` | paper | the same |
| `same-newyear` | ember, `festive` on, 31 December 2026 | the moment 0.75 s after a willow burst at 0.7 of the width and 0.45 of the height |

They are laid over each other. Differences allowed: fonts by a pixel, the bars at the top and
bottom. Not allowed: other sizes, colours, brightness, wood, places of books and objects.

Settled between both sides, where the reference leaves room:

1. Compartments are counted from the top of the whole bookcase (0 under the crown). A heading and
   the first row under it are one compartment. The number `ri` picks the wood exactly as
   `scene.js` does: faces offset 90 x ri, ceiling strip (ri + 1) mod 3, floor offset + 200 and strip
   ri mod 3, sides from pixel row 60 + (700 x ri) mod 1200, board strip (ri x 2 + 2) mod 6 at
   170 x ri + 40. With two bookcases side by side each counts for itself.
2. Outer sides: `timber-panels` at 3 pixels per dp, not stretched, pixel row 60 at the lower edge
   of the crown, repeating downwards; the left one from pixel column 20, the right one from 116.
3. The wall picture starts at the left edge of the shelf area and at the lower edge of the crown;
   its normal map in a compartment starts at the same point.
4. The earlier veil of the page's colour over the wall and the warm glow at its top are gone;
   only New Year dims the wall. Labels stay solid enough by the contrast rule.
5. Wood: rgb(168, 108, 72) in dark themes, rgb(222, 170, 116) in light ones, divided by 0.86.
6. Lettering on spines: Playfair 700, at most 13.5 and 0.42 of the width, smaller by 0.5 until it
   fits the height minus 34, the surname and 20; not below 9, then two lines on spines of 44 and
   more, else shortened with an ellipsis; no surname if that alone makes the title fit. Surname
   Lato, at most 8.5 and 0.3 of the width, ending 20 above the foot.
7. Foil on cloth and leather only where #D9B26A reaches 4.5:1 on the spine, else ink #F8F1E1.
   Leather is 25 % darker than the book's colour. No publisher's outline on paperbacks, their two
   creases always (0.28 and 0.62). Jacket bands: black at 26 %.
8. First thing in a row 32 from the edge of the phone's screen (12 from the inner side), 2 apart, 20
   free above the tallest, in a compartment with a heading 40 between the label and the front top of
   the tallest book, so that the label never lies on the pages of a book seen from above. See-through books show only their spine: no top, no side, no shadow.
9. Glints are worked out for a fixed eye per compartment: the middle of the shelf area, 224 above
   the floor, so that light pictures do not depend on scrolling.
10. A burst has one light picture per face, worked out at a glow of 0.35 (k = 7.0 x 0.35, thrown
    back by the room 1.25 x 0.35) with the usual ceiling of 0.74, and drawn with the opacity
    `min(1, glow(t) / 0.35)`. (Worked out at the peak instead, a pale wall turns grey: opacity on a
    saturated dodge picture mixes in white.)
11. Ornaments under a burst: their added pictures are made for full strength and drawn with the
    opacity `min(1, 5.25 x glow(t))`.
12. The crown stays 12 high and reaches 4 over the sides, the plinth 22 high and 4 set back, shaded
    like the crown and the board edges in `scene.js`, the plinth with black at 0.25 on top.
13. The crease between two books is black at 0.42, fills the 2 dp gap and is as high as the lower
    book; there is none beside an ornament, a leaning or a see-through book.
14. The stars of a burst are drawn over the light on the wall, not under it, or the dodge
    bleaches them.
15. Fairy bulbs hang 12 below the top line of their board; the weakest one in the twinkle still
    glows at 0.45.
16. The flower button on a shelf has the same kind of rounded label as the heading beside it, not a
    circle.
17. The eye of the website is where the app's is: 112 below the top of the window (the app's bar
    and its row of chips) plus 0.30 of the height that is left above the navigation, at every
    width, whether the page is scrolled or not.
18. The screen of the old computer keeps its own light at full strength and in its own colour in
    daylight too; flames and lamp shades keep half of theirs.
19. Icons at the top and the flower and the arrow on a shelf have the quiet colour of the labels,
    not that of the headings. The number beside a heading stands in a round shape 26 high.
20. Fairy bulbs hang at 18 + 43 x i from the inner side, as far as the board goes, in turn warm
    white, red, green and amber. Bulb i on board ri twinkles in group
    `(0b10010110 >> ((i + 3 x ri) mod 8)) & 1`, the groups in 3.6 and 4.9 seconds. Their wire is 7
    below the top line and sags to 9 between them. In daylight they count 0.32, as every lamp does.
21. A book that shows its cover is as deep as its spine would be wide, and its right side is its
    pages, rgb(222, 209, 178). Its pages lie the other way, so no lines are seen on its top. On the
    top of any other book the lines are never finer than the screen, or they look dotted. The cover
    shows around the pages: 0.9 in front of them, 0.6 behind. A top above the eye is not drawn.
22. Signs and words on the accent colour and on red are #1B1714 or white, whichever stands out more.

## 1. Where you stand

The bookcase is a real space. x right, y down, z towards you, in dp (1 dp is 1.45 mm). The front
is z = 0, the case is 186 deep (27 cm), your eye is 1192 (1.7 m) in front of it, in the middle of
the bookcase's width and at **0.30 of the visible height**: an adult looks down on most shelves.
`project()` puts any point on the screen. Things at depth z shrink towards the eye point.

- As you scroll, the eye stays where it is on the screen, so boards passing 0.30 of the height
  turn from showing their top to showing their underside. (This replaces the earlier rule with
  the middle of the screen, and the earlier heights of the faces.)
- The wall is at z = -186, so it is 0.865 as large and moves at 0.865 of the scroll, together
  with the back edges of all compartments. (This replaces 0.9.)
- Each compartment is an open box: ceiling, floor, two sides, and the wall through the open
  back. Draw it cut to its front opening, so that no panel ever covers the board above or
  below it, and all edges meet: the side panel's back edge is the wall's edge.
- Faces are the wood mapped in true perspective (grain runs to the vanishing point), not
  a picture squeezed into a shape. A face less than 0.7 dp high is not drawn.
- Books stand 18 back from the edge and are 97 deep, ornaments stand with them: below the eye
  you see a strip of board in front of them, above the eye the board hides their feet. The board's
  front edge is drawn over everything that stands on it. The shift is only drawn, nothing is laid
  out anew.
- Books show their top (pages between the two covers, fine lines) when it is below the eye, and
  the side that faces the middle of the case. Draw them from the outside towards the middle, so
  nearer ones cover farther ones. A leaning book leans with all its faces.
- With the lively shelf off or less movement asked for: the geometry is the same but frozen as if
  every row stood at 0.62 of the visible height; the wall moves exactly with the shelves.

## 2. Wood

`timber-boards` (six front edges of 16 dp, one above the other), `timber-faces` (three tops of
64 dp, stretched over the depth of 186), `timber-panels` (two sides of 32 dp, grain upwards, also
for the outer sides), 3 pixels per dp, closed along the grain after 683 dp. They hold colour as a
factor: multiply with the theme's wood colour divided by 0.86. Give neighbouring boards different
strips and offsets. Shading of the room as in `scene.js`: each face its gradient, a light upper
edge and a dark lower edge on every board, soft shadows on floor and wall to the right.

## 3. Light is a gain

A surface that gets L more light than the room gives is `1 + G x L` times as bright (G = 2.2).
Blend mode color-dodge does exactly that when the light picture holds `gain(L)` per channel, with
a ceiling of 0.74. So a blue book by a candle stays blue and gets brighter; nothing turns milky.

The room itself: light walls 1.0, dark walls 0.78, New Year 0.48 (the lamps are off, it is
midnight), as a veil of rgb(6, 7, 16) at `1 - room` over wood, books and objects; the wall gets
one only at New Year (0.30 dark walls, 0.60 light walls). On light walls, outside New Year, every
lamp counts 0.32: in daylight a candle does little. Paper labels, buttons, chips and cards lie
above all light and never change, so the readability tests stay as they are.

## 4. Surfaces you can touch

Every material has a normal map (`*-normal`): red and green say how the surface leans to the
right and down (128 is flat), blue how much it shines. `at()` answers for one point, its normal,
its shine and one light: how much comes back dull and how much as a glint towards your eye. That
is what makes a flame wander over the weave, the creases of leather, the open pores of the wood
and the embossed leaves.

- The wall's map lies exactly on its picture: every embossed leaf on its printed leaf, in every
  compartment and at every scroll position.
- Wall, floor, ceiling, sides, board edges: their map (floor and ceiling: the same `timber-faces`
  strip as the colour, laid flat). The board's edges are rounded over 2 dp.
- Spines: the material's map (64, 40 and 64 dp per tile) laid on a round back (angle 2.0 across),
  plus raised bands on leather, plus the letters: stamped foil has the shine 0.97 and pressed
  edges, ink 0.3. The lettering's relief is made from its own drawing.
- Tops and sides of books, being small, get one value each.
- Ornaments have their light passes (section 7), rendered with every bump they have.

## 5. The lights

| Light | Place | far | Colour | k |
|---|---|---|---|---|
| candle | flame, z 6 | 150 | 1, 0.64, 0.33 | 1.35 |
| lamp | bulb, z 6 | 160 | 1, 0.78, 0.52 | 1.25 |
| old computer | screen, z 34 | 74 | 0.42, 1, 0.52 | 0.75 |
| fairy bulb | on its board, z 9 | 24 | its colour | 1.0 |
| firework | the burst, z -140 | 170 | `tint(shell)` | 7.0 x `glow` |
| the same, thrown back by the room behind you | z 260 | 330 | `tint(shell)` | 1.25 x `glow` |

Boards are solid: candle, lamp and computer light only their own compartment. Where they arrive:

- wall: `sees()`, three times from places 3 dp apart, softened by 3 dp; the lamp's shade cuts
  its light into a cone up and one down, softened by 13 dp;
- floor: `shadows()` seen from above, books block it, ornaments by 0.6;
- sides: below the horizon that `sees()` finds at that edge it stays dark;
- bursts reach wall, ceiling, floor, sides, tops and rounded edges of the books directly, and
  the fronts through the room behind you (that light counts 0.2 on the wall, 0.33 on the floor).

The flame is the loop `flame` (4 by 4 frames of 24 by 44 dp, additive, drawn 12 by 22 dp with its
foot on the wick, about 12 frames a second, cross-faded) with a small halo. Everything it lights
follows it: `1 + 0.06 sin + 0.04 sin` with uneven periods between 0.4 and 2.3 s, now and then a
dip to 0.82 over 0.25 s. Lamp and computer are steady. Fairy lights twinkle in two groups per
board, so a board has two light pictures; same twinkle limits as before.

## 6. Fireworks

Real shells, computed, not drawn: `star()` gives the place of a star at any moment, so nothing has
to be remembered from frame to frame. Three kinds in `SHELLS`: `willow` (gold, long hanging
trails; the wallpaper is willow too), `peony` (red), `crown` (silver to blue). Each star is a trail
of `seg` pieces; all pieces of the same age are ONE batched line call (Android: drawLines with a
float array, web: one canvas path), a wide faint one for the glow and a thin bright one, added.
Stars gutter out near their end. A flash in the first 0.22 s, and smoke lit from inside. They burn
between the wall and the books: books, ornaments, boards and sides stand in front of them.

- At most 3 burst at once and never two starts within 1.2 s: always fewer than three flashes a
  second. The light rises over 0.09 s and follows `glow()`. Choose places where a gap between the
  books shows them.
- Less movement, or the lively shelf off: three bursts standing still, each at its best moment
  (willow t = 1.5, peony 0.55, crown 0.7) with their light, no flash. The website's front page
  shows the same still version.
- Confetti stays. Snow stays.

## 7. The ornaments

`ornaments.json`: `box` is the size on the shelf, `at` and `size` say where the picture sits in
it. Draw `room`, then the light passes added. The old drawings go. What lives:

- clock: hour and minute hand turned to the time (dark steel, a soft shadow 0.6 dp to the lower
  right) around `marks.dial`, radius `marks.radius`;
- mug: two or three thin wisps of steam from `steam`, rising 30 dp in about 4 s, alpha at most
  0.14, brighter when a lamp stands near;
- cat: breathes, 1.2 % taller and back every 3.4 s, from its feet;
- candle: the flame;
- old computer: its screen is a light. It adds its own `self` picture and lights what stands
  around it in green (section 5), from `marks.screen`, steady.
  The cursor (`marks.cursor`: x, y, width, height, in rgb(120, 255, 150)) blinks, 0.53 s on and
  0.53 s off; without movement it stays on;
- hourglass: while a reading session is running, a thread of sand 0.5 dp wide falls from the
  neck to the heap (`marks.sand`: x, from y, to y), rgb(205, 148, 84), its brightness trembling
  a little. Otherwise the sand rests.

Everything else stands still.

The order in the picker, twenty in all: PLANT, CACTUS, CANDLE, MUG, VASE, LAMP, GLOBE, CLOCK,
TROPHY, FRAME, PUMPKIN, BOOKEND, CAT, BOOKSTACK, then the six new ones: HOURGLASS, GLASSES,
CARDBOX, COMPUTER, CRANE, CRYSTAL. The picker shows the `room` pictures.

## 8. Speed

The light is worked out per pixel, but **only when the shelf or a light changes, never per
frame**. A frame only puts finished pictures together.

- Every face (wall, floor, ceiling, two sides, board edge) and every spine keeps its light
  picture in its own flat coordinates, so scrolling does not touch it: the face is only placed in
  perspective. App: a bitmap per face, drawn with a perspective matrix (setPolyToPoly) and
  color-dodge. Web: real 3D transforms on the faces, light as a child with mix-blend-mode, the
  eye point as one custom property written in a requestAnimationFrame; the browser's compositor
  does the rest.
- Pictures of steady lights are added into one. A candle has its own, because it flickers: its
  flicker is one opacity. The same for each burst; its pictures are worked out before it starts.
- Working out happens off the main thread (app: Dispatchers.Default, plain loops over int arrays;
  web: a worker), at 1 pixel per dp for faces and 2 for spines. Until a picture is there, the
  shelf shows the room's light only and the new light fades in over 200 ms.
- Only compartments on the screen plus one above and below keep pictures; at most 24 MB in all.
  Nothing runs off screen or in the background. Ornaments are decoded only when they stand on a
  shelf, at the size they are drawn.
- Fireworks: one canvas for all bursts (web: at most 1.5 pixels per dp), at most 36 line calls
  a frame.
- Scrolling recomposes and lays out nothing.
- If frames take longer than 20 ms on average over one second, step down: two bursts and half
  the stars, then the still version, then no glints. Never step up again in the same visit.
- Web budget, measured in the e2e with the CPU slowed 4 times: scrolling a full library with a
  candle and a lamp on screen, 95 % of frames under 16.7 ms of work; New Year under 20 ms. The
  maps load after the first paint, at most 1.4 MB, and only for the shelf view.
- App: tests count recompositions and worked-out pictures while the candle burns, while
  scrolling, and during a burst: none, none, and one set per burst. A test measures how long one
  compartment's light takes to work out.
- Android before 10 has no color-dodge. Android 9 uses Overlay, with the light picture shifted
  (0.8 x value + 127.5) so that black changes nothing; it at most doubles the brightness. Android 8
  uses Screen at 0.35: more of it turns the books milky.
