// Car Launcher licence server: a Cloudflare Worker + D1 (SQLite). No dependencies.
//
//   POST /api/check  (units)  -> a reply signed with SERVER_PRIVATE_KEY: how this unit's licence stands, the newest version, a message.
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
  const key = await crypto.subtle.importKey('spki', unhex(env.OWNER_PUBLIC_KEY), CURVE, false, ['verify']);
  return crypto.subtle.verify(ECDSA, key, sig, enc.encode(text));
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
  } catch (e) {
    console.error('server error', e);
    return json({ error: 'server error' }, 500);
  }
  return json({ error: 'not found' }, 404);
}

export default { fetch: handle };
