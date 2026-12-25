# The light of the shelf

This is the reference the app and the website are built from. `index.html` with `proto.js`
draws it (serve the folder above the renders; `?mode=candle|lights|newyear&dark=1&t=1.5`), and
`light-cases.json` (made by `cases.cjs`) holds the numbers both clients test against.

The idea in one sentence: **every light is one picture of what it lights, drawn once, and only
its strength changes.** That is why it can look like a photograph and still cost almost nothing.

## 1. Light is a gain

A surface that gets L more light than the room gives is `1 + G x L` times as bright (G = 2.2).
Blend mode color-dodge does exactly that when the light picture holds `1 - 1 / (1 + G x L)` per
colour channel. So a blue book by a candle stays blue and gets brighter; nothing turns milky.

- One light picture per compartment and light, on black, contributions added, then held under a
  ceiling of 0.74 (multiply by rgb(188)), then laid over the finished compartment with
  color-dodge. The ceiling keeps white from burning out.
- Falloff with distance: `(1 + (r / far)^2)^-1.5`.
- The room itself: light walls 1.0, dark walls 0.80, New Year 0.48 (the lights are off, it is
  midnight). Drawn as a veil of rgb(6, 7, 16) at `1 - room` over wood, books and objects. The
  wall gets a veil only at New Year: 0.35 on dark walls, 0.62 on light ones. In daylight a
  candle does little: on light walls, outside New Year, every lamp counts 0.30.
- Paper labels, buttons and cards lie above all light and never change: the readability
  tests stay as they are.

## 2. Who gets light from a candle or a lamp

Flame colour (1.0, 0.63, 0.32), far 46, reach 260. Lamp (1.0, 0.76, 0.50), far 52, reach 280.
Both k = 1.35. Boards are solid: light never leaves its compartment.

- **The wall**, only where the light can see it. `sees()` in proto.js walks outwards from the
  light and keeps the steepest edge so far, which gives the wedge above the neighbouring books.
  Three wedges from light positions 2.4 dp apart, added, make the soft edge a real flame has.
  The lamp's shade also cuts its light into a cone up and a cone down.
- **The round backs of the books.** The light stands 26 dp in front of the spines, so the near
  side of every back catches most (the per-spine gradient in proto.js).
- **The board** it stands on, its front edge, and the inner sides of the case if nothing taller
  than 60 dp stands between.
- **Ornaments**: their own `left` or `right` picture, tinted with the light, added on top,
  unless a book stands between. A lit candle or lamp adds its own `self` picture.

The flame is the picture loop `flame` (4 by 4 frames of 24 by 44 dp, additive, drawn 12 by 22 dp
with its foot on the wick, about 12 frames a second, cross-faded) with a small halo. The strength
of everything it lights follows the flame: `1 + 0.06 sin(...) + 0.04 sin(...)` with uneven
periods between 0.4 and 2.3 s, now and then a dip to 0.82 over 0.25 s. The lamp is steady.

## 3. Fairy lights

Each bulb lights the board it hangs on and the wall and book tops just below: pools of far 17,
reach 62, in its colour. Bulbs twinkle in two groups per board, so a board has two light
pictures whose strength changes. Same twinkle limits as before.

## 4. Fireworks

Real shells, computed, not drawn. Stars leave the centre evenly over a ball and are slowed by
the air (`drag`) while they fall; their place at any moment is a formula, so nothing has to be
remembered from frame to frame:

    e = (1 - exp(-drag x t)) / drag;  x = x0 + vx x e;  y = y0 + vy x e + 1.9 x fall x (t - e) / drag

Three kinds, values in `light-cases.json`: `willow` (gold, long hanging trails; the wallpaper is
willow too), `peony` (red) and `crown` (silver to blue). Each star is a trail of `seg` pieces;
all pieces of the same age are ONE batched line call (Android: drawPoints/drawLines with a float
array, web: one canvas path), a wide faint one for the glow and a thin bright one, added. Stars
gutter out near their end. A flash in the first 0.22 s, and smoke lit from inside.

- At most 3 burst at once, and never two starts within 1.2 s: that stays well under three
  flashes a second. The light rises over 0.09 s and follows `glow()`.
- **They light the shelf.** They burst between the wall and the books, so they light the wall
  around them, the tops of the boards (with the shadows of the books falling towards you and away
  from the burst), the inner sides, the edges and top rims of the books on the side of the
  burst, and through the room a little of every front. Ornaments get their `back` picture and
  0.28 of `left` or `right`. Use 1.4 times the strengths in proto.js for books and boards.
- Less movement, or the lively shelf off: three bursts standing still, each at its best moment
  (willow t = 1.5, peony 0.55, crown 0.7) with their light, no flash. The website's front page
  shows the same still version.
- Confetti stays. Snow stays.

## 5. The books

`spine-cloth`, `spine-leather`, `spine-paper` are reliefs lit from the upper left; multiply them
with the colour of the book (tiles of 64, 40 and 64 dp). Then, from proto.js: the round back
(`rounded`, eight stops), the gloss of the material, raised bands on leather with a gold line
above and below, gold rules on cloth, two creases on a read paperback, cap and foot shading, and
the title pressed in: gold foil (the five-stop gradient) on cloth and leather, ink on the rest.
Gold foil only where the title still reaches the contrast the tests ask for; otherwise the old ink.

## 6. The ornaments

`ornaments.json`: `box` is the size on the shelf, `at` and `size` say where the picture sits in
it. Draw `room`, then the light passes added. The old drawings go. What lives:

- clock: hour and minute hand turned to the time (dark steel, a soft shadow 0.6 dp to the lower
  right) around `marks.dial`, radius `marks.radius`;
- mug: two or three thin wisps of steam from `steam`, rising 30 dp in about 4 s, alpha at most
  0.14, brighter when a lamp stands near;
- cat: breathes, 1.2 % taller and back every 3.4 s, from its feet;
- candle: the flame;
- old computer: its screen is a light. It adds its own `self` picture and lights what stands
  around it in green: (0.42, 1.0, 0.52), k 0.55, far 34, reach 170, from `marks.screen`, steady.
  The cursor (`marks.cursor`: x, y, width, height, in rgb(120, 255, 150)) blinks, 0.53 s on and
  0.53 s off; without movement it stays on;
- hourglass: while a reading session is running, a thread of sand 0.5 dp wide falls from the
  neck to the heap (`marks.sand`: x, from y, to y), rgb(205, 148, 84), its brightness trembling
  a little. Otherwise the sand rests.

Everything else stands still.

The order in the picker, twenty in all: PLANT, CACTUS, CANDLE, MUG, VASE, LAMP, GLOBE, CLOCK,
TROPHY, FRAME, PUMPKIN, BOOKEND, CAT, BOOKSTACK, then the six new ones: HOURGLASS, GLASSES,
CARDBOX, COMPUTER, CRANE, CRYSTAL. The picker shows the `room` pictures.

## 7. Speed

- Light pictures are recorded once and kept (app: a GraphicsLayer each, web: an element each)
  until something on the shelf changes. A flicker changes one opacity and draws nothing new.
- Fireworks: one canvas for all bursts (web: window size, at most 1.5 pixels per dp), at most
  36 line calls a frame. Per burst and visible compartment the light picture is drawn once, at
  the start of the burst; afterwards only its strength changes.
- Nothing runs for a compartment that is not on the screen, or while the app is in the
  background. Only the pictures of ornaments on the shelf are decoded, at the size they are drawn.
- Scrolling recomposes nothing and re-records no light.
- If frames take longer than 20 ms on average over one second, step down: first two bursts and
  half the stars, then the still version.
- Web budget, measured in the e2e with the CPU slowed 4 times: scrolling a full library with a
  candle and a lamp on screen, 95 % of frames under 16.7 ms of work; New Year under 20 ms.
- App: a test counts what is redrawn per frame while the candle burns: no recomposition, no new
  light picture. Android before 10 has no color-dodge: there use Screen at 0.6.
