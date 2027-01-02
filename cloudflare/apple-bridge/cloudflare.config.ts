import { bindings, defineConfig } from "cf/config";

export default defineConfig({
  worker: {
    name: "systa-apple-bridge",
    entrypoint: "./src/index.ts",
    compatibilityDate: "2026-12-01",
    domains: ["wds3331-login.munich-tech.de"],
    // Both off: each would be one more public address beside our own domain.
    workersDev: false,
    previewUrls: false,
    env: {
      BRIDGE_ORIGIN: bindings.text("https://wds3331-login.munich-tech.de"),
      CF_CLIENT_ID: bindings.text("systa-cloudflare-access"),
      CF_REDIRECT_URI: bindings.text("https://kulkarni.cloudflareaccess.com/cdn-cgi/access/callback"),
      APPLE_TEAM_ID: bindings.text("296X8GK5BR"),
      APPLE_KEY_ID: bindings.text("M3WGR4N7V2"),
      APPLE_SERVICES_ID: bindings.text("de.munich-tech.wds3331"),
      APPLE_PRIVATE_KEY: bindings.secret(),
      CF_CLIENT_SECRET: bindings.secret(),
      SIGNING_KEY: bindings.secret(),
      STATE_KEY: bindings.secret(),
    },
  },
});
