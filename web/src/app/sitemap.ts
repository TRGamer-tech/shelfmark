import type { MetadataRoute } from "next";
import { siteAddress } from "@/components/landing/meta";
import { OPEN_PAGES } from "@/lib/pages";

/** The pages anybody may read. A site that does not know its own address has none to give. */
export default function sitemap(): MetadataRoute.Sitemap {
  const site = siteAddress();
  if (!site) return [];
  const full = (path: string) => new URL(path, site).href;
  return OPEN_PAGES.flatMap(({ en, de }) => [en, de].map((path) => ({ url: full(path), alternates: { languages: { en: full(en), de: full(de) } } })));
}
