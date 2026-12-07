package io.github.comdotlinux.stouch.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession;
import io.github.comdotlinux.stouch.ControllerSession.Phase;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import io.github.comdotlinux.stouch.ControllerSession.Status;
import io.github.comdotlinux.stouch.ControllerSession.Stop;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** What residents see and can do on the heating page. The controller is a fake; see {@link BrowserlessStoryTest}. */
class ScreenViewTest extends BrowserlessStoryTest {

    // safety

    @Test
    void runs_against_a_mocked_controller_session_never_the_real_one() {
        assertThat(mockingDetails(session).isMock()).isTrue();
        assertThat(spring.getBeansOfType(ControllerSession.class).values()).containsExactly(session);
    }

    // status

    @Test
    void shows_the_idle_status_with_the_official_app_note_when_disconnected() {
        var alice = resident();

        assertThat(alice.page.status()).isEqualTo("Idle – the official app can connect");
        assertThat(alice.page.showsTheOfficialAppNote()).isTrue();
        assertThat(alice.page.statusHasClass("live")).isFalse();
        assertThat(alice.page.statusHasClass("warn")).isFalse();
    }

    @Test
    void shows_the_connecting_status_without_live_or_warn_styling() {
        var alice = resident();

        controller.status.set(Status.CONNECTING);
        alice.looksAgain();

        assertThat(alice.page.status()).isEqualTo("Idle – Connecting to the controller…");
        assertThat(alice.page.statusHasClass("live")).isFalse();
        assertThat(alice.page.statusHasClass("warn")).isFalse();
        assertThat(alice.page.showsTheOfficialAppNote()).isFalse();
    }

    @Test
    void marks_the_connected_status_as_live() {
        var alice = resident();

        controller.status.set(Status.CONNECTED);
        alice.looksAgain();

        assertThat(alice.page.status()).isEqualTo("Live");
        assertThat(alice.page.statusHasClass("live")).isTrue();
        assertThat(alice.page.statusHasClass("warn")).isFalse();
        assertThat(alice.page.barHasClass("live")).isTrue();
    }

    @Test
    void warns_when_another_s_touch_app_holds_the_controller() {
        var alice = resident();

        controller.status.set(Status.BUSY);
        alice.looksAgain();

        assertThat(alice.page.status()).startsWith("Error – Another S-Touch app is connected");
        assertThat(alice.page.statusHasClass("warn")).isTrue();
        assertThat(alice.page.statusHasClass("live")).isFalse();
        assertThat(alice.page.barHasClass("warn")).isTrue();
    }

    @Test
    void warns_when_the_controller_is_not_reachable() {
        var alice = resident();

        controller.status.set(Status.UNREACHABLE);
        alice.looksAgain();

        assertThat(alice.page.status()).isEqualTo("Error – Controller not reachable. Retrying…");
        assertThat(alice.page.statusHasClass("warn")).isTrue();
    }

    // the controller in the top card

    /** The controller's home screen, as drawn on 6 December 2026, a Sunday. */
    private static final Screen HOME = new Screen("Home", "14:50", List.of(
            new Text(298, 37, "Su   6.12.2026"), new Text(298, 61, "14:50"),
            new Text(298, 172, "21,5 °C"), new Text(296, 220, "-1,6 °C")));

    @Test
    void shows_the_controllers_own_date_time_room_and_outside_temperature_in_the_top_card() {
        controller.values.insertLast(HOME);
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.controllerTitle()).isEqualTo("Steuerung");
        assertThat(alice.page.controllerFacts()).containsExactly("So 6.12.2026", "14:50", "Raum 21,5 °C", "Außen -1,6 °C");

        alice.switchesLanguage();

        assertThat(alice.page.controllerTitle()).isEqualTo("Controller");
        assertThat(alice.page.controllerFacts()).containsExactly("Su 6.12.2026", "14:50", "Room 21.5 °C", "Outside -1.6 °C");
    }

    @Test
    void shows_the_controller_without_facts_before_its_home_screen_was_read() {
        controller.values.insertLast(DashboardTest.HEATING);
        var alice = resident();

        assertThat(alice.page.controllerTitle()).isEqualTo("Controller");
        assertThat(alice.page.controllerFacts()).isEmpty();
        assertThat(alice.page.showsReadNow()).isTrue();
        assertThat(alice.page.showsToggle()).isTrue();
    }

    @Test
    void a_new_reading_updates_the_controller_facts_without_reopening_the_page() {
        var alice = resident();

        controller.values.insertLast(HOME);
        alice.looksAgain();

        assertThat(alice.page.controllerFacts()).contains("14:50", "Room 21.5 °C");
    }

    @Test
    void the_top_card_keeps_the_controller_facts_while_this_tab_has_control() {
        controller.values.insertLast(HOME);
        var alice = resident();

        alice.takesControl();

        assertThat(alice.page.showsValues()).isFalse();
        assertThat(alice.page.controllerFacts()).contains("14:50", "Outside -1.6 °C");
    }

    // last reading

    @Test
    void shows_how_often_the_values_are_read_and_no_last_read_before_the_first_reading() {
        var alice = resident();

        assertThat(alice.page.showsText("Values are read every 6 hours, and refreshed when the page opens and they are more than 2 hours old")).isTrue();
        assertThat(alice.page.showsLastRead()).isFalse();
    }

    @Test
    void says_how_long_ago_the_last_reading_was_in_minutes_then_hours_and_minutes() {
        var alice = resident();
        controller.lastTour.set("21:09");

        controller.minutesSinceRead.set(0L);
        alice.looksAgain();
        assertThat(alice.page.ago()).isEqualTo("(just now)");

        controller.minutesSinceRead.set(1L);
        alice.looksAgain();
        assertThat(alice.page.ago()).isEqualTo("(1 minute ago)");

        controller.minutesSinceRead.set(38L);
        alice.looksAgain();
        assertThat(alice.page.ago()).isEqualTo("(38 minutes ago)");

        controller.minutesSinceRead.set(60L);
        alice.looksAgain();
        assertThat(alice.page.ago()).isEqualTo("(1 hour ago)");

        controller.minutesSinceRead.set(90L);
        alice.looksAgain();
        assertThat(alice.page.ago()).isEqualTo("(1 hour 30 minutes ago)");

        controller.minutesSinceRead.set(181L);
        alice.looksAgain();
        assertThat(alice.page.ago()).isEqualTo("(3 hours 1 minute ago)");
    }

    @Test
    void says_how_long_ago_in_german() {
        var alice = resident(Locale.GERMAN);
        controller.lastTour.set("21:09");
        controller.minutesSinceRead.set(90L);
        alice.looksAgain();
        assertThat(alice.page.ago()).isEqualTo("(vor 1 Stunde 30 Minuten)");
    }

    @Test
    void shows_the_time_of_the_last_reading_once_there_is_one() {
        var alice = resident();

        controller.lastTour.set("21:09");
        alice.looksAgain();

        assertThat(alice.page.showsLastRead()).isTrue();
        assertThat(alice.page.lastRead()).isEqualTo("21:09");
        assertThat(alice.page.showsText("Values are read every 6 hours, and refreshed when the page opens and they are more than 2 hours old")).isTrue();
    }

    // read now

    @Test
    void read_now_asks_the_session_for_a_reading() {
        var alice = resident();

        alice.readsNow();

        verify(session).readNow();
        assertThat(alice.page.showsNotification()).isFalse();
    }

    @Test
    void read_now_tells_the_resident_when_the_session_refuses() {
        when(session.readNow()).thenReturn(false);
        var alice = resident();

        alice.readsNow();

        assertThat(alice.page.notification()).isEqualTo("The values are being read or someone has control.");
    }

    @Test
    void read_now_is_enabled_while_nobody_has_control() {
        assertThat(resident().page.canReadNow()).isTrue();
    }

    @Test
    void read_now_is_disabled_while_another_resident_has_control() {
        var alice = resident();
        var bob = resident();

        bob.takesControl();
        alice.looksAgain();

        assertThat(alice.page.canReadNow()).isFalse();
    }

    @Test
    void read_now_is_disabled_and_busy_while_the_menu_tour_reads() {
        var alice = resident();

        lock.acquire(ControllerSession.TOUR);
        controller.phase.set(Phase.READING);
        alice.looksAgain();

        assertThat(alice.page.canReadNow()).isFalse();
        assertThat(alice.page.readNowShowsBusy()).isTrue();
    }

    // reading overlay

    @Test
    void shows_no_reading_overlay_while_nobody_reads() {
        var alice = resident();

        assertThat(alice.page.showsReadingOverlay()).isFalse();
        assertThat(alice.page.valuesAreBusy()).isFalse();
    }

    @Test
    void announces_the_reading_and_marks_the_values_busy_while_the_menu_tour_holds_the_lock() {
        var alice = resident();

        lock.acquire(ControllerSession.TOUR);
        controller.phase.set(Phase.READING);
        alice.looksAgain();

        assertThat(alice.page.showsReadingOverlay()).isTrue();
        assertThat(alice.page.valuesAreBusy()).isTrue();
        assertThat(alice.page.showsLockInfo()).isFalse(); // the reading status explains it
    }

    @Test
    void take_control_is_disabled_while_the_menu_tour_reads() {
        var alice = resident();

        lock.acquire(ControllerSession.TOUR);
        alice.looksAgain();

        assertThat(alice.page.canToggle()).isFalse();
    }

    @Test
    void the_overlay_goes_away_when_the_tour_releases_the_lock() {
        var alice = resident();
        lock.acquire(ControllerSession.TOUR);
        controller.phase.set(Phase.READING);
        alice.looksAgain();

        lock.release(ControllerSession.TOUR);
        controller.phase.set(Phase.IDLE);
        alice.looksAgain();

        assertThat(alice.page.showsReadingOverlay()).isFalse();
        assertThat(alice.page.canToggle()).isTrue();
    }

    @Test
    void another_residents_control_shows_no_reading_overlay() {
        var alice = resident();
        var bob = resident();

        bob.takesControl();
        alice.looksAgain();

        assertThat(alice.page.showsReadingOverlay()).isFalse();
        assertThat(alice.page.valuesAreBusy()).isFalse();
    }

    // from Read now to the end of the reading, every viewer sees where it is

    @Test
    void every_viewer_sees_the_reading_from_connecting_to_reading_the_values_and_read_now_waits_for_it() {
        var alice = resident();
        var bob = viewer();

        controller.phase.set(Phase.CONNECTING);
        alice.looksAgain();
        bob.looksAgain();
        assertThat(bob.page.status()).isEqualTo("Idle – Connecting to the controller…");
        assertThat(bob.page.valuesAreBusy()).isTrue();
        assertThat(bob.page.showsReadingOverlay()).isTrue();
        assertThat(alice.page.canReadNow()).isFalse();
        assertThat(alice.page.readNowShowsBusy()).isTrue();
        assertThat(alice.page.readNowTooltip()).isEqualTo("Reading right now");

        controller.status.set(Status.CONNECTED);
        controller.phase.set(Phase.LOADING);
        controller.upload.set(47); // shown in 5 % steps
        bob.looksAgain();
        assertThat(bob.page.status()).isEqualTo("Live – The controller is preparing its screen… 45 %");
        assertThat(bob.page.valuesAreBusy()).isTrue();

        controller.upload.set(-1);
        controller.phase.set(Phase.READING);
        bob.looksAgain();
        assertThat(bob.page.status()).isEqualTo("Live – Reading the values…");
        assertThat(bob.page.valuesAreBusy()).isTrue();

        controller.phase.set(Phase.IDLE);
        alice.looksAgain();
        bob.looksAgain();
        assertThat(bob.page.status()).isEqualTo("Live");
        assertThat(bob.page.valuesAreBusy()).isFalse();
        assertThat(bob.page.showsReadingOverlay()).isFalse();
        assertThat(alice.page.canReadNow()).isTrue();
        assertThat(alice.page.readNowShowsBusy()).isFalse();
        assertThat(alice.page.readNowTooltip()).isEqualTo("Read the values now");
    }

    @Test
    void while_reading_the_status_shows_the_last_session_event_without_its_time() {
        var alice = resident();
        controller.status.set(Status.CONNECTED);
        controller.phase.set(Phase.READING);
        controller.events.set(List.of("21:09:01 Connected to controller",
                "21:09:05 Read \"Heating circuit\" (step 4 of 52)"));
        alice.looksAgain();
        assertThat(alice.page.status()).isEqualTo("Live – Read \"Heating circuit\" (step 4 of 52)");

        controller.events.set(List.of("21:09:01 Connected to controller",
                "21:09:05 Read \"Heating circuit\" (step 4 of 52)", "21:10 Read \"Hot water\" (step 7 of 52)"));
        alice.looksAgain();
        assertThat(alice.page.status()).isEqualTo("Live – Read \"Hot water\" (step 7 of 52)");
    }

    @Test
    void says_where_the_reading_is_in_german() {
        var alice = resident(Locale.GERMAN);

        controller.phase.set(Phase.CONNECTING);
        alice.looksAgain();
        assertThat(alice.page.status()).isEqualTo("Bereit – Verbinde mit der Steuerung…");
        assertThat(alice.page.readNowTooltip()).isEqualTo("Wird gerade gelesen");

        controller.phase.set(Phase.LOADING);
        controller.upload.set(45);
        alice.looksAgain();
        assertThat(alice.page.status()).isEqualTo("Bereit – Steuerung bereitet Anzeige vor … 45 %");

        controller.phase.set(Phase.READING);
        alice.looksAgain();
        assertThat(alice.page.status()).isEqualTo("Bereit – Werte werden gelesen…");
    }

    @Test
    void a_busy_controller_says_so_while_the_reading_waits_to_connect() {
        var alice = resident();

        controller.phase.set(Phase.CONNECTING);
        controller.status.set(Status.BUSY);
        alice.looksAgain();

        assertThat(alice.page.status()).startsWith("Error – Another S-Touch app is connected");
        assertThat(alice.page.valuesAreBusy()).isTrue();
    }

    @Test
    void after_a_stopped_reading_the_status_shows_the_newest_log_line_while_the_retry_is_pending() {
        var alice = resident();

        controller.events.set(List.of("10:00:01 Reading stopped at step 15: x", "10:00:02 Reading again in 1 minute"));
        controller.retryPending.set(true);
        alice.looksAgain();
        assertThat(alice.page.status()).endsWith("Reading again in 1 minute");

        controller.retryPending.set(false); // the retry started: the phase's own lines take over
        controller.phase.set(Phase.CONNECTING);
        alice.looksAgain();
        assertThat(alice.page.status()).doesNotContain("Reading again in 1 minute");
    }

    @Test
    void the_status_counts_down_to_a_page_open_reading_in_minutes_and_seconds() {
        var alice = resident();

        controller.readsIn.set(59L);
        alice.looksAgain();
        assertThat(alice.page.status()).endsWith("Reading the values in 0m 59s");

        controller.readsIn.set(119L);
        alice.looksAgain();
        assertThat(alice.page.status()).endsWith("Reading the values in 1m 59s");

        controller.readsIn.set(-1L); // someone took control, or it started
        alice.looksAgain();
        assertThat(alice.page.status()).doesNotContain("Reading the values in");
    }

    @Test
    void a_stopped_reading_is_told_once_on_every_open_page_and_not_on_a_page_opened_after() {
        var alice = resident();
        var bob = viewer();

        controller.stopped.set(new Stop(Instant.now(), 15, "16:26"));
        alice.looksAgain();
        bob.looksAgain();

        assertThat(alice.page.warnings()).containsExactly("Reading stopped (step 15). The values from 16:26 stay.");
        assertThat(bob.page.warnings()).containsExactly("Reading stopped (step 15). The values from 16:26 stay.");
        alice.looksAgain();
        alice.switchesLanguage(); // rebuilds the page
        assertThat(alice.page.warnings()).hasSize(1);
        assertThat(resident().page.showsNotification()).isFalse(); // opened, or reloaded, after the stop
    }

    @Test
    void a_stop_without_a_step_or_before_the_first_reading_leaves_that_part_out() {
        var alice = resident(Locale.GERMAN);
        var bob = resident();

        controller.stopped.set(new Stop(Instant.now(), null, "16:26"));
        alice.looksAgain();
        assertThat(alice.page.warnings()).containsExactly("Lesen abgebrochen. Die Werte von 16:26 bleiben stehen.");

        controller.stopped.set(new Stop(Instant.now(), 3, ""));
        bob.looksAgain();
        assertThat(bob.page.warnings()).contains("Reading stopped (step 3).");
    }

    // taking and releasing control

    @Test
    void a_resident_who_has_not_taken_control_sees_the_values_and_not_the_native_screen() {
        var alice = resident();

        assertThat(alice.page.toggleText()).isEqualTo("Take control");
        assertThat(alice.page.showsLockInfo()).isFalse(); // the Take control button says it
        assertThat(alice.page.showsValues()).isTrue();
        assertThat(alice.page.showsDangerBanner()).isFalse();
        assertThat(alice.page.showsNativeScreen()).isFalse();
    }

    @Test
    void taking_control_hides_the_values_and_shows_the_danger_banner_and_native_screen() {
        var alice = resident();

        alice.takesControl();

        assertThat(lock.holder().peek()).isNotNull();
        assertThat(alice.page.toggleText()).isEqualTo("Release control");
        assertThat(alice.page.showsValues()).isFalse();
        assertThat(alice.page.showsDangerBanner()).isTrue();
        assertThat(alice.page.showsNativeScreen()).isTrue();
        assertThat(alice.page.showsLockInfo()).isFalse();
    }

    @Test
    void releasing_control_brings_back_the_values_and_frees_the_lock() {
        var alice = resident();
        alice.takesControl();

        alice.releasesControl();

        assertThat(lock.holder().peek()).isNull();
        assertThat(alice.page.toggleText()).isEqualTo("Take control");
        assertThat(alice.page.showsValues()).isTrue();
        assertThat(alice.page.showsDangerBanner()).isFalse();
        assertThat(alice.page.showsNativeScreen()).isFalse();
    }

    @Test
    void only_the_resident_in_control_is_sent_the_live_screen() {
        var alice = resident();
        var bob = resident();
        alice.takesControl();

        controller.screen.set("data:image/png;base64,AAAA");
        alice.looksAgain();
        bob.looksAgain();

        assertThat(alice.page.nativeScreenSource()).isEqualTo("data:image/png;base64,AAAA");
        // a font upload changes the screen many times a second: pushing it to every viewer starved the Pi of threads
        assertThat(bob.page.nativeScreenSource()).isEmpty();
    }

    @Test
    void the_resident_in_control_sees_how_far_the_controller_has_sent_its_fonts() {
        var alice = resident();
        var bob = resident();
        alice.takesControl();

        controller.upload.set(45);
        alice.looksAgain();
        bob.looksAgain();

        assertThat(alice.page.showsText("45 %")).isTrue();
        assertThat(bob.page.showsText("45 %")).isFalse(); // pushed only to the holder, like the screen
    }

    @Test
    void another_resident_sees_that_someone_else_has_control_and_cannot_take_it() {
        var alice = resident();
        var bob = resident();

        alice.takesControl();
        bob.looksAgain();

        assertThat(bob.page.lockInfo()).isEqualTo("Someone else has control.");
        assertThat(bob.page.canToggle()).isFalse();
        assertThat(bob.page.showsDangerBanner()).isFalse();
        assertThat(bob.page.showsNativeScreen()).isFalse();
        assertThat(bob.page.showsValues()).isTrue();
    }

    @Test
    void the_other_resident_can_take_control_after_the_holder_releases() {
        var alice = resident();
        var bob = resident();
        alice.takesControl();
        alice.releasesControl();
        bob.looksAgain();

        bob.takesControl();

        assertThat(bob.page.toggleText()).isEqualTo("Release control");
        assertThat(bob.page.showsNativeScreen()).isTrue();
    }

    @Test
    void tells_a_resident_who_lost_the_race_that_someone_else_took_control_first() {
        var alice = resident();
        var bob = resident();
        bob.looksAgain();
        alice.takesControl(); // bob's page has not heard of it yet

        bob.takesControl();

        assertThat(bob.page.notification()).isEqualTo("Someone else took control first.");
    }

    // taps

    @Test
    void forwards_a_tap_on_the_screen_to_the_session_for_the_lock_holder() {
        var alice = resident();
        alice.takesControl();
        String token = lock.holder().peek();

        alice.tapsTheScreenAt(160, 120);

        verify(session).tap(token, 160, 120);
        assertThat(alice.page.showsNotification()).isFalse();
    }

    @Test
    void tells_the_holder_when_the_controller_is_not_connected_for_a_tap() {
        when(session.tap(anyString(), anyInt(), anyInt())).thenReturn(false);
        var alice = resident();
        alice.takesControl();

        alice.tapsTheScreenAt(160, 120);

        assertThat(alice.page.notification()).isEqualTo("The controller is not connected.");
    }

    @Test
    void tells_a_resident_who_lost_the_lock_to_take_control_first() {
        when(session.tap(anyString(), anyInt(), anyInt())).thenReturn(false);
        var alice = resident();
        alice.takesControl();
        lock.release(lock.holder().peek()); // expired; the page has not heard of it yet

        alice.tapsTheScreenAt(160, 120);

        assertThat(alice.page.notification()).isEqualTo("Take control first to operate the heating.");
    }

    @Test
    void a_resident_without_control_has_no_screen_to_tap() {
        var alice = resident();

        assertThat(alice.page.showsNativeScreen()).isFalse();
        verify(session, never()).tap(anyString(), anyInt(), anyInt());
    }

    // language

    @Test
    void speaks_german_when_the_page_is_in_german() {
        var alice = resident(Locale.GERMAN);

        assertThat(alice.page.status()).isEqualTo("Bereit – die offizielle App kann sich verbinden");
        assertThat(alice.page.toggleText()).isEqualTo("Steuerung übernehmen");
        assertThat(alice.page.languageButton()).isEqualTo("EN");
    }

    @Test
    void switching_from_german_to_english_rebuilds_the_page_in_english() {
        var alice = resident(Locale.GERMAN);

        alice.switchesLanguage();

        assertThat(alice.page.status()).isEqualTo("Idle – the official app can connect");
        assertThat(alice.page.toggleText()).isEqualTo("Take control");
        assertThat(alice.page.languageButton()).isEqualTo("DE");
    }

    @Test
    void switching_from_english_to_german_rebuilds_the_page_in_german() {
        var alice = resident(Locale.ENGLISH);

        alice.switchesLanguage();

        assertThat(alice.page.toggleText()).isEqualTo("Steuerung übernehmen");
        assertThat(alice.page.languageButton()).isEqualTo("EN");
    }

    @Test
    void keeps_the_lock_when_the_language_is_switched() {
        var alice = resident();
        alice.takesControl();

        alice.switchesLanguage();

        assertThat(alice.page.toggleText()).isEqualTo("Steuerung abgeben");
        assertThat(alice.page.showsDangerBanner()).isTrue();
    }

    // theme

    @Test
    void shows_the_moon_while_the_page_is_light() {
        assertThat(resident().page.themeIcon()).isEqualTo("images/moon.svg");
    }

    @Test
    void shows_the_sun_after_switching_to_dark() {
        var alice = resident();

        alice.togglesTheme();

        assertThat(alice.page.themeIcon()).isEqualTo("images/sun.svg");
    }

    @Test
    void shows_the_moon_again_after_switching_back_to_light() {
        var alice = resident();

        alice.togglesTheme();
        alice.togglesTheme();

        assertThat(alice.page.themeIcon()).isEqualTo("images/moon.svg");
    }

    @Test
    void keeps_the_chosen_theme_when_the_language_is_switched() {
        var alice = resident();
        alice.togglesTheme();

        alice.switchesLanguage();

        assertThat(alice.page.themeIcon()).isEqualTo("images/sun.svg");
    }

    // log

    @Test
    void shows_no_log_until_it_is_opened() {
        assertThat(resident().page.showsLog()).isFalse();
    }

    @Test
    void the_log_dialog_lists_the_session_events() {
        controller.events.set(List.of("21:09:01 Connected to controller", "21:09:40 Read the values"));
        var alice = resident();

        alice.opensTheLog();

        assertThat(alice.page.showsLog()).isTrue();
        assertThat(alice.page.logText()).isEqualTo("21:09:01 Connected to controller\n21:09:40 Read the values");
    }

    @Test
    void clicking_the_log_button_twice_opens_only_one_dialog() {
        var alice = resident();

        alice.opensTheLog();
        alice.opensTheLog();

        assertThat(alice.page.openLogs()).isEqualTo(1);
    }

    @Test
    void the_open_log_dialog_shows_new_events_as_they_arrive() {
        controller.events.set(List.of("21:09:01 Connected to controller"));
        var alice = resident();
        alice.opensTheLog();

        controller.events.set(List.of("21:09:01 Connected to controller", "21:10:00 Idle, disconnecting"));
        alice.looksAgain();

        assertThat(alice.page.logText()).endsWith("21:10:00 Idle, disconnecting");
    }

    // install hint

    @Test
    void the_install_hint_never_opens_by_itself_only_the_header_button_opens_it() {
        var page = resident(Locale.GERMAN).page;
        for (String platform : List.of("android", "desktop", "mac", "ios")) {
            page.browserIs(platform); // what the browser tells the page on load

            assertThat(page.hasInstallButton()).as(platform).isTrue();
            assertThat(page.installHint()).as(platform).isEmpty(); // nothing covers the heating card
        }

        page.clickInstall();
        assertThat(page.installHint()).contains("Zum Home-Bildschirm");
        page.closeInstallHint();
        assertThat(page.installHint()).isEmpty();
    }

    @Test
    void no_install_button_or_hint_inside_the_installed_app_or_where_installing_does_not_work() {
        var page = lanViewer().page;
        assertThat(page.hasInstallButton()).isFalse(); // until the browser says what it is

        for (String platform : List.of("installed", "")) {
            page.browserIs(platform);
            assertThat(page.hasInstallButton()).as(platform).isFalse();
            assertThat(page.installHint()).as(platform).isEmpty();
        }
    }
}
