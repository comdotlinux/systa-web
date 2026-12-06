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
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.page.ColorScheme;
import com.vaadin.flow.i18n.LocaleChangeEvent;
import com.vaadin.flow.i18n.LocaleChangeObserver;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.spring.security.AuthenticationContext;
import io.github.comdotlinux.CloudflareAccessFilter;
import io.github.comdotlinux.stouch.ControllerSession;
import io.github.comdotlinux.stouch.ControllerSession.Status;
import io.github.comdotlinux.stouch.EditLock;
import jakarta.annotation.security.PermitAll;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * The controller screen, live for everyone. Only the edit-lock holder's taps reach the controller, and only admins can
 * hold the lock: Cloudflare viewers are sent to {@code /elevate} for it, the home LAN only views.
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

    /** This tab's edit-lock token. Stays on the server. */
    private final String me = UUID.randomUUID().toString();
    private final ControllerSession session;
    private final EditLock lock;
    /** Who opened the page, from CloudflareAccessFilter; the edit lock checks again on every click. */
    private final boolean admin;
    private final boolean lan;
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

    ScreenView(ControllerSession session, EditLock lock, AuthenticationContext auth) {
        this.session = session;
        this.lock = lock;
        this.admin = auth.hasRole("ADMIN");
        this.lan = !admin && auth.getPrincipalName().filter(CloudflareAccessFilter.LAN_USER::equals).isPresent();
        addClassName("screen-view");
        setPadding(false);
        setSpacing(false);

        whenAttached(ui -> {
            Registration viewer = session.addViewer();
            // the browser remembers language, theme and whether the install hint was shown; German and light until
            // chosen otherwise
            getElement().executeJs(PLATFORM + "return [localStorage.getItem('systa.lang'), "
                    + "localStorage.getItem('systa.theme'), localStorage.getItem('systa.install'), platform]")
                    .then(String[].class, stored -> {
                        dark = "dark".equals(stored[1]);
                        if (theme != null) {
                            theme.setIcon(themeIcon()); // the view was built before the stored scheme was known
                        }
                        ui.getPage().setColorScheme(dark ? ColorScheme.Value.DARK : ColorScheme.Value.LIGHT);
                        ui.setLocale("en".equals(stored[0]) ? Locale.ENGLISH : Locale.GERMAN);
                        installHint(stored[3], stored[2] != null);
                    });
            return () -> {
                viewer.remove();
                lock.release(me); // a closed tab must not keep the lock until it expires
            };
        });
    }

    /** Cloudflare's admin app sends a refused admin login back here (its deny URL), so the viewer learns why. */
    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        if (event.getLocation().getQueryParameters().getSingleParameter("admin").filter("denied"::equals).isPresent()) {
            adminDenied = true;
            event.getUI().getPage().getHistory().replaceState(null, ""); // a reload doesn't say it again
            if (isAttached() && deniedDialog == null) {
                openAdminDenied(); // the view is reused, so no localeChange follows to open it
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
    }

    private void build() {
        Signal<String> holder = lock.holder();
        Signal<Boolean> editing = holder.map(me::equals);
        // only the lock holder sees the live screen: everyone else gets no push per screen change (a font upload
        // changes it many times a second, and pushing that PNG to every viewer starved the Pi of threads)
        Signal<String> liveScreen = Signal.computed(() -> editing.get() ? session.screen().get() : "");
        Signal<String> liveTexts = Signal.computed(() -> editing.get() ? session.texts().get() : "");

        var status = new Span();
        status.addClassName("status");
        status.bindText(session.status().map(s -> getTranslation("status." + s)));
        status.getElement().getClassList().bind("live", session.status().map(s -> s == Status.CONNECTED));
        status.getElement().getClassList().bind("warn",
                session.status().map(s -> s == Status.BUSY || s == Status.UNREACHABLE));

        // the controller's own 320x240 pixels; taps are sent as positions on them, no translation
        var screen = new Image();
        screen.setAlt(getTranslation("screen.alt"));
        screen.addClassName("screen");
        screen.getElement().bindProperty("src", liveScreen, null);
        screen.getElement().addEventListener("click", event -> {
            JsonNode tap = event.getEventData();
            tap(tap.path(TAP_X).asInt(-1), tap.path(TAP_Y).asInt(-1));
        }).addEventData(TAP_X).addEventData(TAP_Y);

        var waiting = new Span(getTranslation("screen.waiting"));
        waiting.addClassName("waiting");
        waiting.bindVisible(liveScreen.map(String::isEmpty));

        var frame = new Div(screen, waiting);
        frame.addClassName("frame");
        frame.getElement().getClassList().bind("editing", editing);

        // the screen's texts in reading order: what screen readers get instead of the pixels
        var texts = new Div();
        texts.addClassName("texts");
        texts.bindText(liveTexts);

        // the values read by the server's menu tour while nobody has control
        var values = new Dashboard(session.values());
        // while the tour reads nobody can take control; screen readers hear why, the screen shows arrows round the icons
        var reading = new Div(new Span(getTranslation("tour.reading")));
        reading.addClassName("reading");
        reading.getElement().setAttribute("role", "status");
        reading.bindVisible(holder.map(ControllerSession.TOUR::equals));
        var valuesBox = new Div(values, reading);
        valuesBox.addClassName("values");
        valuesBox.getElement().getClassList().bind("busy", holder.map(ControllerSession.TOUR::equals));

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
        var tourInfo = new Span(new Span(getTranslation("tour.every", span(session.tourEvery()), span(session.freshFor()))), last);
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

        var readNow = new Button(VaadinIcon.REFRESH.create(), e -> {
            if (!session.readNow()) {
                Notification.show(getTranslation("notify.read-busy"));
            }
        });
        readNow.addClassName("read-now");
        readNow.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        readNow.setAriaLabel(getTranslation("header.read-now"));
        readNow.setTooltipText(getTranslation("header.read-now"));
        readNow.bindEnabled(holder.map(h -> h == null));
        readNow.getElement().getClassList().bind("busy", holder.map(ControllerSession.TOUR::equals));
        readNow.setVisible(admin);
        var tourRow = new Div(tourInfo, readNow);
        tourRow.addClassName("tour-row");

        var log = new Button(VaadinIcon.LIST.create(), e -> openLog());
        log.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        log.setAriaLabel(getTranslation("header.log"));
        log.setTooltipText(getTranslation("header.log"));


        var panes = new Div(frame, texts);
        panes.addClassName("panes");

        // shown instead of the values while this tab has control: it operates the real heating
        var danger = new Div(VaadinIcon.WARNING.create(),
                new Div(new H2(getTranslation("danger.title")), new Paragraph(getTranslation("danger.text"))));
        danger.addClassName("danger");
        danger.getElement().setAttribute("role", "alert");
        danger.bindVisible(editing);

        var lockInfo = new Span();
        lockInfo.addClassName("lock-info");
        lockInfo.bindText(holder.map(h -> getTranslation(me.equals(h) ? "lock.mine"
                : h == null ? "lock.free"
                : ControllerSession.TOUR.equals(h) ? "lock.tour"
                : "lock.other")));

        var toggle = new Button(editing.map(e -> getTranslation(e ? "lock.release" : "lock.take")));
        toggle.addClickListener(event -> {
            if (me.equals(holder.peek())) {
                lock.release(me);
            } else if (!EditLock.callerIsAdmin()) {
                openElevateHint();
            } else if (!lock.acquire(me)) {
                Notification.show(getTranslation("notify.taken"));
            }
        });
        toggle.addClassName("toggle");
        toggle.addThemeVariants(ButtonVariant.PRIMARY);
        toggle.bindEnabled(holder.map(h -> h == null || me.equals(h)));
        toggle.setVisible(!lan);
        if (!EditLock.callerIsAdmin()) {
            toggle.setTooltipText(getTranslation("lock.admin-tip"));
        }
        var lanNote = new Span(getTranslation("lock.lan"));
        lanNote.addClassName("lan-note");
        lanNote.setVisible(lan);

        // the live screen is only for operating: shown to the lock holder, everyone else sees the values
        panes.bindVisible(editing);
        valuesBox.bindVisible(editing.map(e -> !e));
        // only says why the button is disabled; the button, the reading overlay and the banner say the rest
        lockInfo.bindVisible(holder.map(h -> h != null && !me.equals(h) && !ControllerSession.TOUR.equals(h)));
        // what idle means for the official app, shown next to the idle status
        var appNote = new Span(getTranslation("status.app-note"));
        appNote.addClassName("app-note");
        appNote.bindVisible(session.status().map(s -> s == Status.DISCONNECTED));

        // at the top, next to the status: who has control and the button to take it
        // the note follows the idle status on the same line, no footnote marker needed
        var statusRow = new Div(status, appNote);
        statusRow.addClassName("status-row");
        var statusTexts = new Div(statusRow, tourRow);
        statusTexts.addClassName("status-texts");
        var control = new Div(lockInfo, toggle, lanNote);
        control.addClassName("control");
        install = new Button(VaadinIcon.DOWNLOAD_ALT.create(), e -> openInstallHint());
        install.addClassName("install");
        install.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        install.setAriaLabel(getTranslation("header.install"));
        install.setTooltipText(getTranslation("header.install"));
        install.setVisible(installable());

        var switches = new Div(install, log, lang, theme);
        switches.addClassName("switches");
        // one card for everything around the values
        var bar = new Div(statusTexts, control, switches);
        bar.addClassName("bar");
        bar.getElement().getClassList().bind("live", session.status().map(st -> st == Status.CONNECTED));
        bar.getElement().getClassList().bind("warn",
                session.status().map(st -> st == Status.BUSY || st == Status.UNREACHABLE));
        var header = new Div(bar);
        header.addClassName("header");

        add(header, danger, valuesBox, panes);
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
     * The browser's platform arrived: show the install button where installing works, and the hint itself once per
     * browser. Package-private for tests, which have no browser to ask.
     */
    void installHint(String platform, boolean shownBefore) {
        this.platform = platform == null ? "" : platform;
        if (install != null) {
            install.setVisible(installable());
        }
        if (installable() && !shownBefore) {
            openInstallHint();
            getElement().executeJs("localStorage.setItem('systa.install', 'shown')");
        }
    }

    private boolean installable() {
        return !platform.isEmpty() && !platform.equals("installed");
    }

    /** How to install on this platform; Chromium browsers also get their own install prompt behind one button. */
    private void openInstallHint() {
        if (installDialog != null) {
            return;
        }
        var dialog = hint("install-dialog", "install.title", getTranslation("install." + platform));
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

    /** Says what the admin login is for before Cloudflare's login page, which can't explain it. */
    private void openElevateHint() {
        var dialog = hint("elevate-dialog", "elevate.title", getTranslation("elevate.text"));
        // Cloudflare asks for the admin login there and sends the browser back elevated
        var go = new Button(getTranslation("elevate.go"), e -> UI.getCurrent().getPage().setLocation("/elevate"));
        go.addThemeVariants(ButtonVariant.PRIMARY);
        dialog.getFooter().add(new Button(getTranslation("elevate.cancel"), e -> dialog.close()), go);
        dialog.open();
    }

    /** After a refused admin login: this account only views until the admin promotes it. */
    private void openAdminDenied() {
        var dialog = hint("denied-dialog", "admin-denied.title", getTranslation("admin-denied.text"));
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
    private Dialog hint(String className, String titleKey, String text) {
        var dialog = new Dialog(getTranslation(titleKey), new Paragraph(text));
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
    private String span(Duration d) {
        return d.toMinutes() % 60 == 0 ? getTranslation("duration.hours", d.toHours())
                : getTranslation("duration.minutes", d.toMinutes());
    }

}
