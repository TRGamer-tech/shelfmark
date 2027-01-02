// The colours the page is painted in before anything of it has come to life. They stand apart from the themes themselves
// (components/theme.tsx), because every page of the site carries them, also those that know no theme.

/** The last colours this browser saw, name by name. */
export const PALETTE_KEY = "shelfmark.palette";

/**
 * Runs before the page is painted and puts the remembered colours in place, so that a
 * dark shelf does not open with a white flash. Kept tiny and free of anything that
 * could fail loudly.
 */
export const THEME_SCRIPT = `try{var r=document.documentElement,p=JSON.parse(localStorage.getItem(${JSON.stringify(PALETTE_KEY)})||"null");if(p){for(var k in p)r.style.setProperty(k,p[k])}r.dataset.light=(p?p["color-scheme"]=="dark":matchMedia("(prefers-color-scheme: dark)").matches)?"night":"day"}catch(e){}`;
