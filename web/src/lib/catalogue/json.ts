// Small helpers for reading the loosely shaped JSON the catalogues answer with.

export type Json = Record<string, unknown>;

export function parseObject(body: string): Json | null {
  try {
    return asObject(JSON.parse(body));
  } catch {
    return null;
  }
}

export function asObject(value: unknown): Json | null {
  return typeof value === "object" && value !== null && !Array.isArray(value) ? (value as Json) : null;
}

export function str(object: Json | null | undefined, key: string): string | null {
  const value = object?.[key];
  return typeof value === "string" ? value : null;
}

/** The largest whole number the app knows. It reads everything beyond it as no number, and so does the website: a library that holds one cannot be opened on a phone. */
const INT_MAX = 2_147_483_647;

export function int(object: Json | null | undefined, key: string): number | null {
  const value = object?.[key];
  // Some catalogues send numbers as text.
  const number = typeof value === "string" && /^-?\d+$/.test(value) ? Number(value) : value;
  return typeof number === "number" && Number.isInteger(number) && Math.abs(number) <= INT_MAX ? number : null;
}

export function array(object: Json | null | undefined, key: string): unknown[] | null {
  const value = object?.[key];
  return Array.isArray(value) ? value : null;
}

export function strings(object: Json | null | undefined, key: string): string[] {
  return (array(object, key) ?? []).filter((item): item is string => typeof item === "string");
}

/** Open Library stores long texts either as a plain string or as {"type": ..., "value": ...}. */
export function textValue(value: unknown): string {
  if (typeof value === "string") return value.trim();
  const object = asObject(value);
  return (str(object, "value") ?? "").trim();
}
