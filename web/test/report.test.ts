// Blocking and reporting (src/lib/report.ts and the calls in src/lib/supabase/api.ts), see
// "Blocking and reporting" in supabase/README.md.

import assert from "node:assert/strict";
import { test } from "node:test";
import type { Loan } from "../src/lib/loans.ts";
import { LOAN_STATES, readLoan } from "../src/lib/loans.ts";
import { REPORT_REASONS, REPORT_WORDS, proposesBlock, reportOf, wroteToMe } from "../src/lib/report.ts";
import { makeApi } from "../src/lib/supabase/api.ts";
import { reasonOf } from "../src/lib/sync.ts";

const BEN = "22222222-2222-4222-8222-222222222222";
const LOAN = "3f2a9c1e-7b4d-4e8a-9c0d-112233445566";
const loan = (fields: Partial<Loan> = {}): Loan => ({ ...readLoan({ id: LOAN, role: "lender", peer: BEN, peerName: "Ben", bookId: 7, book: { title: "Emma" }, state: "asked", askedAt: 1, updatedAt: 1, byMe: false })!, ...fields });

/** A server that notes what it is asked and answers with [answer]. */
function played(answer: { data?: unknown; error?: { code?: string; message: string }; status?: number } = {}) {
  const asked: [string, unknown][] = [];
  const client = {
    rpc: (name: string, args: unknown) => {
      asked.push([name, args]);
      return Promise.resolve({ data: { ok: true }, error: null, status: 200, ...answer });
    },
  };
  return { asked, api: makeApi(client as unknown as Parameters<typeof makeApi>[0]) };
}

test("what is sent says whom and what it is about, why, and in the reader's words, and nothing of what there was to see", async () => {
  const { asked, api } = played();
  await api.report(reportOf({ kind: "person", person: BEN, name: "Ben" }, "spam", ""));
  await api.report(reportOf({ kind: "book", person: BEN, name: "Ben", bookId: 71, title: "Krabat" }, "hate", "  Look at the review.  "));
  await api.report(reportOf({ kind: "loan", person: BEN, name: "Ben", loan: loan() }, "abuse", "x".repeat(REPORT_WORDS + 5)));
  assert.deepEqual(asked, [
    ["shelfmark_report", { p_person: BEN, p_reason: "spam", p_words: "" }],
    ["shelfmark_report", { p_person: BEN, p_reason: "hate", p_words: "Look at the review.", p_book: 71 }],
    ["shelfmark_report", { p_person: BEN, p_reason: "abuse", p_words: "x".repeat(REPORT_WORDS), p_loan: LOAN }],
  ]);
  // The six reasons of the server, in the order they are offered.
  assert.deepEqual([...REPORT_REASONS], ["abuse", "hate", "sexual", "spam", "impostor", "other"]);
});

test("blocking gives back the new friend code, and what a server from before that says is told apart", async () => {
  const { asked, api } = played({ data: { ok: true, code: "ABCDEFGHJK" } });
  assert.equal(await api.block(BEN), "ABCDEFGHJK");
  await api.unblock(BEN);
  assert.deepEqual(asked, [["shelfmark_block", { p_person: BEN }], ["shelfmark_unblock", { p_person: BEN }]]);
  const old = played({ data: null, error: { code: "PGRST202", message: "Could not find the function public.shelfmark_block in the schema cache" }, status: 404 });
  await assert.rejects(old.api.block(BEN), (error) => reasonOf(error) === "setup");
  const stranger = played({ data: null, error: { code: "P0001", message: "shelfmark:unknown_person" }, status: 400 });
  await assert.rejects(stranger.api.report(reportOf({ kind: "person", person: BEN, name: "Ben" }, "spam", "")), (error) => reasonOf(error) === "unknown_person");
});

test("a loan can be reported where the other side wrote something, not for the reader's own words", () => {
  // The borrower writes a note with the question. For the lender it is theirs, for the borrower their own.
  assert.equal(wroteToMe(loan({ note: "Give it here" })), true);
  assert.equal(wroteToMe(loan({ note: "Give it here", role: "borrower" })), false);
  assert.equal(wroteToMe(loan({ note: "  " })), false);
  // The lender gives a reason with a no, or when a yes is taken back.
  for (const state of ["declined", "cancelled"] as const) {
    assert.equal(wroteToMe(loan({ role: "borrower", state, reason: "Never" })), true, state);
    assert.equal(wroteToMe(loan({ role: "lender", state, reason: "Never" })), false, state);
    // "Taken" is a word of the server: somebody else got the book.
    assert.equal(wroteToMe(loan({ role: "borrower", state, reason: "taken" })), false, state);
  }
  // Of somebody who is blocked the server hands out no words, and there is nothing to report.
  assert.equal(wroteToMe(loan({ note: "" })), false);
});

test("blocking as well is proposed for everything but a loan that is still running", () => {
  assert.equal(proposesBlock({ kind: "person", person: BEN, name: "Ben" }), true);
  assert.equal(proposesBlock({ kind: "book", person: BEN, name: "Ben", bookId: 1, title: "Emma" }), true);
  const running = LOAN_STATES.filter((state) => !proposesBlock({ kind: "loan", person: BEN, name: "Ben", loan: loan({ state }) }));
  // A question nobody answered ends with the block, and one that is over is over.
  assert.deepEqual(running, ["agreed", "handed", "on_loan", "given_back"]);
});
