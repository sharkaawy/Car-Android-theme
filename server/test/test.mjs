// Runs the Worker's logic on plain Node against an in-memory SQLite that behaves like D1:  node --no-warnings test/test.mjs
import { DatabaseSync } from 'node:sqlite';
import { webcrypto as crypto } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
import { handle, hex, unhex } from '../src/worker.js';

let checks = 0, failures = 0;
const eq = (name, got, want) => { checks++; if (JSON.stringify(got) !== JSON.stringify(want)) { failures++; console.log(`FAIL ${name}: got ${JSON.stringify(got)} want ${JSON.stringify(want)}`); } };
const ok = (name, c) => eq(name, !!c, true);

const sql = new DatabaseSync(':memory:');
sql.exec(readFileSync(new URL('../schema.sql', import.meta.url), 'utf8'));
const bound = (st, a) => ({
  run: async () => { st.run(...a); return {}; }, first: async () => st.get(...a) ?? null, all: async () => ({ results: st.all(...a) }),
});
const DB = { prepare: (q) => { const st = sql.prepare(q); return { ...bound(st, []), bind: (...a) => bound(st, a) }; } };

const gen = async () => crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
const owner = await gen(), srv = await gen(), other = await gen();
const kv = new Map();
const APKS = { get: async (k, type) => { const v = kv.get(k); if (v == null) return null; return type === 'arrayBuffer' ? new TextEncoder().encode(v).buffer : v; } };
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
async function reply(dev, nonce = 'aabbccdd11223344') {
  const r = await post('/api/check', { dev, nonce, ver: 49 });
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
const rr = await reply('AAAA-BBBB-CCCC');
eq('the unit is told the uploaded newest version', rr.json.latest && rr.json.latest.code, 52);
kv.clear();

// unknown unit
let r = await reply(DEV);
ok('reply is signed by the server key', r.valid);
eq('unknown unit', r.json.status, 'unknown');
eq('nonce echoed', r.json.nonce, 'aabbccdd11223344');
ok('time given', Math.abs(r.json.now - now) < 5000);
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
eq('unknown action', (await adm({ action: 'dance' })).status, 400);

// a fixture the Kotlin tests verify (so both sides agree on the format)
const fx = await reply(DEV2, '0123456789abcdef');
writeFileSync(new URL('./fixture.json', import.meta.url), JSON.stringify({ serverPublicKey: srvPub, device: DEV2, nonce: '0123456789abcdef', reply: fx.text }, null, 1) + '\n');

console.log(`server checks=${checks} failures=${failures}`);
process.exit(failures ? 1 : 0);
