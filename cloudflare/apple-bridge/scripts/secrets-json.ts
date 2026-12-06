// Writes the Worker's four secrets as one JSON object to stdout, for `cf deploy --secrets-file`.
// Refuses to write to a terminal, so the values never end up on screen.
// Usage: cf deploy --secrets-file <(node scripts/secrets-json.ts)
import { readFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';

if (process.stdout.isTTY) {
  console.error('Refusing to print secrets to a terminal. Pipe or redirect the output.');
  process.exit(1);
}
const dir = join(homedir(), '.config/systa');
const read = (...p: string[]) => readFileSync(join(dir, ...p), 'utf8').trim();
process.stdout.write(
  JSON.stringify({
    APPLE_PRIVATE_KEY: read('apple', 'AuthKey_M3WGR4N7V2.p8'),
    CF_CLIENT_SECRET: read('apple-bridge', 'CF_CLIENT_SECRET'),
    SIGNING_KEY: read('apple-bridge', 'SIGNING_KEY'),
    STATE_KEY: read('apple-bridge', 'STATE_KEY'),
  }),
);
