"use client";

// How long a text is in the two fonts of a spine, for deciding what fits on it (lib/shelf.ts,
// spineText). Measured on a canvas, once per text and size. Until the fonts have arrived the
// measure is that of the fonts that stand in for them; once they are there every spine is measured
// again (useFontsReady).

import { useSyncExternalStore } from "react";
import type { SpineFont } from "@/lib/shelf";

const FONTS: Record<SpineFont, { weight: number; family: string; guess: number }> = {
  title: { weight: 700, family: '"Playfair Display", "Iowan Old Style", "Palatino Linotype", Georgia, serif', guess: 0.56 },
  author: { weight: 400, family: '"Lato", "Segoe UI", system-ui, -apple-system, "Helvetica Neue", Arial, sans-serif', guess: 0.5 },
};
const cache = new Map<string, number>();
const listeners = new Set<() => void>();
let context: CanvasRenderingContext2D | null = null;
let version = 0;
/** Whether something was measured before the fonts had arrived. */
let stale = false;
let listening = false;

/** The length of [text] in one of the fonts of a spine at [size] pixels. */
export function measureSpine(text: string, size: number, font: SpineFont): number {
  const key = `${font} ${size} ${text}`;
  const known = cache.get(key);
  if (known !== undefined) return known;
  const { weight, family, guess } = FONTS[font];
  context ??= typeof document === "undefined" ? null : document.createElement("canvas").getContext("2d");
  // Without a canvas, a fair guess for this font.
  if (!context) return text.length * size * guess;
  // Measured large and once: letters are as wide as their size, and every size asks for the same text.
  const large = `${weight} 100px ${family}`;
  if (document.fonts && !document.fonts.check(large, text)) {
    stale = true;
    // Words on a canvas do not fetch a font by themselves, and a spine is only drawn once it is measured.
    void document.fonts.load(large, text).catch(() => undefined);
  }
  const all = `${font} ${text}`;
  let whole = cache.get(all);
  if (whole === undefined) {
    context.font = large;
    whole = context.measureText(text).width / 100;
    cache.set(all, whole);
  }
  const length = whole * size;
  cache.set(key, length);
  return length;
}
/** Once fonts have arrived, what was measured in the font that stood in for them is measured again. */
function arrived() {
  if (!stale) return;
  stale = false;
  cache.clear();
  version++;
  for (const listener of listeners) listener();
}

function subscribe(changed: () => void): () => void {
  listeners.add(changed);
  if (!listening && typeof document !== "undefined" && document.fonts) {
    listening = true;
    document.fonts.addEventListener("loadingdone", arrived);
    // Fonts that arrived between the first measure and the first listener.
    void document.fonts.ready.then(arrived);
  }
  return () => {
    listeners.delete(changed);
  };
}

/** A number that changes whenever fonts have arrived, so that what was measured before is measured again. */
export function useFontsReady(): number {
  return useSyncExternalStore(
    subscribe,
    () => version,
    () => 0,
  );
}
