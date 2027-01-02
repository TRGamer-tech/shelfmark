"use client";

// The way around (tools/render/reference/PAGES.md, sections 1 to 3 and 8). No page has a bar. Five index cards
// stand in a box at the lower edge, and the card of the open page can be pulled up: on it stands what the bars
// used to hold. A page behind one of the five has a ribbon in its place, and in a wide window the box as well.
// The page itself lies on the desk or hangs on the wall.

import Link from "next/link";
import { Fragment, createContext, useCallback, useContext, useEffect, useId, useLayoutEffect, useMemo, useRef, useState, useSyncExternalStore } from "react";
import type { AnchorHTMLAttributes, ButtonHTMLAttributes, CSSProperties, HTMLAttributes, InputHTMLAttributes, ReactNode, RefObject } from "react";
import { createPortal, flushSync } from "react-dom";
import type { IndexColour } from "@/lib/paper";
import { KEEP } from "@/lib/paper";
import type { IconName } from "../icons";
import { Icon } from "../icons";
import { useI18n } from "../i18n";
import { usePageTitle } from "../pageTitle";
import type { TypeProps } from "./light";
import { Fitted, SmallHeading } from "./light";
import { Press, Ribbon } from "./press";
import type { Pressable } from "./press";
import { THROWN, usePull } from "./pull";

/** From this width on the card index stands on every page, with the names of all five. */
export const WIDE = "(min-width: 840px)";

export function useWide(): boolean {
  return useSyncExternalStore(
    (changed) => {
      const query = window.matchMedia(WIDE);
      query.addEventListener("change", changed);
      return () => query.removeEventListener("change", changed);
    },
    () => window.matchMedia(WIDE).matches,
    () => false,
  );
}

// ---- the card index ----

export interface IndexTab {
  key: string;
  href: string;
  icon: IconName;
  label: string;
  colour: IndexColour;
  /** What waits there, on a small flag: how many, and in words for those who cannot see it. */
  flag?: { count: number; label: string; icon?: IconName; testId?: string } | null;
  testId?: string;
}

/** A small paper flag at the upper right corner of a tab, or of a leather label: so many wait there. [label] says it in words. */
export function IndexFlag({ count, label, icon, testId }: NonNullable<IndexTab["flag"]>) {
  return (
    <>
      <span className="index-flag" aria-hidden="true" title={label} data-testid={testId}>
        {icon ? <Icon name={icon} size={11} /> : null}
        {count}
      </span>
      <span className="sr-only">{label}</span>
    </>
  );
}

/** What a page lays into the index. */
interface Laid {
  label?: string;
  icon?: IconName;
  colour?: IndexColour;
  standing: boolean;
  onEnd?: () => void;
  endLabel?: string;
  testId?: string;
}

interface IndexCardHandle {
  up: boolean;
  /** Pushes it back. What is to happen once it is out of the history of the browser can be handed over, for something that goes on there as well. Where no card is up, or one that has to stand, it happens at once. */
  push: (then?: () => void) => void;
}

interface Index extends IndexCardHandle {
  /** Where the page puts what stands on its card. Null while nothing is there to be seen. */
  slot: HTMLElement | null;
  lay: (card: RefObject<Laid>, key: string) => () => void;
}

const IndexContext = createContext<Index>({ slot: null, up: false, lay: () => () => undefined, push: (then) => then?.() });

/** The card a page has pulled up. */
export function useIndexCard(): IndexCardHandle {
  const { up, push } = useContext(IndexContext);
  return { up, push };
}

export interface CardIndexProps {
  tabs: IndexTab[];
  /** The tab of the open page, or of the one it stands behind. */
  current: string | null;
  /** The open page stands behind one of the five: it has a ribbon, and on a phone no index. */
  behind?: boolean;
  /** What it is called to a screen reader. */
  label: string;
  /** A strip of paper behind the tabs: the book that is being timed (TimedStrip). Where there is no index it lies at the lower edge. */
  strip?: ReactNode;
  /** The card of the open page looks out of the box for a moment, so that people find it. */
  peeps?: boolean;
  /** The pages. */
  children: ReactNode;
}

/** So much of a card stands behind the edges of the others and the rim of the box. */
const BEHIND = 20;
/** The upper edge of the open tab is so far above the lower edge of the window while its card is down. */
const TAB_TOP = 68;

/** How far a card looks out of the box, how long it takes to come and to go, and how long it stays. */
const PEEP = { high: 40, slide: 300, stay: 900 };

/**
 * The box with the five cards, around the pages. A tap on the tab of the open page or a swipe up from it pulls up
 * its card (IndexCard). It goes back with the same tab, a swipe down, a tap beside it, Back and Escape. The key
 * "/" pulls it up with the cursor in its search line.
 */
export function CardIndex({ tabs, current, behind = false, label, strip, peeps = false, children }: CardIndexProps) {
  const { t } = useI18n();
  const wide = useWide();
  const id = useId();
  const [paper, setPaper] = useState<HTMLElement | null>(null);
  const [laid, setLaid] = useState<{ card: RefObject<Laid>; key: string } | null>(null);
  const [up, setUp] = useState(false);
  /** Whether what stands on the card is there: from the first pull until it is down again. */
  const [shown, setShown] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const tab = useRef<HTMLButtonElement | null>(null);
  const then = useRef<(() => void) | null>(null);
  /** The address the step in the history lies on that the card has while it is up. */
  const step = useRef<string | null>(null);
  /** The step of a card that was put back, for as long as the browser has not taken it out of the history. */
  const leaving = useRef<Promise<void> | null>(null);
  /** Ends a look out of the box that is still going on. */
  const peeping = useRef<(() => void) | null>(null);
  const peeped = useRef(false);

  const card = laid?.card.current ?? null;
  const standing = card?.standing ?? false;

  /** What is true now, for what goes on for longer than a rendering. */
  const latest = useRef<{ go: (to: boolean) => void; up: boolean; standing: boolean }>({ go: () => undefined, up, standing });

  // ---- how it moves ----
  // Only two lengths change: how far the card comes up at most (--rise), and how far it is up (--lift).
  const measure = useCallback(() => {
    const index = root.current;
    if (!index || !paper) return 0;
    const rise = Math.max(0, paper.offsetHeight - BEHIND);
    index.style.setProperty("--rise", `${rise}px`);
    const [on, row] = [tab.current, tab.current?.offsetParent];
    if (on && row instanceof HTMLElement) index.style.setProperty("--tab-at", `${row.offsetLeft + on.offsetLeft + on.offsetWidth / 2}px`);
    const inside = paper.firstElementChild;
    paper.toggleAttribute("data-fits", !inside || inside.scrollHeight <= inside.clientHeight + 1);
    // The page can be scrolled free of a card that stands there, however high it is.
    if (latest.current.standing) document.documentElement.style.setProperty("--standing", `${rise + TAB_TOP}px`);
    return rise;
  }, [paper]);
  /** Does something to its place at once, without the way there being seen. */
  const still = useCallback(
    (act: () => void) => {
      const index = root.current;
      if (!index) return;
      index.dataset.pulled = "";
      act();
      void paper?.offsetHeight;
      delete index.dataset.pulled;
    },
    [paper],
  );
  const go = useCallback(
    (to: boolean) => {
      const index = root.current;
      if (!index || !paper) return;
      peeping.current?.();
      // From where a hand has let go of it, it moves by itself again.
      delete index.dataset.pulled;
      if (to) {
        flushSync(() => setShown(true));
        let rise = 0;
        still(() => (rise = measure()));
        index.style.setProperty("--lift", `${rise}px`);
      } else {
        index.style.setProperty("--lift", "0px");
        // At once where nothing moves.
        void Promise.allSettled(paper.getAnimations().map((movement) => movement.finished)).then(() => {
          if (index.style.getPropertyValue("--lift") === "0px") setShown(false);
        });
        if (index.contains(document.activeElement) && document.activeElement !== tab.current) tab.current?.focus({ preventScroll: true });
      }
      setUp(to);
    },
    [paper, measure, still],
  );
  latest.current = { go, up, standing };
  const push = useCallback((after?: () => void) => {
    if (latest.current.up && !latest.current.standing) {
      then.current = after ?? null;
      return latest.current.go(false);
    }
    // A second tap can come before the browser has taken the step of the card out of the history.
    if (leaving.current) void leaving.current.then(() => after?.());
    else after?.();
  }, []);

  // It looks out of the box once and goes back, and a hand that takes it meanwhile has it.
  useEffect(() => {
    const index = root.current;
    if (!peeps || !index || !paper || standing) return;
    let next = 0;
    const back = () => {
      index.style.setProperty("--lift", "0px");
      next = window.setTimeout(() => {
        peeping.current?.();
        setShown(false);
      }, PEEP.slide);
    };
    const come = () => {
      if (peeped.current || latest.current.up || index.dataset.pulled !== undefined) return;
      peeped.current = true;
      peeping.current = () => {
        window.clearTimeout(next);
        index.style.removeProperty("--slide");
        peeping.current = null;
      };
      flushSync(() => setShown(true));
      still(measure);
      index.style.setProperty("--slide", `${PEEP.slide}ms`);
      index.style.setProperty("--lift", `${PEEP.high}px`);
      next = window.setTimeout(back, PEEP.slide + PEEP.stay);
    };
    next = window.setTimeout(come, 700);
    return () => {
      window.clearTimeout(next);
      if (!peeping.current) return;
      peeping.current();
      if (latest.current.up) return;
      index.style.setProperty("--lift", "0px");
      setShown(false);
    };
  }, [peeps, paper, standing, measure, still]);

  const pull = usePull({
    begin: (by) => {
      if (standing || !card || (!up && by > 0)) return false;
      peeping.current?.();
      if (!shown) {
        flushSync(() => setShown(true));
        still(measure);
      }
      if (root.current) root.current.dataset.pulled = "";
    },
    move: (by) => {
      const rise = measure();
      root.current?.style.setProperty("--lift", `${Math.min(rise, Math.max(1, (up ? rise : 0) - by))}px`);
    },
    end: (by, speed) => {
      const rise = measure();
      const at = Math.min(rise, Math.max(0, (up ? rise : 0) - by));
      go(speed === null ? up : speed < -THROWN ? true : speed > THROWN ? false : at > rise / 2);
    },
  });
  // A finger can take hold of the card anywhere on it, as long as there is nothing on it to scroll.
  const grip = usePull({
    begin: (by) => {
      if (by < 0 || !up || standing || !paper?.hasAttribute("data-fits")) return false;
      if (root.current) root.current.dataset.pulled = "";
    },
    move: (by) => root.current?.style.setProperty("--lift", `${Math.max(1, measure() - Math.max(0, by))}px`),
    end: (by, speed) => go(speed === null || (speed <= THROWN && by < measure() / 3)),
  }, true);
  // What stands on the card belongs to the page, and React hands on to the page what happens there. The browser hands it to the card.
  const grab = useRef(grip.onPointerDown);
  grab.current = grip.onPointerDown;
  useEffect(() => {
    if (!paper) return;
    const down = (event: PointerEvent) => grab.current(event);
    paper.addEventListener("pointerdown", down);
    return () => paper.removeEventListener("pointerdown", down);
  }, [paper]);

  // As high as what is on it, also when that changes.
  useEffect(() => {
    if (!paper || !shown) return;
    const watch = new ResizeObserver(() => {
      const index = root.current;
      const [before, rise] = [index?.style.getPropertyValue("--rise"), `${Math.max(0, paper.offsetHeight - BEHIND)}px`];
      if (!index || rise === before) return;
      still(() => {
        measure();
        if (index.style.getPropertyValue("--lift") === before) index.style.setProperty("--lift", rise);
      });
    });
    watch.observe(paper);
    return () => watch.disconnect();
  }, [paper, shown, measure, still]);

  // ---- what lies in it ----
  const lay = useCallback((of: RefObject<Laid>, key: string) => {
    setLaid({ card: of, key });
    return () => setLaid((now) => (now?.card === of ? null : now));
  }, []);
  // A card that has to stand is up by itself, and one whose page is gone is down.
  useLayoutEffect(() => {
    if (!paper) return;
    if (!standing) return void (latest.current.up && latest.current.go(false));
    const frame = requestAnimationFrame(() => latest.current.go(true));
    return () => cancelAnimationFrame(frame);
  }, [paper, standing, laid?.card]);

  // Whoever ended a card that stood here with a key on it goes on from the tab of the page: the card is gone.
  const stood = useRef(false);
  useEffect(() => {
    if (stood.current && !standing) {
      document.documentElement.style.removeProperty("--standing");
      if (document.activeElement === document.body) tab.current?.focus({ preventScroll: true });
    }
    stood.current = standing;
  }, [standing]);

  // Back pushes it back: while it is up there is one more step in the history, on the same page. Where the
  // page has gone on to another address meanwhile, that step is the reader's own and stays.
  useEffect(() => {
    if (!up || standing) return;
    let [back, over] = [false, false];
    const scrolls = window.history.scrollRestoration;
    const popped = () => {
      back = true;
      latest.current.go(false);
    };
    const begin = () => {
      if (over) return;
      window.history.scrollRestoration = "manual";
      window.history.pushState({ card: true }, "");
      step.current = window.location.href;
      window.addEventListener("popstate", popped);
    };
    // The browser takes a step back in its own time. Pulled up again before that, the card would lose its new one.
    if (leaving.current) void leaving.current.then(begin);
    else begin();
    return () => {
      over = true;
      window.removeEventListener("popstate", popped);
      const [next, at] = [then.current, step.current];
      then.current = null;
      step.current = null;
      const done = () => {
        window.history.scrollRestoration = scrolls;
        next?.();
      };
      if (at === null && leaving.current) return void leaving.current.then(done);
      if (back || window.location.href !== at) return done();
      const left = new Promise<void>((gone) => {
        window.addEventListener(
          "popstate",
          () => {
            leaving.current = null;
            done();
            gone();
          },
          { once: true },
        );
      });
      leaving.current = left;
      window.history.back();
    };
  }, [up, standing]);

  useEffect(() => {
    if (!card) return;
    const pressed = (event: KeyboardEvent) => {
      if (event.defaultPrevented || document.querySelector("dialog[open]")) return;
      const at = event.target instanceof Element ? event.target : null;
      const writing = at?.matches("input, textarea, select, [contenteditable]") ?? false;
      if (event.key === "Escape" && !document.querySelector(".menu")) {
        // A field somewhere else on the page has a use for it.
        if (writing && !paper?.contains(at)) return;
        if (standing) card.onEnd?.();
        else if (up) latest.current.go(false);
        else return;
        event.preventDefault();
      } else if (event.key === "/" && !writing && !standing && !event.ctrlKey && !event.metaKey && !event.altKey) {
        event.preventDefault();
        if (!up) latest.current.go(true);
        (paper?.querySelector<HTMLElement>('input[type="search"]') ?? paper)?.focus({ preventScroll: true });
      }
    };
    document.addEventListener("keydown", pressed);
    return () => document.removeEventListener("keydown", pressed);
  }, [card, paper, standing, up]);
  // Whoever leaves it with the keyboard, for the page or a dialog, has left it.
  useEffect(() => {
    if (!paper || !up || standing) return;
    const left = (event: FocusEvent) => {
      if (event.relatedTarget instanceof Node && !root.current?.contains(event.relatedTarget)) latest.current.go(false);
    };
    paper.addEventListener("focusout", left);
    return () => paper.removeEventListener("focusout", left);
  }, [paper, up, standing]);

  // ---- what is seen of it ----
  const here = tabs.find((each) => each.key === current) ?? null;
  const alone = card !== null && (standing || (card.label !== undefined && behind && !wide));
  const there = !behind || wide || alone;
  const colour = card?.colour ?? here?.colour ?? "cream";
  const dye = (of: IndexColour) => ({ "--paper": `var(--paper-${of})`, "--dye": `var(--dye-${of})`, "--keep": `${KEEP[of]}%` }) as CSSProperties;

  const flagOf = (each: IndexTab) => (each.flag && each.flag.count > 0 ? <IndexFlag {...each.flag} /> : null);
  const opened = (name: string, icon: IconName | undefined, testId: string | undefined, flag?: ReactNode) => (
    <button
      ref={tab}
      type="button"
      className="index-tab"
      style={dye(colour)}
      data-on=""
      aria-expanded={up}
      aria-controls={`${id}-card`}
      aria-current={alone ? undefined : "page"}
      title={t(up ? "card_push" : "card_pull")}
      onPointerDown={pull.onPointerDown}
      onClick={(event) => {
        if (pull.wasPull(event)) return;
        go(!up);
        // With a key one goes on from the card.
        if (!up && event.detail === 0) paper?.focus({ preventScroll: true });
      }}
      data-testid={testId}
    >
      {icon ? <Icon name={icon} size={21} /> : null}
      <Fitted className="index-name">{name}</Fitted>
      <Icon name="left" size={17} className="index-arrow" />
      {flag}
    </button>
  );

  const value = useMemo<Index>(() => ({ slot: shown ? paper : null, up, lay, push }), [shown, paper, up, lay, push]);
  // Where there is no index the strip lies at the lower edge, alone.
  const lone = !there && strip;
  return (
    <IndexContext.Provider value={value}>
      <div className="index-shade" data-up={up && !standing ? "" : undefined} onClick={() => go(false)} data-testid="index-shade" />
      <div ref={root} className="index" data-dock={there ? "" : undefined} data-up={up ? "" : undefined} data-shown={shown ? "" : undefined} hidden={!there}>
        <div className="index-box">
          {strip && there && !standing ? <div className="index-strip">{strip}</div> : null}
          <nav className={alone ? "index-tabs index-tabs-alone" : "index-tabs"} aria-label={label} data-named={wide && !alone ? "" : undefined}>
            {standing && card ? (
              <div className="index-tab" style={dye(colour)} data-on="">
                {card.icon ? <Icon name={card.icon} size={21} /> : null}
                <Fitted className="index-name" aria-live="polite" data-testid={card.testId}>
                  {card.label}
                </Fitted>
                {card.onEnd ? (
                  <button type="button" className="index-end" aria-label={card.endLabel ?? t("action_close")} title={card.endLabel ?? t("action_close")} onClick={card.onEnd} data-testid="selectEnd">
                    <Icon name="close" size={19} />
                  </button>
                ) : null}
              </div>
            ) : alone && card ? (
              opened(card.label ?? "", card.icon, card.testId)
            ) : (
              tabs.map((each) => {
                if (each === here && card) return <Fragment key={each.key}>{opened(card.label ?? each.label, card.icon ?? each.icon, card.testId ?? each.testId, flagOf(each))}</Fragment>;
                const on = each === here;
                return (
                  <Link key={each.key} href={each.href} replace={up} className="index-tab" style={dye(each.colour)} data-on={on ? "" : undefined} aria-current={on ? "page" : undefined} title={each.label} data-testid={each.testId}>
                    <Icon name={each.icon} size={on ? 21 : 22} />
                    {on || wide ? <Fitted className="index-name">{each.label}</Fitted> : <span className="sr-only">{each.label}</span>}
                    {flagOf(each)}
                  </Link>
                );
              })
            )}
          </nav>
          <div ref={setPaper} id={`${id}-card`} className="index-card on-paper" style={dye(colour)} role="region" aria-label={card?.label ?? here?.label} tabIndex={-1} data-testid="index-card" />
          <div className="index-edges" />
        </div>
        <div className="index-rim" />
      </div>
      {lone ? <div className="lone-strip">{strip}</div> : null}
      {/* Behind the index in the document as well: whoever goes through the page with the keyboard or hears it comes past the way around first. */}
      {children}
    </IndexContext.Provider>
  );
}

interface IndexCardProps {
  children: ReactNode;
  /** A card of its own, with this on its tab: the name of a friend, or how many books are chosen. Without it, it is the card of the open page. */
  label?: string;
  icon?: IconName;
  colour?: IndexColour;
  /** It stands for as long as it is there and cannot be pushed back: the card for several books. The cross on its tab ends it. */
  standing?: boolean;
  onEnd?: () => void;
  /** What the cross does. */
  endLabel?: string;
  testId?: string;
}

/** What a page has on its card of the index. It stands wherever the page likes: it is drawn on the card, and only while that is up. */
export function IndexCard({ children, label, icon, colour, standing = false, onEnd, endLabel, testId }: IndexCardProps) {
  const { slot, lay } = useContext(IndexContext);
  const card = useRef<Laid>({ standing });
  card.current = { label, icon, colour, standing, onEnd, endLabel, testId };
  useLayoutEffect(() => lay(card, `${label ?? ""} ${standing}`), [lay, label, icon, colour, standing]);
  return slot ? createPortal(<div className="index-card-inside">{children}</div>, slot) : null;
}

/** The book that is being timed, on a strip of paper behind the tabs: its title and the running time, or the time so far while it is [paused]. */
export function TimedStrip({ title, clock, paused, className, ...rest }: { title: string; clock: ReactNode; paused?: boolean; href: string } & Omit<AnchorHTMLAttributes<HTMLAnchorElement>, "title" | "href">) {
  return (
    <Link className={`timed-strip on-paper ${className ?? ""}`} {...rest}>
      <Fitted>{title}</Fitted>
      {paused ? <Icon name="pause" size={15} /> : null}
      <b>{clock}</b>
    </Link>
  );
}

// ---- what stands on a card ----

/** A small heading on a card. */
export function CardHeading({ children, ...rest }: TypeProps) {
  return (
    <SmallHeading card {...rest}>
      {children}
    </SmallHeading>
  );
}

/** The search line of a card. */
export function CardSearch({ label, value, onClear, testId, onKeyDown, ...rest }: { label: string; value: string; onClear?: () => void; testId?: string } & Omit<InputHTMLAttributes<HTMLInputElement>, "value">) {
  const { t } = useI18n();
  return (
    <div className="card-search" role="search">
      <Icon name="search" size={21} />
      <input
        type="search"
        aria-label={label}
        placeholder={label}
        value={value}
        data-testid={testId}
        onKeyDown={(event) => {
          // Whoever puts the card back with it has the keyboard on the tab next, and the same key would pull the card up again there.
          if (event.key === "Enter") event.preventDefault();
          onKeyDown?.(event);
        }}
        {...rest}
      />
      {onClear && value !== "" ? (
        <button type="button" className="card-clear" aria-label={t("action_clear")} title={t("action_clear")} onClick={onClear}>
          <Icon name="close" size={18} />
        </button>
      ) : null}
    </div>
  );
}

/** The things to do on a card, below a red line. */
export function CardLines({ className, ...rest }: HTMLAttributes<HTMLDivElement>) {
  return <div className={className ? `card-lines ${className}` : "card-lines"} {...rest} />;
}

/** One of them: a line with an icon to tap. One that leads to another page takes the place of the card in the history, so that Back leads to the page and not to a card that is no longer up. */
export function CardLine({ icon, hint, children, className, ...rest }: { icon?: IconName; hint?: ReactNode } & Pressable) {
  const link = rest.href === undefined ? {} : { replace: true };
  return (
    <Press className={className ? `card-line ${className}` : "card-line"} {...link} {...rest}>
      {icon ? <Icon name={icon} size={21} /> : null}
      <span className="card-line-words">
        {children}
        {hint ? <span className="card-line-hint">{hint}</span> : null}
      </span>
    </Press>
  );
}

/** A few things to do beside each other, an icon over its word: what can be done with several books. */
export function CardDeeds({ label, children, testId }: { label: string; children: ReactNode; testId?: string }) {
  return (
    <div className="card-deeds" role="group" aria-label={label} data-testid={testId}>
      {children}
    </div>
  );
}

export function CardDeed({ icon, children, ...rest }: { icon: IconName } & ButtonHTMLAttributes<HTMLButtonElement>) {
  return (
    <button type="button" {...rest}>
      <Icon name={icon} />
      <span>{children}</span>
    </button>
  );
}

// ---- the pages ----

interface PageProps extends Omit<HTMLAttributes<HTMLDivElement>, "title"> {
  /** What the page is. It is a heading that is only read out, unless the page has it at the head of its first slip ([titled], TitleSlip). */
  title: string;
  titled?: boolean;
  /** Where the ribbon leads to. A main page has none. */
  back?: string;
  /** The main action. It hangs over the lower right corner of the window. */
  action?: ReactNode;
  /** It belongs after the content, for whoever goes through the page with the keyboard: a form is saved once it is filled in. */
  actionLast?: boolean;
  /** How wide its content may get, 460 if nothing else is said. */
  width?: number;
  testId?: string;
}

function ScenePage({ scene, lamp = true, title, titled = false, back, action, actionLast = false, width, testId, className, style, children, ...rest }: PageProps & { scene: string; lamp?: boolean }) {
  const { t } = useI18n();
  usePageTitle(title);
  const corner = action ? <div className="page-action">{action}</div> : null;
  return (
    <div className={["scene-page", scene, back ? "scene-behind" : "", className ?? ""].filter(Boolean).join(" ")} style={{ ...(width === undefined ? {} : { "--page-width": `${width}px` }), ...style } as CSSProperties} data-testid={testId} {...rest}>
      {back ? <Ribbon href={back} label={t("action_back")} data-testid="back" /> : null}
      {titled ? null : <h1 className="sr-only">{title}</h1>}
      {/* On the screen it has its corner wherever it stands here. Behind the content it would come after every single book of a library. */}
      {actionLast ? null : corner}
      <div className="scene-content">{children}</div>
      {lamp ? <div className="page-lamp" aria-hidden="true" /> : null}
      {actionLast ? corner : null}
    </div>
  );
}

/** A page on the desk: papers that lie on its wood and scroll with it, below the light of the room. */
export function DeskPage(props: PageProps) {
  return <ScenePage scene="desk-top" {...props} />;
}

/** A page in front of the wall the reader chose, which scrolls with the furniture before it. */
export function WallPage(props: PageProps & { /** The shelf has a light of its own. */ lamp?: boolean }) {
  return <ScenePage scene="wall-front" {...props} />;
}
