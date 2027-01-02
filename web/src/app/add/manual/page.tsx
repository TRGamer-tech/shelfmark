"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { BookForm } from "@/components/BookForm";
import { takeDraft } from "@/lib/draft";
import { newBook } from "@/lib/model";

/**
 * A new book typed in by hand, starting from whatever the search left as a draft. It goes
 * onto the shelf, or onto the cart, after which the search is open for the next book.
 */
export default function ManualPage() {
  const router = useRouter();
  const [initial] = useState(() => takeDraft() ?? newBook({ title: "" }));
  // The form is done with then: what comes next takes its place, and Back leads to where it was opened.
  return <BookForm initial={initial} isNew backHref="/add" onSaved={(id) => router.replace(`/book?id=${id}`)} onCarted={() => router.replace("/add")} />;
}
