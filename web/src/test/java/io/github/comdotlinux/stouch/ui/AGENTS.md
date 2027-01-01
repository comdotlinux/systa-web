<!-- Parent: ../AGENTS.md -->
<!-- Generated: 2026-12-11 | Updated: 2026-12-11 -->

# ui

## Purpose
Browserless UI tests (Vaadin 25.3 contexts API, no browser, no server) of the heating page `ScreenView` and the `Dashboard` that builds its cards. The stories read like use cases: what a resident sees and does. The controller is a `FakeController` behind a mocked `ControllerSession`.

## Key Files
| File | Description |
|------|-------------|
| `BrowserlessStoryTest.java` | Abstract base, `@SpringBootTest` with `TreeOnFailureExtension`. Real `EditLock` (a singleton: a lock left over is released before each test); `@MockitoBean` for `ControllerSession`, `Weather`, `LiveValues` and `Names`. People: `resident()` (elevated admin), `viewer()` (Cloudflare login, not elevated), `lanViewer()`, `named(...)` (with a provider name). `Resident` actions: takes or releases control, reads now, taps the screen, switches language or theme, opens the log, `looksAgain()`, `looksAgainUntil(condition)` |
| `HeatingPage.java` | Page object for `ScreenView`: returns what a resident sees (texts, status, badges, read times, gauges, asterisks, warnings), never components. The only place that knows the component tree. Also checks the gauges' and asterisks' screen reader texts and the weather link |
| `FakeController.java` | The session's signals as `SharedValueSignal`s and a `SharedListSignal` of screens, wired into the session mock by `wireInto`; `readNow()` and `tap()` return true until a test says otherwise |
| `ScreenViewTest.java` | 71 tests: the session is a mock, greeting and the name dialog, status words and bar colours, controller facts, last read and countdown, Read now, reading progress for every viewer, stop warnings, taking and releasing control, live screen only for the holder, taps, language, theme, log dialog, install hint |
| `DashboardCardsTest.java` | 31 tests, a story subclass with recorded screens: card read times and arrows during a reading, boiler meter and starts, live values over menu values and the asterisks, tank pages, number formats, weather on the Solar card, fault badges, the English labels notice |
| `LogOutTest.java` | The log-out icon: only for a Cloudflare login, in both languages; a click frees control, closes the admin area, ends the admin login, sends the browser to Access logout and leaves the HTTP session valid |
| `DashboardTest.java` | No UI and no Spring: `HeatingValues` label pairing (`beside`, `under`, `below`, numbers), programs, labels missing, boiler hours and run per start, weather words and icons, starts per day and week, localized numbers. Its screens and `meter`/`every3h` helpers are reused by `DashboardCardsTest` |
| `WhoMayOperateTest.java` | Only elevated admins operate. Viewers are sent to `/admin` by Take control or Read now, and the wish is carried out once after the admin login (dropped after 5 min); a refused login shows a note and disables both buttons; the LAN only views; a viewer's tap never reaches the session |

## For AI Agents
### Working In This Directory
- Write a new story as a `BrowserlessStoryTest` subclass. Use `HeatingPage` and `Resident` words; add a page-object method before reaching into components from a test.
- A change visible on the page needs a test here: say what the resident sees, in the test name.
- Change the controller's state through `controller` (the `FakeController`) and let pages take it in with `looksAgain()`.

### Testing Requirements
- Never replace the session mock with the real `ControllerSession`: its worker would connect to the real heating controller. `ScreenViewTest` asserts the only session bean is the mock. `Weather`, `LiveValues` and `Names` stay mocked too.
- Another window's change reaches a page through an executor and can arrive late: use `looksAgainUntil(condition)`, which retries for up to 2 s. Use it only for those cross-window steps; elsewhere `looksAgain()` and plain assertions.
- The browserless context bean stays `@Lazy` (`BrowserlessContextConfiguration` in the parent test package). Eager, the Spring contexts of other test classes took the JVM-wide signal effects, and cross-window steps failed in some class orders.
- Done means the full build has 0 failures in any class order; never `@Disabled`.

### Common Patterns
- Test names are sentences with underscores, written as use cases.
- Recorded screen texts are inlined as `Screen` samples; no controller bitmaps, no fixture files.
- People use example addresses (`alice@example.com`, `bob@example.com`).
- On failure `TreeOnFailureExtension` prints the component tree.

## Dependencies
### Internal
- `ScreenView`, `Dashboard` in `web/src/main/java/io/github/comdotlinux/stouch/ui/`; `EditLock`, `HeatingValues`, `Weather` and the `ControllerSession` signals in `.../stouch/`.
- `CloudflareAccessFilter.Login`, `Names` from the main package; `BrowserlessContextConfiguration` from the parent test package.

### External
- Vaadin browserless (`SecuredBrowserlessApplicationContext`, `TreeOnFailureExtension`), Spring Boot test, Spring Security, Mockito, JUnit 5, AssertJ.

<!-- MANUAL: Any manually added notes below this line are preserved on regeneration -->
