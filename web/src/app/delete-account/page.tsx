// How to delete an account, in English. The German one is at /de/konto-entfernen. Google Play links to it.

import type { Metadata, Viewport } from "next";
import { frontViewport } from "@/components/landing/meta";
import { LegalPage, legalMetadata } from "@/components/legal/LegalPage";

export const metadata: Metadata = legalMetadata("en", "removal");
export const viewport: Viewport = frontViewport;

export default function Page() {
  return <LegalPage lang="en" kind="removal" />;
}
