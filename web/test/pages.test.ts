// What search engines are told of the pages (app/robots.ts, app/sitemap.ts).

import assert from "node:assert/strict";
import { existsSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { CLOSED_PAGES, OPEN_PAGES } from "../src/lib/pages.ts";

const app = fileURLToPath(new URL("../src/app", import.meta.url));

/** The address of every page and route there is. */
function addresses(dir = app, path = ""): string[] {
  return readdirSync(dir).flatMap((name) => {
    if (statSync(join(dir, name)).isDirectory()) return addresses(join(dir, name), `${path}/${name}`);
    return name === "page.tsx" || name === "route.ts" ? [path === "" ? "/" : path] : [];
  });
}

test("every page is either there to be found or kept out of the search engines, but the one to sign in", () => {
  const open = OPEN_PAGES.flatMap(({ en, de }) => [en, de]);
  const closed = (path: string) => CLOSED_PAGES.some((root) => path === root || path.startsWith(`${root}/`));
  for (const path of addresses()) assert.equal(Number(open.includes(path)) + Number(closed(path)), path === "/login" ? 0 : 1, path);
  for (const path of open) assert.ok(existsSync(join(app, path, "page.tsx")), path);
  assert.equal(open.length, 10);
});
