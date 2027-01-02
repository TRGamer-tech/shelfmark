"use client";

// A page with a form on it is not left with something written and not saved, unless the reader says so: not by a
// link on it, not by Back, and not by closing the window. In a dialog the dialog itself asks (paper/slips.tsx).

import { useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import type { ReactNode } from "react";
import { useAsked, useHeldBack } from "./asking";
import { DiscardQuestion } from "./paper/slips";

/** What happens after the answer. [stay] is done as well when the reader goes on writing. */
interface Asked {
  go: () => void;
  stay?: () => void;
}

/**
 * Asks before the page is left while it is [dirty]. Once something was written the page has one more step in the
 * history of the browser, so that Back takes that one and the form is still there to ask. [home] is where the page
 * leads to when there is nothing behind it. Whoever has saved leaves with [leave], which takes that step away first and
 * asks nothing. [question] belongs somewhere on the page.
 */
export function useUnsaved(dirty: boolean, home: string): { leave: (then: () => void) => void; question: ReactNode } {
  const router = useRouter();
  const [asked, setAsked] = useState<Asked | null>(null);
  // From the first word on it is watched, also if that is taken back again.
  const [touched, setTouched] = useState(false);
  if (dirty && !touched) setTouched(true);
  const now = useRef({ dirty, home, router });
  now.current = { dirty, home, router };
  const lift = useRef<(then: () => void) => void>((then) => then());
  // It was saved, or the reader has said that it may go. Then nobody asks a second time, not the browser either.
  const mayGo = useRef(false);
  useAsked(dirty, (go) => setAsked({ go: () => lift.current(go) }), mayGo);
  // While the question is open Back takes nothing away. The step that was put there for it is used up by then.
  useHeldBack(asked !== null, () => undefined, mayGo);

  useEffect(() => {
    if (!touched) return;
    const { history } = window;
    const scrolls = history.scrollRestoration;
    let [placed, free] = [false, false];
    const ask = (next: Asked) => (now.current.dirty ? setAsked(next) : next.go());
    const back = () => {
      placed = false;
      window.removeEventListener("popstate", back);
      const go = () => {
        free = mayGo.current = true;
        history.scrollRestoration = scrolls;
        // In a window of its own there is nothing to go back to.
        if (history.length > 2) history.back();
        else now.current.router.replace(now.current.home);
      };
      ask({ go, stay: place });
    };
    const place = () => {
      if (placed) return;
      placed = true;
      history.scrollRestoration = "manual";
      history.pushState(null, "");
      window.addEventListener("popstate", back);
    };
    lift.current = (then) => {
      free = mayGo.current = true;
      if (!placed) return then();
      placed = false;
      window.removeEventListener("popstate", back);
      // The browser takes the step back in its own time.
      const gone = () => {
        history.scrollRestoration = scrolls;
        then();
      };
      window.addEventListener("popstate", gone, { once: true });
      history.back();
    };
    const clicked = (event: MouseEvent) => {
      if (free || event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      const link = event.target instanceof Element ? event.target.closest<HTMLAnchorElement>("a[href]") : null;
      // One that opens another window takes nothing away here.
      if (!link || (link.target !== "" && link.target !== "_self") || link.hasAttribute("download") || link.getAttribute("href")!.startsWith("#")) return;
      event.preventDefault();
      event.stopPropagation();
      ask({ go: () => lift.current(() => link.click()) });
    };
    place();
    document.addEventListener("click", clicked, true);
    return () => {
      window.removeEventListener("popstate", back);
      document.removeEventListener("click", clicked, true);
      history.scrollRestoration = scrolls;
      lift.current = (then) => then();
    };
  }, [touched]);

  const answer = (what: (() => void) | undefined) => {
    setAsked(null);
    what?.();
  };
  return {
    leave: useCallback((then: () => void) => lift.current(then), []),
    question: asked ? <DiscardQuestion onKeep={() => answer(asked.stay)} onDiscard={() => answer(asked.go)} /> : null,
  };
}
