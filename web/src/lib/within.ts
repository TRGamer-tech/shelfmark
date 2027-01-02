/** A limit of time for a question to a server, in milliseconds. Left alone a browser waits for minutes. (Safari 15 has no AbortSignal.timeout.) */
export function within(ms: number): AbortSignal {
  const limit = new AbortController();
  setTimeout(() => limit.abort(), ms);
  return limit.signal;
}
