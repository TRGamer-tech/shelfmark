"use client";

// Choosing several books on the shelf (lib/several.ts). While it goes on, a tap on a book chooses
// it or lets it go, wherever it stands, and opens nothing.
//
// What is chosen is kept beside React's own state, and every book asks for itself whether it is
// among it. So a tap draws anew what it changes, that book on each of its shelves, and never the
// whole library.

import { createContext, useCallback, useContext, useState, useSyncExternalStore } from "react";
import type { ReactNode } from "react";
import type { Chosen } from "@/lib/several";
import { toggled } from "@/lib/several";
import { Icon } from "./icons";

class Choosing {
  /** Null while nobody is choosing. */
  private chosen: Chosen | null = null;
  private readonly listeners = new Set<() => void>();

  readonly subscribe = (listener: () => void): (() => void) => {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  };
  readonly get = (): Chosen | null => this.chosen;

  set(chosen: Chosen | null): void {
    if (chosen === this.chosen) return;
    this.chosen = chosen;
    this.listeners.forEach((tell) => tell());
  }

  toggle(bookId: number): void {
    if (this.chosen) this.set(toggled(this.chosen, bookId));
  }
}

const Context = createContext<Choosing | null>(null);

/** Keeps what is chosen on the shelves in it. On shelves outside of one nothing can be chosen. */
export function ChoosingShelves({ children }: { children: ReactNode }) {
  const [choosing] = useState(() => new Choosing());
  return <Context.Provider value={choosing}>{children}</Context.Provider>;
}

const never = () => () => undefined;
const unknown = () => undefined;

/** Reads something out of what is chosen. The component is drawn anew only when that comes out different: [read] gives back plain values. */
function useChoice<T extends string | boolean | undefined>(read: (chosen: Chosen | null) => T): T | undefined {
  const choosing = useContext(Context);
  return useSyncExternalStore<T | undefined>(choosing?.subscribe ?? never, choosing ? () => read(choosing.get()) : unknown, unknown);
}

const nobody: Chosen = new Set();

/** Says which books are chosen, all at once. With null nobody is choosing any more. */
export function useChoose(): (chosen: Chosen | null) => void {
  const choosing = useContext(Context);
  return useCallback((chosen: Chosen | null) => choosing?.set(chosen), [choosing]);
}

/** The books that are chosen, for the bars around the shelf: whoever asks is drawn anew with every tap. */
export function useAllChosen(): Chosen {
  const choosing = useContext(Context);
  return useSyncExternalStore(choosing?.subscribe ?? never, () => choosing?.get() ?? nobody, () => nobody);
}

/** Whether books are being chosen. */
export const useSelecting = (): boolean => useChoice((chosen) => chosen !== null) ?? false;

/** The places of those that are chosen among [keys], the ids of the books in a row: "2 5". */
export const useChosenAmong = (keys: readonly (number | null)[]): string => useChoice((chosen) => (chosen ? keys.flatMap((key, at) => (key !== null && chosen.has(key) ? [at] : [])).join(" ") : "")) ?? "";

/**
 * A book on the shelf while books are being chosen: whether it is chosen, and what makes a link to
 * its page a box to tick, for the finger, the keyboard and whoever hears the page. Without that
 * ([box] is null) it is the link it always is.
 */
export function useChosen(bookId: number) {
  const choosing = useContext(Context);
  const chosen = useChoice((all) => all?.has(bookId));
  if (!choosing || chosen === undefined) return { chosen: false, box: null };
  const choose = (event: React.SyntheticEvent) => {
    event.preventDefault();
    choosing.toggle(bookId);
  };
  return {
    chosen,
    box: {
      role: "checkbox",
      "aria-checked": chosen,
      draggable: false,
      onClick: choose,
      // A box is ticked with the space bar. Enter does it as well, by the click it makes on a link.
      onKeyDown: (event: React.KeyboardEvent) => {
        if (event.key === " ") choose(event);
      },
      // A finger that rests on it opens nothing either, not the menu a phone has for links.
      onContextMenu: (event: React.MouseEvent) => event.preventDefault(),
    },
  };
}

/** The round mark of a chosen book. The book itself says that it is chosen, the mark is only seen. */
export function ChosenMark({ bookId }: { bookId: number }) {
  return (
    <span className="chosen-mark" aria-hidden="true" data-testid={`chosen_${bookId}`}>
      <Icon name="check" size={16} />
    </span>
  );
}
