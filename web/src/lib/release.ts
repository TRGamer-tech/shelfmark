// The newest build of the Android app, as the releases of the project on GitHub have it.
//
// The releases before 2.0.0 are marked as pre-releases, and GitHub's own "latest release"
// leaves those out, so the list is asked for and the newest one that carries an app is
// picked here. The bundle for Google Play that lies beside the app is not one.

export const REPOSITORY = "https://github.com/TRGamer-tech/shelfmark";
/** Where to send people when GitHub cannot be asked: the page that lists every release. */
export const RELEASES_PAGE = `${REPOSITORY}/releases`;
/** The oldest Android the app runs on: minSdk 26 in app/build.gradle.kts. */
export const MIN_ANDROID = "8";

const DOWNLOADS = `${REPOSITORY}/releases/download/`;
const LIST_PATH = "/repos/TRGamer-tech/shelfmark/releases?per_page=5";

export interface Release {
  /** "1.3.0" */
  version: string;
  /** Name of the file, e.g. "Shelfmark-2.0.0.apk". */
  file: string;
  /** Size of the file in bytes. Zero when GitHub did not say. */
  size: number;
  /** Where the file is fetched from. */
  url: string;
  /** The page of the release, with its notes. */
  page: string;
  /** When it was published, as GitHub writes it ("2026-11-23T14:54:48Z"), or "". */
  publishedAt: string;
}

const text = (value: unknown): string => (typeof value === "string" ? value : "");
const record = (value: unknown): Record<string, unknown> | null => (typeof value === "object" && value !== null && !Array.isArray(value) ? (value as Record<string, unknown>) : null);

function versionOf(tag: string, file: string): string {
  const fromTag = /^v?(\d+(?:\.\d+)+)/.exec(tag.trim());
  if (fromTag) return fromTag[1];
  return /(\d+(?:\.\d+)+)/.exec(file)?.[1] ?? "";
}

/**
 * Picks the newest release that is not a draft and carries an .apk. Null when the answer
 * is no list of releases, or none of them has an app in it.
 *
 * Only a file from the project's own releases is accepted. This address ends up in a
 * redirect, and whatever answers in GitHub's place must not be able to send people elsewhere.
 */
export function pickRelease(answer: unknown): Release | null {
  if (!Array.isArray(answer)) return null;
  const found: Release[] = [];
  for (const entry of answer) {
    const release = record(entry);
    if (!release || release.draft === true || !Array.isArray(release.assets)) continue;
    for (const item of release.assets) {
      const asset = record(item);
      const file = text(asset?.name);
      const url = text(asset?.browser_download_url);
      if (!asset || !file.toLowerCase().endsWith(".apk") || !url.startsWith(DOWNLOADS)) continue;
      const page = text(release.html_url);
      found.push({
        version: versionOf(text(release.tag_name), file),
        file,
        size: typeof asset.size === "number" && asset.size > 0 ? asset.size : 0,
        url,
        page: page.startsWith(`${REPOSITORY}/`) ? page : RELEASES_PAGE,
        publishedAt: text(release.published_at) || text(release.created_at),
      });
      break;
    }
  }
  if (found.length === 0) return null;
  // GitHub lists the newest first. Sorting by the date as well does not rely on that.
  const time = (release: Release) => Date.parse(release.publishedAt) || 0;
  return found.reduce((newest, release) => (time(release) > time(newest) ? release : newest));
}

/** "61 MB", in the megabytes a phone shows for a download. Empty when the size is not known. */
export function sizeLabel(bytes: number): string {
  if (!(bytes > 0)) return "";
  const megabytes = bytes / 1_000_000;
  return megabytes >= 10 ? `${Math.round(megabytes)} MB` : `${megabytes.toFixed(1)} MB`;
}

/** The address of the list of releases. The base can be changed so that a test can answer in GitHub's place. */
export function releaseListAddress(base: string | undefined): string {
  const root = (base ?? "").trim().replace(/\/+$/, "") || "https://api.github.com";
  return root + LIST_PATH;
}

// The last good answer this server process got. It is only a net for the minutes in which
// GitHub does not answer or has had enough of being asked, never a reason not to ask:
// how fresh the answer is, is decided in one place, the cache of the request below, which
// the page and the download link share. Two memories would let the page name a version
// while the link still hands out the one before.
let remembered: Release | null = null;
/** How long one answer of GitHub is good for, in seconds. */
const FRESH_SECONDS = 300;

/**
 * Asks GitHub for the newest release. Never throws: when GitHub cannot be asked, the
 * last good answer is given, and null when there never was one. The page then speaks
 * without a version number and the download leads to the list of releases.
 */
export async function newestRelease(): Promise<Release | null> {
  try {
    const response = await fetch(releaseListAddress(process.env.SHELFMARK_GITHUB_API), {
      headers: { Accept: "application/vnd.github+json" },
      // Kept by the server for five minutes, for every page and route that asks.
      next: { revalidate: FRESH_SECONDS },
      signal: AbortSignal.timeout(5000),
    } as RequestInit);
    if (!response.ok) throw new Error(`GitHub answered ${response.status}`);
    const release = pickRelease(await response.json());
    if (release) remembered = release;
    return release ?? remembered;
  } catch {
    return remembered;
  }
}

/** For tests: forget what was learned. */
export function forgetRelease(): void {
  remembered = null;
}
