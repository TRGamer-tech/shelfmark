"use client";

// Several books at once: what the title bar of the shelf shows while books are chosen, and the bar
// at the foot of the page with what can be done to all of them. Each of the four is one change to
// the library (lib/several.ts). Afterwards nothing is chosen any more, a notice says what happened,
// and it can be taken back there, all but deleting.

import { useState } from "react";
import { today } from "@/lib/dates";
import { newId } from "@/lib/ids";
import type { Book, Ownership, ReadingStatus } from "@/lib/model";
import { OWNERSHIPS } from "@/lib/model";
import type { Deed, ListWishes, OnList } from "@/lib/several";
import { allChosen, becomeFavourites, chosenBooks, favourBooks, listBooks, moveBooks, onList, ownBooks, removeBooks, shared, toggledAll } from "@/lib/several";
import { useAllChosen, useChoose } from "./choosing";
import type { IconName } from "./icons";
import { Icon } from "./icons";
import { useI18n } from "./i18n";
import { STATUS_CHIPS, ownershipKey, statusKey } from "./labels";
import { useLibrary } from "./library";
import { Button, Chip, ConfirmDialog, Dialog, IconButton, NameDialog } from "./ui";

/** The way out, how many books are chosen, and all or none of those that can be seen now. */
export function SelectHead({ visible, onEnd }: { visible: Book[]; onEnd: () => void }) {
  const { t, plural } = useI18n();
  const { vault } = useLibrary();
  const chosen = useAllChosen();
  const choose = useChoose();
  const seen = visible.map((book) => book.id);
  return (
    <>
      <IconButton icon="close" label={t("select_end")} onClick={onEnd} data-testid="selectEnd" />
      <h1 className="select-count" aria-live="polite" data-testid="selectCount">
        {plural("selected_count", chosenBooks(vault, chosen).length)}
      </h1>
      <Button variant="text" onClick={() => choose(toggledAll(chosen, seen))} disabled={seen.length === 0} data-testid="selectAll">
        {t(allChosen(chosen, seen) ? "select_none" : "select_all")}
      </Button>
    </>
  );
}

/** What can be done to the chosen books. It takes the place of the button that adds a book. */
export function SelectBar({ onDone }: { onDone: () => void }) {
  const { t, plural } = useI18n();
  const { vault, loans, mutate, notify } = useLibrary();
  const chosen = useAllChosen();
  const choose = useChoose();
  const [open, setOpen] = useState<"list" | "ownership" | "delete" | null>(null);
  const books = chosenBooks(vault, chosen);
  const liked = books.length > 0 && !becomeFavourites(books);

  /** Does it, ends the choosing and says what happened: in [text], and how many books are out on a loan and stayed as they were. */
  const act = ({ change, count, undo }: Omit<Deed, "undo"> & Partial<Deed>, text: string, leftAlone = 0) => {
    setOpen(null);
    // Books that stand as wanted already are no reason to save.
    if (count > 0 && change(vault) !== vault) void mutate(change);
    // Nothing is chosen any more, at once: the bar goes a moment later, and of two quick taps the second would take the first one back.
    choose(new Set());
    onDone();
    const left = leftAlone > 0 ? plural("select_left_alone", leftAlone) : undefined;
    // Only the last of them can be taken back: the notice of the next takes its place.
    if (count === 0 && left) notify(left, { about: "select" });
    else notify(text, { about: "select", detail: left, action: undo && { label: t("action_undo"), run: () => void mutate(undo) } });
  };
  const move = (status: ReadingStatus) => act(moveBooks(books, status, today(), Date.now()), plural("select_moved", books.length, t(statusKey(status))));
  const own = (ownership: Ownership) => {
    const deed = ownBooks(books, ownership, loans, Date.now());
    act(deed, plural("select_owned", deed.count, t(ownershipKey(ownership))), deed.leftAlone);
  };
  const favour = () => act(favourBooks(books, Date.now()), plural(liked ? "select_favourite_off" : "select_favourite_on", books.length));
  const list = (wishes: ListWishes) => act(listBooks(vault, books, wishes, Date.now()), plural("select_lists_changed", books.length));
  const remove = () => {
    const deed = removeBooks(books, loans);
    act(deed, plural("select_deleted", deed.count), deed.leftAlone);
  };

  const button = (testId: string, icon: IconName, word: string, onClick: () => void, more?: { "aria-pressed"?: boolean }) => (
    <button type="button" onClick={onClick} disabled={books.length === 0} data-testid={testId} {...more}>
      <Icon name={icon} />
      <span>{word}</span>
    </button>
  );
  return (
    <>
      <div className="select-bar" role="group" aria-label={t("select_books")} data-testid="selectBar">
        {button("selectList", "bookmarks", t("book_section_list"), () => setOpen("list"))}
        {button("selectOwnership", "person", t("book_section_ownership"), () => setOpen("ownership"))}
        {button("selectFavourite", liked ? "heart" : "heartOutline", t("book_favorite"), favour, { "aria-pressed": liked })}
        {button("selectDelete", "delete", t("action_delete"), () => setOpen("delete"))}
      </div>
      {open === "list" ? <ListSheet books={books} onMove={move} onSave={list} onClose={() => setOpen(null)} /> : null}
      {open === "ownership" ? (
        <Dialog title={t("book_section_ownership")} onClose={() => setOpen(null)} testId="selectSheet">
          <div className="chips" role="group" aria-label={t("book_section_ownership")}>
            {OWNERSHIPS.map((ownership) => (
              <Chip key={ownership} selected={shared(books, (book) => book.ownership) === ownership} onClick={() => own(ownership)} data-testid={`selectOwn_${ownership}`}>
                {t(ownershipKey(ownership))}
              </Chip>
            ))}
          </div>
        </Dialog>
      ) : null}
      {open === "delete" ? <ConfirmDialog title={plural("select_delete_title", books.length)} text={t("select_delete_text")} confirm={t("action_delete")} danger testId="select-delete-dialog" onClose={() => setOpen(null)} onConfirm={remove} /> : null}
    </>
  );
}

/**
 * Where the books are to stand: on which of the built-in lists, which moves them at once, and on
 * which lists of the reader's own. A box is half when only some of the books are on the list. The
 * boxes count when they are saved, and one that was not touched changes nothing.
 */
function ListSheet({ books, onMove, onSave, onClose }: { books: Book[]; onMove: (status: ReadingStatus) => void; onSave: (wishes: ListWishes) => void; onClose: () => void }) {
  const { t } = useI18n();
  const { vault } = useLibrary();
  /** What was ticked by hand, where it is not what it was anyway. */
  const [ticked, setTicked] = useState<ReadonlyMap<number, "all" | "none">>(new Map());
  const [made, setMade] = useState<ListWishes["made"]>([]);
  const [naming, setNaming] = useState(false);

  const was = (id: number): OnList => (made.some((list) => list.id === id) ? "all" : onList(vault.links, id, books));
  const tick = (id: number) => {
    const [before, now] = [was(id), ticked.get(id) ?? was(id)];
    // A half box gets all of the books, then none, and then it is half again and nothing is changed.
    const next: OnList = now === "all" ? "none" : now === "none" && before === "some" ? "some" : "all";
    const all = new Map(ticked);
    if (next === before || next === "some") all.delete(id);
    else all.set(id, next);
    setTicked(all);
  };
  const lists = [...vault.shelves, ...made];
  const save = () => {
    const named = (as: "all" | "none") => lists.map((list) => list.id).filter((id) => ticked.get(id) === as);
    onSave({ on: [...named("all"), ...made.map((list) => list.id).filter((id) => !ticked.has(id))], off: named("none"), made });
  };

  return (
    <>
      <Dialog
        title={t("book_section_list")}
        onClose={onClose}
        testId="selectSheet"
        actions={
          <>
            <Button variant="text" onClick={onClose}>
              {t("action_cancel")}
            </Button>
            <Button onClick={save} disabled={ticked.size === 0 && made.length === 0} data-testid="selectSave">
              {t("action_save")}
            </Button>
          </>
        }
      >
        <div className="chips" role="group" aria-label={t("book_section_list")}>
          {STATUS_CHIPS.map((status) => (
            <Chip key={status} selected={shared(books, (book) => book.status) === status} onClick={() => onMove(status)} data-testid={`selectStatus_${status}`}>
              {t(statusKey(status))}
            </Chip>
          ))}
        </div>
        <fieldset className="choice select-lists">
          <legend>{t("book_section_lists")}</legend>
          {lists.map(({ id, name }) => {
            const now = ticked.get(id) ?? was(id);
            return (
              <label key={id} className="choice-row">
                <input
                  type="checkbox"
                  checked={now === "all"}
                  ref={(box) => {
                    if (box) box.indeterminate = now === "some";
                  }}
                  onChange={() => tick(id)}
                  data-testid={`selectOnList_${id}`}
                />
                <span>{name}</span>
              </label>
            );
          })}
          <span>
            <Chip icon="add" onClick={() => setNaming(true)} data-testid="select-new-list">
              {t("lists_new")}
            </Chip>
          </span>
        </fieldset>
      </Dialog>
      {naming ? (
        <NameDialog
          title={t("lists_new")}
          label={t("lists_name")}
          initial=""
          onClose={() => setNaming(false)}
          onSave={(name) => {
            setNaming(false);
            // It is made with everything else, once this is saved.
            setMade([...made, { id: newId(), name }]);
          }}
        />
      ) : null}
    </>
  );
}
