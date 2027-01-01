<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# ui

## Purpose
The Vaadin page, phone first, route `""` with no layout. It shows a dashboard of five cards (Heating, Hot water, Solar, Tank, Boiler) built from the menu readings and live values, and for admins an admin area (tabs Controller and Users). Only the edit-lock holder gets the live controller screen whose clicks become taps. German is the default language, English the second; every viewer gets updates over `@Push` through shared signals.

## Key Files
| File | Description |
|------|-------------|
| `ScreenView.java` | `@Route(value = "", autoLayout = false)`, `@PermitAll`, `@PageTitle("Heizung")`. Each tab has its own UUID lock token (`me`), never sent to the browser. The top card: status word Busy / Idle / Error with the reading's detail (countdown, font upload in 5 % steps, last log line), last read and "minutes ago", Read now, the Admin area button (closes the area again and releases this tab's lock), the controller's own facts, log dialog, install hint, language and theme switches (localStorage `systa.lang`, `systa.theme`), and for a Cloudflare login a log-out icon (releases control, closes the admin area, ends the admin login, goes to Access logout; the session ends at the sign-in page). Greeting from `Names` (first-visit name dialog, `systa.name-asked`). A warning notification on every open page when a reading stops. The admin area replaces the cards: a `TabSheet` with Controller (warning card, screen frame, Take control / Release control under it) and Users. Opening it takes no control; selecting Users releases it. A rebuild keeps the area, the tab and the loaded people. Only the lock holder is sent the live screen, its texts and the upload progress. Viewers who are not admin go to `/admin` for Read now and Admin area; the wish (`Wish.READ` or `Wish.ADMIN`) runs once on return as admin within 5 min. An admin login that ran out (checked every minute) or a `NOT_ADMIN` answer closes the area, and the button then leads to the admin sign-in. After a refused admin login (`?admin=denied`) both buttons stay disabled for the session; the home LAN only views. Detaching releases this tab's lock. Every minute it closes its page when Vaadin counts it inactive (three missed heartbeats): without a request from the tab, Vaadin itself never would |
| `Users.java` | The Users tab: a field to let a person in by email, a refresh button and a `Grid` of the people from `People` (name, email, last login or try; role badge; actions), created when the tab is first selected, loaded again after every action. Fixed admins and the caller's own row have no actions; every action confirms first with the full email. People's data stays in this component (no shared signal, session attribute or page log) and is shown as text |
| `Dashboard.java` | Package-private `Div` that turns the tour's screens, the live values, the boiler meter history and the weather into cards, gauges, timelines, rows and fault badges, plus the controller facts (date, clock, room, outside) in the top card. Values are found by label position with `HeatingValues`' helpers, so the controller must be set to English; `labelsMissing` drives the banner that asks for it. A value is left out rather than guessed. A live value replaces a screen's value while the round is newer than the screen; while live values are fresh, values from the menus carry a "*" on their key (UI-only suffix markers `MENU` and `LIVE`, stripped by `shown`). Each card is rebuilt only when its own screens, the live values it shows or (Boiler) the meter history changed (`cached`); a new round's time only updates the card's time in place, so an open page gains no nodes every minute. Starts per day and week come from the meter history (`startsWithin`). Private `word` and `days` translate controller words and day names; `localized` formats numbers for the UI language |
| `Schematic.java` | The heating as a picture in a card above the others: solar, buffer tank, boiler, house and the fresh water station (there is no hot water tank: its sensor TWO is the buffer's top, so `temperature.hot_water` is not shown), faults and counters. Two SVGs in one `Html`, portrait for phones and landscape from `min-width: 60rem` (styles.css picks one). Values from `HeatingValues.from` with the fresh live values over them; "–" for a missing value. Zone texts dark or white by the fill's luminance (`ink`). The `Html` content is replaced only when the SVG text changes. Dashboard places it first |

## For AI Agents
### Working In This Directory
- Every UI string goes into all three files `src/main/resources/vaadin-i18n/translations.properties` (German, default), `translations_de.properties`, `translations_en.properties`; the page rebuilds on `localeChange`.
- Styles live in `src/main/resources/META-INF/resources/styles.css`; icon animations stay off under `prefers-reduced-motion`.
- Never send the live screen, its texts or the holder identity to a viewer who is not the lock holder. The holder token stays on the server; views only learn "you / someone else / the tour / nobody".
- A new button that causes a tap or a connect needs the admin check in the lock or session (`EditLock.acquire`, `ControllerSession.readNow`), not only a hidden button. Every tap changes the real heating: ask before sending one.
- Read signals with effects or `bind*`; a change from another thread needs `@Push` (already on).
- Dashboard parsing depends on the controller's English labels: a new card needs the label text recorded from the real screens, and a fallback that omits the value when the label is missing.
- Names shown on the page are text, never HTML: they are untrusted.
- New files: `// SPDX-License-Identifier: GPL-3.0-or-later`.

### Testing Requirements
- Browserless UI tests (Vaadin 25.3 contexts API) in `src/test/java/io/github/comdotlinux/stouch/ui/` (see its `AGENTS.md`): `ScreenViewTest`, `DashboardCardsTest`, `DashboardTest`, `BrowserlessStoryTest`, `WhoMayOperateTest`, `AdminAreaTest`, with page object `HeatingPage` and `FakeController` (signals behind a `@MockitoBean ControllerSession`, so no test reaches the controller). Run `./gradlew test` from `web/`, 0 failures.
- Check light and dark, desktop and phone layout in the browser when the look changes.

### Common Patterns
- `Signal.computed(...)`, `.map(...)`, `Signal.effect(...)` and `bindText` / `bindEnabled` / `bindVisible` connect the view to the session's shared signals.
- Parsing helpers (`beside`, `under`, `below`, `numbers`, `byPosition`, `find`, `number`, `count`) come from `HeatingValues`, so the dashboard and the metrics read the same numbers.

## Dependencies
### Internal
- `io.github.comdotlinux.stouch` (`ControllerSession`, `EditLock`, `LiveValues`, `HeatingValues`, `Weather`), `io.github.comdotlinux.Names`, `CloudflareAccessFilter` (the `lan` user and `Login`), `de.freaklamarsch.systarest.ScreenTexts`.

### External
- Vaadin 25.3 (Flow components, signals, Aura theme, `AuthenticationContext`), the `vaadin-i18n` translation files, Open-Meteo attribution link (CC BY 4.0).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
