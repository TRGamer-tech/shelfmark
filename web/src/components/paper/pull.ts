"use client";

// A finger, or a mouse, that pulls a card up and down. While it does nothing is rendered: the card writes its
// own place.

import { useEffect, useRef } from "react";

/** A finger faster than this, in pixels a second, throws the card. */
export const THROWN = 500;
/** So many pixels a finger may stray before it is pulling. */
const SLACK = 5;

interface Pulling {
  /** It has begun. Said with false, this pull is not for the card. */
  begin?: (by: number) => boolean | void;
  /** So far, in pixels, down is more. */
  move: (by: number) => void;
  /** It is let go, at this speed in pixels a second, or taken away by the browser (null). */
  end: (by: number, speed: number | null) => void;
}

/** What a card is pulled by. [fingers] only: with a mouse one selects words there. */
export function usePull(pulling: Pulling, fingers = false) {
  const latest = useRef(pulling);
  latest.current = pulling;
  /** Lets go of what is being pulled, where it goes away meanwhile. */
  const letGo = useRef<(() => void) | null>(null);
  const ended = useRef(-1000);
  useEffect(() => () => letGo.current?.(), []);

  const onPointerDown = (event: Pick<PointerEvent, "button" | "pointerId" | "pointerType" | "clientX" | "clientY" | "timeStamp">) => {
    if (event.button !== 0 || letGo.current || (fingers && event.pointerType === "mouse")) return;
    const { pointerId, clientY: from, clientX: side } = event;
    let pulled = false;
    let trail: [number, number][] = [[event.timeStamp, from]];
    const move = (now: PointerEvent) => {
      if (now.pointerId !== pointerId) return;
      const by = now.clientY - from;
      if (!pulled) {
        if (Math.abs(by) < SLACK) return;
        // Sideways it is something else.
        if (Math.abs(now.clientX - side) > Math.abs(by) || latest.current.begin?.(by) === false) return void letGo.current?.();
        pulled = true;
      }
      trail = [...trail.filter(([time]) => now.timeStamp - time < 100), [now.timeStamp, now.clientY]];
      latest.current.move(by);
    };
    const up = (now: PointerEvent) => {
      if (now.pointerId !== pointerId) return;
      letGo.current?.();
      if (!pulled) return;
      ended.current = now.timeStamp;
      const [time, y] = trail[0];
      latest.current.end(now.clientY - from, now.type === "pointercancel" ? null : ((now.clientY - y) / Math.max(1, now.timeStamp - time)) * 1000);
    };
    // A quick hand is off the tab before the card has followed it.
    window.addEventListener("pointermove", move);
    window.addEventListener("pointerup", up);
    window.addEventListener("pointercancel", up);
    letGo.current = () => {
      window.removeEventListener("pointermove", move);
      window.removeEventListener("pointerup", up);
      window.removeEventListener("pointercancel", up);
      letGo.current = null;
    };
  };

  return {
    onPointerDown,
    /** The click that ends a pull is none. */
    wasPull: (event: { timeStamp: number }) => event.timeStamp - ended.current < 100,
  };
}
