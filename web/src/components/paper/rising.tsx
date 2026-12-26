"use client";

// The slip of a day or of a month: what a tap on the furniture brings. On a phone it slides up from below and the
// page goes on behind it, so that the next tap shows the next one. In a wide window it is pinned to the wall
// beside the furniture.

import Link from "next/link";
import { useEffect, useRef } from "react";
import type { ReactNode } from "react";
import type { Book } from "@/lib/model";
import { useI18n } from "../i18n";
import { IconButton } from "../ui";
import { Print } from "./light";
import { Stamp } from "./marks";
import { Slip } from "./papers";
import { THROWN, usePull } from "./pull";

/** It is pushed down this far before it goes, if it is not thrown. */
const PUSHED = 56;

/**
 * [about] is the date it is about, stamped at its head. It goes with its cross, with Escape and, on a phone, when it is pushed
 * down ([onClose]). Without that it always hangs there.
 */
export function RisingSlip({ about, pinned, onClose, children, testId }: { about: string; pinned: boolean; onClose?: () => void; children: ReactNode; testId?: string }) {
  const { t } = useI18n();
  const slip = useRef<HTMLDivElement>(null);
  const close = useRef(onClose);
  close.current = onClose;
  useEffect(() => {
    const pressed = (event: KeyboardEvent) => {
      if (event.key !== "Escape" || event.defaultPrevented || !close.current || document.querySelector("dialog[open], .index[data-up]")) return;
      event.preventDefault();
      close.current();
    };
    document.addEventListener("keydown", pressed);
    return () => document.removeEventListener("keydown", pressed);
  }, []);
  const pull = usePull({
    begin: (by) => !pinned && by > 0 && !!close.current,
    move: (by) => slip.current?.style.setProperty("translate", `0 ${Math.max(0, by)}px`),
    end: (by, speed) => {
      slip.current?.style.removeProperty("translate");
      if (speed !== null && (speed > THROWN || by > PUSHED)) close.current?.();
    },
  });
  const written = (
    <>
      <header className="rising-head" onPointerDown={pull.onPointerDown}>
        <Stamp size={16}>{about}</Stamp>
        {onClose ? <IconButton icon="close" size={20} label={t("action_close")} onClick={onClose} data-testid="slip-close" /> : null}
      </header>
      <div className="rising-body" key={about}>
        {children}
      </div>
    </>
  );
  if (pinned) {
    return (
      <Slip read className="rising-pinned" tack inside={0} role="region" aria-label={about} aria-live="polite" testId={testId}>
        {written}
      </Slip>
    );
  }
  return (
    <div className="rising">
      <div ref={slip} className="rising-slip paper-slip slip-read on-paper" role="region" aria-label={about} aria-live="polite" data-testid={testId}>
        {written}
      </div>
    </div>
  );
}

/** A book on such a slip, a ruled line that opens it: its title and author, and at the end what there is to say about it. */
export function SlipBook({ book, remark }: { book: Book; remark?: ReactNode }) {
  return (
    <Link href={`/book?id=${book.id}`} className="rising-book" data-testid="slip-book">
      <span>
        <Print as="span" size={17} weight={600}>
          {book.title}
        </Print>{" "}
        {book.authors.trim() !== "" ? (
          <Print as="span" size={14} italic ink="soft">
            {book.authors}
          </Print>
        ) : null}
      </span>
      {remark}
    </Link>
  );
}
