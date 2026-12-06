package io.github.comdotlinux.stouch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;

/** Only the parts that need no controller: the session is constructed, never started, so it never connects. */
class ControllerSessionTest {

    final ControllerSession session = new ControllerSession(new EditLock(), "", Duration.ofHours(3), Duration.ofHours(1), "");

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

    // when a reading is due: every 3 h while nobody watches, on opening the page once the values are 1 h old

    static final Instant READ = Instant.parse("2026-12-06T09:00:00Z");
    static final Duration EVERY = Duration.ofHours(3);
    static final Duration FRESH = Duration.ofHours(1);

    static boolean due(String now, boolean viewed, Instant readAt, Instant ended, boolean failed) {
        return ControllerSession.readingDue(Instant.parse(now), viewed, readAt, ended, failed, EVERY, FRESH);
    }

    @Test
    void nobody_watching_reads_every_3_hours() {
        assertThat(due("2026-12-06T11:59:00Z", false, READ, READ, false)).isFalse();
        assertThat(due("2026-12-06T12:00:00Z", false, READ, READ, false)).isTrue();
    }

    @Test
    void opening_the_page_reads_only_values_older_than_an_hour() {
        assertThat(due("2026-12-06T09:59:00Z", true, READ, READ, false)).isFalse();
        assertThat(due("2026-12-06T10:00:00Z", true, READ, READ, false)).isTrue();
    }

    @Test
    void the_first_reading_is_due_at_once() {
        assertThat(due("2026-12-06T09:00:00Z", false, null, Instant.EPOCH, false)).isTrue();
        assertThat(due("2026-12-06T09:00:00Z", true, null, Instant.EPOCH, false)).isTrue();
    }

    @Test
    void a_failed_reading_is_repeated_after_a_minute_only_while_someone_watches() {
        var failedAt = Instant.parse("2026-12-06T10:30:00Z");

        assertThat(due("2026-12-06T10:30:30Z", true, READ, failedAt, true)).isFalse();
        assertThat(due("2026-12-06T10:31:00Z", true, READ, failedAt, true)).isTrue();
        assertThat(due("2026-12-06T10:31:00Z", false, READ, failedAt, true)).isFalse();
        assertThat(due("2026-12-06T13:30:00Z", false, READ, failedAt, true)).isTrue();
    }

}
