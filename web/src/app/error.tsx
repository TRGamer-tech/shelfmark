"use client";

// A page that could not be drawn. Mostly one of its scripts did not arrive when the reader turned to
// it (lib/arrival.ts): then it is loaded anew once by itself. If that does not help, or it is
// something else, the reader is told and has a button to try again.

import { useEffect, useState } from "react";
import { useI18n } from "@/components/i18n";
import { LostSlip } from "@/components/Lost";
import { Waiting } from "@/components/paper/Waiting";
import { isLostScript, mayLoadAgain } from "@/lib/arrival";

export default function PageError({ error }: { error: Error }) {
  const { lang } = useI18n();
  const [told, setTold] = useState(false);
  useEffect(() => {
    if (isLostScript(error) && navigator.onLine !== false && mayLoadAgain(() => window.sessionStorage, Date.now())) window.location.reload();
    else setTold(true);
  }, [error]);
  return <main className="splash">{told ? <LostSlip lang={lang} /> : <Waiting />}</main>;
}
