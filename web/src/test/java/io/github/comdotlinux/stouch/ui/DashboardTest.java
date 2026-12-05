package io.github.comdotlinux.stouch.ui;

import static org.assertj.core.api.Assertions.assertThat;

import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import io.github.comdotlinux.stouch.ui.Dashboard.Switch;
import java.util.List;
import java.util.Map;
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

    static final Screen TIMES = new Screen("Hot water times 2", "21:10", List.of(
            new Text(31, 28, "Hot water prog."), new Text(20, 53, "Sa Su"), new Text(85, 87, "5:30"),
            new Text(130, 87, "Comfort"), new Text(85, 121, "23:00"), new Text(130, 121, "Locked"),
            new Text(85, 155, "--:--"), new Text(130, 155, "---")));

    @Test
    void values_pair_with_the_label_on_their_row() {
        assertThat(Dashboard.beside(HEATING, "Room temperature")).contains("21,9 °C");
        assertThat(Dashboard.beside(HEATING, "Room temp. target")).contains("20,0 °C");
        assertThat(Dashboard.beside(MEASUREMENT, "top TPO")).contains("64,0 °C");
        assertThat(Dashboard.beside(MEASUREMENT, "Target temp. buffer")).contains("67,1 °C");
        assertThat(Dashboard.beside(HEATING, "Missing label")).isEmpty();
    }

    @Test
    void the_operating_mode_is_the_text_below_its_label() {
        assertThat(Dashboard.below(HEATING, "Operating mode")).contains("Heating program 1");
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
    void numbers_use_the_decimal_comma() {
        assertThat(Dashboard.number("-2,2 °C")).isEqualTo(-2.2);
        assertThat(Dashboard.number("28508 kWh")).isEqualTo(28508);
        assertThat(Dashboard.numbers(HEATING, "°C")).extracting(Text::text).containsExactly("21,9 °C", "20,0 °C");
    }
}
