"use client";

// Settings: language, theme, reading speed, backup and the account. How the shelf looks is chosen at
// the shelf (DecorateView.tsx).

import { useEffect, useRef, useState } from "react";
import type { CSSProperties } from "react";
import { AgeQuestion, useAdultBooks } from "@/components/adults";
import { useAuth } from "@/components/auth";
import { AutoSaveField } from "@/components/AutoSave";
import { HistoryCard } from "@/components/HistoryCard";
import { useI18n } from "@/components/i18n";
import { useLeaving } from "@/components/leaving";
import { ImportCard, ImportFlow } from "@/components/ImportCard";
import { LegalLinks } from "@/components/LegalLinks";
import { useLibrary } from "@/components/library";
import { CardLine, DeskPage } from "@/components/paper/frame";
import { Print, SmallHeading, Typed } from "@/components/paper/light";
import { PencilCircle } from "@/components/paper/marks";
import { Slip, TitleSlip } from "@/components/paper/papers";
import { Choice, Choices, RuledSlider, TickLine, Word } from "@/components/paper/press";
import { PaperConfirm, PaperDialog } from "@/components/paper/slips";
import { ThemeEditor } from "@/components/ThemeEditor";
import { IconButton } from "@/components/ui";
import { LANGS } from "@/i18n/index";
import { adultsKey } from "@/lib/adults";
import type { ImportPlan } from "@/lib/csvImport";
import { decodeText, isWorkbook, isZip, parseImport } from "@/lib/csvImport";
import { toIsoDate, today } from "@/lib/dates";
import type { CustomTheme, Vault } from "@/lib/model";
import { CUSTOM_THEME_PREFIX, ENVELOPE_VERSION, THEME_SYSTEM, inspectVault, isOldRequestFile, looksLikeVault, makeEnvelope, writeEnvelope } from "@/lib/model";
import { deleteCustomTheme, restoreBackup, saveCustomTheme, setPrefs } from "@/lib/mutations";
import { removeAllCovers } from "@/lib/supabase/covers";
import { insistently, serverProblemKey } from "@/lib/supabase/errors";
import { forgetLast } from "@/lib/supabase/here";
import { reasonOf } from "@/lib/sync";
import type { ThemePreset } from "@/lib/theme";
import { THEME_PRESETS, cssOf, presetFor, presetOfCustom } from "@/lib/theme";

/** The outline of a sample cut with pinking shears: small teeth all around, 2 deep and about 6 wide on a sample of 88 by 46. */
const PINKED = (() => {
  const [across, down, deep] = [15, 8, "2px"];
  const at = (i: number, of: number) => `${((i / of) * 100).toFixed(2)}%`;
  const teeth = (of: number, point: (near: string, between: string) => string[]) => Array.from({ length: of }, (_, i) => point(at(i, of), at(i + 0.5, of))).flat();
  return `polygon(${[
    ...teeth(across, (x, between) => [`${x} 0`, `${between} ${deep}`]),
    ...teeth(down, (y, between) => [`100% ${y}`, `calc(100% - ${deep}) ${between}`]),
    ...teeth(across, (x, between) => [`calc(100% - ${x}) 100%`, `calc(100% - ${between}) calc(100% - ${deep})`]),
    ...teeth(down, (y, between) => [`0 calc(100% - ${y})`, `${deep} calc(100% - ${between})`]),
  ].join(",")})`;
})();

/** A theme as a bookbinder shows it: a sample of cloth in the colour of its pages, with a seal in its accent. With [night] it is sewn together from two, corner to corner. The name of the chosen one is circled. */
function Swatch({ preset, night, selected, onPick, label, testId }: { preset: ThemePreset; night?: ThemePreset; selected: boolean; onPick: () => void; label: string; testId: string }) {
  const colours = {
    "--cloth": cssOf(preset.background),
    "--seal": cssOf(preset.accent),
    ...(night ? { "--cloth-night": cssOf(night.background), "--seal-night": cssOf(night.accent) } : {}),
    "--pinked": PINKED,
  } as CSSProperties;
  return (
    <button type="button" className="cloth-sample" aria-pressed={selected} onClick={onPick} data-testid={testId}>
      <span className="cloth" style={colours} aria-hidden="true">
        <span className={night ? "cloth-cut cloth-both" : "cloth-cut"} />
      </span>
      <span className="cloth-name circled">
        {selected ? <PencilCircle /> : null}
        <span>{label}</span>
      </span>
    </button>
  );
}

/**
 * Reads a backup file. Null when it is not one, "newer" when a later version of
 * Shelfmark wrote it, "old_request" for a borrow request or its answer from the time
 * when those were sent as files.
 */
function backupOf(text: string): Vault | "newer" | "old_request" | null {
  let raw: unknown;
  try {
    // Without the invisible mark some programs put at the very start of a text file.
    raw = JSON.parse((text.charCodeAt(0) === 0xfeff ? text.slice(1) : text).trim());
  } catch {
    return null;
  }
  if (typeof raw !== "object" || raw === null) return null;
  const file = raw as Record<string, unknown>;
  // A library is taken from a file by the rules it is taken from the server by: one that
  // is damaged or newer than this website knows is not restored as what could be made of it.
  const libraryOf = (document: unknown): Vault | "newer" | null => {
    if (!looksLikeVault(document)) return null;
    const read = inspectVault(document);
    return read.ok ? read.vault : read.why === "newer" ? "newer" : null;
  };
  if (file.app === "shelfmark") {
    if (typeof file.v === "number" && file.v > ENVELOPE_VERSION) return "newer";
    if (isOldRequestFile(file)) return "old_request";
    return libraryOf(file.backup);
  }
  // The bare library, without the envelope around it, is accepted as well.
  return libraryOf(file);
}

export default function SettingsPage() {
  const { t, lang, setLang, locale } = useI18n();
  const { api, client, config, user, signOut } = useAuth();
  const { vault, prefs, mutate, notify } = useLibrary();
  const { leave, busy: saving, question } = useLeaving();
  const [editing, setEditing] = useState<CustomTheme | "new" | null>(null);
  const [removing, setRemoving] = useState<CustomTheme | null>(null);
  const [adults, wantAdults] = useAdultBooks();
  const [askingAge, setAskingAge] = useState(false);
  const [restoring, setRestoring] = useState<Vault | null>(null);
  const [backupProblem, setBackupProblem] = useState<string | null>(null);
  const [importing, setImporting] = useState<ImportPlan | null>(null);
  const [importProblem, setImportProblem] = useState<string | null>(null);
  const [deletingAccount, setDeletingAccount] = useState(false);
  const [understood, setUnderstood] = useState(false);
  const [accountProblem, setAccountProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [speed, setSpeed] = useState(prefs.minutesPerPage);
  const fileInput = useRef<HTMLInputElement>(null);

  // The speed arrives from the library, and from the phone when it changes there.
  useEffect(() => setSpeed(prefs.minutesPerPage), [prefs.minutesPerPage]);
  /** Where the slider stands that was not saved yet. Dragging it would otherwise save on every step. */
  const pushed = useRef<(() => void) | null>(null);
  useEffect(() => {
    pushed.current = null;
    if (speed === prefs.minutesPerPage) return;
    const save = () => {
      pushed.current = null;
      void mutate(setPrefs({ minutesPerPage: speed }));
    };
    pushed.current = save;
    const timer = window.setTimeout(save, 500);
    return () => window.clearTimeout(timer);
  }, [speed, prefs.minutesPerPage, mutate]);
  // Leaving the page must not lose it.
  useEffect(() => () => pushed.current?.(), []);

  const pickTheme = (key: string) => {
    if (key !== prefs.theme) void mutate(setPrefs({ theme: key }));
  };

  const download = () => {
    const file = writeEnvelope(makeEnvelope("backup", { backup: { ...vault, exportedAt: Date.now() } }));
    const url = URL.createObjectURL(new Blob([JSON.stringify(file, null, 2)], { type: "application/json" }));
    const link = document.createElement("a");
    link.href = url;
    link.download = `shelfmark-backup-${toIsoDate(today())}.json`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    notify(t("settings_backup_done"));
  };

  /**
   * Every file goes through here, whichever of the two buttons it was chosen with, as in
   * the app: a backup leads to the question whether to replace the library, a list of
   * books from another app to the preview of an import. What went wrong is said next to
   * the button that was used.
   */
  const chosen = async (file: File | undefined, from: "backup" | "import") => {
    setBackupProblem(null);
    setImportProblem(null);
    if (!file) return;
    const problem = from === "backup" ? setBackupProblem : setImportProblem;
    try {
      const bytes = new Uint8Array(await file.arrayBuffer());
      if (isWorkbook(bytes)) return problem(t("import_excel"));
      if (isZip(bytes)) return problem(t("web_file_zip"));
      const text = decodeText(bytes);
      const backup = backupOf(text);
      if (backup === "newer") return problem(t("import_newer_version"));
      if (backup === "old_request") return problem(t("import_old_request"));
      if (backup) return setRestoring(backup);
      const plan = parseImport(text);
      if (plan) return setImporting(plan);
      problem(t(from === "backup" ? "web_restore_invalid" : "web_import_invalid"));
    } catch {
      problem(t("import_unreadable"));
    } finally {
      if (fileInput.current) fileInput.current.value = "";
    }
  };

  const deleteAccount = async () => {
    if (busy || !understood) return;
    setBusy(true);
    setAccountProblem(null);
    try {
      // The cover pictures go first: once the account is gone, nobody may remove them any more.
      // All of them, also those of books that were removed long ago: the folder is asked what it holds.
      // An account that stays must not be left without its covers. So nothing goes before the server has
      // answered, and should the connection drop out in the middle, it is asked for the rest more than once.
      await api.hello();
      if (user) {
        const token = await client.auth.getSession().then(
          ({ data }) => data.session?.access_token,
          () => undefined,
        );
        if (token) await removeAllCovers(config, token, user.id, vault.books);
      }
      const { loginKept } = await insistently(() => api.deleteAccount());
      try {
        window.sessionStorage.setItem("shelfmark.notice", loginKept ? "login_kept" : "deleted");
        if (user) window.localStorage.removeItem(`shelfmark.published.${user.id}`);
        if (user) window.localStorage.removeItem(`shelfmark.loans.${user.id}`);
        if (user) window.localStorage.removeItem(adultsKey(user.id));
        forgetLast(() => window.localStorage);
        window.localStorage.removeItem("shelfmark.theme");
      } catch {
        // The notice on the sign-in page is a courtesy, not a necessity.
      }
      await signOut();
    } catch (error) {
      const reason = reasonOf(error);
      setAccountProblem(t(serverProblemKey(reason), reason));
      setBusy(false);
    }
  };

  // Once it has begun it cannot be stopped any more: first all covers go, and then the account. So the dialog stays and says how it went.
  const closeDeleting = () => {
    if (!busy) setDeletingAccount(false);
  };

  return (
    <DeskPage title={t("settings_title")} titled back="/" width={802} testId="settings-page">
      <div className="two-columns">
        <div className="slips">
          <TitleSlip title={t("settings_title")}>
            <SmallHeading id="language">{t("settings_language")}</SmallHeading>
            <Choices aria-labelledby="language">
              {LANGS.map((code) => (
                <Choice key={code} selected={lang === code} onClick={() => setLang(code)} lang={code} data-testid={`lang-${code}`}>
                  {t(`web_language_${code}`)}
                </Choice>
              ))}
            </Choices>
          </TitleSlip>

          <Slip title={t("settings_theme")} testId="theme-card">
            <div className="cloth-samples">
              <Swatch preset={presetFor(THEME_SYSTEM, false, [])} night={presetFor(THEME_SYSTEM, true, [])} selected={prefs.theme === THEME_SYSTEM} onPick={() => pickTheme(THEME_SYSTEM)} label={t("settings_theme_system")} testId="theme-system" />
              {THEME_PRESETS.map((preset) => (
                <Swatch key={preset.key} preset={preset} selected={prefs.theme === preset.key} onPick={() => pickTheme(preset.key)} label={preset.name} testId={`theme-${preset.key}`} />
              ))}
            </div>
            <SmallHeading className="slip-next">{t("web_theme_custom")}</SmallHeading>
            {prefs.customThemes.length > 0 ? (
              <div className="cloth-samples">
                {prefs.customThemes.map((theme) => (
                  <div key={theme.id} className="cloth-own">
                    <Swatch preset={presetOfCustom(theme)} selected={prefs.theme === CUSTOM_THEME_PREFIX + theme.id} onPick={() => pickTheme(CUSTOM_THEME_PREFIX + theme.id)} label={theme.name} testId={`theme-custom-${theme.id}`} />
                    <IconButton icon="edit" size={17} label={`${t("theme_edit")}: ${theme.name}`} onClick={() => setEditing(theme)} />
                  </div>
                ))}
              </div>
            ) : null}
            <Word icon="add" onClick={() => setEditing("new")} data-testid="new-theme">
              {t("theme_new")}
            </Word>
          </Slip>

          {/* Everything else that changes how the shelf looks is chosen at the shelf, with the shelf in view. */}
          <Slip as="div" inside="6px 18px">
            <CardLine icon="flower" href="/?decorate" replace={false} hint={t("decorate_hint")} data-testid="open-decorate">
              {t("decorate_title")}
            </CardLine>
          </Slip>

          <Slip title={t("settings_speed")}>
            <label htmlFor="speed" className="print">
              {t("settings_speed_hint")}
            </label>
            <RuledSlider id="speed" min={0.3} max={10} step={0.1} value={speed} onChange={(event) => setSpeed(Math.min(10, Math.max(0.3, Number(event.target.value))))} data-testid="speed" />
            <Typed as="p" size={13}>
              {t("web_speed_value", new Intl.NumberFormat(locale, { maximumFractionDigits: 1 }).format(speed))}
              {` · ${t("settings_speed_pph", Math.round(60 / speed))}`}
            </Typed>
          </Slip>

          <Slip title={t("settings_search")} testId="search-card">
            <TickLine label={t("adult_show")} hint={t("adult_hint")} checked={adults} onChange={(on) => (on ? setAskingAge(true) : wantAdults(false))} testId="adults-switch" />
          </Slip>

          <Slip title={t("settings_profile")}>
            <AutoSaveField value={prefs.profileName} label={t("settings_profile_name")} onSave={(name) => void mutate(setPrefs({ profileName: name.trim().slice(0, 60) }))} testId="profile-name-field" />
            <Print size={13.5} ink="soft" className="below-line">
              {t("settings_profile_hint")}
            </Print>
          </Slip>
        </div>

        <div className="slips">
          <Slip title={t("settings_backup")}>
            <Print size={15.5}>{t("settings_backup_text")}</Print>
            <div className="words">
              <Word icon="download" onClick={download} data-testid="backup-download">
                {t("settings_backup_export")}
              </Word>
              <Word icon="upload" onClick={() => fileInput.current?.click()} data-testid="backup-restore">
                {t("web_backup_restore")}
              </Word>
              <input ref={fileInput} type="file" accept="application/json,.json" hidden onChange={(event) => void chosen(event.target.files?.[0], "backup")} data-testid="backup-file" />
            </div>
            {backupProblem ? (
              <p className="problem" role="alert" data-testid="backup-problem">
                {backupProblem}
              </p>
            ) : null}
          </Slip>

          <HistoryCard />

          <ImportCard problem={importProblem} onFile={(file) => void chosen(file, "import")} />

          <Slip title={t("account_title")} testId="account-card">
            <Print>{t("account_signed_in_as", user?.email ?? "")}</Print>
            <Print size={15} ink="soft">
              {t("account_everywhere")}
            </Print>
            <div className="words">
              <Word
                icon="logout"
                disabled={saving}
                onClick={() => {
                  pushed.current?.();
                  leave();
                }}
                data-testid="sign-out"
              >
                {t("account_sign_out")}
              </Word>
              <Word
                icon="delete"
                onClick={() => {
                  setUnderstood(false);
                  setAccountProblem(null);
                  setDeletingAccount(true);
                }}
                data-testid="delete-account"
              >
                {t("account_delete")}
              </Word>
            </div>
          </Slip>

          <Slip title={t("settings_about")}>
            <Print size={15.5}>{t("settings_about_text")}</Print>
            <Print size={15} ink="soft">
              {t("web_about_app")}
            </Print>
            <p className="legal-row" data-testid="legal-row">
              <LegalLinks lang={lang} />
            </p>
          </Slip>
        </div>
      </div>

      {editing ? (
        <ThemeEditor
          existing={editing === "new" ? null : editing}
          onClose={() => setEditing(null)}
          onSave={(theme) => {
            setEditing(null);
            void mutate(saveCustomTheme(theme));
            void mutate(setPrefs({ theme: CUSTOM_THEME_PREFIX + theme.id }));
          }}
          onDelete={
            editing === "new"
              ? null
              : () => {
                  setRemoving(editing);
                  setEditing(null);
                }
          }
        />
      ) : null}
      {askingAge ? (
        <AgeQuestion
          onYes={() => {
            wantAdults(true);
            setAskingAge(false);
          }}
          onClose={() => setAskingAge(false)}
        />
      ) : null}

      {removing ? (
        <PaperConfirm
          title={t("web_delete_theme_title", removing.name)}
          confirm={t("action_delete")}
          danger
          onClose={() => setRemoving(null)}
          onConfirm={() => {
            void mutate(deleteCustomTheme(removing.id));
            setRemoving(null);
          }}
        />
      ) : null}
      {restoring ? (
        <PaperConfirm
          title={t("restore_title")}
          text={`${t("restore_text")} (${restoring.books.length})`}
          confirm={t("restore_confirm")}
          danger
          testId="restore-dialog"
          onClose={() => setRestoring(null)}
          onConfirm={() => {
            void mutate(restoreBackup(restoring));
            setRestoring(null);
            notify(t("restore_done_title"));
          }}
        />
      ) : null}
      <ImportFlow plan={importing} onClose={() => setImporting(null)} />
      {deletingAccount ? (
        <PaperDialog
          title={t("account_delete")}
          onClose={closeDeleting}
          testId="delete-account-dialog"
          actions={
            <>
              <Word quiet disabled={busy} onClick={closeDeleting}>
                {t("action_cancel")}
              </Word>
              <Word disabled={!understood || busy} onClick={() => void deleteAccount()} data-testid="delete-account-confirm">
                {t("account_delete_confirm")}
              </Word>
            </>
          }
        >
          <p>{t("account_delete_text")}</p>
          <Typed as="p" size={14} weight={700}>
            {user?.email}
          </Typed>
          <TickLine label={t("web_account_delete_check")} checked={understood} disabled={busy} onChange={setUnderstood} testId="delete-account-check" />
          {accountProblem ? (
            <p className="problem" role="alert">
              {accountProblem}
            </p>
          ) : null}
        </PaperDialog>
      ) : null}
      {question}
    </DeskPage>
  );
}
