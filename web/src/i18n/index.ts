// The texts of the website in English and German. Most are the texts of the Android
// app, so both say the same things in the same words.

import { plurals as appPluralsDe, strings as appDe } from "./app-de.ts";
import { plurals as appPluralsEn, strings as appEn } from "./app-en.ts";
import { plurals as webPluralsDe, strings as webDe } from "./web-de.ts";
import type { Lang } from "./lang.ts";
import { format } from "./lang.ts";
import { plurals as webPluralsEn, strings as webEn } from "./web-en.ts";

export type { Lang } from "./lang.ts";
export { LANGS, format, langOf, localeOf } from "./lang.ts";

export const STRINGS: Record<Lang, Record<string, string>> = {
  en: { ...appEn, ...webEn },
  de: { ...appDe, ...webDe },
};

export const PLURALS: Record<Lang, Record<string, { one: string; other: string }>> = {
  en: { ...appPluralsEn, ...webPluralsEn },
  de: { ...appPluralsDe, ...webPluralsDe },
};

export function translate(lang: Lang, key: string, ...args: (string | number)[]): string {
  const template = STRINGS[lang][key] ?? STRINGS.en[key];
  // A missing text shows its key, which is ugly enough to be noticed and fixed.
  if (template === undefined) return key;
  return format(template, args);
}

/** A text that depends on a number: "1 book", "3 books". The number is the first placeholder. */
export function pluralise(lang: Lang, key: string, count: number, ...args: (string | number)[]): string {
  const forms = PLURALS[lang][key] ?? PLURALS.en[key];
  if (!forms) return key;
  return format(count === 1 ? forms.one : forms.other, [count, ...args]);
}
