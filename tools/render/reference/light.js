// The light of the shelf: pure functions, no drawing. Both clients port these and test against
// light-cases.json. Lengths in dp. x to the right, y down, z towards the viewer; z = 0 is the
// front of the bookcase, the wall behind it is z = -186.
"use strict";
const LIGHT = (() => {
  const CASE = 186, EYE_AWAY = 1192, SET = 18, BOOK = 97;      // depth of the case; the eye; books stand 18 back and are 97 deep
  const G = 2.2, CEILING = 0.74;
  // Seen from the eye, something at depth z shrinks towards the eye point by this factor.
  const scale = (z) => EYE_AWAY / (EYE_AWAY - z);
  const project = (eye, x, y, z) => { const s = scale(z); return [eye.x + (x - eye.x) * s, eye.y + (y - eye.y) * s]; };
  const falloff = (r, far) => Math.pow(1 + (r / far) * (r / far), -1.5);
  const gain = (l) => Math.min(CEILING, 1 - 1 / (1 + G * Math.max(0, l)));

  // One point of a surface under one light: p place, n unit normal, shine 0..1, light {x,y,z,far}.
  // Gives how much of the light comes back dull (coloured by the surface) and as a glint.
  function at(px, py, pz, nx, ny, nz, shine, li, eye, out) {
    let lx = li.x - px, ly = li.y - py, lz = li.z - pz; const r = Math.sqrt(lx * lx + ly * ly + lz * lz) || 1e-3; lx /= r; ly /= r; lz /= r;
    const f = Math.pow(1 + (r / li.far) * (r / li.far), -1.5), d = nx * lx + ny * ly + nz * lz;
    let ex = eye.x - px, ey = eye.y - py, ez = EYE_AWAY - pz; const e = Math.sqrt(ex * ex + ey * ey + ez * ez); ex /= e; ey /= e; ez /= e;
    let hx = lx + ex, hy = ly + ey, hz = lz + ez; const h = Math.sqrt(hx * hx + hy * hy + hz * hz) || 1e-3;
    const s = Math.max(0, (nx * hx + ny * hy + nz * hz) / h);
    out.dull = Math.max(0, (d + 0.06) / 1.06) * f;
    out.glint = d > 0 ? shine * shine * Math.pow(s, 6 + 70 * shine) * f * 2.2 : 0;
    return out;
  }

  // The outline of the part of the wall a light sees over the items beside it.
  function sees(light, items, left, right, ceiling, foot) {
    const side = (dir) => {
      const edge = dir < 0 ? left : right; let steep = -Infinity; const pts = [];
      const near = items.filter((i) => dir < 0 ? i.x + i.w <= light.x + 1 : i.x >= light.x - 1).sort((a, b) => dir * (a.x - b.x));
      if (!near.length) return [[edge, foot], [edge, ceiling]];
      pts.push([dir < 0 ? near[0].x + near[0].w : near[0].x, foot]);
      for (const it of near) {
        const a = dir < 0 ? it.x + it.w : it.x, b = dir < 0 ? it.x : it.x + it.w, top = foot - it.h;
        for (const ex of [a, b]) { const m = (light.y - top) / Math.max(1, Math.abs(ex - light.x)); if (m > steep) { steep = m; pts.push([ex, top]); } }
      }
      const y = light.y - steep * Math.abs(edge - light.x);
      if (y < ceiling) pts.push([light.x + dir * (light.y - ceiling) / steep, ceiling]); else pts.push([edge, y], [edge, ceiling]);
      return pts;
    };
    return [...side(-1), ...side(1).reverse()];
  }

  // Shadows on the floor, seen from above: x and depth (0 the front edge). Each box {x0,x1,d0,d1}
  // throws the quads that its four sides cut out of the light at (x, d), `far` dp long.
  function shadows(light, boxes, far = 700) {
    const out = [];
    for (const b of boxes) {
      const c = [[b.x0, b.d0], [b.x1, b.d0], [b.x1, b.d1], [b.x0, b.d1]];
      for (let i = 0; i < 4; i++) {
        const p = c[i], q = c[(i + 1) % 4], away = ([x, d]) => { const dx = x - light.x, dd = d - light.d, l = Math.hypot(dx, dd) || 1; return [x + dx / l * far, d + dd / l * far]; };
        out.push([p, q, away(q), away(p)]);
      }
      out.push(c);
    }
    return out;
  }

  // ---- fireworks
  const SHELLS = {
    willow: { stars: 84, speed: 205, drag: 1.75, fall: 62, burn: 3.4, tail: 1.05, seg: 12, from: [255, 226, 160], to: [232, 128, 40], width: 1.15, spread: 0.10 },
    peony: { stars: 110, speed: 330, drag: 2.7, fall: 46, burn: 1.7, tail: 0.20, seg: 4, from: [255, 246, 238], to: [255, 52, 62], width: 1.7, spread: 0.05 },
    crown: { stars: 90, speed: 300, drag: 2.35, fall: 50, burn: 2.3, tail: 0.50, seg: 8, from: [240, 248, 255], to: [96, 170, 255], width: 1.3, spread: 0.06 },
  };
  const glow = (sh, t) => t < 0 ? 0 : Math.min(1, t / 0.09) * (0.45 * Math.exp(-t * 7) + 0.55 * Math.pow(Math.max(0, 1 - t / sh.burn), 1.35));
  const tint = (sh) => sh.from.map((v, i) => (v * 0.45 + sh.to[i] * 0.55) / 255);
  // The place of a star t seconds after the burst, relative to its centre.
  const star = (sh, vx, vy, t) => { const e = (1 - Math.exp(-sh.drag * t)) / sh.drag; return [vx * e, vy * e + 1.9 * sh.fall * (t - e) / sh.drag]; };

  return { CASE, EYE_AWAY, SET, BOOK, G, CEILING, scale, project, falloff, gain, at, sees, shadows, SHELLS, glow, tint, star };
})();
if (typeof module !== "undefined") module.exports = LIGHT;
