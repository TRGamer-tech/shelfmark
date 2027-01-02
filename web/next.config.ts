import type { NextConfig } from "next";

/** For every answer of the site. */
const SAFE = [
  // A file is what the site says it is, whatever it looks like to the browser.
  { key: "X-Content-Type-Options", value: "nosniff" },
  // Nobody else shows the site inside of theirs, the sign-in page least of all.
  { key: "X-Frame-Options", value: "SAMEORIGIN" },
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
  headers: async () => [
    { source: "/:path*", headers: SAFE },
    { source: "/shelf/:path*", headers: PICTURES },
    { source: "/library/:path*", headers: PICTURES },
    { source: "/fonts/:path*", headers: LETTERS },
  ],
  // The development server would otherwise write a notes file for coding tools into the project.
  agentRules: false,
  // Lets the development server be opened by address as well as by name.
  allowedDevOrigins: ["127.0.0.1"],
};

export default config;
