-- Plays the whole story against the functions of schema.sql, as the roles the apps use.
-- Run it against a scratch database, never against the real project:
--   psql -v ON_ERROR_STOP=1 -f supabase/local.sql -f supabase/schema.sql -f supabase/test.sql
-- It ends with "all server checks passed" or stops at the first failed check.

-- Four accounts, as signing up would create them. Emil has nothing to do with the others.
insert into auth.users (id, email) values
    ('11111111-1111-4111-8111-111111111111', 'anna@example.org'),
    ('22222222-2222-4222-8222-222222222222', 'ben@example.org'),
    ('33333333-3333-4333-8333-333333333333', 'cleo@example.org'),
    ('55555555-5555-4555-8555-555555555555', 'emil@example.org')
on conflict (id) do nothing;

-- Signs in as somebody for the rest of the transaction, or as nobody with null.
create or replace function pg_temp.sign_in(p_user uuid) returns void language plpgsql as $$
begin
    perform set_config('request.jwt.claim.sub', coalesce(p_user::text, ''), false);
end
$$;

set role authenticated;

do $$
declare
    anna constant uuid := '11111111-1111-4111-8111-111111111111';
    ben constant uuid := '22222222-2222-4222-8222-222222222222';
    cleo constant uuid := '33333333-3333-4333-8333-333333333333';
    emil constant uuid := '55555555-5555-4555-8555-555555555555';
    r jsonb;
    anna_code text;
    old_code text;
    cleo_code text;
    loan uuid;
    other uuid;
    failed boolean;
begin
    -- The tables themselves are out of reach.
    failed := false;
    begin
        perform count(*) from shelfmark.profiles;
    exception when insufficient_privilege then
        failed := true;
    end;
    assert failed, 'the tables must not be readable';

    -- Without signing in there is the daily check and nothing else.
    perform pg_temp.sign_in(null);
    r := public.shelfmark_ping();
    assert (r ->> 'ok')::boolean and (r ->> 'schema')::int = 7, 'ping';
    failed := false;
    begin
        perform public.shelfmark_hello('Nobody');
    exception when others then
        failed := sqlerrm = 'shelfmark:signed_out';
    end;
    assert failed, 'hello without signing in';
    failed := false;
    begin
        perform public.shelfmark_vault_pull();
    exception when others then
        failed := sqlerrm = 'shelfmark:signed_out';
    end;
    assert failed, 'vault without signing in';

    -- Saying hello creates the profile with a code, and sets the name.
    perform pg_temp.sign_in(anna);
    r := public.shelfmark_hello('Anna');
    anna_code := r ->> 'code';
    assert anna_code ~ '^[A-HJ-NP-Z2-9]{10}$', 'code format: ' || anna_code;
    assert r ->> 'id' = anna::text and r ->> 'name' = 'Anna', 'hello';
    r := public.shelfmark_hello();
    assert r ->> 'code' = anna_code and r ->> 'name' = 'Anna', 'hello again keeps code and name';
    r := public.shelfmark_hello('Anna B.');
    assert r ->> 'name' = 'Anna B.', 'rename';

    -- The vault: empty at first, then saved and fetched, with a revision that counts up.
    r := public.shelfmark_vault_pull();
    assert (r ->> 'revision')::bigint = 0 and r -> 'payload' = 'null'::jsonb, 'empty vault';
    r := public.shelfmark_vault_push('{"books":[{"id":1,"title":"Emma"}]}', 0);
    assert (r ->> 'revision')::bigint = 1, 'first save';
    r := public.shelfmark_vault_pull(0);
    assert (r ->> 'revision')::bigint = 1 and r -> 'payload' -> 'books' -> 0 ->> 'title' = 'Emma', 'fetch';
    r := public.shelfmark_vault_pull(1);
    assert r -> 'payload' = 'null'::jsonb, 'nothing new is cheap';
    r := public.shelfmark_vault_push('{"books":[{"id":1,"title":"Emma"},{"id":2,"title":"Persuasion"}]}', 1);
    assert (r ->> 'revision')::bigint = 2, 'second save';
    -- Somebody who still thinks it is revision 1 is told that it is not.
    failed := false;
    begin
        perform public.shelfmark_vault_push('{"books":[]}', 1);
    exception when others then
        failed := sqlerrm = 'shelfmark:conflict';
    end;
    assert failed, 'stale save is refused';
    r := public.shelfmark_vault_pull();
    assert jsonb_array_length(r -> 'payload' -> 'books') = 2, 'refused save changed nothing';
    r := public.shelfmark_vault_push('{"books":[{"id":2,"title":"Persuasion"}]}');
    assert (r ->> 'revision')::bigint = 3, 'save without a revision always goes through';
    failed := false;
    begin
        perform public.shelfmark_vault_push('[1,2,3]', 3);
    exception when others then
        failed := sqlerrm = 'shelfmark:bad_request';
    end;
    assert failed, 'a vault is an object';

    -- Ben cannot see Anna's vault. He has his own, and it is empty.
    perform pg_temp.sign_in(ben);
    perform public.shelfmark_hello('Ben');
    r := public.shelfmark_vault_pull();
    assert (r ->> 'revision')::bigint = 0, 'vaults are private';
    failed := false;
    begin
        perform public.shelfmark_vault_push('{"books":[]}', 3);
    exception when others then
        failed := sqlerrm = 'shelfmark:conflict';
    end;
    assert failed, 'expecting a revision that is not there';

    perform pg_temp.sign_in(anna);
    perform public.shelfmark_publish('{"type":"library","library":{"ownerName":"Anna","books":[{"id":1,"title":"Emma"}]}}');
    perform pg_temp.sign_in(ben);
    perform public.shelfmark_publish('{"type":"library","library":{"ownerName":"Ben","books":[]}}');

    -- Nobody sees anything before a code is redeemed.
    r := public.shelfmark_sync();
    assert jsonb_array_length(r -> 'friends') = 0 and jsonb_array_length(r -> 'libraries') = 0, 'no friends yet';
    assert r ->> 'id' = ben::text, 'sync says who I am';

    failed := false;
    begin
        perform public.shelfmark_add_friend('ZZZZZ-ZZZZZ');
    exception when others then
        failed := sqlerrm = 'shelfmark:unknown_code';
    end;
    assert failed, 'unknown code';
    perform pg_temp.sign_in(anna);
    failed := false;
    begin
        perform public.shelfmark_add_friend(anna_code);
    exception when others then
        failed := sqlerrm = 'shelfmark:own_code';
    end;
    assert failed, 'own code';

    -- Ben types Anna's code the way people do: lower case, with a dash and a space.
    perform pg_temp.sign_in(ben);
    r := public.shelfmark_add_friend(lower(substr(anna_code, 1, 5)) || '- ' || substr(anna_code, 6));
    assert r ->> 'id' = anna::text and r ->> 'name' = 'Anna B.', 'add friend';
    perform public.shelfmark_add_friend(anna_code);

    -- Both sides are friends now and see each other's library.
    r := public.shelfmark_sync();
    assert jsonb_array_length(r -> 'friends') = 1 and r -> 'friends' -> 0 ->> 'name' = 'Anna B.', 'ben sees anna';
    assert r -> 'libraries' -> 0 -> 'payload' -> 'library' -> 'books' -> 0 ->> 'title' = 'Emma', 'ben gets the library';
    -- A library the phone already has is not sent again, a newer one is.
    r := public.shelfmark_sync(jsonb_build_object(anna::text, r -> 'libraries' -> 0 -> 'at'));
    assert jsonb_array_length(r -> 'libraries') = 0 and jsonb_array_length(r -> 'friends') = 1, 'known library is skipped';
    perform pg_temp.sign_in(anna);
    r := public.shelfmark_sync();
    assert r -> 'friends' -> 0 ->> 'id' = ben::text and jsonb_array_length(r -> 'libraries') = 1, 'anna sees ben';
    -- Ben typed Anna's code: on her side he is somebody who joined, on his she is not.
    assert (r -> 'friends' -> 0 ->> 'joined')::boolean and (r -> 'friends' -> 0 ->> 'since')::bigint > 0, 'anna is told that ben came by her code';
    perform pg_sleep(0.01);
    perform public.shelfmark_publish('{"type":"library","library":{"ownerName":"Anna","books":[]}}');
    perform pg_temp.sign_in(ben);
    r := public.shelfmark_sync(jsonb_build_object(anna::text, (r ->> 'time')::bigint - 60000));
    assert jsonb_array_length(r -> 'libraries') = 1, 'changed library is sent';

    -- Cleo is nobody's friend: she sees nothing and cannot ask anyone for a book.
    perform pg_temp.sign_in(cleo);
    r := public.shelfmark_sync();
    assert jsonb_array_length(r -> 'friends') = 0 and jsonb_array_length(r -> 'libraries') = 0 and jsonb_array_length(r -> 'loans') = 0, 'stranger sees nothing';
    failed := false;
    begin
        perform public.shelfmark_loan_ask(anna, 7, '{"title":"Emma"}');
    exception when others then
        failed := sqlerrm = 'shelfmark:not_friends';
    end;
    assert failed, 'a stranger cannot ask';
    -- A version of the app from before the loans is told that it is too old.
    perform pg_temp.sign_in(ben);
    failed := false;
    begin
        perform public.shelfmark_send(anna, '{"type":"lend_request"}');
    exception when others then
        failed := sqlerrm = 'shelfmark:outdated';
    end;
    assert failed, 'the mailbox is closed';

    -- A loan, from the question to the day the book is back. Ben asks Anna for book 7.
    r := public.shelfmark_loan_ask(anna, 7, '{"title":"  Emma ","authors":"Jane Austen","isbn":"9780141439587","coverUrl":"https://example.org/emma.jpg","pageCount":"474","format":"PAPERBACK","rating":5}', ' Over the holidays? ');
    loan := (r ->> 'id')::uuid;
    assert r ->> 'state' = 'asked' and r ->> 'role' = 'borrower' and r ->> 'peer' = anna::text and r ->> 'peerName' = 'Anna B.', 'the asker sees the question';
    assert r -> 'book' ->> 'title' = 'Emma' and (r -> 'book' ->> 'pageCount')::int = 474 and not (r -> 'book' ? 'rating'), 'only what a book needs is kept';
    assert r ->> 'note' = 'Over the holidays?' and (r ->> 'byMe')::boolean and r ->> 'dueOn' is null, 'note and who did it';
    -- Asking again gives the same question back, not a second one.
    assert (public.shelfmark_loan_ask(anna, 7, '{"title":"Emma"}') ->> 'id')::uuid = loan, 'asking twice';
    -- A question needs a book with a title, and nobody asks themselves.
    failed := false;
    begin
        perform public.shelfmark_loan_ask(anna, 8, '{"title":" "}');
    exception when others then
        failed := sqlerrm = 'shelfmark:invalid';
    end;
    assert failed, 'a book without a title';
    -- The asker cannot answer for the lender, and nothing can be handed over before the yes.
    failed := false;
    begin
        perform public.shelfmark_loan_act(loan, 'agree');
    exception when others then
        failed := sqlerrm = 'shelfmark:not_allowed';
    end;
    assert failed, 'the borrower cannot say yes';
    -- Cleo has nothing to do with this loan: for her it does not exist.
    perform pg_temp.sign_in(cleo);
    failed := false;
    begin
        perform public.shelfmark_loan_act(loan, 'withdraw');
    exception when others then
        failed := sqlerrm = 'shelfmark:unknown_loan';
    end;
    assert failed, 'a third person cannot touch a loan';

    -- Cleo becomes Anna's friend and asks for the same book.
    perform public.shelfmark_add_friend(anna_code);
    other := (public.shelfmark_loan_ask(anna, 7, '{"title":"Emma"}') ->> 'id')::uuid;
    assert other <> loan, 'two people can ask for one book';

    -- Anna sees both questions and says yes to Ben, back by day 20800.
    perform pg_temp.sign_in(anna);
    r := public.shelfmark_sync();
    assert jsonb_array_length(r -> 'loans') = 2 and r -> 'loans' -> 0 ->> 'role' = 'lender', 'the lender sees who asked';
    failed := false;
    begin
        perform public.shelfmark_loan_act(loan, 'hand');
    exception when others then
        failed := sqlerrm = 'shelfmark:not_allowed';
    end;
    assert failed, 'nothing is handed over before the yes';
    r := public.shelfmark_loan_act(loan, 'agree', 20800);
    assert r ->> 'state' = 'agreed' and (r ->> 'dueOn')::bigint = 20800 and (r ->> 'agreedAt') is not null, 'yes, with a day';
    -- Cleo is told that the book went to somebody else, and asking again says the same.
    perform pg_temp.sign_in(cleo);
    r := public.shelfmark_sync();
    assert r -> 'loans' -> 0 ->> 'state' = 'declined' and r -> 'loans' -> 0 ->> 'reason' = 'taken' and not (r -> 'loans' -> 0 ->> 'byMe')::boolean, 'the other asker is told';
    failed := false;
    begin
        perform public.shelfmark_loan_ask(anna, 7, '{"title":"Emma"}');
    exception when others then
        failed := sqlerrm = 'shelfmark:taken';
    end;
    assert failed, 'a reserved book cannot be asked for';
    -- She puts the answer away. It is gone for her and still there for Anna.
    perform public.shelfmark_loan_act(other, 'hide');
    assert jsonb_array_length(public.shelfmark_sync() -> 'loans') = 0, 'put away';
    perform public.shelfmark_remove_friend(anna);

    -- Handing over: the lender first, then the borrower.
    perform pg_temp.sign_in(ben);
    failed := false;
    begin
        perform public.shelfmark_loan_act(loan, 'receive');
    exception when others then
        failed := sqlerrm = 'shelfmark:not_allowed';
    end;
    assert failed, 'the borrower cannot have it before the lender gave it';
    perform pg_temp.sign_in(anna);
    r := public.shelfmark_loan_act(loan, 'hand');
    assert r ->> 'state' = 'handed' and (r ->> 'handedAt') is not null, 'handed over, says the lender';
    -- Ben did not get it: back to reserved. Then for real.
    perform pg_temp.sign_in(ben);
    r := public.shelfmark_loan_act(loan, 'not_received');
    assert r ->> 'state' = 'agreed' and (r ->> 'handedAt') is null, 'not received';
    perform pg_temp.sign_in(anna);
    perform public.shelfmark_loan_act(loan, 'hand');
    -- The lender cannot confirm for the borrower.
    failed := false;
    begin
        perform public.shelfmark_loan_act(loan, 'receive');
    exception when others then
        failed := sqlerrm = 'shelfmark:not_allowed';
    end;
    assert failed, 'the lender cannot receive';
    perform pg_temp.sign_in(ben);
    r := public.shelfmark_loan_act(loan, 'receive');
    assert r ->> 'state' = 'on_loan' and (r ->> 'receivedAt') is not null, 'on loan once both said so';
    -- No way out of a loan except giving the book back.
    failed := false;
    begin
        perform public.shelfmark_loan_act(loan, 'withdraw');
    exception when others then
        failed := sqlerrm = 'shelfmark:not_allowed';
    end;
    assert failed, 'a book in hand cannot be withdrawn';

    -- Anna gives him more time, and then no fixed day at all.
    perform pg_temp.sign_in(anna);
    assert (public.shelfmark_loan_act(loan, 'set_due', 20830) ->> 'dueOn')::bigint = 20830, 'another day';
    assert public.shelfmark_loan_act(loan, 'set_due') ->> 'dueOn' is null, 'no fixed day';
    failed := false;
    begin
        perform public.shelfmark_loan_act(loan, 'set_due', -5);
    exception when others then
        failed := sqlerrm = 'shelfmark:invalid';
    end;
    assert failed, 'a day that is none';
    -- She cannot take it back before he says he gave it back.
    failed := false;
    begin
        perform public.shelfmark_loan_act(loan, 'take_back');
    exception when others then
        failed := sqlerrm = 'shelfmark:not_allowed';
    end;
    assert failed, 'giving back takes the borrower first';

    -- Giving back: the borrower first, then the lender.
    perform pg_temp.sign_in(ben);
    r := public.shelfmark_loan_act(loan, 'give_back');
    assert r ->> 'state' = 'given_back' and (r ->> 'givenBackAt') is not null, 'given back, says the borrower';
    failed := false;
    begin
        perform public.shelfmark_loan_act(loan, 'take_back');
    exception when others then
        failed := sqlerrm = 'shelfmark:not_allowed';
    end;
    assert failed, 'the borrower cannot confirm the return';
    -- It is not back, says Anna. He gives it back again, and now it is.
    perform pg_temp.sign_in(anna);
    r := public.shelfmark_loan_act(loan, 'not_returned');
    assert r ->> 'state' = 'on_loan' and (r ->> 'givenBackAt') is null, 'not returned';
    perform pg_temp.sign_in(ben);
    perform public.shelfmark_loan_act(loan, 'give_back');
    perform pg_temp.sign_in(anna);
    r := public.shelfmark_loan_act(loan, 'take_back');
    assert r ->> 'state' = 'returned' and (r ->> 'closedAt') is not null and (r ->> 'byMe')::boolean, 'returned once both said so';
    -- What is over stays over.
    failed := false;
    begin
        perform public.shelfmark_loan_act(loan, 'hand');
    exception when others then
        failed := sqlerrm = 'shelfmark:not_allowed';
    end;
    assert failed, 'a loan that is over does not start again';
    -- The book is free again: Ben can ask once more, and take the question back.
    perform pg_temp.sign_in(ben);
    r := public.shelfmark_sync();
    assert r -> 'loans' -> 0 ->> 'state' = 'returned' and not (r -> 'loans' -> 0 ->> 'byMe')::boolean, 'the borrower hears that it is back';
    other := (public.shelfmark_loan_ask(anna, 7, '{"title":"Emma"}') ->> 'id')::uuid;
    assert other <> loan, 'asking again after a return';
    assert public.shelfmark_loan_act(other, 'withdraw') ->> 'state' = 'withdrawn', 'withdrawn';
    -- The lender who has the book back before the borrower said a word can close the loan herself.
    other := (public.shelfmark_loan_ask(anna, 9, '{"title":"Persuasion"}') ->> 'id')::uuid;
    perform pg_temp.sign_in(anna);
    perform public.shelfmark_loan_act(other, 'agree');
    perform public.shelfmark_loan_act(other, 'hand');
    perform pg_temp.sign_in(ben);
    perform public.shelfmark_loan_act(other, 'receive');
    perform pg_temp.sign_in(anna);
    assert public.shelfmark_loan_act(other, 'close') ->> 'state' = 'returned', 'closed by the lender';
    -- A yes can be taken back as long as the book has not changed hands, and a no can carry a reason.
    perform pg_temp.sign_in(ben);
    other := (public.shelfmark_loan_ask(anna, 10, '{"title":"Sanditon"}') ->> 'id')::uuid;
    loan := (public.shelfmark_loan_ask(anna, 11, '{"title":"Lady Susan"}') ->> 'id')::uuid;
    perform pg_temp.sign_in(anna);
    perform public.shelfmark_loan_act(other, 'agree');
    r := public.shelfmark_loan_act(other, 'cancel', null, 'I need it myself after all');
    assert r ->> 'state' = 'cancelled' and r ->> 'reason' = 'I need it myself after all', 'the yes taken back';
    r := public.shelfmark_loan_act(loan, 'decline', null, 'Not this one');
    assert r ->> 'state' = 'declined' and r ->> 'reason' = 'Not this one', 'no, with a reason';
    -- A question nobody answered ends with the friendship. A book on loan stays a loan.
    perform pg_temp.sign_in(ben);
    other := (public.shelfmark_loan_ask(anna, 12, '{"title":"Mansfield Park"}') ->> 'id')::uuid;
    loan := (public.shelfmark_loan_ask(anna, 13, '{"title":"Northanger Abbey"}') ->> 'id')::uuid;
    perform pg_temp.sign_in(anna);
    perform public.shelfmark_loan_act(loan, 'agree');

    -- A new code makes the old one useless.
    perform pg_temp.sign_in(anna);
    old_code := anna_code;
    anna_code := public.shelfmark_new_code() ->> 'code';
    assert anna_code <> old_code, 'new code differs';
    perform pg_temp.sign_in(cleo);
    failed := false;
    begin
        perform public.shelfmark_add_friend(old_code);
    exception when others then
        failed := sqlerrm = 'shelfmark:unknown_code';
    end;
    assert failed, 'old code is dead';

    -- Ending a friendship ends it for both.
    perform pg_temp.sign_in(anna);
    perform public.shelfmark_remove_friend(ben);
    perform pg_temp.sign_in(ben);
    r := public.shelfmark_sync();
    assert jsonb_array_length(r -> 'friends') = 0 and jsonb_array_length(r -> 'messages') = 0 and jsonb_array_length(r -> 'libraries') = 0, 'unfriended';
    -- Anna ended it, so Ben's open question was answered with a no. He did not take it back.
    assert (select l ->> 'state' from jsonb_array_elements(r -> 'loans') l where l ->> 'id' = other::text) = 'declined', 'an open question ends with the friendship';
    assert not (select (l ->> 'byMe')::boolean from jsonb_array_elements(r -> 'loans') l where l ->> 'id' = other::text), 'and it was the other side that ended it';
    assert (select l ->> 'state' from jsonb_array_elements(r -> 'loans') l where l ->> 'id' = loan::text) = 'agreed', 'a reserved book stays reserved';
    -- Without the friendship there is no new question.
    failed := false;
    begin
        perform public.shelfmark_loan_ask(anna, 14, '{"title":"Love and Freindship"}');
    exception when others then
        failed := sqlerrm = 'shelfmark:not_friends';
    end;
    assert failed, 'no question without a friendship';

    -- Earlier versions of a library. Cleo saves three times within a minute: the version
    -- before the first change is kept, the ones in between are not (one an hour is enough).
    perform pg_temp.sign_in(cleo);
    assert jsonb_array_length(public.shelfmark_vault_history() -> 'versions') = 0, 'no history without a library';
    perform public.shelfmark_vault_push('{"exportedAt":1,"books":[{"id":1,"title":"Emma"},{"id":2,"title":"Persuasion"}]}', 0);
    perform public.shelfmark_vault_push('{"exportedAt":2,"books":[{"id":1,"title":"Emma"}]}', 1);
    perform public.shelfmark_vault_push('{"exportedAt":3,"books":[]}', 2);
    r := public.shelfmark_vault_history();
    assert jsonb_array_length(r -> 'versions') = 1, 'one version an hour';
    assert (r -> 'versions' -> 0 ->> 'revision')::bigint = 1 and (r -> 'versions' -> 0 ->> 'books')::int = 2, 'the version from before the changes, with its two books';
    assert not (r -> 'versions' -> 0 ? 'payload'), 'the list does not hand out the documents';
    -- She brings it back. It is a new revision, and the library it replaced is kept in turn.
    r := public.shelfmark_vault_restore(1);
    assert (r ->> 'revision')::bigint = 4, 'bringing back is a save like any other';
    r := public.shelfmark_vault_pull(0);
    assert (r ->> 'revision')::bigint = 4 and jsonb_array_length(r -> 'payload' -> 'books') = 2, 'the two books are back';
    r := public.shelfmark_vault_history();
    assert jsonb_array_length(r -> 'versions') = 2 and (r -> 'versions' -> 0 ->> 'revision')::bigint = 3 and (r -> 'versions' -> 0 ->> 'books')::int = 0, 'and the empty one can be had back too';
    failed := false;
    begin
        perform public.shelfmark_vault_restore(2);
    exception when others then
        failed := sqlerrm = 'shelfmark:unknown_version';
    end;
    assert failed, 'a version that was not kept';
    -- Nobody else gets at them.
    perform pg_temp.sign_in(ben);
    assert jsonb_array_length(public.shelfmark_vault_history() -> 'versions') = 0, 'somebody else sees none of it';
    failed := false;
    begin
        perform public.shelfmark_vault_restore(1);
    exception when others then
        failed := sqlerrm = 'shelfmark:unknown_version';
    end;
    assert failed, 'and cannot bring back what is not theirs';

    -- ---- blocking ----

    -- Nobody can block or report a stranger, themselves, or somebody who does not exist.
    perform pg_temp.sign_in(emil);
    perform public.shelfmark_hello('Emil');
    perform pg_temp.sign_in(cleo);
    foreach other in array array[emil, cleo, '99999999-9999-4999-8999-999999999999'::uuid, null] loop
        failed := false;
        begin
            perform public.shelfmark_block(other);
        exception when others then
            failed := sqlerrm = 'shelfmark:unknown_person';
        end;
        assert failed, 'blocking a stranger';
        failed := false;
        begin
            perform public.shelfmark_report(other, 'spam');
        exception when others then
            failed := sqlerrm = 'shelfmark:unknown_person';
        end;
        assert failed, 'reporting a stranger';
    end loop;

    -- Ben and Cleo are friends. Cleo holds a book of Ben's and has asked for another one.
    perform pg_temp.sign_in(ben);
    r := public.shelfmark_hello('Ben');
    old_code := r ->> 'code';
    perform public.shelfmark_publish('{"app":"shelfmark","v":1,"type":"library","library":{"books":[{"id":71,"title":"Krabat","authors":"Otfried Preussler","review":"Words of Ben"}]}}');
    perform pg_temp.sign_in(cleo);
    perform public.shelfmark_hello('Cleo');
    perform public.shelfmark_add_friend(old_code);
    loan := (public.shelfmark_loan_ask(ben, 71, '{"title":"Krabat"}', 'A rude note') ->> 'id')::uuid;
    other := (public.shelfmark_loan_ask(ben, 72, '{"title":"Momo"}', 'Another one') ->> 'id')::uuid;
    perform pg_temp.sign_in(ben);
    perform public.shelfmark_loan_act(loan, 'agree');
    perform public.shelfmark_loan_act(loan, 'hand');
    r := public.shelfmark_sync();
    assert r -> 'blocked' = '[]'::jsonb and not r ? 'reports', 'nobody blocked, and no reports for people who do not run the server';

    -- ---- reporting: what was seen is what the server knows, not what the reporter says ----

    failed := false;
    begin
        perform public.shelfmark_report(cleo, 'boring');
    exception when others then
        failed := sqlerrm = 'shelfmark:invalid';
    end;
    assert failed, 'a reason nobody knows';
    failed := false;
    begin
        perform public.shelfmark_report(cleo, 'abuse', '', null, '99999999-9999-4999-8999-999999999999');
    exception when others then
        failed := sqlerrm = 'shelfmark:unknown_loan';
    end;
    assert failed, 'a loan nobody knows';
    r := public.shelfmark_report(cleo, 'abuse', '  Look at that note  ', null, loan);
    assert (r ->> 'ok')::boolean, 'report a loan';
    r := public.shelfmark_report(cleo, 'hate', 'Second thought', null, loan);
    assert (r ->> 'ok')::boolean, 'report it again';
    perform pg_temp.sign_in(cleo);
    perform public.shelfmark_report(ben, 'sexual', '', 71);
    perform public.shelfmark_report(ben, 'other', 'A book that is not there', 4711);
    perform public.shelfmark_report(ben, 'spam');

    -- Ben blocks Cleo: no friends any more, on either side, and the open question is answered.
    perform pg_temp.sign_in(ben);
    r := public.shelfmark_block(cleo);
    assert (r ->> 'ok')::boolean and r ->> 'code' <> old_code, 'block, with a new code';
    assert public.shelfmark_block(cleo) ->> 'code' = r ->> 'code', 'blocking again changes nothing';
    old_code := r ->> 'code';
    r := public.shelfmark_sync();
    assert jsonb_array_length(r -> 'friends') = 0, 'blocked is no friend';
    assert jsonb_array_length(r -> 'blocked') = 1 and r -> 'blocked' -> 0 ->> 'name' = 'Cleo' and r -> 'blocked' -> 0 ->> 'id' = cleo::text, 'the list of blocked people';
    -- The book in Cleo's hands is still a loan. Nothing Cleo wrote is in it.
    select value into r from jsonb_array_elements(r -> 'loans') where value ->> 'id' = loan::text;
    assert r ->> 'state' = 'handed' and r ->> 'note' = '' and r ->> 'peerName' = 'Cleo', 'a running loan goes on without words';

    -- Cleo is not told, cannot come back, and a new name does not get through.
    perform pg_temp.sign_in(cleo);
    perform public.shelfmark_hello('Something rude');
    r := public.shelfmark_sync();
    assert jsonb_array_length(r -> 'friends') = 0 and r -> 'blocked' = '[]'::jsonb, 'the blocked side sees no friend and no block';
    assert (select value ->> 'state' from jsonb_array_elements(r -> 'loans') where value ->> 'id' = other::text) = 'declined', 'an open question ends with the block';
    failed := false;
    begin
        perform public.shelfmark_add_friend(old_code);
    exception when others then
        failed := sqlerrm = 'shelfmark:unknown_code';
    end;
    assert failed, 'a blocked person finds no such code';
    failed := false;
    begin
        perform public.shelfmark_loan_ask(ben, 71, '{"title":"Krabat"}');
    exception when others then
        failed := sqlerrm = 'shelfmark:not_friends';
    end;
    assert failed, 'a blocked person cannot ask for a book';
    perform public.shelfmark_loan_act(loan, 'receive');
    cleo_code := public.shelfmark_hello() ->> 'code';
    perform pg_temp.sign_in(ben);
    r := public.shelfmark_sync();
    assert (select value ->> 'state' from jsonb_array_elements(r -> 'loans') where value ->> 'id' = loan::text) = 'on_loan', 'the loan still moves';
    assert (select value ->> 'peerName' from jsonb_array_elements(r -> 'loans') where value ->> 'id' = loan::text) = 'Cleo', 'the name from before the block';
    -- Ben is told why their code does not work, and can take the block back.
    failed := false;
    begin
        perform public.shelfmark_add_friend(cleo_code);
    exception when others then
        failed := sqlerrm = 'shelfmark:blocked';
    end;
    assert failed, 'adding somebody one has blocked';
    perform public.shelfmark_unblock(cleo);
    r := public.shelfmark_sync();
    assert r -> 'blocked' = '[]'::jsonb and jsonb_array_length(r -> 'friends') = 0, 'unblocked, and no friends by that alone';
    r := public.shelfmark_add_friend(cleo_code);
    assert r ->> 'name' = 'Something rude', 'friends again with a code';
    r := public.shelfmark_sync();
    assert (select value ->> 'note' from jsonb_array_elements(r -> 'loans') where value ->> 'id' = loan::text) = 'A rude note', 'without a block the words are back';
    perform public.shelfmark_loan_act(loan, 'close');
    perform public.shelfmark_remove_friend(cleo);

    -- Deleting the account removes every trace, the sign-in included.
    perform pg_temp.sign_in(cleo);
    perform public.shelfmark_add_friend(anna_code);
    perform pg_temp.sign_in(anna);
    r := public.shelfmark_delete_account();
    assert (r ->> 'ok')::boolean, 'delete account';
    perform pg_temp.sign_in(cleo);
    r := public.shelfmark_sync();
    assert jsonb_array_length(r -> 'friends') = 0, 'deleted account is no friend';

    perform pg_temp.sign_in(null);
end
$$;

reset role;

-- What the reports hold, seen as the people who run the server see it.
do $$
declare
    ben constant uuid := '22222222-2222-4222-8222-222222222222';
    cleo constant uuid := '33333333-3333-4333-8333-333333333333';
    r jsonb;
begin
    assert (select count(*) from shelfmark.reports) = 4, 'one report for each thing';
    assert exists (
        select 1 from shelfmark.reports
        where reporter_id = ben and person_id = cleo and kind = 'loan' and reason = 'hate' and words = 'Second thought'
          and seen ->> 'note' = 'A rude note' and seen ->> 'askedBy' = 'person' and seen ->> 'name' = 'Cleo'
    ), 'a report about a loan, the second one in place of the first';
    assert exists (
        select 1 from shelfmark.reports
        where reporter_id = cleo and kind = 'book' and ref = '71' and seen ->> 'review' = 'Words of Ben' and seen ->> 'title' = 'Krabat'
    ), 'a report about a book, with the words the server has';
    assert exists (select 1 from shelfmark.reports where kind = 'book' and ref = '4711' and seen = '{"name":"Ben"}'), 'a book that is gone';
    -- Whoever runs the server is told how many are waiting, and nobody else.
    insert into shelfmark.operators (user_id) values (ben);
    perform pg_temp.sign_in(ben);
    assert (public.shelfmark_sync() ->> 'reports')::int = 4, 'reports are waiting';
    update shelfmark.reports set closed_at = now() where reporter_id = cleo;
    assert (public.shelfmark_sync() ->> 'reports')::int = 1, 'reports that were dealt with are not waiting';
    perform pg_temp.sign_in(cleo);
    assert not public.shelfmark_sync() ? 'reports', 'nobody else is told';
    -- 90 days after it was dealt with, a report is gone. An open one stays.
    update shelfmark.reports set closed_at = now() - interval '91 days' where closed_at is not null;
    update shelfmark.reports set created_at = now() - interval '400 days' where closed_at is null;
    perform public.shelfmark_ping();
    assert (select count(*) from shelfmark.reports) = 1, 'old reports are tidied away';
end
$$;

set role authenticated;

do $$
declare
    ben constant uuid := '22222222-2222-4222-8222-222222222222';
    cleo constant uuid := '33333333-3333-4333-8333-333333333333';
begin
    perform pg_temp.sign_in(cleo);
    perform public.shelfmark_delete_account();
    perform pg_temp.sign_in(ben);
    perform public.shelfmark_delete_account();
    perform pg_temp.sign_in('55555555-5555-4555-8555-555555555555');
    perform public.shelfmark_delete_account();
    perform pg_temp.sign_in(null);
    raise notice 'all server checks passed';
end
$$;

reset role;

-- What the accounts left behind: nothing.
do $$
begin
    assert (select count(*) from shelfmark.profiles) = 0, 'profiles left';
    assert (select count(*) from shelfmark.vaults) = 0, 'vaults left';
    assert (select count(*) from shelfmark.vault_history) = 0, 'earlier versions left';
    assert (select count(*) from shelfmark.loans) = 0, 'loans left';
    assert (select count(*) from shelfmark.blocks) = 0, 'blocks left';
    assert (select count(*) from shelfmark.reports) = 0, 'reports left';
    assert (select count(*) from shelfmark.operators) = 0, 'operators left';
    assert (select count(*) from auth.users where email like '%@example.org') = 0, 'sign-ins left';
end
$$;

-- How many earlier versions are kept: the five newest, and of the older ones the last of
-- each of the five most recent days. Played with made-up days, as the database itself.
do $$
declare
    someone constant uuid := '44444444-4444-4444-8444-444444444444';
    kept bigint[];
begin
    insert into auth.users (id, email) values (someone, 'dora@example.org');
    insert into shelfmark.vaults (owner_id, payload, revision, updated_at) values (someone, '{"books":[]}', 100, now());
    -- Twelve days back, three versions on each day, the latest at eight in the evening.
    insert into shelfmark.vault_history (owner_id, revision, payload, saved_at)
    select someone, (12 - d) * 3 + v, '{"books":[]}', date_trunc('day', now() at time zone 'UTC') at time zone 'UTC' - make_interval(days => d) + make_interval(hours => 8 + 6 * (v - 1))
    from generate_series(1, 12) d, generate_series(1, 3) v;
    perform shelfmark.keep_version(someone, true);
    select array_agg(revision order by revision desc) into kept from shelfmark.vault_history where owner_id = someone;
    -- The five newest: the library of today (100) and the three of yesterday (36, 35, 34), and the
    -- latest of the day before (33). Then the last one of each of the five most recent days that
    -- have any, which are today, yesterday, and the three days before that: 100, 36, 33, 30, 27.
    assert kept = array[100, 36, 35, 34, 33, 30, 27]::bigint[], format('kept %s', kept);
    delete from auth.users where id = someone;
    assert (select count(*) from shelfmark.vault_history where owner_id = someone) = 0, 'earlier versions go with the account';
    raise notice 'earlier versions are kept as promised';
end
$$;

-- Saving, fetching and publishing only what changed, one answer a look, and the bounds that keep
-- one account from taking the server away from the others.
insert into auth.users (id, email) values
    ('66666666-6666-4666-8666-666666666666', 'finn@example.org'),
    ('77777777-7777-4777-8777-777777777777', 'gina@example.org'),
    ('88888888-8888-4888-8888-888888888888', 'hugo@example.org');
set role authenticated;

do $$
declare
    finn constant uuid := '66666666-6666-4666-8666-666666666666';
    gina constant uuid := '77777777-7777-4777-8777-777777777777';
    hugo constant uuid := '88888888-8888-4888-8888-888888888888';
    r jsonb;
    known jsonb;
    tag text;
    loan uuid;
    said text;
    at_ bigint;
    ballast jsonb;
    n int := 0;
begin
    perform pg_temp.sign_in(finn);
    r := public.shelfmark_hello('Finn');

    -- ---- saving what changed ----
    -- Nothing saved yet: there is nothing to change.
    begin
        perform public.shelfmark_vault_patch(0, '{"books":[{"id":1}]}');
        raise exception 'patched a library that is not there';
    exception when others then said := sqlerrm;
    end;
    assert said = 'shelfmark:conflict', 'patch without a library: ' || said;
    -- With some weight to it: a library that is lighter than its change is sent whole.
    ballast := (select jsonb_build_object('own', string_agg(md5(i::text), '')) from generate_series(1, 100) i);
    perform public.shelfmark_vault_push('{"exportedAt":1,"books":[{"id":1,"title":"Emma"},{"id":2,"title":"Dune","rating":3},{"id":3,"title":"Momo"}],"links":[{"bookId":1,"shelfId":7}],"quotes":[{"id":9,"text":"a"}]}'::jsonb || ballast, 0);
    -- One changed, one new, one gone, a list that was not there, and something that is no list of entries.
    r := public.shelfmark_vault_patch(1, '{"books":[{"id":2,"title":"Dune","rating":5},{"id":4,"title":"Ronja"}],"notes":[{"id":1,"text":"n"}]}', '{"books":[1],"quotes":[9]}', '{"exportedAt":2,"links":[]}');
    assert (r ->> 'revision')::int = 2, 'a patch is a revision';
    assert r -> 'holds' = '{"books":3,"links":0,"notes":1,"quotes":0}', 'what it holds: ' || (r -> 'holds')::text;
    r := public.shelfmark_vault_pull(0);
    assert r -> 'payload' = '{"exportedAt":2,"books":[{"id":2,"title":"Dune","rating":5},{"id":3,"title":"Momo"},{"id":4,"title":"Ronja"}],"links":[],"quotes":[],"notes":[{"id":1,"text":"n"}]}'::jsonb || ballast,
        'the library after a patch: ' || (r -> 'payload')::text;
    -- Whoever has the revision before gets the change alone, but only when asking for it.
    r := public.shelfmark_vault_pull(1, true);
    assert jsonb_typeof(r -> 'payload') = 'null' and jsonb_array_length(r -> 'patches') = 1 and r -> 'patches' -> 0 -> 'gone' -> 'books' = '[1]' and r -> 'holds' -> 'books' = '3', 'a pull with patches';
    assert not public.shelfmark_vault_pull(1) ? 'patches' and jsonb_typeof(public.shelfmark_vault_pull(1) -> 'payload') = 'object', 'an older client gets the library';
    assert jsonb_typeof(public.shelfmark_vault_pull(2, true) -> 'payload') = 'null' and not public.shelfmark_vault_pull(2, true) ? 'patches', 'nothing new is nothing';
    assert jsonb_typeof(public.shelfmark_vault_pull(0, true) -> 'payload') = 'object', 'whoever has nothing gets all';
    -- Another device was faster.
    begin
        perform public.shelfmark_vault_patch(1, '{"books":[{"id":3,"title":"Momo!"}]}');
        said := 'none';
    exception when others then said := sqlerrm;
    end;
    assert said = 'shelfmark:conflict', 'a patch on an old revision: ' || said;
    -- What is no patch is refused, and changes nothing.
    declare
        bad jsonb;
    begin
        foreach bad in array array['{"books":{"id":1}}', '{"books":[{"title":"no id"}]}', '{"books":["x"]}', '[]', 'null', '{"books":[{"id":"1"}]}']::jsonb[] loop
            begin
                perform public.shelfmark_vault_patch(2, bad);
                said := 'none';
            exception when others then said := sqlerrm;
            end;
            assert said = 'shelfmark:bad_request', bad::text || ': ' || said;
        end loop;
    end;
    begin
        perform public.shelfmark_vault_patch(2, (select jsonb_object_agg('list' || i, '[]'::jsonb) from generate_series(1, 21) i));
        said := 'none';
    exception when others then said := sqlerrm;
    end;
    assert said = 'shelfmark:bad_request', 'more lists than a library has: ' || said;
    assert (public.shelfmark_vault_pull(2) ->> 'revision')::int = 2, 'nothing was saved';
    -- A whole save in between ends the row of changes.
    perform public.shelfmark_vault_push('{"books":[{"id":2}]}', 2);
    perform public.shelfmark_vault_patch(3, '{"books":[{"id":5}]}');
    assert jsonb_typeof(public.shelfmark_vault_pull(2, true) -> 'payload') = 'object', 'a gap means all of it';
    assert jsonb_typeof(public.shelfmark_vault_pull(3, true) -> 'payload') = 'object', 'a library as light as its change is sent whole';

    -- ---- which pictures are shown ----
    perform public.shelfmark_vault_push(jsonb_build_object('books', jsonb_build_array(
        jsonb_build_object('id', 1, 'coverUrl', 'https://x.supabase.co/storage/v1/object/public/shelfmark-covers/' || finn || '/old.jpg'),
        jsonb_build_object('id', 2, 'coverUrl', 'https://x.supabase.co/storage/v1/object/public/shelfmark-covers/' || gina || '/hers.jpg'),
        jsonb_build_object('id', 3, 'coverUrl', 'https://covers.openlibrary.org/b/id/1-L.jpg'))), 4);
    r := public.shelfmark_covers_shown();
    assert r -> 'names' = '["old.jpg"]', 'my own pictures: ' || r::text;

    -- ---- one answer a look ----
    perform pg_temp.sign_in(gina);
    perform public.shelfmark_hello('Gina');
    perform pg_temp.sign_in(finn);
    tag := public.shelfmark_hello() ->> 'code';
    perform pg_temp.sign_in(gina);
    perform public.shelfmark_add_friend(tag);
    at_ := (public.shelfmark_publish('{"library":{"createdAt":1,"ownerName":"Gina","books":[{"id":1,"title":"Emma"},{"id":2,"title":"Dune"}]}}') ->> 'at')::bigint;
    perform pg_temp.sign_in(finn);
    r := public.shelfmark_sync();
    assert r ? 'tag' and (r ->> 'vault')::int = 5 and (r ->> 'shared')::bigint = 0 and (r ->> 'schema')::int = 7, 'the first look is a whole one: ' || (r - 'libraries')::text;
    known := jsonb_build_object(gina::text, r -> 'libraries' -> 0 -> 'at');
    tag := public.shelfmark_sync(known) ->> 'tag';
    r := public.shelfmark_sync(known, '{}', tag);
    assert (r ->> 'same')::boolean and not r ? 'friends' and (r ->> 'time')::bigint > 0 and length(r::text) < 120, 'nothing new: ' || r::text;
    -- The very same shelf from another device of Gina's is no news.
    perform pg_temp.sign_in(gina);
    assert (public.shelfmark_publish('{"library":{"createdAt":2,"ownerName":"Gina","books":[{"id":1,"title":"Emma"},{"id":2,"title":"Dune"}]}}') ->> 'at')::bigint = at_, 'the same shelf keeps its time';
    perform pg_temp.sign_in(finn);
    assert (public.shelfmark_sync(known, '{}', tag) ->> 'same')::boolean, 'the same shelf again is no news';
    -- A change of it is, published as a change alone.
    perform pg_temp.sign_in(gina);
    r := public.shelfmark_publish_patch(at_, '{"books":[{"id":2,"title":"Dune","rating":5},{"id":3,"title":"Momo"}]}', '{"books":[1]}', '{"createdAt":3}');
    assert (r ->> 'at')::bigint > at_ and r -> 'holds' = '{"books":2}', 'a shelf in part: ' || r::text;
    begin
        perform public.shelfmark_publish_patch(at_, '{"books":[{"id":4}]}');
        said := 'none';
    exception when others then said := sqlerrm;
    end;
    assert said = 'shelfmark:conflict', 'somebody else published: ' || said;
    perform pg_temp.sign_in(finn);
    -- Lighter than its change, so it comes whole, also to somebody who could take it in parts.
    assert public.shelfmark_sync(known, '{}', tag, true) -> 'libraries' -> 0 ? 'payload', 'a small shelf is sent whole';
    r := public.shelfmark_sync(known, '{}', tag);
    assert r -> 'libraries' -> 0 -> 'payload' = '{"library":{"createdAt":3,"ownerName":"Gina","books":[{"id":2,"title":"Dune","rating":5},{"id":3,"title":"Momo"}]}}', 'the friend sees it: ' || (r -> 'libraries')::text;
    known := jsonb_build_object(gina::text, r -> 'libraries' -> 0 -> 'at');
    tag := public.shelfmark_sync(known) ->> 'tag';
    -- A shelf with some weight: a friend who has it from before gets what changed, one change after the other.
    perform pg_temp.sign_in(gina);
    at_ := (public.shelfmark_publish(jsonb_build_object('library', '{"createdAt":4,"ownerName":"Gina","books":[{"id":1,"title":"Emma"},{"id":2,"title":"Dune"}]}'::jsonb || ballast)) ->> 'at')::bigint;
    known := jsonb_build_object(gina::text, at_);
    at_ := (public.shelfmark_publish_patch(at_, '{"books":[{"id":2,"title":"Dune","rating":5}]}', '{}', '{"createdAt":5}') ->> 'at')::bigint;
    at_ := (public.shelfmark_publish_patch(at_, '{"books":[{"id":3,"title":"Momo"}]}', '{"books":[1]}', '{"createdAt":6}') ->> 'at')::bigint;
    perform pg_temp.sign_in(finn);
    r := public.shelfmark_sync(known, '{}', '', true) -> 'libraries' -> 0;
    assert not r ? 'payload' and jsonb_array_length(r -> 'patches') = 1 and r -> 'holds' = '{"books":2}' and (r ->> 'at')::bigint = at_, 'a shelf in parts: ' || r::text;
    -- The two changes as one: what they touched, as it is now.
    assert r -> 'patches' -> 0 = '{"set":{"books":[{"id":2,"title":"Dune","rating":5},{"id":3,"title":"Momo"}]},"gone":{"books":[1]},"rest":{"createdAt":6}}', 'both in one: ' || (r -> 'patches')::text;
    -- A review that was taken back before the friend looked is in nothing they get.
    perform pg_temp.sign_in(gina);
    at_ := (public.shelfmark_publish_patch(at_, '{"books":[{"id":3,"title":"Momo","review":"Better not said"}]}', '{}', '{"createdAt":7}') ->> 'at')::bigint;
    at_ := (public.shelfmark_publish_patch(at_, '{"books":[{"id":3,"title":"Momo"}]}', '{}', '{"createdAt":8}') ->> 'at')::bigint;
    perform pg_temp.sign_in(finn);
    assert public.shelfmark_sync(known, '{}', '', true)::text not like '%Better not said%', 'what was taken back is sent to nobody';
    assert public.shelfmark_sync(known) -> 'libraries' -> 0 ? 'payload', 'an older client gets the shelf';
    assert public.shelfmark_sync('{}', '{}', '', true) -> 'libraries' -> 0 ? 'payload', 'whoever has nothing gets all of it';
    known := jsonb_build_object(gina::text, at_);
    tag := public.shelfmark_sync(known) ->> 'tag';
    -- So are a question and a new revision of the own library.
    perform pg_temp.sign_in(gina);
    loan := (public.shelfmark_loan_ask(finn, 7, '{"title":"Emma"}') ->> 'id')::uuid;
    perform pg_temp.sign_in(finn);
    r := public.shelfmark_sync(known, '{}', tag);
    assert jsonb_array_length(r -> 'loans') = 1, 'a question is news';
    tag := r ->> 'tag';
    perform public.shelfmark_vault_push('{"books":[]}', 5);
    assert (public.shelfmark_sync(known, '{}', tag) ->> 'vault')::int = 6, 'so is a new revision';

    -- ---- bounds ----
    -- A friend cannot fill the list without end, and blocking empties it.
    perform pg_temp.sign_in(gina);
    perform public.shelfmark_loan_act(loan, 'withdraw');
    said := null;
    begin
        for i in 1..500 loop
            loan := (public.shelfmark_loan_ask(finn, 1000 + i, '{"title":"Emma"}', 'words') ->> 'id')::uuid;
            perform public.shelfmark_loan_act(loan, 'withdraw');
            n := n + 1;
        end loop;
    exception when others then said := sqlerrm;
    end;
    assert said = 'shelfmark:full', 'questions have an end: ' || coalesce(said, 'none');
    loan := (public.shelfmark_loan_ask(finn, 2000, '{"title":"Emma"}', 'words') ->> 'id')::uuid;
    perform public.shelfmark_loan_act(loan, 'withdraw');
    perform pg_temp.sign_in(finn);
    assert jsonb_array_length(public.shelfmark_sync() -> 'loans') = 2, 'the list before';
    perform public.shelfmark_block(gina);
    assert jsonb_array_length(public.shelfmark_sync() -> 'loans') = 0, 'the list after blocking';

    -- An account that is gone is signed out, and says so.
    perform pg_temp.sign_in(hugo);
    perform public.shelfmark_hello('Hugo');
    perform public.shelfmark_delete_account();
    said := null;
    begin
        perform public.shelfmark_sync();
    exception when others then said := sqlerrm;
    end;
    assert said = 'shelfmark:signed_out', 'a deleted account: ' || coalesce(said, 'none');

    perform pg_temp.sign_in(finn);
    perform public.shelfmark_delete_account();
    perform pg_temp.sign_in(gina);
    perform public.shelfmark_delete_account();
    raise notice 'only what changed goes up and down';
end
$$;
reset role;

-- Changes are kept for the last fifty saves, and only as long as they are light.
do $$
declare
    ivy constant uuid := '99999999-9999-4999-8999-999999999999';
    heavy text;
begin
    insert into auth.users (id, email) values (ivy, 'ivy@example.org');
    perform set_config('request.jwt.claim.sub', ivy::text, false);
    select string_agg(md5(i::text), '') into heavy from generate_series(1, 20000) i;
    perform public.shelfmark_vault_push(jsonb_build_object('books', '[]'::jsonb, 'own', heavy), 0);
    for i in 1..60 loop
        perform public.shelfmark_vault_patch(i, jsonb_build_object('books', jsonb_build_array(jsonb_build_object('id', i))));
    end loop;
    assert (select count(*) from shelfmark.vault_patches where owner_id = ivy) = 50, 'fifty are enough';
    assert jsonb_array_length(public.shelfmark_vault_pull(11, true) -> 'patches' -> 0 -> 'set' -> 'books') = 50 and public.shelfmark_vault_pull(10, true) -> 'payload' ? 'books', 'who is further behind gets all of it';
    for i in 61..66 loop
        perform public.shelfmark_vault_patch(i, jsonb_build_object('books', jsonb_build_array(jsonb_build_object('id', 1, 'text', i || heavy))));
    end loop;
    assert (select sum(pg_column_size(patch)) from shelfmark.vault_patches where owner_id = ivy) <= 1000000, 'and a megabyte of them';
    delete from auth.users where id = ivy;
    raise notice 'changes do not pile up';
end
$$;

-- A library that is changed a hundred times in parts is the one that was saved whole. Chance decides what changes.
do $$
declare
    whole jsonb := '{"books":[],"quotes":[]}';
    parts jsonb := '{"books":[],"quotes":[]}';
    -- Somebody who looked ten turns ago, and what was changed since.
    behind jsonb := '{"books":[],"quotes":[]}';
    since jsonb := '[]';
    fresh jsonb;
    gone jsonb;
begin
    perform setseed(0.5);
    for turn in 1..100 loop
        select coalesce(jsonb_agg(jsonb_build_object('id', id, 'n', turn)), '[]') into fresh from generate_series(1, 40) id where random() < 0.15;
        select coalesce(jsonb_agg(id), '[]') into gone from generate_series(1, 40) id where random() < 0.05 and not fresh @> jsonb_build_array(jsonb_build_object('id', id));
        parts := shelfmark.patched(parts, jsonb_build_object('books', fresh), jsonb_build_object('books', gone), jsonb_build_object('exportedAt', turn));
        -- The same worked out another way: as a set of entries by their ids.
        select jsonb_build_object('quotes', '[]'::jsonb, 'exportedAt', turn, 'books', coalesce(jsonb_agg(entry order by id), '[]')) into whole from (
            select distinct on (id) id, entry from (
                select (value ->> 'id')::int as id, value as entry, 1 as age from jsonb_array_elements(whole -> 'books')
                union all
                select (value ->> 'id')::int, value, 0 from jsonb_array_elements(fresh)
            ) x where not gone @> to_jsonb(id) order by id, age
        ) y;
        assert (select jsonb_agg(value order by (value ->> 'id')::int) from jsonb_array_elements(parts -> 'books')) is not distinct from (select jsonb_agg(value order by (value ->> 'id')::int) from jsonb_array_elements(whole -> 'books'))
            and parts - 'books' = whole - 'books', 'turn ' || turn;
        -- All changes since as one lead to the same library.
        since := since || jsonb_build_object('set', jsonb_build_object('books', fresh), 'gone', jsonb_build_object('books', gone), 'rest', jsonb_build_object('exportedAt', turn));
        since := jsonb_build_array(shelfmark.condensed(since)) || case when turn % 3 = 0 then '[]'::jsonb else since - 0 end;
        declare
            one jsonb := shelfmark.condensed(since);
            there jsonb := shelfmark.patched(behind, one -> 'set', one -> 'gone', one -> 'rest');
        begin
            assert (select jsonb_agg(value order by (value ->> 'id')::int) from jsonb_array_elements(there -> 'books')) is not distinct from (select jsonb_agg(value order by (value ->> 'id')::int) from jsonb_array_elements(parts -> 'books'))
                and there - 'books' = parts - 'books' and not (one -> 'set' -> 'books') @> '[{"n":0}]', 'condensed, turn ' || turn;
        end;
        if turn % 10 = 0 then
            behind := parts;
            since := '[]';
        end if;
    end loop;
    assert (select count(*) from auth.users where email like '%@example.org') = 0 and (select count(*) from shelfmark.vault_patches) = 0 and (select count(*) from shelfmark.library_patches) = 0, 'something was left behind';
    raise notice 'a library in parts is the same library';
end
$$;

-- What version 7 of this file brought: done with a book that was given back, the number of books of an earlier version, and no compiling.
do $$
declare
    anna uuid := gen_random_uuid();
    ben uuid := gen_random_uuid();
    code text;
    word text;
    id_ uuid;
    r jsonb;
begin
    insert into auth.users (id, email) values (anna, 'anna7@example.org'), (ben, 'ben7@example.org');
    perform pg_temp.sign_in(anna);
    code := public.shelfmark_hello('Anna') ->> 'code';
    perform public.shelfmark_vault_push('{"books":[{"id":1,"title":"Emma"},{"id":2,"title":"Momo"}]}', 0);
    perform public.shelfmark_vault_push('{"books":[{"id":1,"title":"Emma"}]}', 1);
    -- A number that takes ten bytes here and a hundred thousand signs when it is sent to somebody is no number of a library.
    for word in select unnest(array['1e131071', '0e-16383', '[1e131071]', '{"deep":[{"n":1e131071}]}']) loop
        begin
            perform public.shelfmark_vault_push(('{"books":[{"id":1,"pageCount":' || word || '}]}')::jsonb, 2);
            raise exception 'a monster was saved';
        exception when others then
            assert sqlerrm = 'shelfmark:bad_request', sqlerrm;
        end;
        begin
            perform public.shelfmark_vault_patch(2, '{}', ('{"books":[' || word || ']}')::jsonb, '{}');
            raise exception 'a monster in a patch';
        exception when others then
            assert sqlerrm = 'shelfmark:bad_request', sqlerrm;
        end;
    end loop;
    perform public.shelfmark_publish('{"library":{"books":[{"id":1,"title":"Emma","authors":"Jane Austen","coverUrl":"https://covers.example/emma.jpg","pages":474},{"id":2,"title":"Momo"}]}}');
    assert public.shelfmark_vault_history() -> 'versions' -> 0 ->> 'books' = '2' and (select books from shelfmark.vault_history where owner_id = anna) = 2, 'an earlier version knows how many books it has';
    update shelfmark.vault_history set books = null where owner_id = anna;
    assert public.shelfmark_vault_history() -> 'versions' -> 0 ->> 'books' = '2', 'one from before is counted';
    perform pg_temp.sign_in(ben);
    perform public.shelfmark_hello('Ben');
    perform public.shelfmark_add_friend(code);
    -- The book is the one on her shelf, whatever he says about it.
    r := public.shelfmark_loan_ask(anna, 1, '{"title":"Something else","coverUrl":"https://his.example/pixel.png"}');
    assert r -> 'book' ->> 'title' = 'Emma' and r -> 'book' ->> 'coverUrl' = 'https://covers.example/emma.jpg' and r -> 'book' ->> 'pageCount' = '474', 'the book of the shelf: ' || r::text;
    id_ := (r ->> 'id')::uuid;
    r := public.shelfmark_loan_ask(anna, 2, '{"title":"Momo","pageCount":304}');
    assert r -> 'book' ->> 'pageCount' = '0', 'a book without pages on the shelf: ' || r::text;
    perform public.shelfmark_loan_act((r ->> 'id')::uuid, 'withdraw');
    perform public.shelfmark_loan_act((r ->> 'id')::uuid, 'hide');
    r := public.shelfmark_loan_ask(anna, 99, '{"title":"Not on the shelf","coverUrl":"https://his.example/pixel.png"}');
    assert r -> 'book' ->> 'title' = 'Not on the shelf' and r -> 'book' ->> 'coverUrl' = '', 'no picture from anywhere: ' || r::text;
    perform public.shelfmark_loan_act((r ->> 'id')::uuid, 'withdraw');
    perform public.shelfmark_loan_act((r ->> 'id')::uuid, 'hide');
    perform pg_temp.sign_in(anna);
    perform public.shelfmark_loan_act(id_, 'agree');
    perform public.shelfmark_loan_act(id_, 'hand');
    perform pg_temp.sign_in(ben);
    perform public.shelfmark_loan_act(id_, 'receive');
    perform public.shelfmark_loan_act(id_, 'give_back');
    begin
        perform public.shelfmark_loan_act(id_, 'hide');
        raise exception 'put away on the very day';
    exception when others then
        assert sqlerrm = 'shelfmark:not_allowed', sqlerrm;
    end;
    -- A week later Anna still has not said that it is back.
    update shelfmark.loans set given_back_at = given_back_at - 8 * 86400000::bigint where id = id_;
    perform public.shelfmark_loan_act(id_, 'hide');
    assert jsonb_array_length(public.shelfmark_sync() -> 'loans') = 0, 'he is done with it';
    perform pg_temp.sign_in(anna);
    assert exists (select 1 from jsonb_array_elements(public.shelfmark_sync() -> 'loans') l where (l ->> 'id')::uuid = id_ and l ->> 'state' = 'given_back'), 'she still sees it';
    begin
        perform public.shelfmark_loan_act(id_, 'hide');
        raise exception 'the lender put it away';
    exception when others then
        assert sqlerrm = 'shelfmark:not_allowed', sqlerrm;
    end;
    -- It did not come back after all: then it is his matter again.
    perform public.shelfmark_loan_act(id_, 'not_returned');
    perform pg_temp.sign_in(ben);
    assert public.shelfmark_sync() -> 'loans' -> 0 ->> 'state' = 'on_loan', 'back in his list';
    -- Put away once more, and the same book asked for again: that is this loan.
    perform public.shelfmark_loan_act(id_, 'give_back');
    update shelfmark.loans set given_back_at = given_back_at - 8 * 86400000::bigint where id = id_;
    perform public.shelfmark_loan_act(id_, 'hide');
    assert (public.shelfmark_loan_ask(anna, 1, '{"title":"Emma"}') ->> 'id')::uuid = id_ and jsonb_array_length(public.shelfmark_sync() -> 'loans') = 1, 'asked for again';
    assert (select count(*) from pg_proc p join pg_namespace n on n.oid = p.pronamespace where n.nspname = 'public' and p.proname in ('shelfmark_sync', 'shelfmark_vault_pull', 'shelfmark_vault_history', 'shelfmark_covers_shown') and 'jit=off' = any (p.proconfig)) = 4, 'the four that read a lot are not compiled';
    perform public.shelfmark_delete_account();
    perform pg_temp.sign_in(anna);
    perform public.shelfmark_delete_account();
    raise notice 'a book given back is done with, one way or the other';
end
$$;
