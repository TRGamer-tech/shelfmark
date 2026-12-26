"use client";

// Paper: slips, cards, pages cut out of a book, and the desk they lie on. How they look is in the
// stylesheet (app/paper.css), how they lie comes from the id of what is on them (lib/paper.ts, tiltOf).

import { useLayoutEffect, useRef } from "react";
import type { CSSProperties, ElementType, HTMLAttributes, ReactNode } from "react";
import { cutOutline } from "@/lib/paper";
import { PageTitle, SmallHeading } from "./light";

/** White slips and cream cards, the page of a book, and the brown card of pockets. */
export type PaperKind = "white" | "book" | "card" | "manila";

export interface SlipProps extends Omit<HTMLAttributes<HTMLElement>, "title"> {
  kind?: PaperKind;
  /** The small heading at its top, as the cards had it. */
  title?: string | null;
  /** How far it is turned, in degrees: tiltOf(id) for one that lies about. Paper to write on lies straight. */
  tilt?: number;
  /** How round its corners are. Slips 2, cards 9. */
  corner?: number;
  /** What holds it: one tack in the middle of its upper edge, or two at its corners. */
  tack?: boolean | "one" | "two";
  /** Cut out of a page with scissors, by the id of what is on it. */
  cut?: string | number;
  /** What lies on a cutting and is not cut with it: a flag, a menu. */
  over?: ReactNode;
  /** How much is free inside of it, 18 all around if nothing else is said. */
  inside?: number | string;
  /** There is much to read on it. The light then falls on the paper alone and not on what is written, whose small labels would get too pale. A slip with a [title] is one. */
  read?: boolean;
  as?: ElementType;
  testId?: string;
}

/** A piece of paper with whatever is written on it. It takes the place of the old Card, with its title and its tag. */
export function Slip({ kind = "white", title, tilt = 0, corner, tack, cut, over, inside, read = !!title, as: As = "section", testId, className, style, children, ...rest }: SlipProps) {
  const face = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const paper = face.current;
    if (!paper || cut === undefined) return;
    const trim = () => {
      const outline = cutOutline(paper.offsetWidth, paper.offsetHeight, cut);
      paper.style.clipPath = `polygon(${outline.map(([x, y]) => `${x.toFixed(1)}px ${y.toFixed(1)}px`).join(",")})`;
    };
    trim();
    const watch = new ResizeObserver(trim);
    watch.observe(paper);
    return () => watch.disconnect();
  }, [cut]);

  const classes = ["paper-slip", "on-paper", kind === "white" ? "" : `slip-${kind}`, cut === undefined ? "" : "slip-cut", read ? "slip-read" : "", className ?? ""].filter(Boolean).join(" ");
  const own = {
    ...(tilt ? { "--tilt": `${tilt}deg` } : {}),
    ...(corner === undefined ? {} : { "--corner": `${corner}px` }),
    ...(inside === undefined ? {} : { "--inside": typeof inside === "number" ? `${inside}px` : inside }),
    ...style,
  } as CSSProperties;
  const written = (
    <>
      {title ? <SmallHeading>{title}</SmallHeading> : null}
      {children}
    </>
  );
  return (
    <As className={classes} style={own} data-turned={tilt ? "" : undefined} data-testid={testId} {...rest}>
      {cut === undefined ? (
        written
      ) : (
        <div ref={face} className="slip-face">
          {written}
        </div>
      )}
      {over}
      {tack === "two" ? (
        <>
          <Tack at="left" />
          <Tack at="right" />
        </>
      ) : tack ? (
        <Tack />
      ) : null}
    </As>
  );
}

/** What was a titled card, by the name the app has for it: a Slip with a [title]. */
export const SlipSection = Slip;

/** The first slip of a page without a picture of its own: it carries the [title] of the page, printed in green, clear of the ribbon. The page is then [titled] (DeskPage). */
export function TitleSlip({ title, children, className, ...rest }: Omit<SlipProps, "title"> & { title: ReactNode }) {
  return (
    <Slip read className={className ? `title-slip ${className}` : "title-slip"} {...rest}>
      <PageTitle>{title}</PageTitle>
      {children}
    </Slip>
  );
}

/** A tack of brass that holds a slip: in the middle of its upper edge, or at one of its upper corners. */
export function Tack({ at, className, style }: { at?: "left" | "right"; className?: string; style?: CSSProperties }) {
  return <span aria-hidden="true" className={["tack", at ? `tack-${at}` : "", className ?? ""].filter(Boolean).join(" ")} style={style} />;
}

/** The top of the desk. It closes on all sides and scrolls with the papers on it. */
export function Desk({ className, ...rest }: HTMLAttributes<HTMLDivElement>) {
  return <div className={`desk-top ${className ?? ""}`} {...rest} />;
}
