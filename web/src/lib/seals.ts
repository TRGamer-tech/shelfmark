// The seals of the reading pass (tools/render/reference/PAGES.md, "Milestones"): its rows, which seals
// a row shows and which of them are gold. The app counts the same, and both are held against
// tools/render/reference/furniture-cases.json.

import type { Milestone, MilestoneCategory } from "./insights.ts";

/** The rows of the pass, from top to bottom. */
export const PASS_ROWS: MilestoneCategory[] = ["BOOKS", "PAGES", "HOURS", "SESSIONS", "STREAK", "REVIEWS", "QUOTES", "LONG_BOOKS"];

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
