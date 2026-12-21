// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch.ui;

import static io.github.comdotlinux.stouch.ui.DashboardTest.MEASUREMENT;
import static io.github.comdotlinux.stouch.ui.DashboardTest.TANK_2;
import static org.assertj.core.api.Assertions.assertThat;

import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession.Live;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The heating picture above the cards: menu values, live values over them, a dash for what is missing. */
class SchematicTest extends BrowserlessStoryTest {

    private static final Screen TANK = new Screen("Tank", "14:30", List.of(new Text(20, 53, "Tank"),
            new Text(300, 76, "64,8 °C"), new Text(300, 133, "56,0 °C"), new Text(300, 190, "41,0 °C")));

    private static final Screen BOILER_OFF = new Screen("Boiler", "14:30", List.of(new Text(20, 53, "Status"),
            new Text(20, 77, "Off"), new Text(300, 110, "1,9 bar")));

    private static Screen at(Screen screen, Instant readAt) {
        return new Screen(screen.name(), screen.time(), screen.texts(), readAt);
    }

    @Test
    void shows_the_menu_values_with_a_dash_for_what_was_not_read() {
        controller.values.insertLast(TANK);
        controller.values.insertLast(MEASUREMENT);
        controller.values.insertLast(TANK_2);
        var alice = resident();

        assertThat(alice.page.schematic("temperature.buffer_top")).isEqualTo("64.8 °C");
        assertThat(alice.page.schematic("temperature.buffer_middle")).isEqualTo("56.0 °C");
        assertThat(alice.page.schematic("temperature.buffer_bottom")).isEqualTo("41.0 °C");
        assertThat(alice.page.schematic("temperature.buffer_target")).isEqualTo("target 67.1 °C");
        assertThat(alice.page.schematic("flow.heating_water")).isEqualTo("42.8 °C · 0.0 l/min");
        // no Solar, Home or Boiler screen: never a guess
        assertThat(alice.page.schematic("temperature.collector")).isEqualTo("–");
        assertThat(alice.page.schematic("temperature.room")).isEqualTo("–");
        assertThat(alice.page.schematic("boiler.on")).isEqualTo("–");
        assertThat(alice.page.schematic("counters")).isEqualTo("– starts · – · solar –");
        assertThat(alice.page.schematic("faults")).isEqualTo("Faults: –");
    }

    @Test
    void live_values_replace_the_menu_values_and_nan_shows_a_dash() {
        controller.values.insertLast(at(MEASUREMENT, Instant.now().minus(Duration.ofMinutes(30))));
        controller.live.set(new Live(Instant.now(), Map.of("temperature.buffer_target", 43.0,
                "temperature.collector", 65.4, "energy.solar_today", 3.0, "temperature.hot_water_target", Double.NaN,
                "boiler.starts", 21445.0, "boiler.operating.hours", 15931.0, "energy.solar_total", 28509.0,
                "fault.boiler", 0.0)));
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.schematic("temperature.buffer_target")).isEqualTo("Soll 43,0 °C");
        assertThat(alice.page.schematic("temperature.collector")).isEqualTo("65,4 °C");
        assertThat(alice.page.schematic("energy.solar_today")).isEqualTo("Heute 3 kWh");
        assertThat(alice.page.schematic("temperature.hot_water_target")).isEqualTo("Soll –");
        assertThat(alice.page.schematic("counters")).isEqualTo("21.445 Starts · 15.931 h · Solar 28.509 kWh");
        assertThat(alice.page.schematic("faults")).isEqualTo("Keine aktiven Störungen");
        assertThat(alice.page.schematicHas(".fault-dot.ok")).isTrue();

        controller.live.set(null); // stale: the menus' value again
        alice.looksAgain();

        assertThat(alice.page.schematic("temperature.buffer_target")).isEqualTo("Soll 67,1 °C");
        assertThat(alice.page.schematic("temperature.collector")).isEqualTo("–");
    }

    @Test
    void the_flame_is_dimmed_and_the_boiler_pipes_still_while_the_boiler_is_off() {
        controller.values.insertLast(at(BOILER_OFF, Instant.now().minus(Duration.ofMinutes(30))));
        var alice = resident();

        assertThat(alice.page.schematic("boiler.on")).isEqualTo("Off");
        assertThat(alice.page.schematic("pressure.boiler")).isEqualTo("pressure 1.9 bar");
        assertThat(alice.page.schematicHas(".flame.off")).isTrue();
        assertThat(alice.page.schematicHas(".pipe.flowing")).isFalse();

        controller.live.set(new Live(Instant.now(), Map.of("boiler.on", 1.0, "fault.boiler", 1.0)));
        alice.looksAgain();

        assertThat(alice.page.schematic("boiler.on")).isEqualTo("Running");
        assertThat(alice.page.schematicHas(".flame.burning")).isTrue();
        assertThat(alice.page.schematicHas(".flow-pipe.flowing")).isTrue();
        assertThat(alice.page.schematicHas(".return-pipe.flowing")).isTrue();
        assertThat(alice.page.schematic("faults")).isEqualTo("Faults: boiler");
        assertThat(alice.page.schematicHas(".fault-dot.warning")).isTrue();
    }

    @Test
    void no_picture_without_any_value() {
        var alice = resident();

        assertThat(alice.page.schematic("temperature.collector")).isNull();
    }
}
