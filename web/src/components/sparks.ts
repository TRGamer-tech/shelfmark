"use client";

import { mixed, shows, starsOf, trail } from "@/lib/fireworks";
import type { ShellName, Triple } from "@/lib/light";
import { SHELLS, glow } from "@/lib/light";

const css = (colour: Triple, alpha: number) => `rgba(${colour.map((v) => Math.round(v)).join(", ")}, ${alpha.toFixed(4)})`;

/**
 * Draws a burst that stands still, t seconds after it began, its middle at (x, y): smoke lit from
 * inside, and all pieces of its trails that are of one age in one call, a thin bright line and for
 * the youngest a wide faint one (tools/render/reference/scene.js). One that moves is drawn by the
 * scene (scene.ts), with the same numbers.
 */
export function drawBurst(context: CanvasRenderingContext2D, name: ShellName, seed: number, x: number, y: number, t: number): void {
  const shell = SHELLS[name];
  const stars = starsOf(shell, seed).filter((star) => shows(star, t));
  context.save();
  context.globalCompositeOperation = "lighter";
  context.lineCap = "round";
  const haze = 0.16 * glow(shell, t);
  const reach = 60 + 26 * t;
  const smoke = context.createRadialGradient(x, y + 14 * t, 0, x, y + 14 * t, reach);
  smoke.addColorStop(0, css(mixed(shell.from, shell.to, 0.5), haze));
  smoke.addColorStop(0.6, css(shell.to, haze * 0.35));
  smoke.addColorStop(1, css(shell.to, 0));
  context.fillStyle = smoke;
  context.fillRect(x - reach, y + 14 * t - reach, 2 * reach, 2 * reach);
  for (const { from, to, colour, alpha, width } of trail(name, t)) {
    context.strokeStyle = css(colour, alpha);
    context.lineWidth = width;
    context.beginPath();
    for (const { vx, vy } of stars) {
      context.moveTo(x + vx * from.flown, y + vy * from.flown + from.fallen);
      context.lineTo(x + vx * to.flown, y + vy * to.flown + to.fallen);
    }
    context.stroke();
  }
  context.restore();
}
