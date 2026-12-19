package io.github.comdotlinux.stouch.ui;

import static io.github.comdotlinux.stouch.ui.DashboardTest.HEATING;
import static io.github.comdotlinux.stouch.ui.DashboardTest.MEASUREMENT;
import static io.github.comdotlinux.stouch.ui.DashboardTest.TANK_2;
import static io.github.comdotlinux.stouch.ui.DashboardTest.TANK_3;
import static io.github.comdotlinux.stouch.ui.DashboardTest.TANK_4;
import static io.github.comdotlinux.stouch.ui.DashboardTest.TIMES;
import static org.assertj.core.api.Assertions.assertThat;

import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession.Live;
import io.github.comdotlinux.stouch.ControllerSession.Phase;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import io.github.comdotlinux.stouch.Weather;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The cards the page builds from the texts of the screens the menu tour read. All screens are recorded samples. */
class DashboardCardsTest extends BrowserlessStoryTest {

    private static final Screen HOT_WATER = new Screen("Hot water", "21:10", List.of(
            new Text(20, 53, "Hot water temp."), new Text(300, 52, "55,2 °C"),
            new Text(20, 87, "Hot water target"), new Text(300, 86, "50,0 °C")));

    private static final Screen BOILER = new Screen("Boiler", "14:30", List.of());

    private static Screen meter(String hours, String starts) {
        return new Screen("Boiler meter", "14:31", List.of(new Text(20, 77, "boilers"), new Text(300, 76, hours),
                new Text(20, 134, "starts"), new Text(300, 133, starts)));
    }

    private static Screen at(Screen screen, Instant readAt) {
        return new Screen(screen.name(), screen.time(), screen.texts(), readAt);
    }

    private static final List<String> DE_DAYS = List.of("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So");
    private static final List<String> EN_DAYS = List.of("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su");

    /** What a card says for a read time: HH:mm today, else the weekday and HH:mm. */
    private static String label(Instant at, List<String> days) {
        var local = at.atZone(java.time.ZoneId.systemDefault());
        String time = java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(local);
        return local.toLocalDate().equals(java.time.LocalDate.now()) ? time
                : days.get(local.getDayOfWeek().getValue() - 1) + " " + time;
    }

    @Test
    void a_card_shows_when_it_was_read_at_its_top_right_as_the_time_today_or_the_weekday_and_the_time() {
        Instant now = Instant.now();
        Instant threeDaysAgo = now.minus(Duration.ofDays(3));
        controller.values.insertLast(at(HOT_WATER, now));
        controller.values.insertLast(at(BOILER, threeDaysAgo));
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.cardTime("hot-water")).isEqualTo(label(now, DE_DAYS)).matches("\\d\\d:\\d\\d");
        assertThat(alice.page.cardTime("boiler")).isEqualTo(label(threeDaysAgo, DE_DAYS)).matches("[A-Z][a-z] \\d\\d:\\d\\d");

        alice.switchesLanguage();

        assertThat(alice.page.cardTime("hot-water")).isEqualTo(label(now, EN_DAYS));
        assertThat(alice.page.cardTime("boiler")).isEqualTo(label(threeDaysAgo, EN_DAYS));
    }

    @Test
    void a_card_shows_the_oldest_time_of_its_screens_so_a_half_updated_card_does_not_look_fresh() {
        Instant now = Instant.now();
        Instant older = now.minus(Duration.ofDays(2));
        controller.values.insertLast(at(HOT_WATER, now));
        controller.values.insertLast(at(TANK_3, older)); // one of the hot water card's screens
        var alice = resident();

        assertThat(alice.page.cardTime("hot-water")).isEqualTo(label(older, EN_DAYS)).contains(" ");
    }

    @Test
    void during_a_reading_a_card_whose_screens_were_read_after_it_started_stops_its_arrow_while_the_others_keep_it() {
        Instant start = Instant.now();
        Instant before = start.minus(Duration.ofHours(7));
        controller.values.insertLast(at(HOT_WATER, before));
        controller.values.insertLast(at(BOILER, before));
        var alice = resident();
        assertThat(alice.page.cardIsRead("hot-water")).isFalse();

        controller.readingSince.set(start);
        controller.phase.set(Phase.READING);
        controller.values.peek().getFirst().set(at(HOT_WATER, start.plusSeconds(5))); // the tour read "Hot water"
        alice.looksAgain();

        assertThat(alice.page.valuesAreBusy()).isTrue();
        assertThat(alice.page.cardIsRead("hot-water")).isTrue();
        assertThat(alice.page.cardIsRead("boiler")).isFalse();

        controller.readingSince.set(null);
        controller.phase.set(Phase.IDLE);
        alice.looksAgain();

        assertThat(alice.page.cardIsRead("hot-water")).isFalse();
    }

    @Test
    void a_screen_read_during_a_reading_updates_only_its_card_on_every_open_page() {
        Instant now = Instant.now();
        Instant before = now.minus(Duration.ofDays(1));
        controller.values.insertLast(at(HOT_WATER, before));
        controller.values.insertLast(at(BOILER, before));
        var alice = resident();
        var bob = viewer();
        assertThat(bob.page.cardTime("hot-water")).isEqualTo(label(before, EN_DAYS));

        // the tour reads "Hot water" again: 56,0 °C now
        controller.values.peek().getFirst().set(at(new Screen("Hot water", "21:40", List.of(
                new Text(20, 53, "Hot water temp."), new Text(300, 52, "56,0 °C"),
                new Text(20, 87, "Hot water target"), new Text(300, 86, "50,0 °C"))), now));
        alice.looksAgainUntil(() -> alice.page.showsText("56.0 °C"));
        bob.looksAgainUntil(() -> bob.page.showsText("56.0 °C"));

        for (var page : List.of(alice.page, bob.page)) {
            assertThat(page.showsText("56.0 °C")).isTrue();
            assertThat(page.cardTime("hot-water")).isEqualTo(label(now, EN_DAYS));
            assertThat(page.cardTime("boiler")).isEqualTo(label(before, EN_DAYS)); // not read yet: its old time
        }
    }

    @Test
    void shows_the_boiler_meter_grouped_with_the_hours_in_years_and_months_and_the_run_per_start() {
        controller.values.insertLast(BOILER);
        controller.values.insertLast(meter("15931 h", "21445"));
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.showsText("Betriebsstunden")).isTrue();
        assertThat(alice.page.showsText("15.931 h")).isTrue();
        assertThat(alice.page.showsText("≈ 1 Jahr 10 Monate")).isTrue();
        assertThat(alice.page.showsText("21.445")).isTrue();
        assertThat(alice.page.showsText("Ø Laufzeit je Start")).isTrue();
        assertThat(alice.page.showsText("45 min")).isTrue();

        alice.switchesLanguage();

        assertThat(alice.page.showsText("15,931 h")).isTrue();
        assertThat(alice.page.showsText("≈ 1 year 10 months")).isTrue();
        assertThat(alice.page.showsText("21,445")).isTrue();
        assertThat(alice.page.showsText("Avg. run per start")).isTrue();
        assertThat(alice.page.showsText("45 min")).isTrue();
    }

    @Test
    void shows_the_boiler_starts_of_the_last_24_hours_and_7_days_from_8_days_of_meter_readings() {
        controller.values.insertLast(BOILER);
        controller.values.insertLast(meter("15931 h", "22920"));
        controller.meters.set(DashboardTest.every3h(8, 30));
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.showsText("Starts letzte 24 h")).isTrue();
        assertThat(alice.page.showsText("240")).isTrue();
        assertThat(alice.page.showsText("Starts letzte 7 Tage")).isTrue();
        assertThat(alice.page.showsText("1.680")).isTrue();

        alice.switchesLanguage();

        assertThat(alice.page.showsText("Starts last 24 h")).isTrue();
        assertThat(alice.page.showsText("Starts last 7 days")).isTrue();
        assertThat(alice.page.showsText("1,680")).isTrue();
    }

    @Test
    void shows_no_boiler_starts_per_day_or_week_from_a_few_hours_of_meter_readings() {
        controller.values.insertLast(BOILER);
        controller.values.insertLast(meter("15931 h", "21445"));
        controller.meters.set(List.of(DashboardTest.meter(DashboardTest.NOW.minus(Duration.ofHours(6)), 21430),
                DashboardTest.meter(DashboardTest.NOW.minus(Duration.ofHours(3)), 21440),
                DashboardTest.meter(DashboardTest.NOW, 21445)));
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.showsText("21.445")).isTrue();
        assertThat(alice.page.showsText("Starts letzte")).isFalse();

        alice.switchesLanguage();

        assertThat(alice.page.showsText("Starts last")).isFalse();
    }

    @Test
    void shows_a_boiler_meter_that_is_no_whole_number_with_its_decimals_and_without_derived_values() {
        controller.values.insertLast(BOILER);
        controller.values.insertLast(meter("15931,5 h", "21445"));
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.showsText("15.931,5 h")).isTrue();
        assertThat(alice.page.showsText("≈")).isFalse();
        assertThat(alice.page.showsText("Laufzeit je Start")).isFalse();
        assertThat(alice.page.showsText("21.445")).isTrue();
    }

    @Test
    void shows_no_cards_before_the_first_reading() {
        var alice = resident();

        assertThat(alice.page.showsCard("Heating")).isFalse();
        assertThat(alice.page.showsCard("Hot water")).isFalse();
    }

    @Test
    void shows_a_heating_card_with_room_temperature_target_and_operating_mode() {
        controller.values.insertLast(HEATING);
        var alice = resident();

        assertThat(alice.page.showsCard("Heating")).isTrue();
        assertThat(alice.page.showsText("21.9 °C")).isTrue();
        assertThat(alice.page.showsText("target 20.0 °C")).isTrue();
        assertThat(alice.page.showsText("Heating program 1")).isTrue();
        assertThat(alice.page.gauges()).containsExactly("21.9 °C 10..30");
    }

    // live values from the controller's service interface (UDP 7260)

    private static final Screen HOME = new Screen("Home", "21:09", List.of(new Text(100, 60, "21,5 °C"),
            new Text(100, 120, "-1,6 °C")));

    @Test
    void live_values_newer_than_the_screens_replace_their_numbers_and_the_heating_card_shows_the_live_time() {
        Instant read = Instant.now().minus(Duration.ofMinutes(30));
        controller.values.insertLast(at(HEATING, read));
        controller.values.insertLast(at(HOME, read));
        controller.values.insertLast(at(HOT_WATER, read));
        Instant liveAt = Instant.now();
        controller.live.set(new Live(liveAt, Map.of("temperature.room_circuit", 17.6, "temperature.room", 17.7,
                "temperature.room_target", 15.0, "temperature.outside", 1.1, "temperature.hot_water", 58.1)));
        var alice = resident();

        assertThat(alice.page.gauges()).containsExactly("17.6 °C 10..30", "58.1 °C 20..80 *"); // the hot water target is from the menus
        assertThat(alice.page.showsText("target 15.0 °C")).isTrue();
        assertThat(alice.page.showsText("target 50.0 °C")).isTrue(); // the hot water target is not live
        assertThat(alice.page.controllerFacts()).contains("Room 17.7 °C", "Outside 1.1 °C");
        assertThat(alice.page.cardTime("heating")).isEqualTo(label(liveAt, EN_DAYS));
        // a card with any live number shows the live time, the menus' time in its tooltip
        assertThat(alice.page.cardTime("hot-water")).isEqualTo(label(liveAt, EN_DAYS));
        assertThat(alice.page.cardTimeTip("hot-water")).isEqualTo("Last read at " + label(liveAt, EN_DAYS)
                + " · Menus read " + label(read, EN_DAYS));
        // only the values that still come from the menus carry the asterisk
        assertThat(alice.page.menuLabels()).containsExactly("Heating program 1", "target 50.0 °C");
        assertThat(alice.page.showsMenuNote()).isTrue();
        assertThat(alice.page.showsText("* not live, from the menus; so are fault badges and starts per day and week.")).isTrue();
        assertThat(alice.page.showsText("Most values are live, updated every minute. Fault pages are read every 2 hours, the other menus at least every 3 days.")).isTrue();
        assertThat(alice.page.liveTime()).isEqualTo("Live values "
                + java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss").withZone(java.time.ZoneId.systemDefault())
                        .format(liveAt));
    }

    @Test
    void live_rounds_with_the_same_values_add_no_nodes_to_the_page_and_only_its_times_move_on() {
        Instant read = Instant.now().minus(Duration.ofMinutes(30));
        controller.values.insertLast(at(HEATING, read));
        controller.values.insertLast(at(HOME, read));
        controller.values.insertLast(at(HOT_WATER, read));
        Map<String, Double> values = Map.of("temperature.room_circuit", 17.6, "temperature.room", 17.7,
                "temperature.outside", 1.1, "temperature.hot_water", 58.1);
        Instant first = Instant.now().minus(Duration.ofMinutes(2));
        controller.live.set(new Live(first, values));
        var alice = resident();
        var before = alice.page.nodes();

        // a page no browser shows any more piled up every round's rebuilt cards until the heap was full (2026-12-12)
        Instant last = first;
        for (int round = 1; round <= 20; round++) {
            last = first.plusSeconds(6L * round);
            controller.live.set(new Live(last, values));
            alice.looksAgain();
        }

        assertThat(alice.page.newNodesSince(before)).isZero();
        assertThat(alice.page.cardTime("heating")).isEqualTo(label(last, EN_DAYS)).isNotEqualTo(label(first, EN_DAYS));
        assertThat(alice.page.cardTimeTip("hot-water")).isEqualTo("Last read at " + label(last, EN_DAYS)
                + " · Menus read " + label(read, EN_DAYS));
        // the asterisks stay on the values that still come from the menus
        assertThat(alice.page.menuLabels()).containsExactly("target 20.0 °C", "Heating program 1", "target 50.0 °C");
        assertThat(alice.page.liveTime()).endsWith(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")
                .withZone(java.time.ZoneId.systemDefault()).format(last));
    }

    @Test
    void a_screen_read_after_the_live_values_wins_and_stale_live_values_fall_back_to_the_screens() {
        Instant liveAt = Instant.now().minus(Duration.ofMinutes(1));
        controller.values.insertLast(at(HEATING, Instant.now()));
        controller.live.set(new Live(liveAt, Map.of("temperature.room_circuit", 17.6)));
        var alice = resident();
        // the menus' value wins, and the asterisk says it is not the live one
        assertThat(alice.page.gauges()).containsExactly("21.9 °C 10..30 *");

        controller.values.peek().getFirst().set(at(HEATING, liveAt.minus(Duration.ofMinutes(5))));
        alice.looksAgain();
        assertThat(alice.page.gauges()).containsExactly("17.6 °C 10..30 *"); // live room, target from the menus

        controller.live.set(null); // stale
        alice.looksAgain();
        assertThat(alice.page.gauges()).containsExactly("21.9 °C 10..30");
        assertThat(alice.page.showsLiveTime()).isFalse();
        // no live values: nothing to tell apart, so no asterisks and no note
        assertThat(alice.page.menuLabels()).isEmpty();
        assertThat(alice.page.showsMenuNote()).isFalse();
    }

    @Test
    void the_tank_layers_and_the_boiler_counters_come_from_the_live_values() {
        Instant read = Instant.now().minus(Duration.ofMinutes(30));
        controller.values.insertLast(at(new Screen("Tank", "21:10", List.of(new Text(100, 60, "64,8 °C"),
                new Text(100, 120, "50,1 °C"), new Text(100, 180, "31,0 °C"))), read));
        controller.values.insertLast(at(BOILER, read));
        controller.values.insertLast(at(meter("15931 h", "21445"), read));
        controller.live.set(new Live(Instant.now(), Map.of("temperature.buffer_top", 58.1,
                "temperature.buffer_middle", 45.6, "temperature.buffer_bottom", 44.4,
                "boiler.operating.hours", 15987.0, "boiler.starts", 21480.0)));
        var alice = resident();

        assertThat(alice.page.showsText("58.1 °C")).isTrue();
        assertThat(alice.page.showsText("44.4 °C")).isTrue();
        assertThat(alice.page.showsText("64.8 °C")).isFalse();
        assertThat(alice.page.showsText("15,987 h")).isTrue();
        assertThat(alice.page.showsText("21,480")).isTrue();
        assertThat(alice.page.menuLabels()).doesNotContain("Operating hours", "Starts", "58.1 °C");
    }

    @Test
    void with_only_some_tank_layers_live_the_tank_card_keeps_the_menus_time_and_marks_its_layers() {
        Instant read = Instant.now().minus(Duration.ofMinutes(30));
        controller.values.insertLast(at(new Screen("Tank", "21:10", List.of(new Text(100, 60, "64,8 °C"),
                new Text(100, 120, "50,1 °C"), new Text(100, 180, "31,0 °C"))), read));
        controller.live.set(new Live(Instant.now(), Map.of("temperature.buffer_top", 58.1,
                "temperature.buffer_middle", 45.6)));
        var alice = resident();

        assertThat(alice.page.cardTime("tank")).isEqualTo(label(read, EN_DAYS));
        assertThat(alice.page.menuLabels()).containsExactly("64.8 °C", "50.1 °C", "31.0 °C");
    }

    @Test
    void after_a_short_run_the_tank_values_only_the_whole_run_reads_keep_their_asterisk_and_read_time() {
        Instant whole = Instant.now().minus(Duration.ofHours(20)); // the tank pages: only a whole run reads them
        Instant shortRun = Instant.now().minus(Duration.ofMinutes(10)); // a short run reads only the fault pages
        controller.values.insertLast(at(new Screen("Tank", "21:10", List.of(new Text(100, 60, "64,8 °C"),
                new Text(100, 120, "50,1 °C"), new Text(100, 180, "31,0 °C"))), whole));
        controller.values.insertLast(at(MEASUREMENT, whole));
        controller.values.insertLast(at(TANK_2, whole));
        controller.values.insertLast(at(HOT_WATER, whole));
        controller.values.insertLast(at(TANK_4, whole));
        controller.values.insertLast(at(new Screen("Sensor fault", "21:10", List.of(new Text(31, 28, "System"),
                new Text(20, 53, "Sensor fault"), new Text(300, 134, "--"))), shortRun));
        Instant liveAt = Instant.now();
        controller.live.set(new Live(liveAt, Map.of("temperature.buffer_top", 58.1,
                "temperature.buffer_middle", 45.6, "temperature.buffer_bottom", 44.4,
                "temperature.buffer_target", 66.0)));
        var alice = resident();

        // S1, its flow and the outlet TWW never come live: marked; the live layers and target are not
        assertThat(alice.page.menuLabels()).contains("Heating water (S1)", "Heating water flow (S1)",
                "Hot water outlet (TWW)").doesNotContain("58.1 °C", "45.6 °C", "44.4 °C", "Buffer target");
        // the menus' time in the tank card's tooltip is the whole run's, not the short run's
        assertThat(alice.page.cardTime("tank")).isEqualTo(label(liveAt, EN_DAYS));
        assertThat(alice.page.cardTimeTip("tank")).isEqualTo("Last read at " + label(liveAt, EN_DAYS)
                + " · Menus read " + label(whole, EN_DAYS));
    }

    @Test
    void while_live_values_come_the_values_from_the_menus_carry_an_asterisk() {
        Instant read = Instant.now().minus(Duration.ofMinutes(30));
        controller.values.insertLast(at(HEATING, read));
        controller.values.insertLast(at(BOILER, read));
        controller.values.insertLast(at(meter("15931 h", "21445"), read));
        controller.live.set(new Live(Instant.now(), Map.of("temperature.room_circuit", 17.6,
                "boiler.operating.hours", 15987.0)));
        var alice = resident();

        // live room temperature, its target and the boiler starts from the menus
        assertThat(alice.page.gauges()).contains("17.6 °C 10..30 *");
        // the asterisk is on the key, not the value
        assertThat(alice.page.menuLabels()).contains("target 20.0 °C", "Starts").doesNotContain("Operating hours");
        assertThat(alice.page.menuLabels()).contains("Avg. run per start"); // live hours, starts from the menus
        assertThat(alice.page.showsText("21,445")).isTrue();
    }

    @Test
    void the_drinking_water_s2_comes_live_and_falls_back_to_the_menus_once_live_is_stale() {
        Instant read = Instant.now().minus(Duration.ofMinutes(30));
        controller.values.insertLast(at(HOT_WATER, read));
        controller.values.insertLast(at(TANK_3, read));
        controller.live.set(new Live(Instant.now(), Map.of("temperature.drinking_water", 41.1)));
        var alice = resident();

        assertThat(alice.page.showsText("41.1 °C")).isTrue();
        assertThat(alice.page.showsText("46.8 °C")).isFalse();
        assertThat(alice.page.menuLabels()).doesNotContain("Drinking water (S2)")
                .contains("Drinking water flow (S2)"); // the flow is not live

        controller.live.set(null); // stale
        alice.looksAgain();
        assertThat(alice.page.showsText("46.8 °C")).isTrue();
        assertThat(alice.page.showsText("41.1 °C")).isFalse();
        assertThat(alice.page.menuLabels()).isEmpty();
    }

    @Test
    void shows_a_tank_card_with_the_buffer_target() {
        controller.values.insertLast(new Screen("Tank", "21:10", List.of(
                new Text(100, 60, "64,8 °C"), new Text(100, 120, "50,1 °C"), new Text(100, 180, "31,0 °C"))));
        controller.values.insertLast(MEASUREMENT);
        var alice = resident();

        assertThat(alice.page.showsCard("Tank")).isTrue();
        assertThat(alice.page.showsText("64.8 °C")).isTrue();
        assertThat(alice.page.showsText("67.1 °C")).isTrue();
    }

    @Test
    void shows_the_fresh_water_values_of_the_tank_pages() {
        controller.values.insertLast(HOT_WATER);
        controller.values.insertLast(new Screen("Tank", "21:10", List.of(new Text(100, 60, "64,8 °C"))));
        controller.values.insertLast(TANK_2);
        controller.values.insertLast(TANK_3);
        controller.values.insertLast(TANK_4);
        var alice = resident();

        assertThat(alice.page.showsText("42.8 °C")).isTrue(); // heating water S1
        assertThat(alice.page.showsText("0.0 l/min")).isTrue();
        assertThat(alice.page.showsText("46.8 °C")).isTrue(); // drinking water S2
        assertThat(alice.page.showsText("0.3 l/min")).isTrue();
        assertThat(alice.page.showsText("41.5 °C")).isTrue(); // hot water outlet TWW
        assertThat(alice.page.showsText("17.4 l/min")).isTrue();
        // already on the page: the bottom tank layer and the hot water target
        assertThat(alice.page.showsText("56.0 °C")).isFalse();
        assertThat(alice.page.showsText("57.3 °C")).isFalse();
    }

    private static final Screen SOLAR = new Screen("Solar", "21:10", List.of(
            new Text(20, 53, "Collector"), new Text(300, 52, "12,4 °C")));

    @Test
    void shows_every_number_with_the_decimal_and_thousands_marks_of_the_language() {
        controller.values.insertLast(new Screen("Solar", "21:10", List.of(
                new Text(20, 53, "Collector"), new Text(300, 52, "5,7 °C"),
                new Text(20, 87, "Today"), new Text(300, 86, "12,5 kWh"),
                new Text(20, 121, "Total"), new Text(300, 120, "28509 kWh"))));
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.showsText("5,7 °C")).isTrue();
        assertThat(alice.page.showsText("12,5 kWh")).isTrue();
        assertThat(alice.page.showsText("28.509 kWh")).isTrue();
        assertThat(alice.page.gauges()).containsExactly("5,7 °C -20..120");

        alice.switchesLanguage();

        assertThat(alice.page.showsText("5.7 °C")).isTrue();
        assertThat(alice.page.showsText("12.5 kWh")).isTrue();
        assertThat(alice.page.showsText("28,509 kWh")).isTrue();
        assertThat(alice.page.gauges()).containsExactly("5.7 °C -20..120");
    }

    @Test
    void the_solar_card_shows_munichs_weather_and_sun_times_with_their_source_only_while_there_is_weather() {
        controller.values.insertLast(SOLAR);
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.showsCard("Solar")).isTrue();
        assertThat(alice.page.showsText("Sonne")).isFalse();
        assertThat(alice.page.weatherSource()).isEmpty();

        weather.set(new Weather.Now(48, true, -2.9, LocalTime.of(7, 48), LocalTime.of(16, 20), Instant.now()));
        alice.looksAgain();

        assertThat(alice.page.showsText("Nebel")).isTrue();
        assertThat(alice.page.showsText("-3 °C")).isTrue();
        assertThat(alice.page.showsText("Sonne")).isTrue();
        assertThat(alice.page.showsText("↑ 07:48 ↓ 16:20")).isTrue();
        assertThat(alice.page.weatherSource()).isEqualTo("Wetterdaten: Open-Meteo.com");
        assertThat(alice.page.gauges()).containsExactly("12,4 °C -20..120"); // the collector, unchanged

        alice.switchesLanguage();

        assertThat(alice.page.showsText("Fog")).isTrue();
        assertThat(alice.page.weatherSource()).isEqualTo("Weather data by Open-Meteo.com");

        weather.set(null); // the last fetch is older than 3 h
        alice.looksAgain();

        assertThat(alice.page.showsText("Fog")).isFalse();
        assertThat(alice.page.showsText("↑ 07:48")).isFalse();
        assertThat(alice.page.weatherSource()).isEmpty();
        assertThat(alice.page.showsCard("Solar")).isTrue();
    }

    /** A fault page as recorded 2026-12-09: the title, the label, the value at the right ("--" while none). */
    private static Screen faultPage(String label, String value) {
        return new Screen(label, "21:12", List.of(new Text(31, 28, "System"), new Text(20, 53, label),
                new Text(300, 134, value)));
    }

    /** One screen for each card, and the five fault pages with these values. */
    private void everyCardWithFaults(String sensor, String boiler, String solar, String hotWater, String message) {
        controller.values.insertLast(HEATING);
        controller.values.insertLast(HOT_WATER);
        controller.values.insertLast(SOLAR);
        controller.values.insertLast(new Screen("Tank", "21:10", List.of(new Text(100, 60, "64,8 °C"))));
        controller.values.insertLast(BOILER);
        controller.values.insertLast(faultPage("Sensor fault", sensor));
        controller.values.insertLast(faultPage("Boiler fault", boiler));
        controller.values.insertLast(faultPage("Solar fault", solar));
        controller.values.insertLast(faultPage("Fault hot water", hotWater));
        controller.values.insertLast(faultPage("Message hot water", message));
    }

    private static final List<String> CARDS = List.of("heating", "hot-water", "solar", "tank", "boiler");

    @Test
    void every_card_says_no_fault_while_its_fault_pages_show_dashes() {
        everyCardWithFaults("--", "----", "--", "--", "--");
        var alice = resident(Locale.GERMAN);

        for (String card : List.of("heating", "solar", "tank", "boiler")) {
            assertThat(alice.page.faultBadges(card)).as(card).containsExactly("Keine Störung");
        }
        // no message, no second badge: it would wrap under the title
        assertThat(alice.page.faultBadges("hot-water")).containsExactly("Keine Störung");
        assertThat(alice.page.timesInCard("hot-water", "Keine Störung")).isOne(); // in the title row only, no body row
        assertThat(CARDS).noneMatch(alice.page::warnsOfAFault);

        alice.switchesLanguage();

        assertThat(alice.page.faultBadges("boiler")).containsExactly("No fault");
        assertThat(alice.page.faultBadges("hot-water")).containsExactly("No fault");
    }

    @Test
    void a_hot_water_message_gets_its_own_badge_with_the_text_as_sent() {
        everyCardWithFaults("--", "----", "--", "--", "M3");
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.faultBadges("hot-water")).containsExactly("Keine Störung", "Meldung M3");
        assertThat(alice.page.warnsOfAFault("hot-water")).isTrue();

        alice.switchesLanguage();

        assertThat(alice.page.faultBadges("hot-water")).containsExactly("No fault", "Message M3");
    }

    @Test
    void a_card_whose_fault_page_shows_a_value_warns_with_the_value_as_sent() {
        everyCardWithFaults("7", "E12", "--", "1234", "--");
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.faultBadges("boiler")).containsExactly("Störung E12");
        assertThat(alice.page.timesInCard("boiler", "E12")).isOne();
        assertThat(alice.page.faultBadges("hot-water")).containsExactly("Störung 1234"); // not 1.234
        // the sensors sit in the heating circuit and the tank: both cards show the sensor fault
        assertThat(alice.page.faultBadges("heating")).containsExactly("Störung 7");
        assertThat(alice.page.faultBadges("tank")).containsExactly("Störung 7");
        assertThat(CARDS).filteredOn(alice.page::warnsOfAFault).containsExactly("heating", "hot-water", "tank",
                "boiler");

        alice.switchesLanguage();

        assertThat(alice.page.faultBadges("boiler")).containsExactly("Fault E12");
        assertThat(alice.page.faultBadges("solar")).containsExactly("No fault");
    }

    @Test
    void a_fresh_live_boiler_fault_wins_over_the_fault_page_and_keeps_its_text() {
        everyCardWithFaults("--", "E12", "--", "--", "--");
        controller.live.set(new Live(Instant.now(), Map.of("fault.boiler", 0.0)));
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.faultBadges("boiler")).containsExactly("Keine Störung");
        assertThat(alice.page.warnsOfAFault("boiler")).isFalse();

        controller.live.set(new Live(Instant.now(), Map.of("fault.boiler", 1.0)));
        assertThat(alice.page.faultBadges("boiler")).containsExactly("Störung E12");

        controller.live.set(null); // stale: the fault page counts
        assertThat(alice.page.faultBadges("boiler")).containsExactly("Störung E12");
    }

    @Test
    void a_live_boiler_fault_the_fault_page_did_not_show_warns_without_a_text() {
        everyCardWithFaults("--", "----", "--", "--", "--");
        controller.live.set(new Live(Instant.now(), Map.of("fault.boiler", 1.0)));
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.faultBadges("boiler")).containsExactly("Störung");
        assertThat(alice.page.warnsOfAFault("boiler")).isTrue();
        assertThat(alice.page.faultBadges("solar")).containsExactly("Keine Störung"); // only the boiler is live
    }

    @Test
    void leaves_out_the_cards_whose_screens_were_not_read() {
        controller.values.insertLast(HEATING);
        var alice = resident();

        assertThat(alice.page.showsCard("Solar")).isFalse();
        assertThat(alice.page.showsCard("Boiler")).isFalse();
    }

    @Test
    void a_new_reading_updates_the_cards_without_reopening_the_page() {
        var alice = resident();

        controller.values.insertLast(HEATING);
        alice.looksAgain();

        assertThat(alice.page.showsCard("Heating")).isTrue();
    }

    @Test
    void shows_the_hot_water_days_in_english() {
        controller.values.insertLast(HOT_WATER);
        controller.values.insertLast(TIMES);
        var alice = resident(Locale.ENGLISH);

        assertThat(alice.page.showsText("Hot water · Sa Su")).isTrue();
    }

    @Test
    void shows_the_hot_water_days_with_german_names() {
        controller.values.insertLast(HOT_WATER);
        controller.values.insertLast(TIMES);
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.showsText("Warmwasser · Sa So")).isTrue();
    }

    @Test
    void the_german_cards_turn_english_when_the_language_is_switched() {
        controller.values.insertLast(HEATING);
        var alice = resident(Locale.GERMAN);
        assertThat(alice.page.showsText("Heizprogramm 1")).isTrue();

        alice.switchesLanguage();

        assertThat(alice.page.showsText("Heating program 1")).isTrue();
        assertThat(alice.page.showsCard("Heating")).isTrue();
    }

    @Test
    void asks_for_english_controller_labels_when_an_expected_label_is_missing() {
        controller.values.insertLast(new Screen("Heating circuit", "21:09", List.of(
                new Text(20, 53, "Raumtemperatur"), new Text(300, 52, "21,9 °C"))));
        var alice = resident();

        assertThat(alice.page.showsEnglishLabelsNotice()).isTrue();
        assertThat(alice.page.showsText("set the heating controller's language to English")).isTrue();
    }

    @Test
    void shows_no_english_labels_notice_for_an_english_controller() {
        controller.values.insertLast(HEATING);
        var alice = resident();

        assertThat(alice.page.showsEnglishLabelsNotice()).isFalse();
    }

    @Test
    void the_hot_water_target_solar_today_and_the_boiler_status_come_live_and_a_locked_program_has_no_target() {
        Instant read = Instant.now().minus(Duration.ofMinutes(30));
        controller.values.insertLast(at(HOT_WATER, read)); // the menus: target 50,0
        controller.values.insertLast(at(new Screen("Solar", "21:10", List.of(new Text(110, 155, "Today"),
                new Text(300, 154, "4 kWh"))), read));
        controller.values.insertLast(at(new Screen("Boiler", "14:30", List.of(new Text(235, 77, "Status"),
                new Text(240, 101, "Off"))), read));
        controller.live.set(new Live(Instant.now(), Map.of("temperature.hot_water_target", 57.0,
                "energy.solar_today", 13.0, "boiler.on", 1.0)));
        var alice = resident();

        assertThat(alice.page.showsText("13 kWh")).isTrue();
        assertThat(alice.page.showsText("4 kWh")).isFalse();
        assertThat(alice.page.showsText("On")).isTrue();
        assertThat(alice.page.showsText("Off")).isFalse();
        assertThat(alice.page.showsText("57.0 °C")).isTrue();
        assertThat(alice.page.showsText("50.0 °C")).isFalse();
        assertThat(alice.page.menuLabels()).doesNotContain("Today", "On");

        controller.live.set(new Live(Instant.now(), Map.of("temperature.hot_water_target", Double.NaN)));
        alice.looksAgain();
        assertThat(alice.page.showsText("57.0 °C")).isFalse();
        assertThat(alice.page.showsText("50.0 °C")).isFalse();

        controller.live.set(null); // stale: the menus' values again
        alice.looksAgain();
        assertThat(alice.page.showsText("4 kWh")).isTrue();
        assertThat(alice.page.showsText("Off")).isTrue();
        assertThat(alice.page.showsText("50.0 °C")).isTrue();
    }
}
