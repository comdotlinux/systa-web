package io.github.comdotlinux.stouch.ui;

import static io.github.comdotlinux.stouch.ui.DashboardTest.HEATING;
import static io.github.comdotlinux.stouch.ui.DashboardTest.MEASUREMENT;
import static io.github.comdotlinux.stouch.ui.DashboardTest.TIMES;
import static org.assertj.core.api.Assertions.assertThat;

import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** The cards the page builds from the texts of the screens the menu tour read. All screens are recorded samples. */
class DashboardCardsTest extends BrowserlessStoryTest {

    private static final Screen HOT_WATER = new Screen("Hot water", "21:10", List.of(
            new Text(20, 53, "Hot water temp."), new Text(300, 52, "55,2 °C"),
            new Text(20, 87, "Hot water target"), new Text(300, 86, "50,0 °C")));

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
        assertThat(alice.page.showsText("21,9 °C")).isTrue();
        assertThat(alice.page.showsText("target 20,0 °C")).isTrue();
        assertThat(alice.page.showsText("Heating program 1")).isTrue();
        assertThat(alice.page.gauges()).containsExactly("21,9 °C 10..30");
    }

    @Test
    void shows_a_tank_card_with_the_buffer_target() {
        controller.values.insertLast(new Screen("Tank", "21:10", List.of(
                new Text(100, 60, "64,8 °C"), new Text(100, 120, "50,1 °C"), new Text(100, 180, "31,0 °C"))));
        controller.values.insertLast(MEASUREMENT);
        var alice = resident();

        assertThat(alice.page.showsCard("Tank")).isTrue();
        assertThat(alice.page.showsText("64,8 °C")).isTrue();
        assertThat(alice.page.showsText("67,1 °C")).isTrue();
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
}
