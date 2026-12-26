// The house rules, in English. The German ones are at /de/regeln. The app links to both.

import type { Metadata, Viewport } from "next";
import { frontViewport } from "@/components/landing/meta";
import { LegalPage, legalMetadata } from "@/components/legal/LegalPage";

export const metadata: Metadata = legalMetadata("en", "rules");
export const viewport: Viewport = frontViewport;

export default function Page() {
  return <LegalPage lang="en" kind="rules" />;
}
