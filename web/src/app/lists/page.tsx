"use client";

// The built-in lists and the reader's own as the drawers of a card catalogue (ui/lists/ListsScreen.kt).
// Picking a list shows its books on the shelf.

import { useState } from "react";
import { useI18n } from "@/components/i18n";
import { statusKey } from "@/components/labels";
import { useLibrary } from "@/components/library";
import type { Drawer } from "@/components/paper/catalogue";
import { Catalogue } from "@/components/paper/catalogue";
import { CardLine, CardLines, IndexCard, WallPage, useIndexCard } from "@/components/paper/frame";
import { Print } from "@/components/paper/light";
import { Slip } from "@/components/paper/papers";
import { PaperConfirm, PaperNameDialog } from "@/components/paper/slips";
import { newId } from "@/lib/ids";
import { STATUS_ORDER } from "@/lib/libraryLogic";
import type { Shelf } from "@/lib/model";
import { createShelf, deleteShelf, renameShelf } from "@/lib/mutations";
import { tiltOf } from "@/lib/paper";

export default function ListsPage() {
  const { t } = useI18n();
  const { vault, mutate } = useLibrary();
  const { push } = useIndexCard();
  const [creating, setCreating] = useState(false);
  const [renaming, setRenaming] = useState<Shelf | null>(null);
  const [deleting, setDeleting] = useState<Shelf | null>(null);

  const lent = vault.books.filter((b) => b.lentTo.trim() !== "").length;
  const borrowed = vault.books.filter((b) => b.ownership === "BORROWED").length;

  // What is being read stands in the box on top of the cabinet. Books that are lent or borrowed get a drawer once there are any.
  const library: Drawer[] = STATUS_ORDER.filter((status) => status !== "READING").map((status) => ({
    key: status,
    href: `/?status=${status}`,
    name: t(statusKey(status)),
    count: vault.books.filter((b) => b.status === status).length,
    testId: `open-${status}`,
  }));
  if (lent > 0) library.push({ key: "lent", href: "/?show=lent", name: t("filter_lent_out"), count: lent, testId: "open-lent" });
  if (borrowed > 0) library.push({ key: "borrowed", href: "/?show=borrowed", name: t("filter_borrowed"), count: borrowed, testId: "open-borrowed" });

  const own: Drawer[] = vault.shelves
    .slice()
    .sort((a, b) => a.position - b.position)
    .map((shelf) => ({
      key: `list_${shelf.id}`,
      href: `/?list=${shelf.id}`,
      name: shelf.name,
      count: vault.links.filter((l) => l.shelfId === shelf.id).length,
      own: {
        menu: `${t("action_more")}: ${shelf.name}`,
        items: [
          { label: t("lists_rename"), icon: "edit", onPick: () => setRenaming(shelf), testId: "rename-list" },
          { label: t("action_delete"), icon: "delete", onPick: () => setDeleting(shelf), testId: "delete-list" },
        ],
      },
      testId: "open-list",
    }));

  return (
    <WallPage title={t("tab_lists")} className="furniture-page" testId="lists-page">
      <IndexCard>
        <CardLines>
          <CardLine icon="add" onClick={() => push(() => setCreating(true))} data-testid="card-new-list">
            {t("lists_new")}
          </CardLine>
          <CardLine icon="settings" href="/settings" data-testid="card-settings">
            {t("settings_title")}
          </CardLine>
        </CardLines>
      </IndexCard>

      <Catalogue
        books={vault.books}
        library={library}
        own={own}
        onNew={() => setCreating(true)}
        hint={
          <Slip className="catalogue-hint" tack tilt={tiltOf("lists_custom_empty")}>
            <Print>{t("lists_custom_empty")}</Print>
          </Slip>
        }
      />

      {creating ? (
        <PaperNameDialog
          title={t("lists_new")}
          label={t("lists_name")}
          initial=""
          onClose={() => setCreating(false)}
          onSave={(name) => {
            setCreating(false);
            void mutate(createShelf(newId(), name, Date.now()));
          }}
        />
      ) : null}
      {renaming ? (
        <PaperNameDialog
          title={t("lists_rename")}
          label={t("lists_name")}
          initial={renaming.name}
          onClose={() => setRenaming(null)}
          onSave={(name) => {
            void mutate(renameShelf(renaming.id, name));
            setRenaming(null);
          }}
        />
      ) : null}
      {deleting ? (
        <PaperConfirm
          title={t("lists_delete_title", deleting.name)}
          text={t("lists_delete_text")}
          confirm={t("action_delete")}
          danger
          onClose={() => setDeleting(null)}
          onConfirm={() => {
            void mutate(deleteShelf(deleting.id));
            setDeleting(null);
          }}
        />
      ) : null}
    </WallPage>
  );
}
