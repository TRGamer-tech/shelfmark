"use client";

import { useSyncExternalStore } from "react";

const size = () => `${document.documentElement.clientWidth} ${window.innerHeight}`;

/** How wide and how high the window is, for furniture that goes on down to its foot. */
export function useWindowSize(): [number, number] {
  const now = useSyncExternalStore(
    (changed) => {
      window.addEventListener("resize", changed);
      return () => window.removeEventListener("resize", changed);
    },
    size,
    () => "360 780",
  );
  const [wide, high] = now.split(" ").map(Number);
  return [wide, high];
}
