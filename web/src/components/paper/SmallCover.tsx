"use client";

// A book as small as a stamp, standing in a compartment: its picture, or the drawn cover it has everywhere else, in
// the smallest print there is (lib/smallcover.ts). Whatever it stands in says its title.

import { useEffect, useState } from "react";
import type { CSSProperties } from "react";
import type { Book } from "@/lib/model";
import { bookColor, coverAddressOf, inkOn } from "@/lib/shelf";
import { SMALL_COVER, smallCoverText } from "@/lib/smallcover";
import { measureSpine, useFontsReady } from "../measure";

/** [light] is how much there is in its compartment, from 0 to 1. */
export function SmallCover({ book, width, height, light = 0, style }: { book: Book; width: number; height: number; light?: number; style?: CSSProperties }) {
  const url = coverAddressOf(book);
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [url]);
  useFontsReady();
  const cloth = bookColor(book.title);
  const { frame, middle } = SMALL_COVER;
  const text = smallCoverText(book, width, height, measureSpine);
  const at = width * middle;
  return (
    <span className="small-cover" style={{ width, height, ...style }} data-testid="small-cover">
      <svg width={width} height={height} viewBox={`0 0 ${width} ${height}`} fill={inkOn(cloth)} aria-hidden="true">
        <rect width={width} height={height} fill={cloth} />
        <g fill="none" stroke={inkOn(cloth)} strokeOpacity={0.55} strokeWidth={width * 0.0125}>
          <rect x={width * frame.left} y={height * frame.upDown} width={width * (1 - frame.left - frame.right)} height={height * (1 - 2 * frame.upDown)} />
          <path d={`M${at - width * 0.09} ${text.rule}h${width * 0.18}`} />
        </g>
        {/* The middle of small letters is a little above their line. */}
        <g className="small-cover-title" fontSize={text.size}>
          {text.lines.map((line, i) => (
            <text key={i} x={at} y={line.y + text.size * 0.33}>
              {line.text}
            </text>
          ))}
        </g>
        {text.name ? (
          <text className="small-cover-name" x={at} y={text.name.y + text.name.size * 0.33} fontSize={text.name.size}>
            {text.name.text}
          </text>
        ) : null}
      </svg>
      {url && !failed ? <img src={url} alt="" draggable={false} decoding="async" referrerPolicy="no-referrer" onError={() => setFailed(true)} data-testid="cover-image" /> : null}
      {light > 0 ? <span className="small-cover-light" style={{ opacity: light }} /> : null}
    </span>
  );
}
