import { bindings, defineConfig } from "cf/config";

export default defineConfig({
  worker: {
    name: "wds3331-names",
    entrypoint: "./src/index.ts",
    compatibilityDate: "2026-12-01",
    domains: ["wds3331-names.munich-tech.de"],
    workersDev: false,
    env: {
      // the KV namespace wds3331-heating-system-names (classic, no jurisdiction), created 2026-12-08
      NAMES: bindings.kv({ id: "968f5f14206043ba8d4fe3ea0fa56e05" }),
      ACCESS_TEAM: bindings.text("https://kulkarni.cloudflareaccess.com"),
      // the AUD of the Access app in front of this Worker; placeholder until that app exists
      ACCESS_AUD: bindings.text("SYSTA_NAMES_ACCESS_AUD"),
      // the Client ID (not the secret) of the Pi's service token: the only caller let in; placeholder until created
      SERVICE_CLIENT_ID: bindings.text("SYSTA_NAMES_SERVICE_CLIENT_ID"),
    },
  },
});
