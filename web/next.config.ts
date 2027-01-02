import type { NextConfig } from "next";

const config: NextConfig = {
  // The end to end tests build the site more than once, each into a folder of its own.
  distDir: process.env.SHELFMARK_DIST_DIR || ".next",
  reactStrictMode: true,
  poweredByHeader: false,
  // The development server would otherwise write a notes file for coding tools into the project.
  agentRules: false,
  // Lets the development server be opened by address as well as by name.
  allowedDevOrigins: ["127.0.0.1"],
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
