(() => {
  const key = "alles.lastCrash";
  let trace = "";
  let dialog;
  let preview;
  let copy;
  let status;
  let offered = false;

  function latest() {
    if (trace) return trace;
    try { return sessionStorage.getItem(key) || ""; } catch { return ""; }
  }

  function show() {
    const report = latest();
    if (!report || !document.body) return;
    if (!dialog) {
      dialog = document.createElement("dialog");
      dialog.className = "local-crash";
      dialog.setAttribute("aria-labelledby", "local-crash-title");
      const heading = document.createElement("h2");
      heading.id = "local-crash-title";
      heading.textContent = "Alles stopped unexpectedly";
      const hint = document.createElement("p");
      hint.textContent = "You can copy this stack trace to share it.";
      preview = document.createElement("textarea");
      preview.readOnly = true;
      preview.spellcheck = false;
      preview.setAttribute("aria-label", "Stack trace");
      status = document.createElement("p");
      status.setAttribute("role", "status");
      const controls = document.createElement("div");
      controls.className = "row-actions";
      const dismiss = document.createElement("button");
      dismiss.className = "button ghost";
      dismiss.type = "button";
      dismiss.textContent = "Dismiss";
      dismiss.onclick = () => dialog.close();
      copy = document.createElement("button");
      copy.className = "button primary";
      copy.type = "button";
      copy.textContent = "Copy stack trace";
      copy.onclick = async () => {
        try {
          await navigator.clipboard.writeText(preview.value);
          status.textContent = "Copied";
        } catch {
          preview.focus();
          preview.select();
          status.textContent = "Stack trace selected. Use your browser’s Copy command.";
        }
      };
      controls.append(dismiss, copy);
      dialog.append(heading, hint, preview, status, controls);
      document.body.append(dialog);
    }
    preview.value = report;
    status.textContent = "";
    if (!dialog.open) dialog.showModal();
  }

  function save(detail) {
    trace = `Alles Web\n${new Date().toISOString()}\n\n${detail}`.slice(0, 64 * 1024);
    try { sessionStorage.setItem(key, trace); } catch {}
    if (offered) return;
    offered = true;
    if (document.body) show();
    else document.addEventListener("DOMContentLoaded", show, {once: true});
  }

  function sourceLocation(event) {
    try {
      const source = new URL(event.filename, location.href);
      return `${source.origin}${source.pathname}:${event.lineno}:${event.colno}`;
    } catch { return ""; }
  }

  window.addEventListener("error", event => {
    if (!event.message) return;
    save(event.error?.stack || [event.message, sourceLocation(event)].filter(Boolean).join("\n"));
  });
  window.addEventListener("unhandledrejection", event => {
    const reason = event.reason;
    save(typeof reason?.stack === "string" ? reason.stack :
      typeof reason === "string" ? reason : "Unhandled promise rejection");
  });
  window.allesCrashTrace = {latest, show};
})();
