const cacheName = "alles-shell-v8";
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
  event.waitUntil(self.registration.showNotification(payload.title, {
    body: payload.body,
    icon: "/icon.svg",
    tag: payload.tag,
  }));
});
self.addEventListener("notificationclick", event => {
  event.notification.close();
  event.waitUntil(clients.openWindow("/"));
});
