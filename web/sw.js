const cacheName = "alles-shell-v9";
const shell = ["/", "/app.js", "/app.css", "/brand.ttf", "/inter.ttf", "/icon.svg", "/manifest.webmanifest", "/vendor/leaflet/leaflet.js", "/vendor/leaflet/leaflet.css"];
self.addEventListener("install", event => {
  event.waitUntil(caches.open(cacheName).then(cache => cache.addAll(shell)));
});
self.addEventListener("activate", event => {
  event.waitUntil(caches.keys().then(keys => Promise.all(
    keys.filter(key => key.startsWith("alles-shell-") && key !== cacheName).map(key => caches.delete(key))
  )));
});
self.addEventListener("fetch", event => {
  const url = new URL(event.request.url);
  if (event.request.method !== "GET" || url.origin !== location.origin) return;
  const appPage = ["/home", "/tasks", "/chat", "/admin", "/settings"].includes(url.pathname)
    || /^\/manage\/[^/]+$/.test(url.pathname)
    || /^\/chat\/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(url.pathname);
  if (!shell.includes(url.pathname) && !appPage) return;
  event.respondWith(fetch(event.request).catch(async () => (await caches.open(cacheName)).match(appPage ? "/" : url.pathname)));
});
self.addEventListener("push", event => {
  let payload;
  try { payload = event.data?.json(); } catch { return; }
  if (payload?.type !== "notification" || payload.url === "alles://location") return;
  const actions = (payload.actions ?? []).filter(action => commands.has(action.command)).slice(0, 3);
  event.waitUntil(self.registration.showNotification(payload.title, {
    body: payload.body,
    icon: "/icon.svg",
    tag: payload.tag,
    data: {url: payload.url, actions},
    actions: actions.map(action => ({action: action.id, title: action.title})),
  }));
});

// Notification buttons (see the server's NotificationAction). Commands that
// need the signed-in app open it with the command in the address; app.js runs
// it, because only the page holds the session token.
const commands = new Set(["update_app", "open_url", "run_shortcut", "complete_task"]);
const appPath = url => {
  const link = typeof url === "string" && url.match(/^alles:\/\/([a-z]+)(\/[^?#]*)?/);
  if (!link) return null;
  const [, host, rest = ""] = link;
  if (host === "chat") return `/chat${rest}`;
  if (["tasks", "home", "admin", "settings"].includes(host)) return `/${host}`;
  if (host === "update") return "/?action=update_app";
  return "/";
};
self.addEventListener("notificationclick", event => {
  event.notification.close();
  const {url, actions = []} = event.notification.data ?? {};
  const action = actions.find(item => item.id === event.action);
  let target = appPath(url) ?? "/";
  if (action?.command === "open_url") {
    target = appPath(action.args?.url) ?? (action.args?.url?.startsWith("https://") ? action.args.url : "/");
  } else if (action) {
    const query = new URLSearchParams({action: action.command, ...action.args});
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
