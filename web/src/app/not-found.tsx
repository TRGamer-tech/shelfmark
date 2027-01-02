"use client";

// The page for an address that leads nowhere (components/Missing.tsx). The framework takes it along with every page of the
// site, so here is only the way to it: the imprint is not to bring a bookcase along that is never shown there.

import { lazy } from "react";

const Missing = lazy(() => import("@/components/Missing"));

export default function NotFound() {
  return <Missing />;
}
