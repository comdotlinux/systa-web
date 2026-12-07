# Access login page

`login.html` is a Cloudflare Access custom login page (HTML + Liquid) for the heating app: the app icon blurred as the background, an overview of the heating cards, and Access's own sign-in box (`<cf-access-authbox>`). Access forbids JavaScript, so the page is HTML and CSS only. The icons load from `https://wds3331.munich-tech.de/icons/`, which is public (Access bypass for the PWA files).

**Needs a Zero Trust Pay-as-you-go or Enterprise plan.** On the Free plan the API answers `403 account does not have permission for custom pages` (checked 2026-12-07).

Once the plan allows it:

```sh
cf zero-trust access custom-pages validate --type login --template @login.html   # note the "version"
cf zero-trust access custom-pages create --name "Heating login" --type login \
  --custom-html @login.html --contract-version <version>                          # note the "uid"
cf zero-trust access applications get <APP_ID> > app.json   # add the uid to "custom_pages"
cf zero-trust access applications update <APP_ID> --body @app.json
```

Then test the login in a private window, on a phone too. Without the plan, only the free branding (organization name, logo, header, footer, colours) is available: Zero Trust → Reusable components → Custom pages → Access login page.

The login methods are named `Apple` and `Google` (renamed 2026-12-07 with `cf zero-trust identity-providers get` → edit `name` → `update`; `update` keeps the stored client secret when it is omitted).
