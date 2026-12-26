// The house rules, in German. The English ones are at /rules. The app links to both.

import type { Metadata, Viewport } from "next";
import { frontViewport } from "@/components/landing/meta";
import { LegalPage, legalMetadata } from "@/components/legal/LegalPage";

export const metadata: Metadata = legalMetadata("de", "rules");
export const viewport: Viewport = frontViewport;

export default function Page() {
  return <LegalPage lang="de" kind="rules" />;
}
