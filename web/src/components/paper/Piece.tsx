"use client";

// The pieces the pages are put together from: furniture, brass, leather, silk, the open book
// (public/library, rendered by tools/render/library.py; lib/parts.ts says how large each is and where one
// can write on it).

import { useLayoutEffect, useRef } from "react";
import type { CSSProperties, HTMLAttributes, ReactNode } from "react";
import type { Place } from "@/lib/parts";
import { PARTS } from "@/lib/parts";
import type { Light } from "./light";
import { useLight } from "./light";
import { useTinted } from "./tint";

/** Where the picture of a piece is. */
export const pieceUrl = (name: string, light: Light): string => `/library/${name}-${light}.webp`;

interface PieceProps {
  name: string;
  /** The colour of a white piece, "#7e1d19". Its shadow stays black. */
  tint?: string;
  /** How large it is drawn, 1 for the size it has. */
  scale?: number;
  /** Another width or height than its own, for one that is stretched or repeated. */
  width?: number | string;
  height?: number | string;
  /** Its middle is made longer: so much at its left and at its right keeps its shape. */
  stretch?: [number, number];
  /** It goes on and on: down, across, or both. */
  repeat?: "y" | "x" | "both";
  /** Far down a page it can wait until it is near the window. */
  lazy?: boolean;
  className?: string;
  style?: CSSProperties;
}

/** One piece by day or by night, as large as it is. It is only drawn: what is written or pressed on it comes from the page. */
export function Piece({ name, tint, scale = 1, width, height, stretch, repeat, lazy, className, style }: PieceProps) {
  const light = useLight();
  const part = PARTS[name];
  const tinted = useTinted(name, light, tint);
  const url = tint ? tinted : pieceUrl(name, light);
  const classes = className ? `piece ${className}` : "piece";
  const [w, h] = [part.width * scale, part.height * scale];
  if (stretch) {
    const [left, right] = stretch.map((end) => end * scale);
    // The pictures have 3 pixels for each of ours, those of wide windows 2. Their slices are said in parts of them.
    const slice = stretch.map((end) => `${(end / part.width) * 100}%`);
    return (
      <span
        aria-hidden="true"
        className={`${classes} piece-stretched`}
        style={{ width: width ?? w, height: height ?? h, borderWidth: `0 ${right}px 0 ${left}px`, borderImage: url ? `url("${url}") 0 ${slice[1]} 0 ${slice[0]} fill / 0 ${right}px 0 ${left}px stretch` : undefined, ...style }}
      />
    );
  }
  if (repeat) {
    const how = { x: "repeat-x", y: "repeat-y", both: "repeat" }[repeat];
    return <span aria-hidden="true" className={classes} style={{ width: width ?? (repeat === "y" ? w : "100%"), height: height ?? (repeat === "x" ? h : "100%"), background: url ? `url("${url}") 0 0 / ${w}px ${h}px ${how}` : undefined, ...style }} />;
  }
  // A white piece that is not coloured yet keeps its place.
  if (!url) return <span aria-hidden="true" className={classes} style={{ width: width ?? w, height: height ?? h, ...style }} />;
  return <img src={url} alt="" width={part.width} height={part.height} draggable={false} decoding="async" loading={lazy ? "lazy" : undefined} className={classes} style={{ width: width ?? w, height: height ?? h, ...style }} />;
}

/** Where something stands on a piece (lib/parts.ts), as a style for what is written there. */
export function placeStyle([left, top, right, bottom]: Place, scale = 1): CSSProperties {
  return { position: "absolute", left: left * scale, top: top * scale, width: (right - left) * scale, height: (bottom - top) * scale };
}

/**
 * Furniture with everything that stands and is written on it, at one scale: as wide as there is room, at most
 * [most] times its size, and in the middle where there is more. [width] is how wide it is by itself.
 */
export function Furniture({ width = 360, most = 1.25, children, style, className, ...rest }: { width?: number; most?: number; children: ReactNode } & HTMLAttributes<HTMLDivElement>) {
  const room = useRef<HTMLDivElement>(null);
  const furniture = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const outer = room.current;
    if (!outer) return;
    const fit = () => {
      if (outer.clientWidth > 0) furniture.current?.style.setProperty("zoom", String(Math.min(most, outer.clientWidth / width)));
    };
    fit();
    const watch = new ResizeObserver(fit);
    watch.observe(outer);
    return () => watch.disconnect();
  }, [width, most]);
  return (
    <div ref={room} className="furniture-room">
      <div ref={furniture} className={className ? `furniture ${className}` : "furniture"} style={{ width, ...style }} {...rest}>
        {children}
      </div>
    </div>
  );
}
