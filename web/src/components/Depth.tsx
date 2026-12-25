"use client";

// The bookcase seen from where the reader stands, while the library scrolls (globals.css, "the
// bookcase in perspective" and "the wall"; lib/wood.ts, DEPTH). The eye is at the vertical
// middle of the visible shelf area: every board, the crown and the plinth gets its depth --d
// from it, and the wall moves a little slower than the page. Only custom properties are
// written, once a frame and only where they change, so that nothing is laid out anew: where
// the boards are is measured when the page changes, not while it scrolls.
//
// Only on a lively shelf where the system asks for no less movement. Otherwise nothing of it
// runs: every board is seen at DEPTH.still, as the stylesheet has it, and the wall is the
// background of the page.

import { useEffect } from "react";
import { WALL_DRIFT, depthOf } from "@/lib/wood";

interface Board {
  element: HTMLElement;
  /** The middle of its front face, in the coordinates of the document; null for the plinth, which only shows the board above it. */
  face: number | null;
}

/** Writes [value] as [name] on [element], unless that is what it holds already. */
function write(element: HTMLElement, name: string, value: string) {
  if (element.style.getPropertyValue(name) !== value) element.style.setProperty(name, value);
}

const NAMES = ["--d", "--d-up", "--wall-shift", "--wall-wrap", "--wall-height"];

export function useBookcaseDepth(active: boolean): void {
  useEffect(() => {
    if (!active) return;
    let frame = 0;
    let measured = false;
    let cases: Board[][] = [];
    let layers: HTMLElement[] = [];
    let top = 0;
    let bottom = window.innerHeight;

    /** Where the boards stand in the page, and how large the visible shelf area is. */
    const measure = () => {
      const scrolled = window.scrollY;
      layers = Array.from(document.querySelectorAll<HTMLElement>(".shelf-wall, .snow-wall, .fireworks"));
      const area = document.querySelector<HTMLElement>(".shelf-wall")?.getBoundingClientRect();
      top = area ? area.top : 0;
      bottom = area && area.height > 0 ? area.bottom : window.innerHeight;
      cases = Array.from(document.querySelectorAll<HTMLElement>(".bookcase .case")).map((one) => {
        const boards: Board[] = [];
        const crown = one.querySelector<HTMLElement>(".case-crown");
        if (crown) {
          const box = crown.getBoundingClientRect();
          boards.push({ element: crown, face: box.top + box.height / 2 + scrolled });
        }
        for (const room of one.querySelectorAll<HTMLElement>(".compartment")) {
          // The front face of its board is the last 16 pixels of it.
          boards.push({ element: room, face: room.getBoundingClientRect().bottom - 8 + scrolled });
        }
        const plinth = one.querySelector<HTMLElement>(".case-plinth");
        if (plinth) boards.push({ element: plinth, face: null });
        return boards;
      });
      measured = true;
    };

    const paint = () => {
      frame = 0;
      // A change that nothing announced (a picture that arrived above the bookcase, say) moves
      // the boards: one of them tells, and then all are measured again.
      const first = cases[0]?.[1];
      if (measured && first?.face != null && Math.abs(first.element.getBoundingClientRect().bottom - 8 + window.scrollY - first.face) > 1) measured = false;
      if (!measured) measure();
      const scrolled = window.scrollY;
      const height = bottom - top;
      // The wall, a little slower than the page; snow and fireworks with it, within one wall's height.
      const shift = scrolled * WALL_DRIFT;
      for (const layer of layers) {
        write(layer, "--wall-shift", `${shift.toFixed(1)}px`);
        write(layer, "--wall-wrap", `${(height > 0 ? shift % height : 0).toFixed(1)}px`);
        write(layer, "--wall-height", `${Math.round(height)}px`);
      }
      // Each board from the eye, and the board above each compartment as well.
      for (const boards of cases) {
        let above: string | null = null;
        for (const board of boards) {
          if (above !== null) write(board.element, "--d-up", above);
          if (board.face === null) continue;
          const d = depthOf(board.face - scrolled, top, bottom).toFixed(3);
          write(board.element, "--d", d);
          above = d;
        }
      }
    };

    const schedule = () => {
      if (frame === 0) frame = requestAnimationFrame(paint);
    };
    const remeasure = () => {
      measured = false;
      schedule();
    };

    window.addEventListener("scroll", schedule, { passive: true });
    window.addEventListener("resize", remeasure);
    // Books added or turned, a view changed, pictures and fonts that arrive: the boards move.
    const resized = new ResizeObserver(remeasure);
    resized.observe(document.body);
    const changed = new MutationObserver((records) => {
      if (records.some((record) => !(record.target instanceof Element && record.target.closest(".fireworks, .snow")))) remeasure();
    });
    changed.observe(document.body, { childList: true, subtree: true });
    remeasure();

    return () => {
      window.removeEventListener("scroll", schedule);
      window.removeEventListener("resize", remeasure);
      resized.disconnect();
      changed.disconnect();
      if (frame !== 0) cancelAnimationFrame(frame);
      // Back to the bookcase seen a little from above, and the wall with the page.
      for (const element of document.querySelectorAll<HTMLElement>(".case-crown, .compartment, .case-plinth, .shelf-wall, .snow-wall, .fireworks")) {
        for (const name of NAMES) element.style.removeProperty(name);
      }
    };
  }, [active]);
}
