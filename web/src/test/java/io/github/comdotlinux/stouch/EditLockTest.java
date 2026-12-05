package io.github.comdotlinux.stouch;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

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
