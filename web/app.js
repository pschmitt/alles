const $ = selector => document.querySelector(selector);
const node = (tag, text, className) => {
  const result = document.createElement(tag);
  if (text != null) result.textContent = text;
  if (className) result.className = className;
  return result;
};
const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");

/* ---------- Icons: 24px stroke glyphs ---------- */
const icons = {
  sun: "M8 12a4 4 0 1 0 8 0a4 4 0 1 0-8 0M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41",
  home: "M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z",
  tasks: "M21 12a9 9 0 1 1-18 0a9 9 0 0 1 18 0zm-12.5 0 2.5 2.5 5-5",
  chat: "M21 12a8 8 0 0 1-11.6 7.1L4 20.5l1.4-4.9A8 8 0 1 1 21 12z",
  shield: "M12 3 4.5 6v5.5c0 4.6 3.2 8.3 7.5 9.5 4.3-1.2 7.5-4.9 7.5-9.5V6z",
  moon: "M20.5 14.5A8.5 8.5 0 0 1 9.5 3.5a8.5 8.5 0 1 0 11 11z",
  bulb: "M9 18h6M10 21h4M12 3a6 6 0 0 0-3.6 10.8c.6.5 1 1.2 1 2v.2h5.2v-.2c0-.8.4-1.5 1-2A6 6 0 0 0 12 3z",
  coffee: "M4 8h13v5a6 6 0 0 1-6 6h-1a6 6 0 0 1-6-6zM17 9h1.5a2.5 2.5 0 0 1 0 5H17M8 2.5V5M12 2.5V5",
  cart: "M3 4h2l2.4 10.2a1 1 0 0 0 1 .8h8.9a1 1 0 0 0 1-.8L20 7H6M9 19.5a1 1 0 1 0 2 0a1 1 0 1 0-2 0M16 19.5a1 1 0 1 0 2 0a1 1 0 1 0-2 0",
  thermometer: "M14 14.8V5a2 2 0 0 0-4 0v9.8a4 4 0 1 0 4 0z",
  snow: "M12 2v20M4.5 7.5l15 9M19.5 7.5l-15 9M9 3.5 12 6l3-2.5M9 20.5l3-2.5 3 2.5",
  lock: "M6 11h12a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-8a1 1 0 0 1 1-1zM8 11V7a4 4 0 0 1 8 0v4",
  music: "M9 18V5l11-2v13M6 18a3 3 0 1 0 6 0a3 3 0 1 0-6 0M14 16a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
  bolt: "M13 2 4 14h7l-1 8 9-12h-7z",
  bell: "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10.3 21a1.9 1.9 0 0 0 3.4 0",
  bellOff: "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10.3 21a1.9 1.9 0 0 0 3.4 0M3 3l18 18",
  logout: "M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9",
  plus: "M12 5v14M5 12h14",
  send: "M12 19V5M5 12l7-7 7 7",
  trash: "M3 6h18M8 6V4h8v2M6 6l1 14a1 1 0 0 0 1 1h8a1 1 0 0 0 1-1l1-14",
  check: "M5 12.5 10 17.5 19 7",
  pin: "M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21zM9.5 9.5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0-5 0",
  back: "M15 18l-6-6 6-6",
  crosshair: "M4 12a8 8 0 1 0 16 0a8 8 0 1 0-16 0M12 2v4M12 18v4M2 12h4M18 12h4",
  cloud: "M7 18a4.5 4.5 0 0 1-.5-9A6 6 0 0 1 18 8.5a4.75 4.75 0 0 1-.5 9.5z",
  users: "M16 20v-1.5a3.5 3.5 0 0 0-3.5-3.5h-5A3.5 3.5 0 0 0 4 18.5V20M6.5 8a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0M20 20v-1.5a3.5 3.5 0 0 0-2.5-3.35M15.5 4.6a3.5 3.5 0 0 1 0 6.8",
  clock: "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0M12 7v5l3 2",
  repeat: "M17 2l3 3-3 3M4 11V9a4 4 0 0 1 4-4h12M7 22l-3-3 3-3M20 13v2a4 4 0 0 1-4 4H4",
  alert: "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0M12 8v5M12 16.5v.01",
  collapse: "M11 17l-5-5 5-5M18 17l-5-5 5-5",
  sparkle: "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 16l.7 2.3L22 19l-2.3.7L19 22l-.7-2.3L16 19l2.3-.7z",
};
const iconAliases = {light: "bulb", heating: "thermometer", ac: "snow", temperature: "thermometer"};
const svgNs = "http://www.w3.org/2000/svg";
function icon(name) {
  const svg = document.createElementNS(svgNs, "svg");
  svg.setAttribute("viewBox", "0 0 24 24");
  svg.setAttribute("class", "icon");
  svg.setAttribute("aria-hidden", "true");
  const path = document.createElementNS(svgNs, "path");
  path.setAttribute("d", icons[iconAliases[name] ?? name] ?? icons.bolt);
  svg.append(path);
  return svg;
}

/* ---------- Small helpers ---------- */
const button = (label, action, className = "button", iconName) => {
  const result = node("button", null, className);
  result.type = "button";
  if (iconName) result.append(icon(iconName));
  if (label) result.append(document.createTextNode(label));
  result.onclick = event => run(() => action(event), result);
  return result;
};
const iconButton = (name, label, action, className = "icon-button") => {
  const result = node("button", null, className);
  result.type = "button";
  result.setAttribute("aria-label", label);
  result.title = label;
  result.append(icon(name));
  result.onclick = event => run(() => action(event), result);
  return result;
};
const sectionTitle = (text, count) => {
  const heading = node("h2", text, "section-title");
  if (count != null) heading.append(node("span", String(count), "count"));
  return heading;
};
const empty = (iconName, title, text) => {
  const box = node("div", null, "empty");
  box.append(icon(iconName), node("strong", title));
  if (text) box.append(node("span", text));
  return box;
};
const initials = name => (name || "?").trim().split(/\s+/).slice(0, 2).map(part => part[0]).join("").toUpperCase();
// Initials, swapped for the Gravatar photo once it loads (404 keeps the initials).
function face(element, name, url) {
  element.textContent = initials(name);
  if (!url) return element;
  const image = new Image();
  image.alt = "";
  image.decoding = "async";
  image.referrerPolicy = "no-referrer";
  image.onload = () => { element.replaceChildren(image); element.classList.add("has-photo"); };
  image.src = url;
  return element;
}
const ago = timestamp => {
  if (!timestamp) return "never";
  const minutes = Math.floor((Date.now() - timestamp) / 60000);
  if (minutes < 1) return "just now";
  if (minutes < 60) return `${minutes} min ago`;
  if (minutes < 1440) return `${Math.floor(minutes / 60)} h ago`;
  return `${Math.floor(minutes / 1440)} d ago`;
};
const shortDate = timestamp => {
  const date = new Date(timestamp);
  const today = new Date();
  if (date.toDateString() === today.toDateString()) return date.toLocaleTimeString([], {hour: "2-digit", minute: "2-digit"});
  return date.toLocaleDateString([], {day: "numeric", month: "short"});
};

/* ---------- Toasts ---------- */
function toast(message, tone = "success") {
  if (!message) return;
  const region = $("#toasts");
  const item = node("div", null, "toast");
  item.dataset.tone = tone;
  item.append(icon(tone === "error" ? "alert" : tone === "info" ? "bell" : "check"), node("span", message));
  region.append(item);
  while (region.children.length > 3) region.firstElementChild.remove();
  setTimeout(() => {
    item.classList.add("leaving");
    item.addEventListener("animationend", () => item.remove(), {once: true});
    setTimeout(() => item.remove(), 600);
  }, tone === "error" ? 6000 : 3200);
}
const run = async (action, control) => {
  if (control) control.disabled = true;
  try {
    await action();
  } catch (error) {
    toast(error.message || "Something went wrong.", "error");
  } finally {
    if (control) control.disabled = false;
  }
};

const confirmDialog = (title, body, action) => new Promise(resolve => {
  const dialog = $("#confirm");
  dialog.querySelector(".confirm-title").textContent = title;
  dialog.querySelector(".confirm-body").textContent = body;
  dialog.querySelector("[value=ok]").textContent = action;
  dialog.returnValue = "";
  dialog.addEventListener("close", () => resolve(dialog.returnValue === "ok"), {once: true});
  dialog.showModal();
});

/* ---------- State ---------- */
const store = window.localStorage;
const session = window.sessionStorage;
const authKey = "alles.session";
let token = session.getItem(authKey);
let snapshot, username, view, conversation, eventController;
let fetchedAt = 0;
let liveConnected = false;
let firstToday = true;
let composingChat = false;
let selectedRecipient;
const views = {"/": "today", "/home": "home", "/tasks": "tasks", "/chat": "chat", "/admin": "admin"};
const conversationPath = /^\/chat\/([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})$/i;

function readRoute(path) {
  const chat = typeof path === "string" && path.match(conversationPath);
  if (chat) return {path, view: "chat", conversation: chat[1]};
  return Object.hasOwn(views, path) ? {path, view: views[path]} : {path: "/", view: "today"};
}

function setRoute(path, replace = false) {
  const route = readRoute(path);
  if (location.pathname !== route.path || location.hash) {
    history[replace ? "replaceState" : "pushState"](null, "", route.path);
  }
  view = route.view;
  conversation = route.conversation;
}

if (location.pathname === "/" && location.hash === "#admin") setRoute("/admin", true);
let flushing = false;
let chatActive = false;
let recipients = [];
let recipientsLoaded = false;
let renderedView;
let sentRequests = [];
const worker = navigator.serviceWorker?.register("/sw.js").catch(() => null);
const read = (key, fallback) => {
  try { return JSON.parse(store.getItem(key)) ?? fallback; } catch { return fallback; }
};
const key = name => `alles.${username}.${name}`;
const write = (name, value) => store.setItem(key(name), JSON.stringify(value));
const outbox = () => read(key("outbox"), []);

async function api(path, {method = "GET", body, signal} = {}) {
  const headers = token ? {Authorization: `Bearer ${token}`} : {};
  if (body !== undefined) headers["Content-Type"] = "application/json";
  const response = await fetch(`/api/v1${path}`, {
    method, headers, signal, cache: "no-store", body: body === undefined ? undefined : JSON.stringify(body)
  });
  if (!response.ok) {
    const detail = await response.json().catch(() => ({}));
    throw Object.assign(new Error(detail.message || `Request failed (${response.status})`), {status: response.status});
  }
  return response;
}
const json = async (path, options) => (await api(path, options)).json();
const base64url = bytes => btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

/* ---------- Sign-in ---------- */
async function signIn() {
  const verifier = base64url(crypto.getRandomValues(new Uint8Array(32)));
  const state = crypto.randomUUID();
  session.setItem("alles.pkce", JSON.stringify({verifier, state, returnPath: readRoute(location.pathname).path}));
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier));
  location.assign(`/auth/login?${new URLSearchParams({
    redirect_uri: location.origin + "/", state, code_challenge: base64url(new Uint8Array(digest)),
  })}`);
}

async function finishSignIn() {
  const query = new URLSearchParams(location.hash.slice(1));
  if (!query.has("code") && !query.has("error")) return;
  const saved = JSON.parse(session.getItem("alles.pkce") ?? "null");
  session.removeItem("alles.pkce");
  setRoute(saved?.state === query.get("state") ? saved.returnPath : "/", true);
  if (!saved || query.get("state") !== saved.state || query.has("error")) {
    toast("Sign-in failed. Try signing in again.", "error");
    return;
  }
  const result = await json("/auth/token", {
    method: "POST", body: {code: query.get("code"), codeVerifier: saved.verifier, deviceName: "Alles Web"}
  });
  token = result.token;
  session.setItem(authKey, token);
  session.setItem("alles.user", result.user.username);
}

function showAccount(signedIn) {
  $("#login").hidden = signedIn;
  $("#app").hidden = !signedIn;
  if (signedIn) requestAnimationFrame(() => placeIndicator(true));
}
function forgetAccount() {
  eventController?.abort();
  liveConnected = false;
  if (username) {
    for (const name of ["snapshot", "outbox", "conversations", "recipient"]) store.removeItem(key(name));
    for (const name of Object.keys(store)) if (name.startsWith(key("chat."))) store.removeItem(name);
  }
  session.removeItem(authKey);
  session.removeItem("alles.user");
  token = username = snapshot = conversation = undefined;
  recipients = [];
  recipientsLoaded = false;
  sentRequests = [];
  disposeLocationMaps($("#view"));
  $("#view").replaceChildren();
  $("#account-menu").hidePopover?.();
  showAccount(false);
}

/* ---------- Sync status ---------- */
function updateSync() {
  const pill = $("#sync");
  if (!pill) return;
  const pending = username ? outbox().length : 0;
  const online = navigator.onLine;
  let state, text;
  if (!online && pending) [state, text] = ["offline", `Offline · ${pending} queued`];
  else if (!online) [state, text] = ["offline", `Offline · ${ago(fetchedAt)}`];
  else if (pending) [state, text] = ["pending", `Syncing ${pending}…`];
  else if (liveConnected) [state, text] = ["live", fetchedAt ? `Synced ${ago(fetchedAt)}` : "Live"];
  else [state, text] = ["idle", fetchedAt ? `Updated ${ago(fetchedAt)}` : "Connecting…"];
  pill.dataset.state = state;
  pill.querySelector(".sync-text").textContent = text;
}
setInterval(updateSync, 30000);

function updateAccount() {
  const user = snapshot?.user;
  const name = user?.displayName || username || "";
  const account = $("#account");
  if (account.dataset.face !== `${name}|${user?.avatar ?? ""}`) {
    account.dataset.face = `${name}|${user?.avatar ?? ""}`;
    account.classList.remove("has-photo");
    face(account, name, user?.avatar);
  }
  $("#account-name").textContent = name;
  $("#account-user").textContent = user ? `@${user.username}` : "";
}
function setNotificationLabel(enabled) {
  const item = $("#notifications");
  item.replaceChildren(icon(enabled ? "bellOff" : "bell"), document.createTextNode(enabled ? "Turn off notifications" : "Turn on notifications"));
}

async function refresh(redraw = true) {
  snapshot = await json("/snapshot");
  if (snapshot.user.username !== username) throw new Error("The signed-in account changed.");
  fetchedAt = Date.now();
  write("snapshot", snapshot);
  updateAccount();
  updateSync();
  if (redraw && view !== "chat" && view !== "admin") render();
}

/* ---------- Outbox ---------- */
function describe(action) {
  if (action.kind === "run_shortcut") {
    const shortcut = snapshot?.shortcuts.find(item => item.id === action.params.shortcutId);
    return shortcut ? `${shortcut.title}: done` : "Shortcut ran";
  }
  if (action.kind === "task_close") return "Task completed";
  if (action.kind === "task_add") return "Task added";
  return "Done";
}
function enqueue(kind, params) {
  const queue = outbox();
  queue.push({id: crypto.randomUUID(), createdAt: Date.now(), kind, params});
  write("outbox", queue);
  updateSync();
  void flush();
}
async function flush() {
  if (flushing || !token || !username) return;
  flushing = true;
  try {
    while (token) {
      const [action] = outbox();
      if (!action) break;
      let failure;
      try {
        const result = await json("/actions", {method: "POST", body: action});
        if (result.status !== "done") failure = result.error || `Action ${result.status}.`;
      } catch (error) {
        if (!error.status || error.status === 429 || error.status >= 500) {
          toast("Saved. It will sync when the connection returns.", "info");
          break;
        }
        if (error.status === 401) { forgetAccount(); break; }
        failure = error.message;
      }
      write("outbox", outbox().filter(item => item.id !== action.id));
      updateSync();
      if (failure) toast(failure, "error");
      else toast(describe(action));
      await refresh().catch(() => {});
    }
  } finally {
    flushing = false;
    updateSync();
  }
}

/* ---------- Navigation ---------- */
function decorateNav() {
  for (const link of document.querySelectorAll(".nav a[data-icon]")) {
    const label = node("span", link.textContent.trim(), "label");
    link.replaceChildren(icon(link.dataset.icon), label);
  }
}
function placeIndicator(instant = false) {
  const indicator = $(".nav-indicator");
  const active = document.querySelector('.nav a[aria-current="page"]');
  if (!indicator) return;
  if (!active || !active.offsetWidth) { indicator.classList.remove("ready"); return; }
  indicator.classList.toggle("instant", instant || !indicator.classList.contains("ready"));
  indicator.style.width = `${active.offsetWidth}px`;
  indicator.style.height = `${active.offsetHeight}px`;
  indicator.style.transform = `translate(${active.offsetLeft}px, ${active.offsetTop}px)`;
  indicator.offsetWidth;
  indicator.classList.add("ready");
  requestAnimationFrame(() => indicator.classList.remove("instant"));
}
function markNav() {
  for (const tab of document.querySelectorAll(".nav a[data-view]")) {
    tab.hidden = tab.dataset.view === "admin" && !snapshot?.user.admin;
    if (tab.dataset.view === view) tab.setAttribute("aria-current", "page");
    else tab.removeAttribute("aria-current");
  }
  placeIndicator();
  // The pill nav on phones resizes the active tab; settle the indicator once it has.
  setTimeout(() => placeIndicator(), 320);
}
const navObserver = new ResizeObserver(() => placeIndicator(true));
for (const link of document.querySelectorAll(".nav a[data-view]")) navObserver.observe(link);

function withTransition(update) {
  if (!document.startViewTransition || reducedMotion.matches) return update();
  return document.startViewTransition(update).updateCallbackDone;
}

/* ---------- Views ---------- */
function render() {
  const content = $("#view");
  const focused = content.contains(document.activeElement) && document.activeElement.matches("input, textarea")
    ? {label: document.activeElement.getAttribute("aria-label"), value: document.activeElement.value,
      start: document.activeElement.selectionStart, end: document.activeElement.selectionEnd}
    : null;
  renderView(content);
  if (focused?.label) {
    const field = content.querySelector(`[aria-label="${CSS.escape(focused.label)}"]`);
    if (field) {
      field.value = focused.value;
      field.focus({preventScroll: true});
      field.setSelectionRange(focused.start, focused.end);
    }
  }
}
function renderView(content) {
  markNav();
  renderedView = view;
  if (view === "chat" && snapshot?.user.connectors.hermes && content.querySelector(".chat")) {
    void run(renderChat);
    return;
  }
  disposeLocationMaps(content);
  content.replaceChildren();
  content.classList.remove("first-load");
  if (!snapshot) { content.append(loading()); return; }
  if (view === "today") renderToday(content);
  else if (view === "home") renderHome(content);
  else if (view === "tasks") renderTasks(content);
  else if (view === "chat") {
    if (!snapshot.user.connectors.hermes) {
      content.append(node("h1", "Chat", "page-title"), empty("chat", "Hermes is not connected.", "Ask the server operator to add a Hermes connector for your account."));
    } else void run(renderChat);
  } else if (snapshot.user.admin) renderAdmin();
  else content.append(node("h1", "Admin", "page-title"), empty("shield", "Admin access is off for this account."));
}

function loading() {
  const box = node("div");
  for (const [height, width, top] of [["1.2rem", "12rem", "1.5rem"], ["5.5rem", "70%", ".75rem"], ["1.2rem", "55%", "1.5rem"], ["9rem", "100%", "2.25rem"]]) {
    const bar = node("div", null, "skeleton");
    Object.assign(bar.style, {height, width, marginTop: top});
    box.append(bar);
  }
  return box;
}

const queuedTaskIds = () => new Set(outbox().filter(item => item.kind === "task_close").map(item => item.params.taskId));
const queuedShortcutIds = () => new Set(outbox().filter(item => item.kind === "run_shortcut").map(item => item.params.shortcutId));
const localDay = () => {
  const date = new Date();
  return [date.getFullYear(), date.getMonth() + 1, date.getDate()].map(part => String(part).padStart(2, "0")).join("-");
};
const isOverdue = task => task.due?.date?.slice(0, 10) < localDay();

function renderToday(content) {
  const {briefing, shortcuts, tasks} = snapshot;
  if (firstToday) { content.classList.add("first-load"); firstToday = false; }

  const head = node("header", null, "briefing");
  head.append(node("time", briefing.dateLabel));
  const greeting = node("h1", null, "greeting");
  for (const line of briefing.greeting.split(/,\s+/).map((part, index, all) => index < all.length - 1 ? `${part},` : part)) {
    greeting.append(node("span", line, "line"));
  }
  head.append(greeting);
  if (briefing.summary) head.append(node("p", briefing.summary, "summary"));
  content.append(head);

  const rest = node("div", null, "today-rest");
  const queued = queuedTaskIds();
  const next = briefing.nextTask;
  if (next && !queued.has(next.id)) {
    const card = node("article", null, "next-up");
    const body = node("div", null, "body");
    body.append(node("p", next.time ? `Next up at ${next.time}` : "Next up", "next-up-label"), node("p", next.content, "next-up-content"));
    const done = iconButton("check", "Mark done", async () => {
      card.classList.add("done");
      await new Promise(resolve => setTimeout(resolve, reducedMotion.matches ? 0 : 450));
      enqueue("task_close", {taskId: next.id});
    }, "icon-button check");
    card.append(body, done);
    rest.append(card);
  }

  const tiles = node("div", null, "tiles");
  if (briefing.weather) {
    const {condition, temperature, unit} = briefing.weather;
    tiles.append(tile("div", /sun|clear/i.test(condition) ? "sun" : "cloud", temperature == null ? "—" : `${Math.round(temperature)}${unit ?? "°"}`, condition, "sun"));
  }
  if (snapshot.user.connectors.todoist) {
    const open = tasks.filter(task => !queued.has(task.id));
    const overdue = open.filter(isOverdue).length;
    tiles.append(tile("a", "tasks", String(open.length), overdue ? `${overdue} overdue` : open.length === 1 ? "task due today" : "tasks due today", "sky", "/tasks"));
  }
  if (briefing.people.length) {
    const home = briefing.people.filter(person => person.home).length;
    tiles.append(tile("a", "home", `${home}/${briefing.people.length}`, "people at home", "coral", "/home"));
  }
  if (tiles.children.length) rest.append(tiles);

  const quick = shortcuts.filter(item => item.pinned);
  const quickRow = quick.length ? quick : shortcuts.slice(0, 4);
  if (quickRow.length) {
    rest.append(sectionTitle("Quick actions"));
    const row = node("div", null, "quick");
    const queuedShortcuts = queuedShortcutIds();
    for (const shortcut of quickRow) {
      const chip = button(shortcut.title, () => {
        chip.classList.add("queued");
        enqueue("run_shortcut", {shortcutId: shortcut.id});
      }, "chip-button", shortcut.icon);
      chip.dataset.slot = shortcut.color;
      chip.classList.toggle("queued", queuedShortcuts.has(shortcut.id));
      row.append(chip);
    }
    rest.append(row);
  }

  if (briefing.people.length || briefing.highlights.length) {
    rest.append(sectionTitle("Around the house"));
    if (briefing.people.length) {
      const people = node("div", null, "people");
      for (const person of briefing.people) {
        const chip = node("span", null, `person${person.home ? " home" : ""}`);
        chip.append(node("span", initials(person.name), "initial"), node("span", person.name), node("small", person.home ? "home" : "away"));
        people.append(chip);
      }
      rest.append(people);
    }
    if (briefing.highlights.length) {
      const grid = node("div", null, "highlights");
      if (briefing.people.length) grid.style.marginTop = ".75rem";
      for (const item of briefing.highlights) {
        const row = node("div", null, "highlight");
        const text = node("div");
        text.append(node("div", item.label, "label"), node("div", item.value, "value"));
        row.append(icon(item.icon || "bolt"), text);
        grid.append(row);
      }
      rest.append(grid);
    }
  }
  content.append(rest);
}

function tile(tag, iconName, value, label, slot, href) {
  const result = node(tag, null, "tile");
  result.dataset.slot = slot;
  if (href) { result.href = href; result.dataset.route = ""; }
  const text = node("div");
  text.append(node("div", value, "tile-value"), node("div", label, "tile-label"));
  result.append(icon(iconName), text);
  return result;
}

const onStates = new Set(["on", "open", "playing", "home", "unlocked", "heat", "cool", "auto"]);
function renderHome(content) {
  content.append(node("h1", "Home", "page-title"));
  if (!snapshot.shortcuts.length) {
    content.append(empty("home", "No shortcuts yet.", "Add [[shortcuts]] to the server configuration to control your home from here."));
    return;
  }
  const grid = node("div", null, "shortcuts");
  const queued = queuedShortcutIds();
  for (const shortcut of snapshot.shortcuts) {
    const tileButton = node("button", null, "shortcut");
    tileButton.type = "button";
    tileButton.dataset.slot = shortcut.color;
    const glyph = node("span", null, "glyph");
    glyph.append(icon(shortcut.icon));
    const text = node("span");
    text.append(node("span", shortcut.title, "title"));
    if (shortcut.subtitle) text.append(node("span", shortcut.subtitle, "subtitle"));
    tileButton.append(glyph, text);
    if (shortcut.state?.state) {
      const value = [shortcut.state.state, shortcut.state.unit].filter(Boolean).join(" ");
      tileButton.append(node("span", value, "state"));
      tileButton.dataset.on = String(onStates.has(shortcut.state.state));
    }
    if (queued.has(shortcut.id)) {
      tileButton.classList.add("queued");
      tileButton.append(node("span", null, "spinner"));
    }
    tileButton.setAttribute("aria-label", [shortcut.title, shortcut.subtitle, shortcut.state?.state].filter(Boolean).join(", "));
    tileButton.onclick = event => {
      const box = tileButton.getBoundingClientRect();
      const x = event.clientX ? event.clientX - box.left : box.width / 2;
      const y = event.clientY ? event.clientY - box.top : box.height / 2;
      tileButton.style.setProperty("--x", `${x}px`);
      tileButton.style.setProperty("--y", `${y}px`);
      tileButton.classList.remove("fired");
      tileButton.offsetWidth;
      tileButton.classList.add("fired", "queued");
      if (!tileButton.querySelector(".spinner")) tileButton.append(node("span", null, "spinner"));
      navigator.vibrate?.(12);
      enqueue("run_shortcut", {shortcutId: shortcut.id});
    };
    grid.append(tileButton);
  }
  content.append(grid);
}

function renderTasks(content) {
  const {tasks, user} = snapshot;
  const queued = queuedTaskIds();
  const open = tasks.filter(task => !queued.has(task.id));
  const title = node("h1", "Tasks", "page-title");
  content.append(title);
  if (!user.connectors.todoist) {
    content.append(empty("tasks", "Todoist is not connected.", "Ask the server operator to add a Todoist token for your account."));
    return;
  }
  content.append(taskComposer());
  const groups = [["overdue", "Overdue", open.filter(isOverdue)], ["today", "Today", open.filter(task => !isOverdue(task))]];
  for (const [id, heading, group] of groups) {
    if (!group.length) continue;
    const section = node("section", null, "task-group");
    section.dataset.group = id;
    section.append(sectionTitle(heading, group.length));
    const list = node("ul", null, "task-list");
    for (const task of group) list.append(taskRow(task));
    section.append(list);
    content.append(section);
  }
  if (!open.length) content.append(empty("check", "All clear.", "Nothing is due today. Add a task above when something comes up."));
}

function taskComposer() {
  const form = node("form", null, "composer-line");
  const input = node("input");
  input.setAttribute("aria-label", "New task");
  input.placeholder = "Add a task, e.g. Call the plumber tomorrow at 10";
  input.required = true;
  input.maxLength = 2000;
  input.enterKeyHint = "done";
  const submit = node("button", null, "button primary");
  submit.append(icon("plus"), document.createTextNode("Add"));
  form.append(icon("tasks"), input, submit);
  form.onsubmit = event => {
    event.preventDefault();
    const value = input.value.trim();
    if (!value) return;
    enqueue("task_add", {text: value});
    input.value = "";
  };
  return form;
}

function taskRow(task) {
  const item = node("li", null, "task");
  item.dataset.priority = task.priority;
  const row = node("div", null, "task-row");
  const wrapper = node("div");
  const check = node("button", null, "task-check");
  check.type = "button";
  check.setAttribute("aria-label", `Complete ${task.content}`);
  check.append(icon("check"));
  check.onclick = () => {
    if (item.classList.contains("completing")) return;
    item.classList.add("completing");
    navigator.vibrate?.(10);
    setTimeout(() => enqueue("task_close", {taskId: task.id}), reducedMotion.matches ? 0 : 650);
  };
  const body = node("div", null, "task-body");
  body.append(node("span", task.content, "task-content"));
  if (task.description) body.append(node("p", task.description, "task-description"));
  const meta = node("div", null, "task-meta");
  const due = task.due;
  if (due?.date) {
    const overdue = isOverdue(task);
    const hasTime = due.date.length > 10;
    const label = overdue
      ? new Date(`${due.date.slice(0, 10)}T00:00`).toLocaleDateString([], {weekday: "short", day: "numeric", month: "short"})
      : hasTime ? new Date(due.date).toLocaleTimeString([], {hour: "2-digit", minute: "2-digit"}) : null;
    if (label) {
      const when = node("span", null, overdue ? "overdue" : "");
      when.append(icon("clock"), document.createTextNode(label));
      meta.append(when);
    }
    if (due.isRecurring) {
      const recurring = node("span");
      recurring.append(icon("repeat"), document.createTextNode(due.string || "Repeats"));
      meta.append(recurring);
    }
  }
  for (const label of task.labels ?? []) meta.append(node("span", label, "label"));
  if (meta.children.length) body.append(meta);
  row.append(check, body);
  wrapper.append(row);
  item.append(wrapper);
  return item;
}

/* ---------- Chat ---------- */
async function readSse(response, signal, receive) {
  const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = "";
  try {
    while (!signal?.aborted) {
      const {done, value} = await reader.read();
      if (done) break;
      buffer += value;
      for (let end; (end = buffer.indexOf("\n\n")) >= 0;) {
        const block = buffer.slice(0, end);
        buffer = buffer.slice(end + 2);
        const data = block.split("\n").filter(line => line.startsWith("data:")).map(line => line.slice(5).trimStart()).join("\n");
        if (data) await receive(JSON.parse(data));
      }
    }
  } finally { await reader.cancel().catch(() => {}); }
}

// Load first, then swap the panel in one step: clearing the view while the
// conversation is still loading is what made switching conversations flash.
async function loadChat() {
  const active = conversation;
  const conversations = await json("/chat/conversations").then(items => {
    write("conversations", items); return items;
  }).catch(() => read(key("conversations"), []));
  if (view !== "chat" || active !== conversation) return null;
  const items = active
    ? await json(`/chat/conversations/${encodeURIComponent(active)}/messages`).then(result => {
      write(`chat.${active}`, result); return result;
    }).catch(() => read(key(`chat.${active}`), []))
    : [];
  if (view !== "chat" || active !== conversation) return null;
  return {active, conversations, items};
}
async function renderChat() {
  const data = await loadChat();
  if (data) drawChat(data);
}
function drawChat({active, conversations, items}) {
  const content = $("#view");
  const previous = content.querySelector(".chat");
  const listScroll = previous?.querySelector(".conversations")?.scrollTop ?? 0;
  const switched = previous && previous.dataset.conversation !== (active ?? "");
  const panel = node("div", null, "chat");
  panel.dataset.conversation = active ?? "";
  renderedView = "chat";
  panel.dataset.pane = active || composingChat ? "thread" : "list";

  const sidebar = node("div", null, "chat-list");
  sidebar.append(button("New chat", () => {
    composingChat = true;
    setRoute("/chat");
    return renderChat();
  }, "button primary", "plus"));
  const list = node("ul", null, "conversations");
  for (const item of conversations) {
    const entry = node("li");
    const link = node("a");
    link.href = `/chat/${item.id}`;
    link.dataset.route = "";
    if (item.id === active) link.setAttribute("aria-current", "true");
    link.append(node("span", item.title || "Untitled", "conversation-title"), node("time", shortDate(item.updatedAt)));
    entry.append(link);
    list.append(entry);
  }
  if (!conversations.length) list.append(node("li", "No conversations yet.", "muted"));
  sidebar.append(list);

  const thread = node("section", null, "thread");
  const head = node("div", null, "thread-head");
  const current = conversations.find(item => item.id === active);
  head.append(iconButton("back", "All conversations", () => {
    composingChat = false;
    setRoute("/chat");
    return renderChat();
  }, "icon-button back"), node("h2", current?.title || (active ? "Conversation" : "New chat")));
  if (active) {
    head.append(iconButton("trash", "Delete conversation", async () => {
      if (!await confirmDialog("Delete this conversation?", "Hermes forgets it on every device. This cannot be undone.", "Delete")) return;
      await api(`/chat/conversations/${encodeURIComponent(active)}`, {method: "DELETE"});
      store.removeItem(key(`chat.${active}`));
      composingChat = false;
      setRoute("/chat", true);
      toast("Conversation deleted");
      await renderChat();
    }));
  }
  const messages = node("div", null, "messages");
  messages.setAttribute("aria-live", "polite");
  for (const item of items) messages.append(chatMessage(item.content, item.role));
  if (!items.length) {
    const hello = node("div", null, "thread-empty");
    hello.append(node("strong", "Ask Hermes."), node("span", "Plans, questions, the house: start with anything."));
    messages.append(hello);
  }
  thread.append(head, messages, chatComposer(messages, head));
  panel.append(sidebar, thread);

  if (switched && !reducedMotion.matches) messages.classList.add("swap");
  disposeLocationMaps(content);
  content.classList.remove("first-load");
  content.replaceChildren(panel);
  list.scrollTop = listScroll;
  messages.scrollTop = messages.scrollHeight;
  if (panel.dataset.pane === "thread" && matchMedia("(min-width: 861px)").matches) thread.querySelector("textarea").focus({preventScroll: true});
}

function chatComposer(messages, head) {
  const form = node("form", null, "composer");
  const input = node("textarea");
  input.rows = 1;
  input.placeholder = "Message Hermes";
  input.setAttribute("aria-label", "Message Hermes");
  input.maxLength = 2000;
  input.enterKeyHint = "send";
  const send = node("button", null, "send");
  send.type = "submit";
  send.setAttribute("aria-label", "Send");
  send.append(icon("send"));
  send.disabled = true;
  const resize = () => {
    send.disabled = !input.value.trim() || chatActive;
    if (CSS.supports("field-sizing", "content")) return;
    input.style.height = "auto";
    input.style.height = `${Math.min(input.scrollHeight, 192)}px`;
  };
  input.addEventListener("input", resize);
  input.addEventListener("keydown", event => {
    if (event.key === "Enter" && !event.shiftKey && !event.isComposing && matchMedia("(pointer: fine)").matches) {
      event.preventDefault();
      form.requestSubmit();
    }
  });
  form.append(input, send);
  form.onsubmit = event => {
    event.preventDefault();
    const content = input.value.trim();
    if (!content) return;
    void run(async () => {
      if (chatActive) throw new Error("Wait for the current reply.");
      chatActive = true;
      input.value = "";
      resize();
      const current = conversation ?? crypto.randomUUID();
      setRoute(`/chat/${current}`);
      messages.querySelector(".thread-empty")?.remove();
      messages.append(chatMessage(content, "user", true));
      const reply = chatMessage("", "assistant", true);
      reply.classList.add("streaming");
      messages.append(reply);
      messages.scrollTop = messages.scrollHeight;
      try {
        const response = await api("/chat/messages", {method: "POST", body: {id: crypto.randomUUID(), conversationId: current, content}});
        let completed = false;
        await readSse(response, null, event => {
          if (event.type === "delta") reply.textContent += event.text;
          if (event.type === "done") { reply.textContent = event.message.content; completed = true; }
          if (event.type === "error") throw new Error(event.error);
          const nearBottom = messages.scrollHeight - messages.scrollTop - messages.clientHeight < 120;
          if (nearBottom) messages.scrollTop = messages.scrollHeight;
        });
        if (!completed) throw new Error("The reply ended early. Reopen this conversation to reload it.");
        reply.classList.remove("streaming");
        if (conversation === current && view === "chat") await renderChat();
      } catch (error) {
        reply.classList.remove("streaming");
        if (!reply.textContent) reply.remove();
        throw error;
      } finally { chatActive = false; resize(); }
    });
  };
  return form;
}
function chatMessage(content, role, fresh = false) {
  const message = node("div", content, `message${fresh ? " new" : ""}`);
  message.dataset.role = role;
  return message;
}

/* ---------- Admin ---------- */
async function refreshRequests() {
  if (view === "admin" && snapshot?.user.admin) {
    sentRequests = await json("/admin/location");
    renderSent();
  }
}

function renderAdmin() {
  const panel = $("#view");
  panel.append(node("h1", "Admin", "page-title"));
  if (!recipientsLoaded) { panel.append(loading()); return; }
  if (!recipients.length) {
    panel.append(empty("users", "No recipients.", "Add users to the server's users file to message them."));
    return;
  }
  selectedRecipient ??= read(key("recipient"), undefined);
  if (!recipients.some(item => item.username === selectedRecipient)) selectedRecipient = recipients[0].username;

  const picker = node("fieldset", null, "recipients");
  picker.append(node("legend", "Recipient"));
  for (const recipient of recipients) {
    const label = node("label", null, "recipient");
    const radio = node("input");
    radio.type = "radio";
    radio.name = "recipient";
    radio.value = recipient.username;
    radio.checked = recipient.username === selectedRecipient;
    radio.onchange = () => { selectedRecipient = radio.value; write("recipient", selectedRecipient); };
    const chip = node("span", null, "chip");
    chip.append(face(node("span", null, "face"), recipient.displayName, recipient.avatar), node("span", recipient.displayName));
    label.append(radio, chip);
    picker.append(label);
  }

  const notify = node("section", null, "panel");
  notify.dataset.slot = "sky";
  const notifyTitle = node("h2");
  notifyTitle.append(icon("bell"), document.createTextNode("Send a notification"));
  notify.append(notifyTitle, node("p", "Arrives on every device where the recipient turned notifications on."));
  const form = node("form");
  const title = node("input");
  const body = node("textarea");
  for (const [field, label, max, placeholder] of [[title, "Title", 200, "Dinner is ready"], [body, "Message", 2000, "Optional details"]]) {
    const wrap = node("label", null, "field");
    field.maxLength = max;
    field.placeholder = placeholder;
    wrap.append(node("span", label), field);
    form.append(wrap);
  }
  title.required = true;
  const send = node("button", null, "button primary");
  send.append(icon("send"), document.createTextNode("Send notification"));
  form.append(send);
  form.onsubmit = event => {
    event.preventDefault();
    void run(async () => {
      await api("/admin/notify", {method: "POST", body: {users: [selectedRecipient], title: title.value, body: body.value}});
      form.reset();
      toast(`Notification sent to ${displayName(selectedRecipient)}`);
    }, send);
  };
  notify.append(form);

  const locate = node("section", null, "panel");
  locate.dataset.slot = "coral";
  const locateTitle = node("h2");
  locateTitle.append(icon("pin"), document.createTextNode("Ask for a location"));
  locate.append(locateTitle, node("p", "Alles for Android answers automatically when sharing is turned on. Requests expire after 15 minutes."));
  locate.append(button("Request location", async () => {
    await api("/admin/location", {method: "POST", body: {recipient: selectedRecipient}});
    toast(`Location requested from ${displayName(selectedRecipient)}`, "info");
    await refreshRequests();
  }, "button primary", "crosshair"));
  const list = node("div", null, "requests");
  list.id = "sent-requests";
  locate.append(list);

  const panels = node("div", null, "panels");
  panels.append(notify, locate);
  panel.append(picker, panels);
  renderSent();
}
const displayName = user => recipients.find(item => item.username === user)?.displayName ?? user;

const locationMapCleanup = new WeakMap();
const maxMapZoom = 16;

function disposeLocationMaps(root) {
  for (const element of root.querySelectorAll(".location-map")) {
    locationMapCleanup.get(element)?.();
  }
}

function locationMap(request) {
  if (Math.abs(request.latitude) > 85.05112878) {
    return node("p", "This location is outside the basemap’s coverage.", "request-meta");
  }
  if (!window.L) return node("p", "Map unavailable.", "request-meta");

  const wrapper = node("div", null, "location-map");
  const viewport = node("div", null, "location-map-viewport");
  viewport.setAttribute("aria-label", "Map of the shared location");
  const controls = node("div", null, "location-map-controls");
  const recenter = node("button", null, "button");
  recenter.type = "button";
  recenter.append(icon("crosshair"), document.createTextNode("Center on location"));
  recenter.disabled = true;
  const message = node("span", "", "muted");
  message.setAttribute("role", "status");
  controls.append(recenter, message);
  wrapper.append(viewport, controls);

  const point = [request.latitude, request.longitude];
  let map;
  let initialZoom;
  const observer = new IntersectionObserver(entries => {
    if (!entries.some(entry => entry.isIntersecting)) return;
    observer.disconnect();
    const { L } = window;
    map = L.map(viewport, {minZoom: 1, maxZoom: maxMapZoom, zoomControl: false});
    L.control.zoom({position: "topright"}).addTo(map);
    const area = L.latLng(point).toBounds(Math.max(400, request.accuracy * 2));
    map.fitBounds(area, {padding: [28, 28], maxZoom: maxMapZoom, animate: false});
    initialZoom = map.getZoom();
    L.tileLayer("https://tile.openstreetmap.org/{z}/{x}/{y}.png", {
      maxZoom: maxMapZoom,
      updateWhenIdle: true,
      updateWhenZooming: false,
      referrerPolicy: "strict-origin-when-cross-origin",
      attribution: '© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
    })
      .on("loading", () => { message.textContent = "Loading map…"; })
      .on("load", () => {
        if (message.textContent === "Loading map…") message.textContent = "";
      })
      .on("tileerror", () => { message.textContent = "Some map tiles could not load."; })
      .addTo(map);
    L.circle(point, {radius: request.accuracy, color: "#2465cf", weight: 2, fillOpacity: .21, interactive: false}).addTo(map);
    L.circleMarker(point, {radius: 7, color: "#fff", fillColor: "#123f88", fillOpacity: 1, weight: 2, interactive: false}).addTo(map);
    recenter.disabled = false;
  });
  observer.observe(viewport);
  recenter.onclick = () => map?.flyTo(point, initialZoom, {duration: reducedMotion.matches ? 0 : .6});
  locationMapCleanup.set(wrapper, () => {
    observer.disconnect();
    map?.remove();
  });
  return wrapper;
}

function renderSent() {
  const list = $("#sent-requests");
  if (!list) return;
  const activeRequests = sentRequests.filter(request => request.expiresAt > Date.now());
  const signature = JSON.stringify(activeRequests);
  if (list.requestSignature === signature) return;
  list.requestSignature = signature;
  disposeLocationMaps(list);
  list.replaceChildren();
  for (const request of activeRequests) {
    const item = node("article", null, "request");
    const header = node("div", null, "request-head");
    const badge = node("span", request.status, "badge");
    badge.dataset.status = request.status;
    header.append(node("strong", displayName(request.recipient)), badge);
    item.append(header);
    const minutes = Math.max(1, Math.round((request.expiresAt - Date.now()) / 60000));
    if (request.status === "shared") {
      const accuracy = request.accuracy >= 1000
        ? `${(request.accuracy / 1000).toFixed(1)} km`
        : `${Math.round(request.accuracy)} m`;
      item.append(node("p", `Accurate to about ${accuracy} · visible for ${minutes} more min`, "request-meta"), locationMap(request));
    } else {
      item.append(node("p", `Expires in ${minutes} min`, "request-meta"));
    }
    list.append(item);
  }
  clearTimeout(list.expiryTimer);
  if (activeRequests.length) {
    const nextExpiry = Math.min(...activeRequests.map(request => request.expiresAt));
    list.expiryTimer = setTimeout(() => {
      if (list.isConnected) renderSent();
    }, Math.max(0, nextExpiry - Date.now()) + 20);
  }
}

/* ---------- Push notifications ---------- */
async function toggleNotifications() {
  if (!worker || !window.PushManager || !window.Notification) throw new Error("This browser does not support Web Push.");
  const registration = await worker;
  if (!registration) throw new Error("Notifications could not start.");
  const active = await navigator.serviceWorker.ready;
  const existing = await active.pushManager.getSubscription();
  if (existing && session.getItem("alles.push") === "enabled") {
    await api("/push/subscriptions", {method: "DELETE"});
    await existing.unsubscribe();
    session.removeItem("alles.push");
    setNotificationLabel(false);
    toast("Notifications turned off", "info");
    return;
  }
  if (await Notification.requestPermission() !== "granted") throw new Error("Allow notifications for this site in your browser settings.");
  const {publicKey} = await json("/push/vapid");
  const applicationServerKey = Uint8Array.from(atob(publicKey.replace(/-/g, "+").replace(/_/g, "/")), char => char.charCodeAt(0));
  const subscription = existing ?? await active.pushManager.subscribe({userVisibleOnly: true, applicationServerKey});
  const {endpoint, keys} = subscription.toJSON();
  await api("/push/subscriptions", {method: "POST", body: {endpoint, ...keys}});
  session.setItem("alles.push", "enabled");
  setNotificationLabel(true);
  toast("Notifications turned on");
}

/* ---------- Live events ---------- */
async function live() {
  eventController?.abort();
  const controller = new AbortController();
  eventController = controller;
  while (token && !controller.signal.aborted) {
    try {
      const response = await api("/events", {signal: controller.signal});
      liveConnected = true;
      updateSync();
      await readSse(response, controller.signal, async event => {
        if (event.type === "notification" && event.url !== "alles://location") toast(event.body ? `${event.title}: ${event.body}` : event.title, "info");
        if (event.type === "snapshot_changed" || event.type === "home_state") await refresh();
        if (!event.type || event.reason === "location_requests" || event.reason === "lagged") await refreshRequests();
        if (!event.type) void flush();
        if (event.type === "chat_message" && view === "chat" && !chatActive) await renderChat();
      });
    } catch (error) {
      if (error.status === 401) { forgetAccount(); break; }
    }
    liveConnected = false;
    updateSync();
    if (!controller.signal.aborted) await new Promise(resolve => setTimeout(resolve, 3500));
  }
}

/* ---------- Wiring ---------- */
$("#sign-in").onclick = () => run(signIn, $("#sign-in"));
$("#logout").replaceChildren(icon("logout"), document.createTextNode("Sign out"));
$("#logout").onclick = () => run(async () => {
  await api("/auth/logout", {method: "POST"});
  if (session.getItem("alles.push") === "enabled") {
    void worker?.then(registration => registration?.pushManager.getSubscription())
      .then(subscription => subscription?.unsubscribe()).catch(() => {});
  }
  session.removeItem("alles.push");
  forgetAccount();
}, $("#logout"));
$("#notifications").onclick = () => run(async () => {
  $("#account-menu").hidePopover?.();
  await toggleNotifications();
}, $("#notifications"));
setNotificationLabel(false);
decorateNav();

/* ---------- Collapsible sidebar (wide screens) ---------- */
const railKey = "alles.rail";
function setRail(collapsed, animate = true) {
  const app = $("#app");
  const toggle = $("#rail-toggle");
  app.classList.toggle("rail-instant", !animate || reducedMotion.matches);
  app.classList.toggle("rail-collapsed", collapsed);
  toggle.setAttribute("aria-expanded", String(!collapsed));
  toggle.title = collapsed ? "Expand sidebar ([)" : "Collapse sidebar ([)";
  toggle.querySelector(".label").textContent = collapsed ? "Expand" : "Collapse";
  for (const link of document.querySelectorAll(".nav a[data-view]")) {
    if (collapsed) link.title = link.textContent.trim();
    else link.removeAttribute("title");
  }
  try { store.setItem(railKey, collapsed ? "collapsed" : "expanded"); } catch {}
  requestAnimationFrame(() => requestAnimationFrame(() => app.classList.remove("rail-instant")));
}
$("#rail-toggle").prepend(icon("collapse"));
$("#rail-toggle").onclick = () => setRail(!$("#app").classList.contains("rail-collapsed"));
document.addEventListener("keydown", event => {
  if (event.key !== "[" || event.metaKey || event.ctrlKey || event.altKey || $("#app").hidden) return;
  if (event.target.closest("input, textarea, select, [contenteditable]")) return;
  if (!matchMedia("(min-width: 861px)").matches) return;
  setRail(!$("#app").classList.contains("rail-collapsed"));
});
let railSaved = null;
try { railSaved = store.getItem(railKey); } catch {}
setRail(railSaved === "collapsed", false);

async function renderRoute() {
  if (!token) return;
  if (view === "admin" && snapshot?.user.admin) {
    const data = await Promise.all([json("/admin/users"), json("/admin/location")]);
    if (!token || view !== "admin") return;
    [recipients, sentRequests] = data;
    recipientsLoaded = true;
  }
  if (view === "chat" && snapshot?.user.connectors.hermes) {
    const data = await loadChat();
    if (!data) return;
    if ($("#view .chat")) { markNav(); drawChat(data); }
    else await withTransition(() => { markNav(); drawChat(data); });
    return;
  }
  // Fade only when the view changes, never when the same view gets fresh data.
  if (renderedView === view) render();
  else await withTransition(render);
}

// In-app links: anything marked with data-view or data-route navigates without a reload.
document.addEventListener("click", event => {
  const link = event.target.closest("a[data-view], a[data-route]");
  if (!link || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
  event.preventDefault();
  const path = new URL(link.href).pathname;
  if (path === location.pathname && view !== "chat") return;
  composingChat = false;
  setRoute(path);
  void run(renderRoute);
});
window.addEventListener("popstate", () => {
  const route = readRoute(location.pathname);
  view = route.view;
  conversation = route.conversation;
  composingChat = false;
  void run(renderRoute);
});
window.addEventListener("online", () => { updateSync(); void flush(); void run(refreshRequests); });
window.addEventListener("offline", () => { updateSync(); toast("You're offline. Actions sync when you reconnect.", "info"); });
void run(async () => {
  showAccount(false);
  try { await finishSignIn(); } catch (error) { toast(error.message, "error"); }
  if (!token) return;
  username = session.getItem("alles.user");
  if (!username) { forgetAccount(); return; }
  snapshot = read(key("snapshot"), undefined);
  setRoute(location.pathname);
  showAccount(true);
  updateAccount();
  updateSync();
  setNotificationLabel(session.getItem("alles.push") === "enabled");
  const cached = JSON.stringify(snapshot ?? null);
  render();
  try { await refresh(false); }
  catch (error) {
    if (error.status === 401) { forgetAccount(); return; }
    toast("Offline. Showing the last saved dashboard.", "info");
  }
  if (view === "admin" || view === "chat") void run(renderRoute);
  else if (JSON.stringify(snapshot ?? null) !== cached) render();
  void live();
  void run(refreshRequests);
  void flush();
});
