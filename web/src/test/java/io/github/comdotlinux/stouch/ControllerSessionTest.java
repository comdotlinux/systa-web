package io.github.comdotlinux.stouch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;

/** Only the parts that need no controller: the session is constructed, never started, so it never connects. */
class ControllerSessionTest {

    final ControllerSession session = new ControllerSession(new EditLock(), "", Duration.ofMinutes(15), "");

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
}
