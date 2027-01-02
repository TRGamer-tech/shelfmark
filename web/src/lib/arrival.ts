// When a script of the page does not arrive.
//
// The server sends the pages of the library as a quiet first screen, and the scripts draw the
// rest. If a single one of them is lost on the way (a weak connection, a proxy that refuses it, a
// site that was published anew a moment ago), React never starts, and the first screen would turn
// its pages for ever. The scripts themselves cannot notice that. So a small one in the head, that
// is part of the page and cannot be lost by itself, watches for it:
//
// - A script is lost and the page still waits a moment later, be it that nothing has come to life or
//   that the one page is missing that was asked for: it is loaded anew, once. Mostly that is all it
//   takes.
// - It does not help, or the reader is offline: the first screen says so, in the language of the
//   reader, with a button to load the page again. When the connection is back it does so by itself.
// - Nothing is lost, but nothing has come either after a long while: the same words, while the
//   page goes on loading. If it still arrives, they are gone again.
// - A script is there, and the browser cannot read it: it is too old for this site. Nothing helps
//   then, and that is said at once.
//
// A page the server drew by itself, like the front page, stays readable without any script. It is
// loaded anew once as well, because the shelf on it is drawn by one, and nothing is put over it.
// The imprint and the like need no script and are left alone.

/** When this tab last loaded a page anew by itself. */
export const AGAIN_KEY = "shelfmark.again";
/** So long it does not do it a second time, whatever happens: a page must never go round in circles. */
export const AGAIN_AFTER = 5 * 60_000;
/** The scripts that did arrive get a moment to bring the page to life: not every script is needed for that. So often it is looked at from then on, until nothing waits any more. */
export const MOMENT = 1_500;
/** After this time without a sign of life the reader is told, even if nothing is known to be lost. */
export const PATIENCE = 20_000;

type Memory = Pick<Storage, "getItem" | "setItem">;

/** Whether the page may be loaded anew by itself now, and if so remembers that it was. Where nothing can be remembered it may not. */
export function mayLoadAgain(memory: () => Memory, now: number): boolean {
  try {
    const before = Number(memory().getItem(AGAIN_KEY)) || 0;
    if (now >= before && now - before < AGAIN_AFTER) return false;
    memory().setItem(AGAIN_KEY, String(now));
    return memory().getItem(AGAIN_KEY) === String(now);
  } catch {
    return false;
  }
}

/** The page has come to life. */
export function arrived(): void {
  document.documentElement.setAttribute("data-arrived", "");
  notStuck();
}

/** What was waited for is there: whatever was said about it not arriving is taken back. */
export function notStuck(): void {
  document.documentElement.removeAttribute("data-stuck");
}

/** Whether an error of the page is about a script that was not there when it was needed. */
export function isLostScript(error: unknown): boolean {
  if (!(error instanceof Error)) return false;
  return error.name === "ChunkLoadError" || /(loading|load) (css )?chunk|dynamically imported module|importing a module script failed/i.test(error.message);
}

/**
 * The watch, for the head of every page. It follows mayLoadAgain and arrived above, written out
 * because it has to work when nothing else does. A first screen that says what it waits for
 * (data-working) is not its business: there the page is alive, and what it waits for is the server.
 */
export const ARRIVAL_SCRIPT = `try{(function(){var d=document.documentElement,w=0;function a(){return d.hasAttribute("data-arrived")}function v(q){var e=document.querySelectorAll(q),i;for(i=0;i<e.length;i++)if(e[i].getClientRects().length)return!0;return!1}function b(){return a()?v(".splash:not([data-working])"):!!document.querySelector(".splash,.landing")}function m(){try{var k=${JSON.stringify(AGAIN_KEY)},b=Number(sessionStorage.getItem(k))||0,n=Date.now();if(n>=b&&n-b<${AGAIN_AFTER})return!1;sessionStorage.setItem(k,String(n));return sessionStorage.getItem(k)===String(n)}catch(e){return!1}}function s(){b()&&d.setAttribute("data-stuck","")}function f(){w=0;if(b()){if(!d.hasAttribute("data-old")&&navigator.onLine!==!1&&m())location.reload();else s()}else if(a()&&v(".splash"))w=setTimeout(f,${MOMENT})}addEventListener("error",function(e){var t=e.target;if(!a()&&e.error instanceof SyntaxError&&/\\/_next\\//.test(e.filename||"")){d.setAttribute("data-old","");s()}else if(!w&&t&&t.tagName==="SCRIPT"&&t.src)w=setTimeout(f,${MOMENT})},!0);addEventListener("click",function(e){var t=e.target;if(t&&t.closest&&t.closest("[data-again]"))location.reload()});addEventListener("online",function(){if(d.hasAttribute("data-stuck"))location.reload()});setTimeout(s,${PATIENCE})})()}catch(e){}`;
