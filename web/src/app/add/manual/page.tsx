"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { BookForm } from "@/components/BookForm";
import { type Draft, takeDraft } from "@/lib/draft";
import { newBook } from "@/lib/model";

/**
 * A new book typed in by hand, starting from whatever the search left as a draft. It goes
 * onto the shelf, or onto the cart, after which the search is open for the next book.
 */
export default function ManualPage() {
  const router = useRouter();
  const [draft] = useState<Draft>(() => takeDraft() ?? { book: newBook({ title: "" }), status: "NONE", listIds: [] });
  // The form is done with then: what comes next takes its place, and Back leads to where it was opened.
  return <BookForm initial={draft.book} chosen={draft} isNew backHref="/add" onSaved={(id) => router.replace(`/book?id=${id}`)} onCarted={() => router.replace("/add")} />;
}
