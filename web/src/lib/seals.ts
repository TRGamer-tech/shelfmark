// The seals of the reading pass (tools/render/reference/PAGES.md, "Milestones"): which ones a row
// shows, which of them are gold, and how large their number is.

import type { Milestone } from "./insights.ts";

/** So many seals fit in a row. */
export const SEALS = 5;

export interface SealSpot {
  tier: number;
  /** Pressed in gold foil: the reader got there. The others are pressed in blind. */
  gold: boolean;
}

/**
 * The seals of a row. Some kinds have more than five steps: then the row moves on with the reader, so
 * that the next seal to get is always among them, and at the end of the way the last five are.
 */
export function sealsOf({ tiers, reached }: Milestone): SealSpot[] {
  const from = Math.max(0, Math.min(reached - SEALS + 1, tiers.length - SEALS));
  return tiers.slice(from, from + SEALS).map((tier, i) => ({ tier, gold: from + i < reached }));
}

/** The number on a seal: from five digits on in groups, with a narrow space that every language understands. */
export function sealNumber(tier: number): string {
  const digits = String(tier);
  return digits.length < 5 ? digits : digits.replace(/\B(?=(\d{3})+$)/g, "\u202f");
}

/** How large the number on a seal is set, in pixels: long ones smaller, so that they stay within the inner ring. */
export function sealSize(text: string): number {
  if (text.length > 6) return 10;
  if (text.length > 4) return 12;
  if (text.length > 3) return 13.5;
  return text.length > 2 ? 17 : 20;
}
