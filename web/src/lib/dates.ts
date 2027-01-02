// Reading dates are days since 1970-01-01 in local time (LocalDate.toEpochDay in the
// app), which keeps them free of time zone surprises. Moments are milliseconds.

export const DAY_MS = 86_400_000;

export interface Ymd {
  year: number;
  /** 1 to 12. */
  month: number;
  day: number;
}

/** What a moment looks like on the clock of some place. */
export interface ClockParts extends Ymd {
  hour: number;
  /** 1 = Monday to 7 = Sunday, as java.time counts. */
  weekday: number;
}

/** Turns a moment into a local date and time. Tests use UTC, the browser its own zone. */
export interface Zone {
  parts(millis: number): ClockParts;
}

export const utcZone: Zone = {
  parts(millis) {
    const d = new Date(millis);
    return { year: d.getUTCFullYear(), month: d.getUTCMonth() + 1, day: d.getUTCDate(), hour: d.getUTCHours(), weekday: ((d.getUTCDay() + 6) % 7) + 1 };
  },
};

export const localZone: Zone = {
  parts(millis) {
    const d = new Date(millis);
    return { year: d.getFullYear(), month: d.getMonth() + 1, day: d.getDate(), hour: d.getHours(), weekday: ((d.getDay() + 6) % 7) + 1 };
  },
};

export function toEpochDay(year: number, month: number, day: number): number {
  // Date.UTC takes the years 0 to 99 as 1900 to 1999, and a year that is being typed begins as one of them.
  const millis = year >= 0 && year < 100 ? new Date(0).setUTCFullYear(year, month - 1, day) : Date.UTC(year, month - 1, day);
  return Math.floor(millis / DAY_MS);
}

export function fromEpochDay(epochDay: number): Ymd {
  const d = new Date(epochDay * DAY_MS);
  return { year: d.getUTCFullYear(), month: d.getUTCMonth() + 1, day: d.getUTCDate() };
}

/** 1 = Monday to 7 = Sunday. */
export function weekdayOf(epochDay: number): number {
  // 1970-01-01 was a Thursday.
  return ((((epochDay + 3) % 7) + 7) % 7) + 1;
}

/** Noon of a day on the reader's own clock, as a moment. */
export function localNoon(epochDay: number): number {
  const { year, month, day } = fromEpochDay(epochDay);
  return new Date(year, month - 1, day, 12, 0, 0, 0).getTime();
}

/** Noon of a day in UTC, for tests. */
export function utcNoon(epochDay: number): number {
  return epochDay * DAY_MS + 12 * 3_600_000;
}

export function dayOf(millis: number, zone: Zone): number {
  const p = zone.parts(millis);
  return toEpochDay(p.year, p.month, p.day);
}

/**
 * Remembers what was counted last over the days of a library. The figures, every goal and every drawing of a page ask the same
 * of the same books and sessions, which stay the same objects until something changes. Somebody who travels is counted anew.
 */
export function onceForALibrary<B, S, T>(count: (books: B, sessions: S, zone: Zone) => T): (books: B, sessions: S, zone: Zone) => T {
  let last: { books: B; sessions: S; zone: Zone; place: string; counted: T } | null = null;
  return (books, sessions, zone) => {
    const place = Intl.DateTimeFormat().resolvedOptions().timeZone;
    if (last?.books !== books || last.sessions !== sessions || last.zone !== zone || last.place !== place) last = { books, sessions, zone, place, counted: count(books, sessions, zone) };
    return last.counted;
  };
}

export function todayIn(zone: Zone, now: number = Date.now()): number {
  return dayOf(now, zone);
}

/** Today as the reader's own calendar has it. */
export function today(): number {
  return todayIn(localZone);
}

export function daysInMonth(year: number, month: number): number {
  return new Date(Date.UTC(year, month, 0)).getUTCDate();
}

export function isLeapYear(year: number): boolean {
  return daysInMonth(year, 2) === 29;
}

/** "2026-11-23", the value of a date field in a form. Empty for no date. */
export function toIsoDate(epochDay: number | null | undefined): string {
  if (epochDay === null || epochDay === undefined) return "";
  const { year, month, day } = fromEpochDay(epochDay);
  return `${String(year).padStart(4, "0")}-${String(month).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
}

export function fromIsoDate(text: string): number | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(text.trim());
  if (!match) return null;
  return toEpochDay(Number(match[1]), Number(match[2]), Number(match[3]));
}

/** The days a calendar has a name for, here the years 53 to 9909. Asked for any other one the browser throws, and the whole page is gone. */
const isDay = (epochDay: number | null | undefined): epochDay is number => typeof epochDay === "number" && epochDay > -700_000 && epochDay < 2_900_000;

/** The day as people write it, e.g. "23 Nov 2026" or "23.11.2026". Empty for none, and for one that is none. */
export function formatDay(epochDay: number | null | undefined, locale: string): string {
  if (!isDay(epochDay)) return "";
  return new Intl.DateTimeFormat(locale, { dateStyle: "medium", timeZone: "UTC" }).format(new Date(epochDay * DAY_MS));
}

/** The day without its year, e.g. "20 Mar" or "20. März". */
export function dayAndMonth(epochDay: number | null | undefined, locale: string): string {
  if (!isDay(epochDay)) return "";
  return new Intl.DateTimeFormat(locale, { day: "numeric", month: "short", timeZone: "UTC" }).format(new Date(epochDay * DAY_MS));
}

export function formatMoment(millis: number, locale: string, withTime = false): string {
  if (!isDay(millis / DAY_MS)) return "";
  return new Intl.DateTimeFormat(locale, withTime ? { dateStyle: "medium", timeStyle: "short" } : { dateStyle: "medium" }).format(new Date(millis));
}
