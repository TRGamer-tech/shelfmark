// The two languages of the website, and what is done with a text once it is there. The texts themselves are in index.ts:
// they are long, and a page that says little should not have to bring all of them along.

export type Lang = "en" | "de";
export const LANGS: Lang[] = ["en", "de"];

/** Fills the placeholders of the app's texts: %1$s, %2$d, and plain %s or %d in order. */
export function format(template: string, args: (string | number)[]): string {
  let next = 0;
  return template.replace(/%(?:(\d+)\$)?([sd%])/g, (whole, position: string | undefined, kind: string) => {
    if (kind === "%") return "%";
    const index = position ? Number(position) - 1 : next++;
    const value = args[index];
    return value === undefined ? whole : String(value);
  });
}

/** The language of the browser when the reader has not chosen one. */
export function langOf(tag: string | null | undefined): Lang {
  return (tag ?? "").toLowerCase().startsWith("de") ? "de" : "en";
}

/** How dates and numbers are written. Swiss German for German, the browser's own English otherwise. */
export function localeOf(lang: Lang, browser: string | null | undefined): string {
  const tag = browser ?? "";
  if (lang === "de") return tag.toLowerCase().startsWith("de") ? tag : "de-CH";
  return tag.toLowerCase().startsWith("en") ? tag : "en-GB";
}
