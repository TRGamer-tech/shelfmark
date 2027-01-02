// Reporting somebody, or one thing of theirs, to whoever runs the server ("Blocking and
// reporting" in supabase/README.md). The server notes down by itself what there was to see: all
// that is sent is whom and what it is about, the reason, and what the reader has to say.

import type { Loan } from "./loans.ts";
import { givenReason, holdsBook } from "./loans.ts";
import { cut } from "./text.ts";

export const REPORT_REASONS = ["abuse", "hate", "sexual", "spam", "impostor", "other"] as const;
export type ReportReason = (typeof REPORT_REASONS)[number];

/** So much can be written about it, in characters. */
export const REPORT_WORDS = 1000;

/** What a report is about: a person as a whole, a book on their shelf (by its id there), or a loan with them. */
export type Reported = { person: string; name: string } & ({ kind: "person" } | { kind: "book"; bookId: number; title: string } | { kind: "loan"; loan: Loan });

export interface Report {
  person: string;
  reason: ReportReason;
  words: string;
  bookId?: number;
  loanId?: string;
}

export function reportOf(about: Reported, reason: ReportReason, words: string): Report {
  return { person: about.person, reason, words: cut(words.trim(), REPORT_WORDS), ...(about.kind === "book" ? { bookId: about.bookId } : about.kind === "loan" ? { loanId: about.loan.id } : {}) };
}

/** Whether the other side wrote something in a loan that is there to be read: the borrower a note with the question, the lender a reason with the no. */
export function wroteToMe(loan: Loan): boolean {
  return loan.role === "lender" ? loan.note.trim() !== "" : givenReason(loan) !== "";
}

/**
 * Whether blocking the person as well is what is proposed. It is, but for a loan that is still
 * running: a book of one of the two is with the other then, or promised, and they have to find a
 * way to give it back.
 */
export function proposesBlock(about: Reported): boolean {
  return !(about.kind === "loan" && holdsBook(about.loan));
}
