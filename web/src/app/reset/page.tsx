"use client";

// Where the link of a "forgot password" mail leads: a new password is set here.

import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { useAuth } from "@/components/auth";
import { FrontDesk } from "@/components/FrontDesk";
import { useI18n } from "@/components/i18n";
import { usePageTitle } from "@/components/pageTitle";
import { LibraryCard } from "@/components/paper/librarycard";
import { Print } from "@/components/paper/light";
import { LeatherButton, RuledField, Word } from "@/components/paper/press";
import { Waiting } from "@/components/paper/Waiting";
import { authProblem } from "@/lib/supabase/errors";

export default function ResetPage() {
  const { t } = useI18n();
  usePageTitle(t("web_reset_title"));
  const { client, status, user, doneRecovering } = useAuth();
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  // The link signs the reader in for this one purpose. That takes a moment after the page opens.
  const [waited, setWaited] = useState(false);
  useEffect(() => {
    const timer = window.setTimeout(() => setWaited(true), 2500);
    return () => window.clearTimeout(timer);
  }, []);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (busy) return;
    setBusy(true);
    setProblem(null);
    try {
      const { error } = await client.auth.updateUser({ password });
      if (error) {
        const { key, detail } = authProblem(error);
        setProblem(t(key, detail));
      } else {
        setDone(true);
        doneRecovering();
      }
    } catch (error) {
      const { key, detail } = authProblem(error instanceof Error ? error : {});
      setProblem(t(key, detail));
    } finally {
      setBusy(false);
    }
  };

  return (
    <FrontDesk wood>
      <LibraryCard read className="sign-card" inside={0}>
        <div className="sign-form" data-testid="reset-box">
          <h1 className="page-title">{t("web_reset_title")}</h1>
          {done ? (
            <>
              <Print role="status" data-testid="reset-done">
                {t("web_reset_done")}
              </Print>
              <LeatherButton wide href="/">
                {t("web_to_shelf")}
              </LeatherButton>
            </>
          ) : status === "in" && user ? (
            <form className="sign-lines" onSubmit={submit} noValidate>
              <Print>{t("web_reset_text", user.email ?? "")}</Print>
              <RuledField label={t("web_password_new")} type="password" name="new-password" autoComplete="new-password" minLength={6} value={password} onChange={(event) => setPassword(event.target.value)} autoFocus data-testid="new-password" />
              {problem ? (
                <p className="problem" role="alert" data-testid="reset-problem">
                  {problem}
                </p>
              ) : null}
              <LeatherButton type="submit" wide disabled={busy || password.length < 6} data-testid="reset-save">
                {t("web_reset_save")}
              </LeatherButton>
            </form>
          ) : status === "loading" || !waited ? (
            <Waiting text={t("web_reset_waiting")} />
          ) : (
            <>
              <p className="problem" role="alert" data-testid="reset-invalid">
                {t("web_reset_invalid")}
              </p>
              <Word wide href="/login">
                {t("web_sign_in_back")}
              </Word>
            </>
          )}
        </div>
      </LibraryCard>
    </FrontDesk>
  );
}
