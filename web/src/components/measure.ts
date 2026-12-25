"use client";

// How long a text is in the bold serif of the spines, for deciding what fits on a spine
// (lib/shelf.ts, spineText). Measured on a canvas, once per text and size. Until the font
// has arrived the measure is that of the font that stands in for it; once it is there every
// spine is measured again (useFontsReady).

import { useSyncExternalStore } from "react";

const FONT = '"Playfair Display", "Iowan Old Style", "Palatino Linotype", Georgia, serif';
const cache = new Map<string, number>();
const listeners = new Set<() => void>();
let context: CanvasRenderingContext2D | null = null;
let version = 0;
/** Whether something was measured before the font had arrived. */
let stale = false;
let listening = false;

/** The length of [text] in bold serif of [size] pixels. */
export function measureSerif(text: string, size: number): number {
  const key = `${size} ${text}`;
  const known = cache.get(key);
  if (known !== undefined) return known;
  context ??= typeof document === "undefined" ? null : document.createElement("canvas").getContext("2d");
  // Without a canvas, a fair guess for this font.
  if (!context) return text.length * size * 0.56;
  const font = `700 ${size}px ${FONT}`;
  if (document.fonts && !document.fonts.check(font, text)) stale = true;
  context.font = font;
  const length = context.measureText(text).width;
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
