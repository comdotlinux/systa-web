// Generates the bridge's own secrets (CF_CLIENT_SECRET, SIGNING_KEY, STATE_KEY) into NEW files,
// one file per secret, named like the secret. Refuses to overwrite and never prints a secret value.
// Usage: node scripts/gen-secrets.ts [dir]   (default ~/.config/systa/apple-bridge)
import { chmodSync, existsSync, mkdirSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';

const dir = process.argv[2] ?? join(homedir(), '.config/systa/apple-bridge');
const files = ['CF_CLIENT_SECRET', 'SIGNING_KEY', 'STATE_KEY'].map((name) => join(dir, name));
const taken = files.filter((f) => existsSync(f));
if (taken.length) {
  console.error(`Refusing to overwrite existing files: ${taken.join(', ')}`);
  process.exit(1);
}

const b64u = (bytes: ArrayBuffer | Uint8Array): string => Buffer.from(new Uint8Array(bytes)).toString('base64url');
const random32 = () => b64u(crypto.getRandomValues(new Uint8Array(32)));

const { privateKey } = await crypto.subtle.generateKey(
  { name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-256' },
  true,
  ['sign', 'verify'],
);
const jwk: JsonWebKey & { kid?: string } = await crypto.subtle.exportKey('jwk', privateKey);
// kid = RFC 7638 thumbprint (required members in lexicographic order)
jwk.kid = b64u(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(JSON.stringify({ e: jwk.e, kty: jwk.kty, n: jwk.n }))));

mkdirSync(dir, { recursive: true, mode: 0o700 });
chmodSync(dir, 0o700);
const values = [random32(), JSON.stringify(jwk), random32()];
files.forEach((f, i) => writeFileSync(f, values[i], { flag: 'wx', mode: 0o600 }));
console.log(`Wrote ${files.join(', ')}`);
