"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { BookForm } from "@/components/BookForm";
import { useI18n } from "@/components/i18n";
import { useLibrary } from "@/components/library";
import { DeskPage } from "@/components/paper/frame";
import { Print } from "@/components/paper/light";
import { TitleSlip } from "@/components/paper/papers";
import { Word } from "@/components/paper/press";

export default function EditBookPage() {
  const { t } = useI18n();
  const { vault } = useLibrary();
  const router = useRouter();
  const id = Number(useSearchParams().get("id"));
  const book = vault.books.find((b) => b.id === id);
  if (!book) {
    return (
      <DeskPage title={t("edit_title")} titled back="/">
        <TitleSlip title={t("edit_title")}>
          <Print>{t("web_book_missing")}</Print>
          <div className="deeds">
            <Word href="/">{t("web_to_shelf")}</Word>
          </div>
        </TitleSlip>
      </DeskPage>
    );
  }
  // The form starts from the book as it is now and is not disturbed while it is being filled in.
  return <BookForm key={book.id} initial={book} isNew={false} backHref={`/book?id=${book.id}`} onSaved={(saved) => router.replace(`/book?id=${saved}`)} />;
}
