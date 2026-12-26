"use client";

import { useCallback, useSyncExternalStore } from "react";

/** From this width on papers lie in two columns: there the card index has room for its five names as well. */
const TWO = 840;

/** How many columns of paper lie beside each other: one on a phone, two in a wide window, and three from [third] on. */
export function useColumns(third: number): 1 | 2 | 3 {
  const watch = useCallback(
    (changed: () => void) => {
      const queries = [TWO, third].map((width) => window.matchMedia(`(min-width: ${width}px)`));
      for (const query of queries) query.addEventListener("change", changed);
      return () => {
        for (const query of queries) query.removeEventListener("change", changed);
      };
    },
    [third],
  );
  return useSyncExternalStore(
    watch,
    () => (window.matchMedia(`(min-width: ${third}px)`).matches ? 3 : window.matchMedia(`(min-width: ${TWO}px)`).matches ? 2 : 1),
    () => 1,
  );
}
