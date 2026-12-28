// Car Launcher licence server: a Cloudflare Worker + D1 (SQLite). No dependencies.
//
//   POST /api/check  (units)  -> a reply signed with SERVER_PRIVATE_KEY: how this unit's licence stands, the newest version, a message.
//   POST /api/account/login | licenses | logout  (customers) -> a user name and password give a session; the licences made for that user
//   POST /api/chat/open | send | poll  (customers' phones) -> the chat with the owner, see chatOpen
//   POST /api/admin  (owner)  -> list / create / renew / revoke / ... ; the body is signed on the owner's phone with the owner key
//                                (header X-Sig = 64-byte ECDSA P-256 signature as hex), so there is no password to steal.
//
// Secrets: SERVER_PRIVATE_KEY (wrangler secret); FCM_SERVICE_ACCOUNT (optional: the Firebase service account JSON, for chat push). Variable: OWNER_PUBLIC_KEY (hex, see wrangler.toml).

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
  // Streamed, not read into memory first: the phone apps are ~14 MB.
  const body = await env.APKS.get('apk:' + name, 'stream');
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
    // The extra tools the owner switched on for this licence (signed with the rest, so the screen can trust it).
    if (payload.status === 'active') payload.features = effectiveFeatures(lic.features, await featuresAll(env));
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

async function admin(env, req, ctx) {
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
      return json({ ok: true, now, total: total.n, rows: rows.results, latest: await meta(env, 'latest'), base: await meta(env, 'base'), featuresAll: await featuresAll(env) });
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
    case 'features': {
      // One licence's own choice per tool: "live" = on, "-live" = off, neither = as the switch for everyone says.
      const bad = needId();
      if (bad) return bad;
      if (!(await exists())) return json({ error: 'not found' }, 404);
      const list = cleanFeatures(b.features, true);
      await db.prepare('UPDATE licenses SET features=?2 WHERE id=?1').bind(id, list.join(',')).run();
      return json({ ok: true, features: list });
    }
    case 'featuresAll': {
      // The switch for every activated screen (b.features given = set it; otherwise only read it).
      if (Array.isArray(b.features)) await db.prepare("INSERT INTO meta(k,v) VALUES('features_all',?1) ON CONFLICT(k) DO UPDATE SET v=?1").bind(JSON.stringify(cleanFeatures(b.features, false))).run();
      return json({ ok: true, features: await featuresAll(env) });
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
    case 'siteGet': {
      const c = await loadSite(env);
      const texts = {}, custom = {};
      for (const lang of ['ar', 'en']) { texts[lang] = {}; custom[lang] = Object.keys(c.ov[lang]); for (const [, path] of FIELDS) texts[lang][path] = String(getPath(c.T[lang], path) ?? ''); }
      const plans = c.site.plans.map((p) => ({ ...p, name: T.ar.plans[p.id][0] }));
      return json({ ok: true, site: { demo: c.site.demo, currency: c.site.currency, whatsapp: c.site.contact.whatsapp, email: c.site.contact.email, plans, parts: c.site.parts },
        fields: FIELDS.map(([section, path, label, long]) => ({ section, path, label, long })), texts, custom });
    }
    case 'siteSet': {
      // Only what is sent changes. A text sent empty goes back to the default wording.
      let st = {};
      try { st = JSON.parse((await meta(env, 'site')) || '{}') || {}; } catch { st = {}; }
      st.site = st.site || {}; st.ov = st.ov || { ar: {}, en: {} };
      const o = b.site || {};
      if ('demo' in o) st.site.demo = !!o.demo;
      if (o.currency) st.site.currency = { ar: textOf(o.currency.ar).slice(0, 12), en: textOf(o.currency.en).slice(0, 12) };
      if ('whatsapp' in o) { const w = String(o.whatsapp || '').replace(/[\s+()-]/g, ''); if (w && !/^\d{8,15}$/.test(w)) return json({ error: 'bad whatsapp' }, 400); st.site.whatsapp = w; }
      if ('email' in o) { const e = String(o.email || '').trim(); if (e && !/^[^\s@<>"']+@[^\s@<>"']+$/.test(e)) return json({ error: 'bad email' }, 400); st.site.email = e.slice(0, 120); }
      if (Array.isArray(o.plans)) {
        st.site.plans = st.site.plans || [];
        for (const q of o.plans) {
          const base = SITE.plans.find((x) => x.id === (q && q.id));
          if (!base) return json({ error: 'bad plan' }, 400);
          const sw = Number(q.software);
          if (!(sw >= 0 && sw <= 100000)) return json({ error: 'bad price' }, 400);
          st.site.plans = st.site.plans.filter((x) => x.id !== base.id).concat([{ id: base.id, software: Math.round(sw * 1000) / 1000 }]);
        }
      }
      if (Array.isArray(o.parts)) {
        // The whole list is sent: a part left out is removed; a new one (id 0) gets the next free number.
        if (o.parts.length > 12) return json({ error: 'too many parts' }, 400);
        let next = Math.max(0, ...o.parts.map((x) => Math.trunc(Number(x && x.id)) || 0)) + 1;
        const list = [];
        for (const x of o.parts) {
          const price = Number(x && x.price), stock = Number(x && x.stock), lead = Number(x && x.lead);
          if (!textOf(x && x.ar) && !textOf(x && x.en)) return json({ error: 'bad part' }, 400);
          if (!(price >= 0 && price <= 100000) || !Number.isInteger(stock) || stock < -9999 || stock > 99999 || !Number.isInteger(lead) || lead < 0 || lead > 365) return json({ error: 'bad part' }, 400);
          list.push({ id: Math.trunc(Number(x.id)) >= 1 ? Math.trunc(Number(x.id)) : next++, ar: x.ar, en: x.en, price, stock, lead });
        }
        st.site.parts = cleanParts(list);
      }
      for (const lang of ['ar', 'en']) {
        const t = (b.texts && b.texts[lang]) || {};
        st.ov[lang] = st.ov[lang] || {};
        for (const path of Object.keys(t)) {
          if (!FIELD_PATHS.has(path)) return json({ error: 'bad field' }, 400);
          const v = textOf(t[path]);
          if (v) st.ov[lang][path] = v; else delete st.ov[lang][path];
        }
      }
      await db.prepare("INSERT INTO meta(k,v) VALUES('site',?1) ON CONFLICT(k) DO UPDATE SET v=?1").bind(JSON.stringify(st)).run();
      return json({ ok: true });
    }
    case 'renewalList': {
      const st = ['new', 'approved', 'rejected'].includes(b.status) ? b.status : null;
      const rows = await db.prepare('SELECT id,created,device,licence,name,plan,price,currency,phone,note,status,reply,LENGTH(receipt) AS rsize FROM renewals WHERE (?1 IS NULL OR status=?1) ORDER BY id DESC LIMIT ?2').bind(st, Math.min(Math.max(int(b.limit, 100), 1), 300)).all();
      return json({ ok: true, requests: rows.results });
    }
    case 'renewalReceipt': {
      const r = await db.prepare('SELECT receipt FROM renewals WHERE id=?1').bind(int(b.oid)).first();
      return r ? json({ ok: true, receipt: r.receipt }) : json({ error: 'not found' }, 404);
    }
    case 'renewalSet': {
      const r = await db.prepare('SELECT * FROM renewals WHERE id=?1').bind(int(b.oid)).first();
      if (!r) return json({ error: 'not found' }, 404);
      if (r.status !== 'new') return json({ error: 'already decided' }, 409);
      const reply = text1(b.reply, 200);
      if (b.status === 'rejected') {
        await db.prepare("UPDATE renewals SET status='rejected', reply=?2 WHERE id=?1").bind(r.id, reply).run();
        return json({ ok: true });
      }
      if (b.status !== 'approved') return json({ error: 'bad request' }, 400);
      const lic = await db.prepare("SELECT id, type, exp FROM licenses WHERE device=?1 AND status!='deleted' ORDER BY created DESC LIMIT 1").bind(r.device).first();
      if (!lic) return json({ error: 'not found' }, 404);
      if (r.plan === 'life') {
        await db.prepare("UPDATE licenses SET type='open', exp=0, status='active', revoked_at=0 WHERE id=?1").bind(lic.id).run();
      } else {
        // a year from the end of the current one when it still runs, otherwise a year from today
        const exp = Math.max(now, lic.type === 'annual' ? lic.exp : 0) + 365 * DAY;
        await db.prepare("UPDATE licenses SET type='annual', exp=?2, status='active', revoked_at=0 WHERE id=?1").bind(lic.id, exp).run();
      }
      await db.prepare("UPDATE renewals SET status='approved', reply=?2 WHERE id=?1").bind(r.id, reply).run();
      return json({ ok: true });
    }
    case 'orderList': {
      const st = ORDER_STATUS.includes(b.status) ? b.status : null;
      const rows = await db.prepare('SELECT id,created,name,phone,email,city,plan,part,price,currency,device,note,lang,status FROM orders WHERE (?1 IS NULL OR status=?1) ORDER BY id DESC LIMIT ?2').bind(st, Math.min(Math.max(int(b.limit, 100), 1), 500)).all();
      const conf = await loadSite(env);
      return json({ ok: true, orders: rows.results.map((o) => { const pt = conf.site.parts.find((x) => x.id === o.part); return { ...o, partName: o.part ? (pt ? pt.ar : '#' + o.part) : '' }; }) });
    }
    case 'orderSet': {
      const st = ORDER_STATUS.includes(b.status) ? b.status : null;
      if (!st || int(b.oid) <= 0) return json({ error: 'bad request' }, 400);
      const old = await db.prepare('SELECT status, part FROM orders WHERE id=?1').bind(int(b.oid)).first();
      if (!old) return json({ error: 'not found' }, 404);
      await db.prepare('UPDATE orders SET status=?2 WHERE id=?1').bind(int(b.oid), st).run();
      // One part leaves the shelf when an order is confirmed (or done), and comes back if that is undone.
      const was = COUNTED.includes(old.status), is = COUNTED.includes(st);
      if (old.part > 0 && was !== is) await adjustStock(env, old.part, is ? -1 : 1);
      return json({ ok: true });
    }
    case 'chatList': {
      const rows = await db.prepare(`SELECT c.id, c.created, c.last, c.name, c.device, c.user, c.info, c.status, c.hint, c.un_o, c.un_c,
          (SELECT body FROM chat_msgs m WHERE m.chat=c.id ORDER BY m.id DESC LIMIT 1) AS lastBody,
          (SELECT sender FROM chat_msgs m WHERE m.chat=c.id ORDER BY m.id DESC LIMIT 1) AS lastFrom,
          (SELECT h.name FROM chats h WHERE h.id=c.hint) AS hintName
        FROM chats c WHERE c.status!='merged' ORDER BY c.last DESC LIMIT ?1`).bind(Math.min(Math.max(int(b.limit, 100), 1), 300)).all();
      const un = await db.prepare("SELECT COALESCE(SUM(un_o),0) AS n FROM chats WHERE status!='merged'").first();
      const files = { used: await filesWaiting(db, now), cap: FILE_CAP };
      const off = await chatOff(env);
      return json({ ok: true, now, unread: un.n, files, off: !!off, note: off ? off.note : '', chats: rows.results.map((c) => ({ ...c, lastBody: String(c.lastBody || '').startsWith(FILE_MARK) ? c.lastBody : String(c.lastBody || '').slice(0, 120) })) });
    }
    case 'chatUnread': {
      const un = await db.prepare("SELECT COALESCE(SUM(un_o),0) AS n, COALESCE(MAX(last),0) AS last FROM chats WHERE status!='merged' AND un_o>0").first();
      return json({ ok: true, unread: un.n, last: un.last });
    }
    case 'chatGet': {
      const c = await db.prepare('SELECT id, created, last, name, device, user, info, status, hint, rev FROM chats WHERE id=?1').bind(int(b.cid)).first();
      if (!c) return json({ error: 'not found' }, 404);
      if (c.status === 'merged') return json({ error: 'merged' }, 410);
      await db.prepare('UPDATE chats SET un_o=0 WHERE id=?1').bind(c.id).run();
      return json({ ok: true, chat: c, messages: await chatMessages(db, c.id, Math.max(int(b.after), 0)) });
    }
    case 'chatReply': {
      const c = await db.prepare('SELECT id, status FROM chats WHERE id=?1').bind(int(b.cid)).first();
      if (!c || c.status === 'merged') return json({ error: 'not found' }, 404);
      const body = chatBody(b.body);
      if (!body) return json({ error: 'bad request' }, 400);
      await db.prepare("INSERT INTO chat_msgs(chat, created, sender, body) VALUES(?1, ?2, 'o', ?3)").bind(c.id, now, body).run();
      await db.prepare("UPDATE chats SET last=?2, un_c=un_c+1, un_o=0, status=CASE WHEN status='closed' THEN 'open' ELSE status END WHERE id=?1").bind(c.id, now).run();
      const m = await db.prepare("SELECT id, created FROM chat_msgs WHERE chat=?1 AND sender='o' ORDER BY id DESC LIMIT 1").bind(c.id).first();
      await later(ctx, () => pushToCustomer(env, c.id, body, m.id));
      return json({ ok: true, id: m.id, created: m.created });
    }
    case 'chatSwitch': {
      // off: customers cannot write (the owner still can), and they read `note`
      if (b.off) await db.prepare("INSERT INTO meta(k,v) VALUES('chat_off',?1) ON CONFLICT(k) DO UPDATE SET v=?1").bind(JSON.stringify({ note: chatLine(b.note, 300) })).run();
      else await db.prepare("DELETE FROM meta WHERE k='chat_off'").run();
      return json({ ok: true });
    }
    case 'chatFileTicket': {
      // the owner's app may then upload one file into this chat (within 10 minutes)
      const c = await db.prepare('SELECT id, status FROM chats WHERE id=?1').bind(int(b.cid)).first();
      if (!c || c.status === 'merged') return json({ error: 'not found' }, 404);
      const t = hex(crypto.getRandomValues(new Uint8Array(16)));
      await db.prepare("INSERT INTO chat_files(id, chat, sender, size, created, expires) VALUES(?1, ?2, 'o', -1, ?3, ?4)").bind(t, c.id, now, now + 600000).run();
      return json({ ok: true, ticket: t });
    }
    case 'chatMerge': {
      // `from` (usually the newer chat) goes into `into`: its messages and phones move over and it disappears from the list.
      const from = await db.prepare('SELECT * FROM chats WHERE id=?1').bind(int(b.from)).first();
      const into = await db.prepare('SELECT * FROM chats WHERE id=?1').bind(int(b.into)).first();
      if (!from || !into || from.id === into.id || from.status === 'merged' || into.status === 'merged') return json({ error: 'bad request' }, 400);
      await db.prepare('UPDATE chat_msgs SET chat=?2 WHERE chat=?1').bind(from.id, into.id).run();
      await db.prepare('UPDATE chat_fps SET chat=?2 WHERE chat=?1').bind(from.id, into.id).run();
      await db.prepare(`UPDATE chats SET rev=rev+1, last=MAX(last, ?2), un_o=un_o+?3, un_c=un_c+?4,
          name=CASE WHEN name='' THEN ?5 ELSE name END, device=CASE WHEN device='' THEN ?6 ELSE device END, user=CASE WHEN user='' THEN ?7 ELSE user END,
          info=CASE WHEN ?8!='' THEN ?8 ELSE info END, status=CASE WHEN status='blocked' OR ?9='blocked' THEN 'blocked' ELSE 'open' END, hint=CASE WHEN hint=?10 THEN 0 ELSE hint END WHERE id=?1`)
        .bind(into.id, from.last, from.un_o, from.un_c, from.name, from.device, from.user, from.last > into.last ? from.info : '', from.status, from.id).run();
      await db.prepare("UPDATE chats SET status='merged', into_id=?2, hint=0, un_o=0, un_c=0 WHERE id=?1").bind(from.id, into.id).run();
      await db.prepare('UPDATE chats SET hint=CASE WHEN id=?2 THEN 0 ELSE ?2 END WHERE hint=?1').bind(from.id, into.id).run();
      return json({ ok: true, into: into.id });
    }
    case 'chatHintClear': {
      await db.prepare('UPDATE chats SET hint=-1 WHERE id=?1').bind(int(b.cid)).run();
      return json({ ok: true });
    }
    case 'chatPush': {
      // the owner's phone gives its push token: up to 5 phones are told of new messages
      const push = String(b.push || '');
      if (!PUSH_RE.test(push)) return json({ error: 'bad request' }, 400);
      await setOwnerPushTokens(env, [push, ...(await ownerPushTokens(env)).filter((t) => t !== push)]);
      return json({ ok: true });
    }
    case 'installList': {
      const q = `%${text1(b.q, 40).replace(/[%_]/g, '')}%`;
      const rows = await db.prepare(`SELECT i.fp, i.created, i.last, i.name, i.device, i.ver, i.push!='' AS push, i.lock,
          (SELECT c.name FROM chat_fps f JOIN chats c ON c.id=f.chat WHERE f.fp=i.fp) AS chatName
        FROM installs i WHERE i.name LIKE ?1 OR i.device LIKE ?1 OR i.ver LIKE ?1 ORDER BY i.last DESC LIMIT 500`).bind(q).all();
      const n = await db.prepare("SELECT COUNT(*) AS n, COALESCE(SUM(push!=''),0) AS p FROM installs").first();
      return json({ ok: true, total: n.n, reachable: n.p, installs: rows.results.map((r) => ({ ...r, push: !!r.push, chatName: r.chatName || '' })) });
    }
    case 'installLock': {
      // The owner closes (1) or opens (2) one customer app, or gives it back to the licence (0); the app hears it at once when it can be reached.
      const fp = String(b.fp || ''), lock = Number(b.lock);
      if (!FP_RE.test(fp) || ![0, 1, 2].includes(lock)) return json({ error: 'bad request' }, 400);
      const i = await db.prepare('SELECT push FROM installs WHERE fp=?1').bind(fp).first();
      if (!i) return json({ error: 'not found' }, 404);
      await db.prepare('UPDATE installs SET lock=?2 WHERE fp=?1').bind(fp, lock).run();
      if (i.push && env.FCM_SERVICE_ACCOUNT) await later(ctx, async () => {
        const dead = await fcmSend(env, [i.push], { type: 'lock', lock: String(lock) });
        if (dead.length) await db.prepare("UPDATE installs SET push='' WHERE fp=?1").bind(fp).run();
      });
      return json({ ok: true });
    }
    case 'notify': {
      // to: "all" (every customer app, through the topic) or one install's fingerprint
      const title = chatLine(b.title, 80), body = chatBody(b.body).slice(0, 500), to = String(b.to || '');
      if (!title || !body || !(to === 'all' || FP_RE.test(to))) return json({ error: 'bad request' }, 400);
      if (!env.FCM_SERVICE_ACCOUNT) return json({ error: 'push off' }, 503);
      const data = { type: 'notice', title, body };
      let sent = 0;
      if (to === 'all') sent = (await fcmTopic(env, 'all', data)) ? 1 : 0;
      else {
        const i = await db.prepare('SELECT push FROM installs WHERE fp=?1').bind(to).first();
        if (!i || !i.push) return json({ error: 'no push' }, 404);
        const dead = await fcmSend(env, [i.push], data);
        if (dead.length) { await db.prepare("UPDATE installs SET push='' WHERE fp=?1").bind(to).run(); return json({ error: 'gone' }, 410); }
        sent = 1;
      }
      if (!sent) return json({ error: 'push failed' }, 502);
      await db.prepare('INSERT INTO notices(created, title, body, target) VALUES(?1, ?2, ?3, ?4)').bind(now, title, body, to).run();
      return json({ ok: true });
    }
    case 'noticeList': {
      const base = `SELECT n.id, n.created, n.title, n.body, n.target, i.name, i.device,
          CASE WHEN n.target='all' THEN (SELECT COUNT(*) FROM installs WHERE created<=n.created) ELSE 1 END AS recipients`;
      const tail = ` FROM notices n LEFT JOIN installs i ON i.fp=n.target ORDER BY n.id DESC LIMIT 50`;
      let rows;
      try { rows = await db.prepare(base + `, (SELECT COUNT(*) FROM notice_reads r WHERE r.notice_id=n.id) AS reads` + tail).all(); }
      catch { rows = await db.prepare(base + `, -1 AS reads` + tail).all(); } // a database before notice_reads
      return json({ ok: true, notices: rows.results.map((r) => ({ ...r, name: r.name || '', device: r.device || '' })) });
    }
    case 'noticeReads': {
      // who read one notice, and when
      const rows = await db.prepare(`SELECT r.fp, r.at, i.name, i.device,
          (SELECT c.name FROM chat_fps f JOIN chats c ON c.id=f.chat WHERE f.fp=r.fp) AS chatName
        FROM notice_reads r LEFT JOIN installs i ON i.fp=r.fp WHERE r.notice_id=?1 ORDER BY r.at DESC LIMIT 500`).bind(int(b.id)).all();
      return json({ ok: true, reads: rows.results.map((r) => ({ fp: r.fp, at: r.at, name: r.name || '', device: r.device || '', chatName: r.chatName || '' })) });
    }
    case 'noticeResend': {
      // the notice again, as a push, to the recipients that have not read it yet (it is still in their list); no new notice is made
      const n = await db.prepare('SELECT id, created, title, body, target FROM notices WHERE id=?1').bind(int(b.id)).first();
      if (!n) return json({ error: 'not found' }, 404);
      if (!env.FCM_SERVICE_ACCOUNT) return json({ error: 'push off' }, 503);
      const all = n.target === 'all';
      let rows;
      try {
        rows = await db.prepare(`SELECT i.fp, i.push FROM installs i WHERE ${all ? 'i.created<=?2' : 'i.fp=?2'} AND i.push!=''
          AND i.fp NOT IN (SELECT fp FROM notice_reads WHERE notice_id=?1) ORDER BY i.last DESC LIMIT 40`).bind(n.id, all ? n.created : n.target).all();
      } catch { return json({ error: 'not ready' }, 503); } // a database before notice_reads
      const tokens = rows.results.map((r) => r.push);
      const dead = await fcmSend(env, tokens, { type: 'notice', title: n.title, body: n.body });
      for (const t of dead) await db.prepare("UPDATE installs SET push='' WHERE push=?1").bind(t).run();
      return json({ ok: true, sent: tokens.length - dead.length });
    }
    case 'noticeDelete': {
      // gone for the owner and from every customer list
      const id = int(b.id);
      const r = await db.prepare('DELETE FROM notices WHERE id=?1').bind(id).run();
      if (!r.meta.changes) return json({ error: 'not found' }, 404);
      try { await db.prepare('DELETE FROM notice_reads WHERE notice_id=?1').bind(id).run(); } catch { /* a database before notice_reads */ }
      return json({ ok: true });
    }
    case 'chatStatus': {
      if (!['open', 'closed', 'blocked'].includes(b.status)) return json({ error: 'bad request' }, 400);
      const r = await db.prepare("UPDATE chats SET status=?2 WHERE id=?1 AND status!='merged'").bind(int(b.cid), b.status).run();
      return r.meta.changes ? json({ ok: true }) : json({ error: 'not found' }, 404);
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


// ---- the public website: apps, services and plans (with the OBD part or without it), and an order form ----
// Every price below is a TEST number (demo: true shows a notice on the page). Change the numbers here, set demo to false, and deploy.
export const SITE = {
  demo: true,
  currency: { ar: 'ر.ع', en: 'OMR' },
  contact: { whatsapp: '', email: '' }, // e.g. whatsapp: '96890000000' adds a WhatsApp button; email: 'you@example.com' adds a mail link
  plans: [
    { id: 'annual', software: 9, withPart: 14 },
    { id: 'life', software: 25, withPart: 30 },
  ],
  // The parts that can be ordered with a plan: the price is added to the plan's price; stock counts what is on the shelf; lead = days a customer waits when it is out of stock.
  parts: [{ id: 1, ar: 'قارئ OBD بلوتوث', en: 'Bluetooth OBD reader', price: 5, stock: 10, lead: 7 }],
};

const T = {
  ar: {
    dir: 'rtl', lang: 'ar', other: '/en', otherName: 'English', title: 'Car Launcher | اجعل شاشة سيارتك ذكية',
    desc: 'واجهة عربية لشاشات السيارات العاملة بنظام أندرويد: لوحة قيادة، وقراءة مباشرة لبيانات السيارة عبر OBD، وخرائط تعمل دون إنترنت، وتنبيهات، ورحلات واستهلاك وقود، وتطبيق للهاتف.',
    demo: 'الأسعار المعروضة تجريبية، وستتغير قبل الإطلاق.',
    nav: ['الخدمات', 'التطبيقات', 'الخطط', 'اطلب الآن'],
    hero1: 'شاشة سيارتك عادية ومملة؟', hero2: 'اجعلها ذكية بالكامل', heroP: 'لوحة قيادة متكاملة، وقراءة مباشرة لبيانات السيارة، وخرائط تعمل دون إنترنت، وتنبيهات تحميك. كل ذلك بالعربية وفي شاشة واحدة.',
    cta: 'استعرض الخطط', cta2: 'نزّل التطبيق',
    fh: 'الخدمات', feats: [
      ['dash', 'لوحة قيادة متكاملة', 'السرعة، ودوران المحرك وحرارته، واستهلاك الوقود، والخريطة في شاشة واحدة، مع أشكال متعددة للعدّادات.'],
      ['obd', 'قراءة مباشرة عبر OBD', 'صِل قارئ OBD بالبلوتوث لتعرض الشاشة حرارة المحرك وحمله وجهد البطارية واستهلاك الوقود.'],
      ['map', 'خرائط دون إنترنت', 'خريطة حيّة تتبع مسارك، وتنزيل منطقتك كاملة، وحفظ الأماكن المفضلة، وبدء الرحلة بلمسة واحدة.'],
      ['alert', 'تنبيهات ذكية', 'إنذار صوتي ومرئي عند تجاوز السرعة أو ارتفاع حرارة المحرك أو ضعف البطارية.'],
      ['fuel', 'الرحلات والاستهلاك', 'تُسجَّل كل رحلة تلقائياً مع استهلاك الوقود وتكلفتها، إضافة إلى تقرير شهري جاهز.'],
      ['tools', 'الفحص والصيانة', 'افحص أعطال السيارة بلمسة واحدة، وتلقَّ تذكيراً بمواعيد تغيير الزيت والمرشّحات والإطارات.'],
      ['music', 'الترفيه', 'مقاطع صوتية ومرئية ويوتيوب أثناء توقف السيارة.'],
      ['phone', 'تطبيق الهاتف', 'اعرف موقع سيارتك، وأرسل الملفات إلى الشاشة واستقبلها، وشغّل الصوتيات، وتابع رحلاتك.'],
    ],
    ah: 'التطبيقات', apps: [
      ['unit', 'تطبيق الشاشة', 'Car Launcher على شاشة السيارة (أندرويد 8 فأحدث).'],
      ['link', 'تطبيق الهاتف', 'موقع السيارة، والملفات، والمشغّل، والرحلات من هاتفك.'],
    ],
    dl: 'تنزيل', ver: 'الإصدار',
    ph: 'الخطط والأسعار', phSub: 'اختر الخطة المناسبة، مع القطعة أو بدونها.',
    tWith: 'مع القطعة', tWithout: 'بدون القطعة',
    partH: 'نوع القطعة', noPartOpt: 'بدون قطعة', inStock: 'متوفرة', outStock: 'غير متوفرة حالياً، تصل خلال {n} يوم', waitNote: 'القطعة غير متوفرة حالياً، وتصلك خلال {n} يوم تقريباً.',
    partNote: 'القطعة: قارئ OBD يعمل بالبلوتوث، جاهز للربط بالشاشة. (سيُؤكَّد الطراز والتفاصيل لاحقاً.)',
    noPartNote: 'بدون القطعة: مناسبة لمن يملك قارئ OBD يعمل بالبلوتوث، أو لا يحتاج إلى قراءة بيانات السيارة.',
    plans: { annual: ['سنوية', 'ترخيص لمدة سنة، قابل للتجديد عند الحاجة.'], life: ['مدى الحياة', 'دفعة واحدة دون تجديد.'] },
    incl: ['جميع مزايا التطبيق', 'التحديثات من الخادم', 'تطبيق الهاتف', 'الدعم عبر واتساب'], per: { annual: '/ سنة', life: 'دفعة واحدة' },
    pick: 'اطلب هذه الخطة',
    oh: 'اطلب الآن', oSub: 'اترك بياناتك وسنتواصل معك لتأكيد الطلب. لا يتم أي دفع عبر الموقع.',
    f: { name: 'الاسم', phone: 'رقم الجوال / واتساب', email: 'البريد الإلكتروني (اختياري)', city: 'المدينة', gov: 'المحافظة', wil: 'الولاية', addr: 'العنوان (الحي، الشارع، أقرب معلم)', pick: 'اختر', shipH: 'عنوان التوصيل (مطلوب عند طلب القطعة)', plan: 'الخطة', part: 'مع القطعة', device: 'رقم الشاشة (اختياري)', deviceHint: 'يظهر في التطبيق بالصيغة AB12-CD34-EF56', note: 'ملاحظات (اختياري)', send: 'إرسال الطلب', total: 'السعر' },
    ok: 'تم استلام طلبك، ورقمه', okTail: 'وسنتواصل معك قريباً.', err: 'تعذّر إرسال الطلب. تحقّق من البيانات وأعد المحاولة.', srv: 'الخدمة غير متاحة مؤقتاً. حاول لاحقاً أو تواصل معنا مباشرة.', wait: 'تحقّق من الاسم ورقم الجوال والمدينة، وعنوان التوصيل عند طلب القطعة.', badDev: 'رقم الشاشة غير صحيح. يتكون من 12 حرفاً وأرقاماً (من 0 إلى 9 ومن A إلى F فقط) بالصيغة AB12-CD34-EF56، وهو ظاهر في إعدادات الشاشة. اتركه فارغاً إن لم تعرفه.', many: 'عدد الطلبات كبير. أعد المحاولة بعد قليل.',
    faqH: 'أسئلة شائعة', faq: [
      ['هل أحتاج إلى القطعة؟', 'يعمل التطبيق دونها بوصفه واجهة ولوحة قيادة وخرائط. وتضيف القطعة (قارئ OBD) القراءة المباشرة لبيانات السيارة، كالحرارة والبطارية وأكواد الأعطال.'],
      ['هل يعمل دون إنترنت؟', 'نعم، تعمل الخرائط التي تنزّلها دون إنترنت. أما التحديثات والتفعيل فيتطلبان اتصالاً.'],
      ['كيف يُفعَّل الترخيص؟', 'ترسل إلينا رقم الشاشة فنجهّز الترخيص، ثم يُثبَّت تلقائياً على الشاشة عند أول اتصال بالإنترنت.'],
      ['هل الدفع عبر الموقع؟', 'لا. تترك طلبك ونتواصل معك لتأكيده وترتيب الدفع والتسليم.'],
    ],
    sh: 'لقطات من التطبيق',
    shots: [
      ['تخصيص المظهر', 'اختر شكل العدّادات والألوان الذي يناسب ذوقك.'],
      ['خريطة حيّة', 'تتبّع مسارك على الخريطة، وتعمل دون إنترنت بعد تنزيل منطقتك.'],
      ['تنبيهات واضحة', 'لافتة بالسرعة المسموحة وتحذير فوري عند تجاوزها.'],
      ['في جيبك', 'تطبيق الهاتف: موقع السيارة والملفات والمشغّل والرحلات.'],
    ],
    agree: 'أوافق على',
    pol: {
      h: 'السياسات والخصوصية', updated: 'آخر تحديث: ديسمبر 2026', intro: "باستعمالك لتطبيق الشاشة (Car Launcher) أو تطبيق الهاتف المرافق، أو إتمامك لعملية الدفع، فإنك تقرّ بأهليتك القانونية وموافقتك الكاملة على هذه السياسات.", termsH: 'سياسات الاستخدام', privH: 'سياسة الخصوصية', back: 'العودة إلى الرئيسية', contactH: 'للتواصل',
      terms: [
        ["نطاق الخدمة والتوافق", "يشمل الاشتراك تطبيقين فقط: تطبيق الشاشة (Car Launcher) وتطبيق الهاتف المرافق، بالمزايا المتاحة فيهما وقت الاشتراك، ويعملان كمنظومة مرتبطة بشاشة واحدة محددة. يعتمد أداء التطبيقين وتوافق قراءات المركبة على إصدار نظام Android، ومواصفات عتاد الشاشة (الذاكرة والمعالج)، وسنة صنع السيارة وبروتوكول OBD2 المدعوم فيها. ولا يُعدّ عدم دعم مركبة معينة لبعض الحساسات أو ضعف أداء الشاشات ذات المواصفات المحدودة خللاً في التطبيق."],
        ["مصدر التحميل الرسمي", "يجب تحميل التطبيقين وتحديثاتهما من القنوات الرسمية المعتمدة لدينا فقط. ولا نتحمّل أي مسؤولية عن الأعطال أو المخاطر الأمنية الناتجة عن تثبيت نسخ معدّلة أو محمّلة من مصادر خارجية غير موثوقة."],
        ["المبلغ المدفوع وسياسة الاسترجاع", "أي مبلغ يُدفع، سواء كان قيمة الاشتراك أو ثمن القطعة (إن وُجدت)، لا يحق للمشترك استرداده بعد إتمام الدفع أو شحن القطعة، باستثناء حالات تعذّر تفعيل الترخيص لسبب تقني يعود للتطبيق خلال أول 3 أيام من الدفع."],
        ["القطعة المادية (OBD2) والضمان", "في حال شراء قطعة الفحص من خلالنا، يقتصر الضمان على العيوب المصنعية فقط عند الاستلام (خلال 7 أيام من تاريخ الوصول)، ولا يشمل سوء الاستخدام أو الكسر أو الأعطال الناتجة عن توصيلها بطريقة خاطئة أو تعرّضها للسوائل والحرارة العالية. وإن كانت القطعة غير متوفرة وقت الطلب فتُعرض مدة التوريد المتوقعة، وهي تقديرية وقد تتغير."],
        ["الخدمات الإضافية", "لا يحق للمشترك طلب خدمات أو مزايا إضافية غير الموجودة في التطبيقين، ولا طلب تطوير أو تخصيص خاص. وقد تُضاف مزايا جديدة عبر التحديثات وفق تقدير المالك."],
        ["خدمات يوتيوب والمحتوى", "تعمل خدمات يوتيوب عبر حساب المستخدم نفسه، وتخضع لشروط يوتيوب وجوجل وسياساتهما. ولا نتحمّل مسؤولية عدم عملها أو توقفها أو تغيّر أدائها نتيجة تحديثات الطرف الثالث. كما يتحمّل المستخدم وحده المسؤولية القانونية عن أي محتوى صوتي أو مرئي يشغّله أو ينقله عبر التطبيق."],
        ["الترخيص والتجديد ونقل الخدمة", "يرتبط الترخيص بالمعرّف الفريد للشاشة. عند انتهاء الترخيص السنوي تتوقف المزايا المرتبطة به بعد مهلة السماح الظاهرة في التطبيق، ويمكن التجديد بطلب من التطبيق بإدخال رقم الشاشة واسم المستخدم المسجل في الترخيص. وتُراجع طلبات التفعيل والتجديد وتُنفّذ خلال مدة أقصاها 48 ساعة. في حال استبدال الشاشة أو تغيّر معرّفها نتيجة ضبط المصنع أو تحديث النظام، يخضع نقل الترخيص لتقديرنا وقد يتطلب إثبات ملكية."],
        ["الاستخدام المصرّح به", "يُحظر محاولة فك تشفير التطبيق، أو إجراء هندسة عكسية له، أو تجاوز أنظمة الترخيص والحماية، أو مشاركة بيانات الحساب مع أطراف أخرى. ويحق لنا إيقاف الترخيص فوراً دون تعويض عند ثبوت أي محاولة تلاعب أو إساءة استخدام."],
        ["السلامة والتركيب والدقة", "قراءات السيارة (OBD2) والتنبيهات والخرائط للاسترشاد فقط، وقد لا تكون دقيقة دائماً. ويظل السائق مسؤولاً عن القيادة الآمنة والالتزام بأنظمة المرور، والتأكد من تركيب قطعة الفحص بشكل آمن لا يعيق حركة القدمين أو دواسات القيادة. ولا نتحمّل مسؤولية أي ضرر مروري أو أعطال كهربائية أو استهلاك لبطارية السيارة ناتج عن استخدام التطبيق أو تعديل إعدادات المصنع للشاشة أو ترك قطعة الفحص موصولة لفترات طويلة."],
        ["القوة القاهرة وتوافر الخدمة", "لا نتحمّل مسؤولية أي انقطاع مؤقت في خدمات الترخيص أو الخرائط أو يوتيوب ناتج عن ظروف خارجة عن إرادتنا، مثل انقطاع الإنترنت العام أو تعطل خوادم الاستضافة والخدمات السحابية الخارجية."],
        ["التحديثات والقانون الواجب التطبيق", "قد نحدّث التطبيقين أو نعدّل مزاياهما أو هذه السياسات في أي وقت، ويُعدّ استمرارك في الاستخدام موافقة على التعديلات. وتخضع هذه السياسات وتُفسّر وفقاً للأنظمة والقوانين المعمول بها في بلد المالك."],
      ],
      priv: [
        ["البيانات التي نجمعها", "• عند طلب الاشتراك: الاسم، رقم الجوال، البريد الإلكتروني (اختياري)، المدينة، رقم الشاشة (اختياري)، وملاحظاتك. وعند طلب قطعة: المحافظة والولاية وعنوان التوصيل.\n• عند طلب التجديد: رقم الشاشة، اسم المستخدم المسجل، الخطة، ورقم جوالك (اختياري).\n• لإدارة الترخيص والحسابات: رقم الشاشة، اسم العميل، حالة الترخيص، تاريخ آخر اتصال، رقم إصدار التطبيق، واسم المستخدم (وتُحفظ كلمة المرور بصيغة مجزّأة ومشفّرة)."],
        ["البيانات المالية وإيصالات الدفع", "لا نجمع أو نخزّن أي بيانات بطاقات بنكية أو حسابات دفع إلكترونية. وإن أُرفقت صورة إيصال دفع (في إصدار سابق من التطبيق) فتُستخدم حصرياً للتحقق المالي من عملية الاشتراك أو التجديد، وتُحفظ بصورة آمنة ومقيّدة الوصول."],
        ["عنوان الإنترنت (IP)", "لا نحفظ عنوان الإنترنت الخاص بك بصيغته الأصلية، بل نحتفظ بناتج تجزئة أحادية الاتجاه (One-way Hash) منه فقط، وذلك لتنظيم معدل الطلبات في الساعة ومنع إساءة الاستخدام."],
        ["البيانات والأذونات التي تبقى على جهازك", "الموقع الجغرافي، سجل الرحلات، قراءات السيارة الحية، والملفات المنقولة عبر البلوتوث أو الشبكة المحلية تُعالَج بالكامل على أجهزتك ولا تُرسَل إلى خوادمنا ولا نملك أي وصول تقني إليها."],
        ["أطراف ثالثة", "تُحمَّل بيانات الخرائط من خوادم OpenStreetMap (مما يتيح لها رؤية عنوان الإنترنت والمنطقة المعروضة على الخريطة)، وتعمل خدمات يوتيوب عبر حسابك لدى Google، كما يُستضاف خادم الترخيص والموقع لدى Cloudflare. وتخضع هذه الخدمات لسياسات الخصوصية المستقلة الخاصة بكل طرف."],
        ["كيف نستخدم البيانات", "نستخدم بياناتك حصرياً لإصدار التراخيص وتجديدها، والتواصل معك بشأن طلبك، وتقديم الدعم الفني. ولا نبيع بياناتك أو نشاركها مع أي جهة إعلانية أو تسويقية."],
        ["خصوصية القُصّر", "هذه الخدمة موجّهة للبالغين ومالكي المركبات فقط، ولا نجمع عن قصد أي بيانات شخصية لمن هم دون السن القانوني للقيادة."],
        ["الاحتفاظ بالبيانات وحذفها", "نحتفظ ببيانات الطلب والترخيص ما دام الاشتراك قائماً ولمدة تصل إلى 12 شهراً بعد انتهائه لتسهيل عملية التجديد. ويمكنك طلب حذف بياناتك نهائياً في أي وقت عبر التواصل معنا."],
        ["الأمان", "تُنقل جميع البيانات بين التطبيق وخوادمنا عبر اتصال مشفّر (HTTPS)، وتُحفظ كلمات المرور بصيغة مجزّأة غير قابلة للاسترجاع. ومع ذلك، لا يمكن ضمان الأمان المطلق لأي نقل بيانات عبر الإنترنت."],
        ["التواصل", "لأي استفسار يتعلق بالسياسات أو الخصوصية أو طلب حذف البيانات، يُرجى التواصل معنا عبر وسائل التواصل المذكورة أدناه."],
      ],
    },
    foot: 'Car Launcher. جميع الحقوق محفوظة.', wa: 'واتساب', mail: 'البريد الإلكتروني',
  },
  en: {
    dir: 'ltr', lang: 'en', other: '/', otherName: 'العربية', title: 'Car Launcher | Make your car screen smart',
    desc: 'An Arabic-first launcher for Android car head units: dashboard, live OBD readings, offline maps, alerts, trips and fuel costs, and a phone app.',
    demo: 'Prices shown are test numbers and will change before launch.',
    nav: ['Features', 'Apps', 'Plans', 'Order'],
    hero1: 'Is your car screen plain and boring?', hero2: 'Make it fully smart', heroP: 'A complete dashboard, live data from the car, maps that work offline, and alerts that protect you. All in one screen.',
    cta: 'See plans', cta2: 'Download the app',
    fh: 'Features', feats: [
      ['dash', 'A complete dashboard', 'Speed, RPM, engine temperature, fuel use and the map on one screen, with several gauge styles.'],
      ['obd', 'Live OBD readings', 'Plug in a Bluetooth OBD reader and the screen shows temperature, engine load, battery and fuel.'],
      ['map', 'Offline maps', 'A live map of your route, download your whole area, save favourite places, start a trip in one tap.'],
      ['alert', 'Smart alerts', 'Sound and on-screen alarms for speeding, a hot engine or a weak battery.'],
      ['fuel', 'Trips and fuel', 'Every trip is logged automatically with fuel use and cost, plus a ready monthly report.'],
      ['tools', 'Faults and service', 'Check fault codes in one tap, with reminders for oil, filters and tyres.'],
      ['music', 'Entertainment', 'Audio, video and YouTube while you are parked.'],
      ['phone', 'Phone app', 'Find your car, send and receive files, control audio and follow your trips.'],
    ],
    ah: 'Apps', apps: [
      ['unit', 'Screen app', 'Car Launcher on the car screen (Android 8 or newer).'],
      ['link', 'Phone app', 'Car location, files, player and trips from your phone.'],
    ],
    dl: 'Download', ver: 'Version',
    ph: 'Plans and prices', phSub: 'Pick a plan, with the part or without it.',
    tWith: 'With the part', tWithout: 'Without the part',
    partH: 'Part type', noPartOpt: 'No part', inStock: 'In stock', outStock: 'Out of stock, arrives in about {n} days', waitNote: 'The part is out of stock; it should reach you in about {n} days.',
    partNote: 'The part: a Bluetooth OBD reader, ready to pair with the screen. (Model and details to be confirmed.)',
    noPartNote: 'Without the part: if you already have a Bluetooth OBD reader, or do not need car readings.',
    plans: { annual: ['Annual', 'A one-year licence, renewable when you need it.'], life: ['Lifetime', 'Pay once, no renewals.'] },
    incl: ['Every app feature', 'Updates from the server', 'Phone app', 'WhatsApp support'], per: { annual: '/ year', life: 'one time' },
    pick: 'Order this plan',
    oh: 'Order now', oSub: 'Leave your details and we will contact you to confirm. Nothing is paid on this site.',
    f: { name: 'Name', phone: 'Mobile / WhatsApp', email: 'Email (optional)', city: 'City', gov: 'Governorate', wil: 'Wilayat', addr: 'Address (area, street, nearest landmark)', pick: 'Choose', shipH: 'Delivery address (needed when you order the part)', plan: 'Plan', part: 'With the part', device: 'Screen ID (optional)', deviceHint: 'Shown in the app as AB12-CD34-EF56', note: 'Notes (optional)', send: 'Send order', total: 'Price' },
    ok: 'Your order was received. Number', okTail: 'We will contact you soon.', err: 'The order could not be sent. Check the details and try again.', srv: 'The service is temporarily unavailable. Try again later or contact us directly.', wait: 'Check your name, mobile number and city, and the delivery address if you order the part.', badDev: 'The screen ID is not valid. It is 12 characters, digits 0-9 and letters A-F only, written like AB12-CD34-EF56, and shown in the screen settings. Leave it empty if you do not know it.', many: 'Too many orders, try again later.',
    faqH: 'FAQ', faq: [
      ['Do I need the part?', 'The app works without it as a launcher, dashboard and maps. The part (an OBD reader) adds live readings such as temperature, battery and fault codes.'],
      ['Does it work offline?', 'Yes, maps you download work offline. Updates and activation need a connection.'],
      ['How is the licence activated?', 'You send the screen ID, we prepare the licence, and it installs itself on the screen on its first connection.'],
      ['Is payment on the site?', 'No. You leave your order and we contact you to confirm, arrange payment and delivery.'],
    ],
    sh: 'Inside the app',
    shots: [
      ['Make it yours', 'Pick the gauge style and colours you like.'],
      ['A live map', 'Follow your route, and it works offline once your area is downloaded.'],
      ['Clear alerts', 'A sign with the speed limit and an instant warning when you pass it.'],
      ['In your pocket', 'The phone app: car location, files, player and trips.'],
    ],
    agree: 'I agree to the',
    pol: {
      h: 'Policies and privacy', updated: 'Last updated: December 2026', intro: "By using the screen app (Car Launcher) or the companion phone app, or by completing a payment, you confirm that you are legally eligible and that you fully agree to these policies.", termsH: 'Terms of use', privH: 'Privacy policy', back: 'Back to the home page', contactH: 'Contact',
      terms: [
        ["Scope of the service and compatibility", "A subscription covers two apps only: the screen app (Car Launcher) and the companion phone app, with the features available in them at the time of subscribing; they work together as a system tied to one specific screen. Performance and the compatibility of vehicle readings depend on the Android version, the screen hardware (memory and processor), the car’s model year and the OBD2 protocol it supports. A vehicle that does not support some sensors, or a screen with limited specifications performing slowly, is not a defect in the apps."],
        ["Official download source", "The two apps and their updates must be downloaded only from our approved official channels. We accept no responsibility for faults or security risks caused by installing modified copies or copies downloaded from untrusted outside sources."],
        ["Amount paid and refund policy", "Any amount paid, whether the subscription fee or the price of the part (if any), cannot be refunded once the payment is made or the part is shipped, except where the licence cannot be activated for a technical reason on the app’s side within the first 3 days after payment."],
        ["The physical part (OBD2) and warranty", "If you buy the diagnostic part through us, the warranty covers manufacturing defects only, found on receipt (within 7 days of arrival). It does not cover misuse, breakage, faults caused by connecting it wrongly, or exposure to liquids or high heat. If the part is out of stock when you order, the expected lead time is shown; it is an estimate and may change."],
        ["Additional services", "The subscriber has no right to ask for services or features beyond those in the two apps, nor for custom development or customisation. New features may be added through updates at the owner’s discretion."],
        ["YouTube services and content", "YouTube services work through the user’s own account and are subject to the terms and policies of YouTube and Google. We accept no responsibility if they do not work, stop, or change behaviour because of third-party updates. The user alone is legally responsible for any audio or video content they play or transfer through the app."],
        ["Licence, renewal and moving the service", "The licence is tied to the screen’s unique ID. When an annual licence ends, its features stop after the grace period shown in the app. You can renew by a request from the app, entering the screen ID and the user name registered on the licence. Activation and renewal requests are reviewed and carried out within 48 hours at most. If the screen is replaced or its ID changes because of a factory reset or a system update, moving the licence is at our discretion and may need proof of ownership."],
        ["Authorised use", "It is forbidden to try to decrypt the apps, reverse-engineer them, bypass the licensing and protection systems, or share account details with others. We may stop the licence immediately and without compensation if any tampering or misuse is proven."],
        ["Safety, installation and accuracy", "Car readings (OBD2), alerts and maps are for guidance only and may not always be accurate. The driver remains responsible for driving safely and obeying traffic rules, and for making sure the diagnostic part is fitted safely so that it does not obstruct the feet or the pedals. We accept no responsibility for any traffic damage, electrical faults or car-battery drain caused by using the apps, changing the screen’s factory settings, or leaving the diagnostic part plugged in for long periods."],
        ["Force majeure and availability", "We accept no responsibility for any temporary interruption of the licensing, maps or YouTube services caused by circumstances beyond our control, such as a general internet outage or the failure of hosting servers and outside cloud services."],
        ["Updates and governing law", "We may update the apps, change their features or change these policies at any time, and your continued use counts as agreement to the changes. These policies are governed by and interpreted under the laws in force in the owner’s country."],
      ],
      priv: [
        ["The data we collect", "• When you ask to subscribe: name, mobile number, email (optional), city, screen ID (optional) and your notes. When you order a part: governorate, wilayat and delivery address.\n• When you ask to renew: screen ID, the registered user name, the plan, and your mobile number (optional).\n• To manage licences and accounts: screen ID, customer name, licence status, date of last contact, app version number, and the user name (passwords are stored hashed and encrypted)."],
        ["Financial data and payment receipts", "We do not collect or store any bank card or electronic payment account details. If a payment receipt picture was attached (in an earlier version of the app), it is used only for the financial check of the subscription or renewal and is kept securely with restricted access."],
        ["Internet address (IP)", "We do not keep your internet address as it is; we keep only the result of a one-way hash of it, to limit the number of requests per hour and prevent misuse."],
        ["Data and permissions that stay on your device", "Location, trip history, live car readings and files moved over Bluetooth or the local network are processed entirely on your devices and are not sent to our servers; we have no technical access to them."],
        ["Third parties", "Map data is loaded from OpenStreetMap servers (so they can see your internet address and the area shown on the map), YouTube services work through your own Google account, and the licence server and the website are hosted by Cloudflare. These services are covered by each party’s own privacy policy."],
        ["How we use the data", "We use your data only to issue and renew licences, to contact you about your request, and to give technical support. We do not sell your data or share it with any advertising or marketing party."],
        ["Children’s privacy", "This service is for adults and vehicle owners only, and we do not knowingly collect personal data from anyone under the legal driving age."],
        ["Keeping and deleting data", "We keep order and licence data while the subscription lasts, and for up to 12 months after it ends to make renewal easier. You can ask for your data to be deleted permanently at any time by contacting us."],
        ["Security", "All data between the app and our servers is sent over an encrypted connection (HTTPS), and passwords are stored hashed and cannot be recovered. Even so, absolute security of any data sent over the internet cannot be guaranteed."],
        ["Contact", "For any question about the policies or privacy, or to ask for your data to be deleted, please contact us through the contact options below."],
      ],
    },
    foot: 'Car Launcher. All rights reserved.', wa: 'WhatsApp', mail: 'Email',
  },
};


// ---- what the owner can change from the owner app (stored in D1 meta key "site"; the defaults above and in T are used for anything not changed) ----
// [section, path into T[lang], label shown in the owner app, long?]  A path is the only way a text can be changed, so nothing else is editable.
const FIELDS = (() => {
  const f = [];
  const add = (sec, path, label, long = false) => f.push([sec, path, label, long]);
  add('الرئيسية', 'demo', 'شريط الأسعار التجريبية'); add('الرئيسية', 'hero1', 'العنوان الرئيسي'); add('الرئيسية', 'hero2', 'العنوان الملوّن');
  add('الرئيسية', 'heroP', 'الوصف تحت العنوان', true); add('الرئيسية', 'cta', 'زر الخطط'); add('الرئيسية', 'cta2', 'زر التنزيل');
  add('الخدمات', 'fh', 'عنوان القسم');
  for (let i = 0; i < 8; i++) { add('الخدمات', `feats.${i}.1`, `الخدمة ${i + 1}: العنوان`); add('الخدمات', `feats.${i}.2`, `الخدمة ${i + 1}: الوصف`, true); }
  add('اللقطات', 'sh', 'عنوان القسم');
  for (let i = 0; i < 4; i++) { add('اللقطات', `shots.${i}.0`, `اللقطة ${i + 1}: العنوان`); add('اللقطات', `shots.${i}.1`, `اللقطة ${i + 1}: الوصف`, true); }
  add('التطبيقات', 'ah', 'عنوان القسم'); add('التطبيقات', 'dl', 'نص زر التنزيل'); add('التطبيقات', 'ver', 'كلمة «الإصدار»');
  for (let i = 0; i < 2; i++) { add('التطبيقات', `apps.${i}.1`, `التطبيق ${i + 1}: الاسم`); add('التطبيقات', `apps.${i}.2`, `التطبيق ${i + 1}: الوصف`, true); }
  add('الخطط', 'ph', 'عنوان القسم'); add('الخطط', 'phSub', 'الجملة تحت العنوان'); add('الخطط', 'tWithout', 'زر «بدون القطعة»'); add('الخطط', 'tWith', 'زر «مع القطعة»');
  add('الخطط', 'noPartNote', 'شرح «بدون القطعة»', true); add('الخطط', 'partNote', 'شرح «مع القطعة» (الطراز والتفاصيل)', true);
  for (const id of ['annual', 'life']) { add('الخطط', `plans.${id}.0`, `الخطة ${id === 'annual' ? 'السنوية' : 'مدى الحياة'}: الاسم`); add('الخطط', `plans.${id}.1`, `الخطة ${id === 'annual' ? 'السنوية' : 'مدى الحياة'}: الوصف`, true); add('الخطط', `per.${id}`, `الخطة ${id === 'annual' ? 'السنوية' : 'مدى الحياة'}: نص بجانب السعر`); }
  for (let i = 0; i < 4; i++) add('الخطط', `incl.${i}`, `ما تشمله الخطط: البند ${i + 1}`);
  add('الخطط', 'pick', 'زر طلب الخطة'); add('الخطط', 'partH', 'عنوان اختيار نوع القطعة'); add('الخطط', 'noPartOpt', 'خيار «بدون قطعة»'); add('الخطط', 'inStock', 'عبارة «متوفرة»'); add('الخطط', 'outStock', 'عبارة غير المتوفرة ({n} = عدد الأيام)'); add('الخطط', 'waitNote', 'رسالة بعد الطلب عند نفاذ القطعة ({n} = عدد الأيام)', true);
  add('الطلب', 'oh', 'عنوان القسم'); add('الطلب', 'oSub', 'الجملة تحت العنوان', true);
  add('الأسئلة', 'faqH', 'عنوان القسم');
  for (let i = 0; i < 4; i++) { add('الأسئلة', `faq.${i}.0`, `السؤال ${i + 1}`); add('الأسئلة', `faq.${i}.1`, `الجواب ${i + 1}`, true); }
  add('السياسات', 'pol.h', 'عنوان صفحة السياسات'); add('السياسات', 'pol.updated', 'سطر آخر تحديث'); add('السياسات', 'pol.termsH', 'عنوان قسم سياسات الاستخدام'); add('السياسات', 'pol.privH', 'عنوان قسم الخصوصية'); add('السياسات', 'agree', 'نص الموافقة في نموذج الطلب');
  add('السياسات', 'pol.intro', 'فقرة الموافقة في أول الصفحة', true);
  for (let i = 0; i < 11; i++) { add('السياسات', `pol.terms.${i}.0`, `سياسة الاستخدام ${i + 1}: العنوان`); add('السياسات', `pol.terms.${i}.1`, `سياسة الاستخدام ${i + 1}: النص`, true); }
  for (let i = 0; i < 10; i++) { add('السياسات', `pol.priv.${i}.0`, `الخصوصية ${i + 1}: العنوان`); add('السياسات', `pol.priv.${i}.1`, `الخصوصية ${i + 1}: النص`, true); }
  add('أخرى', 'foot', 'سطر أسفل الصفحة'); add('أخرى', 'title', 'عنوان الصفحة في المتصفح'); add('أخرى', 'desc', 'وصف الصفحة لمحركات البحث', true);
  return f;
})();
const FIELD_PATHS = new Set(FIELDS.map((x) => x[1]));
const textOf = (v) => String(v ?? '').replace(/[\u0000-\u001f]/g, ' ').trim().slice(0, 600);
const getPath = (o, path) => path.split('.').reduce((a, k) => (a == null ? undefined : a[k]), o);
function setPath(o, path, val) {
  const ks = path.split('.');
  const last = ks.pop();
  const parent = ks.reduce((a, k) => (a == null ? undefined : a[k]), o);
  if (parent && typeof parent === 'object' && last in parent) parent[last] = val;
}
/** The parts list, always safe to use: whole ids, names, price, stock (may be below 0 when more are confirmed than were in stock) and lead days. */
function cleanParts(list) {
  const out = [];
  for (const x of Array.isArray(list) ? list : []) {
    const id = Math.trunc(Number(x && x.id));
    if (!(id >= 1 && id <= 999) || out.some((y) => y.id === id) || out.length >= 12) continue;
    const ar = textOf(x.ar).slice(0, 60), en = textOf(x.en).slice(0, 60);
    const price = Number(x.price), stock = Math.trunc(Number(x.stock)), lead = Math.trunc(Number(x.lead));
    out.push({ id, ar: ar || en || ('#' + id), en: en || ar || ('#' + id),
      price: Number.isFinite(price) && price >= 0 && price <= 100000 ? Math.round(price * 1000) / 1000 : 0,
      stock: Number.isFinite(stock) && stock >= -9999 && stock <= 99999 ? stock : 0,
      lead: Number.isFinite(lead) && lead >= 0 && lead <= 365 ? lead : 7 });
  }
  return out;
}
const priceOf = (v, d) => { const n = Number(v); return Number.isFinite(n) && n >= 0 && n <= 100000 ? Math.round(n * 1000) / 1000 : d; };

/** The site as it is now: SITE and T with whatever the owner changed laid over them. Always safe to render: every value is re-checked here. */
async function loadSite(env) {
  let st = {};
  try { st = JSON.parse((await meta(env, 'site')) || '{}') || {}; } catch { st = {}; }
  const o = st.site || {};
  const site = {
    demo: 'demo' in o ? !!o.demo : SITE.demo,
    currency: { ar: textOf(o.currency && o.currency.ar).slice(0, 12) || SITE.currency.ar, en: textOf(o.currency && o.currency.en).slice(0, 12) || SITE.currency.en },
    contact: {
      whatsapp: 'whatsapp' in o ? (/^\d{8,15}$/.test(String(o.whatsapp)) ? String(o.whatsapp) : '') : SITE.contact.whatsapp,
      email: 'email' in o ? (/^[^\s@<>"']+@[^\s@<>"']+$/.test(String(o.email)) ? String(o.email).slice(0, 120) : '') : SITE.contact.email,
    },
    plans: [],
    parts: cleanParts('parts' in o ? o.parts : SITE.parts),
  };
  // "with the part" costs the plan plus the part: the page shows the cheapest part's price
  const cheapest = site.parts.length ? Math.min(...site.parts.map((x) => x.price)) : 0;
  site.plans = SITE.plans.map((p) => { const q = (o.plans || []).find((x) => x && x.id === p.id) || {}; const software = priceOf(q.software, p.software); return { id: p.id, software, withPart: Math.round((software + cheapest) * 1000) / 1000 }; });
  const ov = { ar: {}, en: {} };
  const tx = {};
  for (const lang of ['ar', 'en']) {
    tx[lang] = structuredClone(T[lang]);
    const mine = (st.ov && st.ov[lang]) || {};
    for (const path of Object.keys(mine)) if (FIELD_PATHS.has(path) && textOf(mine[path])) { ov[lang][path] = textOf(mine[path]); setPath(tx[lang], path, ov[lang][path]); }
  }
  return { site, ov, T: tx };
}

const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const money = (n) => (Number.isInteger(n) ? String(n) : n.toFixed(3));


const ICONS = {
  dash: '<path d="M4 17a8 8 0 1 1 16 0"/><path d="M12 17l4-5"/><circle cx="12" cy="17" r="1.3"/>',
  obd: '<path d="M9 3v4M15 3v4"/><path d="M7 7h10v5a5 5 0 0 1-10 0z"/><path d="M12 17v4"/>',
  map: '<path d="M9 4L3 6v14l6-2 6 2 6-2V4l-6 2z"/><path d="M9 4v14M15 6v14"/>',
  alert: '<path d="M6 16v-5a6 6 0 0 1 12 0v5l2 2H4z"/><path d="M10 21h4"/>',
  fuel: '<path d="M4 21V5a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v16"/><path d="M3 21h13"/><path d="M7 8h5"/><path d="M14 9h2a2 2 0 0 1 2 2v5a1.5 1.5 0 0 0 3 0V8l-3-3"/>',
  tools: '<path d="M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.77-3.77a6 6 0 0 1-7.94 7.94l-6.91 6.91a2.12 2.12 0 0 1-3-3l6.91-6.91a6 6 0 0 1 7.94-7.94l-3.76 3.76z"/>',
  music: '<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>',
  phone: '<rect x="7" y="2" width="10" height="20" rx="2.5"/><path d="M11 18h2"/>',
};
const icon = (k) => `<svg viewBox="0 0 24 24" aria-hidden="true">${ICONS[k] || ICONS.dash}</svg>`;

const SITE_CSS = `@font-face{font-family:Cairo;font-weight:400 500;font-display:swap;src:url(/font/regular.woff2) format('woff2')}@font-face{font-family:Cairo;font-weight:600 900;font-display:swap;src:url(/font/bold.woff2) format('woff2')}

:root{--bg1:#2a2a6e;--bg2:#1a2b52;--ink:#f3f5fb;--mut:#b9c1d9;--card:rgba(255,255,255,.07);--line:rgba(255,255,255,.16);--acc:#ff9330;--accInk:#1a1200}
*{box-sizing:border-box;margin:0}[hidden]{display:none!important}html{scroll-behavior:smooth}
html{background:var(--bg2);overflow-x:hidden}body{font:16px/1.7 Cairo,system-ui,"Segoe UI",Tahoma,Arial,sans-serif;color:var(--ink);background:linear-gradient(160deg,#4a2a63,var(--bg1) 35%,var(--bg2));min-height:100vh;overflow-x:hidden;position:relative}
a{color:inherit}.wrap{max-width:1080px;margin:0 auto;padding:0 20px}
.demo{background:var(--acc);color:var(--accInk);text-align:center;padding:6px 12px;font-weight:700;font-size:14px}
header{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:16px 0;flex-wrap:wrap}
.logo{display:flex;align-items:center;gap:10px;font-weight:800;font-size:22px;direction:ltr;text-decoration:none}.logo img{border-radius:12px;box-shadow:0 4px 14px rgba(0,0,0,.35)}.logo b{color:var(--acc)}
nav{display:flex;gap:18px;align-items:center;flex-wrap:wrap}nav a{text-decoration:none;color:var(--mut);font-weight:600}nav a:hover{color:#fff}
.hero{padding:56px 0 40px;text-align:center;display:grid;grid-template-columns:1.05fr 1fr;gap:36px;align-items:center}.hero h1{font-size:clamp(30px,6vw,56px);line-height:1.25}.hero h1 em{font-style:normal;color:var(--acc);display:block}
.hero p{max-width:640px;margin:18px auto 28px;color:var(--mut);font-size:18px}@media(min-width:861px){.hero{text-align:start}.hero p{margin-inline:0}.hero .btns{justify-content:flex-start}}@media(max-width:860px){.hero{grid-template-columns:1fr}}
.btn{display:inline-block;background:var(--acc);color:var(--accInk);padding:11px 26px;border-radius:40px;font-weight:700;text-decoration:none;border:0;cursor:pointer;font:inherit;font-weight:700}
.btn.ghost{background:transparent;color:var(--ink);border:1px solid var(--line)}.btns{display:flex;gap:12px;justify-content:center;flex-wrap:wrap}
section{padding:44px 0}h2{font-size:30px;margin-bottom:8px}.sub,.muted{color:var(--mut)}
.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:16px;margin-top:22px}
.card,.plan{background:var(--card);border:1px solid var(--line);border-radius:20px;padding:20px}
.card .ic{font-size:30px}.card h3{margin:6px 0 4px;font-size:18px}.card p{color:var(--mut);font-size:15px}
.apps .card{display:flex;flex-direction:column;gap:8px}.apps .card .btn{align-self:flex-start;margin-top:6px}
.toggle{display:inline-flex;background:var(--card);border:1px solid var(--line);border-radius:40px;padding:4px;margin:18px 0 6px}
.toggle button{border:0;background:transparent;color:var(--ink);padding:9px 22px;border-radius:40px;font:inherit;font-weight:700;cursor:pointer}
.toggle button[aria-pressed=true]{background:var(--acc);color:var(--accInk)}
.plans{display:grid;grid-template-columns:repeat(auto-fit,minmax(260px,1fr));gap:16px;margin-top:16px}.plan[hidden],.panel[hidden]{display:none}
.plan h3{font-size:22px}.price{margin:14px 0}.price b{font-size:42px;line-height:1}.price span{font-size:18px;font-weight:700}.price small{color:var(--mut)}
.plan ul{list-style:none;padding:0;margin:0 0 16px;display:grid;gap:6px;color:var(--mut)}.plan li:before{content:"✓";color:var(--acc);margin-inline-end:8px;font-weight:700}
form{display:grid;gap:14px;margin-top:20px;max-width:640px}label{display:grid;gap:5px;font-weight:600;font-size:14px}
input,select,textarea{font:inherit;color:var(--ink);background:rgba(0,0,0,.25);border:1px solid var(--line);border-radius:12px;padding:11px 13px;width:100%}
input:focus,select:focus,textarea:focus{outline:2px solid var(--acc)}small.h{color:var(--mut);font-weight:400}
.row{display:grid;grid-template-columns:1fr 1fr;gap:14px}@media(max-width:560px){.row{grid-template-columns:1fr}}
.chk{display:flex;align-items:center;gap:10px}.chk input{width:auto}.total{font-size:20px;font-weight:700}.total b{color:var(--acc)}
.hp{position:absolute;width:1px;height:1px;overflow:hidden;clip:rect(0 0 0 0);opacity:0;pointer-events:none}.msg{padding:12px 16px;border-radius:12px;font-weight:600}.msg.ok{background:#1f6b46}.msg.bad{background:#7a2b2b}
details{background:var(--card);border:1px solid var(--line);border-radius:16px;padding:14px 18px;margin-top:10px}summary{cursor:pointer;font-weight:700}details p{color:var(--mut);margin-top:8px}
footer{padding:30px 0 50px;color:var(--mut);text-align:center;border-top:1px solid var(--line);margin-top:30px}

.card .ic{width:54px;height:54px;border-radius:16px;display:grid;place-items:center;background:linear-gradient(135deg,#ff9330,#c04a8a);box-shadow:0 8px 22px rgba(255,147,48,.28);font-size:0}
.grid .card:nth-child(4n+2) .ic{background:linear-gradient(135deg,#5b8cff,#8a4dff);box-shadow:0 8px 22px rgba(91,140,255,.3)}
.grid .card:nth-child(4n+3) .ic{background:linear-gradient(135deg,#17c3a0,#2a8fd8);box-shadow:0 8px 22px rgba(23,195,160,.28)}
.grid .card:nth-child(4n) .ic{background:linear-gradient(135deg,#ff5f7e,#ff9330);box-shadow:0 8px 22px rgba(255,95,126,.28)}
.ic svg{width:28px;height:28px;stroke:#fff;fill:none;stroke-width:1.8;stroke-linecap:round;stroke-linejoin:round}
.card{transition:transform .25s,border-color .25s,background .25s}.card:hover{transform:translateY(-5px);border-color:rgba(255,147,48,.6);background:rgba(255,255,255,.1)}
.card h3{margin-top:14px}
.hero-v{position:relative;padding:20px}
.orb{position:absolute;border-radius:50%;filter:blur(40px);opacity:.55;z-index:0}
.orb.o1{width:220px;height:220px;background:#ff9330;top:-10px;inset-inline-end:-20px;animation:drift 9s ease-in-out infinite}
.orb.o2{width:260px;height:260px;background:#5b8cff;bottom:-30px;inset-inline-start:-30px;animation:drift 11s ease-in-out infinite reverse}
.screen{position:relative;z-index:1;border-radius:24px;padding:10px;background:linear-gradient(145deg,#0d1226,#222a4d);border:1px solid rgba(255,255,255,.22);box-shadow:0 30px 70px rgba(0,0,0,.5),0 0 50px rgba(255,147,48,.15)}
.screen img{display:block;width:100%;height:auto;border-radius:15px}
.screen.float{animation:float 6s ease-in-out infinite}
.shots{display:grid;grid-template-columns:repeat(auto-fit,minmax(300px,1fr));gap:26px;margin-top:24px}
.shots figure{display:grid;gap:12px;align-content:start}.shots figcaption h3{font-size:19px}.shots figcaption p{color:var(--mut);font-size:15px}
.shots .screen{transition:transform .3s}.shots figure:hover .screen{transform:translateY(-6px) scale(1.015)}
.phones{display:flex;justify-content:center;gap:14px;padding:10px 0;position:relative;z-index:1}
.phones img{width:42%;max-width:170px;height:auto;border-radius:22px;border:3px solid rgba(255,255,255,.28);box-shadow:0 22px 50px rgba(0,0,0,.45);animation:float 7s ease-in-out infinite}
.phones img+img{margin-top:34px;animation-delay:-3s}
.js .reveal{opacity:0;transform:translateY(28px);transition:opacity .7s ease,transform .7s ease;}.reveal.d1{transition-delay:.09s}.reveal.d2{transition-delay:.18s}.reveal.d3{transition-delay:.27s}
.js .reveal.in{opacity:1;transform:none}
@keyframes float{0%,100%{transform:translateY(0) rotate(-.4deg)}50%{transform:translateY(-14px) rotate(.4deg)}}
@keyframes drift{0%,100%{transform:translate(0,0)}50%{transform:translate(26px,-22px)}}
@media(prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}.js .reveal{opacity:1;transform:none}}
.parts{display:grid;gap:10px;margin:14px 0}.pcard{display:flex;justify-content:space-between;align-items:center;gap:12px;background:var(--card);border:1px solid var(--line);border-radius:14px;padding:12px 16px}.pcard small{display:block;color:var(--mut)}.badge{border-radius:99px;padding:4px 12px;font-size:14px;font-weight:700;white-space:nowrap}.badge.ok{background:rgba(23,195,160,.18);color:#17c3a0}.badge.wait{background:rgba(255,147,48,.18);color:#ff9330}
.doc{max-width:780px;margin:0 auto}.doc h1{font-size:34px;margin:30px 0 4px}.doc h2{margin-top:34px}.doc article{background:var(--card);border:1px solid var(--line);border-radius:16px;padding:14px 18px;margin-top:12px}.doc h3{font-size:18px;margin-bottom:4px}.doc p{color:var(--mut)}.doc a{color:var(--acc)}.doc ul{margin:6px 0;padding-inline-start:22px;color:var(--mut)}.doc li{margin:4px 0}.doc .intro{margin-top:12px;font-weight:600}.chk a{color:var(--acc)}`;

function renderSite(lang, nonce, conf) {
  const t = conf.T[lang] || conf.T.ar;
  const S = conf.site;
  const cur = S.currency[t.lang];
  const priceBlock = (part) => S.plans.map((p) => `
      <article class="plan" data-plan="${p.id}">
        <h3>${esc(t.plans[p.id][0])}</h3><p class="muted">${esc(t.plans[p.id][1])}</p>
        <div class="price"><b>${money(part ? p.withPart : p.software)}</b> <span>${esc(cur)}</span> <small>${esc(t.per[p.id])}</small></div>
        <ul>${t.incl.map((x) => `<li>${esc(x)}</li>`).join('')}${part ? `<li>${esc(t.tWith)}</li>` : ''}</ul>
        <a class="btn" href="#order" data-pick="${p.id}" data-part="${part ? 1 : 0}">${esc(t.pick)}</a>
      </article>`).join('');
  const contact = [S.contact.whatsapp && /^\d{8,15}$/.test(S.contact.whatsapp) ? `<a href="https://wa.me/${S.contact.whatsapp}">${esc(t.wa)}</a>` : '',
    S.contact.email && /^[^\s@<>"']+@[^\s@<>"']+$/.test(S.contact.email) ? `<a href="mailto:${esc(S.contact.email)}">${esc(t.mail)}</a>` : ''].filter(Boolean).join(' · ');
  const pname = (x) => (t.lang === 'ar' ? x.ar : x.en);
  const pstate = (x) => (x.stock > 0 ? t.inStock : t.outStock.replace('{n}', x.lead));
  const hasParts = S.parts.length > 0;
  const partList = hasParts ? `<div class="parts">${S.parts.map((x) => `<div class="pcard"><div><b>${esc(pname(x))}</b><small>+ ${money(x.price)} ${esc(cur)}</small></div><span class="badge ${x.stock > 0 ? 'ok' : 'wait'}">${esc(pstate(x))}</span></div>`).join('')}</div>` : '';
  const client = { plans: S.plans, parts: S.parts.map((x) => ({ id: x.id, price: x.price, wait: x.stock > 0 ? 0 : x.lead, text: pstate(x) })), waitNote: t.waitNote, places: PLACES.map((g) => g.w.map((w) => (t.lang === 'ar' ? w[0] : w[1]))), cur, ok: t.ok, okTail: t.okTail, err: t.err, srv: t.srv, wait: t.wait, badDev: t.badDev, many: t.many, lang: t.lang, ver: t.ver, dl: t.dl, per: t.per, names: Object.fromEntries(Object.entries(t.plans).map(([k, v]) => [k, v[0]])) };
  return `<!doctype html><html lang="${t.lang}" dir="${t.dir}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${esc(t.title)}</title><meta name="description" content="${esc(t.desc)}"><meta name="theme-color" content="#2f2f78">
<link rel="canonical" href="https://${SITE_HOST}${t.lang === 'ar' ? '/' : '/en'}"><link rel="alternate" hreflang="${t.lang === 'ar' ? 'en' : 'ar'}" href="${t.other}"><link rel="icon" type="image/webp" href="/img/logo.webp">
<script nonce="${nonce}">document.documentElement.className+=' js'</script>
<style nonce="${nonce}">${SITE_CSS}</style></head><body>
${S.demo ? `<div class="demo">${esc(t.demo)}</div>` : ''}
<div class="wrap"><header><a class="logo" href="${t.lang === 'ar' ? '/' : '/en'}"><img src="/img/logo.webp" alt="" width="40" height="40"><span>Car <b>Launcher</b></span></a>
<nav><a href="#features">${esc(t.nav[0])}</a><a href="#apps">${esc(t.nav[1])}</a><a href="#plans">${esc(t.nav[2])}</a><a href="#order">${esc(t.nav[3])}</a><a href="${t.other}">${esc(t.otherName)}</a></nav></header>
<div class="hero"><div class="hero-t"><h1>${esc(t.hero1)}<em>${esc(t.hero2)}</em></h1><p>${esc(t.heroP)}</p>
<div class="btns"><a class="btn" href="#plans">${esc(t.cta)}</a><a class="btn ghost" href="#apps">${esc(t.cta2)}</a></div></div>
<div class="hero-v"><div class="orb o1"></div><div class="orb o2"></div><div class="screen float"><img src="/img/dash.webp" alt="${esc(t.hero2)}" width="960" height="540" fetchpriority="high"></div></div></div>
<section id="features"><h2>${esc(t.fh)}</h2><div class="grid">${t.feats.map((f, i) => `<div class="card reveal d${i % 4}"><div class="ic">${icon(f[0])}</div><h3>${esc(f[1])}</h3><p>${esc(f[2])}</p></div>`).join('')}</div></section>
<section id="shots"><h2>${esc(t.sh)}</h2><div class="shots">
${[['look', 'look'], ['map', 'map'], ['alert', 'alert']].map(([k], i) => `<figure class="reveal d${i}"><div class="screen"><img src="/img/${k}.webp" alt="${esc(t.shots[i][0])}" loading="lazy" decoding="async" width="800" height="450"></div><figcaption><h3>${esc(t.shots[i][0])}</h3><p>${esc(t.shots[i][1])}</p></figcaption></figure>`).join('')}
<figure class="reveal d3"><div class="phones"><img src="/img/phone.webp" alt="${esc(t.shots[3][0])}" loading="lazy" decoding="async" width="380" height="815"><img src="/img/trips.webp" alt="" loading="lazy" decoding="async" width="380" height="815"></div><figcaption><h3>${esc(t.shots[3][0])}</h3><p>${esc(t.shots[3][1])}</p></figcaption></figure>
</div></section>
<section id="apps" class="apps"><h2>${esc(t.ah)}</h2><div class="grid">${t.apps.map((a) => `<div class="card"><h3>${esc(a[1])}</h3><p>${esc(a[2])}</p><span class="muted" data-ver="${a[0]}"></span><a class="btn" data-dl="${a[0]}" href="#apps" hidden>${esc(t.dl)}</a></div>`).join('')}</div></section>
<section id="plans"><h2>${esc(t.ph)}</h2><p class="sub">${esc(t.phSub)}</p>
${hasParts ? `<div class="toggle" role="group"><button type="button" data-part="0" aria-pressed="true">${esc(t.tWithout)}</button><button type="button" data-part="1" aria-pressed="false">${esc(t.tWith)}</button></div>` : ''}
<div class="panel" data-panel="0"><p class="muted">${esc(t.noPartNote)}</p><div class="plans">${priceBlock(false)}</div></div>
${hasParts ? `<div class="panel" data-panel="1" hidden><p class="muted">${esc(t.partNote)}</p>${partList}<div class="plans">${priceBlock(true)}</div></div>` : ''}</section>
<section id="order"><h2>${esc(t.oh)}</h2><p class="sub">${esc(t.oSub)}</p>
<form id="f" novalidate><div id="msg" role="status"></div>
<div class="row"><label>${esc(t.f.name)}<input name="name" required maxlength="80" autocomplete="name"></label><label>${esc(t.f.phone)}<input name="phone" required maxlength="20" inputmode="tel" autocomplete="tel" dir="ltr"></label></div>
<div class="row"><label>${esc(t.f.email)}<input name="email" type="email" maxlength="120" autocomplete="email" dir="ltr"></label><label>${esc(t.f.city)}<input name="city" required maxlength="60"></label></div>
<div class="row"><label>${esc(t.f.plan)}<select name="plan">${S.plans.map((p) => `<option value="${p.id}">${esc(t.plans[p.id][0])}</option>`).join('')}</select></label>
<label>${esc(t.f.device)}<input name="device" maxlength="14" placeholder="AB12-CD34-EF56" dir="ltr" autocapitalize="characters" autocomplete="off" spellcheck="false"><small class="h">${esc(t.f.deviceHint)}</small></label></div>
<label>${esc(t.partH)}<select name="part"><option value="0">${esc(t.noPartOpt)}</option>${S.parts.map((x) => `<option value="${x.id}">${esc(pname(x))} (+${money(x.price)} ${esc(cur)}) - ${esc(pstate(x))}</option>`).join('')}</select></label>
<div id="ship" hidden><p class="muted">${esc(t.f.shipH)}</p><div class="row"><label>${esc(t.f.gov)}<select name="gov"><option value="">${esc(t.f.pick)}</option>${PLACES.map((g, i) => `<option value="${i}">${esc(t.lang === 'ar' ? g.ar : g.en)}</option>`).join('')}</select></label>
<label>${esc(t.f.wil)}<select name="wil"><option value="">${esc(t.f.pick)}</option></select></label></div>
<label>${esc(t.f.addr)}<textarea name="address" rows="2" maxlength="200"></textarea></label></div>
<label class="chk"><input type="checkbox" name="agree" required> <span>${esc(t.agree)} <a href="${t.lang === 'ar' ? '/policies' : '/en/policies'}" target="_blank" rel="noopener">${esc(t.pol.h)}</a></span></label>
<label>${esc(t.f.note)}<textarea name="note" rows="3" maxlength="500"></textarea></label>
<input class="hp" name="website" tabindex="-1" autocomplete="off" aria-hidden="true">
<div class="total">${esc(t.f.total)}: <b id="total"></b></div>
<button class="btn" type="submit">${esc(t.f.send)}</button></form>
${contact ? `<p class="muted" style="margin-top:16px">${contact}</p>` : ''}</section>
<section><h2>${esc(t.faqH)}</h2>${t.faq.map((q) => `<details><summary>${esc(q[0])}</summary><p>${esc(q[1])}</p></details>`).join('')}</section>
<footer><a href="${t.lang === 'ar' ? '/policies' : '/en/policies'}">${esc(t.pol.h)}</a> · ${esc(t.foot)}</footer></div>
<script nonce="${nonce}">
const C=${JSON.stringify(client).replace(/</g, '\\u003c')};
const $=(s,r=document)=>r.querySelector(s),$$=(s,r=document)=>[...r.querySelectorAll(s)];
const io='IntersectionObserver' in window?new IntersectionObserver(es=>es.forEach(e=>{if(e.isIntersecting){e.target.classList.add('in');io.unobserve(e.target)}}),{threshold:.12}):null;$$('.reveal').forEach(x=>io?io.observe(x):x.classList.add('in'));
const form=$('#f');
function show(p){$$('.toggle button').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.part==p)));$$('.panel').forEach(x=>x.hidden=x.dataset.panel!=p)}
function setPart(p){show(p);form.part.value=p==1&&C.parts.length?String(C.parts[0].id):'0';ship();total()}
function total(){const pl=C.plans.find(x=>x.id===form.plan.value);if(!pl)return;const pt=C.parts.find(x=>String(x.id)===form.part.value);const v=Math.round((pl.software+(pt?pt.price:0))*1000)/1000;$('#total').textContent=v+' '+C.cur+' '+C.per[pl.id]}
$$('.toggle button').forEach(b=>b.onclick=()=>setPart(b.dataset.part));
$$('[data-pick]').forEach(a=>a.onclick=()=>{form.plan.value=a.dataset.pick;setPart(a.dataset.part)});
form.plan.onchange=total;function ship(){const on=form.part.value!=='0';$('#ship').hidden=!on}
form.gov.onchange=()=>{const l=C.places[form.gov.value]||[];form.wil.innerHTML='<option value="">'+form.wil.dataset.p+'</option>'+l.map((n,i)=>'<option value="'+i+'">'+n.replace(/[<&"]/g,'')+'</option>').join('')};
form.wil.dataset.p=form.wil.options[0].textContent;
form.device.oninput=()=>{const h=form.device.value.toUpperCase().replace(/[^0-9A-F]/g,'').slice(0,12);form.device.value=(h.match(/.{1,4}/g)||[]).join('-')};
form.phone.oninput=()=>{form.phone.value=form.phone.value.replace(/[^+0-9 ()-]/g,'')};
form.part.onchange=()=>{show(form.part.value==='0'?0:1);ship();total()};ship();total();
form.onsubmit=async e=>{e.preventDefault();const m=$('#msg');m.className='';m.textContent='';
 const d={name:form.name.value.trim(),phone:form.phone.value.trim(),email:form.email.value.trim(),city:form.city.value.trim(),plan:form.plan.value,part:+form.part.value||0,v:2,gov:form.gov.value===''?-1:+form.gov.value,wil:form.wil.value===''?-1:+form.wil.value,address:form.address.value.trim(),device:form.device.value.trim().toUpperCase(),note:form.note.value.trim(),website:form.website.value,agree:form.agree.checked?1:0,lang:C.lang};
 if(d.device&&!/^[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}$/.test(d.device)){m.className='msg bad';m.textContent=C.badDev;return}
 if(d.name.length<2||d.city.length<2||!/^[+0-9 ()-]{7,20}$/.test(d.phone)||!d.agree||(d.part&&(d.gov<0||d.wil<0||d.address.length<5))){m.className='msg bad';m.textContent=C.wait;return}
 try{const r=await fetch('/api/order',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify(d)});const j=await r.json().catch(()=>({}));
  if(r.ok&&j.ok){m.className='msg ok';m.textContent=C.ok+' #'+j.id+'. '+(j.wait?C.waitNote.replace('{n}',j.wait)+' ':'')+C.okTail;form.reset();setPart(0);m.scrollIntoView({block:'center'})}
  else{m.className='msg bad';m.textContent=r.status===429?C.many:r.status>=500?C.srv:C.err}}catch{m.className='msg bad';m.textContent=C.err}};
fetch('/api/latest').then(r=>r.json()).then(j=>{for(const k of ['unit','link']){const a=j.apps&&j.apps[k];if(!a)continue;const b=$('[data-dl='+k+']'),v=$('[data-ver='+k+']');if(b&&/^https:\\/\\//.test(a.url)){b.href=a.url;b.hidden=false}if(v)v.textContent=C.ver+' '+a.name}}).catch(()=>{});
</script>${beaconTag(conf, nonce)}</body></html>`;
}


function renderPolicies(lang, nonce, conf) {
  const t = conf.T[lang] || conf.T.ar;
  const S = conf.site;
  const home = t.lang === 'ar' ? '/' : '/en';
  // a text may hold several lines; lines starting with a bullet become a list
  const body = (txt) => { const out = []; let list = []; const flush = () => { if (list.length) { out.push(`<ul>${list.join('')}</ul>`); list = []; } };
    for (const line of String(txt).split('\n')) { const m = /^\s*[•*-]\s*(.*)$/.exec(line); if (m) list.push(`<li>${esc(m[1])}</li>`); else { flush(); if (line.trim()) out.push(`<p>${esc(line)}</p>`); } } flush(); return out.join(''); };
  const sec = (h, list) => `<h2>${esc(h)}</h2>${list.map((x, i) => `<article><h3>${i + 1}. ${esc(x[0])}</h3>${body(x[1])}</article>`).join('')}`;
  const contact = [S.contact.whatsapp && /^\d{8,15}$/.test(S.contact.whatsapp) ? `<a href="https://wa.me/${S.contact.whatsapp}">${esc(t.wa)}</a>` : '',
    S.contact.email && /^[^\s@<>"']+@[^\s@<>"']+$/.test(S.contact.email) ? `<a href="mailto:${esc(S.contact.email)}">${esc(t.mail)}</a>` : ''].filter(Boolean).join(' · ');
  return `<!doctype html><html lang="${t.lang}" dir="${t.dir}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${esc(t.pol.h)} | Car Launcher</title><meta name="robots" content="index,follow"><meta name="theme-color" content="#2f2f78"><link rel="icon" type="image/webp" href="/img/logo.webp">
<style nonce="${nonce}">${SITE_CSS}</style></head><body><div class="wrap doc">
<header><a class="logo" href="${home}"><img src="/img/logo.webp" alt="" width="40" height="40"><span>Car <b>Launcher</b></span></a><nav><a href="${home}">${esc(t.pol.back)}</a><a href="${t.lang === 'ar' ? '/en/policies' : '/policies'}">${esc(t.otherName)}</a></nav></header>
<h1>${esc(t.pol.h)}</h1><p class="muted">${esc(t.pol.updated)}</p>
<p class="intro">${esc(t.pol.intro)}</p>
${sec(t.pol.termsH, t.pol.terms)}${sec(t.pol.privH, t.pol.priv)}
${contact ? `<h2>${esc(t.pol.contactH)}</h2><p>${contact}</p>` : ''}
<footer>${esc(t.foot)}</footer></div>${beaconTag(conf, nonce)}</body></html>`;
}

/**
 * Cloudflare Web Analytics: visits counted without cookies. On only when the site token is set as the Worker secret CF_BEACON
 * (npx wrangler secret put CF_BEACON), so the repository holds no token.
 */
function beaconToken(env) {
  const t = String((env && env.CF_BEACON) || '').trim();
  return /^[0-9a-f]{32}$/i.test(t) ? t : '';
}
function beaconTag(conf, nonce) {
  return conf && conf.beacon ? `<script defer nonce="${nonce}" src="https://static.cloudflareinsights.com/beacon.min.js" data-cf-beacon='{"token":"${conf.beacon}"}'></script>` : '';
}

async function sitePage(env, lang, page) {
  const nonce = hex(crypto.getRandomValues(new Uint8Array(12)));
  const beacon = beaconToken(env);
  const conf = { ...(await loadSite(env)), beacon };
  const script = beacon ? ` https://static.cloudflareinsights.com` : '';
  const connect = beacon ? ` https://cloudflareinsights.com` : '';
  return new Response((page === 'policies' ? renderPolicies : renderSite)(lang, nonce, conf), { headers: {
    'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store',
    'content-security-policy': `default-src 'none'; style-src 'nonce-${nonce}'; script-src 'nonce-${nonce}'${script}; connect-src 'self'${connect}; img-src 'self' data:; font-src 'self'; form-action 'none'; base-uri 'none'; frame-ancestors 'none'`,
    'x-content-type-options': 'nosniff', 'referrer-policy': 'no-referrer',
  } });
}

// Oman: the governorates and their wilayats [Arabic, English], for the delivery address of an order that includes a part.
export const PLACES = [
  { ar: 'مسقط', en: 'Muscat', w: [['مسقط', 'Muscat'], ['مطرح', 'Muttrah'], ['بوشر', 'Bawshar'], ['السيب', 'As Seeb'], ['العامرات', 'Al Amerat'], ['قريات', 'Quriyat']] },
  { ar: 'ظفار', en: 'Dhofar', w: [['صلالة', 'Salalah'], ['طاقة', 'Taqah'], ['مرباط', 'Mirbat'], ['سدح', 'Sadah'], ['شليم وجزر الحلانيات', 'Shalim and the Hallaniyat Islands'], ['المزيونة', 'Al Mazyunah'], ['مقشن', 'Muqshin'], ['ثمريت', 'Thumrait'], ['رخيوت', 'Rakhyut'], ['ضلكوت', 'Dhalkut']] },
  { ar: 'مسندم', en: 'Musandam', w: [['خصب', 'Khasab'], ['بخا', 'Bukha'], ['دبا', 'Dibba'], ['مدحاء', 'Madha']] },
  { ar: 'البريمي', en: 'Al Buraimi', w: [['البريمي', 'Al Buraimi'], ['محضة', 'Mahdah'], ['السنينة', 'As Sunaynah']] },
  { ar: 'الداخلية', en: 'Ad Dakhiliyah', w: [['نزوى', 'Nizwa'], ['سمائل', 'Samail'], ['بهلا', 'Bahla'], ['أدم', 'Adam'], ['الحمراء', 'Al Hamra'], ['منح', 'Manah'], ['إزكي', 'Izki'], ['بدبد', 'Bidbid']] },
  { ar: 'الظاهرة', en: 'Ad Dhahirah', w: [['عبري', 'Ibri'], ['ينقل', 'Yanqul'], ['ضنك', 'Dhank']] },
  { ar: 'شمال الباطنة', en: 'Al Batinah North', w: [['صحار', 'Sohar'], ['شناص', 'Shinas'], ['لوى', 'Liwa'], ['صحم', 'Saham'], ['الخابورة', 'Al Khaburah'], ['السويق', 'As Suwayq']] },
  { ar: 'جنوب الباطنة', en: 'Al Batinah South', w: [['الرستاق', 'Rustaq'], ['العوابي', 'Al Awabi'], ['نخل', 'Nakhal'], ['وادي المعاول', 'Wadi Al Maawil'], ['بركاء', 'Barka'], ['المصنعة', 'Al Musannah']] },
  { ar: 'شمال الشرقية', en: 'Ash Sharqiyah North', w: [['إبراء', 'Ibra'], ['المضيبي', 'Al Mudhaibi'], ['بدية', 'Bidiyah'], ['القابل', 'Al Qabil'], ['وادي بني خالد', 'Wadi Bani Khalid'], ['دماء والطائيين', 'Dima Wa At Taiyyin']] },
  { ar: 'جنوب الشرقية', en: 'Ash Sharqiyah South', w: [['صور', 'Sur'], ['الكامل والوافي', 'Al Kamil Wal Wafi'], ['جعلان بني بو حسن', 'Jalan Bani Bu Hassan'], ['جعلان بني بو علي', 'Jalan Bani Bu Ali'], ['مصيرة', 'Masirah']] },
  { ar: 'الوسطى', en: 'Al Wusta', w: [['هيماء', 'Haima'], ['محوت', 'Mahout'], ['الدقم', 'Duqm'], ['الجازر', 'Al Jazer']] },
];

const MAX_ORDERS_PER_HOUR = 5;
const ORDER_STATUS = ['new', 'contacted', 'confirmed', 'done', 'cancelled'];
const COUNTED = ['confirmed', 'done']; // the statuses in which an ordered part is taken from the stock

/** Adds delta to a part's stock in the saved site settings. */
async function adjustStock(env, partId, delta) {
  const conf = await loadSite(env);
  let st = {};
  try { st = JSON.parse((await meta(env, 'site')) || '{}') || {}; } catch { st = {}; }
  st.site = st.site || {};
  st.site.parts = conf.site.parts.map((x) => (x.id === partId ? { ...x, stock: x.stock + delta } : x));
  await env.DB.prepare("INSERT INTO meta(k,v) VALUES('site',?1) ON CONFLICT(k) DO UPDATE SET v=?1").bind(JSON.stringify(st)).run();
}

/** A visitor's order. The price is worked out here from SITE.plans, never taken from the form. */
async function order(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  if (b.website) return json({ ok: true, id: 0 }); // the hidden field: only a robot fills it
  if (!(b.agree === 1 || b.agree === true)) return json({ error: 'policies not accepted' }, 400);
  const clip = (v, n) => String(v ?? '').replace(/[\u0000-\u001f]/g, ' ').trim().slice(0, n);
  const name = clip(b.name, 80), phone = clip(b.phone, 20), email = clip(b.email, 120), city = clip(b.city, 60), note = clip(b.note, 500);
  const device = clip(b.device, 14).toUpperCase();
  const conf = await loadSite(env);
  // part: the number of a part type; an old form sends 1 / true, meaning "the part" (the first one); 0 / false = none
  const want = b.part === true ? 1 : Math.trunc(Number(b.part)) || 0;
  const pt = want > 0 ? (conf.site.parts.find((x) => x.id === want) || (want === 1 ? conf.site.parts[0] : null)) : null;
  if (want > 0 && !pt) return json({ error: 'bad request' }, 400);
  const part = pt ? pt.id : 0;
  const pl = conf.site.plans.find((x) => x.id === String(b.plan));
  const price = pl ? Math.round((pl.software + (pt ? pt.price : 0)) * 1000) / 1000 : null;
  const waits = pt && pt.stock <= 0 ? pt.lead : 0;
  if (name.length < 2 || !/^[+0-9 ()-]{7,20}$/.test(phone) || price == null) return json({ error: 'bad request' }, 400);
  if (email && !/^[^\s@<>"']+@[^\s@<>"']+$/.test(email)) return json({ error: 'bad request' }, 400);
  if (device && !DEV_RE.test(device)) return json({ error: 'bad request' }, 400);
  // The newer form (v 2) asks for the city, and, when a part is ordered, the delivery address: governorate, wilayat and the address itself.
  // An older app that does not send v is still accepted as before.
  let ship = '';
  if (int(b.v) >= 2) {
    if (city.length < 2) return json({ error: 'bad request' }, 400);
    if (part) {
      const g = PLACES[int(b.gov, -1)], w = g && g.w[int(b.wil, -1)], addr = clip(b.address, 200);
      if (!g || !w || addr.length < 5) return json({ error: 'bad request' }, 400);
      ship = `[التوصيل: ${g.ar} - ${w[0]} - ${addr}] `;
    }
  }
  const now = Date.now();
  const ip = await sha256hex('ip:' + (req.headers.get('cf-connecting-ip') || 'none'));
  const recent = await env.DB.prepare('SELECT COUNT(*) AS n FROM orders WHERE ip=?1 AND created>?2').bind(ip, now - 3600000).first();
  if (recent.n >= MAX_ORDERS_PER_HOUR) return json({ error: 'slow down' }, 429);
  await env.DB.prepare("INSERT INTO orders(created,name,phone,email,city,plan,part,price,currency,device,note,lang,status,ip) VALUES(?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,?11,?12,'new',?13)")
    .bind(now, name, phone, email, city, String(b.plan), part, price, conf.site.currency.en, device, (ship + (waits ? `[out of stock: ${waits} days] ` : '') + note).trim(), b.lang === 'en' ? 'en' : 'ar', ip).run();
  const row = await env.DB.prepare('SELECT id FROM orders WHERE ip=?1 AND created=?2 ORDER BY id DESC LIMIT 1').bind(ip, now).first();
  return json({ ok: true, id: row ? row.id : 0, wait: waits });
}

// ---- renewal requests: an expired customer sends the plan they want and a picture of the payment receipt; the owner approves from the owner app ----
const MAX_RECEIPT_CHARS = 900000; // base64 text, about 670 KB of picture (the app shrinks it first)
const RENEW_PLANS = ['annual', 'life'];

/** Public: the plans and prices a renewal can be asked for, and how to reach the owner. Prices are the "without the part" ones. */
async function publicPlans(env) {
  const c = await loadSite(env);
  return json({ ok: true, currency: c.site.currency, whatsapp: c.site.contact.whatsapp, email: c.site.contact.email,
    plans: c.site.plans.map((p) => ({ id: p.id, ar: c.T.ar.plans[p.id][0], en: c.T.en.plans[p.id][0], price: p.software })),
    parts: c.site.parts.map((x) => ({ id: x.id, ar: x.ar, en: x.en, price: x.price, inStock: x.stock > 0, lead: x.lead })),
    places: PLACES.map((g) => ({ ar: g.ar, en: g.en, w: g.w.map((w) => ({ ar: w[0], en: w[1] })) })) });
}

/** The website's own address (the bare domain) and its pages. */
const SITE_HOST = 'carlaunch.app';
const SITE_PATHS = ['/', '/en', '/policies', '/privacy', '/en/policies', '/en/privacy'];

/** The extra tools the owner can switch on: "live" = the live readings page, "rec" = the gearbox probe and the drive recording. */
const FEATURES = ['live', 'rec'];

/** Known tools only, once each; with [exceptions] a "-name" (switched off for this licence) is kept too. */
function cleanFeatures(v, exceptions) {
  const ok = (x) => FEATURES.includes(x) || (exceptions && x.startsWith('-') && FEATURES.includes(x.slice(1)));
  const list = [...new Set((Array.isArray(v) ? v : String(v || '').split(',')).map((x) => String(x).trim()).filter(ok))];
  // a tool both on and off for one licence: the last word wins
  return list.filter((x, i) => !list.slice(i + 1).some((y) => y.replace('-', '') === x.replace('-', '')));
}

async function featuresAll(env) {
  try { return cleanFeatures(JSON.parse((await meta(env, 'features_all')) || '[]'), false); } catch { return []; }
}

/** What one activated screen gets: its own choice where it has one, otherwise the switch for everyone. */
function effectiveFeatures(own, all) {
  const mine = cleanFeatures(own, true);
  return FEATURES.filter((f) => (mine.includes('-' + f) ? false : mine.includes(f) || all.includes(f)));
}

/** How many days before an annual licence ends a renewal can be asked for (the app checks the same). */
const RENEW_WINDOW_DAYS = 30;

async function renewRequest(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const dev = String(b.dev || '').toUpperCase();
  const plan = String(b.plan || '');
  const receipt = String(b.receipt || '');
  const clip = (v, n) => String(v ?? '').replace(/[\u0000-\u001f]/g, ' ').trim().slice(0, n);
  const phone = clip(b.phone, 20), note = clip(b.note, 300);
  if (!DEV_RE.test(dev) || !RENEW_PLANS.includes(plan)) return json({ error: 'bad request' }, 400);
  if (phone && !/^[+0-9 ()-]{7,20}$/.test(phone)) return json({ error: 'bad request' }, 400);
  // The receipt picture is no longer asked for (the owner confirms the payment by contact); an older app may still send one, which is kept.
  if (receipt && (receipt.length > MAX_RECEIPT_CHARS || !/^[A-Za-z0-9+/=]+$/.test(receipt) || !(receipt.startsWith('/9j/') || receipt.startsWith('iVBOR')))) return json({ error: 'bad receipt' }, 400);
  const lic = await env.DB.prepare("SELECT id, name, type, exp, status FROM licenses WHERE device=?1 AND status!='deleted' ORDER BY created DESC LIMIT 1").bind(dev).first();
  if (!lic) return json({ error: 'no licence' }, 404);
  // A renewal needs the screen ID and the name the licence is registered under; the name has to match the licence's.
  const norm = (v) => String(v ?? '').replace(/\s+/g, ' ').trim().toLowerCase();
  if (!norm(b.name)) return json({ error: 'name required' }, 400);
  // A licence made without a name takes the name given with its first renewal request (there is nothing to check it against).
  if (norm(lic.name) && norm(b.name) !== norm(lic.name)) return json({ error: 'name mismatch' }, 400);
  const lname = norm(lic.name) ? lic.name : clip(b.name, 80);
  const now = Date.now();
  // An active licence: a lifetime one needs no renewal, and an annual one is renewed only in its last RENEW_WINDOW_DAYS days
  // (moving up to lifetime can be asked for at any time).
  if (lic.status === 'active') {
    if (lic.type !== 'annual') return json({ error: 'lifetime' }, 409);
    const daysLeft = Math.floor((Number(lic.exp) - now) / 86400000);
    if (plan !== 'life' && daysLeft > RENEW_WINDOW_DAYS) return json({ error: 'too early', daysLeft, opensIn: daysLeft - RENEW_WINDOW_DAYS }, 409);
  }
  const pending = await env.DB.prepare("SELECT id FROM renewals WHERE device=?1 AND status='new' LIMIT 1").bind(dev).first();
  if (pending) return json({ error: 'pending', id: pending.id }, 409);
  const ip = await sha256hex('ip:' + (req.headers.get('cf-connecting-ip') || 'none'));
  const recent = await env.DB.prepare('SELECT COUNT(*) AS n FROM renewals WHERE ip=?1 AND created>?2').bind(ip, now - 3600000).first();
  if (recent.n >= MAX_ORDERS_PER_HOUR) return json({ error: 'slow down' }, 429);
  const conf = await loadSite(env);
  const pl = conf.site.plans.find((x) => x.id === plan);
  await env.DB.prepare("INSERT INTO renewals(created,device,licence,name,plan,price,currency,phone,note,receipt,status,reply,ip) VALUES(?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,'new','',?11)")
    .bind(now, dev, lic.id, lname, plan, pl.software, conf.site.currency.en, phone, note, receipt, ip).run();
  const row = await env.DB.prepare('SELECT id FROM renewals WHERE ip=?1 AND created=?2 ORDER BY id DESC LIMIT 1').bind(ip, now).first();
  return json({ ok: true, id: row ? row.id : 0 });
}

/** The state of the newest renewal request of a screen (only its status: nothing else is given out). */
async function renewStatus(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const dev = String(b.dev || '').toUpperCase();
  if (!DEV_RE.test(dev)) return json({ error: 'bad request' }, 400);
  const r = await env.DB.prepare('SELECT id, created, plan, status, reply FROM renewals WHERE device=?1 ORDER BY id DESC LIMIT 1').bind(dev).first();
  return json({ ok: true, request: r || null });
}

// ---- chat: a customer (the Link app) and the owner (the owner app) write to each other; the apps ask for news every few seconds ----
// A phone is known by its fingerprint (a hash of ANDROID_ID made in the app): reinstalling the app finds the same chat.
// Opening gives a fresh token (only its hash is kept), which the other calls need.
const FP_RE = /^[0-9a-f]{64}$/;
const MAX_CHAT_BODY = 2000;
const MAX_NEW_CHATS_PER_HOUR = 5;   // per IP
const MAX_CHAT_MSGS_PER_HOUR = 40;  // per chat, from the customer
const CHAT_HISTORY = 300;           // messages given back at most
const chatLine = (v, n) => String(v ?? '').replace(/[\u0000-\u001f\u007f]/g, ' ').trim().slice(0, n);
const chatBody = (v) => String(v ?? '').replace(/\r\n?/g, '\n').replace(/[\u0000-\u0009\u000b-\u001f\u007f]/g, ' ').trim().slice(0, MAX_CHAT_BODY);

/** The owner's switch for every customer: null = messages are on, else { note } (what the customers read; may be empty). */
async function chatOff(env) {
  const v = await meta(env, 'chat_off');
  if (!v) return null;
  try { return { note: String(JSON.parse(v).note || '') }; } catch { return { note: '' }; }
}

async function chatMessages(db, chat, after = 0) {
  const r = await db.prepare('SELECT id, created, sender, body FROM chat_msgs WHERE chat=?1 AND id>?2 ORDER BY id DESC LIMIT ?3').bind(chat, after, CHAT_HISTORY).all();
  return r.results.reverse();
}

/** An earlier chat with the same screen ID is probably the same customer (a new phone, or a factory reset): the owner sees it and decides. */
async function chatHint(db, id) {
  const c = await db.prepare('SELECT id, device FROM chats WHERE id=?1').bind(id).first();
  const o = c && c.device ? await db.prepare("SELECT id FROM chats WHERE device=?1 AND id!=?2 AND status!='merged' ORDER BY id LIMIT 1").bind(c.device, c.id).first() : null;
  // only the newer of the two carries the hint, so the owner merges the new one into the old one
  // hint -1: the owner said they are different customers, so it is not asked again
  await db.prepare('UPDATE chats SET hint=?2 WHERE id=?1 AND hint>=0').bind(id, o && o.id < id ? o.id : 0).run();
}

async function chatOpen(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const db = env.DB, now = Date.now();
  const fp = String(b.fp || ''), name = chatLine(b.name, 60), device = chatLine(b.device, 14).toUpperCase(), info = chatLine(b.info, 200);
  if (!FP_RE.test(fp) || (device && !DEV_RE.test(device))) return json({ error: 'bad request' }, 400);
  const user = b.account ? await sessionUser(env, b.account) : null;
  const known = await db.prepare('SELECT chat FROM chat_fps WHERE fp=?1').bind(fp).first();
  let id = known ? known.chat : 0;
  // signed in to an account that already has a chat: the same customer on another phone, so carry on there
  if (!id && user) id = (await db.prepare("SELECT id FROM chats WHERE user=?1 AND status!='merged' ORDER BY id LIMIT 1").bind(user).first())?.id || 0;
  if (!id) {
    const ip = await sha256hex('ip:' + (req.headers.get('cf-connecting-ip') || 'none'));
    const recent = await db.prepare('SELECT COUNT(*) AS n FROM chats WHERE ip=?1 AND created>?2').bind(ip, now - 3600000).first();
    if (recent.n >= MAX_NEW_CHATS_PER_HOUR) return json({ error: 'slow down' }, 429);
    await db.prepare('INSERT INTO chats(created, last, ip) VALUES(?1, ?1, ?2)').bind(now, ip).run();
    id = (await db.prepare('SELECT id FROM chats WHERE ip=?1 AND created=?2 ORDER BY id DESC LIMIT 1').bind(ip, now).first()).id;
  }
  const token = hex(crypto.getRandomValues(new Uint8Array(32)));
  await db.prepare('INSERT INTO chat_fps(fp, chat, th, created) VALUES(?1, ?2, ?3, ?4) ON CONFLICT(fp) DO UPDATE SET chat=?2, th=?3').bind(fp, id, await sha256hex(token), now).run();
  await db.prepare("UPDATE chats SET name=CASE WHEN ?2!='' THEN ?2 ELSE name END, device=CASE WHEN ?3!='' THEN ?3 ELSE device END, user=CASE WHEN ?4!='' THEN ?4 ELSE user END, info=CASE WHEN ?5!='' THEN ?5 ELSE info END, un_c=0 WHERE id=?1")
    .bind(id, name, device, user || '', info).run();
  await chatHint(db, id);
  const c = await db.prepare('SELECT status, rev FROM chats WHERE id=?1').bind(id).first();
  const off = await chatOff(env);
  return json({ ok: true, token, rev: c.rev, status: c.status, off: !!off, note: off ? off.note : '', messages: await chatMessages(db, id) });
}

/** The chat this phone's fingerprint and token lead to, or null. */
async function chatAuth(db, b) {
  const fp = String(b.fp || ''), token = String(b.token || '');
  if (!FP_RE.test(fp) || !FP_RE.test(token)) return null;
  const r = await db.prepare('SELECT f.chat, f.th, c.status, c.rev FROM chat_fps f JOIN chats c ON c.id=f.chat WHERE f.fp=?1').bind(fp).first();
  return r && r.th === (await sha256hex(token)) ? r : null;
}

async function chatSend(env, req, ctx) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const db = env.DB, now = Date.now();
  const a = await chatAuth(db, b);
  if (!a) return json({ error: 'open again' }, 401);
  if (a.status === 'blocked') return json({ error: 'blocked' }, 403);
  if (await chatOff(env)) return json({ error: 'chat off' }, 423);
  const body = chatBody(b.body);
  if (!body) return json({ error: 'bad request' }, 400);
  const recent = await db.prepare("SELECT COUNT(*) AS n FROM chat_msgs WHERE chat=?1 AND sender='c' AND created>?2").bind(a.chat, now - 3600000).first();
  if (recent.n >= MAX_CHAT_MSGS_PER_HOUR) return json({ error: 'slow down' }, 429);
  await db.prepare("INSERT INTO chat_msgs(chat, created, sender, body) VALUES(?1, ?2, 'c', ?3)").bind(a.chat, now, body).run();
  // writing again reopens a chat the owner closed
  await db.prepare("UPDATE chats SET last=?2, un_o=un_o+1, status='open' WHERE id=?1").bind(a.chat, now).run();
  const m = await db.prepare("SELECT id, created FROM chat_msgs WHERE chat=?1 AND sender='c' ORDER BY id DESC LIMIT 1").bind(a.chat).first();
  await later(ctx, () => pushToOwner(env, a.chat, body, now));
  return json({ ok: true, id: m.id, created: m.created });
}

/** New messages after `after`. A different `rev` (the chat was merged) gives the whole history again, with reset. `peek` leaves them unread. */
async function chatPoll(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const db = env.DB;
  const a = await chatAuth(db, b);
  if (!a) return json({ error: 'open again' }, 401);
  const reset = int(b.rev, -1) !== a.rev;
  const messages = await chatMessages(db, a.chat, reset ? 0 : Math.max(int(b.after), 0));
  if (!b.peek) await db.prepare('UPDATE chats SET un_c=0 WHERE id=?1').bind(a.chat).run();
  const off = await chatOff(env);
  return json({ ok: true, rev: a.rev, status: a.status, off: !!off, note: off ? off.note : '', reset, messages });
}


// ---- chat files: a picture or a file passes through here only until the other side has it ----
// The phone encrypts it (AES-GCM, a fresh key that travels in the chat message) and keeps its own copy; the server keeps the bytes in KV
// until the other side downloads them (then they are deleted at once) or for FILE_DAYS at most (KV forgets them by itself).
// Limits keep the storage from filling: a size per file, a total per customer, a count per day, and a ceiling for everything.
const FILE_MAX = 5 * 1024 * 1024 + 64;          // bytes, after encryption
const FILE_DAYS = 3;
const DAY_MS = 86400000;
const FILE_CAP = 500 * 1024 * 1024;              // everything waiting to be downloaded, all chats together
const FILE_CHAT_PENDING = 20 * 1024 * 1024;      // waiting, from one customer
const FILE_CHAT_PER_DAY = 30;                    // sent by one customer in a day
const FILE_ID_RE = /^[0-9a-f]{32}$/;
const MIME_RE = /^[a-z0-9.+-]{1,40}\/[a-z0-9.+-]{1,60}$/;
const FILE_MARK = '\u0001';                      // a chat message that starts with it is a file: the rest is its JSON
const filesKv = (env) => env.FILES || env.APKS;

/** Bytes waiting to be downloaded (all chats, or one chat from one side). */
async function filesWaiting(db, now, chat = 0, sender = '') {
  const r = chat
    ? await db.prepare('SELECT COALESCE(SUM(size),0) AS n FROM chat_files WHERE chat=?1 AND sender=?2 AND got=0 AND expires>?3 AND size>0').bind(chat, sender, now).first()
    : await db.prepare('SELECT COALESCE(SUM(size),0) AS n FROM chat_files WHERE got=0 AND expires>?1 AND size>0').bind(now).first();
  return r.n;
}

/** What a push says about a file message. */
const fileLabel = (meta) => (/^image\//.test(meta.m) ? '📷 ' : '📎 ') + meta.n;

/**
 * Upload: the encrypted bytes as the body; header x-meta = JSON { n: name, m: type, k: key (64 hex) }.
 * The customer app signs in with x-fp and x-token (as the other chat calls); the owner app with x-ticket from the admin action chatFileTicket.
 * The chat message is written here too, so a file never arrives without its message or the other way round.
 */
async function chatFileUpload(env, req, ctx) {
  const db = env.DB, now = Date.now(), kv = filesKv(env);
  if (!kv) return json({ error: 'files off' }, 503);
  let meta;
  try { meta = JSON.parse(req.headers.get('x-meta') || ''); } catch { return json({ error: 'bad request' }, 400); }
  const name = chatLine(meta && meta.n, 120) || 'file', mime = String((meta && meta.m) || '').toLowerCase(), key = String((meta && meta.k) || '');
  if (!MIME_RE.test(mime) || !FP_RE.test(key)) return json({ error: 'bad request' }, 400);
  let chat, sender, id;
  const ticket = String(req.headers.get('x-ticket') || '');
  if (ticket) {
    const t = FILE_ID_RE.test(ticket) ? await db.prepare("SELECT chat FROM chat_files WHERE id=?1 AND sender='o' AND size=-1 AND created>?2").bind(ticket, now - 600000).first() : null;
    if (!t) return json({ error: 'not allowed' }, 401);
    chat = t.chat; sender = 'o'; id = ticket;
  } else {
    const a = await chatAuth(db, { fp: req.headers.get('x-fp'), token: req.headers.get('x-token') });
    if (!a) return json({ error: 'open again' }, 401);
    if (a.status === 'blocked') return json({ error: 'blocked' }, 403);
    if (await chatOff(env)) return json({ error: 'chat off' }, 423);
    chat = a.chat; sender = 'c'; id = hex(crypto.getRandomValues(new Uint8Array(16)));
  }
  const declared = int(req.headers.get('content-length'), 0);
  if (declared > FILE_MAX) return json({ error: 'too big' }, 413);
  const bytes = await req.arrayBuffer();
  if (!bytes.byteLength) return json({ error: 'bad request' }, 400);
  if (bytes.byteLength > FILE_MAX) return json({ error: 'too big' }, 413);
  // rows are kept until they expire (the counts per day need them), the bytes only until downloaded
  await db.prepare('DELETE FROM chat_files WHERE expires<?1').bind(now - DAY_MS).run();
  if (await filesWaiting(db, now) + bytes.byteLength > FILE_CAP) return json({ error: 'full' }, 507);
  if (sender === 'c') {
    if (await filesWaiting(db, now, chat, 'c') + bytes.byteLength > FILE_CHAT_PENDING) return json({ error: 'too much' }, 429);
    const n = await db.prepare("SELECT COUNT(*) AS n FROM chat_files WHERE chat=?1 AND sender='c' AND created>?2").bind(chat, now - DAY_MS).first();
    if (n.n >= FILE_CHAT_PER_DAY) return json({ error: 'slow down' }, 429);
  }
  await kv.put('cf:' + id, bytes, { expirationTtl: FILE_DAYS * 86400 });
  const expires = now + FILE_DAYS * DAY_MS;
  await db.prepare('INSERT INTO chat_files(id, chat, sender, size, created, expires) VALUES(?1, ?2, ?3, ?4, ?5, ?6) ON CONFLICT(id) DO UPDATE SET size=?4, created=?5, expires=?6')
    .bind(id, chat, sender, bytes.byteLength, now, expires).run();
  const m = { m: mime, n: name, s: bytes.byteLength, f: id, k: key, x: expires };
  const body = FILE_MARK + JSON.stringify(m);
  await db.prepare('INSERT INTO chat_msgs(chat, created, sender, body) VALUES(?1, ?2, ?3, ?4)').bind(chat, now, sender, body).run();
  if (sender === 'c') await db.prepare("UPDATE chats SET last=?2, un_o=un_o+1, status='open' WHERE id=?1").bind(chat, now).run();
  else await db.prepare("UPDATE chats SET last=?2, un_c=un_c+1, un_o=0, status=CASE WHEN status='closed' THEN 'open' ELSE status END WHERE id=?1").bind(chat, now).run();
  const row = await db.prepare('SELECT id, created FROM chat_msgs WHERE chat=?1 AND sender=?2 ORDER BY id DESC LIMIT 1').bind(chat, sender).first();
  await later(ctx, () => (sender === 'c' ? pushToOwner(env, chat, fileLabel(m), now) : pushToCustomer(env, chat, fileLabel(m), row.id)));
  return json({ ok: true, id: row.id, created: row.created, body });
}

/** The encrypted bytes, while they wait (the file id is the secret: 128 random bits, known only from the chat). */
async function chatFileGet(env, id) {
  const kv = filesKv(env);
  if (!kv || !FILE_ID_RE.test(id)) return json({ error: 'not found' }, 404);
  const r = await env.DB.prepare('SELECT got, expires FROM chat_files WHERE id=?1 AND size>0').bind(id).first();
  if (!r || r.got || r.expires < Date.now()) return json({ error: 'gone' }, 410);
  const bytes = await kv.get('cf:' + id, 'arrayBuffer');
  if (!bytes) return json({ error: 'gone' }, 410);
  return new Response(bytes, { headers: { 'content-type': 'application/octet-stream', 'cache-control': 'no-store' } });
}

/** The other side has the file: the bytes go now. */
async function chatFileGot(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const id = String(b.f || '');
  if (!FILE_ID_RE.test(id)) return json({ error: 'bad request' }, 400);
  const r = await env.DB.prepare('UPDATE chat_files SET got=?2 WHERE id=?1 AND got=0 AND size>0').bind(id, Date.now()).run();
  if (r.meta.changes && filesKv(env)) await filesKv(env).delete('cf:' + id);
  return json({ ok: true });
}

// ---- push: Firebase Cloud Messaging tells a phone at once that a chat message came (the apps still check by themselves as a fallback) ----
// Secret FCM_SERVICE_ACCOUNT = the service account JSON from Firebase (Project settings -> Service accounts -> Generate new private key).
const PUSH_RE = /^[A-Za-z0-9_:\-]{20,4096}$/;
let fcmCache = null; // { tok, exp } for this Worker instance
const b64url = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');

async function fcmAccess(env, sa) {
  const now = Math.floor(Date.now() / 1000);
  if (fcmCache && fcmCache.exp > now + 60) return fcmCache.tok;
  const head = b64url(enc.encode(JSON.stringify({ alg: 'RS256', typ: 'JWT' })));
  const claims = b64url(enc.encode(JSON.stringify({ iss: sa.client_email, scope: 'https://www.googleapis.com/auth/firebase.messaging', aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 3600 })));
  const der = Uint8Array.from(atob(String(sa.private_key).replace(/-----[^-]+-----/g, '').replace(/\s+/g, '')), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey('pkcs8', der, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
  const sig = b64url(await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, enc.encode(head + '.' + claims)));
  const r = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: 'grant_type=' + encodeURIComponent('urn:ietf:params:oauth:grant-type:jwt-bearer') + '&assertion=' + head + '.' + claims + '.' + sig,
  });
  const j = await r.json();
  if (!j.access_token) throw new Error('fcm auth ' + r.status);
  fcmCache = { tok: j.access_token, exp: now + int(j.expires_in, 3600) };
  return fcmCache.tok;
}

/** Sends [data] to each token; returns the tokens Firebase says are gone (the app was removed), so they can be forgotten. */
async function fcmSend(env, tokens, data) {
  if (!env.FCM_SERVICE_ACCOUNT || !tokens.length) return [];
  let sa;
  try { sa = JSON.parse(env.FCM_SERVICE_ACCOUNT); } catch { return []; }
  const access = await fcmAccess(env, sa);
  const dead = [];
  for (const token of tokens) {
    const r = await fcmPost(sa, access, { token, data });
    if (r.status === 404 || (r.status === 400 && /UNREGISTERED|INVALID_ARGUMENT/.test(await r.text()))) dead.push(token);
  }
  return dead;
}

const fcmPost = (sa, access, message) => fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
  method: 'POST', headers: { authorization: 'Bearer ' + access, 'content-type': 'application/json' },
  body: JSON.stringify({ message: { ...message, android: { priority: 'HIGH', ttl: '86400s' } } }),
});

/** One message to every app subscribed to [topic] (the customer app joins "all"): a single request, however many phones. */
async function fcmTopic(env, topic, data) {
  if (!env.FCM_SERVICE_ACCOUNT) return false;
  let sa;
  try { sa = JSON.parse(env.FCM_SERVICE_ACCOUNT); } catch { return false; }
  const r = await fcmPost(sa, await fcmAccess(env, sa), { topic, data });
  return r.ok;
}

/** The customer app's notices page: what was sent to everyone since this app said hello first, and what was sent to it alone. */
async function myNotices(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const fp = String(b.fp || '');
  if (!FP_RE.test(fp)) return json({ error: 'bad request' }, 400);
  const i = await env.DB.prepare('SELECT created FROM installs WHERE fp=?1').bind(fp).first();
  if (!i) return json({ ok: true, notices: [] });
  const q = "SELECT id, created, title, body FROM notices WHERE (target=?1 OR (target='all' AND created>=?2))";
  let rows;
  // a notice this app has read is gone from its list (the owner still sees it, with who read it)
  try { rows = await env.DB.prepare(q + ' AND id NOT IN (SELECT notice_id FROM notice_reads WHERE fp=?1) ORDER BY id DESC LIMIT 50').bind(fp, i.created).all(); }
  catch { rows = await env.DB.prepare(q + ' ORDER BY id DESC LIMIT 50').bind(fp, i.created).all(); } // a database before notice_reads
  return json({ ok: true, notices: rows.results });
}

/** The customer app opened its notices page: the ones it showed are read (they will not come back to it). */
const NOTICE_READS_SQL = 'CREATE TABLE IF NOT EXISTS notice_reads (notice_id INTEGER NOT NULL, fp TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (notice_id, fp))';

async function readNotices(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const fp = String(b.fp || '');
  const ids = [...new Set((Array.isArray(b.ids) ? b.ids : []).map((x) => Number(x)).filter((x) => Number.isInteger(x) && x > 0))].slice(0, 50);
  if (!FP_RE.test(fp)) return json({ error: 'bad request' }, 400);
  if (!ids.length) return json({ ok: true, read: 0 });
  const i = await env.DB.prepare('SELECT created FROM installs WHERE fp=?1').bind(fp).first();
  if (!i) return json({ error: 'not found' }, 404);
  const marks = ids.map((_, k) => '?' + (k + 4)).join(',');
  const mark = () => env.DB.prepare(`INSERT OR IGNORE INTO notice_reads (notice_id, fp, at) SELECT id, ?1, ?3 FROM notices
    WHERE id IN (${marks}) AND (target=?1 OR (target='all' AND created>=?2))`).bind(fp, i.created, Date.now(), ...ids).run();
  let r;
  // a database made before 1.76.0 has no notice_reads yet: it is made here, so no manual migration is needed
  try { r = await mark(); } catch { await env.DB.prepare(NOTICE_READS_SQL).run(); r = await mark(); }
  return json({ ok: true, read: r.meta.changes });
}

// ---- installs and notices: each customer app says it is there (with its push token); the owner sends a notice to all of them or to one ----
const MAX_NEW_INSTALLS_PER_HOUR = 10; // per IP

async function installHello(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const fp = String(b.fp || ''), push = String(b.push || '');
  const device = chatLine(b.device, 14).toUpperCase(), name = chatLine(b.name, 60), ver = chatLine(b.ver, 20);
  if (!FP_RE.test(fp) || (push && !PUSH_RE.test(push)) || (device && !DEV_RE.test(device))) return json({ error: 'bad request' }, 400);
  const db = env.DB, now = Date.now();
  const known = await db.prepare('SELECT fp FROM installs WHERE fp=?1').bind(fp).first();
  if (!known) {
    const ip = await sha256hex('ip:' + (req.headers.get('cf-connecting-ip') || 'none'));
    const recent = await db.prepare('SELECT COUNT(*) AS n FROM installs WHERE ip=?1 AND created>?2').bind(ip, now - 3600000).first();
    if (recent.n >= MAX_NEW_INSTALLS_PER_HOUR) return json({ error: 'slow down' }, 429);
    await db.prepare('INSERT INTO installs(fp, created, last, ip) VALUES(?1, ?2, ?2, ?3)').bind(fp, now, ip).run();
  }
  await db.prepare("UPDATE installs SET last=?2, push=CASE WHEN ?3!='' THEN ?3 ELSE push END, name=CASE WHEN ?4!='' THEN ?4 ELSE name END, device=CASE WHEN ?5!='' THEN ?5 ELSE device END, ver=CASE WHEN ?6!='' THEN ?6 ELSE ver END WHERE fp=?1")
    .bind(fp, now, push, name, device, ver).run();
  // When the app was first seen (its free week counts from then, also after a reinstall) and the owner's choice for it:
  // lock 0 = by the licence (the default), 1 = closed by the owner, 2 = opened by the owner.
  const row = await db.prepare('SELECT created, lock FROM installs WHERE fp=?1').bind(fp).first();
  return json({ ok: true, created: row ? row.created : now, lock: row ? (row.lock || 0) : 0, now });
}



/** Runs [job] after the answer when the Worker gives a ctx (so a slow push never slows the app), else right away; a failure is only logged. */
async function later(ctx, job) {
  const p = job().catch((e) => console.error('push', e));
  if (ctx && ctx.waitUntil) ctx.waitUntil(p); else await p;
}

async function ownerPushTokens(env) {
  try { return JSON.parse((await meta(env, 'owner_push')) || '[]').filter((t) => PUSH_RE.test(t)); } catch { return []; }
}
async function setOwnerPushTokens(env, list) {
  await env.DB.prepare("INSERT INTO meta(k,v) VALUES('owner_push',?1) ON CONFLICT(k) DO UPDATE SET v=?1").bind(JSON.stringify(list.slice(0, 5))).run();
}

/** A customer wrote: the owner's phones hear of it. */
async function pushToOwner(env, chat, body, at) {
  const tokens = await ownerPushTokens(env);
  const c = await env.DB.prepare('SELECT name, device FROM chats WHERE id=?1').bind(chat).first();
  const dead = await fcmSend(env, tokens, { type: 'chat', chat: String(chat), who: String(c?.name || c?.device || '#' + chat).slice(0, 60), body: body.slice(0, 200), at: String(at || 0) });
  if (dead.length) await setOwnerPushTokens(env, tokens.filter((t) => !dead.includes(t)));
}

/** The owner answered: every phone of that customer hears of it. */
async function pushToCustomer(env, chat, body, id) {
  const rows = (await env.DB.prepare("SELECT push FROM chat_fps WHERE chat=?1 AND push!=''").bind(chat).all()).results.map((r) => r.push);
  const dead = await fcmSend(env, rows, { type: 'chat', body: body.slice(0, 200), id: String(id || 0) });
  for (const t of dead) await env.DB.prepare("UPDATE chat_fps SET push='' WHERE push=?1").bind(t).run();
}

/** The customer's app gives its push token (it changes now and then). */
async function chatPush(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  const a = await chatAuth(env.DB, b);
  if (!a) return json({ error: 'open again' }, 401);
  const push = String(b.push || '');
  if (push && !PUSH_RE.test(push)) return json({ error: 'bad request' }, 400);
  await env.DB.prepare('UPDATE chat_fps SET push=?2 WHERE fp=?1').bind(String(b.fp), push).run();
  return json({ ok: true });
}

const IMG_CACHE = {};
const imgBytes = (k) => IMG_CACHE[k] || (IMG_CACHE[k] = Uint8Array.from(atob(IMG[k]), (c) => c.charCodeAt(0)));

export async function handle(request, env, ctx) {
  // Nothing reaches the visitor as Cloudflare's "Worker threw exception" page: a failure (a storage hiccup, a limit) becomes a short
  // answer the apps understand, or a plain page for a browser, and is logged.
  try {
    return await route(request, env, ctx);
  } catch (e) {
    console.error('unhandled', request.method, new URL(request.url).pathname, e && e.stack || e);
    if (/text\/html/.test(request.headers.get('accept') || '')) {
      return new Response('<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><body style="font-family:sans-serif;background:#1b2440;color:#fff;text-align:center;padding:40px 16px"><h2>تعذّر فتح الصفحة الآن</h2><p>حدث خطأ مؤقت. حاول مرة أخرى بعد قليل.</p><p dir="ltr">Something went wrong for a moment. Please try again shortly.</p></body>',
        { status: 503, headers: { 'content-type': 'text/html; charset=utf-8', 'retry-after': '30', 'cache-control': 'no-store' } });
    }
    return json({ error: 'server error' }, 503);
  }
}

async function route(request, env, ctx) {
  const url = new URL(request.url);
  // The website lives on the bare domain: www and the site pages asked on the API address are sent there (the API, the downloads and
  // the old workers.dev address stay as they are, so no app is cut off).
  const host = url.hostname.toLowerCase();
  if (host === 'www.' + SITE_HOST) return Response.redirect('https://' + SITE_HOST + url.pathname + url.search, 301);
  if (host === 'api.' + SITE_HOST && request.method === 'GET' && SITE_PATHS.includes(url.pathname) && (url.pathname !== '/' || /text\/html/.test(request.headers.get('accept') || '')))
    return Response.redirect('https://' + SITE_HOST + url.pathname + url.search, 301);
  if (request.method === 'GET' && url.pathname === '/api/ping') return json({ ok: true, service: 'carlink' });
  // The website: a browser asking for "/" gets the page; anything else (a script, a health check) still gets the small JSON.
  if (request.method === 'GET' && url.pathname === '/') return /text\/html/.test(request.headers.get('accept') || '') ? await sitePage(env, 'ar') : json({ ok: true, service: 'carlink' });
  if (request.method === 'GET' && url.pathname === '/en') return await sitePage(env, 'en');
  if (request.method === 'GET' && (url.pathname === '/policies' || url.pathname === '/privacy')) return await sitePage(env, 'ar', 'policies');
  if (request.method === 'GET' && (url.pathname === '/en/policies' || url.pathname === '/en/privacy')) return await sitePage(env, 'en', 'policies');
  if (request.method === 'GET' && url.pathname === '/api/plans') return await publicPlans(env);
  const fo = /^\/font\/(regular|bold)\.woff2$/.exec(url.pathname);
  if (request.method === 'GET' && fo) return new Response(imgBytes('cairo_' + fo[1]), { headers: { 'content-type': 'font/woff2', 'cache-control': 'public, max-age=31536000, immutable', 'x-content-type-options': 'nosniff' } });
  const im = /^\/img\/([a-z]+)\.webp$/.exec(url.pathname);
  if (request.method === 'GET' && im && IMG[im[1]]) return new Response(imgBytes(im[1]), { headers: { 'content-type': 'image/webp', 'cache-control': 'public, max-age=86400', 'x-content-type-options': 'nosniff' } });
  if (request.method === 'GET' && url.pathname === '/api/latest') return await latestPublic(env);
  if (request.method === 'GET' && url.pathname.startsWith('/dl/')) {
    let name;
    try { name = decodeURIComponent(url.pathname.slice(4)); } catch { return json({ error: 'not found' }, 404); }
    return await download(env, name);
  }
  const cf = /^\/api\/chat\/file\/([0-9a-f]{32})$/.exec(url.pathname);
  if (request.method === 'GET' && cf) return await chatFileGet(env, cf[1]);
  if (request.method !== 'POST') return json({ error: 'not found' }, 404);
  try {
    if (url.pathname === '/api/check') return await check(env, request);
    if (url.pathname === '/api/admin') return await admin(env, request, ctx);
    if (url.pathname === '/api/account/login') return await login(env, request);
    if (url.pathname === '/api/account/licenses') return await myLicenses(env, request);
    if (url.pathname === '/api/account/logout') return await logout(env, request);
    if (url.pathname === '/api/order') return await order(env, request);
    if (url.pathname === '/api/renew') return await renewRequest(env, request);
    if (url.pathname === '/api/renew/status') return await renewStatus(env, request);
    if (url.pathname === '/api/chat/open') return await chatOpen(env, request);
    if (url.pathname === '/api/chat/send') return await chatSend(env, request, ctx);
    if (url.pathname === '/api/chat/push') return await chatPush(env, request);
    if (url.pathname === '/api/install') return await installHello(env, request);
    if (url.pathname === '/api/notices') return await myNotices(env, request);
    if (url.pathname === '/api/notices/read') return await readNotices(env, request);
    if (url.pathname === '/api/chat/poll') return await chatPoll(env, request);
    if (url.pathname === '/api/chat/file') return await chatFileUpload(env, request, ctx);
    if (url.pathname === '/api/chat/got') return await chatFileGot(env, request);
  } catch (e) {
    console.error('server error', e);
    return json({ error: 'server error' }, 500);
  }
  return json({ error: 'not found' }, 404);
}

// ---- images: generated by server/tools/embed-images.py, do not edit ----
const IMG = {
  logo: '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',
  dash: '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',
  look: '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',
  map: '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',
  alert: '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',
  phone: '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',
  trips: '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',
  cairo_regular: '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',
  cairo_bold: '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',
};
// ---- end of images ----

export default { fetch: (request, env, ctx) => handle(request, env, ctx) };
