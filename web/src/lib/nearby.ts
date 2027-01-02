// What of a long page is drawn: what is on the screen, and a good way around it. All else is only as high as it will be
// (components/nearby.tsx). Lengths are in pixels from the top of the whole, distances around the screen in screens.

export interface Range {
  from: number;
  to: number;
}

/** So far around the screen everything is there in the same frame the page gets to it. */
const AT_ONCE = 0.5;
/** So far it is drawn in the end, a little in every frame. Who scrolls comes to nothing that is not there yet. */
const AROUND = 2;
/** And so far away it is let go again: further than that, so that nobody who goes up and down a little has it drawn again and again. */
const AWAY = 3.5;

/**
 * What is to be drawn next around the [screen], when [now] is drawn already: at most [step] more at either end. Gives back
 * the same range once nothing is missing any more. A page that jumped somewhere else begins anew there.
 */
export function nextRange(now: Range | null, screen: Range, step: number): Range {
  const high = screen.to - screen.from;
  const around = (screens: number): Range => ({ from: screen.from - screens * high, to: screen.to + screens * high });
  const [least, most, last] = [around(AT_ONCE), around(AROUND), around(AWAY)];
  if (!now || now.to < least.from || now.from > least.to) return least;
  const from = now.from > most.from ? Math.max(most.from, Math.min(least.from, now.from - step)) : Math.max(last.from, now.from);
  const to = now.to < most.to ? Math.min(most.to, Math.max(least.to, now.to + step)) : Math.min(last.to, now.to);
  return from === now.from && to === now.to ? now : { from, to };
}
