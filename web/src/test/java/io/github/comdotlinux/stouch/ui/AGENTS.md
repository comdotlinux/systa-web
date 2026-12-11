<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# ui

## Purpose
Browserless UI tests (Vaadin 25.3 contexts API, no browser, no server) of the heating page `ScreenView` and the `Dashboard` that builds its cards. Tests read like the use case: what a resident sees and does. The controller is a fake behind a mocked `ControllerSession`.

## Key Files
| File | Description |
|------|-------------|
| `BrowserlessStoryTest.java` | Abstract base, `@SpringBootTest` with `TreeOnFailureExtension`. Real `EditLock`; `@MockitoBean` for `ControllerSession` and `Weather`; `Resident` helper (a person with a window, actions such as takes control, reads now, taps the screen, switches language) |
| `HeatingPage.java` | Page object for `ScreenView`: returns what a resident sees (texts, badges, read times, arrows), never components; the only place that knows the component tree |
| `FakeController.java` | The controller as the views see it: `SharedValueSignal`s (status, phase, screen, values, live, meters, ...) wired into the session mock by `wireInto`; taps and readings succeed unless a test says not |
| `ScreenViewTest.java` | What residents see and do on the page: greetings and names, status, control and reading flow, notifications, language and theme (about 70 tests) |
| `DashboardCardsTest.java` | Cards built from recorded screens: read times, arrows during a reading, boiler meter and starts, fault badges, menu marks |
| `DashboardTest.java` | `Dashboard` parsing without a UI: label and value pairing, programs, boiler hours, weather words, starts per day and week |
| `WhoMayOperateTest.java` | Only elevated admins operate; Cloudflare viewers go to the admin login, the home LAN only views |

## For AI Agents
### Working In This Directory
- Write a new story as a `BrowserlessStoryTest` subclass. Use `HeatingPage` and `Resident` words; add a page-object method before reaching into components from a test.
- A change visible on the page needs a test here: say what the resident sees, in the test name.

### Testing Requirements
- Never replace the session mock with the real `ControllerSession`: its worker would connect to the real heating controller. `Weather` stays a mock too. `LiveValues` stays mocked.
- Another window's change can arrive late: use `looksAgainUntil(condition)` (up to 2 s) and keep it to a few steps; prefer plain assertions.
- The browserless context bean is `@Lazy` (`BrowserlessContextConfiguration`). Do not make it eager: each Spring context that creates one takes the JVM-wide signal effects from the others.
- Done means the full build has 0 failures, also under random class order; never `@Disabled`.

### Common Patterns
- Test names are sentences with underscores, written as use cases.
- Recorded screen texts are inlined as samples; no controller bitmaps.
- On failure `TreeOnFailureExtension` prints the component tree.

## Dependencies
### Internal
- `ScreenView`, `Dashboard`, `EditLock` and the `ControllerSession` signals under `web/src/main/java/io/github/comdotlinux/stouch/`.
- `CloudflareAccessFilter.Login`, `Names` and `BrowserlessContextConfiguration` from the parent test package.

### External
- Vaadin browserless (`SecuredBrowserlessApplicationContext`), Spring Boot test, Mockito, JUnit 5.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
