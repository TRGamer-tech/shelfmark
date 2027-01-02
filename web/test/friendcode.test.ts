// The code of a friend out of a whole message (lib/friendcode.ts).

import assert from "node:assert/strict";
import { test } from "node:test";
import { format } from "../src/i18n/lang.ts";
import { STRINGS } from "../src/i18n/index.ts";
import { codeIn } from "../src/lib/friendcode.ts";
import { displayCode } from "../src/lib/social.ts";

const CODE = displayCode("ABCDE23456");

test("the code is found in the message app and website send, in both languages", () => {
  for (const lang of ["en", "de"] as const) {
    const message = format(STRINGS[lang].server_code_message, ["Anna", CODE]);
    for (const text of [message, `${message}\n`, `Hello!\n${message}\nSee you soon`, `"${message}"`]) assert.equal(codeIn(text), CODE, text);
  }
  // A field of one line leaves the line breaks out.
  assert.equal(codeIn(`My code is${CODE}`), CODE);
  assert.equal(codeIn(CODE), CODE);
});

test("the last of several codes is the one that is meant", () => {
  assert.equal(codeIn(`Not ZZZZZ-99999 any more, now it is ${CODE}.`), CODE);
  assert.equal(codeIn(`ZZZZZ-99999 ${CODE}`), CODE);
});

test("what only looks like a code is none, and is left to be typed on", () => {
  for (const text of ["", "ABCDE", "ABCDE-2345", "ABCDE23456", "abcde-23456", "over there-again", "XABCDE-23456", "ABCDE-234567", "1ABCDE-23456-7", "ABCDE-10101"]) assert.equal(codeIn(text), null, text);
});
