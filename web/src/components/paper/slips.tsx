"use client";

// Slips that come and go: a dialog, a card pulled up from below, a menu, and what is said in passing. They take
// what the old ones took (Dialog, ConfirmDialog, NameDialog and MoreMenu in components/ui.tsx, Notices in
// components/telling.tsx).

import Link from "next/link";
import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import type { ReactNode, RefObject } from "react";
import type { IconName } from "../icons";
import { Icon } from "../icons";
import { useI18n } from "../i18n";
import { IconButton } from "../ui";
import { Tack } from "./papers";
import { RuledField, Word } from "./press";
import { THROWN, usePull } from "./pull";

/** Opens a dialog of the browser over the page while it is there, and gives the focus back to where it came from. */
function useModal(dialog: RefObject<HTMLDialogElement | null>): void {
  // A layout effect, so that closing happens while the dialog is still part of the page. Only then can the
  // focus go back to the button that opened it.
  useLayoutEffect(() => {
    const element = dialog.current;
    const opener = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    if (element && !element.open) element.showModal();
    return () => {
      if (element?.open) element.close();
      if (opener && opener.isConnected && !opener.closest("dialog:not([open])")) opener.focus();
    };
  }, [dialog]);
}

/** What closes it: Escape, and a click on the darkened page around it. */
function closing(dialog: RefObject<HTMLDialogElement | null>, onClose: () => void, keep = false) {
  return {
    onCancel: (event: React.SyntheticEvent) => {
      event.preventDefault();
      // React hands on what happens in a dialog that was opened from this one. Escape closes that one alone.
      if (event.target === dialog.current) onClose();
    },
    onClose: (event: React.SyntheticEvent) => {
      // Pressed again and again, Escape closes a dialog without asking it. One that has to stay for now comes back.
      if (event.target !== dialog.current || dialog.current?.open) return;
      onClose();
      requestAnimationFrame(() => {
        if (dialog.current && !dialog.current.open) dialog.current.showModal();
      });
    },
    onClick: (event: React.MouseEvent) => {
      if (event.target === dialog.current && !keep) onClose();
    },
  };
}

export interface PaperDialogProps {
  title: string;
  onClose: () => void;
  children: ReactNode;
  /** Words at the lower right, the one that goes ahead last. */
  actions?: ReactNode;
  wide?: boolean;
  /** Something was written in it that would be lost: a click beside it does not close it. */
  keep?: boolean;
  testId?: string;
}

/** A modal dialog: a white slip, held by a tack, over the page. The browser's own dialog element keeps the keyboard inside it. */
export function PaperDialog({ title, onClose, children, actions, wide, keep, testId }: PaperDialogProps) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  const { t } = useI18n();
  useModal(ref);
  return (
    <dialog ref={ref} className={wide ? "paper-dialog paper-dialog-wide" : "paper-dialog"} aria-labelledby={id} data-testid={testId} {...closing(ref, onClose, keep)}>
      <div className="paper-slip on-paper paper-dialog-inside">
        <header className="paper-dialog-head">
          <h2 id={id}>{title}</h2>
          <IconButton icon="close" size={20} label={t("action_close")} onClick={onClose} />
        </header>
        <div className="paper-dialog-body">{children}</div>
        {actions ? <footer className="paper-dialog-actions">{actions}</footer> : null}
        <Tack />
      </div>
    </dialog>
  );
}

interface PaperConfirmProps {
  title: string;
  text?: string;
  confirm: string;
  /** It cannot be taken back. All that goes ahead is in red already. */
  danger?: boolean;
  onConfirm: () => void;
  onClose: () => void;
  testId?: string;
}

/** Asks before something is done. */
export function PaperConfirm({ title, text, confirm, onConfirm, onClose, testId }: PaperConfirmProps) {
  const { t } = useI18n();
  return (
    <PaperDialog
      title={title}
      onClose={onClose}
      testId={testId}
      actions={
        <>
          <Word quiet onClick={onClose}>
            {t("action_cancel")}
          </Word>
          <Word onClick={onConfirm} data-testid="confirm">
            {confirm}
          </Word>
        </>
      }
    >
      {text ? <p>{text}</p> : null}
    </PaperDialog>
  );
}

/** Asks for one line of text: the name of a list, of a person, and so on. */
export function PaperNameDialog({ title, label, initial, onSave, onClose, maxLength = 60 }: { title: string; label: string; initial: string; onSave: (name: string) => void; onClose: () => void; maxLength?: number }) {
  const { t } = useI18n();
  const form = useId();
  const [name, setName] = useState(initial);
  const valid = name.trim() !== "";
  return (
    <PaperDialog
      title={title}
      onClose={onClose}
      actions={
        <>
          <Word quiet onClick={onClose}>
            {t("action_cancel")}
          </Word>
          <Word type="submit" form={form} disabled={!valid} data-testid="name-save">
            {t("action_save")}
          </Word>
        </>
      }
    >
      <form
        id={form}
        onSubmit={(event) => {
          event.preventDefault();
          if (valid) onSave(name.trim());
        }}
      >
        <RuledField byHand label={label} value={name} onChange={(event) => setName(event.target.value.slice(0, maxLength))} autoFocus data-testid="name-field" />
      </form>
    </PaperDialog>
  );
}

/** A card pulled up from below, like the one of the index and without a tab. It goes back down with a swipe on its head, with Escape, or with a click beside it. */
export function PulledCard({ title, onClose, children, keep, testId }: { title: string; onClose: () => void; children: ReactNode; keep?: boolean; testId?: string }) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  const { t } = useI18n();
  useModal(ref);
  const head = usePull({
    begin: (by) => {
      if (by < 0 || !ref.current) return false;
      ref.current.dataset.pulled = "";
    },
    move: (by) => ref.current?.style.setProperty("translate", `0 ${Math.max(0, by)}px`),
    end: (by, speed) => {
      const card = ref.current;
      if (!card) return;
      if (speed !== null && (speed > THROWN || by > card.offsetHeight / 3)) return onClose();
      card.style.removeProperty("translate");
    },
  });
  return (
    <dialog ref={ref} className="pulled-card on-paper" aria-labelledby={id} data-testid={testId} {...closing(ref, onClose, keep)}>
      <div className="pulled-card-inside">
        <header className="pulled-card-head" onPointerDown={head.onPointerDown}>
          <h2 id={id}>{title}</h2>
          <IconButton icon="close" size={20} label={t("action_close")} onClick={onClose} />
        </header>
        <div className="pulled-card-body">{children}</div>
      </div>
    </dialog>
  );
}

export interface MenuEntry {
  label: string;
  icon?: IconName;
  onPick: () => void;
  disabled?: boolean;
  testId?: string;
}

/** A few things that can be done, on a slip of card stock below a button with three dots. Escape and a press anywhere else close it. */
export function PaperMenu({ label, items, icon = "more", size, testId, className }: { label: string; items: MenuEntry[]; icon?: IconName; size?: number; testId?: string; className?: string }) {
  const [open, setOpen] = useState(false);
  const wrap = useRef<HTMLDivElement>(null);
  const menu = useRef<HTMLDivElement>(null);
  const button = () => wrap.current?.querySelector<HTMLElement>("[aria-expanded]");
  useEffect(() => {
    if (!open) return;
    const close = (event: MouseEvent | KeyboardEvent) => {
      if (event instanceof KeyboardEvent ? event.key === "Escape" : !wrap.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", close);
    return () => {
      document.removeEventListener("mousedown", close);
      document.removeEventListener("keydown", close);
    };
  }, [open]);
  // Below the last thing on a page there is no room for it: then it opens upwards, clear of the card index.
  useLayoutEffect(() => {
    const box = menu.current?.getBoundingClientRect();
    const dock = parseFloat(getComputedStyle(document.documentElement).getPropertyValue("--dock")) || 0;
    if (box) menu.current?.classList.toggle("menu-up", box.bottom > window.innerHeight - dock && box.top > box.height);
  }, [open]);
  return (
    <div className={className ? `menu-wrap ${className}` : "menu-wrap"} ref={wrap}>
      <IconButton icon={icon} size={size} label={label} aria-expanded={open} onClick={() => setOpen(!open)} data-testid={testId} />
      {open ? (
        <div ref={menu} className="menu paper-menu paper-slip slip-card on-paper" role="group" aria-label={label}>
          {items.map((item) => (
            <button
              key={item.testId ?? item.label}
              type="button"
              className="menu-item"
              disabled={item.disabled}
              onClick={() => {
                // What was chosen goes with the menu, and the keyboard is on its button again.
                button()?.focus();
                setOpen(false);
                item.onPick();
              }}
              data-testid={item.testId}
            >
              {item.icon ? <Icon name={item.icon} size={21} /> : null}
              {item.label}
            </button>
          ))}
        </div>
      ) : null}
    </div>
  );
}

/** Something said in passing (lib/notices.ts). */
export interface PassingNote {
  id: number;
  text: string;
  detail?: string;
  href?: string;
  about?: string;
  /** To take back what it tells of. Pressed once, the slip goes. */
  action?: { label: string; run: () => void };
}

/** What is said in passing: white slips that slide up over the card index. One that leads somewhere is a link, one can carry a word to take back what it tells of, and either takes it away. */
export function PassingSlips({ notices, onFollow }: { notices: PassingNote[]; onFollow: (id: number) => void }) {
  return (
    <div className="toasts passing" role="status" aria-live="polite">
      {notices.map((notice) => {
        const body = (
          <span>
            <span className="toast-text">{notice.text}</span>
            {notice.detail ? <span className="toast-detail">{notice.detail}</span> : null}
          </span>
        );
        const { action } = notice;
        if (notice.href && !action) {
          return (
            <Link key={notice.id} href={notice.href} className="toast toast-link passing-slip paper-slip on-paper" onClick={() => onFollow(notice.id)} data-about={notice.about}>
              {body}
            </Link>
          );
        }
        return (
          <div key={notice.id} className="toast passing-slip paper-slip on-paper" data-about={notice.about}>
            {body}
            {action ? (
              <Word
                onClick={() => {
                  onFollow(notice.id);
                  action.run();
                }}
                data-testid="notice-action"
              >
                {action.label}
              </Word>
            ) : null}
          </div>
        );
      })}
    </div>
  );
}
