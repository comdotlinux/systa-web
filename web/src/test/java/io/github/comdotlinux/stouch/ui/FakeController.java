package io.github.comdotlinux.stouch.ui;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.vaadin.flow.signals.shared.SharedListSignal;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import io.github.comdotlinux.stouch.ControllerSession;
import io.github.comdotlinux.stouch.ControllerSession.Live;
import io.github.comdotlinux.stouch.ControllerSession.Meter;
import io.github.comdotlinux.stouch.ControllerSession.Phase;
import io.github.comdotlinux.stouch.ControllerSession.Screen;
import io.github.comdotlinux.stouch.ControllerSession.Status;
import io.github.comdotlinux.stouch.ControllerSession.Stop;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import tools.jackson.core.type.TypeReference;

/**
 * The heating controller as the views see it: the signals of a {@link ControllerSession}, set by the test. Wired into
 * a Mockito mock of the session, so nothing here (or in any view test) ever opens a socket to the real controller.
 */
class FakeController {

    final SharedValueSignal<Status> status = new SharedValueSignal<>(Status.DISCONNECTED);
    final SharedValueSignal<String> screen = new SharedValueSignal<>("");
    final SharedValueSignal<String> texts = new SharedValueSignal<>("");
    final SharedValueSignal<Integer> upload = new SharedValueSignal<>(-1);
    final SharedValueSignal<Phase> phase = new SharedValueSignal<>(Phase.IDLE);
    final SharedValueSignal<Boolean> retryPending = new SharedValueSignal<>(false);
    final SharedValueSignal<Long> readsIn = new SharedValueSignal<>(-1L);
    final SharedValueSignal<Instant> readingSince = new SharedValueSignal<>(Instant.class);
    final SharedValueSignal<Stop> stopped = new SharedValueSignal<>(Stop.class);
    final SharedValueSignal<String> lastTour = new SharedValueSignal<>("");
    final SharedValueSignal<Long> minutesSinceRead = new SharedValueSignal<>(-1L);
    final SharedValueSignal<List<String>> events = new SharedValueSignal<>(List.of(), new TypeReference<>() {
    });
    final SharedValueSignal<Live> live = new SharedValueSignal<>(Live.class);
    final SharedListSignal<Screen> values = new SharedListSignal<>(Screen.class);
    final SharedValueSignal<List<Meter>> meters = new SharedValueSignal<>(List.of(), new TypeReference<>() {
    });

    /** Makes {@code session} answer with this controller's signals; taps and readings succeed until a test says not. */
    FakeController wireInto(ControllerSession session) {
        when(session.status()).thenReturn(status.asReadonly());
        when(session.screen()).thenReturn(screen.asReadonly());
        when(session.texts()).thenReturn(texts.asReadonly());
        when(session.upload()).thenReturn(upload.asReadonly());
        when(session.phase()).thenReturn(phase.asReadonly());
        when(session.retryPending()).thenReturn(retryPending.asReadonly());
        when(session.readsIn()).thenReturn(readsIn.asReadonly());
        when(session.readingSince()).thenReturn(readingSince.asReadonly());
        when(session.stopped()).thenReturn(stopped.asReadonly());
        when(session.lastTour()).thenReturn(lastTour.asReadonly());
        when(session.minutesSinceRead()).thenReturn(minutesSinceRead.asReadonly());
        when(session.events()).thenReturn(events.asReadonly());
        when(session.values()).thenReturn(values.asReadonly());
        when(session.live()).thenReturn(live.asReadonly());
        when(session.meters()).thenReturn(meters.asReadonly());
        when(session.tourEvery()).thenReturn(Duration.ofHours(2));
        when(session.freshFor()).thenReturn(Duration.ofHours(1));
        when(session.addViewer()).thenReturn(new ControllerSession.Viewer() {
            @Override
            public void visible(boolean visible) {
            }

            @Override
            public void remove() {
            }
        });
        when(session.readNow()).thenReturn(true);
        when(session.tap(anyString(), anyInt(), anyInt())).thenReturn(true);
        return this;
    }
}
