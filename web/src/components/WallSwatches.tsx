"use client";

// The walls to choose from (tools/render/reference/DECORATE.md): small squares, each with a piece
// of one wall and its name below it. Each is a radio button named after its wall, so a row of them
// is one choice for a keyboard and a screen reader as well. They show the small pictures
// (public/shelf/swatch-*.webp); a wall itself is only loaded when it is chosen.

import { useEffect, useId, useRef } from "react";
import type { WallKey, WallKind } from "@/lib/walls";
import { WALL_KEYS, isWallKey, wallLook } from "@/lib/walls";
import { Icon } from "./icons";
import { useI18n } from "./i18n";

interface SwatchProps {
  /** The radio buttons of one choice have one [group]. */
  group: string;
  kind: WallKind;
  /** The colour a wallpaper is shown in. */
  colour: WallKey;
  name: string;
  checked: boolean;
  onPick: () => void;
  /** How wide the square is, in pixels: 76 for a wall, 48 for a colour. */
  side: number;
  testId: string;
}

export function WallSwatch({ group, kind, colour, name, checked, onPick, side, testId }: SwatchProps) {
  return (
    <label className="wall-swatch" style={{ "--side": `${side}px` } as React.CSSProperties}>
      <input type="radio" name={group} checked={checked} onChange={onPick} aria-label={name} data-testid={testId} />
      <span className="wall-swatch-picture" style={{ backgroundImage: `url("${wallLook(kind, colour).swatch}")` }} aria-hidden="true">
        {checked ? (
          <span className="wall-swatch-check">
            <Icon name="check" size={14} />
          </span>
        ) : null}
      </span>
      {/* One long word in German: where the browser cannot divide words, it is divided here. */}
      <span className="wall-swatch-name" aria-hidden="true">
        {name.replace("täfelung", "täfe\u00adlung")}
      </span>
    </label>
  );
}

interface PickerProps {
  /** The colour chosen: one of WALL_KEYS, or anything else (also "") for none. */
  value: string;
  /** The wallpaper the colours are shown on. */
  kind?: WallKind;
  /** With "Like the theme" first, showing this colour. Without it [fallback] is the one shown as chosen when none is. */
  themeWall?: WallKey | null;
  fallback?: WallKey;
  /** What the row is called. */
  label: string;
  onPick: (key: string) => void;
  /** Whether the row breaks into lines instead of scrolling sideways: in a dialog, which scrolls up and down already. */
  wrap?: boolean;
  testId: string;
}

/** The ten colours of a wallpaper. */
export function WallpaperPicker({ value, kind = "willow", themeWall = null, fallback, label, onPick, wrap = false, testId }: PickerProps) {
  const { t } = useI18n();
  const id = useId();
  const row = useRef<HTMLDivElement>(null);
  const chosen = isWallKey(value) ? value : themeWall ? "" : (fallback ?? "");
  // It begins where the chosen one can be seen.
  useEffect(() => {
    const at = WALL_KEYS.indexOf(chosen as WallKey) + (themeWall ? 1 : 0);
    if (row.current) row.current.scrollLeft = Math.max(0, at - 2) * 72;
    // Only when it opens: a choice does not move it.
  }, []);
  return (
    <div ref={row} className={wrap ? "wall-colours wall-colours-wrap" : "wall-colours"} role="radiogroup" aria-label={label} data-testid={testId}>
      {themeWall ? <WallSwatch group={id} kind={kind} colour={themeWall} name={t("settings_wallpaper_theme")} checked={chosen === ""} onPick={() => onPick("")} side={48} testId={`${testId}-theme`} /> : null}
      {WALL_KEYS.map((wall) => (
        <WallSwatch key={wall} group={id} kind={kind} colour={wall} name={t(`wall_${wall}`)} checked={chosen === wall} onPick={() => onPick(wall)} side={48} testId={`${testId}-${wall}`} />
      ))}
    </div>
  );
}
