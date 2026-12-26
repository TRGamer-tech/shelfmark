"use client";

// The book cart (lib/cart.ts): the books that wait to be shelved, how they are to be
// shelved, for all of them and for each one, and shelving them all with one save.

import { useRouter } from "next/navigation";
import { useId, useRef, useState } from "react";
import { BookCover } from "@/components/BookCover";
import { ADD_STATUSES } from "@/components/BookForm";
import { useCart } from "@/components/cart";
import { useI18n } from "@/components/i18n";
import { Icon } from "@/components/icons";
import { ownershipKey, statusKey } from "@/components/labels";
import { useLibrary } from "@/components/library";
import { DeskPage } from "@/components/paper/frame";
import { Print, SmallHeading, Typed } from "@/components/paper/light";
import { Slip, TitleSlip } from "@/components/paper/papers";
import { Choice, Choices, LeatherButton, TickLine, Word } from "@/components/paper/press";
import { PaperConfirm } from "@/components/paper/slips";
import { IconButton } from "@/components/ui";
import type { CartItem, CartSettings } from "@/lib/cart";
import { alreadyHere, settingsOf } from "@/lib/cart";
import type { Ownership } from "@/lib/model";
import { coverAddressOf } from "@/lib/shelf";

const OWNERSHIP_CHOICES: Ownership[] = ["OWNED", "BORROWED", "NOT_OWNED"];

/** The three things that are set for a book on the cart: its list, whose it is, and the reader's own lists. */
function SettingsPicker({ settings, onChange, testId }: { settings: CartSettings; onChange: (patch: Partial<CartSettings>) => void; testId: string }) {
  const { t } = useI18n();
  const { vault } = useLibrary();
  const id = useId();
  return (
    <div className="choice-stack" data-testid={testId}>
      <SmallHeading as="h3" id={`${id}-status`}>
        {t("edit_add_to")}
      </SmallHeading>
      <Choices aria-labelledby={`${id}-status`}>
        {ADD_STATUSES.map((status) => (
          <Choice key={status} selected={settings.status === status} onClick={() => onChange({ status })} data-testid={`${testId}-status-${status}`}>
            {t(statusKey(status))}
          </Choice>
        ))}
      </Choices>
      <SmallHeading as="h3" id={`${id}-own`}>
        {t("book_section_ownership")}
      </SmallHeading>
      <Choices aria-labelledby={`${id}-own`}>
        {OWNERSHIP_CHOICES.map((ownership) => (
          <Choice key={ownership} selected={settings.ownership === ownership} onClick={() => onChange({ ownership })} data-testid={`${testId}-own-${ownership}`}>
            {t(ownershipKey(ownership))}
          </Choice>
        ))}
      </Choices>
      {vault.shelves.length > 0 ? (
        <>
          <SmallHeading as="h3" id={`${id}-lists`}>
            {t("web_add_lists")}
          </SmallHeading>
          <Choices several aria-labelledby={`${id}-lists`}>
            {vault.shelves.map((shelf) => {
              const on = settings.listIds.includes(shelf.id);
              return (
                <Choice key={shelf.id} selected={on} onClick={() => onChange({ listIds: on ? settings.listIds.filter((each) => each !== shelf.id) : [...settings.listIds, shelf.id] })} data-testid={`${testId}-list-${shelf.id}`}>
                  {shelf.name}
                </Choice>
              );
            })}
          </Choices>
        </>
      ) : null}
    </div>
  );
}

function CartRow({ item, open, onToggle }: { item: CartItem; open: boolean; onToggle: () => void }) {
  const { t } = useI18n();
  const { vault } = useLibrary();
  const { cart, takeOff, forOne, likeTheRest, anyway } = useCart();
  const panel = useId();
  const opener = useRef<HTMLButtonElement>(null);
  const settings = settingsOf(cart, item);
  const here = alreadyHere(item, vault.books);
  const lists = vault.shelves.filter((shelf) => settings.listIds.includes(shelf.id)).map((shelf) => shelf.name);
  // How this book will be shelved, in a line: "Read · I own it · Holiday".
  const summary = [t(statusKey(settings.status)), t(ownershipKey(settings.ownership)), ...lists].join(" · ");
  const leftOut = here && !item.anyway;
  return (
    <Slip as="li" kind="card" inside="8px 6px 8px 12px" className={leftOut ? "hit cart-row cart-row-out" : "hit cart-row"} testId="cart-item" data-key={item.key}>
      <button ref={opener} type="button" className="hit-book" aria-expanded={open} aria-controls={open ? panel : undefined} onClick={onToggle} data-testid="cart-item-open">
        <BookCover title={item.book.title} authors={item.book.authors} url={coverAddressOf(item.book)} tiny />
        <span className="hit-words">
          <span className="hit-title" data-testid="cart-item-title">
            {item.book.title}
          </span>
          {item.book.authors.trim() !== "" ? <span className="hit-authors">{item.book.authors}</span> : null}
          <span className="hit-meta" data-testid="cart-item-settings">
            {summary}
          </span>
          {item.own ? (
            <span className="hit-own" data-testid="cart-item-own">
              {t("cart_own")}
            </span>
          ) : null}
          {here ? (
            <span className="hit-here" data-testid="cart-already-here">
              {t("cart_already_here")}
            </span>
          ) : null}
        </span>
        <Icon name="right" size={21} className="cart-row-chevron" />
      </button>
      <IconButton icon="close" size={20} label={`${t("cart_take_off")}: ${item.book.title}`} onClick={() => takeOff(item.key)} data-testid="cart-take-off" />
      {open ? (
        <div id={panel} className="cart-row-panel" role="group" aria-label={item.book.title}>
          <SettingsPicker settings={settings} onChange={(patch) => forOne(item.key, patch)} testId="cart-one" />
          {item.own ? (
            <Word
              icon="refresh"
              onClick={() => {
                likeTheRest(item.key);
                // The button goes with what it undid. The keyboard goes back to the book.
                opener.current?.focus();
              }}
              data-testid="cart-like-rest"
            >
              {t("cart_like_rest")}
            </Word>
          ) : null}
        </div>
      ) : null}
      {here ? (
        <div className="cart-row-anyway">
          <TickLine checked={item.anyway} onChange={(wanted) => anyway(item.key, wanted)} label={t("cart_anyway")} hint={t("web_cart_anyway_hint")} testId="cart-anyway" />
        </div>
      ) : null}
    </Slip>
  );
}

export default function CartPage() {
  const { t, plural } = useI18n();
  const { notify } = useLibrary();
  const { cart, count, forAll, clear, shelving, shelve } = useCart();
  const router = useRouter();
  const [openKey, setOpenKey] = useState<string | null>(null);
  const [clearing, setClearing] = useState(false);
  const leftOut = count - shelving;

  const shelveAll = () => {
    const shelved = shelve();
    notify(plural("cart_shelved", shelved));
    router.push("/");
  };

  return (
    <DeskPage
      title={t("cart_title")}
      titled
      back="/add"
      width={802}
      testId="cart-page"
      action={
        count > 0 ? (
          <LeatherButton icon="check" disabled={shelving === 0} onClick={shelveAll} data-testid="cart-shelve">
            {plural("cart_shelve", shelving)}
          </LeatherButton>
        ) : null
      }
    >
      {count === 0 ? (
        <TitleSlip title={t("cart_title")} testId="cart-empty" className="slip-alone">
          <Print>{t("cart_empty")}</Print>
          <div className="deeds">
            <LeatherButton icon="search" href="/add">
              {t("add_search")}
            </LeatherButton>
          </div>
        </TitleSlip>
      ) : (
        <div className="two-columns">
          <div className="slips">
            <TitleSlip title={t("cart_title")}>
              <Typed as="p" size={13} ink="soft">
                {plural("cart_count", count)}
              </Typed>
            </TitleSlip>
            <Slip testId="cart-for-all">
              <Print as="h2" size={18} weight={600} className="slip-topic">
                {t("cart_for_all")}
              </Print>
              <SettingsPicker settings={cart.forAll} onChange={forAll} testId="cart-all" />
            </Slip>
          </div>
          <div className="slips">
            <ul className="slips" data-testid="cart-list" aria-label={plural("cart_count", count)}>
              {cart.items.map((item) => (
                <CartRow key={item.key} item={item} open={openKey === item.key} onToggle={() => setOpenKey(openKey === item.key ? null : item.key)} />
              ))}
            </ul>
            {/* At the end, and not beside the leather label: the one way to lose the cart is not where the hand goes first. */}
            <Slip as="div">
              <Print size={15} ink="soft">
                {t("cart_each_hint")}
              </Print>
              {leftOut > 0 ? (
                <Print size={15} ink="soft" data-testid="cart-left-out">
                  {plural("web_cart_left_out", leftOut)}
                </Print>
              ) : null}
              <div className="deeds">
                <Word icon="delete" onClick={() => setClearing(true)} data-testid="cart-clear">
                  {t("cart_clear")}
                </Word>
              </div>
            </Slip>
          </div>
        </div>
      )}

      {clearing ? (
        <PaperConfirm
          title={t("cart_clear_title")}
          confirm={t("cart_clear")}
          danger
          onConfirm={() => {
            setClearing(false);
            clear();
          }}
          onClose={() => setClearing(false)}
          testId="cart-clear-dialog"
        />
      ) : null}
    </DeskPage>
  );
}
