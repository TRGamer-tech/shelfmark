// Writes light-cases.json from light.js: the app and the website test their light against it.
const fs = require("fs"), path = require("path"), L = require("./light.js");
const r = (v, n = 4) => Math.round(v * 10 ** n) / 10 ** n, it = (x, w, h) => ({ x, w, h }), eye = { x: 205.5, y: 258 };
const scenes = [
  ["alone", { x: 200, y: 150 }, []],
  ["between two taller books", { x: 100, y: 190 }, [it(20, 40, 146), it(60, 30, 158), it(114, 42, 146), it(156, 33, 150)]],
  ["a lower book, then a taller one", { x: 100, y: 180 }, [it(116, 30, 40), it(150, 34, 150)]],
  ["at the left end", { x: 30, y: 190 }, [it(48, 30, 150)]],
  ["at the right end, low things beside it", { x: 350, y: 178 }, [it(250, 64, 44), it(200, 40, 150)]],
];
const s2 = Math.SQRT1_2;
const points = [
  ["wall straight behind a flame", [100, 190, -186], [0, 0, 1], 0.12, { x: 100, y: 190, z: 6, far: 150 }],
  ["front of the next book", [130, 180, -18], [0, 0, 1], 0.42, { x: 100, y: 190, z: 6, far: 150 }],
  ["its rounded edge", [122, 180, -22], [-s2, 0, s2], 0.42, { x: 100, y: 190, z: 6, far: 150 }],
  ["stamped gold on it", [130, 180, -18], [-0.38, 0, Math.sqrt(1 - 0.38 ** 2)], 0.97, { x: 100, y: 190, z: 6, far: 150 }],
  ["floor in front", [100, 238, -10], [0, -1, 0], 0.36, { x: 100, y: 190, z: 6, far: 150 }],
  ["turned away", [60, 180, -18], [-1, 0, 0], 0.42, { x: 100, y: 190, z: 6, far: 150 }],
  ["floor under a burst", [250, 238, -60], [0, -1, 0], 0.36, { x: 292, y: 150, z: -140, far: 170 }],
  ["side panel beside a burst", [391, 120, -90], [-1, 0, 0], 0.36, { x: 292, y: 150, z: -140, far: 170 }],
  ["a front lit by the room behind you", [140, 160, -18], [0, 0, 1], 0.3, { x: 292, y: 150, z: 260, far: 330 }],
];
const inside = (p, q) => { let c = false; for (let i = 0, j = q.length - 1; i < q.length; j = i++) if ((q[i][1] > p[1]) !== (q[j][1] > p[1]) && p[0] < (q[j][0] - q[i][0]) * (p[1] - q[i][1]) / (q[j][1] - q[i][1]) + q[i][0]) c = !c; return c; };
const boxes = [{ x0: 120, x1: 150, d0: 18, d1: 115 }, { x0: 40, x1: 80, d0: 18, d1: 115 }], lamp = { x: 100, d: -6 };
const out = {
  about: "Light of the shelf, from light.js. dp; x right, y down, z towards the viewer, z 0 the front of the case. Eye point x 205.5, y 258.",
  numbers: { CASE: L.CASE, EYE_AWAY: L.EYE_AWAY, SET: L.SET, BOOK: L.BOOK, G: L.G, CEILING: L.CEILING },
  project: [[20, 0, -186], [391, 238, -186], [100, 600, -186], [205.5, 258, -100], [150, 400, -115]].map((p) => ({ p, at: L.project(eye, ...p).map((v) => r(v, 2)) })),
  gain: [0, 0.1, 0.3, 0.7, 1, 1.6, 4].map((light) => ({ light, dodge: r(L.gain(light)) })),
  points: points.map(([name, p, n, shine, li]) => { const o = L.at(...p, ...n, shine, li, eye, {}); return { name, p, n: n.map((v) => r(v, 6)), shine, light: li, dull: r(o.dull), glint: r(o.glint) }; }),
  sees: scenes.map(([name, light, items]) => ({ name, light, items, wedge: L.sees(light, items, 20, 391, 0, 238).map((p) => p.map((v) => r(v, 3))) })),
  floor: { light: lamp, boxes, points: [[100, 100], [130, 5], [135, 60], [200, 40], [60, 150], [20, 60], [104, 180], [170, 120], [100, 2], [300, 10]].map((p) => ({ p, lit: !L.shadows(lamp, boxes).some((q) => inside(p, q)) })) },
  shells: L.SHELLS,
  glow: Object.keys(L.SHELLS).flatMap((shell) => [-0.1, 0, 0.05, 0.09, 0.3, 1, 1.6, 2.5, 3.4, 4].map((t) => ({ shell, t, value: r(L.glow(L.SHELLS[shell], t)) }))),
  star: Object.keys(L.SHELLS).flatMap((shell) => [0, 0.2, 1, 2.4].map((t) => ({ shell, v: [120, -90], t, at: L.star(L.SHELLS[shell], 120, -90, t).map((v) => r(v, 2)) }))),
};
fs.writeFileSync(path.join(__dirname, "light-cases.json"), JSON.stringify(out, null, 1) + "\n");
console.log("points", out.points.map((p) => p.dull + "/" + p.glint).join("  "), "| floor", out.floor.points.map((p) => +p.lit).join(""));
