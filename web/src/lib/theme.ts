// Colour themes (ui/theme/Theme.kt). A theme is four colours, everything else is mixed
// from them.

import type { CustomTheme } from "./model.ts";
import { CUSTOM_THEME_PREFIX } from "./model.ts";
import { FIREWORK_COLOURS, FIREWORK_NAMES, FIREWORK_PEAK, FIREWORK_STILL } from "./festive.ts";

export type Rgb = [number, number, number];

export interface ThemePreset {
  key: string;
  name: string;
  background: Rgb;
  card: Rgb;
  accent: Rgb;
  text: Rgb;
}

/** The 18 themes of the app, same keys and colours. */
export const THEME_PRESETS: ThemePreset[] = [
  { key: "ember", name: "Ember", background: [31, 26, 23], card: [44, 38, 34], accent: [229, 135, 63], text: [240, 234, 228] },
  { key: "forest", name: "Forest", background: [14, 24, 19], card: [24, 38, 30], accent: [143, 191, 138], text: [227, 236, 228] },
  { key: "midnight", name: "Midnight", background: [13, 18, 32], card: [24, 32, 58], accent: [217, 180, 74], text: [232, 230, 223] },
  { key: "plum", name: "Plum Night", background: [33, 22, 48], card: [47, 34, 68], accent: [190, 154, 240], text: [242, 236, 250] },
  { key: "deepsea", name: "Deep Sea", background: [16, 27, 50], card: [27, 42, 72], accent: [112, 172, 240], text: [230, 236, 246] },
  { key: "ocean", name: "Ocean", background: [12, 26, 31], card: [21, 40, 47], accent: [79, 179, 191], text: [226, 238, 240] },
  { key: "mocha", name: "Mocha", background: [33, 25, 21], card: [47, 37, 32], accent: [210, 166, 121], text: [240, 230, 220] },
  { key: "cocoa", name: "Cocoa", background: [42, 29, 23], card: [58, 41, 33], accent: [238, 162, 98], text: [246, 234, 222] },
  { key: "graphite", name: "Graphite", background: [18, 18, 18], card: [30, 30, 30], accent: [158, 197, 255], text: [242, 242, 242] },
  { key: "paper", name: "Paper", background: [245, 241, 234], card: [255, 255, 255], accent: [200, 105, 44], text: [43, 39, 35] },
  { key: "peach", name: "Peach", background: [251, 236, 226], card: [255, 250, 246], accent: [226, 120, 64], text: [52, 36, 28] },
  { key: "lavender", name: "Lavender", background: [244, 238, 248], card: [252, 250, 254], accent: [176, 92, 206], text: [45, 35, 56] },
  { key: "rose", name: "Rose", background: [251, 240, 242], card: [255, 255, 255], accent: [207, 86, 121], text: [53, 36, 42] },
  { key: "slate", name: "Slate", background: [236, 239, 244], card: [255, 255, 255], accent: [63, 111, 181], text: [31, 39, 51] },
  { key: "sage", name: "Sage", background: [236, 242, 234], card: [252, 255, 251], accent: [86, 140, 90], text: [32, 44, 34] },
  { key: "sky", name: "Sky", background: [234, 243, 250], card: [255, 255, 255], accent: [52, 140, 210], text: [28, 40, 54] },
  { key: "sand", name: "Sand", background: [244, 236, 222], card: [253, 250, 244], accent: [176, 120, 60], text: [52, 42, 30] },
  { key: "mint", name: "Mint", background: [232, 246, 242], card: [252, 255, 254], accent: [38, 160, 140], text: [26, 46, 42] },
];

// ---- colour arithmetic ----

/** An ARGB integer as Android keeps it (signed) to its red, green and blue. */
export function rgbOfArgb(argb: number): Rgb {
  const value = argb >>> 0;
  return [(value >> 16) & 0xff, (value >> 8) & 0xff, value & 0xff];
}

/** Red, green and blue to an opaque ARGB integer, signed as on Android. */
export function argbOfRgb(rgb: Rgb): number {
  return (0xff000000 | (rgb[0] << 16) | (rgb[1] << 8) | rgb[2]) | 0;
}

/** "#1F1A17" for a colour, the way people write them. */
export function hexOf(argb: number): string {
  return "#" + ((argb >>> 0) & 0xffffff).toString(16).toUpperCase().padStart(6, "0");
}

/** Reads "#1F1A17" or "1f1a17". Null for anything else. */
export function parseHex(text: string): number | null {
  let digits = text.trim();
  if (digits.startsWith("#")) digits = digits.slice(1);
  if (!/^[0-9a-fA-F]{6}$/.test(digits)) return null;
  return (0xff000000 | parseInt(digits, 16)) | 0;
}

export function cssOf(rgb: Rgb): string {
  return "#" + rgb.map((c) => Math.round(Math.min(255, Math.max(0, c))).toString(16).padStart(2, "0")).join("");
}

export function rgbOfCss(hex: string): Rgb {
  return rgbOfArgb(parseHex(hex) ?? 0);
}

export function mix(a: Rgb, b: Rgb, amount: number): Rgb {
  return [a[0] + (b[0] - a[0]) * amount, a[1] + (b[1] - a[1]) * amount, a[2] + (b[2] - a[2]) * amount];
}

const BLACK: Rgb = [0, 0, 0];
const WHITE: Rgb = [255, 255, 255];

/** Relative luminance as the contrast rules of the web define it. */
export function luminance(rgb: Rgb): number {
  const channel = (c: number) => {
    const s = Math.min(255, Math.max(0, c)) / 255;
    return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
  };
  return 0.2126 * channel(rgb[0]) + 0.7152 * channel(rgb[1]) + 0.0722 * channel(rgb[2]);
}

export function contrast(a: Rgb, b: Rgb): number {
  const la = luminance(a);
  const lb = luminance(b);
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
}

/**
 * Nudges [color] away from [against] until text in it can be read on it. The themes of
 * the app were made for large coloured headings, on a website the accent also carries
 * small print.
 */
export function readable(color: Rgb, against: Rgb, wanted = 4.5): Rgb {
  // A little more than asked for, so that rounding to whole colour values cannot undo it.
  const target = wanted + 0.1;
  if (contrast(color, against) >= target) return color;
  const towards = luminance(against) < 0.4 ? WHITE : BLACK;
  for (let step = 1; step <= 40; step++) {
    const candidate = mix(color, towards, step / 40);
    if (contrast(candidate, against) >= target) return candidate;
  }
  return towards;
}

function textOn(color: Rgb): Rgb {
  // Whichever of the two inks stands out more.
  const dark: Rgb = [27, 23, 20];
  return contrast(dark, color) >= contrast(WHITE, color) ? dark : WHITE;
}

/** A theme is dark when its background is, the same measure the app uses. */
export function isDark(preset: ThemePreset): boolean {
  return luminance(preset.background) < 0.5;
}

export function presetOfCustom(theme: CustomTheme): ThemePreset {
  return {
    key: CUSTOM_THEME_PREFIX + theme.id,
    name: theme.name,
    background: rgbOfArgb(theme.background),
    card: rgbOfArgb(theme.card),
    accent: rgbOfArgb(theme.accent),
    text: rgbOfArgb(theme.text),
  };
}

/** The theme for a key. "system", or a theme that no longer exists, follows the browser: Ember in the dark, Paper in the light. */
export function presetFor(key: string, systemDark: boolean, custom: CustomTheme[] = []): ThemePreset {
  const preset = THEME_PRESETS.find((p) => p.key === key);
  if (preset) return preset;
  const own = custom.find((t) => CUSTOM_THEME_PREFIX + t.id === key);
  if (own) return presetOfCustom(own);
  return THEME_PRESETS.find((p) => p.key === (systemDark ? "ember" : "paper")) as ThemePreset;
}

// ---- the painted wall behind the shelves ----

/**
 * The ten colourways of the painted wall ("The wall" in supabase/README.md), five light and
 * five dark. Each is a picture in public/shelf/wall-<key>.webp, painted from one seed by
 * tools/wallpaper/make_wall.py.
 */
export const WALL_KEYS = ["sage", "rose", "sky", "sand", "lavender", "forest", "midnight", "plum", "cocoa", "charcoal"] as const;
export type WallKey = (typeof WALL_KEYS)[number];
export const LIGHT_WALLS: readonly WallKey[] = ["sage", "rose", "sky", "sand", "lavender"];

export function isWallKey(key: unknown): key is WallKey {
  return typeof key === "string" && (WALL_KEYS as readonly string[]).includes(key);
}

export function isDarkWall(key: WallKey): boolean {
  return !LIGHT_WALLS.includes(key);
}

/** The wall each theme comes with, as the table of the contract has it. */
export const THEME_WALLS: Record<string, WallKey> = {
  paper: "sage",
  peach: "sand",
  lavender: "lavender",
  rose: "rose",
  slate: "sky",
  sage: "sage",
  sky: "sky",
  sand: "sand",
  mint: "sage",
  ember: "cocoa",
  forest: "forest",
  midnight: "midnight",
  plum: "plum",
  deepsea: "midnight",
  ocean: "forest",
  mocha: "cocoa",
  cocoa: "cocoa",
  graphite: "charcoal",
};

/** The wall of a theme of one's own that names none: sage when its background is lighter than its text, forest otherwise. */
export function coloursWall(background: Rgb, text: Rgb): WallKey {
  return luminance(background) > luminance(text) ? "sage" : "forest";
}

/** The wall a theme comes with: the table for the 18 themes, the colours for one of one's own. */
export function themeWall(preset: ThemePreset): WallKey {
  return THEME_WALLS[preset.key] ?? coloursWall(preset.background, preset.text);
}

/** The wall of a theme of one's own: its own, or the one its colours call for. */
export function customWall(theme: CustomTheme): WallKey {
  return isWallKey(theme.wallpaper) ? theme.wallpaper : coloursWall(rgbOfArgb(theme.background), rgbOfArgb(theme.text));
}

/**
 * Which wall hangs, the first that applies ("The wall" in the contract): the reader's own
 * choice, then the wallpaper of a theme of their own, then the wall of the theme. "system"
 * follows the theme it stands for at that moment, and a word from a newer version counts
 * as no choice.
 */
export function wallFor(prefs: { theme: string; customThemes: CustomTheme[]; wallpaper: string }, systemDark: boolean): WallKey {
  if (isWallKey(prefs.wallpaper)) return prefs.wallpaper;
  const own = prefs.theme.startsWith(CUSTOM_THEME_PREFIX) ? prefs.customThemes.find((t) => CUSTOM_THEME_PREFIX + t.id === prefs.theme) : undefined;
  if (own) return customWall(own);
  return themeWall(presetFor(prefs.theme, systemDark, prefs.customThemes));
}

/**
 * The darkest and the lightest pixel of each wall picture. Words that stand on the wall are
 * made readable on both; the run in a real browser measures the pictures again (e2e/run.mjs).
 */
export const WALL_EXTREMES: Record<WallKey, [Rgb, Rgb]> = {
  sage: [
    [108, 96, 70],
    [255, 255, 230],
  ],
  rose: [
    [106, 76, 75],
    [255, 255, 250],
  ],
  sky: [
    [75, 87, 99],
    [255, 255, 255],
  ],
  sand: [
    [100, 81, 46],
    [255, 255, 241],
  ],
  lavender: [
    [86, 77, 94],
    [255, 255, 255],
  ],
  forest: [
    [1, 5, 0],
    [245, 230, 165],
  ],
  midnight: [
    [0, 0, 13],
    [237, 227, 178],
  ],
  plum: [
    [1, 0, 7],
    [252, 227, 174],
  ],
  cocoa: [
    [8, 0, 0],
    [246, 231, 168],
  ],
  charcoal: [
    [0, 0, 0],
    [238, 227, 169],
  ],
};

/**
 * The veil of the page's colour over the wall, so that its pattern stays quiet: on a light
 * wall in a light theme, on a dark wall in a dark theme, and where the two differ, a thin one
 * that keeps the wall the colour it was chosen for.
 */
export const WALL_VEIL = { light: 0.45, dark: 0.35, across: 0.15 };
/** The warm lamp that lights the wall from the top centre (#FFD9A0), at its brightest, on a light and on a dark wall. */
export const WALL_LAMP: Rgb = [255, 217, 160];
export const WALL_GLOW = { light: 0.1, dark: 0.08 };

/** How much of the page's colour veils [wall] in a theme that is [dark] or light. */
export function wallVeil(dark: boolean, wall: WallKey): number {
  if (dark !== isDarkWall(wall)) return WALL_VEIL.across;
  return dark ? WALL_VEIL.dark : WALL_VEIL.light;
}

export function wallGlow(wall: WallKey): number {
  return WALL_GLOW[isDarkWall(wall) ? "dark" : "light"];
}

/**
 * The wall inside a compartment of the bookcase, seen through its open back (globals.css,
 * "the bookcase"): dimmed all over, and shaded from the top, the sides and the bottom over
 * the first 24 pixels.
 */
export const COMPARTMENT_SHADE = { dim: 0.12, top: 0.38, side: 0.3, bottom: 0.2, reach: 24 };

/** How much darker the wall gets: nowhere (beside the bookcase), in the top corner of a compartment where its name is, and in the bottom corner where its books are. */
export const WALL_SHADES = {
  open: 0,
  top: 1 - (1 - COMPARTMENT_SHADE.dim) * (1 - COMPARTMENT_SHADE.top) * (1 - COMPARTMENT_SHADE.side),
  dim: COMPARTMENT_SHADE.dim,
  bottom: 1 - (1 - COMPARTMENT_SHADE.dim) * (1 - COMPARTMENT_SHADE.bottom) * (1 - COMPARTMENT_SHADE.side),
};

/** The strip of the page's colour under the dashed outline of a book that is away, this opaque over the wall (globals.css, .spine.away). */
export const AWAY_STRIP = 0.72;

/** A paper label under words that stand on the wall: the page's colour, at least this opaque. */
export const PLATE_ALPHA = 0.88;

/**
 * What the wall can look like at its worst under something laid on it: its darkest and its
 * lightest point, under the veil, with and without the lamp on it, out in the open and as
 * dark as a compartment makes it at [shade] (WALL_SHADES).
 */
export function wallGrounds(background: Rgb, dark: boolean, wall: WallKey, shade: number): Rgb[] {
  return WALL_EXTREMES[wall].flatMap((point) => {
    const veiled = mix(point, background, wallVeil(dark, wall));
    return [veiled, mix(veiled, WALL_LAMP, wallGlow(wall))].flatMap((lit) => [lit, mix(lit, BLACK, shade)]);
  });
}

/** What a paper label of [alpha] can look like at its worst: on the open wall, and in the top corner of a compartment. */
export function plateGrounds(background: Rgb, dark: boolean, wall: WallKey, alpha = PLATE_ALPHA): Rgb[] {
  return wallGrounds(background, dark, wall, WALL_SHADES.top).map((ground) => mix(ground, background, alpha));
}

/**
 * How opaque the paper labels are in a theme on [wall]: PLATE_ALPHA, or more where the text
 * would not stay easy to read (4.5 to 1) on every point of the wall.
 */
export function plateAlpha(p: ThemePreset, wall: WallKey): number {
  const dark = isDark(p);
  for (let alpha = PLATE_ALPHA; alpha < 1; alpha = Math.round((alpha + 0.02) * 100) / 100) {
    if (plateGrounds(p.background, dark, wall, alpha).every((ground) => contrast(p.text, ground) >= 4.6)) return alpha;
  }
  return 1;
}

/** The grey wood grain map (public/shelf/wood-grain.webp, tools/wallpaper/make_wood.py) averages about this much of white. */
export const GRAIN_MEAN = 0.85;

/** The colour the grain map is multiplied with: the wood's own, lifted so that the grain keeps the brightness the wood had. */
export function grainBase(wood: Rgb): Rgb {
  return wood.map((c) => Math.min(255, c / GRAIN_MEAN)) as Rgb;
}

/**
 * Every colour the pages use, as CSS custom properties, for a theme and the wall that hangs
 * behind its shelves (wallFor; without one, the wall the theme comes with).
 */
export function paletteOf(p: ThemePreset, wall: WallKey = themeWall(p)): Record<string, string> {
  const dark = isDark(p);
  const wallDark = isDarkWall(wall);
  // In light themes the accent is darkened a little where it carries text, for contrast.
  const accent = dark ? p.accent : mix(p.accent, BLACK, 0.12);
  // A filled button carries a label. Where neither ink can be read on the accent, the
  // accent gives way a little.
  const strongAccent = readable(accent, textOn(accent));
  const danger: Rgb = dark ? [232, 96, 88] : [206, 60, 54];
  const surfaceVariant = mix(p.card, p.text, 0.08);
  const tile = mix(p.card, p.text, 0.09);
  const muted = mix(p.text, p.card, 0.38);
  const mutedInk = readable(readable(readable(muted, p.card), p.background), tile);
  const wood: Record<string, Rgb> = dark
    ? { light: [185, 136, 98], mid: [154, 106, 72], dark: [107, 70, 48] }
    : { light: [217, 180, 138], mid: [191, 146, 100], dark: [148, 104, 63] };
  const star: Rgb = dark ? [232, 186, 74] : [190, 140, 20];
  const spice: Rgb = dark ? [255, 107, 94] : [206, 60, 54];
  const good: Rgb = dark ? [139, 200, 120] : [58, 150, 74];
  const shelfBack = dark ? mix(p.background, BLACK, 0.25) : mix(p.background, p.text, 0.07);
  const surfaceLow = mix(p.background, p.card, 0.6);
  const plate = plateAlpha(p, wall);
  // The dashed outline of a book that is away (lib/away.ts). It is drawn on the page, on a
  // card, on a row under the pointer, and in a compartment of the bookcase on a strip of the
  // page's colour over the wall (AWAY_STRIP), down to its darkest corner. It has to be seen on
  // all of them, as a line and not as print: softer than the text, and three to one at the least.
  const inCompartment = [WALL_SHADES.dim, WALL_SHADES.bottom].flatMap((shade) => wallGrounds(p.background, dark, wall, shade)).map((ground) => mix(ground, p.background, AWAY_STRIP));
  const away = [p.background, p.card, surfaceLow, shelfBack, mix(shelfBack, BLACK, 0.16), ...inCompartment].reduce((line, ground) => readable(line, ground, 3), mix(p.text, p.background, 0.3));
  const primaryContainer = mix(p.card, p.accent, dark ? 0.3 : 0.22);
  const secondaryContainer = mix(p.card, p.accent, dark ? 0.18 : 0.14);
  const colors: Record<string, Rgb> = {
    "--bg": p.background,
    "--card": p.card,
    "--text": p.text,
    "--accent": p.accent,
    "--primary": strongAccent,
    "--on-primary": textOn(strongAccent),
    // Accent coloured words on the page, on a card and on a tile: all have to be readable.
    "--accent-text": readable(readable(readable(strongAccent, p.background), p.card), tile),
    "--primary-container": primaryContainer,
    "--on-primary-container": readable(p.text, primaryContainer),
    "--secondary": mix(strongAccent, p.text, 0.3),
    "--secondary-container": secondaryContainer,
    "--danger": danger,
    "--on-danger": textOn(danger),
    "--danger-text": readable(readable(danger, p.background), p.card),
    "--danger-container": mix(p.card, danger, 0.22),
    "--surface-variant": surfaceVariant,
    "--muted": mutedInk,
    // The edge of a field has to be seen on a card as well as on the page.
    "--outline": readable(readable(mix(p.card, p.text, 0.38), p.card, 3), p.background, 3),
    "--outline-variant": mix(p.card, p.text, 0.14),
    "--surface-low": surfaceLow,
    "--surface-high": mix(p.card, p.text, 0.05),
    "--tile": tile,
    "--surface-dim": mix(p.background, BLACK, 0.08),
    "--wood-light": wood.light,
    "--wood": wood.mid,
    "--wood-dark": wood.dark,
    "--shelf-back": shelfBack,
    "--away": away,
    "--star": star,
    // Stars are pictures, not print: they have to be seen, which asks for less than reading does.
    "--star-text": readable(readable(star, p.card, 3), p.background, 3),
    "--spice": spice,
    "--good": good,
    "--good-text": readable(readable(good, p.card), p.background),
    // Quieter words on a paper label on the wall: as the muted ink, nudged where a label over
    // the darkest leaves would leave it a shade short of easy reading.
    "--plate-muted": plateGrounds(p.background, dark, wall, plate).reduce((ink, ground) => readable(ink, ground), mutedInk),
    // The wood of the bookcase, lifted for the grain it is multiplied with (globals.css, "the bookcase").
    "--grain-wood": grainBase(wood.mid),
    "--grain-wood-light": grainBase(wood.light),
  };
  const out: Record<string, string> = {};
  for (const [name, value] of Object.entries(colors)) out[name] = cssOf(value);
  out["--lamp"] = `${star[0]}, ${star[1]}, ${star[2]}`;
  // The snow of the festive season (lib/festive.ts), as in the app: on the wall white on a dark
  // wall, and on a light one, where white is lost, a cool grey that still reads as snow. The
  // wall decides, not the theme, so that it always shows (supabase/README.md, "The wall"). In
  // the list the snow falls on the page, and the page decides.
  const flakes = (onDark: boolean) => (onDark ? ["244, 247, 251", "0.65"] : ["143, 163, 184", "0.5"]);
  [out["--snow"], out["--snow-alpha"]] = flakes(wallDark);
  [out["--snow-page"], out["--snow-page-alpha"]] = flakes(dark);
  // The fireworks and the confetti of New Year's Eve and New Year's Day (lib/festive.ts), as in
  // the app: gold, rose, teal and silver on a dark wall, deeper ones and slate on a light wall,
  // a little stronger on the dark one. White confetti is a touch see-through on a dark wall and
  // has a fine edge on a light one, where it would be lost.
  const tone = wallDark ? "dark" : "light";
  const fireworks = FIREWORK_COLOURS[tone];
  FIREWORK_NAMES.forEach((name, i) => (out[`--firework-${name}`] = fireworks[i].toLowerCase()));
  out["--firework-peak"] = String(FIREWORK_PEAK[tone]);
  out["--firework-still"] = String(FIREWORK_STILL[tone]);
  out["--confetti-white"] = wallDark ? "rgba(255, 255, 255, 0.9)" : "#ffffff";
  out["--confetti-edge"] = wallDark ? "transparent" : "#00000022";
  // The painted wall behind the bookcase: the one that hangs, so that a browser only ever
  // fetches the one picture it shows. A veil of the page's colour keeps it quiet, and a warm
  // lamp shines on it from above, a little less on a dark wall. The paper labels on it are the
  // page's colour, as opaque as the wall needs. The pages of a book standing face out are
  // cream, a darker cream in the dark.
  out["--wall"] = `url("/shelf/wall-${wall}.webp")`;
  out["--wall-veil"] = `${Math.round(wallVeil(dark, wall) * 100)}%`;
  out["--wall-glow"] = String(wallGlow(wall));
  out["--plate-alpha"] = `${Math.round(plate * 100)}%`;
  out["--pages"] = dark ? "#cfc4ac" : "#efe6d2";
  // The tops of the books, seen from above in the bookcase: the edge of their pages, a darker
  // cream on a dark wall, which decides here as it lights them.
  out["--book-top"] = wallDark ? "#cfc4ac" : "#efe6d2";
  out["color-scheme"] = dark ? "dark" : "light";
  return out;
}

// ---- hue, saturation, brightness: the sliders of the theme editor ----

export function hsvOfRgb(rgb: Rgb): [number, number, number] {
  const r = rgb[0] / 255;
  const g = rgb[1] / 255;
  const b = rgb[2] / 255;
  const max = Math.max(r, g, b);
  const min = Math.min(r, g, b);
  const delta = max - min;
  let hue = 0;
  if (delta > 0) {
    if (max === r) hue = 60 * (((g - b) / delta) % 6);
    else if (max === g) hue = 60 * ((b - r) / delta + 2);
    else hue = 60 * ((r - g) / delta + 4);
  }
  if (hue < 0) hue += 360;
  return [hue, max === 0 ? 0 : delta / max, max];
}

export function rgbOfHsv(hue: number, saturation: number, value: number): Rgb {
  const c = value * saturation;
  const x = c * (1 - Math.abs(((hue / 60) % 2) - 1));
  const m = value - c;
  const sector = Math.floor((((hue % 360) + 360) % 360) / 60);
  const [r, g, b] = [
    [c, x, 0],
    [x, c, 0],
    [0, c, x],
    [0, x, c],
    [x, 0, c],
    [c, 0, x],
  ][sector];
  return [Math.round((r + m) * 255), Math.round((g + m) * 255), Math.round((b + m) * 255)];
}
