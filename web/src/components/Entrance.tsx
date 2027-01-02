"use client";

// Every page of the site comes in through here. It decides what the page needs, and keeps light for those that need little:
// the front page and the plain pages around it are drawn by the server, and somebody who only reads them does not load the
// library for it. Everything behind the door (the sign-in, the library, its texts) is in Providers.tsx.

import dynamic from "next/dynamic";
import { usePathname } from "next/navigation";
import { Suspense, useEffect, useState, useSyncExternalStore } from "react";
import type { ReactNode } from "react";
import { arrived } from "@/lib/arrival";
import { legalLangOf } from "@/lib/legal";
import { AUTH_KEY, getVisitor, isHome, setVisitor, subscribeVisitor } from "@/lib/visitor";
import { Caught } from "./Caught";
import { Broken } from "./Lost";
import { Splash } from "./Splash";

const open = () => import("./Providers");
// Where the server knows already that it is needed, everywhere but on the front page, the document names its scripts from the
// start, and they come together with the others.
const Providers = dynamic(() => open().then((module) => module.Providers));

/** Whether somebody at this address has to do with what is behind the door: everybody but the readers of a plain page, and of the front page whoever this browser remembers as signed in (lib/visitor.ts). */
const goesIn = (pathname: string) => !legalLangOf(pathname) && (!isHome(pathname) || getVisitor() !== "out");

// It is sent for at once and not only when React has come as far as asking for it: nobody waits longer for their shelf than they have to. On the
// front page this is the first moment to do so, as the server cannot know who will be there.
if (typeof window !== "undefined" && goesIn(window.location.pathname)) void open().catch(() => undefined);

const useVisitor = () => useSyncExternalStore(subscribeVisitor, getVisitor, () => null);

/**
 * The front page as the server drew it. It stays in the document for a visitor and is
 * taken out for somebody who is signed in, whose shelf stands at the same address.
 */
function LandingSlot({ children }: { children: ReactNode }) {
  // The server cannot know who is here, so it draws the page. The browser knows before
  // the first paint, and the stylesheet hides the page until this has caught up.
  if (useVisitor() === "in") return null;
  return <>{children}</>;
}

/**
 * Who is signed in, the language, the theme and the library itself are only known in
 * the browser. So for the pages of the library the server sends a quiet first screen
 * and the real one is drawn once the browser has taken over. The front page is the
 * exception: it is the same for everybody, the server draws all of it, and it is what a
 * visitor sees at the address of the site. The library is fetched there only for somebody
 * who is signed in. The imprint and the privacy notice are drawn by the server as well.
 */
export function Entrance({ children }: { children: ReactNode }) {
  const [mounted, setMounted] = useState(false);
  const pathname = usePathname();
  const home = isHome(pathname);
  const visitor = useVisitor();
  useEffect(() => {
    arrived();
    // Elsewhere nothing waits for it, and what the server drew behind the door is not to be drawn anew before its scripts are there.
    if (home) setMounted(true);
  }, [home]);
  // The door stays open once somebody went through it: whoever signs out at their shelf is shown the front page by what is behind it.
  const [inside, setInside] = useState(!home);
  if (!inside && !legalLangOf(pathname) && (!home || (mounted && visitor !== "out"))) setInside(true);
  // Whoever signs in in another window is signed in here as well. And so is whoever signed in on the next page and went back: many a browser
  // brings this one back as it was left, without running anything of it again.
  useEffect(() => {
    if (!home || inside) return;
    const signedIn = (event: StorageEvent) => {
      if (event.key === AUTH_KEY && event.newValue) setVisitor("in");
    };
    const again = (event: PageTransitionEvent) => {
      try {
        if (event.persisted && window.localStorage.getItem(AUTH_KEY)) setVisitor("in");
      } catch {
        // A browser that keeps nothing has nobody signed in.
      }
    };
    window.addEventListener("storage", signedIn);
    window.addEventListener("pageshow", again);
    return () => {
      window.removeEventListener("storage", signedIn);
      window.removeEventListener("pageshow", again);
    };
  }, [home, inside]);
  // The imprint and the privacy notice are plain pages the server drew. They need no
  // sign-in, no script and no server of their own, and they talk to nobody.
  if (legalLangOf(pathname)) return <>{children}</>;
  return (
    <>
      {home ? <LandingSlot>{children}</LandingSlot> : null}
      {inside ? (
        <Caught instead={(error) => <Broken error={error} />}>
          <Suspense fallback={<Splash home={home} />}>
            <Providers home={home}>{children}</Providers>
          </Suspense>
        </Caught>
      ) : mounted ? null : (
        <Splash home={home} />
      )}
    </>
  );
}
