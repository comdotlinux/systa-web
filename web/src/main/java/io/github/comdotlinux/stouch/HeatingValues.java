// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch;

import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The numbers of a reading, found on the tour's screens by label position (SystaComfort II, V2.16.1, English), for the
 * metrics and {@code readings.jsonl}; the dashboard finds its values with the same helpers. A value that can't be found
 * is left out rather than guessed.
 */
public final class HeatingValues {

    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:,\\d+)?");
    /** A counter such as the boiler's "15931 h" or "21445": a whole number, then its unit if any. */
    public static final Pattern COUNT = Pattern.compile("(\\d{1,12})(\\D*)");
    /**
     * The unit of each group of keys: {@code temperature.room} is the gauge {@code systa.temperature} with the tag
     * {@code sensor=room}. The {@code fault} keys are the gauge {@code systa.fault} with the tag {@code area}. Keys of
     * other groups, such as {@code boiler.starts}, are gauges of their own without a unit.
     */
    public static final Map<String, String> UNITS = Map.of("temperature", "celsius", "flow", "liters_per_minute",
            "energy", "kilowatt_hours", "pressure", "bar");

    private HeatingValues() {
    }

    /** The values of the screens, keyed like {@code temperature.room}, in a fixed order. */
    public static Map<String, Double> from(Collection<Screen> read) {
        Map<String, Screen> screens = read.stream().collect(Collectors.toMap(Screen::name, s -> s, (a, b) -> b));
        var values = new LinkedHashMap<String, Double>();
        Screen home = screens.get("Home");
        Screen boiler = screens.get("Boiler");
        Screen meter = screens.get("Boiler meter");
        layers(values, home, "°C", "temperature.room", "temperature.outside"); // the room above, outside below
        at(values, "temperature.room_circuit", screens.get("Heating circuit"), HeatingValues::beside, "Room temperature");
        at(values, "temperature.room_target", screens.get("Heating circuit"), HeatingValues::beside, "Room temp. target");
        at(values, "temperature.hot_water", screens.get("Hot water"), HeatingValues::beside, "Hot water temp.");
        at(values, "temperature.hot_water_target", screens.get("Hot water"), HeatingValues::beside, "Hot water target");
        at(values, "temperature.hot_water_outlet", screens.get("Tank measurement 4"), HeatingValues::under,
                "Temperature hot water");
        at(values, "temperature.drinking_water", screens.get("Tank measurement 3"), HeatingValues::under,
                "Temperature drinking water");
        at(values, "temperature.heating_water", screens.get("Tank measurement 2"), HeatingValues::under,
                "Temperature heating water");
        at(values, "temperature.collector", screens.get("Solar"), HeatingValues::beside, "Collector");
        layers(values, screens.get("Tank"), "°C", "temperature.buffer_top", "temperature.buffer_middle",
                "temperature.buffer_bottom");
        at(values, "temperature.buffer_target", screens.get("Tank measurement"), HeatingValues::beside,
                "Target temp. buffer");
        at(values, "temperature.tank_target", screens.get("Tank measurement 4"), HeatingValues::under,
                "Target temperature");
        layers(values, boiler, "°C", "temperature.boiler_flow", "temperature.boiler_return"); // flow at the top
        at(values, "flow.drinking_water", screens.get("Tank measurement 3"), HeatingValues::under, "Drinking water flow");
        at(values, "flow.heating_water", screens.get("Tank measurement 2"), HeatingValues::under, "Heating water flow");
        at(values, "flow.drinking_water_max", screens.get("Tank measurement 4"), HeatingValues::under,
                "Maximum water flow");
        at(values, "energy.solar_today", screens.get("Solar"), HeatingValues::beside, "Today");
        at(values, "energy.solar_total", screens.get("Solar"), HeatingValues::beside, "Total");
        layers(values, boiler, "bar", "pressure.boiler");
        if (boiler != null) {
            below(boiler, "Status").ifPresent(s -> values.put("boiler.on", s.equals("On") ? 1.0 : 0.0));
        }
        if (meter != null) {
            beside(meter, "boilers").flatMap(HeatingValues::count)
                    .ifPresent(h -> values.put("boiler.operating.hours", h.doubleValue()));
            beside(meter, "starts").flatMap(HeatingValues::count)
                    .ifPresent(n -> values.put("boiler.starts", n.doubleValue()));
        }
        faulty(values, "fault.sensor", screens.get("Sensor fault"));
        faulty(values, "fault.boiler", screens.get("Boiler fault"));
        faulty(values, "fault.solar", screens.get("Solar fault"));
        faulty(values, "fault.hot_water", screens.get("Fault hot water"));
        faulty(values, "fault.hot_water_message", screens.get("Message hot water"));
        return values;
    }

    /** 1 while the fault page shows a fault, else 0. */
    private static void faulty(Map<String, Double> values, String key, Screen page) {
        if (page != null) {
            values.put(key, fault(page).isEmpty() ? 0.0 : 1.0);
        }
    }

    /**
     * The fault on a fault page (its title "System", its label, then the value) as sent, or "" while the value is
     * only dashes ("--", "----"). Only empty pages were seen (2026-12-09): all texts after the label count.
     */
    public static String fault(Screen page) {
        String value = byPosition(page).stream().skip(2).map(Text::text).collect(Collectors.joining(" ")).strip();
        return value.replace("-", "").isBlank() ? "" : value;
    }

    private static void at(Map<String, Double> values, String key, Screen screen,
            BiFunction<Screen, String, Optional<String>> where, String label) {
        if (screen != null) {
            where.apply(screen, label).ifPresent(text -> values.put(key, number(text)));
        }
    }

    /** The values with {@code unit} top to bottom, one per key; none unless there are exactly as many as keys. */
    private static void layers(Map<String, Double> values, Screen screen, String unit, String... keys) {
        List<Text> found = screen == null ? List.of() : numbers(screen, unit);
        if (found.size() == keys.length) {
            for (int i = 0; i < keys.length; i++) {
                values.put(keys[i], number(found.get(i).text()));
            }
        }
    }

    /** The number on the same row as {@code label}, to its right. */
    public static Optional<String> beside(Screen screen, String label) {
        return find(screen, label).flatMap(l -> screen.texts().stream()
                .filter(t -> t.x() > l.x() && Math.abs(t.y() - l.y()) <= 4 && NUMBER.matcher(t.text()).find())
                .findFirst().map(Text::text));
    }

    /**
     * The number on the line below {@code label}: a long label goes on two lines, such as "Temperature hot water" over
     * "TWW", and its value sits beside the second.
     */
    public static Optional<String> under(Screen screen, String label) {
        return find(screen, label).flatMap(l -> screen.texts().stream()
                .filter(t -> t.x() > l.x() && t.y() > l.y() + 4 && t.y() <= l.y() + 30 && NUMBER.matcher(t.text()).find())
                .findFirst().map(Text::text));
    }

    /** The text just below {@code label}, such as the operating mode under "Operating mode". */
    public static Optional<String> below(Screen screen, String label) {
        return find(screen, label).flatMap(l -> screen.texts().stream()
                .filter(t -> t.y() > l.y() && t.y() <= l.y() + 40 && Math.abs(t.x() - l.x()) <= 20)
                .min(Comparator.comparingInt(Text::y)).map(Text::text));
    }

    /** Texts with {@code unit}, top to bottom. */
    public static List<Text> numbers(Screen screen, String unit) {
        return byPosition(screen).stream().filter(t -> t.text().endsWith(unit) && NUMBER.matcher(t.text()).find())
                .toList();
    }

    public static List<Text> byPosition(Screen screen) {
        return screen.texts().stream().sorted(Comparator.comparingInt(Text::y).thenComparingInt(Text::x)).toList();
    }

    public static Optional<Text> find(Screen screen, String label) {
        return screen.texts().stream().filter(t -> t.text().equals(label)).findFirst();
    }

    /** "21,9 °C" → 21.9 */
    public static double number(String text) {
        Matcher m = NUMBER.matcher(text);
        return m.find() ? Double.parseDouble(m.group().replace(',', '.')) : Double.NaN;
    }

    public static Optional<Long> count(String text) {
        Matcher m = COUNT.matcher(text);
        return m.matches() ? Optional.of(Long.parseLong(m.group(1))) : Optional.empty();
    }
}
