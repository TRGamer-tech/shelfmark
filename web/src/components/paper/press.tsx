"use client";

// Things to press. A button is a thing that belongs where it lies: the leather label of a spine for the main
// action of a page, a highlighter for a new quote, brass on wood, and on paper words, underlined or circled in
// red pencil, boxes to tick and ruled lines to write on. All of them take what the old buttons, chips, switches
// and fields took (components/ui.tsx).

import Link from "next/link";
import { createContext, useContext, useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import type { AnchorHTMLAttributes, ButtonHTMLAttributes, CSSProperties, HTMLAttributes, InputHTMLAttributes, KeyboardEvent, ReactNode, SelectHTMLAttributes, TextareaHTMLAttributes } from "react";
import type { IconName } from "../icons";
import { Icon } from "../icons";
import { Fitted, useBinding, useLight } from "./light";
import { PencilCircle, TickMark, Underlined } from "./marks";
import { Tack } from "./papers";
import { finished, useTinted } from "./tint";

interface AsButton extends ButtonHTMLAttributes<HTMLButtonElement> {
  href?: undefined;
}
interface AsLink extends AnchorHTMLAttributes<HTMLAnchorElement> {
  href: string;
  /** The page it leads to takes the place of this one in the history. */
  replace?: boolean;
  /** It leads to a file or away from the site, not to another page of it. */
  out?: boolean;
  disabled?: undefined;
}
/** With an address it is a link, otherwise a button. */
export type Pressable = AsButton | AsLink;

export function Press(props: Pressable) {
  if (props.href !== undefined) {
    const { disabled: _, out, replace, ...link } = props;
    return out ? <a {...link} /> : <Link replace={replace} {...link} />;
  }
  const { type, ...button } = props;
  return <button type={type ?? "button"} {...button} />;
}

const join = (...classes: (string | false | undefined)[]) => classes.filter(Boolean).join(" ");

/** The picture of a thing that gives way when it is pressed: what is solid of it goes down onto its shadow, which stays. */
const Thing = () => <span className="thing-picture" aria-hidden="true" />;

/** An icon pressed into brass or silk. */
export function Engraved({ name, size }: { name: IconName; size: number }) {
  return (
    <span className="engraved" aria-hidden="true">
      <Icon name={name} size={size} />
      <Icon name={name} size={size} />
    </span>
  );
}

/** The main action of a page or a form: the title label of a spine, in the leather of the theme, with its words in gold. A small paper [flag] can stick to its corner (IndexFlag). */
export function LeatherButton({ icon, wide, flag, className, style, children, ...rest }: { icon?: IconName; wide?: boolean; flag?: ReactNode } & Pressable) {
  const light = useLight();
  const colour = finished("leather", light, useBinding());
  const leather = useTinted("leather", light, colour);
  const own = { ...style, "--leather": colour, ...(leather ? { "--picture": `url("${leather}")` } : {}) } as CSSProperties;
  return (
    <Press className={join("thing leather", wide && "leather-wide", className)} style={own} data-tinted={leather ? "" : undefined} {...rest}>
      <Thing />
      <span className="leather-gold" aria-hidden="true" />
      {icon ? <Icon name={icon} size={22} /> : null}
      <Fitted>{children}</Fitted>
      {flag}
    </Press>
  );
}

/** Add a quote: the highlighter that lies on the desk, with a plus on its cap. */
export function MarkerButton({ icon = "add", className, children, ...rest }: { icon?: IconName } & Pressable) {
  return (
    <Press className={join("highlighter", className)} {...rest}>
      <Icon name={icon} size={24} />
      <Fitted>{children}</Fitted>
    </Press>
  );
}

/** A plate of brass to press, for smaller things on wood. It gets longer with what stands on it. */
export function BrassPlate({ icon, className, children, ...rest }: { icon?: IconName } & Pressable) {
  return (
    <Press className={join("thing brass-plate", className)} {...rest}>
      <Thing />
      {icon ? <Engraved name={icon} size={18} /> : null}
      <Fitted>{children}</Fitted>
    </Press>
  );
}

/**
 * A label in a brass frame: the heading of a shelf, with the [count] of what stands there and an arrow when it leads
 * somewhere. It is typed for a shelf that is always there, the reader's [own] are written by hand. A longer
 * name makes it longer.
 */
export function BrassLabel({ own, count, className, children, ...rest }: { own?: boolean; count?: number } & (Pressable | ({ onClick?: undefined; href?: undefined } & HTMLAttributes<HTMLSpanElement>))) {
  const classes = join("thing brass-label", own && "brass-label-own", className);
  const press = rest.href !== undefined || rest.onClick !== undefined;
  const inside = (
    <>
      <Thing />
      <Fitted>{children}</Fitted>
      {count === undefined ? null : <span className="brass-label-count">{count}</span>}
      {press ? <Icon name="right" size={20} /> : null}
    </>
  );
  if (!press) {
    return (
      <span className={classes} {...(rest as HTMLAttributes<HTMLSpanElement>)}>
        {inside}
      </span>
    );
  }
  return (
    <Press className={classes} {...(rest as Pressable)}>
      {inside}
    </Press>
  );
}

/** A knob of brass with an icon on it: decorating a shelf. It takes what the old IconButton took. */
export function Knob({ icon = "flower", label, className, ...rest }: { icon?: IconName; label: string } & Pressable) {
  return (
    <Press className={join("thing knob", className)} aria-label={label} title={label} {...rest}>
      <Thing />
      <Engraved name={icon} size={23} />
    </Press>
  );
}

/** Once so much of a page is scrolled away, words pass where the tails of the ribbon hang. */
const WINDS_FROM = 48;

/**
 * The way back: the silk ribbon of a book, held by a tack, that hangs from the upper edge of the window. When the
 * page is scrolled it winds itself up to right below its arrow, so that it does not lie on what is written there.
 */
export function Ribbon({ label, className, style, ...rest }: { label: string } & Pressable) {
  const light = useLight();
  const colour = finished("ribbon", light, useBinding());
  const silk = useTinted("ribbon", light, colour);
  const [wound, setWound] = useState(false);
  useEffect(() => {
    const look = () => setWound(window.scrollY >= WINDS_FROM);
    look();
    window.addEventListener("scroll", look, { passive: true });
    return () => window.removeEventListener("scroll", look);
  }, []);
  const own = { ...style, "--thread": colour, ...(silk ? { "--silk": `url("${silk}")` } : {}) } as CSSProperties;
  return (
    <Press className={join("way-back", className)} style={own} aria-label={label} title={label} data-tinted={silk ? "" : undefined} data-wound={wound ? "" : undefined} {...rest}>
      <span className="ribbon-silk" />
      <span className="ribbon-roll" />
      <Tack />
      <Engraved name="back" size={23} />
    </Press>
  );
}

/** A word to tap: everything on paper that used to be a text button or an outlined one. A [quiet] one, like the Cancel of a dialog, is in plain ink and has no line. */
export function Word({ icon, quiet, wide, className, children, ...rest }: { icon?: IconName; quiet?: boolean; wide?: boolean } & Pressable) {
  return (
    <Press className={join("word", quiet && "word-quiet", wide && "word-wide", className)} {...rest}>
      {icon ? <Icon name={icon} size={20} /> : null}
      {quiet ? <span>{children}</span> : <Underlined>{children}</Underlined>}
    </Press>
  );
}

// ---- words to choose from ----

const Several = createContext(false);

interface ChoicesProps extends HTMLAttributes<HTMLDivElement> {
  /** What is chosen here, for those who cannot see the heading above it. aria-labelledby does as well. */
  label?: string;
  /** Any number of them can be chosen, not one. */
  several?: boolean;
  testId?: string;
}

/**
 * Words to choose from, the chosen ones circled in red pencil: a Choice for each. It takes the place of a row of
 * chips. To a screen reader one of them is a radio button, or with [several] a box. With the keyboard a row of
 * radio buttons is one stop, and the arrow keys go from word to word. They choose nothing by themselves: some
 * of what can be chosen moves a book.
 */
export function Choices({ label, several = false, testId, className, onKeyDown, children, ...rest }: ChoicesProps) {
  const group = useRef<HTMLDivElement>(null);
  const words = () => Array.from(group.current?.querySelectorAll<HTMLButtonElement>('[role="radio"]:not(:disabled)') ?? []);
  // The one stop is the chosen word, or the first where none is.
  useLayoutEffect(() => {
    const all = words();
    const stop = all.find((word) => word.getAttribute("aria-checked") === "true") ?? all[0];
    for (const word of all) word.tabIndex = word === stop ? 0 : -1;
  });
  const walk = (event: KeyboardEvent<HTMLDivElement>) => {
    onKeyDown?.(event);
    const all = words();
    const at = all.indexOf(document.activeElement as HTMLButtonElement);
    const to = { ArrowRight: at + 1, ArrowDown: at + 1, ArrowLeft: at - 1, ArrowUp: at - 1, Home: 0, End: all.length - 1 }[event.key];
    if (at < 0 || to === undefined || event.defaultPrevented) return;
    event.preventDefault();
    all[(to + all.length) % all.length].focus();
  };
  return (
    <Several.Provider value={several}>
      <div ref={group} role={several ? "group" : "radiogroup"} aria-label={label} className={join("choices", className)} onKeyDown={walk} data-testid={testId} {...rest}>
        {children}
      </div>
    </Several.Provider>
  );
}

interface ChoiceProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  selected?: boolean;
  /** How many there are of it, typed behind the word. */
  count?: number;
  icon?: IconName;
}

/** A word to choose, in place of a chip and with its props. The chosen one has a circle in red pencil around it. */
export function Choice({ selected = false, count, icon, className, children, ...rest }: ChoiceProps) {
  const several = useContext(Several);
  return (
    <button type="button" role={several ? "checkbox" : "radio"} aria-checked={selected} className={join("pick circled", className)} {...rest}>
      {selected ? <PencilCircle /> : null}
      {icon ? <Icon name={icon} size={18} /> : null}
      <span>{children}</span>
      {count === undefined ? null : (
        <>
          {" "}
          <span className="pick-count">{count}</span>
        </>
      )}
    </button>
  );
}

// ---- boxes to tick ----

interface TickProps {
  checked: boolean;
  onChange: (value: boolean) => void;
  /** Only some of them: neither on nor off. */
  half?: boolean;
  disabled?: boolean;
  testId?: string;
}

/** The box of the browser. It lies over the drawn one and its word, unseen, and does everything a box does. */
function Tickable({ checked, half = false, disabled, onChange, testId, role, label }: TickProps & { role?: "switch"; label?: string }) {
  const box = useRef<HTMLInputElement>(null);
  useLayoutEffect(() => {
    if (box.current) box.current.indeterminate = half;
  }, [half, checked]);
  return <input ref={box} type="checkbox" role={role} aria-label={label} checked={checked} disabled={disabled} onChange={(event) => onChange(event.target.checked)} data-testid={testId} />;
}

/** A box to tick, alone: a square in ink, ticked in red pencil. [label] says what it is for. */
export function TickBox({ label, className, ...tick }: TickProps & { label: string; className?: string }) {
  return (
    <span className={join("tick-box", className)}>
      <Tickable label={label} {...tick} />
      <TickMark checked={tick.checked} half={tick.half} />
    </span>
  );
}

/** A box to tick with a word beside it, both one target: for a few of them in a line. */
export function TickWord({ children, className, ...tick }: TickProps & { children: ReactNode; className?: string }) {
  return (
    <label className={join("tick-word", className)}>
      <Tickable {...tick} />
      <TickMark checked={tick.checked} half={tick.half} />
      <span>{children}</span>
    </label>
  );
}

/** Something that is on or off, as a box to tick before its line, with a hint below. It takes the place of the old Switch with its props, and still is a switch to a screen reader. */
export function TickLine({ label, hint, ...tick }: TickProps & { label: string; hint?: string }) {
  return (
    <label className="tick-line">
      <Tickable role={tick.half === undefined ? "switch" : undefined} {...tick} />
      <TickMark checked={tick.checked} half={tick.half} />
      <span className="tick-text">
        <span>{label}</span>
        {hint ? <span className="tick-hint">{hint}</span> : null}
      </span>
    </label>
  );
}

// ---- lines to write on ----

interface Around {
  label: string;
  hint?: string;
  error?: string | null;
  className?: string;
  /** The reader's own words: written with a pen, not typed. */
  byHand?: boolean;
}

/** The label above a line, and what is to be said below it. */
function Ruled({ id, label, hint, error, className, byHand, children }: Around & { id: string; children: ReactNode }) {
  return (
    <div className={join("ruled", byHand && "ruled-by-hand", className)}>
      <label htmlFor={id}>{label}</label>
      {children}
      {error ? (
        <p className="ruled-error" id={`${id}-error`} role="alert">
          {error}
        </p>
      ) : hint ? (
        <p className="ruled-hint" id={`${id}-hint`}>
          {hint}
        </p>
      ) : null}
    </div>
  );
}

const saidBelow = (id: string, { hint, error }: Pick<Around, "hint" | "error">) => ({ "aria-describedby": error ? `${id}-error` : hint ? `${id}-hint` : undefined, "aria-invalid": error ? true : undefined });

/** A ruled line to write on, in place of the old Field and with its props. */
export function RuledField({ label, hint, error, className, id, byHand, ...rest }: Around & InputHTMLAttributes<HTMLInputElement>) {
  const made = useId();
  const own = id ?? made;
  return (
    <Ruled id={own} label={label} hint={hint} error={error} className={className} byHand={byHand}>
      <input id={own} {...saidBelow(own, { hint, error })} {...rest} />
    </Ruled>
  );
}

/**
 * Several lines, in place of the old TextArea and with its props. Reviews and notes are the reader's own words, so it
 * is written by hand unless it is told otherwise. There are as many lines as it takes, and at least [rows].
 */
export function RuledArea({ label, hint, error, className, id, byHand = true, rows = 3, onInput, ...rest }: Around & TextareaHTMLAttributes<HTMLTextAreaElement>) {
  const made = useId();
  const own = id ?? made;
  const area = useRef<HTMLTextAreaElement>(null);
  const grow = () => {
    const lines = area.current;
    if (!lines) return;
    lines.style.height = "";
    if (lines.scrollHeight > lines.clientHeight) lines.style.height = `${lines.scrollHeight}px`;
  };
  // After every change from outside, and in another width.
  useLayoutEffect(grow, [rest.value]);
  useLayoutEffect(() => {
    if (!area.current) return;
    let wide = 0;
    const watch = new ResizeObserver(([entry]) => {
      if (entry.contentRect.width === wide) return;
      wide = entry.contentRect.width;
      grow();
    });
    watch.observe(area.current);
    document.fonts.addEventListener("loadingdone", grow);
    return () => {
      watch.disconnect();
      document.fonts.removeEventListener("loadingdone", grow);
    };
  }, []);
  return (
    <Ruled id={own} label={label} hint={hint} error={error} className={className} byHand={byHand}>
      <textarea
        ref={area}
        id={own}
        rows={rows}
        {...saidBelow(own, { hint, error })}
        onInput={(event) => {
          grow();
          onInput?.(event);
        }}
        {...rest}
      />
    </Ruled>
  );
}

/** A ruled line with small marks and a tack of brass to push along it. The way that lies behind the tack is drawn over in red pencil. */
export function RuledSlider({ value, min = 0, max = 1, className, style, ...rest }: { value: number; min?: number; max?: number } & Omit<InputHTMLAttributes<HTMLInputElement>, "type" | "value" | "min" | "max">) {
  const at = Math.min(1, Math.max(0, (value - min) / (max - min)));
  return <input type="range" className={join("ruled-slider", className)} style={{ ...style, "--at": at } as CSSProperties} value={value} min={min} max={max} {...rest} />;
}

/** One of several, chosen on a line. */
export function RuledSelect({ label, hint, error, className, id, children, ...rest }: Around & SelectHTMLAttributes<HTMLSelectElement>) {
  const made = useId();
  const own = id ?? made;
  return (
    <Ruled id={own} label={label} hint={hint} error={error} className={className}>
      <select id={own} {...saidBelow(own, { hint, error })} {...rest}>
        {children}
      </select>
    </Ruled>
  );
}
