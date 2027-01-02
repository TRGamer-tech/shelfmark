// Which pages of the site are there to be found (app/robots.ts, app/sitemap.ts), and which are not: the library stands behind a
// sign-in, and there is nothing on its first screen.

import { LEGAL_PATHS } from "./legal.ts";

/** The front page and the plain pages around it, each in both languages. */
export const OPEN_PAGES: { en: string; de: string }[] = [
  { en: "/", de: "/de" },
  { en: LEGAL_PATHS.en.imprint, de: LEGAL_PATHS.de.imprint },
  { en: LEGAL_PATHS.en.privacy, de: LEGAL_PATHS.de.privacy },
  { en: LEGAL_PATHS.en.removal, de: LEGAL_PATHS.de.removal },
  { en: LEGAL_PATHS.en.rules, de: LEGAL_PATHS.de.rules },
];

/** Each with everything below it. Signing in is no secret, but nothing to look for either, so it is in neither list. */
export const CLOSED_PAGES = ["/add", "/api", "/book", "/confirmed", "/download", "/friends", "/lists", "/quotes", "/reset", "/settings", "/stats"];
