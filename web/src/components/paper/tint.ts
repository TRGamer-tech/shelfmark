"use client";

// White leather, silk and cloth get their colour in the browser: any theme can be the reader's own, so no
// picture of it can lie ready. Each piece is coloured once for each colour and kept, and from then on it is a
// picture like any other. Nothing is blended while a page scrolls.

import { useEffect, useState } from "react";
import { finishOf } from "@/lib/paper";
import { PARTS } from "@/lib/parts";
import { cssOf, rgbOfCss } from "@/lib/theme";
import type { Light } from "./light";

const made = new Map<string, string>();
const making = new Map<string, Promise<string>>();

async function dye(name: string, light: Light, colour: string): Promise<string> {
  const picture = new Image();
  picture.src = `/library/${name}-${light}.webp`;
  await picture.decode();
  const canvas = document.createElement("canvas");
  [canvas.width, canvas.height] = [picture.naturalWidth, picture.naturalHeight];
  const context = canvas.getContext("2d");
  if (!context) throw new Error("no canvas");
  context.drawImage(picture, 0, 0);
  const pixels = context.getImageData(0, 0, canvas.width, canvas.height);
  // So bright that all of it together is the colour that was asked for. Its shadow is black and stays it.
  const mean = PARTS[name]?.[light] ?? [1, 1, 1];
  const [r, g, b] = rgbOfCss(colour).map((channel, i) => channel / 255 / mean[i]);
  const { data } = pixels;
  for (let i = 0; i < data.length; i += 4) {
    data[i] *= r;
    data[i + 1] *= g;
    data[i + 2] *= b;
  }
  context.putImageData(pixels, 0, 0);
  const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve));
  if (!blob) throw new Error("no picture");
  const url = URL.createObjectURL(blob);
  // Decoded before it is shown, so that it does not flash.
  const ready = new Image();
  ready.src = url;
  await ready.decode().catch(() => undefined);
  return url;
}

/** The colour of the binding as "#7e1d19", as it is seen on leather or on silk (lib/paper.ts, finishOf). */
export const finished = (piece: "leather" | "ribbon", light: Light, binding: string): string => cssOf(finishOf(piece, light, rgbOfCss(binding)));

/** The address of a white piece in [colour] ("#7e1d19"). Null while it is made, which takes a moment and happens once. */
export function useTinted(name: string, light: Light, colour: string | undefined): string | null {
  const key = colour ? `${name} ${light} ${colour}` : null;
  const [, again] = useState(0);
  useEffect(() => {
    if (!key || !colour || made.has(key)) return;
    let wanted = true;
    let work = making.get(key);
    if (!work) {
      work = dye(name, light, colour);
      making.set(key, work);
    }
    work.then(
      (url) => {
        made.set(key, url);
        making.delete(key);
        if (wanted) again((n) => n + 1);
      },
      // Asked for again the next time something wants it. Meanwhile the thing has a plain colour.
      () => making.delete(key),
    );
    return () => {
      wanted = false;
    };
  }, [key, name, light, colour]);
  return key ? (made.get(key) ?? null) : null;
}
