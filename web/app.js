import markdownit from "/vendor/markdown-it/markdown-it.min.mjs";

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
  close: "M6 6l12 12M18 6 6 18",
  plus: "M12 5v14M5 12h14",
  send: "M12 19V5M5 12l7-7 7 7",
  trash: "M3 6h18M8 6V4h8v2M6 6l1 14a1 1 0 0 0 1 1h8a1 1 0 0 0 1-1l1-14",
  folder: "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z",
  upload: "M12 16V4M7 9l5-5 5 5M4 20h16",
  check: "M5 12.5 10 17.5 19 7",
  pin: "M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21zM9.5 9.5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0-5 0",
  back: "M15 18l-6-6 6-6",
  up: "M6 15l6-6 6 6",
  down: "M6 9l6 6 6-6",
  crosshair: "M4 12a8 8 0 1 0 16 0a8 8 0 1 0-16 0M12 2v4M12 18v4M2 12h4M18 12h4",
  cloud: "M7 18a4.5 4.5 0 0 1-.5-9A6 6 0 0 1 18 8.5a4.75 4.75 0 0 1-.5 9.5z",
  users: "M16 20v-1.5a3.5 3.5 0 0 0-3.5-3.5h-5A3.5 3.5 0 0 0 4 18.5V20M6.5 8a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0M20 20v-1.5a3.5 3.5 0 0 0-2.5-3.35M15.5 4.6a3.5 3.5 0 0 1 0 6.8",
  clock: "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0M12 7v5l3 2",
  repeat: "M17 2l3 3-3 3M4 11V9a4 4 0 0 1 4-4h12M7 22l-3-3 3-3M20 13v2a4 4 0 0 1-4 4H4",
  alert: "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0M12 8v5M12 16.5v.01",
  collapse: "M11 17l-5-5 5-5M18 17l-5-5 5-5",
  file: "M5 3h9l5 5v13H5zM14 3v5h5M8 13h8M8 17h6",
  table: "M4 5h16v14H4zM4 10h16M4 14.5h16M11 10v9",
  archive: "M3 4h18v4H3zM5 8v11a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1V8M10 12h4",
  clip: "M21 11l-8.5 8.5a5 5 0 0 1-7-7L14 4a3.5 3.5 0 0 1 5 5l-8.5 8.5a2 2 0 0 1-3-3L15 7",
  camera: "M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1zM8.5 13.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0",
  search: "M4 11a7 7 0 1 0 14 0a7 7 0 1 0-14 0M21 21l-4.35-4.35",
  sparkle: "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 16l.7 2.3L22 19l-2.3.7L19 22l-.7-2.3L16 19l2.3-.7z",
  tv: "M3 7a1 1 0 0 1 1-1h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1zM8 21h8M8 2l4 4 4-4",
  play: "M7 4.5v15a.5.5 0 0 0 .8.4l11-7.5a.5.5 0 0 0 0-.8l-11-7.5a.5.5 0 0 0-.8.4z",
  pause: "M7 4h3.5v16H7zM13.5 4H17v16h-3.5z",
  download: "M12 3v12M7 10l5 5 5-5M4 20h16",
  film: "M4 4h16v16H4zM8 4v16M16 4v16M4 9h4M4 15h4M16 9h4M16 15h4",
  external: "M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5",
  calendar: "M4 6a1 1 0 0 1 1-1h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1zM4 10h16M8 3v4M16 3v4",
  rewind: "M11 7 6 12l5 5M18 7l-5 5 5 5",
  forward: "M13 7l5 5-5 5M6 7l5 5-5 5",
  volume: "M4 9h4l5-4v14l-5-4H4zM16.5 8.5a5 5 0 0 1 0 7M19 6a8.5 8.5 0 0 1 0 12",
  mute: "M4 9h4l5-4v14l-5-4H4zM17 9.5l5 5M22 9.5l-5 5",
  captions: "M3 6a1 1 0 0 1 1-1h16a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1zM10.5 10.2a2.5 2.5 0 1 0 0 3.6M17.5 10.2a2.5 2.5 0 1 0 0 3.6",
  audio: "M3 12h2M7 8v8M11 5v14M15 9v6M19 11v2",
  speed: "M12 21a9 9 0 1 1 9-9M12 12l4-4M21 12h-2",
  pip: "M3 5h18v14H3zM12 12h7v5h-7z",
  expand: "M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5",
  devices: "M3 5h14v9H3zM7 18h5M10 14v4M17 12h4v8h-4z",
  globe: "M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0zM3 12h18M12 3c2 2.5 3 5.5 3 9s-1 6.5-3 9c-2-2.5-3-5.5-3-9s1-6.5 3-9z",
  down: "m6 9 6 6 6-6",
  more: "M5 12h.01M12 12h.01M19 12h.01",
  grip: "M9 5h.01M15 5h.01M9 12h.01M15 12h.01M9 19h.01M15 19h.01",
  edit: "M4 20h4L20 8l-4-4L4 16zM14 6l4 4",
  eye: "M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z",
  "eye-off": "M3 3l18 18M10.6 5.1A10 10 0 0 1 12 5c6.5 0 10 7 10 7a17 17 0 0 1-3.2 4.2M6.6 6.6C3.9 8.3 2 12 2 12s3.5 7 10 7a9.7 9.7 0 0 0 5.4-1.6M9.9 9.9a3 3 0 0 0 4.2 4.2",
  minus: "M5 12h14",
  stop: "M7 7h10v10H7z",
  copy: "M9 9h11v11H9zM5 15H4V4h11v1",
  undo: "M9 14 4 9l5-5M4 9h11a5 5 0 0 1 0 10h-1",
  redo: "m15 14 5-5-5-5M20 9H9a5 5 0 0 0 0 10h1",
  "tiles-small": "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z",
  "tiles-large": "M4 4h16v7H4zM4 13h16v7H4z",
  resize: "M15 4h5v5M9 20H4v-5M20 4l-6 6M4 20l6-6",
  "size-mini": "M3 3h18v18H3zM8 8h2.5v2.5H8z",
  "size-small": "M3 3h18v18H3zM7 7h4v4H7z",
  "size-small-wide": "M3 3h18v18H3zM7 7h10v4H7z",
  "size-large": "M3 3h18v18H3zM7 7h4v10H7z",
  "size-large-wide": "M3 3h18v18H3zM7 7h10v10H7z",
  blank: "",
};
const iconAliases = {light: "bulb", heating: "thermometer", ac: "snow", temperature: "thermometer"};
const svgNs = "http://www.w3.org/2000/svg";
function icon(name) {
  const svg = document.createElementNS(svgNs, "svg");
  svg.setAttribute("viewBox", "0 0 24 24");
  svg.setAttribute("class", "icon");
  svg.setAttribute("aria-hidden", "true");
  const path = document.createElementNS(svgNs, "path");
  if (typeof name === "string" && /^(mdi|si):/.test(name)) {
    // Home Assistant's icons are filled shapes, fetched from the server once.
    svg.classList.add("mdi");
    svg.dataset.mdi = name;
    const known = mdiPaths.get(name);
    if (known) path.setAttribute("d", known);
    else loadMdi(name);
  } else {
    path.setAttribute("d", icons[iconAliases[name] ?? name] ?? icons.bolt);
  }
  svg.append(path);
  return svg;
}

/* Material Design Icons by name (`mdi:lightbulb`), as Home Assistant uses them:
   loaded in batches and kept for the session and the next ones. */
const mdiPaths = new Map((() => {
  try { return Object.entries(JSON.parse(localStorage.getItem("alles.mdi2") ?? "{}")); } catch { return []; }
})());
const mdiWanted = new Set();
const mdiVersion = "7.4.47-2";
let mdiTimer;
function loadMdi(name) {
  mdiWanted.add(name);
  clearTimeout(mdiTimer);
  mdiTimer = setTimeout(async () => {
    const names = [...mdiWanted].slice(0, 200);
    names.forEach(n => mdiWanted.delete(n));
    try {
      // `v` names the icon set: a new one must not hit week-old cached answers.
      const found = await (await fetch(`/api/v1/icons/mdi?v=${mdiVersion}&names=${encodeURIComponent(names.join(","))}`)).json();
      for (const [key, d] of Object.entries(found)) mdiPaths.set(key, d);
      try { localStorage.removeItem("alles.mdi"); localStorage.setItem("alles.mdi2", JSON.stringify(Object.fromEntries([...mdiPaths].slice(-400)))); } catch { /* full or blocked */ }
      for (const svg of document.querySelectorAll("svg[data-mdi]")) {
        const d = mdiPaths.get(svg.dataset.mdi);
        if (d) svg.querySelector("path")?.setAttribute("d", d);
      }
    } catch { /* offline: the shapes stay empty until the next render */ }
  }, 30);
}

/** A tile's icon: its own, or for `auto` its entity's icon in Home Assistant. */
const tileIcon = shortcut => shortcut.icon === "auto" ? shortcut.state?.icon || "bulb" : shortcut.icon;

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
/** The one close button of every dialog: an × in the corner. */
const closeButton = (onClick, label = "Close") => iconButton("plus", label, onClick, "icon-button close");
const sectionTitle = (text, count, tag = "h2") => {
  const heading = node(tag, text, "section-title");
  // An empty section says so in words; a 0 next to it adds nothing.
  if (count) heading.append(node("span", String(count), "count"));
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
// Always a 24-hour clock, whatever the browser's locale says.
const clock = {hour: "2-digit", minute: "2-digit", hourCycle: "h23"};
const dateTime = value => new Date(value).toLocaleString([], {day: "numeric", month: "short", year: "numeric", ...clock});
const shortDate = timestamp => {
  const date = new Date(timestamp);
  const today = new Date();
  if (date.toDateString() === today.toDateString()) return date.toLocaleTimeString([], clock);
  return date.toLocaleDateString([], {day: "numeric", month: "short"});
};

/* ---------- Toasts ---------- */
// Toasts live in the top layer (a manual popover) so an open dialog's backdrop doesn't cover
// them; shown again when a dialog is open, they move above it.
function raiseToasts(region = $("#toasts")) {
  if (!region?.showPopover) return;
  const open = region.matches(":popover-open");
  if (open && !document.querySelector("dialog[open]")) return;
  if (open) region.hidePopover();
  region.showPopover();
}
function toast(message, tone = "success", actions = [], options = {}) {
  if (!message) return;
  const region = $("#toasts");
  const item = node("div", null, "toast");
  item.dataset.tone = tone;
  if (options.key) {
    item.dataset.key = options.key;
    for (const old of region.querySelectorAll(".toast[data-key]")) {
      if (old.dataset.key === options.key) old.remove();
    }
  }
  item.append(icon(tone === "error" ? "alert" : tone === "info" ? "bell" : "check"), node("span", message));
  for (const action of (actions ?? []).slice(0, 3)) {
    const choice = node("button", action.title, "toast-action");
    choice.type = "button";
    choice.onclick = () => { item.remove(); void run(() => runCommand(action.command, action.args ?? {})); };
    item.append(choice);
  }
  if (options.url) item.append(button("Open", () => {
    item.remove();
    return runCommand("open_url", {url: options.url});
  }, "toast-action"));
  if (options.sticky) item.append(button("Dismiss", () => item.remove(), "toast-action"));
  region.append(item);
  while (region.children.length > 3) region.firstElementChild.remove();
  raiseToasts(region);
  const timeout = options.timeoutSeconds ? options.timeoutSeconds * 1000
    : options.sticky ? null : tone === "error" || actions?.length ? 8000 : 3200;
  if (timeout !== null) setTimeout(() => {
    item.classList.add("leaving");
    item.addEventListener("animationend", () => item.remove(), {once: true});
    setTimeout(() => item.remove(), 600);
  }, timeout);
}
const run = async (action, control) => {
  if (control) control.disabled = true;
  try {
    await action();
  } catch (error) {
    // Unreachable server: the reconnect notice already said so.
    if (serverDown && (!error.status || error.status >= 502)) return;
    toast(error.message || "Something went wrong.", "error");
  } finally {
    if (control) control.disabled = false;
  }
};

const confirmDialog = (title, body, action, {danger = true} = {}) => new Promise(resolve => {
  const dialog = $("#confirm");
  dialog.querySelector(".confirm-title").textContent = title;
  dialog.querySelector(".confirm-body").textContent = body;
  const ok = dialog.querySelector("[value=ok]");
  ok.textContent = action;
  ok.classList.toggle("danger", danger);
  ok.classList.toggle("primary", !danger);
  dialog.returnValue = "";
  dialog.addEventListener("close", () => resolve(dialog.returnValue === "ok"), {once: true});
  dialog.showModal();
});

/* ---------- State ---------- */
const store = window.localStorage;
const session = window.sessionStorage;
const authKey = "alles.session";
// The session survives closing the tab or the installed app; Sign out clears
// it. Older versions kept it per tab: move it over once.
for (const name of [authKey, "alles.user", "alles.push"]) {
  try {
    const old = session.getItem(name);
    if (old && !store.getItem(name)) store.setItem(name, old);
    session.removeItem(name);
  } catch {}
}
const impersonationKey = "alles.impersonation";
let impersonation = null;
try {
  if (store.getItem(authKey)) impersonation = JSON.parse(session.getItem(impersonationKey));
} catch {}
let token = impersonation?.token ?? store.getItem(authKey);
let snapshot, username, view, conversation, eventController;
let fetchedAt = 0;
let liveConnected = false;
// The server can be unreachable while the device is online (a restart, a
// proxy's 502): treat that exactly like being offline.
let serverDown = false;
const online = () => navigator.onLine && !serverDown;
let firstToday = true;
let composingChat = false;
let managedUser;
let openTaskId;
let pendingChatMessage;
// The Home dashboard while it is being arranged, see startHomeEdit().
let homeEdit = null;
/** Edit mode of Tasks or the media page: {page, draft, hidden, status}. */
let pageEdit = null;
const views = {"/": "today", "/tasks": "tasks", "/chat": "chat", "/tv": "tv", "/stash": "stash", "/files": "files", "/admin": "admin", "/settings": "settings"};

/* ---------- Tabs and access (set per user by an admin) ---------- */
const tabIds = ["tasks", "chat", "tv", "files", "stash"];
const tabLabels = {home: "Home controls", tasks: "Tasks", chat: "Chat", tv: "TV", files: "Files", stash: "Stash"};
const tabIcons = {home: "home", tasks: "tasks", chat: "chat", tv: "tv", files: "folder", stash: "film"};
// {id, access: "read"|"write", hidden} for a tab the user has, else null.
// Snapshots from before access levels have no `tabs`: every connected tab, read and write.
function tabInfo(id) {
  if (!snapshot) return null;
  if (!snapshot.tabs) {
    const connectors = snapshot.user.connectors;
    const on = {home: connectors.homeAssistant, tasks: connectors.todoist, chat: connectors.hermes, tv: connectors.media, files: connectors.files, stash: connectors.stash}[id];
    return on ? {id, access: "write", hidden: false} : null;
  }
  return snapshot.tabs.find(tab => tab.id === id) ?? null;
}
const canWrite = id => tabInfo(id)?.access === "write";
const readOnlyText = id => `You can look at ${tabLabels[id]} but not change anything.`;
const crashReportsEnabled = () => store.getItem("alles.crashReports") !== "off";
let diagnosticsLoad;
function enableCrashReports() {
  if (!crashReportsEnabled()) return;
  if (!diagnosticsLoad) {
    diagnosticsLoad = fetch("/diagnostics", {cache: "no-store", credentials: "omit"})
      .then(response => response.ok ? response.json() : null)
      .then(config => {
        if (!config?.webDsn || !crashReportsEnabled()) return null;
        if (window.Sentry) return config;
        return new Promise(resolve => {
          const sdk = document.createElement("script");
          sdk.src = "https://browser.sentry-cdn.com/11.20.0/bundle.min.js";
          sdk.integrity = "sha384-q7TcMUnfXxOdrvIRrPKgV21pFhCRDyHwrOID7eU4Zfm2+3o//FjwGpz4SvUUfuqX";
          sdk.crossOrigin = "anonymous";
          sdk.onload = () => resolve(config);
          sdk.onerror = () => resolve(null);
          document.head.append(sdk);
        });
      }).catch(() => null);
  }
  void diagnosticsLoad.then(config => {
    if (!config || !crashReportsEnabled() || window.Sentry?.isEnabled()) return;
    window.Sentry?.init({
      dsn: config.webDsn,
      sendDefaultPii: false,
      autoSessionTracking: false,
      integrations: defaults => defaults.filter(integration =>
        !["Breadcrumbs", "HttpContext", "BrowserSession"].includes(integration.name)),
      beforeSend(event) {
        if (!crashReportsEnabled()) return null;
        delete event.request;
        delete event.user;
        delete event.breadcrumbs;
        delete event.extra;
        return event;
      },
    });
  });
}
function syncCrashReporting() {
  if (crashReportsEnabled()) {
    enableCrashReports();
  } else {
    if (window.Sentry?.getClient()) window.Sentry.getClient().getOptions().enabled = false;
    void window.Sentry?.close(0);
    diagnosticsLoad = null;
  }
}
window.addEventListener("storage", event => {
  if (event.key === "alles.crashReports") syncCrashReporting();
});
enableCrashReports();

const actionTabs = {tile_control: "home", entity_control: "home", run_shortcut: "home", home_toggle: "home", task_close: "tasks", task_reopen: "tasks", task_add: "tasks", grocery_place: "tasks"};
const conversationPath = /^\/chat\/([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})$/i;
const managePath = /^\/manage\/([^/]+)$/;
const taskPath = /^\/tasks\/([A-Za-z0-9]{1,64})$/;

const tvDetailPath = /^\/tv\/(items|downloads|requests)\/([0-9a-f]+)$/i;

const stashDownloadPath = /^\/stash\/downloads\/(\d+)$/;

function readRoute(path) {
  if (path === "/home") return {path: "/", view: "today"};
  const chat = typeof path === "string" && path.match(conversationPath);
  if (chat) return {path, view: "chat", conversation: chat[1]};
  const task = typeof path === "string" && path.match(taskPath);
  if (task) return {path, view: "tasks", task: task[1]};
  if (typeof path === "string" && tvDetailPath.test(path)) return {path, view: "tv"};
  if (typeof path === "string" && stashDownloadPath.test(path)) return {path, view: "stash"};
  if (typeof path === "string" && /^\/files(\/|$)/.test(path)) return {path: path.replace(/\/+$/, "") || "/files", view: "files"};
  const manage = typeof path === "string" && path.match(managePath);
  if (manage) return {path, view: "manage", managed: decodeURIComponent(manage[1])};
  return Object.hasOwn(views, path) ? {path, view: views[path]} : {path: "/", view: "today"};
}

function setRoute(path, replace = false) {
  const route = readRoute(path);
  if (location.pathname !== route.path || location.hash) {
    history[replace ? "replaceState" : "pushState"](null, "", route.path);
  }
  view = route.view;
  conversation = route.conversation;
  managedUser = route.managed;
  openTaskId = route.task;
}

if (location.pathname === "/" && location.hash === "#admin") setRoute("/admin", true);
else if (location.pathname === "/home") setRoute("/", true);
let flushing = false;
let chatActive = false;
let recipients = [];
let recipientsLoaded = false;
let renderedView;
// "Ask a phone": the server's choices and the status requests sent.
let sentDevices = {properties: [], requests: []};
const worker = navigator.serviceWorker?.register("/sw.js").catch(() => null);
const temporaryCache = new Map();
const read = (key, fallback) => {
  try { return JSON.parse((impersonation ? temporaryCache.get(key) : store.getItem(key)) ?? "null") ?? fallback; }
  catch { return fallback; }
};
const key = name => `alles.${username}.${name}`;
const write = (name, value) => {
  if (impersonation) temporaryCache.set(key(name), JSON.stringify(value));
  else store.setItem(key(name), JSON.stringify(value));
};
const removeCached = name => impersonation ? temporaryCache.delete(key(name)) : store.removeItem(key(name));
const outbox = () => read(key("outbox"), []);

async function api(path, {method = "GET", body, signal, onUpload} = {}) {
  const headers = token ? {Authorization: `Bearer ${token}`} : {};
  const multipart = body instanceof FormData;
  if (body !== undefined && !multipart) headers["Content-Type"] = "application/json";
  let response;
  try {
    const url = `/api/v1${path}`;
    response = onUpload
      ? await uploadResponse(url, {method, headers, body, onUpload})
      : await fetch(url, {
          method, headers, signal, cache: "no-store", body: body === undefined || multipart ? body : JSON.stringify(body)
        });
  } catch (error) {
    if (error.name !== "AbortError" && navigator.onLine) setServerDown(true);
    throw error;
  }
  // 502-504 come from the proxy while Alles restarts, not from Alles itself.
  setServerDown([502, 503, 504].includes(response.status));
  if (!response.ok) {
    const detail = await response.json().catch(() => ({}));
    const fallback = [502, 503, 504].includes(response.status)
      ? "The server is restarting or unreachable. Try again in a moment."
      : `Request failed (${response.status})`;
    throw Object.assign(new Error(detail.message || fallback), {status: response.status});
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
  store.setItem(authKey, token);
  store.setItem("alles.user", result.user.username);
}

function showAccount(signedIn) {
  $("#login").hidden = signedIn;
  $("#app").hidden = !signedIn;
  if (signedIn) requestAnimationFrame(() => placeIndicator(true));
}
function restoreAdmin() {
  session.removeItem(impersonationKey);
  location.replace("/admin");
}

async function stopImpersonating() {
  try { await api("/auth/logout", {method: "POST", signal: AbortSignal.timeout(2500)}); }
  catch {}
  restoreAdmin();
}

async function startImpersonating(recipient) {
  if (!(await confirmDialog("Impersonate this user?",
    `Changes made during this session will apply to ${recipient.displayName}’s account.`, "Impersonate user"))) return;
  const result = await json("/auth/impersonate", {method: "POST", body: {username: recipient.username}});
  session.setItem(impersonationKey, JSON.stringify({
    token: result.token, username: result.user.username, displayName: result.user.displayName,
  }));
  location.assign("/");
}

function forgetAccount() {
  if (impersonation) { restoreAdmin(); return; }
  eventController?.abort();
  liveConnected = false;
  fetchedAt = 0;
  haDirect = null;
  haSocket?.close();
  haSocket = null;
  liveStates.clear();
  try { localStorage.removeItem("alles.ha"); } catch { /* blocked */ }
  if (username) {
    for (const name of ["snapshot", "outbox", "conversations", "recipient"]) store.removeItem(key(name));
    for (const name of Object.keys(store)) if (name.startsWith(key("chat."))) store.removeItem(name);
  }
  store.removeItem(authKey);
  store.removeItem("alles.user");
  token = username = snapshot = conversation = chatUploadDraft = undefined;
  recipients = [];
  recipientsLoaded = false;
  sentDevices = {properties: [], requests: []};
  taskHistory = [];
  disposeLocationMaps($("#view"));
  tvDetailsDialog?.close();
  stopStashPreview?.();
  stashDialog?.close();
  void stashPlayer?.close();
  $("#view").replaceChildren();
  $("#account-menu").hidePopover?.();
  showAccount(false);
}

/* ---------- Sync status ---------- */
const mobileSync = matchMedia("(max-width: 860px)");
function placeSync() {
  const status = $("#sync");
  const slot = $(mobileSync.matches ? "#sync-topbar" : "#sync-sidebar");
  if (status && slot && status.parentElement !== slot) slot.append(status);
}
mobileSync.addEventListener("change", placeSync);
placeSync();
let refreshFailed = false;
function updateSync() {
  const pill = $("#sync");
  if (!pill) return;
  const pending = username ? outbox().length : 0;
  let state, text;
  const label = navigator.onLine ? "Reconnecting" : "Offline";
  if (!online() && pending) [state, text] = ["offline", `${label} · ${pending} queued`];
  else if (!online()) [state, text] = ["offline", fetchedAt ? `${label} · ${ago(fetchedAt)}` : label];
  else if (pending) [state, text] = ["pending", `Syncing ${pending}…`];
  else if (fetchedAt && refreshFailed) [state, text] = ["offline", `Can't update · ${ago(fetchedAt)}`];
  // Older than this it is no longer "up to date" (Android `syncStatus`).
  else if (fetchedAt && Date.now() - fetchedAt > 45 * 60_000 && !liveConnected) [state, text] = ["idle", `Updated ${ago(fetchedAt)}`];
  else if (fetchedAt) [state, text] = [liveConnected ? "live" : "synced", "Up to date"];
  else [state, text] = ["idle", "Connecting…"];
  pill.dataset.state = state;
  pill.title = text;
  pill.querySelector(".sync-text").textContent = text;
}
setInterval(updateSync, 30000);

/* ---------- Accent color (synced in the profile, as on Android) ---------- */
const accents = {lime: "#c8f031", mint: "#5eead4", sky: "#8fb8ff", lilac: "#c4a7ff", pink: "#ff8fc7", coral: "#ff8a5c", sun: "#f5d547"};
const accentLabels = {lime: "Lime", mint: "Mint", sky: "Sky", lilac: "Lilac", pink: "Pink", coral: "Coral", sun: "Sun"};
// Every accent use in the stylesheet goes through --lime, so one property recolors the app.
function applyAccent(name) {
  document.documentElement.style.setProperty("--lime", accents[name] ?? accents.lime);
}

function accentPanel() {
  const panel = node("section", null, "panel");
  const title = node("h2");
  title.append(icon("sparkle"), document.createTextNode("Appearance"));
  panel.append(title, node("p", "Your accent color, here and in the Android app."));
  const row = node("div", null, "accent-swatches");
  row.setAttribute("role", "radiogroup");
  row.setAttribute("aria-label", "Accent color");
  const current = () => snapshot.settings?.accent ?? "lime";
  const mark = () => {
    for (const choice of row.children) choice.setAttribute("aria-checked", String(choice.dataset.accent === current()));
  };
  for (const [name, value] of Object.entries(accents)) {
    const choice = node("button", null, "accent-swatch");
    choice.type = "button";
    choice.dataset.accent = name;
    choice.style.setProperty("--swatch", value);
    choice.setAttribute("role", "radio");
    choice.setAttribute("aria-label", accentLabels[name]);
    choice.title = accentLabels[name];
    choice.disabled = !online();
    choice.onclick = () => run(async () => {
      if (name === current()) return;
      const user = username;
      const previous = snapshot.settings;
      applyAccent(name);
      snapshot = {...snapshot, settings: {...previous, accent: name}};
      mark();
      profileVersions.set(user, snapshot.profileVersion);
      try {
        const stored = await saveProfile(user, {settings: {...previous, accent: name}});
        if (username === user) {
          snapshot = {...snapshot, settings: stored.settings, profileVersion: stored.version};
          write("snapshot", snapshot);
        }
      } catch (error) {
        snapshot = {...snapshot, settings: previous};
        applyAccent(previous?.accent);
        mark();
        throw error;
      }
    });
    row.append(choice);
  }
  mark();
  panel.append(row);
  return panel;
}

function updateAccount() {
  applyAccent(snapshot?.settings?.accent);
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

// A refresh answered after a newer one is dropped, so a stale snapshot never wins.
let refreshSeq = 0;
async function refresh(redraw = true) {
  const seq = ++refreshSeq;
  let next;
  try {
    next = await json("/snapshot");
  } catch (error) {
    if (seq === refreshSeq) { refreshFailed = true; updateSync(); }
    throw error;
  }
  if (seq !== refreshSeq) return;
  refreshFailed = false;
  snapshot = next;
  overlayLiveStates();
  if (snapshot.user.username !== username) throw new Error("The signed-in account changed.");
  fetchedAt = Date.now();
  if (snapshot.profileVersion) profileVersions.set(username, snapshot.profileVersion);
  write("snapshot", snapshot);
  overlayPendingHome();
  updateAccount();
  updateSync();
  markNav();
  if (redraw && !["chat", "admin", "settings", "manage"].includes(view) && !homeEdit) render();
  // Once per page load, so a new token (or a revoked one) reaches this device.
  if (!haDirectChecked) { haDirectChecked = true; void loadHaDirect().then(connectHaLive); }
  else connectHaLive();
}

/* ---------- Home Assistant, directly ---------- */
// Tiles and controls call Home Assistant themselves (the default route, and what
// still works while alles is down); the server's outbox is the fallback. The
// address and token stay on this device for that.
let haDirectChecked = false;
let haDirect = (() => {
  try { return JSON.parse(localStorage.getItem("alles.ha") ?? "null"); } catch { return null; }
})();
async function loadHaDirect() {
  if (!snapshot?.user.connectors.homeAssistant || !canWrite("home")) return;
  try {
    haDirect = {...await json("/ha/direct"), user: username};
    try { localStorage.setItem("alles.ha", JSON.stringify(haDirect)); } catch { /* blocked */ }
  } catch (error) {
    // Refused (no token of one's own): the outbox it is. Unreachable: keep what we have.
    if (error.status && error.status < 500) {
      haDirect = {user: username, url: null};
      try { localStorage.removeItem("alles.ha"); } catch { /* blocked */ }
    }
  }
}

/* Live states straight from Home Assistant: the entities on Home come from its
   websocket (`subscribe_entities`) and win over the snapshot's, so tiles are right
   at once and stay right while alles is down. */
const liveStates = new Map();
let haSocket = null, haSocketKey = "", haSocketRetry;
function homeEntities() {
  const ids = new Set();
  for (const shortcut of snapshot?.shortcuts ?? []) {
    const id = shortcut.state?.entityId ?? shortcut.stateEntity ?? shortcut.action?.entity_id;
    if (id) ids.add(id);
  }
  for (const sensor of snapshot?.sensors ?? []) ids.add(sensor.entityId);
  return [...ids].sort();
}
function connectHaLive() {
  if (!haDirect?.url || haDirect.user !== username || !snapshot) return;
  const ids = homeEntities();
  const key = `${haDirect.url}|${ids.join(",")}`;
  if (haSocket && haSocketKey === key && haSocket.readyState <= WebSocket.OPEN) return;
  clearTimeout(haSocketRetry);
  const previous = haSocket;
  haSocket = null;
  previous?.close();
  if (!ids.length) return;
  haSocketKey = key;
  let socket;
  try { socket = new WebSocket(`${haDirect.url.replace(/^http/, "ws")}/api/websocket`); } catch { return; }
  haSocket = socket;
  socket.onmessage = event => {
    let message;
    try { message = JSON.parse(event.data); } catch { return; }
    if (message.type === "auth_required") socket.send(JSON.stringify({type: "auth", access_token: haDirect.token}));
    else if (message.type === "auth_ok") socket.send(JSON.stringify({id: 1, type: "subscribe_entities", entity_ids: ids}));
    else if (message.type === "auth_invalid") socket.close();
    else if (message.type === "event" && message.event) applyLiveStates(message.event);
  };
  socket.onclose = () => {
    if (haSocket !== socket) return;
    haSocket = null;
    haSocketRetry = setTimeout(connectHaLive, 5000);
  };
}
/** Applies a `subscribe_entities` event: `a` adds, `c` changes (`+` set, `-` removed), `r` removes. */
function applyLiveStates(event) {
  for (const [id, entity] of Object.entries(event.a ?? {})) liveStates.set(id, {state: entity.s, attributes: {...entity.a}});
  for (const [id, change] of Object.entries(event.c ?? {})) {
    const entity = liveStates.get(id) ?? {state: null, attributes: {}};
    if (change["+"]) {
      if ("s" in change["+"]) entity.state = change["+"].s;
      if (change["+"].a) Object.assign(entity.attributes, change["+"].a);
    }
    for (const name of change["-"]?.a ?? []) delete entity.attributes[name];
    liveStates.set(id, entity);
  }
  for (const id of event.r ?? []) liveStates.delete(id);
  overlayLiveStates();
  if (!["chat", "admin", "settings", "manage"].includes(view) && !homeEdit) {
    cancelAnimationFrame(applyLiveStates.frame);
    applyLiveStates.frame = requestAnimationFrame(() => render());
  }
}
/** Puts the live states into the snapshot's tiles and sensors. */
function overlayLiveStates() {
  if (!liveStates.size || !snapshot) return;
  for (const shortcut of snapshot.shortcuts ?? []) {
    const live = shortcut.state && liveStates.get(shortcut.state.entityId);
    if (!live?.state) continue;
    shortcut.state = {...shortcut.state, state: live.state};
    const brightness = shortcut.controls?.find(control => control.id === "brightness");
    if (brightness) brightness.value = live.state === "on" && live.attributes.brightness != null
      ? Math.round(Math.min(live.attributes.brightness, 255) * 100 / 255) : brightness.value;
  }
  for (const sensor of snapshot.sensors ?? []) {
    const live = liveStates.get(sensor.entityId);
    if (live?.state) sensor.state = live.state;
  }
}

/** The Home Assistant service call of an outbox action, as the server makes it. */
function haServiceFor({kind, params}) {
  if (kind === "home_toggle") return ["homeassistant", "toggle", {entity_id: params.entityId}];
  if (kind === "run_shortcut") {
    const action = snapshot?.shortcuts?.find(item => item.id === params.shortcutId)?.action;
    const target = {entity_id: action?.entity_id};
    return {toggle: ["homeassistant", "toggle", target], script: ["script", "turn_on", target],
      scene: ["scene", "turn_on", target], service: action && [action.domain, action.service, action.data ?? {}]}[action?.kind] ?? null;
  }
  if (kind !== "tile_control" && kind !== "entity_control") return null;
  const {entityId, control, value} = params;
  const domain = entityId.split(".")[0];
  const target = {entity_id: entityId};
  switch (control) {
    case "toggle": return ["homeassistant", "toggle", target];
    case "run": {
      const call = {scene: ["scene", "turn_on"], script: ["script", "turn_on"], automation: ["automation", "trigger"],
        button: ["button", "press"], input_button: ["input_button", "press"]}[domain];
      return call ? [...call, target] : null;
    }
    case "lock": case "unlock": return ["lock", control, target];
    case "play_pause": return ["media_player", "media_play_pause", target];
    case "start": return ["vacuum", "start", target];
    case "return": return ["vacuum", "return_to_base", target];
    case "open": return ["cover", "open_cover", target];
    case "close": return ["cover", "close_cover", target];
    case "stop": return ["cover", "stop_cover", target];
    case "position": return ["cover", "set_cover_position", {...target, position: value}];
    case "brightness": return ["light", "turn_on", {...target, brightness_pct: value}];
    case "temperature": return ["light", "turn_on", {...target, color_temp_kelvin: value}];
    case "color": return ["light", "turn_on", {...target, rgb_color: [value >> 16, (value >> 8) & 255, value & 255]}];
    default: return null;
  }
}

// Running these twice ends the same as once (Android `HaDirect.Call.repeatable`).
const repeatableServices = new Set(["scene.turn_on", "light.turn_on", "light.turn_off", "switch.turn_on",
  "switch.turn_off", "input_boolean.turn_on", "input_boolean.turn_off", "lock.lock", "lock.unlock", "vacuum.start",
  "vacuum.return_to_base", "cover.open_cover", "cover.close_cover", "cover.stop_cover", "cover.set_cover_position"]);
const repeatable = ([domain, service, data]) =>
  repeatableServices.has(`${domain}.${service}`) && !Object.keys(data).some(name => name.includes("step"));
const homeKinds = new Set(["run_shortcut", "tile_control", "home_toggle", "entity_control"]);
// The age at which the server expires a queued action: never run one later than that.
const maxActionAge = 6 * 60 * 60 * 1000;
const unconfirmed = "Home Assistant didn't confirm it. Check before you try again.";

function markRoute(id, route) {
  write("outbox", outbox().map(item => item.id === id ? {...item, route} : item));
}

/** Whether Home Assistant answers at all: a browser can't tell a lost answer from a call that never left. */
async function haReachable() {
  if (haSocket?.readyState === WebSocket.OPEN) return true;
  try {
    const response = await fetch(`${haDirect.url}/api/`, {
      headers: {Authorization: `Bearer ${haDirect.token}`}, signal: AbortSignal.timeout(3000)});
    return response.ok;
  } catch { return false; }
}

/**
 * Sends an action straight to Home Assistant: "done", "not-run" (the server
 * may take it) or "unknown" (it may have run, so nothing may send it again).
 */
async function sendDirect(action) {
  const call = homeKinds.has(action.kind) ? haServiceFor(action) : null;
  const again = call && repeatable(call);
  // Closed in the middle of a call: it may have run.
  if (action.route === "direct" && !again) return "unknown";
  if (!call || !haDirect?.url || haDirect.user !== username) return "not-run";
  if (Date.now() - action.createdAt > maxActionAge) return "not-run";
  // The server may have run it; only the server knows its id.
  if (action.route === "server" && !again) return "not-run";
  if (!again && !await haReachable()) return "not-run";
  const [domain, service, data] = call;
  markRoute(action.id, "direct");
  let outcome;
  try {
    const response = await fetch(`${haDirect.url}/api/services/${domain}/${service}`, {
      method: "POST", body: JSON.stringify(data), signal: AbortSignal.timeout(6000),
      headers: {Authorization: `Bearer ${haDirect.token}`, "Content-Type": "application/json"},
    });
    // A script whose later step names a missing service gets a 400 too.
    const refused = response.status < 500 ? response.status !== 400 : [502, 503].includes(response.status);
    outcome = response.ok ? "done" : refused ? "not-run" : "unknown";
  } catch {
    outcome = "unknown";
  }
  if (outcome === "unknown" && again) outcome = "not-run";
  if (outcome === "not-run") markRoute(action.id, action.route);
  return outcome;
}

/* ---------- Outbox ---------- */
function describe(action) {
  if (action.kind === "run_shortcut") {
    const shortcut = snapshot?.shortcuts.find(item => item.id === action.params.shortcutId);
    return shortcut ? `${shortcut.title}: done` : "Shortcut ran";
  }
  if (action.kind === "task_close") return "Task completed";
  if (action.kind === "task_reopen") return "Task reopened";
  if (action.kind === "task_add") return "Task added";
  if (action.kind === "grocery_place") return "Grocery item moved";
  return "Done";
}
function enqueue(kind, params, {undo = false} = {}) {
  const tab = actionTabs[kind];
  if (tab && tabInfo(tab) && !canWrite(tab)) {
    toast(readOnlyText(tab), "info");
    render();
    return;
  }
  const queue = outbox();
  const id = crypto.randomUUID();
  if (!undo) recordTaskStep(id, kind, params);
  queue.push({id, createdAt: Date.now(), kind, params});
  write("outbox", queue);
  updateSync();
  if (kind === "task_add" && view === "tasks" && !homeEdit) render();
  void flush();
}
/* ---------- Undo for tasks: completions and grocery moves ---------- */
// Newest last; each step remembers how to take it back. Kept until sign-out.
let taskHistory = [];
function effectiveGroceries() {
  const queued = queuedTaskIds();
  const groceries = (snapshot?.groceries ?? []).filter(task => !queued.has(task.id));
  for (const {kind, params} of outbox()) {
    if (kind !== "grocery_place") continue;
    const index = groceries.findIndex(task => task.id === params.taskId);
    if (index < 0) continue;
    const [task] = groceries.splice(index, 1);
    const before = groceries.findIndex(task => task.id === params.beforeTaskId);
    groceries.splice(before < 0 ? groceries.length : before, 0, {...task, sectionId: params.sectionId});
  }
  return groceries;
}

function recordTaskStep(id, kind, params) {
  let step;
  if (kind === "task_close") {
    const task = [...(snapshot?.tasks ?? []), ...(snapshot?.groceries ?? [])].find(item => item.id === params.taskId)
      ?? (snapshot?.briefing.nextTask?.id === params.taskId ? snapshot.briefing.nextTask : null);
    step = {id, kind, taskId: params.taskId, label: task?.content ?? "task"};
  } else if (kind === "grocery_place") {
    const list = effectiveGroceries();
    const index = list.findIndex(task => task.id === params.taskId);
    if (index < 0) return;
    const task = list[index];
    const next = list[index + 1];
    const section = task.sectionId ?? null;
    step = {id, kind, taskId: task.id, label: task.content, sectionId: section,
      beforeTaskId: next && (next.sectionId ?? null) === section ? next.id : null};
  }
  if (!step) return;
  taskHistory.push(step);
  if (taskHistory.length > 50) taskHistory.shift();
  paintTaskUndo();
}

// Takes back the given step, or the newest one.
function undoTask(id) {
  const index = id ? taskHistory.findIndex(step => step.id === id) : taskHistory.length - 1;
  if (index < 0) return;
  const [step] = taskHistory.splice(index, 1);
  if (step.kind === "task_close") {
    const queue = outbox();
    const at = queue.findIndex(action => action.id === step.id);
    // Not sent yet: just drop it. Sending or sent: reopen the task.
    if (at > 0 || (at === 0 && !flushing)) {
      queue.splice(at, 1);
      write("outbox", queue);
      updateSync();
    } else {
      enqueue("task_reopen", {taskId: step.taskId}, {undo: true});
    }
  } else {
    enqueue("grocery_place", {taskId: step.taskId, sectionId: step.sectionId, beforeTaskId: step.beforeTaskId}, {undo: true});
  }
  for (const old of document.querySelectorAll("#toasts .toast[data-key]")) {
    if (old.dataset.key === `${step.kind}:${step.taskId}`) old.remove();
  }
  // Same key as the sync's own toast, which then replaces this one.
  toast(step.kind === "task_close" ? `Reopened “${step.label}”` : `Moved “${step.label}” back`, "info", [],
    {key: `${step.kind === "task_close" ? "task_reopen" : "grocery_place"}:${step.taskId}`});
  paintTaskUndo();
  if (!["chat", "admin", "settings", "manage"].includes(view) && !homeEdit) render();
}

function paintTaskUndo() {
  for (const element of document.querySelectorAll("[data-task-undo]")) element.hidden = !taskHistory.length;
}

/* A click on a dialog's backdrop dismisses it, as Escape does: the press and
   the release both outside the dialog, so selecting text inside never closes it. */
let backdropPress = null;
document.addEventListener("pointerdown", event => {
  backdropPress = event.target instanceof HTMLDialogElement && outsideDialog(event.target, event) ? event.target : null;
}, true);
document.addEventListener("click", event => {
  const dialog = backdropPress;
  backdropPress = null;
  if (!dialog?.open || event.target !== dialog || !outsideDialog(dialog, event)) return;
  if (dialog.requestClose) dialog.requestClose();
  else if (dialog.dispatchEvent(new Event("cancel", {cancelable: true}))) dialog.close();
});

function outsideDialog(dialog, {clientX: x, clientY: y}) {
  const box = dialog.getBoundingClientRect();
  return x < box.left || x > box.right || y < box.top || y > box.bottom;
}

document.addEventListener("keydown", event => {
  if (view !== "tasks" || homeEdit || !(event.ctrlKey || event.metaKey) || event.altKey || event.shiftKey) return;
  if (event.key.toLowerCase() !== "z" || !taskHistory.length) return;
  if (event.target.closest?.("input, textarea, select, [contenteditable]") || document.querySelector("dialog[open]")) return;
  event.preventDefault();
  undoTask();
});

async function flush() {
  if (flushing || !token || !username) return;
  flushing = true;
  try {
    await flushHomeLayout();
    while (token) {
      const [action] = outbox();
      if (!action) break;
      let failure;
      // Home Assistant first, directly; alles is the fallback.
      const outcome = await sendDirect(action);
      const direct = outcome !== "not-run";
      if (outcome === "unknown") failure = unconfirmed;
      if (!direct) try {
        const {id, createdAt, kind, params} = action;
        if (homeKinds.has(kind)) markRoute(id, "server");
        const result = await json("/actions", {method: "POST", body: {id, createdAt, kind, params}});
        if (result.status !== "done") failure = result.error || `Action ${result.status}.`;
      } catch (error) {
        if (!error.status || error.status === 429 || error.status >= 500) {
          // Down or refusing: it did not run, so Home Assistant may be asked directly again.
          if ([429, 502, 503].includes(error.status)) markRoute(action.id, undefined);
          toast("Saved. It will sync when the connection returns.", "info", [], {key: "outbox-queued"});
          break;
        }
        if (error.status === 401) { forgetAccount(); break; }
        failure = error.message;
      }
      write("outbox", outbox().filter(item => item.id !== action.id));
      updateSync();
      // One toast per tile or task: a repeated tap replaces it instead of stacking.
      const subject = action.params?.shortcutId ?? action.params?.taskId;
      const key = subject ? `${action.kind}:${subject}` : undefined;
      const undoable = !failure && taskHistory.some(step => step.id === action.id);
      if (failure) {
        taskHistory = taskHistory.filter(step => step.id !== action.id);
        paintTaskUndo();
        toast(failure, "error", [], {key});
      } else toast(describe(action), "success", undoable ? [{title: "Undo", command: "undo_task", args: {id: action.id}}] : [], {key});
      // A direct call skipped alles: give the change a moment to reach it (its
      // live event refreshes too), else the snapshot still shows the old state.
      if (direct) setTimeout(() => void refresh().catch(() => {}), 1500);
      else await refresh().catch(() => {});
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
function placeIndicator(instant = false, active = document.querySelector('.nav a[aria-current="page"]')) {
  const indicator = $(".nav-indicator");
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
// Three taps on TV show a hidden Stash tab until three taps on Stash (or a reload).
let stashPeek = false;
// The order just dragged into place, until the snapshot has it.
let draggedTabOrder = null;
// The tab bar in the user's order (the server lists `tabs` in it); Admin stays last.
function orderNav() {
  const nav = $("#navigation");
  const ids = draggedTabOrder ?? (snapshot?.tabs ?? []).map(tab => tab.id === "home" ? "today" : tab.id);
  if (!ids.length) return;
  const links = [...nav.querySelectorAll("a[data-view]")];
  const rank = link => link.dataset.view === "admin" ? 1e9
    : ids.includes(link.dataset.view) ? ids.indexOf(link.dataset.view) : 1000 + links.indexOf(link);
  const sorted = [...links].sort((a, b) => rank(a) - rank(b));
  if (sorted.some((link, index) => link !== links[index])) nav.append(...sorted);
}
function markNav() {
  orderNav();
  for (const tab of document.querySelectorAll(".nav a[data-view]")) {
    const id = tab.dataset.view;
    if (id === "admin") tab.hidden = !snapshot?.user.admin;
    else if (tabIds.includes(id) && snapshot) tab.hidden = !tabInfo(id) || (tabInfo(id).hidden && !(id === "stash" && stashPeek));
    if (tab.dataset.view === (view === "manage" ? "admin" : view)) tab.setAttribute("aria-current", "page");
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
  $("dialog.group-panel[open]")?.refresh?.();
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
  if (view !== "stash" || !tabInfo("stash")) {
    stopStashPreview?.();
    stashDialog?.close();
    void stashPlayer?.close();
  }
  if (tvDetailsDialog && (
    view !== tvDetailsDialog.dataset.page || !tabInfo(view) ||
    (tvDetailsDialog.dataset.route && tvDetailsDialog.dataset.route !== location.pathname)
  )) tvDetailsDialog.close();
  if (snapshot && tabIds.includes(view) && !tabInfo(view)) {
    disposeLocationMaps(content);
    content.replaceChildren(node("h1", tabLabels[view], "page-title"),
      empty("lock", `${tabLabels[view]} isn't available to you.`, "Ask an admin if you need it."));
    return;
  }
  if (view === "chat" && snapshot?.user.connectors.hermes && content.querySelector(".chat")) {
    void run(renderChat);
    return;
  }
  // The Files tab keeps its folder on a snapshot refresh; it reloads when the folder changes.
  if (view === "files" && tabInfo("files") && content.querySelector(".files-view")?.dataset.path === filesPath()) return;
  if (view === "stash" && tabInfo("stash") && pageEdit?.page !== "stash") {
    const current = content.querySelector(".stash-library");
    const sameLayout = current?.dataset.layout === JSON.stringify(snapshot?.settings?.stashSections ?? null);
    const needsDetails = stashDownloadPath.test(location.pathname) && tvDetailsDialog?.dataset.route !== location.pathname;
    if (sameLayout && !needsDetails) return;
  }
  disposeLocationMaps(content);
  content.replaceChildren();
  content.classList.remove("first-load");
  if (!snapshot) { content.append(loading()); return; }
  if (view === "today") renderToday(content);
  else if (view === "tasks") renderTasks(content);
  else if (view === "tv") renderTv(content);
  else if (view === "stash") renderStash(content);
  else if (view === "files") renderFiles(content);
  else if (view === "settings") renderSettings(content);
  else if (view === "manage") {
    if (snapshot.user.admin) void run(() => renderManage(content));
    else content.append(node("h1", "Manage", "page-title"), empty("shield", "Only admins can manage other people's apps."));
  }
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
  const {briefing, shortcuts} = snapshot;
  if (firstToday) { content.classList.add("first-load"); firstToday = false; }
  if (homeEdit && homeEdit.user !== username) homeEdit = null;
  // A group's editor opened from its panel edits without putting Home in edit mode.
  const editing = !!homeEdit && !homeEdit.scoped;

  const toolbar = node("div", null, "today-toolbar");
  // Editing: a title instead of the date, and the bar stays below the top bar.
  toolbar.append(editing ? node("h2", "Edit Home", "today-toolbar-title") : node("time", briefing.dateLabel));
  if (editing) {
    toolbar.classList.add("is-editing");
    toolbar.style.top = `${document.querySelector(".topbar")?.offsetHeight ?? 0}px`;
    const end = node("div", null, "today-toolbar-end");
    end.append(homeEditStatus(), homeHistoryButtons(), button("Done", stopHomeEdit, "button primary", "check"));
    toolbar.append(end);
  } else {
    // Offline too: layout changes wait on this device until it is back online.
    if (!homeEdit) toolbar.append(button("Edit", () => { startHomeEdit(); render(); }, "button ghost", "edit"));
  }
  content.append(toolbar);

  const layout = dashboardSections();
  const titleFor = section => snapshot.homeLayout?.find(entry => entry.kind === section)?.title
    || (snapshot.homeLayout ? null : layout.find(entry => entry.section === section)?.title)
    || dashboardLabels[section];
  const head = node("header", null, "briefing");
  const briefingTitle = snapshot.homeLayout
    ? snapshot.homeLayout.find(entry => entry.kind === "briefing")?.title
    : layout.find(entry => entry.section === "briefing")?.title;
  if (briefingTitle) head.append(sectionTitle(briefingTitle));
  const greeting = node("h1", null, "greeting");
  for (const line of briefing.greeting.split(/,\s+/).map((part, index, all) => index < all.length - 1 ? `${part},` : part)) {
    greeting.append(node("span", line, "line"));
  }
  head.append(greeting);
  const sections = {briefing: head};

  const rest = node("div", null, "today-rest");
  const queued = queuedTaskIds();
  const next = briefing.nextTask;
  if (next && !queued.has(next.id)) {
    const card = node("article", null, "next-up");
    const body = node("div", null, "body");
    body.append(node("p", next.time ? `${titleFor("nextUp")} at ${next.time}` : titleFor("nextUp"), "next-up-label"), node("p", next.content, "next-up-content"));
    const done = iconButton("check", "Mark done", async () => {
      card.classList.add("done");
      await new Promise(resolve => setTimeout(resolve, reducedMotion.matches ? 0 : 450));
      enqueue("task_close", {taskId: next.id});
    }, "icon-button check");
    card.append(body, done);
    sections.nextUp = card;
  }

  const tiles = node("div", null, "tiles");
  for (const {section, visible} of overviewCards()) {
    if (!visible) continue;
    const card = overviewTile(section, queued);
    if (card) tiles.append(card);
  }
  if (tiles.children.length) {
    const overview = node("section");
    const title = layout.find(entry => entry.section === "overview")?.title;
    if (title) overview.append(sectionTitle(title));
    overview.append(tiles);
    sections.overview = overview;
  }

  const quick = shortcuts.filter(item => item.pinned);
  const quickRow = quick.length ? quick : shortcuts.slice(0, 4);
  if (quickRow.length) {
    const section = node("section");
    section.append(sectionTitle(titleFor("quickActions")));
    const row = node("div", null, "quick");
    const queuedShortcuts = queuedShortcutIds();
    for (const shortcut of quickRow) {
      const chip = button(shortcut.title, async () => {
        if (!await askTile(shortcut)) return;
        chip.classList.add("queued");
        enqueue("run_shortcut", {shortcutId: shortcut.id});
      }, "chip-button", tileIcon(shortcut));
      chip.dataset.slot = shortcut.color;
      chip.classList.toggle("queued", queuedShortcuts.has(shortcut.id));
      attachTileControls(chip, shortcut);
      row.append(chip);
    }
    section.append(row);
    sections.quickActions = section;
  }

  if (briefing.people.length || briefing.highlights.length) {
    const section = node("section");
    section.append(sectionTitle(titleFor("aroundTheHouse")));
    if (briefing.people.length) {
      const people = node("div", null, "people");
      for (const person of briefing.people) {
        const chip = node("span", null, `person${person.home ? " home" : ""}`);
        attachMenu(chip, () => personMenu(person), person.name);
        chip.append(face(node("span", null, "initial"), person.name, person.avatar), node("span", person.name), node("small", person.home ? "home" : "away"));
        people.append(chip);
      }
      section.append(people);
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
      section.append(grid);
    }
    sections.aroundTheHouse = section;
  }
  if (editing) {
    content.append(homeEditView(sections));
    return;
  }
  // Announcements show at the top unless the Announcements tile is on Home.
  const announcementsPlaced = normalizeHomeLayout(snapshot.homeLayout ?? [])
    .some(section => section.visible && section.cards.some(card => card.visible && card.kind === "overview" && card.id === "announcements"));
  if (snapshot.announcements?.length && !announcementsPlaced) {
    const banner = announcementsTile();
    banner.classList.add("is-banner");
    content.append(banner);
  }
  if (snapshot.homeLayout) {
    const queuedShortcuts = queuedShortcutIds();
    for (const section of normalizeHomeLayout(snapshot.homeLayout).filter(entry => entry.visible)) {
      const panel = sections[section.kind];
      const grid = node("div", null, "home-layout-cards");
      for (const item of section.cards.filter(card => card.visible)) {
        const card = homeLayoutTile(item, queued, queuedShortcuts);
        if (card) grid.append(sizeHomeTile(card, item, section));
      }
      if (!panel && !grid.children.length) continue;
      const group = node("section", null, "home-layout-section");
      let titled = false;
      if (panel) group.append(panel);
      // The greeting and Next up came from sections that never showed a heading.
      else if (section.title || !["briefing", "nextUp"].includes(section.id)) {
        group.append(sectionTitle(section.title || dashboardLabels[section.id] || "Section"));
        titled = true;
      }
      if (grid.children.length) group.append(grid);
      // A section with a heading can fold to it.
      rest.append(titled ? collapsible(group, "home", section.id, !!section.collapsed) : group);
    }
  } else for (const {section, visible} of layout) {
    if (!visible) continue;
    if (["bookmarks", "shortcuts"].includes(section) && snapshot.dashboardItems?.length) {
      const group = mixedTileSection(section, titleFor(section));
      if (group) rest.append(group);
    } else if (section === "shortcuts") {
      if (tabInfo("home") && snapshot.user.connectors.homeAssistant) renderHomeShortcuts(rest, titleFor(section));
    } else {
      const widget = section === "bookmarks" ? bookmarkSection(titleFor(section)) : sections[section];
      if (widget) rest.append(widget);
    }
  }
  if (!rest.children.length) rest.append(empty("sun", "No sections to show.",
    online() ? "Choose Edit to show sections on Home." : ""));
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

function overviewTile(section, queued) {
  const {briefing, tasks, user} = snapshot;
  if (section === "nextUp") {
    const next = briefing.nextTask;
    if (next && !queued.has(next.id)) return nextUpTile(next);
    // Nothing due: say so instead of leaving a gap.
    return user.connectors.todoist ? caughtUpTile() : null;
  }
  if (section === "announcements" && snapshot.announcements?.length) return announcementsTile();
  if (section === "resume" && tabInfo("tv")) return resumeTile();
  if (section === "weather" && briefing.weather) {
    const {condition, temperature, unit} = briefing.weather;
    const result = tile("div", weatherIcon(condition),
      temperature == null ? "—" : `${Math.round(temperature)}${unit ?? "°"}`, condition, "sun");
    // A tap, a right-click or a long-press opens the forecast.
    result.classList.add("weather-tile");
    result.tabIndex = 0;
    result.setAttribute("role", "button");
    result.setAttribute("aria-label", `Weather: ${condition}. Open the forecast`);
    result.onclick = () => void weatherDialog();
    result.addEventListener("contextmenu", event => { event.preventDefault(); void weatherDialog(); });
    result.addEventListener("keydown", event => {
      if (event.key === "Enter" || event.key === " ") { event.preventDefault(); void weatherDialog(); }
    });
    return result;
  }
  if (section === "haSearch" && user.connectors.homeAssistant && tabInfo("home")) {
    const result = node("button", null, "tile ha-search-tile");
    result.type = "button";
    result.dataset.slot = "sky";
    const text = node("div");
    text.append(node("div", "Search", "tile-value"), node("div", "Home Assistant", "tile-label"));
    result.append(icon("search"), text);
    result.setAttribute("aria-label", "Search Home Assistant");
    result.onclick = () => haSearchDialog();
    return result;
  }
  if (section === "tasks" && user.connectors.todoist) {
    const open = tasks.filter(task => !queued.has(task.id));
    const overdue = open.filter(isOverdue).length;
    return tile("a", "tasks", String(open.length),
      overdue ? `${overdue} overdue` : open.length === 1 ? "task due today" : "tasks due today", "sky", "/tasks");
  }
  if (section === "overdue" && user.connectors.todoist) {
    const overdue = tasks.filter(task => !queued.has(task.id) && isOverdue(task)).length;
    return tile("a", "alert", String(overdue), overdue === 1 ? "overdue task" : "overdue tasks", overdue ? "coral" : "sky", "/tasks");
  }
  if (section === "groceries" && Array.isArray(snapshot.groceries)) {
    const open = snapshot.groceries.filter(task => !queued.has(task.id)).length;
    return tile("a", "cart", String(open), open === 1 ? "grocery item" : "grocery items", "lime", "/tasks");
  }
  if (section === "peopleAtHome" && briefing.people.length) {
    const home = briefing.people.filter(person => person.home).length;
    return tile("div", "home", `${home}/${briefing.people.length}`, "people at home", "coral");
  }
  return null;
}

/** The greeting as a tile: large shows it with the summary, small just the summary. */
/** The next task due today, ticked off from the tile itself. */
function nextUpTile(next) {
  const card = node("article", null, "next-up next-up-tile");
  const body = node("div", null, "body");
  // "Next up" and the time apart, so a small tile can keep just the time.
  const label = node("p", null, "next-up-label");
  label.append(node("span", overviewLabels.nextUp, "next-up-word"));
  if (next.time) label.append(node("span", next.time, "next-up-time"));
  body.append(label, node("p", next.content, "next-up-content"));
  const done = iconButton("check", "Mark done", async event => {
    event?.stopPropagation?.();
    card.classList.add("done");
    await new Promise(resolve => setTimeout(resolve, reducedMotion.matches ? 0 : 450));
    enqueue("task_close", {taskId: next.id});
  }, "icon-button check");
  card.append(body, done);
  // A tap opens the task's details, as in Tasks; the check completes it.
  card.tabIndex = 0;
  card.setAttribute("role", "button");
  card.setAttribute("aria-label", `Next up: ${next.content}. Open the task`);
  card.onclick = () => void taskSheet(next.id);
  card.addEventListener("keydown", event => {
    if (event.target === card && (event.key === "Enter" || event.key === " ")) { event.preventDefault(); void taskSheet(next.id); }
  });
  return card;
}

const announcementLevels = {info: {label: "Info", icon: "mdi:information", slot: "sky"},
  warning: {label: "Warning", icon: "mdi:alert", slot: "sun"},
  critical: {label: "Critical", icon: "mdi:alert-octagon", slot: "coral"}};

/**
 * Admin: put an announcement on people's Home (everyone, one person or one of
 * their devices) at a level, optionally also as a notification; the active
 * ones with Clear.
 */
function adminAnnouncementsPanel() {
  const panel = node("section", null, "panel");
  panel.dataset.slot = "sun";
  const title = node("h2");
  title.append(icon("mdi:bullhorn"), document.createTextNode("Announcements"));
  panel.append(title, node("p", "Shows on Home until you clear it or the person dismisses it."));
  let devices = [];
  const everyone = {id: "", title: "Everyone", brand: "all"};
  const recipientPicker = adminChoicePicker("For", item => item.avatar !== undefined
    ? face(node("span", null, "recipient-mark"), item.title, item.avatar) : notificationDeviceIcon("all"),
  {onSelect: () => updateDevices()});
  recipientPicker.update([everyone, ...recipients.map(person => ({id: person.username, title: person.displayName, avatar: person.avatar}))], "");
  const devicePicker = adminChoicePicker("Device", item => notificationDeviceIcon(item.brand), {unavailable: "All devices"});
  const updateDevices = () => {
    const user = recipientPicker.value();
    const own = devices.filter(device => user && device.username === user);
    devicePicker.update([{id: "", title: "All devices", brand: "all"}, ...own.map(device => ({
      id: device.id, title: deviceBrowserNames[device.browser] ?? device.name,
      brand: device.type === "android" ? "android" : device.browser ?? "web",
      detail: device.id.slice(-4),
    }))], "");
    devicePicker.wrap.hidden = !user;
  };
  updateDevices();
  void json("/admin/notify/devices").then(list => { devices = list; updateDevices(); }).catch(() => {});

  let level = "info";
  const levels = node("div", null, "segmented announcement-levels");
  levels.setAttribute("role", "radiogroup");
  levels.setAttribute("aria-label", "Level");
  const drawLevels = () => levels.replaceChildren(...Object.entries(announcementLevels).map(([id, {label, icon: glyph}]) => {
    const choice = node("button", null, "segment");
    choice.type = "button";
    choice.dataset.level = id;
    choice.setAttribute("role", "radio");
    choice.setAttribute("aria-checked", String(level === id));
    choice.append(icon(glyph), document.createTextNode(label));
    choice.onclick = () => { level = id; drawLevels(); };
    return choice;
  }));
  drawLevels();
  const heading = node("input");
  heading.maxLength = 120;
  heading.placeholder = "Optional";
  const message = node("textarea");
  message.maxLength = 2000;
  message.required = true;
  message.placeholder = "The washing machine is done";
  const field = (label, control) => {
    const wrap = node("label", null, "field");
    wrap.append(node("span", label), control);
    return wrap;
  };
  const notifyRow = node("label", null, "switch-row");
  const notifyToggle = node("input");
  notifyToggle.type = "checkbox";
  notifyToggle.className = "switch";
  const notifyText = node("span");
  notifyText.append(node("strong", "Also send a notification"), node("small", "Off: it only shows on Home."));
  notifyRow.append(notifyText, notifyToggle);
  const list = node("div", null, "requests announcement-admin-list");
  const drawList = async () => {
    const items = await json("/admin/announcements");
    list.replaceChildren(...items.map(item => {
      const info = announcementLevels[item.level] ?? announcementLevels.info;
      const row = node("article", null, "request announcement");
      row.dataset.level = item.level;
      const glyph = node("span", null, "glyph");
      glyph.append(icon(info.icon));
      const text = node("div", null, "announcement-text");
      const target = item.recipient ? displayName(item.recipient) + (item.deviceName ? ` (${item.deviceName})` : "") : "Everyone";
      const seen = item.dismissedBy?.length ? ` · dismissed by ${item.dismissedBy.map(displayName).join(", ")}` : "";
      text.append(node("strong", item.title || info.label), node("p", item.message, "announcement-message"),
        node("small", `${target} · ${new Date(item.createdAt).toLocaleString(undefined, {dateStyle: "short", timeStyle: "short"})}${seen}`, "muted"));
      const clear = button("Clear", async () => {
        await api(`/admin/announcements/${encodeURIComponent(item.id)}`, {method: "DELETE"});
        toast("Announcement cleared", "info");
        await drawList();
        void refresh().catch(() => {});
      }, "button ghost", "trash");
      row.append(glyph, text, clear);
      return row;
    }));
  };
  const send = button("Announce", async () => {
    if (!message.value.trim()) throw new Error("Write a message.");
    const recipient = recipientPicker.value() || undefined;
    await api("/admin/announcements", {method: "POST", body: {
      recipient, deviceId: (recipient && devicePicker.value()) || undefined, level,
      title: heading.value.trim(), message: message.value.trim(), notify: notifyToggle.checked,
    }});
    heading.value = "";
    message.value = "";
    notifyToggle.checked = false;
    toast(`Announced to ${recipient ? displayName(recipient) : "everyone"}`, "info");
    await drawList();
    void refresh().catch(() => {});
  }, "button primary", "mdi:bullhorn");
  panel.append(recipientPicker.wrap, devicePicker.wrap, node("span", "Level", "field-label"), levels,
    field("Title", heading), field("Message", message), notifyRow, send, list);
  void drawList().catch(() => {});
  return panel;
}

/**
 * What Jellyfin would resume: the latest started movie or episode, with its
 * still and progress; a tap plays it on. From the TV page's saved copy,
 * refreshed in the background.
 */
let resumeLoading = null;
function resumeTile() {
  const cached = read(key("tv"), null);
  // Fetch at most every five minutes, and redraw once it is here.
  if (online() && !resumeLoading && (!cached || Date.now() - (cached.fetchedAt ?? 0) > 5 * 60 * 1000)) {
    resumeLoading = loadTv().then(() => { if (view === "today" && !homeEdit) render(); })
      .catch(() => {}).finally(() => { setTimeout(() => { resumeLoading = null; }, 60 * 1000); });
  }
  const item = cached?.watching?.resume?.[0];
  const card = node("button", null, "resume-tile");
  card.type = "button";
  if (!item) {
    card.append(icon("play"), node("span", cached ? "Nothing to resume" : "Resume watching", "resume-title"));
    card.onclick = () => { setRoute("/tv"); void run(renderRoute); };
    return card;
  }
  const art = artwork(item.thumb ?? item.poster, "resume-art", item.title);
  const text = node("span", null, "resume-text");
  text.append(node("span", "Resume", "resume-label"), node("strong", item.title, "resume-title"));
  if (item.subtitle) text.append(node("span", item.subtitle, "resume-subtitle"));
  const play = node("span", null, "resume-play");
  play.append(icon("play"));
  const bar = node("span", null, "resume-progress");
  bar.style.setProperty("--progress", String(item.progress ?? 0));
  card.append(art, text, play, bar);
  card.setAttribute("aria-label", `Resume ${item.title}${item.subtitle ? `, ${item.subtitle}` : ""}`);
  card.onclick = () => void run(() => playItem(item));
  return card;
}

/** The most urgent announcement (and how many more); a tap lists them all. */
function announcementsTile() {
  const list = snapshot.announcements ?? [];
  const top = list[0];
  const level = announcementLevels[top.level] ?? announcementLevels.info;
  const card = node("button", null, "announcement-tile");
  card.type = "button";
  card.dataset.level = top.level;
  const glyph = node("span", null, "glyph");
  glyph.append(icon(level.icon));
  const text = node("span", null, "announcement-text");
  text.append(node("strong", top.title || level.label), node("span", top.message, "announcement-message"));
  card.append(glyph, text);
  if (list.length > 1) card.append(node("span", `+${list.length - 1}`, "announcement-more"));
  card.setAttribute("aria-label", `${list.length} announcement${list.length === 1 ? "" : "s"}: ${top.title || level.label}. ${top.message}`);
  card.onclick = announcementsSheet;
  return card;
}

/** Every active announcement, each with Dismiss (hides it for you). */
function announcementsSheet() {
  if (document.querySelector("dialog.announcements-sheet")) return;
  const dialog = node("dialog", null, "sheet announcements-sheet");
  dialog.setAttribute("aria-label", "Announcements");
  const body = node("div", null, "sheet-body");
  const head = node("div", null, "sheet-head");
  head.append(node("h2", "Announcements"), closeButton(() => dialog.close()));
  const list = node("div", null, "announcement-list");
  const draw = () => {
    list.replaceChildren();
    const items = snapshot.announcements ?? [];
    if (!items.length) { dialog.close(); return; }
    for (const item of items) {
      const level = announcementLevels[item.level] ?? announcementLevels.info;
      const row = node("article", null, "announcement");
      row.dataset.level = item.level;
      const glyph = node("span", null, "glyph");
      glyph.append(icon(level.icon));
      const text = node("div", null, "announcement-text");
      const when = new Date(item.createdAt).toLocaleString(undefined, {dateStyle: "medium", timeStyle: "short"});
      text.append(node("strong", item.title || level.label), node("p", item.message, "announcement-message"),
        node("small", `${level.label} · ${item.authorName || item.author} · ${when}`, "muted"));
      const dismiss = button("Dismiss", async () => {
        if (!online()) throw new Error("Dismissing needs a connection.");
        await api(`/announcements/${encodeURIComponent(item.id)}/dismiss`, {method: "POST"});
        snapshot = {...snapshot, announcements: (snapshot.announcements ?? []).filter(entry => entry.id !== item.id)};
        draw();
        render();
        void refresh().catch(() => {});
      }, "button ghost", "check");
      row.append(glyph, text, dismiss);
      list.append(row);
    }
  };
  draw();
  body.append(head, list);
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  document.body.append(dialog);
  dialog.showModal();
}

/** Next up with nothing due: a calm "All caught up"; a tap opens Tasks. */
function caughtUpTile() {
  const card = node("article", null, "next-up next-up-tile is-caught-up");
  const body = node("div", null, "body");
  const label = node("p", null, "next-up-label");
  label.append(node("span", overviewLabels.nextUp, "next-up-word"));
  body.append(label, node("p", "All caught up", "next-up-content"));
  const mark = node("span", null, "caught-up-mark");
  mark.append(icon("check"));
  card.append(body, mark);
  card.tabIndex = 0;
  card.setAttribute("role", "link");
  card.setAttribute("aria-label", "Next up: all caught up. Open Tasks");
  const open = () => { setRoute("/tasks"); void run(renderRoute); };
  card.onclick = open;
  card.addEventListener("keydown", event => {
    if (event.target === card && (event.key === "Enter" || event.key === " ")) { event.preventDefault(); open(); }
  });
  return card;
}

function weatherIcon(condition = "") {
  if (/night/i.test(condition)) return "moon";
  if (/sun|clear/i.test(condition)) return "sun";
  if (/snow|hail/i.test(condition)) return "snow";
  if (/lightning|thunder/i.test(condition)) return "bolt";
  return "cloud";
}

/* ---------- Home Assistant: search, entity dialog, sensors ---------- */

const homeSensor = id => snapshot.sensors?.find(entity => entity.entityId === id);
const sensorName = entity => entity?.friendlyName || entity?.name;

/** An entity's glyph from its domain and device class. */
function sensorIcon(entity) {
  if (entity?.icon) return entity.icon;
  const kind = entity?.attributes?.device_class ?? entity?.deviceClass;
  const domain = (entity?.entityId ?? "").split(".")[0];
  return {temperature: "thermometer", humidity: "cloud", power: "bolt", energy: "bolt", battery: "bolt",
    illuminance: "sun", door: "lock", window: "home", lock: "lock", motion: "users", occupancy: "users",
    presence: "users", moisture: "cloud", timestamp: "clock", duration: "clock"}[kind]
    ?? {light: "bulb", switch: "bolt", fan: "repeat", cover: "expand", lock: "lock", scene: "sparkle", script: "play",
      button: "play", input_button: "play", input_boolean: "bolt", automation: "repeat", media_player: "music",
      vacuum: "home", climate: "thermometer", humidifier: "cloud", siren: "bell", binary_sensor: "eye",
      counter: "bolt", input_number: "bolt"}[domain] ?? "bolt";
}

/** On and off as a binary sensor of that device class says it. */
const binaryWords = {door: ["Open", "Closed"], garage_door: ["Open", "Closed"], window: ["Open", "Closed"], opening: ["Open", "Closed"],
  motion: ["Detected", "Clear"], occupancy: ["Detected", "Clear"], presence: ["Home", "Away"], moisture: ["Wet", "Dry"],
  lock: ["Unlocked", "Locked"], battery: ["Low", "Normal"], problem: ["Problem", "OK"], smoke: ["Smoke", "Clear"],
  connectivity: ["Connected", "Disconnected"], plug: ["Plugged in", "Unplugged"], running: ["Running", "Not running"]};

/** A reading as people say it: numbers rounded, units attached. */
function sensorValue(state, unit, entity) {
  if (state == null || state === "unavailable" || state === "unknown") return "—";
  if ((entity?.entityId ?? "").startsWith("binary_sensor.") && (state === "on" || state === "off")) {
    const words = binaryWords[entity.attributes?.device_class ?? entity.deviceClass] ?? ["On", "Off"];
    return words[state === "on" ? 0 : 1];
  }
  const number = Number(state);
  const text = state !== "" && Number.isFinite(number)
    ? number.toLocaleString(undefined, {maximumFractionDigits: Math.abs(number) >= 100 ? 0 : 1})
    : state.replaceAll("_", " ");
  return unit ? `${text}${unit === "%" || unit.startsWith("°") ? "" : " "}${unit}` : text;
}

function sensorTile(entity) {
  const element = node("button", null, "shortcut highlight-tile sensor-tile");
  element.type = "button";
  element.dataset.slot = "sun";
  const glyph = node("span", null, "glyph");
  glyph.append(icon(sensorIcon(entity)));
  const value = sensorValue(entity.state, entity.unit, entity);
  const text = node("span");
  text.append(node("span", value, "title"), node("span", sensorName(entity) ?? entity.entityId, "subtitle"));
  element.append(glyph, text);
  element.setAttribute("aria-label", `${sensorName(entity) ?? entity.entityId}: ${value}. Open its history`);
  element.onclick = () => sensorDialog(entity.entityId);
  return element;
}

/** A Home tile's menu: what the tile does (run, controls, history, open...), then Edit. */
function homeCardMenu(card, element) {
  const entries = [];
  const openRoute = path => { setRoute(path); void run(renderRoute); };
  if (card.kind === "shortcut") {
    const shortcut = dashboardItemData(card);
    if (shortcut) {
      // Its real action (Toggle, Run, Activate...), without "Ask first": holding was deliberate.
      entries.push({label: tileActionLabel(shortcut), icon: tileIcon(shortcut), run: () => {
        element.dataset.asked = "true";
        element.click();
      }});
      entries.push({label: "Controls", icon: "mdi:tune-variant", run: () => showTileControls(shortcut, element)});
    }
  } else if (card.kind === "bookmark") {
    const bookmark = dashboardItemData(card);
    if (bookmark) entries.push({label: "Open", icon: bookmark.kind === "page" ? pageIcon(bookmark.target) : "external",
      run: async () => {
        if (!await askCard(card)) return;
        if (bookmark.kind === "page") openRoute(notificationAppPath(bookmark.target) ?? "/"); else openExternal(bookmark.target);
      }});
  } else if (card.kind === "group") {
    entries.push({label: "Open", icon: "mdi:folder-open-outline", run: () => groupPanel(card, element)});
  } else if (card.kind === "sensor") {
    entries.push({label: "History", icon: "clock", run: () => sensorDialog(card.id)});
  } else if (card.kind === "person") {
    const person = homePerson(card.id);
    if (person) entries.push(...personMenu(person).filter(entry => !entry.disabled));
  } else if (card.kind === "overview") {
    const next = snapshot.briefing.nextTask;
    const actions = {
      weather: [{label: "Forecast", icon: "sun", run: () => void weatherDialog()}],
      haSearch: [{label: "Search", icon: "search", run: () => haSearchDialog()}],
      tasks: [{label: "Open Tasks", icon: "tasks", run: () => openRoute("/tasks")}],
      overdue: [{label: "Open Tasks", icon: "tasks", run: () => openRoute("/tasks")}],
      groceries: [{label: "Open Tasks", icon: "cart", run: () => openRoute("/tasks")}],
      nextUp: next ? [{label: "Open task", icon: "tasks", run: () => void taskSheet(next.id)},
        {label: "Mark done", icon: "check", run: async () => { if (await askCard(card)) enqueue("task_close", {taskId: next.id}); }}]
        : [{label: "Open Tasks", icon: "tasks", run: () => openRoute("/tasks")}],
      announcements: [{label: "Show all", icon: "mdi:bullhorn", run: () => announcementsSheet()}],
      resume: [{label: "Open TV", icon: "tv", run: () => openRoute("/tv")}],
      peopleAtHome: [],
    }[card.id] ?? [];
    const item = card.id === "resume" ? read(key("tv"), null)?.watching?.resume?.[0] : null;
    if (item) entries.unshift({label: "Play", icon: "play", run: async () => { if (await askCard(card)) await playItem(item); }});
    entries.push(...actions);
  }
  return [...entries, ...homeEditEntry(card)];
}

/** "Edit" and "Reorder" for every tile's menu: Edit goes into edit mode and the tile's
    editor (Customize, the bookmark's or the Home Assistant tile's), Reorder just into edit
    mode, to drag tiles around. */
function homeEditEntry(card) {
  if (!canWrite("home")) return [];
  return [{label: "Edit", icon: "edit", run: () => {
    if (!homeEdit) startHomeEdit();
    render();
    const placed = homeCardPlacement(card);
    if (placed) openHomeCard(placed.card, placed.section);
  }}, {label: "Reorder", icon: "mdi:drag", run: () => {
    if (!homeEdit) startHomeEdit();
    render();
  }}];
}

/** A dialog with a search field over `/ha/entities`; `pick` gets the entity. */
function entitySearchDialog({title, placeholder, kind, exclude = new Set(), pick, className}) {
  const dialog = node("dialog", null, `sheet entity-search ${className ?? ""}`);
  dialog.setAttribute("aria-label", title);
  const body = node("div", null, "sheet-body");
  const head = node("div", null, "sheet-head");
  head.append(node("h2", title), closeButton(() => dialog.close()));
  const field = node("label", null, "composer-line search-line");
  const input = node("input");
  input.type = "search";
  input.placeholder = placeholder;
  input.setAttribute("aria-label", placeholder);
  input.autocomplete = "off";
  input.enterKeyHint = "search";
  field.append(icon("search"), input);
  const list = node("div", null, "home-add-list entity-search-list");
  list.setAttribute("aria-live", "polite");
  body.append(head, field, list);
  let generation = 0, timer;
  const load = async () => {
    const mine = ++generation;
    if (!online()) { list.replaceChildren(node("p", "Search needs a connection.", "muted")); return; }
    try {
      const hits = (await json(`/ha/entities?kind=${kind}&q=${encodeURIComponent(input.value)}`))
        .filter(entity => !exclude.has(entity.entityId));
      if (mine !== generation || !dialog.open) return;
      list.replaceChildren(...hits.map(entity => {
        const row = node("button", null, "home-add-row");
        row.type = "button";
        const glyph = node("span", null, "glyph");
        glyph.dataset.slot = entity.on && entity.toggle ? "lime" : "sky";
        glyph.append(icon(sensorIcon(entity)));
        const text = node("span");
        text.append(node("strong", entity.name), node("small", `${sensorValue(entity.state, entity.unit, entity)} · ${entity.entityId}`));
        row.append(glyph, text);
        row.onclick = () => pick(entity, dialog);
        return row;
      }));
      if (!hits.length) list.append(node("p", input.value.trim() ? `Nothing matches “${input.value.trim()}”.` : "Nothing to show.", "muted"));
    } catch (error) {
      if (mine === generation) list.replaceChildren(node("p", error.message || "Couldn't search Home Assistant.", "muted"));
    }
  };
  input.oninput = () => { clearTimeout(timer); timer = setTimeout(load, 180); };
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  document.body.append(dialog);
  dialog.showModal();
  input.focus();
  list.append(loading());
  void load();
  return dialog;
}

function haSearchDialog() {
  if (document.querySelector("dialog.ha-search")) return;
  entitySearchDialog({
    title: "Home Assistant", placeholder: "Search lights, switches, scenes…", kind: "actionable", className: "ha-search",
    pick: entity => entityDialog(entity),
  });
}

/** An entity's controls, as a tile's, and what happened to it lately. */
function entityDialog(entity) {
  const send = (control, value) => enqueue("entity_control", {entityId: entity.entityId, control, value});
  showTileControls({
    id: entity.entityId, title: entity.name, icon: sensorIcon(entity), color: entity.on ? "lime" : "sky",
    subtitle: entity.entityId, state: {state: entity.state}, controls: entity.controls,
  }, document.activeElement, {
    toggle: entity.toggle,
    onToggle: () => send("toggle"),
    send: (control, value) => send(control.id, value),
    after: () => {
      const section = node("div", null, "entity-activity");
      // The last day as a band of states, then what happened, as a timeline.
      const timeline = node("div", null, "entity-timeline");
      section.append(node("h3", "Last 24 hours"), timeline, node("h3", "Recent activity"));
      const list = node("div", null, "entity-activity-list");
      list.append(loading());
      section.append(list);
      void entityHistory(entity.entityId, 24).then(history => {
        if (history.states?.length) timeline.replaceChildren(sensorChart(history, 24));
        else timeline.remove();
        list.replaceChildren(...activityRows(history.activity, history.entity));
      }).catch(error => { timeline.remove(); list.replaceChildren(node("p", error.message || "Couldn't load the activity.", "muted")); });
      return section;
    },
  });
}

async function entityHistory(id, hours) {
  if (!online()) throw new Error("History needs a connection.");
  return json(`/ha/entities/${encodeURIComponent(id)}/history?hours=${hours}`);
}

/** How a state reads at a glance: on (lime), gone (unavailable, unknown) or off. */
function stateTone(state) {
  if (onStates.has(state)) return "on";
  if (["unavailable", "unknown", ""].includes(state)) return "gone";
  return "off";
}

/** A state as a small colored pill. */
function statePill(state, entity) {
  const pill = node("span", sensorValue(state, null, entity), "state-pill");
  pill.dataset.tone = stateTone(state);
  return pill;
}

/** What happened, newest first, as a timeline: time, a dot, and the change with its state as a pill. */
function activityRows(activity, entity) {
  if (!activity?.length) return [node("p", "Nothing happened in this period.", "muted")];
  return activity.slice(0, 20).map(item => {
    const row = node("div", null, "entity-activity-row");
    const at = new Date(item.at);
    const sameDay = at.toDateString() === new Date().toDateString();
    // "changed to on" (Home Assistant's logbook): the state as a pill.
    const state = item.state ?? item.message.match(/^changed to (.+)$/)?.[1]
      ?? {"turned on": "on", "turned off": "off"}[item.message];
    const dot = node("span", null, "activity-dot");
    if (state != null) dot.dataset.tone = stateTone(state);
    const what = node("span", null, "activity-what");
    if (state != null) what.append(statePill(state, entity));
    else what.append(document.createTextNode(item.message));
    row.append(node("time", at.toLocaleString(undefined, sameDay ? {hour: "2-digit", minute: "2-digit"} : {weekday: "short", hour: "2-digit", minute: "2-digit"}), "muted"), dot, what);
    return row;
  });
}

function sensorPicker(placed, pick) {
  const exclude = new Set([...placed].filter(key => key.startsWith("sensor:")).map(key => key.slice(7)));
  entitySearchDialog({
    title: "New sensor tile", placeholder: "Search temperature, power, doors…", kind: "sensor", exclude,
    pick: (entity, dialog) => { dialog.close(); pick(entity.entityId); },
  });
}

/** A sensor's reading, its graph for a day or a week and what happened. */
function sensorDialog(id) {
  if (document.querySelector("dialog.sensor-dialog")) return;
  const cached = homeSensor(id);
  const dialog = node("dialog", null, "sheet sensor-dialog");
  dialog.setAttribute("aria-label", sensorName(cached) ?? id);
  const body = node("div", null, "sheet-body");
  const head = node("div", null, "sheet-head");
  const title = node("h2", sensorName(cached) ?? id);
  head.append(title, closeButton(() => dialog.close()));
  const now = node("div", null, "sensor-now");
  const glyph = node("span", null, "glyph");
  glyph.dataset.slot = "sun";
  glyph.append(icon(sensorIcon(cached ?? {entityId: id})));
  const reading = node("strong", sensorValue(cached?.state, cached?.unit, cached));
  now.append(glyph, reading);
  let hours = 24;
  const ranges = node("div", null, "segmented sensor-ranges");
  ranges.setAttribute("role", "radiogroup");
  ranges.setAttribute("aria-label", "Period");
  const graph = node("div", null, "sensor-graph");
  const activity = node("div", null, "entity-activity-list");
  // Both periods load at once, so switching to the week is instant.
  const periods = new Map([24, 168].map(span => [span, entityHistory(id, span)]));
  for (const pending of periods.values()) pending.catch(() => {});
  const draw = async () => {
    for (const choice of ranges.children) choice.setAttribute("aria-checked", String(Number(choice.dataset.hours) === hours));
    graph.replaceChildren(loading());
    try {
      const history = await periods.get(hours);
      if (!dialog.open) return;
      title.textContent = history.entity.name;
      reading.textContent = sensorValue(history.entity.state, history.entity.unit, history.entity);
      graph.replaceChildren(sensorChart(history, hours));
      activity.replaceChildren(...activityRows(history.activity, history.entity));
    } catch (error) {
      graph.replaceChildren(node("p", error.message || "Couldn't load the history.", "muted"));
    }
  };
  for (const [label, value] of [["24 hours", 24], ["7 days", 168]]) {
    const choice = node("button", label);
    choice.type = "button";
    choice.dataset.hours = value;
    choice.setAttribute("role", "radio");
    choice.onclick = () => { hours = value; void draw(); };
    ranges.append(choice);
  }
  const activitySection = node("div", null, "entity-activity");
  activitySection.append(node("h3", "Activity"), activity);
  body.append(head, now, ranges, graph, activitySection);
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  document.body.append(dialog);
  dialog.showModal();
  void draw();
}

/** A line for numbers, a band of states for the rest, as inline SVG. */
function sensorChart(history, hours) {
  const width = 600, height = 180, padTop = 12, padBottom = 22;
  const svg = document.createElementNS(svgNs, "svg");
  svg.setAttribute("viewBox", `0 0 ${width} ${height}`);
  svg.setAttribute("class", "sensor-chart");
  svg.setAttribute("role", "img");
  const start = history.since, end = Date.now();
  const x = at => ((Math.max(at, start) - start) / (end - start)) * width;
  const add = (tag, attributes, text) => {
    const element = document.createElementNS(svgNs, tag);
    for (const [key, value] of Object.entries(attributes)) element.setAttribute(key, value);
    if (text != null) element.textContent = text;
    svg.append(element);
    return element;
  };
  const axisLabel = at => new Date(at).toLocaleString(undefined, hours > 24 ? {weekday: "short"} : {hour: "2-digit", minute: "2-digit"});
  for (const [at, anchor] of [[start, "start"], [start + (end - start) / 2, "middle"], [end, "end"]]) {
    add("text", {x: x(at), y: height - 4, "text-anchor": anchor, class: "sensor-axis"}, axisLabel(at));
  }
  const unit = history.entity.unit;
  if (history.points.length) {
    // Carry the last value to now, so the line ends at the present.
    const points = [...history.points, [end, history.points.at(-1)[1]]];
    const values = points.map(point => point[1]);
    let min = Math.min(...values), max = Math.max(...values);
    if (max - min < 1e-9) { min -= 1; max += 1; }
    const y = value => padTop + (1 - (value - min) / (max - min)) * (height - padTop - padBottom);
    const line = points.map(([at, value], index) => `${index ? "L" : "M"}${x(at).toFixed(1)},${y(value).toFixed(1)}`).join("");
    add("path", {d: `${line}L${width},${height - padBottom}L${x(points[0][0]).toFixed(1)},${height - padBottom}Z`, class: "sensor-area"});
    add("path", {d: line, class: "sensor-line"});
    add("text", {x: 4, y: padTop + 4, class: "sensor-axis"}, sensorValue(String(max), unit));
    add("text", {x: 4, y: height - padBottom - 4, class: "sensor-axis"}, sensorValue(String(min), unit));
    svg.setAttribute("aria-label", `Between ${sensorValue(String(min), unit)} and ${sensorValue(String(max), unit)}`);
  } else if (history.states.length) {
    const changes = history.states;
    const top = padTop + 30, band = height - padBottom - top - 30;
    changes.forEach((change, index) => {
      const from = x(change.at), to = x(changes[index + 1]?.at ?? end);
      if (to - from < 0.2) return;
      add("rect", {x: from, y: top, width: to - from, height: band, rx: 4,
        class: `sensor-band ${onStates.has(change.state) ? "is-on" : change.state === "unavailable" ? "is-gone" : ""}`},
      ).append(Object.assign(document.createElementNS(svgNs, "title"), {textContent: sensorValue(change.state, null, history.entity)}));
    });
    svg.setAttribute("aria-label", `State changes: ${changes.length}`);
  } else {
    return node("p", "No history in this period.", "muted");
  }
  return svg;
}

/** The weather tile's details: now, the next hours and the coming days. */
async function weatherDialog() {
  if (document.querySelector("dialog.weather-dialog")) return;
  const dialog = node("dialog", null, "sheet weather-dialog");
  dialog.setAttribute("aria-label", "Weather");
  const body = node("div", null, "sheet-body");
  const head = node("div", null, "sheet-head");
  head.append(node("h2", "Weather"), closeButton(() => dialog.close()));
  const content = node("div", null, "weather-content");
  content.append(loading());
  body.append(head, content);
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  document.body.append(dialog);
  dialog.showModal();
  const cached = snapshot?.briefing?.weather;
  let data;
  try {
    if (!online()) throw new Error("offline");
    data = await json("/weather");
  } catch (error) {
    content.replaceChildren(cached ? weatherNow({...cached, temperatureUnit: cached.unit}) : node("p", "", "muted"),
      node("p", online() ? "Couldn't load the forecast." : "The forecast needs a connection.", "muted"));
    return;
  }
  if (!dialog.open) return;
  const unit = data.temperatureUnit ?? "°";
  const degrees = value => value == null ? "—" : `${Math.round(value)}°`;
  const sections = [weatherNow(data)];
  const facts = node("div", null, "weather-facts");
  const fact = (label, value) => {
    if (value == null) return;
    const box = node("div", null, "weather-fact");
    box.append(node("small", label), node("strong", value));
    facts.append(box);
  };
  fact("Feels like", data.apparentTemperature == null ? null : `${Math.round(data.apparentTemperature)}${unit}`);
  fact("Humidity", data.humidity == null ? null : `${Math.round(data.humidity)} %`);
  fact("Wind", data.windSpeed == null ? null : `${Math.round(data.windSpeed)} ${data.windSpeedUnit ?? ""}`.trim());
  fact("Pressure", data.pressure == null ? null : `${Math.round(data.pressure)} ${data.pressureUnit ?? ""}`.trim());
  if (facts.children.length) sections.push(facts);
  if (data.hourly?.length) {
    const strip = node("div", null, "weather-hours");
    for (const hour of data.hourly) {
      const cell = node("div", null, "weather-hour");
      cell.append(node("small", new Date(hour.datetime).toLocaleTimeString([], {hour: "2-digit", minute: "2-digit"})),
        icon(weatherIcon(hour.condition)), node("strong", degrees(hour.temperature)));
      if (hour.precipitationProbability) cell.append(node("small", `${Math.round(hour.precipitationProbability)} %`, "weather-rain"));
      strip.append(cell);
    }
    sections.push(sectionTitle("Next hours"), strip);
  }
  if (data.daily?.length) {
    const list = node("ul", null, "weather-days");
    for (const day of data.daily) {
      const row = node("li");
      const date = new Date(day.datetime);
      const name = date.toDateString() === new Date().toDateString() ? "Today"
        : date.toLocaleDateString([], {weekday: "long"});
      row.append(node("span", name, "weather-day"), icon(weatherIcon(day.condition)),
        node("small", day.precipitationProbability ? `${Math.round(day.precipitationProbability)} %` : "", "weather-rain"),
        node("span", `${degrees(day.temperature)} / ${degrees(day.templow)}`, "weather-range"));
      list.append(row);
    }
    sections.push(sectionTitle("Coming days"), list);
  }
  content.replaceChildren(...sections);
}

function weatherNow({condition, temperature, temperatureUnit}) {
  const now = node("div", null, "weather-now");
  now.append(icon(weatherIcon(condition)));
  const text = node("div");
  text.append(node("div", temperature == null ? "—" : `${Math.round(temperature)}${temperatureUnit ?? "°"}`, "weather-temp"),
    node("div", condition, "weather-condition"));
  now.append(text);
  return now;
}

/** Tiles any user can restyle in place: their label, icon and color. Home Assistant tiles
    have all three in their own editor. */
const customizable = card => card.kind !== "shortcut";

/** Tiles whose tap does something (Home Assistant tiles ask on the tile itself). */
const confirmable = card => card.kind === "bookmark" || (card.kind === "overview" && (card.id === "nextUp" || card.id === "resume"));

/** For a tile set to "Ask first": whether the person confirms what a tap does. */
function askCard(card) {
  if (!card.confirm || !confirmable(card)) return Promise.resolve(true);
  if (card.kind === "bookmark") {
    const bookmark = dashboardItemData(card);
    return confirmDialog(`Open ${card.title ?? bookmark?.title ?? "this bookmark"}?`, bookmark?.kind === "page" ? "Opens a page of Alles." : bookmark?.target ?? "", "Open", {danger: false});
  }
  if (card.id === "nextUp") {
    const next = snapshot.briefing.nextTask;
    return confirmDialog("Mark it done?", next?.content ?? "", "Mark done", {danger: false});
  }
  const item = read(key("tv"), null)?.watching?.resume?.[0];
  return item ? confirmDialog(`Play ${item.title}?`, item.subtitle ?? "Resumes where you left off.", "Play", {danger: false}) : Promise.resolve(true);
}

/** Holds a tap on the tile (Next up: on its check) until the person confirms it. */
function guardCard(element, card) {
  let passed = false;
  element.addEventListener("click", async event => {
    if (homeEdit) return;
    const target = card.id === "nextUp" ? event.target.closest(".check") : element;
    if (!target) return;
    if (passed) { passed = false; return; }
    event.preventDefault();
    event.stopImmediatePropagation();
    if (!await askCard(card)) return;
    passed = true;
    target.click();
  }, true);
}

/** A tile with the user's own label, icon and color, where set, and the same hold (or
    right-click) menu as every tile: its own actions first, then Edit. */
function homeLayoutTile(card, queued, queuedShortcuts) {
  const element = homeLayoutTileBase(card, queued, queuedShortcuts);
  if (element) attachMenu(element, () => homeCardMenu(card, element), () => homeCardTitle(card) ?? "Tile");
  if (element && card.confirm && confirmable(card)) guardCard(element, card);
  if (!element || !customizable(card)) return element;
  if (card.color) element.dataset.slot = card.color;
  // A group draws its own name and members' icons.
  if (card.kind === "group") return element;
  // Next up: the icon goes before its label (its own icon is the check button).
  if (card.icon && element.classList.contains("next-up")) element.querySelector(".next-up-label")?.prepend(icon(card.icon));
  else if (card.icon) element.querySelector("svg.icon")?.replaceWith(icon(card.icon));
  if (card.title) {
    const label = element.querySelector(card.kind === "person" || card.kind === "bookmark" ? ".title"
      : element.classList.contains("next-up") ? ".next-up-word" : card.kind === "overview" ? ".tile-label" : ".subtitle");
    if (label) label.textContent = card.title;
    element.title = card.title;
  }
  return element;
}

function homeLayoutTileBase(card, queued, queuedShortcuts) {
  if (card.kind === "group") return groupTile(card);
  if (card.kind === "overview") return overviewTile(card.id, queued);
  if (card.kind === "person") {
    const person = homePerson(card.id);
    return person ? personTile(person) : null;
  }
  if (card.kind === "highlight") {
    const item = homeHighlight(card.id);
    return item ? highlightTile(item) : null;
  }
  if (card.kind === "sensor") {
    // Until the server sends its state (just placed, or gone from Home Assistant): "—".
    const entity = homeSensor(card.id) ?? {entityId: card.id, state: null};
    return tabInfo("home") && snapshot.user.connectors.homeAssistant ? sensorTile(entity) : null;
  }
  const item = dashboardItemData(card);
  if (!item) return null;
  if (card.kind === "shortcut") {
    return tabInfo("home") && snapshot.user.connectors.homeAssistant
      ? homeShortcutTile(item, queuedShortcuts, {holdForControls: false})
      : null;
  }
  if (!webBookmark(item)) return null;
  return bookmarkLink(item, true);
}

/** Bookmarks the web can open: websites and Alles pages (app bookmarks are Android-only). */
const webBookmark = bookmark => (bookmark.kind === "website" && /^https?:\/\//i.test(bookmark.target))
  || (bookmark.kind === "page" && !!notificationAppPath(bookmark.target));

/** An Alles page's icon, from where it leads. */
function pageIcon(target) {
  const host = target.match(/^alles:\/\/([a-z]+)/i)?.[1]?.toLowerCase();
  return {home: "home", today: "home", tasks: "tasks", chat: "chat", tv: "tv", admin: "shield", settings: "mdi:cog", location: "pin"}[host] ?? "mdi:compass-outline";
}

function personTile(person) {
  const element = node("div", null, "shortcut person-tile");
  element.dataset.slot = "lime";
  element.dataset.on = String(person.home);
  const glyph = face(node("span", null, "glyph"), person.name, person.avatar);
  const text = node("span");
  text.append(node("span", person.name, "title"), node("span", person.home ? "Home" : "Away", "subtitle"));
  element.append(glyph, text);
  element.setAttribute("aria-label", `${person.name}, ${person.home ? "home" : "away"}`);
  return element;
}

function highlightTile(item) {
  const element = node("div", null, "shortcut highlight-tile");
  element.dataset.slot = "sun";
  const glyph = node("span", null, "glyph");
  glyph.append(icon(item.icon || "bolt"));
  const text = node("span");
  text.append(node("span", item.value, "title"), node("span", item.label, "subtitle"));
  element.append(glyph, text);
  element.setAttribute("aria-label", `${item.label}: ${item.value}`);
  return element;
}

/** A tile's icon and color as it shows them: for the add sheet and a group's preview. */
function homeCardGlyph(card) {
  const own = customizable(card) && card.icon && card.icon !== "auto" ? card.icon : null;
  const item = card.kind === "bookmark" || card.kind === "shortcut" ? dashboardItemData(card) : null;
  const name = own ?? (card.kind === "overview" ? overviewIcons[card.id] ?? "blank"
    : card.kind === "bookmark" ? (item?.kind === "page" ? pageIcon(item.target) : "external")
    : card.kind === "person" ? "users"
    : card.kind === "highlight" ? homeHighlight(card.id)?.icon || "bolt"
    : card.kind === "sensor" ? sensorIcon(homeSensor(card.id))
    : card.kind === "group" ? "mdi:folder-outline"
    : item ? tileIcon(item) : "bulb");
  const slot = (customizable(card) && card.color) || (card.kind === "shortcut" ? item?.color ?? "lime"
    : card.kind === "bookmark" || card.id === "haSearch" ? "sky"
    : card.kind === "person" ? "lime" : card.kind === "group" ? "surface" : "sun");
  return {icon: name, slot};
}

const groupTitle = card => card.title || "Group";
const groupCount = count => count === 0 ? "Empty" : count === 1 ? "1 tile" : `${count} tiles`;
/** A group's tiles that can show: placed visible and still existing. */
const groupMembers = card => (card.cards ?? []).filter(member => member.visible !== false && homeCardTitle(member));

/** A folder of tiles, like on an Android home screen: its first four tiles' icons in a
    little grid, its name and how many it holds. Tapping it opens the folder. */
function groupTile(card) {
  const members = groupMembers(card);
  const element = node("button", null, "shortcut group-tile");
  element.type = "button";
  element.dataset.slot = card.color ?? "surface";
  const glyph = node("span", null, "glyph folder-preview");
  if (members.length) {
    for (const member of members.slice(0, 4)) {
      const look = homeCardGlyph(member);
      const dot = node("span", null, "folder-dot");
      dot.dataset.slot = look.slot;
      dot.append(icon(look.icon));
      glyph.append(dot);
    }
  } else {
    glyph.classList.add("is-empty");
    glyph.append(icon(card.icon && card.icon !== "auto" ? card.icon : "mdi:folder-outline"));
  }
  const text = node("span");
  text.append(node("span", groupTitle(card), "title"), node("span", groupCount(members.length), "subtitle"));
  element.append(glyph, text);
  element.setAttribute("aria-label", `${groupTitle(card)}, group, ${groupCount(members.length)}`);
  element.setAttribute("aria-haspopup", "dialog");
  element.onclick = () => { if (!homeEdit) groupPanel(card, element); };
  return element;
}

/** An open group: its tiles in a rounded panel that grows out of the tile, each working
    as it does on Home (tap to run, hold for its menu). */
function groupPanel(card, origin) {
  const dialog = node("dialog", null, "sheet group-panel");
  dialog.setAttribute("aria-label", groupTitle(card));
  const body = node("div", null, "sheet-body");
  const head = node("div", null, "group-panel-head");
  head.append(node("h2", groupTitle(card)));
  if (canWrite("home")) {
    head.append(iconButton("edit", "Edit group", () => {
      dialog.close();
      // Only the group's editor: Home stays as it is, not in edit mode, and the
      // changes save when the editor closes.
      const scoped = !homeEdit;
      if (scoped) {
        startHomeEdit();
        homeEdit.scoped = true;
      }
      const placed = homeCardPlacement(card);
      if (!placed) {
        if (scoped) homeEdit = null;
        return;
      }
      const editor = groupEditor(placed.card, placed.section);
      if (scoped) {
        const edit = homeEdit;
        editor?.addEventListener("close", () => { if (homeEdit === edit) stopHomeEdit(); }, {once: true});
      }
    }));
  }
  head.append(closeButton(() => dialog.close()));
  const grid = node("div", null, "group-panel-cards");
  // Drawn again whenever Home is (a tap done, a new state), so the tiles stay current.
  const fill = () => {
    const queued = queuedTaskIds();
    const queuedShortcuts = queuedShortcutIds();
    grid.replaceChildren(...groupMembers(card).flatMap(member => {
      const element = homeLayoutTile(member, queued, queuedShortcuts);
      return element ? [sizeHomeTile(element, member, groupSection(card))] : [];
    }));
  };
  fill();
  dialog.refresh = () => {
    // Not while a tile's menu or sheet from the panel is open on top of it.
    if (document.querySelector("dialog[open]:not(.group-panel), .ctx")) return;
    fill();
  };
  body.append(head, grid.children.length ? grid : node("p", "No tiles in this group yet.", "muted group-panel-empty"));
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  dialog.addEventListener("click", event => {
    // Tapping beside the panel closes it, and so does opening a page or link from it.
    if (event.target === dialog || event.target.closest("a[href]")) dialog.close();
  });
  document.body.append(dialog);
  dialog.showModal();
  // Grow out of the tile that was tapped.
  const from = origin?.isConnected && origin.getBoundingClientRect();
  if (from) {
    // The panel's own box, untransformed (it starts scaled down).
    dialog.style.transformOrigin = `${from.left + from.width / 2 - dialog.offsetLeft}px ${from.top + from.height / 2 - dialog.offsetTop}px`;
  }
}

/** A group as a section for its members' sizes: its `memberSize` as the section's size
    (regular, 2×2, unless set), so members size in the folder as tiles on Home. */
const groupSection = card => ({size: card.memberSize ?? "regular", cards: card.cards ?? []});

/** A group's editor: its name, its tiles (add, reorder, take out), look and Ungroup. */
function groupEditor(card, section) {
  const edit = homeEdit;
  if (!edit) return;
  card.cards ??= [];
  const dialog = node("dialog", null, "sheet group-editor");
  dialog.setAttribute("aria-label", "Edit group");
  const body = node("div", null, "sheet-body");
  const head = node("div", null, "sheet-head");
  head.append(node("h2", "Edit group"), closeButton(() => dialog.close()));
  const nameField = node("label", null, "field");
  const name = node("input");
  name.value = card.title ?? "";
  name.placeholder = "Group";
  name.maxLength = 80;
  name.autocomplete = "off";
  nameField.append(node("span", "Name"), name);
  name.addEventListener("change", () => {
    const value = name.value.trim();
    if (value) card.title = value; else delete card.title;
    scheduleHomeSave();
    render();
  });
  const list = node("div", null, "group-members");
  const changed = () => { scheduleHomeSave(); render(); drawMembers(); drawSize(); };
  // Its tiles' size, as a section's: large (2×2) or small (2×1); each tile can still have
  // its own size (Customize), and switching resets them all to this one.
  const sizeRow = node("div", null, "group-size");
  const drawSize = () => {
    const compact = card.memberSize === "compact";
    sizeRow.replaceChildren(node("span", "Tile size", "group-size-label"));
    for (const [value, label, glyph] of [["regular", "Large", "tiles-large"], ["compact", "Small", "tiles-small"]]) {
      const choice = button(label, () => {
        if (value === "regular") delete card.memberSize; else card.memberSize = value;
        for (const member of card.cards) { delete member.size; delete member.cols; delete member.rows; }
        changed();
      }, "group-size-choice", glyph);
      choice.setAttribute("aria-pressed", String(compact === (value === "compact")));
      sizeRow.append(choice);
    }
  };
  drawSize();
  const drawMembers = () => {
    list.replaceChildren();
    card.cards.forEach((member, index) => {
      const title = homeCardTitle(member) || "Unavailable tile";
      const look = homeCardGlyph(member);
      const row = node("div", null, "group-member");
      const glyph = node("span", null, "glyph");
      glyph.dataset.slot = look.slot;
      glyph.append(icon(look.icon));
      const up = iconButton("mdi:chevron-up", `Move ${title} up`, () => {
        card.cards.splice(index - 1, 0, ...card.cards.splice(index, 1));
        changed();
      });
      up.disabled = index === 0;
      const down = iconButton("mdi:chevron-down", `Move ${title} down`, () => {
        card.cards.splice(index + 1, 0, ...card.cards.splice(index, 1));
        changed();
      });
      down.disabled = index === card.cards.length - 1;
      const remove = iconButton("minus", `Remove ${title} from the group`, () => {
        // Back onto Home, right after the group: taking a tile out never deletes it.
        card.cards.splice(index, 1);
        section.cards.splice(section.cards.indexOf(card) + 1, 0, member);
        changed();
      });
      const span = homeCardSpan(member, groupSection(card));
      const customize = iconButton("mdi:palette-outline", `Customize ${title}`, () => {
        const sheet = homeCardLookDialog(member, groupSection(card));
        sheet.addEventListener("close", () => drawMembers(), {once: true});
      });
      row.append(glyph, node("span", title, "group-member-title"), node("span", `${span.cols} × ${span.rows}`, "group-member-size"), customize, up, down, remove);
      list.append(row);
    });
    if (!card.cards.length) list.append(node("p", "No tiles in this group yet.", "muted"));
  };
  drawMembers();
  const add = button("Add tile", () => groupAddSheet(card, changed), "button", "plus");
  const look = button("Customize", () => homeCardLookDialog(card, section), "button ghost", "mdi:palette-outline");
  const ungroup = button("Ungroup", () => {
    ungroupCard(card, section);
    dialog.close();
    scheduleHomeSave();
    render();
  }, "button ghost", "mdi:folder-remove-outline");
  const actions = node("div", null, "sheet-actions group-editor-actions");
  actions.append(add, look, ungroup);
  body.append(head, nameField, sizeRow, node("h3", "Tiles"), list, actions);
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  document.body.append(dialog);
  dialog.showModal();
  return dialog;
}

/** Puts a group's tiles where the group was, in order. */
function ungroupCard(card, section) {
  const at = section.cards.indexOf(card);
  if (at >= 0) section.cards.splice(at, 1, ...(card.cards ?? []));
}

/** Tiles a group can take: ones not on Home, and ones on Home outside any group. */
function groupAddSheet(card, onChange) {
  const edit = homeEdit;
  const placed = new Set(homeCardsDeep(edit.draft).map(homeCardKey));
  const dialog = node("dialog", null, "sheet home-add-sheet");
  dialog.setAttribute("aria-label", `Add to ${groupTitle(card)}`);
  const body = node("div", null, "sheet-body");
  const head = node("div", null, "sheet-head");
  head.append(node("h2", `Add to ${groupTitle(card)}`), closeButton(() => dialog.close()));
  body.append(head);
  const row = (member, note, onClick) => {
    const look = homeCardGlyph(member);
    const element = node("button", null, "home-add-row");
    element.type = "button";
    const glyph = node("span", null, "glyph");
    glyph.dataset.slot = look.slot;
    glyph.append(icon(look.icon));
    const text = node("span");
    text.append(node("strong", homeCardTitle(member)), node("small", note));
    element.append(glyph, text, icon("plus"));
    element.dataset.search = `${homeCardTitle(member)} ${note ?? ""}`.toLowerCase();
    element.onclick = () => { onClick(); dialog.close(); onChange(); };
    return element;
  };
  // A search over both lists: every word must match the tile's name or kind.
  const field = node("label", null, "composer-line search-line");
  const search = node("input");
  search.type = "search";
  search.placeholder = "Search tiles";
  search.setAttribute("aria-label", "Search tiles");
  search.autocomplete = "off";
  search.enterKeyHint = "search";
  field.append(icon("search"), search);
  const none = node("p", "No matching tiles.", "muted");
  none.hidden = true;
  search.addEventListener("input", () => {
    const words = search.value.toLowerCase().split(/\s+/).filter(Boolean);
    let shown = 0;
    for (const list of body.querySelectorAll(".home-add-list")) {
      let inList = 0;
      for (const entry of list.children) {
        entry.hidden = !words.every(word => entry.dataset.search?.includes(word));
        if (!entry.hidden) inList++;
      }
      list.hidden = !inList;
      if (list.previousElementSibling?.tagName === "H3") list.previousElementSibling.hidden = !inList;
      shown += inList;
    }
    none.hidden = shown > 0;
  });
  // New tiles go straight into the group, as + does for a section.
  const addRow = (glyphIcon, slot, title, note, onClick) => {
    const element = node("button", null, "home-add-row");
    element.type = "button";
    const glyph = node("span", null, "glyph");
    glyph.dataset.slot = slot;
    glyph.append(icon(glyphIcon));
    const text = node("span");
    text.append(node("strong", title), node("small", note));
    element.append(glyph, text, icon("plus"));
    element.dataset.search = `${title} ${note}`.toLowerCase();
    element.onclick = onClick;
    return element;
  };
  const create = node("div", null, "home-add-list home-add-create");
  create.append(...homeCreateRows(card, addRow, () => dialog.close(), placed, entry => {
    card.cards.push({...entry, visible: true});
    onChange();
  }, onChange));
  if (create.children.length) body.append(create);
  const fresh = homeAvailableCards().filter(entry => !placed.has(homeCardKey(entry)));
  const onHome = edit.draft.flatMap(section => section.cards
    .filter(entry => entry.kind !== "group" && homeCardTitle(entry))
    .map(entry => ({section, entry})));
  if (fresh.length) {
    const list = node("div", null, "home-add-list");
    for (const entry of fresh) list.append(row(entry, homeKindLabels[entry.kind], () => card.cards.push({...entry, visible: true})));
    body.append(list);
  }
  if (onHome.length) {
    const list = node("div", null, "home-add-list");
    for (const {section, entry} of onHome) {
      list.append(row(entry, homeSectionName(section), () => {
        section.cards.splice(section.cards.indexOf(entry), 1);
        card.cards.push(entry);
      }));
    }
    body.append(node("h3", "On Home"), list);
  }
  if (!fresh.length && !onHome.length) body.append(node("p", "Everything is in a group already.", "muted"));
  else {
    head.after(field);
    body.append(none);
  }
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  document.body.append(dialog);
  dialog.showModal();
  search.focus();
}

const onStates = new Set(["on", "open", "playing", "home", "unlocked", "heat", "cool", "auto"]);
function bookmarkSection(title) {
  const visible = (snapshot.bookmarks ?? []).filter(webBookmark);
  if (!visible.length) return null;
  const section = node("section", null, "home-section");
  const head = node("div", null, "home-section-head");
  head.append(sectionTitle(title));
  const grid = node("div", null, "bookmark-grid");
  for (const bookmark of visible) {
    const card = node("div", null, "bookmark-card");
    card.append(bookmarkLink(bookmark));
    grid.append(card);
  }
  section.append(head, grid);
  return section;
}

function bookmarkLink(bookmark, mixed = false) {
  const link = node("a", null, mixed ? "shortcut mixed-bookmark" : "bookmark-link");
  const page = bookmark.kind === "page";
  if (page) {
    // A page of the app: open it here, like a tab.
    link.href = notificationAppPath(bookmark.target) ?? "/";
    link.dataset.route = "";
  } else {
    link.href = bookmark.target;
    link.target = "_blank";
    link.rel = "noopener noreferrer";
  }
  const glyph = node("span", null, mixed ? "glyph" : "bookmark-glyph");
  glyph.append(icon(page ? pageIcon(bookmark.target) : "external"));
  link.append(glyph, node("span", bookmark.title, mixed ? "title" : null));
  return link;
}

function dashboardItems() {
  const placed = snapshot.dashboardItems ?? [];
  const keys = new Set(placed.map(({kind, id}) => `${kind}:${id}`));
  const implicit = [
    ...(snapshot.bookmarks ?? []).map(({id}) => ({kind: "bookmark", id, group: "bookmarks"})),
    ...snapshot.shortcuts.map(({id}) => ({kind: "shortcut", id, group: "shortcuts"})),
  ];
  return [...placed, ...implicit.filter(({kind, id}) => !keys.has(`${kind}:${id}`))];
}

function dashboardItemData({kind, id}) {
  return (kind === "bookmark" ? snapshot.bookmarks ?? [] : snapshot.shortcuts)
    .find(item => item.id === id);
}

function mixedTileSection(group, title) {
  const section = node("section", null, "home-section");
  const head = node("div", null, "home-section-head");
  head.append(sectionTitle(title));
  const grid = node("div", null, "shortcuts");
  const queued = queuedShortcutIds();
  for (const entry of dashboardItems().filter(item => item.group === group)) {
    const card = homeLayoutTile(entry, new Set(), queued);
    if (card) grid.append(card);
  }
  if (!grid.children.length) return null;
  section.append(head, grid);
  return section;
}

function editBookmark(bookmark, {onSave, onDelete, onLook, kind: startKind}) {
  const user = username;
  const dialog = node("dialog", null, "sheet");
  const form = node("form", null, "sheet-body");
  const title = node("h2", bookmark ? "Edit bookmark" : "Add bookmark", "sheet-head");
  dialog.setAttribute("aria-label", title.textContent);
  const name = node("input");
  name.value = bookmark?.title ?? "";
  name.maxLength = 80;
  name.required = true;
  // A website, a page of the app, or (made on Android) an app.
  let kind = bookmark?.kind ?? startKind ?? "website";
  const url = node("input");
  url.type = "url";
  url.value = bookmark?.kind === "website" ? bookmark.target : "";
  url.placeholder = "https://";
  url.maxLength = 4096;
  const page = node("input");
  page.value = bookmark?.kind === "page" ? bookmark.target : "";
  page.placeholder = "alles://tasks";
  page.maxLength = 2000;
  page.readOnly = true;
  const choosePage = button("Choose Alles page", () => openPalette(link => {
    page.value = link;
    if (!name.value.trim()) name.value = link.replace(/^alles:\/\//, "");
  }), "button", "search");
  const field = (label, input) => {
    const wrap = node("label", null, "field");
    wrap.append(node("span", label), input);
    return wrap;
  };
  const actions = node("div", null, "sheet-actions");
  const save = node("button", "Save", "button primary");
  save.type = "submit";
  if (bookmark && onDelete) {
    actions.append(button("Delete", async () => {
      if (!await confirmDialog("Delete bookmark?", `${bookmark.title} disappears from Home on every device.`, "Delete")) return;
      await run(onDelete);
      dialog.close();
    }, "button ghost danger-text", "trash"));
  }
  actions.append(node("span", null, "spacer"), button("Cancel", () => dialog.close()), save);
  const error = node("p", null, "muted");
  error.setAttribute("role", "alert");
  error.hidden = true;
  const kinds = node("div", null, "segmented bookmark-kinds");
  kinds.setAttribute("role", "radiogroup");
  kinds.setAttribute("aria-label", "Opens");
  const urlField = field("URL", url);
  const pageField = node("div", null, "notification-url");
  pageField.append(field("Page", page), choosePage);
  const appNote = node("p", `Opens ${bookmark?.target ?? "an app"} on Android.`, "muted");
  const drawKinds = () => {
    const options = [["website", "Website"], ["page", "Alles page"], ...(kind === "androidApp" ? [["androidApp", "App"]] : [])];
    kinds.replaceChildren(...options.map(([id, label]) => {
      const choice = node("button", label, "segment");
      choice.type = "button";
      choice.setAttribute("role", "radio");
      choice.setAttribute("aria-checked", String(kind === id));
      choice.onclick = () => { kind = id; drawKinds(); };
      return choice;
    }));
    urlField.hidden = kind !== "website";
    url.required = kind === "website";
    pageField.hidden = kind !== "page";
    appNote.hidden = kind !== "androidApp";
  };
  drawKinds();
  if (bookmark && onLook) {
    actions.prepend(button("Icon and color", () => { dialog.close(); onLook(); }, "button ghost", "mdi:palette"));
  }
  form.append(title, field("Name", name), kinds, urlField, pageField, appNote, error, actions);
  dialog.append(form);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  form.onsubmit = event => {
    event.preventDefault();
    const target = kind === "website" ? url.value.trim() : kind === "page" ? page.value.trim() : bookmark.target;
    if (kind === "page" && !target) { error.textContent = "Choose an Alles page."; error.hidden = false; return; }
    const next = {id: bookmark?.id ?? crypto.randomUUID(), title: name.value.trim(), kind, target};
    if (username !== user || !canWrite("home")) { dialog.close(); return; }
    error.hidden = true;
    save.disabled = true;
    void onSave(next).then(() => dialog.close()).catch(failure => {
      error.textContent = failure.message || "Couldn't save bookmarks";
      error.hidden = false;
    }).finally(() => { save.disabled = false; });
  };
  document.body.append(dialog);
  dialog.showModal();
}

const dashboardLabels = {
  briefing: "Briefing", nextUp: "Next up", overview: "Overview",
  quickActions: "Quick actions", aroundTheHouse: "Around the house", bookmarks: "Bookmarks",
  shortcuts: "Home Assistant tiles",
};

const overviewIcons = {announcements: "mdi:bullhorn", resume: "play", briefing: "sun", nextUp: "check", weather: "sun", tasks: "tasks", peopleAtHome: "home", overdue: "alert", groceries: "cart", haSearch: "search"};
const homeKindLabels = {overview: "Overview", bookmark: "Bookmark", shortcut: "Home Assistant", person: "Person", highlight: "Highlight", sensor: "Sensor", group: "Group"};
/** Every card in the sections, with the tiles inside groups. */
const homeCardsDeep = sections => (sections ?? []).flatMap(section => section.cards.flatMap(card => [card, ...(card.cards ?? [])]));
/** Tiles that could go on Home, placed or not. */
function homeAvailableCards() {
  return [
    ...Object.keys(overviewLabels).map(id => ({kind: "overview", id})),
    ...snapshot.briefing.people.filter(person => person.entityId).map(person => ({kind: "person", id: person.entityId})),
    ...snapshot.briefing.highlights.filter(item => item.entityId).map(item => ({kind: "highlight", id: item.entityId})),
    ...dashboardItems().map(({kind, id}) => ({kind, id})),
  ].filter(card => homeCardTitle(card));
}
const overviewLabels = {announcements: "Announcements", resume: "Resume watching", nextUp: "Next up", weather: "Weather", tasks: "Tasks", peopleAtHome: "People at home", overdue: "Overdue tasks", groceries: "Groceries", haSearch: "Search Home Assistant"};

function overviewCards() {
  return snapshot.overviewCards ?? ["weather", "tasks", "peopleAtHome"].map(section => ({section, visible: true}));
}

function dashboardSections() {
  if (snapshot.mergedDashboard) return snapshot.mergedDashboard;
  const today = snapshot.todayDashboard ?? Object.keys(dashboardLabels)
    .filter(section => section !== "shortcuts").map(section => ({section, visible: true}));
  const visible = snapshot.dashboard?.find(entry => entry.section === "shortcuts")?.visible ?? true;
  return [...today, {section: "shortcuts", visible: visible && !tabInfo("home")?.hidden}];
}

/** Home's layout as edited offline, until the server has it (see flushHomeLayout). */
const pendingHomeLayout = () => read(key("pendingHomeLayout"), null);

/** Home shows a layout edited offline until the server has it. */
function overlayPendingHome() {
  const pending = pendingHomeLayout();
  if (pending && snapshot) snapshot = {...snapshot, homeLayout: pending};
}

/** Sends the Home layout edited offline. The latest edit wins over the server's layout. */
async function flushHomeLayout() {
  const pending = pendingHomeLayout();
  if (!pending || !online() || !token || !username || homeEdit) return;
  try {
    const fresh = await loadProfile(username);
    const stored = await saveProfile(username, {homeLayout: pending}, fresh.version);
    // Edited again meanwhile: that one goes next time.
    if (JSON.stringify(pendingHomeLayout()) === JSON.stringify(pending)) removeCached("pendingHomeLayout");
    applyStoredProfile(username, stored);
    toast("Saved your offline changes to Home", "info");
    await refresh().catch(() => {});
  } catch (error) {
    // Offline again: next time. Refused for good: drop it and say so.
    if (error.status && error.status !== 409 && error.status < 500) {
      removeCached("pendingHomeLayout");
      toast(`Couldn't save your offline changes to Home: ${error.message}`, "error");
    }
  }
}

function effectiveHomeLayout() {
  const pending = pendingHomeLayout();
  if (pending) return normalizeHomeLayout(structuredClone(pending));
  if (snapshot.homeLayout) return normalizeHomeLayout(structuredClone(snapshot.homeLayout));
  const itemOrder = dashboardItems();
  return normalizeHomeLayout(dashboardSections().map(({section, visible, title}) => {
    const kind = ["overview", "bookmarks", "shortcuts"].includes(section) ? "cards" : section;
    let cards = itemOrder.filter(item => item.group === section).map(({kind, id}) => ({kind, id, visible: true}));
    if (section === "overview") {
      cards = overviewCards().map(({section, visible}) => ({kind: "overview", id: section, visible}));
    }
    return {id: section, kind, title: title ?? "", visible, cards};
  }));
}

/**
 * Quick actions and Around the house used to be fixed panels. They are tile
 * sections now: Quick actions holds the pinned Home Assistant tiles (moved
 * there from other sections), Around the house a tile per person and
 * highlight, both with compact tiles. Saving the layout stores the result.
 */
function normalizeHomeLayout(sections) {
  // The greeting card is gone (its summary cost tokens for nothing): drop it
  // and its section; saving the layout stores the result.
  const greeting = card => card.kind === "overview" && card.id === "briefing";
  sections = sections
    // A section that held only the greeting (stored as one since tiles came) goes too.
    .filter(section => section.cards.some(card => !greeting(card)) || (section.kind !== "briefing" && !section.cards.some(greeting)))
    .map(section => ({...section, kind: section.kind === "briefing" ? "cards" : section.kind,
      cards: section.cards.filter(card => !greeting(card))}));
  // Next up is a tile now, wide in a section of its own.
  if (sections.some(section => section.kind === "nextUp")) {
    sections = sections.map(section => section.kind === "nextUp"
      ? {...section, kind: "cards", cards: [{kind: "overview", id: section.kind, visible: true, wide: true}, ...section.cards]}
      : section);
  }
  if (!sections.some(section => section.kind === "quickActions" || section.kind === "aroundTheHouse")) return sections;
  const {briefing, shortcuts} = snapshot;
  const pinned = shortcuts.filter(item => item.pinned);
  const quick = sections.some(section => section.kind === "quickActions")
    ? (pinned.length ? pinned : shortcuts.slice(0, 4)).map(item => ({kind: "shortcut", id: item.id, visible: true}))
    : [];
  const house = sections.some(section => section.kind === "aroundTheHouse") ? [
    ...briefing.people.filter(person => person.entityId).map(person => ({kind: "person", id: person.entityId, visible: true})),
    ...briefing.highlights.filter(item => item.entityId).map(item => ({kind: "highlight", id: item.entityId, visible: true})),
  ] : [];
  const moved = new Set([...quick, ...house].map(homeCardKey));
  return sections.map(section => {
    const cards = section.cards.filter(card => !moved.has(homeCardKey(card)));
    if (section.kind === "quickActions") return {...section, kind: "cards", size: "compact", cards: [...quick, ...cards]};
    if (section.kind === "aroundTheHouse") return {...section, kind: "cards", size: "compact", cards: [...house, ...cards]};
    return {...section, cards};
  });
}

/** A tile's own size, else its section's: "compact" or "regular". */
const homeCardSize = (card, section) => card.size ?? section.size ?? "regular";

/** A card's span in grid units: its own `cols` × `rows`, else from its size and `wide`
    (mini 1×1, small 2×1, large 2×2, wide twice as wide). */
function homeCardSpan(card, section) {
  if (card.cols && card.rows) return {cols: card.cols, rows: card.rows};
  const size = homeCardSize(card, section);
  if (size === "mini") return {cols: 1, rows: 1};
  return {cols: card.wide ? 4 : 2, rows: size === "regular" ? 2 : 1};
}

/** Places a tile over its span; one unit across shows just the icon, one row the compact
    layout, three or more units across the wide one. */
function sizeHomeTile(element, card, section) {
  const {cols, rows} = homeCardSpan(card, section);
  element.style.setProperty("--cols", cols);
  element.style.setProperty("--rows", rows);
  element.classList.toggle("is-mini", cols === 1);
  element.classList.toggle("is-compact", cols > 1 && rows === 1);
  element.classList.toggle("is-wide", cols >= 3);
  if (cols === 1) element.title ||= homeCardTitle(card) ?? "";
  return element;
}

/** A 4×4 grid of units: tap a cell to make the tile that wide and high. */
function sizePicker(current, onPick, {narrowest = 1} = {}) {
  const wrap = node("div", null, "size-picker");
  const grid = node("div", null, "size-picker-grid");
  grid.setAttribute("role", "grid");
  grid.setAttribute("aria-label", "Width and height in units");
  const output = node("output");
  let chosen = current;
  const paint = (preview = chosen) => {
    for (const cell of grid.children) {
      const {cols, rows} = cell.dataset;
      cell.classList.toggle("in-span", cols <= chosen.cols && rows <= chosen.rows);
      cell.classList.toggle("is-preview", cols <= preview.cols && rows <= preview.rows);
      cell.setAttribute("aria-pressed", String(+cols === chosen.cols && +rows === chosen.rows));
    }
    output.textContent = `${preview.cols} × ${preview.rows}`;
  };
  for (let rows = 1; rows <= 4; rows++) {
    for (let cols = 1; cols <= 4; cols++) {
      const cell = node("button");
      cell.type = "button";
      cell.dataset.cols = cols;
      cell.dataset.rows = rows;
      cell.setAttribute("aria-label", `${cols} wide, ${rows} high`);
      cell.disabled = cols < narrowest;
      cell.onpointerenter = () => paint({cols, rows});
      cell.onfocus = () => paint({cols, rows});
      cell.onclick = () => { chosen = {cols, rows}; paint(); onPick(chosen); };
      grid.append(cell);
    }
  }
  grid.onpointerleave = () => paint();
  paint();
  wrap.append(grid, output);
  return wrap;
}

/** The size dialog of a tile in the Home editor. */
function homeSizeDialog(card, section, name) {
  const dialog = node("dialog", null, "sheet size-dialog");
  dialog.setAttribute("aria-label", `Size of ${name}`);
  const body = node("div", null, "sheet-body");
  const head = node("div", null, "sheet-head");
  head.append(node("h2", "Size"), closeButton(() => dialog.close()));
  body.append(head, node("p", name, "muted"), sizePicker(homeCardSpan(card, section), span => {
    resizeHomeCard(card, section, span);
    dialog.close();
  }, {narrowest: canBeMini(card) ? 1 : 2}));
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  document.body.append(dialog);
  dialog.showModal();
}

/** The greeting and Next up mean nothing as an icon alone. */
const canBeMini = card => !(card.kind === "overview" && ["briefing", "nextUp"].includes(card.id));

/** Where a card sits on Home: the editor's draft while editing, else the saved layout. */
function homeCardPlacement(card, sections = homeEdit?.draft ?? (snapshot?.homeLayout && normalizeHomeLayout(snapshot.homeLayout))) {
  const key = homeCardKey(card);
  for (const section of sections ?? []) {
    const found = section.cards.find(entry => homeCardKey(entry) === key);
    if (found) return {section, card: found};
    for (const group of section.cards.filter(entry => entry.kind === "group")) {
      const member = group.cards?.find(entry => homeCardKey(entry) === key);
      if (member) return {section, card: member, group};
    }
  }
  return null;
}

/** Resize a card from outside the Home editor (the tile editor): in the draft, or saved at once. */
async function setHomeCardSize(card, option) {
  if (homeEdit) {
    const placed = homeCardPlacement(card);
    if (placed) resizeHomeCard(placed.card, placed.section, option);
    return;
  }
  const user = username;
  const current = await loadProfile(user);
  const layout = normalizeHomeLayout(structuredClone(current.homeLayout ?? snapshot.homeLayout ?? []));
  const placed = homeCardPlacement(card, layout);
  if (!placed) return;
  applyHomeSpan(placed.card, placed.section, option);
  const stored = await saveProfile(user, {homeLayout: layout}, current.version);
  if (snapshot?.user.username === user) {
    snapshot = {...snapshot, homeLayout: stored.homeLayout, profileVersion: stored.version};
    write("snapshot", snapshot);
    render();
  }
}

/** Sets a tile's span, plus the nearest size and `wide` for older apps. */
function applyHomeSpan(card, section, {cols, rows}) {
  card.cols = cols;
  card.rows = rows;
  const size = cols === 1 && rows === 1 ? "mini" : rows === 1 ? "compact" : "regular";
  if (size === (section.size ?? "regular")) delete card.size;
  else card.size = size;
  if (cols >= 4) card.wide = true;
  else delete card.wide;
}

function resizeHomeCard(card, section, span) {
  applyHomeSpan(card, section, span);
  scheduleHomeSave();
  render();
}

const homePerson = id => snapshot.briefing.people.find(person => person.entityId === id);
const homeHighlight = id => snapshot.briefing.highlights.find(item => item.entityId === id);

function homeCardTitle(card) {
  if (card.kind === "group") return groupTitle(card);
  if (card.title && customizable(card)) return card.title;
  if (card.kind === "overview") return overviewLabels[card.id];
  if (card.kind === "person") return homePerson(card.id)?.name;
  if (card.kind === "highlight") return homeHighlight(card.id)?.label;
  if (card.kind === "sensor") return sensorName(homeSensor(card.id)) ?? card.id;
  return dashboardItemData(card)?.title;
}

function homeDropHandle(item, lookup, place) {
  const handle = node("span", null, "dashboard-grip");
  handle.append(icon("grip"));
  handle.title = "Drag to reorder";
  handle.setAttribute("aria-hidden", "true");
  handle.addEventListener("pointerdown", event => {
    if (!event.isPrimary || event.button !== 0) return;
    const start = event.clientY;
    const listeners = new AbortController();
    const options = {signal: listeners.signal};
    const rect = item.getBoundingClientRect();
    let x = event.clientX, y = start;
    let preview, marker, frame, target, index;

    function update() {
      preview.style.transform = `translate3d(${rect.left}px, ${rect.top + y - start}px, 0)`;
      marker?.classList.remove("grocery-drop-before", "grocery-drop-end");
      target = lookup(document.elementFromPoint(x, y));
      if (!target) return;
      const peers = [...target.children].filter(row => row.dataset.draggable && row !== item);
      index = peers.findIndex(row => {
        const bounds = row.getBoundingClientRect();
        return y < bounds.top + bounds.height / 2;
      });
      if (index < 0) index = peers.length;
      marker = peers[index] ?? target;
      marker.classList.add(index === peers.length ? "grocery-drop-end" : "grocery-drop-before");
    }
    function scroll() {
      if (!item.isConnected) { finish(false); return; }
      const edge = 65;
      const delta = y < edge ? Math.max(-14, (y - edge) / 3)
        : y > innerHeight - edge ? Math.min(14, (y - innerHeight + edge) / 3) : 0;
      if (delta) {
        window.scrollBy(0, delta);
        update();
      }
      frame = requestAnimationFrame(scroll);
    }
    function finish(commit) {
      listeners.abort();
      cancelAnimationFrame(frame);
      marker?.classList.remove("grocery-drop-before", "grocery-drop-end");
      item.classList.remove("grocery-dragging");
      preview?.remove();
      if (commit && preview && target?.isConnected) place(target, index);
    }
    handle.setPointerCapture(event.pointerId);
    handle.addEventListener("pointermove", change => {
      if (change.pointerId !== event.pointerId) return;
      x = change.clientX;
      y = change.clientY;
      if (!preview) {
        if (Math.hypot(x - event.clientX, y - start) < 5) return;
        preview = item.cloneNode(true);
        preview.classList.add("grocery-drag-preview");
        preview.style.width = `${rect.width}px`;
        preview.inert = true;
        preview.setAttribute("aria-hidden", "true");
        document.body.append(preview);
        item.classList.add("grocery-dragging");
        if (event.pointerType === "touch") navigator.vibrate?.(12);
        frame = requestAnimationFrame(scroll);
      }
      update();
    }, options);
    handle.addEventListener("pointerup", end => {
      if (end.pointerId === event.pointerId) finish(true);
    }, options);
    handle.addEventListener("lostpointercapture", end => {
      if (end.pointerId === event.pointerId) finish(false);
    }, options);
    window.addEventListener("blur", () => finish(false), options);
  });
  return handle;
}

/* ---------- Editing Home in place ----------
 * Edit turns the dashboard itself into the editor: drag tiles between
 * sections, drag a section by its handle, rename sections inline, tap a tile
 * to change it and the + tile to add one. Every change saves on its own. */
const homeCardKey = card => `${card.kind}:${card.id}`;
const homeSectionName = section => section.title || dashboardLabels[section.id] || "New section";

function startHomeEdit() {
  if (!snapshot) return;
  const draft = effectiveHomeLayout();
  homeEdit = {user: username, draft, version: snapshot.profileVersion,
    status: "", queue: Promise.resolve(), timer: null, focus: null,
    // Undo history: states before each change, and undone states for redo.
    // `committed` is the layout as of the last recorded change.
    past: [], future: [], committed: structuredClone(draft)};
}

/* ---------- Undo and redo while editing Home ---------- */
const homeHistoryLimit = 100;
// A state to go back to. Content (bookmarks, tiles) is kept only for steps
// that changed it, so undoing a layout step never rewrites them.
function homeState(edit, layout, content) {
  const state = {layout: structuredClone(layout)};
  if (content) {
    state.bookmarks = structuredClone(snapshot.bookmarks ?? []);
    state.shortcuts = snapshot.shortcuts.map(bareTile);
  }
  return state;
}

function recordHome(edit, content = false) {
  edit.past.push(homeState(edit, edit.committed, content));
  if (edit.past.length > homeHistoryLimit) edit.past.shift();
  edit.future = [];
  edit.committed = structuredClone(edit.draft);
  paintHomeHistory(edit);
}

function stepHome(direction) {
  const edit = homeEdit;
  if (!edit || homeDrag) return;
  const from = direction < 0 ? edit.past : edit.future;
  const entry = from.pop();
  if (!entry) return;
  const content = "bookmarks" in entry;
  (direction < 0 ? edit.future : edit.past).push(homeState(edit, edit.draft, content));
  edit.draft = structuredClone(entry.layout);
  edit.committed = structuredClone(entry.layout);
  const changes = content ? {bookmarks: entry.bookmarks, shortcuts: entry.shortcuts} : {};
  void persistHome(edit, changes, {record: false}).catch(() => {});
  render();
}

function paintHomeHistory(edit) {
  if (homeEdit !== edit) return;
  for (const element of document.querySelectorAll("[data-home-history]")) {
    element.disabled = !(element.dataset.homeHistory === "undo" ? edit.past : edit.future).length;
  }
}

function homeHistoryButtons() {
  const wrap = node("div", null, "home-edit-history");
  const undo = iconButton("undo", "Undo", () => stepHome(-1), "icon-button small");
  const redo = iconButton("redo", "Redo", () => stepHome(1), "icon-button small");
  undo.dataset.homeHistory = "undo";
  redo.dataset.homeHistory = "redo";
  undo.title = "Undo (Ctrl+Z)";
  redo.title = "Redo (Ctrl+Shift+Z)";
  undo.disabled = !homeEdit?.past.length;
  redo.disabled = !homeEdit?.future.length;
  wrap.append(undo, redo);
  return wrap;
}

document.addEventListener("keydown", event => {
  if (!homeEdit || !(event.ctrlKey || event.metaKey) || event.altKey) return;
  if (event.target.closest?.("input, textarea, select, [contenteditable]") || document.querySelector("dialog[open]")) return;
  const key = event.key.toLowerCase();
  if (key === "z" || key === "y") {
    event.preventDefault();
    stepHome(key === "y" || event.shiftKey ? 1 : -1);
  }
});

function stopHomeEdit() {
  const edit = homeEdit;
  if (!edit) return;
  // Leaving a title field commits it (its change event) before the last save.
  if (document.activeElement?.matches?.(".home-edit-title")) document.activeElement.blur();
  if (edit.timer) void persistHome(edit).catch(() => {});
  homeEdit = null;
  render();
  void edit.queue.then(() => refresh().catch(() => {}));
}

function homeEditStatus() {
  const status = node("span", null, "home-edit-status");
  status.setAttribute("role", "status");
  paintHomeStatus(status, homeEdit);
  return status;
}

function paintHomeStatus(element, edit) {
  const state = edit?.status ?? "";
  element.dataset.state = state;
  element.replaceChildren();
  if (state === "saving") element.append(node("span", null, "spinner"), document.createTextNode("Saving…"));
  else if (state === "saved") element.append(icon("check"), document.createTextNode("Saved"));
  else if (state === "offline") element.append(icon("cloud"), document.createTextNode("Saved on this device"));
  else if (state === "error") {
    element.append(icon("alert"), document.createTextNode("Not saved"));
    const retry = button("Retry", () => persistHome(edit).catch(() => {}), "toast-action");
    element.append(retry);
  }
}

function setHomeStatus(edit, status) {
  edit.status = status;
  if (homeEdit !== edit) return;
  for (const element of document.querySelectorAll(".home-edit-status")) paintHomeStatus(element, edit);
}

// Shortcuts as the server stores them come back without state: keep it.
function applyStoredProfile(user, stored) {
  if (username !== user || !snapshot || snapshot.profileVersion > stored.version) return;
  const views = new Map(snapshot.shortcuts.map(tile => [tile.id, tile]));
  snapshot = {
    ...snapshot,
    bookmarks: stored.bookmarks ?? snapshot.bookmarks,
    shortcuts: stored.shortcuts
      ? stored.shortcuts.map(tile => ({state: null, controls: [], ...views.get(tile.id), ...tile}))
      : snapshot.shortcuts,
    homeLayout: stored.homeLayout ?? snapshot.homeLayout,
    dashboardItems: stored.dashboardItems ?? snapshot.dashboardItems,
    profileVersion: stored.version,
  };
}

// Changes are saved one after another, each with the version the last one returned.
function persistHome(edit, changes = {}, {record = true} = {}) {
  clearTimeout(edit.timer);
  edit.timer = null;
  const content = Object.keys(changes).length > 0;
  // A bookmark or tile change is one undo step, with the content before it.
  const recorded = record && content;
  if (recorded) recordHome(edit, true);
  // Offline the layout waits on this device; bookmarks and tiles need the server.
  const keepOffline = () => {
    if (content) {
      setHomeStatus(edit, "error");
      throw new Error("Bookmarks and tiles can only be changed online");
    }
    write("pendingHomeLayout", structuredClone(edit.draft));
    overlayPendingHome();
    setHomeStatus(edit, "offline");
  };
  const task = edit.queue.then(async () => {
    if (!online()) return keepOffline();
    setHomeStatus(edit, "saving");
    try {
      const stored = await saveProfile(edit.user, {homeLayout: structuredClone(edit.draft), ...changes}, edit.version);
      edit.version = stored.version;
      applyStoredProfile(edit.user, stored);
      removeCached("pendingHomeLayout");
      setHomeStatus(edit, "saved");
      if (content && homeEdit === edit) renderHomeLater();
    } catch (error) {
      // The connection dropped or the server is down: keep the layout here.
      if (!error.status || serverDown) return keepOffline();
      setHomeStatus(edit, "error");
      if (error.status === 409) {
        const fresh = await loadProfile(edit.user).catch(() => null);
        if (fresh) {
          edit.version = fresh.version;
          applyStoredProfile(edit.user, fresh);
          if (fresh.homeLayout) edit.draft = normalizeHomeLayout(structuredClone(fresh.homeLayout));
          // The history no longer fits what is stored.
          edit.past = [];
          edit.future = [];
          edit.committed = structuredClone(edit.draft);
          setHomeStatus(edit, "");
          toast("Home changed on another device. This is the latest version.", "info");
          if (homeEdit === edit) renderHomeLater();
        }
      } else {
        if (recorded) {
          // Nothing changed: drop the step again.
          edit.past.pop();
          edit.committed = structuredClone(edit.draft);
          paintHomeHistory(edit);
        }
        if (!content) toast(error.message || "Couldn't save Home", "error");
      }
      throw error;
    }
  });
  edit.queue = task.catch(() => {});
  return task;
}

function scheduleHomeSave() {
  const edit = homeEdit;
  if (!edit) return;
  if (JSON.stringify(edit.draft) !== JSON.stringify(edit.committed)) recordHome(edit);
  clearTimeout(edit.timer);
  setHomeStatus(edit, "saving");
  edit.timer = setTimeout(() => void persistHome(edit).catch(() => {}), 350);
}

// Redraw unless that would drop a drag in progress or a title being typed.
function renderHomeLater() {
  if (homeDrag || document.activeElement?.matches?.(".home-edit-title")) {
    if (homeEdit) homeEdit.redraw = true;
    return;
  }
  if (view === "today") render();
}

function homeEditView(panels) {
  const edit = homeEdit;
  edit.redraw = false;
  const root = node("div", null, "home-edit");
  root.append(node("p", "Drag tiles and sections to move them. Tap a tile to change it.", "home-edit-hint"));
  const list = node("div", null, "home-edit-sections");
  const queued = queuedTaskIds();
  const queuedShortcuts = queuedShortcutIds();
  for (const section of edit.draft) list.append(homeEditSection(section, panels, queued, queuedShortcuts));
  const add = node("button", null, "home-edit-add-section");
  add.type = "button";
  add.append(icon("plus"), node("span", "Add section"));
  add.disabled = edit.draft.length >= 100;
  const addSection = section => {
    edit.draft.push(section);
    if (section.kind === "cards") edit.focus = section.id;
    scheduleHomeSave();
    render();
  };
  const blank = () => addSection({id: `section-${crypto.randomUUID()}`, kind: "cards", title: "", visible: true, cards: []});
  // The greeting and Next up are tiles: Add tile places them.
  add.onclick = blank;
  root.append(list, add);
  return root;
}

function homeEditSection(section, panels, queued, queuedShortcuts) {
  const edit = homeEdit;
  const name = homeSectionName(section);
  const box = node("section", null, "home-edit-section");
  box.dataset.sectionId = section.id;
  box.classList.toggle("is-hidden", !section.visible);

  const bar = node("div", null, "home-edit-bar");
  const grip = node("button", null, "home-edit-grip");
  grip.type = "button";
  grip.append(icon("grip"));
  grip.title = "Drag to move the section";
  grip.setAttribute("aria-label", `Move ${name}`);
  grip.setAttribute("aria-description", "Drag, or press the up and down arrow keys.");
  grip.addEventListener("pointerdown", event => startHomeDrag(event, box, "section"));
  grip.addEventListener("keydown", event => {
    const delta = {ArrowUp: -1, ArrowDown: 1}[event.key];
    if (!delta) return;
    event.preventDefault();
    const from = edit.draft.indexOf(section);
    const to = from + delta;
    if (to < 0 || to >= edit.draft.length) return;
    edit.draft.splice(to, 0, ...edit.draft.splice(from, 1));
    scheduleHomeSave();
    render();
    document.querySelector(`.home-edit-section[data-section-id="${section.id}"] .home-edit-grip`)?.focus();
  });

  const title = node("input", null, "home-edit-title");
  title.type = "text";
  title.value = section.title;
  title.maxLength = 80;
  title.placeholder = dashboardLabels[section.id] || "Name this section";
  title.setAttribute("aria-label", "Section name");
  title.enterKeyHint = "done";
  title.onkeydown = event => {
    if (event.key === "Enter") title.blur();
    if (event.key === "Escape") { title.value = section.title; title.blur(); }
  };
  title.onchange = () => {
    section.title = title.value.trim();
    scheduleHomeSave();
  };
  title.onblur = () => { if (edit.redraw) setTimeout(renderHomeLater); };

  bar.append(grip, title);
  if (!section.visible) bar.append(node("span", "Hidden", "home-edit-badge"));
  if (section.kind === "cards") {
    const compact = section.size === "compact";
    const size = iconButton(compact ? "tiles-large" : "tiles-small", compact ? `Use large tiles in ${name}` : `Use small tiles in ${name}`, () => {
      section.size = compact ? "regular" : "compact";
      if (section.size === "regular") delete section.size;
      // The section's size applies to all its tiles again.
      for (const card of section.cards) { delete card.size; delete card.cols; delete card.rows; }
      scheduleHomeSave();
      render();
    }, "icon-button small");
    size.title = compact ? "Make all tiles large" : "Make all tiles small";
    bar.append(size);
  }
  if (section.visible && section.collapsed) bar.append(node("span", "Collapsed", "home-edit-badge"));
  if (section.kind === "cards") {
    // Collapsed: only the heading shows on Home until it's tapped.
    bar.append(iconButton(section.collapsed ? "down" : "up", section.collapsed ? `Show ${name} open` : `Show ${name} collapsed`, () => {
      if (section.collapsed) delete section.collapsed; else section.collapsed = true;
      scheduleHomeSave();
      render();
    }, "icon-button small"));
  }
  bar.append(iconButton(section.visible ? "eye" : "eye-off", section.visible ? `Hide ${name}` : `Show ${name}`, () => {
    section.visible = !section.visible;
    scheduleHomeSave();
    render();
  }, "icon-button small"));
  bar.append(iconButton("trash", `Delete ${name}`, async () => {
    const panel = section.kind !== "cards";
    if ((section.cards.length || panel) && !await confirmDialog(`Delete ${name}?`,
      panel ? "Bring it back any time with Add section."
        : "Its tiles stay available: add them to another section with Add tile.", "Delete")) return;
    edit.draft.splice(edit.draft.indexOf(section), 1);
    scheduleHomeSave();
    render();
  }, "icon-button small"));
  box.append(bar);

  if (section.kind !== "cards") {
    const panel = panels[section.kind];
    const preview = node("div", null, "home-edit-panel");
    preview.inert = true;
    if (panel) preview.append(panel);
    else preview.append(node("p", "Nothing to show right now.", "muted"));
    box.append(preview);
  }

  const grid = node("div", null, "home-edit-cards");
  grid.dataset.sectionId = section.id;
  for (const card of section.cards) grid.append(homeEditCard(card, section, queued, queuedShortcuts));
  if (section.kind === "cards") grid.append(homeEditAddTile(section));
  box.append(grid);
  if (edit.focus === section.id) {
    edit.focus = null;
    requestAnimationFrame(() => title.focus());
  }
  return box;
}

function homeEditCard(card, section, queued, queuedShortcuts) {
  const edit = homeEdit;
  const name = homeCardTitle(card) || "Unavailable tile";
  const element = node("div", null, "home-edit-card");
  element.dataset.key = homeCardKey(card);
  element.tabIndex = 0;
  element.setAttribute("role", "button");
  element.setAttribute("aria-label", card.visible ? name : `${name}, hidden`);
  element.setAttribute("aria-description", "Press Enter to change it. Move it with the arrow keys.");
  let live = homeLayoutTile(card, queued, queuedShortcuts);
  if (!live) {
    live = node("div", null, "shortcut home-edit-missing");
    const glyph = node("span", null, "glyph");
    glyph.append(icon(card.kind === "bookmark" ? "external" : card.kind === "shortcut" ? "bulb" : "blank"));
    const text = node("span");
    text.append(node("span", name, "title"), node("span", "Not shown right now", "subtitle"));
    live.append(glyph, text);
  }
  live.inert = true;
  // Links and images would start the browser's own drag, which cancels ours.
  live.draggable = false;
  element.append(live);
  if (!card.visible) {
    element.classList.add("is-hidden");
    element.append(node("span", "Hidden · tap to show", "home-edit-card-note"));
  }
  const remove = node("button", null, "home-edit-remove");
  remove.type = "button";
  remove.append(icon("minus"));
  remove.setAttribute("aria-label", `Remove ${name} from Home`);
  remove.title = "Remove from Home";
  remove.onclick = event => {
    event.stopPropagation();
    // A group's tiles stay on Home where the group was.
    if (card.kind === "group") ungroupCard(card, section);
    else section.cards.splice(section.cards.indexOf(card), 1);
    scheduleHomeSave();
    element.classList.add("leaving");
    setTimeout(() => render(), reducedMotion.matches ? 0 : 160);
  };
  element.append(remove);
  sizeHomeTile(element, card, section);
  const resize = node("button", null, "home-edit-resize");
  resize.type = "button";
  resize.append(icon("resize"));
  resize.setAttribute("aria-label", `Resize ${name}`);
  resize.title = "Size";
  resize.onclick = event => {
    event.stopPropagation();
    homeSizeDialog(card, section, name);
  };
  element.append(resize);
  element.addEventListener("pointerdown", event => startHomeDrag(event, element, "card"));
  element.addEventListener("contextmenu", event => event.preventDefault());
  element.addEventListener("dragstart", event => event.preventDefault());
  element.onclick = () => openHomeCard(card, section);
  element.addEventListener("keydown", event => {
    if (event.target !== element) return;
    if (event.key === "Enter" || event.key === " ") {
      event.preventDefault();
      openHomeCard(card, section);
      return;
    }
    const sections = edit.draft;
    const at = section.cards.indexOf(card);
    let target = section, index = at;
    if (event.key === "ArrowLeft") index = at - 1;
    else if (event.key === "ArrowRight") index = at + 1;
    else if (event.key === "ArrowUp" || event.key === "ArrowDown") {
      target = sections[sections.indexOf(section) + (event.key === "ArrowUp" ? -1 : 1)];
      index = target?.cards.length ?? 0;
    } else return;
    event.preventDefault();
    if (!target || index < 0 || (target === section && index >= section.cards.length)) return;
    section.cards.splice(at, 1);
    target.cards.splice(index, 0, card);
    scheduleHomeSave();
    render();
    document.querySelector(`.home-edit-card[data-key="${CSS.escape(homeCardKey(card))}"]`)?.focus();
  });
  return element;
}

/** Label, icon, color and size of a tile without an editor of its own; empty means default. */
function homeCardLookDialog(card, section) {
  const dialog = node("dialog", null, "sheet card-look");
  const name = homeCardTitle({...card, title: undefined}) ?? "Tile";
  dialog.setAttribute("aria-label", `Customize ${name}`);
  const body = node("div", null, "sheet-body");
  const head = node("div", null, "sheet-head");
  head.append(node("h2", "Customize"), closeButton(() => dialog.close()));
  const look = {title: card.title ?? "", icon: card.icon ?? null, color: card.color ?? null, confirm: !!card.confirm};
  const label = node("input");
  label.placeholder = name;
  label.value = look.title;
  label.maxLength = 80;
  label.setAttribute("aria-label", "Label");
  label.oninput = () => { look.title = label.value; };
  const labelField = node("label", null, "field");
  labelField.append(node("span", "Label"), label);

  // Icons: the tile's own first, the app's, and Home Assistant's from a search.
  const icons = node("div", null, "icon-grid");
  icons.setAttribute("role", "radiogroup");
  icons.setAttribute("aria-label", "Icon");
  const search = node("input", null, "icon-search");
  search.type = "search";
  search.placeholder = "Search Home Assistant's icons";
  search.setAttribute("aria-label", "Search Home Assistant's icons");
  let found = [], timer;
  search.oninput = () => {
    clearTimeout(timer);
    timer = setTimeout(async () => {
      const query = search.value.trim();
      found = query && online() ? await json(`/icons/mdi/search?q=${encodeURIComponent(query)}`).catch(() => []) : [];
      drawLook();
    }, 200);
  };
  const colors = node("div", null, "swatches");
  colors.setAttribute("role", "radiogroup");
  colors.setAttribute("aria-label", "Color");
  const results = node("div", null, "icon-grid icon-results");
  const drawLook = () => {
    const iconChoice = value => {
      const choice = node("button", null, `icon-choice${value === null ? " is-auto" : ""}`);
      choice.type = "button";
      choice.setAttribute("role", "radio");
      choice.setAttribute("aria-checked", String(look.icon === value));
      choice.setAttribute("aria-label", value === null ? "Its own icon" : value.replace(/^mdi:/, ""));
      choice.title = value === null ? "Its own icon" : value.replace(/^mdi:/, "");
      const preview = homeLayoutTileBase(card, queuedTaskIds(), queuedShortcutIds())?.querySelector("svg.icon");
      choice.append(value === null ? (preview ?? icon("bolt")) : icon(value));
      choice.onclick = () => { look.icon = value; drawLook(); };
      return choice;
    };
    icons.replaceChildren(...[null, ...tileIcons, ...(look.icon?.startsWith("mdi:") && !found.includes(look.icon) ? [look.icon] : [])].map(iconChoice));
    results.replaceChildren(...found.slice(0, 60).map(iconChoice));
    results.hidden = !search.value.trim();
    colors.replaceChildren(...[null, ...tileColors].map(value => {
      const choice = node("button", null, `swatch${value === null ? " is-default" : ""}`);
      choice.type = "button";
      if (value) choice.dataset.slot = value;
      choice.setAttribute("role", "radio");
      choice.setAttribute("aria-label", value ?? "Its own color");
      choice.title = value ?? "Its own color";
      choice.setAttribute("aria-checked", String(look.color === value));
      choice.onclick = () => { look.color = value; drawLook(); };
      return choice;
    }));
  };
  drawLook();
  const sizes = sizePicker(homeCardSpan(card, section), span => { look.span = span; }, {narrowest: canBeMini(card) ? 1 : 2});
  const asking = node("label", null, "switch-row");
  const ask = node("input");
  ask.type = "checkbox";
  ask.className = "switch";
  ask.checked = look.confirm;
  ask.onchange = () => { look.confirm = ask.checked; };
  const askText = node("span");
  askText.append(node("strong", "Ask first"), node("small", card.kind === "bookmark" ? "Asks before it opens."
    : card.id === "nextUp" ? "Asks before the check marks the task done." : "Asks before it plays."));
  asking.append(askText, ask);
  const actions = node("div", null, "sheet-actions");
  actions.append(button("Reset", () => {
    delete card.title; delete card.icon; delete card.color;
    scheduleHomeSave();
    render();
    dialog.close();
  }, "button ghost", "undo"), node("span", null, "spacer"), button("Done", () => {
    const title = look.title.trim();
    if (title) card.title = title; else delete card.title;
    if (look.icon) card.icon = look.icon; else delete card.icon;
    if (look.color) card.color = look.color; else delete card.color;
    if (look.confirm && confirmable(card)) card.confirm = true; else delete card.confirm;
    if (look.span) applyHomeSpan(card, section, look.span);
    scheduleHomeSave();
    render();
    dialog.close();
  }, "button primary", "check"));
  body.append(head, labelField, node("h3", "Icon"), search, icons, results, node("h3", "Color"), colors, node("h3", "Size"), sizes, ...(confirmable(card) ? [asking] : []), actions);
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  document.body.append(dialog);
  dialog.showModal();
  return dialog;
}

function openHomeCard(card, section) {
  const edit = homeEdit;
  if (!edit) return;
  if (!card.visible) {
    card.visible = true;
    scheduleHomeSave();
    render();
    return;
  }
  if (card.kind === "group") {
    if (canWrite("home")) groupEditor(card, section);
    return;
  }
  if (customizable(card) && card.kind !== "bookmark") {
    if (canWrite("home")) homeCardLookDialog(card, section);
    return;
  }
  const item = dashboardItemData(card);
  if (!item || !canWrite("home")) return;
  if (!online()) {
    toast("Bookmarks and tiles can only be changed online", "info");
    return;
  }
  const dropCard = () => {
    const other = entry => homeCardKey(entry) !== homeCardKey(card);
    for (const candidate of edit.draft) {
      candidate.cards = candidate.cards.filter(other);
      for (const group of candidate.cards) if (group.cards) group.cards = group.cards.filter(other);
    }
  };
  if (card.kind === "bookmark") {
    editBookmark(item, {
      onLook: () => homeCardLookDialog(card, section),
      onSave: next => persistHome(edit, {bookmarks: snapshot.bookmarks.map(entry => entry.id === next.id ? next : entry)}),
      onDelete: () => {
        dropCard();
        return persistHome(edit, {bookmarks: snapshot.bookmarks.filter(entry => entry.id !== item.id)});
      },
    });
  } else if (card.kind === "shortcut" && snapshot.user.connectors.homeAssistant) {
    editTile({user: edit.user, tile: bareTile(item), admin: snapshot.user.admin,
      onSave: tile => persistHome(edit, {shortcuts: snapshot.shortcuts.map(entry => entry.id === tile.id ? tile : bareTile(entry))}),
      onDelete: () => {
        dropCard();
        return persistHome(edit, {shortcuts: snapshot.shortcuts.filter(entry => entry.id !== item.id).map(bareTile)});
      }});
  }
}

function homeEditAddTile(section) {
  const add = node("button", null, `home-edit-add${section.size === "compact" ? " is-compact" : ""}`);
  add.type = "button";
  const glyph = node("span", null, "glyph");
  glyph.append(icon("plus"));
  add.append(glyph, node("span", "Add tile", "title"));
  add.setAttribute("aria-label", `Add a tile to ${homeSectionName(section)}`);
  add.onclick = () => homeAddSheet(section);
  return add;
}

/** The rows that make a new bookmark, page, Home Assistant or sensor tile and place it in
    `holder` (a section, or a group); `onPlaced` runs once it is there. */
function homeCreateRows(holder, addRow, close, placed, place, onPlaced = () => {}) {
  const edit = homeEdit;
  const rows = [];
  // New bookmarks and tiles need the server; placing existing ones works offline.
  if (canWrite("home") && online()) {
    const bookmark = addRow("external", "sky", "New bookmark", "A link to any web page", () => {
      close();
      editBookmark(null, {onSave: next => {
        holder.cards.push({kind: "bookmark", id: next.id, visible: true});
        return persistHome(edit, {bookmarks: [...(snapshot.bookmarks ?? []), next]}).then(result => { onPlaced(); return result; }, error => {
          holder.cards = holder.cards.filter(card => card.id !== next.id || card.kind !== "bookmark");
          throw error;
        });
      }});
    });
    bookmark.disabled = (snapshot.bookmarks?.length ?? 0) >= 100;
    rows.push(bookmark);
    // A tile that opens a page or dialog of Alles (Tasks, a chat, a TV item...).
    const pageRow = addRow("mdi:compass-outline", "sky", "New page", "Opens a page of Alles", () => {
      close();
      editBookmark(null, {kind: "page", onSave: next => {
        holder.cards.push({kind: "bookmark", id: next.id, visible: true});
        return persistHome(edit, {bookmarks: [...(snapshot.bookmarks ?? []), next]}).then(result => { onPlaced(); return result; }, error => {
          holder.cards = holder.cards.filter(card => card.id !== next.id || card.kind !== "bookmark");
          throw error;
        });
      }});
    });
    pageRow.disabled = bookmark.disabled;
    rows.push(pageRow);
    if (snapshot.user.connectors.homeAssistant) {
      const tile = addRow("si:homeassistant", "ha", "New Home Assistant tile", "A light, switch, scene or script", () => {
        close();
        editTile({user: edit.user, admin: snapshot.user.admin, onSave: next => {
          holder.cards.push({kind: "shortcut", id: next.id, visible: true});
          return persistHome(edit, {shortcuts: [...snapshot.shortcuts.map(bareTile), next]}).then(result => { onPlaced(); return result; }, error => {
            holder.cards = holder.cards.filter(card => card.id !== next.id || card.kind !== "shortcut");
            throw error;
          });
        }});
      });
      tile.disabled = snapshot.shortcuts.length >= 100;
      rows.push(tile);
      const several = addRow("mdi:checkbox-multiple-marked-outline", "ha", "Several Home Assistant tiles", "Pick lights, switches and scenes at once", () => {
        close();
        haTilesPicker({user: edit.user, room: 100 - snapshot.shortcuts.length, onSave: tiles => {
          const ids = new Set(tiles.map(next => next.id));
          holder.cards.push(...tiles.map(next => ({kind: "shortcut", id: next.id, visible: true})));
          return persistHome(edit, {shortcuts: [...snapshot.shortcuts.map(bareTile), ...tiles]}).then(result => { onPlaced(); return result; }, error => {
            holder.cards = holder.cards.filter(card => card.kind !== "shortcut" || !ids.has(card.id));
            throw error;
          });
        }});
      });
      several.disabled = tile.disabled;
      rows.push(several);
      rows.push(addRow("thermometer", "sun", "New sensor tile", "A reading with its history", () => {
        close();
        sensorPicker(placed, id => place({kind: "sensor", id}));
      }));
    }
  }
  return rows;
}

/** What a tile does with an entity: scripts run, scenes activate, the rest toggle. */
const tileKindFor = entityId => {
  const domain = entityId.split(".")[0];
  return domain === "script" ? "script" : domain === "scene" ? "scene" : "toggle";
};

/** Pick several entities and make a tile of each, with its name and Home Assistant's icon.
    `room`: how many more tiles fit; `onSave` gets the new tiles and returns a promise. */
function haTilesPicker({user, room, onSave}) {
  const dialog = node("dialog", null, "sheet home-add-sheet ha-tiles-picker");
  dialog.setAttribute("aria-label", "Several Home Assistant tiles");
  const body = node("div", null, "sheet-body");
  const head = node("div", null, "sheet-head");
  head.append(node("h2", "Several Home Assistant tiles"), closeButton(() => dialog.close()));
  const field = node("label", null, "composer-line search-line");
  const search = node("input");
  search.type = "search";
  search.placeholder = "Search lights, switches, scripts, scenes…";
  search.setAttribute("aria-label", "Search entities");
  search.autocomplete = "off";
  search.enterKeyHint = "search";
  field.append(icon("search"), search);
  const list = node("div", null, "home-add-list entity-search-list");
  list.append(loading());
  const status = node("p", null, "muted ha-tiles-status");
  status.setAttribute("aria-live", "polite");
  const save = button("Add tiles", null, "button primary", "plus");
  save.disabled = true;
  const actions = node("div", null, "sheet-actions");
  actions.append(status, node("span", null, "spacer"), save);
  body.append(head, field, list, actions);

  const domains = new Set(actionKinds.flatMap(option => option.domains ?? []));
  const tiled = new Set(snapshot.shortcuts.map(item => actionEntity(item.action)).filter(Boolean));
  const chosen = new Map();
  let entities = [];
  const paint = () => {
    const count = chosen.size;
    save.disabled = !count || count > room;
    save.lastChild.textContent = count === 1 ? "Add 1 tile" : count ? `Add ${count} tiles` : "Add tiles";
    status.textContent = count > room ? `Only ${room} more ${room === 1 ? "tile fits" : "tiles fit"}.` : count ? `${count} selected` : "";
  };
  const draw = () => {
    const words = search.value.toLowerCase().split(/\s+/).filter(Boolean);
    const matches = entities.filter(entity => words.every(word => `${entity.name ?? ""} ${entity.entityId}`.toLowerCase().includes(word)));
    const shown = matches.slice(0, 200);
    list.replaceChildren(...shown.map(entity => {
      const row = node("button", null, "home-add-row");
      row.type = "button";
      const glyph = node("span", null, "glyph");
      glyph.dataset.slot = "ha";
      glyph.append(icon(entity.icon || "mdi:home-assistant"));
      const text = node("span");
      const already = tiled.has(entity.entityId);
      text.append(node("strong", entity.name || entity.entityId), node("small", already ? `Already a tile · ${entity.entityId}` : entity.entityId));
      const mark = () => {
        row.setAttribute("aria-pressed", String(chosen.has(entity.entityId)));
        row.lastChild?.remove();
        row.append(icon(chosen.has(entity.entityId) ? "check" : "plus"));
      };
      row.append(glyph, text, icon("plus"));
      row.disabled = already;
      mark();
      row.onclick = () => {
        if (chosen.has(entity.entityId)) chosen.delete(entity.entityId); else chosen.set(entity.entityId, entity);
        mark();
        paint();
      };
      return row;
    }));
    if (matches.length > shown.length) list.append(node("p", `${matches.length - shown.length} more: type to narrow down.`, "muted small"));
    if (!matches.length) list.append(node("p", entities.length ? "No matching entities." : "Nothing to show.", "muted"));
  };
  search.oninput = draw;
  save.onclick = async () => {
    // In the order they were picked, each with a fresh id as the tile editor makes them.
    const tiles = [...chosen.values()].map(entity => ({
      id: `${slug(entity.name || entity.entityId)}-${Math.random().toString(36).slice(2, 6)}`,
      title: (entity.name || entity.entityId).slice(0, 80), subtitle: null, icon: "auto", color: "lime",
      pinned: false, confirm: false, stateEntity: null,
      action: {kind: tileKindFor(entity.entityId), entity_id: entity.entityId},
    }));
    save.disabled = true;
    status.textContent = "Saving…";
    try {
      await onSave(tiles);
      dialog.close();
    } catch (error) {
      status.textContent = error.message || "Couldn't add the tiles.";
      save.disabled = false;
    }
  };
  loadEntities(user).then(result => {
    entities = result.filter(entity => domains.has(entity.entityId.split(".")[0]))
      .sort((a, b) => (a.name || a.entityId).localeCompare(b.name || b.entityId));
    draw();
  }).catch(error => {
    list.replaceChildren(node("p", error.status === 501 ? "Home Assistant is not connected for this user." : error.message, "muted"));
  });
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  document.body.append(dialog);
  dialog.showModal();
  search.focus();
}

/** What + offers: tiles not on Home yet, or a new bookmark or Home Assistant tile. */
function homeAddSheet(section) {
  const edit = homeEdit;
  const placed = new Set(homeCardsDeep(edit.draft).map(homeCardKey));
  const available = homeAvailableCards().filter(card => !placed.has(homeCardKey(card)));
  const dialog = node("dialog", null, "sheet home-add-sheet");
  dialog.setAttribute("aria-label", `Add to ${homeSectionName(section)}`);
  const body = node("div", null, "sheet-body");
  const head = node("div", null, "sheet-head");
  head.append(node("h2", `Add to ${homeSectionName(section)}`), closeButton(() => dialog.close()));
  body.append(head);

  const place = card => {
    section.cards.push({...card, visible: true});
    dialog.close();
    scheduleHomeSave();
    render();
  };
  // One row style for everything: new tiles first, then the ones not on Home yet.
  const addRow = (glyphIcon, slot, title, note, onClick) => {
    const row = node("button", null, "home-add-row");
    row.type = "button";
    const glyph = node("span", null, "glyph");
    glyph.dataset.slot = slot;
    glyph.append(icon(glyphIcon));
    const text = node("span");
    text.append(node("strong", title), node("small", note));
    row.append(glyph, text, icon("plus"));
    row.onclick = onClick;
    return row;
  };
  const create = node("div", null, "home-add-list home-add-create");
  create.append(...homeCreateRows(section, addRow, () => dialog.close(), placed, place));
  // A group is only layout: it can be made offline too.
  if (canWrite("home")) {
    create.append(addRow("mdi:folder-outline", "surface", "New group", "A folder of tiles", () => {
      const group = {kind: "group", id: `group-${crypto.randomUUID().slice(0, 8)}`, visible: true, title: "Group", cards: []};
      section.cards.push(group);
      dialog.close();
      scheduleHomeSave();
      render();
      groupEditor(group, section);
    }));
  }
  if (create.children.length) body.append(create);
  if (available.length) {
    const list = node("div", null, "home-add-list");
    for (const card of available) {
      const look = homeCardGlyph(card);
      list.append(addRow(look.icon, look.slot, homeCardTitle(card), homeKindLabels[card.kind], () => place(card)));
    }
    body.append(list);
  } else {
    body.append(node("p", "Everything is on Home already.", "muted"));
  }
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  document.body.append(dialog);
  dialog.showModal();
}

/**
 * Drag a tile (anywhere on it) or a section (by its handle). With a mouse a
 * drag starts once the pointer moves; on a touch screen a tile is held
 * briefly first, so a swipe still scrolls the page. The page reflows live
 * while dragging and the order is read back from it on drop.
 */
let homeDrag = null;
function startHomeDrag(event, item, type) {
  if (!event.isPrimary || event.button !== 0 || homeDrag || !homeEdit) return;
  if (type === "card" && event.target.closest(".home-edit-remove, .home-edit-resize")) return;
  const root = item.closest(".home-edit");
  const list = root.querySelector(".home-edit-sections");
  const hold = event.pointerType === "touch" && type === "card";
  const pointer = event.pointerId;
  const origin = {x: event.clientX, y: event.clientY};
  let x = origin.x, y = origin.y;
  let dragging = false, lift, grab, frame, holdTimer, settled = 0, stale = false;
  const before = JSON.stringify(homeEdit.draft);
  const listeners = new AbortController();
  const options = {signal: listeners.signal};

  function begin() {
    if (!item.isConnected) { finish(false); return; }
    dragging = true;
    homeDrag = {item, type};
    item.classList.remove("home-pressing");
    const source = type === "section" ? item.querySelector(".home-edit-bar") : item;
    const rect = source.getBoundingClientRect();
    grab = {x: origin.x - rect.left, y: origin.y - rect.top};
    lift = source.cloneNode(true);
    lift.classList.add("home-lift", `home-lift-${type}`);
    lift.inert = true;
    lift.setAttribute("aria-hidden", "true");
    lift.style.width = `${rect.width}px`;
    lift.style.height = `${rect.height}px`;
    document.body.append(lift);
    item.classList.add("home-placeholder");
    root.classList.add("dragging", `dragging-${type}`);
    if (event.pointerType === "touch") navigator.vibrate?.(10);
    position();
    frame = requestAnimationFrame(autoscroll);
  }
  function position() {
    lift.style.transform = `translate3d(${x - grab.x}px, ${y - grab.y}px, 0)`;
  }
  // Animate everything that moved when the placeholder changes place.
  function flip(change, containers) {
    const moved = containers.flatMap(container => [...container.children]);
    const first = new Map(moved.map(element => [element, element.getBoundingClientRect()]));
    change();
    settled = performance.now() + 140;
    if (reducedMotion.matches) return;
    for (const element of moved) {
      const was = first.get(element);
      const now = element.getBoundingClientRect();
      const dx = was.left - now.left, dy = was.top - now.top;
      if (dx || dy) element.animate([{transform: `translate(${dx}px, ${dy}px)`}, {transform: "none"}],
        {duration: 180, easing: "cubic-bezier(.22, 1, .36, 1)"});
    }
  }
  function update() {
    // While the page reflows, wait; the next frame catches up.
    stale = performance.now() < settled;
    if (stale) return;
    if (type === "section") {
      const others = [...list.children].filter(element => element !== item);
      const next = others.find(element => {
        const box = element.getBoundingClientRect();
        return y < box.top + box.height / 2;
      }) ?? null;
      if (item.nextElementSibling === next) return;
      flip(() => list.insertBefore(item, next), [list]);
      return;
    }
    const hit = document.elementFromPoint(x, y);
    const grid = hit?.closest(".home-edit-cards")
      ?? hit?.closest(".home-edit-section")?.querySelector(".home-edit-cards");
    // Briefing and Next up take tiles only when they already have some, so
    // nothing appears or grows under the pointer while dragging.
    if (!grid || !root.contains(grid) || !grid.children.length) return;
    let next = null;
    for (const peer of grid.querySelectorAll(":scope > .home-edit-card")) {
      if (peer === item) continue;
      const box = peer.getBoundingClientRect();
      if (y < box.top || (y <= box.bottom && x < box.left + box.width / 2)) { next = peer; break; }
    }
    next ??= grid.querySelector(":scope > .home-edit-add");
    if (item.parentElement === grid && item.nextElementSibling === next) return;
    const from = item.parentElement;
    flip(() => grid.insertBefore(item, next), from === grid ? [grid] : [grid, from]);
  }
  function autoscroll() {
    if (!item.isConnected) { finish(false); return; }
    const edge = 72;
    const delta = y < edge ? Math.max(-16, (y - edge) / 3)
      : y > innerHeight - edge ? Math.min(16, (y - innerHeight + edge) / 3) : 0;
    if (delta) window.scrollBy(0, delta);
    if (delta || (stale && performance.now() >= settled)) update();
    frame = requestAnimationFrame(autoscroll);
  }
  function finish(commit) {
    listeners.abort();
    clearTimeout(holdTimer);
    cancelAnimationFrame(frame);
    item.classList.remove("home-pressing");
    if (!dragging) return;
    homeDrag = null;
    // The click that ends a drag must not open the tile.
    const swallow = click => { click.stopPropagation(); click.preventDefault(); };
    window.addEventListener("click", swallow, {capture: true, once: true});
    setTimeout(() => window.removeEventListener("click", swallow, true), 80);
    root.classList.remove("dragging", `dragging-${type}`);
    item.classList.remove("home-placeholder");
    const target = (type === "section" ? item.querySelector(".home-edit-bar") : item).getBoundingClientRect();
    if (reducedMotion.matches || type === "section") lift.remove();
    else lift.animate([{transform: lift.style.transform}, {transform: `translate3d(${target.left}px, ${target.top}px, 0)`}],
      {duration: 160, easing: "cubic-bezier(.22, 1, .36, 1)"}).finished.then(() => lift.remove(), () => lift.remove());
    const edit = homeEdit;
    if (!edit || !commit) { render(); return; }
    if (type === "section") {
      const order = [...list.children].map(element => element.dataset.sectionId);
      edit.draft.sort((a, b) => order.indexOf(a.id) - order.indexOf(b.id));
    } else {
      const cards = new Map(edit.draft.flatMap(section => section.cards.map(card => [homeCardKey(card), card])));
      for (const grid of root.querySelectorAll(".home-edit-cards")) {
        const section = edit.draft.find(entry => entry.id === grid.dataset.sectionId);
        if (section) section.cards = [...grid.querySelectorAll(":scope > .home-edit-card")]
          .map(element => cards.get(element.dataset.key)).filter(Boolean);
      }
    }
    if (JSON.stringify(edit.draft) !== before) scheduleHomeSave();
    if (edit.redraw) render();
  }

  if (hold) {
    item.classList.add("home-pressing");
    holdTimer = setTimeout(begin, 280);
  }
  window.addEventListener("pointermove", move => {
    if (move.pointerId !== pointer) return;
    x = move.clientX;
    y = move.clientY;
    if (!dragging) {
      const distance = Math.hypot(x - origin.x, y - origin.y);
      if (hold) { if (distance > 8) finish(false); }
      else if (distance > 5) begin();
      return;
    }
    position();
    update();
  }, options);
  window.addEventListener("pointerup", end => { if (end.pointerId === pointer) finish(true); }, options);
  window.addEventListener("pointercancel", end => { if (end.pointerId === pointer) finish(dragging); }, options);
  // Once a held tile lifts, the finger moves it instead of scrolling the page.
  window.addEventListener("touchmove", touch => { if (dragging && touch.cancelable) touch.preventDefault(); }, {...options, passive: false});
  window.addEventListener("keydown", key => { if (key.key === "Escape") finish(false); }, options);
  window.addEventListener("blur", () => finish(false), options);
}

function renderHomeShortcuts(content, title) {
  const section = node("section", null, "home-section");
  const head = node("div", null, "home-section-head");
  head.append(sectionTitle(title));
  section.append(head);
  content.append(section);
  if (!snapshot.shortcuts.length) {
    section.append(empty("home", "No tiles yet.", canWrite("home") && online() ?
      "Choose Edit to add lights, scripts and scenes from Home Assistant." : ""));
    return;
  }
  const grid = node("div", null, "shortcuts");
  const queued = queuedShortcutIds();
  for (const shortcut of snapshot.shortcuts) grid.append(homeShortcutTile(shortcut, queued));
  section.append(grid);
}

/** What a tile does, as a menu entry says it. */
const tileActionLabel = shortcut => ({toggle: "Toggle", scene: "Activate", todoist_quick_add: "Add"})[shortcut.action?.kind] ?? "Run";

/** For a tile set to "Ask first": whether the person confirms running it (true for the rest). */
function askTile(shortcut) {
  if (!shortcut.confirm) return Promise.resolve(true);
  const kind = shortcut.action?.kind;
  const on = onStates.has(shortcut.state?.state);
  const verb = kind === "toggle" ? (shortcut.state?.state ? (on ? "Turn off" : "Turn on") : "Toggle")
    : kind === "scene" ? "Activate" : "Run";
  return confirmDialog(`${verb} ${shortcut.title}?`, shortcut.subtitle || "This tile asks first.", verb, {danger: false});
}

function homeShortcutTile(shortcut, queued, {holdForControls = true} = {}) {
  // A cover with Open/Close gets Up, Stop and Down on the tile itself: the tile is then a
  // group of buttons, and tapping the rest of it opens its sheet.
  const coverButtons = canWrite("home") && coverState(shortcut)
    ? [["open", "up", "Up"], ["stop", "stop", "Stop"], ["close", "down", "Down"]]
      .filter(([id]) => shortcut.controls?.some(control => control.id === id))
    : [];
  const tileButton = coverButtons.length ? node("div", null, "shortcut") : node("button", null, "shortcut");
  if (coverButtons.length) {
    tileButton.tabIndex = 0;
    tileButton.setAttribute("role", "group");
  } else tileButton.type = "button";
  tileButton.dataset.slot = shortcut.color;
  const glyph = node("span", null, "glyph");
  glyph.append(icon(tileIcon(shortcut)));
  const text = node("span");
  text.append(node("span", shortcut.title, "title"));
  if (shortcut.subtitle) text.append(node("span", shortcut.subtitle, "subtitle"));
  tileButton.append(glyph, text);
  const cover = coverState(shortcut);
  if (cover) {
    tileButton.classList.add("is-cover");
    tileButton.append(node("span", cover.label, "state"));
    tileButton.dataset.on = String(cover.open);
    if (coverButtons.length) {
      const actions = node("div", null, "cover-actions");
      for (const [id, glyph, label] of coverButtons) {
        const press = iconButton(glyph, `${label}: ${shortcut.title}`, () => {
          navigator.vibrate?.(10);
          enqueue("tile_control", {shortcutId: shortcut.id, entityId: shortcut.controlEntity, control: id});
        }, "cover-action");
        // The tile's own tap (its sheet) and hold stay off these.
        press.addEventListener("click", event => event.stopPropagation());
        press.addEventListener("pointerdown", event => event.stopPropagation());
        actions.append(press);
      }
      tileButton.append(actions);
    } else if (cover.position != null) {
      // How far it is open, along the bottom of the tile.
      const level = node("span", null, "cover-level");
      level.style.setProperty("--position", `${cover.position}%`);
      tileButton.append(level);
    }
  } else if (shortcut.state?.state) {
    const value = [shortcut.state.state, shortcut.state.unit].filter(Boolean).join(" ");
    tileButton.append(node("span", value, "state"));
    tileButton.dataset.on = String(onStates.has(shortcut.state.state));
  }
  if (queued.has(shortcut.id)) {
    tileButton.classList.add("queued");
    tileButton.append(node("span", null, "spinner"));
  }
  tileButton.setAttribute("aria-label", [shortcut.title, shortcut.subtitle, shortcut.state?.state].filter(Boolean).join(", "));
  if (holdForControls) attachTileControls(tileButton, shortcut);
  if (coverButtons.length) {
    tileButton.onclick = () => showTileControls(shortcut, tileButton);
    tileButton.onkeydown = event => {
      if (event.target === tileButton && (event.key === "Enter" || event.key === " ")) {
        event.preventDefault();
        showTileControls(shortcut, tileButton);
      }
    };
    return tileButton;
  }
  tileButton.onclick = async event => {
    const box = tileButton.getBoundingClientRect();
    const x = event.clientX ? event.clientX - box.left : box.width / 2;
    const y = event.clientY ? event.clientY - box.top : box.height / 2;
    if (tileButton.dataset.asked) delete tileButton.dataset.asked;
    else if (!await askTile(shortcut)) return;
    tileButton.style.setProperty("--x", `${x}px`);
    tileButton.style.setProperty("--y", `${y}px`);
    tileButton.classList.remove("fired");
    tileButton.offsetWidth;
    tileButton.classList.add("fired", "queued");
    if (!tileButton.querySelector(".spinner")) tileButton.append(node("span", null, "spinner"));
    navigator.vibrate?.(12);
    enqueue("run_shortcut", {shortcutId: shortcut.id});
  };
  return tileButton;
}

// Holding (or right-clicking) a tile opens its sheet: details, controls and an
// explicit Run. It never runs the tile itself.
function attachTileControls(tile, shortcut) {
  tile.setAttribute("aria-haspopup", "dialog");
  let timer, origin, fired = false;
  const cancel = () => { clearTimeout(timer); timer = undefined; };
  const open = () => {
    if (!tile.isConnected) return;
    fired = true;
    showTileControls(shortcut, tile);
  };
  tile.addEventListener("pointerdown", event => {
    if (!event.isPrimary || event.button !== 0) return;
    fired = false;
    origin = [event.clientX, event.clientY];
    timer = setTimeout(open, 480);
  });
  tile.addEventListener("pointermove", event => {
    if (timer && Math.hypot(event.clientX - origin[0], event.clientY - origin[1]) > 10) cancel();
  });
  for (const event of ["pointerup", "pointercancel", "pointerleave"]) tile.addEventListener(event, cancel);
  tile.addEventListener("contextmenu", event => {
    event.preventDefault();
    cancel();
    if (!fired || event.button === 2) open();
  });
  tile.addEventListener("keydown", event => {
    if (event.key === "ContextMenu" || (event.shiftKey && event.key === "F10")) {
      event.preventDefault();
      open();
    }
  });
  tile.addEventListener("click", event => {
    if (fired && event.detail) {
      event.preventDefault();
      event.stopImmediatePropagation();
    }
    fired = false;
  }, true);
}

/** A cover's state for its tile and sheet: `position` (0 closed, 100 open) when it reports one,
    a short label ("40%", "Open", "Closing…") and whether it counts as open. Null for other tiles. */
function coverState(shortcut) {
  const entity = shortcut.controlEntity ?? shortcut.action?.entity_id ?? shortcut.id;
  const controls = shortcut.controls ?? [];
  if (!String(entity).startsWith("cover.") && !controls.some(control => ["open", "close", "position"].includes(control.id))) return null;
  const raw = shortcut.state?.state ?? "";
  const position = controls.find(control => control.id === "position")?.value ?? null;
  const moving = {opening: "Opening…", closing: "Closing…"}[raw];
  const label = moving ?? (raw === "unavailable" || raw === "unknown" ? "Unavailable"
    : position != null ? (position >= 100 ? "Open" : position <= 0 ? "Closed" : `${position}%`)
    : raw === "open" ? "Open" : raw === "closed" ? "Closed" : raw);
  return {position, label, open: position != null ? position > 0 : raw === "open" || raw === "opening", moving: !!moving};
}

/** A cover's panel: a window whose blind follows its position (drag it, or tap where it should
    stop), Open/Stop/Close beside it and presets below. `setLabel` updates the sheet's state line. */
function coverControl(shortcut, cover, send, setLabel) {
  const controls = shortcut.controls ?? [];
  const control = id => controls.find(entry => entry.id === id);
  const positionControl = control("position");
  const wrap = node("div", null, "cover-control");
  const pane = node("div", null, "cover-window");
  const blind = node("span", null, "cover-blind");
  const readout = node("span", null, "cover-readout");
  pane.append(blind, readout);
  let position = cover.position ?? (cover.open ? 100 : 0);
  const paint = value => {
    pane.style.setProperty("--closed", `${100 - value}%`);
    readout.textContent = value >= 100 ? "Open" : value <= 0 ? "Closed" : `${value}% open`;
    if (positionControl) {
      pane.setAttribute("aria-valuenow", String(value));
      pane.setAttribute("aria-valuetext", readout.textContent);
    }
  };
  const commit = value => {
    position = Math.max(0, Math.min(100, Math.round(value)));
    paint(position);
    positionControl.value = position;
    setLabel(position >= 100 ? "Open" : position <= 0 ? "Closed" : `${position}%`);
    navigator.vibrate?.(10);
    send(positionControl, position);
  };
  if (positionControl) {
    pane.tabIndex = 0;
    pane.setAttribute("role", "slider");
    pane.setAttribute("aria-label", `${shortcut.title} position`);
    pane.setAttribute("aria-valuemin", "0");
    pane.setAttribute("aria-valuemax", "100");
    // The blind's lower edge follows the pointer: the top of the window is open, the bottom closed.
    const at = event => {
      const box = pane.getBoundingClientRect();
      return 100 - Math.max(0, Math.min(1, (event.clientY - box.top) / box.height)) * 100;
    };
    let dragging = false, last = position;
    pane.addEventListener("pointerdown", event => {
      if (!event.isPrimary || event.button !== 0) return;
      dragging = true;
      pane.setPointerCapture(event.pointerId);
      pane.classList.add("dragging");
      last = Math.round(at(event));
      paint(last);
    });
    pane.addEventListener("pointermove", event => {
      if (!dragging) return;
      last = Math.round(at(event));
      paint(last);
    });
    const end = () => {
      if (!dragging) return;
      dragging = false;
      pane.classList.remove("dragging");
      commit(last);
    };
    pane.addEventListener("pointerup", end);
    pane.addEventListener("pointercancel", () => { dragging = false; pane.classList.remove("dragging"); paint(position); });
    let keyTimer;
    pane.addEventListener("keydown", event => {
      const step = {ArrowUp: 5, ArrowRight: 5, ArrowDown: -5, ArrowLeft: -5, PageUp: 25, PageDown: -25}[event.key];
      const to = event.key === "Home" ? 0 : event.key === "End" ? 100 : step != null ? last + step : null;
      if (to == null) return;
      event.preventDefault();
      last = Math.max(0, Math.min(100, to));
      paint(last);
      clearTimeout(keyTimer);
      keyTimer = setTimeout(() => commit(last), 400);
    });
  } else {
    pane.classList.add("static");
  }
  paint(position);

  const buttons = node("div", null, "cover-buttons");
  for (const [id, glyph, label, to] of [["open", "up", "Open", 100], ["stop", "stop", "Stop", null], ["close", "down", "Close", 0]]) {
    const entry = control(id);
    if (!entry) continue;
    const press = iconButton(glyph, label, () => {
      navigator.vibrate?.(10);
      send(entry);
      if (to != null) { paint(to); setLabel(to ? "Opening…" : "Closing…"); }
    }, "cover-button");
    press.append(node("span", label));
    buttons.append(press);
  }
  wrap.append(pane, buttons);
  if (positionControl) {
    const presets = node("div", null, "cover-presets");
    for (const [label, value] of [["Closed", 0], ["25%", 25], ["50%", 50], ["75%", 75], ["Open", 100]]) {
      presets.append(button(label, () => commit(value), "cover-preset"));
    }
    wrap.append(presets);
  }
  return wrap;
}

/** A tile's controls; `options` turns it into an entity's dialog (the
    Home Assistant search): its own `send` and `onToggle`, no Edit, and an
    `after` section such as recent activity. */
function showTileControls(shortcut, trigger, options = {}) {
  if (document.querySelector(".tile-controls[open]")) return;
  const controlUser = username;
  const dialog = node("dialog", null, "sheet tile-controls");
  dialog.dataset.slot = shortcut.color;
  const body = node("div", null, "sheet-body");
  const send = (control, value) => {
    if (username !== controlUser) { dialog.close(); return; }
    if (options.send) options.send(control, value);
    else enqueue("tile_control", {shortcutId: shortcut.id, entityId: shortcut.controlEntity, control: control.id, value});
  };

  // Head: the tile itself, its state and, for toggles, a power switch.
  const head = node("div", null, "tile-controls-head");
  const glyph = node("span", null, "glyph");
  glyph.append(icon(tileIcon(shortcut)));
  const heading = node("div", null, "tile-controls-heading");
  const title = node("h2", shortcut.title);
  title.id = "tile-controls-title";
  dialog.setAttribute("aria-labelledby", title.id);
  const state = node("p", null, "muted");
  heading.append(title, state);
  head.append(glyph, heading);
  let on = onStates.has(shortcut.state?.state);
  const brightness = shortcut.controls.find(control => control.id === "brightness");
  const describe = () => {
    const coverNow = coverState(shortcut);
    if (coverNow) {
      state.textContent = coverNow.label;
      dialog.classList.toggle("is-on", coverNow.open);
      return;
    }
    const parts = [shortcut.state?.state ? (on ? "On" : shortcut.state.state === "off" ? "Off" : shortcut.state.state) : shortcut.subtitle];
    if (on && brightness?.value != null) parts.push(`${brightness.value}%`);
    state.textContent = parts.filter(Boolean).join(" · ");
    dialog.classList.toggle("is-on", on);
  };
  if (shortcut.action?.kind === "toggle" || (options.toggle && canWrite("home"))) {
    const power = node("input", null, "switch tile-controls-power");
    power.type = "checkbox";
    power.checked = on;
    power.setAttribute("aria-label", `Turn ${shortcut.title} on or off`);
    power.onchange = async () => {
      if (username !== controlUser) { dialog.close(); return; }
      on = power.checked;
      describe();
      navigator.vibrate?.(10);
      if (options.onToggle) options.onToggle();
      else enqueue("run_shortcut", {shortcutId: shortcut.id});
    };
    head.append(power);
  }
  head.append(closeButton(() => dialog.close()));
  body.append(head);

  // What the tile does, and an explicit way to do it for scripts and scenes.
  const kind = shortcut.action?.kind;
  const what = {toggle: "Toggles", script: "Runs a script", scene: "Activates a scene", service: "Calls a service", todoist_quick_add: "Adds to Todoist"}[kind];
  if (what && shortcut.action) {
    // What it does as a small card: the action, its target on one line, Run.
    const info = node("div", null, "tile-controls-info");
    const text = node("div", null, "tile-controls-what");
    const target = node("code", describeAction(shortcut.action));
    target.title = describeAction(shortcut.action);
    text.append(node("small", what), target);
    info.append(text);
    if (kind !== "toggle") {
      info.append(button(kind === "scene" ? "Activate" : "Run", async () => {
        if (username !== controlUser) { dialog.close(); return; }
        navigator.vibrate?.(10);
        enqueue("run_shortcut", {shortcutId: shortcut.id});
        dialog.close();
      }, "button primary", kind === "scene" ? "sparkle" : "play"));
    }
    body.append(info);
  }
  const writable = canWrite("home");
  const cover = writable && coverState(shortcut);
  if (cover) body.append(coverControl(shortcut, cover, send, label => { state.textContent = label; }));
  const commands = writable && !cover ? shortcut.controls.filter(control => control.min == null) : [];
  if (commands.length) {
    const row = node("div", null, "tile-controls-commands");
    const commandIcon = {open: "up", close: "down", stop: "stop", run: "play", lock: "lock", unlock: "lock", play_pause: "play", start: "play", return: "home"};
    for (const control of commands) {
      const choice = button(control.label, () => { navigator.vibrate?.(10); send(control); }, "tile-controls-command", commandIcon[control.id] ?? "play");
      row.append(choice);
    }
    body.append(row);
  }

  for (const control of writable && !cover ? shortcut.controls.filter(entry => entry.min != null) : []) {
    if (control.id === "color") { body.append(colorControl(control, value => send(control, value))); continue; }
    const unit = control.id === "temperature" ? " K" : "%";
    const wrap = node("div", null, `tile-slider tile-slider-${control.id}`);
    const input = node("input");
    input.type = "range";
    input.min = control.min;
    input.max = control.max;
    input.step = control.id === "temperature" ? 50 : 1;
    input.value = control.value ?? Math.round((control.min + control.max) / 2);
    // The text twice: dark over the filled part, light over the rest.
    const outputs = [];
    const layers = ["", " filled"].map(variant => {
      const layer = node("span", null, `tile-slider-text${variant}`);
      layer.setAttribute("aria-hidden", "true");
      const label = node("span", null, "tile-slider-label");
      label.append(icon({brightness: "sun", temperature: "thermometer", position: "expand"}[control.id] ?? "bolt"), node("span", control.label));
      const output = node("span", null, "tile-slider-value");
      outputs.push(output);
      layer.append(label, output);
      return layer;
    });
    input.setAttribute("aria-label", control.label);
    const paint = () => {
      const share = (input.value - control.min) / (control.max - control.min || 1);
      wrap.style.setProperty("--fill", `${Math.round(share * 1000) / 10}%`);
      for (const output of outputs) output.textContent = input.value + unit;
      input.setAttribute("aria-valuetext", input.value + unit);
    };
    input.oninput = paint;
    input.onchange = () => {
      control.value = Number(input.value);
      if (control.id === "brightness") { on = control.value > 0 || on; describe(); }
      send(control, Number(input.value));
    };
    paint();
    wrap.append(input, ...layers);
    body.append(wrap);
  }

  if (options.after) body.append(options.after());
  if (!options.send && canWrite("home") && online() && shortcut.action?.kind !== "todoist_quick_add") {
    const foot = node("div", null, "tile-controls-foot");
    foot.append(button("Edit", () => {
      dialog.close();
      editTile({user: username, tile: bareTile(shortcut), admin: snapshot.user.admin,
        onSave: tile => saveOwnTiles(list => list.map(item => item.id === tile.id ? tile : item), "Tile saved"),
        onDelete: () => saveOwnTiles(list => list.filter(item => item.id !== shortcut.id), "Tile removed")});
    }, "button ghost", "edit"));
    body.append(foot);
  }
  describe();
  dialog.append(body);
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  dialog.addEventListener("close", () => {
    dialog.remove();
    if (trigger?.isConnected) trigger.focus();
  }, {once: true});
  document.body.append(dialog);
  dialog.showModal();
}

// Light colors: common presets, plus the system picker for anything else.
const lightPresets = [0xffb46b, 0xfff4e5, 0xff3b30, 0xff9500, 0xffd60a, 0x34c759, 0x32d1ff, 0x0a84ff, 0xbf5af2, 0xff375f];
function colorControl(control, send) {
  const wrap = node("div", null, "tile-colors");
  wrap.append(node("span", control.label, "tile-colors-label"));
  const row = node("div", null, "tile-colors-row");
  row.setAttribute("role", "radiogroup");
  row.setAttribute("aria-label", control.label);
  const hex = value => "#" + value.toString(16).padStart(6, "0");
  const near = value => control.value != null && Math.abs((control.value >> 16) - (value >> 16)) < 12
    && Math.abs(((control.value >> 8) & 255) - ((value >> 8) & 255)) < 12 && Math.abs((control.value & 255) - (value & 255)) < 12;
  const pick = value => {
    control.value = value;
    for (const choice of row.querySelectorAll("[role=radio]")) {
      choice.setAttribute("aria-checked", String(Number(choice.dataset.value) === value));
    }
    custom.style.setProperty("--swatch", hex(value));
    navigator.vibrate?.(8);
    send(value);
  };
  for (const value of lightPresets) {
    const choice = node("button", null, "tile-color");
    choice.type = "button";
    choice.dataset.value = value;
    choice.style.setProperty("--swatch", hex(value));
    choice.setAttribute("role", "radio");
    choice.setAttribute("aria-label", hex(value));
    choice.setAttribute("aria-checked", String(near(value)));
    choice.onclick = () => pick(value);
    row.append(choice);
  }
  const custom = node("label", null, "tile-color custom");
  custom.title = "Other color";
  custom.style.setProperty("--swatch", hex(control.value ?? 0xffffff));
  const input = node("input");
  input.type = "color";
  input.value = hex(control.value ?? 0xffffff);
  input.setAttribute("aria-label", "Other color");
  input.onchange = () => pick(parseInt(input.value.slice(1), 16));
  custom.append(input, icon("plus"));
  row.append(custom);
  wrap.append(row);
  return wrap;
}

const taskSectionLabels = {groceries: "Groceries", overdue: "Overdue", today: "Today"};

function taskSectionLayout(settings) {
  return sectionLayout(settings?.taskSections, taskSectionLabels);
}

const tvSectionLabels = {
  continueWatching: "Continue watching", nextUp: "Next up", recentlyAdded: "Recently added",
  downloads: "Downloads", requests: "Your requests", upcoming: "Coming up",
};

function tvSectionLayout(settings) {
  return sectionLayout(settings?.tvSections, tvSectionLabels);
}

/** Saved sections first, then any the user hasn't arranged yet, each once. */
function sectionLayout(saved, labels) {
  const defaults = Object.keys(labels).map(section => ({section, visible: true}));
  const seen = new Set();
  return [...(saved ?? []), ...defaults].filter(({section}) => {
    if (!Object.hasOwn(labels, section) || seen.has(section)) return false;
    seen.add(section);
    return true;
  });
}

const collapsedByDefault = (page, section) =>
  (page === "admin" && section !== "services") ||
  ((page === "tv" || page === "stash") && section === "downloads");
const sectionCollapsed = (page, entry) => entry.collapsed ?? collapsedByDefault(page, entry.section);
// Opened or closed by tapping the header, until the next reload.
const sectionOpenNow = new Map();

/**
 * Let a section fold to its header: tapping the header shows or hides the
 * rest. `collapsed` is the user's choice (Edit), a tap overrides it for now.
 */
function collapsible(element, page, section, collapsed) {
  const header = element.querySelector(".section-title, h2");
  if (!header) return element;
  let keep = header;
  while (keep.parentElement && keep.parentElement !== element) keep = keep.parentElement;
  keep.classList.add("collapse-keep");
  const key = `${page}:${section}`;
  const apply = shut => {
    element.classList.toggle("is-collapsed", shut);
    header.setAttribute("aria-expanded", String(!shut));
  };
  header.classList.add("collapse-toggle");
  header.tabIndex = 0;
  header.setAttribute("role", "button");
  const chevron = icon("down");
  chevron.classList.add("collapse-chevron");
  header.append(chevron);
  const toggle = () => {
    const shut = !element.classList.contains("is-collapsed");
    sectionOpenNow.set(key, !shut);
    apply(shut);
  };
  header.addEventListener("click", event => { if (!event.target.closest("a, button, input")) toggle(); });
  header.addEventListener("keydown", event => {
    if (event.key === "Enter" || event.key === " ") { event.preventDefault(); toggle(); }
  });
  apply(sectionOpenNow.has(key) ? !sectionOpenNow.get(key) : collapsed);
  return element;
}

/**
 * Edit mode for Tasks and the media page, the same as Home's: the sections as
 * cards with a grip to drag and an eye to hide, saved as they change, Done to
 * leave. Grocery store sections get their own eyes inside Groceries.
 */
function pageEditView(content, {title, labels, setting, layout, shown = () => true, toggles = null}) {
  const user = username;
  const edit = pageEdit;
  if (!edit.draft) {
    edit.draft = layout(snapshot.settings).map(entry => ({...entry}));
    edit.hidden = new Set(toggles ? snapshot.settings?.[toggles.setting] ?? [] : []);
  }
  const status = node("span", null, "home-edit-status");
  status.setAttribute("role", "status");
  const paint = () => paintHomeStatus(status, edit);
  const persist = async () => {
    clearTimeout(edit.timer);
    edit.timer = null;
    edit.status = "saving";
    paint();
    try {
      const current = await loadProfile(user);
      const ids = new Set(edit.draft.map(entry => entry.section));
      const remaining = layout(current.settings).filter(entry => !ids.has(entry.section));
      const settings = {...current.settings, [setting]: [...edit.draft, ...remaining]};
      if (toggles) settings[toggles.setting] = [...edit.hidden];
      const stored = await saveProfile(user, {settings}, current.version);
      if (snapshot?.user.username === user) {
        snapshot = {...snapshot, settings: stored.settings, profileVersion: stored.version};
        write("snapshot", snapshot);
      }
      edit.status = "saved";
    } catch (error) {
      edit.status = "error";
      toast(error.message || "Couldn't save the sections.", "error");
    }
    paint();
  };
  edit.retry = persist;
  const save = () => {
    clearTimeout(edit.timer);
    edit.status = "saving";
    paint();
    edit.timer = setTimeout(() => void persist(), 400);
  };
  const done = async () => {
    if (edit.timer) await persist();
    pageEdit = null;
    render();
  };

  const head = node("div", null, "page-head");
  const end = node("div", null, "today-toolbar-end");
  end.append(status, button("Done", done, "button primary", "check"));
  head.append(node("h1", title, "page-title"), end);
  const hint = node("p", "Drag sections to move them. The arrow shows a section collapsed, the eye hides it.", "home-edit-hint");
  const list = node("div", null, "home-edit-sections page-edit-sections");
  const available = () => edit.draft.filter(({section}) => shown(section));
  const move = (from, to) => {
    const items = available();
    if (to < 0 || to >= items.length || from === to) return;
    items.splice(to, 0, ...items.splice(from, 1));
    edit.draft = [...items, ...edit.draft.filter(({section}) => !shown(section))];
    save();
    draw(items[to].section);
  };
  function draw(focus) {
    list.replaceChildren();
    available().forEach((entry, index) => {
      const name = labels[entry.section];
      const box = node("section", null, `home-edit-section${entry.visible ? "" : " is-hidden"}`);
      box.dataset.draggable = "section";
      const bar = node("div", null, "home-edit-bar");
      bar.tabIndex = 0;
      bar.setAttribute("aria-label", `${name}${entry.visible ? "" : ", hidden"}. Alt+arrow keys move it.`);
      bar.addEventListener("keydown", event => {
        if (!event.altKey || !["ArrowUp", "ArrowDown"].includes(event.key)) return;
        event.preventDefault();
        move(index, index + (event.key === "ArrowUp" ? -1 : 1));
      });
      const grip = homeDropHandle(box, hit => list.contains(hit) ? list : null, (_, next) => move(index, next));
      grip.classList.add("home-edit-grip");
      bar.append(grip, node("span", name, "home-edit-title page-edit-title"));
      if (!entry.visible) bar.append(node("span", "Hidden", "home-edit-badge"));
      const folded = sectionCollapsed(edit.page, entry);
      if (entry.visible && folded) bar.append(node("span", "Collapsed", "home-edit-badge"));
      // Collapsed: only the header shows until it's tapped.
      bar.append(iconButton(folded ? "down" : "up", folded ? `Show ${name} open` : `Show ${name} collapsed`, () => {
        entry.collapsed = !folded;
        sectionOpenNow.delete(`${edit.page}:${entry.section}`);
        save();
        draw(entry.section);
      }, "icon-button small"));
      bar.append(iconButton(entry.visible ? "eye" : "eye-off", entry.visible ? `Hide ${name}` : `Show ${name}`, () => {
        entry.visible = !entry.visible;
        save();
        draw(entry.section);
      }, "icon-button small"));
      box.append(bar);
      if (toggles && entry.section === toggles.section && toggles.items.length) {
        const stores = node("div", null, "page-edit-stores");
        stores.append(node("p", toggles.title, "page-edit-stores-title"));
        for (const item of toggles.items) {
          const hidden = edit.hidden.has(item.id);
          const row = node("div", null, `page-edit-store${hidden ? " is-hidden" : ""}`);
          row.append(node("span", item.label), ...(hidden ? [node("span", "Hidden", "home-edit-badge")] : []),
            iconButton(hidden ? "eye-off" : "eye", hidden ? `Show ${item.label}` : `Hide ${item.label}`, () => {
              if (hidden) edit.hidden.delete(item.id); else edit.hidden.add(item.id);
              save();
              draw();
            }, "icon-button small"));
          stores.append(row);
        }
        box.append(stores);
      }
      list.append(box);
      if (focus === entry.section) requestAnimationFrame(() => bar.focus());
    });
  }
  draw();
  paint();
  content.append(head, hint, list);
}

function startPageEdit(page) {
  pageEdit = {page};
  render();
}

const taskEditOptions = () => {
  const stores = Array.isArray(snapshot.groceries) ? snapshot.grocerySections ?? [] : [];
  return {
    title: "Tasks", labels: taskSectionLabels, setting: "taskSections", layout: taskSectionLayout,
    shown: section => section === "groceries" ? Array.isArray(snapshot.groceries) : !snapshot.groceriesOnly,
    toggles: {section: "groceries", title: "Store sections", setting: "hiddenGrocerySections",
      items: stores.map(({id, name}) => ({id, label: name}))},
  };
};

const stashSectionLabels = {recentlyAdded: "Recently added", downloads: "Downloads", library: "Library"};
const stashSectionLayout = settings => sectionLayout(settings?.stashSections, stashSectionLabels);
const stashEditOptions = () => ({title: "Stash", labels: stashSectionLabels, setting: "stashSections", layout: stashSectionLayout});

const tvEditOptions = () => ({title: "TV", labels: tvSectionLabels, setting: "tvSections", layout: tvSectionLayout});

function renderTasks(content) {
  const {tasks, user} = snapshot;
  const queued = queuedTaskIds();
  const open = tasks.filter(task => !queued.has(task.id));
  if (pageEdit?.page === "tasks" && user.connectors.todoist) {
    pageEditView(content, taskEditOptions());
    return;
  }
  const title = node("h1", "Tasks", "page-title");
  const header = node("div", null, "page-head");
  header.append(title);
  content.append(header);
  if (!user.connectors.todoist) {
    content.append(empty("tasks", "Todoist is not connected.", "Ask the server operator to add a Todoist token for your account."));
    return;
  }
  const undo = iconButton("undo", "Undo", () => undoTask(), "icon-button");
  undo.dataset.taskUndo = "";
  undo.title = "Undo (Ctrl+Z)";
  undo.hidden = !taskHistory.length;
  const actions = node("div", null, "page-actions");
  actions.append(undo, button("Edit", () => startPageEdit("tasks"), "button ghost", "edit"));
  header.append(actions);
  const sectionsById = new Map();
  if (!canWrite("tasks")) content.append(node("p", readOnlyText("tasks"), "muted"));
  if (Array.isArray(snapshot.groceries)) {
    const groceries = effectiveGroceries();
    const sections = snapshot.grocerySections ?? [];
    const known = new Set(sections.map(section => section.id));
    const unsectioned = groceries.filter(task => !known.has(task.sectionId));
    const section = node("section", null, "task-group");
    // Sections hidden in Edit are left out with their items.
    const hidden = new Set(snapshot.settings?.hiddenGrocerySections ?? []);
    const groups = [{id: null, name: "No section", tasks: unsectioned}, ...sections.filter(({id}) => !hidden.has(id)).map(({id, name}) =>
      ({id, name, tasks: groceries.filter(task => task.sectionId === id)}))];
    // Counted like the other sections: the items it shows.
    section.append(sectionTitle("Groceries", groups.reduce((sum, group) => sum + group.tasks.filter(task => !task.parentId).length, 0)));
    for (const group of groups) {
      const block = taskSection(`grocery-section-${group.id ?? "none"}`, group.name, group.tasks, "h3", {group, groups});
      if (!group.id) block.firstElementChild.hidden = true;
      section.append(block);
    }
    if (!groceries.length) section.append(node("p", "No grocery items.", "muted"));
    sectionsById.set("groceries", section);
  }
  // Todoist decides where a new task goes, so until it is sent it waits here.
  const waiting = outbox().filter(item => item.kind === "task_add");
  if (waiting.length) {
    const section = node("section", null, "task-group");
    section.append(sectionTitle("Waiting to send", waiting.length));
    const list = node("ul", null, "task-list");
    for (const {params} of waiting) {
      const row = node("li", null, "task waiting-task");
      const line = node("div", null, "task-row");
      line.append(icon("clock"), node("span", params.text));
      row.append(line);
      list.append(row);
    }
    section.append(list);
    content.append(section);
  }
  if (canWrite("tasks") && (Array.isArray(snapshot.groceries) || !snapshot.groceriesOnly)) {
    const hasGroceries = Array.isArray(snapshot.groceries);
    const hasTasks = !snapshot.groceriesOnly;
    content.append(iconButton("plus", hasGroceries ? "Add grocery item" : "Add task",
      () => taskAddSheet(hasGroceries, hasTasks), "button primary tasks-fab"));
  }
  const groups = [["overdue", "Overdue", open.filter(isOverdue)], ["today", "Today", open.filter(task => !isOverdue(task))]];
  for (const [id, heading, group] of groups) {
    // Nothing overdue needs no section; an empty Today still says so.
    if (!group.length && id === "overdue") continue;
    const block = taskSection(id, heading, group);
    if (!group.length) block.append(node("p", "Nothing due today.", "muted task-empty"));
    sectionsById.set(id, block);
  }
  for (const entry of taskSectionLayout(snapshot.settings)) {
    if (entry.visible && sectionsById.has(entry.section)) {
      content.append(collapsible(sectionsById.get(entry.section), "tasks", entry.section, sectionCollapsed("tasks", entry)));
    }
  }
  if (openTaskId && !document.querySelector("dialog.task-sheet")) void taskSheet(openTaskId);
}

/** Todoist writes "every Monday,Wednesday"; a space after each comma reads better. */
const dueText = text => text?.replace(/,(?=\S)/g, ", ");

function taskSection(id, heading, tasks, headingTag, grocery) {
  const section = node("section", null, "task-group");
  section.dataset.group = id;
  section.append(sectionTitle(heading, grocery ? null : tasks.length, headingTag));
  if (grocery) {
    section.classList.add("grocery-group");
    section.dataset.sectionId = grocery.group.id ?? "";
  }
  const list = node("ul", null, "task-list");
  for (const task of tasks) list.append(taskRow(task, grocery));
  section.append(list);
  if (grocery?.group.id && !tasks.length) {
    // A dashed slot that items can be dragged into.
    const slot = node("div", null, "grocery-section-empty");
    slot.append(icon("cart"), node("span", "Nothing here yet"));
    if (canWrite("tasks")) slot.append(node("small", "Drag items here"));
    section.append(slot);
  }
  return section;
}

function taskAddSheet(hasGroceries, hasTasks) {
  const dialog = node("dialog", null, "sheet");
  const body = node("div", null, "sheet-body task-add-sheet");
  const head = node("div", null, "sheet-head");
  const title = node("h2");
  head.append(title, closeButton(() => dialog.close()));
  body.append(head);
  let groceries = hasGroceries;
  let form;
  const switchMode = hasGroceries && hasTasks
    ? button("", () => { groceries = !groceries; setMode(); }, "button ghost") : null;
  function setMode() {
    title.textContent = groceries ? "Add grocery item" : "Add task";
    dialog.setAttribute("aria-label", title.textContent);
    const next = taskComposer(groceries, () => dialog.close());
    const input = next.querySelector("input");
    input.autofocus = true;
    if (form) {
      input.value = form.querySelector("input").value;
      input.dispatchEvent(new Event("input"));
      form.replaceWith(next);
      input.focus();
    } else {
      body.append(next);
    }
    form = next;
    if (switchMode) switchMode.textContent = groceries ? "Add a task instead" : "Add a grocery item instead";
  }
  setMode();
  if (switchMode) body.append(switchMode);
  dialog.append(body);
  dialog.addEventListener("close", () => dialog.remove(), {once: true});
  document.body.append(dialog);
  dialog.showModal();
}

function taskComposer(groceries, onAdded) {
  const form = node("form", null, "composer-line");
  const input = node("input");
  input.setAttribute("aria-label", groceries ? "New grocery item" : "New task");
  input.placeholder = groceries ? "Add a grocery item" : "Add a task, e.g. Call the plumber tomorrow at 10";
  input.required = true;
  input.maxLength = groceries ? 500 : 2000;
  input.enterKeyHint = "done";
  const submit = node("button", null, "button primary");
  submit.append(icon("plus"), document.createTextNode("Add"));
  form.append(icon("tasks"), input, submit);
  form.onsubmit = event => {
    event.preventDefault();
    const value = input.value.trim();
    if (!value) return;
    const params = {text: value};
    if (groceries) params.groceries = true;
    enqueue("task_add", params);
    input.value = "";
    onAdded?.();
  };
  if (!groceries) return form;
  const field = node("div", null, "grocery-entry");
  const suggestions = node("div", null, "grocery-suggestions");
  suggestions.setAttribute("aria-label", "Grocery history suggestions");
  field.append(form, suggestions);
  function complete() {
    const query = input.value.trim().toLowerCase();
    suggestions.replaceChildren();
    if (!query) return;
    const matches = (snapshot.groceryHistory ?? []).filter(name => {
      const normalized = name.toLowerCase();
      return normalized !== query && normalized.includes(query);
    });
    const ranked = [...matches.filter(name => name.toLowerCase().startsWith(query)),
      ...matches.filter(name => !name.toLowerCase().startsWith(query))];
    for (const name of ranked.slice(0, 5)) {
      suggestions.append(button(name, () => {
        input.value = name;
        complete();
        input.focus();
      }, "button ghost"));
    }
  }
  input.addEventListener("input", complete);
  return field;
}

function groceryPlace(taskId, sectionId, beforeTaskId = null) {
  enqueue("grocery_place", {taskId, sectionId, beforeTaskId});
  render();
}

function groceryDrag(row, taskId, openMenu) {
  row.addEventListener("pointerdown", event => {
    if (!event.isPrimary || event.button !== 0 || event.target.closest(".task-check")) return;
    const listeners = new AbortController();
    const options = {signal: listeners.signal};
    const touch = event.pointerType === "touch";
    let armed = !touch;
    const timer = touch && setTimeout(() => { armed = true; navigator.vibrate?.(12); }, 400);
    let preview, offsetX, offsetY;
    const pointer = event.pointerId;
    if (touch) document.addEventListener("touchmove", move => {
      if (armed) move.preventDefault();
    }, {...options, passive: false});
    let {clientX: x, clientY: y} = event;
    const startX = x, startY = y;
    let active = false, frame, target, before, marker;
    function update() {
      preview.style.transform = `translate3d(${x - offsetX}px, ${y - offsetY}px, 0)`;
      marker?.classList.remove("grocery-drop-before", "grocery-drop-end");
      const hit = document.elementFromPoint(x, y);
      target = hit?.closest(".grocery-group");
      const hovered = hit?.closest("[data-grocery-task]");
      const rows = [...(target?.querySelectorAll("[data-grocery-task]") ?? [])].filter(el => el !== row);
      before = null;
      if (target && hovered) {
        const rect = hovered.getBoundingClientRect();
        before = rows.find(el => el === hovered && y < rect.top + rect.height / 2 ||
          el.getBoundingClientRect().top >= rect.bottom);
      } else if (target && y < (rows[0]?.getBoundingClientRect().top ?? 0)) {
        before = rows[0];
      }
      marker = before || target;
      marker?.classList.add(before ? "grocery-drop-before" : "grocery-drop-end");
    }
    function scroll() {
      if (!row.isConnected) { finish({pointerId: pointer}); return; }
      const edge = 65;
      const delta = y < edge ? -Math.min(14, (edge - y) / 3)
        : y > innerHeight - edge ? Math.min(14, (y - innerHeight + edge) / 3) : 0;
      if (delta) {
        window.scrollBy(0, delta);
        update();
      }
      frame = requestAnimationFrame(scroll);
    }
    window.addEventListener("pointermove", move => {
      if (move.pointerId !== pointer) return;
      x = move.clientX;
      y = move.clientY;
      if (!active) {
        if (Math.hypot(x - startX, y - startY) < 5) return;
        if (!armed || !row.isConnected) { finish(move); return; }
        active = true;
        const card = row.querySelector(".task-row");
        const rect = card.getBoundingClientRect();
        offsetX = startX - rect.left;
        offsetY = startY - rect.top;
        preview = card.cloneNode(true);
        preview.classList.add("grocery-drag-preview");
        preview.style.width = `${rect.width}px`;
        preview.inert = true;
        preview.setAttribute("aria-hidden", "true");
        document.body.append(preview);
        row.classList.add("grocery-dragging");
        frame = requestAnimationFrame(scroll);
      }
      update();
    }, options);
    function finish(end) {
      if (end.pointerId !== pointer) return;
      listeners.abort();
      clearTimeout(timer);
      if (end.type === "pointerup" && active && target?.isConnected) {
        const sameGroup = target === row.closest(".grocery-group");
        const next = [...target.querySelectorAll("[data-grocery-task]")].find(el =>
          el !== row && (row.compareDocumentPosition(el) & Node.DOCUMENT_POSITION_FOLLOWING));
        if (!sameGroup || (before || null) !== (next || null)) {
          groceryPlace(taskId, target.dataset.sectionId || null, before?.dataset.groceryTask ?? null);
        }
      }
      if (end.type === "pointerup" && touch && armed && !active && row.isConnected) {
        openMenu(x, y);
      }
      if (active || (touch && armed && end.type === "pointerup")) {
        const suppress = event => { event.preventDefault(); event.stopImmediatePropagation(); };
        row.addEventListener("click", suppress, {capture: true, once: true});
        setTimeout(() => row.removeEventListener("click", suppress, true), 0);
      }
      cancelAnimationFrame(frame);
      marker?.classList.remove("grocery-drop-before", "grocery-drop-end");
      row.classList.remove("grocery-dragging");
      preview?.remove();
    }
    window.addEventListener("pointerup", finish, options);
    window.addEventListener("pointercancel", finish, options);
    window.addEventListener("blur", () => finish({pointerId: pointer}), options);
    if (touch) row.addEventListener("contextmenu", menu => {
      menu.preventDefault();
      menu.stopImmediatePropagation();
    }, {...options, capture: true});
  });
}

function taskRow(task, grocery) {
  const item = node("li", null, "task");
  item.dataset.priority = task.priority;
  const movable = grocery && !task.parentId && canWrite("tasks");
  attachMenu(item, () => taskMenu(task, movable ? grocery : null), task.content, !movable);
  if (movable) item.dataset.groceryTask = task.id;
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
  const body = node("button", null, "task-body");
  body.type = "button";
  body.setAttribute("aria-label", `Open ${task.content}`);
  body.onclick = () => { setRoute(`/tasks/${task.id}`); void taskSheet(task.id); };
  body.append(node("span", task.content, "task-content"));
  if (task.description) body.append(node("p", task.description, "task-description"));
  const meta = node("div", null, "task-meta");
  const due = task.due;
  if (due?.date) {
    const overdue = isOverdue(task);
    const hasTime = due.date.length > 10;
    const label = overdue
      ? new Date(`${due.date.slice(0, 10)}T00:00`).toLocaleDateString([], {weekday: "short", day: "numeric", month: "short"})
      : hasTime ? new Date(due.date).toLocaleTimeString([], clock) : null;
    if (label) {
      const when = node("span", null, overdue ? "overdue" : "");
      when.append(icon("clock"), document.createTextNode(label));
      meta.append(when);
    }
    if (due.isRecurring) {
      const recurring = node("span");
      recurring.append(icon("repeat"), document.createTextNode(dueText(due.string) || "Repeats"));
      meta.append(recurring);
    }
  }
  if (task.commentCount) {
    const comments = node("span");
    comments.append(icon("chat"), document.createTextNode(String(task.commentCount)));
    comments.title = `${task.commentCount} comment${task.commentCount === 1 ? "" : "s"}`;
    meta.append(comments);
  }
  for (const label of task.labels ?? []) meta.append(node("span", label, "label"));
  if (meta.children.length) body.append(meta);
  row.append(check, body);
  if (movable) groceryDrag(item, task.id, (x, y) => contextMenu(x, y, taskMenu(task, grocery), task.content));
  wrapper.append(row);
  item.append(wrapper);
  return item;
}

/* ---------- Task details ---------- */
// Offline, or an admin made Tasks read-only for this user.
const taskLocked = detail => !!detail.offline || !canWrite("tasks");
// Links in Todoist text become anchors; everything else stays text.
function linkified(text, className) {
  const element = node("p", null, className);
  for (const part of (text ?? "").split(/(https?:\/\/[^\s<>"]+)/)) {
    if (/^https?:\/\//.test(part)) {
      const link = node("a", part);
      link.href = part;
      link.target = "_blank";
      link.rel = "noopener noreferrer";
      element.append(link);
    } else element.append(document.createTextNode(part));
  }
  return element;
}
const priorityLabels = [[4, "P1"], [3, "P2"], [2, "P3"], [1, "P4"]];
const dueLabel = due => {
  if (!due?.date) return "";
  if (due.string) return dueText(due.string);
  const date = new Date(due.date.length > 10 ? due.date : `${due.date}T00:00`);
  return due.date.length > 10
    ? date.toLocaleString([], {weekday: "short", day: "numeric", month: "short", ...clock})
    : date.toLocaleDateString([], {weekday: "short", day: "numeric", month: "short"});
};

/** Like Todoist's task view: details, subtasks and comments, editable. */
async function taskSheet(id) {
  document.querySelector("dialog.task-sheet")?.close();
  const dialog = node("dialog", null, "sheet task-sheet");
  const body = node("div", null, "sheet-body");
  body.append(loading());
  dialog.append(body);
  const close = () => dialog.close();
  dialog.addEventListener("close", () => {
    dialog.remove();
    if (taskPath.test(location.pathname)) { history.replaceState(null, "", "/tasks"); openTaskId = undefined; }
  });
  document.body.append(dialog);
  dialog.showModal();

  let detail;
  try {
    detail = await json(`/tasks/${encodeURIComponent(id)}`);
  } catch (error) {
    const cached = [...(snapshot?.tasks ?? []), ...(snapshot?.groceries ?? [])].find(task => task.id === id);
    if (!cached) {
      const head = node("div", null, "sheet-head");
      head.append(node("h2", "Task"), closeButton(close));
      body.replaceChildren(head, error.status === 404
        ? empty("tasks", "This task is gone.", "It was completed or deleted in Todoist.")
        : online() ? empty("alert", "Couldn't load this task.", error.message) : offlineNotice());
      return;
    }
    detail = {...cached, subtasks: [], comments: [], offline: true};
  }
  const draw = () => {
    body.replaceChildren();
    const head = node("div", null, "task-head");
    const check = node("button", null, "task-check");
    check.type = "button";
    check.setAttribute("aria-label", "Complete task");
    check.append(icon("check"));
    check.onclick = () => {
      check.classList.add("done");
      enqueue("task_close", {taskId: detail.id});
      setTimeout(close, reducedMotion.matches ? 0 : 450);
    };
    const title = node("textarea", null, "task-title");
    title.value = detail.content;
    title.rows = 1;
    title.maxLength = 500;
    title.setAttribute("aria-label", "Task");
    title.readOnly = taskLocked(detail);
    title.addEventListener("keydown", event => { if (event.key === "Enter") { event.preventDefault(); title.blur(); } });
    title.addEventListener("blur", () => {
      const value = title.value.trim();
      if (value && value !== detail.content) void save({content: value});
      else title.value = detail.content;
    });
    head.append(check, title, closeButton(close));
    body.append(head);

    const facts = node("div", null, "task-facts");
    if (detail.projectName) {
      const project = node("span", null, "fact");
      project.append(icon("tasks"), document.createTextNode(detail.projectName));
      facts.append(project);
    }
    for (const label of detail.labels ?? []) facts.append(node("span", `@${label}`, "fact label"));
    body.append(facts);

    const due = node("input");
    due.value = dueLabel(detail.due);
    due.placeholder = "No due date: type e.g. tomorrow 9am";
    due.readOnly = taskLocked(detail);
    due.setAttribute("aria-label", "Due date");
    const commitDue = () => {
      const value = due.value.trim();
      if (value === dueLabel(detail.due)) return;
      void save({dueString: value || "no date"});
    };
    due.addEventListener("keydown", event => { if (event.key === "Enter") { event.preventDefault(); due.blur(); } });
    due.addEventListener("blur", commitDue);
    const dueField = node("label", null, "field");
    dueField.append(node("span", "Due"), due);

    const priority = node("div", null, "segmented priority");
    priority.setAttribute("role", "radiogroup");
    priority.setAttribute("aria-label", "Priority");
    for (const [value, label] of priorityLabels) {
      const choice = node("button", label);
      choice.type = "button";
      choice.dataset.priority = value;
      choice.setAttribute("role", "radio");
      choice.setAttribute("aria-checked", String(detail.priority === value));
      choice.disabled = taskLocked(detail);
      choice.onclick = () => { if (detail.priority !== value) void save({priority: value}); };
      priority.append(choice);
    }
    const priorityField = node("div", null, "field");
    priorityField.append(node("span", "Priority"), priority);
    const row = node("div", null, "field-row");
    row.append(dueField, priorityField);
    body.append(row);

    const description = node("textarea", null, "task-description-edit");
    description.value = detail.description ?? "";
    description.placeholder = "Add a description";
    description.readOnly = taskLocked(detail);
    description.setAttribute("aria-label", "Description");
    description.addEventListener("blur", () => {
      if (description.value !== (detail.description ?? "")) void save({description: description.value});
    });
    const descriptionField = node("label", null, "field");
    descriptionField.append(node("span", "Description"), description);
    body.append(descriptionField);

    if (detail.subtasks?.length) {
      body.append(node("h3", `Subtasks · ${detail.subtasks.length}`));
      const list = node("ul", null, "task-list subtasks");
      for (const sub of detail.subtasks) list.append(taskRow(sub));
      body.append(list);
    }

    body.append(node("h3", detail.comments?.length ? `Comments · ${detail.comments.length}` : "Comments"));
    const thread = node("div", null, "comments");
    for (const comment of detail.comments ?? []) thread.append(commentView(comment, detail.id));
    if (!detail.comments?.length) thread.append(node("p", detail.offline ? "Comments need a connection." : "No comments yet.", "muted"));
    body.append(thread);
    if (!taskLocked(detail)) {
      const form = node("form", null, "composer");
      const input = node("textarea");
      input.rows = 1;
      input.placeholder = "Comment";
      input.setAttribute("aria-label", "Comment");
      input.maxLength = 15000;
      const send = node("button", null, "send");
      send.type = "submit";
      send.setAttribute("aria-label", "Add comment");
      send.append(icon("send"));
      form.append(input, send);
      form.onsubmit = event => {
        event.preventDefault();
        const content = input.value.trim();
        if (!content) return;
        void run(async () => {
          const saved = await json(`/tasks/${encodeURIComponent(detail.id)}/comments`, {method: "POST", body: {content}});
          detail.comments = [...(detail.comments ?? []), saved];
          input.value = "";
          thread.querySelector(".muted")?.remove();
          const view = commentView(saved, detail.id);
          view.classList.add("new");
          thread.append(view);
          view.scrollIntoView({block: "nearest", behavior: reducedMotion.matches ? "auto" : "smooth"});
        }, send);
      };
      body.append(form);
    } else {
      body.append(node("p", detail.offline ? "You're offline: showing the saved copy. Connect to edit or comment." : readOnlyText("tasks"), "muted small"));
    }

    const actions = node("div", null, "sheet-actions");
    if (detail.url) {
      const open = node("a", null, "button ghost");
      open.href = detail.url;
      open.target = "_blank";
      open.rel = "noopener noreferrer";
      open.append(document.createTextNode("Open in Todoist"));
      actions.append(open);
    }
    actions.append(node("span", null, "spacer"), button("Complete", () => check.click(), "button primary", "check"));
    body.append(actions);
  };
  const save = changes => run(async () => {
    detail = {...await json(`/tasks/${encodeURIComponent(detail.id)}`, {method: "PATCH", body: changes}), offline: false};
    draw();
    toast("Task saved");
  });
  draw();
}
function commentView(comment, taskId) {
  const item = node("article", null, "comment");
  item.append(commentText(comment.content));
  const file = comment.attachment;
  if (file?.image && taskId) {
    // Todoist's links need its token: alles fetches the file and shows it.
    const path = `/tasks/${encodeURIComponent(taskId)}/comments/${encodeURIComponent(comment.id)}/file`;
    const name = file.fileName ?? "Image";
    const thumb = node("button", null, "comment-image");
    thumb.type = "button";
    thumb.setAttribute("aria-label", `Open ${name}`);
    thumb.title = name;
    const image = node("img");
    image.alt = name;
    thumb.append(image);
    thumb.onclick = () => void showChatAttachment({name, type: file.fileType ?? ""},
      async signal => (await api(path, {signal})).blob());
    void api(`${path}?thumbnail=true`).then(response => response.blob()).then(blob => {
      const url = URL.createObjectURL(blob);
      image.onload = image.onerror = () => URL.revokeObjectURL(url);
      image.src = url;
      thumb.classList.add("loaded");
    }).catch(() => { if (file.fileUrl) thumb.replaceWith(commentFileLink(file)); });
    item.append(thumb);
  } else if (file?.fileUrl) {
    item.append(commentFileLink(file));
  }
  if (comment.postedAt) item.append(node("time", dateTime(comment.postedAt)));
  return item;
}

// Todoist comments are Markdown, as in the Todoist apps.
const commentMarkdown = markdownit({html: false, linkify: true, breaks: true});

function commentText(content) {
  const element = node("div", null, "comment-text");
  // A bare link becomes an autolink first, so a closing * or _ right after it
  // ends the emphasis instead of becoming part of the URL.
  const text = (content ?? "").replace(/(^|[\s*_])(https?:\/\/[^\s<>()]+?)([*_.,;:!?]*)(?=\s|$)/g, "$1<$2>$3");
  element.innerHTML = commentMarkdown.render(text);
  for (const link of element.querySelectorAll("a")) {
    link.target = "_blank";
    link.rel = "noopener noreferrer";
  }
  return element;
}

function commentFileLink(file) {
  const link = node("a", null, "comment-file");
  link.href = file.fileUrl;
  link.target = "_blank";
  link.rel = "noopener noreferrer";
  link.append(icon("clip"), document.createTextNode(file.fileName ?? "Attachment"));
  return link;
}

/* ---------- Chat ---------- */
// As in chat apps, a single line break in a reply stays a line break.
const chatMarkdown = markdownit({html: false, linkify: true, breaks: true});
chatMarkdown.renderer.rules.image = (tokens, index) => chatMarkdown.utils.escapeHtml(tokens[index].content);
const chatThumbnailLoads = new WeakMap();
let chatThumbnailObserver;

function observeChatThumbnail(element, load) {
  chatThumbnailLoads.set(element, load);
  chatThumbnailObserver?.observe(element);
}

function loadChatThumbnail(element) {
  const load = chatThumbnailLoads.get(element);
  chatThumbnailLoads.delete(element);
  if (load) void load().catch(() => {});
}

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
/** One row of the chat list: the title over up to two lines, its date below. */
function conversationEntry(item, active) {
  const entry = node("li");
  const link = node("a");
  link.href = `/chat/${item.id}`;
  link.dataset.route = "";
  if (item.id === active) link.setAttribute("aria-current", "true");
  const title = item.title || "Untitled";
  const time = node("time", shortDate(item.updatedAt));
  if (item.updatedAt) time.dateTime = new Date(item.updatedAt).toISOString();
  link.title = title;
  link.append(node("span", title, "conversation-title"), time);
  attachMenu(link, () => chatMenu(item), title);
  entry.append(link);
  return entry;
}
function drawChat({active, conversations, items}) {
  chatThumbnailObserver?.disconnect();
  chatThumbnailObserver = new IntersectionObserver(entries => {
    for (const entry of entries) {
      if (!entry.isIntersecting) continue;
      chatThumbnailObserver.unobserve(entry.target);
      loadChatThumbnail(entry.target);
    }
  }, {rootMargin: "120px"});
  const content = $("#view");
  const previous = content.querySelector(".chat");
  const listScroll = previous?.querySelector(".conversations")?.scrollTop ?? 0;
  const switched = previous && previous.dataset.conversation !== (active ?? "");
  const panel = node("div", null, "chat");
  panel.dataset.conversation = active ?? "";
  renderedView = "chat";
  panel.dataset.pane = active || composingChat ? "thread" : "list";
  panel.classList.toggle("list-collapsed", chatListCollapsed());

  const sidebar = node("div", null, "chat-list");
  const listHead = node("div", null, "chat-list-head");
  const newChat = () => {
    composingChat = true;
    setRoute("/chat");
    return renderChat();
  };
  const listActions = node("div", null, "chat-list-actions");
  listActions.append(iconButton("edit", "New chat", newChat, "icon-button new-chat"),
    iconButton("collapse", "Hide chats", () => setChatList(panel, !panel.classList.contains("list-collapsed")), "icon-button chat-list-toggle"));
  listHead.append(node("h1", "Chats", "page-title"), listActions);
  sidebar.append(listHead);
  const list = node("ul", null, "conversations");
  for (const item of conversations) list.append(conversationEntry(item, active));
  if (!conversations.length) list.append(node("li", "No conversations yet.", "muted"));
  // Archived conversations, folded away below the list.
  const archived = node("details", null, "archived");
  archived.append(node("summary", "Archived"));
  archived.addEventListener("toggle", () => {
    if (!archived.open || archived.dataset.loaded) return;
    archived.dataset.loaded = "1";
    void json("/chat/conversations?archived=true").then(items => {
      const inner = node("ul", null, "conversations");
      for (const item of items) inner.append(conversationEntry(item, active));
      if (!items.length) inner.append(node("li", "Nothing archived.", "muted"));
      archived.append(inner);
    }).catch(error => archived.append(node("p", error.message, "muted")));
  });
  sidebar.append(list, archived);

  const thread = node("section", null, "thread");
  const head = node("div", null, "thread-head");
  const current = conversations.find(item => item.id === active);
  head.append(iconButton("back", "All conversations", () => {
    composingChat = false;
    setRoute("/chat");
    return renderChat();
  }, "icon-button back"));
  const heading = node("div", null, "thread-title");
  heading.append(node("h2", current?.title || (active ? "Conversation" : "New chat")), node("small", "Hermes"));
  head.append(heading);
  if (current) {
    // Archive and Delete live behind one button instead of a bare trash can.
    const more = iconButton("more", "Conversation actions", () => {
      const box = more.getBoundingClientRect();
      contextMenu(box.right, box.bottom, chatMenu(current).filter(entry => entry === "-" || entry.label !== "Open"), current.title || "Conversation");
    }, "icon-button");
    more.setAttribute("aria-haspopup", "menu");
    head.append(more);
  }
  const messages = node("div", null, "messages");
  messages.setAttribute("aria-live", "polite");
  for (const item of items) messages.append(chatMessage(item.content, item.role, false, item));
  if (!items.length) {
    const hello = node("div", null, "thread-empty");
    const logo = node("img", null, "hermes-logo");
    logo.src = "/hermes.png";
    logo.alt = "";
    logo.width = logo.height = 96;
    hello.append(logo, node("strong", "Ask Hermes."), node("span", "Plans, questions, the house: start with anything."));
    messages.append(hello);
  }
  thread.append(head, messages, canWrite("chat") ? chatComposer(messages, active) : node("p", readOnlyText("chat"), "muted chat-readonly"));
  panel.append(sidebar, thread);
  labelChatListToggle(panel);

  if (switched && !reducedMotion.matches) messages.classList.add("swap");
  disposeLocationMaps(content);
  content.classList.remove("first-load");
  content.replaceChildren(panel);
  list.scrollTop = listScroll;
  messages.scrollTop = messages.scrollHeight;
  if (panel.dataset.pane === "thread" && matchMedia("(min-width: 861px)").matches) thread.querySelector("textarea")?.focus({preventScroll: true});
}

// Fetch exposes streamed replies but no upload progress. Bridge the multipart
// request to the same SSE reader, resolving as soon as response headers arrive.
function uploadResponse(url, {method, headers, body, onUpload}) {
  return new Promise((resolve, reject) => {
    const request = new XMLHttpRequest();
    const encoder = new TextEncoder();
    let controller;
    let offset = 0;
    let canceled = false;
    const fail = () => {
      const error = new TypeError("The upload connection was interrupted.");
      if (controller) {
        if (!canceled) controller.error(error);
      } else reject(error);
    };
    const push = () => {
      if (!controller || canceled) return;
      const text = request.responseText.slice(offset);
      offset = request.responseText.length;
      if (text) controller.enqueue(encoder.encode(text));
    };
    request.upload.onprogress = event => onUpload(event.lengthComputable && event.total > 0 ? event.loaded / event.total : null);
    request.upload.onload = () => onUpload(1);
    request.onreadystatechange = () => {
      if (request.readyState !== XMLHttpRequest.HEADERS_RECEIVED || request.status < 200 || request.status >= 300) return;
      const stream = new ReadableStream({
        start(value) { controller = value; },
        cancel() { canceled = true; request.abort(); },
      });
      resolve(new Response(stream, {status: request.status}));
    };
    request.onprogress = push;
    request.onload = () => {
      if (!controller) {
        if (!request.status) { fail(); return; }
        resolve(new Response(request.responseText, {status: request.status}));
        return;
      }
      push();
      if (!canceled) controller.close();
    };
    request.onerror = request.ontimeout = request.onabort = fail;
    request.open(method, url);
    for (const [name, value] of Object.entries(headers)) request.setRequestHeader(name, value);
    request.send(body);
  });
}

function chatAttachmentPath(message, index) {
  return `/chat/conversations/${encodeURIComponent(message.conversationId)}/messages/${encodeURIComponent(message.id)}/attachments/${index}`;
}

function attachmentCaption(content, files) {
  const label = `Attachments: ${files.map(file => file.name).join(", ")}`;
  if (content === label) return "";
  return content.endsWith(`\n\n${label}`) ? content.slice(0, -label.length - 2) : content;
}

function inlineChatAttachment(type) {
  return /^image\/(png|jpeg|gif|webp|avif|bmp)$/.test(type) || type === "application/pdf";
}

async function showChatAttachment(file, load = async () => file) {
  const dialog = node("dialog", null, "attachment-dialog");
  dialog.setAttribute("aria-label", file.name);
  const header = node("header");
  const close = closeButton(() => dialog.close(), "Close preview");
  const download = node("a", "Download", "button");
  download.download = file.name;
  download.hidden = true;
  header.append(node("h2", file.name), close);
  const preview = node("div", "Opening attachment…", "attachment-dialog-body");
  preview.setAttribute("aria-live", "polite");
  const footer = node("footer");
  footer.append(download);
  dialog.append(header, preview, footer);
  document.body.append(dialog);
  const request = new AbortController();
  let url;
  dialog.addEventListener("close", () => {
    request.abort();
    if (url) URL.revokeObjectURL(url);
    dialog.remove();
  }, {once: true});
  dialog.showModal();

  try {
    const original = await load(request.signal);
    if (request.signal.aborted) return;
    const isText = /\.(txt|md|csv|tsv|log|json)$/i.test(file.name);
    const blob = isText && original.type === "application/octet-stream"
      ? original.slice(0, original.size, "text/plain") : original;
    url = URL.createObjectURL(blob);
    download.href = url;
    download.hidden = false;
    preview.replaceChildren();
    let view;
    if (inlineChatAttachment(blob.type) && blob.type !== "application/pdf") {
      view = node("img");
      view.alt = file.name;
      view.onerror = () => {
        preview.replaceChildren(chatAttachmentPreview(file, true), node("p", "Preview unavailable."));
      };
    } else if (blob.type === "application/pdf" && await blob.slice(0, 5).text() === "%PDF-") {
      view = node("iframe");
      view.title = file.name;
    } else if (/^(audio|video)\/(mpeg|mp4|ogg|wav|webm|x-wav)$/.test(blob.type)) {
      view = node(blob.type.startsWith("audio/") ? "audio" : "video");
      view.controls = true;
    } else if (blob.type.startsWith("text/plain")) {
      const excerpt = await blob.slice(0, 64 * 1024).text();
      view = node("pre", blob.size > 64 * 1024 ? `${excerpt}\n…` : excerpt);
    }
    if (request.signal.aborted) return;
    if (view) {
      if (view.tagName !== "PRE") view.src = url;
      preview.append(view);
    } else {
      preview.append(chatAttachmentPreview(file, true), node("p", "Preview unavailable."));
    }
  } catch (error) {
    if (!request.signal.aborted) preview.textContent = error.status === 404
      ? "This attachment is no longer available." : "Could not open the attachment.";
  }
}

function sentChatAttachments(message, pendingFiles) {
  const chips = node("div", null, "sent-chat-attachments");
  message.attachments.forEach((file, index) => {
    const path = chatAttachmentPath(message, index);
    const chip = node("button", null, "chat-attachment sent-chat-attachment");
    chip.type = "button";
    chip.setAttribute("aria-label", `Open ${file.name}`);
    chip.onclick = () => {
      const local = pendingFiles?.[index];
      if (local) void showChatAttachment(local);
      else void showChatAttachment({...file, type: ""}, async signal => (await api(path, {signal})).blob());
    };
    const preview = chatAttachmentPreview(pendingFiles?.[index] ?? {name: file.name, type: ""}, !pendingFiles);
    if (!pendingFiles && file.preview) {
      observeChatThumbnail(preview, async () => {
        const response = await api(`${path}?thumbnail=true`);
        const blob = await response.blob();
        const reader = new FileReader();
        reader.onload = () => {
          if (!preview.isConnected) return;
          const image = node("img");
          image.alt = "";
          image.src = reader.result;
          preview.replaceChildren(image);
        };
        reader.readAsDataURL(blob);
      });
    }
    const name = node("span", file.name, "chat-attachment-name");
    name.title = file.name;
    chip.append(preview, name);
    chips.append(chip);
  });
  return chips;
}

const chatThumbnails = new WeakMap();
let thumbnailQueue = Promise.resolve();

async function chatThumbnail(file) {
  const bitmap = await createImageBitmap(file);
  try {
    const size = 96;
    const canvas = document.createElement("canvas");
    canvas.width = canvas.height = size;
    const side = Math.min(bitmap.width, bitmap.height);
    canvas.getContext("2d").drawImage(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side, 0, 0, size, size);
    return canvas.toDataURL("image/png");
  } finally { bitmap.close(); }
}

function chatAttachmentPreview(file, skipDecode = false) {
  const preview = node("span", null, "chat-attachment-preview");
  preview.setAttribute("aria-hidden", "true");
  const ext = file.name.split(".").at(-1).toLowerCase();
  if (file.type === "application/pdf" || ext === "pdf") {
    preview.dataset.type = "pdf";
    preview.append(icon("file"), node("span", "PDF", "chat-attachment-badge"));
  } else {
    preview.append(icon(["csv", "tsv", "xls", "xlsx", "ods"].includes(ext) ? "table"
      : ["zip", "rar", "7z", "tar", "gz"].includes(ext) ? "archive" : "file"));
  }
  if (!skipDecode && (file.type.startsWith("image/") || /^(avif|bmp|gif|heic|heif|jpe?g|png|webp)$/.test(ext))) {
    if (!chatThumbnails.has(file)) {
      // Decode one full source image at a time and retain only the small preview.
      thumbnailQueue = thumbnailQueue.then(() => chatThumbnail(file)).catch(() => null);
      chatThumbnails.set(file, thumbnailQueue);
    }
    void chatThumbnails.get(file).then(src => {
      if (!src || !preview.isConnected) return;
      const thumbnail = node("img");
      thumbnail.alt = "";
      thumbnail.src = src;
      preview.replaceChildren(thumbnail);
    });
  }
  return preview;
}

const chatUploadLimit = 100 * 1024 * 1024;
let chatUploadDraft;

function chatComposer(messages, active) {
  if (!chatUploadDraft || chatUploadDraft.owner !== username || chatUploadDraft.active !== active) {
    chatUploadDraft = {owner: username, active, files: [], text: ""};
  }
  const draft = chatUploadDraft;
  const form = node("form", null, "chat-composer");
  const controls = node("div", null, "composer");
  const selected = node("div", null, "chat-attachments");
  draft.outgoing ??= new Map();
  for (const pending of draft.outgoing.values()) {
    if (messages.querySelector(`[data-message-id="${CSS.escape(pending.message.id)}"]`)) continue;
    messages.querySelector(".thread-empty")?.remove();
    messages.append(pending.bubble);
  }
  const picker = node("input");
  picker.type = "file";
  picker.multiple = true;
  picker.hidden = true;
  // + inside the field: Photo, Camera or File through one hidden picker.
  const pick = (accept, capture) => {
    picker.accept = accept;
    if (capture) picker.setAttribute("capture", capture);
    else picker.removeAttribute("capture");
    picker.click();
  };
  // As in Signal: camera inside the field and a round + beside it while the
  // field is empty; once there is something to send, + moves inside and Send
  // takes the round button's place.
  const touch = matchMedia("(pointer: coarse)").matches;
  const attachMenu = anchor => {
    const box = anchor.getBoundingClientRect();
    contextMenu(box.right, box.top, [
      {label: "Photo", icon: "camera", run: () => pick("image/*")},
      ...(touch ? [{label: "Camera", icon: "camera", run: () => pick("image/*", "environment")}] : []),
      {label: "File", icon: "file", run: () => pick("")},
    ], "Attach", {above: true});
  };
  const camera = iconButton("camera", touch ? "Take a photo" : "Add a photo",
    () => pick("image/*", touch ? "environment" : undefined), "icon-button camera");
  const attach = iconButton("plus", "Attach", () => attachMenu(attach), "icon-button attach");
  attach.setAttribute("aria-haspopup", "menu");
  const attachRound = iconButton("plus", "Attach", () => attachMenu(attachRound), "attach-round");
  attachRound.setAttribute("aria-haspopup", "menu");
  picker.onchange = () => {
    const files = [...draft.files, ...picker.files];
    picker.value = "";
    if (files.length > 4 || files.reduce((size, file) => size + file.size, 0) > chatUploadLimit) {
      void run(() => { throw new Error("Attach up to 4 files totaling 100 MiB or less."); });
      return;
    }
    draft.files = files;
    showFiles();
    resize();
  };
  const showFiles = () => {
    selected.hidden = draft.files.length === 0;
    selected.replaceChildren(...draft.files.map((file, index) => {
      const remove = iconButton("close", `Remove ${file.name}`, () => {
        draft.files.splice(index, 1);
            showFiles();
        resize();
      });
      remove.disabled = chatActive;
      const chip = node("span", null, "chat-attachment");
      const name = node("span", file.name, "chat-attachment-name");
      name.title = file.name;
      const open = node("button", null, "draft-attachment-open");
      open.type = "button";
      open.setAttribute("aria-label", `Open ${file.name}`);
      open.onclick = () => void showChatAttachment(file);
      open.append(chatAttachmentPreview(file), name);
      chip.append(open, remove);
      return chip;
    }));
  };
  const input = node("textarea");
  input.rows = 1;
  input.placeholder = "Message Hermes";
  input.setAttribute("aria-label", "Message Hermes");
  input.maxLength = 2000;
  // A phone's Enter makes a line break: the Send button sends.
  input.enterKeyHint = matchMedia("(pointer: fine)").matches ? "send" : "enter";
  const send = node("button", null, "send");
  send.type = "submit";
  send.setAttribute("aria-label", "Send");
  send.append(icon("send"));
  send.disabled = true;
  const bar = node("div", null, "send-bar");
  const resize = () => {
    const ready = !!input.value.trim() || draft.files.length > 0;
    bar.classList.toggle("ready", ready);
    send.disabled = !ready || chatActive;
    attach.disabled = attachRound.disabled = camera.disabled = chatActive;
    if (CSS.supports("field-sizing", "content")) return;
    input.style.height = "auto";
    input.style.height = `${Math.min(input.scrollHeight, 192)}px`;
  };
  input.value = draft.text;
  input.addEventListener("input", () => { draft.text = input.value; resize(); });
  input.addEventListener("keydown", event => {
    if (event.key === "Enter" && !event.shiftKey && !event.isComposing && matchMedia("(pointer: fine)").matches) {
      event.preventDefault();
      if (!send.disabled) form.requestSubmit();
    }
  });
  controls.append(picker, input, camera, attach);
  bar.append(controls, attachRound, send);
  form.append(selected, bar);
  showFiles();
  resize();
  if (pendingChatMessage) {
    draft.text = input.value = pendingChatMessage;
    pendingChatMessage = undefined;
    setTimeout(() => { resize(); input.focus(); input.setSelectionRange(input.value.length, input.value.length); }, 0);
  }
  const submit = async pending => {
    if (chatActive) throw new Error("Wait for the current reply.");
    chatActive = true;
    const {message, files, bubble, status} = pending;
    const current = message.conversationId;
    const progress = node("progress");
    progress.max = 1;
    progress.setAttribute("aria-label", "File upload progress");
    const sendLabel = node("span", files.length ? "Uploading files…" : "Sending…");
    status.replaceChildren(sendLabel);
    if (files.length) status.append(progress);
    const setProgress = value => {
      if (value === 1) {
        sendLabel.textContent = "Waiting for Hermes…";
        progress.remove();
      } else if (value !== null) progress.value = value;
    };
    let reply;
    let replyFrame;
    let replyText = "";
    let accepted = false;
    setProgress(null);
    showFiles();
    resize();
    try {
      let body = message;
      if (files.length) {
        body = new FormData();
        body.append("message", JSON.stringify(message));
        for (const file of files) body.append("attachments", file);
      }
      const response = await api("/chat/messages", {method: "POST", body, onUpload: files.length ? setProgress : undefined});
      accepted = true;
      status.remove();
      draft.outgoing.delete(message.id);
      if (view === "chat" && conversation === active && bubble.isConnected) {
        setRoute(`/chat/${current}`);
        draft.active = current;
      }
      const thread = bubble.parentElement ?? messages;
      reply = chatMessage("", "assistant", true);
      reply.classList.add("streaming");
      thread.append(reply);
      thread.scrollTop = thread.scrollHeight;
      let completed = false;
      await readSse(response, null, event => {
        const nearBottom = thread.scrollHeight - thread.scrollTop - thread.clientHeight < 120;
        if (event.type === "delta") {
          replyText += event.text;
          replyFrame ??= requestAnimationFrame(() => {
            replyFrame = undefined;
            renderChatReply(reply, replyText);
            if (nearBottom) thread.scrollTop = thread.scrollHeight;
          });
        }
        if (event.type === "done") {
          if (replyFrame !== undefined) cancelAnimationFrame(replyFrame);
          replyFrame = undefined;
          replyText = event.message.content;
          renderChatReply(reply, replyText);
          completed = true;
        }
        if (event.type === "error") throw new Error(event.error);
        if (event.type === "done" && nearBottom) thread.scrollTop = thread.scrollHeight;
      });
      if (!completed) throw new Error("The reply ended early. Reopen this conversation to reload it.");
      reply.classList.remove("streaming");
    } catch (error) {
      if (replyFrame !== undefined) cancelAnimationFrame(replyFrame);
      reply?.classList.remove("streaming");
      if (reply && replyText) renderChatReply(reply, replyText);
      else reply?.remove();
      if (!accepted) {
        const retry = button("Retry", () => submit(pending), "button ghost");
        const discard = button("Discard", () => {
          draft.outgoing.delete(message.id);
          bubble.remove();
        }, "button ghost");
        status.replaceChildren(node("span", "Not sent"), retry, discard);
      }
      throw error;
    } finally {
      chatActive = false;
      showFiles();
      resize();
      if (view === "chat" && (!form.isConnected || reply && conversation === current)) {
        await renderChat();
      }
    }
  };
  form.onsubmit = event => {
    event.preventDefault();
    const content = input.value.trim();
    if (chatActive || (!content && !draft.files.length)) return;
    const id = crypto.randomUUID();
    const conversationId = draft.active ?? (draft.conversationId ??= crypto.randomUUID());
    const message = {id, conversationId, content};
    const files = draft.files;
    const item = {...message, attachments: files.map(file => ({
      name: file.name.trim(),
      preview: file.type.startsWith("image/"),
    }))};
    const bubble = chatMessage(content, "user", true, item, files);
    const status = node("div", null, "chat-send-status");
    status.setAttribute("role", "status");
    bubble.append(status);
    draft.outgoing.set(id, {message, files, bubble, status});
    draft.files = [];
    draft.text = input.value = "";
    messages.querySelector(".thread-empty")?.remove();
    messages.append(bubble);
    messages.scrollTop = messages.scrollHeight;
    void run(() => submit(draft.outgoing.get(id)));
  };
  return form;
}
function renderChatReply(message, content) {
  message.innerHTML = chatMarkdown.render(content);
  // A paragraph of nothing but inline code (one span per line, as Hermes
  // sometimes writes terminal output) reads as one code block.
  for (const paragraph of message.querySelectorAll("p")) {
    const parts = [...paragraph.childNodes].filter(part => !(part.nodeType === Node.TEXT_NODE && !part.textContent.trim()));
    if (!parts.length || !parts.every(part => part.nodeName === "CODE" || part.nodeName === "BR")) continue;
    const lines = parts.filter(part => part.nodeName === "CODE").map(part => part.textContent);
    const pre = node("pre");
    pre.append(node("code", lines.join("\n")));
    paragraph.replaceWith(pre);
  }
  // Code blocks get a small header: their language and a Copy button.
  for (const pre of message.querySelectorAll("pre")) {
    const block = node("div", null, "code-block");
    const head = node("div", null, "code-head");
    const language = [...(pre.querySelector("code")?.classList ?? [])].find(name => name.startsWith("language-"));
    // Without a language there is nothing to label: Copy floats in the corner instead.
    if (language) head.append(node("span", language.slice(9)));
    else block.classList.add("bare");
    const copy = node("button", null, "code-copy");
    copy.type = "button";
    const label = node("span", "Copy");
    copy.append(icon("copy"), label);
    copy.onclick = async () => {
      if (await copyText(pre.textContent.replace(/\n$/, ""))) {
        label.textContent = "Copied";
        setTimeout(() => { label.textContent = "Copy"; }, 1500);
      } else toast("Couldn't copy. Select the text instead.", "error");
    };
    head.append(copy);
    pre.replaceWith(block);
    block.append(head, pre);
  }
}

async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text);
    return true;
  } catch {
    // Older browsers and plain-HTTP pages: copy through a hidden field.
    const field = node("textarea");
    field.value = text;
    field.setAttribute("readonly", "");
    field.style.cssText = "position:fixed;opacity:0;pointer-events:none";
    document.body.append(field);
    field.select();
    const done = document.execCommand?.("copy") ?? false;
    field.remove();
    return done;
  }
}

function chatMessage(content, role, fresh = false, item, pendingFiles) {
  const message = node("div", null, `message${fresh ? " new" : ""}`);
  message.dataset.role = role;
  if (item?.id) message.dataset.messageId = item.id;
  if (role === "assistant") {
    renderChatReply(message, content);
  } else if (item?.attachments?.length) {
    const caption = attachmentCaption(content, item.attachments);
    if (caption) message.append(node("div", caption));
    message.append(sentChatAttachments(item, pendingFiles));
  } else {
    message.textContent = content;
  }
  return message;
}

/* ---------- TV: Jellyfin, Seerr requests, Transmission, Sonarr/Radarr ---------- */
let tvTimer;
let tvDetailsDialog;
let tvSearch = {query: "", results: null};
const tvServices = {jellyfin: "Jellyfin", seerr: "Seerr", transmission: "Transmission", upcoming: "Sonarr/Radarr"};
const availabilityLabels = {available: "Available", partial: "Partly available", processing: "Requested", pending: "Requested", unknown: "Requested"};
const requestLabels = {pending: "Waiting for approval", approved: "Approved", declined: "Declined", failed: "Failed", completed: "Done"};
const downloadLabels = {stopped: "Paused", queued: "Queued", checking: "Checking", downloading: "Downloading", seeding: "Seeding"};

function bytes(value) {
  const units = ["B", "KB", "MB", "GB", "TB"];
  let size = value;
  let unit = 0;
  while (size >= 1000 && unit < units.length - 1) { size /= 1000; unit += 1; }
  return `${size >= 100 || unit === 0 ? Math.round(size) : size.toFixed(1)} ${units[unit]}`;
}
function duration(seconds) {
  if (seconds < 60) return "under a minute";
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} h ${minutes % 60} min`;
  return `${Math.round(hours / 24)} d`;
}
function dayLabel(at) {
  const date = new Date(at);
  const today = new Date();
  const tomorrow = new Date(today.getFullYear(), today.getMonth(), today.getDate() + 1);
  if (date.toDateString() === today.toDateString()) return "Today";
  if (date.toDateString() === tomorrow.toDateString()) return "Tomorrow";
  const yesterday = new Date(today.getFullYear(), today.getMonth(), today.getDate() - 1);
  if (date.toDateString() === yesterday.toDateString()) return "Yesterday";
  return date.toLocaleDateString([], {weekday: "long", day: "numeric", month: "short"});
}
function artwork(url, className, alt = "") {
  const frame = node("span", null, className);
  if (url) {
    const image = node("img");
    image.loading = "lazy";
    image.decoding = "async";
    image.alt = alt;
    image.referrerPolicy = "no-referrer";
    image.src = url;
    image.onerror = () => image.remove();
    frame.append(image);
  }
  frame.append(icon("film"));
  return frame;
}
const openExternal = url => window.open(url, "_blank", "noopener,noreferrer");

let stashDialog;
let stashPlayer;
let stopStashPreview;

/* ---------- Files (the user's own Nextcloud) ---------- */
/** The folder the address shows: `/files/Photos/2026` is `/Photos/2026`. */
function filesPath() {
  const parts = location.pathname.replace(/^\/files\/?/, "").split("/").filter(Boolean);
  try { return `/${parts.map(decodeURIComponent).join("/")}`; } catch { return "/"; }
}
const filesRoute = path => `/files${path.split("/").filter(Boolean).map(part => `/${encodeURIComponent(part)}`).join("")}`;
const filesJoin = (folder, name) => `${folder.replace(/\/$/, "")}/${name}`;
const filesParent = path => path.split("/").slice(0, -1).join("/") || "/";
const fileQuery = path => `path=${encodeURIComponent(path)}`;
// Listings by folder, so going back shows the folder at once while it refreshes.
const filesCache = new Map();
// Thumbnails by file id and size, as object URLs.
const filePreviews = new Map();
let filesPreviewObserver;

function fileIcon(entry) {
  if (entry.dir) return "folder";
  if (entry.mime?.startsWith("image/")) return "mdi:file-image-outline";
  if (entry.mime?.startsWith("video/")) return "mdi:file-video-outline";
  if (entry.mime?.startsWith("audio/")) return "mdi:file-music-outline";
  if (entry.mime === "application/pdf") return "mdi:file-pdf-box";
  if (/zip|tar|compressed|rar|7z/.test(entry.mime ?? "")) return "mdi:folder-zip-outline";
  return "file";
}

async function fileBlob(path, signal) {
  return (await api(`/files/content?${fileQuery(path)}`, {signal})).blob();
}

async function saveFile(entry) {
  toast(`Downloading ${entry.name}…`, "info", [], {key: "files"});
  const url = URL.createObjectURL(await fileBlob(entry.path));
  const link = node("a");
  link.href = url;
  link.download = entry.name;
  document.body.append(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
  toast(`Downloaded ${entry.name}`, "success", [], {key: "files"});
}

function openFile(entry) {
  return showChatAttachment({name: entry.name, type: entry.mime ?? "application/octet-stream"},
    signal => fileBlob(entry.path, signal));
}

/** Loads a file's thumbnail once it scrolls into view. */
function watchPreview(holder, entry) {
  const key = `${entry.fileId}:96`;
  const show = url => {
    const image = node("img");
    image.alt = "";
    image.src = url;
    holder.replaceChildren(image);
    holder.classList.add("has-preview");
  };
  if (filePreviews.has(key)) { show(filePreviews.get(key)); return; }
  filesPreviewObserver ??= new IntersectionObserver(entries => {
    for (const seen of entries) {
      if (!seen.isIntersecting) continue;
      filesPreviewObserver.unobserve(seen.target);
      seen.target.loadPreview?.();
    }
  }, {rootMargin: "200px"});
  holder.loadPreview = async () => {
    try {
      const blob = await (await api(`/files/preview?id=${entry.fileId}&size=96`)).blob();
      const url = URL.createObjectURL(blob);
      filePreviews.set(key, url);
      if (filePreviews.size > 400) {
        const [oldest, old] = filePreviews.entries().next().value;
        filePreviews.delete(oldest);
        URL.revokeObjectURL(old);
      }
      if (holder.isConnected) show(url);
    } catch {}
  };
  filesPreviewObserver.observe(holder);
}

/** Uploads into `folder`; asks before replacing a file of the same name. */
async function uploadFiles(folder, files) {
  const list = [...files];
  if (!list.length) return;
  let done = 0;
  for (const file of list) {
    toast(list.length > 1 ? `Uploading ${done + 1} of ${list.length}…` : `Uploading ${file.name}…`, "info", [], {key: "files", sticky: true});
    const put = overwrite => fetch(`/api/v1/files/content?${fileQuery(filesJoin(folder, file.name))}${overwrite ? "&overwrite=true" : ""}`, {
      method: "PUT",
      headers: {Authorization: `Bearer ${token}`, "Content-Type": file.type || "application/octet-stream"},
      body: file,
    });
    let response = await put(false);
    if (response.status === 409) {
      if (!await confirmDialog(`Replace ${file.name}?`, "A file with this name is already in this folder.", "Replace")) continue;
      response = await put(true);
    }
    if (!response.ok) {
      const detail = await response.json().catch(() => ({}));
      toast(detail.message || `Couldn't upload ${file.name}.`, "error", [], {key: "files"});
      continue;
    }
    done += 1;
  }
  if (done) toast(done > 1 ? `Uploaded ${done} files` : "Uploaded", "success", [], {key: "files"});
  else $("#toasts .toast[data-key=files]")?.remove();
  await loadFiles(folder);
}

/** Asks for a name: a new folder's, or a new one for `entry`. */
function fileNameDialog(title, value, action) {
  return new Promise(resolve => {
    const dialog = node("dialog", null, "sheet files-name");
    dialog.setAttribute("aria-label", title);
    const body = node("form", null, "sheet-body");
    body.method = "dialog";
    const head = node("div", null, "sheet-head");
    head.append(node("h2", title), closeButton(() => dialog.close()));
    const field = node("input");
    field.value = value;
    field.maxLength = 250;
    field.required = true;
    field.setAttribute("aria-label", "Name");
    const actions = node("div", null, "sheet-actions");
    const ok = node("button", action, "button primary");
    ok.type = "submit";
    actions.append(node("span", null, "spacer"), ok);
    let result = null;
    body.onsubmit = event => {
      event.preventDefault();
      const name = field.value.trim();
      if (!name || name === "." || name === ".." || name.includes("/")) {
        field.setCustomValidity("Use a name without /.");
        field.reportValidity();
        return;
      }
      result = name;
      dialog.close();
    };
    field.oninput = () => field.setCustomValidity("");
    body.append(head, field, actions);
    dialog.append(body);
    dialog.addEventListener("close", () => { dialog.remove(); resolve(result); }, {once: true});
    document.body.append(dialog);
    dialog.showModal();
    const dot = value.lastIndexOf(".");
    field.focus();
    field.setSelectionRange(0, dot > 0 ? dot : value.length);
  });
}

function fileMenu(entry, folder) {
  const writable = canWrite("files") && entry.writable && online();
  return [
    {label: "Open", icon: entry.dir ? "folder" : "file", run: () => entry.dir ? goFiles(entry.path) : openFile(entry)},
    ...(entry.dir ? [] : [{label: "Download", icon: "download", run: () => saveFile(entry)}]),
    "-",
    {label: "Rename", icon: "edit", disabled: !writable, run: async () => {
      const name = await fileNameDialog(`Rename ${entry.dir ? "folder" : "file"}`, entry.name, "Rename");
      if (!name || name === entry.name) return;
      await api("/files/move", {method: "POST", body: {from: entry.path, to: filesJoin(filesParent(entry.path), name)}});
      toast("Renamed");
      await refreshFiles(folder);
    }},
    {label: "Delete", icon: "trash", disabled: !writable, run: async () => {
      if (!await confirmDialog(`Delete ${entry.name}?`, "It goes to your Nextcloud trash bin, where you can restore it.", "Delete")) return;
      await api(`/files?${fileQuery(entry.path)}`, {method: "DELETE"});
      toast("Moved to the trash bin");
      await refreshFiles(folder);
    }},
  ];
}

/** Reloads the folder, and the search results when a search is showing. */
async function refreshFiles(folder) {
  await loadFiles(folder);
  await $("#view .files-view")?.search?.();
}

function goFiles(path) {
  setRoute(filesRoute(path));
  return renderRoute();
}

async function loadFiles(path) {
  const listing = await json(`/files?${fileQuery(path)}`);
  filesCache.set(path, listing);
  const view = $("#view .files-view");
  if (view?.dataset.path === path) view.draw(listing);
  return listing;
}

function renderFiles(content) {
  const path = filesPath();
  const panel = node("section", null, "files-view");
  panel.dataset.path = path;
  const head = node("div", null, "page-head");
  const title = node("h1", "Files", "page-title");
  const actions = node("div", null, "files-actions");
  const picker = node("input");
  picker.type = "file";
  picker.multiple = true;
  picker.hidden = true;
  picker.onchange = () => { const files = [...picker.files]; picker.value = ""; void run(() => uploadFiles(path, files)); };
  const upload = button("Upload", () => picker.click(), "button", "upload");
  const folder = button("New folder", async () => {
    const name = await fileNameDialog("New folder", "", "Create");
    if (!name) return;
    await api("/files/folder", {method: "POST", body: {path: filesJoin(path, name)}});
    toast("Folder created");
    await loadFiles(path);
  }, "button ghost", "plus");
  actions.append(picker, folder, upload);
  head.append(title, actions);

  const crumbs = node("nav", null, "files-crumbs");
  crumbs.setAttribute("aria-label", "Folder");
  const parts = path.split("/").filter(Boolean);
  [["Files", "/"], ...parts.map((part, index) => [part, `/${parts.slice(0, index + 1).join("/")}`])].forEach(([label, target], index, all) => {
    if (index) crumbs.append(node("span", "/", "files-crumb-separator"));
    if (index === all.length - 1) {
      const current = node("span", label, "files-crumb");
      current.setAttribute("aria-current", "page");
      crumbs.append(current);
      return;
    }
    const link = node("a", label, "files-crumb");
    link.href = filesRoute(target);
    link.dataset.route = "";
    crumbs.append(link);
  });

  // Searches this folder and every folder under it: matches in this folder show at once,
  // the rest once Nextcloud answers.
  const field = node("label", null, "composer-line search-line files-search");
  const filter = node("input");
  filter.type = "search";
  filter.placeholder = `Search ${parts.length ? parts.at(-1) : "your files"}`;
  filter.setAttribute("aria-label", filter.placeholder);
  filter.autocomplete = "off";
  filter.enterKeyHint = "search";
  field.append(icon("search"), filter);
  const list = node("div", null, "files-list");
  list.setAttribute("role", "list");
  const status = node("div");
  panel.append(head, crumbs, field, status, list);
  // The search's words, and its results from all subfolders once they are in.
  let found = null;
  let searching = null;
  const words = () => filter.value.trim().toLowerCase().split(/\s+/).filter(Boolean);
  content.append(panel);

  panel.draw = listing => {
    const writable = canWrite("files") && listing.writable && online();
    upload.hidden = folder.hidden = !writable;
    title.textContent = parts.length ? parts.at(-1) : "Files";
    status.replaceChildren();
    const query = words();
    const local = listing.entries.filter(entry => query.every(word => entry.name.toLowerCase().includes(word)));
    const deep = query.length && found?.query === query.join(" ") ? found.entries : null;
    // This folder's matches first, then those further down.
    const shown = deep ? [...local, ...deep.filter(entry => filesParent(entry.path) !== path)] : local;
    if (!listing.entries.length && !query.length) status.append(empty("folder", "This folder is empty.", writable ? "Upload files or drop them here." : null));
    else if (query.length && searching) status.append(node("p", "Searching subfolders…", "muted files-searching"));
    else if (query.length && !shown.length) status.append(empty("search", "Nothing matches.", deep ? "Not in this folder or any folder under it." : "Try other words."));
    else if (deep && found.truncated) status.append(node("p", `Showing the ${deep.length} most recently changed matches. Add words to narrow it down.`, "muted files-searching"));
    list.replaceChildren(...shown.map(entry => {
      const row = node(entry.dir ? "a" : "button", null, "files-row");
      row.setAttribute("role", "listitem");
      if (entry.dir) {
        row.href = filesRoute(entry.path);
        row.dataset.route = "";
      } else {
        row.type = "button";
        row.onclick = () => run(() => openFile(entry));
      }
      const glyph = node("span", null, `files-glyph${entry.dir ? " is-folder" : ""}`);
      glyph.append(icon(fileIcon(entry)));
      if (entry.preview && entry.fileId) watchPreview(glyph, entry);
      const text = node("span", null, "files-text");
      // A match from a subfolder says where it is.
      const place = filesParent(entry.path) === path ? null : filesParent(entry.path).slice(path.length).replace(/^\//, "") || null;
      const meta = [place, entry.dir ? null : bytes(entry.size), entry.modified ? shortDate(entry.modified) : null].filter(Boolean).join(" · ");
      text.append(node("strong", entry.name), node("small", meta || (entry.dir ? "Folder" : "")));
      if (entry.favorite) text.querySelector("strong").append(icon("mdi:star"));
      const more = iconButton("more", `More for ${entry.name}`, event => {
        event.preventDefault();
        event.stopPropagation();
        const box = more.getBoundingClientRect();
        contextMenu(box.right, box.bottom, fileMenu(entry, path), entry.name);
      }, "icon-button small files-more");
      row.append(glyph, text, more);
      attachMenu(row, () => fileMenu(entry, path), entry.name);
      return row;
    }));
  };
  const redraw = () => { const listing = filesCache.get(path); if (listing) panel.draw(listing); };
  let timer;
  panel.search = async () => {
    const query = words();
    if (!query.length || query.some(word => word.length < 2) || !online()) {
      searching = null;
      redraw();
      return;
    }
    const key = query.join(" ");
    const request = searching = {key};
    redraw();
    try {
      const results = await json(`/files/search?${fileQuery(path)}&q=${encodeURIComponent(key)}`);
      if (searching !== request) return;
      found = {query: key, entries: results.entries, truncated: results.truncated};
    } catch (error) {
      if (searching !== request) return;
      toast(error.message || "Couldn't search your files.", "error", [], {key: "files"});
    }
    searching = null;
    if (panel.isConnected) redraw();
  };
  filter.oninput = () => {
    clearTimeout(timer);
    const query = words();
    // Shows "Searching…" rather than "Nothing matches" until the answer is in.
    searching = query.length && query.every(word => word.length >= 2) && online() ? {key: null} : null;
    redraw();
    timer = setTimeout(() => void panel.search(), 300);
  };
  filter.onkeydown = event => { if (event.key === "Escape" && filter.value) { event.stopPropagation(); filter.value = ""; filter.oninput(); } };

  // Drop files anywhere on the tab to upload them here.
  panel.addEventListener("dragover", event => {
    if (!canWrite("files") || !event.dataTransfer?.types.includes("Files")) return;
    event.preventDefault();
    panel.classList.add("is-dropping");
  });
  panel.addEventListener("dragleave", event => { if (!panel.contains(event.relatedTarget)) panel.classList.remove("is-dropping"); });
  panel.addEventListener("drop", event => {
    panel.classList.remove("is-dropping");
    if (!canWrite("files") || !event.dataTransfer?.files.length) return;
    event.preventDefault();
    void run(() => uploadFiles(path, event.dataTransfer.files));
  });

  const cached = filesCache.get(path);
  if (cached) panel.draw(cached);
  else { upload.hidden = folder.hidden = true; status.append(loading()); }
  if (!online()) {
    if (!cached) status.replaceChildren(offlineNotice());
    return;
  }
  void loadFiles(path).catch(error => {
    if (panel.dataset.path !== filesPath() || !panel.isConnected) return;
    if (error.status === 404 && path !== "/") {
      toast("That folder no longer exists.", "error");
      void goFiles(path.split("/").slice(0, -1).join("/") || "/");
      return;
    }
    if (!cached) status.replaceChildren(empty("alert", "Couldn't load your files.", error.message));
  });
}

function renderStash(content) {
  if (pageEdit?.page === "stash") {
    pageEditView(content, stashEditOptions());
    return;
  }
  const library = node("section", null, "stash-library");
  library.dataset.layout = JSON.stringify(snapshot?.settings?.stashSections ?? null);
  const head = node("div", null, "page-head");
  head.append(node("h1", "Stash", "page-title"));
  if (online()) head.append(button("Edit", () => startPageEdit("stash"), "button ghost", "edit"));
  const form = node("form", null, "composer-line");
  const input = node("input");
  input.type = "search";
  input.maxLength = 100;
  input.placeholder = "Search Stash";
  input.enterKeyHint = "search";
  input.setAttribute("aria-label", "Search Stash");
  const submit = node("button", null, "button");
  submit.append(icon("search"), document.createTextNode("Search"));
  form.append(input, submit);
  const body = node("div", null, "tv-body stash-results");
  const order = stashSectionLayout(snapshot?.settings).filter(entry => entry.visible);
  const recent = node("div");
  const transfers = node("div");
  const results = node("div");
  recent.hidden = true;
  transfers.hidden = true;
  const sections = {recentlyAdded: recent, downloads: transfers, library: results};
  for (const entry of order) body.append(sections[entry.section]);
  if (!order.length) body.append(empty("film", "All sections are hidden.", "Choose Edit to show them again."));
  library.append(head, form, body);
  content.append(library);
  const fold = (id, element) => {
    const entry = order.find(entry => entry.section === id);
    return collapsible(element, "stash", id, sectionCollapsed("stash", entry));
  };

  let pending;
  async function load(query, page) {
    if (!recent.isConnected && !results.isConnected) return;
    stopStashPreview?.();
    pending?.abort();
    const request = new AbortController();
    pending = request;
    recent.replaceChildren();
    recent.hidden = true;
    const status = results.isConnected ? results : recent;
    status.hidden = false;
    status.setAttribute("aria-busy", "true");
    status.replaceChildren(loading());
    try {
      const data = await json(`/stash/scenes?${new URLSearchParams({q: query, page})}`, {signal: request.signal});
      if (request.signal.aborted || !library.isConnected) return;
      status.replaceChildren();
      recent.hidden = true;
      const latest = !query && page === 1 && recent.isConnected ? data.scenes.slice(0, 8) : [];
      if (latest.length) {
        const shelf = node("section", null, "tv-row");
        const strip = node("div", null, "media-strip wide");
        strip.append(...latest.map(stashCard));
        shelf.append(sectionTitle("Recently added", latest.length), strip);
        recent.hidden = false;
        recent.append(fold("recentlyAdded", shelf));
      }
      if (!results.isConnected) return;
      const remaining = data.scenes.slice(latest.length);
      const section = node("section", null, "tv-row");
      section.append(sectionTitle(query ? "Search results" : "Library", remaining.length));
      if (remaining.length) {
        const grid = node("div", null, "stash-grid");
        grid.append(...remaining.map(stashCard));
        section.append(grid);
      } else if (!data.scenes.length) section.append(empty("film", "No scenes found."));
      const pages = node("div", null, "tv-detail-actions");
      const changePage = next => {
        library.scrollIntoView({block: "start"});
        return load(query, next);
      };
      if (page > 1) pages.append(button("Previous", () => changePage(page - 1)));
      if (data.hasMore) pages.append(button("Next", () => changePage(page + 1)));
      if (pages.childElementCount) section.append(pages);
      results.append(fold("library", section));
    } catch (error) {
      if (!request.signal.aborted && library.isConnected) {
        status.replaceChildren(empty("alert", "Couldn't load Stash.", error.message), button("Retry", () => load(query, page)));
      }
    } finally {
      if (pending === request) status.removeAttribute("aria-busy");
    }
  }
  form.addEventListener("submit", event => { event.preventDefault(); void load(input.value.trim(), 1); });
  let transferTimer;
  let transferRequest;
  let lastTransfers;
  async function loadTransfers() {
    if (!transfers.isConnected) return;
    clearTimeout(transferTimer);
    transferRequest?.abort();
    const request = new AbortController();
    transferRequest = request;
    try {
      const items = await json("/stash/downloads", {signal: request.signal});
      if (request.signal.aborted || !transfers.isConnected) return;
      const revision = JSON.stringify([items, canWrite("stash")]);
      if (revision !== lastTransfers) {
        lastTransfers = revision;
        transfers.hidden = false;
        transfers.replaceChildren(fold("downloads", downloadSection(items, "stash", loadTransfers)));
      }
    } catch {
      if (request.signal.aborted || !transfers.isConnected) return;
      lastTransfers = undefined;
      transfers.hidden = false;
      transfers.replaceChildren(fold("downloads", downloadSection([], "stash", loadTransfers, "Couldn't load Transmission downloads.")));
    }
    transferTimer = setTimeout(loadTransfers, 15000);
  }
  const detail = location.pathname.match(stashDownloadPath);
  if (detail && !tvDetailsDialog?.open) {
    openTvDetails("downloads", detail[1], {page: "stash", route: location.pathname, refresh: loadTransfers});
  }
  void load("", 1);
  void loadTransfers();
}

function stashCard(scene) {
  const play = button(null, () => playStashScene(scene), "media-poster");
  play.setAttribute("aria-label", `Play ${scene.title}`);
  const details = button(null, () => openStashScene(scene), "card-text");
  const subtitle = scene.durationSeconds == null ? "" : clockTime(scene.durationSeconds);
  const card = mediaCardFrame(scene.title, subtitle, scene.thumbnail, "wide", play, details, true);
  if (scene.thumbnail) wireStashPreview(play, scene.thumbnail.replace("/thumb/", "/preview/"));
  attachMenu(card, () => [
    {label: "Play", icon: "play", run: () => run(() => playStashScene(scene))},
    {label: "Details", icon: "film", run: () => openStashScene(scene)},
    {label: "Download", icon: "download", run: () => run(() => downloadStashScene(scene))},
  ], scene.title);
  return card;
}

function wireStashPreview(poster, url) {
  let timer;
  let preview;
  const stop = () => {
    clearTimeout(timer);
    if (preview) {
      const video = preview;
      preview = undefined;
      video.pause();
      video.removeAttribute("src");
      video.load();
      video.remove();
    }
    if (stopStashPreview === stop) stopStashPreview = undefined;
  };
  poster.addEventListener("pointerenter", event => {
    if (event.pointerType !== "mouse" || reducedMotion.matches || !online() || stashPlayer || stashDialog?.open) return;
    stopStashPreview?.();
    stopStashPreview = stop;
    timer = setTimeout(() => {
      if (!poster.isConnected || document.hidden || reducedMotion.matches) { stop(); return; }
      const video = node("video", null, "stash-preview");
      preview = video;
      video.muted = true;
      video.playsInline = true;
      video.loop = true;
      video.setAttribute("aria-hidden", "true");
      video.addEventListener("playing", () => video.classList.add("playing"), {once: true});
      video.addEventListener("error", stop, {once: true});
      video.src = url;
      poster.querySelector(".art").append(video);
      video.play().catch(() => { if (preview === video) stop(); });
    }, 300);
  });
  poster.addEventListener("pointerleave", stop);
}
document.addEventListener("visibilitychange", () => { if (document.hidden) stopStashPreview?.(); });
reducedMotion.addEventListener("change", () => { if (reducedMotion.matches) stopStashPreview?.(); });

async function playStashScene(scene) {
  if (!online()) { toast("Playing needs a connection.", "info"); return; }
  if (stashPlayer) return;
  stopStashPreview?.();
  stashDialog?.close();
  const player = new Player(async ({itemId}) => {
    const {url} = await json(`/stash/scenes/${encodeURIComponent(itemId)}/play`, {method: "POST"});
    return {url, title: scene.title, backdrop: scene.thumbnail, kind: "hls", startMs: 0,
      durationMs: (scene.durationSeconds ?? 0) * 1000, subtitles: [], audio: []};
  }, () => { if (stashPlayer === player) stashPlayer = undefined; });
  stashPlayer = player;
  await player.open({itemId: scene.id});
}

async function downloadStashScene(scene) {
  const link = await json(`/stash/scenes/${encodeURIComponent(scene.id)}/download`, {method: "POST"});
  saveOriginal(link);
}

function openStashScene(scene) {
  stopStashPreview?.();
  stashDialog?.close();
  const dialog = node("dialog", null, "sheet tv-dialog");
  dialog.setAttribute("aria-label", "Stash details");
  const frame = node("div", null, "tv-dialog-frame");
  const header = node("div", null, "tv-dialog-header");
  header.append(closeButton(() => dialog.close()));
  const panel = node("section", null, "tv-details stash-details");
  const heading = node("h2", scene.title, "page-title");
  const actions = node("div", null, "tv-detail-actions");
  actions.append(tvAction("Play", "play", () => run(() => playStashScene(scene)), true),
    tvAction("Download", "download", () => run(() => downloadStashScene(scene))));
  panel.append(artwork(scene.thumbnail, "art"), heading);
  if (scene.durationSeconds != null) panel.append(node("small", clockTime(scene.durationSeconds), "muted"));
  panel.append(actions);
  frame.append(header, panel);
  dialog.append(frame);
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  dialog.addEventListener("close", () => {
    dialog.remove();
    if (stashDialog === dialog) stashDialog = undefined;
  }, {once: true});
  stashDialog = dialog;
  document.body.append(dialog);
  dialog.showModal();
}

async function loadTv() {
  const data = await json("/tv");
  write("tv", {...data, fetchedAt: Date.now()});
  return data;
}

function renderTv(content) {
  clearTimeout(tvTimer);
  const detail = location.pathname.match(tvDetailPath);
  if (pageEdit?.page === "tv" && snapshot) {
    pageEditView(content, tvEditOptions());
    return;
  }
  const cached = read(key("tv"), null);
  const head = node("div", null, "page-head");
  head.append(node("h1", "TV", "page-title"));
  if (snapshot && online()) head.append(button("Edit", () => startPageEdit("tv"), "button ghost", "edit"));
  const search = node("section", null, "tv-search");
  const body = node("div", null, "tv-body");
  content.append(head, search, body);
  const draw = data => {
    if (!body.isConnected) return;
    drawTvSearch(search, data);
    drawTv(body, data);
  };
  if (cached) draw(cached);
  else body.append(loading());
  const poll = async () => {
    if (view !== "tv" || !body.isConnected) return;
    if (online() && document.visibilityState === "visible") {
      try {
        const fresh = await loadTv();
        if (!tvDetailsDialog?.open || body.querySelector(".skeleton")) draw(fresh);
      } catch (error) {
        if (!cached && body.querySelector(".skeleton")) body.replaceChildren(online() ? empty("alert", "Couldn't load TV.", error.message) : offlineNotice());
      }
    } else if (!cached) {
      body.replaceChildren(offlineNotice());
    }
    // Downloads move; keep them fresh while the tab is open.
    tvTimer = setTimeout(poll, 15000);
  };
  if (detail && !tvDetailsDialog?.open) openTvDetails(detail[1], detail[2], {route: location.pathname});
  void poll();
}

function drawTvSearch(section, data) {
  if (!data.canRequest && !data.watching) { section.replaceChildren(); return; }
  if (section.querySelector("form")) return;
  const form = node("form", null, "composer-line");
  const input = node("input");
  input.type = "search";
  input.setAttribute("aria-label", "Find a movie or show");
  input.placeholder = "Search";
  input.maxLength = 100;
  input.enterKeyHint = "search";
  input.value = tvSearch.query;
  // Searches as you type (Enter searches at once), with the icon in the field as on Android.
  form.classList.add("search-line");
  form.append(icon("search"), input);
  const results = node("div", null, "tv-results");
  section.replaceChildren(form, results);
  let timer;
  const go = async () => {
    const query = input.value.trim();
    tvSearch.query = query;
    if (!query) { tvSearch.results = null; tvSearch.library = null; results.replaceChildren(); return; }
    if (!online()) { results.replaceChildren(node("p", "Search needs a connection.", "muted")); return; }
    const q = encodeURIComponent(query);
    const [library, found] = await Promise.all([
      data.watching ? json(`/tv/library?q=${q}`).catch(() => []) : [],
      data.canRequest ? json(`/tv/search?q=${q}`) : [],
    ]);
    if (tvSearch.query !== query) return;
    tvSearch.results = found;
    tvSearch.library = library;
    drawResults(results, found, library);
  };
  input.oninput = () => { clearTimeout(timer); timer = setTimeout(() => void run(go), 450); };
  form.onsubmit = event => { event.preventDefault(); clearTimeout(timer); void run(go); };
  if (tvSearch.results) drawResults(results, tvSearch.results, tvSearch.library ?? []);
  else if (tvSearch.query) void run(go);
}

function drawResults(container, found, library = []) {
  container.replaceChildren();
  if (!found.length && !library.length) { container.append(node("p", "Nothing found.", "muted")); return; }
  if (library.length) {
    const section = node("section", null, "tv-row");
    section.append(sectionTitle("In your library", library.length));
    const strip = node("div", null, "media-strip tall");
    for (const item of library) strip.append(mediaCard(item, "tall"));
    section.append(strip);
    container.append(section);
  }
  // What the library already showed doesn't need a second card.
  found = library.length ? found.filter(item => item.availability !== "available") : found;
  if (!found.length) return;
  if (library.length) container.append(sectionTitle(canWrite("tv") ? "Request" : "Not in your library yet"));
  const grid = node("div", null, "poster-grid");
  for (const item of found) {
    const card = node("article", null, "poster-card");
    card.append(artwork(item.poster, "poster", item.title));
    const text = node("div", null, "poster-text");
    text.append(node("strong", item.title), node("small", [item.year, item.mediaType === "tv" ? "Show" : "Movie"].filter(Boolean).join(" · ")));
    card.append(text);
    if (item.availability) {
      const badge = node("span", availabilityLabels[item.availability], "badge");
      badge.dataset.status = item.availability === "available" ? "shared" : "pending";
      card.append(badge);
    } else if (canWrite("tv")) {
      card.append(button("Request", () => run(async () => {
        await api("/tv/requests", {method: "POST", body: {mediaType: item.mediaType, tmdbId: item.tmdbId}});
        item.availability = "pending";
        toast(`Requested ${item.title}`);
        drawResults(container, found, tvSearch.library ?? []);
        void loadTv().then(fresh => { if (view === "tv") render(); }).catch(() => {});
      }), "button primary small", "plus"));
    }
    if (item.overview) card.title = item.overview;
    grid.append(card);
  }
  container.append(grid);
}

function drawTv(body, data) {
  body.replaceChildren();
  if (data.unavailable?.length) {
    body.append(node("p", `Couldn't reach ${data.unavailable.map(name => tvServices[name] ?? name).join(", ")}. Showing what the others report.`, "muted small"));
  }
  if (!canWrite("tv")) body.append(node("p", readOnlyText("tv"), "muted"));
  const watching = data.watching;
  // Each section is built, then placed in the order the user chose.
  const built = {};
  const rows = [
    ["continueWatching", watching?.resume, "wide"],
    ["nextUp", watching?.nextUp, "wide"],
    ["recentlyAdded", watching?.latest, "tall"],
  ];
  for (const [id, items, shape] of rows) {
    const title = tvSectionLabels[id];
    if (!items?.length) continue;
    const section = node("section", null, "tv-row");
    section.append(sectionTitle(title, items.length));
    const strip = node("div", null, `media-strip ${shape}`);
    for (const item of items) strip.append(mediaCard(item, shape));
    section.append(strip);
    built[id] = section;
  }

  const downloads = data.downloads?.filter(item => item.labels?.length) ?? [];
  if (data.downloads) built.downloads = downloadSection(downloads, "tv");

  if (data.requests?.length) {
    const section = node("section", null, "tv-list");
    section.append(sectionTitle("Your requests", data.requests.length));
    const list = node("ul", null, "list-rows");
    for (const item of data.requests) {
      const row = node("li", null, "media-row");
      row.append(artwork(item.poster, "poster small", item.title));
      const text = node("div", null, "row-text");
      text.append(node("strong", item.title), node("small", [item.year, item.mediaType === "tv" ? "Show" : "Movie", item.requestedAt ? `requested ${shortDate(item.requestedAt)}` : ""].filter(Boolean).join(" · ")));
      const badge = node("span", item.status === "approved" || item.status === "completed" ? availabilityLabels[item.availability] : requestLabels[item.status], "badge");
      badge.dataset.status = item.availability === "available" ? "shared" : ["declined", "failed"].includes(item.status) ? item.status : "pending";
      row.append(text, badge);
      text.replaceChild(tvDetailLink("requests", item.id, item.title), text.firstChild);
      attachMenu(row, () => [{label: "Open in Seerr", icon: "external", run: () => openExternal(item.url)}], item.title);
      list.append(row);
    }
    section.append(list);
    built.requests = section;
  }

  if (data.upcoming?.length) {
    const section = node("section", null, "tv-list");
    section.append(sectionTitle("Coming up", data.upcoming.length));
    let day;
    let list;
    for (const item of data.upcoming) {
      const label = dayLabel(item.at);
      if (label !== day) {
        day = label;
        section.append(node("h3", label, "day-label"));
        list = node("ul", null, "list-rows");
        section.append(list);
      }
      const row = node("li", null, "media-row");
      row.append(artwork(item.poster, "poster small", item.title));
      const text = node("div", null, "row-text");
      const when = item.kind === "movie"
        ? {cinema: "In cinemas", digital: "Digital release", physical: "Disc release"}[item.release] ?? "Release"
        : new Date(item.at).toLocaleTimeString([], clock);
      text.append(node("strong", item.title), node("small", [item.subtitle, when].filter(Boolean).join(" · ")));
      row.append(text);
      if (item.hasFile) {
        const badge = node("span", "Available", "badge");
        badge.dataset.status = "shared";
        row.append(badge);
      }
      list.append(row);
    }
    built.upcoming = section;
  }

  // A section with nothing in it still shows, with a word on why.
  const source = {continueWatching: data.watching?.resume, nextUp: data.watching?.nextUp, recentlyAdded: data.watching?.latest,
    downloads: data.downloads, requests: data.requests, upcoming: data.upcoming};
  const quiet = {continueWatching: "Nothing to continue.", nextUp: "No next episodes.", recentlyAdded: "Nothing new.",
    downloads: "No downloads.", requests: "No open requests.", upcoming: "Nothing is coming up."};
  const service = {continueWatching: "Jellyfin", nextUp: "Jellyfin", recentlyAdded: "Jellyfin",
    downloads: "Transmission", requests: "Seerr", upcoming: "Sonarr and Radarr"};
  const anyService = data.watching || data.requests || data.downloads || data.upcoming;
  for (const entry of tvSectionLayout(snapshot?.settings)) {
    const {section, visible} = entry;
    if (!visible) continue;
    const folded = sectionCollapsed("tv", entry);
    if (built[section]) { body.append(collapsible(built[section], "tv", section, folded)); continue; }
    if (!anyService) continue;
    const placeholder = node("section", null, "tv-list tv-empty-section");
    placeholder.append(sectionTitle(tvSectionLabels[section]),
      node("p", source[section] ? quiet[section] : `${service[section]} ${section === "upcoming" ? "aren't" : "isn't"} connected.`, "muted"));
    body.append(collapsible(placeholder, "tv", section, folded));
  }
  const nothing = !body.querySelector("section");
  if (nothing && anyService) {
    body.append(empty("tv", "All sections are hidden.", "Choose Edit to show them again."));
  } else if (nothing) {
    body.append(empty("tv", "No media services answered.", "Try again in a moment."));
  }
}

function tvDetailLink(section, id, label, className, parent, page = "tv", refresh) {
  const link = node("a", label, className);
  link.href = `/${page}/${section}/${encodeURIComponent(id)}`;
  link.onclick = event => {
    if (event.ctrlKey || event.metaKey || event.shiftKey || event.altKey || event.button) return;
    event.preventDefault();
    openTvDetails(section, id, {parent, page, refresh});
  };
  return link;
}

function mediaCardFrame(title, subtitle, image, shape, poster, details, canPlay, progress) {
  const card = node("div", null, `media-card ${shape}`);
  const art = artwork(image, "art");
  poster.append(art);
  card.append(poster);
  if (progress) {
    const bar = node("span", null, "progress");
    bar.style.setProperty("--value", String(progress));
    card.append(bar);
  }
  details.append(node("strong", title));
  if (subtitle) details.append(node("small", subtitle));
  card.append(details);
  if (canPlay) card.classList.add("playable");
  return card;
}

function mediaCard(item, shape) {
  const poster = node("a", null, "media-poster");
  poster.href = item.url;
  poster.target = "_blank";
  poster.rel = "noreferrer";
  const canPlay = playable(item);
  poster.setAttribute("aria-label", canPlay ? `Play ${item.title}` : `Open ${item.title} in Jellyfin`);
  if (canPlay) {
    poster.onclick = event => {
      if (event.ctrlKey || event.metaKey || event.shiftKey || event.altKey || event.button) return;
      event.preventDefault();
      void run(() => playItem(item));
    };
  }
  const image = shape === "wide" ? item.thumb ?? item.poster : item.poster ?? item.thumb;
  const details = tvDetailLink("items", item.seriesId ?? item.id, null, "card-text");
  const card = mediaCardFrame(item.title, item.subtitle, image, shape, poster, details, canPlay, item.progress);
  attachMenu(card, () => [
    ...(playable(item) ? [{label: item.progress ? "Resume" : "Play", icon: "play", run: () => run(() => playItem(item))}] : []),
    ...(playable(item) && item.progress ? [{label: "Play from the start", icon: "rewind", run: () => run(() => playItem(item, {fromStart: true}))}] : []),
    {label: "Details", icon: "tv", run: () => openTvDetails("items", item.seriesId ?? item.id)},
    {label: "Open in Jellyfin", icon: "external", run: () => openExternal(item.url)},
  ], item.title);
  return card;
}

function tvAction(label, image, action, primary = false) {
  const button = node("button", null, primary ? "button primary" : "button");
  button.type = "button";
  button.append(icon(image), document.createTextNode(label));
  button.onclick = action;
  return button;
}

async function removeTvRequest(item, dialog) {
  if (!await confirmDialog("Remove this request?", item.title, "Remove request")) return;
  await api(`/tv/requests/${item.id}`, {method: "DELETE"});
  if (dialog.open) {
    if (dialog.dataset.route === location.pathname) setRoute("/tv", true);
    dialog.close();
  }
  await loadTv().catch(() => {});
  render();
  toast("Request removed");
}

async function downloadOriginal(item) {
  saveOriginal(await json(`/tv/items/${item.id}/download`, {method: "POST"}));
}

function saveOriginal({url, filename}) {
  const link = node("a");
  link.href = url;
  link.download = filename;
  link.referrerPolicy = "no-referrer";
  document.body.append(link);
  link.click();
  link.remove();
}

function openTvDetails(section, id, {parent, route, page = "tv", refresh} = {}) {
  const previous = tvDetailsDialog;
  const dialog = node("dialog", null, "sheet tv-dialog");
  tvDetailsDialog = dialog;
  dialog.dataset.page = page;
  const deepLink = route ?? (previous?.dataset.route === location.pathname ? location.pathname : undefined);
  if (deepLink) dialog.dataset.route = deepLink;
  previous?.close();

  dialog.setAttribute("aria-label", section === "downloads" ? "Download details" : "TV details");
  const frame = node("div", null, "tv-dialog-frame");
  const header = node("div", null, "tv-dialog-header");
  if (parent) header.append(tvAction("Back to show", "back", () => openTvDetails("items", parent)));
  header.append(closeButton(() => dialog.close()));
  const body = node("section", null, "tv-details");
  frame.append(header, body);
  dialog.append(frame);
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  let refreshTimer;
  let lastDetails;
  let request;
  dialog.addEventListener("close", () => {
    clearTimeout(refreshTimer);
    request?.abort();
    dialog.remove();
    if (tvDetailsDialog !== dialog) return;
    tvDetailsDialog = undefined;
    if (deepLink && location.pathname === deepLink) setRoute(`/${page}`, true);
  }, {once: true});
  document.body.append(dialog);
  dialog.showModal();
  body.append(loading());
  async function load() {
    if (!dialog.open) return;
    clearTimeout(refreshTimer);
    request?.abort();
    const controller = new AbortController();
    request = controller;
    try {
      const data = await json(`/${page}/${section}/${encodeURIComponent(id)}`, {signal: controller.signal});
      if (!dialog.open || controller.signal.aborted) return;
      if (section === "downloads") {
        refreshTimer = setTimeout(load, 15000);
        const details = JSON.stringify(data);
        if (lastDetails === details) return;
        lastDetails = details;
      }
      body.replaceChildren();
      const actions = node("div", null, "tv-detail-actions");
      const facts = node("dl", null, "tv-detail-facts");
      const fact = (label, value) => {
        if (value == null || value === "") return;
        facts.append(node("dt", label), node("dd", value));
      };
      if (section === "items") {
        const {item, overview, genres, rating, runtimeMinutes, downloadName, episodes} = data;
        const head = tvDetailHeading(item.title, item.poster ?? item.thumb);
        body.append(head);
        if (playable(item)) actions.append(tvAction(item.progress ? "Resume" : "Play", "play", () => run(() => playItem(item)), true));
        if (item.progress && playable(item)) actions.append(tvAction("Play from the start", "rewind", () => run(() => playItem(item, {fromStart: true}))));
        if (downloadName) actions.append(tvAction("Download", "download", () => run(() => downloadOriginal(item))));
        actions.append(tvAction("Open in Jellyfin", "external", () => openExternal(item.url)));
        fact(item.kind === "episode" ? "Episode" : "Year", item.subtitle);
        fact("Runtime", runtimeMinutes > 0 ? `${runtimeMinutes} min` : null);
        fact("Rating", rating);
        fact("Genres", genres.join(", "));
        body.append(actions, facts);
        if (overview) body.append(node("p", overview, "tv-overview"));
        if (episodes.length) {
          body.append(sectionTitle("Episodes", episodes.length));
          const list = node("ul", null, "tv-detail-list");
          for (const episode of episodes) {
            const row = node("li");
            const details = tvDetailLink("items", episode.id, null, "tv-episode-link", item.id);
            details.append(artwork(episode.thumb ?? episode.poster, "art tv-episode-thumb"),
              node("span", episode.subtitle ?? episode.title));
            row.append(details, tvAction(episode.progress ? "Resume" : "Play", "play", () => run(() => playItem(episode))));
            list.append(row);
          }
          body.append(list);
        }
      } else if (section === "downloads") {
        const {download: item, files} = data;
        body.append(tvDetailHeading(item.name));
        for (const action of downloadControls(item, page, refresh)) actions.append(tvAction(action.label, action.icon, action.run));
        const bar = node("span", null, "progress");
        bar.style.setProperty("--value", String(item.progress));
        fact("Labels", item.labels?.join(", "));
        fact("Status", downloadLabels[item.status] ?? item.status);
        fact("Progress", `${Math.floor(item.progress * 100)}% of ${bytes(item.size)}`);
        fact("Download speed", `${bytes(item.rateDown)}/s`);
        fact("Upload speed", `${bytes(item.rateUp)}/s`);
        fact("Time left", item.eta == null ? null : duration(item.eta));
        fact("Added", item.addedAt ? shortDate(item.addedAt) : null);
        fact("Error", item.error);
        body.append(actions, bar, facts);
        if (files.length) {
          body.append(sectionTitle("Files", files.length));
          const list = node("ul", null, "tv-detail-list");
          for (const file of files) {
            const row = node("li");
            row.append(node("span", file.name), node("small", `${bytes(file.completed)} / ${bytes(file.size)}`));
            list.append(row);
          }
          body.append(list);
        }
      } else {
        const {request: item, overview, seasons} = data;
        body.append(tvDetailHeading(item.title, item.poster));
        actions.append(tvAction("Open in Seerr", "external", () => openExternal(item.url)));
        if (item.canRemove && canWrite("tv")) actions.append(tvAction("Remove request", "trash", () => run(() => removeTvRequest(item, dialog))));
        fact("Kind", item.mediaType === "tv" ? "Show" : "Movie");
        fact("Year", item.year);
        fact("Request status", requestLabels[item.status] ?? item.status);
        fact("Availability", availabilityLabels[item.availability] ?? item.availability);
        fact("Requested", item.requestedAt ? shortDate(item.requestedAt) : null);
        fact("Seasons", seasons.length ? seasons.join(", ") : null);
        body.append(actions, facts);
        if (overview) body.append(node("p", overview, "tv-overview"));
      }
    } catch (error) {
      if (controller.signal.aborted) return;
      clearTimeout(refreshTimer);
      lastDetails = undefined;
      if (dialog.open) body.replaceChildren(empty("alert", "Couldn't load details.", error.message), tvAction("Retry", "repeat", load));
    }
  }
  dialog.addEventListener("refresh", load);
  void load();
}

function tvDetailHeading(title, poster) {
  const head = node("div", null, "tv-detail-heading");
  if (poster) head.append(artwork(poster, "poster", ""));
  head.append(node("h2", title, "page-title"));
  return head;
}

function downloadSection(items, page, refresh, emptyMessage = "No downloads.") {
  const section = node("section", null, items.length ? "tv-list" : "tv-list tv-empty-section");
  const active = items.filter(item => ["downloading", "checking", "queued"].includes(item.status));
  section.append(sectionTitle("Downloads", active.length || items.length));
  if (!items.length) {
    section.append(node("p", emptyMessage, "muted"));
    return section;
  }
  const list = node("ul", null, "list-rows");
  for (const item of items.slice(0, 15)) list.append(downloadRow(item, page, refresh));
  section.append(list);
  return section;
}

function downloadRow(item, page, refresh) {
  const row = node("li", null, "download-row");
  row.dataset.status = item.status;
  const text = node("div", null, "row-text");
  text.append(tvDetailLink("downloads", item.id, item.name, undefined, undefined, page, refresh));
  if (item.labels?.length) text.append(node("small", item.labels.join(", ")));
  const facts = [];
  if (item.status === "downloading") {
    facts.push(`${bytes(item.rateDown)}/s`);
    if (item.eta != null) facts.push(`${duration(item.eta)} left`);
  } else facts.push(downloadLabels[item.status]);
  facts.push(`${Math.floor(item.progress * 100)}% of ${bytes(item.size)}`);
  text.append(node("small", item.error ? `${item.error}` : facts.join(" · ")));
  const bar = node("span", null, "progress");
  bar.style.setProperty("--value", String(item.progress));
  text.append(bar);
  row.append(text);
  if (canWrite(page)) {
    const paused = item.status === "stopped";
    row.append(iconButton(paused ? "play" : "pause", paused ? "Resume" : "Pause", () => run(() => controlDownload(item, paused ? "start" : "stop", page, refresh))));
  }
  attachMenu(row, () => downloadControls(item, page, refresh), item.name);
  return row;
}

function downloadControls(item, page, refresh) {
  if (!canWrite(page)) return [];
  const paused = item.status === "stopped";
  return [
    {label: paused ? "Resume" : "Pause", icon: paused ? "play" : "pause", run: () => run(() => controlDownload(item, paused ? "start" : "stop", page, refresh))},
    {label: "Remove", icon: "trash", run: () => run(async () => {
      if (await confirmDialog("Remove this download?", `${item.name} leaves Transmission. Downloaded files stay.`, "Remove")) await controlDownload(item, "remove", page, refresh);
    })},
    {label: "Remove and delete files", icon: "trash", danger: true, run: () => run(async () => {
      if (await confirmDialog("Delete these files?", `${item.name} and its downloaded files are deleted for good.`, "Delete")) await controlDownload(item, "delete", page, refresh);
    })},
  ];
}

async function controlDownload(item, command, page, refresh) {
  const detail = tvDetailsDialog;
  const id = encodeURIComponent(item.id);
  if (command === "remove" || command === "delete") {
    await api(`/${page}/downloads/${id}?deleteData=${command === "delete"}`, {method: "DELETE"});
  } else {
    await api(`/${page}/downloads/${id}/${command}`, {method: "POST"});
  }
  toast({start: "Resumed", stop: "Paused", remove: "Removed", delete: "Deleted"}[command]);
  await (refresh ?? loadTv)().catch(() => {});
  if (view === page) {
    if (detail?.open && tvDetailsDialog === detail) {
      if (["remove", "delete"].includes(command)) {
        if (detail.dataset.route === location.pathname) setRoute(`/${page}`, true);
        detail.close();
      } else {
        detail.dispatchEvent(new Event("refresh"));
        return;
      }
    } else if (tvDetailsDialog?.open) {
      return;
    }
    render();
  }
}

/* ---------- Player: Jellyfin through Alles, with subtitles ---------- */
// A show plays its next-up episode (or its first).
const playable = item => ["movie", "episode", "series"].includes(item.kind);
const clockTime = seconds => {
  if (!Number.isFinite(seconds) || seconds < 0) seconds = 0;
  const s = Math.floor(seconds % 60), m = Math.floor(seconds / 60) % 60, h = Math.floor(seconds / 3600);
  return h ? `${h}:${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}` : `${m}:${String(s).padStart(2, "0")}`;
};
let hlsLoader;
function loadHls() {
  if (window.Hls) return Promise.resolve(window.Hls);
  hlsLoader ??= new Promise((resolve, reject) => {
    const script = document.createElement("script");
    script.src = "/vendor/hls/hls.min.js";
    script.onload = () => resolve(window.Hls);
    script.onerror = () => { hlsLoader = null; reject(new Error("Couldn't load the video player.")); };
    document.head.append(script);
  });
  return hlsLoader;
}
const subtitlePreference = () => { try { return localStorage.getItem("alles.subtitles") || ""; } catch { return ""; } };
const rememberSubtitles = language => { try { localStorage.setItem("alles.subtitles", language ?? ""); } catch {} };

async function playItem(item, {fromStart = false} = {}) {
  if (!online()) { toast("Playing needs a connection.", "info"); return; }
  // The player takes over: the details dialog it was started from goes, as for Stash.
  tvDetailsDialog?.close();
  const player = new Player();
  await player.open({itemId: item.id, ...(fromStart ? {startMs: 0} : {})}, item);
}

class Player {
  constructor(loadPlayback = request => json("/tv/play", {method: "POST", body: request}), onClose) {
    this.loadPlayback = loadPlayback;
    this.onClose = onClose;
    this.dialog = node("dialog", null, "player");
    this.dialog.setAttribute("aria-label", "Video player");
    this.dialog.tabIndex = -1;
    this.video = node("video");
    this.video.playsInline = true;
    this.video.preload = "auto";
    this.video.crossOrigin = "anonymous";
    this.stage = node("div", null, "player-stage");
    this.spinner = node("div", null, "player-spinner");
    this.flash = node("div", null, "player-flash");
    this.stage.append(this.video, this.spinner, this.flash, this.buildTop(), this.buildBottom(), this.buildUpNext());
    this.dialog.append(this.stage);
    document.body.append(this.dialog);
    this.wire();
  }

  buildTop() {
    const top = node("div", null, "player-top");
    top.append(iconButton("back", "Close player (Esc)", () => this.close(), "icon-button player-button"));
    this.titleBox = node("div", null, "player-title");
    top.append(this.titleBox);
    this.jellyfinLink = node("a", null, "player-chip");
    this.jellyfinLink.hidden = true;
    this.jellyfinLink.target = "_blank";
    this.jellyfinLink.rel = "noreferrer";
    this.jellyfinLink.append(icon("external"), document.createTextNode("Jellyfin"));
    this.jellyfinLink.title = "Watch in Jellyfin";
    top.append(this.jellyfinLink);
    return top;
  }

  buildBottom() {
    const bottom = node("div", null, "player-bottom");
    this.scrub = node("div", null, "scrub");
    this.scrub.tabIndex = 0;
    this.scrub.setAttribute("role", "slider");
    this.scrub.setAttribute("aria-label", "Position");
    this.buffered = node("span", null, "scrub-buffered");
    this.played = node("span", null, "scrub-played");
    this.knob = node("span", null, "scrub-knob");
    this.hoverTime = node("span", null, "scrub-time");
    this.scrub.append(this.buffered, this.played, this.knob, this.hoverTime);
    const row = node("div", null, "player-row");
    this.playButton = iconButton("play", "Play (Space)", () => this.toggle(), "icon-button player-button big");
    const back = iconButton("rewind", "Back 10 seconds (←)", () => this.skip(-10), "icon-button player-button");
    const forward = iconButton("forward", "Forward 10 seconds (→)", () => this.skip(10), "icon-button player-button");
    this.muteButton = iconButton("volume", "Mute (M)", () => { this.video.muted = !this.video.muted; }, "icon-button player-button");
    this.volume = node("input", null, "player-volume");
    this.volume.type = "range";
    this.volume.min = "0"; this.volume.max = "1"; this.volume.step = "0.05";
    this.volume.setAttribute("aria-label", "Volume");
    this.volume.oninput = () => { this.video.volume = Number(this.volume.value); this.video.muted = this.video.volume === 0; };
    this.time = node("span", "0:00 / 0:00", "player-time");
    this.subtitleButton = iconButton("captions", "Subtitles (C)", event => this.menu(event, "subtitles"), "icon-button player-button");
    this.audioButton = iconButton("audio", "Audio", event => this.menu(event, "audio"), "icon-button player-button");
    this.speedButton = iconButton("speed", "Playback speed", event => this.menu(event, "speed"), "icon-button player-button");
    this.pipButton = iconButton("pip", "Picture in picture", () => this.pip(), "icon-button player-button");
    this.fullButton = iconButton("expand", "Full screen (F)", () => this.fullscreen(), "icon-button player-button");
    if (!document.pictureInPictureEnabled) this.pipButton.hidden = true;
    row.append(this.playButton, back, forward, this.muteButton, this.volume, this.time, node("span", null, "spacer"),
      this.subtitleButton, this.audioButton, this.speedButton, this.pipButton, this.fullButton);
    bottom.append(this.scrub, row);
    return bottom;
  }

  buildUpNext() {
    this.upNext = node("div", null, "up-next");
    this.upNext.hidden = true;
    return this.upNext;
  }

  wire() {
    const video = this.video;
    const sync = () => this.paint();
    for (const event of ["timeupdate", "progress", "durationchange", "volumechange", "ratechange"]) video.addEventListener(event, sync);
    video.addEventListener("play", () => { this.dialog.classList.add("playing"); this.paint(); this.idle(); });
    video.addEventListener("pause", () => { this.dialog.classList.remove("playing"); this.paint(); this.wake(); void this.report(); });
    video.addEventListener("waiting", () => this.dialog.classList.add("buffering"));
    video.textTracks.addEventListener("change", () => this.placeCues());
    video.textTracks.addEventListener("addtrack", event => event.track.addEventListener("cuechange", () => this.placeCues()));
    for (const event of ["playing", "canplay", "seeked"]) video.addEventListener(event, () => this.dialog.classList.remove("buffering"));
    video.addEventListener("ended", () => { void this.report(); this.showUpNext(true); });
    video.addEventListener("error", () => { if (!this.hls && video.error) this.fail("This video can't be played here."); });
    video.addEventListener("click", () => this.toggle());
    video.addEventListener("dblclick", () => this.fullscreen());
    this.stage.addEventListener("pointermove", () => this.wake());
    this.stage.addEventListener("pointerdown", () => this.wake());
    this.dialog.addEventListener("cancel", event => { event.preventDefault(); void this.close(); });
    this.dialog.addEventListener("keydown", event => this.key(event));
    document.addEventListener("fullscreenchange", this.onFullscreen = () => this.dialog.classList.toggle("full", !!document.fullscreenElement));
    window.addEventListener("pagehide", this.onHide = () => void this.report(true));

    const seekAt = event => {
      const box = this.scrub.getBoundingClientRect();
      return Math.min(1, Math.max(0, (event.clientX - box.left) / box.width)) * this.duration();
    };
    let dragging = false;
    this.scrub.addEventListener("pointerdown", event => { dragging = true; this.scrub.setPointerCapture(event.pointerId); this.seek(seekAt(event)); });
    this.scrub.addEventListener("pointermove", event => {
      const at = seekAt(event);
      this.hoverTime.textContent = clockTime(at);
      this.hoverTime.style.left = `${(at / (this.duration() || 1)) * 100}%`;
      if (dragging) this.seek(at);
    });
    this.scrub.addEventListener("pointerup", () => { dragging = false; });
    this.scrub.addEventListener("keydown", event => {
      if (event.key === "ArrowLeft" || event.key === "ArrowRight") { event.preventDefault(); event.stopPropagation(); this.skip(event.key === "ArrowLeft" ? -5 : 5); }
    });
  }

  duration() {
    const known = this.video.duration;
    if (Number.isFinite(known) && known > 0) return known;
    return (this.playback?.durationMs ?? 0) / 1000;
  }

  paint() {
    const video = this.video;
    const duration = this.duration();
    const now = video.currentTime;
    const share = duration ? now / duration : 0;
    this.played.style.width = `${share * 100}%`;
    this.knob.style.left = `${share * 100}%`;
    let ahead = now;
    for (let i = 0; i < video.buffered.length; i++) if (video.buffered.start(i) <= now + 1) ahead = Math.max(ahead, video.buffered.end(i));
    this.buffered.style.width = `${duration ? (ahead / duration) * 100 : 0}%`;
    this.time.textContent = `${clockTime(now)} / ${clockTime(duration)}`;
    this.scrub.setAttribute("aria-valuenow", String(Math.round(now)));
    this.scrub.setAttribute("aria-valuemax", String(Math.round(duration)));
    this.scrub.setAttribute("aria-valuetext", `${clockTime(now)} of ${clockTime(duration)}`);
    this.playButton.replaceChildren(icon(video.paused ? "play" : "pause"));
    this.playButton.setAttribute("aria-label", video.paused ? "Play (Space)" : "Pause (Space)");
    this.muteButton.replaceChildren(icon(video.muted || video.volume === 0 ? "mute" : "volume"));
    this.volume.value = String(video.muted ? 0 : video.volume);
    this.volume.style.setProperty("--value", this.volume.value);
    this.subtitleButton.classList.toggle("on", this.playback?.subtitleIndex != null);
    // Up next during the credits of a real episode, not a short clip.
    if (this.playback?.next && duration > 300 && duration - now < 30 && duration - now > 0) this.showUpNext(false);
    if (Date.now() - (this.reported ?? 0) > 15000 && !video.paused) void this.report();
  }

  async open(request, item) {
    // Not showModal(): the top layer would hide overlays that browser
    // extensions (volume scrollers and the like) add to the page.
    this.dialog.show();
    document.documentElement.classList.add("player-open");
    $("#app").inert = true;
    this.dialog.focus({preventScroll: true});
    this.dialog.classList.add("buffering");
    this.wake();
    try {
      await this.load(request);
    } catch (error) {
      if (!this.closing) this.fail(error.message, item?.url);
    }
  }

  async load(request, keepTime = false) {
    const resumeAt = keepTime ? this.video.currentTime : null;
    if (this.playback && !keepTime) await this.report(true);
    else if (this.playback) await this.report(true).catch(() => {});
    const playback = await this.loadPlayback(request);
    if (this.closing) return;
    this.playback = playback;
    this.request = request;
    this.reported = Date.now();
    this.titleBox.replaceChildren(node("strong", playback.title), ...(playback.subtitle ? [node("small", playback.subtitle)] : []));
    this.jellyfinLink.hidden = !playback.jellyfinUrl;
    if (playback.jellyfinUrl) this.jellyfinLink.href = playback.jellyfinUrl;
    if (playback.backdrop) this.video.poster = playback.backdrop;
    this.audioButton.hidden = (playback.audio ?? []).length < 2;
    this.subtitleButton.hidden = !(playback.subtitles ?? []).length;
    this.upNext.hidden = true;
    this.hls?.destroy();
    this.hls = null;
    for (const track of [...this.video.querySelectorAll("track")]) track.remove();
    for (const subtitle of playback.subtitles ?? []) {
      if (!subtitle.url) continue;
      const track = node("track");
      track.kind = "subtitles";
      track.label = subtitle.label;
      track.srclang = subtitle.language ?? "";
      track.src = subtitle.url;
      track.dataset.index = String(subtitle.index);
      this.video.append(track);
    }
    const start = resumeAt ?? playback.startMs / 1000;
    if (playback.kind === "hls" && !this.video.canPlayType("application/vnd.apple.mpegurl")) {
      const Hls = await loadHls();
      if (this.closing) return;
      if (!Hls.isSupported()) throw new Error("This browser can't play streams.");
      this.hls = new Hls({startPosition: start, maxBufferLength: 60, backBufferLength: 90});
      this.hls.on(Hls.Events.ERROR, (_, data) => {
        if (!data.fatal) return;
        if (data.type === Hls.ErrorTypes.NETWORK_ERROR && (this.retries = (this.retries ?? 0) + 1) < 4) this.hls.startLoad();
        else if (data.type === Hls.ErrorTypes.MEDIA_ERROR) this.hls.recoverMediaError();
        else this.fail("The stream stopped. Try again in a moment.");
      });
      this.hls.loadSource(playback.url);
      this.hls.attachMedia(this.video);
    } else {
      this.video.src = playback.url;
      this.video.addEventListener("loadedmetadata", () => { if (start > 1) this.video.currentTime = start; }, {once: true});
    }
    this.applySubtitles();
    await this.video.play().catch(() => this.paint());
  }

  applySubtitles() {
    const chosen = this.playback.subtitleIndex;
    let wanted = chosen;
    // First start: the language picked last time, if this item has it.
    if (wanted == null && !this.request.burn && this.request.subtitleIndex === undefined) {
      const language = subtitlePreference();
      wanted = language ? this.playback.subtitles.find(s => s.url && s.language === language)?.index : undefined;
      if (wanted != null) this.playback.subtitleIndex = wanted;
    }
    for (const track of this.video.textTracks) {
      const element = [...this.video.querySelectorAll("track")].find(t => t.track === track);
      track.mode = element && Number(element.dataset.index) === wanted && !this.request.burn ? "showing" : "disabled";
    }
    this.paint();
  }

  async chooseSubtitle(subtitle) {
    rememberSubtitles(subtitle?.language ?? "");
    if (!subtitle) {
      if (this.request.burn) await this.load({...this.request, subtitleIndex: null, burn: false, startMs: Math.round(this.video.currentTime * 1000)}, true);
      this.playback.subtitleIndex = null;
      this.applySubtitles();
      return;
    }
    if (subtitle.url && !this.request.burn) {
      this.playback.subtitleIndex = subtitle.index;
      this.applySubtitles();
      return;
    }
    // Image subtitles (or leaving burned-in ones): restart where we are.
    toast(subtitle.url ? "Switching subtitles…" : "Drawing these subtitles into the picture…", "info");
    await this.load({...this.request, subtitleIndex: subtitle.index, burn: !subtitle.url, startMs: Math.round(this.video.currentTime * 1000)}, true);
    this.playback.subtitleIndex = subtitle.index;
    this.applySubtitles();
  }

  async chooseAudio(track) {
    if (track.index === this.playback.audioIndex) return;
    toast("Switching audio…", "info");
    await this.load({...this.request, audioIndex: track.index, startMs: Math.round(this.video.currentTime * 1000)}, true);
  }

  menu(event, kind) {
    event.stopPropagation();
    const box = event.currentTarget.getBoundingClientRect();
    const items = [];
    if (kind === "subtitles") {
      items.push({label: "Off", icon: this.playback.subtitleIndex == null ? "check" : "blank", run: () => run(() => this.chooseSubtitle(null))});
      for (const subtitle of this.playback.subtitles) {
        items.push({label: subtitle.url ? subtitle.label : `${subtitle.label} (burned in)`, icon: this.playback.subtitleIndex === subtitle.index ? "check" : "blank",
          run: () => run(() => this.chooseSubtitle(subtitle))});
      }
    } else if (kind === "audio") {
      for (const track of this.playback.audio) {
        items.push({label: track.label, icon: this.playback.audioIndex === track.index ? "check" : "blank", run: () => run(() => this.chooseAudio(track))});
      }
    } else {
      for (const rate of [0.75, 1, 1.25, 1.5, 2]) {
        items.push({label: rate === 1 ? "Normal" : `${rate}×`, icon: this.video.playbackRate === rate ? "check" : "blank", run: () => { this.video.playbackRate = rate; }});
      }
    }
    contextMenu(box.left, box.top - 8, items, {subtitles: "Subtitles", audio: "Audio", speed: "Speed"}[kind], {container: this.stage, above: true});
    this.holdControls = true;
  }

  showUpNext(ended) {
    const next = this.playback?.next;
    if (!next || (!this.upNext.hidden && !ended)) { if (ended && !next) this.wake(); return; }
    this.upNext.replaceChildren();
    const art = artwork(next.thumb ?? next.poster, "art", next.title);
    const text = node("div", null, "up-next-text");
    text.append(node("small", "Up next"), node("strong", next.subtitle ?? next.title));
    const go = button(ended ? "Play now" : "Play next", () => run(() => this.playNext()), "button primary small", "play");
    this.upNext.append(art, text, go);
    this.upNext.hidden = false;
    clearInterval(this.countdown);
    if (ended) {
      let left = 10;
      go.lastChild.textContent = `Play now · ${left}`;
      this.countdown = setInterval(() => {
        left -= 1;
        if (!this.dialog.isConnected) return clearInterval(this.countdown);
        if (left <= 0) { clearInterval(this.countdown); void run(() => this.playNext()); }
        else go.lastChild.textContent = `Play now · ${left}`;
      }, 1000);
    }
  }

  async playNext() {
    clearInterval(this.countdown);
    const next = this.playback.next;
    await this.report(true);
    this.playback = null;
    this.dialog.classList.add("buffering");
    await this.load({itemId: next.id});
  }

  toggle() {
    if (this.video.paused) void this.video.play(); else this.video.pause();
    this.blink(this.video.paused ? "pause" : "play");
  }
  skip(seconds) { this.seek(this.video.currentTime + seconds); this.blink(seconds < 0 ? "rewind" : "forward"); }
  seek(seconds) {
    this.video.currentTime = Math.min(Math.max(0, seconds), Math.max(0, this.duration() - 0.5));
    this.paint();
    this.wake();
  }
  blink(name) {
    this.flash.replaceChildren(icon(name));
    this.flash.classList.remove("show");
    this.flash.offsetWidth;
    this.flash.classList.add("show");
  }
  wake() {
    this.dialog.classList.add("awake");
    this.placeCues();
    clearTimeout(this.sleep);
    this.idle();
  }
  // Subtitles move above the controls while those show.
  placeCues() {
    const line = this.dialog.classList.contains("awake") || this.video.paused ? -5 : -2;
    for (const track of this.video.textTracks) {
      if (track.mode !== "showing") continue;
      for (const cue of track.cues ?? []) if (cue.line !== line) { cue.snapToLines = true; cue.line = line; }
    }
  }
  idle() {
    clearTimeout(this.sleep);
    this.sleep = setTimeout(() => {
      if (!this.video.paused && !document.querySelector(".ctx") && !this.stage.matches(":has(.player-bottom:hover, .player-top:hover)")) {
        this.dialog.classList.remove("awake");
        this.placeCues();
      }
    }, 2800);
  }
  async fullscreen() {
    if (document.fullscreenElement) await document.exitFullscreen();
    // The stage, not the <dialog>: the Fullscreen spec refuses dialogs
    // (Firefox enforces it). The video element is the last resort.
    else {
      for (const target of [this.stage, this.video]) {
        const request = target.requestFullscreen ?? target.webkitRequestFullscreen;
        if (!request) continue;
        try { await request.call(target); return; } catch {}
      }
      toast("This browser didn't allow full screen.", "info");
    }
  }
  async pip() {
    if (document.pictureInPictureElement) await document.exitPictureInPicture();
    else await this.video.requestPictureInPicture().catch(() => {});
  }

  key(event) {
    if (event.target.matches?.("input:not([type=range])")) return;
    const handled = {
      " ": () => this.toggle(), k: () => this.toggle(),
      ArrowLeft: () => this.skip(-10), j: () => this.skip(-10),
      ArrowRight: () => this.skip(10), l: () => this.skip(10),
      ArrowUp: () => { this.video.volume = Math.min(1, this.video.volume + 0.1); this.video.muted = false; },
      ArrowDown: () => { this.video.volume = Math.max(0, this.video.volume - 0.1); },
      f: () => void this.fullscreen(), m: () => { this.video.muted = !this.video.muted; },
      Escape: () => { if (document.fullscreenElement) void document.exitFullscreen(); else void this.close(); },
      c: () => {
        const text = this.playback?.subtitles.filter(s => s.url) ?? [];
        if (!text.length) return;
        const position = text.findIndex(s => s.index === this.playback.subtitleIndex);
        void run(() => this.chooseSubtitle(position + 1 < text.length ? text[position + 1] : null));
      },
    }[event.key.length === 1 ? event.key.toLowerCase() : event.key];
    if (!handled) return;
    event.preventDefault();
    handled();
    this.wake();
  }

  async report(stopped = false) {
    const playback = this.playback;
    if (!playback?.token || (this.closing && !stopped)) return;
    this.reported = Date.now();
    const positionMs = Math.round((this.video.currentTime || playback.startMs / 1000) * 1000);
    try {
      await fetch(`/api/v1/tv/play/${encodeURIComponent(playback.token)}/progress`, {
        method: "POST", keepalive: stopped,
        headers: {"Content-Type": "application/json", Authorization: `Bearer ${token}`},
        body: JSON.stringify({positionMs, stopped}),
      });
    } catch {}
  }

  fail(message, url) {
    this.dialog.classList.remove("buffering");
    const box = node("div", null, "player-error");
    box.append(icon("alert"), node("strong", message));
    const actions = node("div", null, "row-actions");
    const fallback = this.playback?.jellyfinUrl ?? url;
    if (fallback) actions.append(button("Watch in Jellyfin", () => openExternal(fallback), "button", "external"));
    actions.append(button("Close", () => this.close(), "button primary"));
    box.append(actions);
    this.stage.querySelector(".player-error")?.remove();
    this.stage.append(box);
  }

  async close() {
    if (this.closing) return;
    this.closing = true;
    clearInterval(this.countdown);
    clearTimeout(this.sleep);
    this.video.pause();
    await this.report(true);
    this.playback = null;
    this.hls?.destroy();
    this.video.removeAttribute("src");
    this.video.load();
    document.removeEventListener("fullscreenchange", this.onFullscreen);
    window.removeEventListener("pagehide", this.onHide);
    if (document.fullscreenElement) await document.exitFullscreen().catch(() => {});
    this.dialog.close();
    this.dialog.remove();
    document.documentElement.classList.remove("player-open");
    $("#app").inert = false;
    this.onClose?.();
    if (view === "tv") void loadTv().then(() => { if (view === "tv") render(); }).catch(() => {});
  }
}

/* ---------- Admin ---------- */
async function refreshRequests() {
  if (view === "admin" && snapshot?.user.admin) {
    sentDevices = await json("/admin/device");
    renderSent();
  }
}

// Brand marks from Simple Icons (CC0-1.0), revision 2890d4bd37a8a7262442a0d558325cd040217522.
const deviceBrandPaths = {
  android: "M18.4395 5.5586c-.675 1.1664-1.352 2.3318-2.0274 3.498-.0366-.0155-.0742-.0286-.1113-.043-1.8249-.6957-3.484-.8-4.42-.787-1.8551.0185-3.3544.4643-4.2597.8203-.084-.1494-1.7526-3.021-2.0215-3.4864a1.1451 1.1451 0 0 0-.1406-.1914c-.3312-.364-.9054-.4859-1.379-.203-.475.282-.7136.9361-.3886 1.5019 1.9466 3.3696-.0966-.2158 1.9473 3.3593.0172.031-.4946.2642-1.3926 1.0177C2.8987 12.176.452 14.772 0 18.9902h24c-.119-1.1108-.3686-2.099-.7461-3.0683-.7438-1.9118-1.8435-3.2928-2.7402-4.1836a12.1048 12.1048 0 0 0-2.1309-1.6875c.6594-1.122 1.312-2.2559 1.9649-3.3848.2077-.3615.1886-.7956-.0079-1.1191a1.1001 1.1001 0 0 0-.8515-.5332c-.5225-.0536-.9392.3128-1.0488.5449zm-.0391 8.461c.3944.5926.324 1.3306-.1563 1.6503-.4799.3197-1.188.0985-1.582-.4941-.3944-.5927-.324-1.3307.1563-1.6504.4727-.315 1.1812-.1086 1.582.4941zM7.207 13.5273c.4803.3197.5506 1.0577.1563 1.6504-.394.5926-1.1038.8138-1.584.4941-.48-.3197-.5503-1.0577-.1563-1.6504.4008-.6021 1.1087-.8106 1.584-.4941z",
  chrome: "M12 0C8.21 0 4.831 1.757 2.632 4.501l3.953 6.848A5.454 5.454 0 0 1 12 6.545h10.691A12 12 0 0 0 12 0zM1.931 5.47A11.943 11.943 0 0 0 0 12c0 6.012 4.42 10.991 10.189 11.864l3.953-6.847a5.45 5.45 0 0 1-6.865-2.29zm13.342 2.166a5.446 5.446 0 0 1 1.45 7.09l.002.001h-.002l-5.344 9.257c.206.01.413.016.621.016 6.627 0 12-5.373 12-12 0-1.54-.29-3.011-.818-4.364zM12 16.364a4.364 4.364 0 1 1 0-8.728 4.364 4.364 0 0 1 0 8.728Z",
  firefox: "M20.452 3.445a11.002 11.002 0 00-2.482-1.908C16.944.997 15.098.093 12.477.032c-.734-.017-1.457.03-2.174.144-.72.114-1.398.292-2.118.56-1.017.377-1.996.975-2.574 1.554.583-.349 1.476-.733 2.55-.992a10.083 10.083 0 013.729-.167c2.341.34 4.178 1.381 5.48 2.625a8.066 8.066 0 011.298 1.587c1.468 2.382 1.33 5.376.184 7.142-.85 1.312-2.67 2.544-4.37 2.53-.583-.023-1.438-.152-2.25-.566-2.629-1.343-3.021-4.688-1.118-6.306-.632-.136-1.82.13-2.646 1.363-.742 1.107-.7 2.816-.242 4.028a6.473 6.473 0 01-.59-1.895 7.695 7.695 0 01.416-3.845A8.212 8.212 0 019.45 5.399c.896-1.069 1.908-1.72 2.75-2.005-.54-.471-1.411-.738-2.421-.767C8.31 2.583 6.327 3.061 4.7 4.41a8.148 8.148 0 00-1.976 2.414c-.455.836-.691 1.659-.697 1.678.122-1.445.704-2.994 1.248-4.055-.79.413-1.827 1.668-2.41 3.042C.095 9.37-.2 11.608.14 13.989c.966 5.668 5.9 9.982 11.843 9.982C18.62 23.971 24 18.591 24 11.956a11.93 11.93 0 00-3.548-8.511z",
  opera: "M8.051 5.238c-1.328 1.566-2.186 3.883-2.246 6.48v.564c.061 2.598.918 4.912 2.246 6.479 1.721 2.236 4.279 3.654 7.139 3.654 1.756 0 3.4-.537 4.807-1.471C17.879 22.846 15.074 24 12 24c-.192 0-.383-.004-.57-.014C5.064 23.689 0 18.436 0 12 0 5.371 5.373 0 12 0h.045c3.055.012 5.84 1.166 7.953 3.055-1.408-.93-3.051-1.471-4.81-1.471-2.858 0-5.417 1.42-7.14 3.654h.003zM24 12c0 3.556-1.545 6.748-4.002 8.945-3.078 1.5-5.946.451-6.896-.205 3.023-.664 5.307-4.32 5.307-8.74 0-4.422-2.283-8.075-5.307-8.74.949-.654 3.818-1.703 6.896-.205C22.455 5.25 24 8.445 24 12z",
  safari: "M12 0A12 12 0 0 0 0 12a12 12 0 0 0 12 12 12 12 0 0 0 12-12A12 12 0 0 0 12 0zm-.004.953h.006c.063 0 .113.05.113.113v1.842c0 .063-.05.113-.113.113h-.006a.112.112 0 0 1-.113-.113V1.066c0-.063.05-.113.113-.113zm-.941.041c.056.001.104.046.11.104l.077.918a.112.112 0 0 1-.101.12h-.01a.11.11 0 0 1-.12-.1l-.08-.919a.112.112 0 0 1 .102-.12h.01l.012-.003zm1.892 0H12.965a.113.113 0 0 1 .103.121l-.08.92a.111.111 0 0 1-.12.102h-.009a.111.111 0 0 1-.101-.121l.078-.92a.112.112 0 0 1 .111-.102zm-2.838.123a.11.11 0 0 1 .106.092l.32 1.818c.01.06-.03.119-.09.13l-.01.001a.111.111 0 0 1-.128-.09l-.32-1.818a.111.111 0 0 1 .09-.129l.01-.002a.103.103 0 0 1 .022-.002zm3.784.002h.021l.008.002c.061.01.102.07.092.131l-.32 1.814c-.011.062-.07.101-.132.09h-.005a.113.113 0 0 1-.092-.13l.32-1.815a.111.111 0 0 1 .108-.092zm-4.715.203c.048.002.09.035.103.084l.239.893a.112.112 0 0 1-.079.139l-.005.001a.114.114 0 0 1-.14-.08l-.237-.894a.11.11 0 0 1 .078-.137l.006-.002a.123.123 0 0 1 .035-.004zm5.644 0a.11.11 0 0 1 .033.004l.006.002c.06.016.097.079.08.139l-.24.892a.112.112 0 0 1-.137.08l-.005-.002a.114.114 0 0 1-.08-.138l.24-.893a.112.112 0 0 1 .103-.084zm-6.562.285a.11.11 0 0 1 .107.073L9 3.42a.107.107 0 0 1-.064.139l-.012.005a.11.11 0 0 1-.14-.066L8.15 1.76a.11.11 0 0 1 .065-.14l.014-.005a.106.106 0 0 1 .03-.008zm7.469.002c.014 0 .028.001.042.006l.012.006c.057.02.087.082.067.139l-.633 1.738a.11.11 0 0 1-.14.066l-.013-.003A.11.11 0 0 1 15 3.42l.633-1.738a.108.108 0 0 1 .096-.073zm-8.352.366a.112.112 0 0 1 .105.064l.393.838a.112.112 0 0 1-.055.148l-.008.004a.11.11 0 0 1-.146-.054l-.395-.838a.112.112 0 0 1 .055-.149l.008-.004a.11.11 0 0 1 .043-.01zm9.246 0a.11.11 0 0 1 .043.01l.006.003a.11.11 0 0 1 .053.149l-.391.838a.112.112 0 0 1-.148.054l-.006-.002a.112.112 0 0 1-.055-.148l.393-.84a.112.112 0 0 1 .105-.064zm-10.092.44c.04-.002.08.018.102.056l.922 1.597a.113.113 0 0 1-.041.155l-.006.002a.113.113 0 0 1-.154-.041l-.922-1.598a.113.113 0 0 1 .04-.154l.007-.002a.11.11 0 0 1 .052-.016zm10.94.001c.018 0 .035.004.052.014l.004.002a.114.114 0 0 1 .041.156l-.923 1.596a.114.114 0 0 1-.157.04l-.004-.001a.112.112 0 0 1-.04-.155l.925-1.595a.113.113 0 0 1 .102-.057zM5.729 2.93a.11.11 0 0 1 .093.047l.532.753a.114.114 0 0 1-.028.159l-.004.002a.114.114 0 0 1-.158-.028l-.531-.752a.114.114 0 0 1 .027-.158l.006-.002a.113.113 0 0 1 .063-.021zm12.542 0a.11.11 0 0 1 .063.02l.006.003a.112.112 0 0 1 .027.156l-.531.756a.112.112 0 0 1-.156.028l-.006-.004a.112.112 0 0 1-.028-.157l.532-.755a.11.11 0 0 1 .093-.047zm.747.578a.11.11 0 0 1 .08.027l.006.004c.047.04.053.111.013.158L17.932 5.11a.11.11 0 0 1-.157.016l-.005-.006a.11.11 0 0 1-.014-.156l1.185-1.414a.114.114 0 0 1 .077-.041zM4.984 3.51a.11.11 0 0 1 .077.039L6.244 4.96a.112.112 0 0 1-.014.158l-.003.004a.112.112 0 0 1-.159-.014L4.883 3.697a.112.112 0 0 1 .013-.158l.006-.004a.111.111 0 0 1 .082-.025zm-.714.64c.027 0 .055.01.076.032l.658.66a.107.107 0 0 1 0 .152l-.01.01a.107.107 0 0 1-.152 0l-.66-.658a.11.11 0 0 1 0-.155l.01-.01a.111.111 0 0 1 .078-.03zm15.462 0c.028 0 .055.01.077.032l.007.007a.109.109 0 0 1 0 .155l-.658.66a.109.109 0 0 1-.154 0l-.008-.008a.109.109 0 0 1 0-.154l.658-.66a.11.11 0 0 1 .078-.032zm.707.66c.038 0 .071.02.092.075a.112.112 0 0 1-.023.117l-7.606 8.08c-3.084 2.024-6.149 4.04-9.222 6.05-.078.051-.17.082-.211-.028a.112.112 0 0 1 .023-.118l7.594-8.08c3.084-2.023 6.161-4.039 9.234-6.049a.247.247 0 0 1 .12-.046zm-16.824.045a.109.109 0 0 1 .08.026l1.416 1.187a.11.11 0 0 1 .014.157l-.006.005a.11.11 0 0 1-.156.014L3.549 5.057a.109.109 0 0 1-.014-.155l.006-.007a.108.108 0 0 1 .074-.04zm17.336.756c.036 0 .072.017.094.05l.004.003a.114.114 0 0 1-.028.158l-.753.53a.112.112 0 0 1-.157-.028l-.004-.004a.114.114 0 0 1 .028-.158l.754-.53a.113.113 0 0 1 .062-.02zm-17.904.002c.02 0 .042.007.06.02l.76.531c.05.035.06.103.026.152l-.006.01a.109.109 0 0 1-.153.026l-.76-.532a.109.109 0 0 1-.025-.152l.006-.01a.108.108 0 0 1 .092-.045zm-.512.803c.018 0 .036.006.053.016l1.596.923a.111.111 0 0 1 .04.153l-.003.006a.111.111 0 0 1-.153.04L2.473 6.63a.111.111 0 0 1-.041-.152l.004-.006a.11.11 0 0 1 .1-.055zm18.932 0a.11.11 0 0 1 .1.055l.001.004a.113.113 0 0 1-.04.154l-1.596.926a.113.113 0 0 1-.155-.041l-.002-.004a.113.113 0 0 1 .041-.155l1.596-.925a.115.115 0 0 1 .055-.014zm-19.373.846c.014 0 .029.003.043.01l.838.392a.11.11 0 0 1 .052.147l-.004.01a.11.11 0 0 1-.146.052l-.838-.393a.11.11 0 0 1-.053-.146l.004-.01a.109.109 0 0 1 .104-.062zm19.81.002a.11.11 0 0 1 .106.062l.002.008a.11.11 0 0 1-.053.146l-.838.393a.11.11 0 0 1-.146-.053l-.004-.008a.11.11 0 0 1 .052-.146l.838-.393a.11.11 0 0 1 .043-.01zm-20.183.88c.014 0 .028.001.043.006l1.732.631a.112.112 0 0 1 .067.145l-.002.006a.11.11 0 0 1-.143.066l-1.732-.63a.113.113 0 0 1-.069-.145l.002-.004a.115.115 0 0 1 .102-.074zm20.549 0a.113.113 0 0 1 .11.075l.003.004a.115.115 0 0 1-.069.146l-1.732.629a.112.112 0 0 1-.145-.066l-.001-.006a.113.113 0 0 1 .068-.145l1.732-.63a.11.11 0 0 1 .034-.006zm-20.836.909a.11.11 0 0 1 .033.004l.892.24c.06.016.096.077.08.137l-.002.007a.11.11 0 0 1-.136.079l-.895-.239a.113.113 0 0 1-.078-.138l.002-.006a.113.113 0 0 1 .104-.084zm21.13.002a.115.115 0 0 1 .106.084v.004a.112.112 0 0 1-.078.138l-.893.239a.112.112 0 0 1-.138-.079v-.005a.112.112 0 0 1 .078-.14l.892-.237a.11.11 0 0 1 .033-.004zm-21.335.93.023.001 1.814.323c.062.01.101.069.09.13v.006a.111.111 0 0 1-.13.09l-1.815-.322a.113.113 0 0 1-.092-.131l.002-.006a.11.11 0 0 1 .108-.092zm21.519.001h.022c.052.002.1.038.109.092v.006c.01.062-.03.12-.092.13l-1.814.321a.113.113 0 0 1-.131-.092v-.005a.113.113 0 0 1 .092-.131l1.814-.32zm-21.644.944h.011l.922.084a.11.11 0 0 1 .102.119l-.002.01a.11.11 0 0 1-.121.1l-.922-.083a.11.11 0 0 1-.1-.12v-.009a.111.111 0 0 1 .11-.101zm21.779.002h.012c.056 0 .106.043.11.101v.008a.111.111 0 0 1-.1.121l-.923.08a.111.111 0 0 1-.12-.101v-.008a.111.111 0 0 1 .1-.121l.92-.08zm-11.82.73L6.091 16.95c2.02-1.324 4.039-2.646 6.066-3.976l-1.095-1.31zm11.87.219c.063 0 .114.05.114.113v.004c0 .063-.05.113-.113.113l-1.844.004a.113.113 0 0 1-.113-.113v-.004c0-.063.05-.113.113-.113l1.844-.004zm-21.869.002h1.844c.062 0 .112.05.112.111v.008c0 .062-.05.111-.112.111H1.064a.111.111 0 0 1-.11-.111v-.008c0-.061.049-.111.11-.111zm.952.875h.011a.11.11 0 0 1 .11.101v.006a.111.111 0 0 1-.102.121l-.922.08a.11.11 0 0 1-.119-.101l-.002-.006a.111.111 0 0 1 .102-.121l.922-.08zm19.955 0h.011l.922.08a.11.11 0 0 1 .102.119v.008a.112.112 0 0 1-.121.101l-.922-.08a.11.11 0 0 1-.102-.119v-.008a.111.111 0 0 1 .11-.101zm-18.924.705c.053.001.098.04.107.094l.002.004c.011.061-.03.12-.092.13l-1.812.32a.113.113 0 0 1-.13-.091v-.004a.115.115 0 0 1 .09-.133l1.811-.318a.117.117 0 0 1 .024-.002zm17.902 0c.008 0 .016 0 .024.002l1.816.32c.061.011.1.07.09.131v.004a.113.113 0 0 1-.131.092l-1.816-.32a.112.112 0 0 1-.09-.131v-.004a.113.113 0 0 1 .107-.094zM2.332 14.477a.11.11 0 0 1 .104.082l.002.005c.016.06-.02.121-.08.137l-.891.24a.112.112 0 0 1-.137-.08l-.002-.006a.112.112 0 0 1 .08-.136l.89-.239a.112.112 0 0 1 .034-.003zm19.332 0c.011 0 .024 0 .035.003l.893.239c.06.016.096.077.08.136l-.002.006a.111.111 0 0 1-.137.078l-.894-.238a.111.111 0 0 1-.078-.137l.002-.005a.109.109 0 0 1 .101-.082zm-18.213.517a.11.11 0 0 1 .11.074l.002.004a.112.112 0 0 1-.067.145l-1.732.63a.113.113 0 0 1-.145-.068l-.002-.004a.113.113 0 0 1 .069-.144L3.418 15a.11.11 0 0 1 .033-.006zm17.086 0c.015 0 .029 0 .043.006l1.734.63a.111.111 0 0 1 .067.143l-.002.008a.111.111 0 0 1-.143.067l-1.734-.631a.111.111 0 0 1-.066-.143l.002-.008a.111.111 0 0 1 .1-.072zM2.92 16.117a.109.109 0 0 1 .103.063l.004.01a.108.108 0 0 1-.052.144l-.838.393a.11.11 0 0 1-.147-.055l-.004-.008a.11.11 0 0 1 .053-.146l.838-.391a.112.112 0 0 1 .043-.01zm18.158 0a.11.11 0 0 1 .043.01l.838.39c.056.027.08.093.055.149l-.002.004a.112.112 0 0 1-.149.055l-.838-.391a.112.112 0 0 1-.054-.148l.002-.004a.112.112 0 0 1 .105-.065zm-16.957.315c.04-.001.078.02.1.056l.004.004a.11.11 0 0 1-.041.153l-1.596.921a.113.113 0 0 1-.154-.04l-.002-.005a.113.113 0 0 1 .04-.154l1.596-.922a.109.109 0 0 1 .053-.013zm15.756 0c.018 0 .036.004.053.013l1.597.924a.11.11 0 0 1 .041.152l-.002.004a.11.11 0 0 1-.152.041l-1.598-.921a.113.113 0 0 1-.04-.155l.001-.002a.111.111 0 0 1 .1-.056zm.328 1.193a.11.11 0 0 1 .06.021l.758.534c.05.035.061.102.026.152l-.004.008a.111.111 0 0 1-.154.027l-.756-.535a.109.109 0 0 1-.028-.152l.006-.008a.11.11 0 0 1 .092-.047zm-16.412.002c.035 0 .072.016.094.047l.004.008a.109.109 0 0 1-.028.152l-.756.531a.108.108 0 0 1-.152-.025l-.006-.008a.109.109 0 0 1 .028-.152l.755-.534a.107.107 0 0 1 .061-.019zm15.162.102a.112.112 0 0 1 .082.025l1.414 1.187a.11.11 0 0 1 .014.157l-.004.004a.113.113 0 0 1-.158.013L18.89 17.93a.11.11 0 0 1-.014-.157l.004-.005a.108.108 0 0 1 .074-.04zm-12.812 1.12a.11.11 0 0 1 .08.026l.007.008a.11.11 0 0 1 .014.154L5.06 20.451a.11.11 0 0 1-.155.012l-.008-.006a.11.11 0 0 1-.013-.154l1.185-1.414a.11.11 0 0 1 .075-.04zm11.703 0c.032 0 .065.015.088.042l1.181 1.41c.04.048.035.12-.013.16l-.002.002a.114.114 0 0 1-.16-.014l-1.182-1.41a.114.114 0 0 1 .013-.16l.002-.002a.115.115 0 0 1 .073-.027zm-12.928.114c.027 0 .054.01.074.031l.014.012a.107.107 0 0 1 0 .15l-.662.66a.105.105 0 0 1-.149 0l-.011-.011a.105.105 0 0 1 0-.149l.66-.662a.105.105 0 0 1 .074-.031zm14.164 0c.027 0 .053.01.074.031l.66.662a.106.106 0 0 1 0 .15l-.011.012a.106.106 0 0 1-.15-.002l-.66-.66a.106.106 0 0 1 .001-.15l.01-.012a.108.108 0 0 1 .076-.031zm-11.627.797c.018 0 .034.006.05.015l.007.004a.11.11 0 0 1 .04.15l-.921 1.598a.11.11 0 0 1-.15.041l-.008-.004a.111.111 0 0 1-.04-.152l.922-1.596a.113.113 0 0 1 .1-.056zm9.088.002a.11.11 0 0 1 .1.054l.925 1.596a.113.113 0 0 1-.04.154h-.005a.11.11 0 0 1-.152-.039l-.926-1.595a.113.113 0 0 1 .041-.155l.004-.002a.108.108 0 0 1 .053-.013zm-10.285.324c.021 0 .043.008.062.021l.004.002c.051.036.063.106.028.157l-.53.755a.112.112 0 0 1-.156.028l-.004-.002a.112.112 0 0 1-.027-.156l.53-.756a.113.113 0 0 1 .093-.05zm11.484.002c.036 0 .072.015.094.047l.53.756c.035.05.023.12-.028.156l-.004.002a.112.112 0 0 1-.156-.028l-.53-.755a.112.112 0 0 1 .028-.157l.004-.002a.112.112 0 0 1 .062-.02zm-8.863.342a.11.11 0 0 1 .043.006l.012.005c.056.02.084.081.064.137l-.633 1.74a.105.105 0 0 1-.136.063l-.014-.004a.106.106 0 0 1-.065-.137l.633-1.74a.107.107 0 0 1 .096-.07zm6.232 0a.107.107 0 0 1 .106.07l.633 1.738a.107.107 0 0 1-.065.137l-.015.006a.107.107 0 0 1-.137-.065L15 20.578a.107.107 0 0 1 .064-.137l.014-.005a.117.117 0 0 1 .033-.006zm-4.695.41c.008 0 .014 0 .021.002l.006.002c.062.01.101.067.09.129l-.318 1.812a.113.113 0 0 1-.131.092l-.004-.002a.111.111 0 0 1-.092-.129l.32-1.812a.113.113 0 0 1 .108-.094zm3.146.002c.008-.002.015 0 .022 0a.111.111 0 0 1 .107.092l.32 1.812c.012.061-.03.12-.091.131l-.004.002a.113.113 0 0 1-.13-.092l-.321-1.812a.113.113 0 0 1 .092-.131l.005-.002zm-5.79.119a.11.11 0 0 1 .042.01l.004.002a.114.114 0 0 1 .055.15l-.393.834a.112.112 0 0 1-.148.055l-.004-.002a.112.112 0 0 1-.055-.149l.393-.836a.112.112 0 0 1 .105-.064zm8.458 0a.108.108 0 0 1 .104.062l.39.84a.11.11 0 0 1-.052.147l-.008.004a.11.11 0 0 1-.146-.055l-.391-.838a.11.11 0 0 1 .053-.146l.008-.004a.11.11 0 0 1 .042-.01zm-4.236.018H12c.063 0 .115.05.115.113l.002 1.84c0 .063-.05.113-.113.113h-.006a.113.113 0 0 1-.113-.113l-.004-1.838c0-.063.05-.115.113-.115zm-2.592.578c.011 0 .022 0 .034.004l.005.002c.06.016.095.077.079.136l-.24.893a.111.111 0 0 1-.137.078l-.006-.002a.111.111 0 0 1-.078-.137l.24-.89a.113.113 0 0 1 .103-.084zm5.196.002a.11.11 0 0 1 .103.082l.24.89a.11.11 0 0 1-.078.137l-.006.002a.11.11 0 0 1-.136-.078l-.24-.89a.11.11 0 0 1 .078-.138l.005-.002a.112.112 0 0 1 .034-.003zm-3.475.302h.01l.008.002c.061.006.107.06.101.121l-.08.92a.112.112 0 0 1-.121.102h-.008a.11.11 0 0 1-.1-.121l.08-.922a.111.111 0 0 1 .11-.102zm1.736 0h.02a.11.11 0 0 1 .107.102l.08.924a.11.11 0 0 1-.101.119l-.008.002a.11.11 0 0 1-.12-.102l-.08-.924a.112.112 0 0 1 .102-.12z",
  vivaldi: "M12 0C6.75 0 3.817 0 1.912 1.904.007 3.81 0 6.75 0 12s0 8.175 1.912 10.08C3.825 23.985 6.75 24 12 24c5.25 0 8.183 0 10.088-1.904C23.993 20.19 24 17.25 24 12s0-8.175-1.912-10.08C20.175.015 17.25 0 12 0zm-.168 3a9 9 0 016.49 2.648 9 9 0 010 12.704A9 9 0 1111.832 3zM7.568 7.496a1.433 1.433 0 00-.142.004A1.5 1.5 0 006.21 9.75l1.701 3c.93 1.582 1.839 3.202 2.791 4.822a1.417 1.417 0 001.41.75 1.5 1.5 0 001.223-.81l4.447-7.762A1.56 1.56 0 0018 8.768a1.5 1.5 0 10-2.828.914 2.513 2.513 0 01.256 1.119v.246a2.393 2.393 0 01-2.52 2.13 2.348 2.348 0 01-1.965-1.214c-.307-.51-.6-1.035-.9-1.553-.42-.72-.826-1.41-1.246-2.16a1.433 1.433 0 00-1.229-.754Z",
};
const deviceBrowserNames = {
  chrome: "Chrome", chromium: "Chromium", edge: "Microsoft Edge", firefox: "Firefox",
  opera: "Opera", safari: "Safari", samsung: "Samsung Internet", vivaldi: "Vivaldi",
};
const notificationPlatforms = [
  {id: "", title: "All devices", brand: "all"},
  {id: "android", title: "Android devices", brand: "android"},
  {id: "web", title: "Web devices", brand: "web"},
];

function notificationDeviceIcon(brand) {
  const mark = node("span", null, "device-mark");
  mark.dataset.brand = brand;
  mark.setAttribute("aria-hidden", "true");
  const data = deviceBrandPaths[brand === "chromium" ? "chrome" : brand];
  if (!data) {
    mark.append(icon(brand === "all" ? "devices" : "globe"));
    return mark;
  }
  const svg = document.createElementNS(svgNs, "svg");
  svg.setAttribute("viewBox", "0 0 24 24");
  const path = document.createElementNS(svgNs, "path");
  path.setAttribute("d", data);
  svg.append(path);
  mark.append(svg);
  return mark;
}

function adminChoicePicker(fieldLabel, mark, {unavailable, groupAt, groupTitle, onSelect} = {}) {
  const wrap = node("div", null, "field notification-target");
  const trigger = node("button", null, "device-trigger");
  trigger.type = "button";
  trigger.setAttribute("aria-haspopup", "menu");
  trigger.setAttribute("aria-expanded", "false");
  const menu = node("div", null, "device-menu");
  menu.setAttribute("popover", "auto");
  menu.setAttribute("role", "menu");
  menu.setAttribute("aria-label", fieldLabel);
  trigger.popoverTargetElement = menu;
  wrap.append(node("span", fieldLabel), trigger, menu);
  let selected = "";
  let options = [];
  let positionListeners;

  const render = () => {
    const choice = options.find(item => item.id === selected) ?? {title: unavailable ?? "Choose a recipient", brand: "web"};
    trigger.replaceChildren(mark(choice), node("span", choice.title, "device-title"), icon("down"));
    trigger.setAttribute("aria-label", `${fieldLabel}: ${choice.title}`);
    const focused = document.activeElement?.dataset.device;
    menu.replaceChildren();
    options.forEach((item, index) => {
      if (index === groupAt) {
        const group = node("div", groupTitle, "device-group");
        group.setAttribute("role", "presentation");
        menu.append(group);
      }
      const row = node("button", null, "device-choice");
      row.type = "button";
      row.disabled = Boolean(item.disabled);
      row.tabIndex = -1;
      row.dataset.device = item.id;
      row.setAttribute("role", "menuitemradio");
      row.setAttribute("aria-checked", String(selected === item.id));
      const label = node("span", null, "device-label");
      label.append(node("strong", item.title));
      if (item.detail) label.append(node("small", item.detail));
      row.append(mark(item), label);
      if (item.id === selected) row.append(icon("check"));
      row.onclick = () => {
        selected = item.id;
        onSelect?.(selected);
        menu.hidePopover();
        render();
        trigger.focus();
      };
      menu.append(row);
      if (focused === item.id) row.focus();
    });
  };
  const rows = () => [...menu.querySelectorAll(".device-choice:enabled")];
  const position = () => {
    const bounds = trigger.getBoundingClientRect();
    const below = innerHeight - bounds.bottom;
    const above = bounds.top;
    const openAbove = below < 250 && above > below;
    menu.style.left = `${bounds.left}px`;
    menu.style.width = `${bounds.width}px`;
    menu.style.top = openAbove ? "auto" : `${bounds.bottom + 6}px`;
    menu.style.bottom = openAbove ? `${innerHeight - bounds.top + 6}px` : "auto";
    menu.style.maxHeight = `${Math.max(80, (openAbove ? above : below) - 14)}px`;
  };
  const focusChoice = last => {
    const choices = rows();
    const focus = last ? choices.at(-1) : choices.find(row => row.dataset.device === selected) ?? choices[0];
    focus?.focus();
  };
  trigger.onkeydown = event => {
    if (event.key !== "ArrowDown" && event.key !== "ArrowUp") return;
    event.preventDefault();
    if (!menu.matches(":popover-open")) menu.showPopover({source: trigger});
    focusChoice(event.key === "ArrowUp");
  };
  menu.addEventListener("beforetoggle", event => {
    const opening = event.newState === "open";
    trigger.setAttribute("aria-expanded", String(opening));
    if (!opening) {
      positionListeners?.abort();
      return;
    }
    position();
    positionListeners = new AbortController();
    const update = () => {
      if (!menu.matches(":popover-open") || !trigger.isConnected) {
        positionListeners?.abort();
        return;
      }
      const bounds = trigger.getBoundingClientRect();
      if (bounds.bottom <= 0 || bounds.top >= innerHeight) menu.hidePopover();
      else position();
    };
    window.addEventListener("resize", update, {signal: positionListeners.signal});
    window.addEventListener("scroll", update, {capture: true, signal: positionListeners.signal});
    queueMicrotask(() => {
      if (menu.matches(":popover-open") && !menu.contains(document.activeElement)) focusChoice(false);
    });
  });
  menu.onkeydown = event => {
    const choices = rows();
    const index = choices.indexOf(document.activeElement);
    switch (event.key) {
      case "Escape": menu.hidePopover(); trigger.focus(); break;
      case "ArrowDown": choices[(index + 1) % choices.length]?.focus(); break;
      case "ArrowUp": choices[(index - 1 + choices.length) % choices.length]?.focus(); break;
      case "Home": choices[0]?.focus(); break;
      case "End": choices.at(-1)?.focus(); break;
      default: return;
    }
    event.preventDefault();
  };
  return {
    wrap,
    value: () => selected,
    update: (choices, selection = selected) => {
      options = choices;
      selected = selection;
      render();
    },
  };
}

function notificationDevicePicker() {
  const picker = adminChoicePicker("Send to", item => notificationDeviceIcon(item.brand), {
    unavailable: "Device unavailable", groupAt: notificationPlatforms.length, groupTitle: "Individual devices",
  });
  const platformsFor = devices => notificationPlatforms.map(platform =>
    !platform.id || devices.some(device => device.type === platform.id)
      ? platform
      : {...platform, disabled: true, detail: "No registered devices"});
  picker.update(platformsFor([]));
  return {
    ...picker,
    update: (devices, selection) => picker.update([...platformsFor(devices), ...devices.map(device => {
      const seen = new Date(device.lastSeenAt).toLocaleString(undefined, {dateStyle: "short", timeStyle: "short"});
      return {
        id: device.id,
        title: deviceBrowserNames[device.browser] ?? device.name,
        brand: device.type === "android" ? "android" : device.browser ?? "web",
        detail: `${seen} · ${device.id.slice(-4)}`,
      };
    })], selection),
  };
}

function adminRecipientPicker(preference, onChange) {
  const choices = recipients.map(person => ({
    id: person.username, title: person.displayName, avatar: person.avatar,
  }));
  const saved = read(key(preference), read(key("recipient"), null));
  const picker = adminChoicePicker("Recipient",
    item => face(node("span", null, "recipient-mark"), item.title, item.avatar),
    {onSelect: username => { write(preference, username); onChange?.(); }});
  picker.update(choices, choices.some(item => item.id === saved) ? saved : choices[0]?.id);
  return picker;
}

function notificationUrlField(container, label, required = false) {
  const row = node("div", null, "notification-url");
  const field = node("label", null, "field");
  const input = node("input");
  input.maxLength = 2000;
  input.required = required;
  field.append(node("span", label), input);
  row.append(field, button("Choose Alles page", () => openPalette(url => { input.value = url; }), "button", "search"));
  container.append(row);
  return input;
}

function advancedNotification(target) {
  const section = node("details", null, "notification-options");
  section.append(node("summary", "Notification options"));
  const field = (label, control) => {
    const wrap = node("label", null, "field");
    wrap.append(node("span", label), control);
    section.append(wrap);
    return control;
  };
  const input = (label, max, type = "text") => {
    const control = node("input");
    control.type = type;
    control.maxLength = max;
    return field(label, control);
  };
  const select = (label, choices) => {
    const control = node("select");
    for (const [value, title] of choices) control.add(new Option(title, value));
    return field(label, control);
  };
  const url = notificationUrlField(section, "Open URL on tap");
  const channel = input("Android channel ID", 64);
  channel.pattern = "[a-z0-9-]{1,64}";
  const tag = input("Replacement tag", 100);
  const priority = select("Priority", [["", "Default"], ["low", "Low"], ["normal", "Normal"], ["high", "High"]]);
  const seconds = label => {
    const control = input(label, 5, "number");
    control.min = 1;
    control.max = 86400;
    return control;
  };
  const timeout = seconds("Display timeout (seconds)");
  const ttl = seconds("Delivery TTL (seconds)");
  const check = label => {
    const wrap = node("label", null, "switch-row");
    const control = node("input");
    control.type = "checkbox";
    control.className = "switch";
    wrap.append(node("span", label), control);
    section.append(wrap);
    return control;
  };
  const silent = check("Silent");
  const sticky = check("Keep visible");
  const renotify = check("Alert again when replaced");
  const buttons = node("div");
  const rows = [];
  const add = button("Add URL button", () => {
    const row = node("fieldset");
    row.append(node("legend", "URL button"));
    const name = node("input");
    const label = node("label", null, "field");
    name.required = true;
    name.maxLength = 40;
    label.append(node("span", "Button label"), name);
    row.append(label);
    const destination = notificationUrlField(row, "Button URL", true);
    const entry = {name, destination};
    rows.push(entry);
    row.append(button("Remove button", () => {
      rows.splice(rows.indexOf(entry), 1);
      row.remove();
      add.disabled = false;
    }));
    buttons.append(row);
    add.disabled = rows.length >= 3;
    name.focus();
  }, "button", "plus");
  section.append(buttons, add);
  return {
    section,
    reset: () => { rows.length = 0; buttons.replaceChildren(); add.disabled = false; section.open = false; },
    values: () => {
      if (renotify.checked && !tag.value.trim()) throw new Error("Add a replacement tag to repeat alerts.");
      const options = {
        channel: channel.value.trim() || undefined,
        priority: priority.value || undefined,
        timeoutSeconds: timeout.value ? Number(timeout.value) : undefined,
        ttlSeconds: ttl.value ? Number(ttl.value) : undefined,
        silent: silent.checked || undefined,
        sticky: sticky.checked || undefined,
        renotify: renotify.checked || undefined,
      };
      const selection = target.value();
      const platform = ["android", "web"].includes(selection);
      return {
        url: url.value.trim() || undefined,
        tag: tag.value.trim() || undefined,
        deviceTypes: platform ? [selection] : undefined,
        deviceIds: selection && !platform ? [selection] : undefined,
        options: Object.values(options).some(value => value !== undefined) ? options : undefined,
        actions: rows.map(({name, destination}, index) => ({
          id: `open-${index + 1}`, title: name.value.trim(), command: "open_url",
          args: {url: destination.value.trim()},
        })),
      };
    },
  };
}

/** Whether each service alles talks to is up right now (`/admin/services`): one status
    line ("All good", "2 services are down"), the services behind it on demand. */
function serviceSummary(services) {
  // One or two services by name, more by count.
  const say = list => list.length <= 2 ? list.map(item => item.name).join(" and ") : `${list.length} services`;
  const down = services.filter(item => item.status === "down");
  const unhappy = services.filter(item => item.status === "degraded");
  const plural = list => list.length > 1;
  if (down.length) return {status: "down", icon: "mdi:close-circle",
    text: `${say(down)} ${plural(down) ? "are" : "is"} down${unhappy.length ? `; ${say(unhappy)} ${plural(unhappy) ? "aren't" : "isn't"} happy` : ""}`};
  if (unhappy.length) return {status: "degraded", icon: "mdi:alert-circle",
    text: `${say(unhappy)} ${plural(unhappy) ? "aren't" : "isn't"} happy`};
  return {status: "ok", icon: "mdi:check-circle", text: "All good"};
}

function adminServicesPanel() {
  const section = node("section", null, "panel services-panel");
  section.dataset.slot = "lime";
  const title = node("h2");
  title.append(icon("bolt"), document.createTextNode("Services"));
  const summary = node("button", null, "service-summary");
  summary.type = "button";
  summary.setAttribute("aria-expanded", "false");
  const summaryIcon = node("span", null, "service-summary-icon");
  const summaryText = node("span", "Checking…", "service-summary-text");
  summary.append(summaryIcon, summaryText, icon("down"));
  const details = node("div", null, "service-details");
  details.hidden = true;
  summary.onclick = () => {
    details.hidden = !details.hidden;
    summary.setAttribute("aria-expanded", String(!details.hidden));
  };
  const list = node("div", null, "service-list");
  const foot = node("p", null, "muted service-foot");
  const reload = button("Check again", () => void load(true), "button ghost", "repeat");
  // The last check comes back at once; Check again probes live.
  const load = async (fresh = false) => {
    reload.disabled = true;
    if (fresh || !list.children.length) list.replaceChildren(loading());
    try {
      if (!online()) throw new Error("Checking needs a connection.");
      const {services, checkedAt} = await json(`/admin/services${fresh ? "?fresh=true" : ""}`);
      const status = serviceSummary(services);
      summary.dataset.status = status.status;
      summaryIcon.replaceChildren(icon(status.icon));
      summaryText.textContent = services.length ? status.text : "No services are configured.";
      list.replaceChildren(...services.map(item => {
        const row = node("div", null, `service-row is-${item.status}`);
        const name = node("span", null, "service-name");
        name.append(node("strong", item.name));
        const state = {ok: "up", degraded: "reachable, not happy", down: "down"}[item.status];
        // Up: how fast. Otherwise: why.
        const note = item.status === "ok" ? (item.latencyMs != null ? `${item.latencyMs} ms` : "") : (item.detail || state);
        const logo = node("span", null, "service-logo");
        logo.append(icon(item.icon || "mdi:server"));
        // The logo carries the state: green up, amber not happy, red down.
        row.append(logo, name, node("span", note, "service-note"));
        row.setAttribute("aria-label", `${item.name}: ${state}${item.detail ? `, ${item.detail}` : ""}`);
        return row;
      }));
      foot.textContent = `Checked ${new Date(checkedAt).toLocaleTimeString(undefined, {hour: "2-digit", minute: "2-digit", second: "2-digit"})}`;
    } catch (error) {
      summary.dataset.status = "down";
      summaryText.textContent = error.message || "Couldn't check the services.";
      list.replaceChildren();
    } finally {
      reload.disabled = false;
    }
  };
  const actions = node("div", null, "service-actions");
  actions.append(foot, reload);
  details.append(list, actions);
  section.append(title, summary, details);
  void load();
  return section;
}

const adminSectionLabels = {
  services: "Services", notify: "Send a notification", location: "Ask a phone", announcements: "Announcements",
  manage: "Manage apps", impersonate: "Impersonate",
};
const adminEditOptions = () => ({
  title: "Admin", labels: adminSectionLabels, setting: "adminSections",
  layout: settings => sectionLayout(settings?.adminSections, adminSectionLabels),
});

function renderAdmin() {
  const panel = $("#view");
  // Edit: reorder and hide the panels, as on Tasks and TV.
  if (pageEdit?.page === "admin" && snapshot) {
    pageEditView(panel, adminEditOptions());
    return;
  }
  const head = node("div", null, "page-head");
  head.append(node("h1", "Admin", "page-title"));
  if (snapshot && online()) head.append(button("Edit", () => startPageEdit("admin"), "button ghost", "edit"));
  panel.append(head);
  if (!recipientsLoaded) { panel.append(loading()); return; }
  if (!recipients.length) {
    panel.append(empty("users", "No recipients.", "Add users to the server's users file to message them."));
    return;
  }
  const target = notificationDevicePicker();
  let devices = [];
  const updateDevices = selection => target.update(
    devices.filter(device => device.username === notifyRecipient.value()), selection);
  const notifyRecipient = adminRecipientPicker("notifyRecipient", () => updateDevices(""));
  // "Ask a phone": all of the person's phones or one of them.
  const phonePicker = adminChoicePicker("Device", item => notificationDeviceIcon(item.brand), {unavailable: "All phones"});
  const updatePhones = () => {
    const phones = devices.filter(device => device.username === locateRecipient.value() && device.type === "android");
    const current = phonePicker.value();
    phonePicker.update([{id: "", title: "All phones", brand: "all"}, ...phones.map(device => ({
      id: device.id, title: device.name, brand: "android",
      detail: `${new Date(device.lastSeenAt).toLocaleString(undefined, {dateStyle: "short", timeStyle: "short"})} · ${device.id.slice(-4)}`,
    }))], phones.some(device => device.id === current) ? current : "");
  };
  const locateRecipient = adminRecipientPicker("locateRecipient", updatePhones);
  const advanced = advancedNotification(target);
  updatePhones();
  void json("/admin/notify/devices").then(list => { devices = list; updateDevices(); updatePhones(); }).catch(() => {});

  const notify = node("section", null, "panel");
  notify.dataset.slot = "sky";
  const notifyTitle = node("h2");
  notifyTitle.append(icon("bell"), document.createTextNode("Send a notification"));
  notify.append(notifyTitle, node("p", "Sends to all of the recipient’s devices by default."));
  const form = node("form");
  form.append(notifyRecipient.wrap, target.wrap);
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
  form.append(advanced.section, send);
  form.onsubmit = event => {
    event.preventDefault();
    void run(async () => {
      const recipient = notifyRecipient.value();
      const details = advanced.values();
      await api("/admin/notify", {method: "POST", body: {users: [recipient], title: title.value.trim(), body: body.value, ...details}});
      form.reset();
      advanced.reset();
      updateDevices("");
      toast(`Notification sent to ${displayName(recipient)}`);
    }, send);
  };
  notify.append(form);

  const locate = node("section", null, "panel");
  locate.dataset.slot = "coral";
  const locateTitle = node("h2");
  locateTitle.append(icon("mdi:cellphone"), document.createTextNode("Ask a phone"));
  locate.append(locateTitle, node("p", "Ask for a location, the battery, the network and more. Alles for Android answers by itself when the person turned that on. Answers expire after 15 minutes."));
  const properties = sentDevices.properties?.length ? sentDevices.properties : [{id: "location", label: "Location", icon: "mdi:map-marker"}];
  const savedProperty = read(key("deviceProperty"), "location");
  const propertyPicker = adminChoicePicker("Ask for", item => {
    const mark = node("span", null, "recipient-mark property-mark");
    mark.append(icon(item.icon));
    return mark;
  }, {unavailable: "Choose", onSelect: id => write("deviceProperty", id)});
  propertyPicker.update(properties.map(p => ({id: p.id, title: p.label, icon: p.icon})),
    properties.some(p => p.id === savedProperty) ? savedProperty : properties[0].id);
  locate.append(locateRecipient.wrap, phonePicker.wrap, propertyPicker.wrap, button("Ask", async () => {
    const recipient = locateRecipient.value();
    const property = propertyPicker.value();
    const deviceId = phonePicker.value() || undefined;
    await api("/admin/device", {method: "POST", body: {recipient, property, deviceId}});
    const label = properties.find(p => p.id === property)?.label ?? property;
    toast(`Asked ${displayName(recipient)}: ${label}`, "info");
    await refreshRequests();
  }, "button primary", "send"));
  const list = node("div", null, "requests");
  list.id = "sent-requests";
  locate.append(list);

  const manage = node("section", null, "panel");
  manage.dataset.slot = "lime";
  const manageTitle = node("h2");
  manageTitle.append(icon("users"), document.createTextNode("Manage apps"));
  manage.append(manageTitle, node("p", "Edit someone's Home tiles and phone settings. They see the changes right away."));
  const people = node("div", null, "manage-list");
  for (const recipient of recipients) {
    const link = node("a", null, "manage-link");
    link.href = `/manage/${encodeURIComponent(recipient.username)}`;
    link.dataset.route = "";
    link.append(face(node("span", null, "face"), recipient.displayName, recipient.avatar), node("span", recipient.displayName), icon("back"));
    people.append(link);
  }
  manage.append(people);
  const panels = node("div", null, "panels");
  const impersonate = node("section", null, "panel");
  const impersonateTitle = node("h2");
  impersonateTitle.append(icon("shield"), document.createTextNode("Impersonate a user"));
  impersonate.append(impersonateTitle, node("p", "Open Alles as another user on this device."));
  for (const recipient of recipients.filter(person => person.username !== username && !person.admin)) {
    const start = button(`Impersonate ${recipient.displayName}`, () => startImpersonating(recipient), "button impersonate-user");
    start.prepend(face(node("span", null, "impersonate-face"), recipient.displayName, recipient.avatar));
    impersonate.append(start);
  }
  // In the order the user chose; hidden ones are left out.
  const built = {services: adminServicesPanel(), notify, location: locate, announcements: adminAnnouncementsPanel(), manage, impersonate};
  // Two columns that stack on their own (no gap under a short panel), filled
  // left, right, left... in the chosen order; one column, in order, on phones.
  const columns = [node("div", null, "panels-col"), node("div", null, "panels-col")];
  const shown = adminEditOptions().layout(snapshot?.settings).filter(({section, visible}) => visible && built[section]);
  shown.forEach((entry, index) => {
    const panel = collapsible(built[entry.section], "admin", entry.section, sectionCollapsed("admin", entry));
    panel.style.order = String(index);
    columns[index % 2].append(panel);
  });
  const flow = node("div", null, "panels-flow");
  flow.append(...columns);
  panels.classList.add("panels-masonry");
  panels.append(flow);
  panel.append(panels);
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

/** A status request ("Ask a phone") and, once answered, the phone's facts. */
function deviceAnswer(request) {
  const item = node("article", null, "request");
  const header = node("div", null, "request-head");
  const status = request.status === "shared" ? "answered" : request.status;
  const badge = node("span", status, "badge");
  badge.dataset.status = request.status;
  const title = node("strong");
  const who = request.deviceName ? `${displayName(request.recipient)} (${request.deviceName})` : displayName(request.recipient);
  title.append(icon(request.icon), document.createTextNode(` ${who} · ${request.label}`));
  header.append(title, badge);
  item.append(header);
  const minutes = Math.max(1, Math.round((request.expiresAt - Date.now()) / 60000));
  if (request.status === "shared") {
    item.append(node("p", [request.device, `visible for ${minutes} more min`].filter(Boolean).join(" · "), "request-meta"));
    const facts = node("dl", null, "device-facts");
    for (const fact of request.facts ?? []) {
      const term = node("dt");
      term.append(icon(fact.icon ?? request.icon), document.createTextNode(fact.label));
      facts.append(term, node("dd", fact.value));
    }
    item.append(facts);
    if (request.latitude != null && request.longitude != null) item.append(locationMap(request));
  } else {
    item.append(node("p", request.status === "pending" ? `Waiting for the phone · expires in ${minutes} min` : "Declined", "request-meta"));
  }
  return item;
}

function renderSent() {
  const list = $("#sent-requests");
  if (!list) return;
  const activeAsks = (sentDevices.requests ?? []).filter(request => request.expiresAt > Date.now());
  const signature = JSON.stringify(activeAsks);
  if (list.requestSignature === signature) return;
  list.requestSignature = signature;
  disposeLocationMaps(list);
  list.replaceChildren();
  for (const request of activeAsks) list.append(deviceAnswer(request));
  clearTimeout(list.expiryTimer);
  const expiring = activeAsks;
  if (expiring.length) {
    const nextExpiry = Math.min(...expiring.map(request => request.expiresAt));
    list.expiryTimer = setTimeout(() => {
      if (list.isConnected) renderSent();
    }, Math.max(0, nextExpiry - Date.now()) + 20);
  }
}

/* ---------- Profiles: Home tiles and settings, for yourself or (admins) anyone ---------- */
const tileIcons = ["bulb", "moon", "sun", "home", "thermometer", "snow", "lock", "music", "coffee", "cart", "bolt"];
const tileColors = ["lime", "coral", "sky", "sun", "surface"];
const toggleDomains = ["light", "switch", "fan", "input_boolean", "cover", "media_player", "climate", "humidifier", "siren", "valve", "vacuum"];
const actionKinds = [
  {kind: "toggle", label: "Toggle", hint: "Turn a light, switch or device on and off.", domains: toggleDomains},
  {kind: "script", label: "Script", hint: "Run a Home Assistant script.", domains: ["script"]},
  {kind: "scene", label: "Scene", hint: "Activate a Home Assistant scene.", domains: ["scene"]},
  {kind: "service", label: "Service", hint: "Call any Home Assistant service. Admins only.", admin: true},
];
const profilePath = user => `/users/${encodeURIComponent(user)}/profile`;
// One version per profile, shared by every editor on the page.
const profileVersions = new Map();
async function loadProfile(user) {
  const stored = await json(profilePath(user));
  profileVersions.set(user, stored.version);
  return stored;
}
async function saveProfile(user, changes, version = profileVersions.get(user)) {
  try {
    const stored = await json(profilePath(user), {method: "PUT", body: {version, ...changes}});
    profileVersions.set(user, Math.max(profileVersions.get(user) ?? 0, stored.version));
    return stored;
  } catch (error) {
    if (error.status === 409) error.message = "Someone changed this in the meantime. Reloaded the latest version.";
    throw error;
  }
}
const entityCache = new Map();
async function loadEntities(user) {
  const cached = entityCache.get(user);
  if (cached && Date.now() - cached.at < 60000) return cached.list;
  const list = await json(`/users/${encodeURIComponent(user)}/entities`);
  entityCache.set(user, {at: Date.now(), list});
  return list;
}
// The stored tile without view-only fields such as `state`.
const bareTile = ({id, title, subtitle, icon: iconName, color, pinned, confirm, stateEntity, action}) =>
  ({id, title, subtitle: subtitle || null, icon: iconName, color, pinned: !!pinned, confirm: !!confirm, stateEntity: stateEntity || null, action});
const slug = text => text.toLowerCase().normalize("NFKD").replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "").slice(0, 48) || "tile";
const actionEntity = action => action?.entity_id ?? null;
const describeAction = action => {
  if (!action) return "";
  if (action.kind === "service") return `${action.domain}.${action.service}`;
  if (action.kind === "todoist_quick_add") return `Todoist: ${action.text}`;
  return action.entity_id;
};

/** Tiles in edit mode: tap to edit, arrows to reorder, a tile to add more. */
function homeEditor({user, tiles, admin, onSaved}) {
  let current = tiles.map(bareTile);
  const wrap = node("div", null, "home-editor");
  const grid = node("div", null, "shortcuts editing");
  wrap.append(grid);

  async function commit(next, message) {
    const previous = current;
    current = next;
    draw();
    try {
      const stored = await saveProfile(user, {shortcuts: next});
      current = stored.shortcuts.map(bareTile);
      draw();
      if (message) toast(message);
      onSaved?.(stored);
    } catch (error) {
      current = previous;
      if (error.status === 409) {
        const fresh = await loadProfile(user).catch(() => null);
        if (fresh) current = fresh.shortcuts.map(bareTile);
      }
      draw();
      throw error;
    }
  }
  const move = (index, delta) => {
    const next = [...current];
    const [item] = next.splice(index, 1);
    next.splice(index + delta, 0, item);
    return run(() => commit(next));
  };

  function draw() {
    grid.replaceChildren();
    current.forEach((item, index) => {
      const card = node("div", null, "shortcut edit-tile");
      card.dataset.slot = item.color;
      const open = node("button", null, "edit-open");
      open.type = "button";
      open.setAttribute("aria-label", `Edit ${item.title}`);
      const glyph = node("span", null, "glyph");
      glyph.append(icon(tileIcon(item)));
      const text = node("span");
      text.append(node("span", item.title, "title"), node("span", describeAction(item.action), "subtitle"));
      open.append(glyph, text);
      open.onclick = () => editTile({user, tile: item, admin, onSave: tile => commit(current.map(t => t.id === item.id ? tile : t), "Tile saved"),
        onDelete: () => commit(current.filter(t => t.id !== item.id), "Tile removed")});
      const tools = node("div", null, "edit-tools");
      const earlier = iconButton("back", "Move earlier", () => move(index, -1), "icon-button small");
      const later = iconButton("back", "Move later", () => move(index, 1), "icon-button small flip");
      earlier.disabled = index === 0;
      later.disabled = index === current.length - 1;
      tools.append(earlier, later);
      card.append(open, tools);
      grid.append(card);
    });
    const add = node("button", null, "shortcut add-tile");
    add.type = "button";
    const glyph = node("span", null, "glyph");
    glyph.append(icon("plus"));
    add.append(glyph, node("span", "Add tile", "title"));
    add.onclick = () => editTile({user, admin, onSave: tile => commit([...current, tile], "Tile added")});
    grid.append(add);
  }
  draw();
  return wrap;
}

/** The tile editor sheet. */
function editTile({user, tile, admin, onSave, onDelete}) {
  const dialog = node("dialog", null, "sheet");
  const form = node("form", null, "sheet-body");
  form.method = "dialog";
  const draft = tile ? structuredClone(tile) : {id: "", title: "", subtitle: null, icon: "auto", color: "lime", pinned: false, stateEntity: null, action: {kind: "toggle", entity_id: ""}};
  const locked = !!tile && ((tile.action.kind === "service" && !admin) || tile.action.kind === "todoist_quick_add");

  const head = node("div", null, "sheet-head");
  head.append(node("h2", tile ? "Edit tile" : "New tile"), closeButton(() => dialog.close()));
  const preview = node("div", null, "shortcut preview");
  // The chosen entity's Home Assistant icon, for "auto" before the tile is saved.
  let entityIcon = null;
  const field = (label, input, hint) => {
    const wrap = node("label", null, "field");
    wrap.append(node("span", label), input);
    if (hint) wrap.append(node("small", hint, "muted"));
    return wrap;
  };
  const title = node("input");
  title.value = draft.title;
  title.maxLength = 80;
  title.required = true;
  title.placeholder = "Living room";
  const subtitle = node("input");
  subtitle.value = draft.subtitle ?? "";
  subtitle.maxLength = 120;
  subtitle.placeholder = "Optional, e.g. Ceiling light";

  // What the tile does: pick an entity, the action follows from it (toggle, script,
  // scene); admins can call any service instead.
  const kindHint = node("p", null, "muted kind-hint");
  const target = node("div", null, "target");
  const kindFor = tileKindFor;
  const pickDomains = [...new Set(actionKinds.flatMap(option => option.domains ?? []))];
  function drawKinds() {
    const action = draft.action;
    kindHint.replaceChildren();
    if (action.kind === "service") kindHint.append(document.createTextNode("Calls a Home Assistant service."));
    else if (action.entity_id) kindHint.append(document.createTextNode(
      `${{toggle: "Turns", script: "Runs", scene: "Activates"}[action.kind] ?? "Uses"} ${action.entity_id}${action.kind === "toggle" ? " on and off" : ""}.`));
    if (admin && !locked) {
      const swap = node("button", action.kind === "service" ? "Pick an entity instead" : "Call a service instead", "link-button");
      swap.type = "button";
      swap.onclick = () => {
        draft.action = action.kind === "service" ? {kind: "toggle", entity_id: ""} : {kind: "service", domain: "", service: "", data: {}};
        drawKinds();
        drawTarget();
      };
      kindHint.append(" ", swap);
    }
  }
  function drawTarget() {
    target.replaceChildren();
    if (locked) {
      target.append(node("p", draft.action.kind === "todoist_quick_add"
        ? `Adds "${draft.action.text}" to Todoist.`
        : `Calls ${describeAction(draft.action)}. Only an admin can change this.`, "muted"));
      return;
    }
    if (draft.action.kind === "service") {
      const domain = node("input");
      domain.value = draft.action.domain;
      domain.placeholder = "light";
      domain.oninput = () => { draft.action.domain = domain.value.trim(); };
      const service = node("input");
      service.value = draft.action.service;
      service.placeholder = "turn_on";
      service.oninput = () => { draft.action.service = service.value.trim(); };
      const data = node("textarea");
      data.value = JSON.stringify(draft.action.data ?? {}, null, 2);
      data.spellcheck = false;
      data.className = "code";
      data.oninput = () => {
        try { draft.action.data = JSON.parse(data.value || "{}"); data.setCustomValidity(""); }
        catch { data.setCustomValidity("Enter valid JSON."); }
      };
      const row = node("div", null, "field-row");
      row.append(field("Domain", domain), field("Service", service));
      target.append(row, field("Data", data, "JSON passed to the service."));
      return;
    }
    const domains = pickDomains;
    const search = node("input");
    search.type = "search";
    search.placeholder = "Search lights, switches, scripts, scenes…";
    search.setAttribute("aria-label", "Search entities");
    const list = node("div", null, "entity-list");
    list.setAttribute("role", "listbox");
    const chosen = node("p", null, "chosen");
    const showChosen = () => {
      chosen.replaceChildren();
      if (draft.action.entity_id) chosen.append(icon("check"), document.createTextNode(draft.action.entity_id));
      else chosen.append(document.createTextNode("Search for what this tile should control."));
    };
    showChosen();
    let entities = [];
    const drawList = () => {
      const query = search.value.trim().toLowerCase();
      const words = query.split(/\s+/).filter(Boolean);
      // As the Home Assistant search: every word matches, a word naming the domain ranks it
      // first, then names starting with the query. The chosen entity stays on top.
      const rank = entity => {
        const domain = entity.entityId.split(".")[0];
        const name = (entity.name || entity.entityId).toLowerCase();
        return [entity.entityId === draft.action.entity_id ? 0 : 1,
          words.some(word => word === domain || domain.replace("_", " ").split(" ").includes(word)) ? 0 : 1,
          name.startsWith(query) ? 0 : 1, name];
      };
      const all = entities.filter(entity => domains.includes(entity.entityId.split(".")[0])
        && words.every(word => `${entity.name ?? ""} ${entity.entityId}`.toLowerCase().includes(word)))
        .map(entity => [rank(entity), entity])
        .sort(([a], [b]) => a[0] - b[0] || a[1] - b[1] || a[2] - b[2] || a[3].localeCompare(b[3]))
        .map(([, entity]) => entity);
      const matches = all.slice(0, 8);
      list.replaceChildren();
      for (const entity of matches) {
        const option = node("button", null, "entity");
        option.type = "button";
        option.setAttribute("role", "option");
        option.setAttribute("aria-selected", String(entity.entityId === draft.action.entity_id));
        const label = node("span");
        label.append(node("strong", entity.name || entity.entityId), node("small", entity.entityId));
        const glyph = node("span", null, "entity-glyph");
        glyph.append(icon(entity.icon || "mdi:home-assistant"));
        option.append(glyph, label, node("span", entity.state, "badge"));
        option.onclick = () => {
          // The action follows from the entity: scripts run, scenes activate, the rest toggle.
          draft.action = {kind: kindFor(entity.entityId), entity_id: entity.entityId};
          entityIcon = entity.icon || null;
          drawLook();
          drawKinds();
          if (!title.value.trim()) { title.value = entity.name || entity.entityId; title.dispatchEvent(new Event("input")); }
          showChosen();
          drawList();
        };
        list.append(option);
      }
      if (all.length > matches.length) list.append(node("p", `${all.length - matches.length} more: type to narrow down.`, "muted small entity-more"));
      if (!matches.length) list.append(node("p", entities.length ? "No matching entities." : "Loading entities…", "muted"));
    };
    search.oninput = drawList;
    target.append(chosen, search, list);
    drawList();
    loadEntities(user).then(result => {
      entities = result;
      // Editing a tile: its entity's icon, for "auto".
      const current = entities.find(entity => entity.entityId === draft.action.entity_id);
      if (current?.icon && !entityIcon) { entityIcon = current.icon; drawLook(); }
      drawList();
    })
      .catch(error => { list.replaceChildren(node("p", error.status === 501 ? "Home Assistant is not connected for this user." : error.message, "muted")); });
  }
  drawKinds();
  drawTarget();

  // Look
  const icons = node("div", null, "icon-grid");
  icons.setAttribute("role", "radiogroup");
  icons.setAttribute("aria-label", "Icon");
  const colors = node("div", null, "swatches");
  colors.setAttribute("role", "radiogroup");
  colors.setAttribute("aria-label", "Color");
  // Home Assistant's own icon first, the app's icons, the one picked from the search.
  const haIcon = () => entityIcon || snapshot?.shortcuts?.find(item => item.id === draft.id)?.state?.icon || "mdi:home-assistant";
  let found = [];
  const iconSearch = node("input", null, "icon-search");
  iconSearch.type = "search";
  iconSearch.placeholder = "Search Home Assistant's icons";
  iconSearch.setAttribute("aria-label", "Search Home Assistant's icons");
  let iconTimer;
  iconSearch.oninput = () => {
    clearTimeout(iconTimer);
    iconTimer = setTimeout(async () => {
      const query = iconSearch.value.trim();
      found = query && online() ? await json(`/icons/mdi/search?q=${encodeURIComponent(query)}`).catch(() => []) : [];
      drawLook();
    }, 200);
  };
  // The search's results get a box of their own below, so nothing above moves while typing.
  const results = node("div", null, "icon-grid icon-results");
  const drawLook = () => {
    const iconChoice = name => {
      const choice = node("button", null, "icon-choice");
      choice.type = "button";
      choice.setAttribute("role", "radio");
      choice.setAttribute("aria-label", name === "auto" ? "Home Assistant's icon" : name.replace(/^mdi:/, ""));
      choice.title = name === "auto" ? "Home Assistant's icon" : name.replace(/^mdi:/, "");
      choice.setAttribute("aria-checked", String(draft.icon === name));
      if (name === "auto") choice.classList.add("is-auto");
      choice.append(icon(name === "auto" ? haIcon() : name));
      choice.onclick = () => { draft.icon = name; drawLook(); };
      return choice;
    };
    icons.replaceChildren(...["auto", ...tileIcons, ...(draft.icon.startsWith("mdi:") && !found.includes(draft.icon) ? [draft.icon] : [])].map(iconChoice));
    results.replaceChildren(...found.slice(0, 60).map(iconChoice));
    results.hidden = !iconSearch.value.trim();
    colors.replaceChildren(...tileColors.map(name => {
      const choice = node("button", null, "swatch");
      choice.type = "button";
      choice.dataset.slot = name;
      choice.setAttribute("role", "radio");
      choice.setAttribute("aria-label", name);
      choice.setAttribute("aria-checked", String(draft.color === name));
      choice.onclick = () => { draft.color = name; drawLook(); };
      return choice;
    }));
    drawPreview();
  };
  const drawPreview = () => {
    preview.dataset.slot = draft.color;
    const glyph = node("span", null, "glyph");
    glyph.append(icon(draft.icon === "auto" ? haIcon() : draft.icon));
    const text = node("span");
    text.append(node("span", title.value.trim() || "New tile", "title"));
    if (subtitle.value.trim()) text.append(node("span", subtitle.value.trim(), "subtitle"));
    preview.replaceChildren(glyph, text);
  };
  title.oninput = drawPreview;
  subtitle.oninput = drawPreview;
  drawLook();

  const pinned = node("label", null, "switch-row");
  const pin = node("input");
  pin.type = "checkbox";
  pin.className = "switch";
  pin.checked = draft.pinned;
  const pinText = node("span");
  pinText.append(node("strong", "Pin"), node("small", "Comes first in app shortcuts and Android's Quick Settings tile."));
  pinned.append(pinText, pin);
  const asking = node("label", null, "switch-row");
  const ask = node("input");
  ask.type = "checkbox";
  ask.className = "switch";
  ask.checked = !!draft.confirm;
  const askText = node("span");
  askText.append(node("strong", "Ask first"), node("small", "Asks before it runs, wherever you start it."));
  asking.append(askText, ask);

  // Its size on Home, where it is placed there (the layout keeps it, not the tile).
  const placed = tile && user === username ? homeCardPlacement({kind: "shortcut", id: tile.id}) : null;
  const startSpan = placed && homeCardSpan(placed.card, placed.section);
  let size = startSpan;
  const sizes = placed ? sizePicker(startSpan, span => { size = span; }) : null;

  const actions = node("div", null, "sheet-actions");
  if (onDelete) {
    actions.append(button("Delete", async () => {
      if (!await confirmDialog("Delete this tile?", `${tile.title} disappears from Home on every device.`, "Delete")) return;
      await onDelete();
      dialog.close();
    }, "button ghost danger-text", "trash"));
  }
  const save = node("button", null, "button primary");
  save.type = "submit";
  save.append(icon("check"), document.createTextNode(tile ? "Save" : "Add tile"));
  actions.append(node("span", null, "spacer"), save);

  form.append(head, preview, field("Title", title), field("Subtitle", subtitle),
    node("h3", "What it does"), target, kindHint,
    node("h3", "Look"), iconSearch, icons, results, colors, ...(placed ? [node("h3", "Size on Home"), sizes] : []), pinned, asking, actions);
  form.onsubmit = event => {
    event.preventDefault();
    if (!form.reportValidity()) return;
    const action = draft.action;
    if (!locked && action.kind !== "service" && !action.entity_id) { toast("Pick an entity for this tile.", "error"); return; }
    if (!locked && action.kind === "service" && (!action.domain || !action.service)) { toast("Enter the service's domain and name.", "error"); return; }
    const result = {
      ...draft,
      id: draft.id || `${slug(title.value)}-${Math.random().toString(36).slice(2, 6)}`,
      title: title.value.trim(),
      subtitle: subtitle.value.trim() || null,
      pinned: pin.checked,
      confirm: ask.checked,
    };
    const resized = placed && (size.cols !== startSpan.cols || size.rows !== startSpan.rows);
    void run(async () => {
      await onSave(bareTile(result));
      if (resized) await setHomeCardSize(placed.card, size);
      dialog.close();
    }, save);
  };
  dialog.append(form);
  dialog.addEventListener("close", () => dialog.remove());
  title.autofocus = true;
  document.body.append(dialog);
  dialog.showModal();
}

/**
 * A person's picture with Change photo / Remove photo. Without an uploaded
 * photo the server falls back to Gravatar, then Home Assistant.
 */
function avatarEditor({user, name, onChanged}) {
  const wrap = node("div", null, "avatar-editor");
  // The photo is the button: tap it to choose a new one.
  const pick = node("button", null, "avatar-pick");
  pick.type = "button";
  const picture = node("span", null, "face large");
  const badge = node("span", null, "avatar-badge");
  badge.append(icon("camera"));
  pick.append(picture, badge);
  pick.onclick = () => file.click();
  const actions = node("div", null, "avatar-actions");
  const file = node("input");
  file.type = "file";
  file.accept = "image/*";
  file.hidden = true;
  const path = `/users/${encodeURIComponent(user)}/avatar`;
  let info = {url: null, uploaded: false};
  const draw = () => {
    picture.classList.remove("has-photo");
    face(picture, name, info.url);
    pick.setAttribute("aria-label", info.uploaded ? `Change ${name}'s photo` : `Set a photo for ${name}`);
    pick.title = info.uploaded ? "Change photo" : "Set photo";
    actions.replaceChildren();
    if (info.uploaded) actions.append(button("Remove photo", async () => {
      info = await json(path, {method: "DELETE"});
      draw();
      toast("Photo removed");
      onChanged?.(info);
    }, "button ghost small-button danger-text"));
  };
  file.onchange = () => run(async () => {
    const chosen = file.files?.[0];
    file.value = "";
    if (!chosen) return;
    const blob = await squarePhoto(chosen);
    const response = await fetch(`/api/v1${path}`, {method: "PUT", headers: {Authorization: `Bearer ${token}`, "Content-Type": blob.type}, body: blob});
    if (!response.ok) {
      const detail = await response.json().catch(() => ({}));
      throw new Error(detail.message || `Upload failed (${response.status})`);
    }
    info = await response.json();
    draw();
    toast("Photo updated");
    onChanged?.(info);
  });
  wrap.append(pick, actions, file);
  draw();
  void json(path).then(result => { info = result; draw(); }).catch(() => {});
  return wrap;
}

/** Crop to a centred square, scale to 256 px and re-encode (drops EXIF). */
async function squarePhoto(file) {
  const bitmap = await createImageBitmap(file);
  const side = Math.min(bitmap.width, bitmap.height);
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = 256;
  canvas.getContext("2d").drawImage(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side, 0, 0, 256, 256);
  bitmap.close?.();
  return new Promise((resolve, reject) => canvas.toBlob(blob => blob ? resolve(blob) : reject(new Error("Could not read that photo.")), "image/jpeg", 0.88));
}

/** Settings that live in the profile and apply on the user's phones. */
function phoneSettings({user, stored, self, displayName: name, onSaved}) {
  let current = stored;
  const card = node("section", null, "panel");
  const titleRow = node("h2");
  titleRow.append(icon("home"), document.createTextNode(self ? "On your phones" : `On ${name}'s phones`));
  card.append(titleRow, node("p", self
    ? "Alles for Android applies these on every phone you sign in on."
    : `Alles for Android applies these on ${name}'s phones the next time they sync.`));

  const save = async settings => {
    const next = await saveProfile(user, {settings});
    current = next;
    onSaved?.(next);
    draw();
    toast("Settings saved");
  };
  const body = node("div");
  card.append(body);
  function draw() {
    body.replaceChildren();
    const settings = current.settings ?? {};
    const sharing = node("label", null, "switch-row");
    const toggle = node("input");
    toggle.type = "checkbox";
    toggle.className = "switch";
    toggle.checked = !!settings.locationSharing;
    toggle.disabled = !self && !settings.locationSharing;
    const text = node("span");
    text.append(node("strong", "Answer location requests"), node("small", self
      ? "Sends your precise location to the Alles administrator when they ask."
      : settings.locationSharing ? `${name} shares their location on request. You can turn this off.` : `Only ${name} can turn this on.`));
    sharing.append(text, toggle);
    toggle.onchange = () => run(async () => {
      try { await save({...settings, locationSharing: toggle.checked}); }
      catch (error) { toggle.checked = !toggle.checked; throw error; }
    });
    body.append(sharing);
    const status = node("label", null, "switch-row");
    const statusToggle = node("input");
    statusToggle.type = "checkbox";
    statusToggle.className = "switch";
    statusToggle.checked = !!settings.deviceSharing;
    statusToggle.disabled = !self && !settings.deviceSharing;
    const statusText = node("span");
    statusText.append(node("strong", "Answer status requests"), node("small", self
      ? "Tells the Alles administrator your battery, network, sound and similar settings when they ask."
      : settings.deviceSharing ? `${name}'s phone tells you its battery, network and similar on request. You can turn this off.` : `Only ${name} can turn this on.`));
    status.append(statusText, statusToggle);
    statusToggle.onchange = () => run(async () => {
      try { await save({...settings, deviceSharing: statusToggle.checked}); }
      catch (error) { statusToggle.checked = !statusToggle.checked; throw error; }
    });
    body.append(status);
    const when = dateTime(current.updatedAt);
    body.append(node("p", `Last changed ${when} by ${current.updatedBy === "config" ? "the server configuration" : displayName(current.updatedBy)}.`, "muted small"));
  }
  draw();
  return card;
}

/* ---------- Tabs: what a user sees (theirs) and may do (an admin's call) ---------- */
const accessLevels = [["off", "Off"], ["read", "Read only"], ["write", "Read & write"]];

/** Settings: the user shows or hides the tabs they have. */
function tabsPanel({stored, onSaved}) {
  let current = stored;
  const card = node("section", null, "panel");
  const title = node("h2");
  title.append(icon("collapse"), document.createTextNode("Tabs"));
  card.append(title, node("p", "Hide tabs you don't use. They still open from links and the palette."));
  const body = node("div");
  card.append(body);
  const draw = () => {
    body.replaceChildren();
    const tabs = current.tabs ?? {access: {}, hidden: []};
    for (const id of (current.availableTabs ?? []).filter(id => id !== "home")) {
      const access = tabs.access?.[id] ?? "write";
      if (access === "off") continue;
      const row = node("label", null, "switch-row");
      const toggle = node("input");
      toggle.type = "checkbox";
      toggle.className = "switch";
      toggle.checked = !(tabs.hidden ?? []).includes(id);
      const text = node("span");
      text.append(node("strong", `Show ${tabLabels[id]}`), node("small", access === "read" ? "Read only, set by an admin." : "In the sidebar and the bar on phones."));
      row.append(text, toggle);
      toggle.onchange = () => run(async () => {
        const hidden = new Set(tabs.hidden ?? []);
        if (toggle.checked) hidden.delete(id); else hidden.add(id);
        try {
          current = await saveProfile(current.username, {tabs: {...tabs, access: tabs.access ?? {}, hidden: [...hidden]}});
        } catch (error) { toggle.checked = !toggle.checked; throw error; }
        onSaved?.(current);
        draw();
        await refresh().catch(() => {});
      });
      body.append(row);
    }
    if (!body.childElementCount) body.append(node("p", "Nothing to choose: you only have Home.", "muted small"));
  };
  draw();
  return card;
}

/** Manage: an admin sets each tab to off, read only or read & write. */
function accessPanel({user, name, stored, self, onSaved}) {
  let current = stored;
  const card = node("section", null, "panel");
  const title = node("h2");
  title.append(icon("lock"), document.createTextNode("Access"));
  card.append(title, node("p", `What ${self ? "you" : name} may use. Read only shows everything but changes nothing; Off hides the tab.`));
  const body = node("div", null, "access-list");
  card.append(body);
  const draw = () => {
    body.replaceChildren();
    const tabs = current.tabs ?? {access: {}, hidden: []};
    const available = current.availableTabs ?? [];
    if (!available.length) { body.append(node("p", `${self ? "You have" : `${name} has`} no services set up besides Home.`, "muted small")); return; }
    for (const id of available) {
      const level = tabs.access?.[id] ?? "write";
      const row = node("div", null, "access-row");
      const label = node("span", null, "access-label");
      label.append(icon(tabIcons[id]), node("strong", tabLabels[id]));
      if (id !== "home" && (tabs.hidden ?? []).includes(id)) label.append(node("small", "hidden by them", "muted"));
      const choices = node("div", null, "segmented");
      choices.setAttribute("role", "radiogroup");
      choices.setAttribute("aria-label", `${tabLabels[id]} access`);
      for (const [value, text] of accessLevels) {
        const choice = node("button", text);
        choice.type = "button";
        choice.setAttribute("role", "radio");
        choice.setAttribute("aria-checked", String(level === value));
        choice.onclick = () => run(async () => {
          if (value === level) return;
          const access = {...(tabs.access ?? {})};
          if (value === "write") delete access[id]; else access[id] = value;
          current = await saveProfile(user, {tabs: {...tabs, access, hidden: tabs.hidden ?? []}});
          onSaved?.(current);
          draw();
          toast(`${tabLabels[id]}: ${text.toLowerCase()}`);
          if (self) await refresh().catch(() => {});
        }, choice);
        choices.append(choice);
      }
      row.append(label, choices);
      body.append(row);
    }
  };
  draw();
  return card;
}

function renderSettings(content) {
  const user = snapshot.user;
  content.append(node("h1", "Settings", "page-title"));
  const account = node("section", null, "account-card");
  const who = node("div");
  who.append(node("strong", user.displayName), node("span", `@${user.username}`, "muted"));
  const photo = avatarEditor({user: user.username, name: user.displayName, onChanged: () => void refresh().catch(() => {})});
  account.append(photo, who);
  content.append(account);

  const grid = node("div", null, "panels");
  const browser = node("section", null, "panel");
  const browserTitle = node("h2");
  browserTitle.append(icon("bell"), document.createTextNode("This browser"));
  browser.append(browserTitle, node("p", "Show notifications from Alles here, also while this tab is closed."));
  const pushOn = store.getItem("alles.push") === "enabled";
  const pushRow = node("label", null, "switch-row");
  const pushToggle = node("input");
  pushToggle.type = "checkbox";
  pushToggle.className = "switch";
  pushToggle.checked = pushOn;
  const pushText = node("span");
  pushText.append(node("strong", "Notifications"), node("small", "Uses your browser's push service."));
  pushRow.append(pushText, pushToggle);
  pushToggle.onchange = () => run(async () => {
    try { await toggleNotifications(); } finally { pushToggle.checked = store.getItem("alles.push") === "enabled"; }
  });
  const railRow = node("label", null, "switch-row wide-only");
  const railToggle = node("input");
  railToggle.type = "checkbox";
  railToggle.className = "switch";
  railToggle.checked = $("#app").classList.contains("rail-collapsed");
  const railText = node("span");
  railText.append(node("strong", "Compact sidebar"), node("small", "Show only icons in the sidebar on wide screens. Shortcut: [."));
  railRow.append(railText, railToggle);
  railToggle.onchange = () => setRail(railToggle.checked);
  const crashRow = node("label", null, "switch-row");
  const crashToggle = node("input");
  crashToggle.type = "checkbox";
  crashToggle.className = "switch";
  crashToggle.checked = crashReportsEnabled();
  const crashText = node("span");
  crashText.append(node("strong", "Crash reporting"), node("small", "Send crash reports from this browser to Sentry."));
  crashRow.append(crashText, crashToggle);
  crashToggle.onchange = () => {
    store.setItem("alles.crashReports", crashToggle.checked ? "on" : "off");
    syncCrashReporting();
  };
  browser.append(pushRow, railRow, crashRow);
  if (window.allesCrashTrace?.latest()) {
    const reportRow = node("div", null, "switch-row");
    reportRow.append(node("strong", "Last crash report"),
      button("View", window.allesCrashTrace.show, "button ghost"));
    browser.append(reportRow);
  }
  if (!installed()) {
    const installRow = node("div", null, "switch-row");
    const installText = node("span");
    installText.append(node("strong", "Install Alles"), node("small", installPrompt
      ? "Add Alles to your home screen or app list. It opens in its own window and works offline."
      : isIos() ? "In Safari, tap Share, then Add to Home Screen."
      : "Use your browser's Install app or Add to Home screen menu item."));
    installRow.append(installText);
    if (installPrompt) installRow.append(button("Install", install, "button primary", "plus"));
    browser.append(installRow);
  }
  grid.append(accentPanel(), browser);

  const phones = node("div");
  phones.append(loading());
  grid.append(phones);
  content.append(grid);

  const more = node("section", null, "panel");
  if (user.admin) {
    const admin = node("a", null, "button");
    admin.href = "/admin";
    admin.dataset.route = "";
    admin.append(icon("shield"), document.createTextNode("Admin"));
    more.append(admin);
  }
  more.append(button("Sign out", signOut, "button ghost danger-text", "logout"));
  more.classList.add("row-actions");
  content.append(more);

  void loadProfile(user.username).then(stored => {
    if (!phones.isConnected) return;
    phones.replaceChildren(phoneSettings({user: user.username, stored, self: true, displayName: user.displayName}),
      tabsPanel({stored}));
  }).catch(error => {
    phones.replaceChildren(online() ? node("p", error.message, "muted") : offlineNotice("Phone settings need a connection."));
  });
}

/** /manage/<user>: an admin edits someone's Home tiles and phone settings. */
async function renderManage(content) {
  const target = managedUser;
  if (!online()) { content.replaceChildren(node("h1", "Manage", "page-title"), offlineNotice()); return; }
  content.replaceChildren(loading());
  if (!recipients.length) recipients = await json("/admin/users");
  const stored = await loadProfile(target);
  if (view !== "manage" || managedUser !== target) return;
  const person = recipients.find(item => item.username === target);
  const name = person?.displayName ?? target;
  const self = target === username;
  content.replaceChildren();
  const banner = node("div", null, "manage-banner");
  const who = node("div");
  who.append(node("small", "Managing the app of"), node("strong", name));
  const back = node("a", null, "button");
  back.href = "/admin";
  back.dataset.route = "";
  back.append(icon("back"), document.createTextNode("Admin"));
  banner.append(avatarEditor({user: target, name, onChanged: () => { if (self) void refresh().catch(() => {}); }}), who, back);
  content.append(banner);

  const homeTitle = sectionTitle(`${self ? "Your" : `${name}'s`} Home`, stored.shortcuts.length);
  content.append(homeTitle, node("p", "Changes appear on their phones and browsers right away.", "muted"));
  content.append(homeEditor({
    user: target, tiles: stored.shortcuts, admin: true,
    onSaved: next => {
      homeTitle.querySelector(".count").textContent = String(next.shortcuts.length);
      if (self) void refresh().catch(() => {});
      settingsSlot.replaceChildren(phoneSettings({user: target, stored: next, self, displayName: name}));
    },
  }));
  content.append(sectionTitle("Settings"));
  const settingsSlot = node("div");
  settingsSlot.append(phoneSettings({user: target, stored, self, displayName: name}));
  content.append(settingsSlot);
  content.append(accessPanel({user: target, name, stored, self,
    onSaved: next => settingsSlot.replaceChildren(phoneSettings({user: target, stored: next, self, displayName: name}))}));
}

/* ---------- Command palette (Ctrl+K, or swipe up on the bar) ---------- */
// One search over everything: pages, actions, Home tiles, tasks, chats and
// people. Like browser-daemon's: rows say what they are (badge and icon colour)
// and the matched words are marked. Typing also offers "Add … to Todoist" and
// "Ask Hermes …". Alles for Android has the same palette.
const palTypes = {
  action: {label: "Action", plural: "Actions", slot: "lime", cap: 6},
  page: {label: "Page", plural: "Go to", slot: "sky", cap: 7},
  tile: {label: "Tile", plural: "Home", slot: "sun", cap: 6},
  task: {label: "Task", plural: "Tasks", slot: "coral", cap: 6},
  chat: {label: "Chat", plural: "Chats", slot: "sky", cap: 4},
  person: {label: "Person", plural: "People", slot: "surface", cap: 5},
  media: {label: "TV", plural: "TV", slot: "coral", cap: 6},
};
const pal = {items: [], q: "", scope: "all", active: 0, flat: [], counts: {}, library: null};

// The palette searches the Jellyfin library as you type (debounced).
let libraryTimer;
function searchLibrary(query) {
  clearTimeout(libraryTimer);
  const q = query.trim();
  if (q.length < 2 || !tabInfo("tv") || !online()) return;
  if (pal.library?.q === q) return;
  libraryTimer = setTimeout(async () => {
    try {
      const items = await json(`/tv/library?q=${encodeURIComponent(q)}`);
      pal.library = {q, items};
      if ($("#palette")?.open && pal.q.trim() === q) { palCompute(); palRender(); }
    } catch {}
  }, 250);
}

function paletteItems(query) {
  const items = [];
  const add = (type, item) => items.push({type, sub: "", kw: "", ...item});
  const user = snapshot?.user;
  const trimmed = query.trim();
  if (trimmed && user?.connectors.todoist) {
    add("action", {icon: "plus", title: `Add “${trimmed}” to Todoist`, sub: "Dates and #projects work as in Todoist", always: true,
      run: () => enqueue("task_add", {text: trimmed})});
  }
  if (trimmed && tabInfo("tv") && read(key("tv"), null)?.canRequest) {
    add("action", {icon: "tv", title: `Find “${trimmed}” on TV`, sub: canWrite("tv") ? "Watch it, or request it" : "Search movies and shows", always: true,
      run: () => { tvSearch = {query: trimmed, results: null}; setRoute("/tv"); void run(renderRoute); }});
  }
  if (trimmed && user?.connectors.hermes) {
    add("action", {icon: "sparkle", title: `Ask Hermes “${trimmed}”`, sub: "Starts a new chat", always: true,
      run: () => { composingChat = true; setRoute("/chat"); pendingChatMessage = trimmed; void run(renderRoute); }});
  }
  add("action", {icon: "repeat", title: "Sync now", sub: "Fetch the latest dashboard", kw: "refresh reload update",
    run: () => run(async () => { await refresh(); toast("Up to date"); })});
  if (user?.connectors.homeAssistant && canWrite("home")) add("action", {icon: "bulb", title: "Edit Home", sub: "Arrange sections and tiles", kw: "customize dashboard shortcuts tiles bookmarks",
    run: () => { setRoute("/"); startHomeEdit(); void run(renderRoute); }});
  if (user?.connectors.hermes) add("action", {icon: "chat", title: "New chat", sub: "Start a conversation with Hermes", kw: "hermes message",
    run: () => { composingChat = true; setRoute("/chat"); void run(renderRoute); }});
  add("action", {icon: "bell", title: store.getItem("alles.push") === "enabled" ? "Turn off notifications" : "Turn on notifications",
    sub: "In this browser", kw: "push alerts", run: () => run(toggleNotifications)});
  add("action", {icon: "collapse", title: $("#app").classList.contains("rail-collapsed") ? "Expand the sidebar" : "Compact sidebar", sub: "Wide screens", kw: "rail collapse",
    run: () => setRail(!$("#app").classList.contains("rail-collapsed"))});
  if (installPrompt) add("action", {icon: "plus", title: "Install Alles", sub: "Its own window, works offline", kw: "pwa app", run: install});
  add("action", {icon: "logout", title: "Sign out", sub: user ? `@${user.username}` : "", kw: "log out logout", run: () => run(signOut)});

  const pages = [["/", "home", "Home"], ...tabIds.filter(id => id !== "stash" && tabInfo(id)).map(id => [`/${id}`, tabIcons[id], tabLabels[id]]), ["/settings", "sun", "Settings"]];
  if (user?.admin) pages.push(["/admin", "shield", "Admin"]);
  for (const [path, iconName, title] of pages) {
    add("page", {icon: iconName, title, link: `alles://${path === "/" ? "home" : path.slice(1)}`, sub: path === "/settings" ? "Account, notifications, phones" : `Go to ${title}`,
      run: () => { setRoute(path); void run(renderRoute); }});
  }

  const queued = queuedShortcutIds();
  for (const tile of snapshot?.shortcuts ?? []) {
    const state = tile.state?.state ? [tile.state.state, tile.state.unit].filter(Boolean).join(" ") : "";
    add("tile", {icon: tile.icon, slot: tile.color, title: tile.title, sub: [tile.subtitle, state].filter(Boolean).join(" · ") || "Run this tile",
      kw: `${tile.action?.entity_id ?? ""} run ${tile.pinned ? "pinned quick" : ""}`, pinned: tile.pinned, queued: queued.has(tile.id),
      run: async () => { if (await askTile(tile)) enqueue("run_shortcut", {shortcutId: tile.id}); }});
  }

  if (trimmed && pal.library?.q === trimmed) {
    for (const item of pal.library.items) {
      const kind = {movie: "Movie", series: "Show", episode: "Episode"}[item.kind] ?? "Video";
      add("media", {icon: item.kind === "series" ? "tv" : "film", art: item.poster ?? item.thumb, always: true,
        title: item.title, link: `alles://tv/items/${item.seriesId ?? item.id}`, sub: [item.subtitle, kind, item.progress ? `${Math.round(item.progress * 100)}% watched` : ""].filter(Boolean).join(" · "),
        run: () => playable(item) ? void run(() => playItem(item)) : openExternal(item.url),
        alt: {label: "open in Jellyfin", run: () => openExternal(item.url)}});
    }
  }

  const closing = queuedTaskIds();
  for (const task of [...(snapshot?.tasks ?? []), ...(snapshot?.groceries ?? [])]) {
    if (closing.has(task.id)) continue;
    add("task", {icon: "tasks", title: task.content, link: `alles://tasks/${task.id}`, sub: [dueLabel(task.due), ...(task.labels ?? []).map(label => `@${label}`), task.commentCount ? `${task.commentCount} comments` : ""].filter(Boolean).join(" · "),
      kw: task.description ?? "", priority: task.priority, overdue: isOverdue(task),
      run: () => { setRoute(`/tasks/${task.id}`); void run(renderRoute); },
      alt: {label: "complete", run: () => { enqueue("task_close", {taskId: task.id}); }}});
  }

  for (const chat of read(key("conversations"), []).slice(0, 30)) {
    add("chat", {icon: "chat", title: chat.title || "Untitled", link: `alles://chat/${chat.id}`, sub: `Hermes · ${shortDate(chat.updatedAt)}`,
      run: () => { setRoute(`/chat/${chat.id}`); void run(renderRoute); }});
  }

  const people = new Map();
  for (const person of snapshot?.briefing.people ?? []) people.set(person.name, {name: person.name, avatar: person.avatar, home: person.home});
  if (user?.admin) {
    for (const recipient of recipients) {
      const known = [...people.values()].find(person => recipient.displayName.startsWith(person.name));
      add("person", {face: recipient.avatar, title: recipient.displayName, sub: known ? (known.home ? "Home · Manage their app" : "Away · Manage their app") : "Manage their app",
        kw: `${recipient.username} admin manage location notify`,
        run: () => { setRoute(`/manage/${encodeURIComponent(recipient.username)}`); void run(renderRoute); },
        alt: {label: "ask for location", run: () => run(async () => {
          await api("/admin/device", {method: "POST", body: {recipient: recipient.username, property: "location"}});
          toast(`Location requested from ${recipient.displayName}`, "info");
        })}});
      if (known) people.delete(known.name);
    }
  }
  for (const person of people.values()) {
    add("person", {face: person.avatar, title: person.name, sub: person.home ? "At home" : "Away", run: () => { setRoute("/"); void run(renderRoute); }});
  }
  return items;
}

// Every word must appear; titles that start with the words rank first.
function palCompute() {
  const words = pal.q.toLowerCase().split(/\s+/).filter(Boolean);
  pal.items = paletteItems(pal.q).filter(item => !pal.linkTarget || item.link);
  const scored = [];
  for (const item of pal.items) {
    if (item.always) { scored.push({item, score: 1000}); continue; }
    const title = item.title.toLowerCase();
    const hay = `${title} ${item.sub.toLowerCase()} ${item.kw.toLowerCase()} ${palTypes[item.type].label.toLowerCase()}`;
    if (!words.every(word => hay.includes(word))) continue;
    let score = 0;
    for (const word of words) {
      if (title.startsWith(word)) score += 30;
      else if (title.includes(` ${word}`)) score += 20;
      else if (title.includes(word)) score += 10;
    }
    if (item.pinned) score += 2;
    if (item.overdue) score += 1;
    scored.push({item, score});
  }
  pal.counts = {};
  for (const {item} of scored) pal.counts[item.type] = (pal.counts[item.type] ?? 0) + 1;
  const visible = scored.filter(({item}) => pal.scope === "all" || item.type === pal.scope);
  // Empty: your things first. Typing: the typed actions ("Add …", "Ask …") lead.
  const order = words.length ? ["media", "action", "tile", "task", "chat", "person", "page"] : ["tile", "task", "page", "chat", "person", "action"];
  pal.groups = order.map(type => {
    const rows = visible.filter(({item}) => item.type === type);
    if (words.length) rows.sort((a, b) => b.score - a.score);
    const cap = pal.scope === "all" ? (words.length ? palTypes[type].cap : Math.min(palTypes[type].cap, type === "action" ? 4 : 5)) : 200;
    return {type, rows: rows.slice(0, cap).map(({item}) => item), more: rows.length - Math.min(rows.length, cap)};
  }).filter(group => group.rows.length);
  pal.flat = pal.groups.flatMap(group => group.rows);
  pal.words = words;
  pal.active = 0;
}

function marked(text, words) {
  const span = node("span");
  if (!words.length || !text) { span.textContent = text ?? ""; return span; }
  const pattern = new RegExp(`(${words.map(word => word.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")).join("|")})`, "gi");
  for (const part of text.split(pattern)) {
    if (!part) continue;
    span.append(words.some(word => part.toLowerCase() === word) ? node("mark", part) : document.createTextNode(part));
  }
  return span;
}

function palRender() {
  const scopes = $("#pal-scopes");
  scopes.replaceChildren();
  const total = Object.values(pal.counts).reduce((sum, count) => sum + count, 0);
  for (const [scope, label, count] of [["all", "All", total], ...Object.entries(palTypes).map(([type, meta]) => [type, meta.plural, pal.counts[type] ?? 0])]) {
    const chip = node("button", null, "pal-scope");
    chip.type = "button";
    chip.dataset.scope = scope;
    if (scope !== "all") chip.dataset.slot = palTypes[scope].slot;
    chip.classList.toggle("on", pal.scope === scope);
    chip.classList.toggle("none", !count);
    chip.append(document.createTextNode(label), node("b", String(count)));
    chip.onclick = () => { pal.scope = scope; palCompute(); palRender(); $("#pal-input").focus(); };
    scopes.append(chip);
  }
  const list = $("#pal-list");
  list.replaceChildren();
  let index = 0;
  for (const group of pal.groups) {
    const heading = node("div", null, "pal-group");
    heading.dataset.slot = palTypes[group.type].slot;
    heading.append(document.createTextNode(palTypes[group.type].plural));
    if (group.more > 0) {
      const more = node("button", `+${group.more} more`, "pal-more");
      more.type = "button";
      more.onclick = () => { pal.scope = group.type; palCompute(); palRender(); $("#pal-input").focus(); };
      heading.append(more);
    }
    list.append(heading);
    for (const item of group.rows) {
      const row = node("div", null, "pal-row");
      row.id = `pal-${index}`;
      row.dataset.index = index;
      row.setAttribute("role", "option");
      row.setAttribute("aria-selected", String(index === pal.active));
      const tile = node("span", null, "pal-icon");
      tile.dataset.slot = item.slot ?? palTypes[item.type].slot;
      if (item.type === "task") tile.dataset.priority = item.priority;
      if (item.type === "person") tile.append(face(node("span", null, "face"), item.title, item.face));
      else if (item.art) { tile.classList.add("has-art"); tile.append(artwork(item.art, "pal-art", item.title)); }
      else tile.append(icon(item.icon));
      const main = node("span", null, "pal-main");
      main.append(marked(item.title, pal.words));
      main.firstChild.className = "pal-title";
      if (item.sub) { const sub = marked(item.sub, pal.words); sub.className = "pal-sub"; main.append(sub); }
      const badge = node("span", item.queued ? "queued" : item.overdue ? "overdue" : palTypes[item.type].label, "pal-badge");
      badge.dataset.slot = item.overdue ? "coral" : tile.dataset.slot;
      row.append(tile, main, badge);
      list.append(row);
      index += 1;
    }
  }
  if (!pal.flat.length) {
    const none = node("div", null, "pal-empty");
    none.append(node("strong", `Nothing matches “${pal.q.trim()}”`), node("span", pal.scope === "all" ? "Try fewer or shorter words." : "Try the All filter."));
    list.append(none);
  }
  list.scrollTop = 0;
  palFoot();
}
function palFoot() {
  const item = pal.flat[pal.active];
  $("#pal-alt").hidden = !!pal.linkTarget || !item?.alt;
  if (item?.alt) $("#pal-alt-label").textContent = item.alt.label;
  $("#pal-input").setAttribute("aria-activedescendant", item ? `pal-${pal.active}` : "");
}
function palSetActive(index, scroll = true) {
  if (!pal.flat.length) return;
  pal.active = (index + pal.flat.length) % pal.flat.length;
  for (const row of document.querySelectorAll("#pal-list .pal-row")) row.setAttribute("aria-selected", String(Number(row.dataset.index) === pal.active));
  if (scroll) document.getElementById(`pal-${pal.active}`)?.scrollIntoView({block: "nearest"});
  palFoot();
}
function palRun(item, alt = false) {
  if (!item) return;
  const chooseLink = pal.linkTarget;
  if (chooseLink) {
    $("#palette").close();
    chooseLink(item.link);
    return;
  }
  const action = alt ? item.alt?.run : item.run;
  if (!action) return;
  $("#palette").close();
  setTimeout(() => void action(), 0);
}
function openPalette(chooseLink = null) {
  if (!token || $("#app").hidden) return;
  const dialog = $("#palette");
  if (dialog.open) return;
  document.querySelector("dialog.sheet[open]")?.close();
  $("#account-menu").hidePopover?.();
  pal.linkTarget = chooseLink;
  dialog.setAttribute("aria-label", chooseLink ? "Choose Alles page" : "Search everything");
  const input = $("#pal-input");
  input.setAttribute("aria-label", chooseLink ? "Search Alles destinations" : "Search everything");
  const enterLabel = $("#pal-enter-label");
  if (enterLabel) enterLabel.textContent = chooseLink ? "select" : "open";
  pal.q = "";
  pal.scope = "all";
  input.value = "";
  palCompute();
  palRender();
  dialog.showModal();
  $("#pal-input").focus();
  // Admins get people from the server; refresh them in the background.
  if (snapshot?.user.admin && !recipients.length && online()) {
    void json("/admin/users").then(list => { recipients = list; if (dialog.open) { palCompute(); palRender(); } }).catch(() => {});
  }
}
function setUpPalette() {
  const dialog = $("#palette");
  const input = $("#pal-input");
  input.addEventListener("input", () => { pal.q = input.value; palCompute(); palRender(); searchLibrary(pal.q); });
  input.addEventListener("keydown", event => {
    if (event.isComposing) return;
    const ctrl = event.ctrlKey && !event.metaKey && !event.altKey;
    if (event.key === "ArrowDown" || (ctrl && (event.key === "n" || event.key === "j"))) { event.preventDefault(); palSetActive(pal.active + 1); }
    else if (event.key === "ArrowUp" || (ctrl && event.key === "p")) { event.preventDefault(); palSetActive(pal.active - 1); }
    else if (event.key === "PageDown") { event.preventDefault(); palSetActive(Math.min(pal.active + 6, pal.flat.length - 1)); }
    else if (event.key === "PageUp") { event.preventDefault(); palSetActive(Math.max(pal.active - 6, 0)); }
    else if (event.key === "Enter") { event.preventDefault(); palRun(pal.flat[pal.active], event.shiftKey); }
    else if (event.key === "Tab") {
      event.preventDefault();
      const order = ["all", ...Object.keys(palTypes).filter(type => pal.counts[type])];
      pal.scope = order[(Math.max(0, order.indexOf(pal.scope)) + (event.shiftKey ? -1 : 1) + order.length) % order.length];
      palCompute();
      palRender();
    }
  });
  $("#pal-list").addEventListener("click", event => {
    const row = event.target.closest(".pal-row");
    if (row) palRun(pal.flat[Number(row.dataset.index)], event.shiftKey);
  });
  $("#pal-list").addEventListener("mousemove", event => {
    const row = event.target.closest(".pal-row");
    if (row && Number(row.dataset.index) !== pal.active) palSetActive(Number(row.dataset.index), false);
  });
  dialog.addEventListener("click", event => { if (event.target === dialog) dialog.close(); });
  dialog.addEventListener("close", () => { if (!dialog.open) pal.linkTarget = null; });
  $("#search").onclick = () => openPalette();
  // Ctrl+K / Cmd+K from anywhere, also while typing.
  window.addEventListener("keydown", event => {
    if (!(event.ctrlKey || event.metaKey) || event.altKey || event.shiftKey || event.key.toLowerCase() !== "k") return;
    event.preventDefault();
    event.stopPropagation();
    if (dialog.open) dialog.close(); else openPalette();
  }, true);
  // Phones: swipe up on the bottom bar opens it (a tap on a tab still works).
  const bar = $(".rail");
  let gesture = null;
  bar.addEventListener("touchstart", event => {
    const phone = getComputedStyle(bar).position === "fixed";
    gesture = phone && event.touches.length === 1 ? {x: event.touches[0].clientX, y: event.touches[0].clientY} : null;
  }, {passive: true});
  bar.addEventListener("touchmove", event => {
    if (!gesture) return;
    const dy = gesture.y - event.touches[0].clientY;
    const dx = Math.abs(event.touches[0].clientX - gesture.x);
    if (dx > 40 + Math.max(0, dy) * 0.6 || dy < -20) { gesture = null; return; }
    if (dy > 20 && event.cancelable) event.preventDefault();
    if (dy > 48) { gesture = null; navigator.vibrate?.(8); openPalette(); }
  }, {passive: false});
  bar.addEventListener("touchend", () => { gesture = null; }, {passive: true});
  // Phones: pull the palette down to close it.
  const card = dialog.querySelector(".pal");
  const list = $("#pal-list");
  let start = null;
  let pulled = 0;
  card.addEventListener("touchstart", event => {
    start = matchMedia("(max-width: 860px)").matches && event.touches.length === 1 && (!list.contains(event.target) || list.scrollTop <= 0)
      ? event.touches[0].clientY : null;
    pulled = 0;
  }, {passive: true});
  card.addEventListener("touchmove", event => {
    if (start === null) return;
    pulled = event.touches[0].clientY - start;
    card.style.transform = pulled > 0 ? `translateY(${pulled}px)` : "";
  }, {passive: true});
  const finish = () => {
    if (start === null) return;
    start = null;
    card.style.transform = "";
    if (pulled > 80) dialog.close();
  };
  card.addEventListener("touchend", finish, {passive: true});
  card.addEventListener("touchcancel", () => { pulled = 0; finish(); }, {passive: true});
}

/* ---------- Context menus (right-click, or long-press on touch) ---------- */
// Items: {label, icon, run, danger, checked, disabled} or "-" for a divider.
// Alles for Android shows the same menus on a long-press.
function contextMenu(x, y, items, title, {container = document.body, above = false} = {}) {
  closeContextMenu();
  const menu = node("div", null, "ctx");
  // Manual, not "auto": the mouse-up of the right-click (or the finger lifting
  // after a long-press) would count as a click outside and close it at once.
  menu.setAttribute("popover", "manual");
  menu.setAttribute("role", "menu");
  if (title) menu.append(node("div", title, "ctx-title"));
  for (const item of items.filter(Boolean)) {
    if (item === "-") { menu.append(node("div", null, "ctx-sep")); continue; }
    const entry = node("button", null, `ctx-item${item.danger ? " danger" : ""}`);
    entry.type = "button";
    entry.setAttribute("role", item.checked == null ? "menuitem" : "menuitemradio");
    if (item.checked != null) entry.setAttribute("aria-checked", String(item.checked));
    entry.disabled = !!item.disabled;
    entry.append(icon(item.checked ? "check" : item.icon ?? "bolt"), node("span", item.label));
    entry.onclick = () => { closeContextMenu(); void run(async () => item.run()); };
    menu.append(entry);
  }
  menu.addEventListener("keydown", event => {
    if (event.key === "Escape") { event.preventDefault(); closeContextMenu(); return; }
    const entries = [...menu.querySelectorAll(".ctx-item:not(:disabled)")];
    const at = entries.indexOf(document.activeElement);
    if (event.key === "ArrowDown") { event.preventDefault(); entries[(at + 1) % entries.length]?.focus(); }
    if (event.key === "ArrowUp") { event.preventDefault(); entries[(at - 1 + entries.length) % entries.length]?.focus(); }
  });
  container.append(menu);
  menu.showPopover();
  const box = menu.getBoundingClientRect();
  menu.style.left = `${Math.max(8, Math.min(x, innerWidth - box.width - 8))}px`;
  menu.style.top = `${Math.max(8, Math.min(above ? y - box.height : y, innerHeight - box.height - 8))}px`;
  menu.querySelector(".ctx-item:not(:disabled)")?.focus({preventScroll: true});
  // Close on the next press outside it, and when the page moves on.
  const outside = event => { if (!menu.contains(event.target)) closeContextMenu(); };
  const close = () => closeContextMenu();
  const escape = event => { if (event.key === "Escape") { event.preventDefault(); event.stopPropagation(); closeContextMenu(); } };
  setTimeout(() => {
    if (!menu.isConnected) return;
    document.addEventListener("pointerdown", outside, true);
    document.addEventListener("keydown", escape, true);
    window.addEventListener("blur", close);
    window.addEventListener("resize", close);
    window.addEventListener("scroll", close, true);
  }, 0);
  menu.cleanup = () => {
    document.removeEventListener("pointerdown", outside, true);
    document.removeEventListener("keydown", escape, true);
    window.removeEventListener("blur", close);
    window.removeEventListener("resize", close);
    window.removeEventListener("scroll", close, true);
  };
}
function closeContextMenu() {
  const menu = document.querySelector(".ctx");
  if (!menu) return;
  menu.cleanup?.();
  try { menu.hidePopover(); } catch {}
  menu.remove();
}
/** Right-click and long-press on `element` open the menu `items()` builds. */
function attachMenu(element, items, title, touchHold = true) {
  element.classList.add("has-menu");
  element.addEventListener("contextmenu", event => {
    event.preventDefault();
    contextMenu(event.clientX, event.clientY, items(), typeof title === "function" ? title() : title);
  });
  if (!touchHold) return;
  let timer = null;
  let origin = null;
  let fired = false;
  element.addEventListener("pointerdown", event => {
    if (event.pointerType !== "touch") return;
    fired = false;
    origin = {x: event.clientX, y: event.clientY};
    timer = setTimeout(() => {
      fired = true;
      navigator.vibrate?.(12);
      contextMenu(origin.x, origin.y, items(), typeof title === "function" ? title() : title);
    }, 480);
  });
  const cancel = () => { clearTimeout(timer); timer = null; };
  element.addEventListener("pointermove", event => {
    if (timer && origin && Math.hypot(event.clientX - origin.x, event.clientY - origin.y) > 10) cancel();
  });
  element.addEventListener("pointerup", cancel);
  element.addEventListener("pointercancel", cancel);
  // The tap that ends a long-press must not also run the element.
  element.addEventListener("click", event => {
    if (fired) { event.preventDefault(); event.stopImmediatePropagation(); fired = false; }
  }, true);
}

// Change your own Home tiles from a menu (the editor's rules apply).
async function saveOwnTiles(change, message) {
  profileVersions.set(username, snapshot.profileVersion);
  const tiles = snapshot.shortcuts.map(bareTile);
  try {
    await saveProfile(username, {shortcuts: change(tiles)});
  } finally {
    await refresh().catch(() => {});
  }
  if (message) toast(message);
}
function taskMenu(task, grocery) {
  const connected = online();
  const patch = changes => run(async () => {
    await json(`/tasks/${encodeURIComponent(task.id)}`, {method: "PATCH", body: changes});
    await refresh().catch(() => {});
    toast("Task saved");
  });
  const peers = grocery?.group.tasks.filter(item => !item.parentId) ?? [];
  const index = peers.findIndex(item => item.id === task.id);
  const placement = grocery ? [
    {label: "Move up", icon: "grip", disabled: index <= 0,
      run: () => groceryPlace(task.id, grocery.group.id, peers[index - 1].id)},
    {label: "Move down", icon: "grip", disabled: index < 0 || index >= peers.length - 1,
      run: () => groceryPlace(task.id, grocery.group.id, peers[index + 2]?.id)},
    ...grocery.groups.filter(group => group.id !== grocery.group.id).map(group =>
      ({label: `Move to ${group.name}`, icon: "grip", run: () => groceryPlace(task.id, group.id)})),
    "-",
  ] : [];
  return [
    {label: "Open", icon: "tasks", run: () => { setRoute(`/tasks/${task.id}`); void taskSheet(task.id); }},
    {label: "Complete", icon: "check", run: () => enqueue("task_close", {taskId: task.id})},
    "-",
    ...placement,
    ...priorityLabels.map(([value, label]) => ({label: `Priority ${label}`, icon: "alert", checked: task.priority === value,
      disabled: !connected, run: () => patch({priority: value})})),
    "-",
    {label: "Due today", icon: "clock", disabled: !connected, run: () => patch({dueString: "today"})},
    {label: "Due tomorrow", icon: "clock", disabled: !connected, run: () => patch({dueString: "tomorrow"})},
    {label: "Remove due date", icon: "clock", disabled: !connected || !task.due, run: () => patch({dueString: "no date"})},
    "-",
    {label: "Open in Todoist", icon: "send", run: () => window.open(`https://app.todoist.com/app/task/${task.id}`, "_blank", "noopener")},
  ];
}
function chatMenu(item) {
  const connected = online();
  return [
    {label: "Open", icon: "chat", run: () => { composingChat = false; setRoute(`/chat/${item.id}`); void run(renderRoute); }},
    {label: item.archived ? "Unarchive" : "Archive", icon: "archive", disabled: !connected, run: async () => {
      await api(`/chat/conversations/${encodeURIComponent(item.id)}/archive`, {method: "POST", body: {archived: !item.archived}});
      toast(item.archived ? "Conversation unarchived" : "Conversation archived");
      if (conversation === item.id && !item.archived) setRoute("/chat");
      await renderChat();
    }},
    "-",
    {label: "Delete", icon: "trash", danger: true, disabled: !connected, run: async () => {
      if (!await confirmDialog("Delete this conversation?", "Hermes forgets it on every device. This cannot be undone.", "Delete")) return;
      await api(`/chat/conversations/${encodeURIComponent(item.id)}`, {method: "DELETE"});
      removeCached(`chat.${item.id}`);
      if (conversation === item.id) setRoute("/chat", true);
      toast("Conversation deleted");
      await renderChat();
    }},
  ];
}
function personMenu(person) {
  const recipient = recipients.find(item => item.displayName.startsWith(person.name));
  if (!snapshot.user.admin || !recipient) return [{label: person.home ? "At home" : "Away", icon: "home", disabled: true, run: () => {}}];
  return [
    {label: "Manage their app", icon: "users", run: () => { setRoute(`/manage/${encodeURIComponent(recipient.username)}`); void run(renderRoute); }},
    {label: "Ask for their location", icon: "pin", disabled: !online(), run: async () => {
      await api("/admin/device", {method: "POST", body: {recipient: recipient.username, property: "location"}});
      toast(`Location requested from ${recipient.displayName}`, "info");
    }},
  ];
}

/* ---------- Installed app (PWA) ---------- */
let installPrompt = null;
window.addEventListener("beforeinstallprompt", event => {
  event.preventDefault();
  installPrompt = event;
  if (view === "settings") render();
});
window.addEventListener("appinstalled", () => { installPrompt = null; toast("Alles is installed"); });
const installed = () => matchMedia("(display-mode: standalone)").matches || navigator.standalone === true;
const isIos = () => /iphone|ipad|ipod/i.test(navigator.userAgent);
async function install() {
  if (!installPrompt) return;
  installPrompt.prompt();
  await installPrompt.userChoice.catch(() => null);
  installPrompt = null;
  render();
}
// A new version waits until every tab closes; offer to switch right away.
void worker?.then(registration => {
  if (!registration) return;
  const offer = waiting => {
    if (!waiting || !navigator.serviceWorker.controller) return;
    toast("A new version of Alles is ready.", "info", [{id: "reload", title: "Reload", command: "update_app"}]);
  };
  offer(registration.waiting);
  registration.addEventListener("updatefound", () => {
    const next = registration.installing;
    next?.addEventListener("statechange", () => { if (next.state === "installed") offer(next); });
  });
  // Installed apps stay open for days: look for a new version now and then.
  setInterval(() => registration.update().catch(() => {}), 60 * 60 * 1000);
});
let reloading = false;
// Only a replaced worker means new code; the first install just takes over.
const hadController = !!navigator.serviceWorker?.controller;
navigator.serviceWorker?.addEventListener("controllerchange", () => {
  if (reloading || !hadController) return;
  reloading = true;
  location.reload();
});
const offlineNotice = (title = navigator.onLine ? "Can't reach Alles right now." : "You're offline.") =>
  empty("cloud", title, "This page needs a connection. Your dashboard, tasks and chats still work from the saved copy.");

/* ---------- Notification buttons ---------- */
// The same commands as Alles for Android (push/NotificationActions.kt).
// Keep this mapping in step with sw.js, where a notification can open a fresh tab.
function notificationAppPath(url) {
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

async function runCommand(command, args = {}) {
  if (command === "update_app") {
    const registration = await navigator.serviceWorker?.getRegistration();
    await registration?.update().catch(() => {});
    toast("Updating Alles…", "info");
    if (registration?.waiting) registration.waiting.postMessage("skip-waiting");
    else setTimeout(() => location.reload(), 600);
  } else if (command === "open_url") {
    const url = args.url ?? "";
    const path = notificationAppPath(url);
    if (path === "/?action=update_app") return runCommand("update_app");
    if (path) { setRoute(path); void run(renderRoute); }
    else if (url.startsWith("https://")) window.open(url, "_blank", "noopener");
  } else if (command === "run_shortcut" && args.shortcutId) {
    enqueue("run_shortcut", {shortcutId: args.shortcutId});
  } else if (command === "complete_task" && args.taskId) {
    enqueue("task_close", {taskId: args.taskId});
  } else if (command === "undo_task") {
    undoTask(args.id);
  }
}
/** A command from a notification button (sw.js opens `/?action=...`). */
function runPendingCommand() {
  if (impersonation) return;
  const query = new URLSearchParams(location.search);
  const command = query.get("action");
  if (!command) return;
  query.delete("action");
  const args = Object.fromEntries(query);
  history.replaceState(null, "", location.pathname);
  void run(() => runCommand(command, args));
}

/* ---------- Push notifications ---------- */
async function toggleNotifications() {
  if (impersonation) { toast("Notifications are unavailable while impersonating.", "info"); return; }
  if (!worker || !window.PushManager || !window.Notification) throw new Error("This browser does not support Web Push.");
  const registration = await worker;
  if (!registration) throw new Error("Notifications could not start.");
  const active = await navigator.serviceWorker.ready;
  const existing = await active.pushManager.getSubscription();
  if (existing && store.getItem("alles.push") === "enabled") {
    await api("/push/subscriptions", {method: "DELETE"});
    await existing.unsubscribe();
    store.removeItem("alles.push");
    toast("Notifications turned off", "info");
    return;
  }
  if (await Notification.requestPermission() !== "granted") throw new Error("Allow notifications for this site in your browser settings.");
  const {publicKey} = await json("/push/vapid");
  const applicationServerKey = Uint8Array.from(atob(publicKey.replace(/-/g, "+").replace(/_/g, "/")), char => char.charCodeAt(0));
  const subscription = existing ?? await active.pushManager.subscribe({userVisibleOnly: true, applicationServerKey});
  const {endpoint, keys} = subscription.toJSON();
  await api("/push/subscriptions", {method: "POST", body: {endpoint, ...keys}});
  store.setItem("alles.push", "enabled");
  toast("Notifications turned on");
}

/* ---------- Live events ---------- */
// Every watched entity sends home_state: refresh at once, then at most every
// five seconds, with one more at the end for what came meanwhile.
let homeStateTimer;
let homeStateAgain = false;
function refreshHomeState() {
  if (homeStateTimer) { homeStateAgain = true; return; }
  homeStateTimer = setTimeout(() => {
    homeStateTimer = undefined;
    if (homeStateAgain) { homeStateAgain = false; refreshHomeState(); }
  }, 5000);
  if (token) void refresh().catch(() => {});
}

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
        if (event.type === "notification" && event.url !== "alles://location") {
          toast(event.body ? `${event.title}: ${event.body}` : event.title, "info", event.actions, {...event.options, url: event.url});
        }
        if (event.type === "snapshot_changed") await refresh();
        if (event.type === "home_state") refreshHomeState();
        if (!event.type || event.reason === "device_requests" || event.reason === "lagged") await refreshRequests();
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
async function signOut() {
  if (impersonation) return stopImpersonating();
  await api("/auth/logout", {method: "POST"});
  if (store.getItem("alles.push") === "enabled") {
    void worker?.then(registration => registration?.pushManager.getSubscription())
      .then(subscription => subscription?.unsubscribe()).catch(() => {});
  }
  store.removeItem("alles.push");
  forgetAccount();
}
$("#logout").replaceChildren(icon("logout"), document.createTextNode("Sign out"));
$("#logout").onclick = () => run(signOut, $("#logout"));
$("#menu-settings").prepend(icon("sun"));
for (const item of document.querySelectorAll("#account-menu a")) item.addEventListener("click", () => $("#account-menu").hidePopover?.());
decorateNav();
setUpPalette();
$("#search").prepend(icon("search"));

/* ---------- Collapsible sidebar (wide screens) ---------- */
/* The chat list on wide screens folds away for a wider thread; remembered per browser. */
const chatListKey = "alles.chatList";
function chatListCollapsed() {
  try { return store.getItem(chatListKey) === "collapsed"; } catch { return false; }
}
/** Fold the chat list to a slim rail (expand + New chat) or open it again. */
function setChatList(panel, collapsed) {
  panel.classList.toggle("list-collapsed", collapsed);
  try { store.setItem(chatListKey, collapsed ? "collapsed" : "expanded"); } catch {}
  labelChatListToggle(panel);
}
function labelChatListToggle(panel) {
  const toggle = panel.querySelector(".chat-list-toggle");
  if (!toggle) return;
  const label = panel.classList.contains("list-collapsed") ? "Show chats" : "Hide chats";
  toggle.setAttribute("aria-label", label);
  toggle.title = label;
}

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
  if (view === "admin" && snapshot?.user.admin && !online()) {
    renderedView = view;
    markNav();
    $("#view").replaceChildren(node("h1", "Admin", "page-title"), offlineNotice());
    return;
  }
  if (view === "admin" && snapshot?.user.admin) {
    const data = await Promise.all([json("/admin/users"), json("/admin/device")]);
    if (!token || view !== "admin") return;
    [recipients, sentDevices] = data;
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
  if (navSlid) { navSlid = false; return; }
  if (link.closest("#navigation") && tripleTap(link)) return;
  openLink(link);
});

let navTaps = {id: null, count: 0, at: 0};
// TV three times: show Stash for now; Stash three times: hide it again.
function tripleTap(link) {
  const id = link.dataset.view, now = performance.now();
  navTaps = id === navTaps.id && now - navTaps.at < 450 ? {id, count: navTaps.count + 1, at: now} : {id, count: 1, at: now};
  if (navTaps.count < 3) return false;
  navTaps.count = 0;
  const go = target => { markNav(); openLink($(`#navigation a[data-view="${target}"]`)); return true; };
  if (id === "tv" && tabInfo("stash") && !stashPeek) { stashPeek = true; return go("stash"); }
  if (id === "stash" && stashPeek) { stashPeek = false; return go("tv"); }
  return false;
}

/* Long-press a tab, then drag it to its new place (bottom bar or sidebar). */
let navReordering = false;
{
  const nav = $("#navigation");
  const bottomBar = matchMedia("(max-width: 860px)");
  nav.addEventListener("contextmenu", event => { if (event.target.closest("a[data-view]")) event.preventDefault(); });
  nav.addEventListener("dragstart", event => event.preventDefault());
  nav.addEventListener("pointerdown", event => {
    const link = event.target.closest("a[data-view]");
    if (!link || !event.isPrimary || event.button !== 0) return;
    const origin = {x: event.clientX, y: event.clientY};
    const listeners = new AbortController();
    const options = {signal: listeners.signal};
    let dragging = false;
    const timer = setTimeout(() => {
      dragging = navReordering = true;
      link.classList.add("nav-dragging");
      navigator.vibrate?.(15);
    }, 500);
    addEventListener("pointermove", move => {
      if (move.pointerId !== event.pointerId) return;
      if (!dragging) {
        if (Math.hypot(move.clientX - origin.x, move.clientY - origin.y) > 8) { clearTimeout(timer); listeners.abort(); }
        return;
      }
      move.preventDefault();
      const across = bottomBar.matches;
      const at = across ? move.clientX : move.clientY;
      const others = [...nav.querySelectorAll("a[data-view]")].filter(tab => !tab.hidden && tab !== link && tab.dataset.view !== "admin");
      const next = others.find(tab => {
        const box = tab.getBoundingClientRect();
        return at < (across ? box.left + box.width / 2 : box.top + box.height / 2);
      }) ?? nav.querySelector('a[data-view="admin"]');
      if (next !== link.nextElementSibling) {
        nav.insertBefore(link, next);
        navigator.vibrate?.(5);
        placeIndicator(true);
      }
    }, options);
    const end = up => {
      if (up.pointerId !== event.pointerId) return;
      clearTimeout(timer);
      listeners.abort();
      if (!dragging) return;
      link.classList.remove("nav-dragging");
      // The click that follows the lift is not a tap on a tab.
      navSlid = true;
      setTimeout(() => { navSlid = false; navReordering = false; }, 0);
      void saveTabOrder();
    };
    addEventListener("pointerup", end, options);
    addEventListener("pointercancel", end, options);
  });
}
async function saveTabOrder() {
  const ids = [...$("#navigation").querySelectorAll("a[data-view]")].map(link => link.dataset.view).filter(id => id !== "admin");
  const before = (snapshot?.tabs ?? []).map(tab => tab.id === "home" ? "today" : tab.id).filter(id => ids.includes(id));
  if (ids.filter(id => before.includes(id)).join() === before.join()) return;
  draggedTabOrder = ids;
  await run(async () => {
    try {
      await saveProfile(username, {tabOrder: ids.map(id => id === "today" ? "home" : id)});
      await refresh(false);
    } finally {
      draggedTabOrder = null;
      markNav();
    }
  });
}

function openLink(link) {
  $("#app").classList.remove("nav-away");
  const path = new URL(link.href).pathname;
  if (path === location.pathname && view !== "chat") return;
  composingChat = false;
  homeEdit = null;
  pageEdit = null;
  setRoute(path);
  void run(renderRoute);
}

/* On phones the tab bar steps aside while the page scrolls down and comes
   back on the way up, near the top or on another tab. Chat keeps it. */
{
  const bottomBar = matchMedia("(max-width: 860px)");
  let last = scrollY;
  addEventListener("scroll", () => {
    const y = scrollY, delta = y - last;
    if (Math.abs(delta) < 6) return;
    last = y;
    const hide = bottomBar.matches && view !== "chat" && delta > 0 && y > 80;
    $("#app").classList.toggle("nav-away", hide);
  }, {passive: true});
}

/* A quick switcher: slide along the bottom bar and each half tab (at most
   48px) switches to the next tab at once; a short flick switches one. */
let navSlid = false;
{
  const nav = $("#navigation");
  const bottomBar = matchMedia("(max-width: 860px)");
  nav.addEventListener("pointerdown", event => {
    if (!bottomBar.matches || !event.isPrimary || event.button !== 0) return;
    const tabs = [...nav.querySelectorAll("a[data-view]")].filter(tab => !tab.hidden);
    const start = Math.max(0, tabs.findIndex(tab => tab.getAttribute("aria-current") === "page"));
    const step = Math.min(48, nav.getBoundingClientRect().width / Math.max(1, tabs.length) / 2);
    const origin = {x: event.clientX, y: event.clientY};
    let shown = 0, sliding = false;
    const listeners = new AbortController();
    const options = {signal: listeners.signal};
    const go = steps => {
      const target = tabs[Math.min(tabs.length - 1, Math.max(0, start + steps))];
      shown = steps;
      if (target.getAttribute("aria-current") !== "page") openLink(target);
    };
    addEventListener("pointermove", move => {
      if (move.pointerId !== event.pointerId) return;
      if (navReordering) { sliding = false; return; }
      const dx = move.clientX - origin.x;
      if (!sliding && Math.abs(dx) > 8 && Math.abs(dx) > Math.abs(move.clientY - origin.y)) sliding = true;
      if (!sliding) return;
      const steps = Math.trunc(dx / step);
      if (steps !== shown) go(steps);
    }, options);
    const end = up => {
      if (up.pointerId !== event.pointerId) return;
      listeners.abort();
      if (!sliding) return;
      const dx = up.clientX - origin.x;
      if (shown === 0 && up.type === "pointerup" && Math.abs(dx) > 20) go(dx > 0 ? 1 : -1);
      // The click that follows the lift is not a tap on a tab.
      navSlid = true;
      setTimeout(() => { navSlid = false; }, 0);
    };
    addEventListener("pointerup", end, options);
    addEventListener("pointercancel", end, options);
  });
}

window.addEventListener("popstate", () => {
  const route = readRoute(location.pathname);
  homeEdit = null;
  pageEdit = null;
  view = route.view;
  conversation = route.conversation;
  managedUser = route.managed;
  openTaskId = route.task;
  composingChat = false;
  void run(renderRoute);
});
let outageNoticeShown = false;
function reconnected() {
  if (online()) outageNoticeShown = false;
  updateSync();
  void flush();
  void run(refreshRequests);
  void refresh().catch(() => {});
  if (["admin", "manage", "settings", "today"].includes(view)) void run(renderRoute);
}
function disconnected(message) {
  updateSync();
  if (!outageNoticeShown) {
    outageNoticeShown = true;
    toast(message, "info");
  }
  if (["admin", "manage", "today"].includes(view) && !homeEdit) void run(renderRoute);
}
// While the server is unreachable, probe it with a growing pause (2 s to 30 s);
// the first answer that is not a proxy error brings the app back.
let probeTimer;
function setServerDown(down) {
  if (down === serverDown) return;
  serverDown = down;
  clearTimeout(probeTimer);
  if (down) {
    disconnected("Can't reach Alles right now. Showing the saved copy; it reconnects by itself.");
    let pause = 2000;
    const probe = async () => {
      if (!serverDown) return;
      if (navigator.onLine) {
        const up = await fetch("/healthz", {cache: "no-store"}).then(r => r.ok, () => false);
        if (up) setServerDown(false);
      }
      if (serverDown) probeTimer = setTimeout(probe, pause = Math.min(pause * 2, 30000));
    };
    probeTimer = setTimeout(probe, pause);
  } else if (navigator.onLine) {
    toast("Reconnected.", "info");
    reconnected();
  }
}
window.addEventListener("online", reconnected);
window.addEventListener("offline", () => disconnected("You're offline. Actions sync when you reconnect."));
void run(async () => {
  showAccount(false);
  try { await finishSignIn(); } catch (error) { toast(error.message, "error"); }
  if (!token) return;
  username = impersonation?.username ?? store.getItem("alles.user");
  if (!username) { forgetAccount(); return; }
  snapshot = read(key("snapshot"), undefined);
  overlayPendingHome();
  // Live Home Assistant states from the saved snapshot's entities, even if alles is down.
  connectHaLive();
  setRoute(location.pathname);
  showAccount(true);
  if (impersonation) {
    $("#impersonation-banner").hidden = false;
    $("#impersonation-banner").append(node("strong", `Impersonating ${impersonation.displayName}`),
      button("Stop impersonating", stopImpersonating, "button"));
    $("#logout").textContent = "Stop impersonating";
  }
  updateAccount();
  updateSync();
  const cached = JSON.stringify(snapshot ?? null);
  render();
  try { await refresh(false); }
  catch (error) {
    if (error.status === 401) { forgetAccount(); return; }
    if (!navigator.onLine) disconnected("You're offline. Actions sync when you reconnect.");
    else if (!serverDown) toast(error.message, "error");
  }
  if (view === "admin" || view === "chat") void run(renderRoute);
  else if (JSON.stringify(snapshot ?? null) !== cached) render();
  runPendingCommand();
  if (impersonation) {
    setInterval(() => void run(async () => {
      try { await refresh(); } catch (error) {
        if (error.status === 401) restoreAdmin();
        return;
      }
      await flush();
    }), 30000);
  } else {
    void live();
  }
  void run(refreshRequests);
  void flush();
});
