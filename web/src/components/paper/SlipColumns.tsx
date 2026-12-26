"use client";

import type { ReactNode } from "react";
import { useWide } from "./frame";

/** The room two columns of slips take, with what is free around them (DeskPage, width). */
const TWO_COLUMNS = 380 + 14 + 380 + 28;

/** How wide a page is whose slips stand in two columns in a wide window. */
export function useColumnsWidth(): number | undefined {
  return useWide() ? TWO_COLUMNS : undefined;
}

/** Slips below each other on a phone, and in a wide window in columns beside each other: papers do not get larger there, there are more of them side by side. */
export function SlipColumns({ children }: { children: ReactNode[] }) {
  return (
    <div className="slip-columns">
      {children.map((slips, i) => (
        <div key={i} className="slip-column">
          {slips}
        </div>
      ))}
    </div>
  );
}
