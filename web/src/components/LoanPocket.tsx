"use client";

// The way to the loans: a pocket of brown card, as it is glued into the books of a library, and the due-date
// slip that looks out of it. What stands on the slip is worked out in lib/dueslip.ts.

import Link from "next/link";
import { Fragment, useId } from "react";
import { dueLine } from "@/lib/loans";
import { formatDay, today } from "@/lib/dates";
import { dueSlip } from "@/lib/dueslip";
import type { SlipLine } from "@/lib/dueslip";
import { stampDay } from "@/lib/stamps";
import { useI18n } from "./i18n";
import { useLibrary } from "./library";
import { Fitted, Hand, Print } from "./paper/light";
import { Stamp } from "./paper/marks";
import { Slip } from "./paper/papers";

export function LoanPocket() {
  const { t, plural, lang, locale } = useI18n();
  const { vault, loans } = useLibrary();
  const id = useId();
  const slip = dueSlip(loans, today());
  const nameOf = ({ loan }: SlipLine) => (loan.peerName.trim() !== "" ? loan.peerName : t("friends_someone"));
  // What is lent and borrowed by hand is no loan between friends and not on the slip. The pocket does not say that there is nothing then.
  const byHand = vault.books.some((book) => book.lentTo.trim() !== "" || book.ownership === "BORROWED");
  const count = [slip.here > 0 ? plural("slip_here", slip.here) : "", slip.away > 0 ? plural("slip_away", slip.away) : ""].filter((part) => part !== "").join(", ");
  const inside = count !== "" ? count : byHand ? "" : t("slip_none");
  const waiting = slip.waiting > 0 ? plural("web_loans_waiting", slip.waiting) : "";

  return (
    <div className="loan-pocket" data-lines={slip.lines.length}>
      <Link href="/friends/loans" className="loan-pocket-open" aria-describedby={slip.lines.length > 0 ? `${id}-due` : undefined} data-testid="open-loans">
        {slip.lines.length > 0 ? (
          <Slip as="div" tilt={0.7} inside="13px 16px 0" className="due-slip" aria-hidden="true">
            <Print as="div" size={13} className="due-slip-title">
              {t("slip_title")}
            </Print>
            <div className="due-slip-lines">
              <span className="due-slip-head">{t("quote_book")}</span>
              <span className="due-slip-head">{t("slip_with")}</span>
              <span className="due-slip-head">{t("loan_due_date")}</span>
              {slip.lines.map((line) => (
                <Fragment key={line.loan.id}>
                  <Print as="span" size={15}>
                    {line.loan.book.title}
                  </Print>
                  <Hand size={19}>
                    <Fitted>{line.mine ? t("slip_me") : nameOf(line)}</Fitted>
                  </Hand>
                  <span>
                    {line.due === null ? (
                      <span className="due-slip-dash" />
                    ) : (
                      <Stamp size={12.5} ink={line.late ? "red" : "violet"}>
                        {stampDay(line.due, lang)}
                      </Stamp>
                    )}
                  </span>
                </Fragment>
              ))}
              <span className="due-slip-rest" />
              <span className="due-slip-rest" />
              <span className="due-slip-rest" />
            </div>
            {slip.lines.some((line) => line.late) ? (
              <Stamp boxed ink="red" tilt={-7} className="due-slip-late">
                {t("slip_overdue")}
              </Stamp>
            ) : null}
          </Slip>
        ) : null}
        <span className="pocket">
          <span className="pocket-card slip-manila">
            <span className="pocket-title">{t("loans_title")}</span>
            <span className="pocket-inside">{inside}</span>
          </span>
        </span>
        {waiting !== "" ? (
          <>
            <span className="count-flag" title={waiting} aria-hidden="true">
              {slip.waiting}
            </span>
            <span className="sr-only" data-testid="loans-waiting">
              {waiting}
            </span>
          </>
        ) : null}
      </Link>
      {slip.lines.length > 0 ? (
        <p id={`${id}-due`} className="sr-only">
          {slip.lines
            .map((line) => {
              // What I gave back has a date on its loan still, and none on the slip.
              const due = line.due === null && line.loan.dueOn !== null ? null : dueLine(line.loan, today());
              return [t(line.mine ? "loan_line_borrower" : "loan_line_lender", line.loan.book.title, nameOf(line)), due ? (due.day === null ? t(due.key) : t(due.key, formatDay(due.day, locale))) : ""].filter((part) => part !== "").join(": ");
            })
            .join(". ")}
        </p>
      ) : null}
    </div>
  );
}
