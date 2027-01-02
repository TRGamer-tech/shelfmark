// What is said when something of a page is missing. These few texts stand apart from all others (web-en.ts and web-de.ts take
// them from here): they have to be there when the others are not.

import type { Lang } from "./lang.ts";

const en = {
  web_lost: "This page did not arrive in full. The connection may be weak.",
  web_lost_again: "Load again",
  web_too_old: "This browser is too old for Shelfmark. Update it, or open the page in a newer one.",
  web_without_scripts: "This page needs JavaScript. Switch it on in your browser and load the page again.",
  web_broken: "Something went wrong here, and this page could not be drawn.",
  web_broken_text: "What was saved is safe on the server. If loading the page again does not help, the settings can bring back an earlier version of your library.",
  web_broken_settings: "To the settings",
  web_broken_sign_out: "Sign out",
};

const de: typeof en = {
  web_lost: "Diese Seite ist nicht ganz angekommen. Vielleicht ist die Verbindung schwach.",
  web_lost_again: "Nochmals laden",
  web_too_old: "Dieser Browser ist zu alt für Shelfmark. Aktualisiere ihn oder öffne die Seite in einem neueren.",
  web_without_scripts: "Diese Seite braucht JavaScript. Schalte es im Browser ein und lade die Seite nochmals.",
  web_broken: "Hier ist etwas schiefgegangen, und diese Seite liess sich nicht zeichnen.",
  web_broken_text: "Was gespeichert wurde, liegt sicher auf dem Server. Hilft es nicht, die Seite nochmals zu laden, holen die Einstellungen einen früheren Stand deiner Bibliothek zurück.",
  web_broken_settings: "Zu den Einstellungen",
  web_broken_sign_out: "Abmelden",
};

export const LOST: Record<Lang, typeof en> = { en, de };
