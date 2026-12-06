import { test } from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, statSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const script = new URL('../scripts/gen-secrets.ts', import.meta.url).pathname;

test('gen-secrets writes private files, prints no secret, and refuses to overwrite', async () => {
  const dir = join(mkdtempSync(join(tmpdir(), 'apple-bridge-')), 'secrets');
  const out = execFileSync(process.execPath, [script, dir], { encoding: 'utf8' });
  assert.equal(statSync(dir).mode & 0o777, 0o700);

  const values: Record<string, string> = {};
  for (const name of ['CF_CLIENT_SECRET', 'SIGNING_KEY', 'STATE_KEY']) {
    assert.equal(statSync(join(dir, name)).mode & 0o777, 0o600);
    values[name] = readFileSync(join(dir, name), 'utf8');
  }
  assert.equal(Buffer.from(values.STATE_KEY, 'base64url').length, 32);
  const jwk = JSON.parse(values.SIGNING_KEY);
  assert.ok(jwk.kid && jwk.d);
  await crypto.subtle.importKey('jwk', jwk, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
  for (const v of [values.CF_CLIENT_SECRET, values.STATE_KEY, jwk.d]) assert.equal(out.includes(v), false);

  const again = spawnSync(process.execPath, [script, dir], { encoding: 'utf8' });
  assert.notEqual(again.status, 0);
  assert.equal(readFileSync(join(dir, 'STATE_KEY'), 'utf8'), values.STATE_KEY);
});
