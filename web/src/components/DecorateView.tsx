"use client";

// "Decorate the shelf": the one place for everything that changes how the shelf looks, opened at
// the shelf, which stays in view, scrolls and changes with every tap, as DecorateView in the app
// (tools/render/reference/DECORATE.md). It is a card pulled up from below with three tabs of paper: on a
// phone over the lower part of the screen, on a wide screen at its right edge. Nothing is darkened, and
// nothing waits for a button.

import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import type { KeyboardEvent, ReactNode } from "react";
import { createPortal } from "react-dom";
import { today } from "@/lib/dates";
import { isFestiveDay } from "@/lib/festive";
import { newId } from "@/lib/ids";
import { shelvesToDecorate } from "@/lib/libraryLogic";
import type { Ornament, VaultPrefs } from "@/lib/model";
import { CUSTOM_THEME_PREFIX, ORNAMENT_KINDS, THEME_SYSTEM } from "@/lib/model";
import { addOrnament, deleteOrnament, moveOrnament, setPrefs } from "@/lib/mutations";
import type { ThemePreset } from "@/lib/theme";
import { THEME_PRESETS, cssOf, presetFor, presetOfCustom, wallFor, wallLookFor } from "@/lib/theme";
import { PAPERS, WALL_KINDS } from "@/lib/walls";
import { useI18n } from "./i18n";
import { statusKey } from "./labels";
import { useLibrary } from "./library";
import { useReducedMotion } from "./motion";
import { OrnamentView, ornamentLabelKey } from "./Ornaments";
import { CardHeading } from "./paper/frame";
import { Fitted } from "./paper/light";
import { PencilCircle } from "./paper/marks";
import { TickLine } from "./paper/press";
import { useSystemDark } from "./theme";
import { IconButton } from "./ui";
import { WallSwatch, WallpaperPicker } from "./WallSwatches";

/** What the view shows: the things on one shelf, the wall, or the mood of the whole. */
export type DecorateTab = "shelf" | "wall" | "mood";
const TABS: DecorateTab[] = ["shelf", "wall", "mood"];

/** From this width on the view is a panel beside the bookcase (globals.css, .decorate). */
export const PANEL_FROM = "(min-width: 900px)";
/** How much of the screen the sheet covers, and pulled up. */
export const SHEET_SHARE = 0.46;
const SHEET_PULLED_UP = 0.88;
/** A finger faster than this, in pixels a second, throws the sheet. */
const THROWN = 500;
const SLIDE_MS = 220;

interface Props {
  open: boolean;
  tab: DecorateTab;
  onTab: (tab: DecorateTab) => void;
  /** The shelf it is about, or null for the first one. */
  shelfKey: string | null;
  onShelf: (key: string) => void;
  /** Something changes on a shelf, behind so many of its books. */
  onLook: (key: string, books: number) => void;
  onClose: () => void;
}

/** The view while it is [open]. Which tab it shows and for which shelf is kept by the page (ShelfPage.tsx), and so is that it is open: in the address. */
export function DecorateView({ open, ...props }: Props) {
  // It stays on the page while it slides away.
  const [shown, setShown] = useState(open);
  if (open && !shown) setShown(true);
  // The page makes room for it: below the last shelf, or beside the bookcase.
  useLayoutEffect(() => {
    if (!open) return;
    document.documentElement.dataset.decorating = "";
    return () => void delete document.documentElement.dataset.decorating;
  }, [open]);
  // It lies over the card index, which is no part of the shelf's page.
  return shown ? createPortal(<View {...props} open={open} onGone={() => setShown(false)} />, document.body) : null;
}

function View({ open, tab, onTab, shelfKey, onShelf, onLook, onClose, onGone }: Props & { onGone: () => void }) {
  const { t } = useI18n();
  const { prefs } = useLibrary();
  const id = useId();
  const still = useReducedMotion() || !prefs.motion;
  const view = useRef<HTMLElement>(null);
  const tabs = useRef<HTMLDivElement>(null);

  // It slides in when it opens and out when it closes. Whoever comes with a keyboard goes on from
  // its tab, and from where they came when it is gone.
  const latest = useRef({ still, onGone });
  latest.current = { still, onGone };
  useLayoutEffect(() => {
    const element = view.current;
    if (!element) return;
    const away = window.matchMedia(PANEL_FROM).matches ? "translateX(100%)" : "translateY(100%)";
    const slide = (frames: Keyframe[], easing: string) => (latest.current.still || typeof element.animate !== "function" ? null : element.animate(frames, { duration: SLIDE_MS, easing, fill: "forwards" }));
    if (!open) {
      const leaving = slide([{ transform: "none" }, { transform: away }], "ease-in");
      if (!leaving) return latest.current.onGone();
      leaving.onfinish = () => latest.current.onGone();
      return () => leaving.cancel();
    }
    const from = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    const coming = slide([{ transform: away }, { transform: "none" }], "ease-out");
    if (coming) coming.onfinish = () => coming.cancel();
    tabs.current?.querySelector<HTMLElement>('[aria-selected="true"]')?.focus({ preventScroll: true });
    return () => {
      if (from?.isConnected && (document.activeElement === document.body || element.contains(document.activeElement))) from.focus({ preventScroll: true });
    };
  }, [open]);

  // Escape closes it, unless something else on the page has a use for it: a menu, a dialog, a field.
  const close = useRef(onClose);
  close.current = onClose;
  useEffect(() => {
    if (!open) return;
    const pressed = (event: globalThis.KeyboardEvent) => {
      if (event.key !== "Escape" || event.defaultPrevented || document.querySelector("dialog[open], .menu, .index[data-up]")) return;
      const at = event.target instanceof Element ? event.target : null;
      if (view.current?.contains(at) || !at?.matches("input, textarea, select")) close.current();
    };
    document.addEventListener("keydown", pressed);
    return () => document.removeEventListener("keydown", pressed);
  }, [open]);

  const { head, high, toggle } = usePulling(view, still, onClose);

  const turn = (event: KeyboardEvent) => {
    const at = TABS.indexOf(tab);
    const to = { ArrowRight: (at + 1) % TABS.length, ArrowLeft: (at + TABS.length - 1) % TABS.length, Home: 0, End: TABS.length - 1 }[event.key];
    if (to === undefined) return;
    event.preventDefault();
    onTab(TABS[to]);
    tabs.current?.querySelectorAll<HTMLElement>('[role="tab"]')[to]?.focus();
  };

  return (
    <section ref={view} className="decorate on-paper" role="dialog" aria-labelledby={`${id}-title`} data-testid="decorate-view" data-high={high ? "" : undefined} inert={!open}>
      <div ref={tabs} className="decorate-tabs" role="tablist" aria-labelledby={`${id}-title`} onKeyDown={turn}>
        {TABS.map((each) => (
          <button key={each} type="button" role="tab" id={`${id}-${each}`} aria-selected={each === tab} aria-controls={`${id}-panel`} tabIndex={each === tab ? 0 : -1} onClick={() => onTab(each)} data-testid={`decorate-tab-${each}`}>
            <Fitted>{t(`decorate_tab_${each}`)}</Fitted>
          </button>
        ))}
      </div>
      <div className="decorate-card">
        <div className="decorate-head" {...head} data-testid="decorate-head">
          <button type="button" className="decorate-handle" aria-label={t("web_decorate_larger")} aria-pressed={high} onClick={toggle} data-testid="decorate-handle">
            <span />
          </button>
          <h2 id={`${id}-title`}>{t("decorate_title")}</h2>
          <IconButton icon="close" size={24} label={t("action_close")} onClick={onClose} data-testid="decorate-close" />
        </div>
        <div key={tab} className="decorate-contents" role="tabpanel" id={`${id}-panel`} aria-labelledby={`${id}-${tab}`} data-testid="decorate-contents">
          {tab === "shelf" ? <OnTheShelf shelfKey={shelfKey} onShelf={onShelf} onLook={onLook} /> : tab === "wall" ? <TheWall /> : <TheMood />}
        </div>
      </div>
    </section>
  );
}

/**
 * The sheet gets larger or goes when it is pulled at its head, and only there: what is inside
 * scrolls by itself. While it is pulled nothing is rendered, only its height is written. On a wide
 * screen there is nothing to pull.
 */
function usePulling(view: React.RefObject<HTMLElement | null>, still: boolean, onClose: () => void) {
  const [high, setHigh] = useState(false);
  /** Lets go of what is being pulled, where the view goes away meanwhile. */
  const letGo = useRef<(() => void) | null>(null);
  const ended = useRef(0);
  useEffect(() => () => letGo.current?.(), []);

  const goTo = (up: boolean) => {
    const element = view.current;
    if (element) {
      element.style.transition = still ? "" : `height ${SLIDE_MS}ms ease-out`;
      // Its own height again, in parts of the screen: it is right when the screen is turned as well.
      element.style.height = "";
    }
    setHigh(up);
  };
  const down = (event: React.PointerEvent) => {
    const element = view.current;
    if (event.button !== 0 || !element || letGo.current || window.matchMedia(PANEL_FROM).matches) return;
    const { pointerId, clientY: from } = event;
    const height = element.getBoundingClientRect().height;
    let pulled = false;
    let trail: [number, number][] = [[event.timeStamp, from]];
    const move = (now: PointerEvent) => {
      if (now.pointerId !== pointerId) return;
      const by = now.clientY - from;
      if (!pulled && Math.abs(by) < 4) return;
      pulled = true;
      trail = [...trail.filter(([time]) => now.timeStamp - time < 100), [now.timeStamp, now.clientY]];
      element.style.transition = "none";
      element.style.height = `${Math.max(0, Math.min(window.innerHeight * SHEET_PULLED_UP, height - by))}px`;
    };
    const up = (now: PointerEvent) => {
      if (now.pointerId !== pointerId) return;
      letGo.current?.();
      if (!pulled) return;
      ended.current = now.timeStamp;
      const [time, y] = trail[0];
      const speed = ((now.clientY - y) / Math.max(1, now.timeStamp - time)) * 1000;
      const at = element.getBoundingClientRect().height;
      const [lower, upper] = [window.innerHeight * SHEET_SHARE, window.innerHeight * SHEET_PULLED_UP];
      if (now.type === "pointercancel") goTo(high);
      else if (speed > THROWN) {
        if (at > lower) goTo(false);
        else onClose();
      } else if (speed < -THROWN) goTo(true);
      else if (at < lower * 0.7) onClose();
      else goTo(at > (lower + upper) / 2);
    };
    // A quick hand is out of the head before the sheet has followed it.
    window.addEventListener("pointermove", move);
    window.addEventListener("pointerup", up);
    window.addEventListener("pointercancel", up);
    letGo.current = () => {
      window.removeEventListener("pointermove", move);
      window.removeEventListener("pointerup", up);
      window.removeEventListener("pointercancel", up);
      letGo.current = null;
    };
  };
  return {
    high,
    // What a finger does with the handle, a key does as well. The click that ends a pull is none.
    toggle: (event: React.MouseEvent) => {
      if (event.timeStamp - ended.current > 100) goTo(!high);
    },
    head: {
      onPointerDown: down,
      // The mouse pulls the sheet here: it selects no words, and carries none away.
      onMouseDown: (event: React.MouseEvent) => {
        if (!(event.target as Element).closest("button")) event.preventDefault();
      },
      onDragStart: (event: React.DragEvent) => event.preventDefault(),
    },
  };
}

const Heading = ({ children }: { children: ReactNode }) => <CardHeading as="h3">{children}</CardHeading>;

// ---- on the shelf ----

/** Which shelf, what stands on it, and everything that can. */
function OnTheShelf({ shelfKey, onShelf, onLook }: Pick<Props, "shelfKey" | "onShelf" | "onLook">) {
  const { t } = useI18n();
  const { vault, mutate } = useLibrary();
  const id = useId();
  const row = useRef<HTMLDivElement>(null);
  const shelves = shelvesToDecorate(vault, (status) => t(statusKey(status)));
  const shelf = shelves.find((each) => each.key === shelfKey) ?? shelves[0];
  // The shelf that is decorated can always be seen among the others.
  useEffect(() => {
    const chosen = row.current?.querySelector<HTMLElement>("label:has(:checked)");
    if (!row.current || !chosen) return;
    const [from, to] = [chosen.offsetLeft - row.current.offsetLeft, chosen.offsetLeft - row.current.offsetLeft + chosen.offsetWidth];
    if (from < row.current.scrollLeft) row.current.scrollLeft = from - 16;
    else if (to > row.current.scrollLeft + row.current.clientWidth) row.current.scrollLeft = to - row.current.clientWidth + 16;
  }, [shelf?.key]);
  if (!shelf) return <p className="decorate-empty muted">{t("library_empty_title")}</p>;
  const standing = vault.ornaments.filter((ornament) => ornament.shelfKey === shelf.key).sort((a, b) => a.position - b.position);
  return (
    <>
      <Heading>{t("decorate_which_shelf")}</Heading>
      <div ref={row} className="decorate-row decorate-shelves" role="radiogroup" aria-label={t("decorate_which_shelf")}>
        {shelves.map((each) => (
          <label key={each.key} className="pick circled">
            {each === shelf ? <PencilCircle /> : null}
            {/* Tapped again, the shelf is looked for again: another list may be shown meanwhile. */}
            <input type="radio" name={id} checked={each === shelf} onChange={() => onShelf(each.key)} onClick={() => (each === shelf ? onShelf(each.key) : undefined)} data-testid={`decorate-shelf-${each.key}`} />
            <span>{each.name}</span>
          </label>
        ))}
      </div>
      {standing.length === 0 ? <p className="decorate-nothing muted">{t("decorate_nothing_here")}</p> : null}
      {standing.map((ornament) => (
        <StandingThing
          key={ornament.id}
          ornament={ornament}
          books={shelf.books}
          onMove={(to) => {
            void mutate(moveOrnament(ornament.id, to));
            onLook(shelf.key, to);
          }}
          onRemove={() => void mutate(deleteOrnament(ornament.id))}
        />
      ))}
      <Heading>{t("ornament_add")}</Heading>
      <div className="decorate-things">
        {ORNAMENT_KINDS.map((kind) => (
          <button
            key={kind}
            type="button"
            aria-label={`${t("ornament_add")}: ${t(ornamentLabelKey(kind))}`}
            title={t(ornamentLabelKey(kind))}
            // A new thing goes to the end of the shelf, where it is seen to appear, and can be moved from there.
            onClick={() => {
              void mutate(addOrnament(newId(), shelf.key, kind, shelf.books));
              onLook(shelf.key, shelf.books);
            }}
            data-testid={`add-ornament-${kind}`}
          >
            <OrnamentView kind={kind} scale={0.75} decorative lively={false} />
          </button>
        ))}
      </div>
    </>
  );
}

/** A thing on the shelf: its picture, its name, where it stands, and the ways to move it or put it away. [books] stand on the shelf. */
function StandingThing({ ornament, books, onMove, onRemove }: { ornament: Ornament; books: number; onMove: (to: number) => void; onRemove: () => void }) {
  const { t, plural } = useI18n();
  const name = t(ornamentLabelKey(ornament.kind));
  const at = Math.min(Math.max(0, ornament.position), books);
  // Each button says what it is about, there is one of each in every row.
  return (
    <div className="decorate-thing" data-testid="ornament-row">
      <span className="decorate-thing-picture">
        <OrnamentView kind={ornament.kind} scale={0.5} decorative lively={false} />
      </span>
      <div className="decorate-thing-words">
        <div>{name}</div>
        <div className="muted">{at === 0 ? t("ornament_at_start") : plural("ornament_after", at)}</div>
      </div>
      <IconButton icon="left" label={`${name}: ${t("ornament_move_left")}`} disabled={at === 0} onClick={() => onMove(at - 1)} data-testid="ornament-left" />
      <IconButton icon="right" label={`${name}: ${t("ornament_move_right")}`} disabled={at >= books} onClick={() => onMove(at + 1)} data-testid="ornament-right" />
      <IconButton icon="delete" label={`${name}: ${t("action_delete")}`} onClick={onRemove} data-testid="ornament-remove" />
    </div>
  );
}

// ---- the wall ----

/** Changes a setting, when it is another one. */
function useSetting(): <K extends keyof VaultPrefs>(name: K, value: VaultPrefs[K]) => void {
  const { prefs, mutate } = useLibrary();
  return (name, value) => {
    if (prefs[name] !== value) void mutate(setPrefs({ [name]: value }));
  };
}

/** What hangs or stands behind the shelves, and the colour of a wallpaper. */
function TheWall() {
  const { t } = useI18n();
  const { prefs } = useLibrary();
  const set = useSetting();
  const systemDark = useSystemDark();
  const id = useId();
  const { kind: chosen } = wallLookFor(prefs, systemDark);
  const colour = wallFor(prefs, systemDark);
  const kinds = (papers: boolean) => (
    <div className="wall-kinds">
      {WALL_KINDS.filter((kind) => PAPERS.includes(kind) === papers).map((kind) => (
        <WallSwatch key={kind} group={id} kind={kind} colour={colour} name={t(`wall_kind_${kind}`)} checked={chosen === kind} onPick={() => set("wall", kind)} side={76} testId={`wall-${kind}`} />
      ))}
    </div>
  );
  return (
    <>
      {/* Two headings, but one choice out of all of them. */}
      <div role="radiogroup" aria-label={t("decorate_tab_wall")} data-testid="walls">
        <Heading>{t("wall_papers")}</Heading>
        {kinds(true)}
        <Heading>{t("wall_others")}</Heading>
        {kinds(false)}
      </div>
      {PAPERS.includes(chosen) ? (
        <>
          <Heading>{t("wall_colour")}</Heading>
          <WallpaperPicker value={prefs.wallpaper} kind={chosen} themeWall={wallFor({ ...prefs, wallpaper: "" }, systemDark)} label={t("wall_colour")} onPick={(key) => set("wallpaper", key)} testId="wallpaper" />
        </>
      ) : null}
    </>
  );
}

// ---- the mood ----

const THEME_STEP = 52;

/** The theme, what moves, which books show their front, and the festive season while there is one. */
function TheMood() {
  const { t } = useI18n();
  const { prefs } = useLibrary();
  const set = useSetting();
  const systemDark = useSystemDark();
  const id = useId();
  const row = useRef<HTMLDivElement>(null);
  const themes: { key: string; name: string; preset: ThemePreset }[] = [
    { key: THEME_SYSTEM, name: t("settings_theme_system"), preset: presetFor(THEME_SYSTEM, systemDark, []) },
    ...THEME_PRESETS.map((preset) => ({ key: preset.key, name: preset.name, preset })),
    ...prefs.customThemes.map((theme) => ({ key: CUSTOM_THEME_PREFIX + theme.id, name: theme.name, preset: presetOfCustom(theme) })),
  ];
  const at = Math.max(0, themes.findIndex((theme) => theme.key === prefs.theme));
  // It begins where the chosen one can be seen.
  useEffect(() => {
    if (row.current) row.current.scrollLeft = Math.max(0, at - 2) * THEME_STEP;
    // Only when it opens: a choice does not move it.
  }, []);
  return (
    <>
      <Heading>{t("settings_theme")}</Heading>
      <div ref={row} className="decorate-row mood-themes" role="radiogroup" aria-label={t("settings_theme")} data-testid="mood-themes">
        {themes.map((theme, i) => (
          <label key={theme.key} className="mood-theme" title={theme.name}>
            <input type="radio" name={id} checked={i === at} onChange={() => set("theme", theme.key)} aria-label={theme.name} data-testid={`mood-${theme.key}`} />
            <span aria-hidden="true">
              <span style={{ background: cssOf(theme.preset.background), color: cssOf(theme.preset.accent) }} />
            </span>
          </label>
        ))}
      </div>
      <p className="mood-name" data-testid="mood-theme">
        {themes[at].name}
      </p>
      <TickLine label={t("settings_motion_switch")} hint={t("settings_motion_hint")} checked={prefs.motion} onChange={(value) => set("motion", value)} testId="motion" />
      <TickLine label={t("settings_face_out_reading")} hint={t("settings_face_out_reading_hint")} checked={prefs.faceOutReading} onChange={(value) => set("faceOutReading", value)} testId="face-out-reading" />
      {/* Only while there is something to switch: the rest of the year it would be a switch that does nothing. */}
      {isFestiveDay(today()) ? <TickLine label={t("settings_festive")} hint={t("settings_festive_hint")} checked={prefs.festive} onChange={(value) => set("festive", value)} testId="festive" /> : null}
    </>
  );
}
