package io.github.comdotlinux.stouch.ui;

import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.page.ColorScheme;
import com.vaadin.flow.component.progressbar.ProgressBar;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.i18n.LocaleChangeEvent;
import com.vaadin.flow.i18n.LocaleChangeObserver;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.local.ValueSignal;
import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.spring.security.AuthenticationContext;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.Key;
import io.github.comdotlinux.CloudflareAccessFilter;
import io.github.comdotlinux.CloudflareAccessFilter.Login;
import io.github.comdotlinux.Names;
import io.github.comdotlinux.People;
import io.github.comdotlinux.stouch.ControllerSession;
import io.github.comdotlinux.stouch.LiveValues;
import io.github.comdotlinux.stouch.ControllerSession.Phase;
import io.github.comdotlinux.stouch.ControllerSession.Status;
import io.github.comdotlinux.stouch.ControllerSession.Stop;
import io.github.comdotlinux.stouch.EditLock;
import io.github.comdotlinux.stouch.Weather;
import jakarta.annotation.security.PermitAll;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.JsonNode;

/**
 * The heating's values, live for everyone, and for admins the admin area in their place: the controller's own screen
 * and the {@link Users}. Only the edit-lock holder's taps reach the controller, and only admins can hold the lock:
 * Cloudflare viewers are sent to the admin sign-in page {@code /admin} for the area, the home LAN only views.
 */
@Route(value = "", autoLayout = false)
@PermitAll
@PageTitle("Heizung")
public class ScreenView extends VerticalLayout implements LocaleChangeObserver, BeforeEnterObserver {

    // tap position in the controller's 320x240 coordinates, whatever size the screen is drawn at
    private static final String TAP_X = "Math.min(319, Math.max(0, Math.floor("
            + "(event.clientX - element.getBoundingClientRect().left) * 320 / element.getBoundingClientRect().width)))";
    private static final String TAP_Y = "Math.min(239, Math.max(0, Math.floor("
            + "(event.clientY - element.getBoundingClientRect().top) * 240 / element.getBoundingClientRect().height)))";
    /** Which install hint fits this browser: installed, ios, android, desktop (Chromium), mac (Safari), or "". */
    private static final String PLATFORM = """
            const ua = navigator.userAgent;
            const platform = matchMedia('(display-mode: standalone)').matches || navigator.standalone ? 'installed'
                : /iPhone|iPad|iPod/.test(ua) || (/Macintosh/.test(ua) && navigator.maxTouchPoints > 1) ? 'ios'
                : /Android/.test(ua) ? 'android'
                : /Chrome\\/|Edg\\//.test(ua) ? 'desktop'
                : /Macintosh/.test(ua) && /Safari\\//.test(ua) ? 'mac'
                : '';
            """;
    /** What Read now or Admin area asked for when it sent a viewer to the admin login. */
    enum Wish { READ, ADMIN }
    /** The wish and when it was made; back as admin, the page does it without a second click. */
    record AfterLogin(Wish wish, Instant asked) implements Serializable {
    }
    /** Holds an {@link AfterLogin} while a viewer is away at the admin login. */
    static final String AFTER_LOGIN = ScreenView.class.getName() + ".afterLogin";
    /** Set when Cloudflare refused this browser's admin login: Read now and Admin area stay disabled for the session. */
    static final String ADMIN_REFUSED = ScreenView.class.getName() + ".adminRefused";
    /** Longer than any admin login takes; an older wish is dropped rather than acting by surprise. */
    private static final Duration LOGIN_WAIT = Duration.ofMinutes(5);

    // not "log": build() has a button of that name. Evidence for who took or released control and why (2026-12-12)
    private static final Logger LOG = LoggerFactory.getLogger(ScreenView.class);

    /** This tab's edit-lock token. Stays on the server. */
    private final String me = UUID.randomUUID().toString();
    private final ControllerSession session;
    private final EditLock lock;
    private final Signal<Weather.Now> weather;
    /** Who opened the page, from CloudflareAccessFilter; the edit lock checks again on every click. */
    private final boolean admin;
    private final boolean lan;
    private final Names names;
    private final People people;
    /** The admin area is shown instead of the values. A tab holds the lock only while it is open. */
    private final ValueSignal<Boolean> areaOpen = new ValueSignal<>(false);
    /** The open admin area; null while closed, so a viewer's page never has one. */
    private TabSheet area;
    /** The area's selected tab, kept for a rebuild in the other language. */
    private int areaTab;
    /**
     * When the admin login ends, and the area with it; null before the area opened. {@link Instant#EPOCH} once the Worker
     * refused someone this app still counts as admin: then the button leads to the admin sign-in.
     */
    private Instant adminUntil;
    /** The Users tab once it was selected, with everything about people; a rebuild keeps it. */
    private Users users;
    /** The email of someone logged in through Cloudflare; null for the LAN and dev. Only ever their own. */
    private final String email;
    /** The name to greet them with: from KV, else from the login provider, else the email before the @. */
    private String name;
    /** Neither KV nor the login provider has a name: ask once, unless this browser was asked before. */
    private boolean askName;
    private Span hello;
    private Dialog nameDialog;
    private boolean dark;
    private Dialog logDialog;
    /** The current build's theme button; the stored scheme arrives after the first build. */
    private Button theme;
    /** Set while the "not an admin yet" note is to be shown, after Cloudflare refused an admin login. */
    private boolean adminDenied;
    private Dialog deniedDialog;
    /** From {@link #PLATFORM}; the install button and hint show only where installing works. */
    private String platform = "";
    private Button install;
    private Dialog installDialog;

    ScreenView(ControllerSession session, EditLock lock, Weather weather, AuthenticationContext auth, Names names,
            People people, TaskScheduler scheduler) {
        this.session = session;
        this.lock = lock;
        this.weather = weather.now();
        this.admin = auth.hasRole("ADMIN");
        this.lan = !admin && auth.getPrincipalName().filter(CloudflareAccessFilter.LAN_USER::equals).isPresent();
        this.names = names;
        this.people = people;
        var caller = SecurityContextHolder.getContext().getAuthentication();
        if (caller != null && caller.getDetails() instanceof Login login) {
            email = caller.getName();
            Names.Lookup stored = names.of(email);
            name = stored.name() != null ? stored.name() : login.providerName() != null ? login.providerName()
                    : email.substring(0, Math.max(email.indexOf('@'), 0));
            askName = names.enabled() && !stored.failed() && stored.name() == null && login.providerName() == null;
        } else {
            email = null;
        }
        addClassName("screen-view");
        setPadding(false);
        setSpacing(false);

        whenAttached(ui -> {
            var viewer = session.addViewer();
            var origin = origin(ui); // kept: the session is gone from the UI when the cleanup runs
            // Vaadin closes a page without heartbeats only while a request of its session runs; a closed tab sends
            // none, so its page stayed and grew with every push until the heap was full (docs/status.md, 2026-12-12)
            var check = scheduler.scheduleAtFixedRate(() -> ui.access(() -> {
                closeIfGone();
                closeEndedArea(Instant.now());
            }), Duration.ofMinutes(1));
            // the browser remembers language and theme; German and light until chosen otherwise
            getElement().executeJs(PLATFORM + "return [localStorage.getItem('systa.lang'), "
                    + "localStorage.getItem('systa.theme'), platform, localStorage.getItem('systa.name-asked')]")
                    .then(String[].class, stored -> {
                        dark = "dark".equals(stored[1]);
                        if (theme != null) {
                            theme.setIcon(themeIcon()); // the view was built before the stored scheme was known
                        }
                        ui.getPage().setColorScheme(dark ? ColorScheme.Value.DARK : ColorScheme.Value.LIGHT);
                        ui.setLocale("en".equals(stored[0]) ? Locale.ENGLISH : Locale.GERMAN);
                        installHint(stored[2]);
                        nameAsked(stored[3] != null);
                    });
            return () -> {
                check.cancel(false);
                viewer.remove();
                if (me.equals(lock.holder().peek())) {
                    LOG.info("Control release by the page closing, {}", origin);
                }
                lock.release(me); // a closed tab must not keep the lock until it expires
            };
        });
    }

    /**
     * Closes this page when Vaadin counts it inactive, three heartbeat intervals without one: no browser shows it any
     * more. Detaching it stops its effects and releases its lock as a closed tab does. Package-private for tests.
     */
    void closeIfGone() {
        UI ui = getUI().orElse(null);
        if (ui != null && !ui.getSession().getService().isUIActive(ui)) {
            LOG.info("Closing an inactive page, {}", origin(ui));
            ui.close();
            ui.getSession().removeUI(ui);
        }
    }

    /**
     * Closes an admin area nobody closed once the admin login has ended, with the people it shows. It runs outside a
     * request, where nobody is admin, so the time decides. Package-private for tests.
     */
    void closeEndedArea(Instant now) {
        if (isAttached() && areaOpen.peek() && !now.isBefore(adminUntil)) {
            adminRanOut();
        }
    }

    /** Cloudflare's admin app sends a refused admin login back here (its deny URL), so the viewer learns why. */
    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        // back from the admin login that Read now or Admin area started: do it without a second click
        VaadinSession browser = event.getUI().getSession();
        String wishSeen = "none";
        String age = "-";
        String decided = "nothing";
        if (browser.getAttribute(AFTER_LOGIN) instanceof AfterLogin(Wish wish, Instant asked)) {
            wishSeen = wish.name();
            age = String.valueOf(Duration.between(asked, Instant.now()).toSeconds());
            browser.setAttribute(AFTER_LOGIN, null); // only once, also when the login was refused
            if (admin && asked.isAfter(Instant.now().minus(LOGIN_WAIT))) {
                if (wish == Wish.READ) {
                    decided = "started a reading from the wish";
                    startReading();
                } else if (EditLock.callerIsAdmin()) {
                    decided = "opened the admin area from the wish"; // never takes control by itself
                    showArea(true);
                } else {
                    decided = "wish for the admin area: the admin login ran out";
                    adminRanOut();
                }
            } else {
                decided = "dropped the wish: " + (admin ? "older than " + LOGIN_WAIT.toMinutes() + " min" : "not admin");
            }
        }
        LOG.info("beforeEnter: wish={} age={}s admin={} adminNow={} decided={}, {}", wishSeen, age, admin,
                EditLock.callerIsAdmin(), decided, origin(event.getUI()));
        if (event.getLocation().getQueryParameters().getSingleParameter("admin").filter("denied"::equals).isPresent()) {
            adminDenied = true;
            browser.setAttribute(ADMIN_REFUSED, true); // see build
            event.getUI().getPage().getHistory().replaceState(null, ""); // a reload doesn't say it again
            if (isAttached()) {
                // the view is reused, so no localeChange follows: rebuilt here with both buttons disabled
                removeAll();
                build();
                if (deniedDialog == null) {
                    openAdminDenied();
                }
            }
        }
    }

    /** Called after navigation and on every language switch: the whole view is rebuilt in the new language. */
    @Override
    public void localeChange(LocaleChangeEvent event) {
        removeAll();
        build();
        if (deniedDialog != null) {
            deniedDialog.close();
            adminDenied = true; // still open: shown again below in the new language
        }
        if (adminDenied) {
            openAdminDenied();
        }
        if (nameDialog != null) {
            var old = nameDialog;
            nameDialog = null; // not an answer: asked again below in the new language
            old.close();
            openNameDialog();
        }
    }

    private void build() {
        Signal<String> holder = lock.holder();
        Signal<Boolean> editing = holder.map(me::equals);
        // from the moment a reading is due or asked for until it completes or stops
        Signal<Boolean> reading = session.phase().map(p -> p != Phase.IDLE);

        var status = new Span();
        status.addClassName("status");
        // "<state> – <detail>": the state first (Live, Idle, Error); while a reading is wanted the detail says where
        // it is (the last session event while it walks the menus); a busy or unreachable controller says so instead
        status.bindText(Signal.computed(() -> {
            Status s = session.status().get();
            Phase phase = session.phase().get();
            // busy while anybody has control (this tab too) or a reading runs; the colour says whose it is
            String state = getTranslation(s == Status.BUSY || s == Status.UNREACHABLE ? "status.short.error"
                    : holder.get() != null || phase != Phase.IDLE ? "status.short.busy" : "status.short.idle");
            String detail = switch (phase) {
                // 5 % steps: every viewer gets this text pushed, the exact percent changed ~2x a second on the Pi Zero
                case LOADING -> getTranslation("reading.loading", Math.max(0, session.upload().get()) / 5 * 5);
                case READING -> {
                    List<String> events = session.events().get();
                    // event lines are "HH:mm:ss text" (or "HH:mm text"): drop the time
                    yield events.isEmpty() ? getTranslation("reading.reading")
                            : events.getLast().substring(events.getLast().indexOf(' ') + 1);
                }
                case CONNECTING -> getTranslation(
                        "status." + (s == Status.BUSY || s == Status.UNREACHABLE ? s : Status.CONNECTING));
                case IDLE -> {
                    long wait = session.readsIn().get();
                    List<String> events = session.events().get();
                    // a failed reading is repeated soon: the newest log line says so, then the new reading's lines follow
                    yield wait >= 0 ? getTranslation("reading.in", wait / 60 + "m " + String.format("%02d", wait % 60) + "s")
                            : session.retryPending().get() && !events.isEmpty()
                                    ? events.getLast().substring(events.getLast().indexOf(' ') + 1)
                                    : s == Status.CONNECTED ? null : getTranslation("status." + s);
                }
            };
            return detail == null ? state : state + " – " + detail;
        }));
        status.getElement().getClassList().bind("live", session.status().map(s -> s == Status.CONNECTED));
        status.getElement().getClassList().bind("warn",
                session.status().map(s -> s == Status.BUSY || s == Status.UNREACHABLE));

        // the controller's own date, clock and temperatures, in the top card; the dashboard fills them from the same reading
        var facts = new Div();
        facts.addClassName("facts");
        // the values read by the server's menu tour while nobody has control
        var values = new Dashboard(session.values(), session.meters(), facts, weather, session.readingSince(),
                session.live());
        // while a reading is wanted screen readers hear it, the screen shows arrows round the icons
        var readingNote = new Div(new Span(getTranslation("tour.reading")));
        readingNote.addClassName("reading");
        readingNote.getElement().setAttribute("role", "status");
        readingNote.bindVisible(reading);
        var valuesBox = new Div(values, readingNote);
        valuesBox.addClassName("values");
        valuesBox.getElement().getClassList().bind("busy", reading);

        // the same interval drives the tour, so this line can't drift from what the server does
        var lastRead = new Span();
        lastRead.addClassName("last-read");
        lastRead.bindText(session.lastTour());
        var lastLabel = new Span(getTranslation("tour.last"));
        var ago = new Span();
        ago.addClassName("ago");
        ago.bindText(session.minutesSinceRead().map(this::ago));
        var last = new Span(lastLabel, lastRead, ago);
        last.bindVisible(session.lastTour().map(t -> !t.isEmpty()));
        // the numbers the controller streams every minute (LiveValues), while they are fresh
        var live = new Span();
        live.addClassName("live-at");
        live.bindText(session.live().map(l -> l == null ? ""
                : getTranslation("live.at", DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
                        .format(l.at()))));
        live.bindVisible(session.live().map(Objects::nonNull));
        live.setTitle(getTranslation("live.tip"));
        // what the dashboard's asterisks mean: only shown while there are live values to set them apart from
        var menuNote = new Span(getTranslation("menu.note"));
        menuNote.addClassName("menu-note");
        menuNote.bindVisible(session.live().map(LiveValues::fresh));
        String every = getTranslation("tour.every", every(session.tourEvery()));
        var everyText = new Span();
        everyText.addClassName("every");
        // the details are for the desktop: a phone has no hover
        everyText.setTitle(getTranslation("tour.details", every(session.tourEvery()), span(session.readDelay()),
                span(session.liveStaleFor())));
        everyText.bindText(session.live().map(l -> LiveValues.fresh(l) ? getTranslation("live.every") + " " + every : every));
        var tourInfo = new Span(everyText, last, live, menuNote);
        tourInfo.addClassName("tour-info");

        var lang = new Button(getLocale().getLanguage().equals("en") ? "DE" : "EN", e -> {
            String next = getLocale().getLanguage().equals("en") ? "de" : "en";
            getElement().executeJs("localStorage.setItem('systa.lang', $0)", next);
            UI.getCurrent().setLocale(Locale.of(next));
        });
        lang.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        lang.setAriaLabel(getTranslation("header.language"));
        lang.setTooltipText(getTranslation("header.language"));

        theme = new Button(themeIcon());
        var themeButton = theme; // the field is replaced when the view is rebuilt
        theme.addClickListener(e -> {
            dark = !dark;
            getElement().executeJs("localStorage.setItem('systa.theme', $0)", dark ? "dark" : "light");
            UI.getCurrent().getPage().setColorScheme(dark ? ColorScheme.Value.DARK : ColorScheme.Value.LIGHT);
            themeButton.setIcon(themeIcon());
        });
        theme.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        theme.setAriaLabel(getTranslation("header.theme"));
        theme.setTooltipText(getTranslation("header.theme"));

        // Read now and Admin area show for everyone; the home LAN can't log in, and a refused admin login stays
        // refused for this session: then both are disabled and their tooltip says why
        boolean refused = !admin && VaadinSession.getCurrent().getAttribute(ADMIN_REFUSED) != null;
        String blocked = lan ? getTranslation("lock.lan") : refused ? getTranslation("lock.admins-only") : null;

        var readNow = new Button(VaadinIcon.REFRESH.create(), e -> {
            if (EditLock.callerIsAdmin()) {
                startReading();
            } else {
                goToAdminLogin(Wish.READ);
            }
        });
        readNow.addClassName("read-now");
        readNow.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        readNow.setAriaLabel(getTranslation("header.read-now"));
        // accessibleDisabledButtons shows the tooltip on the disabled button too
        // none while someone has control: the button is off and the status text says why
        Signal.effect(readNow, () -> readNow.setTooltipText(reading.get() ? getTranslation("reading.busy")
                : blocked != null ? blocked
                : holder.get() != null ? null : getTranslation("header.read-now")));
        readNow.bindEnabled(Signal.computed(() -> holder.get() == null && !reading.get() && blocked == null));
        readNow.getElement().getClassList().bind("busy", reading);

        var log = new Button(VaadinIcon.LIST.create(), e -> openLog());
        log.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        log.setAriaLabel(getTranslation("header.log"));
        log.setTooltipText(getTranslation("header.log"));

        // the lock is taken in the area, never by opening it; it stays usable while someone else has control
        var areaToggle = new Button(areaOpen.map(open -> getTranslation(open ? "admin.close" : "admin.open")));
        areaToggle.addClickListener(event -> {
            if (areaOpen.peek()) {
                showArea(false);
            } else if (EditLock.callerIsAdmin() && !Instant.EPOCH.equals(adminUntil)) {
                showArea(true);
            } else {
                goToAdminLogin(Wish.ADMIN);
            }
        });
        areaToggle.addClassName("admin-area-toggle");
        areaToggle.bindThemeVariant(ButtonVariant.PRIMARY, areaOpen.map(open -> !open));
        areaToggle.setEnabled(blocked == null);
        areaToggle.setTooltipText(blocked != null ? blocked : admin ? null : getTranslation("lock.admin-tip"));
        // why Read now is off while a person has control; the open area says it itself
        var otherNote = new Span(getTranslation("lock.other"));
        otherNote.addClassName("other-note");
        otherNote.bindVisible(Signal.computed(() -> !areaOpen.get() && someoneElse(holder.get())));
        var lanNote = new Span(getTranslation("lock.lan"));
        lanNote.addClassName("lan-note");
        lanNote.setVisible(lan);

        valuesBox.bindVisible(areaOpen.map(open -> !open));
        // what idle means for the official app, shown next to the idle status
        var appNote = new Span(getTranslation("status.app-note"));
        appNote.addClassName("app-note");
        appNote.bindVisible(session.status().map(s -> s == Status.DISCONNECTED));

        // line 1: the note follows the idle status on the same line, no footnote marker needed
        var statusRow = new Div(status, appNote);
        statusRow.addClassName("status-row");
        hello = null;
        if (name != null && !name.isEmpty()) {
            hello = new Span(getTranslation("header.hello", name)); // text, never HTML: the name is untrusted
            hello.addClassName("hello");
            statusRow.add(hello); // last, pushed to the right end of the line by its CSS
        }
        // the way into the admin area, at the end of line 2
        var control = new Div(otherNote, areaToggle, lanNote);
        control.addClassName("control");
        install = new Button(VaadinIcon.DOWNLOAD_ALT.create(), e -> openInstallHint());
        install.addClassName("install");
        install.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        install.setAriaLabel(getTranslation("header.install"));
        install.setTooltipText(getTranslation("header.install"));
        install.setVisible(installable());

        var switches = new Div(install, log, lang, theme);
        switches.addClassName("switches");
        if (email != null) { // the home LAN and the dev user have no login to end
            var logout = new Button(VaadinIcon.SIGN_OUT.create(), e -> logOut());
            logout.addClassName("logout");
            logout.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
            logout.setAriaLabel(getTranslation("header.logout"));
            logout.setTooltipText(getTranslation("header.logout"));
            switches.add(logout);
        }
        // line 2: the controller with Read now and its own facts; control and switches pushed to the end
        var controllerRow = new Div(new H3(VaadinIcon.TABLET.create(), new Span(getTranslation("card.controller"))),
                readNow, facts, control, switches);
        controllerRow.addClassName("controller-row");
        // one card for everything around the values; line 3 says how often they are read and when they last were
        var bar = new Div(statusRow, controllerRow, tourInfo);
        bar.addClassName("bar");
        bar.getElement().getClassList().bind("live", session.status().map(st -> st == Status.CONNECTED));
        bar.getElement().getClassList().bind("warn",
                session.status().map(st -> st == Status.BUSY || st == Status.UNREACHABLE));
        // the colour: blue idle, green this tab has control, red someone else (a reading by the app itself is not a person)
        bar.getElement().getClassList().bind("mine", editing);
        bar.getElement().getClassList().bind("other", holder.map(this::someoneElse));
        var header = new Div(bar);
        header.addClassName("header");

        // a reading that stops: every page open at that moment says so once, a page opened or rebuilt later doesn't
        Stop seen = session.stopped().peek();
        Signal.effect(bar, () -> {
            Stop stop = session.stopped().get();
            if (stop != null && !stop.equals(seen)) {
                readingStopped(stop);
            }
        });

        add(header, valuesBox);
        if (areaOpen.peek()) {
            addArea();
        }
    }

    /** A person in another tab has control; a reading by the app itself is not a person. */
    private boolean someoneElse(String holder) {
        return holder != null && !me.equals(holder) && !ControllerSession.TOUR.equals(holder);
    }

    /** Shows the admin area instead of the values, or the values again. Closing it frees this tab's lock. */
    private void showArea(boolean open) {
        if (open == areaOpen.peek()) {
            return;
        }
        areaOpen.set(open);
        if (!open) {
            releaseControl("closing the admin area");
            areaTab = 0;
            remove(area); // with the people it showed
            area = null;
            users = null;
            return;
        }
        readAdminUntil();
        if (getComponentCount() > 0) { // else build() adds it: the wish opens it before the page is built
            addArea();
        }
    }

    private void releaseControl(String by) {
        if (me.equals(lock.holder().peek())) {
            LOG.info("Control release by {}, {}", by, origin(UI.getCurrent()));
        }
        lock.release(me);
    }

    private void logOut() {
        releaseControl("the logout");
        showArea(false); // the people it showed must not stay on a page that never reaches the sign-in page
        UI ui = UI.getCurrent();
        LOG.info("Log out, {}", origin(ui));
        // the browser builds the address: the app doesn't know its public host name and trusts no forwarded header
        ui.getPage().executeJs("location.assign('/cdn-cgi/access/logout?returnTo='"
                + " + encodeURIComponent(location.origin + '/anmelden'))");
        // the admin login ends with this click, the session at the sign-in page (SignInPage): invalidating it here tells
        // the page "session expired", and its reload can cancel the way to Cloudflare without beforeunload (iPhones)
        ui.getSession().getSession().removeAttribute(CloudflareAccessFilter.ELEVATION);
    }

    private void readAdminUntil() {
        adminUntil = people.adminUntil().orElseGet(Instant::now);
    }

    /** The admin login ran out, or the account is no longer admin: nothing of the area stays on the page. */
    private void adminRanOut() {
        // long enough to read: nothing else says why the area is gone
        Notification.show(getTranslation("admin.ran-out"), 8000, Notification.Position.BOTTOM_START);
        showArea(false);
    }

    /**
     * {@link People} refused: if the admin login still runs here, the account was demoted. The page remembers that, or
     * the area would open and close again at every click until the login ends.
     */
    private void adminRefused() {
        if (people.adminUntil().filter(Instant.now()::isBefore).isPresent()) {
            adminUntil = Instant.EPOCH;
        }
        adminRanOut();
    }

    private void addArea() {
        area = new TabSheet();
        area.addClassName("admin-area");
        area.setWidthFull();
        area.add(getTranslation("admin.controller"), controllerTab());
        var usersTab = new Div();
        area.add(getTranslation("admin.users"), usersTab);
        area.addSelectedChangeListener(event -> {
            areaTab = event.getSource().getSelectedIndex();
            if (areaTab == 0) {
                return;
            }
            releaseControl("selecting the Users tab"); // control or user management, never both
            if (!EditLock.callerIsAdmin()) {
                adminRanOut();
            } else if (usersTab.getComponentCount() == 0) {
                if (users == null) {
                    var opened = new Users(people, this::adminRefused, this::readAdminUntil);
                    users = opened;
                    usersTab.add(opened);
                    opened.load(); // can close the area again
                } else {
                    users.rebuild();
                    usersTab.add(users);
                }
            }
        });
        add(area);
        area.setSelectedIndex(areaTab);
    }

    /** The controller's own screen, and under it the button that takes or releases control. */
    private Div controllerTab() {
        Signal<String> holder = lock.holder();
        Signal<Boolean> editing = holder.map(me::equals);
        // only the lock holder sees the live screen: everyone else gets no push per screen change (a font upload
        // changes it many times a second, and pushing that PNG to every viewer starved the Pi of threads)
        Signal<String> liveScreen = Signal.computed(() -> editing.get() ? session.screen().get() : "");
        Signal<String> liveTexts = Signal.computed(() -> editing.get() ? session.texts().get() : "");
        Signal<Integer> upload = Signal.computed(() -> editing.get() ? session.upload().get() : -1);
        // the controller's own 320x240 pixels; taps are sent as positions on them, no translation
        var screen = new Image();
        screen.setAlt(getTranslation("screen.alt"));
        screen.addClassName("screen");
        screen.getElement().bindProperty("src", liveScreen, null);
        screen.bindVisible(editing);
        screen.getElement().addEventListener("click", event -> {
            JsonNode tap = event.getEventData();
            tap(tap.path(TAP_X).asInt(-1), tap.path(TAP_Y).asInt(-1));
        }).addEventData(TAP_X).addEventData(TAP_Y);

        // no picture yet: a spinner while connecting, the real progress while the controller sends its fonts
        var spinner = new Span();
        spinner.addClassName("spinner");
        spinner.bindVisible(upload.map(p -> p < 0));
        var progress = new ProgressBar(0, 100);
        progress.bindVisible(upload.map(p -> p >= 0));
        progress.bindValue(upload.map(p -> (double) Math.max(0, p)));
        var waitingText = new Span();
        waitingText.bindText(upload.map(p -> p < 0 ? getTranslation("screen.waiting") : getTranslation("screen.loading", p)));
        var waiting = new Div(spinner, progress, waitingText, languageNote());
        waiting.addClassName("waiting");
        waiting.bindVisible(Signal.computed(() -> editing.get() && liveScreen.get().isEmpty()));

        // without control there is no screen, only who has it
        var idleText = new Span();
        idleText.bindText(holder.map(h -> getTranslation(h == null ? "lock.free"
                : ControllerSession.TOUR.equals(h) ? "lock.tour"
                : "lock.other")));
        var idle = new Div(VaadinIcon.TABLET.create(), idleText);
        idle.addClassNames("waiting", "idle");
        idle.bindVisible(editing.map(e -> !e));

        var frame = new Div(screen, waiting, idle);
        frame.addClassName("frame");
        frame.getElement().getClassList().bind("editing", editing);

        // the screen's texts in reading order: what screen readers get instead of the pixels
        var texts = new Div();
        texts.addClassName("texts");
        texts.bindText(liveTexts);
        var panes = new Div(frame, texts);
        panes.addClassName("panes");

        // shown while this tab has control: it operates the real heating
        var danger = new Div(VaadinIcon.WARNING.create(),
                new Div(new H2(getTranslation("danger.title")), new Paragraph(getTranslation("danger.text")),
                        languageNote()));
        danger.addClassName("danger");
        danger.getElement().setAttribute("role", "alert");
        danger.bindVisible(editing);

        // only says why the button is disabled; the note in the frame and the banner say the rest
        var lockInfo = new Span(getTranslation("lock.other"));
        lockInfo.addClassName("lock-info");
        lockInfo.bindVisible(holder.map(this::someoneElse));

        var toggle = new Button(editing.map(e -> getTranslation(e ? "lock.release" : "lock.take")));
        toggle.addClickListener(event -> {
            if (me.equals(holder.peek())) {
                LOG.info("Control release by the button, {}", origin(event.getSource().getUI().orElse(null)));
                lock.release(me);
            } else if (!EditLock.callerIsAdmin()) {
                adminRanOut();
            } else {
                boolean taken = lock.acquire(me);
                LOG.info("Control take by the button: {}, {}", taken ? "taken" : "someone else holds it",
                        origin(event.getSource().getUI().orElse(null)));
                if (!taken) {
                    Notification.show(getTranslation("notify.taken"));
                }
            }
        });
        toggle.addClassName("toggle");
        toggle.addThemeVariants(ButtonVariant.PRIMARY);
        toggle.bindEnabled(holder.map(h -> h == null || me.equals(h)));
        var operate = new Div(toggle, lockInfo);
        operate.addClassName("operate");

        var tab = new Div(danger, panes, operate);
        tab.addClassName("controller-tab");
        return tab;
    }

    /** "Reading stopped (step 15). The values from 16:26 stay.", without the parts it has no value for. */
    private void readingStopped(Stop stop) {
        String text = (stop.step() == null ? getTranslation("reading.stopped")
                : getTranslation("reading.stopped-at", stop.step()))
                + (stop.valuesFrom().isEmpty() ? "" : " " + getTranslation("reading.values-stay", stop.valuesFrom()));
        Notification.show(text, 8000, Notification.Position.BOTTOM_START).addThemeVariants(NotificationVariant.WARNING);
    }

    /** A tap on the screen image, at a position in the controller's 320x240 coordinates; package-private for tests. */
    void tap(int x, int y) {
        if (!session.tap(me, x, y)) {
            // a holder whose admin elevation ran out is refused like someone without the lock
            boolean holding = me.equals(lock.holder().peek()) && EditLock.callerIsAdmin();
            Notification.show(getTranslation(holding ? "notify.not-connected" : "notify.take-control"));
        }
    }

    /** Live list of the session's events, newest last, kept scrolled to the bottom. */
    private void openLog() {
        if (logDialog != null) {
            return; // already open: a second click doesn't stack another one
        }
        var text = new Div();
        text.addClassName("log-text");
        text.bindText(session.events().map(lines -> String.join("\n", lines)));
        // after each update the list sticks to its end
        text.getElement().executeJs("""
                const e = this;
                new MutationObserver(() => e.scrollTop = e.scrollHeight)
                        .observe(e, {childList: true, characterData: true, subtree: true});
                requestAnimationFrame(() => e.scrollTop = e.scrollHeight)""");
        var dialog = new Dialog(getTranslation("header.log"), text);
        dialog.addClassName("log-dialog");
        dialog.setModality(ModalityMode.MODELESS);
        dialog.setDraggable(true);
        dialog.setWidth("min(40rem, 94vw)");
        dialog.setHeight("60vh");
        dialog.getFooter().add(new Button(getTranslation("log.close"), e -> dialog.close()));
        dialog.addOpenedChangeListener(e -> {
            if (!e.isOpened()) {
                dialog.removeFromParent();
                logDialog = null;
            }
        });
        logDialog = dialog;
        dialog.open();
    }

    /**
     * The browser's platform arrived: show the install button where installing works. The hint opens only from that
     * button, never by itself. Package-private for tests, which have no browser to ask.
     */
    void installHint(String platform) {
        this.platform = platform == null ? "" : platform;
        if (install != null) {
            install.setVisible(installable());
        }
    }

    /** What the browser says on load: whether it was asked for a name before ("Later"). */
    void nameAsked(boolean asked) {
        if (askName && !asked && nameDialog == null) {
            openNameDialog();
        }
    }

    /** "What should we call you?": saves a name for the logged-in person's own email, or "Later" for this browser. */
    private void openNameDialog() {
        var field = new TextField(getTranslation("name.label"));
        field.setMaxLength(Names.MAX);
        field.setWidthFull();
        field.setPlaceholder(email.substring(0, Math.max(email.indexOf('@'), 0)));
        var dialog = hint("name-dialog", getTranslation("name.title"), getTranslation("name.text"));
        dialog.add(field);
        var save = new Button(getTranslation("name.save"), e -> {
            var valid = Names.valid(field.getValue());
            if (valid.isEmpty()) {
                field.setErrorMessage(getTranslation("name.invalid", Names.MAX));
                field.setInvalid(true);
            } else if (!names.save(email, valid.get())) { // the server's email, never one from the browser
                field.setErrorMessage(getTranslation("name.failed"));
                field.setInvalid(true);
            } else {
                name = valid.get();
                askName = false;
                if (hello != null) {
                    hello.setText(getTranslation("header.hello", name));
                }
                dialog.close();
            }
        });
        save.addThemeVariants(ButtonVariant.PRIMARY);
        save.addClickShortcut(Key.ENTER);
        var later = new Button(getTranslation("name.later"), e -> dialog.close());
        dialog.getFooter().add(later, save);
        dialog.addDialogCloseActionListener(e -> dialog.close()); // Esc counts as Later
        dialog.addOpenedChangeListener(e -> {
            if (!e.isOpened() && nameDialog == dialog) {
                nameDialog = null;
                if (askName) { // closed without a saved name: don't ask this browser again
                    askName = false;
                    getElement().executeJs("localStorage.setItem('systa.name-asked', '1')");
                }
            }
        });
        nameDialog = dialog;
        dialog.open();
        field.focus();
    }

    private boolean installable() {
        return !platform.isEmpty() && !platform.equals("installed");
    }

    /** How to install on this platform; Chromium browsers also get their own install prompt behind one button. */
    private void openInstallHint() {
        if (installDialog != null) {
            return;
        }
        var dialog = hint("install-dialog", getTranslation("install.title"), getTranslation("install." + platform));
        var now = new Button(getTranslation("install.now"), e -> dialog.close());
        now.addThemeVariants(ButtonVariant.PRIMARY);
        now.setVisible(false);
        // the prompt needs the click itself (user activation), so it is called in the browser, not after a round trip
        now.getElement().executeJs(
                "this.addEventListener('click', () => window.systaInstall && window.systaInstall.prompt())");
        // Application keeps Chromium's beforeinstallprompt event; without it (iOS, Safari, installed) only the text helps
        getElement().executeJs("return !!window.systaInstall").then(Boolean.class, now::setVisible);
        dialog.getFooter().add(now, new Button(getTranslation("install.close"), e -> dialog.close()));
        dialog.addOpenedChangeListener(e -> {
            if (!e.isOpened()) {
                installDialog = null;
            }
        });
        installDialog = dialog;
        dialog.open();
    }

    /** Short session hash and UI id for the log, never the session id itself; "none" where there is none. */
    private static String origin(UI ui) {
        if (ui == null || ui.getSession() == null) {
            return "session=none ui=none";
        }
        var http = ui.getSession().getSession();
        return "session=" + CloudflareAccessFilter.shortId(http == null ? null : http.getId()) + " ui=" + ui.getUIId();
    }

    /** Starts a reading now; says so when one is running or someone has control. */
    private void startReading() {
        if (!session.readNow()) {
            Notification.show(getTranslation("notify.read-busy"));
        }
    }

    /**
     * Straight to the admin sign-in page, which says what it is for and has its own Cancel; its buttons log in on
     * /elevate/*, which sends the browser back elevated.
     */
    private void goToAdminLogin(Wish wish) {
        LOG.info("Sent to the admin sign-in for {} (not admin), {}", wish, origin(UI.getCurrent()));
        VaadinSession.getCurrent().setAttribute(AFTER_LOGIN, new AfterLogin(wish, Instant.now())); // see beforeEnter
        UI.getCurrent().getPage().setLocation("/admin");
    }

    /** After a refused admin login: this account only views until the admin promotes it. */
    private void openAdminDenied() {
        var dialog = hint("denied-dialog", getTranslation("admin-denied.title"), getTranslation("admin-denied.text"));
        dialog.getFooter().add(new Button(getTranslation("install.close"), e -> dialog.close()));
        dialog.addOpenedChangeListener(e -> {
            if (!e.isOpened()) {
                adminDenied = false;
                deniedDialog = null;
            }
        });
        deniedDialog = dialog;
        dialog.open();
    }

    /** A short note with a title and one paragraph, removed from the page when closed; buttons go in its footer. */
    static Dialog hint(String className, String title, String text) {
        var dialog = new Dialog(title, new Paragraph(text));
        dialog.addClassName(className);
        dialog.setWidth("min(26rem, 94vw)");
        dialog.addOpenedChangeListener(e -> {
            if (!e.isOpened()) {
                dialog.removeFromParent();
            }
        });
        return dialog;
    }

    /** "(38 minutes ago)", "(1 hour 30 minutes ago)"; empty before the first reading. */
    private String ago(long minutes) {
        return minutes < 0 ? ""
                : minutes == 0 ? getTranslation("tour.ago-now")
                : minutes < 60 ? getTranslation("tour.ago-minutes", minutes)
                : getTranslation("tour.ago-hours", minutes / 60, minutes % 60);
    }

    /** The icon shows the scheme a click switches to. */
    private SvgIcon themeIcon() {
        return new SvgIcon(dark ? "images/sun.svg" : "images/moon.svg");
    }

    /** "3 hours", "1 hour" or "45 minutes" */
    /** "every hour", "every 2 hours": the singular needs its own words in both languages ("jede Stunde"). */
    private String every(Duration d) {
        return d.toMinutes() % 60 == 0 ? getTranslation("every.hours", d.toHours())
                : getTranslation("every.minutes", d.toMinutes());
    }

    private String span(Duration d) {
        return d.toMinutes() % 60 == 0 ? getTranslation("duration.hours", d.toHours())
                : getTranslation("duration.minutes", d.toMinutes());
    }


    /** The readings find their screens by English titles: whoever operates must not switch the controller's language. */
    private Span languageNote() {
        var note = new Span(getTranslation("danger.language"));
        note.addClassName("language-note");
        return note;
    }
}
