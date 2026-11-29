// Makes the SERVER's signing key. Run on your own computer:  node tools/genkey.mjs
// The private half goes into the Worker as a secret (it never goes anywhere else); the public half is what you send to be built into the app.
import { webcrypto as crypto } from 'node:crypto';
const hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, '0')).join('');
const pair = await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
console.log('PUBLIC  (send this one):\n' + hex(await crypto.subtle.exportKey('spki', pair.publicKey)));
console.log('\nPRIVATE (secret, do NOT send or commit; paste it when `wrangler secret put SERVER_PRIVATE_KEY` asks):\n' + hex(await crypto.subtle.exportKey('pkcs8', pair.privateKey)));
