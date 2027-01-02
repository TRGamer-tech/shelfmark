"use client";

// Who has to be asked before this page goes: the form or the dialog in which something is written and not saved. A tap on a link
// is caught where it happens (unsaved.tsx). Everything else that leads away comes past here.

import { useEffect, useRef } from "react";
import type { RefObject } from "react";

/** Does [go], or asks first. */
type Asker = (go: () => void) => void;

/** The one that was opened last stands last, a dialog over its page. */
const askers: Asker[] = [];

/** Goes somewhere for another reason than a tap on the page, a notification that was clicked for instance. */
export function leaveFor(go: () => void): void {
  const last = askers.at(-1);
  if (last) last(go);
  else go();
}

/** The part of the Navigation API that is used here. An older browser does not have it, and its Back is not held up. */
interface Navigation {
  addEventListener(type: "navigate", listener: (event: NavigateEvent) => void): void;
  removeEventListener(type: "navigate", listener: (event: NavigateEvent) => void): void;
}
interface NavigateEvent extends Event {
  navigationType: "push" | "replace" | "reload" | "traverse";
}

/** While [held], Back and Forward of the browser stay on this page, and [onTry] hears of it. Not any more once it [mayGo]. */
export function useHeldBack(held: boolean, onTry: () => void, mayGo?: RefObject<boolean>): void {
  const tried = useRef(onTry);
  tried.current = onTry;
  useEffect(() => {
    const navigation = (window as { navigation?: Navigation }).navigation;
    if (!held || !navigation) return;
    const hold = (event: NavigateEvent) => {
      if (mayGo?.current || event.navigationType !== "traverse" || !event.cancelable) return;
      event.preventDefault();
      tried.current();
    };
    navigation.addEventListener("navigate", hold);
    return () => navigation.removeEventListener("navigate", hold);
  }, [held, mayGo]);
}

/** While [dirty] nothing takes the page away unasked: [asker] is asked by whatever leads away from it, and the browser asks by itself before the window is closed, unless it [mayGo]. */
export function useAsked(dirty: boolean, asker: Asker, mayGo?: RefObject<boolean>): void {
  const latest = useRef(asker);
  latest.current = asker;
  useEffect(() => {
    if (!dirty) return;
    const ask: Asker = (go) => latest.current(go);
    const warn = (event: BeforeUnloadEvent) => {
      if (!mayGo?.current) event.preventDefault();
    };
    askers.push(ask);
    window.addEventListener("beforeunload", warn);
    return () => {
      askers.splice(askers.indexOf(ask), 1);
      window.removeEventListener("beforeunload", warn);
    };
  }, [dirty, mayGo]);
}
