// SPDX-License-Identifier: GPL-3.0-or-later
import { defineConfig, triggers } from "cf/config";

export default defineConfig({
  worker: {
    name: "systa-waiting-page",
    entrypoint: "./src/index.ts",
    compatibilityDate: "2026-12-01",
    // A route, not a custom domain: the hostname keeps the tunnel as its origin and this Worker sits in front of it.
    triggers: [triggers.fetch({ pattern: "wds3331.munich-tech.de/*", zone: "munich-tech.de" })],
    // Both off: each would be a public address beside our own domain or route, around Cloudflare Access.
    workersDev: false,
    previewUrls: false,
  },
});
