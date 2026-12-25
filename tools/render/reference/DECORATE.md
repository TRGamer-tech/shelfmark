# Walls, and the view to decorate the shelf

For the app and the website, the same on both. Texts are in the app's strings.xml (the website
converts them): `decorate_*`, `wall_*`, plus the existing `ornament_*`, `settings_*`.

## 1. Walls

`prefs.wall` picks the kind of wall, `prefs.wallpaper` the colour of a wallpaper (contract: "The
wall" in supabase/README.md). `web/public/shelf/walls.json` lists every wall:

- `paper`: true for the four wallpapers with ten colours; false for the seven with one look;
- `light`: whether it counts as a light or a dark wall (room level, lamps, snow, fireworks,
  outline of see-through books); for a wallpaper that is its colour's;
- `tile`: 320 or 640 dp;
- `picture`, `normal`, `swatch`: file names, `{colour}` stands for the colour's key. The app has the
  same files as `shelf_wall_...` with underscores. Normal maps have half the pixels of a picture;
- `open`: true for the night sky only. It takes no light, no inner shade, no shadow of books and
  no New Year veil: fireworks burn in it at full strength. It moves like any other wall.

Everything about light, scale (0.865) and place stays as for the willow wallpaper. Only the wall
that is chosen is loaded. Labels, chips and the outline of see-through books must stay readable
on every wall: extend the contrast tests to all walls (measure the darkest and lightest pixel of
each picture once and keep the numbers in the code), and raise a label's strength where needed.

## 2. Regal einrichten (decorate the shelf)

One place for everything that changes how the shelf looks, opened from the shelf itself, with the
shelf in view and changing live.

**Opening it.** The flower button on every shelf opens it at the first tab for that shelf. The
view menu (the sliders button at the top) gets the entry `decorate_title`, which opens it at the
wall. The settings get one row, `decorate_title` with `decorate_hint`, that goes to the shelf
and opens it. The wallpaper row, the festive switch, the lively shelf switch and "books being read
show their cover" move out of the settings into this view, so nothing exists twice. Themes and
the theme editor stay in the settings, because a theme colours the whole app; the mood tab has a
short row to switch between them.

**Its shape.** On a phone a sheet over the lower 46 % of the screen, with a handle and a close
button, without darkening what is above it: the shelf stays visible, scrolls and reacts, and the
shelf being decorated is scrolled into the free part. The sheet can be pulled up to 88 %. On a
wide screen (from 900 dp) a panel of 380 dp at the right edge, full height, also without darkening;
the bookcase makes room and moves to the left. Back, Escape, the close button and pulling the sheet
down close it. The add button hides while it is open.

**Three tabs.**

1. `decorate_tab_shelf`: chips with the names of all shelves (`decorate_which_shelf`), the
   current one selected; choosing another scrolls to it. Below them what stands on it, in
   order, each with its picture, name, move left, move right, remove (as in the old dialog); if
   empty, `decorate_nothing_here`. Below that `ornament_add` and all twenty things as pictures in a
   grid, four across on a phone; a tap puts one on the shelf at the end of its row, where you see it
   appear.
2. `decorate_tab_wall`: `wall_papers`, four large swatches (76 dp) in the current colour;
   `wall_others`, seven large swatches; each with its name. If a wallpaper is chosen, `wall_colour`
   with the ten colours and `settings_wallpaper_theme`, as the wallpaper row had it. If another wall is
   chosen, the colour row is not shown.
3. `decorate_tab_mood`: the themes as a row of small round swatches (background and accent) with
   the name of the chosen one; the lively shelf switch; books being read show their cover; the
   festive switch (only in its season, as before).

**How it behaves.** Every tap changes the shelf at once and is saved like every other preference;
there is no "save" button. A new wall fades in over 200 ms, its light follows. Tabs and swatches
are real tabs and radio groups with names, work with the keyboard (arrow keys) and a screen
reader, and are at least 44 dp to tap. The last tab is remembered while the app is open. With the
list view active the view says nothing special, it just works; the wall shows once the shelf is
back in the spine or covers view.

**Speed.** Swatches are the small `swatch` pictures, never the big ones. Opening the view must not
work out any light again; only a changed wall or thing does.

## 3. Tests

- Every wall: resolves, loads only its own files, readable labels, screenshot on the shelf with a
  candle and a lamp (at least brick, pages, cubes, night_sky, marble, panelling_oak).
- New Year on `night_sky`: a screenshot.
- The view: opens from a shelf, from the view menu and from the settings; adding, moving and
  removing a thing; choosing another shelf; choosing a wall and a colour changes the shelf at once
  and survives a restart (reload); the switches; keyboard and back; screenshots of all three tabs
  on a phone and, on the website, on a wide screen.
- An unknown `prefs.wall` shows willow and is written back unchanged.
- The old dialog and the moved settings are gone, their tests move along.

## 4. Settled by the app, the website follows

The app was finished first. Its pictures `same-wall-cubes`, `same-wall-pages` and
`same-decorate-wall` (set up like the other `same-*` pictures) show the result.

- Text of a chip that is not chosen has the quiet colour of the labels, not the outline's grey:
  on light walls the grey only reached 4.0 to 1. The number beside a shelf's name uses the same
  colour, a little stronger only in themes that would otherwise fall below 4.5 to 1.
- Lowest contrast over all walls and themes: words on labels 4.57, chips 5.97, numbers 4.56,
  outline of see-through books 3.05.
- Names below the swatches may break over two lines and are hyphenated by the language
  ("Nussbaumtäfe-lung"), never cut off.
- The colour row comes last in the wall tab, below the other walls, only for a wallpaper.
- Only the head of the sheet pulls it up or down. Scrolling the things inside never moves it.
- On a wide screen the bookcase gets narrower beside the panel. That works out its light once;
  on a phone opening the view works out none.
- Opened from the settings, the view shows the tab used last, the wall the first time.
- Going back to the wall chosen before works out no light either.
