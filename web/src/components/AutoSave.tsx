"use client";

import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { RuledArea, RuledField } from "./paper/press";

interface Props {
  value: string;
  label: string;
  rows?: number;
  onSave: (text: string) => void;
  testId?: string;
  className?: string;
  /** What stands on the line as long as nothing is written there. */
  placeholder?: string;
}

/**
 * A ruled line, or several, for the reader's own words, that saves itself shortly after the reader stops typing, when it loses
 * the focus, and once more when the page is left, so nothing typed into a review gets
 * lost. What arrives from another device is shown too, unless the reader is in the
 * middle of typing: then their words win.
 */
export function AutoSaveField({ value, label, rows = 1, onSave, testId, ...rest }: Props) {
  const [text, setText] = useState(value);
  const latest = useRef(text);
  latest.current = text;
  /** The text the library holds, as far as this field knows. */
  const saved = useRef(value);
  const save = useRef(onSave);
  save.current = onSave;

  useEffect(() => {
    if (value === saved.current) return;
    // The blank somebody has just typed before the next word is not taken from under their hands by what was saved without it.
    if (latest.current === saved.current && value !== latest.current.trim()) setText(value);
    saved.current = value;
  }, [value]);

  const flush = () => {
    if (latest.current === saved.current) return;
    saved.current = latest.current;
    save.current(latest.current);
  };

  useEffect(() => {
    if (text === saved.current) return;
    const timer = window.setTimeout(flush, 700);
    return () => window.clearTimeout(timer);
  }, [text]);

  // Leaving the page must not lose the last few words. Said before the page around it goes: what keeps the library ends with that one, and takes nothing afterwards.
  useLayoutEffect(() => flush, []);

  const field = { ...rest, label, value: text, onBlur: flush, "data-testid": testId };
  if (rows > 1) return <RuledArea rows={rows} onChange={(event) => setText(event.target.value)} {...field} />;
  return <RuledField byHand onChange={(event) => setText(event.target.value)} {...field} />;
}
