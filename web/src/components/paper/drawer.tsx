"use client";

// A drawer to pull at. It is part of the picture of a larger piece of furniture, so there is a second picture of its
// front that is seen while it is pressed: a little larger and with a shade around it, as if it came out.

import Link from "next/link";
import type { AnchorHTMLAttributes, CSSProperties, ReactNode } from "react";
import type { Place } from "@/lib/parts";
import { PARTS } from "@/lib/parts";
import { useLight } from "./light";
import { pieceUrl } from "./Piece";

/** How far the front of a drawer goes beyond the place of its label: to both sides, above and below. */
export interface FrontPlace {
  beside: number;
  above: number;
  below: number;
}

/**
 * The front of a drawer, all of which is a link. It stands on the picture called [piece], around the place of its
 * [label], where its [children] are written. [from] is where that picture begins, for a piece that stands beside or below another one.
 */
export function DrawerPull({ piece, label: [left, top, right, bottom], front, from: [fromLeft, fromTop] = [0, 0], className, children, ...rest }: { piece: string; label: Place; front: FrontPlace; from?: [number, number]; children: ReactNode } & AnchorHTMLAttributes<HTMLAnchorElement> & { href: string }) {
  const light = useLight();
  const part = PARTS[piece];
  const [x, y] = [left - front.beside, top - front.above];
  const style = {
    left: fromLeft + x,
    top: fromTop + y,
    width: right - left + 2 * front.beside,
    height: bottom - top + front.above + front.below,
    "--front": `url("${pieceUrl(piece, light)}") ${-x}px ${-y}px / ${part.width}px ${part.height}px`,
  } as CSSProperties;
  return (
    <Link className={className ? `drawer-pull ${className}` : "drawer-pull"} style={style} {...rest}>
      <span className="drawer-label" style={{ left: front.beside, top: front.above, width: right - left, height: bottom - top }}>
        {children}
      </span>
    </Link>
  );
}
