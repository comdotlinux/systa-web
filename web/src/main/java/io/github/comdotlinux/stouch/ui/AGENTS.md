<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# ui

## Purpose
The Vaadin page, phone first, route `""` with no layout. It shows a dashboard of cards and gauges built from the menu readings and live values, and for the edit-lock holder only, the live controller screen whose clicks become taps. German is the default language, English the second; every viewer gets updates over `@Push` through shared signals.

## Key Files
| File | Description |
|------|-------------|
| `ScreenView.java` | `@Route("")`, `@PermitAll`, `@PageTitle("Heizung")`. The top card (status with dot and word Busy / Idle / Error, last read, Read now, Take control, log dialog, language and theme switches kept in localStorage `systa.lang` / `systa.theme`), the greeting from `Names` (first-visit name dialog, `systa.name-asked`), install hint, notifications for stopped readings. Binds to `ControllerSession` and `EditLock` signals. Only the lock holder is sent the live screen and its texts. Viewers who are not admin are sent to `/admin` for Take control and Read now (`Wish`); the home LAN only views. Never trusts the page: the edit lock checks the caller on every click |
| `Dashboard.java` | Package-private `Div` that turns the tour's screens, the live values, the boiler meter history and the weather into cards, gauges, timelines and fault badges. Values are found by label position in the screen texts, so the controller must be set to English; `labelsMissing` drives the banner that asks for it. A value is left out rather than guessed. Live values replace a screen's value while they are newer; values that come only from the menus carry a "*" on their key while live values are fresh (UI-only suffix markers `MENU` and `LIVE`, stripped by `shown`). `Dashboard.word` and `localized` map controller words to the UI language |

## For AI Agents
### Working In This Directory
- Every UI string goes into all three files `src/main/resources/vaadin-i18n/translations.properties` (German, default), `translations_de.properties`, `translations_en.properties`; the page rebuilds on `localeChange`.
- Styles live in `src/main/resources/META-INF/resources/styles.css`; icon animations stay off under `prefers-reduced-motion`.
- Never send the live screen, its texts or the holder identity to a viewer who is not the lock holder. The holder token stays on the server; views only learn "you / someone else / nobody".
- A new button that causes a tap or a connect needs the admin check in the lock or session (`EditLock.acquire`, `ControllerSession.readNow`), not only a hidden button. Every tap changes the real heating: ask before sending one.
- Read signals with effects or `bind*`; a change from another thread needs `@Push` (already on).
- Dashboard parsing depends on the controller's English labels: a new card needs the label text recorded from the real screens, and a fallback that omits the value when the label is missing.
- New files: `// SPDX-License-Identifier: GPL-3.0-or-later`.

### Testing Requirements
- Browserless UI tests (Vaadin 25.3 contexts API) in `src/test/java/io/github/comdotlinux/stouch/ui/` (see its `AGENTS.md`): `ScreenViewTest`, `DashboardCardsTest`, `DashboardTest`, `BrowserlessStoryTest`, `WhoMayOperateTest`, with page object `HeatingPage` and `FakeController` (signals behind a `@MockitoBean ControllerSession`, so no test reaches the controller). Run `./gradlew test` from `web/`, 0 failures.
- Check light and dark, desktop and phone layout in the browser when the look changes.

### Common Patterns
- `Signal.computed(...)`, `.map(...)`, `Signal.effect(...)` and `bindText` / `bindEnabled` connect the view to the session's shared signals.
- Parsing helpers (`beside`, `under`) are shared with `HeatingValues` so the dashboard and the metrics read the same numbers.

## Dependencies
### Internal
- `io.github.comdotlinux.stouch` (`ControllerSession`, `EditLock`, `LiveValues`, `HeatingValues`, `Weather`), `io.github.comdotlinux.Names`, `CloudflareAccessFilter` (the `lan` user and `Login`), `de.freaklamarsch.systarest.ScreenTexts`.

### External
- Vaadin 25.3 (Flow components, signals, Aura theme, `AuthenticationContext`), the `vaadin-i18n` translation files, Open-Meteo attribution link (CC BY 4.0).

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
