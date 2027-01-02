"use client";

// What a page had open (the words of a search, a part of a book) is kept with its step in the history of the browser. So
// Back finds it as it was left, while a tab of the card index begins anew. The address stays as it is.

/** What was kept under this [name] with the step the page stands on. Undefined where nothing was. */
export function keptHere(name: string): unknown {
  return typeof window === "undefined" ? undefined : (window.history.state as Record<string, unknown> | null)?.[name];
}

/** Keeps something short with that step. */
export function keepHere(name: string, value: string): void {
  const state = window.history.state as Record<string, unknown> | null;
  if ((state?.[name] ?? "") === value) return;
  try {
    window.history.replaceState({ ...state, [name]: value }, "");
  } catch {
    // Some browsers allow it only so often in half a minute. Then the next one is kept.
  }
}
