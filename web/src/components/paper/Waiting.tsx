"use client";

// While something is on its way: the pages of a small book turn (app/paper.css, .turning).

/** A small open book in the colour of the binding whose pages turn. [text] says what is waited for, and is written below it. */
export function Waiting({ text, className }: { text?: string; className?: string }) {
  return (
    <div className={className ? `waiting ${className}` : "waiting"} role={text ? "status" : undefined}>
      <span className="turning" aria-hidden="true">
        <i />
        <i />
        <i />
      </span>
      {text ? <p>{text}</p> : null}
    </div>
  );
}
