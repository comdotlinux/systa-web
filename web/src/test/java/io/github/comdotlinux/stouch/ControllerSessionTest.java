package io.github.comdotlinux.stouch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import de.freaklamarsch.systarest.ScreenTexts.Text;
import io.github.comdotlinux.stouch.ControllerSession.Meter;
import io.github.comdotlinux.stouch.ControllerSession.Phase;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import io.github.comdotlinux.stouch.ControllerSession.SentTap;
import io.github.comdotlinux.stouch.ControllerSession.Stop;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.core.context.SecurityContextHolder;

/** Only the parts that need no controller: the session is constructed, never started, so it never connects. */
class ControllerSessionTest {

    final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    final EditLock lock = new EditLock();
    final ControllerSession session = new ControllerSession(lock, "", Duration.ofHours(3), Duration.ofMinutes(2),
            "", registry);

    @AfterEach
    void noCaller() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void read_now_is_refused_for_viewers_and_without_a_caller() {
        assertThat(session.readNow()).isFalse();

        EditLockTest.callerHasRoles("ROLE_USER");
        assertThat(session.readNow()).isFalse();
    }

    // when a reading is due: every interval (here 3 h), at once while nobody watches, else after a countdown

    static final Instant READ = Instant.parse("2026-12-06T09:00:00Z");
    static final Duration EVERY = Duration.ofHours(3);

    static boolean due(String now, Instant ended, Instant planned, Instant retryAt) {
        return ControllerSession.readingDue(Instant.parse(now), ended, EVERY, true, planned, retryAt);
    }

    @Test
    void nobody_watching_reads_once_per_interval_at_once_and_a_watched_page_waits_for_the_countdown() {
        assertThat(ControllerSession.readingDue(Instant.parse("2026-12-06T11:59:00Z"), READ, EVERY, false, null, null))
                .isFalse();
        assertThat(ControllerSession.readingDue(Instant.parse("2026-12-06T12:00:00Z"), READ, EVERY, false, null, null))
                .isTrue();
        assertThat(due("2026-12-06T12:00:00Z", READ, null, null)).isFalse(); // a page is open: no countdown planned yet
    }

    @Test
    void a_planned_reading_and_a_retry_are_due_at_their_instant() {
        var at = Instant.parse("2026-12-06T10:31:00Z");

        assertThat(due("2026-12-06T10:30:59Z", READ, at, null)).isFalse();
        assertThat(due("2026-12-06T10:31:00Z", READ, at, null)).isTrue();
        assertThat(due("2026-12-06T10:30:59Z", READ, null, at)).isFalse();
        assertThat(due("2026-12-06T10:31:00Z", READ, null, at)).isTrue();
    }

    @Test
    void the_first_reading_is_due_at_once() {
        assertThat(ControllerSession.readingDue(READ, Instant.EPOCH, EVERY, false, null, null)).isTrue();
    }

    /** A session whose values were read 3 h ago, not yet due again (6 h). */
    EditLock sharedLock;

    ControllerSession staleSession() {
        return readSession(Duration.ofHours(6));
    }

    /** A session whose values were read 3 h ago, read every {@code every}. */
    ControllerSession readSession(Duration every) {
        sharedLock = new EditLock();
        var s = new ControllerSession(sharedLock, "", every, Duration.ofMinutes(2), "", new SimpleMeterRegistry());
        s.startTour(Instant.now().minus(Duration.ofHours(3)));
        s.endTour(Instant.now().minus(Duration.ofHours(3)), null, null);
        return s;
    }

    @Test
    void a_due_reading_with_a_page_open_starts_after_a_2_minute_countdown() {
        var due = readSession(Duration.ofHours(2));
        due.addViewer();
        var now = Instant.now();

        due.planCountdown(now);

        assertThat(due.countdown(now)).isEqualTo(119);
        assertThat(due.phaseAt(now.plusSeconds(119))).isEqualTo(Phase.IDLE);
        assertThat(due.phaseAt(now.plusSeconds(121))).isEqualTo(Phase.CONNECTING);
    }

    @Test
    void a_due_reading_with_no_page_open_starts_at_once() {
        var due = readSession(Duration.ofHours(2));
        var now = Instant.now();

        due.planCountdown(now);

        assertThat(due.countdown(now)).isEqualTo(-1);
        assertThat(due.phaseAt(now)).isEqualTo(Phase.CONNECTING);
    }

    @Test
    void a_page_opened_while_the_due_reading_is_connected_already_lets_it_go_on_without_a_countdown() {
        var due = readSession(Duration.ofHours(2));
        var now = Instant.now();
        due.planCountdown(now, true); // nobody watched: connected, maybe loading the fonts

        due.addViewer();
        due.planCountdown(now.plusSeconds(5), true);

        assertThat(due.countdown(now.plusSeconds(5))).isEqualTo(-1);
        assertThat(due.phaseAt(now.plusSeconds(5))).isEqualTo(Phase.CONNECTING); // still wanted: no disconnect
    }

    // opening a page reads the menus when the newest values, live or from the menus, are 5 min old

    static ControllerSession.Live liveAt(Instant at) {
        return new ControllerSession.Live(at, Map.of("temperature.room", 17.6));
    }

    @Test
    void opening_a_page_while_live_values_arrive_starts_no_reading() {
        var s = staleSession(); // menus read 3 h ago, next in 3 h
        var now = Instant.now();
        s.live(liveAt(now.minusSeconds(60)));

        s.addViewer();
        s.planCountdown(now);

        assertThat(s.countdown(now)).isEqualTo(-1);
        assertThat(s.phaseAt(now.plus(Duration.ofMinutes(10)))).isEqualTo(Phase.IDLE);
    }

    @Test
    void opening_a_page_when_the_live_values_stopped_5_minutes_ago_reads_the_menus_after_the_countdown() {
        var s = staleSession();
        var now = Instant.now();
        s.live(liveAt(now.minus(Duration.ofMinutes(5))));
        s.live(null); // stale

        s.addViewer();
        s.planCountdown(now);

        assertThat(s.countdown(now)).isEqualTo(119);
        assertThat(s.phaseAt(now.plusSeconds(119))).isEqualTo(Phase.IDLE);
        assertThat(s.phaseAt(now.plusSeconds(121))).isEqualTo(Phase.CONNECTING);
    }

    @Test
    void opening_a_page_with_old_live_values_but_menus_read_2_minutes_ago_starts_no_reading() {
        var s = readSession(Duration.ofHours(6));
        var now = Instant.now();
        s.live(liveAt(now.minus(Duration.ofMinutes(30))));
        s.startTour(now.minus(Duration.ofMinutes(2)));
        s.endTour(now.minus(Duration.ofMinutes(2)), null, null);

        s.addViewer();
        s.planCountdown(now);

        assertThat(s.countdown(now)).isEqualTo(-1);
    }

    @Test
    void without_live_values_only_the_time_of_the_menus_counts() {
        var s = staleSession(); // no live round ever, as with stouch.live=false; menus read 3 h ago
        var now = Instant.now();

        s.addViewer();
        s.planCountdown(now);

        assertThat(s.countdown(now)).isEqualTo(119);
    }

    @Test
    void a_page_open_countdown_still_reads_when_the_page_closed() {
        var s = staleSession();
        var now = Instant.now();
        var page = s.addViewer();
        s.planCountdown(now);
        page.remove();
        s.planCountdown(now.plusSeconds(30));

        assertThat(s.phaseAt(now.plusSeconds(150))).isEqualTo(Phase.CONNECTING);
    }

    @Test
    void a_page_opened_while_connected_reads_at_once() {
        var s = staleSession();
        var now = Instant.now();
        s.addViewer();
        s.planCountdown(now, true);

        assertThat(s.phaseAt(now)).isEqualTo(Phase.CONNECTING);
    }

    @Test
    void a_page_left_open_plans_only_once_after_the_reading_completed() {
        var s = staleSession();
        var now = Instant.now();
        s.addViewer();
        s.planCountdown(now);
        assertThat(s.countdown(now)).isEqualTo(119);

        s.startTour(now.plusSeconds(121));
        s.planCountdown(now.plusSeconds(122));
        s.endTour(now.plusSeconds(180), null, null);
        s.planCountdown(now.plusSeconds(181));

        assertThat(s.countdown(now.plusSeconds(181))).isEqualTo(-1);
        assertThat(s.phaseAt(now.plus(Duration.ofMinutes(30)))).isEqualTo(Phase.IDLE);
    }

    @Test
    void after_a_start_the_live_values_get_5_minutes_to_arrive_before_an_opened_page_reads_the_menus() {
        var lockOf = new EditLock();
        var s = new ControllerSession(lockOf, "", Duration.ofHours(6), Duration.ofMinutes(2), Duration.ofMinutes(5),
                true, "", new SimpleMeterRegistry());
        var now = Instant.now();
        s.startTour(now.minus(Duration.ofHours(3)));
        s.endTour(now.minus(Duration.ofHours(3)), null, null); // menus read 3 h ago, no live round yet

        s.addViewer();
        s.planCountdown(now);

        assertThat(s.countdown(now)).isEqualTo(-1);
    }

    @Test
    void a_page_opened_while_someone_has_control_reads_the_menus_once_they_let_go() {
        var s = staleSession();
        var now = Instant.now();
        EditLockTest.callerHasRoles("ROLE_ADMIN");
        assertThat(sharedLock.acquire("alice")).isTrue();

        s.addViewer();
        s.planCountdown(now);
        assertThat(s.countdown(now)).isEqualTo(-1);

        sharedLock.release("alice");
        s.planCountdown(now.plusSeconds(10));
        assertThat(s.countdown(now.plusSeconds(10))).isEqualTo(119);
    }

    @Test
    void a_reading_that_failed_less_than_5_minutes_ago_is_not_tried_again_on_opening_a_page() {
        var s = staleSession();
        var now = Instant.now();
        s.startTour(now.minus(Duration.ofMinutes(2)));
        s.endTour(now.minus(Duration.ofMinutes(2)), "the screen did not settle", TANK_READ); // nobody watched

        s.addViewer();
        s.planCountdown(now);
        assertThat(s.countdown(now)).isEqualTo(-1);
    }

    @Test
    void a_planned_retry_is_not_doubled_by_opening_a_page() {
        // values count as old at once (live-stale-for 0), so only the retry guard keeps the page from planning
        var s = new ControllerSession(new EditLock(), "", Duration.ofHours(6), Duration.ofMinutes(2), Duration.ZERO,
                false, "", new SimpleMeterRegistry());
        var now = Instant.now();
        s.startTour(now.minus(Duration.ofHours(3)));
        s.endTour(now.minus(Duration.ofHours(3)), null, null);
        s.addViewer();
        s.startTour(now);
        s.endTour(now, "the screen did not settle", TANK_READ);
        assertThat(s.retryPending().peek() || lastEvent(s).contains("Reading again in 1 minute")).isTrue();

        s.planCountdown(now.plusSeconds(1));

        assertThat(s.countdown(now.plusSeconds(1))).isEqualTo(-1);
        assertThat(s.phaseAt(now.plusSeconds(30))).isEqualTo(Phase.IDLE);
        assertThat(s.phaseAt(now.plusSeconds(61))).isEqualTo(Phase.CONNECTING); // the retry
    }

    @Test
    void a_countdown_that_started_still_reads_when_every_page_closed() {
        var due = readSession(Duration.ofHours(2));
        var page = due.addViewer();
        var now = Instant.now();
        due.planCountdown(now);

        page.remove();
        due.planCountdown(now.plusSeconds(30));

        assertThat(due.phaseAt(now.plusSeconds(60))).isEqualTo(Phase.IDLE);
        assertThat(due.phaseAt(now.plusSeconds(150))).isEqualTo(Phase.CONNECTING);
    }

    @Test
    void someone_taking_control_hides_the_countdown_and_the_reading_waits_for_the_lock() {
        var due = readSession(Duration.ofHours(2));
        due.addViewer();
        var now = Instant.now();
        due.planCountdown(now);
        assertThat(due.countdown(now)).isEqualTo(119);

        EditLockTest.callerHasRoles("ROLE_ADMIN");
        assertThat(sharedLock.acquire("alice")).isTrue();
        assertThat(due.countdown(now.plusSeconds(10))).isEqualTo(-1);
        assertThat(due.phaseAt(now.plusSeconds(200))).isEqualTo(Phase.IDLE); // countdown over, lock held

        sharedLock.release("alice");
        assertThat(due.countdown(now.plusSeconds(10))).isEqualTo(109); // not over yet: it resumes
        assertThat(due.phaseAt(now.plusSeconds(200))).isEqualTo(Phase.CONNECTING);
    }

    @Test
    void read_now_has_no_delay_also_during_a_countdown() throws InterruptedException {
        var due = readSession(Duration.ofHours(2));
        due.addViewer();
        var now = Instant.now();
        due.planCountdown(now);
        assertThat(due.phaseAt(now)).isEqualTo(Phase.IDLE);

        EditLockTest.callerHasRoles("ROLE_ADMIN");
        assertThat(due.readNow()).isTrue();
        for (int i = 0; i < 40 && due.phaseAt(now) != Phase.CONNECTING; i++) {
            Thread.sleep(50); // readNow sets its flag on the session's worker thread
        }
        assertThat(due.phaseAt(now)).isEqualTo(Phase.CONNECTING);
        due.planCountdown(now);
        assertThat(due.countdown(now)).isEqualTo(-1);
    }

    @Test
    void a_failed_reading_is_repeated_after_a_minute_only_when_a_page_is_open_and_the_log_keeps_the_retry_line() {
        var stale = staleSession();
        var page = stale.addViewer();
        var now = Instant.now();

        stale.startTour(now);
        stale.endTour(now, "the screen did not change after the tap at step 15", 15);
        stale.idleDisconnect(now); // what the next tick does: it must not bury the retry line

        // step 15 is in the section "Hot water times 2": the retry goes on there
        assertThat(stale.events().peek().getLast()).endsWith("Reading again in 1 minute from \"Hot water times 2\"");
        assertThat(stale.phaseAt(now.plusSeconds(59))).isEqualTo(Phase.IDLE);
        assertThat(stale.phaseAt(now.plusSeconds(61))).isEqualTo(Phase.CONNECTING);

        // nobody watches any more: no retry, only the schedule
        page.remove();
        stale.planCountdown(now.plusSeconds(30));
        assertThat(stale.phaseAt(now.plusSeconds(61))).isEqualTo(Phase.IDLE);
    }

    // how far a reading is, for every viewer, and the stop they are told about

    @Test
    void a_due_reading_is_connecting_until_the_session_connects_and_none_while_someone_has_control() {
        assertThat(session.phaseAt(READ)).isEqualTo(Phase.CONNECTING); // never read yet: due at once

        EditLockTest.callerHasRoles("ROLE_ADMIN");
        lock.acquire("alice");

        assertThat(session.phaseAt(READ)).isEqualTo(Phase.IDLE);
    }

    @Test
    void a_stopped_reading_tells_its_step_and_the_values_that_stay_and_frees_the_controller() {
        session.startTour(READ);
        session.endTour(READ, null, null); // a complete reading first: its values stay
        String lastRead = session.lastTour().peek();
        assertThat(session.stopped().peek()).isNull();

        session.startTour(READ.plusSeconds(60));
        assertThat(lock.holder().peek()).isEqualTo(ControllerSession.TOUR);
        Instant stop = READ.plusSeconds(96);
        session.endTour(stop, "the screen did not change after the tap at step 15", 15);

        assertThat(session.stopped().peek()).isEqualTo(new Stop(stop, 15, lastRead));
        assertThat(lastRead).isNotEmpty();
        assertThat(lock.holder().peek()).isNull();
        assertThat(session.phaseAt(stop.plusSeconds(1))).isEqualTo(Phase.IDLE); // nobody watches: next in 3 h
        assertThat(session.events().peek().getLast()).contains("Reading stopped at step 15: the screen did not change");
    }

    @Test
    void a_stop_text_has_the_step_the_screen_and_the_last_button() {
        assertThat(ControllerSession.stopText(5, "Heating circuit", 8, "the screen did not change after the tap"))
                .isEqualTo("Reading stopped at step 5 on \"Heating circuit\" after tapping button 8: "
                        + "the screen did not change after the tap");
        assertThat(ControllerSession.stopText(null, null, -1, "disconnected"))
                .isEqualTo("Reading stopped: disconnected");
    }

    @Test
    void a_reading_stopped_by_a_disconnect_has_no_step() {
        session.startTour(READ);
        session.endTour(READ, "disconnected", null);

        assertThat(session.stopped().peek()).isEqualTo(new Stop(READ, null, ""));
    }

    @Test
    void a_tap_log_line_has_the_step_the_button_the_screen_before_and_what_the_screen_did_after() {
        var tap = new SentTap(15, 51, 51, ControllerSession.brief("Hot water\n47 °C", Set.of(52, 8, 51, 9)), 180, READ,
                "");

        assertThat(tap.line(READ.plusMillis(500), ControllerSession.brief("Hot water program", Set.of(25, 1, 20, 8))))
                .isEqualTo("step 15 tap 51 (display: 51) on \"Hot water\" [8, 9, 51, 52], last packet 180 ms before"
                        + " -> changed after 500 ms: \"Hot water program\" [1, 8, 20, 25]");
        assertThat(tap.line(null, "")).endsWith("last packet 180 ms before -> no change");
    }

    // a run reads every section, in one attempt or more: a retry goes on in the section the last attempt stopped in

    static final int SOLAR_READ = 29; // the step that reads "Solar" (section 4)
    static final int TANK_READ = 32; // the step that reads "Tank" (section 5)
    static final int FAULTS_READ = 52; // the step that reads "Sensor fault" (section 7, the last)

    String lastEvent(ControllerSession s) {
        return s.events().peek().getLast();
    }

    @Test
    void a_retry_goes_on_in_the_section_that_stopped_and_never_reads_the_earlier_ones_again() {
        var stale = staleSession();
        stale.addViewer();
        var now = Instant.now();

        stale.startTour(now);
        assertThat(lastEvent(stale)).endsWith("Reading the values from the menus"); // a new run: every section
        stale.endTour(now, "the screen did not change after the tap at step 29", SOLAR_READ);
        assertThat(lastEvent(stale)).endsWith("Reading again in 1 minute from \"Solar\"");

        Instant retry = now.plusSeconds(61);
        stale.startTour(retry);
        assertThat(lastEvent(stale)).endsWith("Reading the values from the menus, from \"Solar\" on");
        assertThat(stale.readingSince().peek()).isEqualTo(now); // the run's start: cards read before stay read

        stale.endTour(retry, "button 18 is not on the screen", TANK_READ); // Solar was read this time
        assertThat(lastEvent(stale)).endsWith("Reading again in 1 minute from \"Tank\"");
    }

    @Test
    void a_section_that_failed_3_times_is_skipped_and_the_next_attempt_starts_with_the_following_one() {
        var stale = staleSession();
        stale.addViewer();
        var now = Instant.now();

        for (int attempt = 0; attempt < ControllerSession.SECTION_ATTEMPTS; attempt++) {
            stale.startTour(now);
            stale.endTour(now, "the screen did not settle", TANK_READ);
            now = now.plusSeconds(61);
        }

        assertThat(stale.events().peek()).anyMatch(e -> e.endsWith("Skipped \"Tank\" after 3 failed attempts; "
                + "read again at the next scheduled reading or Read now"));
        assertThat(lastEvent(stale)).endsWith("Reading again in 1 minute from \"Boiler\"");
        stale.startTour(now);
        assertThat(lastEvent(stale)).endsWith("Reading the values from the menus, from \"Boiler\" on");
    }

    @Test
    void a_failure_on_the_way_to_the_main_menu_counts_against_no_section_and_3_in_a_row_end_the_run() {
        var stale = staleSession();
        var page = stale.addViewer();
        var now = Instant.now();
        stale.startTour(now);
        stale.endTour(now, "stopped", SOLAR_READ);

        for (int attempt = 1; attempt < ControllerSession.MENU_ATTEMPTS; attempt++) {
            stale.startTour(now);
            stale.endTour(now, "nothing drawn at step 0 after 15 s", 0); // in the prelude
            assertThat(lastEvent(stale)).endsWith("Reading again in 1 minute from \"Solar\""); // Solar not skipped
        }
        stale.startTour(now);
        // the first section's tap still on the home screen: the main menu was never reached
        stale.endTour(now, "button 31 is not on the screen, only [11, 30]", SOLAR_READ - 1);

        assertThat(lastEvent(stale)).endsWith("Did not reach the main menu in 3 attempts; "
                + "read again at the next scheduled reading or Read now"); // no retry line after it
        assertThat(stale.events().peek()).noneMatch(e -> e.contains("Skipped"));
        assertThat(stale.retryPending().peek()).isFalse();
        stale.planCountdown(now.plusSeconds(1));
        assertThat(stale.countdown(now.plusSeconds(1))).isEqualTo(-1);
        stale.startTour(now.plus(Duration.ofHours(6)));
        assertThat(lastEvent(stale)).endsWith("Reading the values from the menus"); // a new run, every section
    }

    @Test
    void a_run_that_skipped_a_section_reads_no_more_until_the_schedule_not_on_opening_a_page() {
        var stale = staleSession();
        var page = stale.addViewer();
        var now = Instant.now();
        for (int attempt = 0; attempt < ControllerSession.SECTION_ATTEMPTS; attempt++) {
            stale.startTour(now);
            stale.endTour(now, "the screen did not settle", FAULTS_READ); // the last section
        }

        assertThat(lastEvent(stale)).endsWith("Skipped \"Faults\" after 3 failed attempts; "
                + "read again at the next scheduled reading or Read now"); // no retry line after it
        assertThat(stale.retryPending().peek()).isFalse();
        stale.planCountdown(now.plusSeconds(1));
        assertThat(stale.countdown(now.plusSeconds(1))).isEqualTo(-1);
        assertThat(stale.phaseAt(now.plus(Duration.ofMinutes(30)))).isEqualTo(Phase.IDLE);
        // the schedule reads again, every section (with the page closed at once, without a countdown)
        page.remove();
        assertThat(stale.phaseAt(now.plus(Duration.ofHours(6)))).isEqualTo(Phase.CONNECTING);
        stale.startTour(now.plus(Duration.ofHours(6)));
        assertThat(lastEvent(stale)).endsWith("Reading the values from the menus");
    }

    @Test
    void only_a_run_that_read_every_section_is_complete_and_read_now_starts_a_new_run(@TempDir Path dir)
            throws InterruptedException {
        var s = new ControllerSession(new EditLock(), "", EVERY, Duration.ZERO,
                dir.resolve("values.json").toString(), new SimpleMeterRegistry());
        s.addViewer();
        Instant now = READ;
        for (int attempt = 0; attempt < ControllerSession.SECTION_ATTEMPTS; attempt++) {
            s.startTour(now);
            s.endTour(now, "the screen did not settle", TANK_READ);
            now = now.plusSeconds(61);
        }
        s.startTour(now);
        s.endTour(now, null, null); // the boiler was read: the run is over, without the tank

        assertThat(lastEvent(s)).endsWith("Read the values except \"Tank\"");
        assertThat(s.lastTour().peek()).isEmpty();
        assertThat(dir.resolve("readings.jsonl")).doesNotExist();

        EditLockTest.callerHasRoles("ROLE_ADMIN");
        assertThat(s.readNow()).isTrue();
        for (int i = 0; i < 40 && s.phaseAt(now) != Phase.CONNECTING; i++) {
            Thread.sleep(50); // readNow sets its flag on the session's worker thread
        }
        s.startTour(now);
        assertThat(lastEvent(s)).endsWith("Reading the values from the menus"); // every section again
        s.endTour(now, null, null);

        assertThat(lastEvent(s)).endsWith("Read the values");
        assertThat(s.lastTour().peek()).isNotEmpty();
        assertThat(dir.resolve("readings.jsonl")).exists();
    }

    // the boiler meter history, for the starts in the last 24 h and 7 days

    static Meter meter(Instant read) {
        return new Meter(read, new Screen("Boiler meter", "10:00",
                List.of(new Text(20, 134, "starts"), new Text(300, 133, "21445"))));
    }

    @Test
    void the_meter_history_drops_readings_older_than_8_days_when_one_is_added() {
        session.addMeter(meter(READ.minus(Duration.ofDays(9))));
        session.addMeter(meter(READ.minus(Duration.ofDays(7))));
        session.addMeter(meter(READ));

        assertThat(session.meters().peek()).containsExactly(meter(READ.minus(Duration.ofDays(7))), meter(READ));
    }

    @Test
    void the_boiler_meter_screen_reaches_the_dashboard_and_the_meter_history_when_it_is_read() {
        var latest = meter(READ);

        assertThatCode(() -> session.keepScreen(READ, latest.screen())).doesNotThrowAnyException();

        assertThat(session.values().peek()).extracting(s -> s.peek()).containsExactly(latest.screen());
        assertThat(session.meters().peek()).containsExactly(latest);
    }

    static Screen screen(String name, String time, Instant at) {
        return new Screen(name, time, List.of(new Text(20, 53, name + " " + time)), at);
    }

    @Test
    void a_stopped_reading_keeps_the_screens_it_read_with_their_time_and_leaves_the_others() {
        session.startTour(READ);
        session.keepScreen(READ, screen("Heating circuit", "09:00", READ));
        session.keepScreen(READ, screen("Hot water", "09:00", READ));
        session.endTour(READ.plusSeconds(60), null, null); // complete: the last read
        String lastRead = session.lastTour().peek();

        Instant later = READ.plusSeconds(3600);
        session.startTour(later);
        session.keepScreen(later, screen("Heating circuit", "10:00", later)); // read before the stop
        session.endTour(later.plusSeconds(30), "the screen did not change after the tap", 8);

        assertThat(session.values().peek()).extracting(s -> s.peek()).containsExactly(
                screen("Heating circuit", "10:00", later), screen("Hot water", "09:00", READ));
        assertThat(session.lastTour().peek()).isEqualTo(lastRead); // only complete readings count
        assertThat(session.stopped().peek()).isNotNull();
    }

    @Test
    void a_stopped_reading_saves_its_screens_without_claiming_a_complete_reading(@TempDir Path dir) {
        String values = dir.resolve("values.json").toString();
        var first = new ControllerSession(new EditLock(), "", EVERY, Duration.ZERO, values, new SimpleMeterRegistry());
        first.startTour(READ);
        first.keepScreen(READ, screen("Heating circuit", "09:00", READ));
        first.endTour(READ.plusSeconds(30), "the screen did not settle at step 7", 7);

        var restarted = new ControllerSession(new EditLock(), "", EVERY, Duration.ZERO, values, new SimpleMeterRegistry());
        restarted.load(); // no worker: it would connect to the real controller

        assertThat(restarted.values().peek()).extracting(s -> s.peek())
                .containsExactly(screen("Heating circuit", "09:00", READ));
        assertThat(restarted.lastTour().peek()).isEmpty(); // no complete reading yet: it is read again when due
    }

    @Test
    void the_meter_history_is_saved_next_to_the_values_file_and_loaded_on_start(@TempDir Path dir) {
        String values = dir.resolve("values.json").toString();
        var before = new ControllerSession(new EditLock(), "", EVERY, Duration.ZERO, values, new SimpleMeterRegistry());
        before.addMeter(meter(READ.minus(Duration.ofDays(1))));
        before.addMeter(meter(READ));
        before.saveMeters();

        assertThat(dir.resolve("boiler-meter.json")).exists();
        var restarted = new ControllerSession(new EditLock(), "", EVERY, Duration.ZERO, values, new SimpleMeterRegistry());
        restarted.loadMeters(READ);
        assertThat(restarted.meters().peek()).containsExactly(meter(READ.minus(Duration.ofDays(1))), meter(READ));
        // a week later the older one is past the 8 days
        var aWeekLater = new ControllerSession(new EditLock(), "", EVERY, Duration.ZERO, values, new SimpleMeterRegistry());
        aWeekLater.loadMeters(READ.plus(Duration.ofDays(7).plusHours(1)));
        assertThat(aWeekLater.meters().peek()).containsExactly(meter(READ));
    }

    @Test
    void without_a_values_file_the_meter_history_stays_in_memory() {
        session.addMeter(meter(READ));
        session.saveMeters();
        session.loadMeters(READ);

        assertThat(session.meters().peek()).containsExactly(meter(READ));
    }

    // the values of complete readings as metrics (pushed over OTLP when enabled) and in readings.jsonl

    double gauge(String name, String sensor) {
        return registry.get(name).tag("sensor", sensor).gauge().value();
    }

    @Test
    void a_complete_reading_shows_on_the_gauges_grouped_by_unit_with_a_sensor_tag() {
        assertThat(registry.find("systa.temperature").gauges()).isEmpty(); // nothing before the first reading
        assertThat(registry.get("systa.reading.last").gauge().value()).isNaN();

        session.gauges(HeatingValues.from(HeatingValuesTest.READING));

        assertThat(registry.get("systa.temperature").gauges()).hasSize(17)
                .allMatch(g -> "celsius".equals(g.getId().getBaseUnit()));
        assertThat(gauge("systa.temperature", "room")).isEqualTo(21.5);
        assertThat(gauge("systa.temperature", "outside")).isEqualTo(-1.6);
        assertThat(gauge("systa.temperature", "buffer_bottom")).isEqualTo(54.6);
        assertThat(gauge("systa.flow", "drinking_water_max")).isEqualTo(17.4);
        assertThat(registry.get("systa.flow").gauge().getId().getBaseUnit()).isEqualTo("liters_per_minute");
        assertThat(gauge("systa.energy", "solar_total")).isEqualTo(28508);
        assertThat(gauge("systa.pressure", "boiler")).isEqualTo(1.9);
        assertThat(registry.get("systa.boiler.on").gauge().value()).isEqualTo(1);
        assertThat(registry.get("systa.boiler.operating.hours").gauge().value()).isEqualTo(15931);
        assertThat(registry.get("systa.boiler.starts").gauge().value()).isEqualTo(21445);
        assertThat(registry.getMeters()).hasSize(27); // 26 values and the time of the reading
    }

    @Test
    void the_fault_pages_show_on_one_gauge_tagged_by_area_1_for_a_fault_and_0_for_none() {
        assertThat(registry.find("systa.fault").gauges()).isEmpty(); // nothing before a reading with the fault pages
        session.gauges(HeatingValues.from(HeatingValuesTest.READING));
        assertThat(registry.find("systa.fault").gauges()).isEmpty();

        session.gauges(HeatingValues.from(Stream.concat(HeatingValuesTest.READING.stream(),
                HeatingValuesTest.FAULTS.stream()).toList()));

        assertThat(registry.get("systa.fault").gauges()).hasSize(5);
        assertThat(registry.get("systa.fault").tag("area", "solar").gauge().value()).isEqualTo(1);
        for (String area : List.of("sensor", "boiler", "hot_water", "hot_water_message")) {
            assertThat(registry.get("systa.fault").tag("area", area).gauge().value()).isZero();
        }
        assertThat(registry.get("systa.temperature").gauges()).hasSize(17); // the others as before
    }

    @Test
    void the_gauges_keep_a_reading_until_the_next_and_a_value_missing_from_it_reads_nan_not_0() {
        session.gauges(HeatingValues.from(HeatingValuesTest.READING));
        assertThat(gauge("systa.temperature", "collector")).isEqualTo(54.0);

        var nextWithoutSolar = HeatingValuesTest.READING.stream().filter(s -> s != HeatingValuesTest.SOLAR).toList();
        session.gauges(HeatingValues.from(nextWithoutSolar));

        assertThat(gauge("systa.temperature", "collector")).isNaN();
        assertThat(gauge("systa.energy", "solar_today")).isNaN();
        assertThat(gauge("systa.temperature", "room")).isEqualTo(21.5);
        assertThat(registry.getMeters()).hasSize(27); // the same gauges, none twice
    }

    @Test
    void fresh_live_values_go_first_on_the_gauges_and_stale_ones_fall_back_to_the_reading_registered_once() {
        session.gauges(HeatingValues.from(HeatingValuesTest.READING));
        int meters = registry.getMeters().size();

        session.live(new ControllerSession.Live(READ, Map.of("temperature.room", 17.6, "temperature.outside", 1.1)));
        assertThat(gauge("systa.temperature", "room")).isEqualTo(17.6);
        assertThat(gauge("systa.temperature", "buffer_bottom")).isEqualTo(54.6); // not live: the reading's

        session.live(null); // stale
        assertThat(gauge("systa.temperature", "room")).isEqualTo(21.5);
        session.gauges(HeatingValues.from(HeatingValuesTest.READING));
        assertThat(registry.getMeters()).hasSize(meters);
    }

    @Test
    void live_boiler_counters_go_into_the_meter_history_once_an_hour_and_count_as_starts(@TempDir Path dir) {
        var withFile = new ControllerSession(new EditLock(), "", EVERY, Duration.ZERO,
                dir.resolve("values.json").toString(), new SimpleMeterRegistry());
        withFile.addMeter(meter(READ.minus(Duration.ofMinutes(30))));
        var counters = Map.of("boiler.operating.hours", 15987.0, "boiler.starts", 21480.0);

        withFile.live(new ControllerSession.Live(READ, counters)); // a tour's meter half an hour ago
        withFile.live(new ControllerSession.Live(READ.plus(Duration.ofMinutes(31)), counters));
        withFile.live(new ControllerSession.Live(READ.plus(Duration.ofMinutes(40)), counters));

        assertThat(withFile.meters().peek()).containsExactly(meter(READ.minus(Duration.ofMinutes(30))),
                new Meter(READ.plus(Duration.ofMinutes(31)), null, 15987L, 21480L));
        var restarted = new ControllerSession(new EditLock(), "", EVERY, Duration.ZERO,
                dir.resolve("values.json").toString(), new SimpleMeterRegistry());
        restarted.loadMeters(READ);
        assertThat(restarted.meters().peek()).isEqualTo(withFile.meters().peek());
    }

    @Test
    void every_complete_reading_is_one_json_line_in_readings_jsonl_next_to_the_values_file(@TempDir Path dir)
            throws Exception {
        var withFile = new ControllerSession(new EditLock(), "", EVERY, Duration.ZERO, dir.resolve("values.json").toString(),
                new SimpleMeterRegistry());
        var second = new LinkedHashMap<String, Double>();
        second.put("temperature.room", 21.0);
        second.put("boiler.on", 0.0);

        withFile.append(READ, Map.of("temperature.room", 21.5));
        withFile.append(READ.plus(EVERY), second);

        assertThat(Files.readAllLines(dir.resolve("readings.jsonl"))).containsExactly(
                "{\"at\":\"2026-12-06T09:00:00Z\",\"values\":{\"temperature.room\":21.5}}",
                "{\"at\":\"2026-12-06T12:00:00Z\",\"values\":{\"temperature.room\":21.0,\"boiler.on\":0.0}}");
    }

    @Test
    void without_a_values_file_there_is_no_readings_file_and_appending_does_nothing() {
        assertThatCode(() -> session.append(READ, Map.of("temperature.room", 21.5))).doesNotThrowAnyException();
    }

    static final String SHORT = "Reading the values from the menus, only the screens with values that do not come live";

    @Test
    void a_run_with_fresh_live_values_is_short_and_a_whole_one_follows_control_and_comes_every_3_days() {
        var s = readSession(Duration.ofHours(2)); // its whole run was 3 h ago
        var now = Instant.now();
        s.live(liveAt(now));

        s.startTour(now);
        assertThat(lastEvent(s)).endsWith(SHORT);
        s.endTour(now.plusSeconds(40), null, null);
        assertThat(lastEvent(s)).endsWith("Read the values");

        EditLockTest.callerHasRoles("ROLE_ADMIN");
        assertThat(sharedLock.acquire("alice")).isTrue(); // her taps may change a setting
        s.planCountdown(now.plusSeconds(60));
        sharedLock.release("alice");
        Instant afterControl = now.plus(Duration.ofHours(2));
        s.startTour(afterControl);
        assertThat(lastEvent(s)).endsWith("Reading the values from the menus");
        s.endTour(afterControl.plusSeconds(80), null, null);

        s.startTour(afterControl.plus(Duration.ofHours(2)));
        assertThat(lastEvent(s)).endsWith(SHORT);
        s.endTour(afterControl.plus(Duration.ofHours(2)).plusSeconds(40), null, null);

        s.startTour(afterControl.plus(Duration.ofHours(25))); // a day after the whole run: still short
        assertThat(lastEvent(s)).endsWith(SHORT);
        s.endTour(afterControl.plus(Duration.ofHours(25)).plusSeconds(40), null, null);

        s.startTour(afterControl.plus(Duration.ofHours(71)));
        assertThat(lastEvent(s)).endsWith(SHORT);
        s.endTour(afterControl.plus(Duration.ofHours(71)).plusSeconds(40), null, null);

        s.startTour(afterControl.plus(ControllerSession.WHOLE_EVERY)); // 72 h after the whole run
        assertThat(lastEvent(s)).endsWith("Reading the values from the menus");
    }

    @Test
    void within_72_h_of_the_whole_run_read_now_makes_the_run_whole() throws InterruptedException {
        sharedLock = new EditLock();
        var s = new ControllerSession(sharedLock, "", Duration.ofHours(2), Duration.ofMinutes(2), "",
                new SimpleMeterRegistry());
        var now = Instant.now();
        s.live(liveAt(now));
        s.startTour(now); // whole: the first run after a start
        s.endTour(now.plusSeconds(80), null, null);

        var later = now.plus(Duration.ofHours(48));
        s.startTour(later);
        assertThat(lastEvent(s)).endsWith(SHORT);
        s.endTour(later.plusSeconds(40), null, null);

        EditLockTest.callerHasRoles("ROLE_ADMIN");
        assertThat(s.readNow()).isTrue();
        for (int i = 0; i < 40 && s.phaseAt(later.plusSeconds(60)) != Phase.CONNECTING; i++) {
            Thread.sleep(50); // readNow sets its flag on the session's worker thread
        }
        s.startTour(later.plusSeconds(60));
        assertThat(lastEvent(s)).endsWith("Reading the values from the menus");
    }

    @Test
    void control_between_two_attempts_of_a_whole_run_makes_the_next_run_whole_again() {
        sharedLock = new EditLock();
        var s = new ControllerSession(sharedLock, "", Duration.ofHours(2), Duration.ofMinutes(2), "",
                new SimpleMeterRegistry());
        var now = Instant.now();
        s.live(liveAt(now));
        s.addViewer();
        s.startTour(now); // whole: the first run after a start
        s.endTour(now.plusSeconds(30), "the screen did not settle", 32); // stopped in "Tank", after the settings
        EditLockTest.callerHasRoles("ROLE_ADMIN");
        assertThat(sharedLock.acquire("alice")).isTrue();
        s.planCountdown(now.plusSeconds(40));
        sharedLock.release("alice");
        s.startTour(now.plusSeconds(100));
        assertThat(lastEvent(s)).endsWith("from \"Tank\" on");
        s.endTour(now.plusSeconds(140), null, null);

        s.startTour(now.plus(Duration.ofHours(2)));
        assertThat(lastEvent(s)).endsWith("Reading the values from the menus"); // the settings were read before her
    }

    @Test
    void a_run_without_live_values_or_after_a_start_reads_every_screen() {
        sharedLock = new EditLock();
        var started = new ControllerSession(sharedLock, "", Duration.ofHours(2), Duration.ofMinutes(2), "",
                new SimpleMeterRegistry());
        var now = Instant.now();
        started.live(liveAt(now));
        started.startTour(now); // live values, but no whole run since the start
        assertThat(lastEvent(started)).endsWith("Reading the values from the menus");
        started.endTour(now.plusSeconds(80), null, null);

        started.live(null); // stale
        started.startTour(now.plus(Duration.ofHours(2)));
        assertThat(lastEvent(started)).endsWith("Reading the values from the menus");
    }

    @Test
    void a_short_run_that_skips_the_fault_pages_ends() {
        var s = readSession(Duration.ofHours(2));
        var now = Instant.now();
        s.live(liveAt(now));
        s.addViewer();

        s.startTour(now);
        assertThat(lastEvent(s)).endsWith(SHORT);
        for (int attempt = 0; attempt < ControllerSession.SECTION_ATTEMPTS; attempt++) {
            s.endTour(now.plusSeconds(10), "the screen did not settle", FAULTS_READ);
            if (attempt < ControllerSession.SECTION_ATTEMPTS - 1) {
                s.startTour(now.plusSeconds(70));
                assertThat(lastEvent(s)).endsWith("from \"Faults\" on");
            }
        }
        assertThat(s.events().peek()).anyMatch(e -> e.contains("Skipped \"Faults\" after 3 failed attempts"))
                .noneMatch(e -> e.contains("\"Tank\"") || e.contains("\"Solar\"")); // no other section to go on with
        assertThat(s.retryPending().peek()).isFalse();
    }

    @Test
    void a_short_run_reads_tank_and_boiler_too_and_a_retry_goes_on_there() {
        var s = readSession(Duration.ofHours(1));
        var now = Instant.now();
        s.live(liveAt(now));
        s.addViewer();

        s.startTour(now);
        assertThat(lastEvent(s)).endsWith(SHORT);
        s.endTour(now.plusSeconds(10), "the screen did not settle", TANK_READ);
        s.startTour(now.plusSeconds(70));
        assertThat(lastEvent(s)).endsWith("from \"Tank\" on");
    }

    @Test
    void after_a_short_run_the_gauges_keep_the_pressure_and_tank_values_of_the_whole_run_but_no_old_live_value() {
        sharedLock = new EditLock();
        var s = new ControllerSession(sharedLock, "", Duration.ofHours(2), Duration.ofMinutes(2), "",
                new SimpleMeterRegistry());
        var now = Instant.now();
        s.startTour(now); // whole: the first run after a start
        s.keepScreen(now.plusSeconds(5), new Screen("Boiler", "12:00", List.of(new Text(310, 163, "1,9 bar")),
                now.plusSeconds(5)));
        s.keepScreen(now.plusSeconds(6), new Screen("Solar", "12:00", List.of(new Text(110, 87, "Collector"),
                new Text(300, 86, "36,2 °C")), now.plusSeconds(6)));
        s.keepScreen(now.plusSeconds(7), new Screen("Tank measurement 4", "12:00", List.of(
                new Text(20, 53, "Temperature hot water"), new Text(300, 76, "44,8 °C")), now.plusSeconds(7)));
        s.endTour(now.plusSeconds(80), null, null);
        assertThat(s.value("temperature.collector")).isEqualTo(36.2);

        var next = now.plus(Duration.ofHours(2));
        s.live(new ControllerSession.Live(next, Map.of("temperature.collector", 12.0)));
        s.startTour(next);
        assertThat(lastEvent(s)).endsWith(SHORT);
        s.keepScreen(next.plusSeconds(5), new Screen("Sensor fault", "14:00", List.of(new Text(31, 28, "System"),
                new Text(20, 53, "Sensor fault"), new Text(300, 134, "E12")), next.plusSeconds(5)));
        s.endTour(next.plusSeconds(40), null, null);

        assertThat(s.value("fault.sensor")).isEqualTo(1.0); // read by the short run
        assertThat(s.value("pressure.boiler")).isEqualTo(1.9); // this short run did not read it: kept
        assertThat(s.value("temperature.hot_water_outlet")).isEqualTo(44.8); // the tank pages too
        assertThat(s.value("temperature.collector")).isEqualTo(12.0); // live
        s.live(null); // the live values stop
        assertThat(s.value("temperature.collector")).isNaN(); // not the 2 h old 36.2
        assertThat(s.value("pressure.boiler")).isEqualTo(1.9);
    }

    // a restart alone causes no whole run: its start and the last control are kept in the values file

    static final Screen BOILER = new Screen("Boiler", "09:00", List.of(new Text(310, 163, "1,9 bar")), READ);

    /** A session on {@code values} whose whole run started at {@link #READ} and completed; nobody looks at it. */
    ControllerSession wholeRunOn(String values, EditLock lock) {
        var s = new ControllerSession(lock, "", Duration.ofHours(2), Duration.ZERO, values, new SimpleMeterRegistry());
        s.load();
        s.live(liveAt(READ));
        s.startTour(READ);
        assertThat(lastEvent(s)).endsWith("Reading the values from the menus");
        s.keepScreen(READ, BOILER);
        s.endTour(READ.plusSeconds(80), null, null);
        return s;
    }

    ControllerSession restarted(String values, Instant liveAt) {
        var s = new ControllerSession(new EditLock(), "", Duration.ofHours(2), Duration.ZERO, values,
                new SimpleMeterRegistry());
        s.load(); // no worker: it would connect to the real controller
        s.live(liveAt(liveAt));
        return s;
    }

    @Test
    void after_a_restart_the_run_is_short_while_the_whole_run_is_under_3_days_old_and_whole_after(@TempDir Path dir) {
        String values = dir.resolve("values.json").toString();
        wholeRunOn(values, new EditLock());

        var soon = READ.plus(Duration.ofHours(2));
        var s = restarted(values, soon);
        s.startTour(soon);
        assertThat(lastEvent(s)).endsWith(SHORT);

        var twoDaysLater = READ.plus(Duration.ofHours(48));
        var still = restarted(values, twoDaysLater);
        still.startTour(twoDaysLater);
        assertThat(lastEvent(still)).endsWith(SHORT);

        var threeDaysLater = READ.plus(ControllerSession.WHOLE_EVERY);
        var late = restarted(values, threeDaysLater);
        late.startTour(threeDaysLater);
        assertThat(lastEvent(late)).endsWith("Reading the values from the menus");
    }

    @Test
    void after_a_restart_the_run_is_whole_when_someone_had_control_since_the_whole_run(@TempDir Path dir) {
        String values = dir.resolve("values.json").toString();
        var lock = new EditLock();
        var s = wholeRunOn(values, lock);
        EditLockTest.callerHasRoles("ROLE_ADMIN");
        assertThat(lock.acquire("alice")).isTrue();
        s.planCountdown(READ.plus(Duration.ofMinutes(30))); // control starts: saved
        lock.release("alice");
        s.planCountdown(READ.plus(Duration.ofMinutes(31))); // and ends: saved again

        var next = READ.plus(Duration.ofHours(2));
        var after = restarted(values, next);
        after.startTour(next);
        assertThat(lastEvent(after)).endsWith("Reading the values from the menus");
    }

    @Test
    void a_values_file_from_before_the_kept_times_starts_with_a_whole_run(@TempDir Path dir) throws Exception {
        Path values = dir.resolve("values.json");
        Files.writeString(values, new tools.jackson.databind.json.JsonMapper().writeValueAsString(
                Map.of("read", READ, "screens", List.of(BOILER)))); // the old format: no "whole", no "control"

        var soon = READ.plus(Duration.ofHours(2));
        var s = restarted(values.toString(), soon);
        assertThat(s.value("pressure.boiler")).isEqualTo(1.9); // its screens are loaded
        s.startTour(soon);
        assertThat(lastEvent(s)).endsWith("Reading the values from the menus");
    }

    @Test
    void without_a_values_file_the_first_run_is_whole(@TempDir Path dir) {
        var now = READ.plus(Duration.ofHours(2));
        var s = restarted(dir.resolve("values.json").toString(), now);
        s.startTour(now);
        assertThat(lastEvent(s)).endsWith("Reading the values from the menus");
    }

    @Test
    void after_a_restart_and_a_short_run_the_gauges_keep_the_saved_pressure(@TempDir Path dir) {
        String values = dir.resolve("values.json").toString();
        wholeRunOn(values, new EditLock());

        var next = READ.plus(Duration.ofHours(2));
        var s = restarted(values, next);
        s.startTour(next);
        assertThat(lastEvent(s)).endsWith(SHORT);
        s.endTour(next.plusSeconds(40), null, null);

        assertThat(s.value("pressure.boiler")).isEqualTo(1.9);
    }
}
