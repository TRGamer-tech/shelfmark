// What hangs or stands behind the shelves ("The wall" in supabase/README.md). Everything that is
// different from one wall to the next is said here, once: its picture and its relief, how large
// they are laid, whether it counts as a light or a dark wall, and whether there is a wall at all.
// The list is the one of public/shelf/walls.json, painted by tools/wallpaper; the tests compare them.

export type Tone = "light" | "dark";
type Colour = [number, number, number];

/** The ten colours of a wallpaper, five light and five dark. */
export const WALL_KEYS = ["sage", "rose", "sky", "sand", "lavender", "forest", "midnight", "plum", "cocoa", "charcoal"] as const;
export type WallKey = (typeof WALL_KEYS)[number];
export const LIGHT_WALLS: readonly WallKey[] = ["sage", "rose", "sky", "sand", "lavender"];

export function isWallKey(key: unknown): key is WallKey {
  return typeof key === "string" && (WALL_KEYS as readonly string[]).includes(key);
}

/** The kinds of wall: four wallpapers that come in the ten colours, and seven walls with a look of their own. */
export const WALL_KINDS = ["willow", "marble", "stripes", "forest_floor", "panelling_oak", "panelling_walnut", "brick", "brick_white", "cubes", "pages", "night_sky"] as const;
export type WallKind = (typeof WALL_KINDS)[number];

export function isWallKind(key: unknown): key is WallKind {
  return typeof key === "string" && (WALL_KINDS as readonly string[]).includes(key);
}

/** The kinds that are wallpapers: they take their colour from the theme or from the reader. */
export const PAPERS: readonly WallKind[] = ["willow", "marble", "stripes", "forest_floor"];
const DARK_KINDS: readonly WallKind[] = ["panelling_walnut", "brick", "cubes", "night_sky"];

/** A wall as it hangs behind a shelf. */
export interface WallLook {
  kind: WallKind;
  /** The colour of a wallpaper; null for a wall that has only one look. */
  colour: WallKey | null;
  /** The name of its picture, and of what is known about it (WALL_EXTREMES). */
  id: string;
  /** Its picture and its relief, the addresses below public. The night sky has no relief. */
  picture: string;
  normal: string | null;
  swatch: string;
  /** How large one tile of it is, in pixels. */
  tile: number;
  /** Whether it counts as a dark wall: the light of the room, the lamps, snow, confetti and outlines go by it. */
  dark: boolean;
  /** No wall at all, but the sky: no light falls on it, no shadow and no veil. */
  open: boolean;
}

/** The wall of a kind, in a colour where it has colours. */
export function wallLook(kind: WallKind, colour: WallKey): WallLook {
  const paper = PAPERS.includes(kind);
  const id = kind === "willow" ? colour : paper ? `${kind}-${colour}` : kind;
  return {
    kind,
    colour: paper ? colour : null,
    id,
    picture: `/shelf/wall-${id}.webp`,
    normal: kind === "night_sky" ? null : `/shelf/wall-${kind === "willow" ? "" : `${kind}-`}normal.webp`,
    swatch: `/shelf/swatch-${paper ? `${kind}-${colour}` : kind}.webp`,
    tile: kind === "night_sky" ? 640 : 320,
    dark: paper ? !LIGHT_WALLS.includes(colour) : DARK_KINDS.includes(kind),
    open: kind === "night_sky",
  };
}

/** Every wall there is: the wallpapers in every colour, and the others. */
export function allWalls(): WallLook[] {
  return WALL_KINDS.flatMap((kind) => (PAPERS.includes(kind) ? WALL_KEYS.map((colour) => wallLook(kind, colour)) : [wallLook(kind, "sage")]));
}

/**
 * The darkest and the lightest pixel of each wall picture, by its id. Words and outlines on the
 * wall are made readable on both; the run in a real browser measures the pictures again (e2e/run.mjs).
 */
export const WALL_EXTREMES: Record<string, [Colour, Colour]> = {
  "brick": [[26, 0, 0], [255, 247, 223]],
  "brick_white": [[26, 18, 10], [255, 255, 240]],
  "charcoal": [[0, 0, 0], [244, 233, 173]],
  "cocoa": [[0, 0, 0], [239, 229, 164]],
  "cubes": [[15, 5, 0], [255, 220, 146]],
  "forest": [[0, 8, 0], [243, 228, 167]],
  "forest_floor-charcoal": [[3, 3, 3], [209, 193, 164]],
  "forest_floor-cocoa": [[19, 0, 10], [210, 192, 166]],
  "forest_floor-forest": [[13, 7, 11], [212, 181, 146]],
  "forest_floor-lavender": [[85, 46, 89], [255, 255, 255]],
  "forest_floor-midnight": [[6, 2, 15], [216, 199, 148]],
  "forest_floor-plum": [[11, 0, 16], [216, 181, 154]],
  "forest_floor-rose": [[97, 51, 55], [255, 255, 255]],
  "forest_floor-sage": [[98, 70, 45], [255, 255, 253]],
  "forest_floor-sand": [[94, 64, 40], [255, 255, 253]],
  "forest_floor-sky": [[63, 70, 86], [255, 255, 255]],
  "lavender": [[94, 71, 100], [255, 255, 255]],
  "marble-charcoal": [[4, 7, 6], [200, 182, 154]],
  "marble-cocoa": [[19, 7, 0], [224, 173, 104]],
  "marble-forest": [[18, 13, 0], [202, 176, 126]],
  "marble-lavender": [[93, 63, 94], [255, 255, 255]],
  "marble-midnight": [[19, 4, 13], [207, 186, 132]],
  "marble-plum": [[14, 0, 18], [215, 172, 143]],
  "marble-rose": [[113, 64, 69], [255, 255, 255]],
  "marble-sage": [[134, 75, 59], [255, 255, 239]],
  "marble-sand": [[123, 73, 60], [255, 255, 239]],
  "marble-sky": [[72, 84, 107], [255, 255, 255]],
  "midnight": [[0, 0, 17], [245, 227, 171]],
  "night_sky": [[0, 2, 16], [255, 255, 255]],
  "pages": [[9, 0, 0], [255, 255, 227]],
  "panelling_oak": [[0, 0, 0], [255, 202, 147]],
  "panelling_walnut": [[2, 0, 0], [144, 101, 74]],
  "plum": [[0, 0, 6], [237, 227, 180]],
  "rose": [[110, 80, 84], [255, 255, 250]],
  "sage": [[97, 99, 71], [255, 253, 237]],
  "sand": [[97, 80, 47], [255, 255, 239]],
  "sky": [[84, 93, 99], [255, 255, 255]],
  "stripes-charcoal": [[24, 26, 26], [75, 80, 78]],
  "stripes-cocoa": [[38, 21, 25], [97, 75, 53]],
  "stripes-forest": [[23, 33, 25], [64, 77, 66]],
  "stripes-lavender": [[101, 91, 124], [255, 255, 255]],
  "stripes-midnight": [[19, 25, 44], [61, 69, 89]],
  "stripes-plum": [[33, 21, 39], [79, 66, 88]],
  "stripes-rose": [[133, 95, 101], [255, 255, 255]],
  "stripes-sage": [[107, 121, 89], [255, 254, 232]],
  "stripes-sand": [[126, 106, 65], [255, 255, 231]],
  "stripes-sky": [[86, 113, 131], [255, 255, 255]],
};
