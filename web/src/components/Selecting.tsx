"use client";

// Several books at once: the card that stands at the lower edge while books are chosen, with how many
// they are and what can be done to all of them. Each of the four is one change to the library
// (lib/several.ts). Afterwards nothing is chosen any more, a notice says what happened, and it can be
// taken back there, all but deleting.

import { useId, useState } from "react";
import type { ReactNode } from "react";
import { today } from "@/lib/dates";
import { newId } from "@/lib/ids";
import type { Book, Ownership, ReadingStatus } from "@/lib/model";
import { OWNERSHIPS } from "@/lib/model";
import type { Deed, ListWishes, OnList } from "@/lib/several";
import { allChosen, becomeFavourites, chosenBooks, favourBooks, listBooks, moveBooks, onList, ownBooks, removeBooks, shared, toggledAll } from "@/lib/several";
import { useAllChosen, useChoose } from "./choosing";
import { useI18n } from "./i18n";
import { Icon } from "./icons";
import { STATUS_CHIPS, ownershipKey, statusKey } from "./labels";
import { useLibrary } from "./library";
import { CardDeed, CardDeeds, CardHeading, IndexCard } from "./paper/frame";
import { Choice, Choices, TickLine, Word } from "./paper/press";
import { PaperConfirm, PaperNameDialog, PulledCard } from "./paper/slips";

/**
 * The card for several books. While they are chosen it stands in the place of the card index: how many they are is on
 * its tab, with the way out, and on it are the word for all or none of those that can be seen now and what can be done
 * with them. What the card of the shelf has to look for books, and to show them another way ([finding]), unfolds here too.
 */
export function SelectCard({ visible, finding, onDone }: { visible: Book[]; finding: ReactNode; onDone: () => void }) {
  const { t, plural } = useI18n();
  const { vault, loans, mutate, notify } = useLibrary();
  const chosen = useAllChosen();
  const choose = useChoose();
  const [open, setOpen] = useState<"list" | "ownership" | "delete" | null>(null);
  const [looking, setLooking] = useState(false);
  const id = useId();
  const seen = visible.map((book) => book.id);
  const books = chosenBooks(vault, chosen);
  const liked = books.length > 0 && !becomeFavourites(books);

  /** Does it, ends the choosing and says what happened: in [text], and how many books are out on a loan and stayed as they were. */
  const act = ({ change, count, undo }: Omit<Deed, "undo"> & Partial<Deed>, text: string, leftAlone = 0) => {
    setOpen(null);
    // Books that stand as wanted already are no reason to save.
    if (count > 0 && change(vault) !== vault) void mutate(change);
    // Nothing is chosen any more, at once: the card goes a moment later, and of two quick taps the second would take the first one back.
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

  const none = books.length === 0;
  return (
    <>
      <IndexCard standing label={plural("selected_count", books.length)} testId="selectCount" onEnd={onDone} endLabel={t("select_end")}>
        <div className="select-head">
          <Word quiet aria-expanded={looking} aria-controls={`${id}-finding`} onClick={() => setLooking(!looking)} data-testid="selectShow">
            {t("library_show")}
            <Icon name="left" size={18} className="select-arrow" />
          </Word>
          <Word onClick={() => choose(toggledAll(chosen, seen))} disabled={seen.length === 0} data-testid="selectAll">
            {t(allChosen(chosen, seen) ? "select_none" : "select_all")}
          </Word>
        </div>
        <div id={`${id}-finding`} hidden={!looking} className="select-finding">
          {looking ? finding : null}
        </div>
        <CardDeeds label={t("select_books")} testId="selectBar">
          <CardDeed icon="bookmarks" disabled={none} onClick={() => setOpen("list")} data-testid="selectList">
            {t("book_section_list")}
          </CardDeed>
          <CardDeed icon="person" disabled={none} onClick={() => setOpen("ownership")} data-testid="selectOwnership">
            {t("book_section_ownership")}
          </CardDeed>
          <CardDeed icon={liked ? "heart" : "heartOutline"} disabled={none} onClick={favour} aria-pressed={liked} data-testid="selectFavourite">
            {t("book_favorite")}
          </CardDeed>
          <CardDeed icon="delete" disabled={none} onClick={() => setOpen("delete")} data-testid="selectDelete">
            {t("action_delete")}
          </CardDeed>
        </CardDeeds>
      </IndexCard>
      {open === "list" ? <ListSheet books={books} onMove={move} onSave={list} onClose={() => setOpen(null)} /> : null}
      {open === "ownership" ? (
        <PulledCard title={t("book_section_ownership")} onClose={() => setOpen(null)} testId="selectSheet">
          <Choices label={t("book_section_ownership")}>
            {OWNERSHIPS.map((ownership) => (
              <Choice key={ownership} selected={shared(books, (book) => book.ownership) === ownership} onClick={() => own(ownership)} data-testid={`selectOwn_${ownership}`}>
                {t(ownershipKey(ownership))}
              </Choice>
            ))}
          </Choices>
        </PulledCard>
      ) : null}
      {open === "delete" ? <PaperConfirm title={plural("select_delete_title", books.length)} text={t("select_delete_text")} confirm={t("action_delete")} danger testId="select-delete-dialog" onClose={() => setOpen(null)} onConfirm={remove} /> : null}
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
      <PulledCard title={t("book_section_list")} onClose={onClose} testId="selectSheet">
        <Choices label={t("book_section_list")}>
          {STATUS_CHIPS.map((status) => (
            <Choice key={status} selected={shared(books, (book) => book.status) === status} onClick={() => onMove(status)} data-testid={`selectStatus_${status}`}>
              {t(statusKey(status))}
            </Choice>
          ))}
        </Choices>
        <fieldset className="tick-lists">
          <CardHeading as="legend">{t("book_section_lists")}</CardHeading>
          {lists.map(({ id, name }) => {
            const now = ticked.get(id) ?? was(id);
            return <TickLine key={id} label={name} checked={now === "all"} half={now === "some"} onChange={() => tick(id)} testId={`selectOnList_${id}`} />;
          })}
        </fieldset>
        <div className="deeds">
          <Word icon="add" onClick={() => setNaming(true)} data-testid="select-new-list">
            {t("lists_new")}
          </Word>
          <span className="grow" />
          <Word quiet onClick={onClose}>
            {t("action_cancel")}
          </Word>
          <Word onClick={save} disabled={ticked.size === 0 && made.length === 0} data-testid="selectSave">
            {t("action_save")}
          </Word>
        </div>
      </PulledCard>
      {naming ? (
        <PaperNameDialog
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
