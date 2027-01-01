// Runs the Worker's logic on plain Node against an in-memory SQLite that behaves like D1:  node --no-warnings test/test.mjs
import { DatabaseSync } from 'node:sqlite';
import { webcrypto as crypto } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
import { handle, hex, unhex, SITE } from '../src/worker.js';
const planOf = (id, part) => { const p = SITE.plans.find((x) => x.id === id); return part ? p.software + 5 : p.software; };

let checks = 0, failures = 0;
const eq = (name, got, want) => { checks++; if (JSON.stringify(got) !== JSON.stringify(want)) { failures++; console.log(`FAIL ${name}: got ${JSON.stringify(got)} want ${JSON.stringify(want)}`); } };
const ok = (name, c) => eq(name, !!c, true);

const sql = new DatabaseSync(':memory:');
sql.exec(readFileSync(new URL('../schema.sql', import.meta.url), 'utf8'));
const bound = (st, a) => ({
  run: async () => ({ meta: { changes: Number(st.run(...a).changes) } }), first: async () => st.get(...a) ?? null, all: async () => ({ results: st.all(...a) }),
});
const DB = { prepare: (q) => { const st = sql.prepare(q); return { ...bound(st, []), bind: (...a) => bound(st, a) }; } };

const gen = async () => crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
const owner = await gen(), srv = await gen(), other = await gen();
const kv = new Map();
const kvTtl = new Map();
const APKS = {
  get: async (k, type) => { const v = kv.get(k); if (v == null) return null; return type === 'arrayBuffer' ? (typeof v === 'string' ? new TextEncoder().encode(v).buffer : v) : v; },
  put: async (k, v, o) => { kv.set(k, v); kvTtl.set(k, o && o.expirationTtl); },
  delete: async (k) => { kv.delete(k); },
};
const env = {
  DB, APKS,
  OWNER_PUBLIC_KEY: hex(await crypto.subtle.exportKey('spki', owner.publicKey)),
  SERVER_PRIVATE_KEY: hex(await crypto.subtle.exportKey('pkcs8', srv.privateKey)),
};
const srvPub = hex(await crypto.subtle.exportKey('spki', srv.publicKey));
const post = (path, body, headers = {}) => handle(new Request('https://x' + path, { method: 'POST', body: typeof body === 'string' ? body : JSON.stringify(body), headers }), env);
const rid = () => hex(crypto.getRandomValues(new Uint8Array(8)));
async function adm(b, key = owner.privateKey, ts = Date.now()) {
  const text = JSON.stringify({ ts, rid: rid(), ...b });
  const sig = hex(await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, key, new TextEncoder().encode(text)));
  const r = await post('/api/admin', text, { 'x-sig': sig });
  return { status: r.status, body: await r.json() };
}
async function reply(dev, nonce = 'aabbccdd11223344', extra = {}) {
  const r = await post('/api/check', { dev, nonce, ver: 49, ...extra });
  const text = await r.text();
  const p = text.split('.');
  const payload = unhex(p[1]);
  const valid = await crypto.subtle.verify({ name: 'ECDSA', hash: 'SHA-256' }, srv.publicKey, unhex(p[2]), payload);
  return { status: r.status, text, valid, json: JSON.parse(new TextDecoder().decode(payload)) };
}

const DEV = 'AAAA-BBBB-CCCC', DEV2 = 'DDDD-EEEE-FFFF';
const now = Date.now(), DAY = 86400000;

// newest versions + downloads (KV)
const rel = (code, name, extra = {}) => ({ code, name, url: `https://x/dl/CarLauncher-v${name}.apk`, sha256: 'a'.repeat(64), size: 123, notes: 'n', ...extra });
let lat = await (await handle(new Request('https://x/api/latest'), env)).json();
eq('no manifest yet: nothing listed', lat.apps, {});
kv.set('manifest.json', JSON.stringify({ unit: rel(51, '1.26.0'), owner: rel(21, '1.26.0'), link: rel(21, '1.26.0'), evil: rel(99, '9.9.9') }));
lat = await (await handle(new Request('https://x/api/latest'), env)).json();
eq('three apps listed', Object.keys(lat.apps).sort(), ['link', 'owner', 'unit']);
eq('code and name', [lat.apps.unit.code, lat.apps.unit.name], [51, '1.26.0']);
kv.set('manifest.json', JSON.stringify({ unit: rel(52, '1.27.0', { sha256: 'zz' }), owner: rel(21, '1.26.0', { url: 'http://x' }) }));
lat = await (await handle(new Request('https://x/api/latest'), env)).json();
eq('entries without a good checksum or https are dropped', lat.apps, {});
kv.set('manifest.json', JSON.stringify({ unit: rel(52, '1.27.0') }));
kv.set('apk:CarLauncher-v1.27.0.apk', 'APKBYTES');
let d = await handle(new Request('https://x/dl/CarLauncher-v1.27.0.apk'), env);
eq('download works', [d.status, await d.text()], [200, 'APKBYTES']);
eq('download type', d.headers.get('content-type'), 'application/vnd.android.package-archive');
eq('missing file', (await handle(new Request('https://x/dl/CarLauncher-v9.9.9.apk'), env)).status, 404);
eq('only release names', (await handle(new Request('https://x/dl/manifest.json'), env)).status, 404);
eq('no path tricks', (await handle(new Request('https://x/dl/..%2Fx'), env)).status, 404);
{
  const broken = { ...env, APKS: { get: async () => { throw new Error('KV down'); } } };
  const err = console.error; console.error = () => {};
  const page = await handle(new Request('https://x/dl/CarLauncher-v1.27.0.apk', { headers: { accept: 'text/html' } }), broken);
  const api = await handle(new Request('https://x/dl/CarLauncher-v1.27.0.apk'), broken);
  console.error = err;
  eq('a storage failure is a page, not the worker error', [page.status, (page.headers.get('content-type') || '').startsWith('text/html')], [503, true]);
  eq('a storage failure for the apps is JSON', [api.status, (await api.json()).error], [503, 'server error']);
  eq('bad escapes are not found', (await handle(new Request('https://x/dl/%E0%A4%A'), env)).status, 404);
}
const rr = await reply('AAAA-BBBB-CCCC');
eq('the unit is told the uploaded newest version', rr.json.latest && rr.json.latest.code, 52);
kv.clear();

// unknown unit
let r = await reply(DEV);
ok('reply is signed by the server key', r.valid);
eq('unknown unit', r.json.status, 'unknown');
eq('nonce echoed', r.json.nonce, 'aabbccdd11223344');
ok('time given', Math.abs(r.json.now - now) < 5000);
// car profiles: sent only to a screen with an older set, signed with the rest of the reply
{
  const { PROFILES } = await import('../src/profiles.js');
  const kt = readFileSync(new URL('../../shared/src/main/kotlin/com/sharkaawy/carlauncher/shared/CarProfiles.kt', import.meta.url), 'utf8');
  const builtin = JSON.parse(kt.match(/BUILTIN_JSON = """([\s\S]*?)"""/)[1]);
  eq('profiles: the server set is not older than the app\'s', PROFILES.v >= builtin.v, true);
  const old = await reply(DEV, 'aabbccdd11220001', { pv: 0 });
  eq('profiles: an older screen gets them, signed', [old.valid, old.json.profiles?.v], [true, PROFILES.v]);
  const same = await reply(DEV, 'aabbccdd11220002', { pv: PROFILES.v });
  eq('profiles: an up-to-date screen gets none', same.json.profiles, undefined);
  const none = await reply(DEV, 'aabbccdd11220003');
  eq('profiles: an old app that does not say gets none', none.json.profiles, undefined);
  eq('profiles: only read requests', PROFILES.profiles.every(p => (p.blocks || []).every(b => /^(21[0-9A-F]{2}|22[0-9A-F]{4})$/.test(b.request))), true);
}
eq('garbage dev refused', (await post('/api/check', { dev: 'x', nonce: 'aabbccdd' })).status, 400);
eq('short nonce refused', (await post('/api/check', { dev: DEV, nonce: 'aa' })).status, 400);
eq('not json refused', (await post('/api/check', 'hello')).status, 400);
eq('GET ping', (await handle(new Request('https://x/'), env)).status, 200);
eq('GET check is not found', (await handle(new Request('https://x/api/check'), env)).status, 404);

// admin: who may
eq('no signature', (await post('/api/admin', { action: 'list' })).status, 401);
eq('signed by another key', (await adm({ action: 'list' }, other.privateKey)).status, 401);
eq('old request refused', (await adm({ action: 'list' }, owner.privateKey, now - 10 * 60000)).status, 400);
{
  const text = JSON.stringify({ ts: Date.now(), rid: rid(), action: 'list' });
  const sig = hex(await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, owner.privateKey, new TextEncoder().encode(text)));
  eq('a good request', (await post('/api/admin', text, { 'x-sig': sig })).status, 200);
  eq('the same request again (replay)', (await post('/api/admin', text, { 'x-sig': sig })).status, 409);
  eq('changed after signing', (await post('/api/admin', text.replace('list', 'setBase'), { 'x-sig': sig })).status, 401);
}

// create / check
eq('create open', (await adm({ action: 'create', id: 'L-0001', device: DEV, name: 'Ali', type: 'open' })).body.ok, true);
eq('same id twice', (await adm({ action: 'create', id: 'L-0001', device: DEV2, name: 'x' })).status, 409);
eq('bad device', (await adm({ action: 'create', id: 'L-0002', device: 'nope' })).status, 400);
eq('annual needs a date', (await adm({ action: 'create', id: 'L-0002', device: DEV2, type: 'annual' })).status, 400);
r = await reply(DEV);
eq('active unit', [r.json.status, r.json.exp, r.json.grace], ['active', 0, -1]);
eq('annual create', (await adm({ action: 'create', id: 'L-0002', device: DEV2, name: 'Omar', type: 'annual', exp: now + 365 * DAY, grace: 20, message: 'Hi' })).body.ok, true);
r = await reply(DEV2);
eq('annual unit', [r.json.status, r.json.exp > now, r.json.grace, r.json.msg], ['active', true, 20, 'Hi']);

// extra tools: a switch for everyone, and each licence's own choice ("live" on, "-live" off), sent in the signed reply
eq('no extra tools at first', (await reply(DEV2)).json.features, []);
eq('owner switches live readings on for one licence', (await adm({ action: 'features', id: 'L-0002', features: ['live', 'bogus'] })).body.features, ['live']);
eq('the screen is told', (await reply(DEV2)).json.features, ['live']);
eq('switch for everyone: both tools', (await adm({ action: 'featuresAll', features: ['live', 'rec', '-rec'] })).body.features, ['live', 'rec']);
eq('the licence gets both', (await reply(DEV2)).json.features, ['live', 'rec']);
await adm({ action: 'features', id: 'L-0002', features: ['-rec'] });
eq('an exception switches one off for this licence', (await reply(DEV2)).json.features, ['live']);
eq('the list carries the switch for everyone', (await adm({ action: 'list' })).body.featuresAll, ['live', 'rec']);
await adm({ action: 'featuresAll', features: [] });
{
  // renewal reminder in the customer's chat: 30 days, then 7, once each; a renewal starts over
  const RDEV = 'AB99-CD88-EF77', tNow = Date.now();
  sql.prepare("INSERT INTO licenses(id,device,name,type,exp,status,created) VALUES(?,?,?,?,?,?,?)").run('RENEW-TEST-0001', RDEV, 'R', 'annual', tNow + 20 * 86400000, 'active', tNow);
  const nMsgs = () => sql.prepare("SELECT COUNT(*) AS n FROM chat_msgs m JOIN chats c ON c.id=m.chat WHERE c.device=? AND m.sender='o'").get(RDEV).n;
  await reply(RDEV);
  eq('no chat: nothing sent', sql.prepare("SELECT v FROM meta WHERE k='renew_sent:RENEW-TEST-0001'").get(), undefined);
  sql.prepare("INSERT INTO chats(created,last,device,status) VALUES(?,?,?,?)").run(tNow, tNow, RDEV, 'closed');
  await reply(RDEV);
  eq('30 days: one note', nMsgs(), 1);
  eq('the note says the days', /20/.test(sql.prepare("SELECT body FROM chat_msgs m JOIN chats c ON c.id=m.chat WHERE c.device=?").get(RDEV).body), true);
  eq('a closed chat opens again', sql.prepare("SELECT status FROM chats WHERE device=?").get(RDEV).status, 'open');
  await reply(RDEV);
  eq('only once per stage', nMsgs(), 1);
  sql.prepare("UPDATE licenses SET exp=? WHERE id='RENEW-TEST-0001'").run(tNow + 5 * 86400000);
  await reply(RDEV);
  eq('7 days: a second note', nMsgs(), 2);
  sql.prepare("UPDATE licenses SET exp=? WHERE id='RENEW-TEST-0001'").run(tNow + 380 * 86400000);
  await reply(RDEV);
  eq('renewed: no note', nMsgs(), 2);
  sql.prepare("DELETE FROM licenses WHERE id='RENEW-TEST-0001'").run();
}
{
  // the owner's figures at a glance
  const st0 = (await adm({ action: 'list' })).body.stats;
  eq('stats are in the list', true && st0 && typeof st0.active === 'number' && typeof st0.month === 'object' && typeof st0.waiting === 'number', true);
  const tNow = Date.now();
  sql.prepare("INSERT INTO orders(created,name,phone,plan,part,price,currency,status) VALUES(?,?,?,?,?,?,?,?)").run(tNow - 1000, 'S1', '1', 'annual', 0, 15, 'OMR', 'done');
  sql.prepare("INSERT INTO orders(created,name,phone,plan,part,price,currency,status) VALUES(?,?,?,?,?,?,?,?)").run(tNow - 1000, 'S2', '1', 'annual', 0, 99, 'OMR', 'cancelled');
  sql.prepare("INSERT INTO renewals(created,device,licence,plan,price,currency,receipt,status) VALUES(?,?,?,?,?,?,?,?)").run(tNow - 1000, 'AB12-CD34-EF56', 'X', 'life', 24, 'OMR', '', 'approved');
  const st1 = (await adm({ action: 'list', monthFrom: tNow - 5000, prevFrom: tNow - 40 * 86400000 })).body.stats;
  eq('this month: done orders and approved renewals', (st1.month.OMR || 0) - (st0.month.OMR || 0) >= 39 - 1e-9 && (st1.month.OMR || 0) - (st0.month.OMR || 0) <= 39 + 1e-9, true);
  eq('a bad month start falls back', typeof (await adm({ action: 'list', monthFrom: 'x', prevFrom: 9e15 })).body.stats.month, 'object');
  sql.prepare("DELETE FROM orders WHERE name IN ('S1','S2')").run();
  sql.prepare("DELETE FROM renewals WHERE licence='X'").run();
}
eq('everyone off: only the licence\'s own "on" stays (none here)', (await reply(DEV2)).json.features, []);
await adm({ action: 'features', id: 'L-0002', features: [] });
eq('a screen with no licence (free trial) gets none', (await reply('ABCD-ABCD-ABCD')).json.features, undefined);

// link preview, search engines, FAQ, WhatsApp button, hero slides
const ogRes = await handle(new Request('https://carlaunch.app/img/og-ar.jpg'), env);
ok('share card is a jpeg', ogRes.status === 200 && ogRes.headers.get('content-type') === 'image/jpeg' && (await ogRes.arrayBuffer()).byteLength > 20000);
const pageAr = await (await handle(new Request('https://carlaunch.app/', { headers: { accept: 'text/html' } }), env)).text();
ok('share meta on the page', pageAr.includes('<meta property="og:image" content="https://carlaunch.app/img/og-ar.jpg">') && pageAr.includes('summary_large_image'));
const ld = JSON.parse(/<script type="application\/ld\+json" nonce="[0-9a-f]+">(.*?)<\/script>/.exec(pageAr)[1]);
eq('structured data: app with prices and the questions', [ld['@graph'][0].offers.length > 0, ld['@graph'][0].offers[0].priceCurrency, ld['@graph'][1].mainEntity.length >= 8], [true, 'OMR', true]);
ok('hero fades through the screenshots', (pageAr.match(/<div class="sl">.*?<\/div>/) || [''])[0].split('<img').length - 1 === 5);
ok('WhatsApp button only with a number', pageAr.includes('class="wa-fab"') === /<a href="https:\/\/wa\.me\/\d+">/.test(pageAr));
ok('robots and sitemap', (await (await handle(new Request('https://carlaunch.app/robots.txt'), env)).text()).includes('Sitemap: https://carlaunch.app/sitemap.xml') && (await (await handle(new Request('https://carlaunch.app/sitemap.xml'), env)).text()).includes('<loc>https://carlaunch.app/en</loc>'));
ok('the card is not served as webp', (await handle(new Request('https://carlaunch.app/img/ogar.webp'), env)).status !== 200);

// the website on the bare domain
const wr = await handle(new Request('https://www.carlaunch.app/en?x=1'), env);
eq('www goes to the bare domain', [wr.status, wr.headers.get('location')], [301, 'https://carlaunch.app/en?x=1']);
const ar = await handle(new Request('https://api.carlaunch.app/policies', { headers: { accept: 'text/html' } }), env);
eq('a site page on the API address goes there too', [ar.status, ar.headers.get('location')], [301, 'https://carlaunch.app/policies']);
eq('the API address still answers the apps', (await handle(new Request('https://api.carlaunch.app/api/ping'), env)).status, 200);
eq('the site is served on the bare domain', (await handle(new Request('https://carlaunch.app/', { headers: { accept: 'text/html' } }), env)).status, 200);
eq('the old address is left as it is', (await handle(new Request('https://api.carlink.workers.dev/', { headers: { accept: 'text/html' } }), env)).status, 200);

// Cloudflare Web Analytics: only with the CF_BEACON secret, and allowed by the page's security policy
const plain = await handle(new Request('https://carlaunch.app/', { headers: { accept: 'text/html' } }), env);
ok('no analytics without the token', !(await plain.text()).includes('cloudflareinsights') && !plain.headers.get('content-security-policy').includes('cloudflareinsights'));
const beaconTok = 'a'.repeat(32);
const withB = await handle(new Request('https://carlaunch.app/en/policies', { headers: { accept: 'text/html' } }), { ...env, CF_BEACON: beaconTok });
const bHtml = await withB.text(), csp = withB.headers.get('content-security-policy');
ok('analytics script on the page', bHtml.includes(`"token":"${beaconTok}"`) && /<script defer nonce="[0-9a-f]+" src="https:\/\/static\.cloudflareinsights\.com\/beacon\.min\.js"/.test(bHtml));
ok('the policy allows it', csp.includes('script-src') && csp.includes('https://static.cloudflareinsights.com') && csp.includes('connect-src \'self\' https://cloudflareinsights.com'));
ok('a bad token is ignored', !(await (await handle(new Request('https://carlaunch.app/', { headers: { accept: 'text/html' } }), { ...env, CF_BEACON: 'x"><script>' })).text()).includes('cloudflareinsights'));

// revoke, reinstate, renew
await adm({ action: 'revoke', id: 'L-0002' });
eq('revoked', (await reply(DEV2)).json.status, 'revoked');
await adm({ action: 'reinstate', id: 'L-0002' });
eq('reinstated', (await reply(DEV2)).json.status, 'active');
const newExp = now + 800 * DAY;
await adm({ action: 'renew', id: 'L-0002', exp: newExp });
eq('renewed date reaches the unit', (await reply(DEV2)).json.exp, newExp);
eq('renew in the past refused', (await adm({ action: 'renew', id: 'L-0002', exp: now - DAY })).status, 400);
eq('unknown id', (await adm({ action: 'revoke', id: 'L-9999' })).status, 404);
await adm({ action: 'update', id: 'L-0002', name: 'Omar K', grace: 5 });

// list
let l = (await adm({ action: 'list' })).body;
eq('list total', l.total, 2);
ok('last seen is kept', l.rows.every((x) => x.last_seen > 0 && x.ver === 49));
eq('search by name', (await adm({ action: 'list', q: 'omar' })).body.rows.map((x) => x.id), ['L-0002']);
eq('update applied', [l.rows.find((x) => x.id === 'L-0002').name, l.rows.find((x) => x.id === 'L-0002').grace], ['Omar K', 5]);

// transfer = revoke old + create new
await adm({ action: 'revoke', id: 'L-0001' });
await adm({ action: 'create', id: 'L-0003', device: 'AAAA-BBBB-0000', name: 'Ali (new unit)', type: 'open' });
eq('old unit is revoked', (await reply(DEV)).json.status, 'revoked');
eq('new unit is active', (await reply('AAAA-BBBB-0000')).json.status, 'active');

// delete forgets
await adm({ action: 'delete', id: 'L-0003' });
eq('deleted is unknown', (await reply('AAAA-BBBB-0000')).json.status, 'unknown');

// updates and base
eq('latest needs https + sha', (await adm({ action: 'setLatest', code: 50, name: '1.25.0', url: 'http://x', sha256: 'zz' })).status, 400);
const sha = 'ab'.repeat(32);
await adm({ action: 'setLatest', code: 50, name: '1.25.0', url: 'https://dist.example/a.apk', sha256: sha, notes: 'new' });
r = await reply(DEV2);
eq('latest in the reply', [r.json.latest.code, r.json.latest.url, r.json.latest.sha256], [50, 'https://dist.example/a.apk', sha]);
eq('http base refused', (await adm({ action: 'setBase', base: 'http://evil' })).status, 400);
await adm({ action: 'setBase', base: 'https://new.example.com' });
eq('base announced', (await reply(DEV2)).json.base, 'https://new.example.com');
eq('notes empty at first', (await adm({ action: 'getNotes' })).body.notes, '');
await adm({ action: 'setNotes', notes: 'typed by the owner' });
eq('notes typed', (await adm({ action: 'getNotes' })).body.notes, 'typed by the owner');
eq('typed notes in the reply', (await reply(DEV2)).json.latest.notes, 'typed by the owner');
eq('typed notes in /api/latest', (await (await handle(new Request('https://x/api/latest'), env)).json()).ok, true);
await adm({ action: 'setNotes', notes: '' });
eq('notes cleared', (await reply(DEV2)).json.latest.notes, 'new');
// two owner keys (a new one next to the one it replaces)
{
  const k2 = await gen();
  const saved = env.OWNER_PUBLIC_KEY;
  env.OWNER_PUBLIC_KEY = hex(await crypto.subtle.exportKey('spki', k2.publicKey)) + ',' + saved;
  eq('the new key is accepted', (await adm({ action: 'userList' }, k2.privateKey)).status, 200);
  eq('the old key is accepted too', (await adm({ action: 'userList' })).status, 200);
  eq('a stranger is refused', (await adm({ action: 'userList' }, other.privateKey)).status, 401);
  env.OWNER_PUBLIC_KEY = saved;
}
// customer accounts
eq('bad user name', (await adm({ action: 'userCreate', user: 'a b', pass: 'secret1' })).status, 400);
eq('short password', (await adm({ action: 'userCreate', user: 'ali', pass: '123' })).status, 400);
eq('create account', (await adm({ action: 'userCreate', user: 'Ali', pass: 'secret1' })).body.user, 'ali');
eq('account twice', (await adm({ action: 'userCreate', user: 'ali', pass: 'secret1' })).status, 409);
const acc = async (path, b) => { const r = await post('/api/account/' + path, b); return { status: r.status, body: await r.json() }; };
eq('wrong password', (await acc('login', { user: 'ali', pass: 'nope12' })).status, 401);
eq('unknown user', (await acc('login', { user: 'nobody', pass: 'secret1' })).status, 401);
let lg = await acc('login', { user: 'ALI', pass: 'secret1' });
eq('login', [lg.status, lg.body.ok, lg.body.token.length], [200, true, 64]);
const tok = lg.body.token;
eq('no licences yet', (await acc('licenses', { token: tok })).body.licenses, []);
eq('bad token', (await acc('licenses', { token: 'ab'.repeat(32) })).status, 401);
ok('password is not stored as typed', !JSON.stringify(sql.prepare('SELECT * FROM users').all()).includes('secret1'));
eq('licence for the account', (await adm({ action: 'create', id: 'L-ACC1', device: 'AAAA-1111-2222', name: 'Ali car', type: 'open' })).status, 200);
eq('assign to a missing user', (await adm({ action: 'assign', id: 'L-ACC1', user: 'ghost' })).status, 404);
eq('assign', (await adm({ action: 'assign', id: 'L-ACC1', user: 'ali' })).status, 200);
eq('no file yet', (await acc('licenses', { token: tok })).body.licenses.map((l) => [l.id, l.file]), [['L-ACC1', '']]);
eq('empty file refused', (await adm({ action: 'setFile', id: 'L-ACC1', file: '  ' })).status, 400);
eq('file stored', (await adm({ action: 'setFile', id: 'L-ACC1', file: 'CLL1.demo.file' })).status, 200);
eq('licence with its file', (await acc('licenses', { token: tok })).body.licenses.map((l) => [l.id, l.file]), [['L-ACC1', 'CLL1.demo.file']]);
eq('the unit gets its file in the signed reply', (await reply('AAAA-1111-2222')).json.lic, 'CLL1.demo.file');
eq('a unit without a file gets none', (await reply(DEV2)).json.lic, undefined);
await adm({ action: 'revoke', id: 'L-ACC1' });
eq('a revoked licence sends no file', (await reply('AAAA-1111-2222')).json.lic, undefined);
await adm({ action: 'reinstate', id: 'L-ACC1' });
eq('user list', (await adm({ action: 'userList' })).body.users.map((u) => [u.user, u.licenses]), [['ali', 1]]);
for (let i = 0; i < 5; i++) await acc('login', { user: 'ali', pass: 'wrong!' });
eq('locked after five wrong tries', (await acc('login', { user: 'ali', pass: 'secret1' })).status, 429);
eq('reset password', (await adm({ action: 'userPass', user: 'ali', pass: 'newpass2' })).status, 200);
eq('old session ends with a reset', (await acc('licenses', { token: tok })).status, 401);
eq('login with the new one', (await acc('login', { user: 'ali', pass: 'newpass2' })).status, 200);
const t2 = (await acc('login', { user: 'ali', pass: 'newpass2' })).body.token;
await acc('logout', { token: t2 });
eq('logged out', (await acc('licenses', { token: t2 })).status, 401);
eq('unassign', (await adm({ action: 'assign', id: 'L-ACC1', user: '' })).status, 200);
eq('delete account', (await adm({ action: 'userDelete', user: 'ali' })).status, 200);
eq('unknown action', (await adm({ action: 'dance' })).status, 400);


// the website and its order form
const getPage = (path, accept = 'text/html') => handle(new Request('https://x' + path, { headers: { accept } }), env);
const home = await getPage('/');
const homeHtml = await home.text();
eq('browser gets the Arabic page', [home.status, home.headers.get('content-type').startsWith('text/html'), homeHtml.includes('dir="rtl"')], [200, true, true]);
ok('page has a nonce CSP', /script-src 'nonce-[0-9a-f]{24}'/.test(home.headers.get('content-security-policy')));
ok('page lists both plans with and without the part', homeHtml.includes('data-panel="0"') && homeHtml.includes('data-panel="1"') && homeHtml.includes('data-plan="annual"') && homeHtml.includes('data-plan="life"'));
ok('the test-prices notice shows while demo is on', homeHtml.includes('class="demo"'));
ok('a script (no html accept) still gets the JSON', (await (await getPage('/', 'application/json')).json()).service === 'carlink');
const en = await (await getPage('/en')).text();
for (const [n, h] of [['Arabic', homeHtml], ['English', en]]) {
  const scripts = [...h.matchAll(/<script(?![^>]*ld\+json)[^>]*>([\s\S]*?)<\/script>/g)].map((m) => m[1]);
  let bad = '';
  for (const c of scripts) { try { new Function(c); } catch (e) { bad = String(e); } }
  ok(n + ' page scripts compile and mask the screen id', !bad && scripts.some((c) => c.includes('form.device.oninput')), () => bad);
}
ok('English page is ltr', en.includes('dir="ltr"') && en.includes('Plans and prices'));
ok('the two pages use different nonces', /nonce="([0-9a-f]+)"/.exec(homeHtml)[1] !== /nonce="([0-9a-f]+)"/.exec(en)[1]);

const pol = await getPage('/policies'); const polHtml = await pol.text();
ok('Arabic policies page: terms (no refund, no extra services, YouTube) and privacy', pol.status === 200 && polHtml.includes('dir="rtl"') && polHtml.includes('لا يحق للمشترك استرداده') && polHtml.includes('لا يحق للمشترك طلب خدمات أو مزايا إضافية') && polHtml.includes('خدمات يوتيوب') && polHtml.includes('سياسة الخصوصية'));
ok('policies: 11 terms, 10 privacy items, a bullet list, the warranty and the intro', (polHtml.match(/<article>/g) || []).length === 21 && polHtml.includes('<ul><li>') && polHtml.includes('القطعة المادية (OBD2) والضمان') && polHtml.includes('class="intro"'));
ok('English policies page', (await (await getPage('/en/policies')).text()).includes('cannot be refunded'));
ok('/privacy is the same page', (await (await getPage('/privacy')).text()).includes('سياسة الخصوصية'));
ok('the home page links to the policies and asks for agreement', homeHtml.includes('href="/policies"') && homeHtml.includes('name="agree"'));
const logoRes = await getPage('/img/logo.webp'); const logoBytes = new Uint8Array(await logoRes.arrayBuffer());
ok('logo and screenshots are served as webp', logoRes.status === 200 && logoRes.headers.get('content-type') === 'image/webp' && String.fromCharCode(...logoBytes.slice(0, 4)) === 'RIFF' && (await getPage('/img/dash.webp')).status === 200 && (await getPage('/img/nope.webp')).status !== 200);
ok('Cairo font is served and allowed by the CSP', (await getPage('/font/bold.woff2')).headers.get('content-type') === 'font/woff2' && (await getPage('/font/other.woff2')).status !== 200 && home.headers.get('content-security-policy').includes("font-src 'self'"));
ok('home page shows the logo, svg icons and screenshots', homeHtml.includes('/img/logo.webp') && homeHtml.includes('<svg viewBox="0 0 24 24"') && ['look', 'check', 'alert', 'log', 'maint', 'phone'].every((k) => homeHtml.includes('/img/' + k + '.webp')) && !homeHtml.includes('/img/map.webp') && !homeHtml.includes('style="'));
// the header: a sticky bar with the menu button and the language chip; the page script must not redeclare a browser global
ok('header with menu button and language chip', homeHtml.includes('<header class="top">') && homeHtml.includes('class="burger"') && homeHtml.includes('aria-controls="menu"') && homeHtml.includes('class="lang" href="/en"'));
ok('no page-level const named like a window property', !/(?:^|[;\n])\s*(?:const|let)\s+(?:top|name|parent|self|status|length|origin|history|location)\s*=/.test(homeHtml));

const ord = (b, ip = '1.1.1.1') => handle(new Request('https://x/api/order', { method: 'POST', body: JSON.stringify(b), headers: { 'cf-connecting-ip': ip } }), env);
const good = { agree: 1, name: 'Ali', phone: '+968 9000 0000', plan: 'annual', part: 1, device: 'ab12-cd34-ef56', note: 'hi', lang: 'ar', price: 0.001 };
let o1 = await ord(good); const o1b = await o1.json();
eq('order accepted', [o1.status, o1b.ok, o1b.id > 0], [200, true, true]);
const row1 = sql.prepare('SELECT * FROM orders WHERE id=?').get(o1b.id);
eq('price is the server price, not the form price', [row1.price, row1.plan, row1.part, row1.device, row1.status], [planOf('annual', 1), 'annual', 1, 'AB12-CD34-EF56', 'new']);
eq('no part price', sql.prepare('SELECT price FROM orders WHERE id=?').get((await (await ord({ ...good, part: 0, plan: 'life' }, '2.2.2.2')).json()).id).price, planOf('life', 0));
eq('unknown plan refused', (await ord({ ...good, plan: 'free' }, '3.3.3.3')).status, 400);
// ---- city and delivery address ----
const v2 = { ...good, v: 2, city: 'Sohar', part: 0 };
eq('v2 order needs the city', (await ord({ ...v2, city: '' }, '9.1.1.1')).status, 400);
eq('v2 order without a part needs no address', (await ord(v2, '9.1.1.2')).status, 200);
eq('v2 order with a part needs the address', (await ord({ ...v2, part: 1 }, '9.1.1.3')).status, 400);
eq('a wilayat that is not in the governorate is refused', (await ord({ ...v2, part: 1, gov: 0, wil: 99, address: 'Street 1, house 2' }, '9.1.1.4')).status, 400);
const shipO = await (await ord({ ...v2, part: 1, gov: 6, wil: 0, address: 'Street 1, house 2' }, '9.1.1.5')).json();
ok('the delivery address is kept with the order', sql.prepare('SELECT note FROM orders WHERE id=?').get(shipO.id).note.startsWith('[التوصيل: شمال الباطنة - صحار - Street 1, house 2]'));
eq('an old app without v is still accepted', (await ord({ ...good, part: 1 }, '9.1.1.6')).status, 200);
ok('public plans list the places', (await (await handle(new Request('https://x/api/plans'), env)).json()).places.length === 11);

// ---- parts: types, stock, lead days ----
const pg0 = (await adm({ action: 'siteGet' })).body.site.parts;
eq('one default part, in stock', pg0.map((x) => [x.id, x.stock, x.lead]), [[1, 10, 7]]);
eq('set two parts', (await adm({ action: 'siteSet', site: { parts: [{ id: 1, ar: 'قارئ OBD', en: 'OBD reader', price: 5, stock: 1, lead: 7 }, { id: 0, ar: 'قارئ واي فاي', en: 'WiFi reader', price: 8, stock: 0, lead: 4 }] } })).status, 200);
const pg1 = (await adm({ action: 'siteGet' })).body.site.parts;
eq('new part gets the next number', pg1.map((x) => [x.id, x.stock]), [[1, 1], [2, 0]]);
eq('bad stock refused', (await adm({ action: 'siteSet', site: { parts: [{ id: 1, ar: 'x', en: 'x', price: 1, stock: 1.5, lead: 1 }] } })).status, 400);
eq('part without a name refused', (await adm({ action: 'siteSet', site: { parts: [{ id: 1, ar: '', en: '', price: 1, stock: 1, lead: 1 }] } })).status, 400);
const pageP = await (await getPage('/')).text();
ok('page lists the parts with their state', pageP.includes('قارئ واي فاي') && pageP.includes('غير متوفرة حالياً، تصل خلال 4 يوم') && pageP.includes('class="badge ok"') && pageP.includes('<select name="part">'));
const pOut = await (await ord({ ...good, plan: 'annual', part: 2 }, '8.8.8.1')).json();
eq('out of stock part: order accepted with the wait', [pOut.ok, pOut.wait], [true, 4]);
const pOutRow = sql.prepare('SELECT price,part,note FROM orders WHERE id=?').get(pOut.id);
eq('part price added, id kept', [pOutRow.price, pOutRow.part], [9 + 8, 2]);
ok('order note records the wait', pOutRow.note.startsWith('[out of stock: 4 days]'));
const pIn = await (await ord({ ...good, plan: 'annual', part: 1 }, '8.8.8.2')).json();
eq('in stock part: no wait', pIn.wait, 0);
eq('unknown part refused', (await ord({ ...good, part: 9 }, '8.8.8.3')).status, 400);
eq('order list names the part', (await adm({ action: 'orderList' })).body.orders.find((x) => x.id === pIn.id).partName, 'قارئ OBD');
const stockOf = async (id) => (await adm({ action: 'siteGet' })).body.site.parts.find((x) => x.id === id).stock;
await adm({ action: 'orderSet', oid: pIn.id, status: 'confirmed' });
eq('confirming takes one from the stock', await stockOf(1), 0);
await adm({ action: 'orderSet', oid: pIn.id, status: 'done' });
eq('done after confirmed does not take another', await stockOf(1), 0);
await adm({ action: 'orderSet', oid: pIn.id, status: 'cancelled' });
eq('cancelling puts it back', await stockOf(1), 1);
await adm({ action: 'orderSet', oid: pOut.id, status: 'confirmed' });
eq('confirming an out of stock order goes below zero', await stockOf(2), -1);
const pubPlans = await (await handle(new Request('https://x/api/plans'), env)).json();
eq('public plans list the parts without counts', pubPlans.parts.map((x) => [x.id, x.inStock, x.lead, 'stock' in x]), [[1, true, 7, false], [2, false, 4, false]]);
eq('order without accepting the policies is refused', (await ord({ ...good, agree: 0 }, '3.3.3.3')).status, 400);
eq('bad phone refused', (await ord({ ...good, phone: 'abc' }, '3.3.3.3')).status, 400);
eq('short name refused', (await ord({ ...good, name: 'A' }, '3.3.3.3')).status, 400);
eq('bad screen id refused', (await ord({ ...good, device: 'nope' }, '3.3.3.3')).status, 400);
eq('bad email refused', (await ord({ ...good, email: 'a b' }, '3.3.3.3')).status, 400);
const before = sql.prepare('SELECT COUNT(*) AS n FROM orders').get().n;
eq('robot field is silently dropped', (await (await ord({ ...good, website: 'x' }, '4.4.4.4')).json()).id, 0);
eq('nothing stored for it', sql.prepare('SELECT COUNT(*) AS n FROM orders').get().n, before);
let last;
for (let i = 0; i < 6; i++) last = await ord(good, '9.9.9.9');
eq('sixth order in an hour from one address is slowed', last.status, 429);
const ol = await adm({ action: 'orderList' });
eq('owner lists orders', [ol.status, ol.body.orders.length >= 3, ol.body.orders[ol.body.orders.length - 1].name], [200, true, 'Ali']);
eq('owner marks one contacted', (await adm({ action: 'orderSet', oid: o1b.id, status: 'contacted' })).status, 200);
eq('filter by status', (await adm({ action: 'orderList', status: 'contacted' })).body.orders.map((x) => x.id), [o1b.id]);
eq('bad status refused', (await adm({ action: 'orderSet', oid: o1b.id, status: 'x' })).status, 400);
eq('missing order', (await adm({ action: 'orderSet', oid: 99999, status: 'done' })).status, 404);
eq('orders are not public', (await post('/api/admin', JSON.stringify({ action: 'orderList' }))).status, 401);


// the owner edits the site (prices, contact, texts) from the owner app
const sg = await adm({ action: 'siteGet' });
eq('siteGet works', [sg.status, sg.body.ok, sg.body.site.plans.map((x) => [x.id, x.software, x.withPart]), sg.body.site.demo], [200, true, [['annual', 9, 14], ['life', 25, 30]], true]);
ok('siteGet lists every editable field with a label', sg.body.fields.length > 60 && sg.body.fields.every((f) => f.section && f.path && f.label) && sg.body.texts.ar.hero1 && sg.body.texts.en.hero1);
eq('not signed: refused', (await post('/api/admin', JSON.stringify({ action: 'siteGet' }))).status, 401);
eq('set prices, contact and the demo flag', (await adm({ action: 'siteSet', site: { demo: false, whatsapp: '+968 9000 1234', email: 'a@b.om', plans: [{ id: 'annual', software: 10.5, withPart: 16 }, { id: 'life', software: 30, withPart: 35 }] } })).status, 200);
const page2 = await (await getPage('/')).text();
ok('page shows the new price and WhatsApp link, no test banner', page2.includes('<b>10.500</b>') && page2.includes('https://wa.me/96890001234') && page2.includes('mailto:a@b.om') && !page2.includes('class="demo"'));
const o2 = await (await ord({ ...good, plan: 'annual', part: 1 }, '7.7.7.7')).json();
eq('a new order uses the new price', sql.prepare('SELECT price FROM orders WHERE id=?').get(o2.id).price, 15.5);
eq('bad price refused', (await adm({ action: 'siteSet', site: { plans: [{ id: 'annual', software: -1, withPart: 3 }] } })).status, 400);
eq('unknown plan refused', (await adm({ action: 'siteSet', site: { plans: [{ id: 'free', software: 1, withPart: 1 }] } })).status, 400);
{ const wp = await (await handle(new Request('https://carlaunch.app/', { headers: { accept: 'text/html' } }), env)).text();
  ok('with a number: the WhatsApp button, with the message filled in', /<a class="wa-fab" href="https:\/\/wa\.me\/96890001234\?text=[^"]+" target="_blank" rel="noopener"/.test(wp)); }
eq('bad whatsapp refused', (await adm({ action: 'siteSet', site: { whatsapp: 'abc' } })).status, 400);
eq('bad email refused', (await adm({ action: 'siteSet', site: { email: 'x y' } })).status, 400);
eq('edit a text in Arabic', (await adm({ action: 'siteSet', texts: { ar: { hero1: 'عنوان جديد <b>x</b>', 'feats.0.1': 'خدمة جديدة' } } })).status, 200);
const page3 = await (await getPage('/')).text();
ok('the text changed and is escaped', page3.includes('عنوان جديد &lt;b&gt;x&lt;/b&gt;') && page3.includes('خدمة جديدة') && !page3.includes('<b>x</b>'));
ok('English page is untouched', (await (await getPage('/en')).text()).includes('Is your car screen plain and boring?'));
eq('a path that is not a field is refused', (await adm({ action: 'siteSet', texts: { ar: { '__proto__.x': 'y' } } })).status, 400);
eq('another bad path', (await adm({ action: 'siteSet', texts: { ar: { 'faq.99.0': 'y' } } })).status, 400);
const sg2 = await adm({ action: 'siteGet' });
eq('custom texts are listed', sg2.body.custom.ar.sort(), ['feats.0.1', 'hero1']);
eq('empty text resets to the default', (await adm({ action: 'siteSet', texts: { ar: { hero1: '' } } })).status, 200);
ok('default wording is back', (await (await getPage('/')).text()).includes('شاشة سيارتك عادية ومملة؟'));


// renewal requests with a payment receipt
const RDEV = 'EEEE-1111-2222';
const jpeg = '/9j/4AAQSkZJRgABAQ' + 'A'.repeat(400);
const rn = (b, ip = '5.5.5.5') => handle(new Request('https://x/api/renew', { method: 'POST', body: JSON.stringify(b), headers: { 'cf-connecting-ip': ip } }), env);
const pl = await (await handle(new Request('https://x/api/plans'), env)).json();
eq('public plans: annual and life with the without-part price', [pl.ok, pl.plans.map((p) => [p.id, p.price]), pl.currency.en], [true, [['annual', 10.5], ['life', 30]], 'OMR']);
await adm({ action: 'create', id: 'L-REN1', device: RDEV, name: 'Renew Me', type: 'annual', exp: now - DAY / 2 });
eq('not a picture: refused', (await rn({ name: 'Renew Me', dev: RDEV, plan: 'annual', receipt: 'aGVsbG8=' })).status, 400);
eq('too big: refused', (await rn({ name: 'Renew Me', dev: RDEV, plan: 'annual', receipt: '/9j/' + 'A'.repeat(900001) })).status, 400);
eq('unknown plan: refused', (await rn({ name: 'Renew Me', dev: RDEV, plan: 'free', receipt: jpeg })).status, 400);
eq('a screen with no licence: refused', (await rn({ dev: 'ABCD-ABCD-ABCD', plan: 'annual', receipt: jpeg })).status, 404);
const r1 = await rn({ name: 'Renew Me', dev: RDEV, plan: 'annual', receipt: jpeg, phone: '+968 9000 0000', note: 'paid' });
const r1b = await r1.json();
eq('renewal request accepted', [r1.status, r1b.ok, r1b.id > 0], [200, true, true]);
eq('price comes from the server', sql.prepare('SELECT price, plan, status FROM renewals WHERE id=?').get(r1b.id), { price: 10.5, plan: 'annual', status: 'new' });
eq('a renewal without the registered name is refused', (await (await rn({ dev: RDEV, plan: 'annual' }, '5.5.5.9')).json()).error, 'name required');
eq('a wrong name is refused', (await (await rn({ name: 'Someone Else', dev: RDEV, plan: 'annual' }, '5.5.5.9')).json()).error, 'name mismatch');
eq('a second one while one is waiting is refused', (await rn({ name: 'Renew Me', dev: RDEV, plan: 'life', receipt: jpeg })).status, 409);
const st1 = await (await post('/api/renew/status', { dev: RDEV })).json();
eq('customer sees it is waiting', [st1.request.status, st1.request.plan], ['new', 'annual']);
ok('the status answer carries no receipt or phone', !('receipt' in st1.request) && !('phone' in st1.request));
const rl = await adm({ action: 'renewalList', status: 'new' });
eq('owner lists it without the picture', [rl.body.requests.length, rl.body.requests[0].device, 'receipt' in rl.body.requests[0], rl.body.requests[0].rsize > 100], [1, RDEV, false, true]);
eq('owner opens the receipt', (await adm({ action: 'renewalReceipt', oid: r1b.id })).body.receipt, jpeg);
eq('renewal list needs the owner signature', (await post('/api/admin', JSON.stringify({ action: 'renewalList' }))).status, 401);
const renBefore = (await adm({ action: 'list' })).body.rows.find((x) => x.id === 'L-REN1');
const ap = await adm({ action: 'renewalSet', oid: r1b.id, status: 'approved', reply: 'thanks' });
eq('approve', ap.status, 200);
const renAfter = (await adm({ action: 'list' })).body.rows.find((x) => x.id === 'L-REN1');
ok('the licence now runs a year from today (it had ended)', renAfter.status === 'active' && renAfter.type === 'annual' && Math.abs(renAfter.exp - (Date.now() + 365 * DAY)) < 5 * 60000 && renAfter.exp > renBefore.exp);
eq('the screen is told it is approved', (await (await post('/api/renew/status', { dev: RDEV })).json()).request.status, 'approved');
eq('a decided request cannot be decided again', (await adm({ action: 'renewalSet', oid: r1b.id, status: 'rejected' })).status, 409);
const early = await (await rn({ name: 'Renew Me', dev: RDEV, plan: 'annual' }, '5.5.5.10')).json();
eq('an active annual licence is not renewed before its last 30 days', [early.error, early.daysLeft >= 363, early.opensIn === early.daysLeft - 30], ['too early', true, true]);
await adm({ action: 'create', id: 'L-REN3', device: 'EEEE-5555-6666', name: 'Soon', type: 'annual', exp: now + 20 * DAY });
eq('in its last 30 days it can be renewed', (await (await rn({ name: 'Soon', dev: 'EEEE-5555-6666', plan: 'annual' }, '5.5.5.11')).json()).ok, true);
const r2b = await (await rn({ name: 'Renew Me', dev: RDEV, plan: 'life' })).json();
eq('a request without a receipt is accepted (none is asked for now)', [r2b.ok, sql.prepare('SELECT receipt FROM renewals WHERE id=?').get(r2b.id).receipt], [true, '']);
eq('a new request after the old one was decided', r2b.ok, true);
await adm({ action: 'create', id: 'L-REN2', device: 'EEEE-3333-4444', name: '', type: 'annual', exp: now - DAY / 2 });
const rNoName = await (await rn({ name: 'Ahmed', dev: 'EEEE-3333-4444', plan: 'annual' }, '5.5.5.7')).json();
eq('a licence without a name takes the name of its renewal request', [rNoName.ok, sql.prepare('SELECT name FROM renewals WHERE id=?').get(rNoName.id).name], [true, 'Ahmed']);
eq('reject with a reason', (await adm({ action: 'renewalSet', oid: r2b.id, status: 'rejected', reply: 'amount is short' })).status, 200);
const st2 = await (await post('/api/renew/status', { dev: RDEV })).json();
eq('the reason reaches the screen', [st2.request.status, st2.request.reply], ['rejected', 'amount is short']);
const r3b = await (await rn({ name: 'Renew Me', dev: RDEV, plan: 'life', receipt: jpeg })).json();
await adm({ action: 'renewalSet', oid: r3b.id, status: 'approved' });
const lifeRow = (await adm({ action: 'list' })).body.rows.find((x) => x.id === 'L-REN1');
eq('lifetime approval makes it open', [lifeRow.type, lifeRow.exp], ['open', 0]);
eq('a lifetime licence needs no renewal', (await (await rn({ name: 'Renew Me', dev: RDEV, plan: 'annual' }, '5.5.5.12')).json()).error, 'lifetime');
eq('missing request', (await adm({ action: 'renewalSet', oid: 99999, status: 'approved' })).status, 404);
let lastR; for (let i = 0; i < 5; i++) lastR = await rn({ dev: 'ABCD-ABCD-ABCD', plan: 'annual', receipt: jpeg }, '8.8.8.8');
ok('one address cannot spam requests', [404, 429].includes(lastR.status));

// chat between a customer's phone and the owner
const cpost = (path, body, ip = '7.7.7.1') => post(path, body, { 'cf-connecting-ip': ip });
const fpA = 'a'.repeat(64), fpB = 'b'.repeat(64), fpC = 'c'.repeat(64);
eq('a fingerprint must be 64 hex', (await cpost('/api/chat/open', { fp: 'xyz' })).status, 400);
eq('a bad screen ID is refused', (await cpost('/api/chat/open', { fp: fpA, device: 'nope' })).status, 400);
const oA = await (await cpost('/api/chat/open', { fp: fpA, name: 'Salim', device: 'AAAA-1111-2222', info: 'link 1.54.0 / active' })).json();
eq('opening gives a token and an empty history', [oA.ok, /^[0-9a-f]{64}$/.test(oA.token), oA.messages, oA.status], [true, true, [], 'open']);
const sA = await (await cpost('/api/chat/send', { fp: fpA, token: oA.token, body: '  hello\r\nthere  ' })).json();
ok('customer sends', sA.ok && sA.id > 0);
eq('a wrong token is refused', (await cpost('/api/chat/send', { fp: fpA, token: 'f'.repeat(64), body: 'x' })).status, 401);
eq('an empty message is refused', (await cpost('/api/chat/send', { fp: fpA, token: oA.token, body: '   ' })).status, 400);
let cl = await adm({ action: 'chatList' });
const cA = cl.body.chats.find((c) => c.name === 'Salim');
eq('owner sees the chat with one unread', [cl.body.unread, cA.un_o, cA.lastBody, cA.lastFrom, cA.device, cA.hint], [1, 1, 'hello\nthere', 'c', 'AAAA-1111-2222', 0]);
eq('unread count for the background check', (await adm({ action: 'chatUnread' })).body.unread, 1);
eq('the chat list needs the owner signature', (await post('/api/admin', JSON.stringify({ action: 'chatList' }))).status, 401);
const gA = await adm({ action: 'chatGet', cid: cA.id });
eq('owner reads it', [gA.body.messages.length, gA.body.messages[0].sender, gA.body.chat.info], [1, 'c', 'link 1.54.0 / active']);
eq('reading clears the unread', (await adm({ action: 'chatUnread' })).body.unread, 0);
const rp = await adm({ action: 'chatReply', cid: cA.id, body: 'Welcome' });
ok('owner replies', rp.body.ok && rp.body.id > sA.id);
let pA = await (await cpost('/api/chat/poll', { fp: fpA, token: oA.token, after: sA.id, rev: oA.rev })).json();
eq('customer gets the reply', [pA.reset, pA.messages.map((m) => [m.sender, m.body])], [false, [['o', 'Welcome']]]);
pA = await (await cpost('/api/chat/poll', { fp: fpA, token: oA.token, after: rp.body.id, rev: oA.rev })).json();
eq('nothing new after it', pA.messages, []);
// the app is removed and installed again: same fingerprint, same chat, a new token
const oA2 = await (await cpost('/api/chat/open', { fp: fpA })).json();
eq('reinstall finds the same history', oA2.messages.map((m) => m.body), ['hello\nthere', 'Welcome']);
eq('the old token no longer works', (await cpost('/api/chat/poll', { fp: fpA, token: oA.token })).status, 401);
eq('only one chat for it', (await adm({ action: 'chatList' })).body.chats.filter((c) => c.name === 'Salim').length, 1);
// a new phone (another fingerprint) paired with the same screen: a new chat with a hint at the old one
const oB = await (await cpost('/api/chat/open', { fp: fpB, name: 'Salim N', device: 'AAAA-1111-2222' })).json();
await cpost('/api/chat/send', { fp: fpB, token: oB.token, body: 'new phone' });
cl = await adm({ action: 'chatList' });
const cB = cl.body.chats.find((c) => c.name === 'Salim N');
eq('the new chat points at the old one', [cB.hint, cB.hintName], [cA.id, 'Salim']);
eq('the old chat has no hint', cl.body.chats.find((c) => c.id === cA.id).hint, 0);
eq('merge needs two different live chats', (await adm({ action: 'chatMerge', from: cA.id, into: cA.id })).status, 400);
const mg = await adm({ action: 'chatMerge', from: cB.id, into: cA.id });
eq('owner merges', mg.body.ok, true);
cl = await adm({ action: 'chatList' });
ok('the merged chat leaves the list', !cl.body.chats.some((c) => c.id === cB.id));
eq('its unread moved over', cl.body.chats.find((c) => c.id === cA.id).un_o, 1);
eq('a merged chat cannot be opened', (await adm({ action: 'chatGet', cid: cB.id })).status, 410);
const pB = await (await cpost('/api/chat/poll', { fp: fpB, token: oB.token, after: 0, rev: oB.rev })).json();
eq('the new phone now gets the whole history, in order', [pB.reset, pB.messages.map((m) => m.body)], [true, ['hello\nthere', 'Welcome', 'new phone']]);
const oA3 = await (await cpost('/api/chat/open', { fp: fpA })).json();
const pA3 = await (await cpost('/api/chat/poll', { fp: fpA, token: oA3.token, after: rp.body.id, rev: oA.rev })).json();
eq('the old phone is told to reload too', [pA3.reset, pA3.messages.length], [true, 3]);
// a signed-in account continues its chat on another phone without asking the owner
{
  const tk = hex(crypto.getRandomValues(new Uint8Array(32)));
  sql.prepare('INSERT INTO sessions(th, user, exp) VALUES(?,?,?)').run(hex(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(tk))), 'chatuser', Date.now() + DAY);
  const u1 = await (await cpost('/api/chat/open', { fp: 'd'.repeat(64), name: 'Acct', account: tk })).json();
  await cpost('/api/chat/send', { fp: 'd'.repeat(64), token: u1.token, body: 'from phone 1' });
  const u2 = await (await cpost('/api/chat/open', { fp: 'e'.repeat(64), account: tk })).json();
  eq('the same account finds its chat on a second phone', u2.messages.map((m) => m.body), ['from phone 1']);
}
// closing, blocking, dismissing a hint
eq('close', (await adm({ action: 'chatStatus', cid: cA.id, status: 'closed' })).body.ok, true);
const s2 = await (await cpost('/api/chat/send', { fp: fpA, token: oA3.token, body: 'still there?' })).json();
ok('writing again reopens it', s2.ok && (await adm({ action: 'chatList' })).body.chats.find((c) => c.id === cA.id).status === 'open');
await adm({ action: 'chatStatus', cid: cA.id, status: 'blocked' });
eq('a blocked customer cannot write', (await cpost('/api/chat/send', { fp: fpA, token: oA3.token, body: 'x' })).status, 403);
eq('bad status', (await adm({ action: 'chatStatus', cid: cA.id, status: 'merged' })).status, 400);
const oC = await (await cpost('/api/chat/open', { fp: fpC, device: 'AAAA-1111-2222' })).json();
const allIds = (await adm({ action: 'chatList' })).body.chats.map((x) => x.id);
let cC = (await adm({ action: 'chatList' })).body.chats.find((c) => c.id === Math.max(...allIds));
eq('a third phone gets the hint too', cC.hint, cA.id);
await adm({ action: 'chatHintClear', cid: cC.id });
await cpost('/api/chat/open', { fp: fpC, token: oC.token });
cC = (await adm({ action: 'chatList' })).body.chats.find((c) => c.id === cC.id);
eq('a dismissed hint does not come back', cC.hint, -1);
const oC2 = await (await cpost('/api/chat/open', { fp: fpC })).json();
await cpost('/api/chat/send', { fp: fpC, token: oC2.token, body: 'x'.repeat(5000) });
eq('a long message is cut to 2000 characters', (await adm({ action: 'chatGet', cid: cC.id })).body.messages.at(-1).body.length, 2000);
let lastC; for (let i = 0; i < 45; i++) lastC = await cpost('/api/chat/send', { fp: fpC, token: oC2.token, body: 'spam ' + i });
eq('one chat cannot flood the owner', lastC.status, 429);
let lastO; for (let i = 0; i < 6; i++) lastO = await cpost('/api/chat/open', { fp: (i + 1).toString(16).repeat(64).slice(0, 64) }, '7.7.7.99');
eq('one address cannot open many chats', lastO.status, 429);

// push through Firebase: the Worker signs in with the service account and tells the other side's phones
{
  const rsa = await crypto.subtle.generateKey({ name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-256' }, true, ['sign', 'verify']);
  const pem = '-----BEGIN PRIVATE KEY-----\n' + Buffer.from(await crypto.subtle.exportKey('pkcs8', rsa.privateKey)).toString('base64').replace(/(.{64})/g, '$1\n') + '\n-----END PRIVATE KEY-----\n';
  const sent = [];
  let jwtOk = null;
  const realFetch = globalThis.fetch;
  globalThis.fetch = async (url, init) => {
    if (url === 'https://oauth2.googleapis.com/token') {
      const jwt = new URLSearchParams(init.body).get('assertion').split('.');
      const un = (s) => Buffer.from(s.replace(/-/g, '+').replace(/_/g, '/'), 'base64');
      jwtOk = await crypto.subtle.verify('RSASSA-PKCS1-v1_5', rsa.publicKey, un(jwt[2]), new TextEncoder().encode(jwt[0] + '.' + jwt[1])) && JSON.parse(un(jwt[1])).iss === 'svc@x.iam';
      return new Response(JSON.stringify({ access_token: 'AT', expires_in: 3600 }));
    }
    const body = JSON.parse(init.body);
    sent.push({ url, auth: init.headers.authorization, ...body.message });
    return (body.message.token || '').startsWith('dead') ? new Response('{"error":{"status":"NOT_FOUND"}}', { status: 404 }) : new Response('{}');
  };
  env.FCM_SERVICE_ACCOUNT = JSON.stringify({ project_id: 'proj', client_email: 'svc@x.iam', private_key: pem });
  const P1 = 'tokOne_' + 'x'.repeat(40), P2 = 'dead_' + 'y'.repeat(40), PO = 'owner_' + 'z'.repeat(40);
  const fp1 = '1'.repeat(64);
  const o1 = await (await cpost('/api/chat/open', { fp: fp1, name: 'Push Me' }, '7.7.7.50')).json();
  eq('a bad push token is refused', (await cpost('/api/chat/push', { fp: fp1, token: o1.token, push: 'bad token!' })).status, 400);
  eq('the push token needs the chat token', (await cpost('/api/chat/push', { fp: fp1, token: 'f'.repeat(64), push: P1 })).status, 401);
  eq('the customer app gives its push token', (await (await cpost('/api/chat/push', { fp: fp1, token: o1.token, push: P1 })).json()).ok, true);
  eq('the owner phone gives its push token', (await adm({ action: 'chatPush', push: PO })).body.ok, true);
  await cpost('/api/chat/send', { fp: fp1, token: o1.token, body: 'need help' });
  ok('the Worker signs in with the service account', jwtOk === true);
  eq('the owner is told at once', [sent.length, sent[0].token, sent[0].data.who, sent[0].data.body, sent[0].android.priority, sent[0].url, sent[0].auth], [1, PO, 'Push Me', 'need help', 'HIGH', 'https://fcm.googleapis.com/v1/projects/proj/messages:send', 'Bearer AT']);
  const cid = (await adm({ action: 'chatList' })).body.chats.find((c) => c.name === 'Push Me').id;
  sent.length = 0;
  await adm({ action: 'chatReply', cid, body: 'here' });
  eq('the customer is told of the reply', sent.map((m) => [m.token, m.data.body]), [[P1, 'here']]);
  // the app was removed: Firebase says the token is gone, and it is forgotten
  await cpost('/api/chat/push', { fp: fp1, token: o1.token, push: P2 });
  sent.length = 0;
  await adm({ action: 'chatReply', cid, body: 'again' });
  eq('a dead token is tried once', sent.length, 1);
  eq('and forgotten', sql.prepare('SELECT push FROM chat_fps WHERE fp=?').get(fp1).push, '');
  sent.length = 0;
  await adm({ action: 'chatReply', cid, body: 'third' });
  eq('nothing is sent to it again', sent.length, 0);
  await adm({ action: 'chatPush', push: PO });
  eq('the owner token is kept once', JSON.parse(sql.prepare("SELECT v FROM meta WHERE k='owner_push'").get().v), [PO]);
  // installs and notices
  const fpI = '3'.repeat(64), fpJ = '4'.repeat(64);
  eq('an install needs a fingerprint', (await cpost('/api/install', { fp: 'x' })).status, 400);
  eq('install says hello', (await (await cpost('/api/install', { fp: fpI, push: P1, name: 'Ali', device: 'AAAA-1111-2222', ver: '1.56.0' }, '7.7.7.60')).json()).ok, true);
  await cpost('/api/install', { fp: fpJ, ver: '1.56.0' }, '7.7.7.60');
  await cpost('/api/install', { fp: fpI, ver: '1.57.0' }, '7.7.7.60');
  let il = (await adm({ action: 'installList' })).body;
  const iI = il.installs.find((x) => x.fp === fpI);
  eq('owner lists the installs', [il.total, il.reachable, iI.name, iI.device, iI.ver, iI.push, il.installs.find((x) => x.fp === fpJ).push], [2, 1, 'Ali', 'AAAA-1111-2222', '1.57.0', true, false]);
  eq('search by name', (await adm({ action: 'installList', q: 'ali' })).body.installs.map((x) => x.fp), [fpI]);
  eq('installs are not public', (await post('/api/admin', JSON.stringify({ action: 'installList' }))).status, 401);
  sent.length = 0;
  eq('a notice to everyone', (await adm({ action: 'notify', to: 'all', title: 'New version', body: '1.57 is out' })).body.ok, true);
  eq('goes once, to the topic', sent.map((m) => [m.topic, m.token, m.data.type, m.data.title, m.data.body]), [['all', undefined, 'notice', 'New version', '1.57 is out']]);
  sent.length = 0;
  eq('a notice to one', (await adm({ action: 'notify', to: fpI, title: 'Hi Ali', body: 'your licence' })).body.ok, true);
  eq('goes to that phone', sent.map((m) => m.token), [P1]);
  eq('one without a push token', (await adm({ action: 'notify', to: fpJ, title: 't', body: 'b' })).status, 404);
  eq('a notice needs a title and text', (await adm({ action: 'notify', to: 'all', title: '', body: 'b' })).status, 400);
  const nl = (await adm({ action: 'noticeList' })).body.notices;
  eq('the owner sees what was sent', nl.map((n) => [n.title, n.target === 'all' ? 'all' : n.name]), [['Hi Ali', 'Ali'], ['New version', 'all']]);
  const mine = (await (await cpost('/api/notices', { fp: fpI })).json()).notices;
  eq('the customer app sees its notices, newest first', mine.map((n) => n.title), ['Hi Ali', 'New version']);
  eq('another app sees only the ones for everyone', (await (await cpost('/api/notices', { fp: fpJ })).json()).notices.map((n) => n.title), ['New version']);
  eq('an unknown app sees none', (await (await cpost('/api/notices', { fp: '9'.repeat(64) })).json()).notices, []);
  eq('notices need a fingerprint', (await cpost('/api/notices', { fp: 'x' })).status, 400);
  // read notices leave the customer's list; the owner sees how many read and who
  const nAll = mine.find((n) => n.title === 'New version').id, nAli = mine.find((n) => n.title === 'Hi Ali').id;
  sql.exec('DROP TABLE notice_reads'); // a database made before 1.76.0: the first read makes the table
  eq('a read needs a fingerprint', (await cpost('/api/notices/read', { fp: 'x', ids: [nAll] })).status, 400);
  eq('an unknown app cannot read', (await cpost('/api/notices/read', { fp: '9'.repeat(64), ids: [nAll] })).status, 404);
  eq('nothing to read', (await (await cpost('/api/notices/read', { fp: fpI, ids: [] })).json()).read, 0);
  eq('Ali reads both', (await (await cpost('/api/notices/read', { fp: fpI, ids: [nAll, nAli, nAli, 'x'] })).json()).read, 2);
  eq('reading again counts once', (await (await cpost('/api/notices/read', { fp: fpI, ids: [nAll] })).json()).read, 0);
  eq('another app cannot read a notice that is not for it', (await (await cpost('/api/notices/read', { fp: fpJ, ids: [nAli] })).json()).read, 0);
  eq('read notices are gone from the customer list', (await (await cpost('/api/notices', { fp: fpI })).json()).notices, []);
  eq('the other app still has its notice', (await (await cpost('/api/notices', { fp: fpJ })).json()).notices.map((n) => n.title), ['New version']);
  const nl2 = (await adm({ action: 'noticeList' })).body.notices;
  eq('the owner still sees them, with reads of recipients', nl2.map((n) => [n.title, n.reads, n.recipients]), [['Hi Ali', 1, 1], ['New version', 1, 2]]);
  const rd = (await adm({ action: 'noticeReads', id: nAll })).body.reads;
  eq('and who read', rd.map((r) => [r.fp, r.name, r.device, r.at > 0]), [[fpI, 'Ali', 'AAAA-1111-2222', true]]);
  eq('reads are not public', (await post('/api/admin', JSON.stringify({ action: 'noticeReads', id: nAll }))).status, 401);
  // again to those that did not read; deleting
  sql.prepare('UPDATE installs SET push=? WHERE fp=?').run('tokTwo_' + 'w'.repeat(40), fpJ);
  sent.length = 0;
  eq('again to the ones that did not read', (await adm({ action: 'noticeResend', id: nAll })).body.sent, 1);
  eq('only they get it, as the same notice', sent.map((m) => [m.token, m.data.type, m.data.title]), [['tokTwo_' + 'w'.repeat(40), 'notice', 'New version']]);
  sent.length = 0;
  eq('a notice read by its one customer goes to nobody', [(await adm({ action: 'noticeResend', id: nAli })).body.sent, sent.length], [0, 0]);
  eq('no new notice is made', (await adm({ action: 'noticeList' })).body.notices.length, 2);
  eq('resend an unknown notice', (await adm({ action: 'noticeResend', id: 999 })).status, 404);
  eq('resending is for the owner only', (await post('/api/admin', JSON.stringify({ action: 'noticeResend', id: nAll }))).status, 401);
  sql.prepare("UPDATE installs SET push='' WHERE fp=?").run(fpJ);
  eq('delete a notice', (await adm({ action: 'noticeDelete', id: nAll })).body.ok, true);
  eq('gone for the owner', (await adm({ action: 'noticeList' })).body.notices.map((n) => n.title), ['Hi Ali']);
  eq('and for the customers', (await (await cpost('/api/notices', { fp: fpJ })).json()).notices, []);
  eq('its reads go with it', sql.prepare('SELECT COUNT(*) AS n FROM notice_reads WHERE notice_id=?').get(nAll).n, 0);
  eq('delete it again', (await adm({ action: 'noticeDelete', id: nAll })).status, 404);
  eq('deleting is for the owner only', (await post('/api/admin', JSON.stringify({ action: 'noticeDelete', id: nAli }))).status, 401);
  // The owner closes or opens one customer app; the app learns it from its hello (and from a push right away).
  let hi = await (await cpost('/api/install', { fp: fpI }, '7.7.7.60')).json();
  eq('hello gives the first-seen time and lock 0', [hi.created > 0, hi.lock, hi.now >= hi.created], [true, 0, true]);
  sent.length = 0;
  eq('owner closes one app', (await adm({ action: 'installLock', fp: fpI, lock: 1 })).body.ok, true);
  eq('the app is told at once', sent.map((m) => [m.token, m.data.type, m.data.lock]), [[P1, 'lock', '1']]);
  hi = await (await cpost('/api/install', { fp: fpI }, '7.7.7.60')).json();
  eq('hello now says closed', hi.lock, 1);
  eq('the list shows it', (await adm({ action: 'installList' })).body.installs.find((x) => x.fp === fpI).lock, 1);
  eq('opened by the owner', [(await adm({ action: 'installLock', fp: fpI, lock: 2 })).body.ok, (await (await cpost('/api/install', { fp: fpI }, '7.7.7.60')).json()).lock], [true, 2]);
  eq('back to the licence', (await adm({ action: 'installLock', fp: fpI, lock: 0 })).body.ok, true);
  eq('a bad lock value', (await adm({ action: 'installLock', fp: fpI, lock: 7 })).status, 400);
  eq('an unknown app', (await adm({ action: 'installLock', fp: '9'.repeat(64), lock: 1 })).status, 404);
  eq('locking is for the owner only', (await post('/api/admin', JSON.stringify({ action: 'installLock', fp: fpI, lock: 1 }))).status, 401);
  let lastI; for (let i = 0; i < 11; i++) lastI = await cpost('/api/install', { fp: (i + 5).toString(16).repeat(64).slice(0, 64) }, '7.7.7.61');
  eq('one address cannot add many installs', lastI.status, 429);
  globalThis.fetch = async () => { throw new Error('down'); };
  eq('a Firebase failure does not stop the message', (await (await cpost('/api/chat/send', { fp: fp1, token: o1.token, body: 'still works' })).json()).ok, true);
  globalThis.fetch = realFetch;
  delete env.FCM_SERVICE_ACCOUNT;
  eq('without Firebase a notice is refused', (await adm({ action: 'notify', to: 'all', title: 't', body: 'b' })).status, 503);
}

// ---- the owner's switch: messages off for every customer ----
{
  const fpS = '6'.repeat(64);
  const oS = await (await cpost('/api/chat/open', { fp: fpS, name: 'Switch' }, '7.7.7.90')).json();
  eq('messages are on at first', [oS.off, (await adm({ action: 'chatList' })).body.off], [false, false]);
  eq('the switch needs the owner', (await post('/api/admin', JSON.stringify({ action: 'chatSwitch', off: true }))).status, 401);
  ok('the owner turns messages off', (await adm({ action: 'chatSwitch', off: true, note: '  Back on Sunday  ' })).body.ok);
  const l = (await adm({ action: 'chatList' })).body;
  eq('the owner sees it off', [l.off, l.note], [true, 'Back on Sunday']);
  const p = await (await cpost('/api/chat/poll', { fp: fpS, token: oS.token, after: 0, rev: oS.rev })).json();
  eq('the customer sees it off, with the note', [p.off, p.note], [true, 'Back on Sunday']);
  eq('and opening says so too', (await (await cpost('/api/chat/open', { fp: fpS }, '7.7.7.90')).json()).off, true);
  const o2 = await (await cpost('/api/chat/open', { fp: fpS }, '7.7.7.90')).json();
  eq('a customer cannot write', (await cpost('/api/chat/send', { fp: fpS, token: o2.token, body: 'hi' })).status, 423);
  eq('nor send a file', (await handle(new Request('https://x/api/chat/file', { method: 'POST', body: new Uint8Array(5), headers: { 'x-fp': fpS, 'x-token': o2.token, 'x-meta': JSON.stringify({ n: 'a', m: 'image/png', k: '1'.repeat(64) }) } }), env)).status, 423);
  const cS = l.chats.find((c) => c.name === 'Switch');
  ok('the owner still can', (await adm({ action: 'chatReply', cid: cS.id, body: 'We are closed today' })).body.ok);
  ok('on again', (await adm({ action: 'chatSwitch', off: false })).body.ok);
  eq('the customer can write again', [(await (await cpost('/api/chat/send', { fp: fpS, token: o2.token, body: 'hi' })).json()).ok, (await adm({ action: 'chatList' })).body.off], [true, false]);
}

// ---- chat files ----
{
  const fpF = '5'.repeat(64);
  const oF = await (await cpost('/api/chat/open', { fp: fpF, name: 'Files' }, '7.7.7.80')).json();
  const key = '1'.repeat(64);
  const up = (bytes, meta, h = {}) => handle(new Request('https://x/api/chat/file', { method: 'POST', body: bytes, headers: { 'x-meta': JSON.stringify(meta), ...h } }), env);
  const cust = { 'x-fp': fpF, 'x-token': oF.token };
  const pic = new Uint8Array(1000).fill(7);
  const u1 = await (await up(pic, { n: 'car.jpg', m: 'image/jpeg', k: key }, cust)).json();
  ok('the customer sends a picture', u1.ok && u1.id > 0 && u1.body.startsWith('\u0001'));
  const m1 = JSON.parse(u1.body.slice(1));
  eq('its message says what it is', [m1.n, m1.m, m1.s, m1.k, /^[0-9a-f]{32}$/.test(m1.f)], ['car.jpg', 'image/jpeg', 1000, key, true]);
  eq('the bytes wait in KV for 3 days at most', [kv.has('cf:' + m1.f), kvTtl.get('cf:' + m1.f)], [true, 3 * 86400]);
  eq('a wrong token cannot send', (await up(pic, { n: 'a', m: 'image/jpeg', k: key }, { 'x-fp': fpF, 'x-token': 'f'.repeat(64) })).status, 401);
  eq('a bad key is refused', (await up(pic, { n: 'a', m: 'image/jpeg', k: 'x' }, cust)).status, 400);
  eq('a bad type is refused', (await up(pic, { n: 'a', m: 'not a type', k: key }, cust)).status, 400);
  eq('an empty file is refused', (await up(new Uint8Array(0), { n: 'a', m: 'image/jpeg', k: key }, cust)).status, 400);
  eq('a file over 5 MB is refused', (await up(new Uint8Array(5 * 1024 * 1024 + 100), { n: 'big', m: 'application/pdf', k: key }, cust)).status, 413);
  let cl = await adm({ action: 'chatList' });
  const cF = cl.body.chats.find((c) => c.name === 'Files');
  eq('the owner sees it, whole, in the list and the space used', [cF.lastBody, cl.body.files], [u1.body, { used: 1000, cap: 500 * 1024 * 1024 }]);
  const g = await handle(new Request('https://x/api/chat/file/' + m1.f), env);
  eq('the owner downloads the bytes', [g.status, new Uint8Array(await g.arrayBuffer()).length], [200, 1000]);
  eq('an unknown file is gone', (await handle(new Request('https://x/api/chat/file/' + '0'.repeat(32)), env)).status, 410);
  eq('got', (await (await cpost('/api/chat/got', { f: m1.f })).json()).ok, true);
  eq('once received, the bytes are deleted', [kv.has('cf:' + m1.f), (await handle(new Request('https://x/api/chat/file/' + m1.f), env)).status], [false, 410]);
  eq('and no longer count', (await adm({ action: 'chatList' })).body.files.used, 0);
  // the owner sends one back with a ticket
  eq('a ticket needs the owner', (await adm({ action: 'chatFileTicket', cid: 999999 })).status, 404);
  const t = (await adm({ action: 'chatFileTicket', cid: cF.id })).body.ticket;
  const u2 = await (await up(new Uint8Array(500), { n: 'invoice.pdf', m: 'application/pdf', k: key }, { 'x-ticket': t })).json();
  ok('the owner sends a file', u2.ok && JSON.parse(u2.body.slice(1)).f === t);
  eq('a ticket is used once', (await up(new Uint8Array(5), { n: 'b', m: 'application/pdf', k: key }, { 'x-ticket': t })).status, 401);
  const pF = await (await cpost('/api/chat/poll', { fp: fpF, token: oF.token, after: u1.id, rev: oF.rev })).json();
  eq('the customer gets the file message', pF.messages.map((m) => [m.sender, JSON.parse(m.body.slice(1)).n]), [['o', 'invoice.pdf']]);
  // limits: what one customer can have waiting, and how many in a day
  const mb4 = new Uint8Array(4 * 1024 * 1024);
  let last; for (let i = 0; i < 6; i++) last = await up(mb4, { n: 'v' + i, m: 'video/mp4', k: key }, cust);
  eq('one customer cannot keep more than 20 MB waiting', last.status, 429);
  for (const [k] of kv) if (k.startsWith('cf:')) kv.delete(k);
  sql.prepare('UPDATE chat_files SET got=1').run();
  for (let i = 0; i < 30; i++) last = await up(new Uint8Array(10), { n: 's' + i, m: 'image/png', k: key }, cust);
  eq('nor send more than 30 in a day', last.status, 429);
  // the ceiling for everyone
  sql.prepare("INSERT INTO chat_files(id, chat, sender, size, created, expires) VALUES('f'||hex(randomblob(15)), 1, 'o', ?1, ?2, ?3)").run(500 * 1024 * 1024 - 100, Date.now(), Date.now() + DAY);
  const t2 = (await adm({ action: 'chatFileTicket', cid: cF.id })).body.ticket;
  eq('when the storage is full a file is refused (text still works)', [(await up(new Uint8Array(200), { n: 'x', m: 'image/png', k: key }, { 'x-ticket': t2 })).status,
    (await (await cpost('/api/chat/send', { fp: fpF, token: oF.token, body: 'text is fine' })).json()).ok], [507, true]);
  sql.prepare('DELETE FROM chat_files').run();
}

// a fixture the Kotlin tests verify (so both sides agree on the format)
const fx = await reply(DEV2, '0123456789abcdef');
writeFileSync(new URL('./fixture.json', import.meta.url), JSON.stringify({ serverPublicKey: srvPub, device: DEV2, nonce: '0123456789abcdef', reply: fx.text }, null, 1) + '\n');

console.log(`server checks=${checks} failures=${failures}`);
process.exit(failures ? 1 : 0);
