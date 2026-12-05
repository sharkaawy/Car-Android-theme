// Car Launcher licence server: a Cloudflare Worker + D1 (SQLite). No dependencies.
//
//   POST /api/check  (units)  -> a reply signed with SERVER_PRIVATE_KEY: how this unit's licence stands, the newest version, a message.
//   POST /api/account/login | licenses | logout  (customers) -> a user name and password give a session; the licences made for that user
//   POST /api/admin  (owner)  -> list / create / renew / revoke / ... ; the body is signed on the owner's phone with the owner key
//                                (header X-Sig = 64-byte ECDSA P-256 signature as hex), so there is no password to steal.
//
// Secrets: SERVER_PRIVATE_KEY (wrangler secret). Variable: OWNER_PUBLIC_KEY (hex, see wrangler.toml).

const enc = new TextEncoder();
const ECDSA = { name: 'ECDSA', hash: 'SHA-256' };
const CURVE = { name: 'ECDSA', namedCurve: 'P-256' };

export const hex = (buf) => [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, '0')).join('');
export const unhex = (s) => (typeof s === 'string' && /^([0-9a-f]{2})+$/i.test(s) ? Uint8Array.from(s.match(/../g).map((h) => parseInt(h, 16))) : null);
const json = (obj, status = 200) => new Response(JSON.stringify(obj), { status, headers: { 'content-type': 'application/json', 'cache-control': 'no-store' } });
const int = (v, d = 0) => (Number.isFinite(Number(v)) ? Math.trunc(Number(v)) : d);

const DEV_RE = /^[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}$/;
const ID_RE = /^[A-Za-z0-9-]{3,24}$/;
const DAY = 86400000;

async function signReply(env, payload) {
  const key = await crypto.subtle.importKey('pkcs8', unhex(env.SERVER_PRIVATE_KEY), CURVE, false, ['sign']);
  const bytes = enc.encode(JSON.stringify(payload));
  const sig = await crypto.subtle.sign(ECDSA, key, bytes);
  return `CLO1.${hex(bytes)}.${hex(sig)}`;
}

async function meta(env, k) {
  const r = await env.DB.prepare('SELECT v FROM meta WHERE k=?1').bind(k).first();
  return r ? r.v : null;
}

/**
 * The newest versions of the three apps, written by the release build into the KV namespace APKS (key "manifest.json"; the APK files are
 * under "apk:<name>"). Each entry: { code, name, url, sha256, size, notes }. Null when no KV is bound or nothing was uploaded yet.
 */
async function manifest(env) {
  if (!env.APKS) return null;
  try { return JSON.parse((await env.APKS.get('manifest.json')) || 'null'); } catch { return null; }
}

const cleanRelease = (r) => (r && Number(r.code) > 0 && String(r.url || '').startsWith('https://') && /^[0-9a-f]{64}$/i.test(String(r.sha256 || ''))
  ? { code: int(r.code), name: String(r.name || '').slice(0, 20), url: String(r.url).slice(0, 500), sha256: String(r.sha256).toLowerCase(), size: int(r.size), notes: String(r.notes || '').slice(0, 2000) }
  : null);

/** Public and read-only: which version is the newest of each app, so an app can say "you have it" or "a newer one is out". */
async function latestPublic(env) {
  const m = await manifest(env);
  const apps = {};
  const typed = await meta(env, 'notes'); // what the owner typed for this release: it replaces the notes the build carried
  for (const k of ['unit', 'owner', 'link']) { const r = cleanRelease(m && m[k]); if (r) apps[k] = typed ? { ...r, notes: String(typed).slice(0, 2000) } : r; }
  if (!apps.unit) {
    try { const l = cleanRelease(JSON.parse((await meta(env, 'latest')) || 'null')); if (l) apps.unit = l; } catch { /* none */ }
  }
  return json({ ok: true, now: Date.now(), apps });
}

/** An APK from KV, by its release file name only (nothing else can be fetched through this). */
async function download(env, name) {
  if (!env.APKS || !/^CarLauncher(Phone|Link)?-v\d+\.\d+\.\d+\.apk$/.test(name)) return json({ error: 'not found' }, 404);
  const body = await env.APKS.get('apk:' + name, 'arrayBuffer');
  if (!body) return json({ error: 'not found' }, 404);
  return new Response(body, { headers: { 'content-type': 'application/vnd.android.package-archive', 'content-disposition': `attachment; filename="${name}"`, 'cache-control': 'public, max-age=86400' } });
}


// ---- customer accounts: a user name and a password per customer, so the app can fetch the licences made for them ----
const USER_RE = /^[a-z0-9._-]{3,24}$/;
const PBKDF2_ROUNDS = 100000; // the most a Worker allows
const SESSION_MS = 30 * DAY;
const MAX_FAILS = 5;
const LOCK_MS = 15 * 60000;

async function derive(pass, salt) {
  const k = await crypto.subtle.importKey('raw', enc.encode(pass), 'PBKDF2', false, ['deriveBits']);
  return hex(await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt, iterations: PBKDF2_ROUNDS }, k, 256));
}
async function hashPass(pass) {
  const salt = crypto.getRandomValues(new Uint8Array(16));
  return `${hex(salt)}:${await derive(pass, salt)}`;
}
async function samePass(pass, stored) {
  const [salt, h] = String(stored || '').split(':');
  const want = await derive(pass, unhex(salt) || new Uint8Array(16));
  const got = String(h || '');
  let diff = want.length ^ got.length; // constant-time compare
  for (let i = 0; i < want.length; i++) diff |= want.charCodeAt(i) ^ (got.charCodeAt(i) || 0);
  return diff === 0 && !!h;
}
const sha256hex = async (t) => hex(await crypto.subtle.digest('SHA-256', enc.encode(t)));
const cleanUser = (u) => String(u || '').trim().toLowerCase();
const goodPass = (p) => typeof p === 'string' && p.length >= 6 && p.length <= 64;

async function login(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const user = cleanUser(b.user);
  const pass = String(b.pass || '');
  if (!USER_RE.test(user) || pass.length > 64) return json({ error: 'wrong' }, 401);
  const now = Date.now();
  const row = await env.DB.prepare('SELECT * FROM users WHERE user=?1').bind(user).first();
  if (row && row.locked > now) return json({ error: 'locked', retry: Math.ceil((row.locked - now) / 1000) }, 429);
  const ok = await samePass(pass, row ? row.pass : '');
  if (!row || !ok) {
    if (row) {
      const fails = row.fails + 1;
      await env.DB.prepare('UPDATE users SET fails=?2, locked=?3 WHERE user=?1').bind(user, fails >= MAX_FAILS ? 0 : fails, fails >= MAX_FAILS ? now + LOCK_MS : 0).run();
    }
    return json({ error: 'wrong' }, 401);
  }
  await env.DB.prepare('UPDATE users SET fails=0, locked=0 WHERE user=?1').bind(user).run();
  const token = hex(crypto.getRandomValues(new Uint8Array(32)));
  await env.DB.prepare('INSERT INTO sessions(th, user, exp) VALUES(?1,?2,?3)').bind(await sha256hex(token), user, now + SESSION_MS).run();
  await env.DB.prepare('DELETE FROM sessions WHERE exp < ?1').bind(now).run();
  return json({ ok: true, token, user, exp: now + SESSION_MS });
}

async function sessionUser(env, token) {
  if (!/^[0-9a-f]{64}$/.test(String(token || ''))) return null;
  const r = await env.DB.prepare('SELECT user, exp FROM sessions WHERE th=?1').bind(await sha256hex(token)).first();
  return r && r.exp > Date.now() ? r.user : null;
}

/** The licences made for this customer, with the signed file of each (the app hands it to the screen). */
async function myLicenses(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const user = await sessionUser(env, b.token);
  if (!user) return json({ error: 'login' }, 401);
  const rows = await env.DB.prepare("SELECT id, device, name, type, exp, grace, status, message, file FROM licenses WHERE user=?1 AND status!='deleted' ORDER BY created DESC LIMIT 50").bind(user).all();
  return json({ ok: true, user, now: Date.now(), licenses: rows.results });
}

async function logout(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  if (/^[0-9a-f]{64}$/.test(String(b.token || ''))) await env.DB.prepare('DELETE FROM sessions WHERE th=?1').bind(await sha256hex(b.token)).run();
  return json({ ok: true });
}

async function check(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const dev = String(b.dev || '');
  const nonce = String(b.nonce || '');
  if (!DEV_RE.test(dev) || !/^[0-9a-f]{8,64}$/.test(nonce)) return json({ error: 'bad request' }, 400);
  const now = Date.now();
  const lic = await env.DB.prepare("SELECT * FROM licenses WHERE device=?1 AND status!='deleted' ORDER BY created DESC LIMIT 1").bind(dev).first();
  let latest;
  try { latest = JSON.parse((await meta(env, 'latest')) || 'null'); } catch { latest = null; }
  // What the release build uploaded wins over a value typed in by hand.
  const fromRelease = cleanRelease((await manifest(env))?.unit);
  if (fromRelease) latest = fromRelease;
  const payload = { dev, nonce, now, status: 'unknown' };
  if (lic) {
    await env.DB.prepare('UPDATE licenses SET last_seen=?2, ver=?3 WHERE id=?1').bind(lic.id, now, int(b.ver)).run();
    payload.status = lic.status === 'revoked' ? 'revoked' : 'active';
    payload.exp = lic.type === 'annual' ? lic.exp : 0;
    payload.grace = lic.grace;
    if (lic.message) payload.msg = lic.message;
    // The signed licence file kept for this unit (see assign/setFile): the unit installs it by itself, so nothing is typed or sent by hand.
    if (lic.file && payload.status === 'active') payload.lic = String(lic.file).slice(0, 8192);
  }
  const typedNotes = await meta(env, 'notes');
  if (latest && latest.code) payload.latest = typedNotes ? { ...latest, notes: String(typedNotes).slice(0, 2000) } : latest;
  const base = await meta(env, 'base');
  if (base) payload.base = base;
  return new Response(await signReply(env, payload), { headers: { 'content-type': 'text/plain', 'cache-control': 'no-store' } });
}

async function verifyOwner(env, text, sigHex) {
  const sig = unhex(sigHex || '');
  if (!sig || sig.length !== 64) return false;
  // OWNER_PUBLIC_KEY may hold several keys separated by commas (a new key next to the one it replaces).
  for (const k of String(env.OWNER_PUBLIC_KEY || '').split(',').map((x) => x.trim()).filter(Boolean)) {
    const key = await crypto.subtle.importKey('spki', unhex(k), CURVE, false, ['verify']);
    if (await crypto.subtle.verify(ECDSA, key, sig, enc.encode(text))) return true;
  }
  return false;
}

async function admin(env, req) {
  const text = await req.text();
  if (text.length > 20000 || !(await verifyOwner(env, text, req.headers.get('x-sig')))) return json({ error: 'not allowed' }, 401);
  let b;
  try { b = JSON.parse(text); } catch { return json({ error: 'bad request' }, 400); }
  const now = Date.now();
  // A signed request is valid for 5 minutes and only once (rid), so a copy of it is useless.
  if (Math.abs(now - int(b.ts)) > 5 * 60000) return json({ error: 'clock' }, 400);
  const rid = String(b.rid || '');
  if (!/^[0-9a-f]{8,64}$/.test(rid)) return json({ error: 'bad request' }, 400);
  try { await env.DB.prepare('INSERT INTO admin_seen(rid, ts) VALUES(?1, ?2)').bind(rid, now).run(); } catch { return json({ error: 'replay' }, 409); }
  await env.DB.prepare('DELETE FROM admin_seen WHERE ts < ?1').bind(now - 3600000).run();

  const db = env.DB;
  const id = String(b.id || '');
  const needId = () => (ID_RE.test(id) ? null : json({ error: 'bad id' }, 400));
  const exists = async () => db.prepare("SELECT id FROM licenses WHERE id=?1 AND status!='deleted'").bind(id).first();
  const type = b.type === 'annual' ? 'annual' : 'open';
  const text1 = (v, n) => String(v ?? '').slice(0, n);

  switch (b.action) {
    case 'list': {
      const q = `%${text1(b.q, 40).replace(/[%_]/g, '')}%`;
      const limit = Math.min(Math.max(int(b.limit, 200), 1), 500);
      const rows = await db.prepare("SELECT * FROM licenses WHERE status!='deleted' AND (name LIKE ?1 OR device LIKE ?1 OR id LIKE ?1) ORDER BY created DESC LIMIT ?2 OFFSET ?3").bind(q, limit, Math.max(int(b.offset), 0)).all();
      const total = await db.prepare("SELECT COUNT(*) AS n FROM licenses WHERE status!='deleted'").first();
      return json({ ok: true, now, total: total.n, rows: rows.results, latest: await meta(env, 'latest'), base: await meta(env, 'base') });
    }
    case 'create': {
      const bad = needId();
      if (bad) return bad;
      const dev = text1(b.device, 14).toUpperCase();
      if (!DEV_RE.test(dev)) return json({ error: 'bad device' }, 400);
      const exp = int(b.exp);
      if (type === 'annual' && exp <= now - DAY) return json({ error: 'expiry needed' }, 400);
      try {
        await db.prepare('INSERT INTO licenses(id,device,name,type,exp,grace,status,message,created,revoked_at,last_seen,ver) VALUES(?1,?2,?3,?4,?5,?6,?7,?8,?9,0,0,0)')
          .bind(id, dev, text1(b.name, 80), type, type === 'annual' ? exp : 0, b.grace == null ? -1 : Math.min(Math.max(int(b.grace, -1), -1), 3650), 'active', text1(b.message, 300), now).run();
      } catch { return json({ error: 'exists' }, 409); }
      return json({ ok: true, id });
    }
    case 'renew': {
      const bad = needId();
      if (bad) return bad;
      if (!(await exists())) return json({ error: 'not found' }, 404);
      const exp = int(b.exp);
      if (exp <= now) return json({ error: 'expiry needed' }, 400);
      await db.prepare("UPDATE licenses SET type='annual', exp=?2, status='active', revoked_at=0 WHERE id=?1").bind(id, exp).run();
      return json({ ok: true });
    }
    case 'revoke':
    case 'reinstate': {
      const bad = needId();
      if (bad) return bad;
      if (!(await exists())) return json({ error: 'not found' }, 404);
      const on = b.action === 'revoke';
      await db.prepare('UPDATE licenses SET status=?2, revoked_at=?3 WHERE id=?1').bind(id, on ? 'revoked' : 'active', on ? now : 0).run();
      return json({ ok: true });
    }
    case 'update': {
      const bad = needId();
      if (bad) return bad;
      if (!(await exists())) return json({ error: 'not found' }, 404);
      await db.prepare('UPDATE licenses SET name=COALESCE(?2,name), grace=COALESCE(?3,grace), message=COALESCE(?4,message) WHERE id=?1')
        .bind(id, b.name == null ? null : text1(b.name, 80), b.grace == null ? null : Math.min(Math.max(int(b.grace, -1), -1), 3650), b.message == null ? null : text1(b.message, 300)).run();
      return json({ ok: true });
    }
    case 'delete': {
      // Forgets the record only. A unit keeps the licence file it already has: to cut a customer off, revoke instead.
      const bad = needId();
      if (bad) return bad;
      await db.prepare("UPDATE licenses SET status='deleted' WHERE id=?1").bind(id).run();
      return json({ ok: true });
    }
    case 'userCreate': {
      const user = cleanUser(b.user);
      if (!USER_RE.test(user)) return json({ error: 'bad user' }, 400);
      if (!goodPass(b.pass)) return json({ error: 'bad password' }, 400);
      try { await db.prepare('INSERT INTO users(user, pass, created, fails, locked) VALUES(?1,?2,?3,0,0)').bind(user, await hashPass(b.pass), now).run(); } catch { return json({ error: 'exists' }, 409); }
      return json({ ok: true, user });
    }
    case 'userPass': {
      const user = cleanUser(b.user);
      if (!goodPass(b.pass)) return json({ error: 'bad password' }, 400);
      const r = await db.prepare('UPDATE users SET pass=?2, fails=0, locked=0 WHERE user=?1').bind(user, await hashPass(b.pass)).run();
      if (!r.meta.changes) return json({ error: 'not found' }, 404);
      await db.prepare('DELETE FROM sessions WHERE user=?1').bind(user).run();
      return json({ ok: true });
    }
    case 'userDelete': {
      const user = cleanUser(b.user);
      await db.prepare("UPDATE licenses SET user='' WHERE user=?1").bind(user).run();
      await db.prepare('DELETE FROM sessions WHERE user=?1').bind(user).run();
      await db.prepare('DELETE FROM users WHERE user=?1').bind(user).run();
      return json({ ok: true });
    }
    case 'userList': {
      const rows = await db.prepare("SELECT u.user, u.created, (SELECT COUNT(*) FROM licenses l WHERE l.user=u.user AND l.status!='deleted') AS licenses FROM users u ORDER BY u.created DESC LIMIT 500").all();
      return json({ ok: true, users: rows.results });
    }
    case 'assign': {
      const bad = needId();
      if (bad) return bad;
      if (!(await exists())) return json({ error: 'not found' }, 404);
      const user = cleanUser(b.user);
      if (user && !(await db.prepare('SELECT user FROM users WHERE user=?1').bind(user).first())) return json({ error: 'no such user' }, 404);
      await db.prepare('UPDATE licenses SET user=?2 WHERE id=?1').bind(id, user).run();
      return json({ ok: true });
    }
    case 'setFile': {
      const bad = needId();
      if (bad) return bad;
      if (!(await exists())) return json({ error: 'not found' }, 404);
      const file = text1(b.file, 8192).trim();
      if (!file) return json({ error: 'file needed' }, 400);
      await db.prepare('UPDATE licenses SET file=?2 WHERE id=?1').bind(id, file).run();
      return json({ ok: true });
    }
    case 'setLatest': {
      const l = { code: int(b.code), name: text1(b.name, 20), url: text1(b.url, 500), sha256: text1(b.sha256, 64).toLowerCase(), notes: text1(b.notes, 2000) };
      if (l.code > 0 && (!l.url.startsWith('https://') || !/^[0-9a-f]{64}$/.test(l.sha256))) return json({ error: 'https url and sha256 needed' }, 400);
      await db.prepare('INSERT INTO meta(k,v) VALUES(\'latest\',?1) ON CONFLICT(k) DO UPDATE SET v=?1').bind(JSON.stringify(l)).run();
      return json({ ok: true });
    }
    case 'getNotes':
      return json({ ok: true, notes: (await meta(env, 'notes')) || '' });
    case 'setNotes': {
      // The release notes the apps show next to "update"; empty = the notes written in the build.
      await db.prepare("INSERT INTO meta(k,v) VALUES('notes',?1) ON CONFLICT(k) DO UPDATE SET v=?1").bind(text1(b.notes, 2000)).run();
      return json({ ok: true });
    }
    case 'setBase': {
      const base = text1(b.base, 200);
      if (base && !base.startsWith('https://')) return json({ error: 'https only' }, 400);
      await db.prepare("INSERT INTO meta(k,v) VALUES('base',?1) ON CONFLICT(k) DO UPDATE SET v=?1").bind(base).run();
      return json({ ok: true });
    }
    default:
      return json({ error: 'unknown action' }, 400);
  }
}

export async function handle(request, env) {
  const url = new URL(request.url);
  if (request.method === 'GET' && (url.pathname === '/' || url.pathname === '/api/ping')) return json({ ok: true, service: 'carlink' });
  if (request.method === 'GET' && url.pathname === '/api/latest') return latestPublic(env);
  if (request.method === 'GET' && url.pathname.startsWith('/dl/')) return download(env, decodeURIComponent(url.pathname.slice(4)));
  if (request.method !== 'POST') return json({ error: 'not found' }, 404);
  try {
    if (url.pathname === '/api/check') return await check(env, request);
    if (url.pathname === '/api/admin') return await admin(env, request);
    if (url.pathname === '/api/account/login') return await login(env, request);
    if (url.pathname === '/api/account/licenses') return await myLicenses(env, request);
    if (url.pathname === '/api/account/logout') return await logout(env, request);
  } catch (e) {
    console.error('server error', e);
    return json({ error: 'server error' }, 500);
  }
  return json({ error: 'not found' }, 404);
}

export default { fetch: handle };
