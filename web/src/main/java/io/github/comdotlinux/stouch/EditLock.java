package io.github.comdotlinux.stouch;

import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * One editor at a time. The lock expires after {@link #IDLE} without a tap. Holders are opaque per-tab tokens; the
 * {@link #holder()} signal stays on the server, views only send their users a derived "you / someone else / nobody".
 */
@Service
public class EditLock {

    static final Duration IDLE = Duration.ofMinutes(3);
    // who took or freed control, as evidence when a tap or release seems lost; never the holder token itself
    private static final Logger log = LoggerFactory.getLogger(EditLock.class);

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

    /** Takes the lock if nobody holds it, or renews it for its holder; only for admins and the tour. */
    public synchronized boolean acquire(String who) {
        expire();
        if (!mayHold(who)) {
            return false;
        }
        if (holder != null && !holder.equals(who)) {
            return false;
        }
        if (holder == null && !ControllerSession.TOUR.equals(who)) {
            log.info("Control taken by {}", caller());
        }
        lastActivity = clock.instant();
        setHolder(who);
        return true;
    }

    /** Keeps the lock alive for its holder; {@code false} if {@code who} does not hold it; released if the caller is no longer admin. */
    public synchronized boolean renew(String who) {
        expire();
        if (holder == null || !holder.equals(who)) {
            return false;
        }
        if (!mayHold(who)) {
            log.info("Control freed: the admin login of {} ran out", caller());
            setHolder(null); // elevation ran out: free the lock now, not after the idle expiry
            return false;
        }
        lastActivity = clock.instant();
        return true;
    }

    public synchronized void release(String who) {
        if (holder != null && holder.equals(who)) {
            if (!ControllerSession.TOUR.equals(who)) {
                log.info("Control released by {}", caller());
            }
            setHolder(null);
        }
    }

    @Scheduled(fixedDelay = 1000)
    public synchronized void expire() {
        if (holder != null && clock.instant().isAfter(lastActivity.plus(IDLE))) {
            if (!ControllerSession.TOUR.equals(holder)) {
                log.info("Control freed after {} minutes without a tap", IDLE.toMinutes());
            }
            setHolder(null);
        }
    }

    /** True if the current request's caller may operate the heating (ADMIN, see CloudflareAccessFilter). */
    public static boolean callerIsAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    /** The caller's login name for the log, such as an email address. */
    private static String caller() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "unknown";
    }

    // the tour runs on the session worker, without a caller; no browser can choose its token
    private static boolean mayHold(String who) {
        return ControllerSession.TOUR.equals(who) || callerIsAdmin();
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
