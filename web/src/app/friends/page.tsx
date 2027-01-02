"use client";

// Friends: my library card with the code on it, a card for everybody whose shelf I may look at, the pocket with
// the loans, and white slips with what friends may see of mine (ui/friends/FriendsScreen.kt in the app).

import Link from "next/link";
import { useState } from "react";
import type { CSSProperties, FormEvent, ReactNode } from "react";
import { FriendMenu } from "@/components/FriendMenu";
import { useI18n } from "@/components/i18n";
import { RulesLine } from "@/components/LegalLinks";
import { useLibrary } from "@/components/library";
import { LoanPocket } from "@/components/LoanPocket";
import { NotifyCard } from "@/components/NotifyCard";
import { useColumns } from "@/components/paper/columns";
import { CardLine, CardLines, DeskPage, IndexCard, useIndexCard } from "@/components/paper/frame";
import { LibraryCard } from "@/components/paper/librarycard";
import { Fitted, Hand, Print, Typed } from "@/components/paper/light";
import { BarCode, PencilPlus, Stamp } from "@/components/paper/marks";
import { Slip } from "@/components/paper/papers";
import { RuledField, TickLine, Word } from "@/components/paper/press";
import { PaperConfirm, PaperDialog, PaperMenu, PaperNameDialog } from "@/components/paper/slips";
import { handOn } from "@/components/sharing";
import { IconButton } from "@/components/ui";
import { formatMoment, localZone } from "@/lib/dates";
import { codeIn } from "@/lib/friendcode";
import { setPrefs } from "@/lib/mutations";
import { tiltOf } from "@/lib/paper";
import { bookColor, javaHash } from "@/lib/shelf";
import type { ServerFriend } from "@/lib/social";
import { displayCode } from "@/lib/social";
import { stampMonth } from "@/lib/stamps";
import { serverProblemKey } from "@/lib/supabase/errors";
import { reasonOf } from "@/lib/sync";

function AddFriendDialog({ onClose }: { onClose: () => void }) {
  const { t, lang } = useI18n();
  const { addFriend, notify } = useLibrary();
  const [code, setCode] = useState("");
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const enough = code.replace(/[^A-Za-z0-9]/g, "").length >= 10;
  const take = (text: string) => {
    setCode(codeIn(text) ?? text.toUpperCase().slice(0, 16));
    setProblem(null);
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (busy || !enough) return;
    setBusy(true);
    try {
      const name = await addFriend(code);
      notify(t("server_friend_added", name.trim() !== "" ? name : t("friends_someone")));
      onClose();
    } catch (error) {
      const reason = reasonOf(error);
      setProblem(t(serverProblemKey(reason), reason));
    } finally {
      setBusy(false);
    }
  };

  return (
    <PaperDialog
      title={t("server_add_friend")}
      onClose={onClose}
      testId="add-friend-dialog"
      actions={
        <>
          <Word quiet onClick={onClose}>
            {t("action_cancel")}
          </Word>
          <Word type="submit" form="friend-form" disabled={busy || !enough} data-testid="friend-code-add">
            {t("server_add_confirm")}
          </Word>
        </>
      }
    >
      <form id="friend-form" className="stack" onSubmit={submit}>
        <p>{t("server_add_friend_text")}</p>
        <RuledField
          className="code-field"
          label={t("server_code_label")}
          value={code}
          onChange={(event) => take(event.target.value)}
          onPaste={(event) => {
            // The field has one line: it would run those of a message together before the code in it can be found.
            const pasted = event.clipboardData.getData("text");
            if (codeIn(pasted) === null) return;
            event.preventDefault();
            take(pasted);
          }}
          error={problem}
          autoCapitalize="characters"
          autoComplete="off"
          spellCheck={false}
          data-first=""
          data-testid="friend-code-field"
        />
        <RulesLine lang={lang} sentence="rules_friends" />
      </form>
    </PaperDialog>
  );
}

/** The card of a friend: a band in their colour, their name by hand, how many books they have, and stamped since when we know each other. */
function FriendCard({ friend }: { friend: ServerFriend }) {
  const { t, plural, lang } = useI18n();
  const { libraries } = useLibrary();
  const library = libraries.get(friend.id);
  const name = friend.name.trim() !== "" ? friend.name : t("friends_someone");
  // It lies a little further to one side than the next one.
  const aside = 2 * (Math.abs(javaHash(friend.id)) % 3);
  return (
    <Slip kind="card" tilt={tiltOf(friend.id)} inside={0} className="friend-card" style={{ "--band": bookColor(friend.id), marginLeft: 2 + aside, marginRight: 8 - aside } as CSSProperties} testId="friend-card">
      <Link href={`/friends/library?id=${friend.id}`} className="friend-card-open" data-testid="open-friend">
        <span className="friend-card-words">
          <Hand size={28} className="friend-card-name">
            <Fitted>{name}</Fitted>
          </Hand>
          <Typed size={12.5} className="friend-card-books">
            {library ? plural("web_friend_books", library.library.books.length) : t("web_friend_no_library", name)}
          </Typed>
        </span>
        {friend.since > 0 ? (
          <Stamp ink="blue" size={11.5} tilt={-4} className="friend-card-since">
            {t("friends_since", stampMonth(friend.since, lang, localZone))}
          </Stamp>
        ) : null}
      </Link>
      <FriendMenu friend={friend} className="friend-card-menu" />
    </Slip>
  );
}

export default function FriendsPage() {
  const { t, plural, lang, locale } = useI18n();
  const { prefs, mutate, profile, setName, newCode, friends, friendsBusy, friendsProblem, lastSync, syncFriends, blocked, unblockPerson, reports, notify } = useLibrary();
  const { push } = useIndexCard();
  const columns = useColumns(1200);
  const [adding, setAdding] = useState(false);
  const [naming, setNaming] = useState<"name" | "before-adding" | "before-sharing" | null>(null);
  const [renewing, setRenewing] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  const code = displayCode(profile?.code ?? "");
  const named = prefs.profileName.trim() !== "";
  const shown = problem ?? (friendsProblem ? t(serverProblemKey(friendsProblem), friendsProblem) : null);

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(code);
      notify(t("server_code_copied"));
    } catch {
      // The code is on the page to be copied by hand.
    }
  };
  const handCodeOn = async (name: string) => {
    if ((await handOn(t("server_code_message", name, code))) === "copied") notify(t("server_code_copied"));
  };
  // Whoever gets the code is told whose it is, so there has to be a name, as before the first friend.
  const share = () => (named ? void handCodeOn(prefs.profileName.trim()) : setNaming("before-sharing"));
  const add = () => (named ? setAdding(true) : setNaming("before-adding"));

  const fail = (error: unknown) => {
    const reason = reasonOf(error);
    setProblem(t(serverProblemKey(reason), reason));
  };

  const unblock = async (id: string, name: string) => {
    setProblem(null);
    try {
      await unblockPerson(id);
      notify(t("friends_unblocked", name));
    } catch (error) {
      fail(error);
    }
  };

  const mine = (
    <div key="mine" className="papers">
      {/* Only whoever runs the server is told how many reports are waiting. */}
      {reports !== null && reports > 0 ? (
        <Slip as="div" tack className="reports-slip" testId="reportsWaiting">
          <Print size={15}>
            <strong>{plural("reports_waiting", reports)}.</strong> {t("reports_waiting_text")}
          </Print>
        </Slip>
      ) : null}

      <LibraryCard tilt={-0.6} inside={0} className="own-card" testId="code-card">
        <div className="own-card-upper">
          <div className="own-card-name">
            <span className="card-label">{t("lists_name")}</span>
            <Hand as="div" size={29}>
              <Fitted>{named ? prefs.profileName : " "}</Fitted>
            </Hand>
          </div>
          <div className="own-card-bars">{code !== "" ? <BarCode text={code} /> : null}</div>
        </div>
        <div className="own-card-lower">
          <div className="own-card-code">
            <span className="card-label">{t("server_your_code")}</span>
            <Typed as="div" size={21} weight={700} label data-testid="friend-code">
              {code !== "" ? code : " "}
            </Typed>
          </div>
          <div className="own-card-signs">
            <IconButton icon="copy" size={22} label={t("server_copy_code")} onClick={() => void copy()} disabled={code === ""} data-testid="copy-code" />
            <IconButton icon="share" size={22} label={t("server_share_code")} onClick={share} disabled={code === ""} data-testid="share-code" />
            <PaperMenu size={22} label={`${t("action_more")}: ${t("server_your_code")}`} testId="code-menu" items={[{ label: t("server_new_code"), icon: "refresh", disabled: code === "", onPick: () => setRenewing(true), testId: "new-code" }]} />
          </div>
        </div>
      </LibraryCard>

      {shown ? (
        <Slip as="div" className="problem-slip">
          <p className="problem" role="alert" data-testid="server-problem">
            {shown}
          </p>
        </Slip>
      ) : null}

      <Slip as="div" kind="card" tilt={-0.25} inside={0} className="blank-card">
        <button type="button" onClick={add} data-testid="add-friend">
          <PencilPlus />
          <Hand size={24}>{t("server_add_friend")}</Hand>
        </button>
      </Slip>
    </div>
  );

  const theirs = (
    <section key="theirs" className="papers" aria-label={t("friends_libraries")}>
      {friends.length === 0 ? (
        <Slip as="div" className="no-friends">
          <Print>{t("friends_empty")}</Print>
        </Slip>
      ) : null}
      {friends.map((friend) => (
        <FriendCard key={friend.id} friend={friend} />
      ))}
    </section>
  );

  const slips = (
    <div key="slips" className="papers papers-white">
      <Slip title={t("friends_share_title")} testId="share-card">
        <div className="row-between">
          <Hand size={24} data-testid="profile-name">
            {named ? prefs.profileName : t("friends_no_name")}
          </Hand>
          <Word onClick={() => setNaming("name")} data-testid="change-name">
            {t("friends_change_name")}
          </Word>
        </div>
        <TickLine label={t("friends_share_status")} hint={t("friends_share_status_hint")} checked={prefs.shareStatus} onChange={(value) => void mutate(setPrefs({ shareStatus: value }))} testId="share-status" />
        <TickLine label={t("friends_share_ratings")} hint={t("friends_share_ratings_hint")} checked={prefs.shareRatings} onChange={(value) => void mutate(setPrefs({ shareRatings: value }))} testId="share-ratings" />
      </Slip>

      <NotifyCard />

      {blocked.length > 0 ? (
        <Slip title={t("friends_blocked_title")} testId="blockedPeople">
          <Print size={15} ink="soft">
            {t("friends_blocked_hint")}
          </Print>
          {blocked.map((person) => {
            const name = person.name.trim() !== "" ? person.name : t("friends_someone");
            return (
              <div key={person.id} className="row-between blocked-person">
                <Hand size={23}>{name}</Hand>
                <Word aria-label={`${t("friends_unblock")}: ${name}`} onClick={() => void unblock(person.id, name)} data-testid={`unblock_${person.id}`}>
                  {t("friends_unblock")}
                </Word>
              </div>
            );
          })}
        </Slip>
      ) : null}

      <Slip title={t("rules_title")}>
        <RulesLine lang={lang} sentence="rules_friends" />
      </Slip>
    </div>
  );

  const loans = <LoanPocket key="loans" />;
  // On a phone one below the other as in the picture. In a wide window my own card and the loans lie at the left, my
  // friends beside them, and the white slips below those or in a column of their own.
  const beside: ReactNode[][] = columns === 1 ? [[mine, theirs, loans, slips]] : columns === 2 ? [[mine, loans], [theirs, slips]] : [[mine, loans], [theirs], [slips]];

  return (
    <DeskPage title={t("tab_friends")} className="friends-page" testId="friends-page">
      <IndexCard>
        <CardLines>
          <CardLine icon="personAdd" onClick={() => push(add)}>
            {t("server_add_friend")}
          </CardLine>
          <CardLine icon="share" hint={t("server_code_hint")} disabled={code === ""} onClick={() => push(share)}>
            {t("server_share_code")}
          </CardLine>
          <CardLine icon="book" href="/friends/loans">
            {t("loans_title")}
          </CardLine>
          <CardLine
            icon="refresh"
            hint={
              <span role="status" data-testid="sync-state">
                {friendsBusy ? t("server_syncing") : lastSync > 0 ? t("server_last_sync", formatMoment(lastSync, locale, true)) : t("server_never_synced")}
              </span>
            }
            disabled={friendsBusy}
            onClick={() => {
              setProblem(null);
              void syncFriends();
            }}
            data-testid="sync-now"
          >
            {t("server_sync_now")}
          </CardLine>
          <CardLine icon="settings" href="/settings">
            {t("settings_title")}
          </CardLine>
        </CardLines>
      </IndexCard>

      <div className="paper-columns">
        {beside.map((column, i) => (
          <div key={i} className="paper-column">
            {column}
          </div>
        ))}
      </div>

      {adding ? <AddFriendDialog onClose={() => setAdding(false)} /> : null}
      {naming ? (
        <PaperNameDialog
          title={t("friends_name_title")}
          label={t("settings_profile_name")}
          initial={prefs.profileName}
          onClose={() => setNaming(null)}
          onSave={(name) => {
            const then = naming;
            setNaming(null);
            void setName(name);
            if (then === "before-adding") setAdding(true);
            if (then === "before-sharing") void handCodeOn(name.trim());
          }}
        />
      ) : null}
      {renewing ? (
        <PaperConfirm
          title={t("server_new_code_title")}
          text={t("server_new_code_text")}
          confirm={t("server_new_code")}
          onClose={() => setRenewing(false)}
          onConfirm={() => {
            setRenewing(false);
            setProblem(null);
            newCode().catch(fail);
          }}
        />
      ) : null}
    </DeskPage>
  );
}
