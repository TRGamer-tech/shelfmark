"use client";

// Books that are meant for adults: whether this reader wants to see them, and the question that comes first
// (ui/add/AgeQuestion.kt).

import { useCallback, useSyncExternalStore } from "react";
import { adultsWanted, wantAdults, watchAdults } from "@/lib/adults";
import { useAuth } from "./auth";
import { useI18n } from "./i18n";
import { PaperConfirm } from "./paper/slips";

/** Whether the search shows them to the reader who is signed in, and the way to change it. */
export function useAdultBooks(): [boolean, (wanted: boolean) => void] {
  const id = useAuth().user?.id;
  const wanted = useSyncExternalStore(
    watchAdults,
    () => adultsWanted(id),
    () => false,
  );
  const want = useCallback((next: boolean) => (id ? wantAdults(id, next) : undefined), [id]);
  return [wanted, want];
}

/** Asked before the first of them is shown. With [found] it is about a book that somebody has in hand, or tapped on. */
export function AgeQuestion({ found, onYes, onClose }: { found?: boolean; onYes: () => void; onClose: () => void }) {
  const { t } = useI18n();
  const text = t("adult_question_text");
  return (
    <PaperConfirm
      title={t("adult_question_title")}
      text={found ? `${t("adult_this_book")} ${text}` : text}
      confirm={t("adult_question_yes")}
      onConfirm={onYes}
      onClose={onClose}
      testId="age-question"
    />
  );
}
