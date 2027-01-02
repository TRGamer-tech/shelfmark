"use client";

// All texts of the library, in the language of the reader.

import { useCallback, useEffect, useMemo, useState } from "react";
import type { ReactNode } from "react";
import type { Lang } from "@/i18n/index";
import { langOf, localeOf, pluralise, translate } from "@/i18n/index";
import type { I18n } from "./i18n";
import { I18nContext, LANG_KEY, rememberLang } from "./i18n";

function initialLang(): Lang {
  // A link from the front page says which language it was read in ("?lang=de"), so that
  // the sign-in page goes on in the same one.
  const asked = new URLSearchParams(window.location.search).get("lang");
  if (asked === "en" || asked === "de") {
    rememberLang(asked);
    return asked;
  }
  try {
    const stored = window.localStorage.getItem(LANG_KEY);
    if (stored === "en" || stored === "de") return stored;
  } catch {
    // Storage may be switched off. The language of the browser will do.
  }
  return langOf(navigator.language);
}

/** The language is the one thing that stays with the browser: default from it, remembered in it. */
export function I18nProvider({ children }: { children: ReactNode }) {
  const [lang, setLangState] = useState<Lang>(initialLang);

  useEffect(() => {
    document.documentElement.lang = lang;
  }, [lang]);

  const setLang = useCallback((next: Lang) => {
    setLangState(next);
    rememberLang(next);
  }, []);

  const value = useMemo<I18n>(
    () => ({
      lang,
      locale: localeOf(lang, navigator.language),
      setLang,
      t: (key, ...args) => translate(lang, key, ...args),
      plural: (key, count, ...args) => pluralise(lang, key, count, ...args),
    }),
    [lang, setLang],
  );
  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>;
}
