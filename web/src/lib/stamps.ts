// What a date stamp says (tools/render/reference/PAGES.md, "Rubber stamps"). Its months are bands of
// rubber with three letters each. A browser would write "Juni" or "Sept", another one something else:
// so they are listed here, and the app has the same (test/fixtures/paper-cases.json). The stamp
// itself makes capitals of them.

import type { Lang } from "../i18n/index.ts";
import { dayOf, fromEpochDay } from "./dates.ts";
import type { Zone } from "./dates.ts";

const MONTHS: Record<Lang, string[]> = {
  de: ["Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez"],
  en: ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"],
};

/** A day as it is stamped on a slip: "5. Dez. 2026", "5 Dec 2026". May is not cut short, so in German it has no point. */
export function stampDay(epochDay: number, lang: Lang): string {
  const { year, month, day } = fromEpochDay(epochDay);
  const name = MONTHS[lang][month - 1];
  return lang === "de" ? `${day}. ${name}${name === "Mai" ? "" : "."} ${year}` : `${day} ${name} ${year}`;
}

/** The month of a moment as it is stamped on a card: "Mai 2026", "Dec 2026". */
export function stampMonth(millis: number, lang: Lang, zone: Zone): string {
  const { year, month } = fromEpochDay(dayOf(millis, zone));
  return `${MONTHS[lang][month - 1]} ${year}`;
}

/** So many letters have room on a stamp. */
const ON_A_STAMP = 14;

/** A name on a stamp: a long one is there with its first word, and that one, if it is still too long, with what stands before its hyphen. */
export function nameOnStamp(name: string): string {
  const whole = name.trim();
  if (whole.length <= ON_A_STAMP) return whole;
  const [first] = whole.split(/\s+/);
  return first.length <= ON_A_STAMP ? first : first.split("-")[0];
}
