// Writes light-cases.json from the reference in proto.js: the app and the website test their light against it.
const fs = require("fs"), path = require("path");
const src = fs.readFileSync(path.join(__dirname, "proto.js"), "utf8");
const cut = (from, to) => src.slice(src.indexOf(from), src.indexOf(to));
const code = [
  cut("const falloff", "function pool"),
  "const G = 2.2;",
  cut("function sees", "// ---- scene"),
  cut("const SHELLS", "const rand"),
  cut("const glow", "function burst"),
].join("\n") + "\nreturn { falloff, sees, SHELLS, glow, G };";
const m = new Function(code)();
const r3 = (v) => Math.round(v * 1000) / 1000;
const it = (x, w, h) => ({ x, w, h });
const scenes = [
  ["alone", { x: 200, y: 150 }, []],
  ["between two taller books", { x: 100, y: 190 }, [it(20, 40, 146), it(60, 30, 158), it(114, 42, 146), it(156, 33, 150)]],
  ["a lower book, then a taller one", { x: 100, y: 180 }, [it(116, 30, 40), it(150, 34, 150)]],
  ["at the left end", { x: 30, y: 190 }, [it(48, 30, 150)]],
  ["at the right end, low things beside it", { x: 350, y: 178 }, [it(250, 64, 44), it(200, 40, 150)]],
];
const out = {
  about: "Light of the shelf, from tools/render/reference/proto.js. dp, y downwards. A compartment reaches from x 26 to 385, its ceiling is y 0 and its board y 238.",
  gain: { G: m.G, cases: [0, 0.1, 0.3, 0.7, 1, 1.6].map((l) => ({ light: l, dodge: r3(1 - 1 / (1 + m.G * l)) })) },
  falloff: [[0, 46], [23, 46], [46, 46], [92, 46], [200, 46], [60, 72]].map(([r, far]) => ({ r, far, value: r3(m.falloff(r, far)) })),
  sees: scenes.map(([name, light, items]) => ({ name, light, items, wedge: m.sees(light, items, 26, 385, 0, 238).map((p) => p.map(r3)) })),
  shells: m.SHELLS,
  glow: Object.keys(m.SHELLS).flatMap((shell) => [-0.1, 0, 0.05, 0.09, 0.3, 1, 1.6, 2.5, 3.4, 4].map((t) => ({ shell, t, value: r3(m.glow(m.SHELLS[shell], t)) }))),
};
fs.writeFileSync(path.join(__dirname, "light-cases.json"), JSON.stringify(out, null, 1) + "\n");
console.log("cases:", out.sees.length, out.glow.length);
