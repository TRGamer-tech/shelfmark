"use client";

// The wallpaper behind the shelves (supabase/README.md, "The wall"): a row of small squares,
// each a piece of one wall, to choose from. In the settings the first one is "Like the
// theme", which shows the wall the theme comes with; in the editor of a theme of one's own
// it is left out. Each square is a radio button named after its wall, so the row is one
// choice for a keyboard and a screen reader as well.

import { useId } from "react";
import type { WallKey } from "@/lib/theme";
import { WALL_KEYS } from "@/lib/theme";
import { Icon } from "./icons";
import { useI18n } from "./i18n";

/** The small picture of a wall: a square cut from it (scripts/wall-swatches.py), not the whole wall. */
export const swatchOf = (wall: WallKey) => `url("/shelf/swatch-${wall}.webp")`;

function Swatch({ group, wall, value, label, checked, onPick, testId }: { group: string; wall: WallKey; value: string; label: string; checked: boolean; onPick: (value: string) => void; testId: string }) {
  return (
    <label className="wall-swatch" title={label}>
      <input type="radio" name={group} value={value} checked={checked} onChange={() => onPick(value)} aria-label={label} data-testid={testId} />
      <span className="wall-swatch-picture" style={{ backgroundImage: swatchOf(wall) }} aria-hidden="true" />
      {checked ? (
        <span className="wall-swatch-check" aria-hidden="true">
          <Icon name="check" size={14} />
        </span>
      ) : null}
    </label>
  );
}

interface Props {
  /** The wall chosen: one of WALL_KEYS, or anything else (also "") for none. */
  value: string;
  /** With "Like the theme" first, showing this wall. Without it the row is the ten walls, and [fallback] is the one shown as chosen when none is. */
  themeWall?: WallKey | null;
  fallback?: WallKey;
  onPick: (key: string) => void;
  /** A line under the name, as the settings have it. */
  hint?: string | null;
  testId: string;
}

export function WallpaperPicker({ value, themeWall = null, fallback, onPick, hint = null, testId }: Props) {
  const { t } = useI18n();
  const id = useId();
  const chosen = (WALL_KEYS as readonly string[]).includes(value) ? value : themeWall ? "" : (fallback ?? "");
  return (
    <div className="wallpaper" data-testid={testId}>
      <p className="wallpaper-name" id={`${id}-name`}>
        {t("settings_wallpaper")}
      </p>
      {hint ? <p className="field-hint">{hint}</p> : null}
      <div className="wall-swatches" role="radiogroup" aria-labelledby={`${id}-name`}>
        {themeWall ? (
          <>
            <Swatch group={id} wall={themeWall} value="" label={t("settings_wallpaper_theme")} checked={chosen === ""} onPick={onPick} testId={`${testId}-theme`} />
            <span className="wall-swatches-rule" aria-hidden="true" />
          </>
        ) : null}
        {WALL_KEYS.map((wall) => (
          <Swatch key={wall} group={id} wall={wall} value={wall} label={t(`wall_${wall}`)} checked={chosen === wall} onPick={onPick} testId={`${testId}-${wall}`} />
        ))}
      </div>
    </div>
  );
}
