// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A real reading's texts (2026-12-06), placed like the controller places them: labels at x 20, values at x 300. */
class HeatingValuesTest {

    static Screen screen(String name, Text... texts) {
        return new Screen(name, "14:50", List.of(texts));
    }

    static final Screen SOLAR = screen("Solar", new Text(15, 28, "Solar"), new Text(300, 52, "54,0 °C"),
            new Text(20, 53, "Collector"), new Text(300, 86, "0 kWh"), new Text(20, 87, "Today"),
            new Text(300, 120, "28508 kWh"), new Text(20, 121, "Total"));

    static final List<Screen> READING = List.of(
            screen("Home", new Text(20, 28, "Su   6.12.2026"), new Text(250, 28, "14:50"), new Text(160, 100, "21,5 °C"),
                    new Text(160, 180, "-1,6 °C")),
            screen("Heating circuit", new Text(15, 28, "Heating circuit"), new Text(300, 52, "21,4 °C"),
                    new Text(20, 53, "Room temperature"), new Text(300, 86, "20,0 °C"),
                    new Text(20, 87, "Room temp. target"), new Text(159, 155, "Operating mode"),
                    new Text(155, 181, "Heating program 1")),
            screen("Hot water", new Text(15, 28, "Hot water"), new Text(300, 52, "63,4 °C"),
                    new Text(20, 53, "Hot water temp."), new Text(300, 86, "57,3 °C"), new Text(20, 87, "Hot water target")),
            SOLAR,
            screen("Tank", new Text(15, 28, "Tank"), new Text(160, 70, "63,5 °C"), new Text(160, 120, "61,8 °C"),
                    new Text(160, 170, "54,6 °C")),
            screen("Tank measurement", new Text(20, 53, "Buffer temperature"), new Text(20, 77, "hot water TWO"),
                    new Text(300, 76, "64,8 °C"), new Text(20, 110, "Buffer temperature"), new Text(20, 134, "top TPO"),
                    new Text(300, 133, "64,0 °C"), new Text(20, 167, "Target temp. buffer"), new Text(300, 166, "66,2 °C")),
            screen("Tank measurement 2", new Text(20, 110, "Temperature heating water"), new Text(20, 134, "sensor S1"),
                    new Text(300, 133, "43,4 °C"), new Text(20, 167, "Heating water flow"), new Text(20, 191, "sensor S1"),
                    new Text(300, 190, "0,0 l/min")),
            screen("Tank measurement 3", new Text(20, 53, "Temperature drinking water"), new Text(20, 77, "sensor S2"),
                    new Text(300, 76, "46,7 °C"), new Text(20, 110, "Drinking water flow"), new Text(20, 134, "sensor S2"),
                    new Text(300, 133, "0,0 l/min")),
            screen("Tank measurement 4", new Text(20, 53, "Temperature hot water"), new Text(20, 77, "TWW"),
                    new Text(300, 76, "43,0 °C"), new Text(20, 110, "Maximum water flow"),
                    new Text(20, 134, "drinking water"), new Text(300, 133, "17,4 l/min"),
                    new Text(20, 167, "Target temperature"), new Text(20, 191, "tank"), new Text(300, 190, "54,0 °C")),
            screen("Boiler", new Text(15, 28, "Boiler"), new Text(250, 60, "66,2 °C"), new Text(20, 100, "Status"),
                    new Text(20, 125, "On"), new Text(250, 160, "55,7 °C"), new Text(250, 200, "1,9 bar")),
            screen("Boiler meter", new Text(20, 53, "Operating hours"), new Text(20, 77, "boilers"),
                    new Text(300, 76, "15931 h"), new Text(20, 110, "Number of boiler"), new Text(20, 134, "starts"),
                    new Text(300, 133, "21445")));

    /** A fault page as recorded 2026-12-09: the title, the label, the value at the right. */
    static Screen faultPage(String label, String value) {
        return screen(label, new Text(31, 28, "System"), new Text(20, 53, label), new Text(300, 134, value));
    }

    // the recorded pages, but with a fault on the solar page (only dashes were seen so far)
    static final List<Screen> FAULTS = List.of(faultPage("Sensor fault", "--"), faultPage("Boiler fault", "----"),
            faultPage("Solar fault", "E12"), faultPage("Fault hot water", "--"), faultPage("Message hot water", "--"));

    @Test
    void a_fault_page_shows_its_value_as_sent_and_dashes_or_nothing_as_no_fault() {
        assertThat(HeatingValues.fault(faultPage("Sensor fault", "--"))).isEmpty();
        assertThat(HeatingValues.fault(faultPage("Boiler fault", "----"))).isEmpty();
        assertThat(HeatingValues.fault(screen("Boiler fault", new Text(31, 28, "System"),
                new Text(20, 53, "Boiler fault")))).isEmpty();
        assertThat(HeatingValues.fault(faultPage("Solar fault", "E12"))).isEqualTo("E12");
        assertThat(HeatingValues.fault(faultPage("Boiler fault", "1234"))).isEqualTo("1234");

        assertThat(HeatingValues.from(FAULTS)).containsExactly(entry("fault.sensor", 0.0), entry("fault.boiler", 0.0),
                entry("fault.solar", 1.0), entry("fault.hot_water", 0.0), entry("fault.hot_water_message", 0.0));
    }

    @Test
    void every_value_of_a_reading_is_found_by_its_label() {
        assertThat(HeatingValues.from(READING)).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                entry("temperature.room", 21.5), entry("temperature.outside", -1.6),
                entry("temperature.room_circuit", 21.4), entry("temperature.room_target", 20.0),
                entry("temperature.hot_water", 63.4), entry("temperature.hot_water_target", 57.3),
                entry("temperature.hot_water_outlet", 43.0), entry("temperature.drinking_water", 46.7),
                entry("temperature.heating_water", 43.4), entry("temperature.collector", 54.0),
                entry("temperature.buffer_top", 63.5), entry("temperature.buffer_middle", 61.8),
                entry("temperature.buffer_bottom", 54.6), entry("temperature.buffer_target", 66.2),
                entry("temperature.tank_target", 54.0), entry("temperature.boiler_flow", 66.2),
                entry("temperature.boiler_return", 55.7), entry("flow.drinking_water", 0.0),
                entry("flow.heating_water", 0.0), entry("flow.drinking_water_max", 17.4),
                entry("energy.solar_today", 0.0), entry("energy.solar_total", 28508.0), entry("pressure.boiler", 1.9),
                entry("boiler.on", 1.0), entry("boiler.operating.hours", 15931.0), entry("boiler.starts", 21445.0)));
    }

    @Test
    void a_screen_missing_from_the_reading_leaves_its_values_out() {
        var withoutSolar = READING.stream().filter(s -> s != SOLAR).toList();

        assertThat(HeatingValues.from(withoutSolar)).hasSize(23)
                .doesNotContainKeys("temperature.collector", "energy.solar_today", "energy.solar_total");
        assertThat(HeatingValues.from(List.of())).isEmpty();
    }

    @Test
    void a_tank_with_another_number_of_layers_gives_none_rather_than_a_guess() {
        var twoLayers = screen("Tank", new Text(160, 70, "63,5 °C"), new Text(160, 120, "61,8 °C"));

        assertThat(HeatingValues.from(List.of(twoLayers))).isEmpty();
    }
}
