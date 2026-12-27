// Whether the search shows books that are meant for adults (lib/catalogue/adult.ts). In the app it is
// Settings.adultBooks.
//
// It is said by whoever sits in front of this browser, so it is kept here, for each account by itself. It
// never travels with the library to another device, and signing out takes it back.

export const adultsKey = (userId: string) => `shelfmark.adults.${userId}`;

const watching = new Set<() => void>();

/** Nobody has said so unless this browser remembers it. */
export function adultsWanted(userId: string | undefined): boolean {
  if (!userId) return false;
  try {
    return window.localStorage.getItem(adultsKey(userId)) === "18";
  } catch {
    return false;
  }
}

export function wantAdults(userId: string, wanted: boolean): void {
  try {
    if (wanted) window.localStorage.setItem(adultsKey(userId), "18");
    else window.localStorage.removeItem(adultsKey(userId));
  } catch {
    // A browser that keeps nothing goes on leaving them out.
  }
  watching.forEach((tell) => tell());
}

/** Calls [tell] whenever it changes, in this window or in another one. */
export function watchAdults(tell: () => void): () => void {
  watching.add(tell);
  window.addEventListener("storage", tell);
  return () => {
    watching.delete(tell);
    window.removeEventListener("storage", tell);
  };
}
