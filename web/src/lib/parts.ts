// Written by tools/render/pack_library.py, not by hand.

/** A place on a piece, in pixels from its upper left corner: left, top, right, bottom. */
export type Place = [number, number, number, number];

/** How large a piece is, where one can write on it, single lines and numbers, and how bright a white piece is by day and by night. */
export interface Part {
  width: number;
  height: number;
  places: Record<string, Place>;
  lines: Record<string, number[]>;
  day?: number[];
  night?: number[];
}

export const PARTS: Record<string, Part> = {
  blind: { width: 58, height: 58, places: {}, lines: {} },
  case_foot: { width: 360, height: 172, places: { sum: [47.8, 20.1, 312.2, 45.1], title: [21.9, 71.9, 338.1, 91.9], foot: [21.9, 142.9, 338.1, 161] }, lines: { holes: [25.86, 98.97, 5.929, 2.05] } },
  case_glow: { width: 45.71, height: 60.5, places: {}, lines: {} },
  case_head: { width: 360, height: 89, places: { month: [77.7, 24.8, 282.3, 57.9], week: [19.9, 70.6, 340.1, 86.1] }, lines: {} },
  case_row_0: { width: 320, height: 76.7, places: { day0: [-0.1, 61.3, 45.6, 76.5], day1: [45.6, 61.3, 91.4, 76.5], day2: [91.4, 61.3, 137.1, 76.5], day3: [137.1, 61.3, 182.9, 76.5], day4: [182.9, 61.3, 228.6, 76.5], day5: [228.6, 61.3, 274.4, 76.5], day6: [274.4, 61.3, 320.1, 76.5] }, lines: { floor: [57.3] } },
  case_row_1: { width: 320, height: 76.7, places: { day0: [-0.1, 61.3, 45.6, 76.5], day1: [45.6, 61.3, 91.4, 76.5], day2: [91.4, 61.3, 137.1, 76.5], day3: [137.1, 61.3, 182.9, 76.5], day4: [182.9, 61.3, 228.6, 76.5], day5: [228.6, 61.3, 274.4, 76.5], day6: [274.4, 61.3, 320.1, 76.5] }, lines: { floor: [57.3] } },
  case_row_2: { width: 320, height: 76.7, places: { day0: [-0.1, 61.3, 45.6, 76.5], day1: [45.6, 61.3, 91.4, 76.5], day2: [91.4, 61.3, 137.1, 76.5], day3: [137.1, 61.3, 182.9, 76.5], day4: [182.9, 61.3, 228.6, 76.5], day5: [228.6, 61.3, 274.4, 76.5], day6: [274.4, 61.3, 320.1, 76.5] }, lines: { floor: [57.3] } },
  cat2_top_0: { width: 680, height: 172, places: { label: [274.8, 74.1, 405.2, 107] }, lines: {} },
  cat2_top_1: { width: 680, height: 172, places: { label: [274.8, 74.1, 405.2, 107], tab0: [200.6, 9.2, 285.3, 28.9], body: [198.1, 31.4, 481.9, 56] }, lines: {} },
  cat2_top_2: { width: 680, height: 172, places: { label: [274.8, 74.1, 405.2, 107], tab1: [297.8, 7, 382.2, 26.6], tab0: [200.6, 9.2, 285.3, 28.9], body: [198.1, 31.4, 481.9, 56] }, lines: {} },
  cat2_top_3: { width: 680, height: 172, places: { label: [274.8, 74.1, 405.2, 107], tab2: [394.2, 4.9, 478.1, 24.4], tab1: [297.8, 7, 382.2, 26.6], tab0: [200.6, 9.2, 285.3, 28.9], body: [198.1, 31.4, 481.9, 56] }, lines: {} },
  cat_row_0: { width: 320, height: 87, places: { label0: [23.8, 18.7, 135, 53.8], label1: [185, 18.6, 296.2, 53.7] }, lines: {} },
  cat_row_1: { width: 320, height: 87, places: { label0: [23.8, 18.5, 135.1, 53.6], label1: [185, 18.8, 296.2, 53.9] }, lines: {} },
  cat_row_2: { width: 320, height: 87, places: { label0: [23.8, 18.7, 135, 53.7], label1: [185, 18.6, 296.2, 53.6] }, lines: {} },
  cat_row_3: { width: 320, height: 87, places: { label0: [23.8, 18.5, 135.1, 53.6], label1: [185, 18.8, 296.2, 53.8] }, lines: {} },
  cat_row_4: { width: 320, height: 87, places: { label0: [23.8, 18.7, 135, 53.8], label1: [185, 18.6, 296.2, 53.7] }, lines: {} },
  cat_row_5: { width: 320, height: 87, places: { label0: [23.8, 18.7, 135, 53.8], label1: [185, 18.7, 296.2, 53.7] }, lines: {} },
  cat_strip: { width: 320, height: 39.5, places: { name: [15.8, 13.1, 123.9, 32.2], press: [202.1, 14, 304.4, 33] }, lines: {} },
  cat_top_0: { width: 360, height: 172, places: { label: [114.8, 74.1, 245.2, 107] }, lines: {} },
  cat_top_1: { width: 360, height: 172, places: { label: [114.8, 74.1, 245.2, 107], tab0: [40.6, 9.2, 125.3, 28.9], body: [38.1, 31.4, 321.9, 56] }, lines: {} },
  cat_top_2: { width: 360, height: 172, places: { label: [114.8, 74.1, 245.2, 107], tab1: [137.8, 7, 222.2, 26.6], tab0: [40.6, 9.2, 125.3, 28.9], body: [38.1, 31.4, 321.9, 56] }, lines: {} },
  cat_top_3: { width: 360, height: 172, places: { label: [114.8, 74.1, 245.2, 107], tab2: [234.2, 4.9, 318.1, 24.4], tab1: [137.8, 7, 222.2, 26.6], tab0: [40.6, 9.2, 125.3, 28.9], body: [38.1, 31.4, 321.9, 56] }, lines: {} },
  desk: { width: 720, height: 682.67, places: {}, lines: {} },
  holder: { width: 164, height: 58, places: { text: [14.5, 12, 149.5, 46] }, lines: {} },
  knob: { width: 50, height: 50, places: {}, lines: {} },
  leather: { width: 210, height: 66, places: { pad: [8, 10.5, 202, 55.5] }, lines: {}, day: [0.759, 0.741, 0.721], night: [0.652, 0.601, 0.522] },
  leather_gold: { width: 210, height: 66, places: { pad: [8, 10.5, 202, 55.5] }, lines: {} },
  lying_0: { width: 56, height: 37, places: { spine: [4.5, 27.1, 51.5, 33.3] }, lines: {}, day: [0.883, 0.868, 0.854], night: [0.676, 0.63, 0.562] },
  lying_1: { width: 56, height: 37, places: { spine: [4.5, 24.8, 51.5, 33.3] }, lines: {}, day: [0.863, 0.848, 0.833], night: [0.671, 0.625, 0.555] },
  lying_10: { width: 56, height: 37, places: { spine: [4.5, 14.8, 51.5, 33.3] }, lines: {}, day: [0.836, 0.819, 0.8], night: [0.673, 0.623, 0.549] },
  lying_11: { width: 56, height: 37, places: { spine: [4.5, 9.3, 51.5, 33.3] }, lines: {}, day: [0.829, 0.811, 0.792], night: [0.674, 0.624, 0.548] },
  lying_2: { width: 56, height: 37, places: { spine: [4.5, 22.1, 51.5, 33.3] }, lines: {}, day: [0.847, 0.831, 0.815], night: [0.667, 0.62, 0.549] },
  lying_3: { width: 56, height: 37, places: { spine: [4.5, 18.8, 51.5, 33.3] }, lines: {}, day: [0.833, 0.818, 0.801], night: [0.665, 0.617, 0.545] },
  lying_4: { width: 56, height: 37, places: { spine: [4.5, 14.8, 51.5, 33.3] }, lines: {}, day: [0.821, 0.805, 0.788], night: [0.662, 0.614, 0.541] },
  lying_5: { width: 56, height: 37, places: { spine: [4.5, 9.3, 51.5, 33.3] }, lines: {}, day: [0.811, 0.795, 0.777], night: [0.662, 0.613, 0.538] },
  lying_6: { width: 56, height: 37, places: { spine: [4.5, 27.1, 51.5, 33.3] }, lines: {}, day: [0.877, 0.861, 0.845], night: [0.668, 0.623, 0.555] },
  lying_7: { width: 56, height: 37, places: { spine: [4.5, 24.8, 51.5, 33.3] }, lines: {}, day: [0.862, 0.846, 0.829], night: [0.669, 0.622, 0.552] },
  lying_8: { width: 56, height: 37, places: { spine: [4.5, 22.1, 51.5, 33.3] }, lines: {}, day: [0.852, 0.836, 0.818], night: [0.669, 0.622, 0.55] },
  lying_9: { width: 56, height: 37, places: { spine: [4.5, 18.8, 51.5, 33.3] }, lines: {}, day: [0.844, 0.827, 0.809], night: [0.671, 0.623, 0.55] },
  lying_gold_0: { width: 56, height: 37, places: { spine: [4.5, 27.1, 51.5, 33.3] }, lines: {} },
  lying_gold_1: { width: 56, height: 37, places: { spine: [4.5, 24.8, 51.5, 33.3] }, lines: {} },
  lying_gold_10: { width: 56, height: 37, places: { spine: [4.5, 14.8, 51.5, 33.3] }, lines: {} },
  lying_gold_11: { width: 56, height: 37, places: { spine: [4.5, 9.3, 51.5, 33.3] }, lines: {} },
  lying_gold_2: { width: 56, height: 37, places: { spine: [4.5, 22.1, 51.5, 33.3] }, lines: {} },
  lying_gold_3: { width: 56, height: 37, places: { spine: [4.5, 18.8, 51.5, 33.3] }, lines: {} },
  lying_gold_4: { width: 56, height: 37, places: { spine: [4.5, 14.8, 51.5, 33.3] }, lines: {} },
  lying_gold_5: { width: 56, height: 37, places: { spine: [4.5, 9.3, 51.5, 33.3] }, lines: {} },
  lying_gold_6: { width: 56, height: 37, places: { spine: [4.5, 27.1, 51.5, 33.3] }, lines: {} },
  lying_gold_7: { width: 56, height: 37, places: { spine: [4.5, 24.8, 51.5, 33.3] }, lines: {} },
  lying_gold_8: { width: 56, height: 37, places: { spine: [4.5, 22.1, 51.5, 33.3] }, lines: {} },
  lying_gold_9: { width: 56, height: 37, places: { spine: [4.5, 18.8, 51.5, 33.3] }, lines: {} },
  lying_shadow: { width: 90, height: 24, places: {}, lines: { foot: [20] } },
  marker: { width: 224, height: 76, places: { text: [78, 14, 198, 46], cap: [22, 14, 56, 46] }, lines: {} },
  open2_body: { width: 1040, height: 60, places: {}, lines: {} },
  open2_top: { width: 1040, height: 80, places: {}, lines: { page: [10] } },
  open_body: { width: 360, height: 120, places: {}, lines: {} },
  open_top: { width: 360, height: 80, places: {}, lines: { page: [10] } },
  press: { width: 126, height: 36, places: { text: [11.9, 8.5, 114.1, 27.5] }, lines: {} },
  ribbon: { width: 50, height: 76, places: { arrow: [13, 22, 37, 46], tack: [16.4, 1.4, 33.6, 18.6] }, lines: {}, day: [0.827, 0.807, 0.785], night: [0.708, 0.653, 0.568] },
  rim: { width: 682.67, height: 12, places: {}, lines: {} },
  seal: { width: 58, height: 58, places: {}, lines: {} },
  side_left: { width: 15, height: 682.67, places: {}, lines: {} },
  side_right: { width: 15, height: 682.67, places: {}, lines: {} },
  tack: { width: 24, height: 24, places: {}, lines: {} },
  year_case: { width: 360, height: 351, places: { year: [119.7, 12.8, 240.3, 25.8], months0: [22.2, 128.2, 339, 143.2], months1: [22.2, 248.4, 339, 263.4], label0: [32.5, 279.1, 114.7, 304.2], label1: [138.9, 279.1, 221.1, 304.2], label2: [245.3, 279.1, 327.5, 304.2] }, lines: { deck: [125.9, 245.6] } },
  year_panel: { width: 360, height: 682.67, places: {}, lines: {} },
};
