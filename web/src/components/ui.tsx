"use client";

// What the pages share that is no paper: a sign to press, and what may stand in a number field. They
// are plain HTML elements, so keyboard and screen reader work as they do everywhere on the web. The
// words to press, slips, cards and menus are in paper/.

import Link from "next/link";
import type { ButtonHTMLAttributes } from "react";
import { Icon } from "./icons";
import type { IconName } from "./icons";

interface IconButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  icon: IconName;
  /** What the button does, for those who cannot see the icon. */
  label: string;
  size?: number;
}

export function IconButton({ icon, label, size = 24, className, type, ...rest }: IconButtonProps) {
  return (
    <button type={type ?? "button"} className={`icon-btn ${className ?? ""}`} aria-label={label} title={label} {...rest}>
      <Icon name={icon} size={size} />
    </button>
  );
}

export function IconLink({ href, icon, label, testId }: { href: string; icon: IconName; label: string; testId?: string }) {
  return (
    <Link href={href} className="icon-btn" aria-label={label} title={label} data-testid={testId}>
      <Icon name={icon} />
    </Link>
  );
}

/** Digits only, as the number fields of the app. */
export function digits(text: string, max = 6): string {
  return text.replace(/\D/g, "").slice(0, max);
}
