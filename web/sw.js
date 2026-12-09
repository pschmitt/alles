// Offline support. The app shell is precached; pages and app code are
// network-first (fresh when online, cached copy within 4 s when not); fonts,
// icons and the map library are cache-first; avatars are served from cache
// and refreshed in the background. API data is cached by the app itself.
const cacheName = "alles-shell-v17";
const avatarCache = "alles-avatars-v1";
const code = ["/", "/crash.js", "/app.js", "/app.css", "/manifest.webmanifest"];
const assets = [
  "/hermes.png", "/brand.ttf", "/inter.ttf", "/icon.svg",
  "/icons/icon-192.png", "/icons/icon-512.png", "/icons/maskable-512.png", "/icons/apple-touch-icon.png",
  "/vendor/markdown-it/markdown-it.min.mjs", "/vendor/leaflet/leaflet.js", "/vendor/leaflet/leaflet.css", "/vendor/hls/hls.min.js",
];
self.addEventListener("install", event => {
  event.waitUntil(caches.open(cacheName).then(cache => cache.addAll([...code, ...assets])));
});
self.addEventListener("activate", event => {
  event.waitUntil((async () => {
    const keep = new Set([cacheName, avatarCache]);
    for (const key of await caches.keys()) {
      if (key.startsWith("alles-") && !keep.has(key)) await caches.delete(key);
    }
    // Control the page that installed us, so it works offline right away.
    await self.clients.claim();
  })());
});
const appPage = path => ["/", "/home", "/tasks", "/chat", "/tv", "/stash", "/admin", "/settings"].includes(path)
  || /^\/tv\/(?:items|downloads|requests)\/[0-9a-f]+$/i.test(path)
  || /^\/stash\/downloads\/\d+$/.test(path)
  || /^\/manage\/[^/]+$/.test(path)
  || /^\/tasks\/[A-Za-z0-9]{1,64}$/.test(path)
  || /^\/chat\/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(path);

// A server error (the proxy's 502 while Alles restarts) counts as offline:
// the cached copy wins, and nobody ever sees the proxy's error page.
async function networkFirst(request, key) {
  const cache = await caches.open(cacheName);
  const network = fetch(request).then(response => {
    if (response.ok) void cache.put(key, response.clone());
    return response;
  });
  const timeout = new Promise(resolve => setTimeout(resolve, 4000));
  let response;
  try {
    response = await Promise.race([network, timeout]);
    if (response && response.status < 500) return response;
  } catch {}
  const cached = await cache.match(key);
  if (cached) return cached;
  // Nothing cached yet (first visit): wait for the network after all.
  response = await network.catch(() => undefined);
  if (response && response.status < 500) return response;
  return key === "/" ? restartingPage() : response ?? Response.error();
}

// Shown only when Alles is unreachable and no copy of the app is cached yet.
const restartingPage = () => new Response(`<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="dark"><title>Alles</title>
<style>
  body { margin: 0; min-height: 100vh; display: grid; place-items: center; background: #0d0d0f; color: #f2f2ee; font: 16px/1.5 system-ui, sans-serif; text-align: center; }
  b { display: block; font-size: 3rem; letter-spacing: -.04em; } b i { color: #c8f031; font-style: normal; }
  p { color: #a0a0a8; margin: .5rem 1rem; }
</style></head>
<body><main><b>alles<i>.</i></b><p>Alles is restarting or can't be reached.</p><p>This page reloads by itself.</p></main>
<script>
  let pause = 2000;
  const probe = () => fetch("/healthz", {cache: "no-store"})
    .then(r => r.ok ? location.reload() : Promise.reject())
    .catch(() => setTimeout(probe, pause = Math.min(pause * 2, 30000)));
  setTimeout(probe, pause);
</script></body></html>`, {status: 503, headers: {"Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store"}});
async function cacheFirst(request, name, refresh) {
  const cache = await caches.open(name);
  const cached = await cache.match(request);
  const network = fetch(request).then(response => {
    if (response.ok) void cache.put(request, response.clone());
    return response;
  });
  if (cached) {
    if (refresh) network.catch(() => {});
    return cached;
  }
  return network;
}

self.addEventListener("fetch", event => {
  const {request} = event;
  const url = new URL(request.url);
  if (request.method !== "GET" || url.origin !== location.origin) return;
  // Only app pages: sign-in (/auth/...) and other navigations go to the network.
  if (appPage(url.pathname) && (request.mode === "navigate" || request.destination === "document")) {
    // Every app page is the same document; the router reads the path.
    event.respondWith(networkFirst(request, "/"));
  } else if (code.includes(url.pathname)) {
    event.respondWith(networkFirst(request, url.pathname));
  } else if (assets.includes(url.pathname)) {
    event.respondWith(cacheFirst(request, cacheName, false));
  } else if (url.pathname.startsWith("/avatars/")) {
    event.respondWith(cacheFirst(request, avatarCache, true));
  }
});
self.addEventListener("push", event => {
  let payload;
  try { payload = event.data?.json(); } catch { return; }
  if (payload?.type !== "notification" || payload.url === "alles://location" || payload.expiresAt <= Date.now()) return;
  const actions = (payload.actions ?? []).filter(action => commands.has(action.command)).slice(0, 3);
  const {silent, sticky, renotify, timeoutSeconds} = payload.options ?? {};
  event.waitUntil((async () => {
    for (const shown of await self.registration.getNotifications()) {
      if (shown.data?.dismissAt && shown.data.dismissAt <= Date.now()) shown.close();
    }
    await self.registration.showNotification(payload.title, {
      body: payload.body,
      icon: "/icon.svg",
      tag: payload.tag,
      silent,
      requireInteraction: sticky,
      renotify: !!(renotify && payload.tag),
      data: {url: payload.url, actions, dismissAt: timeoutSeconds ? Date.now() + timeoutSeconds * 1000 : null},
      actions: actions.map(action => ({action: action.id, title: action.title})),
    });
  })());
});

// Notification buttons (see the server's NotificationAction). Commands that
// need the signed-in app open it with the command in the address; app.js runs
// it, because only the page holds the session token.
const commands = new Set(["update_app", "open_url", "run_shortcut", "complete_task"]);
// Keep this mapping in step with app.js for foreground notification clicks.
function appPath(url) {
  const link = typeof url === "string" && url.match(/^alles:\/\/([a-z]+)(\/[a-z0-9/-]+)?\/?(?:[?#].*)?$/i);
  if (!link) return null;
  const [, name, rest = ""] = link;
  const host = name.toLowerCase();
  if (host === "home" || host === "today") return "/";
  if (host === "location") return "/settings";
  if (host === "update") return "/?action=update_app";
  if (["tasks", "chat", "tv"].includes(host)) return `/${host}${rest.replace(/\/$/, "")}`;
  if (["admin", "settings"].includes(host)) return `/${host}`;
  return "/";
}

self.addEventListener("notificationclick", event => {
  event.notification.close();
  const {url, actions = [], dismissAt} = event.notification.data ?? {};
  if (dismissAt && dismissAt <= Date.now()) return;
  const action = actions.find(item => item.id === event.action);
  let target = appPath(url) ?? (url?.startsWith("https://") ? url : "/");
  if (action?.command === "open_url") {
    target = appPath(action.args?.url) ?? (action.args?.url?.startsWith("https://") ? action.args.url : "/");
  } else if (action) {
    const query = new URLSearchParams({...action.args, action: action.command});
    target = `/?${query}`;
  }
  event.waitUntil((async () => {
    if (action?.command === "update_app") await self.registration.update().catch(() => {});
    return clients.openWindow(target);
  })());
});
self.addEventListener("message", event => {
  if (event.data === "skip-waiting") self.skipWaiting();
});
