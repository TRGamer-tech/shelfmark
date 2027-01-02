-- Shelfmark server, for a Supabase project (the free plan is enough).
--
-- Run this whole file in the SQL editor of the project. Running it again is safe: it
-- only updates the functions and keeps all data.
--
-- Upgrading from the first version of this file (profiles tied to one phone, before
-- there were accounts): this file removes those old profiles. They cannot be turned
-- into accounts, people simply sign in and connect with their friends again.
--
-- How it is built
--   * People sign in with Supabase Auth (e-mail and password). An account is who you are,
--     on the phone and on the website alike.
--   * All data lives in the schema "shelfmark", which the Data API does not expose.
--     Row level security is switched on and has no policies, so even a mistake in the
--     API settings does not open the tables.
--   * The apps only call the functions named public.shelfmark_*. Each one works for the
--     signed-in caller and for nobody else. There is no way to name another user.
--   * Per account the server keeps: the whole library, so that phone and website show the
--     same shelf (the "vault"), the part of it the person chose to share with friends,
--     and the loans between friends: one record per loan that both sides read, so that
--     lender and borrower always see the same state of it. And up to ten earlier versions
--     of the library, which only the owner can list and bring back.
--   * Between friends people can read each other's words. So everybody can block somebody
--     and report what they saw. A report is kept for the people who run the server: the
--     table shelfmark.reports, and see "Blocking and reporting" in README.md.

create schema if not exists shelfmark;

-- Run over a server that is in use, this file and the calls of its readers would wait for each other. So it takes first
-- what nearly every one of those calls begins with.
do $$
begin
    if to_regclass('shelfmark.profiles') is not null then
        lock table shelfmark.profiles in access exclusive mode;
    end if;
end
$$;

-- ---------------------------------------------------------------------------------
-- Leaving the first version behind
-- ---------------------------------------------------------------------------------

do $$
begin
    if exists (
        select 1 from information_schema.columns
        where table_schema = 'shelfmark' and table_name = 'profiles' and column_name = 'secret_hash'
    ) then
        drop table if exists shelfmark.messages, shelfmark.libraries, shelfmark.friendships, shelfmark.profiles cascade;
    end if;
end
$$;

drop function if exists public.shelfmark_register(uuid, text, text);
drop function if exists public.shelfmark_new_code(uuid, text);
drop function if exists public.shelfmark_add_friend(uuid, text, text);
drop function if exists public.shelfmark_remove_friend(uuid, text, uuid);
drop function if exists public.shelfmark_publish(uuid, text, jsonb);
drop function if exists public.shelfmark_send(uuid, text, uuid, jsonb);
drop function if exists public.shelfmark_sync(uuid, text, jsonb, uuid[]);
drop function if exists public.shelfmark_delete_account(uuid, text);
drop function if exists shelfmark.check_caller(uuid, text);
drop function if exists shelfmark.hash_secret(text);

-- The second version passed borrow requests as messages, one private note on each side.
-- Loans replaced them. A request that was still on its way is dropped with the mailbox.
drop table if exists shelfmark.messages;

-- ---------------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------------

-- What friends see of an account: a name and the code to connect with.
create table if not exists shelfmark.profiles (
    id uuid primary key references auth.users (id) on delete cascade,
    name text not null default '',
    -- What a friend types in to connect. Handed out by the owner, can be replaced.
    code text not null unique,
    created_at timestamptz not null default now(),
    seen_at timestamptz not null default now()
);

-- One row per direction. Friends always exist as a pair of rows.
create table if not exists shelfmark.friendships (
    user_id uuid not null references shelfmark.profiles (id) on delete cascade,
    friend_id uuid not null references shelfmark.profiles (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (user_id, friend_id)
);
-- On the row of the one whose code was typed in: the friend came by that code. That is
-- what every device of the code's owner is told as news, and what the one who typed it
-- already knows.
alter table shelfmark.friendships add column if not exists joined boolean not null default false;


-- The snapshot of a library that its owner shares with friends.
create table if not exists shelfmark.libraries (
    owner_id uuid primary key references shelfmark.profiles (id) on delete cascade,
    payload jsonb not null,
    updated_at timestamptz not null default now()
);

-- A loan of one book between two friends, from the first question to the day the book is
-- back. One row that both of them read, changed only through shelfmark_loan_act, which
-- knows who may do what and when:
--
--   asked       the borrower asked
--   agreed      the lender said yes: the book is reserved
--   handed      the lender says the book was handed over
--   on_loan     the borrower confirmed having it
--   given_back  the borrower says the book was given back
--   returned    the lender confirmed having it back          (the end)
--   declined    the lender said no                           (the end)
--   withdrawn   the borrower took the question back          (the end)
--   cancelled   the lender took the yes back                 (the end)
create table if not exists shelfmark.loans (
    id uuid primary key default gen_random_uuid(),
    lender_id uuid not null references shelfmark.profiles (id) on delete cascade,
    borrower_id uuid not null references shelfmark.profiles (id) on delete cascade,
    -- The id of the book in the lender's own library.
    book_id bigint not null,
    -- What the borrower saw when asking: title, authors, isbn, coverUrl, pageCount, format.
    book jsonb not null default '{}'::jsonb,
    note text not null default '',
    state text not null default 'asked'
        check (state in ('asked', 'agreed', 'handed', 'on_loan', 'given_back', 'returned', 'declined', 'withdrawn', 'cancelled')),
    -- Why it was declined or cancelled, in the lender's words. 'taken' when somebody else got the book.
    reason text not null default '',
    -- Back by this day, counted in days since 1 January 1970. Null: no fixed day.
    due_on bigint,
    -- Moments, in milliseconds since 1970 like everywhere else.
    asked_at bigint not null,
    agreed_at bigint,
    handed_at bigint,
    received_at bigint,
    given_back_at bigint,
    closed_at bigint,
    updated_at bigint not null,
    updated_by uuid,
    -- A loan that is over can be put away by each side for itself.
    hidden_by_lender boolean not null default false,
    hidden_by_borrower boolean not null default false
);

create index if not exists loans_lender on shelfmark.loans (lender_id, book_id);
create index if not exists loans_borrower on shelfmark.loans (borrower_id);
-- What both sides have put away, for the housekeeping of the daily check. Nearly always empty.
create index if not exists loans_put_away on shelfmark.loans (id) where hidden_by_lender and hidden_by_borrower;

-- The whole library of an account, as one document. Only its owner ever sees it.
-- The revision goes up by one with every save, which is how a phone notices that the
-- website changed something in the meantime, and the other way round.
create table if not exists shelfmark.vaults (
    owner_id uuid primary key references auth.users (id) on delete cascade,
    payload jsonb not null,
    revision bigint not null default 1,
    updated_at timestamptz not null default now()
);

-- Earlier versions of a library, as a net under everything that could ever go wrong with
-- keeping one library in step on several devices. A save puts the version it replaces
-- here, unless one was put here within the last hour. Kept are the five newest, and
-- beyond those the last one of each of the five most recent days that have any: ten at
-- most, reaching back hours and days. Only the owner can list them and bring one back.
create table if not exists shelfmark.vault_history (
    owner_id uuid not null references auth.users (id) on delete cascade,
    revision bigint not null,
    payload jsonb not null,
    -- When this version was saved, not when it was replaced.
    saved_at timestamptz not null,
    -- How many books it holds, so that the list of versions does not open every one of them. Null in rows from before.
    books int,
    primary key (owner_id, revision)
);
alter table shelfmark.vault_history add column if not exists books int;

-- Who does not want to hear from whom: a row per person somebody blocked. Only the one who
-- blocked sees it, the other one is never told.
create table if not exists shelfmark.blocks (
    user_id uuid not null references shelfmark.profiles (id) on delete cascade,
    blocked_id uuid not null references shelfmark.profiles (id) on delete cascade,
    -- Their name at that moment. Whatever they call themselves later does not get through.
    name text not null default '',
    created_at timestamptz not null default now(),
    primary key (user_id, blocked_id)
);

-- What somebody reported about somebody else. Nobody reads this through the apps: it is for
-- the people who run the server, in the dashboard. It goes when either account goes.
create table if not exists shelfmark.reports (
    id uuid primary key default gen_random_uuid(),
    reporter_id uuid not null references shelfmark.profiles (id) on delete cascade,
    person_id uuid not null references shelfmark.profiles (id) on delete cascade,
    -- What it is about: the person, a book on their shelf (its id there) or a loan (its id).
    kind text not null check (kind in ('person', 'book', 'loan')),
    ref text not null default '',
    reason text not null check (reason in ('abuse', 'hate', 'sexual', 'spam', 'impostor', 'other')),
    -- What the reporter wrote about it.
    words text not null default '',
    -- What there was to see at that moment. The server copies it itself, so nobody can put
    -- words into somebody else's mouth.
    seen jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now(),
    -- Set by hand once it has been dealt with. 90 days later the report is deleted.
    closed_at timestamptz
);
create unique index if not exists reports_open on shelfmark.reports (reporter_id, person_id, kind, ref) where closed_at is null;
create index if not exists reports_closed on shelfmark.reports (closed_at) where closed_at is not null;

-- What single saves changed, for the devices that have the library from before them: most saves
-- change one book, and a library has hundreds. They are of use only as long as there is one for
-- every revision in between, so a save of the whole library throws them away.
create table if not exists shelfmark.vault_patches (
    owner_id uuid not null references shelfmark.profiles (id) on delete cascade,
    revision bigint not null,
    patch jsonb not null,
    primary key (owner_id, revision)
);

-- The same for the part of it that friends see: what changed from one time it was published to the
-- next. They form one row without a gap that ends with what is there now, because publishing the
-- whole of it throws them away.
create table if not exists shelfmark.library_patches (
    owner_id uuid not null references shelfmark.profiles (id) on delete cascade,
    published_at timestamptz not null,
    before_at timestamptz not null,
    patch jsonb not null,
    primary key (owner_id, published_at)
);

-- The accounts of the people who run the server. Their apps say when a report is waiting.
create table if not exists shelfmark.operators (
    user_id uuid primary key references auth.users (id) on delete cascade
);

-- A single row that the daily check of the apps writes to. Free projects are paused
-- when the database sees no activity for a week, and this is that activity.
create table if not exists shelfmark.heartbeat (
    id int primary key default 1 check (id = 1),
    pinged_at timestamptz not null default now(),
    pings bigint not null default 0
);

insert into shelfmark.heartbeat (id) values (1) on conflict (id) do nothing;

alter table shelfmark.profiles enable row level security;
alter table shelfmark.friendships enable row level security;
alter table shelfmark.libraries enable row level security;
alter table shelfmark.loans enable row level security;
alter table shelfmark.vaults enable row level security;
alter table shelfmark.vault_history enable row level security;
alter table shelfmark.vault_patches enable row level security;
alter table shelfmark.library_patches enable row level security;
alter table shelfmark.heartbeat enable row level security;
alter table shelfmark.blocks enable row level security;
alter table shelfmark.reports enable row level security;
alter table shelfmark.operators enable row level security;

revoke all on schema shelfmark from public;
revoke all on all tables in schema shelfmark from public;

do $$
begin
    -- The roles the Data API uses. They exist in every Supabase project.
    if exists (select 1 from pg_roles where rolname = 'anon') then
        revoke all on schema shelfmark from anon;
        revoke all on all tables in schema shelfmark from anon;
    end if;
    if exists (select 1 from pg_roles where rolname = 'authenticated') then
        revoke all on schema shelfmark from authenticated;
        revoke all on all tables in schema shelfmark from authenticated;
    end if;
end
$$;

-- ---------------------------------------------------------------------------------
-- Helpers, not reachable from outside
-- ---------------------------------------------------------------------------------

-- Ten characters from an alphabet without the look-alikes 0, O, 1 and I.
create or replace function shelfmark.new_code()
returns text
language plpgsql
set search_path = ''
as $$
declare
    alphabet constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    bytes bytea;
    result text;
    i int;
begin
    loop
        bytes := uuid_send(gen_random_uuid());
        result := '';
        -- These ten bytes of a random UUID are random in every bit.
        foreach i in array array[0, 1, 2, 3, 4, 5, 7, 9, 10, 11] loop
            result := result || substr(alphabet, (get_byte(bytes, i) % 32) + 1, 1);
        end loop;
        exit when not exists (select 1 from shelfmark.profiles where code = result);
    end loop;
    return result;
end
$$;

-- Whether every number in a document is as short as a library has them. PostgreSQL keeps 1e131071 in ten bytes and
-- writes it out with 131,072 digits: a few thousand of them in a save, or in what a friend publishes, take all the
-- memory there is as soon as somebody makes a text of it. So this comes before any bound that counts the signs.
create or replace function shelfmark.plain(p_document jsonb)
returns boolean
language sql
immutable
set search_path = ''
set jit = off
as $$
    select not exists (
        -- Lists, entries and their fields one by one, and only what lies deeper by a path.
        select 1
        from jsonb_each(case when jsonb_typeof(p_document) = 'object' then p_document else jsonb_build_object('', p_document) end) l,
        jsonb_array_elements(case when jsonb_typeof(l.value) = 'array' then l.value else jsonb_build_array(l.value) end) e,
        jsonb_each(case when jsonb_typeof(e.value) = 'object' then e.value else jsonb_build_object('', e.value) end) f
        where (jsonb_typeof(f.value) = 'number' and octet_length(f.value::text) > 40)
           or (jsonb_typeof(f.value) in ('object', 'array') and exists (
               select 1 from jsonb_path_query(f.value, '$.** ? (@.type() == "number")') n where octet_length(n::text) > 40
           ))
    )
$$;

-- Who is calling. Stops the call when nobody is signed in. Makes sure the caller has a
-- profile (it is created the first time it is needed) and notes that they were seen.
create or replace function shelfmark.me()
returns uuid
language plpgsql
set search_path = ''
as $$
declare
    caller uuid := auth.uid();
begin
    if caller is null then
        raise exception 'shelfmark:signed_out';
    end if;
    update shelfmark.profiles set seen_at = now() where id = caller;
    if not found then
        begin
            insert into shelfmark.profiles (id, code) values (caller, shelfmark.new_code())
            on conflict (id) do nothing;
        exception when foreign_key_violation then
            -- The account was deleted on another device. Its sign-in there lives on for up to an hour.
            raise exception 'shelfmark:signed_out';
        end;
    end if;
    return caller;
end
$$;

-- Lets two people change what is between them one after the other. Each of these calls looks first and writes then, and two that
-- meet would not see what the other is about to write: friends although one of them was just blocked, a question to nobody.
create or replace function shelfmark.one_at_a_time(p_one text, p_other text)
returns void
language sql
set search_path = ''
as $$
    select pg_advisory_xact_lock(hashtextextended(least(p_one, p_other) || ' ' || greatest(p_one, p_other), 0))
$$;

-- The same for a call that only looks. It writes once an hour at most: this is what every open
-- app asks every minute. Whatever changes something calls shelfmark.me(), whose write also makes
-- two calls of one person wait for each other.
create or replace function shelfmark.me_looking()
returns uuid
language plpgsql
set search_path = ''
as $$
declare
    caller uuid := auth.uid();
begin
    if caller is not null and exists (
        select 1 from shelfmark.profiles where id = caller and seen_at > now() - interval '1 hour'
    ) then
        return caller;
    end if;
    return shelfmark.me();
end
$$;

create or replace function shelfmark.millis(p_time timestamptz)
returns bigint
language sql
immutable
set search_path = ''
as $$
    select floor(extract(epoch from p_time) * 1000)::bigint;
$$;

-- Whether two people have anything to do with each other: friends, the two sides of a loan,
-- or one of them blocked the other. Nobody can block or report a stranger by guessing an id.
create or replace function shelfmark.knows(p_me uuid, p_person uuid)
returns boolean
language sql
stable
set search_path = ''
as $$
    select p_me is distinct from p_person and (
        exists (select 1 from shelfmark.friendships where user_id = p_me and friend_id = p_person)
        or exists (select 1 from shelfmark.blocks where user_id = p_me and blocked_id = p_person)
        or exists (
            select 1 from shelfmark.loans
            where (lender_id = p_me and borrower_id = p_person) or (lender_id = p_person and borrower_id = p_me)
        )
    )
$$;

-- ---------------------------------------------------------------------------------
-- What the apps call
-- ---------------------------------------------------------------------------------

-- The daily check. Needs no account and tells nothing about anyone.
create or replace function public.shelfmark_ping()
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
begin
    -- Once a minute is enough, and whoever asks more often does not wait in line for this row.
    update shelfmark.heartbeat set pinged_at = now(), pings = pings + 1 where id = 1 and pinged_at < now() - interval '1 minute';
    -- Housekeeping on the way: loans that are over and that both sides have put away.
    delete from shelfmark.loans where hidden_by_lender and hidden_by_borrower;
    -- And reports that were dealt with a while ago.
    delete from shelfmark.reports where closed_at < now() - interval '90 days';
    return jsonb_build_object('ok', true, 'schema', 7, 'time', shelfmark.millis(now()));
end
$$;

-- Says hello after signing in: returns the caller's profile, and sets the name when one is given.
create or replace function public.shelfmark_hello(p_name text default null)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
begin
    if p_name is not null then
        update shelfmark.profiles set name = left(p_name, 60) where id = me;
    end if;
    return (select jsonb_build_object('id', id, 'code', code, 'name', name) from shelfmark.profiles where id = me);
end
$$;

-- Replaces the friend code, so the old one stops working for people who still have it.
create or replace function public.shelfmark_new_code()
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
    fresh text := shelfmark.new_code();
begin
    update shelfmark.profiles set code = fresh where id = me;
    return jsonb_build_object('code', fresh);
end
$$;

-- Redeems a friend's code. Both become friends of each other at once.
create or replace function public.shelfmark_add_friend(p_code text)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
    friend shelfmark.profiles%rowtype;
begin
    select * into friend
    from shelfmark.profiles
    where code = upper(regexp_replace(coalesce(p_code, ''), '[^A-Za-z0-9]', '', 'g'));
    if not found then
        raise exception 'shelfmark:unknown_code';
    end if;
    if friend.id = me then
        raise exception 'shelfmark:own_code';
    end if;
    perform shelfmark.one_at_a_time(me::text, friend.id::text);
    -- Whoever blocked the caller cannot be found by them, and that looks like a code nobody
    -- has: the caller is not told.
    if exists (select 1 from shelfmark.blocks where user_id = friend.id and blocked_id = me) then
        raise exception 'shelfmark:unknown_code';
    end if;
    -- The other way round it is said, so that nobody is unblocked by accident.
    if exists (select 1 from shelfmark.blocks where user_id = me and blocked_id = friend.id) then
        raise exception 'shelfmark:blocked';
    end if;
    -- On both sides: whoever types a code in must not fill up the list of the one whose code it is.
    if (select count(*) from shelfmark.friendships where user_id = me) >= 500
        or (select count(*) from shelfmark.friendships where user_id = friend.id) >= 500
    then
        raise exception 'shelfmark:full';
    end if;
    insert into shelfmark.friendships (user_id, friend_id, joined) values (me, friend.id, false), (friend.id, me, true)
    on conflict do nothing;
    return jsonb_build_object('id', friend.id, 'name', friend.name);
end
$$;

-- Ends a friendship for both sides. Questions nobody answered yet end with it. A book that
-- is reserved or on loan stays a loan: it is still in somebody else's hands.
create or replace function public.shelfmark_remove_friend(p_friend uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
begin
    perform shelfmark.one_at_a_time(me::text, p_friend::text);
    delete from shelfmark.friendships
    where (user_id = me and friend_id = p_friend) or (user_id = p_friend and friend_id = me);
    -- Whoever ends the friendship ends the open questions with it: their own are taken back,
    -- the friend's are answered with a no.
    update shelfmark.loans
    set state = case when borrower_id = me then 'withdrawn' else 'declined' end,
        closed_at = shelfmark.millis(now()), updated_at = shelfmark.millis(now()), updated_by = me
    where state = 'asked'
      and ((lender_id = me and borrower_id = p_friend) or (lender_id = p_friend and borrower_id = me));
    return jsonb_build_object('ok', true);
end
$$;

-- Blocks somebody the caller has to do with. The friendship ends for both, as with
-- shelfmark_remove_friend, neither can come back by a code, and nothing they write is shown
-- to the caller any more. A book that is on loan stays a loan, without their words. The
-- caller gets a new friend code, so that the old one does not let them in with another account.
create or replace function public.shelfmark_block(p_person uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
    fresh text;
begin
    perform shelfmark.one_at_a_time(me::text, p_person::text);
    if p_person is null or not shelfmark.knows(me, p_person) then
        raise exception 'shelfmark:unknown_person';
    end if;
    insert into shelfmark.blocks (user_id, blocked_id, name)
    select me, id, name from shelfmark.profiles where id = p_person
    on conflict (user_id, blocked_id) do nothing;
    -- Asked a second time, because the first answer got lost: nothing left to do.
    if found then
        perform public.shelfmark_remove_friend(p_person);
        -- What is over between the two goes from the caller's list in one go.
        update shelfmark.loans
        set hidden_by_lender = hidden_by_lender or lender_id = me, hidden_by_borrower = hidden_by_borrower or borrower_id = me
        where state in ('returned', 'declined', 'withdrawn', 'cancelled')
          and ((lender_id = me and borrower_id = p_person) or (lender_id = p_person and borrower_id = me));
        fresh := shelfmark.new_code();
        update shelfmark.profiles set code = fresh where id = me;
    end if;
    return jsonb_build_object('ok', true, 'code', (select code from shelfmark.profiles where id = me));
end
$$;

-- Takes a block back. They are no friends again by that, for this it takes a code as always.
create or replace function public.shelfmark_unblock(p_person uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
begin
    delete from shelfmark.blocks where user_id = me and blocked_id = p_person;
    return jsonb_build_object('ok', true);
end
$$;

-- Reports somebody, or one thing of theirs: p_book is the id of a book on their shelf, p_loan
-- a loan between the two. p_reason is abuse, hate, sexual, spam, impostor or other, p_words
-- what the caller has to say about it. Reporting the same thing again replaces the open report.
create or replace function public.shelfmark_report(p_person uuid, p_reason text, p_words text default '', p_book bigint default null, p_loan uuid default null)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
    what text := 'person';
    which text := '';
    seen jsonb;
    book jsonb;
    loan shelfmark.loans;
begin
    if p_person is null or not shelfmark.knows(me, p_person) then
        raise exception 'shelfmark:unknown_person';
    end if;
    if p_reason is null or p_reason not in ('abuse', 'hate', 'sexual', 'spam', 'impostor', 'other') then
        raise exception 'shelfmark:invalid';
    end if;
    select jsonb_build_object('name', name) into seen from shelfmark.profiles where id = p_person;
    if p_loan is not null then
        select * into loan from shelfmark.loans
        where id = p_loan
          and ((lender_id = me and borrower_id = p_person) or (lender_id = p_person and borrower_id = me));
        if not found then
            raise exception 'shelfmark:unknown_loan';
        end if;
        what := 'loan';
        which := p_loan::text;
        seen := seen || jsonb_build_object('title', loan.book ->> 'title', 'note', loan.note, 'reason', loan.reason, 'askedBy', case when loan.borrower_id = me then 'reporter' else 'person' end);
    elsif p_book is not null then
        what := 'book';
        which := p_book::text;
        select b into book
        from shelfmark.libraries l,
             jsonb_array_elements(case when jsonb_typeof(l.payload #> '{library,books}') = 'array' then l.payload #> '{library,books}' else '[]'::jsonb end) b
        where l.owner_id = p_person and b ->> 'id' = which
        limit 1;
        -- A book that is gone by now is still reported, with its number only.
        if book is not null then
            seen := seen || jsonb_build_object(
                'title', left(book ->> 'title', 300), 'authors', left(book ->> 'authors', 300),
                'review', left(book ->> 'review', 5000), 'coverUrl', left(book ->> 'coverUrl', 600)
            );
        end if;
    end if;
    if (select count(*) from shelfmark.reports where reporter_id = me and closed_at is null) >= 50
        and not exists (select 1 from shelfmark.reports where reporter_id = me and person_id = p_person and kind = what and ref = which and closed_at is null)
    then
        raise exception 'shelfmark:full';
    end if;
    insert into shelfmark.reports (reporter_id, person_id, kind, ref, reason, words, seen)
    values (me, p_person, what, which, p_reason, left(btrim(coalesce(p_words, '')), 1000), jsonb_strip_nulls(seen))
    on conflict (reporter_id, person_id, kind, ref) where closed_at is null
    do update set reason = excluded.reason, words = excluded.words, seen = excluded.seen, created_at = now();
    return jsonb_build_object('ok', true);
end
$$;

-- Stores the snapshot of the caller's library that friends may see.
create or replace function public.shelfmark_publish(p_library jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
    stamp timestamptz := now();
begin
    if p_library is null or jsonb_typeof(p_library) <> 'object' or not shelfmark.plain(p_library) then
        raise exception 'shelfmark:bad_request';
    end if;
    if octet_length(p_library::text) > 4000000 then
        raise exception 'shelfmark:too_large';
    end if;
    -- Every device of an account publishes the same change. Only the first one is news for friends,
    -- the time the snapshot was made says nothing about what is in it.
    insert into shelfmark.libraries as l (owner_id, payload, updated_at) values (me, p_library, stamp)
    on conflict (owner_id) do update set payload = excluded.payload, updated_at = excluded.updated_at
        where l.payload #- '{library,createdAt}' is distinct from excluded.payload #- '{library,createdAt}';
    if found then
        delete from shelfmark.library_patches where owner_id = me;
    end if;
    return jsonb_build_object('at', (select shelfmark.millis(updated_at) from shelfmark.libraries where owner_id = me));
end
$$;

-- The same for what changed in it alone. The lists and the rest are those of the "library" in the
-- document, and p_at is what the last answer to a publish said. Refused with 'shelfmark:conflict'
-- when something else has been published since, or nothing yet: then the whole of it is sent.
create or replace function public.shelfmark_publish_patch(
    p_at bigint, p_set jsonb default '{}'::jsonb, p_gone jsonb default '{}'::jsonb, p_rest jsonb default '{}'::jsonb
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
    mine shelfmark.libraries%rowtype;
    document jsonb;
    stamp timestamptz := now();
begin
    if not shelfmark.is_patch(p_set, p_gone, p_rest) then
        raise exception 'shelfmark:bad_request';
    end if;
    select * into mine from shelfmark.libraries where owner_id = me for update;
    if not found or shelfmark.millis(mine.updated_at) is distinct from p_at then
        raise exception 'shelfmark:conflict';
    end if;
    document := jsonb_set(mine.payload, '{library}', shelfmark.patched(mine.payload -> 'library', p_set, p_gone, p_rest));
    if octet_length(document::text) > 4000000 then
        raise exception 'shelfmark:too_large';
    end if;
    -- Two in the same millisecond would look like one to a friend who has the first.
    stamp := greatest(stamp, mine.updated_at + interval '1 millisecond');
    update shelfmark.libraries set payload = document, updated_at = stamp where owner_id = me;
    insert into shelfmark.library_patches (owner_id, published_at, before_at, patch)
    values (me, stamp, mine.updated_at, jsonb_build_object('set', p_set, 'gone', p_gone, 'rest', p_rest));
    -- The last fifty, and no more than a megabyte of them. A friend who is further behind gets the whole shelf.
    delete from shelfmark.library_patches p
    using (
        select published_at, row_number() over newest as place, sum(pg_column_size(patch)) over newest as weight
        from shelfmark.library_patches where owner_id = me
        window newest as (order by published_at desc)
    ) w
    where p.owner_id = me and p.published_at = w.published_at and (w.place > 50 or w.weight > 1000000);
    return jsonb_build_object('at', shelfmark.millis(stamp), 'holds', shelfmark.holds(document -> 'library'));
end
$$;

-- Borrow requests used to travel as messages. They are loans now (see below). The
-- function stays so that a version of the app from before says why nothing happens,
-- instead of leaving a request that nobody will ever read.
create or replace function public.shelfmark_send(p_to uuid, p_payload jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
begin
    perform shelfmark.me();
    raise exception 'shelfmark:outdated';
end
$$;

-- A loan as one of its two sides sees it. Of somebody that side blocked, nothing they wrote
-- is in it: not the note, not the reason, and their name is the one from before the block.
create or replace function shelfmark.loan_json(p_loan shelfmark.loans, p_me uuid)
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
    select jsonb_build_object(
        'id', p_loan.id,
        'role', case when side.lender then 'lender' else 'borrower' end,
        'peer', side.peer,
        'peerName', coalesce(block.name, (select name from shelfmark.profiles where id = side.peer), ''),
        'bookId', p_loan.book_id,
        'book', p_loan.book,
        'note', case when block.user_id is not null and side.lender then '' else p_loan.note end,
        'state', p_loan.state,
        'reason', case when block.user_id is not null and not side.lender and p_loan.reason <> 'taken' then '' else p_loan.reason end,
        'dueOn', p_loan.due_on,
        'askedAt', p_loan.asked_at,
        'agreedAt', p_loan.agreed_at,
        'handedAt', p_loan.handed_at,
        'receivedAt', p_loan.received_at,
        'givenBackAt', p_loan.given_back_at,
        'closedAt', p_loan.closed_at,
        'updatedAt', p_loan.updated_at,
        -- Whether the last step was the caller's own. News is what the other side did.
        'byMe', p_loan.updated_by is not distinct from p_me
    )
    from (
        select p_loan.lender_id = p_me as lender,
               case when p_loan.lender_id = p_me then p_loan.borrower_id else p_loan.lender_id end as peer
    ) side
    left join shelfmark.blocks block on block.user_id = p_me and block.blocked_id = side.peer
$$;

-- Asks a friend for a book. p_book is the id of the book in the friend's library, p_info
-- what the asker sees of it (title, authors, isbn, coverUrl, pageCount, format).
-- Asking twice for the same book gives back the question that is still open.
create or replace function public.shelfmark_loan_ask(p_friend uuid, p_book bigint, p_info jsonb default '{}'::jsonb, p_note text default '')
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
    info jsonb := coalesce(p_info, '{}'::jsonb);
    pages int;
    loan shelfmark.loans;
    book jsonb;
    moment bigint := shelfmark.millis(now());
begin
    if p_friend is null or p_book is null or p_friend = me then
        raise exception 'shelfmark:invalid';
    end if;
    perform shelfmark.one_at_a_time(me::text, p_friend::text);
    -- And whoever asks for a book waits for the one it is being promised to.
    perform shelfmark.one_at_a_time(p_friend::text, p_book::text);
    if not exists (select 1 from shelfmark.friendships where user_id = me and friend_id = p_friend) then
        raise exception 'shelfmark:not_friends';
    end if;
    if btrim(coalesce(info ->> 'title', '')) = '' then
        raise exception 'shelfmark:invalid';
    end if;
    select * into loan from shelfmark.loans
    where lender_id = p_friend and borrower_id = me and book_id = p_book
      and state in ('asked', 'agreed', 'handed', 'on_loan', 'given_back')
    limit 1;
    if found then
        -- The same book once more, while the last time is not settled: then that loan is in the list again.
        if loan.hidden_by_borrower then
            update shelfmark.loans set hidden_by_borrower = false where id = loan.id returning * into loan;
        end if;
        return shelfmark.loan_json(loan, me);
    end if;
    -- Reserved for somebody, or in somebody's hands.
    if exists (
        select 1 from shelfmark.loans
        where lender_id = p_friend and book_id = p_book and state in ('agreed', 'handed', 'on_loan', 'given_back')
    ) then
        raise exception 'shelfmark:taken';
    end if;
    if (select count(*) from shelfmark.loans where borrower_id = me and state = 'asked') >= 50 then
        raise exception 'shelfmark:full';
    end if;
    -- Questions that were taken back count as well: each of them stays in the lender's list.
    if (select count(*) from shelfmark.loans where borrower_id = me and lender_id = p_friend and asked_at > moment - 30 * 86400000::bigint) >= 100 then
        raise exception 'shelfmark:full';
    end if;
    -- The book is the one on the lender's shelf, whatever the question says about it. One that is not there (the shelf came as a file)
    -- goes by the words of the one who asks, but without the address of a picture: the lender would load it from wherever it leads.
    select b.value into book
    from shelfmark.libraries l,
         jsonb_array_elements(case when jsonb_typeof(l.payload #> '{library,books}') = 'array' then l.payload #> '{library,books}' else '[]'::jsonb end) b
    where l.owner_id = p_friend and b.value ->> 'id' = p_book::text
    limit 1;
    info := coalesce(book, info - 'coverUrl');
    begin
        -- A shelf calls them "pages" and a question "pageCount". Where neither says it there are none: least() would take the bound for an answer.
        pages := greatest(0, least(100000, coalesce((info ->> 'pages')::int, (info ->> 'pageCount')::int, 0)));
    exception when others then
        pages := 0;
    end;
    insert into shelfmark.loans (lender_id, borrower_id, book_id, book, note, asked_at, updated_at, updated_by)
    values (
        p_friend, me, p_book,
        -- Only what is known to be there, and no longer than a book needs.
        jsonb_build_object(
            'title', left(btrim(info ->> 'title'), 300),
            'authors', left(coalesce(info ->> 'authors', ''), 300),
            'isbn', left(coalesce(info ->> 'isbn', ''), 20),
            'coverUrl', left(coalesce(info ->> 'coverUrl', ''), 600),
            'pageCount', coalesce(pages, 0),
            'format', left(coalesce(info ->> 'format', 'UNKNOWN'), 20)
        ),
        left(btrim(coalesce(p_note, '')), 300), moment, moment, me
    )
    returning * into loan;
    return shelfmark.loan_json(loan, me);
end
$$;

-- One step in the life of a loan. Who may take which step, and from where:
--
--   the lender     agree        asked -> agreed        p_due: back by this day, null for no fixed day
--                  decline      asked -> declined      p_reason: why, optional
--                  cancel       agreed, handed -> cancelled
--                  hand         agreed -> handed       "I handed it over"
--                  undo_hand    handed -> agreed
--                  take_back    given_back -> returned "I have it back"
--                  not_returned given_back -> on_loan  "I did not get it back"
--                  close        on_loan -> returned    the book is back and the borrower never said so
--                  set_due      agreed, handed, on_loan, given_back: another day, or none
--   the borrower   withdraw     asked, agreed -> withdrawn
--                  receive      handed -> on_loan      "I have it"
--                  not_received handed -> agreed       "I did not get it"
--                  give_back    on_loan -> given_back  "I gave it back"
--                  undo_give_back given_back -> on_loan
--   either         hide         a loan that is over, put away for the caller only
--   the borrower   hide         given_back, a week after it: also when the lender never says that it is back
--
-- Handing over takes the lender first and then the borrower, giving back the borrower
-- first and then the lender. Anything else is refused with shelfmark:not_allowed.
create or replace function public.shelfmark_loan_act(p_loan uuid, p_action text, p_due bigint default null, p_reason text default '')
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
    loan shelfmark.loans;
    lender boolean;
    moment bigint := shelfmark.millis(now());
    over constant text[] := array['returned', 'declined', 'withdrawn', 'cancelled'];
begin
    if p_action = 'agree' then
        perform shelfmark.one_at_a_time(me::text, (select book_id::text from shelfmark.loans where id = p_loan and lender_id = me));
    end if;
    select * into loan from shelfmark.loans
    where id = p_loan and (lender_id = me or borrower_id = me)
    for update;
    if not found then
        raise exception 'shelfmark:unknown_loan';
    end if;
    lender := loan.lender_id = me;
    if p_due is not null and (p_due < 0 or p_due > 100000) then
        raise exception 'shelfmark:invalid';
    end if;

    if p_action = 'hide' and (loan.state = any (over) or (not lender and loan.state = 'given_back' and loan.given_back_at < moment - 7 * 86400000::bigint)) then
        if lender then
            update shelfmark.loans set hidden_by_lender = true where id = loan.id returning * into loan;
        else
            update shelfmark.loans set hidden_by_borrower = true where id = loan.id returning * into loan;
        end if;
        return shelfmark.loan_json(loan, me);
    end if;

    if lender and p_action = 'agree' and loan.state = 'asked' then
        -- A book can be promised to one person at a time.
        if exists (
            select 1 from shelfmark.loans
            where lender_id = me and book_id = loan.book_id and id <> loan.id
              and state in ('agreed', 'handed', 'on_loan', 'given_back')
        ) then
            raise exception 'shelfmark:taken';
        end if;
        update shelfmark.loans set state = 'agreed', agreed_at = moment, due_on = p_due where id = loan.id;
        -- Whoever else asked for it is told that it went to somebody else.
        update shelfmark.loans
        set state = 'declined', reason = 'taken', closed_at = moment, updated_at = moment, updated_by = me
        where lender_id = me and book_id = loan.book_id and id <> loan.id and state = 'asked';
    elsif lender and p_action = 'decline' and loan.state = 'asked' then
        update shelfmark.loans set state = 'declined', reason = left(btrim(coalesce(p_reason, '')), 200), closed_at = moment where id = loan.id;
    elsif lender and p_action = 'cancel' and loan.state in ('agreed', 'handed') then
        update shelfmark.loans set state = 'cancelled', reason = left(btrim(coalesce(p_reason, '')), 200), closed_at = moment where id = loan.id;
    elsif lender and p_action = 'hand' and loan.state = 'agreed' then
        update shelfmark.loans set state = 'handed', handed_at = moment where id = loan.id;
    elsif lender and p_action = 'undo_hand' and loan.state = 'handed' then
        update shelfmark.loans set state = 'agreed', handed_at = null where id = loan.id;
    elsif lender and p_action = 'take_back' and loan.state = 'given_back' then
        update shelfmark.loans set state = 'returned', closed_at = moment where id = loan.id;
    elsif lender and p_action = 'not_returned' and loan.state = 'given_back' then
        -- Put away by the borrower in the meantime, it is in their list again.
        update shelfmark.loans set state = 'on_loan', given_back_at = null, hidden_by_borrower = false where id = loan.id;
    elsif lender and p_action = 'close' and loan.state = 'on_loan' then
        update shelfmark.loans set state = 'returned', closed_at = moment where id = loan.id;
    elsif lender and p_action = 'set_due' and loan.state in ('agreed', 'handed', 'on_loan', 'given_back') then
        update shelfmark.loans set due_on = p_due where id = loan.id;
    elsif not lender and p_action = 'withdraw' and loan.state in ('asked', 'agreed') then
        update shelfmark.loans set state = 'withdrawn', closed_at = moment where id = loan.id;
    elsif not lender and p_action = 'receive' and loan.state = 'handed' then
        update shelfmark.loans set state = 'on_loan', received_at = moment where id = loan.id;
    elsif not lender and p_action = 'not_received' and loan.state = 'handed' then
        update shelfmark.loans set state = 'agreed', handed_at = null where id = loan.id;
    elsif not lender and p_action = 'give_back' and loan.state = 'on_loan' then
        update shelfmark.loans set state = 'given_back', given_back_at = moment where id = loan.id;
    elsif not lender and p_action = 'undo_give_back' and loan.state = 'given_back' then
        update shelfmark.loans set state = 'on_loan', given_back_at = null where id = loan.id;
    else
        raise exception 'shelfmark:not_allowed';
    end if;

    update shelfmark.loans set updated_at = moment, updated_by = me where id = loan.id returning * into loan;
    return shelfmark.loan_json(loan, me);
end
$$;

-- Everything about friends in one call: who they are, their libraries that changed since
-- the versions the caller already has (p_known maps friend id to a timestamp), every
-- loan the caller is part of and has not put away, and whom the caller blocked. Whoever runs
-- the server also gets the number of reports that are waiting. p_ack and "messages" are
-- leftovers of the mailbox: the first is ignored, the second is always empty.
drop function if exists public.shelfmark_sync(jsonb, uuid[]);
drop function if exists public.shelfmark_sync(jsonb, uuid[], text);
create or replace function public.shelfmark_sync(p_known jsonb default '{}'::jsonb, p_ack uuid[] default '{}'::uuid[], p_tag text default '', p_parts boolean default false)
returns jsonb
language plpgsql
security definer
set search_path = ''
-- The planner takes every list for a hundred entries and lists in lists for a million, and would compile the query for half a second to run it for two milliseconds.
set jit = off
as $$
declare
    me uuid := shelfmark.me_looking();
    mine shelfmark.profiles%rowtype;
    known jsonb := coalesce(p_known, '{}'::jsonb);
    answer jsonb;
    tag text;
begin
    select * into mine from shelfmark.profiles where id = me;
    answer := jsonb_build_object(
        'id', me,
        'code', mine.code,
        'name', mine.name,
        'friends', coalesce((
            select jsonb_agg(jsonb_build_object('id', p.id, 'name', p.name, 'joined', f.joined, 'since', shelfmark.millis(f.created_at)) order by p.name, p.id)
            from shelfmark.friendships f
            join shelfmark.profiles p on p.id = f.friend_id
            where f.user_id = me
        ), '[]'::jsonb),
        -- Twenty at a time, the oldest first. Whoever gets twenty asks again for the rest.
        'libraries', coalesce((
            select jsonb_agg(
                case when parts.patches is null
                then jsonb_build_object('owner', x.owner_id, 'at', shelfmark.millis(x.updated_at), 'payload', x.payload)
                else jsonb_build_object('owner', x.owner_id, 'at', shelfmark.millis(x.updated_at), 'patches', jsonb_build_array(shelfmark.condensed(parts.patches)), 'holds', shelfmark.holds(x.payload -> 'library'))
                end order by x.owner_id
            )
            from (
                select l.owner_id, l.updated_at, l.payload, coalesce((known ->> l.owner_id::text)::bigint, 0) as known_at
                from shelfmark.friendships f
                join shelfmark.libraries l on l.owner_id = f.friend_id
                where f.user_id = me
                  and shelfmark.millis(l.updated_at) > coalesce((known ->> l.owner_id::text)::bigint, 0)
                order by l.updated_at, l.owner_id
                limit 20
            ) x
            -- Only what changed, for a caller who can take it (p_parts), has the shelf from before those changes, and when they weigh less than the shelf.
            left join lateral (
                select jsonb_agg(p.patch order by p.published_at) as patches
                from shelfmark.library_patches p
                where p_parts and p.owner_id = x.owner_id and shelfmark.millis(p.published_at) > x.known_at
                having bool_or(shelfmark.millis(p.before_at) = x.known_at) and sum(pg_column_size(p.patch)) < pg_column_size(x.payload)
            ) parts on true
        ), '[]'::jsonb),
        'loans', coalesce((
            select jsonb_agg(shelfmark.loan_json(l, me) order by l.asked_at desc, l.id)
            from shelfmark.loans l
            where (l.lender_id = me and not l.hidden_by_lender) or (l.borrower_id = me and not l.hidden_by_borrower)
        ), '[]'::jsonb),
        'blocked', coalesce((
            select jsonb_agg(jsonb_build_object('id', b.blocked_id, 'name', b.name, 'at', shelfmark.millis(b.created_at)) order by b.name, b.blocked_id)
            from shelfmark.blocks b
            where b.user_id = me
        ), '[]'::jsonb),
        'messages', '[]'::jsonb,
        -- The revision of the caller's own library, which spares asking shelfmark_vault_pull whether there is a new one.
        'vault', coalesce((select revision from shelfmark.vaults where owner_id = me), 0),
        -- When the part of it that friends see was published last. Another device of the account may have done that.
        'shared', coalesce((select shelfmark.millis(updated_at) from shelfmark.libraries where owner_id = me), 0),
        -- What this server can do, as shelfmark_ping says it: a client that reads 6 here may send p_tag, p_patches and patches.
        'schema', 7
    ) || case
        when exists (select 1 from shelfmark.operators where user_id = me)
        then jsonb_build_object('reports', (select count(*) from shelfmark.reports where closed_at is null))
        else '{}'::jsonb
    end;
    -- p_tag is the tag of the answer the caller got last. As long as nothing changed, that is all there is to say.
    tag := md5(answer::text);
    if tag = p_tag then
        return jsonb_build_object('same', true, 'tag', tag, 'time', shelfmark.millis(now()));
    end if;
    return answer || jsonb_build_object('tag', tag, 'time', shelfmark.millis(now()));
end
$$;

-- A document with some of its entries changed. p_set holds, list by list, the entries that are new
-- or different, p_gone the ids of those that are gone, and p_rest what is no list of entries with
-- an id: it takes the place of what was there under that name. An entry stays where it was, new
-- ones come at the end. The same three come back out of shelfmark_vault_pull as one patch.
create or replace function shelfmark.patched(p_document jsonb, p_set jsonb, p_gone jsonb, p_rest jsonb)
returns jsonb
language plpgsql
immutable
set search_path = ''
as $$
declare
    document jsonb := coalesce(p_document, '{}'::jsonb);
    name text;
    entries jsonb;
begin
    for name in select jsonb_object_keys(p_set) union select jsonb_object_keys(p_gone) loop
        with old as materialized (
            select value as entry, value -> 'id' as id, ordinality as place
            from jsonb_array_elements(case when jsonb_typeof(document -> name) = 'array' then document -> name else '[]'::jsonb end) with ordinality
        ), fresh as materialized (
            -- Named twice, the last one counts.
            select distinct on (value -> 'id') value as entry, value -> 'id' as id, ordinality as place
            from jsonb_array_elements(coalesce(p_set -> name, '[]'::jsonb)) with ordinality
            order by value -> 'id', ordinality desc
        ), gone as materialized (
            select value as id from jsonb_array_elements(coalesce(p_gone -> name, '[]'::jsonb))
        )
        select jsonb_agg(e.entry order by e.part, e.place) into entries
        from (
            select 1 as part, old.place, coalesce(fresh.entry, old.entry) as entry
            from old
            left join fresh on fresh.id = old.id
            left join gone on gone.id = old.id
            where gone.id is null
            union all
            select 2, fresh.place, fresh.entry
            from fresh
            left join old on old.id = fresh.id
            left join gone on gone.id = fresh.id
            where old.id is null or gone.id is not null
        ) e;
        document := jsonb_set(document, array[name], coalesce(entries, '[]'::jsonb), true);
    end loop;
    return document || p_rest;
end
$$;

-- Whether these three are what shelfmark.patched takes: lists by their names, not more than a
-- library could have, and every entry of them with an id.
create or replace function shelfmark.is_patch(p_set jsonb, p_gone jsonb, p_rest jsonb)
returns boolean
language plpgsql
immutable
set search_path = ''
as $$
begin
    if jsonb_typeof(p_set) is distinct from 'object' or jsonb_typeof(p_gone) is distinct from 'object' or jsonb_typeof(p_rest) is distinct from 'object' then
        return false;
    end if;
    if exists (select 1 from jsonb_each(p_set || p_gone) where jsonb_typeof(value) <> 'array')
        or exists (select 1 from jsonb_each(p_set) where jsonb_typeof(value) <> 'array')
    then
        return false;
    end if;
    if (select count(*) from jsonb_object_keys(p_set)) > 20 or (select count(*) from jsonb_object_keys(p_gone)) > 20 then
        return false;
    end if;
    if not (shelfmark.plain(p_set) and shelfmark.plain(p_gone) and shelfmark.plain(p_rest)) then
        return false;
    end if;
    return not exists (select 1 from jsonb_each(p_set) l, jsonb_array_elements(l.value) e where jsonb_typeof(e.value -> 'id') is distinct from 'number');
end
$$;

-- One patch for many: the last word on everything they touched. So nobody is sent what was written and taken back
-- in between, a review for instance, and a book that was changed ten times goes over the line once.
drop function if exists shelfmark.condensed(jsonb, jsonb);
create or replace function shelfmark.condensed(p_patches jsonb)
returns jsonb
language sql
immutable
set search_path = ''
set jit = off
as $$
    with words as materialized (
        -- What each patch says of an entry: what it is from there on, or that it is gone. In one patch the first counts more, as in shelfmark.patched.
        select l.key as name, e.value -> 'id' as id, e.value as entry, p.ordinality * 2 + 1 as turn, e.ordinality as place
        from jsonb_array_elements(p_patches) with ordinality p, jsonb_each(p.value -> 'set') l, jsonb_array_elements(l.value) with ordinality e
        union all
        select l.key, e.value, null::jsonb, p.ordinality * 2, e.ordinality
        from jsonb_array_elements(p_patches) with ordinality p, jsonb_each(p.value -> 'gone') l, jsonb_array_elements(l.value) with ordinality e
    ), last as materialized (
        -- The last word, in the order in which they were first spoken of: new entries come to stand where they stand in the document.
        select distinct on (name, id) name, id, entry, min(turn * 1000000 + place) over (partition by name, id) as came
        from words
        order by name, id, turn desc, place desc
    )
    select jsonb_build_object(
        'set', coalesce((select jsonb_object_agg(x.name, x.list) from (
            select name, jsonb_agg(entry order by came) as list from last where entry is not null group by name
        ) x), '{}'::jsonb),
        'gone', coalesce((select jsonb_object_agg(x.name, x.list) from (
            select name, jsonb_agg(id order by came) as list from last where entry is null group by name
        ) x), '{}'::jsonb),
        'rest', coalesce((select jsonb_object_agg(x.key, x.value) from (
            select distinct on (f.key) f.key, f.value
            from jsonb_array_elements(p_patches) with ordinality p, jsonb_each(p.value -> 'rest') f
            order by f.key, p.ordinality desc
        ) x), '{}'::jsonb)
    )
$$;

-- How many entries each list of a document has. Whoever put a document together from patches sees by it that nothing is missing.
create or replace function shelfmark.holds(p_document jsonb)
returns jsonb
language sql
immutable
set search_path = ''
as $$
    select coalesce(jsonb_object_agg(key, jsonb_array_length(value)), '{}'::jsonb)
    from jsonb_each(case when jsonb_typeof(p_document) = 'object' then p_document else '{}'::jsonb end)
    where jsonb_typeof(value) = 'array'
$$;

-- Puts the library as it is now among the earlier versions, before something replaces it.
-- Not more often than once an hour unless p_always, and then tidies up: the five newest
-- stay, and of the older ones the last of each of the five most recent days.
create or replace function shelfmark.keep_version(p_owner uuid, p_always boolean)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
    if not p_always and exists (
        select 1 from shelfmark.vault_history
        where owner_id = p_owner and saved_at > now() - interval '1 hour'
    ) then
        return;
    end if;
    insert into shelfmark.vault_history (owner_id, revision, payload, saved_at, books)
    select owner_id, revision, payload, updated_at, coalesce((shelfmark.holds(payload) ->> 'books')::int, 0) from shelfmark.vaults where owner_id = p_owner
    on conflict (owner_id, revision) do nothing;
    delete from shelfmark.vault_history h
    where h.owner_id = p_owner
      and h.revision not in (
          select revision from shelfmark.vault_history
          where owner_id = p_owner order by saved_at desc, revision desc limit 5
      )
      and h.revision not in (
          select distinct on ((saved_at at time zone 'UTC')::date) revision
          from shelfmark.vault_history
          where owner_id = p_owner
            and (saved_at at time zone 'UTC')::date in (
                select distinct (saved_at at time zone 'UTC')::date from shelfmark.vault_history
                where owner_id = p_owner order by 1 desc limit 5
            )
          order by (saved_at at time zone 'UTC')::date, saved_at desc, revision desc
      );
    -- And no more than 20 MB together, as they lie in the table (a library of 2,000 books takes 1.1 MB).
    -- The newest one always stays.
    delete from shelfmark.vault_history h
    using (
        select revision, row_number() over newest as place, sum(pg_column_size(payload)) over newest as weight
        from shelfmark.vault_history where owner_id = p_owner
        window newest as (order by saved_at desc, revision desc)
    ) w
    where h.owner_id = p_owner and h.revision = w.revision and w.place > 1 and w.weight > 20000000;
end
$$;

-- Fetches the caller's library. The payload is left out when the caller already has this
-- revision (p_known), which makes "anything new?" a cheap question. With p_patches a caller who
-- has an earlier one gets only what changed since, as long as that is known for every save in
-- between and lighter than the library itself: "patches", the oldest first, each {set, gone,
-- rest} as shelfmark_vault_patch took it, and "holds", how many entries each list has then.
-- An account that never saved anything has revision 0 and no payload.
drop function if exists public.shelfmark_vault_pull(bigint);
create or replace function public.shelfmark_vault_pull(p_known bigint default 0, p_patches boolean default false)
returns jsonb
language plpgsql
security definer
set search_path = ''
-- The planner takes every list for a hundred entries and lists in lists for a million, and would compile the query for half a second to run it for two milliseconds.
set jit = off
as $$
declare
    me uuid := shelfmark.me_looking();
    vault shelfmark.vaults%rowtype;
    changes jsonb;
    saves bigint;
    weight bigint;
begin
    select * into vault from shelfmark.vaults where owner_id = me;
    if not found then
        return jsonb_build_object('revision', 0, 'at', 0, 'payload', null);
    end if;
    if p_patches and p_known > 0 and p_known < vault.revision then
        select jsonb_agg(patch order by revision), count(*), sum(pg_column_size(patch)) into changes, saves, weight
        from shelfmark.vault_patches where owner_id = me and revision > p_known and revision <= vault.revision;
        if saves = vault.revision - p_known and weight < pg_column_size(vault.payload) then
            return jsonb_build_object(
                'revision', vault.revision, 'at', shelfmark.millis(vault.updated_at), 'payload', null, 'patches', jsonb_build_array(shelfmark.condensed(changes)), 'holds', shelfmark.holds(vault.payload)
            );
        end if;
    end if;
    return jsonb_build_object(
        'revision', vault.revision,
        'at', shelfmark.millis(vault.updated_at),
        'payload', case when vault.revision = coalesce(p_known, 0) then null else vault.payload end
    );
end
$$;

-- Saves the caller's whole library. p_expected is the revision the caller started from:
-- if somebody else (the website, another phone) saved in the meantime, nothing is
-- written and the caller is told so with 'shelfmark:conflict', to fetch, merge and try
-- again. Passing null saves no matter what.
create or replace function public.shelfmark_vault_push(p_payload jsonb, p_expected bigint default null)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
    current_revision bigint;
    stamp timestamptz := now();
begin
    if p_payload is null or jsonb_typeof(p_payload) <> 'object' or not shelfmark.plain(p_payload) then
        raise exception 'shelfmark:bad_request';
    end if;
    if octet_length(p_payload::text) > 12000000 then
        raise exception 'shelfmark:too_large';
    end if;
    -- The row is locked until this save is done, so two saves cannot both think they were first.
    select revision into current_revision from shelfmark.vaults where owner_id = me for update;
    if not found then
        if p_expected is not null and p_expected <> 0 then
            raise exception 'shelfmark:conflict';
        end if;
        insert into shelfmark.vaults (owner_id, payload, revision, updated_at) values (me, p_payload, 1, stamp)
        on conflict (owner_id) do nothing;
        if not found then
            raise exception 'shelfmark:conflict';
        end if;
        return jsonb_build_object('revision', 1, 'at', shelfmark.millis(stamp));
    end if;
    if p_expected is not null and p_expected <> current_revision then
        raise exception 'shelfmark:conflict';
    end if;
    perform shelfmark.keep_version(me, false);
    delete from shelfmark.vault_patches where owner_id = me;
    update shelfmark.vaults set payload = p_payload, revision = current_revision + 1, updated_at = stamp where owner_id = me;
    return jsonb_build_object('revision', current_revision + 1, 'at', shelfmark.millis(stamp));
end
$$;

-- Saves what changed in the caller's library and nothing else: a star is a kilobyte this way, and
-- not the whole library. p_expected is the revision the caller started from, here it has to be
-- named. Refused with 'shelfmark:conflict' when that is not the newest one any more. Answers with
-- the new revision and with "holds", how many entries each list has now: a caller whose own
-- library has another number saves the whole of it with shelfmark_vault_push.
create or replace function public.shelfmark_vault_patch(
    p_expected bigint, p_set jsonb default '{}'::jsonb, p_gone jsonb default '{}'::jsonb, p_rest jsonb default '{}'::jsonb
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
    vault shelfmark.vaults%rowtype;
    document jsonb;
    fresh bigint;
    stamp timestamptz := now();
begin
    if not shelfmark.is_patch(p_set, p_gone, p_rest) then
        raise exception 'shelfmark:bad_request';
    end if;
    select * into vault from shelfmark.vaults where owner_id = me for update;
    if not found or vault.revision is distinct from p_expected then
        raise exception 'shelfmark:conflict';
    end if;
    document := shelfmark.patched(vault.payload, p_set, p_gone, p_rest);
    if octet_length(document::text) > 12000000 then
        raise exception 'shelfmark:too_large';
    end if;
    perform shelfmark.keep_version(me, false);
    fresh := vault.revision + 1;
    update shelfmark.vaults set payload = document, revision = fresh, updated_at = stamp where owner_id = me;
    insert into shelfmark.vault_patches (owner_id, revision, patch) values (me, fresh, jsonb_build_object('set', p_set, 'gone', p_gone, 'rest', p_rest));
    -- The last fifty, and no more than a megabyte of them. Whoever is further behind fetches the whole library.
    delete from shelfmark.vault_patches p
    using (
        select revision, row_number() over newest as place, sum(pg_column_size(patch)) over newest as weight
        from shelfmark.vault_patches where owner_id = me
        window newest as (order by revision desc)
    ) w
    where p.owner_id = me and p.revision = w.revision and (w.place > 50 or w.weight > 1000000);
    return jsonb_build_object('revision', fresh, 'at', shelfmark.millis(stamp), 'holds', shelfmark.holds(document));
end
$$;

-- The pictures in the caller's own folder that the library shows or one of its earlier versions, by
-- the names of their files. What is not among them nobody will ever see again and may be removed.
create or replace function public.shelfmark_covers_shown()
returns jsonb
language plpgsql
security definer
set search_path = ''
-- The planner takes every list for a hundred entries and lists in lists for a million, and would compile the query for half a second to run it for two milliseconds.
set jit = off
as $$
declare
    me uuid := shelfmark.me_looking();
    folder text := '/shelfmark-covers/' || me::text || '/';
begin
    return jsonb_build_object('names', coalesce((
        select jsonb_agg(distinct split_part(b.value ->> 'coverUrl', folder, 2))
        from (
            select payload from shelfmark.vaults where owner_id = me
            union all
            select payload from shelfmark.vault_history where owner_id = me
        ) kept,
        jsonb_array_elements(case when jsonb_typeof(kept.payload -> 'books') = 'array' then kept.payload -> 'books' else '[]'::jsonb end) b
        where position(folder in b.value ->> 'coverUrl') > 0
    ), '[]'::jsonb));
end
$$;

-- The earlier versions of the caller's library, the newest first: which revision, when it
-- was saved and how many books it holds. The documents themselves are not handed out here.
create or replace function public.shelfmark_vault_history()
returns jsonb
language plpgsql
security definer
set search_path = ''
-- The planner takes every list for a hundred entries and lists in lists for a million, and would compile the query for half a second to run it for two milliseconds.
set jit = off
as $$
declare
    me uuid := shelfmark.me_looking();
begin
    return jsonb_build_object('versions', coalesce((
        select jsonb_agg(jsonb_build_object(
            'revision', h.revision,
            'at', shelfmark.millis(h.saved_at),
            'books', coalesce(h.books, (shelfmark.holds(h.payload) ->> 'books')::int, 0)
        ) order by h.revision desc)
        from shelfmark.vault_history h
        where h.owner_id = me
    ), '[]'::jsonb));
end
$$;

-- Makes an earlier version the library again. It becomes a new revision, so every device
-- takes it over like any other change, and the version it replaces is kept in turn:
-- bringing something back can itself be taken back.
create or replace function public.shelfmark_vault_restore(p_revision bigint)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    me uuid := shelfmark.me();
    earlier jsonb;
    current_revision bigint;
    stamp timestamptz := now();
begin
    select revision into current_revision from shelfmark.vaults where owner_id = me for update;
    if not found then
        raise exception 'shelfmark:unknown_version';
    end if;
    select payload into earlier from shelfmark.vault_history where owner_id = me and revision = p_revision;
    if not found then
        raise exception 'shelfmark:unknown_version';
    end if;
    perform shelfmark.keep_version(me, true);
    delete from shelfmark.vault_patches where owner_id = me;
    update shelfmark.vaults set payload = earlier, revision = current_revision + 1, updated_at = stamp where owner_id = me;
    return jsonb_build_object('revision', current_revision + 1, 'at', shelfmark.millis(stamp));
end
$$;

-- Deletes the caller's account and everything that belongs to it: library, shared
-- snapshot, friendships, loans, blocks, reports, and the sign-in itself.
create or replace function public.shelfmark_delete_account()
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    caller uuid := auth.uid();
begin
    if caller is null then
        raise exception 'shelfmark:signed_out';
    end if;
    -- Another device may be saving at this moment. Every save holds the profile first, and so does this.
    perform 1 from shelfmark.profiles where id = caller for update;
    delete from shelfmark.vaults where owner_id = caller;
    delete from shelfmark.vault_history where owner_id = caller;
    delete from shelfmark.vault_patches where owner_id = caller;
    delete from shelfmark.profiles where id = caller;
    -- The sign-in itself. Should the project not allow this function to touch it, the
    -- data is gone all the same, and the empty sign-in can be removed in the dashboard.
    begin
        delete from auth.users where id = caller;
    exception
        when insufficient_privilege then
            return jsonb_build_object('ok', true, 'login_kept', true);
    end;
    return jsonb_build_object('ok', true, 'login_kept', false);
end
$$;

-- ---------------------------------------------------------------------------------
-- Cover photos
-- ---------------------------------------------------------------------------------

-- A cover somebody photographed has to be a picture with an address, so that the website,
-- another phone and friends can show it. The pictures go into a bucket of Supabase
-- Storage. Everybody may write below a folder named after their own user id and nowhere
-- else. Reading needs no sign-in, but it needs the full address, which nobody can guess.
do $$
begin
    -- A plain PostgreSQL used for development has no storage, and nothing to set up.
    if exists (select 1 from pg_namespace where nspname = 'storage') then
        insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
        values ('shelfmark-covers', 'shelfmark-covers', true, 2097152, array['image/jpeg', 'image/png', 'image/webp'])
        on conflict (id) do update
            set public = true, file_size_limit = excluded.file_size_limit, allowed_mime_types = excluded.allowed_mime_types;

        drop policy if exists "Shelfmark covers: see my own" on storage.objects;
        create policy "Shelfmark covers: see my own" on storage.objects for select to authenticated
            using (bucket_id = 'shelfmark-covers' and (storage.foldername(name))[1] = auth.uid()::text);

        -- How many pictures one account may keep, and how much they may weigh together.
        create or replace function public.shelfmark_covers_fit()
        returns boolean
        language sql
        stable
        security definer
        set search_path = ''
        as $fit$
            -- The sign-in of an account that was deleted lives on for up to an hour on its other devices.
            select count(*) < 3000 and coalesce(sum((metadata ->> 'size')::bigint), 0) < 200000000 and exists (select 1 from auth.users where id = auth.uid())
            from storage.objects
            where bucket_id = 'shelfmark-covers' and name collate "C" >= auth.uid()::text || '/' and name collate "C" < auth.uid()::text || '0'
        $fit$;

        drop policy if exists "Shelfmark covers: add my own" on storage.objects;
        create policy "Shelfmark covers: add my own" on storage.objects for insert to authenticated
            with check (bucket_id = 'shelfmark-covers' and (storage.foldername(name))[1] = auth.uid()::text and (select public.shelfmark_covers_fit()));

        drop policy if exists "Shelfmark covers: replace my own" on storage.objects;
        create policy "Shelfmark covers: replace my own" on storage.objects for update to authenticated
            using (bucket_id = 'shelfmark-covers' and (storage.foldername(name))[1] = auth.uid()::text)
            with check (bucket_id = 'shelfmark-covers' and (storage.foldername(name))[1] = auth.uid()::text);

        drop policy if exists "Shelfmark covers: remove my own" on storage.objects;
        create policy "Shelfmark covers: remove my own" on storage.objects for delete to authenticated
            using (bucket_id = 'shelfmark-covers' and (storage.foldername(name))[1] = auth.uid()::text);
    end if;
end
$$;

-- ---------------------------------------------------------------------------------
-- Who may call what
-- ---------------------------------------------------------------------------------

do $$
declare
    fn record;
begin
    for fn in
        select p.oid::regprocedure::text as signature, p.proname as name
        from pg_proc p
        join pg_namespace n on n.oid = p.pronamespace
        where n.nspname = 'public' and p.proname like 'shelfmark\_%'
    loop
        execute format('revoke all on function %s from public', fn.signature);
        if exists (select 1 from pg_roles where rolname = 'anon') then
            execute format('revoke all on function %s from anon', fn.signature);
        end if;
        if exists (select 1 from pg_roles where rolname = 'authenticated') then
            execute format('grant execute on function %s to authenticated', fn.signature);
        end if;
        -- The daily check is the one thing that works without signing in.
        if fn.name = 'shelfmark_ping' and exists (select 1 from pg_roles where rolname = 'anon') then
            execute format('grant execute on function %s to anon', fn.signature);
        end if;
    end loop;
    for fn in
        select p.oid::regprocedure::text as signature, p.proname as name
        from pg_proc p
        join pg_namespace n on n.oid = p.pronamespace
        where n.nspname = 'shelfmark'
    loop
        execute format('revoke all on function %s from public', fn.signature);
    end loop;
end
$$;

-- An extra heartbeat from inside the database, where the cron extension is available.
-- The apps check in daily on their own, so this is a second line of defence only.
do $$
begin
    create extension if not exists pg_cron;
    perform cron.schedule('shelfmark-heartbeat', '17 3 * * *', 'select public.shelfmark_ping()');
exception
    when others then
        raise notice 'pg_cron is not available here (%). The apps keep the project awake on their own.', sqlerrm;
end
$$;

-- Tells the Data API that the functions changed.
notify pgrst, 'reload schema';
