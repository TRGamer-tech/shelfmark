"use client";

// A page that could not be drawn. Mostly one of its scripts did not arrive when the reader turned to
// it (lib/arrival.ts): then it is loaded anew once by itself. If that does not help, or it is
// something else, the reader is told and has a button to try again. What the frame of the site draws
// itself, the shelf above all, has nets of its own (components/Providers.tsx, global-error.tsx).

import { LostSlip, langHere, useTold } from "@/components/Lost";
import { Waiting } from "@/components/paper/Waiting";

export default function PageError({ error }: { error: Error }) {
  return <main className="splash">{useTold(error) ? <LostSlip lang={langHere()} /> : <Waiting />}</main>;
}
