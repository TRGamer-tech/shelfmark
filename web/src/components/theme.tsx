"use client";

import { useEffect, useRef, useState } from "react";
import type { CustomTheme } from "@/lib/model";
import { THEME_SYSTEM, customThemeCodec } from "@/lib/model";
import { PALETTE_KEY } from "@/lib/palette";
import { paletteOf, presetFor, wallLookFor } from "@/lib/theme";

const CHOICE_KEY = "shelfmark.theme";

/** Whether the browser asks for dark colours, kept up to date. */
export function useSystemDark(): boolean {
  const [dark, setDark] = useState(() => typeof window !== "undefined" && window.matchMedia("(prefers-color-scheme: dark)").matches);
  useEffect(() => {
    const query = window.matchMedia("(prefers-color-scheme: dark)");
    const listener = () => setDark(query.matches);
    query.addEventListener("change", listener);
    return () => query.removeEventListener("change", listener);
  }, []);
  return dark;
}

/** The colour of the browser's own frame on a phone, as the theme that is on has it. */
let frame = "";

/** The framework makes the head of the document anew for every page, and the colour it writes there is that of the first visit. So ours is put back whenever that happens. */
function colourFrame(): void {
  for (const meta of document.querySelectorAll('meta[name="theme-color"]')) if (frame !== "" && meta.getAttribute("content") !== frame) meta.setAttribute("content", frame);
}

function apply(palette: Record<string, string>): void {
  const style = document.documentElement.style;
  for (const [name, value] of Object.entries(palette)) style.setProperty(name, value);
  // Paper, wood and brass come in two lights, and a dark theme is the night (paper.css).
  document.documentElement.dataset.light = palette["color-scheme"] === "dark" ? "night" : "day";
  frame = palette["--bg"];
  colourFrame();
}

/** Waits for the picture of another wall than the one that hangs, though never long: until it is there the page would show no wall at all. */
async function arrival(picture: string): Promise<void> {
  const hangs = document.documentElement.style.getPropertyValue("--wall");
  if (hangs === "" || hangs.includes(picture)) return;
  const image = new Image();
  image.src = picture;
  await Promise.race([image.decode().catch(() => undefined), new Promise((resolve) => window.setTimeout(resolve, 400))]);
}

/** What of the settings decides how the page and its wall look. */
interface Choice {
  theme: string;
  customThemes: CustomTheme[];
  /** The colour of a wallpaper, and the kind of wall. */
  wallpaper: string;
  wall: string;
}

function rememberedChoice(): Choice {
  try {
    const raw = JSON.parse(window.localStorage.getItem(CHOICE_KEY) ?? "null");
    if (raw && typeof raw.theme === "string" && Array.isArray(raw.customThemes)) {
      return { theme: raw.theme, customThemes: raw.customThemes.map((t: unknown) => customThemeCodec.read(t)), wallpaper: typeof raw.wallpaper === "string" ? raw.wallpaper : "", wall: typeof raw.wall === "string" ? raw.wall : "" };
    }
  } catch {
    // Nothing remembered that can be read: the default will do.
  }
  return { theme: THEME_SYSTEM, customThemes: [], wallpaper: "", wall: "" };
}

/**
 * Paints the page in a theme, with the wall behind its shelves (supabase/README.md, "The
 * wall"). Both live in the library, so they are the same on
 * every device. This browser only remembers the last ones, so that the sign-in page and
 * the first moment of the next visit do not flash in other colours. While the library is
 * [waiting] to be read it has no theme yet, and the remembered colours stay: otherwise the
 * page would flash in the default theme, and fetch the painted wall of the wrong one.
 * Says whether the page wears its theme: until then no shelf may be shown, for the same reason.
 */
export function useAppliedTheme({ theme, customThemes, wallpaper, wall }: Choice, remember: boolean, waiting = false): boolean {
  const systemDark = useSystemDark();
  const applied = useRef(false);
  const [worn, setWorn] = useState(false);
  useEffect(() => {
    const watch = new MutationObserver(colourFrame);
    watch.observe(document.head, { childList: true, subtree: true, attributes: true, attributeFilter: ["content"] });
    return () => watch.disconnect();
  }, []);
  useEffect(() => {
    if (waiting) return;
    const look = wallLookFor({ theme, customThemes, wallpaper, wall }, systemDark);
    const palette = paletteOf(presetFor(theme, systemDark, customThemes), look);
    // Another choice may follow while the picture of this one is on its way. What hangs before the
    // first one is not the reader's: that one waits for nothing.
    let wanted = true;
    if (applied.current) void arrival(look.picture).then(() => wanted && apply(palette));
    else apply(palette);
    applied.current = true;
    setWorn(true);
    try {
      window.localStorage.setItem(PALETTE_KEY, JSON.stringify(palette));
      if (remember) window.localStorage.setItem(CHOICE_KEY, JSON.stringify({ theme, customThemes, wallpaper, wall }));
    } catch {
      // Without storage the theme simply arrives a moment later next time.
    }
    return () => {
      wanted = false;
    };
  }, [theme, customThemes, wallpaper, wall, systemDark, remember, waiting]);
  return worn;
}

/** For the pages outside the library: the theme this browser saw last. */
export function RememberedTheme() {
  const [choice] = useState(rememberedChoice);
  useAppliedTheme(choice, false);
  return null;
}
