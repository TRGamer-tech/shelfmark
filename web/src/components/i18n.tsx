"use client";

// The language of the page, for whatever stands on it. The texts come from whoever provides them: all of them in the library
// (texts.tsx), the few it needs on the front page (landing/FrontTexts.tsx).

import { createContext, useContext } from "react";
import type { Lang } from "@/i18n/lang";

export const LANG_KEY = "shelfmark.lang";

export interface I18n {
  lang: Lang;
  /** How dates and numbers are written, e.g. "de-CH". */
  locale: string;
  setLang: (lang: Lang) => void;
  t: (key: string, ...args: (string | number)[]) => string;
  plural: (key: string, count: number, ...args: (string | number)[]) => string;
}

export const I18nContext = createContext<I18n | null>(null);

/** Remembers the language in this browser. Not being able to is no reason to complain. */
export function rememberLang(lang: Lang): void {
  try {
    window.localStorage.setItem(LANG_KEY, lang);
  } catch {
    // Not remembered then, but it still applies until the page is closed.
  }
}

export function useI18n(): I18n {
  const value = useContext(I18nContext);
  if (!value) throw new Error("useI18n needs an I18nProvider above it");
  return value;
}

/** "3 h 20 min" or "45 min". */
export function useDuration(): (minutes: number) => string {
  const { t } = useI18n();
  return (minutes) => {
    const h = Math.floor(minutes / 60);
    const m = minutes % 60;
    return h > 0 ? t("duration_h_min", h, m) : t("duration_min", m);
  };
}
