package io.github.comdotlinux.stouch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class EditLockTest {

    static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-05T12:00:00Z");

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    final TestClock clock = new TestClock();
    final EditLock lock = new EditLock(clock);

    static void callerHasRoles(String... roles) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("a", null, roles));
    }

    @BeforeEach
    void callerIsAdmin() {
        callerHasRoles("ROLE_USER", "ROLE_ADMIN");
    }

    @AfterEach
    void noCaller() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void a_viewer_can_neither_take_nor_keep_the_lock() {
        callerHasRoles("ROLE_USER");

        assertThat(lock.acquire("a")).isFalse();
        assertThat(lock.renew("a")).isFalse();
        assertThat(lock.holder().peek()).isNull();
    }

    @Test
    void the_tour_takes_the_lock_without_any_caller() {
        SecurityContextHolder.clearContext(); // the session worker thread

        assertThat(lock.acquire(ControllerSession.TOUR)).isTrue();
        assertThat(lock.renew(ControllerSession.TOUR)).isTrue();
        assertThat(lock.acquire("a")).isFalse();
    }

    @Test
    void a_holder_who_lost_admin_loses_the_lock_on_the_next_renew() {
        assertThat(lock.acquire("a")).isTrue();

        callerHasRoles("ROLE_USER"); // elevation expired or a different person in the session

        assertThat(lock.renew("a")).isFalse();
        assertThat(lock.holder().peek()).isNull(); // freed now, not after the idle expiry
    }

    @Test
    void a_viewer_renewing_someone_elses_lock_does_not_free_it() {
        assertThat(lock.acquire("a")).isTrue();
        callerHasRoles("ROLE_USER");

        assertThat(lock.renew("b")).isFalse();
        assertThat(lock.holder().peek()).isEqualTo("a");
    }

    @Test
    void one_holder_at_a_time() {
        assertThat(lock.acquire("a")).isTrue();
        assertThat(lock.acquire("b")).isFalse();
        assertThat(lock.renew("b")).isFalse();
        assertThat(lock.holder().peek()).isEqualTo("a");
    }

    @Test
    void only_the_holder_can_release() {
        lock.acquire("a");
        lock.release("b");
        assertThat(lock.holder().peek()).isEqualTo("a");

        lock.release("a");
        assertThat(lock.holder().peek()).isNull();
        assertThat(lock.acquire("b")).isTrue();
    }

    @Test
    void expires_after_idle_and_renew_extends_it() {
        lock.acquire("a");
        clock.now = clock.now.plus(EditLock.IDLE.minusSeconds(1));
        assertThat(lock.renew("a")).isTrue();

        clock.now = clock.now.plus(EditLock.IDLE.minusSeconds(1));
        lock.expire();
        assertThat(lock.holder().peek()).isEqualTo("a");

        clock.now = clock.now.plusSeconds(2);
        lock.expire();
        assertThat(lock.holder().peek()).isNull();
        assertThat(lock.renew("a")).isFalse();
        assertThat(lock.acquire("b")).isTrue();
    }
}
