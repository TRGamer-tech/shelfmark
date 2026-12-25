// The ornaments: rendered once per direction of light by tools/render/ornaments.py, and packed into
// public/shelf/orn with their measures (ornaments.json, which the tests hold this table against).
// In CSS pixels, from the upper left corner of the box an ornament stands in.

import type { OrnamentKind } from "./model.ts";

export interface OrnamentSpec {
  /** The size on the shelf, and where in it the picture sits and how large it is. */
  box: readonly [number, number];
  at: readonly [number, number];
  size: readonly [number, number];
  /** It shines, and has a picture of what it lights of itself. */
  self?: boolean;
  /** Where its light is: the flame of the candle, the bulb of the lamp, the middle of the screen. */
  light?: readonly [number, number];
  /** Where the steam of the tea rises. */
  steam?: readonly [number, number];
  /** The middle of the dial of the clock, and its radius. */
  dial?: readonly [number, number, number];
  /** The cursor of the old computer: x, y, width, height. */
  cursor?: readonly [number, number, number, number];
  /** Where the sand of the hourglass falls: x, from y, to y. */
  sand?: readonly [number, number, number];
}

export const ORNAMENTS: Record<OrnamentKind, OrnamentSpec> = {
  PLANT: { box: [46, 78], at: [8.5, 4.25], size: [29.0, 76.0] },
  CACTUS: { box: [36, 68], at: [3.25, 1.0], size: [29.5, 68.75] },
  CANDLE: { box: [22, 58], at: [-0.5, 13.75], size: [22.75, 45.5], self: true, light: [11.5, 15.1] },
  MUG: { box: [42, 40], at: [0.25, 0.0], size: [41.75, 42.0], steam: [15.8, 6.1] },
  VASE: { box: [36, 84], at: [2.5, 1.0], size: [31.0, 84.25] },
  LAMP: { box: [48, 92], at: [-0.5, 1.0], size: [49.0, 93.0], self: true, light: [24.0, 33.1] },
  GLOBE: { box: [46, 70], at: [3.0, 2.25], size: [42.25, 69.75] },
  CLOCK: { box: [44, 50], at: [0.0, 1.5], size: [44.0, 50.0], dial: [22.0, 22.4, 13.6] },
  TROPHY: { box: [42, 72], at: [0.0, -1.5], size: [42.0, 75.75] },
  FRAME: { box: [50, 62], at: [0.0, 0.5], size: [50.0, 62.0] },
  PUMPKIN: { box: [52, 42], at: [0.25, -0.5], size: [52.0, 44.25] },
  BOOKEND: { box: [28, 74], at: [-0.25, -0.5], size: [28.5, 76.0] },
  CAT: { box: [74, 40], at: [2.5, 4.75], size: [76.0, 38.5] },
  BOOKSTACK: { box: [64, 44], at: [0.75, 0.5], size: [62.75, 46.75] },
  HOURGLASS: { box: [26, 50], at: [0.0, -1.5], size: [26.0, 53.5], sand: [13.0, 25.2, 35.02] },
  GLASSES: { box: [48, 22], at: [0.0, -0.25], size: [48.0, 22.25] },
  CARDBOX: { box: [54, 38], at: [-0.5, 1.75], size: [55.0, 38.75] },
  COMPUTER: { box: [58, 54], at: [0.75, 1.25], size: [56.5, 57.5], self: true, light: [29.0, 25.21], cursor: [16.18, 33.47, 1.7, 2.9] },
  CRANE: { box: [44, 38], at: [2.0, 5.25], size: [40.75, 33.0] },
  CRYSTAL: { box: [42, 34], at: [0.5, 2.0], size: [43.5, 34.0] },
};

/** The measures of an ornament, or null for one that a newer app knows and this website does not. */
export function ornamentSpec(kind: string): OrnamentSpec | null {
  return Object.prototype.hasOwnProperty.call(ORNAMENTS, kind) ? ORNAMENTS[kind as OrnamentKind] : null;
}

export type OrnamentPass = "room" | "left" | "right" | "back" | "self";

/** The address of the picture of an ornament in one light. */
export const ornamentPicture = (kind: string, pass: OrnamentPass): string => `/shelf/orn/${kind.toLowerCase()}-${pass}.webp`;
