import type { MetadataRoute } from "next";
import { siteAddress } from "@/components/landing/meta";
import { CLOSED_PAGES } from "@/lib/pages";

export default function robots(): MetadataRoute.Robots {
  const site = siteAddress();
  return { rules: { userAgent: "*", allow: "/", disallow: CLOSED_PAGES }, ...(site ? { sitemap: new URL("/sitemap.xml", site).href } : {}) };
}
