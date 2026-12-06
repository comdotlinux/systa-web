package io.github.comdotlinux.stouch;

import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.shared.SharedListSignal;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import de.freaklamarsch.systarest.FakeSTouch;
import de.freaklamarsch.systarest.FakeSTouch.ConnectionStatus;
import de.freaklamarsch.systarest.STouchCanvas;
import de.freaklamarsch.systarest.ScreenTexts;
import io.github.comdotlinux.stouch.MenuTour.Abort;
import io.github.comdotlinux.stouch.MenuTour.Done;
import io.github.comdotlinux.stouch.MenuTour.Snapshot;
import io.github.comdotlinux.stouch.MenuTour.Tap;
import io.github.comdotlinux.stouch.MenuTour.Wait;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.DatagramPacket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The one S-Touch session to the controller, shared by every viewer. Connects only while someone has control or a
 * reading of the values is due ({@link #wanted}), reconnects when the controller goes silent, and disconnects right
 * after, so the official app works the rest of the time. All connection work runs on one worker thread.
 */
@Service
public class ControllerSession {

    /** The edit-lock holder while the server walks the menus to read the values. Tabs use UUIDs, so no clash. */
    public static final String TOUR = "menu-tour";

    /** A value screen as last read by the menu tour: its texts with their positions. */
    public record Screen(String name, String time, List<ScreenTexts.Text> texts) {
    }

    /** The values of the last complete reading, as saved to {@code stouch.values-file}. */
    record Saved(Instant read, List<Screen> screens) {
    }

    public enum Status {
        DISCONNECTED, CONNECTING, CONNECTED, BUSY, UNREACHABLE
    }

    private static final Logger log = LoggerFactory.getLogger(ControllerSession.class);
    private static final Duration SILENCE = Duration.ofSeconds(20);
    private static final Duration RETRY = Duration.ofSeconds(30);
    private static final Duration TOUR_RETRY = Duration.ofMinutes(1);
    private static final Duration VIEWER_GRACE = Duration.ofSeconds(10);

    private final EditLock lock;
    private final SharedValueSignal<Status> status = new SharedValueSignal<>(Status.DISCONNECTED);
    private final SharedValueSignal<String> screen = new SharedValueSignal<>("");
    private final SharedValueSignal<String> texts = new SharedValueSignal<>("");
    // kept across sessions: a new viewer sees the last values at once
    private final SharedListSignal<Screen> values = new SharedListSignal<>(Screen.class);
    // screens of the reading in progress; they replace the values only once the reading is complete
    private final Map<String, Screen> pending = new LinkedHashMap<>();
    private final SharedValueSignal<String> lastTour = new SharedValueSignal<>(""); // HH:mm, empty before the first
    // whole minutes since the last complete reading, -1 before the first; the worker counts it up
    private final SharedValueSignal<Long> minutesSinceRead = new SharedValueSignal<>(-1L);
    private volatile Instant readAt;
    private final ScheduledExecutorService worker = Executors
            .newSingleThreadScheduledExecutor(Thread.ofPlatform().name("stouch-session").daemon().factory());
    private final AtomicInteger viewers = new AtomicInteger();
    // a page reload drops the viewer for a moment: don't disconnect (and restart the font upload) for that
    private volatile Instant lastViewerLeft = Instant.EPOCH;
    // the last session events (connect, readings, failures) for the log dialog, newest last
    private final SharedValueSignal<List<String>> events = new SharedValueSignal<>(List.of(), new TypeReference<>() {
    });
    private final AtomicBoolean screenChanged = new AtomicBoolean();

    private volatile Station station;
    private volatile boolean stopping;
    private volatile Instant lastPacket = Instant.EPOCH;
    private Instant nextAttempt = Instant.EPOCH;
    private byte[] lastPng = new byte[0];
    // the controller uploads its fonts and symbols (~20 s) unless the app reports their checksum: keep them for the next session
    private byte[] resources = new byte[0];
    private int resourcesChecksum;
    private final Duration tourEvery;
    private final Duration freshFor;
    private MenuTour tour;
    // when the last reading ended, complete or not, and whether it failed; worker thread only
    private Instant tourEnded = Instant.EPOCH;
    private boolean tourFailed;
    private boolean readNowAsked;

    /** Optional: every new screen (PNG + texts + touch areas) and every tap is saved here, to map the menus. */
    private final Path recordDir;
    private int recorded;

    /** Optional: the last reading is saved here and loaded on start, so a restart doesn't read the menus again. */
    private final Path valuesFile;
    private final JsonMapper json = new JsonMapper();

    public ControllerSession(EditLock lock, @Value("${stouch.record-dir:}") String recordDir,
            @Value("${stouch.tour-every:3h}") Duration tourEvery, @Value("${stouch.fresh-for:1h}") Duration freshFor,
            @Value("${stouch.values-file:}") String valuesFile) {
        this.lock = lock;
        this.tourEvery = tourEvery;
        this.freshFor = freshFor;
        this.recordDir = recordDir.isBlank() ? null : Path.of(recordDir);
        this.valuesFile = valuesFile.isBlank() ? null : Path.of(valuesFile);
    }

    /** Receives every packet from the controller on FakeSTouch's listener thread. */
    private final class Station extends FakeSTouch {
        @Override
        public DatagramPacket processCommands(DatagramPacket packet) {
            DatagramPacket reply;
            try {
                reply = super.processCommands(packet);
            } catch (RuntimeException | Error e) {
                // FakeSTouch's listener would die silently; drop the packet instead, the silence watchdog reconnects
                log.error("Processing a controller packet failed", e);
                return null;
            }
            lastPacket = Instant.now();
            screenChanged.set(true);
            return reply;
        }
    }

    @PostConstruct
    void start() {
        if (valuesFile != null && Files.exists(valuesFile)) {
            try {
                Saved saved = json.readValue(valuesFile.toFile(), Saved.class);
                saved.screens().forEach(values::insertLast);
                lastTour.set(LocalTime.ofInstant(saved.read(), ZoneId.systemDefault()).truncatedTo(ChronoUnit.MINUTES)
                        .toString());
                log.info("Loaded the values read at {}", saved.read());
                readAt = saved.read();
                tourEnded = saved.read();
                event("Loaded the values read at " + lastTour.peek());
            } catch (RuntimeException e) {
                log.warn("Could not load the saved values from {}, reading them again", valuesFile, e);
            }
        }
        worker.scheduleWithFixedDelay(this::tick, 0, 250, TimeUnit.MILLISECONDS);
    }

    /** Counts a viewer until the returned registration is removed. */
    public Registration addViewer() {
        viewers.incrementAndGet();
        return () -> {
            lastViewerLeft = Instant.now();
            viewers.decrementAndGet();
        };
    }

    public Signal<Status> status() {
        return status.asReadonly();
    }

    /** The controller screen as a PNG data URL, empty while not connected. */
    public Signal<String> screen() {
        return screen.asReadonly();
    }

    /** The texts on the controller screen, one per line in reading order. */
    public Signal<String> texts() {
        return texts.asReadonly();
    }

    /** The last {@value #EVENTS} session events, "HH:mm:ss text", newest last. */
    public Signal<List<String>> events() {
        return events.asReadonly();
    }

    private static final int EVENTS = 100;

    private void event(String text) {
        String line = LocalTime.now().truncatedTo(ChronoUnit.SECONDS) + " " + text;
        events.update(list -> {
            var next = new ArrayList<>(list.size() < EVENTS ? list : list.subList(1, list.size()));
            next.add(line);
            return List.copyOf(next);
        });
    }

    /** How often the menu tour reads the values, also while nobody views the page. */
    public Duration tourEvery() {
        return tourEvery;
    }

    /** Values younger than this are not read again when someone opens the page. */
    public Duration freshFor() {
        return freshFor;
    }

    /** When the last menu tour finished, as HH:mm; empty before the first. */
    public Signal<String> lastTour() {
        return lastTour.asReadonly();
    }

    /** Whole minutes since the last complete reading, -1 before the first. */
    public Signal<Long> minutesSinceRead() {
        return minutesSinceRead.asReadonly();
    }

    /** The value screens from the last menu tour, in tour order. */
    public SharedListSignal<Screen> values() {
        return values.asReadonly();
    }

    /**
     * Makes a reading of the values due now instead of after {@link #tourEvery}. It starts on the next tick.
     *
     * @return {@code false} if the caller is not admin, a reading is running or someone has control
     */
    public boolean readNow() {
        // it locks the official app out and taps the real controller, so admins only
        if (!EditLock.callerIsAdmin() || lock.holder().peek() != null) {
            return false;
        }
        worker.execute(() -> readNowAsked = true); // the reading's state belongs to the worker thread
        return true;
    }

    /**
     * Sends a tap to the controller, but only for the edit-lock holder. Every tap changes the real heating.
     *
     * @return {@code false} if {@code who} does not hold the edit lock or the controller is not connected
     */
    public boolean tap(String who, int x, int y) {
        Station current = station;
        if (current == null || x < 0 || y < 0 || x >= STouchCanvas.WIDTH || y >= STouchCanvas.HEIGHT
                || !lock.renew(who)) {
            return false;
        }
        current.touch(x, y);
        record("tap " + x + " " + y, null, null);
        return true;
    }

    private void tick() {
        try {
            Instant now = Instant.now();
            long minutes = readAt == null ? -1 : Duration.between(readAt, now).toMinutes();
            if (minutes != minutesSinceRead.peek()) {
                minutesSinceRead.set(minutes);
            }
            if (station == null) {
                if (wanted(now) && !now.isBefore(nextAttempt)) {
                    connect();
                }
            } else if (!wanted(now)) {
                log.info("Nobody has control and no reading is due, disconnecting so the official app can connect");
                event("Idle, disconnecting so the official app can connect");
                disconnect(Status.DISCONNECTED);
            } else if (now.isAfter(lastPacket.plus(SILENCE))) {
                log.warn("Controller silent for {}, reconnecting", SILENCE);
                event("Controller silent for " + SILENCE.toSeconds() + " s, reconnecting");
                disconnect(Status.CONNECTING);
            } else {
                if (screenChanged.getAndSet(false)) {
                    byte[] png = station.getDisplay().getCanvas().toPng();
                    if (!Arrays.equals(png, lastPng)) {
                        lastPng = png;
                        screen.set(dataUrl(png));
                        record("screen", png, ScreenTexts.describe(station.getDisplay()));
                    }
                    String lines = ScreenTexts.of(station.getDisplay());
                    if (!lines.equals(texts.peek())) {
                        texts.set(lines);
                    }
                }
                tour(now);
            }
        } catch (Exception | Error e) {
            // keep the worker alive whatever FakeSTouch throws: a dead worker never disconnects
            log.error("S-Touch session tick failed", e);
        }
    }

    /**
     * The controller accepts one S-Touch client, so the session is held only while someone has control or a reading
     * of the values is due.
     */
    private boolean wanted(Instant now) {
        String holder = lock.holder().peek();
        boolean editing = holder != null && !TOUR.equals(holder);
        return editing || tour != null || (holder == null && readingDue(now));
    }

    private boolean readingDue(Instant now) {
        boolean viewed = viewers.get() > 0 || now.isBefore(lastViewerLeft.plus(VIEWER_GRACE));
        return readNowAsked || readingDue(now, viewed, readAt, tourEnded, tourFailed, tourEvery, freshFor);
    }

    /**
     * Every reading locks the official app out for a minute or two, so: every {@code every} while nobody watches;
     * for someone who opens the page as soon as the values are older than {@code freshFor}. A failed reading is
     * repeated after a minute only while someone watches, so a reading that keeps failing doesn't connect all day.
     */
    static boolean readingDue(Instant now, boolean viewed, Instant readAt, Instant tourEnded, boolean tourFailed,
            Duration every, Duration freshFor) {
        if (!viewed) {
            return !now.isBefore(tourEnded.plus(every));
        }
        boolean stale = readAt == null || !now.isBefore(readAt.plus(freshFor));
        return stale && (!tourFailed || !now.isBefore(tourEnded.plus(TOUR_RETRY)));
    }

    /** Walks the value screens when a reading is due and nobody holds the edit lock. */
    private void tour(Instant now) {
        if (tour == null) {
            // not while the controller still uploads its fonts: that screen never settles
            if (readingDue(now) && station.getDisplay().getCanvas().getResources().length > 0
                    && lock.acquire(TOUR)) {
                log.info("Reading the values from the menus");
                event("Reading the values from the menus");
                tour = new MenuTour(now);
                pending.clear();
            }
            return;
        }
        var display = station.getDisplay();
        switch (tour.next(ScreenTexts.buttons(display), ScreenTexts.describe(display), now, lastPacket)) {
            case Wait _ -> {
            }
            case Tap tap -> {
                if (!tap(TOUR, tap.x(), tap.y())) {
                    endTour(now, "lost the edit lock");
                }
            }
            case Snapshot snapshot -> pending.put(snapshot.name(), new Screen(snapshot.name(),
                    LocalTime.now().truncatedTo(ChronoUnit.MINUTES).toString(), ScreenTexts.positioned(display)));
            case Done _ -> endTour(now, null);
            case Abort abort -> endTour(now, abort.reason());
        }
    }

    private void keep(Screen latest) {
        values.peek().stream().filter(s -> s.peek().name().equals(latest.name())).findFirst()
                .ifPresentOrElse(s -> s.set(latest), () -> values.insertLast(latest));
    }

    private void endTour(Instant now, String failure) {
        if (tour == null) {
            return;
        }
        tour = null;
        lock.release(TOUR);
        tourEnded = now;
        tourFailed = failure != null;
        readNowAsked = false;
        if (failure == null) {
            // one change for every viewer's dashboard instead of one per screen
            Signal.runInTransaction(() -> pending.values().forEach(this::keep));
            pending.clear();
            lastTour.set(LocalTime.now().truncatedTo(ChronoUnit.MINUTES).toString());
            readAt = now;
            log.info("Read the values");
            event("Read the values");
            save(now);
        } else {
            log.warn("Reading the values stopped: {}", failure);
            event("Reading stopped: " + failure + "; tried again in " + TOUR_RETRY.toMinutes()
                    + " min while someone watches");
            pending.clear(); // the last complete reading stays on the dashboard
        }
    }

    private void save(Instant read) {
        if (valuesFile == null) {
            return;
        }
        try {
            json.writeValue(valuesFile.toFile(), new Saved(read, values.peek().stream().map(s -> s.peek()).toList()));
        } catch (RuntimeException e) {
            log.warn("Could not save the values to {}", valuesFile, e);
        }
    }

    private static String dataUrl(byte[] png) {
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(png);
    }

    private synchronized void record(String event, byte[] png, String description) {
        if (recordDir == null) {
            return;
        }
        try {
            Files.createDirectories(recordDir);
            String line = LocalTime.now().truncatedTo(ChronoUnit.SECONDS) + " " + event;
            if (png != null) {
                String name = String.format("%05d", ++recorded);
                Files.write(recordDir.resolve(name + ".png"), png, StandardOpenOption.CREATE_NEW);
                Files.writeString(recordDir.resolve(name + ".txt"), description, StandardOpenOption.CREATE_NEW);
                line += " " + name;
            }
            Files.writeString(recordDir.resolve("events.log"), line + "\n", StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            log.warn("Recording to {} failed: {}", recordDir, e.toString());
        }
    }

    private void connect() throws Exception {
        status.set(Status.CONNECTING);
        Station candidate = new Station();
        if (resources.length > 0) {
            candidate.getDisplay().getCanvas().setResources(resources);
            // FakeSTouchDisplay.setChecksum stores the bytes reversed, see SYSTEM_ACTIVATERESOURCE in FakeSTouch
            candidate.getDisplay().setChecksum(Integer.reverseBytes(resourcesChecksum));
        }
        ConnectionStatus result;
        try {
            result = candidate.connect(); // blocks for up to ~10 s
        } catch (Exception e) {
            // FakeSTouch throws (NPE) when discovery finds nothing, and IOException when the network is down
            log.warn("Connecting to controller failed: {}", e.toString());
            event("Connecting failed: " + e.getClass().getSimpleName());
            result = ConnectionStatus.NO_COMPATIBLE_DEVICE_FOUND;
        }
        if (result == ConnectionStatus.SUCCESS && stopping) {
            candidate.disconnect(); // shutting down while connect() ran: free the controller again
            return;
        }
        if (result == ConnectionStatus.SUCCESS) {
            lastPacket = Instant.now();
            station = candidate;
            status.set(Status.CONNECTED);
            log.info("Connected to controller");
            event("Connected to controller");
            return;
        }
        // never log candidate.getInfo(): its toString() contains the S-Touch UDP password
        log.warn("Connecting to controller failed: {}", result);
        event("Connecting failed: " + result);
        nextAttempt = Instant.now().plus(RETRY);
        status.set(result == ConnectionStatus.DEVICE_ALREADY_IN_USE ? Status.BUSY : Status.UNREACHABLE);
    }

    private void disconnect(Status next) {
        endTour(Instant.now(), "disconnected");
        Station current = station;
        station = null;
        lastPng = new byte[0];
        screen.set("");
        texts.set("");
        status.set(next);
        if (current != null) {
            byte[] uploaded = current.getDisplay().getCanvas().getResources();
            if (uploaded.length > 0) {
                resources = uploaded;
                resourcesChecksum = current.getDisplay().getChecksum();
            }
            try {
                current.disconnect();
                log.info("Disconnected from controller");
                event("Disconnected from controller");
            } catch (Exception e) {
                log.warn("Disconnect from controller failed", e);
            }
        }
    }

    @PreDestroy
    void stop() throws InterruptedException {
        stopping = true;
        worker.shutdownNow();
        worker.awaitTermination(15, TimeUnit.SECONDS); // a running connect() finishes its retries first
        disconnect(Status.DISCONNECTED); // free the controller for the official app
    }
}
