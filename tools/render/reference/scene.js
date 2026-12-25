// Draws the shelf with the light of light.js. This is look development in plain canvas code: it
// draws one still picture and may be slow. What the clients do differently for speed is in README.md.
const S = 2, Q = 1.5;                                   // screen pixels per dp; light pictures are 1.5 pixels per dp
const q = new URLSearchParams(location.search);
const DARK = q.get("dark") === "1", MODE = q.get("mode") || "candle", T = +(q.get("t") || 1.2), WALL = q.get("wall") || (DARK ? "forest" : "sage");
const POWER = +(q.get("power") || 1), RELIEF = q.get("relief") !== "0", ROWS = +(q.get("rows") || 0), SCROLL = +(q.get("scroll") || 0);
const NY = MODE === "newyear", FESTIVE = MODE === "lights", W = 411, H = 860;
const EYE = { x: W / 2, y: H * 0.30 };                  // an adult's eye: upper third, middle
const L = LIGHT, img = {}, data = {}, ORN = {};
const ROOM = NY ? 0.48 : DARK ? 0.78 : 1, LAMPS = DARK || NY ? 1 : 0.32, VEIL = 1 - ROOM;
const WOOD = DARK ? [168, 108, 72] : [222, 170, 116];
const load = (k, src) => new Promise((r, j) => { const i = new Image(); i.onload = () => { img[k] = i; r(); }; i.onerror = () => j(src); i.src = src; });
const canvas = (w, h, s = S) => { const c = document.createElement("canvas"); c.width = Math.max(1, Math.round(w * s)); c.height = Math.max(1, Math.round(h * s)); const g = c.getContext("2d", { willReadFrequently: true }); g.scale(s, s); return [c, g]; };
const pixels = (im) => { const [c, g] = canvas(im.width, im.height, 1); g.drawImage(im, 0, 0); return g.getImageData(0, 0, im.width, im.height); };
const rgb = (c, a = 1) => `rgba(${c.map((v) => Math.round(Math.max(0, Math.min(255, v)))).join(",")},${a})`;
const mix = (a, b, t) => a.map((v, i) => v * (1 - t) + b[i] * t);
const poly = (g, pts) => { g.beginPath(); pts.forEach((p, i) => i ? g.lineTo(...p) : g.moveTo(...p)); g.closePath(); };
const lin = (g, x0, y0, x1, y1, stops) => { const s = g.createLinearGradient(x0, y0, x1, y1); stops.forEach(([p, c]) => s.addColorStop(p, c)); return s; };
const P = (x, y, z) => L.project(EYE, x, y, z);

// Lights one flat or bent surface against its normal map and returns the light picture (what the
// clients keep). f: size, place O and axes U, V, N in space, `lean(u, v, out)` gives the normal
// map at a point, `mask` where the light arrives, `bend` the angle of a round back.
function shade(f, lights) {
  const w = Math.max(1, Math.round(f.w * Q)), h = Math.max(1, Math.round(f.h * Q)), sum = new Float32Array(w * h * 3), out = {}, n = [0, 0, 0];
  for (const li of lights) {
    const m = f.mask && f.mask(li); const md = m && m.getContext("2d").getImageData(0, 0, m.width, m.height).data;
    for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) {
      const vis = md ? md[(j * m.width + i) * 4] / 255 : 1; if (vis < 0.004) continue;
      const u = (i + 0.5) / Q, v = (j + 0.5) / Q; f.lean(u, v, n);
      let tx = RELIEF ? n[0] : 0, ty = RELIEF ? n[1] : 0, shine = n[2]; const tz = Math.sqrt(Math.max(0, 1 - tx * tx - ty * ty));
      let Ux = f.U[0], Uy = f.U[1], Uz = f.U[2], Nx = f.N[0], Ny = f.N[1], Nz = f.N[2], oz = 0;
      if (f.bend) { const a = (u / f.w - 0.5) * f.bend, c = Math.cos(a), s = Math.sin(a); Ux = c; Uy = 0; Uz = -s; Nx = s; Ny = 0; Nz = c; oz = -(1 - c) * f.w * 0.5; }
      const nx = tx * Ux + ty * f.V[0] + tz * Nx, ny = tx * Uy + ty * f.V[1] + tz * Ny, nz = tx * Uz + ty * f.V[2] + tz * Nz;
      L.at(f.O[0] + u * f.U[0] + v * f.V[0], f.O[1] + u * f.U[1] + v * f.V[1], f.O[2] + u * f.U[2] + v * f.V[2] + oz, nx, ny, nz, shine, li, EYE, out);
      const k = (out.dull + out.glint) * li.k * vis, o = (j * w + i) * 3; sum[o] += li.c[0] * k; sum[o + 1] += li.c[1] * k; sum[o + 2] += li.c[2] * k;
    }
  }
  const [c, g] = canvas(w, h, 1), d = g.createImageData(w, h); for (let i = 0, o = 0; i < w * h; i++, o += 3) { d.data[i * 4] = 255 * L.gain(sum[o]); d.data[i * 4 + 1] = 255 * L.gain(sum[o + 1]); d.data[i * 4 + 2] = 255 * L.gain(sum[o + 2]); d.data[i * 4 + 3] = 255; }
  g.putImageData(d, 0, 0); return c;
}
const flat = (p, n, lights) => { const o = {}, s = [0, 0, 0]; for (const li of lights) { L.at(...p, ...n, 0.2, li, EYE, o); for (let i = 0; i < 3; i++) s[i] += li.c[i] * li.k * (o.dull + o.glint); } return rgb(s.map((v) => 255 * L.gain(v))); };
// Reads a normal map: `scale` pixels per dp from (x0, y0) on, closed at its edges.
const map = (name, scale, x0 = 0, y0 = 0, shine = 1, wrapH) => { const d = data[name], W0 = d.width, H0 = wrapH || d.height; return (u, v, n) => { const x = (((x0 + u * scale) | 0) % W0 + W0) % W0, y = y0 + ((((v * scale) | 0) % H0) + H0) % H0, o = (y * W0 + x) * 4; n[0] = d.data[o] / 127.5 - 1; n[1] = d.data[o + 1] / 127.5 - 1; n[2] = d.data[o + 2] / 255 * shine; }; };

// A face going into the depth, drawn in thin strips so that its grain runs to the vanishing point.
function strips(g, pic, sx, sy, sw, sh, kind, a) {           // kind: "h" floor or ceiling at y = a.y, "v" side at x = a.x
  const n = kind === "h" ? 90 : 60;
  for (let i = 0; i < n; i++) {
    const z0 = -L.CASE * i / n, z1 = -L.CASE * (i + 1.35) / n;
    if (kind === "h") { const [x0, y0] = P(a.x0, a.y, z0), [x1] = P(a.x1, a.y, z0), y1 = P(0, a.y, z1)[1]; const t = Math.min(y0, y1), hh = Math.abs(y1 - y0); if (hh > 0.02) g.drawImage(pic, sx, sy + sh * i / n, sw, sh / n, x0, t, x1 - x0, hh); }
    else { const [x0, t] = P(a.x, a.y0, z0), b = P(a.x, a.y1, z0)[1], x1 = P(a.x, a.y0, z1)[0]; g.drawImage(pic, sx + sw * i / n, sy, sw / n, sh, Math.min(x0, x1), t, Math.abs(x1 - x0), b - t); }
  }
}
const tinted = {};
function timber(name) { if (!tinted[name]) { const im = img[name], [c, g] = canvas(im.width, im.height, 1); g.drawImage(im, 0, 0); g.globalCompositeOperation = "multiply"; g.fillStyle = rgb(WOOD.map((v) => v / 0.86)); g.fillRect(0, 0, im.width, im.height); tinted[name] = c; } return tinted[name]; }
const tiles = {};

// ---- books
const MATERIAL = { cloth: ["spine-cloth", 64], leather: ["spine-leather", 40], paper: ["spine-paper", 64], jacket: ["spine-paper", 64] };
const BANDS = [0.10, 0.30, 0.70, 0.90];
const letters = {};
// The lettering as a height: stamped into cloth and leather with foil, printed on the rest.
function lettering(b) {
  const [c, g] = canvas(b.w, b.h, Q * 2); write(g, b, 0, b.h, "#fff", null);
  const d = g.getImageData(0, 0, c.width, c.height), w = c.width, h = c.height, a = new Float32Array(w * h); for (let i = 0; i < w * h; i++) a[i] = d.data[i * 4 + 3] / 255; return { a, w, h };
}
function write(g, b, x, foot, colour, shade) {
  g.save(); g.font = `${Math.min(8.5, b.w * 0.3)}px Lato`; const name = g.measureText(b.a).width, room = b.h - 34 - name - 20, middle = foot - b.h + 18 + room / 2; g.translate(x + b.w / 2, middle); g.rotate(Math.PI / 2); g.textAlign = "center"; g.textBaseline = "middle"; let size = Math.min(13.5, b.w * 0.42); g.font = `700 ${size}px Playfair`;
  while (g.measureText(b.t).width > room) { size -= 0.5; g.font = `700 ${size}px Playfair`; }
  if (shade) { g.fillStyle = shade; g.fillText(b.t, 0.6, -0.8); } g.fillStyle = typeof colour === "function" ? colour(g.measureText(b.t).width) : colour; g.fillText(b.t, 0, 0); g.restore();
  g.save(); g.translate(x + b.w / 2, foot - 20); g.rotate(Math.PI / 2); g.textAlign = "right"; g.textBaseline = "middle"; g.font = `${Math.min(8.5, b.w * 0.3)}px Lato`; if (typeof colour === "string" && colour === "#fff") g.fillStyle = "#fff"; else g.fillStyle = foil(b) ? "rgba(226,186,110,0.92)" : "rgba(241,234,220,0.88)"; g.fillText(b.a, 0, 0); g.restore();
}
const foil = (b) => b.s === "cloth" || b.s === "leather";
const ROUND = [[0, 0.42], [0.05, 0.70], [0.16, 0.97], [0.30, 1.08], [0.50, 1.0], [0.72, 0.80], [0.90, 0.54], [1, 0.32]];
function spine(g, b, foot) {
  const { x, w, h } = b, y = foot - h;
  g.save(); g.beginPath(); g.roundRect(x, y, w, h, [2.2, 2.2, 0.8, 0.8]); g.clip(); g.fillStyle = rgb(b.c); g.fillRect(x, y, w, h);
  g.globalCompositeOperation = "multiply"; g.save(); g.translate(x, y); g.fillStyle = tiles[b.s]; g.fillRect(0, 0, w, h); g.restore(); g.globalCompositeOperation = "source-over";
  if (b.s === "jacket") { g.fillStyle = "rgba(0,0,0,0.26)"; g.fillRect(x, y + h * 0.06, w, h * 0.12); g.fillRect(x, y + h * 0.85, w, h * 0.10); }
  if (b.s === "leather") for (const p of BANDS) { const yy = y + h * p; g.fillStyle = lin(g, 0, yy - 2.8, 0, yy + 4.6, [[0, "rgba(255,235,205,0)"], [0.25, "rgba(255,235,205,0.30)"], [0.5, "rgba(0,0,0,0.05)"], [0.75, "rgba(0,0,0,0.50)"], [1, "rgba(0,0,0,0)"]]); g.fillRect(x, yy - 2.8, w, 7.4); g.fillStyle = "rgba(214,168,86,0.85)"; g.fillRect(x, yy - 4.4, w, 0.7); g.fillRect(x, yy + 5.2, w, 0.7); }
  if (b.s === "cloth") for (const [p, t] of [[6, 1.4], [9, 0.6], [h - 9, 1.4]]) { g.fillStyle = "rgba(218,178,98,0.85)"; g.fillRect(x, y + p, w, t); }
  if (b.s === "paper") { g.fillStyle = "rgba(255,255,255,0.14)"; for (const u of [0.28, 0.62]) g.fillRect(x + w * u, y, 0.5, h); }
  g.fillStyle = lin(g, x, 0, x + w, 0, ROUND.map(([u, k]) => [u, k < 1 ? `rgba(0,0,0,${1 - k})` : `rgba(255,248,235,${(k - 1) * 1.2})`])); g.fillRect(x, y, w, h);
  const [gl, wd] = { cloth: [0.04, 0.3], leather: [0.17, 0.14], paper: [0.14, 0.10], jacket: [0.30, 0.06] }[b.s]; g.fillStyle = lin(g, x + w * (0.29 - wd), 0, x + w * (0.29 + wd), 0, [[0, "rgba(255,255,255,0)"], [0.5, `rgba(255,255,255,${gl})`], [1, "rgba(255,255,255,0)"]]); g.fillRect(x, y, w, h);
  g.fillStyle = lin(g, 0, y, 0, y + 5, [[0, "rgba(255,245,225,0.35)"], [0.25, "rgba(0,0,0,0.25)"], [1, "rgba(0,0,0,0)"]]); g.fillRect(x, y, w, 5);
  g.fillStyle = lin(g, 0, foot - 14, 0, foot, [[0, "rgba(0,0,0,0)"], [1, "rgba(0,0,0,0.40)"]]); g.fillRect(x, foot - 14, w, 14);
  write(g, b, x, foot, foil(b) ? (len) => lin(g, -len / 2, -5, len / 2, 5, ["#8d6428", "#f1d28a", "#c8963f", "#fbe6ab", "#a87732"].map((c, i) => [i / 4, c])) : "#f1eadc", foil(b) ? "rgba(0,0,0,0.6)" : null);
  if (VEIL) { g.fillStyle = `rgba(6,7,16,${VEIL})`; g.fillRect(x, y, w, h); }
  g.restore();
}
// The normal map of one whole spine: its material, the raised bands, the stamped letters.
function spineLean(b) {
  const [name, dp] = MATERIAL[b.s], tile = map(name + "-normal", 256 / dp), ink = letters[b.t] || (letters[b.t] = lettering(b)), q2 = Q * 2, gold = foil(b);
  return (u, v, n) => {
    tile(u, v, n); if (b.s === "jacket") n[2] = 0.62;
    if (b.s === "leather") for (const p of BANDS) { const d = (v - b.h * p) / 2.6; if (d > -1.4 && d < 1.4) { n[1] += Math.sin(Math.max(-1, Math.min(1, d)) * Math.PI / 2) * 0.62 * (1 - Math.abs(d) / 1.4 + 0.3); n[2] = Math.max(n[2], 0.5); } }
    const i = (u * q2) | 0, j = (v * q2) | 0, A = ink.a, w = ink.w; if (i > 0 && j > 0 && i < w - 1 && j < ink.h - 1) { const c = A[j * w + i]; if (c > 0.02 || A[j * w + i + 1] > 0.02 || A[(j + 1) * w + i] > 0.02) { if (gold) { n[0] += (A[j * w + i + 1] - A[j * w + i - 1]) * 0.38; n[1] += (A[(j + 1) * w + i] - A[(j - 1) * w + i]) * 0.38; } n[2] = n[2] * (1 - c) + (gold ? 0.97 : 0.3) * c; } }
    n[0] = Math.max(-0.9, Math.min(0.9, n[0])); n[1] = Math.max(-0.9, Math.min(0.9, n[1])); const m = n[0] * n[0] + n[1] * n[1]; if (m > 0.9) { const k = Math.sqrt(0.9 / m); n[0] *= k; n[1] *= k; }
  };
}

// ---- ornaments: pictures by direction of light
function picture(g, o, foot, pass, tint) {
  const i = ORN[o.name], im = img[`${o.name}-${pass}`]; if (!im) return; const [w, h] = i.size, x = o.x + i.at[0], y = foot - i.box[1] + i.at[1];
  if (!tint && !VEIL) { g.drawImage(im, x, y, w, h); return; }
  const [c, k] = canvas(w, h, 4); k.drawImage(im, 0, 0, w, h); k.globalCompositeOperation = tint ? "multiply" : "source-atop"; k.fillStyle = tint ? rgb(tint.map((v) => v * 255)) : `rgba(6,7,16,${VEIL})`; k.fillRect(0, 0, w, h);
  if (tint) { k.globalCompositeOperation = "destination-in"; k.drawImage(im, 0, 0, w, h); } g.save(); if (tint) g.globalCompositeOperation = "lighter"; g.drawImage(c, x, y, w, h); g.restore();
}

// ---- fireworks
const rand = (s) => { let a = s | 0; return () => { a = (a + 0x6d2b79f5) | 0; let t = Math.imul(a ^ (a >>> 15), 1 | a); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; }; };
function burst(g, b, t) {
  const sh = L.SHELLS[b.shell]; if (t < 0 || t > sh.burn + 0.2) return; const r = rand(b.seed), stars = [], [cx, cy] = P(b.x, b.y, b.z);
  g.save(); g.globalCompositeOperation = "lighter"; g.lineCap = "round";
  for (let i = 0; i < sh.stars; i++) { const z = 1 - 2 * (i + 0.5) / sh.stars, a = i * 2.39996 + (r() - 0.5) * 0.35, m = Math.sqrt(1 - z * z), v = sh.speed * (1 - sh.spread * 2 * r()); stars.push({ vx: Math.cos(a) * m * v, vy: z * v * 0.98, burn: sh.burn * (0.72 + 0.28 * r()), ph: r() * 6.28 }); }
  const at = (s, u) => { const p = L.star(sh, s.vx, s.vy, u); return [cx + p[0], cy + p[1]]; };
  const sk = 0.16 * L.glow(sh, t), sm = g.createRadialGradient(cx, cy + 14 * t, 0, cx, cy + 14 * t, 60 + 26 * t); sm.addColorStop(0, rgb(mix(sh.from, sh.to, 0.5), sk)); sm.addColorStop(0.6, rgb(sh.to, sk * 0.35)); sm.addColorStop(1, rgb(sh.to, 0)); g.fillStyle = sm; g.fillRect(cx - 200, cy - 200, 400, 400);
  for (let k = sh.seg - 1; k >= 0; k--) {
    const f = 1 - k / sh.seg, c = mix(mix(sh.from, sh.to, Math.min(1, t / (sh.burn * 0.55))), sh.to, 1 - f * f);
    for (const [wide, al] of [[4.2, 0.10], [1, 0.95]]) {
      g.strokeStyle = rgb(c, al * f * f * Math.pow(Math.max(0, 1 - t / sh.burn), 0.55)); g.lineWidth = sh.width * wide * (0.35 + 0.65 * f); g.beginPath();
      for (const s of stars) { if (t > s.burn || (t > s.burn * 0.62 && Math.sin(t * 38 + s.ph) < -0.2)) continue; const u1 = t - sh.tail * k / sh.seg, u0 = t - sh.tail * (k + 1) / sh.seg; if (u1 <= 0) continue; g.moveTo(...at(s, Math.max(0, u0))); g.lineTo(...at(s, u1)); }
      g.stroke();
    }
  }
  if (t < 0.22) { const a = 1 - t / 0.22, fl = g.createRadialGradient(cx, cy, 0, cx, cy, 70); fl.addColorStop(0, `rgba(255,250,235,${a})`); fl.addColorStop(0.3, rgb(sh.from, 0.5 * a)); fl.addColorStop(1, rgb(sh.from, 0)); g.fillStyle = fl; g.fillRect(cx - 70, cy - 70, 140, 140); }
  g.restore();
}

// ---- the scene
const B = (t, a, w, h, c, s, lean) => ({ t, a, w, h, c, s, lean }), O = (name) => ({ name });
const SETS = [[
  [B("The Hobbit", "Tolkien", 34, 146, [122, 34, 34], "leather"), B("Krabat", "Preussler", 30, 158, [96, 62, 40], "cloth"), O("candle"), B("Babel", "Kuang", 42, 146, [36, 54, 96], "jacket"), B("Momo", "Ende", 33, 150, [28, 82, 76], "cloth"), O("globe"), B("Emma", "Austen", 38, 152, [30, 92, 80], "paper", 0.10)],
  [O("bookstack"), B("Tschick", "Herrndorf", 33, 140, [44, 74, 42], "leather"), O("lamp"), B("Heidi", "Spyri", 32, 156, [92, 36, 74], "cloth"), B("Dracula", "Stoker", 36, 142, [40, 42, 56], "leather"), O("vase"), O("clock")],
  [O("cat"), B("Siddhartha", "Hesse", 28, 138, [168, 100, 38], "cloth"), B("Faust", "Goethe", 36, 148, [104, 92, 40], "leather"), O("plant"), O("trophy"), O("cactus"), O("mug")],
], [
  [B("Dune", "Herbert", 40, 150, [150, 84, 40], "cloth"), B("Jane Eyre", "Bronte", 36, 144, [74, 30, 40], "leather"), O("computer"), B("Solaris", "Lem", 30, 140, [38, 66, 92], "jacket"), B("Ulysses", "Joyce", 48, 158, [34, 60, 78], "cloth"), O("hourglass")],
  [O("cardbox"), B("Hamlet", "Shakespeare", 28, 138, [60, 34, 30], "leather"), O("candle"), O("crystal"), B("Nathan", "Lessing", 30, 142, [84, 80, 44], "cloth"), B("Medea", "Wolf", 32, 150, [110, 44, 40], "paper"), O("glasses")],
  [O("crane"), B("Moby Dick", "Melville", 44, 154, [40, 58, 84], "leather"), B("Walden", "Thoreau", 30, 140, [62, 84, 52], "cloth"), O("frame"), O("bookend"), O("pumpkin")],
]];
const SIDE = 14, BOARD = 16, ROW = 238, TOP = 24 - SCROLL;

async function main() {
  const index = await (await fetch("../orn/ornaments.json")).json(); Object.assign(ORN, index);
  const rows = SETS[ROWS], used = [...new Set(rows.flat().filter((o) => o.name).map((o) => o.name))];
  await Promise.all([load("wall", `../walls/shelf_wall_${WALL}.webp`), load("flame", "../tiles/flame.png"), ...["timber-boards", "timber-faces", "timber-panels", "spine-cloth", "spine-leather", "spine-paper"].flatMap((n) => [load(n, `../tiles/${n}.png`), load(n + "-normal", `../tiles/${n}-normal.png`)]), load("wall-normal", "../tiles/wall-normal.png"), ...used.flatMap((n) => ORN[n].passes.map((p) => load(`${n}-${p}`, `../orn/${n}-${p}.webp`)))]);
  for (const n of Object.keys(img)) if (n.endsWith("-normal")) data[n] = pixels(img[n]);
  for (const [f, u] of [["Playfair", "playfair_bold.ttf"], ["Lato", "lato_regular.ttf"]]) { const ff = new FontFace(f, `url(../fonts/${u})`); await ff.load(); document.fonts.add(ff); }
  const [c, g] = canvas(W, H); document.body.append(c); c.style.width = W + "px";
  const pat = (im, dp) => { const p = g.createPattern(im, "repeat"); p.setTransform(new DOMMatrix().scale(dp / im.width)); return p; };
  tiles.cloth = pat(img["spine-cloth"], 64); tiles.leather = pat(img["spine-leather"], 40); tiles.paper = tiles.jacket = pat(img["spine-paper"], 64);
  // The wall hangs behind the case and moves with it, smaller by the same perspective.
  const ws = L.scale(-L.CASE), wall0 = P(0, TOP, -L.CASE); g.save(); g.translate(wall0[0], wall0[1] % (320 * ws) - 320 * ws); g.scale(ws, ws); g.fillStyle = pat(img.wall, 320); g.fillRect(-100, 0, W / ws + 200, H / ws + 700); g.restore();
  if (NY) { g.fillStyle = `rgba(6,7,16,${DARK ? 0.30 : 0.60})`; g.fillRect(0, 0, W, H); }
  const bursts = NY && POWER ? [{ x: 292, y: TOP + 150, z: -140, shell: "willow", seed: 5, at: 0 }, { x: 100, y: TOP + 350, z: -140, shell: "peony", seed: 9, at: 0.9 }, { x: 330, y: TOP + 600, z: -140, shell: "crown", seed: 21, at: 0.25 }] : [];
  const x0 = 6 + SIDE, x1 = W - 6 - SIDE;
  rows.forEach((row, ri) => {
    const y0 = TOP + ri * (ROW + BOARD) + (ri ? 0 : 0), fy = y0 + ROW, wide = x1 - x0;
    const lift = fy - P(0, fy, -L.SET)[1], foot = fy - lift;     // things stand a hand's breadth back from the edge
    let x = x0 + 9; for (const o of row) { if (o.name) { [o.w, o.h] = ORN[o.name].box; } if (o.lean) x += 3; o.x = x; x += o.w + (o.name ? 4 : 0.4); }
    const books = row.filter((o) => !o.name), things = row.filter((o) => o.name);
    const K = [P(x0, y0, -L.CASE), P(x1, y0, -L.CASE), P(x1, fy, -L.CASE), P(x0, fy, -L.CASE)];
    // ---- the lights that reach this compartment
    const own = things.flatMap((o) => { const i = ORN[o.name], at = (m) => ({ x: o.x + m[0], y: fy - i.box[1] + m[1] }); const k = LAMPS;
      if (o.name === "candle") return [{ ...at(i.flame), z: 6, far: 150, c: [1, 0.64, 0.33], k: 1.35 * k, o }];
      if (o.name === "lamp") return [{ ...at(i.bulb), z: 6, far: 160, c: [1, 0.78, 0.52], k: 1.25 * k, o, shade: true }];
      if (o.name === "computer") return [{ ...at(i.marks.screen), z: 34, far: 74, c: [0.42, 1, 0.52], k: 0.75 * k, o }]; return []; });
    own.forEach((l) => { l.y -= 6; });
    const fire = bursts.flatMap((b) => { const sh = L.SHELLS[b.shell], k = L.glow(sh, T - b.at) * POWER; if (k < 0.004) return []; const c = L.tint(sh); return [{ x: b.x, y: b.y, z: b.z, far: 170, c, k: 7.0 * k, fire: true }, { x: b.x, y: b.y, z: 260, far: 330, c, k: 1.25 * k, bounce: true }]; });
    const strings = FESTIVE ? [y0 - 5, fy + 11].flatMap((yy) => Array.from({ length: 9 }, (_, i) => ({ x: x0 + 18 + i * 43, y: yy, z: 9, far: 24, c: [[1, 0.78, 0.42], [1, 0.36, 0.26], [0.42, 1, 0.48], [1, 0.62, 0.22]][i % 4], k: 1.0, string: true }))) : [];
    const lights = [...own, ...fire, ...strings], reach = (y, z, far) => lights;
    const boxes = [...books.map((b) => ({ o: b, x0: b.x, x1: b.x + b.w, d0: L.SET, d1: L.SET + L.BOOK, h: b.h })), ...things.map((o) => ({ o, x0: o.x + o.w * 0.12, x1: o.x + o.w * 0.88, d0: L.SET + 6, d1: L.SET + 6 + Math.min(44, o.w * 0.7), h: o.h, soft: true }))];
    g.save(); g.beginPath(); g.rect(x0, y0, wide, fy - y0 + 0.5); g.clip();
    // ---- wall: room shadows, then light
    const inWall = (fn) => { g.save(); poly(g, K); g.clip(); fn(); g.restore(); }, soft = (n, fn) => { g.save(); g.filter = `blur(${n * S}px)`; fn(); g.restore(); };
    inWall(() => {
      g.fillStyle = "rgba(0,0,0,0.12)"; g.fillRect(x0, y0, wide, ROW);
      for (const [a, b2, c2, d2, k] of [[0, K[0][1], 0, K[0][1] + 46, 0.50], [K[0][0], 0, K[0][0] + 32, 0, 0.32], [K[1][0], 0, K[1][0] - 36, 0, 0.44], [0, K[3][1], 0, K[3][1] - 18, 0.42]]) { g.fillStyle = lin(g, a, b2, c2, d2, [[0, `rgba(0,0,0,${k})`], [1, "rgba(0,0,0,0)"]]); g.fillRect(x0, y0, wide, ROW); }
      soft(7, () => { g.fillStyle = `rgba(0,0,0,${0.50 * ROOM})`; for (const b of books) { const [ax, ay] = P(b.x + 16, fy - b.h + 14, -L.CASE), [bx, by] = P(b.x + b.w + 16, fy, -L.CASE); g.fillRect(ax, ay, bx - ax, by - ay); } });
    });
    const blockers = (li) => row.filter((o) => o !== li.o && (!o.name || o.h > 60)).map((o) => ({ x: o.x, w: o.w, h: o.h }));
    const wallPic = shade({ w: wide, h: ROW, O: [x0, y0, -L.CASE], U: [1, 0, 0], V: [0, 1, 0], N: [0, 0, 1], lean: ((m) => (u, v, n) => m(u + x0, v + y0 - TOP, n))(map("wall-normal", 3.2)), mask: (li) => {
      if (li.bounce) { const [m, k] = canvas(wide, ROW, Q); k.fillStyle = "#333"; k.fillRect(0, 0, wide, ROW); return m; } if (li.fire) return null;
      const [m, k] = canvas(wide, ROW, Q); k.fillStyle = "#000"; k.fillRect(0, 0, wide, ROW); k.translate(-x0, -y0); k.globalCompositeOperation = "lighter"; k.filter = `blur(${(li.shade ? 13 : 3) * Q}px)`;
      for (const [dx, a] of [[-3, 0.30], [0, 0.40], [3, 0.30]]) { k.save(); poly(k, L.sees({ x: li.x + dx, y: li.y }, blockers(li), x0, x1, y0, fy)); k.clip(); if (li.shade) { poly(k, [[li.x - 13, li.y - 28], [li.x - 120, y0], [li.x + 120, y0], [li.x + 13, li.y - 28], [li.x + 24, li.y + 12], [li.x + 90, fy], [li.x - 90, fy], [li.x - 24, li.y + 12]]); } else { k.beginPath(); k.rect(x0, y0, wide, ROW); } k.fillStyle = `rgba(255,255,255,${a})`; k.fill(); k.restore(); } return m; } }, lights.filter((l) => !l.string || l.y > y0 - 9));
    g.globalCompositeOperation = "color-dodge"; g.drawImage(wallPic, K[0][0], K[0][1], K[1][0] - K[0][0], K[3][1] - K[0][1]); g.globalCompositeOperation = "source-over";
    // ---- ceiling, floor, sides: wood in perspective, the room's shade, the light against the grain
    const face = (kind, at, pic, from, dim, frame, lit) => { const [m, k] = canvas(W, H); poly(k, kind === "h" ? [P(at.x0, at.y, 0), P(at.x1, at.y, 0), P(at.x1, at.y, -L.CASE), P(at.x0, at.y, -L.CASE)] : [P(at.x, at.y0, 0), P(at.x, at.y0, -L.CASE), P(at.x, at.y1, -L.CASE), P(at.x, at.y1, 0)]); k.fillStyle = rgb(WOOD); k.fill(); strips(k, pic, ...from, kind, at); k.globalCompositeOperation = "source-atop"; dim(k); if (VEIL) { k.fillStyle = `rgba(6,7,16,${VEIL})`; k.fillRect(0, 0, W, H); } g.drawImage(m, 0, 0, W, H);
      const lp = shade(frame, lit); const [n, kn] = canvas(W, H); strips(kn, lp, 0, 0, lp.width, lp.height, kind, at); g.globalCompositeOperation = "color-dodge"; g.drawImage(n, 0, 0, W, H); g.globalCompositeOperation = "source-over"; };
    const fromAbove = (li) => { if (li.string) return null; const [m, k] = canvas(wide, L.CASE, Q); k.fillStyle = "#fff"; k.fillRect(0, 0, wide, L.CASE); if (li.bounce) { k.fillStyle = "#555"; k.fillRect(0, 0, wide, L.CASE); } k.translate(-x0, 0); k.filter = `blur(${2.2 * Q}px)`; for (const [dx, a] of [[-4, 0.34], [0, 0.5], [4, 0.9]]) { k.fillStyle = `rgba(0,0,0,${a})`; const list = boxes.filter((b) => b.o !== li.o); for (const b of list) { k.globalAlpha = b.soft ? 0.6 : 1; k.beginPath(); for (const s of L.shadows({ x: li.x + dx, d: -li.z }, [b], b.h < fy - li.y ? 60 : 700)) { s.forEach((p, i) => i ? k.lineTo(...p) : k.moveTo(...p)); k.closePath(); } k.fill("nonzero"); } k.globalAlpha = 1; } return m; };
    const eyeAbove = P(0, fy, -L.CASE)[1] < fy - 0.7, eyeBelow = P(0, y0, -L.CASE)[1] > y0 + 0.7, off = 90 * ri;
    if (eyeBelow) face("h", { x0, x1, y: y0 }, timber("timber-faces"), [off, 192 * ((ri + 1) % 3), wide * 3, 190], (k) => { k.fillStyle = lin(k, 0, y0, 0, K[0][1], [[0, "rgba(0,0,0,0.40)"], [1, "rgba(0,0,0,0.72)"]]); k.fillRect(0, 0, W, H); }, { w: wide, h: L.CASE, O: [x0, y0, 0], U: [1, 0, 0], V: [0, 0, -1], N: [0, 1, 0], lean: ((m) => (u, v, n) => m(u, v / L.CASE * 63, n))(map("timber-faces-normal", 3, off, 192 * ((ri + 1) % 3), 1, 192)) }, lights);
    const side = (dir) => { const xx = dir < 0 ? x0 : x1, px = dir < 0 ? 0 : 96, far = K[dir < 0 ? 0 : 1][0], oy = 60 + 700 * ri % 1200; face("v", { x: xx, y0, y1: fy }, timber("timber-panels"), [px, oy, 96, ROW * 3], (k) => { k.fillStyle = lin(k, xx, 0, far, 0, dir < 0 ? [[0, "rgba(0,0,0,0.24)"], [1, "rgba(0,0,0,0.58)"]] : [[0, "rgba(255,236,205,0.06)"], [1, "rgba(0,0,0,0.42)"]]); k.fillRect(0, 0, W, H); }, { w: L.CASE, h: ROW, O: [xx, y0, 0], U: [0, 0, -1], V: [0, 1, 0], N: [-dir, 0, 0], lean: ((m) => (u, v, n) => m(u / L.CASE * 31, v, n))(((m) => (u, v, n) => { const d = data["timber-panels-normal"], X = px + ((u * 3) | 0), Y = (oy + ((v * 3) | 0)) % d.height, o = (Y * d.width + X) * 4; n[0] = d.data[o] / 127.5 - 1; n[1] = d.data[o + 1] / 127.5 - 1; n[2] = d.data[o + 2] / 255; })()), mask: (li) => { if (li.fire || li.string) return null; const [m, k] = canvas(L.CASE, ROW, Q); const pts = L.sees(li, blockers(li), x0, x1, y0, fy), edge = pts.filter((p) => Math.abs(p[0] - xx) < 0.6).map((p) => p[1]); const low = edge.length ? Math.max(...edge) : y0; k.fillStyle = li.bounce ? "#444" : "#000"; k.fillRect(0, 0, L.CASE, ROW); if (!li.bounce && edge.length) { k.filter = `blur(${5 * Q}px)`; k.fillStyle = "#fff"; k.fillRect(-20, -20, L.CASE + 40, low - y0 + 20); } return m; } }, lights); }; side(-1); side(1);
    if (eyeAbove) { face("h", { x0, x1, y: fy }, timber("timber-faces"), [off + 200, 192 * (ri % 3), wide * 3, 190], (k) => { k.fillStyle = lin(k, 0, fy, 0, K[3][1], [[0, "rgba(255,238,210,0.10)"], [0.35, "rgba(0,0,0,0.10)"], [1, "rgba(0,0,0,0.52)"]]); k.fillRect(0, 0, W, H);
        k.filter = `blur(${3 * S}px)`; k.fillStyle = "rgba(0,0,0,0.60)"; for (const b of boxes) { poly(k, [[b.x0 - 1, b.d0 - 8], [b.x1 + 6, b.d0 - 5], [b.x1 + 13, b.d1], [b.x0 + 4, b.d1]].map(([a, d]) => P(a, fy, -d))); k.fill(); } }, { w: wide, h: L.CASE, O: [x0, fy, 0], U: [1, 0, 0], V: [0, 0, -1], N: [0, -1, 0], lean: ((m) => (u, v, n) => m(u, v / L.CASE * 63, n))(map("timber-faces-normal", 3, off + 200, 192 * (ri % 3), 1, 192)), mask: fromAbove }, lights); }
    // ---- books, from the outside towards the eye
    const turned = (b, fn, ctx = g) => { ctx.save(); if (b.lean) { ctx.translate(b.x, foot); ctx.rotate(b.lean); ctx.translate(-b.x, -foot); } fn(); ctx.restore(); };
    const far = -L.SET - L.BOOK, k2 = L.scale(far) / L.scale(-L.SET), deep = (px, py) => [EYE.x + (px - EYE.x) * k2, EYE.y + (py - EYE.y) * k2];
    const order = [...books].sort((m, n) => Math.abs(n.x + n.w / 2 - EYE.x) - Math.abs(m.x + m.w / 2 - EYE.x)), dodge = (path, colour) => { g.save(); g.globalCompositeOperation = "color-dodge"; g.fillStyle = colour; path(); g.fill(); g.restore(); };
    for (const b of order) turned(b, () => {
      const yt = foot - b.h, l = b.x + 0.4, r = b.x + b.w - 0.4, right = b.x + b.w / 2 < EYE.x, sx = right ? r : l, sidePts = [[sx, yt], [sx, foot], deep(sx, foot), deep(sx, yt)];
      poly(g, sidePts); g.fillStyle = lin(g, sx, 0, deep(sx, foot)[0], 0, [[0, rgb(b.c.map((v) => v * 0.62 * ROOM))], [1, rgb(b.c.map((v) => v * 0.26 * ROOM))]]); g.fill();
      const seen = lights.filter((li) => !li.string && (li.fire || li.bounce || !blockers(li).some((o) => o.x !== b.x && (right ? o.x > b.x && o.x < li.x : o.x < b.x && o.x > li.x)))); dodge(() => poly(g, sidePts), flat([sx, yt + b.h * 0.5, -60], [right ? 1 : -1, 0, 0], seen));
      if (yt > EYE.y) {
        const top = [[l, yt], [r, yt], deep(r, yt), deep(l, yt)]; poly(g, top); g.fillStyle = rgb(b.c.map((v) => v * 0.7 * ROOM)); g.fill();
        const f0 = [l + 1.6, yt - 0.9], f1 = [r - 1.6, yt - 0.9], b0 = deep(l + 1.6, yt), b1 = deep(r - 1.6, yt); b0[1] += 0.6; b1[1] += 0.6; const pg = [f0, f1, b1, b0];
        poly(g, pg); g.fillStyle = lin(g, 0, yt, 0, b0[1], [[0, "rgb(140,126,98)"], [0.2, "rgb(222,209,178)"], [1, "rgb(168,153,122)"]]); g.fill(); g.strokeStyle = "rgba(90,74,50,0.30)"; g.lineWidth = 0.35; for (let i = 1; i < b.w / 2.2; i++) { const u = i / (b.w / 2.2); g.beginPath(); g.moveTo(f0[0] + (f1[0] - f0[0]) * u, f0[1]); g.lineTo(b0[0] + (b1[0] - b0[0]) * u, b0[1]); g.stroke(); }
        if (VEIL) { poly(g, pg); g.fillStyle = `rgba(6,7,16,${VEIL})`; g.fill(); } dodge(() => poly(g, top), flat([b.x + b.w / 2, yt, -60], [0, -1, 0], lights.filter((li) => !li.string)));
      }
    });
    for (const b of order) turned(b, () => {
      spine(g, b, foot);
      const pic = shade({ w: b.w, h: b.h, O: [b.x, foot - b.h, -L.SET], U: [1, 0, 0], V: [0, 1, 0], N: [0, 0, 1], bend: 2.0, lean: spineLean(b) }, lights.filter((li) => !li.fire || true));
      g.save(); g.beginPath(); g.roundRect(b.x, foot - b.h, b.w, b.h, [2.2, 2.2, 0.8, 0.8]); g.clip(); g.globalCompositeOperation = "color-dodge"; g.drawImage(pic, b.x, foot - b.h, b.w, b.h); g.restore();
    });
    for (let i = 0; i + 1 < row.length; i++) if (!row[i].name && !row[i + 1].name && !row[i + 1].lean) { const hh = Math.min(row[i].h, row[i + 1].h); g.fillStyle = "rgba(0,0,0,0.42)"; g.fillRect(row[i].x + row[i].w - 0.4, foot - hh, 1.1, hh); }
    // ---- ornaments
    for (const o of things) {
      picture(g, o, foot, "room"); const mid = o.x + o.w / 2;
      for (const li of lights) {
        if (li.o === o) { picture(g, o, foot, "self", (o.name === "lamp" ? [0.62, 0.56, 0.46] : [1, 0.92, 0.8]).map((v) => v * (LAMPS < 1 ? 0.5 : 1))); continue; } if (li.string) continue;
        const e = (d, far2) => L.falloff(Math.max(0, d), far2);
        if (li.fire) { const k = Math.min(1, li.k * 0.75) * e(Math.hypot(mid - li.x, foot - o.h / 2 - li.y) - 30, 170); picture(g, o, foot, "back", li.c.map((v) => v * k)); picture(g, o, foot, li.x < mid ? "left" : "right", li.c.map((v) => v * k * 0.42)); }
        else if (!li.bounce && !books.some((b) => b.h > 60 && (li.x < mid ? b.x > li.x && b.x < o.x : b.x < li.x && b.x > o.x))) picture(g, o, foot, li.x < mid ? "left" : "right", li.c.map((v) => v * Math.min(1, li.k * 0.85 * e(Math.abs(mid - li.x) - o.w / 2, 62))));
      }
    }
    g.restore();
    // ---- the front edge of the board
    const bd = 48 * ((ri * 2 + 2) % 6), bo = 170 * ri + 40; g.drawImage(timber("timber-boards"), bo, bd, wide * 3, 48, x0, fy, wide, BOARD);
    g.fillStyle = lin(g, 0, fy, 0, fy + BOARD, [[0, "rgba(255,242,220,0.38)"], [0.09, "rgba(255,242,220,0.10)"], [0.30, "rgba(0,0,0,0)"], [0.80, "rgba(0,0,0,0.16)"], [1, "rgba(0,0,0,0.55)"]]); g.fillRect(x0, fy, wide, BOARD); if (VEIL) { g.fillStyle = `rgba(6,7,16,${VEIL})`; g.fillRect(x0, fy, wide, BOARD); }
    const edge = map("timber-boards-normal", 3, bo, bd, 1, 48), bp = shade({ w: wide, h: BOARD, O: [x0, fy, 0], U: [1, 0, 0], V: [0, 1, 0], N: [0, 0, 1], lean: (u, v, n) => { edge(u, v, n); const r = v < 2 ? -(2 - v) * 0.42 : v > BOARD - 2 ? (v - BOARD + 2) * 0.42 : 0; n[1] = Math.max(-0.95, Math.min(0.95, n[1] + r)); } }, lights.filter((l) => !l.fire));
    g.globalCompositeOperation = "color-dodge"; g.drawImage(bp, x0, fy, wide, BOARD); g.globalCompositeOperation = "source-over";
    // ---- what shines itself
    for (const li of own) if (li.o.name === "candle") { const f = 5, fx = li.x, fy2 = li.y + 6 - lift; g.save(); g.globalCompositeOperation = "lighter"; const hg = g.createRadialGradient(fx, fy2 - 7, 0, fx, fy2 - 7, 34); hg.addColorStop(0, "rgba(255,170,80,0.40)"); hg.addColorStop(0.35, "rgba(255,130,50,0.12)"); hg.addColorStop(1, "rgba(255,120,40,0)"); g.fillStyle = hg; g.fillRect(fx - 34, fy2 - 41, 68, 68); g.drawImage(img.flame, (f % 4) * 96, Math.floor(f / 4) * 176, 96, 176, fx - 6, fy2 - 19, 12, 22); g.restore(); }
    if (FESTIVE) for (let i = 0; i < 9; i++) { const bx = x0 + 18 + i * 43, by = fy + 12, col = [[255, 214, 140], [255, 110, 84], [130, 255, 140], [255, 180, 90]][i % 4]; g.save(); g.fillStyle = "#1d2a1c"; g.fillRect(bx - 1.6, by - 6, 3.2, 4); g.globalCompositeOperation = "lighter"; const s = g.createRadialGradient(bx, by, 0, bx, by, 13); s.addColorStop(0, rgb(mix(col, [255, 255, 255], 0.7))); s.addColorStop(0.22, rgb(col, 0.9)); s.addColorStop(0.4, rgb(col, 0.25)); s.addColorStop(1, rgb(col, 0)); g.fillStyle = s; g.fillRect(bx - 13, by - 13, 26, 26); g.restore(); }
    // The bursts burn between the wall and the books: drawn into the back of this compartment.
    if (bursts.length) { const [m, k] = canvas(W, H); k.save(); k.beginPath(); k.rect(x0, y0, wide, ROW); k.clip(); poly(k, K); k.clip(); for (const b of bursts) burst(k, b, T - b.at); k.restore(); k.globalCompositeOperation = "destination-out"; k.fillStyle = "#000"; for (const b of books) turned(b, () => { k.fillRect(b.x, foot - b.h, b.w, b.h); const yt = foot - b.h, l = b.x, r = b.x + b.w, sx = (l + r) / 2 < EYE.x ? r : l; poly(k, [[sx, yt], [sx, foot], deep(sx, foot), deep(sx, yt)]); k.fill(); if (yt > EYE.y) { poly(k, [[l, yt], [r, yt], deep(r, yt), deep(l, yt)]); k.fill(); } }, k); for (const o of things) { const i = ORN[o.name]; k.drawImage(img[`${o.name}-room`], o.x + i.at[0], foot - i.box[1] + i.at[1], ...i.size); } g.save(); g.globalCompositeOperation = "lighter"; g.drawImage(m, 0, 0, W, H); g.restore(); }
  });
  // ---- crown and the outer sides
  const bottom = TOP + rows.length * (ROW + BOARD);
  for (const [sx, a, from] of [[6, 0.02, 0], [W - 6 - SIDE, 0.14, 96]]) { g.drawImage(timber("timber-panels"), from + 20, 60, SIDE * 3, Math.min(1980, (bottom - TOP) * 2.4), sx, TOP, SIDE, bottom - TOP + 18); g.fillStyle = lin(g, sx, 0, sx + SIDE, 0, [[0, "rgba(255,240,215,0.30)"], [0.08, `rgba(0,0,0,${a})`], [0.85, `rgba(0,0,0,${a + 0.05})`], [1, "rgba(0,0,0,0.45)"]]); g.fillRect(sx, TOP, SIDE, bottom - TOP + 18); if (VEIL) { g.fillStyle = `rgba(6,7,16,${VEIL})`; g.fillRect(sx, TOP, SIDE, bottom - TOP + 18); } }
  g.drawImage(timber("timber-boards"), 0, 0, W * 3, 48, 1, TOP - 14, W - 2, 14); g.fillStyle = lin(g, 0, TOP - 14, 0, TOP, [[0, "rgba(255,242,220,0.4)"], [0.2, "rgba(0,0,0,0)"], [1, "rgba(0,0,0,0.42)"]]); g.fillRect(1, TOP - 14, W - 2, 14); if (VEIL) { g.fillStyle = `rgba(6,7,16,${VEIL})`; g.fillRect(1, TOP - 14, W - 2, 14); }
  document.title = "ready";
}
main().catch((e) => { document.title = "failed " + (e.stack || e); });
