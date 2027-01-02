import type { NextConfig } from "next";

/** For every answer of the site. */
const SAFE = [
  // A file is what the site says it is, whatever it looks like to the browser.
  { key: "X-Content-Type-Options", value: "nosniff" },
  // Nobody else shows the site inside of theirs, the sign-in page least of all.
  { key: "X-Frame-Options", value: "SAMEORIGIN" },
  // The same for browsers that know it better, and three doors nothing here goes through: no program of a plugin, no other base for the
  // links of a page, and no form that sends what is typed elsewhere. Of scripts, styles and connections it says nothing.
  { key: "Content-Security-Policy", value: "object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'self'" },
  // Other sites learn that somebody came from here, but not from which book.
  { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
  // The site asks for none of these. A photo for a cover comes from the file chooser, which needs no leave.
  { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=(), payment=(), usb=()" },
];

/**
 * The pictures of the shelf and the letters. Left alone they go out as "ask every time", and a shelf has some thirty of
 * them: each costs a way to the server and back before it may be drawn, on every visit. They keep their names when
 * they change, so a browser looks again after a day, and shows what it has while it does.
 */
const PICTURES = [{ key: "Cache-Control", value: "public, max-age=86400, stale-while-revalidate=2592000" }];
const LETTERS = [{ key: "Cache-Control", value: "public, max-age=31536000" }];

const config: NextConfig = {
  // The end to end tests build the site more than once, each into a folder of its own.
  distDir: process.env.SHELFMARK_DIST_DIR || ".next",
  reactStrictMode: true,
  poweredByHeader: false,
  // The development server would otherwise write a notes file for coding tools into the project.
  agentRules: false,
  // Lets the development server be opened by address as well as by name.
  allowedDevOrigins: ["127.0.0.1"],
  headers: async () => [
    { source: "/:path*", headers: SAFE },
    { source: "/shelf/:path*", headers: PICTURES },
    { source: "/library/:path*", headers: PICTURES },
    { source: "/fonts/:path*", headers: LETTERS },
  ],
  experimental: {
    // A page that cannot be fetched because there is no connection is waited for. Otherwise the browser would open its own page
    // about that, and the library that is open here, with everything typed in, would be gone.
    useOffline: true,
    // The pages of the library are empty frames, the same for everybody for as long as this build is online. So the ones that were
    // fetched ahead are kept for a day instead of five minutes, and all tabs of the card index open without a connection.
    staleTimes: { static: 86_400 },
  },
};

export default config;
