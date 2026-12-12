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
    case 'siteGet': {
      const c = await loadSite(env);
      const texts = {}, custom = {};
      for (const lang of ['ar', 'en']) { texts[lang] = {}; custom[lang] = Object.keys(c.ov[lang]); for (const [, path] of FIELDS) texts[lang][path] = String(getPath(c.T[lang], path) ?? ''); }
      const plans = c.site.plans.map((p) => ({ ...p, name: T.ar.plans[p.id][0] }));
      return json({ ok: true, site: { demo: c.site.demo, currency: c.site.currency, whatsapp: c.site.contact.whatsapp, email: c.site.contact.email, plans },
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
          const sw = Number(q.software), wp = Number(q.withPart);
          if (!(sw >= 0 && sw <= 100000) || !(wp >= 0 && wp <= 100000)) return json({ error: 'bad price' }, 400);
          st.site.plans = st.site.plans.filter((x) => x.id !== base.id).concat([{ id: base.id, software: Math.round(sw * 1000) / 1000, withPart: Math.round(wp * 1000) / 1000 }]);
        }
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
      const st = ['new', 'contacted', 'done', 'cancelled'].includes(b.status) ? b.status : null;
      const rows = await db.prepare('SELECT id,created,name,phone,email,city,plan,part,price,currency,device,note,lang,status FROM orders WHERE (?1 IS NULL OR status=?1) ORDER BY id DESC LIMIT ?2').bind(st, Math.min(Math.max(int(b.limit, 100), 1), 500)).all();
      return json({ ok: true, orders: rows.results });
    }
    case 'orderSet': {
      const st = ['new', 'contacted', 'done', 'cancelled'].includes(b.status) ? b.status : null;
      if (!st || int(b.oid) <= 0) return json({ error: 'bad request' }, 400);
      const r = await db.prepare('UPDATE orders SET status=?2 WHERE id=?1').bind(int(b.oid), st).run();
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
      ['🚘', 'لوحة قيادة متكاملة', 'السرعة، ودوران المحرك وحرارته، واستهلاك الوقود، والخريطة في شاشة واحدة، مع أشكال متعددة للعدّادات.'],
      ['🔌', 'قراءة مباشرة عبر OBD', 'صِل قارئ OBD بالبلوتوث لتعرض الشاشة حرارة المحرك وحمله وجهد البطارية واستهلاك الوقود.'],
      ['🗺️', 'خرائط دون إنترنت', 'خريطة حيّة تتبع مسارك، وتنزيل منطقتك كاملة، وحفظ الأماكن المفضلة، وبدء الرحلة بلمسة واحدة.'],
      ['🚨', 'تنبيهات ذكية', 'إنذار صوتي ومرئي عند تجاوز السرعة أو ارتفاع حرارة المحرك أو ضعف البطارية.'],
      ['⛽', 'الرحلات والاستهلاك', 'تُسجَّل كل رحلة تلقائياً مع استهلاك الوقود وتكلفتها، إضافة إلى تقرير شهري جاهز.'],
      ['🧰', 'الفحص والصيانة', 'افحص أعطال السيارة بلمسة واحدة، وتلقَّ تذكيراً بمواعيد تغيير الزيت والمرشّحات والإطارات.'],
      ['🎵', 'الترفيه', 'مقاطع صوتية ومرئية ويوتيوب أثناء توقف السيارة.'],
      ['📱', 'تطبيق الهاتف', 'اعرف موقع سيارتك، وأرسل الملفات إلى الشاشة واستقبلها، وشغّل الصوتيات، وتابع رحلاتك.'],
    ],
    ah: 'التطبيقات', apps: [
      ['unit', 'تطبيق الشاشة', 'Car Launcher على شاشة السيارة (أندرويد 8 فأحدث).'],
      ['link', 'تطبيق الهاتف', 'موقع السيارة، والملفات، والمشغّل، والرحلات من هاتفك.'],
    ],
    dl: 'تنزيل', ver: 'الإصدار',
    ph: 'الخطط والأسعار', phSub: 'اختر الخطة المناسبة، مع القطعة أو بدونها.',
    tWith: 'مع القطعة', tWithout: 'بدون القطعة',
    partNote: 'القطعة: قارئ OBD يعمل بالبلوتوث، جاهز للربط بالشاشة. (سيُؤكَّد الطراز والتفاصيل لاحقاً.)',
    noPartNote: 'بدون القطعة: مناسبة لمن يملك قارئ OBD يعمل بالبلوتوث، أو لا يحتاج إلى قراءة بيانات السيارة.',
    plans: { annual: ['سنوية', 'ترخيص لمدة سنة، قابل للتجديد عند الحاجة.'], life: ['مدى الحياة', 'دفعة واحدة دون تجديد.'] },
    incl: ['جميع مزايا التطبيق', 'التحديثات من الخادم', 'تطبيق الهاتف', 'الدعم عبر واتساب'], per: { annual: '/ سنة', life: 'دفعة واحدة' },
    pick: 'اطلب هذه الخطة',
    oh: 'اطلب الآن', oSub: 'اترك بياناتك وسنتواصل معك لتأكيد الطلب. لا يتم أي دفع عبر الموقع.',
    f: { name: 'الاسم', phone: 'رقم الجوال / واتساب', email: 'البريد الإلكتروني (اختياري)', city: 'المدينة (اختياري)', plan: 'الخطة', part: 'مع القطعة', device: 'رقم الشاشة (اختياري)', deviceHint: 'يظهر في التطبيق بالصيغة AB12-CD34-EF56', note: 'ملاحظات (اختياري)', send: 'إرسال الطلب', total: 'السعر' },
    ok: 'تم استلام طلبك، ورقمه', okTail: 'وسنتواصل معك قريباً.', err: 'تعذّر إرسال الطلب. تحقّق من البيانات وأعد المحاولة.', wait: 'تحقّق من الاسم ورقم الجوال.', many: 'عدد الطلبات كبير. أعد المحاولة بعد قليل.',
    faqH: 'أسئلة شائعة', faq: [
      ['هل أحتاج إلى القطعة؟', 'يعمل التطبيق دونها بوصفه واجهة ولوحة قيادة وخرائط. وتضيف القطعة (قارئ OBD) القراءة المباشرة لبيانات السيارة، كالحرارة والبطارية وأكواد الأعطال.'],
      ['هل يعمل دون إنترنت؟', 'نعم، تعمل الخرائط التي تنزّلها دون إنترنت. أما التحديثات والتفعيل فيتطلبان اتصالاً.'],
      ['كيف يُفعَّل الترخيص؟', 'ترسل إلينا رقم الشاشة فنجهّز الترخيص، ثم يُثبَّت تلقائياً على الشاشة عند أول اتصال بالإنترنت.'],
      ['هل الدفع عبر الموقع؟', 'لا. تترك طلبك ونتواصل معك لتأكيده وترتيب الدفع والتسليم.'],
    ],
    agree: 'أوافق على',
    pol: {
      h: 'السياسات والخصوصية', updated: 'آخر تحديث: ديسمبر 2026', termsH: 'سياسات الاستخدام', privH: 'سياسة الخصوصية', back: 'العودة إلى الرئيسية', contactH: 'للتواصل',
      terms: [
        ['نطاق الخدمة', 'يشمل الاشتراك تطبيقين فقط: تطبيق الشاشة (Car Launcher) وتطبيق الهاتف، بالمزايا المتاحة فيهما وقت الاشتراك.'],
        ['المبلغ المدفوع', 'أي مبلغ يُدفع، سواء كان قيمة الاشتراك أو ثمن القطعة (إن وُجدت)، لا يحق للمشترك استرداده بعد إتمام الدفع.'],
        ['الخدمات الإضافية', 'لا يحق للمشترك طلب خدمات أو مزايا إضافية غير الموجودة في التطبيقين، ولا طلب تطوير أو تخصيص خاص. وقد تُضاف مزايا جديدة عبر التحديثات وفق تقدير المالك.'],
        ['خدمات يوتيوب', 'تعمل خدمات يوتيوب عبر حساب المستخدم نفسه، وتخضع لشروط يوتيوب وجوجل وسياساتهما. ولا نتحمّل مسؤولية عدم عملها أو توقفها أو تغيّر أدائها.'],
        ['الترخيص والتجديد', 'يرتبط الترخيص برقم الشاشة. عند انتهاء الترخيص السنوي تتوقف المزايا المرتبطة به بعد مهلة السماح الظاهرة في التطبيق، ويمكن التجديد بطلب من التطبيق مع إرفاق إيصال الدفع.'],
        ['السلامة والدقة', 'قراءات السيارة والتنبيهات والخرائط للاسترشاد فقط، وقد لا تكون دقيقة دائماً. ويظل السائق مسؤولاً عن القيادة الآمنة والالتزام بأنظمة المرور، ولا نتحمّل مسؤولية أي ضرر ناتج عن الاعتماد عليها.'],
        ['التحديثات والتعديل', 'قد نحدّث التطبيقين أو نعدّل مزاياهما أو هذه السياسات، ويُعدّ استمرارك في الاستخدام موافقة على التعديلات.'],
      ],
      priv: [
        ['البيانات التي نجمعها', 'عند طلب الاشتراك: الاسم ورقم الجوال والبريد الإلكتروني (اختياري) والمدينة (اختياري) ورقم الشاشة وملاحظاتك. وعند طلب التجديد: رقم الشاشة والخطة وصورة إيصال الدفع ورقم جوالك (اختياري). وللترخيص: رقم الشاشة واسم العميل وحالة الترخيص وتاريخ آخر اتصال ورقم إصدار التطبيق. وللحسابات: اسم المستخدم، وكلمة المرور لا تُحفظ إلا مشفّرة.'],
        ['عنوان الإنترنت (IP)', 'لا نحفظ عنوانك كما هو، بل ناتج تشفير أحادي الاتجاه منه فقط، لتحديد عدد الطلبات المسموح بها في الساعة ومنع إساءة الاستخدام.'],
        ['البيانات التي تبقى على جهازك', 'الموقع والرحلات وقراءات السيارة والملفات المنقولة بين الهاتف والشاشة تُعالَج على أجهزتك وعلى شبكتك المحلية، ولا تُرسَل إلى خوادمنا.'],
        ['أطراف ثالثة', 'تُحمَّل بلاطات الخرائط من خوادم OpenStreetMap، فيعرف الموقع عنوان الإنترنت الخاص بك والمنطقة التي تعرضها على الخريطة. وتعمل خدمات يوتيوب عبر حسابك لدى جوجل. ويُستضاف خادم الترخيص والموقع لدى Cloudflare.'],
        ['كيف نستخدم البيانات', 'نستخدمها لإصدار التراخيص وتجديدها، وللتواصل معك بشأن طلبك، وللدعم. ولا نبيع بياناتك ولا نشاركها مع أي جهة إعلانية.'],
        ['الاحتفاظ والحذف', 'نحتفظ بالبيانات ما دام الترخيص أو الطلب قائماً. ويمكنك طلب حذف بياناتك بالتواصل معنا عبر الوسائل المذكورة في الموقع.'],
        ['الأمان', 'تُنقل البيانات عبر اتصال مشفّر (HTTPS)، ولا تُحفظ كلمات المرور إلا بصيغة مشفّرة. ومع ذلك لا يمكن ضمان الأمان المطلق.'],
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
      ['🚘', 'A complete dashboard', 'Speed, RPM, engine temperature, fuel use and the map on one screen, with several gauge styles.'],
      ['🔌', 'Live OBD readings', 'Plug in a Bluetooth OBD reader and the screen shows temperature, engine load, battery and fuel.'],
      ['🗺️', 'Offline maps', 'A live map of your route, download your whole area, save favourite places, start a trip in one tap.'],
      ['🚨', 'Smart alerts', 'Sound and on-screen alarms for speeding, a hot engine or a weak battery.'],
      ['⛽', 'Trips and fuel', 'Every trip is logged automatically with fuel use and cost, plus a ready monthly report.'],
      ['🧰', 'Faults and service', 'Check fault codes in one tap, with reminders for oil, filters and tyres.'],
      ['🎵', 'Entertainment', 'Audio, video and YouTube while you are parked.'],
      ['📱', 'Phone app', 'Find your car, send and receive files, control audio and follow your trips.'],
    ],
    ah: 'Apps', apps: [
      ['unit', 'Screen app', 'Car Launcher on the car screen (Android 8 or newer).'],
      ['link', 'Phone app', 'Car location, files, player and trips from your phone.'],
    ],
    dl: 'Download', ver: 'Version',
    ph: 'Plans and prices', phSub: 'Pick a plan, with the part or without it.',
    tWith: 'With the part', tWithout: 'Without the part',
    partNote: 'The part: a Bluetooth OBD reader, ready to pair with the screen. (Model and details to be confirmed.)',
    noPartNote: 'Without the part: if you already have a Bluetooth OBD reader, or do not need car readings.',
    plans: { annual: ['Annual', 'A one-year licence, renewable when you need it.'], life: ['Lifetime', 'Pay once, no renewals.'] },
    incl: ['Every app feature', 'Updates from the server', 'Phone app', 'WhatsApp support'], per: { annual: '/ year', life: 'one time' },
    pick: 'Order this plan',
    oh: 'Order now', oSub: 'Leave your details and we will contact you to confirm. Nothing is paid on this site.',
    f: { name: 'Name', phone: 'Mobile / WhatsApp', email: 'Email (optional)', city: 'City (optional)', plan: 'Plan', part: 'With the part', device: 'Screen ID (optional)', deviceHint: 'Shown in the app as AB12-CD34-EF56', note: 'Notes (optional)', send: 'Send order', total: 'Price' },
    ok: 'Your order was received. Number', okTail: 'We will contact you soon.', err: 'The order could not be sent. Check the details and try again.', wait: 'Check your mobile number and name.', many: 'Too many orders, try again later.',
    faqH: 'FAQ', faq: [
      ['Do I need the part?', 'The app works without it as a launcher, dashboard and maps. The part (an OBD reader) adds live readings such as temperature, battery and fault codes.'],
      ['Does it work offline?', 'Yes, maps you download work offline. Updates and activation need a connection.'],
      ['How is the licence activated?', 'You send the screen ID, we prepare the licence, and it installs itself on the screen on its first connection.'],
      ['Is payment on the site?', 'No. You leave your order and we contact you to confirm, arrange payment and delivery.'],
    ],
    agree: 'I agree to the',
    pol: {
      h: 'Policies and privacy', updated: 'Last updated: December 2026', termsH: 'Terms of use', privH: 'Privacy policy', back: 'Back to the home page', contactH: 'Contact',
      terms: [
        ['Scope of the service', 'A subscription covers two apps only: the screen app (Car Launcher) and the phone app, with the features they offer at the time of subscribing.'],
        ['Amount paid', 'Any amount paid, whether the subscription fee or the price of the part (if any), cannot be refunded once the payment is made.'],
        ['Additional services', 'The subscriber has no right to ask for services or features beyond those in the two apps, nor for custom development or customisation. New features may be added through updates at the owner’s discretion.'],
        ['YouTube services', 'YouTube services work through the user’s own account and are subject to the terms and policies of YouTube and Google. We are not responsible if they do not work, stop working, or change.'],
        ['Licence and renewal', 'The licence is tied to the screen ID. When a yearly licence ends, the features tied to it stop after the grace period shown in the app. You can renew by sending a request from the app with the payment receipt attached.'],
        ['Safety and accuracy', 'Car readings, alerts and maps are for guidance only and may not always be accurate. The driver remains responsible for driving safely and obeying traffic laws, and we are not liable for any harm caused by relying on them.'],
        ['Updates and changes', 'We may update the apps or change their features or these policies. Continuing to use them means you accept the changes.'],
      ],
      priv: [
        ['What we collect', 'When you ask to subscribe: name, mobile number, email (optional), city (optional), screen ID and your notes. When you ask to renew: screen ID, plan, a picture of the payment receipt and your mobile number (optional). For the licence: screen ID, customer name, licence state, last connection date and app version. For accounts: a user name, and the password is only kept encrypted.'],
        ['Internet address (IP)', 'We do not keep your address as it is, only a one-way hash of it, to limit how many requests are allowed per hour and to prevent abuse.'],
        ['What stays on your device', 'Location, trips, car readings and the files moved between the phone and the screen are handled on your devices and your local network, and are not sent to our servers.'],
        ['Third parties', 'Map tiles are loaded from OpenStreetMap servers, so that service sees your internet address and the area you view on the map. YouTube services run through your own Google account. The licence server and this website are hosted on Cloudflare.'],
        ['How we use data', 'To issue and renew licences, to contact you about your request, and for support. We do not sell your data or share it with advertisers.'],
        ['Keeping and deleting', 'We keep data as long as the licence or request is active. You can ask us to delete your data through the contact details on the site.'],
        ['Security', 'Data travels over an encrypted connection (HTTPS) and passwords are only stored encrypted. Still, absolute security cannot be guaranteed.'],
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
  for (let i = 0; i < 8; i++) { add('الخدمات', `feats.${i}.0`, `الخدمة ${i + 1}: الرمز`); add('الخدمات', `feats.${i}.1`, `الخدمة ${i + 1}: العنوان`); add('الخدمات', `feats.${i}.2`, `الخدمة ${i + 1}: الوصف`, true); }
  add('التطبيقات', 'ah', 'عنوان القسم'); add('التطبيقات', 'dl', 'نص زر التنزيل'); add('التطبيقات', 'ver', 'كلمة «الإصدار»');
  for (let i = 0; i < 2; i++) { add('التطبيقات', `apps.${i}.1`, `التطبيق ${i + 1}: الاسم`); add('التطبيقات', `apps.${i}.2`, `التطبيق ${i + 1}: الوصف`, true); }
  add('الخطط', 'ph', 'عنوان القسم'); add('الخطط', 'phSub', 'الجملة تحت العنوان'); add('الخطط', 'tWithout', 'زر «بدون القطعة»'); add('الخطط', 'tWith', 'زر «مع القطعة»');
  add('الخطط', 'noPartNote', 'شرح «بدون القطعة»', true); add('الخطط', 'partNote', 'شرح «مع القطعة» (الطراز والتفاصيل)', true);
  for (const id of ['annual', 'life']) { add('الخطط', `plans.${id}.0`, `الخطة ${id === 'annual' ? 'السنوية' : 'مدى الحياة'}: الاسم`); add('الخطط', `plans.${id}.1`, `الخطة ${id === 'annual' ? 'السنوية' : 'مدى الحياة'}: الوصف`, true); add('الخطط', `per.${id}`, `الخطة ${id === 'annual' ? 'السنوية' : 'مدى الحياة'}: نص بجانب السعر`); }
  for (let i = 0; i < 4; i++) add('الخطط', `incl.${i}`, `ما تشمله الخطط: البند ${i + 1}`);
  add('الخطط', 'pick', 'زر طلب الخطة');
  add('الطلب', 'oh', 'عنوان القسم'); add('الطلب', 'oSub', 'الجملة تحت العنوان', true);
  add('الأسئلة', 'faqH', 'عنوان القسم');
  for (let i = 0; i < 4; i++) { add('الأسئلة', `faq.${i}.0`, `السؤال ${i + 1}`); add('الأسئلة', `faq.${i}.1`, `الجواب ${i + 1}`, true); }
  add('السياسات', 'pol.h', 'عنوان صفحة السياسات'); add('السياسات', 'pol.updated', 'سطر آخر تحديث'); add('السياسات', 'pol.termsH', 'عنوان قسم سياسات الاستخدام'); add('السياسات', 'pol.privH', 'عنوان قسم الخصوصية'); add('السياسات', 'agree', 'نص الموافقة في نموذج الطلب');
  for (let i = 0; i < 7; i++) { add('السياسات', `pol.terms.${i}.0`, `سياسة الاستخدام ${i + 1}: العنوان`); add('السياسات', `pol.terms.${i}.1`, `سياسة الاستخدام ${i + 1}: النص`, true); }
  for (let i = 0; i < 7; i++) { add('السياسات', `pol.priv.${i}.0`, `الخصوصية ${i + 1}: العنوان`); add('السياسات', `pol.priv.${i}.1`, `الخصوصية ${i + 1}: النص`, true); }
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
    plans: SITE.plans.map((p) => { const q = (o.plans || []).find((x) => x && x.id === p.id) || {}; return { id: p.id, software: priceOf(q.software, p.software), withPart: priceOf(q.withPart, p.withPart) }; }),
  };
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

const SITE_CSS = `
:root{--bg1:#2a2a6e;--bg2:#1a2b52;--ink:#f3f5fb;--mut:#b9c1d9;--card:rgba(255,255,255,.07);--line:rgba(255,255,255,.16);--acc:#ff9330;--accInk:#1a1200}
*{box-sizing:border-box;margin:0}[hidden]{display:none!important}html{scroll-behavior:smooth}
html{background:var(--bg2);overflow-x:hidden}body{font:16px/1.7 system-ui,"Segoe UI",Tahoma,Arial,sans-serif;color:var(--ink);background:linear-gradient(160deg,#4a2a63,var(--bg1) 35%,var(--bg2));min-height:100vh;overflow-x:hidden;position:relative}
a{color:inherit}.wrap{max-width:1080px;margin:0 auto;padding:0 20px}
.demo{background:var(--acc);color:var(--accInk);text-align:center;padding:6px 12px;font-weight:700;font-size:14px}
header{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:16px 0;flex-wrap:wrap}
.logo{font-weight:800;font-size:22px;direction:ltr}.logo span{color:var(--acc)}
nav{display:flex;gap:18px;align-items:center;flex-wrap:wrap}nav a{text-decoration:none;color:var(--mut);font-weight:600}nav a:hover{color:#fff}
.hero{padding:56px 0 40px;text-align:center}.hero h1{font-size:clamp(30px,6vw,56px);line-height:1.25}.hero h1 em{font-style:normal;color:var(--acc);display:block}
.hero p{max-width:640px;margin:18px auto 28px;color:var(--mut);font-size:18px}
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

.doc{max-width:780px;margin:0 auto}.doc h1{font-size:34px;margin:30px 0 4px}.doc h2{margin-top:34px}.doc article{background:var(--card);border:1px solid var(--line);border-radius:16px;padding:14px 18px;margin-top:12px}.doc h3{font-size:18px;margin-bottom:4px}.doc p{color:var(--mut)}.doc a{color:var(--acc)}.chk a{color:var(--acc)}`;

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
  const client = { plans: S.plans, cur, ok: t.ok, okTail: t.okTail, err: t.err, wait: t.wait, many: t.many, lang: t.lang, ver: t.ver, dl: t.dl, per: t.per, names: Object.fromEntries(Object.entries(t.plans).map(([k, v]) => [k, v[0]])) };
  return `<!doctype html><html lang="${t.lang}" dir="${t.dir}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${esc(t.title)}</title><meta name="description" content="${esc(t.desc)}"><meta name="theme-color" content="#2f2f78">
<link rel="alternate" hreflang="${t.lang === 'ar' ? 'en' : 'ar'}" href="${t.other}">
<style nonce="${nonce}">${SITE_CSS}</style></head><body>
${S.demo ? `<div class="demo">${esc(t.demo)}</div>` : ''}
<div class="wrap"><header><div class="logo">Car <span>Launcher</span></div>
<nav><a href="#features">${esc(t.nav[0])}</a><a href="#apps">${esc(t.nav[1])}</a><a href="#plans">${esc(t.nav[2])}</a><a href="#order">${esc(t.nav[3])}</a><a href="${t.other}">${esc(t.otherName)}</a></nav></header>
<div class="hero"><h1>${esc(t.hero1)}<em>${esc(t.hero2)}</em></h1><p>${esc(t.heroP)}</p>
<div class="btns"><a class="btn" href="#plans">${esc(t.cta)}</a><a class="btn ghost" href="#apps">${esc(t.cta2)}</a></div></div>
<section id="features"><h2>${esc(t.fh)}</h2><div class="grid">${t.feats.map((f) => `<div class="card"><div class="ic">${f[0]}</div><h3>${esc(f[1])}</h3><p>${esc(f[2])}</p></div>`).join('')}</div></section>
<section id="apps" class="apps"><h2>${esc(t.ah)}</h2><div class="grid">${t.apps.map((a) => `<div class="card"><h3>${esc(a[1])}</h3><p>${esc(a[2])}</p><span class="muted" data-ver="${a[0]}"></span><a class="btn" data-dl="${a[0]}" href="#apps" hidden>${esc(t.dl)}</a></div>`).join('')}</div></section>
<section id="plans"><h2>${esc(t.ph)}</h2><p class="sub">${esc(t.phSub)}</p>
<div class="toggle" role="group"><button type="button" data-part="0" aria-pressed="true">${esc(t.tWithout)}</button><button type="button" data-part="1" aria-pressed="false">${esc(t.tWith)}</button></div>
<div class="panel" data-panel="0"><p class="muted">${esc(t.noPartNote)}</p><div class="plans">${priceBlock(false)}</div></div>
<div class="panel" data-panel="1" hidden><p class="muted">${esc(t.partNote)}</p><div class="plans">${priceBlock(true)}</div></div></section>
<section id="order"><h2>${esc(t.oh)}</h2><p class="sub">${esc(t.oSub)}</p>
<form id="f" novalidate><div id="msg" role="status"></div>
<div class="row"><label>${esc(t.f.name)}<input name="name" required maxlength="80" autocomplete="name"></label><label>${esc(t.f.phone)}<input name="phone" required maxlength="20" inputmode="tel" autocomplete="tel" dir="ltr"></label></div>
<div class="row"><label>${esc(t.f.email)}<input name="email" type="email" maxlength="120" autocomplete="email" dir="ltr"></label><label>${esc(t.f.city)}<input name="city" maxlength="60"></label></div>
<div class="row"><label>${esc(t.f.plan)}<select name="plan">${S.plans.map((p) => `<option value="${p.id}">${esc(t.plans[p.id][0])}</option>`).join('')}</select></label>
<label>${esc(t.f.device)}<input name="device" maxlength="14" placeholder="AB12-CD34-EF56" dir="ltr"><small class="h">${esc(t.f.deviceHint)}</small></label></div>
<label class="chk"><input type="checkbox" name="part" value="1"> ${esc(t.f.part)}</label>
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
const form=$('#f');
function setPart(p){$$('.toggle button').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.part==p)));$$('.panel').forEach(x=>x.hidden=x.dataset.panel!=p);form.part.checked=p==1;total()}
function total(){const pl=C.plans.find(x=>x.id===form.plan.value);if(!pl)return;const v=form.part.checked?pl.withPart:pl.software;$('#total').textContent=v+' '+C.cur+' '+C.per[pl.id]}
$$('.toggle button').forEach(b=>b.onclick=()=>setPart(b.dataset.part));
$$('[data-pick]').forEach(a=>a.onclick=()=>{form.plan.value=a.dataset.pick;form.part.checked=a.dataset.part==1;total()});
form.plan.onchange=total;form.part.onchange=()=>setPart(form.part.checked?1:0);total();
form.onsubmit=async e=>{e.preventDefault();const m=$('#msg');m.className='';m.textContent='';
 const d={name:form.name.value.trim(),phone:form.phone.value.trim(),email:form.email.value.trim(),city:form.city.value.trim(),plan:form.plan.value,part:form.part.checked?1:0,device:form.device.value.trim().toUpperCase(),note:form.note.value.trim(),website:form.website.value,agree:form.agree.checked?1:0,lang:C.lang};
 if(d.name.length<2||!/^[+0-9 ()-]{7,20}$/.test(d.phone)||!d.agree){m.className='msg bad';m.textContent=C.wait;return}
 try{const r=await fetch('/api/order',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify(d)});const j=await r.json().catch(()=>({}));
  if(r.ok&&j.ok){m.className='msg ok';m.textContent=C.ok+' #'+j.id+'. '+C.okTail;form.reset();setPart(0);m.scrollIntoView({block:'center'})}
  else{m.className='msg bad';m.textContent=r.status===429?C.many:C.err}}catch{m.className='msg bad';m.textContent=C.err}};
fetch('/api/latest').then(r=>r.json()).then(j=>{for(const k of ['unit','link']){const a=j.apps&&j.apps[k];if(!a)continue;const b=$('[data-dl='+k+']'),v=$('[data-ver='+k+']');if(b&&/^https:\\/\\//.test(a.url)){b.href=a.url;b.hidden=false}if(v)v.textContent=C.ver+' '+a.name}}).catch(()=>{});
</script></body></html>`;
}


function renderPolicies(lang, nonce, conf) {
  const t = conf.T[lang] || conf.T.ar;
  const S = conf.site;
  const home = t.lang === 'ar' ? '/' : '/en';
  const sec = (h, list) => `<h2>${esc(h)}</h2>${list.map((x, i) => `<article><h3>${i + 1}. ${esc(x[0])}</h3><p>${esc(x[1])}</p></article>`).join('')}`;
  const contact = [S.contact.whatsapp && /^\d{8,15}$/.test(S.contact.whatsapp) ? `<a href="https://wa.me/${S.contact.whatsapp}">${esc(t.wa)}</a>` : '',
    S.contact.email && /^[^\s@<>"']+@[^\s@<>"']+$/.test(S.contact.email) ? `<a href="mailto:${esc(S.contact.email)}">${esc(t.mail)}</a>` : ''].filter(Boolean).join(' · ');
  return `<!doctype html><html lang="${t.lang}" dir="${t.dir}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${esc(t.pol.h)} | Car Launcher</title><meta name="robots" content="index,follow"><meta name="theme-color" content="#2f2f78">
<style nonce="${nonce}">${SITE_CSS}</style></head><body><div class="wrap doc">
<header><div class="logo">Car <span>Launcher</span></div><nav><a href="${home}">${esc(t.pol.back)}</a><a href="${t.lang === 'ar' ? '/en/policies' : '/policies'}">${esc(t.otherName)}</a></nav></header>
<h1>${esc(t.pol.h)}</h1><p class="muted">${esc(t.pol.updated)}</p>
${sec(t.pol.termsH, t.pol.terms)}${sec(t.pol.privH, t.pol.priv)}
${contact ? `<h2>${esc(t.pol.contactH)}</h2><p>${contact}</p>` : ''}
<footer>${esc(t.foot)}</footer></div></body></html>`;
}

async function sitePage(env, lang, page) {
  const nonce = hex(crypto.getRandomValues(new Uint8Array(12)));
  return new Response((page === 'policies' ? renderPolicies : renderSite)(lang, nonce, await loadSite(env)), { headers: {
    'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store',
    'content-security-policy': `default-src 'none'; style-src 'nonce-${nonce}'; script-src 'nonce-${nonce}'; connect-src 'self'; img-src 'self' data:; form-action 'none'; base-uri 'none'; frame-ancestors 'none'`,
    'x-content-type-options': 'nosniff', 'referrer-policy': 'no-referrer',
  } });
}

const MAX_ORDERS_PER_HOUR = 5;

/** A visitor's order. The price is worked out here from SITE.plans, never taken from the form. */
async function order(env, req) {
  let b;
  try { b = await req.json(); } catch { return json({ error: 'bad request' }, 400); }
  if (b.website) return json({ ok: true, id: 0 }); // the hidden field: only a robot fills it
  if (!(b.agree === 1 || b.agree === true)) return json({ error: 'policies not accepted' }, 400);
  const clip = (v, n) => String(v ?? '').replace(/[\u0000-\u001f]/g, ' ').trim().slice(0, n);
  const name = clip(b.name, 80), phone = clip(b.phone, 20), email = clip(b.email, 120), city = clip(b.city, 60), note = clip(b.note, 500);
  const device = clip(b.device, 14).toUpperCase();
  const part = b.part ? 1 : 0;
  const conf = await loadSite(env);
  const pl = conf.site.plans.find((x) => x.id === String(b.plan));
  const price = pl ? (part ? pl.withPart : pl.software) : null;
  if (name.length < 2 || !/^[+0-9 ()-]{7,20}$/.test(phone) || price == null) return json({ error: 'bad request' }, 400);
  if (email && !/^[^\s@<>"']+@[^\s@<>"']+$/.test(email)) return json({ error: 'bad request' }, 400);
  if (device && !DEV_RE.test(device)) return json({ error: 'bad request' }, 400);
  const now = Date.now();
  const ip = await sha256hex('ip:' + (req.headers.get('cf-connecting-ip') || 'none'));
  const recent = await env.DB.prepare('SELECT COUNT(*) AS n FROM orders WHERE ip=?1 AND created>?2').bind(ip, now - 3600000).first();
  if (recent.n >= MAX_ORDERS_PER_HOUR) return json({ error: 'slow down' }, 429);
  await env.DB.prepare("INSERT INTO orders(created,name,phone,email,city,plan,part,price,currency,device,note,lang,status,ip) VALUES(?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,?11,?12,'new',?13)")
    .bind(now, name, phone, email, city, String(b.plan), part, price, conf.site.currency.en, device, note, b.lang === 'en' ? 'en' : 'ar', ip).run();
  const row = await env.DB.prepare('SELECT id FROM orders WHERE ip=?1 AND created=?2 ORDER BY id DESC LIMIT 1').bind(ip, now).first();
  return json({ ok: true, id: row ? row.id : 0 });
}

// ---- renewal requests: an expired customer sends the plan they want and a picture of the payment receipt; the owner approves from the owner app ----
const MAX_RECEIPT_CHARS = 900000; // base64 text, about 670 KB of picture (the app shrinks it first)
const RENEW_PLANS = ['annual', 'life'];

/** Public: the plans and prices a renewal can be asked for, and how to reach the owner. Prices are the "without the part" ones. */
async function publicPlans(env) {
  const c = await loadSite(env);
  return json({ ok: true, currency: c.site.currency, whatsapp: c.site.contact.whatsapp, email: c.site.contact.email,
    plans: c.site.plans.map((p) => ({ id: p.id, ar: c.T.ar.plans[p.id][0], en: c.T.en.plans[p.id][0], price: p.software })) });
}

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
  if (!receipt) return json({ error: 'receipt needed' }, 400);
  if (receipt.length > MAX_RECEIPT_CHARS || !/^[A-Za-z0-9+/=]+$/.test(receipt) || !(receipt.startsWith('/9j/') || receipt.startsWith('iVBOR'))) return json({ error: 'bad receipt' }, 400);
  const lic = await env.DB.prepare("SELECT id, name FROM licenses WHERE device=?1 AND status!='deleted' ORDER BY created DESC LIMIT 1").bind(dev).first();
  if (!lic) return json({ error: 'no licence' }, 404);
  const now = Date.now();
  const pending = await env.DB.prepare("SELECT id FROM renewals WHERE device=?1 AND status='new' LIMIT 1").bind(dev).first();
  if (pending) return json({ error: 'pending', id: pending.id }, 409);
  const ip = await sha256hex('ip:' + (req.headers.get('cf-connecting-ip') || 'none'));
  const recent = await env.DB.prepare('SELECT COUNT(*) AS n FROM renewals WHERE ip=?1 AND created>?2').bind(ip, now - 3600000).first();
  if (recent.n >= MAX_ORDERS_PER_HOUR) return json({ error: 'slow down' }, 429);
  const conf = await loadSite(env);
  const pl = conf.site.plans.find((x) => x.id === plan);
  await env.DB.prepare("INSERT INTO renewals(created,device,licence,name,plan,price,currency,phone,note,receipt,status,reply,ip) VALUES(?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,'new','',?11)")
    .bind(now, dev, lic.id, lic.name, plan, pl.software, conf.site.currency.en, phone, note, receipt, ip).run();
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

export async function handle(request, env) {
  const url = new URL(request.url);
  if (request.method === 'GET' && url.pathname === '/api/ping') return json({ ok: true, service: 'carlink' });
  // The website: a browser asking for "/" gets the page; anything else (a script, a health check) still gets the small JSON.
  if (request.method === 'GET' && url.pathname === '/') return /text\/html/.test(request.headers.get('accept') || '') ? await sitePage(env, 'ar') : json({ ok: true, service: 'carlink' });
  if (request.method === 'GET' && url.pathname === '/en') return sitePage(env, 'en');
  if (request.method === 'GET' && (url.pathname === '/policies' || url.pathname === '/privacy')) return sitePage(env, 'ar', 'policies');
  if (request.method === 'GET' && (url.pathname === '/en/policies' || url.pathname === '/en/privacy')) return sitePage(env, 'en', 'policies');
  if (request.method === 'GET' && url.pathname === '/api/plans') return publicPlans(env);
  if (request.method === 'GET' && url.pathname === '/api/latest') return latestPublic(env);
  if (request.method === 'GET' && url.pathname.startsWith('/dl/')) return download(env, decodeURIComponent(url.pathname.slice(4)));
  if (request.method !== 'POST') return json({ error: 'not found' }, 404);
  try {
    if (url.pathname === '/api/check') return await check(env, request);
    if (url.pathname === '/api/admin') return await admin(env, request);
    if (url.pathname === '/api/account/login') return await login(env, request);
    if (url.pathname === '/api/account/licenses') return await myLicenses(env, request);
    if (url.pathname === '/api/account/logout') return await logout(env, request);
    if (url.pathname === '/api/order') return await order(env, request);
    if (url.pathname === '/api/renew') return await renewRequest(env, request);
    if (url.pathname === '/api/renew/status') return await renewStatus(env, request);
  } catch (e) {
    console.error('server error', e);
    return json({ error: 'server error' }, 500);
  }
  return json({ error: 'not found' }, 404);
}

export default { fetch: handle };
