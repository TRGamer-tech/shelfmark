"use client";

// Signing out. What could not be saved yet lives in this page alone and is gone with it, so nobody is signed out over
// it without being asked.

import { useRef, useState } from "react";
import type { ReactNode } from "react";
import { useAuth } from "./auth";
import { useI18n } from "./i18n";
import { useLibrary } from "./library";
import { PaperConfirm } from "./paper/slips";

/** So long a save that is on its way is waited for before the reader is asked, in milliseconds. */
const PATIENCE = 6000;

/** [leave] saves what waits, tries once more where that did not work, and signs out. [busy] is that meanwhile, and [question] what is asked when it is still not saved. */
export function useLeaving(): { leave: () => void; busy: boolean; question: ReactNode } {
  const { t } = useI18n();
  const { signOut } = useAuth();
  const { status, settled, retry } = useLibrary();
  const [state, setState] = useState<"here" | "saving" | "asking">("here");
  const open = useRef(true);
  open.current = status !== "failed" && status !== "loading";

  const leave = async () => {
    if (state !== "here") return;
    setState("saving");
    const saved = async () => {
      if (await settled()) return true;
      // A library that could not be opened is not written to, so there is nothing to try.
      if (!open.current) return false;
      retry();
      return settled();
    };
    const late = new Promise<boolean>((resolve) => window.setTimeout(resolve, PATIENCE, false));
    if (await Promise.race([saved(), late])) await signOut();
    else setState("asking");
  };

  return {
    leave: () => void leave(),
    busy: state === "saving",
    question:
      state === "asking" ? (
        <PaperConfirm
          title={t("web_unsaved_leave")}
          text={t("web_unsaved_leave_text")}
          confirm={t("web_unsaved_leave_anyway")}
          danger
          testId="unsaved-dialog"
          onClose={() => setState("here")}
          onConfirm={() => void signOut()}
        />
      ) : null,
  };
}
