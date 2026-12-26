"use client";

import { useCallback, useSyncExternalStore } from "react";

/** From this width on papers lie in two columns: there the card index has room for its five names as well. */
const TWO = 840;

/** From this width on an open book lies there with both its pages (app/paper-pages.css, "the open book"). */
const BOTH = 1100;

/** Whether the window is at least [width] wide. */
function useFrom(width: number): boolean {
  const watch = useCallback(
    (changed: () => void) => {
      const query = window.matchMedia(`(min-width: ${width}px)`);
      query.addEventListener("change", changed);
      return () => query.removeEventListener("change", changed);
    },
    [width],
  );
  return useSyncExternalStore(
    watch,
    () => window.matchMedia(`(min-width: ${width}px)`).matches,
    () => false,
  );
}

/** How many columns of paper lie beside each other: one on a phone, two in a wide window, and three from [third] on. */
export function useColumns(third: number): 1 | 2 | 3 {
  const [two, three] = [useFrom(TWO), useFrom(third)];
  return three ? 3 : two ? 2 : 1;
}

/** Whether both pages of an open book are there to be read. */
export const useBothPages = (): boolean => useFrom(BOTH);
