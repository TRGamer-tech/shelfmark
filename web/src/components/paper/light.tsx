"use client";

// Light and ink: whether it is night in the room, the colour of the binding, and the five typefaces of the
// pages. Everything else about them is in the stylesheet (app/paper.css).

import { createContext, useContext, useLayoutEffect, useMemo, useRef, useSyncExternalStore } from "react";
import type { CSSProperties, ElementType, HTMLAttributes, ReactNode } from "react";
import { fitStep } from "@/lib/paper";

export type Light = "day" | "night";

/** A room that is not lit by the reader's theme: the pages before the library, which are the same for everybody. */
const RoomLight = createContext<{ light: Light; binding: string } | null>(null);

/** Whatever is in it has this [light] and this [binding], whatever theme the reader has. */
export function Room({ light, binding, style, children, ...rest }: { light: Light; binding: string } & HTMLAttributes<HTMLDivElement>) {
  const room = useMemo(() => ({ light, binding }), [light, binding]);
  return (
    <RoomLight.Provider value={room}>
      <div data-light={light} style={{ "--binding": binding, ...style } as CSSProperties} {...rest}>
        {children}
      </div>
    </RoomLight.Provider>
  );
}

/** Tells when another theme is put on: it is written on the root element (components/theme.tsx). */
function onOtherTheme(changed: () => void): () => void {
  const watch = new MutationObserver(changed);
  watch.observe(document.documentElement, { attributes: true, attributeFilter: ["data-light", "style"] });
  return () => watch.disconnect();
}

/** Day or night in the room. Papers, wood and brass come in both, and a dark theme is the night. */
export function useLight(): Light {
  const room = useContext(RoomLight);
  const light = useSyncExternalStore(
    onOtherTheme,
    (): Light => (document.documentElement.dataset.light === "night" ? "night" : "day"),
    (): Light => "day",
  );
  return room?.light ?? light;
}

export function useNight(): boolean {
  return useLight() === "night";
}

/** The colour of leather and ribbon in the theme that is on, as "#7e1d19" (lib/paper.ts, bindingOf). */
export function useBinding(): string {
  const room = useContext(RoomLight);
  const binding = useSyncExternalStore(
    onOtherTheme,
    () => getComputedStyle(document.documentElement).getPropertyValue("--binding").trim() || "#7e1d19",
    () => "#7e1d19",
  );
  return room?.binding ?? binding;
}

/** Everything in it stands on paper: ink on a light ground, whatever the theme is. A Slip does this by itself. */
export function PaperTheme({ as: As = "div", className, ...rest }: { as?: ElementType; className?: string; children?: ReactNode } & HTMLAttributes<HTMLElement>) {
  return <As className={`on-paper ${className ?? ""}`} {...rest} />;
}

/** The inks of the pages, by their names in PAGES.md. */
export type Ink = "ink" | "soft" | "faint" | "cardHead" | "hand" | "handOld" | "red" | "pencil" | "green" | "stamp" | "stampRed" | "stampBlue" | "lead";

const INKS: Record<Ink, string> = {
  ink: "--ink",
  soft: "--ink-soft",
  faint: "--ink-faint",
  cardHead: "--ink-card-head",
  hand: "--ink-hand",
  handOld: "--ink-hand-old",
  red: "--ink-red",
  pencil: "--ink-pencil",
  green: "--ink-green",
  stamp: "--ink-stamp",
  stampRed: "--ink-stamp-red",
  stampBlue: "--ink-stamp-blue",
  lead: "--ink-lead",
};

/** An ink as a colour for a style. */
export const inkOf = (ink: Ink): string => `var(${INKS[ink]})`;

export interface TypeProps extends HTMLAttributes<HTMLElement> {
  as?: ElementType;
  /** How large it is, in pixels at the usual letter size of the browser. */
  size?: number;
  weight?: 400 | 500 | 600 | 700;
  italic?: boolean;
  ink?: Ink;
  /** It stands on a thing of a fixed size: the reader's letter size counts up to 1.3. */
  label?: boolean;
}

function type(face: string, usual: ElementType) {
  return function Type({ as: As = usual, size, weight, italic, ink, label, className, style, ...rest }: TypeProps) {
    const own = { ...(size === undefined ? {} : { "--size": size }), ...(weight ? { fontWeight: weight } : {}), ...(italic ? { fontStyle: "italic" } : {}), ...(ink ? { color: inkOf(ink) } : {}), ...style } as CSSProperties;
    return <As className={className ? `${face} ${className}` : face} style={own} data-label={label ? "" : undefined} {...rest} />;
  };
}

/** Garamond: what is printed. */
export const Print = type("print", "p");
/** Playfair: what stands on covers, tabs, plates and leather. */
export const Cover = type("on-cover", "span");
/** Courier: what the library fills in. */
export const Typed = type("typed", "span");
/** Caveat: what the reader writes. */
export const Hand = type("by-hand", "span");
/** Reenie Beanie: their notes beside a text, in pencil. */
export const Pencil = type("in-pencil", "span");
/** A small heading in capitals. On a card of the index it is a little smaller and browner ([card]). */
export function SmallHeading({ card, className, ...rest }: TypeProps & { card?: boolean }) {
  return <Heading className={[card ? "small-heading-card" : "", className ?? ""].filter(Boolean).join(" ") || undefined} {...rest} />;
}
const Heading = type("small-heading", "h2");

/** The name of a page at the head of its first slip (TitleSlip). */
export function PageTitle({ className, ...rest }: HTMLAttributes<HTMLHeadingElement>) {
  return <h1 className={className ? `page-title ${className}` : "page-title"} {...rest} />;
}

/** One line on a thing of a fixed size: what does not fit gets smaller by steps down to three quarters, and is cut off below that. */
export function Fitted({ className, children, ...rest }: HTMLAttributes<HTMLSpanElement>) {
  const room = useRef<HTMLSpanElement>(null);
  const words = useRef<HTMLSpanElement>(null);
  useLayoutEffect(() => {
    const [outer, inner] = [room.current, words.current];
    if (!outer || !inner) return;
    const fit = () => {
      const now = Number(outer.style.getPropertyValue("--fit")) || 1;
      // Cut off, the words are no box that could be measured.
      delete outer.dataset.cut;
      const [long, wide] = [inner.offsetWidth / now, outer.clientWidth];
      if (wide === 0) return;
      const step = fitStep(long, wide + 0.5);
      if (step !== now) outer.style.setProperty("--fit", String(step));
      if (long * step > wide + 0.5) outer.dataset.cut = "";
    };
    fit();
    // Another width, other words, and the typeface when it arrives.
    const watch = new ResizeObserver(fit);
    watch.observe(outer);
    watch.observe(inner);
    // Words that were cut off in the typeface that stood in for it are no box, and nobody tells of a change of theirs.
    document.fonts.addEventListener("loadingdone", fit);
    return () => {
      watch.disconnect();
      document.fonts.removeEventListener("loadingdone", fit);
    };
  }, [children]);
  return (
    // Its words at their full size, unseen, say how much room it would like (app/paper.css).
    <span ref={room} className={className ? `fitted ${className}` : "fitted"} data-full={typeof children === "string" || typeof children === "number" ? children : undefined} {...rest}>
      <span ref={words}>{children}</span>
    </span>
  );
}
