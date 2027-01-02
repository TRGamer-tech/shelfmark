"use client";

import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import type { CSSProperties } from "react";
import { coverPrint } from "@/lib/coverPrint";
import { bookColor, clothGradient, inkOn } from "@/lib/shelf";
import { measureSpine, useFontsReady } from "./measure";

interface Props {
  title: string;
  authors: string;
  /** Address of the cover picture, or null for a book without one. */
  url: string | null;
  /** For covers the size of a thumbnail, below 40 wide: a drawn cover then shows one letter instead of small print. */
  tiny?: boolean;
  /** How wide it is, and how high where it is not 2 to 3, for whoever knows. Otherwise it is measured, which a shelf full of them should not have to. */
  width?: number;
  height?: number;
  className?: string;
  /** Its place on the board of a compartment: the light of the shelf is painted onto it (Space.tsx). */
  at?: number;
  /** The colour of the ribbon that hangs over it. */
  ribbon?: string | null;
}

/**
 * A book's front. Shows the cover picture when there is one and it loads, otherwise a
 * drawn cloth cover with title and author, so every book looks like a book.
 */
export function BookCover({ title, authors, url, tiny = false, width, height, className, at, ribbon }: Props) {
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [url]);
  const ink = inkOn(bookColor(title));
  return (
    <span className={`cover ${className ?? ""}`} style={{ background: clothGradient(title), color: ink }} data-book={at}>
      {tiny ? (
        <span className="cover-letter" aria-hidden="true">
          {(Array.from(title.trim())[0] ?? "").toUpperCase()}
        </span>
      ) : (
        <Printed title={title} authors={authors} width={width} height={height} marked={!!ribbon} />
      )}
      {url && !failed ? <img src={url} alt="" loading="lazy" referrerPolicy="no-referrer" onError={() => setFailed(true)} data-testid="cover-image" /> : null}
      {ribbon ? <span className="ribbon" style={{ background: ribbon }} /> : null}
    </span>
  );
}

/** How much larger than usual the reader has their letters. On a cover, which stays as large as it is, that counts up to 1.3. */
let letters: number | null = null;
function lettersNow(): number {
  if (typeof document === "undefined") return 1;
  letters ??= Math.min(1.3, parseFloat(getComputedStyle(document.documentElement).fontSize) / 16 || 1);
  return letters;
}

/** What is printed on a cover of cloth: a frame, the title with a short line under it, and the authors at its foot (lib/coverPrint.ts). */
function Printed({ title, authors, width, height, marked }: { title: string; authors: string; width?: number; height?: number; marked: boolean }) {
  const print = useRef<HTMLSpanElement>(null);
  const [wide, setWide] = useState(0);
  const fonts = useFontsReady();
  useLayoutEffect(() => {
    const element = print.current;
    if (width !== undefined || !element) return;
    const look = () => setWide(element.offsetWidth);
    look();
    const watch = new ResizeObserver(look);
    watch.observe(element);
    return () => watch.disconnect();
  }, [width]);
  const across = width ?? wide;
  const set = useMemo(
    () => (across > 0 ? coverPrint({ title, authors, width: across, height: height ?? across * 1.5, marked, letters: lettersNow() }, measureSpine) : null),
    // Once the fonts arrive the words are measured again.
    [title, authors, across, height, marked, fonts],
  );
  return (
    <span ref={print} className="cover-drawn" style={set ? ({ "--grown": set.grown, "--title": `${set.size}px`, "--author": `${set.authorSize}px`, "--lines": set.lines } as CSSProperties) : undefined} aria-hidden="true">
      <span className="cover-title">{set?.title ?? title}</span>
      <span className="cover-rule" />
      {authors.trim() !== "" && set?.authorSize !== 0 ? <span className="cover-author">{authors}</span> : null}
    </span>
  );
}
