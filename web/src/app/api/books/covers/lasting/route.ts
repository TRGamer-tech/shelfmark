// The addresses by number of covers that were kept by ISBN (lib/catalogue/lasting.ts), for many books at once.

import { keptFor } from "@/lib/catalogue/asked";
import { networkFetcher } from "@/lib/catalogue/http";
import { LASTING_AT_ONCE, lastingCovers } from "@/lib/catalogue/lasting";
import * as Isbn from "@/lib/isbn";

export const maxDuration = 30;

export async function GET(request: Request): Promise<Response> {
  const asked = (new URL(request.url).searchParams.get("isbns") ?? "").split(",").slice(0, LASTING_AT_ONCE);
  const isbns = Array.from(new Set(asked.map((isbn) => Isbn.to13(isbn)).filter((isbn) => isbn !== null)));
  if (isbns.length === 0) return Response.json({ covers: {} });
  try {
    return Response.json({ covers: await lastingCovers(networkFetcher(), isbns, AbortSignal.timeout(20_000)) }, { headers: keptFor(3600, 86_400, true) });
  } catch {
    // Then they stay where they are, and are asked about again at the next visit.
    return Response.json({ covers: {} }, { status: 502 });
  }
}
