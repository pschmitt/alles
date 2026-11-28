const $ = selector => document.querySelector(selector);
const node = (tag, text, className) => {
  const result = document.createElement(tag);
  if (text != null) result.textContent = text;
  if (className) result.className = className;
  return result;
};
const button = (label, action, className) => {
  const result = node("button", label, className);
  result.type = "button";
  result.onclick = () => run(action, result);
  return result;
};
const status = message => { $("#status").textContent = message; };
const run = async (action, control) => {
  if (control) control.disabled = true;
  try {
    await action();
  } catch (error) {
    status(error.message || "Something went wrong.");
  } finally {
    if (control) control.disabled = false;
  }
};
const store = window.localStorage;
const session = window.sessionStorage;
const authKey = "alles.session";
let token = session.getItem(authKey);
let snapshot, username, view, conversation, eventController;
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
let sentRequests = [];
const worker = navigator.serviceWorker?.register("/sw.js").catch(() => null);
const read = (key, fallback) => {
  try { return JSON.parse(store.getItem(key)) ?? fallback; } catch { return fallback; }
};
const key = name => `alles.${username}.${name}`;
const write = (name, value) => store.setItem(key(name), JSON.stringify(value));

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
    status("Sign-in failed. Try signing in again.");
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
  $("#account").hidden = !signedIn;
  $("#dashboard").hidden = !signedIn;
}
function forgetAccount() {
  eventController?.abort();
  if (username) {
    for (const name of ["snapshot", "outbox", "conversations"]) store.removeItem(key(name));
    for (const name of Object.keys(store)) if (name.startsWith(key("chat."))) store.removeItem(name);
  }
  session.removeItem(authKey);
  session.removeItem("alles.user");
  token = username = snapshot = conversation = undefined;
  recipients = [];
  sentRequests = [];
  $("#view").replaceChildren();
  showAccount(false);
}

async function refresh(redraw = true) {
  snapshot = await json("/snapshot");
  if (snapshot.user.username !== username) throw new Error("The signed-in account changed.");
  write("snapshot", snapshot);
  if (redraw && view !== "chat" && view !== "admin") render();
}

function enqueue(kind, params) {
  const queue = read(key("outbox"), []);
  queue.push({id: crypto.randomUUID(), createdAt: Date.now(), kind, params});
  write("outbox", queue);
  status("Action queued.");
  void flush();
}
async function flush() {
  if (flushing || !token || !username) return;
  flushing = true;
  try {
    while (token) {
      const [action] = read(key("outbox"), []);
      if (!action) break;
      let failure;
      try {
        const result = await json("/actions", {method: "POST", body: action});
        if (result.status !== "done") failure = result.error || `Action ${result.status}.`;
      } catch (error) {
        if (!error.status || error.status === 429 || error.status >= 500) {
          status("Action queued. It will retry when the connection returns.");
          break;
        }
        if (error.status === 401) { forgetAccount(); break; }
        failure = error.message;
      }
      write("outbox", read(key("outbox"), []).filter(item => item.id !== action.id));
      status(failure || "Action completed.");
      await refresh().catch(() => {});
    }
  } finally { flushing = false; }
}

function shortcutGrid(items) {
  const grid = node("div", null, "grid shortcuts");
  for (const shortcut of items) {
    const label = shortcut.state?.state ? `${shortcut.title} · ${shortcut.state.state}` : shortcut.title;
    grid.append(button(label, () => enqueue("run_shortcut", {shortcutId: shortcut.id})));
  }
  return grid;
}
function render() {
  const content = $("#view");
  for (const tab of document.querySelectorAll("nav a[data-view]")) {
    tab.hidden = tab.dataset.view === "admin" && !snapshot?.user.admin;
    if (tab.dataset.view === view) tab.setAttribute("aria-current", "page");
    else tab.removeAttribute("aria-current");
  }
  content.replaceChildren();
  if (!snapshot) { content.append(node("p", "Connect to load your dashboard.")); return; }
  const {briefing, shortcuts, tasks, user} = snapshot;
  if (view === "today") {
    const hero = node("div", null, "hero");
    hero.append(node("time", briefing.dateLabel), node("h1", briefing.greeting), node("p", briefing.summary));
    content.append(hero);
    if (briefing.nextTask) {
      const task = briefing.nextTask;
      const next = node("div", null, "row");
      next.append(node("span", [task.time, task.content].filter(Boolean).join(" · ")),
        button("Mark done", () => enqueue("task_close", {taskId: task.id})));
      content.append(node("h2", "Next up"), next);
    }
    const facts = node("div", null, "grid");
    if (briefing.weather) {
      const {condition, temperature, unit} = briefing.weather;
      facts.append(node("div", temperature == null ? condition : `${temperature}${unit ?? ""} · ${condition}`, "card"));
    }
    for (const person of briefing.people) facts.append(node("div", `${person.name} · ${person.home ? "Home" : "Away"}`, "card"));
    for (const item of briefing.highlights) facts.append(node("div", `${item.label} · ${item.value}`, "card"));
    if (facts.children.length) content.append(node("h2", "Around you"), facts);
    if (shortcuts.length) content.append(node("h2", "Shortcuts"), shortcutGrid(shortcuts));
  } else if (view === "home") {
    content.append(node("h1", "Home"), shortcuts.length ? shortcutGrid(shortcuts) : node("p", "No shortcuts configured."));
  } else if (view === "tasks") {
    content.append(node("h1", "Tasks"));
    if (!user.connectors.todoist) { content.append(node("p", "Todoist is not connected.")); return; }
    content.append(inputForm("New task", "Add task", value => enqueue("task_add", {text: value})));
    const date = new Date();
    const today = [date.getFullYear(), date.getMonth() + 1, date.getDate()]
      .map(part => String(part).padStart(2, "0")).join("-");
    const isOverdue = task => task.due?.date?.slice(0, 10) < today;
    const queued = new Set(read(key("outbox"), []).filter(item => item.kind === "task_close")
      .map(item => item.params.taskId));
    for (const [heading, group] of [["Overdue", tasks.filter(isOverdue)], ["Today", tasks.filter(task => !isOverdue(task))]]) {
      if (!group.length) continue;
      content.append(node("h2", heading));
      for (const task of group) {
        const row = node("div", null, "row");
        const label = node("div");
        label.append(node("div", task.content));
        if (task.description) label.append(node("small", task.description, "muted"));
        const complete = button(queued.has(task.id) ? "Queued" : "Complete", () => {
          enqueue("task_close", {taskId: task.id});
          render();
        });
        complete.disabled = queued.has(task.id);
        row.append(label, complete);
        content.append(row);
      }
    }
    if (!tasks.length) content.append(node("p", "No tasks due."));
  } else if (view === "chat") {
    if (!user.connectors.hermes) content.append(node("h1", "Chat"), node("p", "Hermes is not connected."));
    else void run(renderChat);
  } else if (user.admin) {
    renderAdmin();
  } else {
    content.append(node("h1", "Admin"), node("p", "Admin access is unavailable for this account."));
  }
}
function inputForm(label, action, callback) {
  const form = node("form");
  const input = node("input");
  input.setAttribute("aria-label", label);
  input.placeholder = label;
  input.required = true;
  input.maxLength = 2000;
  const submit = node("button", action, "primary");
  form.append(input, submit);
  form.onsubmit = event => {
    event.preventDefault();
    const value = input.value.trim();
    if (!value) return;
    void run(async () => { await callback(value); input.value = ""; }, submit);
  };
  return form;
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

async function renderChat() {
  const content = $("#view");
  const panel = node("div", null, "chat");
  const sidebar = node("div");
  const thread = node("div");
  const messages = node("div", null, "thread");
  panel.append(sidebar, thread);
  content.replaceChildren(node("h1", "Chat"), panel);
  const active = conversation;
  const conversations = await json("/chat/conversations").then(items => {
    write("conversations", items); return items;
  }).catch(() => read(key("conversations"), []));
  if (view !== "chat" || active !== conversation || !panel.isConnected) return;
  sidebar.append(button("New chat", () => { setRoute("/chat"); return renderChat(); }));
  for (const item of conversations) {
    const row = node("div", null, "row");
    const open = button(item.title, () => { setRoute(`/chat/${item.id}`); return renderChat(); });
    if (item.id === active) open.setAttribute("aria-current", "true");
    row.append(open);
    sidebar.append(row);
  }
  if (active) {
    thread.append(button("Delete conversation", async () => {
      if (!confirm("Delete this conversation?")) return;
      await api(`/chat/conversations/${encodeURIComponent(active)}`, {method: "DELETE"});
      store.removeItem(key(`chat.${active}`));
      setRoute("/chat", true);
      await renderChat();
    }));
    const items = await json(`/chat/conversations/${encodeURIComponent(active)}/messages`).then(result => {
      write(`chat.${active}`, result); return result;
    }).catch(() => read(key(`chat.${active}`), []));
    for (const item of items) messages.append(chatMessage(item.content, item.role));
  }
  thread.append(messages, inputForm("Message Hermes", "Send", async content => {
    if (chatActive) throw new Error("Wait for the current reply.");
    chatActive = true;
    const current = conversation ?? crypto.randomUUID();
    setRoute(`/chat/${current}`);
    messages.append(chatMessage(content, "user"));
    const reply = chatMessage("", "assistant");
    messages.append(reply);
    try {
      const response = await api("/chat/messages", {method: "POST", body: {id: crypto.randomUUID(), conversationId: current, content}});
      let completed = false;
      await readSse(response, null, event => {
        if (event.type === "delta") reply.textContent += event.text;
        if (event.type === "done") { reply.textContent = event.message.content; completed = true; }
        if (event.type === "error") throw new Error(event.error);
      });
      if (!completed) throw new Error("The reply ended early. Reopen this conversation to reload it.");
      if (conversation === current && view === "chat") await renderChat();
    } finally { chatActive = false; }
  }));
}
function chatMessage(content, role) {
  const message = node("p", content, "message");
  message.dataset.role = role;
  return message;
}

async function refreshRequests() {
  if (view === "admin" && snapshot?.user.admin) {
    sentRequests = await json("/admin/location");
    renderSent();
  }
}

function renderAdmin() {
  const panel = $("#view");
  const select = node("select");
  select.setAttribute("aria-label", "Recipient");
  for (const recipient of recipients) {
    const option = node("option", recipient.displayName);
    option.value = recipient.username;
    select.append(option);
  }
  const form = node("form");
  const title = node("input");
  const body = node("textarea");
  for (const [field, label, max] of [[title, "Title", 200], [body, "Message", 2000]]) {
    field.setAttribute("aria-label", label);
    field.placeholder = label;
    field.maxLength = max;
  }
  title.required = true;
  const send = node("button", "Send notification", "primary");
  form.append(title, body, send);
  form.onsubmit = event => {
    event.preventDefault();
    void run(async () => {
      await api("/admin/notify", {method: "POST", body: {users: [select.value], title: title.value, body: body.value}});
      form.reset();
      status("Notification sent.");
    }, send);
  };
  const request = button("Request location", async () => {
    await api("/admin/location", {method: "POST", body: {recipient: select.value}});
    status("Location requested from the Android app.");
    await refreshRequests();
  });
  const list = node("div");
  list.id = "sent-requests";
  panel.append(node("h1", "Admin"), select, node("h2", "Push notification"), form, node("h2", "Location requests"), request, list);
  renderSent();
}
const tileSize = 256;
const equatorMeters = 40075016.686;
const maxMapZoom = 16;

function locationMap(request) {
  const accuracy = request.accuracy;
  if (Math.abs(request.latitude) > 85.05112878) {
    return node("p", "This location is outside the basemap’s coverage.", "muted");
  }
  const radians = request.latitude * Math.PI / 180;
  const latitudeMeters = equatorMeters * Math.cos(radians);
  const details = node("details", null, "location-map");
  details.open = true;
  const summary = node("summary", "Hide map");
  const controls = node("div", null, "location-map-controls");
  const canvas = node("canvas");
  canvas.width = 640;
  canvas.height = 320;
  canvas.tabIndex = 0;
  canvas.setAttribute("role", "img");
  canvas.setAttribute("aria-label", "Location map. Drag or use the arrow keys to pan. Use plus and minus to zoom.");
  const message = node("span", null, "muted");
  message.setAttribute("role", "status");
  const credit = node("a", "© OpenStreetMap contributors");
  credit.href = "https://www.openstreetmap.org/copyright";
  credit.target = "_blank";
  credit.rel = "noopener noreferrer";

  const minimumZoom = 1;
  const initialZoom = Math.max(minimumZoom, Math.min(maxMapZoom,
    Math.floor(Math.log2((latitudeMeters * 100) / (tileSize * Math.max(1, accuracy))))
  ));
  let zoom = initialZoom;
  const point = {
    x: (request.longitude + 180) / 360,
    y: (1 - Math.asinh(Math.tan(radians)) / Math.PI) / 2,
  };
  let center = { ...point };
  let generation = 0;
  let drag;
  const preview = node("canvas");
  preview.width = canvas.width;
  preview.height = canvas.height;
  const zoomOut = node("button", "Zoom out");
  const zoomIn = node("button", "Zoom in");
  zoomOut.type = zoomIn.type = "button";
  zoomOut.onclick = () => changeZoom(-1);
  zoomIn.onclick = () => changeZoom(1);
  const recenter = node("button", "Center on location");
  recenter.type = "button";
  recenter.onclick = () => {
    center = { ...point };
    zoom = initialZoom;
    draw();
  };
  controls.append(zoomOut, zoomIn, recenter, message, credit);
  details.append(summary, canvas, controls);
  details.addEventListener("toggle", () => {
    summary.textContent = details.open ? "Hide map" : "Show map";
    if (details.open) draw();
    else generation += 1;
  });

  function changeZoom(delta) {
    const next = Math.max(minimumZoom, Math.min(maxMapZoom, zoom + delta));
    if (next === zoom) return;
    zoom = next;
    draw();
  }

  function pan(dx, dy) {
    const scale = (2 ** zoom) * tileSize;
    center.x = (center.x + dx / scale + 1) % 1;
    center.y = Math.max(0, Math.min(1, center.y + dy / scale));
    draw();
  }

  canvas.addEventListener("keydown", event => {
    const steps = {ArrowLeft: [-80, 0], ArrowRight: [80, 0], ArrowUp: [0, -80], ArrowDown: [0, 80]};
    if (steps[event.key]) {
      event.preventDefault();
      pan(...steps[event.key]);
    } else if (event.key === "+" || event.key === "-" || event.key === "=") {
      event.preventDefault();
      changeZoom(event.key === "-" ? -1 : 1);
    }
  });
  canvas.addEventListener("dblclick", () => changeZoom(1));
  canvas.addEventListener("pointerdown", event => {
    if (!event.isPrimary || event.button !== 0) return;
    const bounds = canvas.getBoundingClientRect();
    if (!bounds.width || !bounds.height) return;
    drag = {x: event.clientX, y: event.clientY, bounds};
    const snapshot = preview.getContext("2d");
    snapshot.clearRect(0, 0, preview.width, preview.height);
    snapshot.drawImage(canvas, 0, 0);
    canvas.setPointerCapture(event.pointerId);
    canvas.classList.add("dragging");
  });
  canvas.addEventListener("pointermove", event => {
    if (!event.isPrimary || !drag) return;
    if (!drag.moved) {
      if (Math.hypot(event.clientX - drag.x, event.clientY - drag.y) < 4) return;
      drag.moved = true;
      generation += 1;
    }
    drag.dx = (event.clientX - drag.x) * canvas.width / drag.bounds.width;
    drag.dy = (event.clientY - drag.y) * canvas.height / drag.bounds.height;
    const ctx = canvas.getContext("2d");
    ctx.fillStyle = "#30352d";
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.drawImage(preview, drag.dx, drag.dy);
  });
  function endDrag(event, apply) {
    if (!event.isPrimary || !drag) return;
    const completed = drag;
    drag = undefined;
    canvas.classList.remove("dragging");
    if (completed.moved) {
      if (apply) pan(-completed.dx, -completed.dy);
      else draw();
    }
  }
  canvas.addEventListener("pointerup", event => endDrag(event, true));
  canvas.addEventListener("pointercancel", event => endDrag(event, false));
  canvas.addEventListener("lostpointercapture", event => endDrag(event, false));

  function draw() {
    zoomOut.disabled = zoom <= minimumZoom;
    zoomIn.disabled = zoom >= maxMapZoom;
    const repaint = ++generation;
    const ctx = canvas.getContext("2d");
    if (!ctx) {
      message.textContent = "Map unavailable.";
      return;
    }
    const count = 2 ** zoom;
    const scale = count * tileSize;
    const x = center.x * scale;
    const y = center.y * scale;
    const markerX = (((point.x - center.x + 1.5) % 1) - .5) * scale + canvas.width / 2;
    const markerY = point.y * scale - y + canvas.height / 2;
    const centerX = canvas.width / 2;
    const centerY = canvas.height / 2;
    const left = x - centerX;
    const top = y - centerY;
    const tiles = [];
    for (let row = Math.floor(top / tileSize); row < Math.ceil((top + canvas.height) / tileSize); row += 1) {
      if (row < 0 || row >= count) continue;
      for (let col = Math.floor(left / tileSize); col < Math.ceil((left + canvas.width) / tileSize); col += 1) {
        tiles.push([col, row]);
      }
    }
    ctx.fillStyle = "#30352d";
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    message.textContent = "Loading map…";
    let remaining = tiles.length;
    let failed = 0;

    function marker() {
      ctx.beginPath();
      ctx.arc(markerX, markerY, Math.max(1, Math.min(scale, accuracy * scale / latitudeMeters)), 0, 2 * Math.PI);
      ctx.fillStyle = "rgba(36, 101, 207, .21)";
      ctx.fill();
      ctx.strokeStyle = "#2465cf";
      ctx.lineWidth = 2;
      ctx.stroke();
      ctx.beginPath();
      ctx.arc(markerX, markerY, 6, 0, 2 * Math.PI);
      ctx.fillStyle = "#123f88";
      ctx.fill();
      ctx.strokeStyle = "#fff";
      ctx.stroke();
    }

    for (const [col, row] of tiles) {
      const tile = new Image();
      tile.referrerPolicy = "origin";
      const complete = loaded => {
        if (generation !== repaint || !details.open || !details.isConnected) return;
        if (loaded) {
          ctx.drawImage(tile, Math.round(col * tileSize - left), Math.round(row * tileSize - top));
        } else {
          failed += 1;
        }
        remaining -= 1;
        if (remaining === 0) {
          if (failed < tiles.length) marker();
          message.textContent = failed === tiles.length ? "Map unavailable." : failed ? "Some map tiles could not load." : "";
        }
      };
      tile.onload = () => complete(true);
      tile.onerror = () => complete(false);
      const wrappedCol = ((col % count) + count) % count;
      tile.src = `https://tile.openstreetmap.org/${zoom}/${wrappedCol}/${row}.png`;
    }
  }

  return details;
}

function renderSent() {
  const list = $("#sent-requests");
  if (!list) return;
  const activeRequests = sentRequests.filter(request => request.expiresAt > Date.now());
  const signature = JSON.stringify(activeRequests);
  if (list.requestSignature === signature) return;
  list.requestSignature = signature;
  list.replaceChildren();
  for (const request of activeRequests) {
    const item = node("div", null, "location-result");
    const header = node("div", null, "row");
    if (request.status === "shared") {
      const accuracy = request.accuracy >= 1000
        ? `${(request.accuracy / 1000).toFixed(1)} km`
        : `${Math.round(request.accuracy)} m`;
      header.append(node("strong", request.recipient), node("span", `Approximate · ±${accuracy}`, "muted"));
      item.append(header, locationMap(request));
    } else {
      header.append(node("strong", request.recipient), node("span", request.status, "muted"));
      item.append(header);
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
    $("#notifications").textContent = "Enable notifications";
    return;
  }
  if (await Notification.requestPermission() !== "granted") throw new Error("Allow notifications in your browser settings.");
  const {publicKey} = await json("/push/vapid");
  const applicationServerKey = Uint8Array.from(atob(publicKey.replace(/-/g, "+").replace(/_/g, "/")), char => char.charCodeAt(0));
  const subscription = existing ?? await active.pushManager.subscribe({userVisibleOnly: true, applicationServerKey});
  const {endpoint, keys} = subscription.toJSON();
  await api("/push/subscriptions", {method: "POST", body: {endpoint, ...keys}});
  session.setItem("alles.push", "enabled");
  $("#notifications").textContent = "Disable notifications";
}

async function live() {
  eventController?.abort();
  const controller = new AbortController();
  eventController = controller;
  while (token && !controller.signal.aborted) {
    try {
      const response = await api("/events", {signal: controller.signal});
      await readSse(response, controller.signal, async event => {
        if (event.type === "notification" && event.url !== "alles://location") status(`${event.title} · ${event.body}`);
        if (event.type === "snapshot_changed" || event.type === "home_state") await refresh();
        if (!event.type || event.reason === "location_requests" || event.reason === "lagged") await refreshRequests();
        if (!event.type) void flush();
        if (event.type === "chat_message" && view === "chat" && !chatActive) await renderChat();
      });
    } catch (error) {
      if (error.status === 401) { forgetAccount(); break; }
    }
    if (!controller.signal.aborted) await new Promise(resolve => setTimeout(resolve, 3500));
  }
}

$("#sign-in").onclick = () => run(signIn, $("#sign-in"));
$("#logout").onclick = () => run(async () => {
  await api("/auth/logout", {method: "POST"});
  if (session.getItem("alles.push") === "enabled") {
    void worker?.then(registration => registration?.pushManager.getSubscription())
      .then(subscription => subscription?.unsubscribe()).catch(() => {});
  }
  session.removeItem("alles.push");
  forgetAccount();
}, $("#logout"));
$("#notifications").onclick = () => run(toggleNotifications, $("#notifications"));
async function renderRoute() {
  if (!token) return;
  if (view === "admin" && snapshot?.user.admin) {
    const data = await Promise.all([json("/admin/users"), json("/admin/location")]);
    if (!token || view !== "admin") return;
    [recipients, sentRequests] = data;
  }
  render();
}

for (const tab of document.querySelectorAll("nav a[data-view]")) {
  tab.addEventListener("click", event => {
    if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    setRoute(new URL(tab.href).pathname);
    void run(renderRoute);
  });
}
window.addEventListener("popstate", () => {
  const route = readRoute(location.pathname);
  view = route.view;
  conversation = route.conversation;
  void run(renderRoute);
});
window.addEventListener("online", () => { void flush(); void run(refreshRequests); });
window.addEventListener("offline", () => status("Offline. Actions will sync when you reconnect."));
void run(async () => {
  showAccount(false);
  try { await finishSignIn(); } catch (error) { status(error.message); }
  if (!token) return;
  username = session.getItem("alles.user");
  if (!username) { forgetAccount(); return; }
  snapshot = read(key("snapshot"), undefined);
  setRoute(location.pathname);
  showAccount(true);
  if (session.getItem("alles.push") === "enabled") $("#notifications").textContent = "Disable notifications";
  render();
  try { await refresh(); }
  catch (error) {
    if (error.status === 401) { forgetAccount(); return; }
    status("Offline. Showing the last saved dashboard.");
  }
  void run(renderRoute);
  void live();
  void run(refreshRequests);
  void flush();
});
