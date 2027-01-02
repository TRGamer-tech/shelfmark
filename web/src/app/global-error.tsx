"use client";

// The very last net: an error so far up that not even the frame of the site could be drawn (app/layout.tsx). It takes the
// place of the whole document, so it has to do without the stylesheets and brings its few colours along.

import { langHere, useTold } from "@/components/Lost";
import { LOST } from "@/i18n/lost";

const PAPER = { maxWidth: 320, padding: "18px 22px", background: "#fdfaf3", color: "#2b2118", borderRadius: 2, boxShadow: "0 2px 6px rgba(0, 0, 0, 0.35)", textAlign: "center", font: "17px/1.4 Georgia, serif" } as const;
const WORD = { padding: 8, border: 0, background: "none", color: "#8c2b21", font: "inherit", textDecoration: "underline", cursor: "pointer" } as const;

export default function NothingStands({ error }: { error: Error }) {
  const told = useTold(error);
  const lang = langHere();
  return (
    <html lang={lang}>
      <body style={{ margin: 0, minHeight: "100vh", display: "grid", placeItems: "center", background: "#2a1d17" }}>
        <title>Shelfmark</title>
        {told ? (
          <main style={PAPER} role="alert" data-testid="broken">
            <p style={{ margin: "0 0 12px" }}>{LOST[lang].web_broken}</p>
            <button type="button" style={WORD} onClick={() => window.location.reload()} data-testid="lost-again">
              {LOST[lang].web_lost_again}
            </button>{" "}
            <a href="/settings" style={WORD}>
              {LOST[lang].web_broken_settings}
            </a>
          </main>
        ) : null}
      </body>
    </html>
  );
}
