package io.github.comdotlinux.stouch.ui;

import static io.github.comdotlinux.stouch.HeatingValues.below;
import static io.github.comdotlinux.stouch.HeatingValues.beside;
import static io.github.comdotlinux.stouch.HeatingValues.byPosition;
import static io.github.comdotlinux.stouch.HeatingValues.count;
import static io.github.comdotlinux.stouch.HeatingValues.find;
import static io.github.comdotlinux.stouch.HeatingValues.number;
import static io.github.comdotlinux.stouch.HeatingValues.numbers;
import static io.github.comdotlinux.stouch.HeatingValues.under;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Html;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.AnchorTarget;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.shared.Tooltip;
import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.shared.SharedListSignal;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession.Live;
import io.github.comdotlinux.stouch.ControllerSession.Meter;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import io.github.comdotlinux.stouch.HeatingValues;
import io.github.comdotlinux.stouch.LiveValues;
import io.github.comdotlinux.stouch.Weather;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.ZoneId;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.function.Supplier;
import java.util.Objects;
import java.util.HashMap;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The values from the menu tour as cards with gauges. Labels and positions come from the controller's screens
 * (SystaComfort II, V2.16.1, English); a value that can't be found is left out rather than guessed.
 */
class Dashboard extends Div {

    private static final Pattern TIME = Pattern.compile("(\\d{1,2}):(\\d{2})");
    private static final Pattern PROGRAM = Pattern.compile("Heating program (\\d+)");
    /** The home screen's date, such as "Su   6.12.2026". */
    private static final Pattern DATE = Pattern.compile("([A-Z][a-z])\\s+(\\d{1,2}\\.\\d{1,2}\\.\\d{4})");
    /** A whole value that is a number, optionally followed by a space and a unit; the controller sends a decimal comma. */
    private static final Pattern NUMBER = Pattern.compile("(-?\\d+)(?:[.,](\\d+))?( .+)?");
    /** The controller's own value words with a translation; anything else is shown as sent. */
    private static final Set<String> DAYS = Set.of("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su");
    private static final Set<String> WORDS = Set.of("Comfort", "Normal", "Locked", "Unlocked", "On", "Off");
    /** Per screen a label every reading of it should contain: missing means the controller isn't set to English. */
    private static final Map<String, String> EXPECTED = Map.of("Heating circuit", "Room temperature",
            "Hot water", "Hot water temp.", "Solar", "Collector", "Tank measurement", "Target temp. buffer",
            "Boiler meter", "boilers");
    /** The icon of each {@link #weatherKey}; a cloud for the rest. */
    private static final Map<String, VaadinIcon> WEATHER_ICONS = Map.of("weather.clear", VaadinIcon.SUN_O,
            "weather.clear-night", VaadinIcon.MOON_O, "weather.partly-cloudy", VaadinIcon.CLOUD_O,
            "weather.drizzle", VaadinIcon.UMBRELLA, "weather.rain", VaadinIcon.UMBRELLA,
            "weather.snow", VaadinIcon.ASTERISK, "weather.thunderstorm", VaadinIcon.BOLT);

    private final Signal<Weather.Now> weather;

    /**
     * {@code meters} is the boiler meter history, for the starts in the last 24 h and 7 days. {@code facts} sits in the
     * page's top card and gets the controller's own date, clock and temperatures from the same reading.
     * {@code weather} is Munich's weather for the Solar card, null while there is none. {@code live} is the controller's
     * live values, null while there are none: a live value replaces a screen's value when it is newer.
     */
    Dashboard(SharedListSignal<Screen> values, Signal<List<Meter>> meters, Div facts, Signal<Weather.Now> weather,
            Signal<Instant> readingSince, Signal<Live> live) {
        this.weather = weather;
        addClassName("dashboard");
        var factsTip = Tooltip.forComponent(facts);
        Signal.effect(this, () -> {
            Map<String, Screen> screens = values.get().stream().map(SharedValueSignal::get)
                    .collect(Collectors.toMap(Screen::name, Function.identity(), (a, b) -> b));
            List<Meter> history = meters.get();
            since = readingSince.get();
            round = live.get();
            fresh = LiveValues.fresh(round);
            var shown = new ArrayList<Component>();
            if (labelsMissing(screens)) {
                if (notice == null) {
                    notice = new Div(VaadinIcon.WARNING.create(), new Span(getTranslation("dashboard.english-labels")));
                    notice.addClassName("notice");
                }
                shown.add(notice);
            }
            // the picture above the cards: a live value wins over the menus' while the live values are fresh
            var heating = new HashMap<>(HeatingValues.from(screens.values()));
            if (fresh) {
                heating.putAll(round.values());
            }
            if (!heating.isEmpty()) {
                schematic.show(heating);
                shown.add(schematic);
            }
            Screen home = screens.get("Home");
            // like the cards: a new live round with the same values must not add nodes to the page
            var newFactsKey = Arrays.asList(home, liveKey(List.of("Home"), screens));
            if (!newFactsKey.equals(factsKey)) {
                factsKey = newFactsKey;
                facts.removeAll();
                controllerFacts(screens).forEach(facts::add);
            }
            factsTip.setText(home == null ? null
                    : readAt(List.of(home)).map(t -> getTranslation("card.read-at", t)).orElse(null));
            // a card is rebuilt only when its own screens changed: the others keep their DOM (and their gauges)
            cached("heating", List.of("Heating circuit", "Home", "Sensor fault"), screens, null,
                    () -> heating(screens)).ifPresent(shown::add);
            cached("hot-water", List.of("Hot water", "Tank measurement 3", "Tank measurement 4", "Hot water times 1",
                    "Hot water times 2", "Circulation times", "Fault hot water", "Message hot water"), screens, null,
                    () -> hotWater(screens)).ifPresent(shown::add);
            cached("solar", List.of("Solar", "Solar fault"), screens, null, () -> solar(screens)).ifPresent(shown::add);
            cached("tank", List.of("Tank", "Tank measurement", "Tank measurement 2", "Sensor fault"), screens, null,
                    () -> tank(screens)).ifPresent(shown::add);
            cached("boiler", List.of("Boiler", "Boiler meter", "Boiler fault"), screens, history,
                    () -> boiler(screens, history)).ifPresent(shown::add);
            if (!shown.equals(getChildren().toList())) {
                removeAll();
                shown.forEach(this::add);
            }
        });
    }

    /** What a card was built from, the card, and its read time, which moves on without a rebuild. */
    private record Built(List<Object> inputs, Optional<Component> card, boolean shownLive, Span stamp, Tooltip tip) {
    }

    private final Map<String, Built> built = new HashMap<>();
    /** The heating as one picture above the cards, kept so it changes only when its values do. */
    private final Schematic schematic = new Schematic();
    /** The English labels banner, kept so a new round doesn't replace it. */
    private Div notice;
    /** What the controller facts were built from, see {@link #liveKey}. */
    private List<Object> factsKey;
    /** When the running reading started; set by the effect before it places the cards. */
    private Instant since;
    /** The live values, null while there are none; set by the effect before it places the cards. */
    private Live round;
    /** Whether the live values are fresh: only then are the values from the menus marked with an asterisk. */
    private boolean fresh;
    /** Whether the card being built shows a live value, set by {@link #shown}: then its time is the live one. */
    private boolean anyLive;
    // UI-only markers ending a value string: they never leave Dashboard, strip() them before parsing or formatting
    /** Ends a value read from the menus, see {@link #menu(String)}; {@link #shown} turns it into the asterisk. */
    private static final String MENU = "\u0001";
    /** Ends a live value, see {@link #live}; {@link #shown} counts it for the card's time. */
    private static final String LIVE = "\u0002";

    /**
     * The card of {@code key}, built again only when one of its {@code names} screens (or {@code extra}, or the live
     * values) changed. Its time is the live one when it shows a live value (the menus' time in its tooltip), else
     * that of its oldest screen.
     */
    private Optional<Component> cached(String key, List<String> names, Map<String, Screen> screens, Object extra,
            Supplier<Optional<Component>> build) {
        var inputs = new ArrayList<Object>();
        names.forEach(n -> inputs.add(screens.get(n)));
        inputs.add(extra);
        inputs.add(liveKey(names, screens));
        var read = names.stream().map(screens::get).filter(Objects::nonNull).toList();
        // read in the running reading: its icon's arrow stops (see styles.css)
        boolean done = since != null && !read.isEmpty()
                && read.stream().allMatch(s -> s.readAt() != null && !s.readAt().isBefore(since));
        Built old = built.get(key);
        if (old != null && old.inputs().equals(inputs)) {
            old.card().ifPresent(c -> c.getElement().getClassList().set("read", done));
            if (old.stamp() != null) {
                stamp(old.stamp(), old.tip(), old.shownLive(), read);
            }
            return old.card();
        }
        anyLive = false;
        var card = build.get();
        boolean shownLive = anyLive;
        // new live values only: the gauges don't fill in again every minute (styles.css)
        boolean liveOnly = old != null
                && old.inputs().subList(0, inputs.size() - 1).equals(inputs.subList(0, inputs.size() - 1));
        card.ifPresent(c -> c.getElement().getClassList().set("live-update", liveOnly));
        card.ifPresent(c -> c.getElement().getClassList().set("read", done));
        Span stamp = null;
        Tooltip tip = null;
        if (card.isPresent() && (shownLive || readAt(read).isPresent())) {
            stamp = new Span();
            stamp.addClassName("card-time");
            tip = Tooltip.forComponent(stamp);
            stamp(stamp, tip, shownLive, read);
            ((Div) card.get()).add(stamp);
        }
        built.put(key, new Built(inputs, card, shownLive, stamp, tip));
        return card;
    }

    /** A card's read time and its tooltip, set on every round: the live time moves on without rebuilding the card. */
    private void stamp(Span stamp, Tooltip tip, boolean shownLive, List<Screen> read) {
        Optional<String> menusRead = readAt(read);
        String t = shownLive ? time(round.at()) : menusRead.orElseThrow();
        String text = getTranslation("card.read-at", t) + (shownLive && menusRead.isPresent()
                ? " · " + getTranslation("card.menus-read", menusRead.get()) : "");
        stamp.setText(t);
        tip.setText(text);
        stamp.getElement().setAttribute("aria-label", text);
    }

    /**
     * What the live round changes on a card of these screens: whether it is fresh, its values, and which of the
     * screens it is newer than (see {@link #live}). Not its time, which is new every minute: that is only the stamp.
     */
    private List<Object> liveKey(List<String> names, Map<String, Screen> screens) {
        if (!fresh) {
            return List.of();
        }
        var key = new ArrayList<Object>();
        key.add(round.values());
        for (String name : names) {
            Screen s = screens.get(name);
            key.add(s == null || s.readAt() == null || round.at().isAfter(s.readAt()));
        }
        return key;
    }

    private static final String[] WEEKDAYS = { "Mo", "Tu", "We", "Th", "Fr", "Sa", "Su" };

    /**
     * When the oldest of these screens was read, so a half-updated card does not look fresh: HH:mm today, else the
     * short weekday and HH:mm. Screens from values files saved before {@code readAt} existed only have their HH:mm.
     */
    private Optional<String> readAt(List<Screen> screens) {
        var oldest = screens.stream().map(Screen::readAt).filter(Objects::nonNull)
                .min(Comparator.naturalOrder());
        if (oldest.isEmpty()) {
            return screens.stream().map(Screen::time).filter(t -> !t.isEmpty()).min(Comparator.naturalOrder());
        }
        return Optional.of(time(oldest.get()));
    }

    /** HH:mm today, else the short weekday and HH:mm. */
    private String time(Instant instant) {
        var at = instant.atZone(ZoneId.systemDefault());
        String time = at.format(DateTimeFormatter.ofPattern("HH:mm"));
        return at.toLocalDate().equals(LocalDate.now()) ? time
                : getTranslation("controller.day." + WEEKDAYS[at.getDayOfWeek().getValue() - 1]) + " " + time;
    }

    /**
     * The live value of {@code key} written as the controller writes it ("17,6 °C", "15987 h"), when the live values
     * are newer than {@code screen} (or it is missing); else empty, and the screen's value counts.
     */
    private Optional<String> live(String key, Screen screen, String unit) {
        if (!fresh || screen != null && screen.readAt() != null && !round.at().isAfter(screen.readAt())) {
            return Optional.empty();
        }
        return Optional.ofNullable(round.values().get(key)).map(v -> {
            String number = key.startsWith("temperature.") || key.startsWith("flow.")
                    ? String.format(Locale.GERMANY, "%.1f", v)
                    : Long.toString(Math.round(v));
            return (unit.isEmpty() ? number : number + " " + unit) + LIVE;
        });
    }

    private static boolean isMenu(String value) {
        return value.endsWith(MENU);
    }

    /** The value without its marker. */
    private static String strip(String value) {
        return value.endsWith(MENU) || value.endsWith(LIVE) ? value.substring(0, value.length() - 1) : value;
    }

    /** {@code text} with the marker of {@code from}, for a text made from a value. */
    private static String marked(String text, String from) {
        return from.endsWith(MENU) || from.endsWith(LIVE) ? text + from.substring(from.length() - 1) : text;
    }

    /** The gauge caption of a target value, marked as the value is. */
    private String target(Optional<String> value) {
        return value.map(v -> marked(getTranslation("gauge.target", localized(strip(v))), v)).orElse("");
    }

    /** A value read from the menus: shown with an asterisk while the live values are fresh. */
    private String menu(String value) {
        return fresh ? value + MENU : value;
    }

    private Optional<String> menu(Optional<String> value) {
        return value.map(this::menu);
    }

    /** A value as shown: localized, with the asterisk of a value read from the menus, see {@link #menu(String)}. */
    private Span shown(String value) {
        anyLive |= value.endsWith(LIVE);
        return new Span(localized(strip(value)));
    }

    /** {@code key}, the label of a value, with the asterisk when {@code fromMenu}: the mark goes on the key. */
    private Span withMark(Span key, boolean fromMenu) {
        if (fromMenu) {
            var mark = new Span("*");
            mark.addClassName("menu-mark");
            mark.getElement().setAttribute("title", getTranslation("menu.mark"));
            mark.getElement().setAttribute("role", "img");
            mark.getElement().setAttribute("aria-label", getTranslation("menu.mark"));
            key.add(mark);
        }
        return key;
    }

    /** The {@code index}th of the screen's values with {@code unit} top to bottom, if it has {@code count} of them. */
    private static Optional<String> layer(Screen screen, String unit, int count, int index) {
        List<Text> found = screen == null ? List.of() : numbers(screen, unit);
        return found.size() == count ? Optional.of(found.get(index).text()) : Optional.empty();
    }

    /** The controller's own home screen: its date and clock show that the values come from the controller. */
    private List<Component> controllerFacts(Map<String, Screen> screens) {
        Screen home = screens.get("Home");
        if (home == null) {
            return List.of();
        }
        var facts = new ArrayList<Component>();
        home.texts().stream().map(t -> DATE.matcher(t.text())).filter(Matcher::matches).findFirst()
                .ifPresent(d -> facts.add(fact(VaadinIcon.CALENDAR, "", menu(days(d.group(1)) + " " + d.group(2)))));
        home.texts().stream().filter(t -> TIME.matcher(t.text()).matches()).findFirst()
                .ifPresent(t -> facts.add(fact(VaadinIcon.CLOCK, "", menu(t.text()))));
        // the room above, outside below
        live("temperature.room", home, "°C").or(() -> menu(layer(home, "°C", 2, 0)))
                .ifPresent(t -> facts.add(fact(VaadinIcon.HOME, getTranslation("row.room"), t)));
        live("temperature.outside", home, "°C").or(() -> menu(layer(home, "°C", 2, 1)))
                .ifPresent(t -> facts.add(fact(VaadinIcon.CLOUD, getTranslation("row.outside"), t)));
        return facts;
    }

    private Optional<Component> heating(Map<String, Screen> screens) {
        Screen circuit = screens.get("Heating circuit");
        Screen home = screens.get("Home");
        if (circuit == null && home == null) {
            return Optional.empty();
        }
        var card = card(getTranslation("card.heating"), flame(), "heating");
        if (circuit != null) {
            var room = live("temperature.room_circuit", circuit, "°C").or(() -> menu(beside(circuit, "Room temperature")));
            var target = live("temperature.room_target", circuit, "°C").or(() -> menu(beside(circuit, "Room temp. target")));
            room.ifPresent(r -> card.add(gauge(r, number(r), 10, 30, target(target),
                    "#ef4444")));
            below(circuit, "Operating mode").ifPresent(mode -> card.add(chip(VaadinIcon.CALENDAR_CLOCK, menu(word(mode)))));
        }
        if (home != null) {
            live("temperature.outside", home, "°C").or(() -> menu(layer(home, "°C", 2, 1)))
                    .ifPresent(t -> card.add(row(VaadinIcon.CLOUD, getTranslation("row.outside"), t)));
        }
        faultBadge(card, screens, "Sensor fault", "fault");
        return Optional.of(card);
    }

    private Optional<Component> hotWater(Map<String, Screen> screens) {
        Screen water = screens.get("Hot water");
        if (water == null) {
            return Optional.empty();
        }
        var card = card(getTranslation("card.hot-water"), drop(), "hot-water");
        var temperature = live("temperature.hot_water", water, "°C").or(() -> menu(beside(water, "Hot water temp.")));
        // NaN: the program locks hot water, there is no target (and the menus' older number would be wrong); like
        // live(), only while the round is newer than the screen
        Double liveTarget = fresh && (water.readAt() == null || round.at().isAfter(water.readAt()))
                ? round.values().get("temperature.hot_water_target") : null;
        var target = liveTarget != null && liveTarget.isNaN() ? Optional.<String>empty()
                : live("temperature.hot_water_target", water, "°C").or(() -> menu(beside(water, "Hot water target")));
        temperature.ifPresent(t -> card.add(gauge(t, number(t), 20, 80,
                target(target), "#0d9488")));
        // the fresh water side of the tank: the flows are what runs at the moment of the reading, mostly 0
        tankRow(card, screens, "Tank measurement 4", "Temperature hot water", VaadinIcon.LEVEL_DOWN, "row.hot-water-outlet");
        Screen tank3 = screens.get("Tank measurement 3");
        live("temperature.drinking_water", tank3, "°C")
                .or(() -> menu(Optional.ofNullable(tank3).flatMap(s -> under(s, "Temperature drinking water"))))
                .ifPresent(v -> card.add(row(VaadinIcon.DROP, getTranslation("row.drinking-water"), v)));
        tankRow(card, screens, "Tank measurement 3", "Drinking water flow", VaadinIcon.ARROWS_LONG_RIGHT,
                "row.drinking-water-flow");
        Screen tank4 = screens.get("Tank measurement 4");
        live("flow.drinking_water_max", tank4, "l/min")
                .or(() -> menu(Optional.ofNullable(tank4).flatMap(s -> under(s, "Maximum water flow"))))
                .ifPresent(v -> card.add(row(VaadinIcon.TRENDING_UP, getTranslation("row.max-flow"), v)));
        var modes = new LinkedHashSet<String>();
        for (String name : List.of("Hot water times 1", "Hot water times 2", "Circulation times")) {
            Optional.ofNullable(screens.get(name)).map(Dashboard::program).ifPresent(p -> {
                card.add(timeline(withMark(new Span(getTranslation(name.startsWith("Circulation")
                        ? "timeline.circulation" : "timeline.hot-water") + " · " + days(p.days())), fresh), p));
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
        faultBadge(card, screens, "Fault hot water", "fault");
        // only a message gets a badge: a second "no message" badge does not fit beside the title and wraps
        if (!Optional.ofNullable(screens.get("Message hot water")).map(HeatingValues::fault).orElse("").isEmpty()) {
            faultBadge(card, screens, "Message hot water", "fault.message");
        }
        return Optional.of(card);
    }

    private Optional<Component> solar(Map<String, Screen> screens) {
        Screen solar = screens.get("Solar");
        if (solar == null) {
            return Optional.empty();
        }
        var card = card(getTranslation("card.solar"), sun(), "solar");
        live("temperature.collector", solar, "°C").or(() -> menu(beside(solar, "Collector"))).ifPresent(c -> card.add(gauge(c, number(c), -20, 120, getTranslation("gauge.collector"), "#eab308")));
        live("energy.solar_today", solar, "kWh").or(() -> menu(beside(solar, "Today"))).ifPresent(v -> card.add(row(VaadinIcon.FLASH, getTranslation("row.today"), v)));
        live("energy.solar_total", solar, "kWh").or(() -> menu(beside(solar, "Total"))).ifPresent(v -> card.add(row(VaadinIcon.BAR_CHART, getTranslation("row.total"), v)));
        faultBadge(card, screens, "Solar fault", "fault");
        // the weather has its own hourly fetch: only its rows follow it, so the gauges don't fill in again
        var weatherRows = new ArrayList<Component>();
        Signal.effect(card, () -> {
            Weather.Now now = weather.get();
            weatherRows.forEach(card::remove);
            weatherRows.clear();
            if (now != null) {
                String key = weatherKey(now.code(), now.day());
                weatherRows.add(row(weatherIcon(now.code(), now.day()), getTranslation(key),
                        Math.round(now.temperature()) + " °C"));
                weatherRows.add(row(VaadinIcon.SUN_RISE, getTranslation("row.sun"),
                        "↑ " + now.sunrise() + " ↓ " + now.sunset()));
                // CC BY 4.0 asks for the source
                var source = new Anchor("https://open-meteo.com/", getTranslation("weather.source"));
                source.setTarget(AnchorTarget.BLANK);
                source.getElement().setAttribute("rel", "noopener");
                source.addClassName("attribution");
                weatherRows.add(source);
                weatherRows.forEach(card::add);
            }
        });
        return Optional.of(card);
    }

    /** The translation key of a WMO weather code as Open-Meteo sends it, grouped as on the owner's desktop panel. */
    static String weatherKey(int code, boolean day) {
        return switch (code) {
            case 0 -> day ? "weather.clear" : "weather.clear-night";
            case 1, 2 -> "weather.partly-cloudy";
            case 3 -> "weather.overcast";
            case 45, 48 -> "weather.fog";
            case 51, 52, 53, 54, 55, 56, 57, 61 -> "weather.drizzle";
            case 63, 64, 65, 66, 67, 80, 81, 82 -> "weather.rain";
            case 71, 72, 73, 74, 75, 76, 77, 85, 86 -> "weather.snow";
            case 95, 96, 97, 98, 99 -> "weather.thunderstorm";
            default -> "weather.cloudy";
        };
    }

    static VaadinIcon weatherIcon(int code, boolean day) {
        return WEATHER_ICONS.getOrDefault(weatherKey(code, day), VaadinIcon.CLOUD);
    }

    private Optional<Component> tank(Map<String, Screen> screens) {
        Screen tank = screens.get("Tank");
        if (tank == null) {
            return Optional.empty();
        }
        var card = card(getTranslation("card.tank"), tankIcon(), "tank");
        List<String> layers = Stream.of("temperature.buffer_top", "temperature.buffer_middle", "temperature.buffer_bottom")
                .map(k -> live(k, tank, "°C")).flatMap(Optional::stream).toList();
        if (layers.size() < 3) {
            layers = numbers(tank, "°C").stream().map(t -> menu(t.text())).toList(); // top, middle, bottom
        }
        if (!layers.isEmpty()) {
            var graphic = new Div();
            graphic.addClassName("tank-graphic");
            // colour each layer by its temperature: 30 °C blue to 70 °C red
            graphic.getStyle().set("background", "linear-gradient(" + layers.stream()
                    .map(l -> "hsl(" + Math.round(240 * (1 - clamp((number(l) - 30) / 40))) + " 85% 55%)")
                    .collect(Collectors.joining(", ")) + ")");
            var labels = new Div();
            labels.addClassName("tank-layers");
            layers.forEach(l -> labels.add(withMark(shown(l), isMenu(l)))); // the layers have no key of their own
            var tankRow = new Div(graphic, labels);
            tankRow.addClassName("tank-row");
            card.add(tankRow);
        }
        Screen measurement = screens.get("Tank measurement");
        live("temperature.buffer_target", measurement, "°C")
                .or(() -> menu(Optional.ofNullable(measurement).flatMap(m -> beside(m, "Target temp. buffer"))))
                .ifPresent(v -> card.add(row(VaadinIcon.DASHBOARD, getTranslation("row.buffer-target"), v)));
        tankRow(card, screens, "Tank measurement 2", "Temperature heating water", VaadinIcon.FIRE, "row.heating-water");
        tankRow(card, screens, "Tank measurement 2", "Heating water flow", VaadinIcon.ARROWS_LONG_RIGHT,
                "row.heating-water-flow");
        faultBadge(card, screens, "Sensor fault", "fault");
        return Optional.of(card);
    }

    /** A value from the tank pages; their labels take two lines, see {@link #under}. */
    private void tankRow(Div card, Map<String, Screen> screens, String page, String label, VaadinIcon icon, String key) {
        menu(Optional.ofNullable(screens.get(page)).flatMap(s -> under(s, label)))
                .ifPresent(v -> card.add(row(icon, getTranslation(key), v)));
    }

    /**
     * The badge of a fault page in the card's title row: "No fault" ({@code key}.none) while it shows dashes, else a
     * warning with the value as sent, unlocalized: its format is unknown, and a code like "1234" must not become "1.234".
     */
    private void faultBadge(Div card, Map<String, Screen> screens, String page, String key) {
        faultBadge(card, Optional.ofNullable(screens.get(page)).map(HeatingValues::fault), key);
    }

    private void faultBadge(Div card, Optional<String> value, String key) {
        value.ifPresent(fault -> {
            var badge = fault.isEmpty()
                    ? new Span(VaadinIcon.CHECK_CIRCLE_O.create(), new Span(getTranslation(key + ".none")))
                    : new Span(VaadinIcon.WARNING.create(), new Span(getTranslation(key)), new Span(fault.strip()));
            badge.addClassName("fault-badge");
            badge.setClassName("warning", !fault.isEmpty());
            ((Div) card.getComponentAt(0)).add(badge); // the title row, see card()
        });
    }

    private Optional<Component> boiler(Map<String, Screen> screens, List<Meter> history) {
        Screen boiler = screens.get("Boiler");
        if (boiler == null) {
            return Optional.empty();
        }
        var card = card(getTranslation("card.boiler"), boilerIcon(), "boiler");
        var liveStatus = live("boiler.on", boiler, "").map(v -> v.startsWith("1") ? "On" : "Off");
        liveStatus.or(() -> below(boiler, "Status")).ifPresent(s -> {
            card.add(chip(VaadinIcon.POWER_OFF, liveStatus.isPresent() ? word(s) + LIVE : menu(word(s))));
            card.setClassName("on", s.equals("On")); // the flame only flickers while the boiler burns
        });
        numbers(boiler, "bar").stream().findFirst()
                .ifPresent(p -> card.add(gauge(menu(p.text()), number(p.text()), 0, 3, getTranslation("gauge.pressure"), "#2563eb")));
        // flow at the top, return below
        live("temperature.boiler_flow", boiler, "°C").or(() -> menu(layer(boiler, "°C", 2, 0)))
                .ifPresent(t -> card.add(row(VaadinIcon.ARROW_UP, getTranslation("row.flow"), t)));
        live("temperature.boiler_return", boiler, "°C").or(() -> menu(layer(boiler, "°C", 2, 1)))
                .ifPresent(t -> card.add(row(VaadinIcon.ARROW_DOWN, getTranslation("row.return"), t)));
        Screen meter = screens.get("Boiler meter");
        if (meter != null) {
            var hours = live("boiler.operating.hours", meter, "h").or(() -> menu(beside(meter, "boilers")));
            var starts = live("boiler.starts", meter, "").or(() -> menu(beside(meter, "starts")));
            hours.ifPresent(v -> {
                var row = row(VaadinIcon.HOURGLASS, getTranslation("row.operating-hours"), v);
                count(v).map(h -> duration(h, (key, n) -> getTranslation(key, n))).filter(d -> !d.isEmpty())
                        .ifPresent(d -> {
                            var hint = new Span(d);
                            hint.addClassName("hint");
                            row.add(hint);
                        });
                card.add(row);
            });
            starts.ifPresent(v -> card.add(row(VaadinIcon.RECYCLE, getTranslation("row.starts"), v)));
            hours.flatMap(HeatingValues::count).ifPresent(h -> starts.flatMap(HeatingValues::count).filter(s -> s > 0)
                    .ifPresent(s -> card.add(row(VaadinIcon.TIMER, getTranslation("row.per-start"),
                            isMenu(hours.get()) || isMenu(starts.get()) ? menu(perStart(h, s, Locale.ROOT))
                                    : perStart(h, s, Locale.ROOT)))));
            startsWithin(history, Duration.ofDays(1)).ifPresent(n -> card.add(
                    row(VaadinIcon.CALENDAR_CLOCK, getTranslation("row.starts-day"), Long.toString(n))));
            startsWithin(history, Duration.ofDays(7)).ifPresent(n -> card.add(
                    row(VaadinIcon.CALENDAR, getTranslation("row.starts-week"), Long.toString(n))));
        }
        // the live code tells only whether there is a fault: its text stays the screen's, blank while it has none
        Screen faultPage = screens.get("Boiler fault");
        var fault = Optional.ofNullable(faultPage).map(HeatingValues::fault);
        faultBadge(card, live("fault.boiler", faultPage, "")
                .map(v -> v.startsWith("0") ? "" : fault.filter(f -> !f.isEmpty()).orElse(" ")).or(() -> fault),
                "fault");
        return Optional.of(card);
    }

    /**
     * How often the boiler started in the {@code window} up to the newest meter reading: its starts minus those of the
     * newest reading at least {@code window} older. Empty while the history is shorter than the window, when a
     * counter can't be read, and after a counter reset.
     */
    static Optional<Long> startsWithin(List<Meter> history, Duration window) {
        Optional<Meter> latest = history.stream().max(Comparator.comparing(Meter::read));
        if (latest.isEmpty()) {
            return Optional.empty();
        }
        Instant cutoff = latest.get().read().minus(window);
        return history.stream().filter(m -> !m.read().isAfter(cutoff)).max(Comparator.comparing(Meter::read))
                .flatMap(base -> starts(latest.get()).flatMap(now -> starts(base).map(then -> now - then)))
                .filter(n -> n >= 0);
    }

    private static Optional<Long> starts(Meter meter) {
        return meter.starts() != null ? Optional.of(meter.starts())
                : Optional.ofNullable(meter.screen()).flatMap(s -> beside(s, "starts")).flatMap(HeatingValues::count);
    }

    /** "5,7 °C" as "5.7 °C" in English, "15931 h" as "15.931 h" in German; decimals and unit stay, anything else too. */
    static String localized(String text, Locale locale) {
        Matcher m = NUMBER.matcher(text);
        if (!m.matches()) {
            return text;
        }
        int decimals = m.group(2) == null ? 0 : m.group(2).length();
        var format = NumberFormat.getInstance(locale);
        format.setMinimumFractionDigits(decimals);
        format.setMaximumFractionDigits(decimals);
        return format.format(new BigDecimal(m.group(1) + (decimals > 0 ? "." + m.group(2) : "")))
                + (m.group(3) == null ? "" : m.group(3));
    }

    private String localized(String text) {
        return localized(text, getLocale());
    }

    /**
     * Hours as "≈ 1 Jahr 10 Monate" (a month is 730.5 h on average), under a month as days; "" under half a day.
     * {@code say} is {@code getTranslation}.
     */
    static String duration(long hours, BiFunction<String, Long, String> say) {
        if (hours < 730.5) {
            long days = Math.round(hours / 24.0);
            return days == 0 ? "" : "≈ " + say.apply("duration.days", days);
        }
        long months = Math.round(hours / 730.5);
        var parts = new ArrayList<String>();
        if (months >= 12) {
            parts.add(say.apply("duration.years", months / 12));
        }
        if (months % 12 > 0) {
            parts.add(say.apply("duration.months", months % 12));
        }
        return "≈ " + String.join(" ", parts);
    }

    /** How long the burner runs per start on average: "45 min" under 90 minutes, else hours such as "2,1 h". */
    static String perStart(long hours, long starts, Locale locale) {
        double minutes = hours * 60.0 / starts;
        return minutes < 90 ? Math.round(minutes) + " min" : String.format(locale, "%.1f h", minutes / 60);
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

    /** The opening of every card icon: one rounded line style, in the card's colour (styles.css). */
    private static final String LINE_SVG = "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" "
            + "stroke-width=\"1.8\" stroke-linecap=\"round\" stroke-linejoin=\"round\" aria-hidden=\"true\" class=\"";

    /** A flame with a small one inside; the flame flickers, see styles.css. */
    private static Html flame() {
        return new Html(LINE_SVG + """
                flame-icon"><g class="flame">\
                <path d="M12 21a6.5 6.5 0 0 1-6.5-6.5c0-2.6 1.3-4.5 2.9-6 .2 1.6 1 2.8 2.2 3.4C10.2 8.4 11.6 5.2 14.2 3\
                c.3 2.6 1.6 4.4 2.9 6 1.1 1.4 1.4 3.1 1.4 5.5A6.5 6.5 0 0 1 12 21z"/>\
                <path d="M12 21a2.6 2.6 0 0 1-2.6-2.6c0-1.5 1.2-2.6 2.6-4.2 1.4 1.6 2.6 2.7 2.6 4.2A2.6 2.6 0 0 1 12 21z"/>\
                </g></svg>""");
    }

    /** A drop of water; the drop drips, see styles.css. */
    private static Html drop() {
        return new Html(LINE_SVG + """
                drop-icon"><path d="M12 3c3.5 4.2 6 7.6 6 11a6 6 0 0 1-12 0c0-3.4 2.5-6.8 6-11z"/>\
                <path d="M9.3 14.6a2.9 2.9 0 0 0 2.4 2.8"/></svg>""");
    }

    /** The boiler: its casing with a display and a flame that flickers only while it burns, see styles.css. */
    private static Html boilerIcon() {
        return new Html(LINE_SVG + """
                boiler-icon"><rect x="5" y="2.5" width="14" height="19" rx="3.5"/><path d="M9 6.5h6"/>\
                <g class="flame"><path d="M12 18.5a2.8 2.8 0 0 1-2.8-2.8c0-1.7 1.3-2.8 2.8-4.7 1.5 1.9 2.8 3 2.8 4.7\
                A2.8 2.8 0 0 1 12 18.5z"/></g></svg>""");
    }

    /** The tank graphic in small: a capsule that fills up from empty, see styles.css. */
    private static Html tankIcon() {
        return new Html(LINE_SVG + """
                tank-icon"><rect class="tank-fill" x="8.6" y="4.1" width="6.8" height="15.8" rx="3.4" stroke="none"/>\
                <rect x="6.5" y="2" width="11" height="20" rx="5.5"/></svg>""");
    }

    /** A plain sun; only the rays move, see styles.css. */
    private static Html sun() {
        return new Html(LINE_SVG + """
                sun"><circle cx="12" cy="12" r="4"/>\
                <g class="sun-rays"><path d="M12 2v2M12 20v2M2 12h2M20 12h2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4\
                M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></g></svg>""");
    }

    private static Div card(String title, Component icon, String theme) {
        // the wrapper carries the icon's animation (sun waves, flame flicker, ...), see styles.css
        var symbol = new Span(icon);
        symbol.addClassName("card-icon");
        var head = new Div(new H3(symbol, new Span(title))); // the title row, also holds the fault badges
        head.addClassName("card-head");
        var card = new Div(head);
        card.addClassNames("card", theme);
        return card;
    }

    /** A 270° ring filled from {@code min} to {@code max}, with the value in the middle and the scale at its ends. */
    private Component gauge(String value, double number, double min, double max, String caption,
            String color) {
        var ring = new Div(shown(value), scaleEnd("gauge-min", min), scaleEnd("gauge-max", max),
                withMark(shown(caption), isMenu(value) || isMenu(caption)));
        ring.addClassName("gauge");
        ring.getElement().setAttribute("role", "meter")
                .setAttribute("aria-valuemin", String.valueOf(min))
                .setAttribute("aria-valuemax", String.valueOf(max))
                .setAttribute("aria-valuenow", String.valueOf(number))
                .setAttribute("aria-valuetext", spoken(value) + (isMenu(caption) ? ", " + spoken(caption) : ""));
        ring.getStyle().set("--p", String.format(Locale.ROOT, "%.3f", clamp((number - min) / (max - min))))
                .set("--c", color);
        return ring;
    }

    /** A value as screen readers hear it: an asterisk is read out as what it means. */
    private String spoken(String value) {
        return localized(strip(value)) + (isMenu(value) ? " (" + getTranslation("menu.mark") + ")" : "");
    }

    /** shortcut: whole numbers only, enough while every scale starts and ends on one */
    private static Span scaleEnd(String className, double value) {
        var end = new Span(Long.toString(Math.round(value)));
        end.addClassNames("gauge-end", className);
        return end;
    }

    private Div row(VaadinIcon icon, String label, String value) {
        var row = new Div(icon.create(), withMark(new Span(label), isMenu(value)), shown(value));
        row.addClassName("value-row");
        return row;
    }

    /** A value side by side with others on one line; the label may be empty. */
    private Component fact(VaadinIcon icon, String label, String value) {
        var text = shown(value);
        text.addClassName("value");
        // without a label the asterisk sits beside the icon
        var fact = label.isEmpty() ? new Span(icon.create(), withMark(new Span(), isMenu(value)), text)
                : new Span(icon.create(), withMark(new Span(label), isMenu(value)), text);
        fact.addClassName("fact");
        return fact;
    }

    private Component chip(VaadinIcon icon, String text) {
        var chip = new Span(icon.create(), withMark(shown(text), isMenu(text)));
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
    private static Component timeline(Span label, Program program) {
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
        Tooltip.forComponent(bar).setText(s.stream()
                .map(x -> String.format("%d:%02d %s", x.minute() / 60, x.minute() % 60, x.mode()))
                .collect(Collectors.joining(", ")));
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
            default -> "var(--mode-off, #e5e7eb)"; // Locked and anything unknown; a light or dark empty stretch, styles.css
        };
    }

    private static String percent(int minute) {
        return String.format(Locale.ROOT, "%.2f%%", minute * 100.0 / (24 * 60));
    }

    private static Optional<Text> sameRow(Screen screen, Text value) {
        return screen.texts().stream().filter(t -> t != value && Math.abs(t.y() - value.y()) <= 4 && t.x() > value.x())
                .min(Comparator.comparingInt(Text::x));
    }

    private static double clamp(double v) {
        return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v));
    }
}
