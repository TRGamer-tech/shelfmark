/**
 * Hands words on to somebody: to the apps of the device, where the browser can do that, otherwise onto the clipboard.
 * "copied" is worth a word, the other apps speak for themselves. Null when nothing came of it.
 */
export async function handOn(text: string): Promise<"shared" | "copied" | null> {
  if (typeof navigator.share === "function") {
    try {
      await navigator.share({ text });
      return "shared";
    } catch (error) {
      // The reader thought better of it. Whatever else went wrong, the clipboard is still there.
      if (error instanceof DOMException && error.name === "AbortError") return null;
    }
  }
  try {
    await navigator.clipboard.writeText(text);
    return "copied";
  } catch {
    return null;
  }
}
