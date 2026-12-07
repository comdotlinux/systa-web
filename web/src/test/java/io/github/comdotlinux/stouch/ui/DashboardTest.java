package io.github.comdotlinux.stouch.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.vaadin.flow.component.icon.VaadinIcon;
import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession.Meter;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import io.github.comdotlinux.stouch.HeatingValues;
import io.github.comdotlinux.stouch.ui.Dashboard.Switch;
import java.text.MessageFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.function.BiFunction;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Text positions as the controller sends them (recorded 2026-12-05). */
class DashboardTest {

    static final Screen HEATING = new Screen("Heating circuit", "21:09", List.of(
            new Text(15, 28, "Heating circuit"), new Text(20, 53, "Room temperature"), new Text(300, 52, "21,9 °C"),
            new Text(20, 87, "Room temp. target"), new Text(300, 86, "20,0 °C"),
            new Text(159, 155, "Operating mode"), new Text(155, 181, "Heating program 1")));

    static final Screen MEASUREMENT = new Screen("Tank measurement", "21:10", List.of(
            new Text(20, 53, "Buffer temperature"), new Text(20, 77, "hot water TWO"), new Text(300, 76, "64,8 °C"),
            new Text(20, 110, "Buffer temperature"), new Text(20, 134, "top TPO"), new Text(300, 133, "64,0 °C"),
            new Text(20, 167, "Target temp. buffer"), new Text(300, 166, "67,1 °C")));

    // the next tank pages (recorded 2026-12-06): long labels on two lines, the value beside the second
    static final Screen TANK_2 = new Screen("Tank measurement 2", "14:30", List.of(
            new Text(20, 53, "Buffer temperature"), new Text(20, 77, "bottom TPU"), new Text(300, 76, "56,0 °C"),
            new Text(20, 110, "Temperature heating water"), new Text(20, 134, "sensor S1"),
            new Text(300, 133, "42,8 °C"), new Text(20, 167, "Heating water flow"), new Text(20, 191, "sensor S1"),
            new Text(300, 190, "0,0 l/min")));

    static final Screen TANK_3 = new Screen("Tank measurement 3", "14:30", List.of(
            new Text(20, 53, "Temperature drinking water"), new Text(20, 77, "sensor S2"), new Text(300, 76, "46,8 °C"),
            new Text(20, 110, "Drinking water flow"), new Text(20, 134, "sensor S2"), new Text(300, 133, "0,3 l/min")));

    static final Screen TANK_4 = new Screen("Tank measurement 4", "14:31", List.of(
            new Text(20, 53, "Temperature hot water"), new Text(20, 77, "TWW"), new Text(300, 76, "41,5 °C"),
            new Text(20, 110, "Maximum water flow"), new Text(20, 134, "drinking water"), new Text(300, 133, "17,4 l/min"),
            new Text(20, 167, "Target temperature"), new Text(20, 191, "tank"), new Text(300, 190, "57,3 °C")));

    static final Screen TIMES = new Screen("Hot water times 2", "21:10", List.of(
            new Text(31, 28, "Hot water prog."), new Text(20, 53, "Sa Su"), new Text(85, 87, "5:30"),
            new Text(130, 87, "Comfort"), new Text(85, 121, "23:00"), new Text(130, 121, "Locked"),
            new Text(85, 155, "--:--"), new Text(130, 155, "---")));

    @Test
    void values_pair_with_the_label_on_their_row() {
        assertThat(HeatingValues.beside(HEATING, "Room temperature")).contains("21,9 °C");
        assertThat(HeatingValues.beside(HEATING, "Room temp. target")).contains("20,0 °C");
        assertThat(HeatingValues.beside(MEASUREMENT, "top TPO")).contains("64,0 °C");
        assertThat(HeatingValues.beside(MEASUREMENT, "Target temp. buffer")).contains("67,1 °C");
        assertThat(HeatingValues.beside(HEATING, "Missing label")).isEmpty();
    }

    @Test
    void a_label_on_two_lines_pairs_with_the_value_beside_its_second_line() {
        assertThat(HeatingValues.under(TANK_2, "Temperature heating water")).contains("42,8 °C");
        assertThat(HeatingValues.under(TANK_2, "Heating water flow")).contains("0,0 l/min");
        assertThat(HeatingValues.under(TANK_4, "Maximum water flow")).contains("17,4 l/min");
        assertThat(HeatingValues.under(TANK_4, "Missing label")).isEmpty();
    }

    @Test
    void the_operating_mode_is_the_text_below_its_label() {
        assertThat(HeatingValues.below(HEATING, "Operating mode")).contains("Heating program 1");
    }

    @Test
    void program_screens_give_days_and_switching_times_without_empty_slots() {
        var program = Dashboard.program(TIMES);

        assertThat(program.days()).isEqualTo("Sa Su");
        assertThat(program.switches()).containsExactly(new Switch(330, "Comfort"), new Switch(1380, "Locked"));
    }

    @Test
    void a_screen_without_its_english_label_means_the_controller_speaks_another_language() {
        var german = new Screen("Heating circuit", "21:09", List.of(
                new Text(20, 53, "Raumtemperatur"), new Text(300, 52, "21,9 °C")));

        assertThat(Dashboard.labelsMissing(Map.of("Heating circuit", HEATING, "Tank measurement", MEASUREMENT)))
                .isFalse();
        assertThat(Dashboard.labelsMissing(Map.of("Hot water times 2", TIMES))).isFalse(); // no expected label
        assertThat(Dashboard.labelsMissing(Map.of("Heating circuit", german))).isTrue();
        assertThat(Dashboard.labelsMissing(Map.of())).isFalse();
    }

    @Test
    void boiler_hours_read_as_years_and_months_or_days_and_the_run_per_start_as_minutes_or_hours() {
        var german = ResourceBundle.getBundle("vaadin-i18n.translations", Locale.GERMAN);
        BiFunction<String, Long, String> say = (key, n) ->
                new MessageFormat(german.getString(key), Locale.GERMAN).format(new Object[] {n});

        assertThat(Dashboard.duration(15931, say)).isEqualTo("≈ 1 Jahr 10 Monate");
        assertThat(Dashboard.duration(17532, say)).isEqualTo("≈ 2 Jahre");
        assertThat(Dashboard.duration(8766, say)).isEqualTo("≈ 1 Jahr");
        assertThat(Dashboard.duration(3653, say)).isEqualTo("≈ 5 Monate");
        assertThat(Dashboard.duration(800, say)).isEqualTo("≈ 1 Monat");
        assertThat(Dashboard.duration(700, say)).isEqualTo("≈ 29 Tage"); // under a month: days
        assertThat(Dashboard.duration(24, say)).isEqualTo("≈ 1 Tag");
        assertThat(Dashboard.duration(11, say)).isEmpty(); // would round to 0 days
        assertThat(Dashboard.duration(0, say)).isEmpty();

        assertThat(Dashboard.perStart(15931, 21445, Locale.GERMAN)).isEqualTo("45 min");
        assertThat(Dashboard.perStart(3000, 1000, Locale.GERMAN)).isEqualTo("3,0 h");
        assertThat(Dashboard.perStart(3, 2, Locale.ENGLISH)).isEqualTo("1.5 h"); // 90 min
    }

    @Test
    void weather_codes_read_as_a_word_in_both_languages_with_an_icon() {
        var german = ResourceBundle.getBundle("vaadin-i18n.translations", Locale.GERMAN);
        var english = ResourceBundle.getBundle("vaadin-i18n.translations", Locale.ENGLISH);
        BiFunction<Integer, Boolean, String> seen = (code, day) -> {
            String key = Dashboard.weatherKey(code, day);
            VaadinIcon icon = Dashboard.weatherIcon(code, day);
            return german.getString(key) + " / " + english.getString(key) + " " + icon;
        };

        assertThat(seen.apply(0, true)).isEqualTo("Sonnig / Sunny SUN_O");
        assertThat(seen.apply(0, false)).isEqualTo("Klar / Clear MOON_O");
        assertThat(seen.apply(2, true)).isEqualTo("Leicht bewölkt / Partly cloudy CLOUD_O");
        assertThat(seen.apply(3, true)).isEqualTo("Bedeckt / Overcast CLOUD");
        assertThat(seen.apply(48, true)).isEqualTo("Nebel / Fog CLOUD");
        assertThat(seen.apply(61, true)).isEqualTo("Nieselregen / Drizzle UMBRELLA");
        assertThat(seen.apply(65, true)).isEqualTo("Regen / Rain UMBRELLA");
        assertThat(seen.apply(75, false)).isEqualTo("Schnee / Snow ASTERISK");
        assertThat(seen.apply(95, true)).isEqualTo("Gewitter / Thunderstorm BOLT");
        assertThat(seen.apply(100, true)).isEqualTo("Bewölkt / Cloudy CLOUD"); // not a WMO code Open-Meteo sends
    }

    // the boiler meter history: one entry per complete reading

    static final Instant NOW = Instant.parse("2026-12-06T12:00:00Z");
    static final Duration DAY = Duration.ofDays(1);
    static final Duration WEEK = Duration.ofDays(7);

    static Meter meter(Instant read, String starts) {
        return new Meter(read, new Screen("Boiler meter", "", List.of(new Text(20, 77, "boilers"),
                new Text(300, 76, "15931 h"), new Text(20, 134, "starts"), new Text(300, 133, starts))));
    }

    static Meter meter(Instant read, long starts) {
        return meter(read, Long.toString(starts));
    }

    /** A reading every 3 h for {@code days} up to {@link #NOW}, the counter rising by {@code perReading} each time. */
    static List<Meter> every3h(int days, long perReading) {
        int readings = days * 8;
        return IntStream.rangeClosed(0, readings)
                .mapToObj(i -> meter(NOW.minus(Duration.ofHours(3L * (readings - i))), 21000 + perReading * i)).toList();
    }

    @Test
    void starts_in_the_last_24_hours_and_7_days_from_a_reading_every_3_hours() {
        var history = every3h(8, 4);

        assertThat(Dashboard.startsWithin(history, DAY)).contains(32L);
        assertThat(Dashboard.startsWithin(history, WEEK)).contains(224L);
    }

    @Test
    void no_starts_for_a_window_longer_than_the_history() {
        var history = every3h(2, 4);

        assertThat(Dashboard.startsWithin(history, DAY)).contains(32L);
        assertThat(Dashboard.startsWithin(history, WEEK)).isEmpty();
        assertThat(Dashboard.startsWithin(List.of(), DAY)).isEmpty();
    }

    @Test
    void the_base_is_the_newest_reading_at_or_before_the_start_of_the_window() {
        var history = List.of(meter(NOW.minus(Duration.ofHours(26)), 100), meter(NOW.minus(Duration.ofHours(24)), 110),
                meter(NOW.minus(Duration.ofHours(23)), 150), meter(NOW, 160));

        assertThat(Dashboard.startsWithin(history, DAY)).contains(50L);
    }

    @Test
    void no_starts_after_a_counter_reset_or_with_a_counter_that_cannot_be_read() {
        assertThat(Dashboard.startsWithin(List.of(meter(NOW.minus(DAY), 500), meter(NOW, 20)), DAY)).isEmpty();
        assertThat(Dashboard.startsWithin(List.of(meter(NOW.minus(DAY), 500), meter(NOW, "521,5")), DAY)).isEmpty();
    }

    @Test
    void numbers_follow_the_language_with_their_decimals_and_unit_and_everything_else_stays() {
        assertThat(Dashboard.localized("5,7 °C", Locale.GERMAN)).isEqualTo("5,7 °C");
        assertThat(Dashboard.localized("5,7 °C", Locale.ENGLISH)).isEqualTo("5.7 °C");
        assertThat(Dashboard.localized("-2,2 °C", Locale.ENGLISH)).isEqualTo("-2.2 °C");
        assertThat(Dashboard.localized("-2,2 °C", Locale.GERMAN)).isEqualTo("-2,2 °C");
        assertThat(Dashboard.localized("28509 kWh", Locale.GERMAN)).isEqualTo("28.509 kWh");
        assertThat(Dashboard.localized("28509 kWh", Locale.ENGLISH)).isEqualTo("28,509 kWh");
        assertThat(Dashboard.localized("21445", Locale.GERMAN)).isEqualTo("21.445");
        assertThat(Dashboard.localized("1234,50 kWh", Locale.GERMAN)).isEqualTo("1.234,50 kWh");
        assertThat(Dashboard.localized("1234,50 kWh", Locale.ENGLISH)).isEqualTo("1,234.50 kWh");
        assertThat(Dashboard.localized("0,0 l/min", Locale.ENGLISH)).isEqualTo("0.0 l/min");
        assertThat(Dashboard.localized("07:48", Locale.ENGLISH)).isEqualTo("07:48");
        assertThat(Dashboard.localized("6.12.2026", Locale.GERMAN)).isEqualTo("6.12.2026");
        assertThat(Dashboard.localized("06.12.2026", Locale.ENGLISH)).isEqualTo("06.12.2026");
        assertThat(Dashboard.localized("↑ 07:48 ↓ 16:20", Locale.ENGLISH)).isEqualTo("↑ 07:48 ↓ 16:20");
        assertThat(Dashboard.localized("Heating program 1", Locale.GERMAN)).isEqualTo("Heating program 1");
        assertThat(Dashboard.localized("On", Locale.GERMAN)).isEqualTo("On");
    }

    @Test
    void numbers_use_the_decimal_comma() {
        assertThat(HeatingValues.number("-2,2 °C")).isEqualTo(-2.2);
        assertThat(HeatingValues.number("28508 kWh")).isEqualTo(28508);
        assertThat(HeatingValues.numbers(HEATING, "°C")).extracting(Text::text).containsExactly("21,9 °C", "20,0 °C");
    }
}
