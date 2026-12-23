// The web outbox: what goes to Home Assistant directly, what to alles, and what
// must not be sent again. app.js exports nothing and starts the page, so this
// takes the outbox functions out of it by their section headings.
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import test from "node:test";

const source = readFileSync(new URL("../app.js", import.meta.url), "utf8");
function section(from, to) {
  const start = source.indexOf(from);
  const end = source.indexOf(to, start);
  assert.ok(start >= 0 && end > start, `app.js no longer has "${from}" before "${to}"`);
  return source.slice(start, end);
}
const code = section("/** The Home Assistant service call of an outbox action", "/* ---------- Outbox ---------- */")
  + section("async function flush() {", "/* ---------- Navigation ---------- */");

const answer = {ok: true, status: 200};
const lost = async () => { throw new Error("timeout"); };
const toggle = (more = {}) =>
  ({id: "1", createdAt: Date.now(), kind: "home_toggle", params: {entityId: "cover.garage"}, ...more});

/** Uploads `action` once; `home` answers fetches and `alles` the server's `/actions`. */
async function upload(action, home, alles = async () => ({status: "done"})) {
  const seen = {box: [action], errors: [], home: 0, alles: 0};
  const flush = new Function("seen", "fetch", "json", `
    let flushing = false, token = "t", username = "u", haSocket = null, taskHistory = [];
    let haDirect = {url: "http://home", token: "x", user: "u"}, snapshot = {shortcuts: []};
    const outbox = () => seen.box, write = (_name, value) => { seen.box = value; };
    const toast = (text, kind) => { if (kind === "error") seen.errors.push(text); };
    const updateSync = () => {}, paintTaskUndo = () => {}, describe = () => "ok";
    const flushHomeLayout = async () => {}, refresh = async () => {}, forgetAccount = () => { token = null; };
    ${code}
    return flush;`)(
    seen,
    async (url, options) => { if (options?.method === "POST") seen.home++; return home(url, options); },
    async (_path, options) => { seen.alles++; return alles(options.body); },
  );
  await flush();
  return seen;
}

test("goes to Home Assistant directly", async () => {
  const seen = await upload(toggle(), async () => answer);
  assert.deepEqual([seen.home, seen.alles, seen.box.length], [1, 0, 0]);
});

test("a toggle without an answer is reported, not sent again", async () => {
  const seen = await upload(toggle(), async (_url, options) => options.method ? lost() : answer);
  assert.deepEqual([seen.home, seen.alles, seen.box.length, seen.errors.length], [1, 0, 0, 1]);
});

const lock = () => toggle({kind: "entity_control", params: {entityId: "lock.door", control: "lock"}});
/** Home Assistant is there, but answers the call with `status`. */
const status = code => async (_url, options) => options.method ? {ok: false, status: code} : answer;

for (const code of [400, 500, 504]) test(`after a ${code} a toggle is unconfirmed, a lock goes to alles`, async () => {
  const seen = await upload(toggle(), status(code));
  assert.deepEqual([seen.home, seen.alles, seen.box.length], [1, 0, 0]);
  assert.match(seen.errors[0], /Home Assistant didn't confirm it\. Check before you try again\./);
  const repeated = await upload(lock(), status(code));
  assert.deepEqual([repeated.home, repeated.alles, repeated.box.length], [1, 1, 0]);
});

for (const code of [401, 502, 503]) test(`after a ${code} alles takes a toggle`, async () => {
  const seen = await upload(toggle(), status(code));
  assert.deepEqual([seen.home, seen.alles, seen.box.length, seen.errors.length], [1, 1, 0, 0]);
});

test("a lock without an answer goes to alles", async () => {
  const seen = await upload(lock(), lost);
  assert.deepEqual([seen.home, seen.alles, seen.box.length], [1, 1, 0]);
});

test("an unreachable Home Assistant falls back to alles", async () => {
  const seen = await upload(toggle(), lost);
  assert.deepEqual([seen.home, seen.alles, seen.box.length], [0, 1, 0]);
});

test("an old action is left to alles, which expires it", async () => {
  const seen = await upload(toggle({createdAt: Date.now() - 7 * 3600_000}), async () => answer,
    async () => ({status: "expired"}));
  assert.deepEqual([seen.home, seen.alles], [0, 1]);
});

test("a page closed during the call does not repeat it", async () => {
  const seen = await upload(toggle({route: "direct"}), async () => answer);
  assert.deepEqual([seen.home, seen.alles, seen.errors.length], [0, 0, 1]);
});

test("after a lost answer from alles only alles is asked again", async () => {
  const first = await upload(toggle(), lost, lost);
  assert.equal(first.box[0].route, "server");
  const second = await upload(first.box[0], async () => answer);
  assert.deepEqual([second.home, second.alles, second.box.length], [0, 1, 0]);
});
