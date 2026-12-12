// SPDX-License-Identifier: GPL-3.0-or-later
// Waiting page Worker: runs on the heating page's route and passes every request to the origin (the tunnel to the
// Pi) unchanged. Only when a page load (a navigation) gets an "origin down" answer (the app restarts, cloudflared
// is down) it shows a small page that says the heating page is restarting and reloads itself every 10 s, instead of
// Cloudflare's error page. Vaadin's own requests (UIDL, heartbeat, push, WebSocket upgrades) are never touched: the
// Vaadin client handles a lost server itself.
// Access runs before this Worker, so only people who passed Access (or a bypass path) ever see the page.

// 502 from cloudflared when nothing listens on 127.0.0.1:8095; 52x from Cloudflare; 530 (error 1033) without a tunnel.
const DOWN = new Set([502, 503, 504, 520, 521, 522, 523, 524, 525, 526, 527, 530]);
const RETRY = 10; // seconds

export const PAGE = `<!doctype html>
<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<meta name="color-scheme" content="light dark" />
<meta name="robots" content="noindex" />
<meta http-equiv="refresh" content="${RETRY}" />
<title>Our heating · Back in a minute</title>
<style>
  :root { --canvas: #f6efe4; --ink: #2a1f17; --muted: #3f3127; --warm: #c2410c; }
  @media (prefers-color-scheme: dark) { :root { --canvas: #1a130e; --ink: #f4ebdf; --muted: #cdbcaa; --warm: #f59e0b; } }
  html, body { margin: 0; }
  body {
    min-height: 100vh; display: flex; align-items: center; justify-content: center; padding: 24px;
    box-sizing: border-box; background: var(--canvas); color: var(--ink); line-height: 1.5; text-align: center;
    font-family: system-ui, -apple-system, "Segoe UI", Roboto, "Helvetica Neue", sans-serif;
  }
  main { max-width: 32rem; }
  h1 {
    margin: 0 0 12px; font-weight: 400; font-size: clamp(2rem, 8vw, 3rem); line-height: 1.1;
    font-family: "Iowan Old Style", "Palatino Linotype", Palatino, "Book Antiqua", Georgia, serif;
  }
  p { margin: 0 0 12px; color: var(--muted); font-size: 1.05rem; }
  a { color: var(--warm); font-weight: 600; }
</style>
</head>
<body>
<main>
  <h1>Back in a minute</h1>
  <p>The heating page is restarting. The heating itself keeps running as usual.</p>
  <p>This page tries again every ${RETRY} seconds and opens the heating page as soon as it is back.</p>
  <p><a href="">Try again now</a></p>
</main>
</body>
</html>
`;

/** A page load in the browser's address bar or from a link, not a script's request or a WebSocket. */
export function isNavigation(request: Request): boolean {
  if (request.method !== 'GET' || request.headers.has('upgrade')) return false;
  const mode = request.headers.get('sec-fetch-mode');
  // browsers without Fetch Metadata: a request that asks for HTML
  return mode ? mode === 'navigate' : (request.headers.get('accept') ?? '').includes('text/html');
}

const waiting = (): Response =>
  new Response(PAGE, {
    status: 503,
    headers: {
      'content-type': 'text/html; charset=utf-8',
      'retry-after': String(RETRY),
      'cache-control': 'no-store',
      'x-content-type-options': 'nosniff',
    },
  });

export default {
  async fetch(request: Request): Promise<Response> {
    if (!isNavigation(request)) return fetch(request);
    let response: Response;
    try {
      response = await fetch(request);
    } catch {
      return waiting();
    }
    return DOWN.has(response.status) ? waiting() : response;
  },
};
