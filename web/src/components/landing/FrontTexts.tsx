"use client";

// The texts of the library that the shelves on the front page need. There are a handful of them, and the server hands them
// over with the page: all texts of the library in both languages would be more to load than the shelves themselves.

import { useMemo } from "react";
import type { ReactNode } from "react";
import type { Lang } from "@/i18n/lang";
import { format, localeOf } from "@/i18n/lang";
import type { I18n } from "../i18n";
import { I18nContext } from "../i18n";

/** The language of the front page is the one of its address, so nothing is looked up or remembered. */
export function FrontTexts({ lang, texts, children }: { lang: Lang; texts: Record<string, string>; children: ReactNode }) {
  const value = useMemo<I18n>(() => {
    // One that is missing shows its key, as everywhere, and the tests of the front page look for that.
    const say = (key: string, args: (string | number)[]) => format(texts[key] ?? key, args);
    return { lang, locale: localeOf(lang, null), setLang: () => undefined, t: (key, ...args) => say(key, args), plural: (key, count, ...args) => say(key, [count, ...args]) };
  }, [lang, texts]);
  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>;
}
