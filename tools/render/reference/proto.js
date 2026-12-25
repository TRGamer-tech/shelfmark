// Look development for Shelfmark's light. Units are dp. y goes down, as on the screen.
const S = 2;
const q = new URLSearchParams(location.search);
const DARK = q.get("dark") === "1", MODE = q.get("mode") || "candle", T = parseFloat(q.get("t") || "1.2"), WALL = q.get("wall") || (DARK ? "forest" : "sage");
const W = 411, H = 860;
const img = {};
const load = (k, src) => new Promise((r, j) => { const i = new Image(); i.onload = () => { img[k] = i; r(); }; i.onerror = () => j(src); i.src = src; });
const canvas = (w, h) => { const c = document.createElement("canvas"); c.width = Math.round(w * S); c.height = Math.round(h * S); const g = c.getContext("2d"); g.scale(S, S); return [c, g]; };
const rgb = (c, a = 1) => `rgba(${c.map((v) => Math.round(Math.max(0, Math.min(255, v)))).join(",")},${a})`;
const mix = (a, b, t) => a.map((v, i) => v * (1 - t) + b[i] * t);

// ---- light ------------------------------------------------------------------------------
// How much light reaches a flat surface from a small light `far` dp in front of it, r dp aside: 1 right below it.
const falloff = (r, far) => Math.pow(1 + (r / far) * (r / far), -1.5);
function pool(g, x, y, reach, far, colour, k, squash = 1) {
  const s = g.createRadialGradient(0, 0, 0, 0, 0, reach);
  const end = falloff(reach, far);
  for (let i = 0; i <= 10; i++) { const u = (i / 10) ** 1.5; const f = (falloff(u * reach, far) - end) / (1 - end); s.addColorStop(u, gain(colour.map((c) => c * k * f))); }
  g.save(); g.translate(x, y); g.scale(1, squash); g.fillStyle = s; g.fillRect(-reach, -reach, 2 * reach, 2 * reach); g.restore();
}
// The part of the wall a light sees over the items beside it: the outline of its wedge.
function sees(light, items, left, right, ceiling, foot) {
  const side = (dir) => {
    const edge = dir < 0 ? left : right;
    let steep = -Infinity; const pts = [];
    const near = items.filter((i) => dir < 0 ? i.x + i.w <= light.x + 1 : i.x >= light.x - 1).sort((a, b) => dir * (a.x - b.x));
    if (!near.length) return [[edge, foot], [edge, ceiling]];
    const first = near[0], x0 = dir < 0 ? first.x + first.w : first.x;
    pts.push([x0, foot]);
    let cx = x0;
    for (const it of near) {
      const a = dir < 0 ? it.x + it.w : it.x, b = dir < 0 ? it.x : it.x + it.w, top = foot - it.h;
      for (const ex of [a, b]) { const m = (light.y - top) / Math.max(1, Math.abs(ex - light.x)); if (m > steep) { steep = m; pts.push([ex, top]); cx = ex; } }
    }
    const run = Math.abs(edge - light.x), y = light.y - steep * run;
    if (y < ceiling) { const d = (light.y - ceiling) / steep; pts.push([light.x + dir * d, ceiling]); } else { pts.push([edge, y], [edge, ceiling]); }
    return pts;
  };
  return [...side(-1), ...side(1).reverse()];
}

// ---- scene ------------------------------------------------------------------------------
const WOOD = DARK ? [0.62, 0.40, 0.27] : [0.80, 0.60, 0.40];
let grain;
function woodFill(g, x, y, w, h, shade = 0, light = 0, up = false, seed = 0) {
  g.save(); g.beginPath(); g.rect(x, y, w, h); g.clip();
  g.fillStyle = rgb(WOOD.map((v) => v * 255 / 0.87)); g.fillRect(x, y, w, h);
  g.globalCompositeOperation = "multiply";
  g.translate(x, y); if (up) { g.rotate(Math.PI / 2); g.translate(0, -w); }
  g.fillStyle = grain; g.translate(-seed * 97, -seed * 53); g.fillRect(seed * 97 - 5, seed * 53 - 5, Math.max(w, h) + 10, Math.max(w, h) + 10);
  g.restore();
  if (shade) { g.fillStyle = `rgba(0,0,0,${shade})`; g.fillRect(x, y, w, h); }
  if (light) { g.fillStyle = `rgba(255,240,215,${light})`; g.fillRect(x, y, w, h); }
}
const ORN = {}; let VEIL = 0; const NYM = MODE === "newyear";
// Light is a gain: a surface that gets L more light than the room gives is 1 + G x L times as bright.
const G = 2.2; const gain = (c) => rgb(c.map((v) => 255 * (1 - 1 / (1 + G * Math.max(0, v)))));
const tiles = {};
const rounded = [[0, 0.40], [0.05, 0.70], [0.16, 0.98], [0.30, 1.10], [0.50, 1.0], [0.72, 0.78], [0.90, 0.52], [1, 0.30]];
function spine(g, b, foot) {
  const { x, w, h } = b, y = foot - h;
  g.save();
  if (b.lean) { g.translate(x, foot); g.rotate(b.lean); g.translate(-x, -foot); }
  g.beginPath(); g.roundRect(x, y, w, h, [2.2, 2.2, 0.8, 0.8]); g.clip();
  g.fillStyle = rgb(b.c); g.fillRect(x, y, w, h);
  if (tiles[b.s]) { g.globalCompositeOperation = "multiply"; g.save(); g.translate(x, y); g.fillStyle = tiles[b.s]; g.fillRect(0, 0, w, h); g.restore(); g.globalCompositeOperation = "source-over"; }
  if (b.s === "jacket") { g.fillStyle = "rgba(0,0,0,0.28)"; g.fillRect(x, y + h * 0.06, w, h * 0.12); g.fillRect(x, y + h * 0.85, w, h * 0.10); }
  // raised bands on leather: each one its own small cylinder
  if (b.s === "leather") for (const p of [0.10, 0.30, 0.70, 0.90]) { const yy = y + h * p; const s = g.createLinearGradient(0, yy - 2.6, 0, yy + 4.4); s.addColorStop(0, "rgba(255,235,205,0)"); s.addColorStop(0.25, "rgba(255,235,205,0.34)"); s.addColorStop(0.5, "rgba(0,0,0,0.05)"); s.addColorStop(0.75, "rgba(0,0,0,0.50)"); s.addColorStop(1, "rgba(0,0,0,0)"); g.fillStyle = s; g.fillRect(x, yy - 2.6, w, 7); g.fillStyle = "rgba(222,176,92,0.75)"; g.fillRect(x, yy - 4.2, w, 0.7); g.fillRect(x, yy + 5.0, w, 0.7); }
  if (b.s === "cloth") for (const p of [6, 9, h - 8]) { g.fillStyle = "rgba(226,190,112,0.80)"; g.fillRect(x, y + p, w, p === 9 ? 0.6 : 1.4); }
  if (b.s === "paper") { g.fillStyle = "rgba(255,255,255,0.16)"; for (const u of [0.28, 0.62]) { g.fillRect(x + w * u, y, 0.5, h); } }
  // the round back
  const r = g.createLinearGradient(x, 0, x + w, 0);
  for (const [u, k] of rounded) r.addColorStop(u, k < 1 ? `rgba(0,0,0,${1 - k})` : `rgba(255,248,235,${(k - 1) * 1.3})`);
  g.fillStyle = r; g.fillRect(x, y, w, h);
  const gloss = { cloth: 0.05, leather: 0.20, paper: 0.16, jacket: 0.34 }[b.s], wide = { cloth: 0.3, leather: 0.14, paper: 0.10, jacket: 0.06 }[b.s];
  const sp = g.createLinearGradient(x + w * (0.29 - wide), 0, x + w * (0.29 + wide), 0); sp.addColorStop(0, "rgba(255,255,255,0)"); sp.addColorStop(0.5, `rgba(255,255,255,${gloss})`); sp.addColorStop(1, "rgba(255,255,255,0)"); g.fillStyle = sp; g.fillRect(x, y, w, h);
  // cap and foot
  const cap = g.createLinearGradient(0, y, 0, y + 5); cap.addColorStop(0, "rgba(255,245,225,0.35)"); cap.addColorStop(0.25, "rgba(0,0,0,0.25)"); cap.addColorStop(1, "rgba(0,0,0,0)"); g.fillStyle = cap; g.fillRect(x, y, w, 5);
  const ft = g.createLinearGradient(0, foot - 12, 0, foot); ft.addColorStop(0, "rgba(0,0,0,0)"); ft.addColorStop(1, "rgba(0,0,0,0.38)"); g.fillStyle = ft; g.fillRect(x, foot - 12, w, 12);
  // the title, pressed in
  g.save(); g.translate(x + w / 2, y + h * 0.46); g.rotate(Math.PI / 2); g.textAlign = "center"; g.textBaseline = "middle";
  const gold = b.s === "leather" || b.s === "cloth";
  g.font = `700 ${Math.min(13.5, w * 0.42)}px Playfair`; g.fillStyle = "rgba(0,0,0,0.55)"; g.fillText(b.t, 0.5, -0.7);
  if (gold) { const L = g.measureText(b.t).width; const f = g.createLinearGradient(-L / 2, -5, L / 2, 5); ["#8d6428", "#f1d28a", "#c8963f", "#fbe6ab", "#a87732"].forEach((c, i) => f.addColorStop(i / 4, c)); g.fillStyle = f; } else g.fillStyle = "#f1eadc";
  g.fillText(b.t, 0, 0); g.restore();
  g.save(); g.translate(x + w / 2, foot - 15); g.rotate(Math.PI / 2); g.textAlign = "right"; g.textBaseline = "middle"; g.font = `${Math.min(8.5, w * 0.3)}px Lato`; g.fillStyle = gold ? "rgba(226,186,110,0.9)" : "rgba(241,234,220,0.85)"; g.fillText(b.a, 0, 0); g.restore();
  if (VEIL) { g.fillStyle = `rgba(6,7,16,${VEIL})`; g.fillRect(x, y, w, h); }
  g.restore();
}
function picture(g, o, foot, pass, tint) {
  const i = ORN[o.name], im = img[`${o.name}-${pass}`]; if (!im) return;
  const m = i.margin;
  if (tint) { const [c, k] = canvas(i.width + 2 * m, i.height + 2 * m); k.drawImage(im, 0, 0, i.width + 2 * m, i.height + 2 * m); k.globalCompositeOperation = "multiply"; k.fillStyle = rgb(tint.map((v) => v * 255)); k.fillRect(0, 0, i.width + 2 * m, i.height + 2 * m); k.globalCompositeOperation = "destination-in"; k.drawImage(im, 0, 0, i.width + 2 * m, i.height + 2 * m); g.save(); g.globalCompositeOperation = "lighter"; g.drawImage(c, o.x - m, foot - i.height - m, i.width + 2 * m, i.height + 2 * m); g.restore(); return; }
  if (VEIL) { const [c, k] = canvas(i.width + 2 * m, i.height + 2 * m); k.drawImage(im, 0, 0, i.width + 2 * m, i.height + 2 * m); k.globalCompositeOperation = "source-atop"; k.fillStyle = `rgba(6,7,16,${VEIL})`; k.fillRect(0, 0, i.width + 2 * m, i.height + 2 * m); g.drawImage(c, o.x - m, foot - i.height - m, i.width + 2 * m, i.height + 2 * m); return; }
  g.drawImage(im, o.x - m, foot - i.height - m, i.width + 2 * m, i.height + 2 * m);
}
const B = (t, a, w, h, c, s, lean) => ({ t, a, w, h, c, s, lean });
const O = (name) => ({ name });
const rows = {
  candle: [
    [B("The Hobbit", "Tolkien", 34, 146, [122, 34, 34], "leather"), B("Krabat", "Preussler", 30, 158, [96, 62, 40], "cloth"), O("candle"), B("Babel", "Kuang", 42, 146, [36, 54, 96], "jacket"), B("Momo", "Ende", 33, 150, [28, 82, 76], "cloth"), O("globe"), B("Emma", "Austen", 40, 152, [30, 92, 80], "paper", 0.10)],
    [O("bookstack"), B("Tschick", "Herrndorf", 33, 140, [44, 74, 42], "leather"), O("lamp"), B("Heidi", "Spyri", 32, 156, [92, 36, 74], "cloth"), B("Dracula", "Stoker", 36, 142, [30, 32, 42], "leather"), O("vase"), O("clock")],
    [O("cat"), B("Siddhartha", "Hesse", 28, 138, [168, 100, 38], "cloth"), B("Faust", "Goethe", 36, 148, [104, 92, 40], "leather"), O("plant"), O("trophy"), O("cactus"), O("mug")],
  ],
}.candle;
const LW = 14, IN = 6, TOP = MODE === "x" ? 0 : 24, ROWH = [238, 238, 238], BOARD = 16;
function light(name, o, foot) {
  const i = ORN[name];
  if (name === "candle") return { x: o.x + i.flame[0], y: foot - i.height + i.flame[1] - 6, far: 46, reach: 260, colour: [1.0, 0.63, 0.32], k: 1.35 };
  return { x: o.x + i.bulb[0], y: foot - i.height + i.bulb[1], far: 52, reach: 280, colour: [1.0, 0.76, 0.50], k: 1.35, shade: true };
}

// ---- fireworks --------------------------------------------------------------------------
const SHELLS = {
  willow: { stars: 84, speed: 205, drag: 1.75, fall: 62, burn: 3.4, tail: 1.05, seg: 12, from: [255, 226, 160], to: [232, 128, 40], width: 1.15, spread: 0.10 },
  peony: { stars: 110, speed: 330, drag: 2.7, fall: 46, burn: 1.7, tail: 0.20, seg: 4, from: [255, 246, 238], to: [255, 52, 62], width: 1.7, spread: 0.05 },
  crown: { stars: 90, speed: 300, drag: 2.35, fall: 50, burn: 2.3, tail: 0.50, seg: 8, from: [240, 248, 255], to: [96, 170, 255], width: 1.3, spread: 0.06 },
};
const rand = (s) => { let a = s | 0; return () => { a = (a + 0x6d2b79f5) | 0; let t = Math.imul(a ^ (a >>> 15), 1 | a); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; }; };
const glow = (sh, t) => t < 0 ? 0 : Math.min(1, t / 0.09) * (0.45 * Math.exp(-t * 7) + 0.55 * Math.pow(Math.max(0, 1 - t / sh.burn), 1.35));
function burst(g, b, t) {
  const sh = SHELLS[b.shell]; if (t < 0 || t > sh.burn + 0.2) return;
  const r = rand(b.seed); g.save(); g.globalCompositeOperation = "lighter"; g.lineCap = "round";
  const star = [];
  for (let i = 0; i < sh.stars; i++) {   // spread evenly over a ball, then shaken
    const z = 1 - 2 * (i + 0.5) / sh.stars, a = i * 2.39996 + (r() - 0.5) * 0.35, m = Math.sqrt(1 - z * z), v = sh.speed * (1 - sh.spread * 2 * r());
    star.push({ vx: Math.cos(a) * m * v, vy: z * v * 0.98, depth: Math.sin(a) * m, burn: sh.burn * (0.72 + 0.28 * r()), ph: r() * 6.28 });
  }
  const at = (s, u) => { const e = (1 - Math.exp(-sh.drag * u)) / sh.drag; return [b.x + s.vx * e, b.y + s.vy * e + sh.fall * (u - e) / sh.drag * 1.9]; };
  // smoke, lit from inside
  const sm = g.createRadialGradient(b.x, b.y + 14 * t, 0, b.x, b.y + 14 * t, 60 + 26 * t); const sk = 0.16 * glow(sh, t); sm.addColorStop(0, rgb(mix(sh.from, sh.to, 0.5), sk)); sm.addColorStop(0.6, rgb(sh.to, sk * 0.35)); sm.addColorStop(1, rgb(sh.to, 0)); g.fillStyle = sm; g.fillRect(b.x - 200, b.y - 200, 400, 400);
  for (let k = sh.seg - 1; k >= 0; k--) {
    const f = 1 - k / sh.seg, heat = Math.min(1, t / (sh.burn * 0.55));
    const c = mix(mix(sh.from, sh.to, heat), sh.to, 1 - f * f);
    for (const [wide, al] of [[4.2, 0.10], [1, 0.95]]) {
      g.strokeStyle = rgb(c, al * f * f * Math.pow(Math.max(0, 1 - t / sh.burn), 0.55)); g.lineWidth = sh.width * wide * (0.35 + 0.65 * f); g.beginPath();
      for (const s of star) {
        if (t > s.burn) continue;
        if (t > s.burn * 0.62 && Math.sin(t * 38 + s.ph) < -0.2) continue;       // guttering out
        const u1 = t - sh.tail * k / sh.seg, u0 = t - sh.tail * (k + 1) / sh.seg; if (u1 <= 0) continue;
        const p = at(s, Math.max(0, u0)), n = at(s, u1); g.moveTo(...p); g.lineTo(...n);
      }
      g.stroke();
    }
  }
  if (t < 0.22) { const fl = g.createRadialGradient(b.x, b.y, 0, b.x, b.y, 70); const a = 1 - t / 0.22; fl.addColorStop(0, `rgba(255,250,235,${a})`); fl.addColorStop(0.3, rgb(sh.from, 0.5 * a)); fl.addColorStop(1, rgb(sh.from, 0)); g.fillStyle = fl; g.fillRect(b.x - 70, b.y - 70, 140, 140); }
  g.restore();
}

async function main() {
  const names = ["candle", "globe", "lamp", "vase", "clock", "bookstack", "cat", "plant", "trophy", "cactus", "mug"];
  await Promise.all([load("wall", `../walls/shelf_wall_${WALL}.webp`), load("grain", "../walls/shelf_wood_grain.webp"), load("cloth", "../tiles/spine-cloth.png"), load("leather", "../tiles/spine-leather.png"), load("paper", "../tiles/spine-paper.png"), load("flame", "../tiles/flame.png"),
    ...names.map(async (n) => { ORN[n] = await (await fetch(`../final/${n}.json`)).json(); await Promise.all(ORN[n].passes.map((p) => load(`${n}-${p}`, `../final/${n}-${p}.png`))); })]);
  for (const [f, u] of [["Playfair", "playfair_bold.ttf"], ["Lato", "lato_regular.ttf"]]) { const ff = new FontFace(f, `url(../fonts/${u})`); await ff.load(); document.fonts.add(ff); }
  const LAMPS = DARK || NYM ? 1 : 0.30;
  const [c, g] = canvas(W, H); document.body.append(c); c.style.width = W + "px";
  const pat = (im, dp) => { const p = g.createPattern(im, "repeat"); p.setTransform(new DOMMatrix().scale(dp / im.width)); return p; };
  grain = pat(img.grain, 512); tiles.cloth = pat(img.cloth, 64); tiles.leather = pat(img.leather, 40); tiles.paper = pat(img.paper, 64);
  const NY = MODE === "newyear", festive = MODE === "lights";
  const ambient = NY ? 0.48 : DARK ? 0.80 : 1.0;
  // wall
  g.fillStyle = pat(img.wall, 320); g.fillRect(0, 0, W, H);
  if (NY) { g.fillStyle = `rgba(6,7,16,${DARK ? 0.35 : 0.62})`; g.fillRect(0, 0, W, H); }
  const bursts = NY ? [{ x: 285, y: 200, shell: "willow", seed: 5, at: 0 }, { x: 96, y: 420, shell: "peony", seed: 9, at: 1.3 }, { x: 330, y: 640, shell: "crown", seed: 21, at: 0.4 }] : [];
  // the bursts light the wall, then burn in front of it
  if (NY) { const [l, lg] = canvas(W, H); lg.fillStyle = "#000"; lg.fillRect(0, 0, W, H); lg.globalCompositeOperation = "lighter"; for (const b of bursts) { const sh = SHELLS[b.shell], k = glow(sh, T - b.at); pool(lg, b.x, b.y, 330, 105, mix(sh.from, sh.to, 0.55).map((v) => v / 255), 1.7 * k); } g.globalCompositeOperation = "color-dodge"; g.drawImage(l, 0, 0, W, H); g.globalCompositeOperation = "source-over"; for (const b of bursts) burst(g, b, T - b.at); }
  let y = TOP; VEIL = 1 - ambient;
  woodFill(g, 2, y - 12, W - 4, 12, 0, 0.05, false, 7);
  rows.forEach((row, ri) => {
    const h = ROWH[ri], x0 = 6 + LW, x1 = W - 6 - LW, foot = y + h, ceiling = y;
    let x = x0 + IN + 4;
    for (const o of row) { if (o.name) { o.w = ORN[o.name].width; o.h = ORN[o.name].height; } if (o.lean) x += o.h * Math.sin(o.lean) * -0 ; o.x = x; x += o.w + (o.name ? 3 : 0.4); }
    // inside of the case
    const dim = (gx0, gy0, gx1, gy1, a, r) => { const s = g.createLinearGradient(gx0, gy0, gx1, gy1); s.addColorStop(0, `rgba(0,0,0,${a})`); s.addColorStop(1, "rgba(0,0,0,0)"); g.fillStyle = s; g.fillRect(...r); };
    g.fillStyle = "rgba(0,0,0,0.10)"; g.fillRect(x0, y, x1 - x0, h);
    dim(0, y, 0, y + 46, 0.50, [x0, y, x1 - x0, 46]); dim(x0, 0, x0 + 30, 0, 0.34, [x0, y, 30, h]); dim(x1, 0, x1 - 30, 0, 0.42, [x1 - 30, y, 30, h]);
    const items = row.map((o) => ({ x: o.x, w: o.w, h: o.h, o }));
    // room light: soft shadows on the wall to the right of everything
    g.save(); g.beginPath(); g.rect(x0, y, x1 - x0, h); g.clip(); g.filter = `blur(${5 * S}px)`; g.fillStyle = `rgba(0,0,0,${0.42 * ambient})`; for (const it of items) if (!it.o.name) g.fillRect(it.x + 7, foot - it.h + 6, it.w, it.h); g.restore();
    const wood = (gg) => {};
    // board: top face, front
    const topH = 8;
    woodFill(g, x0, foot - topH + 4, x1 - x0, topH, 0.04, 0.10, false, ri + 1);
    woodFill(g, x0, foot + 4, x1 - x0, BOARD, 0.10, 0, false, ri + 3);
    g.fillStyle = "rgba(255,240,215,0.35)"; g.fillRect(x0, foot + 4, x1 - x0, 0.8); g.fillStyle = "rgba(0,0,0,0.45)"; g.fillRect(x0, foot + 4 + BOARD - 1, x1 - x0, 1);
    const inner = (xx, a, b2) => { woodFill(g, xx, y, IN, h - 2, 0, 0, true, 2); const s = g.createLinearGradient(xx, 0, xx + IN, 0); s.addColorStop(0, `rgba(0,0,0,${a})`); s.addColorStop(1, `rgba(0,0,0,${b2})`); g.fillStyle = s; g.fillRect(xx, y, IN, h - 2); };
    inner(x0, 0.10, 0.45); inner(x1 - IN, 0.62, 0.30);
    // contact shadows
    g.save(); g.filter = `blur(${2 * S}px)`; g.fillStyle = "rgba(0,0,0,0.55)"; for (const it of items) g.fillRect(it.x + 1, foot - 1.5, it.w + 2, 3); g.restore();
    // ornaments under the room light, then everything down to the level of the room
    const inside = VEIL;
    // The wall has been dimmed already: dim only wood and things, by drawing the same veil over them.
    if (inside) { g.save(); g.beginPath(); g.rect(x0, foot - topH + 4, x1 - x0, topH + BOARD); g.rect(x0, y, IN, h); g.rect(x1 - IN, y, IN, h); g.clip(); g.fillStyle = `rgba(6,7,16,${inside})`; g.fillRect(0, y - 20, W, h + 60); g.restore(); }
    for (const it of items) if (!it.o.name) { spine(g, it.o, foot); }
    for (let i = 0; i + 1 < items.length; i++) if (!items[i].o.name && !items[i + 1].o.name) { g.fillStyle = "rgba(0,0,0,0.35)"; g.fillRect(items[i].x + items[i].w - 0.4, foot - Math.min(items[i].h, items[i + 1].h), 1.1, Math.min(items[i].h, items[i + 1].h)); }
    for (const it of items) if (it.o.name) picture(g, it.o, foot, "room");
    // ---- the lights of this compartment
    const lights = items.filter((it) => (it.o.name === "candle" || it.o.name === "lamp") && !(NY && false)).map((it) => { const l = light(it.o.name, it.o, foot); return { ...l, k: l.k * LAMPS, it }; });
    const [L, lg] = canvas(W, H); lg.fillStyle = "#000"; lg.fillRect(0, 0, W, H); lg.globalCompositeOperation = "lighter";
    lg.save(); lg.beginPath(); lg.rect(x0, y, x1 - x0, h + 4 + BOARD); lg.clip();
    for (const li of lights) {
      const others = items.filter((i) => i !== li.it);
      // wall: only what the light sees; three lights side by side make the soft edge of a shadow
      const [wl, wg] = canvas(W, H); wg.globalCompositeOperation = "lighter";
      for (const [dx, k] of [[-2.4, 0.13], [0, 0.20], [2.4, 0.13]]) {
        const p = sees({ x: li.x + dx, y: li.y }, others, x0 + IN, x1 - IN, ceiling, foot);
        wg.save(); wg.beginPath(); p.forEach((v, i) => i ? wg.lineTo(...v) : wg.moveTo(...v)); wg.closePath(); wg.clip();
        if (li.shade) { wg.beginPath(); wg.moveTo(li.x - 13, li.y - 28); wg.lineTo(li.x - 13 - 95, ceiling); wg.lineTo(li.x + 13 + 95, ceiling); wg.lineTo(li.x + 13, li.y - 28); wg.lineTo(li.x + 24, li.y + 12); wg.lineTo(li.x + 24 + 60, foot); wg.lineTo(li.x - 24 - 60, foot); wg.lineTo(li.x - 24, li.y + 12); wg.closePath(); wg.clip(); }
        pool(wg, li.x, li.y, li.reach, li.far * 1.5, li.colour, li.k * k * 1.5); wg.restore();
      }
      lg.save(); lg.filter = `blur(${(li.shade ? 5 : 1.6) * S}px)`; lg.drawImage(wl, 0, 0, W, H); lg.restore();
      if (li.shade) pool(lg, li.x, li.y - 8, 120, 40, li.colour, 0.10);
      // the fronts of the books: grazing light, so the near side of every round back catches most
      for (const it of others) if (!it.o.name) {
        const near = it.x > li.x ? 0 : 1, a = it.x, s = lg.createLinearGradient(a, 0, a + it.w, 0);
        for (let i = 0; i <= 6; i++) { const u = i / 6, phi = (u - 0.5) * 2.0, px = a + u * it.w, dx = li.x - px, z = 26, r = Math.hypot(dx, z); const e = Math.max(0, (dx * Math.sin(phi) + z * Math.cos(phi)) / r) * falloff(Math.abs(dx), 72); s.addColorStop(u, gain(li.colour.map((v) => v * li.k * 1.05 * e))); }
        const [m, mg] = canvas(it.w + 2, it.h + 2); mg.translate(-it.x + 1, -(foot - it.h) + 1); mg.fillStyle = s; mg.fillRect(it.x, foot - it.h, it.w, it.h); mg.globalCompositeOperation = "multiply";
        const v = mg.createLinearGradient(0, foot - it.h, 0, foot); for (let i = 0; i <= 6; i++) { const yy = foot - it.h + it.h * i / 6, d = Math.abs(it.x + it.w / 2 - li.x) + 40; v.addColorStop(i / 6, rgb([1, 1, 1].map((q2) => q2 * 255 * falloff(yy - li.y, d)))); } mg.fillStyle = v; mg.fillRect(it.x, foot - it.h, it.w, it.h);
        lg.save(); if (it.o.lean) { lg.translate(it.x, foot); lg.rotate(it.o.lean); lg.translate(-it.x, -foot); } lg.drawImage(m, it.x - 1, foot - it.h - 1, it.w + 2, it.h + 2); lg.restore();
      }
      // the board it stands on, its front edge, and the sides of the case
      lg.save(); lg.beginPath(); lg.rect(x0, foot - topH + 4, x1 - x0, topH); lg.clip(); pool(lg, li.x, foot, 170, 40, li.colour, li.k * 0.62, 0.3); lg.restore();
      lg.save(); lg.beginPath(); lg.rect(x0, foot + 4, x1 - x0, BOARD); lg.clip(); pool(lg, li.x, foot + 2, 150, 46, li.colour, li.k * 0.22, 0.5); lg.restore();
      for (const [sx, d] of [[x0, li.x - x0], [x1 - IN, x1 - li.x]]) { const s = lg.createLinearGradient(0, li.y - 120, 0, li.y + 90); const k = li.k * 0.75 * falloff(d, 110); s.addColorStop(0, "#000"); s.addColorStop(0.57, gain(li.colour.map((v) => v * k))); s.addColorStop(1, "#000"); lg.fillStyle = s; const blocked = others.some((o2) => (sx < li.x ? o2.x + o2.w < li.x : o2.x > li.x) && o2.h > 60); if (!blocked) lg.fillRect(sx, y, IN, h); }
    }
    if (festive) for (const by of [y - 4 - 6, foot + 4 + 12]) for (let i = 0; i < 9; i++) { const bx = x0 + 18 + i * 43, col = [[1, 0.78, 0.42], [1, 0.36, 0.26], [0.42, 1, 0.48], [1, 0.62, 0.22]][i % 4]; pool(lg, bx, by, 62, 17, col, 0.62); }
    if (NY) for (const b of bursts) {
      const sh = SHELLS[b.shell], k = glow(sh, T - b.at); if (!k) continue; const col = mix(sh.from, sh.to, 0.55).map((v) => v / 255);
      // The burst is behind the books: it reaches the boards and the sides, and the edges of the round backs.
      const dy = Math.max(0, Math.abs(b.y - (y + h / 2)) - h / 2), kk = k * falloff(dy, 240);
      const s = lg.createLinearGradient(b.x - 260, 0, b.x + 260, 0); for (let i = 0; i <= 10; i++) s.addColorStop(i / 10, gain(col.map((v) => v * kk * 1.9 * falloff((i / 10 - 0.5) * 520, 110))));
      lg.fillStyle = s; lg.fillRect(x0, foot - topH + 4, x1 - x0, topH);
      lg.save(); lg.globalCompositeOperation = "source-over"; lg.filter = `blur(${1.2 * S}px)`; lg.fillStyle = "rgba(0,0,0,0.85)"; for (const it of items) { const cast = (e) => (e - b.x) * 0.10; lg.beginPath(); lg.moveTo(it.x, foot - 4); lg.lineTo(it.x + it.w, foot - 4); lg.lineTo(it.x + it.w + cast(it.x + it.w), foot + 5); lg.lineTo(it.x + cast(it.x), foot + 5); lg.fill(); } lg.restore();
      for (const it of items) if (!it.o.name) {
        const mid = it.x + it.w / 2, f = kk * falloff(mid - b.x, 210), side = mid < b.x ? 1 : -1; lg.save(); if (it.o.lean) { lg.translate(it.x, foot); lg.rotate(it.o.lean); lg.translate(-it.x, -foot); }
        const r = lg.createLinearGradient(it.x, 0, it.x + it.w, 0); const st = (u, v) => r.addColorStop(side > 0 ? u : 1 - u, gain(col.map((q2) => q2 * f * v))); if (side > 0) { st(0, 0.34); st(0.12, 0.22); st(0.60, 0.34); st(0.86, 0.80); st(1, 1.7); } else { st(1, 1.7); st(0.86, 0.80); st(0.60, 0.34); st(0.12, 0.22); st(0, 0.34); }
        lg.fillStyle = r; lg.fillRect(it.x, foot - it.h, it.w, it.h); lg.fillStyle = gain(col.map((q2) => q2 * f * 1.2)); lg.fillRect(it.x + 1, foot - it.h, it.w - 2, 1.2); lg.restore(); }
      for (const sx of [x0, x1 - IN]) { const f = kk * 1.5 * falloff(sx - b.x, 200); const s2 = lg.createLinearGradient(0, b.y - 220, 0, b.y + 220); for (let i = 0; i <= 8; i++) s2.addColorStop(i / 8, gain(col.map((v) => v * f * falloff((i / 8 - 0.5) * 440, 120)))); lg.fillStyle = s2; lg.fillRect(sx, y, IN, h); }
    }
    lg.restore(); lg.globalCompositeOperation = "multiply"; lg.fillStyle = "rgb(188,188,188)"; lg.fillRect(0, 0, W, H);
    g.globalCompositeOperation = "color-dodge"; g.drawImage(L, 0, 0, W, H); g.globalCompositeOperation = "source-over";
    // ornaments: each takes the light that falls on it, from the side it comes from
    for (const it of items) if (it.o.name) {
      const mid = it.x + it.w / 2;
      for (const li of lights) {
        if (li.it === it) { picture(g, it.o, foot, "self", (it.o.name === "lamp" ? [0.62, 0.56, 0.46] : [1, 0.9, 0.75]).map((v) => v * (LAMPS < 1 ? 0.5 : 1))); continue; }
        const blocked = items.some((o2) => !o2.o.name && o2.h > 60 && (li.x < mid ? o2.x > li.x && o2.x < it.x : o2.x < li.x && o2.x > it.x)); if (blocked) continue;
        const e = Math.min(1, li.k * 0.95 * falloff(Math.max(0, Math.abs(mid - li.x) - it.w / 2), 70)); picture(g, it.o, foot, li.x < mid ? "left" : "right", li.colour.map((v) => v * e));
      }
      if (NY) for (const b of bursts) { const sh = SHELLS[b.shell], k = glow(sh, T - b.at) * falloff(Math.hypot(mid - b.x, foot - 40 - b.y), 230); const col = mix(sh.from, sh.to, 0.55).map((v) => v / 255 * k * 1.7); picture(g, it.o, foot, "back", col); picture(g, it.o, foot, b.x < mid ? "left" : "right", col.map((v) => v * 0.28)); }
    }
    for (const li of lights) if (!li.shade) {
      g.save(); g.globalCompositeOperation = "lighter"; const f = 5, r = Math.floor(f / 4), cc = f % 4, i = ORN.candle; const fx = li.it.x + i.flame[0], fy = foot - i.height + i.flame[1];
      const hg = g.createRadialGradient(fx, fy - 7, 0, fx, fy - 7, 34); hg.addColorStop(0, "rgba(255,170,80,0.42)"); hg.addColorStop(0.35, "rgba(255,130,50,0.13)"); hg.addColorStop(1, "rgba(255,120,40,0)"); g.fillStyle = hg; g.fillRect(fx - 34, fy - 41, 68, 68);
      g.drawImage(img.flame, cc * 96, r * 176, 96, 176, fx - 6, fy - 19, 12, 22); g.restore();
    }
    if (festive) for (let i = 0; i < 9; i++) { const bx = x0 + 18 + i * 43, by = foot + 4 + 12, col = [[255, 214, 140], [255, 110, 84], [130, 255, 140], [255, 180, 90]][i % 4]; g.save(); g.fillStyle = "#1d2a1c"; g.fillRect(bx - 1.6, by - 6, 3.2, 4); g.globalCompositeOperation = "lighter"; const s = g.createRadialGradient(bx, by, 0, bx, by, 13); s.addColorStop(0, rgb(mix(col, [255, 255, 255], 0.7))); s.addColorStop(0.22, rgb(col, 0.9)); s.addColorStop(0.4, rgb(col, 0.25)); s.addColorStop(1, rgb(col, 0)); g.fillStyle = s; g.fillRect(bx - 13, by - 13, 26, 26); g.restore(); }
    y += h + 4 + BOARD;
  });
  // the sides of the case
  for (const [sx, a] of [[6, 0.02], [W - 6 - LW, 0.14]]) { woodFill(g, sx, TOP, LW, y - TOP + 18, a, 0, true, 4 + sx); if (ambient < 1) { g.fillStyle = `rgba(6,7,16,${1 - ambient})`; g.fillRect(sx, TOP, LW, y - TOP + 18); } g.fillStyle = "rgba(255,240,215,0.22)"; g.fillRect(sx, TOP, 0.8, y - TOP); g.fillStyle = "rgba(0,0,0,0.4)"; g.fillRect(sx + LW - 0.8, TOP, 0.8, y - TOP); }
  document.title = "ready";
}
main().catch((e) => { document.title = "failed " + e; console.error(e); });
