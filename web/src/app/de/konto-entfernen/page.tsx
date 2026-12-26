// How to delete an account, in German. The English one is at /delete-account. Google Play links to it.

import type { Metadata, Viewport } from "next";
import { frontViewport } from "@/components/landing/meta";
import { LegalPage, legalMetadata } from "@/components/legal/LegalPage";

export const metadata: Metadata = legalMetadata("de", "removal");
export const viewport: Viewport = frontViewport;

export default function Page() {
  return <LegalPage lang="de" kind="removal" />;
}
