package io.github.comdotlinux.stouch.ui;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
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
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.shared.Registration;
import io.github.comdotlinux.stouch.ControllerSession;
import io.github.comdotlinux.stouch.ControllerSession.Status;
import io.github.comdotlinux.stouch.EditLock;
import java.util.Locale;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * The controller screen, live for everyone. Only the edit-lock holder's taps reach the controller.
 */
@Route(value = "", autoLayout = false)
@PageTitle("Heizung")
public class ScreenView extends VerticalLayout implements LocaleChangeObserver {

    // tap position in the controller's 320x240 coordinates, whatever size the screen is drawn at
    private static final String TAP_X = "Math.min(319, Math.max(0, Math.floor("
            + "(event.clientX - element.getBoundingClientRect().left) * 320 / element.getBoundingClientRect().width)))";
    private static final String TAP_Y = "Math.min(239, Math.max(0, Math.floor("
            + "(event.clientY - element.getBoundingClientRect().top) * 240 / element.getBoundingClientRect().height)))";

    /** This tab's edit-lock token. Stays on the server. */
    private final String me = UUID.randomUUID().toString();
    private final ControllerSession session;
    private final EditLock lock;
    private boolean dark;

    ScreenView(ControllerSession session, EditLock lock) {
        this.session = session;
        this.lock = lock;
        addClassName("screen-view");
        setPadding(false);
        setSpacing(false);

        whenAttached(ui -> {
            Registration viewer = session.addViewer();
            // the browser remembers language and theme; German and light until chosen otherwise
            getElement().executeJs("return [localStorage.getItem('systa.lang'), localStorage.getItem('systa.theme')]")
                    .then(String[].class, stored -> {
                        dark = "dark".equals(stored[1]);
                        ui.getPage().setColorScheme(dark ? ColorScheme.Value.DARK : ColorScheme.Value.LIGHT);
                        ui.setLocale("en".equals(stored[0]) ? Locale.ENGLISH : Locale.GERMAN);
                    });
            return () -> {
                viewer.remove();
                lock.release(me); // a closed tab must not keep the lock until it expires
            };
        });
    }

    /** Called after navigation and on every language switch: the whole view is rebuilt in the new language. */
    @Override
    public void localeChange(LocaleChangeEvent event) {
        removeAll();
        build();
    }

    private void build() {
        Signal<String> holder = lock.holder();
        Signal<Boolean> editing = holder.map(me::equals);

        var status = new Span();
        status.addClassName("status");
        status.bindText(session.status().map(s -> getTranslation("status." + s)));
        status.getElement().getClassList().bind("live", session.status().map(s -> s == Status.CONNECTED));

        // the controller's own 320x240 pixels; taps are sent as positions on them, no translation
        var screen = new Image();
        screen.setAlt(getTranslation("screen.alt"));
        screen.addClassName("screen");
        screen.getElement().bindProperty("src", session.screen(), null);
        screen.getElement().addEventListener("click", event -> {
            JsonNode tap = event.getEventData();
            if (!session.tap(me, tap.path(TAP_X).asInt(-1), tap.path(TAP_Y).asInt(-1))) {
                Notification.show(getTranslation(me.equals(holder.peek()) ? "notify.not-connected" : "notify.take-control"));
            }
        }).addEventData(TAP_X).addEventData(TAP_Y);

        var waiting = new Span(getTranslation("screen.waiting"));
        waiting.addClassName("waiting");
        waiting.bindVisible(session.screen().map(String::isEmpty));

        var frame = new Div(screen, waiting);
        frame.addClassName("frame");
        frame.getElement().getClassList().bind("editing", editing);

        // the screen's texts in reading order: what screen readers get instead of the pixels
        var texts = new Div();
        texts.addClassName("texts");
        texts.bindText(session.texts());

        // the values read by the server's menu tour while nobody has control
        var values = new Dashboard(session.values());
        // while the tour taps through the menus nobody can take control; say why the values are greyed out
        var reading = new Div(new Span(getTranslation("tour.reading")));
        reading.addClassName("reading");
        reading.getElement().setAttribute("role", "status");
        reading.bindVisible(holder.map(ControllerSession.TOUR::equals));
        var valuesBox = new Div(values, reading);
        valuesBox.addClassName("values");
        valuesBox.getElement().getClassList().bind("busy", holder.map(ControllerSession.TOUR::equals));

        // the same interval drives the tour, so this line can't drift from what the server does
        long every = session.tourEvery().toMinutes();
        var tourInfo = new Span();
        tourInfo.addClassName("status");
        tourInfo.bindText(session.lastTour().map(t -> t.isEmpty()
                ? getTranslation("tour.every", every)
                : getTranslation("tour.every-last", every, t)));

        var lang = new Button(getLocale().getLanguage().equals("en") ? "DE" : "EN", e -> {
            String next = getLocale().getLanguage().equals("en") ? "de" : "en";
            getElement().executeJs("localStorage.setItem('systa.lang', $0)", next);
            UI.getCurrent().setLocale(Locale.of(next));
        });
        lang.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        lang.setAriaLabel(getTranslation("header.language"));
        lang.setTooltipText(getTranslation("header.language"));

        var theme = new Button(themeIcon());
        theme.addClickListener(e -> {
            dark = !dark;
            getElement().executeJs("localStorage.setItem('systa.theme', $0)", dark ? "dark" : "light");
            UI.getCurrent().getPage().setColorScheme(dark ? ColorScheme.Value.DARK : ColorScheme.Value.LIGHT);
            theme.setIcon(themeIcon());
        });
        theme.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.SMALL);
        theme.setAriaLabel(getTranslation("header.theme"));
        theme.setTooltipText(getTranslation("header.theme"));

        var statusTexts = new Div(status, tourInfo);
        statusTexts.addClassName("status-texts");
        var switches = new Div(lang, theme);
        switches.addClassName("switches");
        var header = new Div(statusTexts, switches);
        header.addClassName("header");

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
            } else if (!lock.acquire(me)) {
                Notification.show(getTranslation("notify.taken"));
            }
        });
        toggle.addClassName("toggle");
        toggle.bindEnabled(holder.map(h -> h == null || me.equals(h)));

        // the live screen is only for operating: shown to the lock holder, everyone else sees the values
        panes.bindVisible(editing);
        valuesBox.bindVisible(editing.map(e -> !e));
        lockInfo.bindVisible(editing.map(e -> !e));
        // footnote to the idle status's asterisk
        var appNote = new Span(getTranslation("status.app-note"));
        appNote.addClassName("app-note");
        appNote.bindVisible(session.status().map(s -> s == Status.DISCONNECTED));

        add(header, danger, valuesBox, lockInfo, panes, toggle, appNote);
    }

    /** The icon shows the scheme a click switches to. */
    private SvgIcon themeIcon() {
        return new SvgIcon(dark ? "icons/sun.svg" : "icons/moon.svg");
    }
}
