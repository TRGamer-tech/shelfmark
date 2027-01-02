// Hands a book from the search to the form for typing one in, without squeezing it
// through the address of the page.

import type { Book, ReadingStatus } from "./model.ts";

/** What was chosen for a book where it was found: the list it goes onto, and lists of the reader's own. */
export interface Chosen {
  status: ReadingStatus;
  listIds: readonly number[];
}

export interface Draft extends Chosen {
  book: Book;
}

let draft: Draft | null = null;

export function setDraft(next: Draft | null): void {
  draft = next;
}

/** The book that was left for the form, if any. It is handed out once. */
export function takeDraft(): Draft | null {
  const left = draft;
  draft = null;
  return left;
}
