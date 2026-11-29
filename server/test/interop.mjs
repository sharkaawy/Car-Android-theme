// Checks that a request signed by the phone's Kotlin code (tools/logic-tests writes build/admin-sample.json) verifies in WebCrypto.
import { webcrypto as crypto } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { unhex } from '../src/worker.js';
const f = JSON.parse(readFileSync(new URL('../../tools/logic-tests/build/admin-sample.json', import.meta.url), 'utf8'));
const key = await crypto.subtle.importKey('spki', unhex(f.pub), { name: 'ECDSA', namedCurve: 'P-256' }, false, ['verify']);
const ok = await crypto.subtle.verify({ name: 'ECDSA', hash: 'SHA-256' }, key, unhex(f.sig), new TextEncoder().encode(f.body));
console.log(ok ? 'interop ok: Kotlin signature verifies in WebCrypto' : 'interop FAILED');
process.exit(ok ? 0 : 1);
