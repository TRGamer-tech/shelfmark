"use client";

// Every loan the reader is part of: what waits for their word first, then what is on
// its way, what is lent out, what is borrowed, and what is over
// (ui/friends/LoansScreen.kt in the app).

import { useEffect } from "react";
import { useI18n } from "@/components/i18n";
import { useLibrary } from "@/components/library";
import { LoanView } from "@/components/Loans";
import { NotifyCard } from "@/components/NotifyCard";
import { DeskPage } from "@/components/paper/frame";
import { Print, Typed } from "@/components/paper/light";
import { Slip, TitleSlip } from "@/components/paper/papers";
import { IconButton } from "@/components/ui";
import { today } from "@/lib/dates";
import { dueSlip } from "@/lib/dueslip";
import type { Loan, LoanSection } from "@/lib/loans";
import { LOAN_SECTIONS, sectionOf } from "@/lib/loans";
import { serverProblemKey } from "@/lib/supabase/errors";

export default function LoansPage() {
  const { t, plural } = useI18n();
  const { vault, loans, syncFriends, friendsBusy, friendsProblem, lastSync } = useLibrary();

  // Whoever opens this page wants to know now whether something came in.
  useEffect(() => {
    void syncFriends();
  }, [syncFriends]);

  // The book a loan is about, as far as it stands in my own library: mine that I lend, or my copy of one I borrowed.
  const hrefOf = (loan: Loan): string | undefined => {
    const mine = loan.role === "lender" ? vault.books.find((book) => book.id === loan.bookId) : vault.books.find((book) => book.loanId === loan.id);
    return mine ? `/book?id=${mine.id}` : undefined;
  };

  const sections = LOAN_SECTIONS.map((section: LoanSection) => ({ section, loans: loans.filter((loan) => sectionOf(loan) === section) })).filter((entry) => entry.loans.length > 0);
  const { here, away } = dueSlip(loans, today());
  const count = [here > 0 ? plural("slip_here", here) : "", away > 0 ? plural("slip_away", away) : ""].filter((part) => part !== "").join(", ");

  return (
    <DeskPage title={t("loans_title")} titled back="/friends" width={800} className="loans-page" testId="loans-page">
      <TitleSlip title={t("loans_title")} className="loans-head">
        <IconButton icon="refresh" size={22} label={t("server_sync_now")} disabled={friendsBusy} onClick={() => void syncFriends()} data-testid="sync-now" />
        {count !== "" ? (
          <Typed as="p" size={12.5} ink="soft">
            {count}
          </Typed>
        ) : null}
        {friendsProblem ? (
          <p className="problem" role="alert" data-testid="server-problem">
            {t(serverProblemKey(friendsProblem), friendsProblem)}
          </p>
        ) : null}
        {loans.length === 0 && lastSync > 0 ? <Print>{t("loans_empty")}</Print> : null}
      </TitleSlip>
      <div className="loan-sections">
        {sections.map(({ section, loans: listed }) => (
          <section key={section} data-testid={`loans-${section}`}>
            <h2 className="divider">
              <span>{t(`loans_section_${section}`)}</span>
            </h2>
            <div className="loan-slips">
              {listed.map((loan) => (
                <Slip key={loan.id} as="article" testId="loan-card">
                  <LoanView loan={loan} bookHref={hrefOf(loan)} headline />
                </Slip>
              ))}
            </div>
          </section>
        ))}
      </div>
      <NotifyCard />
    </DeskPage>
  );
}
