// Reads MARC 21 records out of an SRU response, the format library catalogues answer
// in (data/remote/MarcXml.kt). Works for any catalogue: element prefixes and attribute
// order do not matter.

import * as Isbn from "../isbn.ts";
import type { BookFormat } from "../model.ts";
import { isAdult } from "./adult.ts";
import type { RemoteBook } from "./remoteBook.ts";
import { extractYear, parseFormat, remoteBook } from "./remoteBook.ts";
import type { XmlElement } from "./xml.ts";
import { descendants, parseXml } from "./xml.ts";

const PAGES = /(\d{1,5})\s*(S\.|Seiten|Seite|p\.|pages|pp\.|Bl\.|S$)/;
const FIRST_NUMBER = /\d{2,5}/;

function trimEnd(text: string, chars: string): string {
  let end = text.length;
  while (end > 0 && chars.includes(text[end - 1])) end--;
  return text.slice(0, end);
}

/**
 * A volume of a work is called after the work, its number and its own title, as publishers write it: "Die Tribute von
 * Panem 2. Gefährliche Liebe". Catalogues have these in three places ("[Bd. 2]."), and with the first alone all volumes
 * would be the same book.
 */
export function volumeTitle(work: string, number: string, own: string[]): string {
  const which = /\d+/.exec(number)?.[0] ?? number.replace(/^[\s[\].,:]+|[\s[\].,:]+$/g, "");
  const called = own
    .map((title) => trimEnd(cleanTitle(title), ".").trim())
    .filter((title) => title !== "" && title !== work)
    .join(". ");
  if (work.trim() === "" || (which === "" && called === "")) return work;
  if (called === "") return `${work} ${which}`;
  return which === "" ? `${work}. ${called}` : `${work} ${which}. ${called}`;
}

/** "Schlink, Bernhard." as catalogues file it becomes "Bernhard Schlink". The point at the end is that of the record, except after an initial: "Rowling, J. K." */
export function personName(filed: string): string {
  const name = trimEnd(filed.trim(), ",")
    .replace(/(?<=\p{Ll}\p{Ll})\.$/u, "")
    .trim();
  const comma = name.indexOf(",");
  if (comma < 0) return name;
  return (name.slice(comma + 1).trim() + " " + name.slice(0, comma).trim()).trim();
}

/** Drops the marks around a leading article and the punctuation MARC puts before the next subfield. */
export function cleanTitle(raw: string): string {
  const cleaned = raw.replaceAll("<<", "").replaceAll(">>", "").replaceAll("\u0098", "").replaceAll("\u009C", "").replaceAll("¬", "");
  return trimEnd(cleaned.trim(), "/:;=").trim();
}

// The German National Library writes an umlaut as two signs, the letter and its dots. Nobody types it like that, so they become one here.
const subs = (field: XmlElement, code: string) => field.children.filter((c) => c.name === "subfield" && c.attributes.code === code).map((c) => c.text.trim().normalize("NFC"));
const sub = (field: XmlElement | undefined, code: string) => (field ? (subs(field, code)[0] ?? "") : "");

function toBook(record: XmlElement, source: string, wantedIsbn: string | null): RemoteBook | null {
  const leader = record.children.find((c) => c.name === "leader")?.text ?? "";
  // Position 6 is the kind of material: a and t are text, i is a spoken recording.
  const kind = leader.length > 6 ? leader[6] : "a";
  if (kind !== "a" && kind !== "t" && kind !== "i") return null;
  const fields = record.children.filter((c) => c.name === "datafield");
  const field = (tag: string) => fields.find((f) => f.attributes.tag === tag);
  const all = (tag: string) => fields.filter((f) => f.attributes.tag === tag);

  const titleField = field("245");
  if (!titleField) return null;
  const title = volumeTitle(cleanTitle(sub(titleField, "a")), sub(titleField, "n"), subs(titleField, "p"));
  if (title.trim() === "") return null;

  const numbersOf = (f: XmlElement) =>
    [...subs(f, "a"), ...subs(f, "9")].map((text) => Isbn.to13(text.split(" ")[0])).filter((isbn): isbn is string => isbn !== null);
  const isbns = all("020").flatMap(numbersOf);
  // Each number says for itself what it is bound in. The record of a printed book names the number of the e-book as well.
  const binding = all("020")
    .filter((f) => wantedIsbn === null || numbersOf(f).includes(wantedIsbn))
    .flatMap((f) => [...subs(f, "q"), ...subs(f, "c")])
    .join(" ");
  const carrier = all("338")
    .map((f) => sub(f, "b") + " " + sub(f, "a"))
    .join(" ");
  const online = carrier.includes("cr") || carrier.toLowerCase().includes("online");
  // Another edition that only mentions the number that is looked for. It knows what the book is called and who wrote it, and
  // nothing else of the book in the hand; the e-book of it is no help at all.
  const mentioned = wantedIsbn !== null && !isbns.includes(wantedIsbn);
  if (mentioned && online) return null;
  const imprint = fields.find((f) => f.attributes.tag === "264" && f.attributes.ind2 === "1") ?? field("264") ?? field("260");
  const control008 = record.children.find((c) => c.name === "controlfield" && c.attributes.tag === "008")?.text ?? "";
  const extent = sub(field("300"), "a");

  const filed: string[] = [];
  const main = field("100");
  if (main) filed.push(sub(main, "a"));
  for (const f of all("700")) if (subs(f, "4").some((role) => role === "aut" || role === "cre")) filed.push(sub(f, "a"));
  const creators = Array.from(new Set(filed.map(personName).filter((name) => name.trim() !== "")));

  const languageCode = control008.slice(35, 38).trim();
  const year = extractYear(sub(imprint, "c"));
  let format: BookFormat;
  if (mentioned) format = "UNKNOWN";
  else if (kind === "i") format = "AUDIOBOOK";
  else if (online) format = "EBOOK";
  else format = parseFormat(binding);

  const subtitle = cleanTitle(sub(titleField, "b"));
  const description = sub(field("520"), "a").trim();
  // What publishers and libraries call it: 653 are free keywords, 655 is the genre. The subject headings
  // (650, 689) are left out, for they say what a book is about.
  const terms = [...all("653"), ...all("655")].flatMap((f) => subs(f, "a"));

  return remoteBook({
    title,
    subtitle,
    authors: creators,
    isbn: mentioned ? "" : (wantedIsbn ?? isbns[0] ?? ""),
    publisher: mentioned ? "" : trimEnd(sub(imprint, "b").trim(), ",;:").trim(),
    year: mentioned ? "" : year !== "" ? year : extractYear(control008.slice(7, 11)),
    pageCount: mentioned ? 0 : Number(PAGES.exec(extent)?.[1] ?? FIRST_NUMBER.exec(extent)?.[0] ?? 0) || 0,
    description,
    language: sub(field("041"), "a") !== "" ? sub(field("041"), "a") : /^\p{L}{3}$/u.test(languageCode) ? languageCode : "",
    format,
    source,
    adult: isAdult({ title, subtitle, description, terms }),
  });
}

export function parseMarc(xml: string, source: string, wantedIsbn: string | null = null): RemoteBook[] {
  const document = parseXml(xml);
  if (!document) return [];
  const records = descendants(document).filter((e) => e.name === "record" && e.children.some((child) => child.name === "datafield"));
  const books = records.map((record) => toBook(record, source, wantedIsbn)).filter((book): book is RemoteBook => book !== null);
  if (wantedIsbn === null) return books;
  // A search by ISBN also finds other editions that merely mention the number. They come last, and they name no ISBN (see above).
  return [...books.filter((b) => b.isbn === wantedIsbn), ...books.filter((b) => b.isbn !== wantedIsbn)];
}
