package io.github.comdotlinux.stouch;

import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * One editor at a time. The lock expires after {@link #IDLE} without a tap. Holders are opaque per-tab tokens; the
 * {@link #holder()} signal stays on the server, views only send their users a derived "you / someone else / nobody".
 */
@Service
public class EditLock {

    static final Duration IDLE = Duration.ofMinutes(3);

    private final Clock clock;
    private final SharedValueSignal<String> holderSignal = new SharedValueSignal<>(String.class);
    private String holder;
    private Instant lastActivity;

    public EditLock() {
        this(Clock.systemUTC());
    }

    EditLock(Clock clock) {
        this.clock = clock;
    }

    /** Takes the lock if nobody holds it, or renews it for its holder. */
    public synchronized boolean acquire(String who) {
        expire();
        if (holder != null && !holder.equals(who)) {
            return false;
        }
        lastActivity = clock.instant();
        setHolder(who);
        return true;
    }

    /** Keeps the lock alive for its holder; {@code false} if {@code who} does not hold it. */
    public synchronized boolean renew(String who) {
        expire();
        if (holder == null || !holder.equals(who)) {
            return false;
        }
        lastActivity = clock.instant();
        return true;
    }

    public synchronized void release(String who) {
        if (holder != null && holder.equals(who)) {
            setHolder(null);
        }
    }

    @Scheduled(fixedDelay = 1000)
    public synchronized void expire() {
        if (holder != null && clock.instant().isAfter(lastActivity.plus(IDLE))) {
            setHolder(null);
        }
    }

    /** Raw holder tokens: never bind this to a client directly, map it to "you / someone else / nobody". */
    public Signal<String> holder() {
        return holderSignal.asReadonly();
    }

    private void setHolder(String who) {
        holder = who;
        holderSignal.set(who);
    }
}
