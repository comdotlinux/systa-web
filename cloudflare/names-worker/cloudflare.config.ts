import { bindings, defineConfig, triggers } from "cf/config";

export default defineConfig({
  worker: {
    name: "wds3331-names",
    entrypoint: "./src/index.ts",
    compatibilityDate: "2026-12-01",
    domains: ["wds3331-names.munich-tech.de"],
    // Both off: each would be a public address beside our own domain or route, around Cloudflare Access.
    workersDev: false,
    previewUrls: false,
    // Off: request logs hold the URL and headers, so the emails and the acting admin's JWT.
    observability: { enabled: false, logs: { enabled: false, invocationLogs: false }, traces: { enabled: false } },
    // stores denied logins before Access forgets them (24 hours on the Free plan)
    triggers: [triggers.scheduled({ schedule: "0 */3 * * *" })],
    env: {
      // the KV namespace wds3331-heating-system-names (classic, no jurisdiction), created 2026-12-08
      NAMES: bindings.kv({ id: "968f5f14206043ba8d4fe3ea0fa56e05" }),
      ACCESS_TEAM: bindings.text("https://kulkarni.cloudflareaccess.com"),
      // the AUD of the Access app in front of this Worker; placeholder until that app exists
      ACCESS_AUD: bindings.text("11b22029d2ab127a5eb190f940076d70415dd95290fbedf5dcdda79dead33cb9"),
      // the Client ID (not the secret) of the Pi's service token: the only caller let in; placeholder until created
      SERVICE_CLIENT_ID: bindings.text("bc4efaacc6e2d3d97bacdf3a35131150.access"),
      // /people: denied logins of the last 7 days, the KV namespace wds3331-heating-system-pending, created 2026-12-31
      PENDING: bindings.kv({ id: "5e70930f89a942948c46df117c3473cf" }),
      CF_API_TOKEN: bindings.secret(),
      FIXED_ADMINS: bindings.secret(),
      // the same values as in ../manage-access.sh
      ACCOUNT_ID: bindings.text("9e23ef4f5a3f91e7ec62ad4ad3f4cc2b"),
      VIEWERS_GROUP: bindings.text("b4cca8fd-c9d2-4b1b-8995-0cef96eb522e"),
      ADMINS_GROUP: bindings.text("e74d1bcf-b59d-4c80-92b5-17a5ddfffd84"),
      APP_DOMAIN: bindings.text("wds3331.munich-tech.de"),
      // the heating page's Access apps, viewer first, then the four admin apps: as in web/'s application.properties
      ACTOR_AUDS: bindings.text(
        [
          "70965e045c389676457bc6204b17d5a168fe5c3e8a3b57549663a06e77d49d61",
          "8db89e488c8cc5ce511e2f2f489c3ab90fd88ca1ea6a7477c764323f980088fa",
          "6b75f94cf2f83c1f13f34b96ddf4537dc410599b9dc5bb0bbaca999a881ec1a7",
          "8dce679fd0f1d7e75327c7760fcc66e6f2e7492dd6fe759318a3a8de3ca0182e",
          "150bbe787ab599499bfd58ef23019f15217d17e90acdb3089bdd95751e21bdb9",
        ].join(","),
      ),
    },
  },
});
