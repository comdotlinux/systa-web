import { cloudflare } from "@cloudflare/vite-plugin";
import { defineConfig } from "vite";

// Only the build tool `cf build` / `cf deploy` delegate to; the Worker reads its config from cloudflare.config.ts.
export default defineConfig({
  plugins: [cloudflare()],
});
