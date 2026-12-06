package io.github.comdotlinux.stouch.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Html;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.shared.SharedListSignal;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The values from the menu tour as cards with gauges. Labels and positions come from the controller's screens
 * (SystaComfort II, V2.16.1, English); a value that can't be found is left out rather than guessed.
 */
class Dashboard extends Div {

    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:,\\d+)?");
    private static final Pattern TIME = Pattern.compile("(\\d{1,2}):(\\d{2})");
    private static final Pattern PROGRAM = Pattern.compile("Heating program (\\d+)");
    /** The controller's own value words with a translation; anything else is shown as sent. */
    private static final Set<String> DAYS = Set.of("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su");
    private static final Set<String> WORDS = Set.of("Comfort", "Normal", "Locked", "Unlocked", "On", "Off");
    /** Per screen a label every reading of it should contain: missing means the controller isn't set to English. */
    private static final Map<String, String> EXPECTED = Map.of("Heating circuit", "Room temperature",
            "Hot water", "Hot water temp.", "Solar", "Collector", "Tank measurement", "Target temp. buffer",
            "Boiler meter", "boilers");

    Dashboard(SharedListSignal<Screen> values) {
        addClassName("dashboard");
        Signal.effect(this, () -> {
            Map<String, Screen> screens = values.get().stream().map(SharedValueSignal::get)
                    .collect(Collectors.toMap(Screen::name, Function.identity(), (a, b) -> b));
            removeAll();
            if (labelsMissing(screens)) {
                var notice = new Div(VaadinIcon.WARNING.create(), new Span(getTranslation("dashboard.english-labels")));
                notice.addClassName("notice");
                add(notice);
            }
            heating(screens).ifPresent(this::add);
            hotWater(screens).ifPresent(this::add);
            solar(screens).ifPresent(this::add);
            tank(screens).ifPresent(this::add);
            boiler(screens).ifPresent(this::add);
        });
    }

    private Optional<Component> heating(Map<String, Screen> screens) {
        Screen circuit = screens.get("Heating circuit");
        Screen home = screens.get("Home");
        if (circuit == null && home == null) {
            return Optional.empty();
        }
        var card = card(getTranslation("card.heating"), VaadinIcon.FIRE, "heating");
        if (circuit != null) {
            var room = beside(circuit, "Room temperature");
            var target = beside(circuit, "Room temp. target");
            room.ifPresent(r -> card.add(gauge(r, number(r), 10, 30, target.map(t -> getTranslation("gauge.target", t)).orElse(""),
                    "#ef4444")));
            below(circuit, "Operating mode").ifPresent(mode -> card.add(chip(VaadinIcon.CALENDAR_CLOCK, word(mode))));
        }
        if (home != null) {
            var temperatures = numbers(home, "°C");
            if (temperatures.size() == 2) {
                card.add(row(VaadinIcon.CLOUD, getTranslation("row.outside"), temperatures.get(1).text()));
            }
        }
        return Optional.of(card);
    }

    private Optional<Component> hotWater(Map<String, Screen> screens) {
        Screen water = screens.get("Hot water");
        if (water == null) {
            return Optional.empty();
        }
        var card = card(getTranslation("card.hot-water"), VaadinIcon.DROP, "hot-water");
        var temperature = beside(water, "Hot water temp.");
        var target = beside(water, "Hot water target");
        temperature.ifPresent(t -> card.add(gauge(t, number(t), 20, 80,
                target.map(v -> getTranslation("gauge.target", v)).orElse(""), "#0d9488")));
        var modes = new LinkedHashSet<String>();
        for (String name : List.of("Hot water times 1", "Hot water times 2", "Circulation times")) {
            Optional.ofNullable(screens.get(name)).map(Dashboard::program).ifPresent(p -> {
                card.add(timeline(getTranslation(name.startsWith("Circulation") ? "timeline.circulation" : "timeline.hot-water"),
                        days(p.days()), p));
                p.switches().forEach(s -> modes.add(s.mode()));
            });
        }
        if (!modes.isEmpty()) {
            var legend = new Div();
            legend.addClassName("legend");
            for (String mode : modes) {
                var swatch = new Span();
                swatch.getStyle().set("background", modeColor(mode));
                legend.add(new Span(swatch, new Span(word(mode))));
            }
            card.add(legend);
        }
        return Optional.of(card);
    }

    private Optional<Component> solar(Map<String, Screen> screens) {
        Screen solar = screens.get("Solar");
        if (solar == null) {
            return Optional.empty();
        }
        var card = card(getTranslation("card.solar"), sun(), "solar");
        beside(solar, "Collector").ifPresent(c -> card.add(gauge(c, number(c), -20, 120, getTranslation("gauge.collector"), "#eab308")));
        beside(solar, "Today").ifPresent(v -> card.add(row(VaadinIcon.FLASH, getTranslation("row.today"), v)));
        beside(solar, "Total").ifPresent(v -> card.add(row(VaadinIcon.BAR_CHART, getTranslation("row.total"), v)));
        return Optional.of(card);
    }

    private Optional<Component> tank(Map<String, Screen> screens) {
        Screen tank = screens.get("Tank");
        if (tank == null) {
            return Optional.empty();
        }
        var card = card(getTranslation("card.tank"), VaadinIcon.OFFICE, "tank");
        List<Text> layers = numbers(tank, "°C"); // top, middle, bottom
        if (!layers.isEmpty()) {
            var graphic = new Div();
            graphic.addClassName("tank-graphic");
            // colour each layer by its temperature: 30 °C blue to 70 °C red
            graphic.getStyle().set("background", "linear-gradient(" + layers.stream()
                    .map(l -> "hsl(" + Math.round(240 * (1 - clamp((number(l.text()) - 30) / 40))) + " 85% 55%)")
                    .collect(Collectors.joining(", ")) + ")");
            var labels = new Div();
            labels.addClassName("tank-layers");
            layers.forEach(l -> labels.add(new Span(l.text())));
            var tankRow = new Div(graphic, labels);
            tankRow.addClassName("tank-row");
            card.add(tankRow);
        }
        Optional.ofNullable(screens.get("Tank measurement")).flatMap(m -> beside(m, "Target temp. buffer"))
                .ifPresent(v -> card.add(row(VaadinIcon.DASHBOARD, getTranslation("row.buffer-target"), v)));
        return Optional.of(card);
    }

    private Optional<Component> boiler(Map<String, Screen> screens) {
        Screen boiler = screens.get("Boiler");
        if (boiler == null) {
            return Optional.empty();
        }
        var card = card(getTranslation("card.boiler"), VaadinIcon.FIRE, "boiler");
        below(boiler, "Status").ifPresent(s -> {
            card.add(chip(VaadinIcon.POWER_OFF, word(s)));
            card.setClassName("on", s.equals("On")); // the flame only flickers while the boiler burns
        });
        numbers(boiler, "bar").stream().findFirst()
                .ifPresent(p -> card.add(gauge(p.text(), number(p.text()), 0, 3, getTranslation("gauge.pressure"), "#2563eb")));
        List<Text> temperatures = numbers(boiler, "°C"); // flow at the top, return below
        if (temperatures.size() == 2) {
            card.add(row(VaadinIcon.ARROW_UP, getTranslation("row.flow"), temperatures.get(0).text()));
            card.add(row(VaadinIcon.ARROW_DOWN, getTranslation("row.return"), temperatures.get(1).text()));
        }
        Screen meter = screens.get("Boiler meter");
        if (meter != null) {
            beside(meter, "boilers").ifPresent(v -> card.add(row(VaadinIcon.HOURGLASS, getTranslation("row.operating-hours"), v)));
            beside(meter, "starts").ifPresent(v -> card.add(row(VaadinIcon.RECYCLE, getTranslation("row.starts"), v)));
        }
        return Optional.of(card);
    }

    /** A screen was read, but a label it always shows is not there: the controller speaks another language. */
    static boolean labelsMissing(Map<String, Screen> screens) {
        return EXPECTED.entrySet().stream().anyMatch(e -> screens.containsKey(e.getKey())
                && find(screens.get(e.getKey()), e.getValue()).isEmpty());
    }

    /** The controller's value word in the UI language, such as "Comfort" or "Heating program 1". */
    private String word(String raw) {
        Matcher m = PROGRAM.matcher(raw);
        return m.matches() ? getTranslation("controller.program", m.group(1))
                : WORDS.contains(raw) ? getTranslation("controller." + raw) : raw;
    }

    /** The controller's day group, such as "Mo Tu We Th Fr", in the UI language. */
    private String days(String raw) {
        return Arrays.stream(raw.split(" +"))
                .map(d -> DAYS.contains(d) ? getTranslation("controller.day." + d) : d)
                .collect(Collectors.joining(" "));
    }

    private static Div card(String title, VaadinIcon icon, String theme) {
        return card(title, icon.create(), theme);
    }

    /** A plain sun; only the rays move, see styles.css. */
    private static Html sun() {
        return new Html("""
                <svg class="sun" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" \
                stroke-linecap="round" aria-hidden="true"><circle cx="12" cy="12" r="4"/>\
                <g class="sun-rays"><path d="M12 2v2M12 20v2M2 12h2M20 12h2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4\
                M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></g></svg>""");
    }

    private static Div card(String title, Component icon, String theme) {
        // the wrapper carries the icon's animation (sun waves, flame flicker, ...), see styles.css
        var symbol = new Span(icon);
        symbol.addClassName("card-icon");
        var card = new Div(new H3(symbol, new Span(title)));
        card.addClassNames("card", theme);
        return card;
    }

    /** A 270° ring filled from {@code min} to {@code max}, with the value in the middle and the scale at its ends. */
    private static Component gauge(String value, double number, double min, double max, String caption,
            String color) {
        var ring = new Div(new Span(value), scaleEnd("gauge-min", min), scaleEnd("gauge-max", max), new Span(caption));
        ring.addClassName("gauge");
        ring.getElement().setAttribute("role", "meter")
                .setAttribute("aria-valuemin", String.valueOf(min))
                .setAttribute("aria-valuemax", String.valueOf(max))
                .setAttribute("aria-valuenow", String.valueOf(number))
                .setAttribute("aria-valuetext", value);
        ring.getStyle().set("--p", String.format(Locale.ROOT, "%.3f", clamp((number - min) / (max - min))))
                .set("--c", color);
        return ring;
    }

    /** shortcut: whole numbers only, enough while every scale starts and ends on one */
    private static Span scaleEnd(String className, double value) {
        var end = new Span(Long.toString(Math.round(value)));
        end.addClassNames("gauge-end", className);
        return end;
    }

    private static Component row(VaadinIcon icon, String label, String value) {
        var row = new Div(icon.create(), new Span(label), new Span(value));
        row.addClassName("value-row");
        return row;
    }

    private static Component chip(VaadinIcon icon, String text) {
        var chip = new Span(icon.create(), new Span(text));
        chip.addClassName("chip");
        return chip;
    }

    /** Switching times of a program screen: the day group, then (minute of day, mode) in time order. */
    record Program(String days, List<Switch> switches) {
    }

    record Switch(int minute, String mode) {
    }

    static Program program(Screen screen) {
        List<Text> texts = byPosition(screen);
        String days = texts.size() > 1 ? texts.get(1).text() : "";
        var switches = new ArrayList<Switch>();
        for (Text t : texts) {
            Matcher m = TIME.matcher(t.text());
            if (m.matches()) {
                sameRow(screen, t).ifPresent(mode -> switches.add(
                        new Switch(Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2)), mode.text())));
            }
        }
        switches.sort(Comparator.comparingInt(Switch::minute));
        return new Program(days, switches);
    }

    /** A 24 h bar coloured by mode; before the first switching time the last mode of the day still applies. */
    private static Component timeline(String what, String days, Program program) {
        var bar = new Div();
        bar.addClassName("timeline-bar");
        List<Switch> s = program.switches();
        if (!s.isEmpty()) {
            var stops = new ArrayList<String>();
            String mode = s.getLast().mode();
            int from = 0;
            for (Switch next : s) {
                stops.add(modeColor(mode) + " " + percent(from) + " " + percent(next.minute()));
                mode = next.mode();
                from = next.minute();
            }
            stops.add(modeColor(mode) + " " + percent(from) + " 100%");
            bar.getStyle().set("background", "linear-gradient(to right, " + String.join(", ", stops) + ")");
        }
        bar.getElement().setAttribute("title", s.stream()
                .map(x -> String.format("%d:%02d %s", x.minute() / 60, x.minute() % 60, x.mode()))
                .collect(Collectors.joining(", ")));
        var label = new Span(what + " · " + days);
        var scale = new Div(new Span("0"), new Span("6"), new Span("12"), new Span("18"), new Span("24"));
        scale.addClassName("timeline-scale");
        var timeline = new Div(label, bar, scale);
        timeline.addClassName("timeline");
        return timeline;
    }

    private static String modeColor(String mode) {
        return switch (mode) {
            case "Comfort" -> "#f97316";
            case "Normal" -> "#facc15";
            case "Unlocked" -> "#14b8a6";
            default -> "#e5e7eb"; // Locked and anything unknown
        };
    }

    private static String percent(int minute) {
        return String.format(Locale.ROOT, "%.2f%%", minute * 100.0 / (24 * 60));
    }

    /** The number on the same row as {@code label}, to its right. */
    static Optional<String> beside(Screen screen, String label) {
        return find(screen, label).flatMap(l -> screen.texts().stream()
                .filter(t -> t.x() > l.x() && Math.abs(t.y() - l.y()) <= 4 && NUMBER.matcher(t.text()).find())
                .findFirst().map(Text::text));
    }

    /** The text just below {@code label}, such as the operating mode under "Operating mode". */
    static Optional<String> below(Screen screen, String label) {
        return find(screen, label).flatMap(l -> screen.texts().stream()
                .filter(t -> t.y() > l.y() && t.y() <= l.y() + 40 && Math.abs(t.x() - l.x()) <= 20)
                .min(Comparator.comparingInt(Text::y)).map(Text::text));
    }

    private static Optional<Text> sameRow(Screen screen, Text value) {
        return screen.texts().stream().filter(t -> t != value && Math.abs(t.y() - value.y()) <= 4 && t.x() > value.x())
                .min(Comparator.comparingInt(Text::x));
    }

    /** Texts with {@code unit}, top to bottom. */
    static List<Text> numbers(Screen screen, String unit) {
        return byPosition(screen).stream().filter(t -> t.text().endsWith(unit) && NUMBER.matcher(t.text()).find())
                .toList();
    }

    private static List<Text> byPosition(Screen screen) {
        return screen.texts().stream().sorted(Comparator.comparingInt(Text::y).thenComparingInt(Text::x)).toList();
    }

    private static Optional<Text> find(Screen screen, String label) {
        return screen.texts().stream().filter(t -> t.text().equals(label)).findFirst();
    }

    /** "21,9 °C" → 21.9 */
    static double number(String text) {
        Matcher m = NUMBER.matcher(text);
        return m.find() ? Double.parseDouble(m.group().replace(',', '.')) : Double.NaN;
    }

    private static double clamp(double v) {
        return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v));
    }
}
