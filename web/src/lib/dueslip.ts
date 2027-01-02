// The due-date slip that looks out of the pocket with the loans (tools/render/reference/PAGES.md,
// "Friends"): which books are out, who has them, and by when they are wanted back. The app writes the
// same slip, and both are held against test/fixtures/paper-cases.json.

import type { Loan } from "./loans.ts";
import { isOut, stillDue, waitingCount } from "./loans.ts";

/** So many lines the slip has. */
export const SLIP_LINES = 4;

/** A line of the slip. */
export interface SlipLine {
  loan: Loan;
  /** Whether the reader has the book. Otherwise the friend has it. */
  mine: boolean;
  /** Wanted back by this day, or null for no fixed date. */
  due: number | null;
  /** The day has passed. On the day itself a book is due, not late. */
  late: boolean;
}

export interface DueSlip {
  lines: SlipLine[];
  /** How many books of friends are with the reader, and how many of the reader's are with friends. */
  here: number;
  away: number;
  /** How many loans wait for the reader's own word. */
  waiting: number;
}

/**
 * What is written on the slip. Only a book that is in the borrower's hands is on it, not one that is asked
 * for or promised. The ones to be back first come first, those without a date last.
 */
export function dueSlip(loans: Loan[], today: number): DueSlip {
  const out = loans.filter(isOut);
  const dated = out.filter((loan) => stillDue(loan) !== null).sort((a, b) => (stillDue(a) ?? 0) - (stillDue(b) ?? 0));
  const open = out.filter((loan) => stillDue(loan) === null);
  const here = out.filter((loan) => loan.role === "borrower").length;
  return {
    lines: [...dated, ...open].slice(0, SLIP_LINES).map((loan) => {
      const due = stillDue(loan);
      return { loan, mine: loan.role === "borrower", due, late: due !== null && due < today };
    }),
    here,
    away: out.length - here,
    waiting: waitingCount(loans),
  };
}
