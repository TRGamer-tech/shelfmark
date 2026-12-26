"use client";

// The words that go with what is counted: what a goal is called, and the names of months and weekdays.

import { spaced } from "@/lib/ledger";
import type { Goal } from "@/lib/model";
import { useI18n } from "./i18n";
import { goalUnitKey, repeatKey } from "./labels";

/** The goal's own name, or a description such as "12 books, every year". */
export function useGoalTitle(): (goal: Goal) => string {
  const { t, plural } = useI18n();
  return (goal) => {
    if (goal.name.trim() !== "") return goal.name;
    // The texts of the units carry no number, the count only picks "book" or "books".
    return `${spaced(goal.target)} ${plural(goalUnitKey(goal.kind), goal.target)}, ${t(repeatKey(goal.repeat))}`;
  };
}

/** What a goal is called in the ledger of a year: its name, or "Goal: 12 books", and how often it begins again where that is not every year. */
export function useGoalLine(): (goal: Goal) => string {
  const { t, plural } = useI18n();
  return (goal) => {
    if (goal.name.trim() !== "") return goal.name;
    const amount = `${spaced(goal.target)} ${plural(goalUnitKey(goal.kind), goal.target)}`;
    return t("goal_line", goal.repeat === "YEARLY" ? amount : `${amount}, ${t(repeatKey(goal.repeat))}`);
  };
}

/** The first letters of the months in the reader's language, for a chart. */
export function monthLetters(locale: string): string[] {
  const format = new Intl.DateTimeFormat(locale, { month: "narrow", timeZone: "UTC" });
  return Array.from({ length: 12 }, (_, month) => format.format(new Date(Date.UTC(2024, month, 15))));
}

/** Monday first. The short ones have two letters. */
export function weekdayNames(locale: string, style: "short" | "long" = "short"): string[] {
  const format = new Intl.DateTimeFormat(locale, { weekday: style, timeZone: "UTC" });
  // 2024-01-01 was a Monday.
  return Array.from({ length: 7 }, (_, day) => {
    const name = format.format(new Date(Date.UTC(2024, 0, 1 + day)));
    return style === "short" ? name.replace(".", "").slice(0, 2) : name.charAt(0).toUpperCase() + name.slice(1);
  });
}

/** "December", counted from 1. */
export function nameOfMonth(locale: string, month: number): string {
  const name = new Intl.DateTimeFormat(locale, { month: "long", timeZone: "UTC" }).format(new Date(Date.UTC(2024, month - 1, 15)));
  return `${name.charAt(0).toUpperCase()}${name.slice(1)}`;
}

/** "December 2026". */
export const monthName = (locale: string, year: number, month: number): string => `${nameOfMonth(locale, month)} ${year}`;
