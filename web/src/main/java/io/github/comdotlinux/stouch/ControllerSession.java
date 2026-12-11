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
import io.github.comdotlinux.stouch.MenuTour.Action;
import io.github.comdotlinux.stouch.MenuTour.Done;
import io.github.comdotlinux.stouch.MenuTour.Snapshot;
import io.github.comdotlinux.stouch.MenuTour.Tap;
import io.github.comdotlinux.stouch.MenuTour.Wait;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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

    /**
     * A value screen as last read by the menu tour: its texts with their positions, and when it was read ({@code time}
     * as HH:mm; {@code readAt} is null in values files saved before it existed).
     */
    public record Screen(String name, String time, List<ScreenTexts.Text> texts, Instant readAt) {
        public Screen(String name, String time, List<ScreenTexts.Text> texts) {
            this(name, time, texts, null);
        }
    }

    /**
     * The dashboard's screens as saved to {@code stouch.values-file}; {@code read} is the last COMPLETE reading, null
     * when only a stopped one has read screens so far. {@code whole} (the start of the last complete whole run) and
     * {@code control} (when someone last had control) keep the choice of the next run across a restart; null in values
     * files saved before them.
     */
    record Saved(Instant read, List<Screen> screens, Instant whole, Instant control) {
        Saved(Instant read, List<Screen> screens) {
            this(read, screens, null, null);
        }
    }

    /** One line of {@code readings.jsonl}: a complete reading's values, see {@link HeatingValues}. */
    record Reading(Instant at, Map<String, Double> values) {
    }

    /**
     * The boiler meter and when it was read: the screen of a reading, or once an hour the counters from the live values
     * ({@code screen} null). Entries saved before the counters existed have only the screen. The dashboard counts the
     * starts from it.
     */
    public record Meter(Instant read, Screen screen, Long hours, Long starts) {
        public Meter(Instant read, Screen screen) {
            this(read, screen, null, null);
        }
    }

    /** A round of live values from the service interface ({@link LiveValues}), keyed like {@link HeatingValues}. */
    public record Live(Instant at, Map<String, Double> values) {
    }

    /** How often the live boiler counters go into the boiler meter history. */
    static final Duration LIVE_METER_EVERY = Duration.ofHours(1);

    /** How long the boiler meter history is kept: a week of starts plus a day of slack. */
    static final Duration METER_KEPT = Duration.ofDays(8);

    public enum Status {
        DISCONNECTED, CONNECTING, CONNECTED, BUSY, UNREACHABLE
    }

    /**
     * How far a reading of the values is, for every viewer: from the moment it is due or asked for until it completes
     * or stops. IDLE also while someone has control. CONNECTING includes the retries while the controller is busy.
     */
    public enum Phase {
        IDLE, CONNECTING, LOADING, READING
    }

    /** A reading that stopped: when, at which tour step (null without one), and the time of the values that stay. */
    public record Stop(Instant at, Integer step, String valuesFrom) {
    }

    /** A tour tap, kept until the screen after it is known, for its line in the tap log. */
    record SentTap(int step, int button, int resolved, String before, long sincePacket, Instant at, String screen) {
        /**
         * {@code step 15 tap 51 (display: 51) on "Hot water" [8, 9, 51, 52], last packet 180 ms before -> changed after
         * 500 ms: ...}; {@code resolved} is the button the display found at the tap's x/y, -1 for none.
         */
        String line(Instant changed, String after) {
            return "step " + step + " tap " + button + " (display: " + resolved + ") on " + before + ", last packet "
                    + sincePacket
                    + " ms before -> " + (changed == null ? "no change"
                            : "changed after " + Duration.between(at, changed).toMillis() + " ms: " + after);
        }
    }

    /** A screen for the tap log: its first text and its button ids, such as {@code "Hot water" [8, 9, 51, 52]}. */
    static String brief(String texts, Set<Integer> buttons) {
        return "\"" + texts.lines().findFirst().orElse("") + "\" " + new TreeSet<>(buttons);
    }

    private static final Logger log = LoggerFactory.getLogger(ControllerSession.class);
    // one line per tour tap and one per stopped reading, to see what the controller does at the steps that fail;
    // silenced with logging.level.io.github.comdotlinux.stouch.MenuTour.taps=error
    private static final Logger taps = LoggerFactory.getLogger("io.github.comdotlinux.stouch.MenuTour.taps");
    private static final Duration SILENCE = Duration.ofSeconds(20);
    private static final Duration RETRY = Duration.ofSeconds(30);
    private static final Duration TOUR_RETRY = Duration.ofMinutes(1);
    /** Failed attempts at one section of a run before the run skips it. */
    static final int SECTION_ATTEMPTS = 3;
    /** Attempts in a row that never reach the main menu before the run ends; they count against no section. */
    static final int MENU_ATTEMPTS = 3;
    private static final Duration VIEWER_GRACE = Duration.ofSeconds(10);

    private final EditLock lock;
    private final SharedValueSignal<Status> status = new SharedValueSignal<>(Status.DISCONNECTED);
    private final SharedValueSignal<String> screen = new SharedValueSignal<>("");
    private final SharedValueSignal<String> texts = new SharedValueSignal<>("");
    private final SharedValueSignal<Integer> upload = new SharedValueSignal<>(-1);
    // a failed reading is repeated within a minute: the status line shows the log until it starts
    private final SharedValueSignal<Boolean> retryPending = new SharedValueSignal<>(false);
    // whole seconds until a scheduled reading starts while a page is open, -1 when none is waiting (also while someone
    // has control)
    private final SharedValueSignal<Long> readsIn = new SharedValueSignal<>(-1L);
    private final SharedValueSignal<Phase> phase = new SharedValueSignal<>(Phase.IDLE);
    // when the running reading started, null while none runs: a card is read once all its screens are newer
    private final SharedValueSignal<Instant> readingSince = new SharedValueSignal<>(Instant.class);
    // the last stopped reading, null before the first; every page open at that moment says so once
    private final SharedValueSignal<Stop> stopped = new SharedValueSignal<>(Stop.class);
    /**
     * shortcut: the size of this controller's font and symbol upload (V2.16.1: 668 chunks of 128 bytes, seen
     * 2026-12-05); another size shows a rough percentage, capped at 99 %. Each upload's size is logged.
     */
    private static final int UPLOAD_BYTES = 668 * 128;
    // kept across sessions: a new viewer sees the last values at once
    private final SharedListSignal<Screen> values = new SharedListSignal<>(Screen.class);
    private final SharedValueSignal<String> lastTour = new SharedValueSignal<>(""); // HH:mm, empty before the first
    // whole minutes since the last complete reading, -1 before the first; the worker counts it up
    private final SharedValueSignal<Long> minutesSinceRead = new SharedValueSignal<>(-1L);
    // the boiler meter of every complete reading of the last METER_KEPT, oldest first
    private final SharedValueSignal<List<Meter>> meters = new SharedValueSignal<>(List.of(), new TypeReference<>() {
    });
    private volatile Instant readAt;
    // the last fresh round of live values, null before the first and once they are stale (LiveValues)
    private final SharedValueSignal<Live> live = new SharedValueSignal<>(Live.class);
    private final ScheduledExecutorService worker = Executors
            .newSingleThreadScheduledExecutor(Thread.ofPlatform().name("stouch-session").daemon().factory());
    private final AtomicInteger viewers = new AtomicInteger();
    // a page reload drops the viewer for a moment: don't disconnect (and restart the font upload) for that
    private volatile Instant lastViewerLeft = Instant.EPOCH;
    // when the scheduled reading starts after its countdown (a page was open); once set it always ends in a reading
    private volatile Instant plannedStart;
    // when a failed reading is repeated: set when it fails with a page open, dropped when nobody views
    private volatile Instant retryAt;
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
    /** Values older than this make an opened page read the menus (after the countdown). */
    private final Duration liveStaleFor;
    // when the last live round arrived, kept after the live values turned stale; null before the first
    private volatile Instant liveAt;
    // a page opened since the worker last looked: it may plan a reading when the newest values are old
    private final AtomicBoolean pageOpened = new AtomicBoolean();
    /** How long a scheduled reading waits while a page is open, so an admin can take control first. */
    private final Duration readDelay;
    private MenuTour tour;
    // when the last reading ended, complete or not, and whether it failed; worker thread only
    private Instant tourEnded = Instant.EPOCH;
    private boolean readNowAsked;
    // the tour's last tap until the screen after it is known, and when the screen first changed after it
    private SentTap sentTap;
    private Instant sentChanged;
    // the button of the tour's last tap, -1 before the first, and the font upload mark (25/50/75) already in the log
    private int lastButton = -1;
    private int screensRead; // screens the running reading has put on the dashboard
    // A run reads every section of the menus (MenuTour.SECTIONS), in one or more attempts: an attempt after a failure
    // starts at the section that failed, and a section that failed SECTION_ATTEMPTS times is skipped. Worker thread.
    private Instant runSince; // when the open run started, null while none is open
    private int runSection; // the section the run's next attempt starts with
    private int runFailures; // failed attempts at runSection
    private int menuFailures; // attempts in a row that stopped before the main menu
    private final List<String> runSkipped = new ArrayList<>();
    // the last run ended with skipped sections or without reaching the main menu: it does not count as complete
    private boolean runSkippedSome;
    // A short run reads only the sections with a measurement the live values lack (MenuTour.reads): 16 taps, not 40.
    // A whole run is due when none ever completed, after someone had control (settings change only there: no wall
    // panel, and the official app cannot reach the controller), once a day, on Read now, and without fresh live
    // values. wholeAt and controlAt are kept in the values file, so a restart alone causes none.
    // shortcut: when the live values stop between two runs, the screens a short run left out show values up to a
    // day old until the next run, which is whole; shorten WHOLE_EVERY if that ever matters.
    static final Duration WHOLE_EVERY = Duration.ofHours(24);
    private boolean runWhole = true; // the open run reads every section
    private Instant wholeAt; // when the last complete whole run started; null before the first: one is due
    private Instant controlAt; // when someone last had control: a whole run that started before it does not count
    private boolean controlled; // someone had control at the last look: controlAt is saved when this changes
    private int uploadLogged;

    /** Optional: every new screen (PNG + texts + touch areas) and every tap is saved here, to map the menus. */
    private final Path recordDir;
    private int recorded;

    /** Optional: the last reading is saved here and loaded on start, so a restart doesn't read the menus again. */
    private final Path valuesFile;
    /** {@code boiler-meter.json} next to the values file: the boiler meter history; none without a values file. */
    private final Path meterFile;
    /** {@code readings.jsonl} next to the values file: every complete reading, appended, never pruned. */
    private final Path readingsFile;
    private final JsonMapper json = new JsonMapper();

    private final MeterRegistry registry;
    // the last complete reading's values, read by the gauges; a failed reading leaves them as they are
    private volatile Map<String, Double> latest = Map.of();
    // the keys that have a gauge: each is registered once
    private final Set<String> registered = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** With the default {@code stouch.live-stale-for} and no live values; for tests. */
    ControllerSession(EditLock lock, String recordDir, Duration tourEvery, Duration readDelay, String valuesFile,
            MeterRegistry registry) {
        this(lock, recordDir, tourEvery, readDelay, Duration.ofMinutes(5), false, valuesFile, registry);
    }

    @Autowired
    public ControllerSession(EditLock lock, @Value("${stouch.record-dir:}") String recordDir,
            @Value("${stouch.tour-every:2h}") Duration tourEvery, @Value("${stouch.read-delay:2m}") Duration readDelay,
            @Value("${stouch.live-stale-for:5m}") Duration liveStaleFor, @Value("${stouch.live:true}") boolean live,
            @Value("${stouch.values-file:}") String valuesFile, MeterRegistry registry) {
        this.lock = lock;
        this.liveStaleFor = liveStaleFor;
        // after a start (a deploy) the live values get liveStaleFor to arrive before an opened page reads the menus
        this.liveAt = live ? Instant.now() : null;
        this.tourEvery = tourEvery;
        this.readDelay = readDelay;
        this.recordDir = recordDir.isBlank() ? null : Path.of(recordDir);
        this.valuesFile = valuesFile.isBlank() ? null : Path.of(valuesFile);
        this.meterFile = this.valuesFile == null ? null : this.valuesFile.resolveSibling("boiler-meter.json");
        this.readingsFile = this.valuesFile == null ? null : this.valuesFile.resolveSibling("readings.jsonl");
        this.registry = registry;
        // when the gauges' values were read, so a reading that keeps failing shows in Grafana
        Gauge.builder("systa.reading.last", this, s -> s.readAt == null ? Double.NaN : s.readAt.getEpochSecond())
                .baseUnit("seconds").register(registry);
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
        load();
        worker.scheduleWithFixedDelay(this::tick, 0, 250, TimeUnit.MILLISECONDS);
    }

    /** Loads the saved values and the boiler meter history; package-private for tests, which start no worker. */
    void load() {
        if (valuesFile != null && Files.exists(valuesFile)) {
            try {
                Saved saved = json.readValue(valuesFile.toFile(), Saved.class);
                saved.screens().forEach(values::insertLast);
                if (saved.read() != null) {
                    lastTour.set(LocalTime.ofInstant(saved.read(), ZoneId.systemDefault())
                            .truncatedTo(ChronoUnit.MINUTES).toString());
                    readAt = saved.read();
                    tourEnded = saved.read();
                }
                wholeAt = saved.whole() != null ? saved.whole() : wholeStart(saved.screens());
                controlAt = saved.control();
                log.info("Loaded the values, last complete reading {}", saved.read());
                gauges(HeatingValues.from(saved.screens()));
                event("Loaded the values read at " + lastTour.peek());
            } catch (RuntimeException e) {
                log.warn("Could not load the saved values from {}, reading them again", valuesFile, e);
            }
        }
        loadMeters(Instant.now());
    }

    /**
     * For a values file saved before {@link Saved#whole()}: the oldest read time of the route's screens, null when one
     * of them is missing (then the first run is whole).
     */
    static Instant wholeStart(List<Screen> screens) {
        var read = new java.util.HashMap<String, Instant>();
        screens.stream().filter(s -> s.readAt() != null).forEach(s -> read.put(s.name(), s.readAt()));
        if (!read.keySet().containsAll(MenuTour.screens())) {
            return null;
        }
        return MenuTour.screens().stream().map(read::get).min(Instant::compareTo).orElse(null);
    }

    /** Counts an open page until the returned registration is removed. */
    public Registration addViewer() {
        viewers.incrementAndGet();
        pageOpened.set(true);
        var removed = new AtomicBoolean(false);
        return () -> {
            if (!removed.getAndSet(true)) {
                lastViewerLeft = Instant.now();
                viewers.decrementAndGet();
            }
        };
    }

    public Signal<Status> status() {
        return status.asReadonly();
    }

    /** The controller screen as a PNG data URL, empty while not connected. */
    public Signal<String> screen() {
        return screen.asReadonly();
    }

    /**
     * How far the controller's font and symbol upload is, in percent, -1 while none runs. It can run after any connect
     * (about a minute on the Pi); the screen stays empty until it is done.
     */
    public Signal<Integer> upload() {
        return upload.asReadonly();
    }

    /** How far a reading of the values is; see {@link Phase}. */
    public Signal<Phase> phase() {
        return phase.asReadonly();
    }

    /** True while a failed reading's repeat is planned for the next minute. */
    public Signal<Boolean> retryPending() {
        return retryPending.asReadonly();
    }

    /** Seconds until a scheduled reading begins while a page is open, -1 when none is waiting. */
    public Signal<Long> readsIn() {
        return readsIn.asReadonly();
    }

    /** When the running reading started, null while none runs. */
    public Signal<Instant> readingSince() {
        return readingSince.asReadonly();
    }

    /** The last reading that stopped, null before the first. */
    public Signal<Stop> stopped() {
        return stopped.asReadonly();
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

    /** How old the newest values may be before an opened page reads the menus. */
    public Duration liveStaleFor() {
        return liveStaleFor;
    }

    /** How long a scheduled reading waits while a page is open. */
    public Duration readDelay() {
        return readDelay;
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

    /** The live values while they are fresh, null before the first round and once they are stale. */
    public Signal<Live> live() {
        return live.asReadonly();
    }

    /**
     * Takes a fresh round of live values, or null once they are stale: the dashboard and the gauges then show the
     * tour's values again. Once an hour the boiler counters go into the boiler meter history.
     */
    void live(Live round) {
        live.set(round);
        if (round == null) {
            return;
        }
        liveAt = round.at();
        register(round.values().keySet());
        Double hours = round.values().get("boiler.operating.hours");
        Double starts = round.values().get("boiler.starts");
        Instant since = round.at().minus(LIVE_METER_EVERY);
        if (hours == null || starts == null) {
            return;
        }
        var sample = new Meter(round.at(), null, hours.longValue(), starts.longValue());
        var added = new AtomicBoolean();
        // check and add in one update: a tour's meter may arrive at the same moment (keepScreen)
        meters.update(history -> {
            added.set(history.stream().noneMatch(m -> m.read().isAfter(since)));
            return added.get() ? recent(Stream.concat(history.stream(), Stream.of(sample)).toList(), sample.read())
                    : history;
        });
        if (added.get()) {
            saveMeters();
        }
    }

    /**
     * The boiler meter of every complete reading of the last {@link #METER_KEPT}, oldest first. Changes in the same
     * transaction as {@link #values()}.
     */
    public Signal<List<Meter>> meters() {
        return meters.asReadonly();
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
            planCountdown(now, station != null);
            long wait = countdown(now);
            if (wait != readsIn.peek()) {
                readsIn.set(wait);
            }
            boolean retry = retryPending(now);
            if (retry != retryPending.peek()) {
                retryPending.set(retry);
            }
            Phase reading = phaseAt(now); // before connect(), which blocks for up to ~10 s
            if (reading != phase.peek()) {
                phase.set(reading);
            }
            if (station == null) {
                if (wanted(now) && !now.isBefore(nextAttempt)) {
                    connect();
                }
            } else if (!wanted(now)) {
                idleDisconnect(now);
            } else if (now.isAfter(lastPacket.plus(SILENCE))) {
                log.warn("Controller silent for {}, reconnecting", SILENCE);
                event("Controller silent for " + SILENCE.toSeconds() + " s, reconnecting");
                disconnect(Status.CONNECTING);
            } else {
                if (screenChanged.getAndSet(false)) {
                    var canvas = station.getDisplay().getCanvas();
                    int received = canvas.uploaded();
                    int percent = received < 0 ? -1 : (int) Math.min(99, received * 100L / UPLOAD_BYTES);
                    for (int mark : new int[] { 25, 50, 75 }) {
                        if (percent >= mark && uploadLogged < mark) {
                            uploadLogged = mark;
                            event("The controller is preparing its screen, " + mark + " %");
                        }
                    }
                    if (percent < 0) {
                        uploadLogged = 0;
                    }
                    if (percent < 0 && upload.peek() >= 0) {
                        log.info("Controller fonts and symbols loaded, {} bytes", canvas.getResources().length);
                        event("The controller screen is ready");
                    }
                    if (percent != upload.peek()) {
                        upload.set(percent);
                    }
                    // without its fonts the canvas stays white: show no picture until they are there
                    byte[] png = canvas.hasResources() && received < 0 ? canvas.toPng() : new byte[0];
                    if (!Arrays.equals(png, lastPng)) {
                        lastPng = png;
                        screen.set(png.length == 0 ? "" : dataUrl(png));
                        if (png.length > 0) {
                            record("screen", png, ScreenTexts.describe(station.getDisplay()));
                        }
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

    /** Where a wanted reading is: connecting, the controller sending its fonts, or the tour walking the menus. */
    Phase phaseAt(Instant now) {
        boolean wanted = tour != null || (lock.holder().peek() == null && readingDue(now));
        Station current = station;
        if (!wanted || current == null) {
            return wanted ? Phase.CONNECTING : Phase.IDLE;
        }
        var canvas = current.getDisplay().getCanvas();
        return canvas.uploaded() >= 0 ? Phase.LOADING : canvas.hasResources() ? Phase.READING : Phase.CONNECTING;
    }

    /** Frees the controller for the official app; while a retry is pending the log's last line stays the retry line. */
    void idleDisconnect(Instant now) {
        log.info("Nobody has control and no reading is due, disconnecting so the official app can connect");
        if (!retryPending(now)) {
            event("Idle, disconnecting so the official app can connect");
        }
        disconnect(Status.DISCONNECTED);
    }

    private boolean viewed(Instant now) {
        return viewers.get() > 0 || now.isBefore(lastViewerLeft.plus(VIEWER_GRACE));
    }

    private boolean readingDue(Instant now) {
        return readNowAsked || readingDue(now, tourEnded, tourEvery, viewed(now), plannedStart, retryAt);
    }

    /**
     * When the scheduled reading is due while a page is open and nobody has control, it starts {@code readDelay} from
     * now (an admin can take control first). When the session is connected already (a reading that started with
     * nobody watching, or someone just gave up control) it starts at once: waiting would disconnect, also in the middle
     * of the font upload. A planned reading always happens, whatever the pages do meanwhile; it is dropped when a
     * reading runs or Read now asks for one at once. Opening a page plans the same reading when the newest values
     * (live or read from the menus) are older than {@code stouch.live-stale-for} and the last attempt is at least as
     * old; not while a retry is planned, nor after a run that skipped sections: only the schedule or Read now reads
     * again then. While someone has control an opened page's mark waits for them to let go.
     */
    void planCountdown(Instant now, boolean connected) {
        String holder = lock.holder().peek();
        boolean control = holder != null && !TOUR.equals(holder);
        if (control) {
            controlAt = now; // their taps may have changed a setting: the next run reads every screen
        }
        if (control != controlled) {
            controlled = control;
            save(); // when control starts and ends, so a restart still knows
        }
        // while someone has control the mark waits: the page may still be open when they let go
        boolean opened = (tour != null || plannedStart != null || lock.holder().peek() == null)
                && pageOpened.getAndSet(false);
        if (tour != null) {
            retryAt = null; // it fired
        } else if (retryAt != null && !viewed(now)) {
            retryAt = null; // a retry is only for someone watching
        }
        if (tour != null || readNowAsked) {
            plannedStart = null;
        } else if (plannedStart == null && lock.holder().peek() == null && viewed(now)
                && (!now.isBefore(tourEnded.plus(tourEvery))
                        || opened && retryAt == null && !runSkippedSome && valuesOld(now)
                                && !now.isBefore(tourEnded.plus(liveStaleFor)))) { // failed runs don't repeat per page
            plannedStart = connected ? now : now.plus(readDelay);
        }
    }

    /** Whether the newest values, live or from the last complete reading, are older than {@code liveStaleFor}. */
    private boolean valuesOld(Instant now) {
        Instant read = readAt;
        Instant live = liveAt;
        Instant newest = read == null ? live : live == null || read.isAfter(live) ? read : live;
        return newest == null || !now.isBefore(newest.plus(liveStaleFor));
    }

    /** {@link #planCountdown(Instant, boolean)} while not connected; for tests, which have no controller. */
    void planCountdown(Instant now) {
        planCountdown(now, false);
    }

    /** Whole seconds a viewer waits for the scheduled reading, -1 when none waits or someone has control. */
    long countdown(Instant now) {
        Instant start = plannedStart;
        if (start == null || tour != null || readNowAsked || lock.holder().peek() != null || !now.isBefore(start)) {
            return -1;
        }
        return (Duration.between(now, start).toMillis() - 1) / 1000; // 2 min shows 1m 59s
    }

    private boolean retryPending(Instant now) {
        return retryAt != null && tour == null && lock.holder().peek() == null;
    }

    /**
     * Every reading locks the official app out for a minute or two, so: every {@code every}, at once with nobody
     * watching ({@code viewed} false), else at the end of its countdown at {@code planned}; a failed reading again at
     * {@code retryAt} (both null: none).
     */
    static boolean readingDue(Instant now, Instant tourEnded, Duration every, boolean viewed, Instant planned,
            Instant retryAt) {
        boolean scheduled = planned != null ? !now.isBefore(planned) : !viewed && !now.isBefore(tourEnded.plus(every));
        return scheduled || retryAt != null && !now.isBefore(retryAt);
    }

    /** Walks the value screens when a reading is due and nobody holds the edit lock. */
    private void tour(Instant now) {
        var canvas = station.getDisplay().getCanvas();
        // the controller may send its fonts again after connecting, also when it got the kept checksum (seen
        // 2026-12-06): its update screen changes twice a second and never settles, so wait for the end of the
        // upload and walk from the start
        if (canvas.uploaded() >= 0) {
            if (tour != null) {
                tour = new MenuTour(now, runSection, runWhole); // the screens it read stay on the dashboard
            }
            return;
        }
        if (tour == null) {
            if (readingDue(now) && canvas.hasResources()) {
                startTour(now);
            }
            return;
        }
        var display = station.getDisplay();
        var buttons = ScreenTexts.buttons(display);
        String description = ScreenTexts.describe(display);
        String texts = ScreenTexts.of(display);
        if (sentTap != null && sentChanged == null && !description.equals(sentTap.screen())) {
            sentChanged = now;
        }
        Action action = tour.next(buttons, description, texts, now, lastPacket);
        if (sentTap != null && !(action instanceof Wait)) {
            taps.info(sentTap.line(sentChanged, brief(ScreenTexts.of(display), buttons.keySet())));
            sentTap = null;
        }
        switch (action) {
            case Wait _ -> {
            }
            case Tap tap -> {
                String before = brief(ScreenTexts.of(display), buttons.keySet());
                long sincePacket = Duration.between(lastPacket, now).toMillis();
                lastButton = tap.button();
                boolean sent = tap(TOUR, tap.x(), tap.y());
                sentTap = new SentTap(tour.step(), tap.button(), display.getButton(), before, sincePacket, now,
                        description);
                sentChanged = null;
                if (!sent) {
                    endTour(now, "lost the edit lock", tour.step());
                }
            }
            case Snapshot snapshot -> {
                // on the dashboard at once; the values file is saved when the reading ends
                keepScreen(now, new Screen(snapshot.name(), LocalTime.now().truncatedTo(ChronoUnit.MINUTES).toString(),
                        ScreenTexts.positioned(display), now));
                event("Read \"" + snapshot.name() + "\" (step " + tour.step() + " of " + MenuTour.size() + ")");
            }
            case Done _ -> endTour(now, null, null);
            case Abort abort -> endTour(now, abort.reason(), tour.step());
        }
    }

    /**
     * Starts walking the menus if the tour gets the edit lock. The schedule, Read now, or no open run start a new run
     * with every section; otherwise (a retry) the open run goes on where it stopped.
     * Package-private for tests, which have no controller.
     */
    void startTour(Instant now) {
        if (lock.acquire(TOUR)) {
            boolean fresh = runSince == null || readNowAsked || !now.isBefore(tourEnded.plus(tourEvery));
            if (fresh) {
                runSince = now;
                runWhole = readNowAsked || live.peek() == null || wholeAt == null
                        || !now.isBefore(wholeAt.plus(WHOLE_EVERY)) || controlAt != null && !controlAt.isBefore(wholeAt);
                runSection = MenuTour.reads(0, runWhole);
                runFailures = 0;
                menuFailures = 0;
                runSkipped.clear();
                runSkippedSome = false;
            }
            String from = !fresh ? ", from \"" + MenuTour.sectionName(runSection) + "\" on"
                    : runWhole ? "" : ", only the screens with values that do not come live";
            log.info("Reading the values from the menus{}", from);
            event("Reading the values from the menus" + from);
            tour = new MenuTour(now, runSection, runWhole);
            readingSince.set(runSince); // a run's cards count as read from its first attempt on
            screensRead = 0;
            lastButton = -1;
        }
    }

    /** {@code Reading stopped at step 5 on "Heating circuit" after tapping button 8: the screen did not change ...} */
    static String stopText(Integer step, String screenTitle, int button, String failure) {
        return "Reading stopped" + (step == null ? "" : " at step " + step)
                + (screenTitle == null ? "" : " on \"" + screenTitle + "\"")
                + (button < 0 ? "" : " after tapping button " + button) + ": " + failure;
    }

    private void keep(Screen latest) {
        values.peek().stream().filter(s -> s.peek().name().equals(latest.name())).findFirst()
                .ifPresentOrElse(s -> s.set(latest), () -> values.insertLast(latest));
    }

    /**
     * Puts one screen of the running reading on every viewer's dashboard, and the boiler meter into its history. The
     * two shared signals change one after the other: Vaadin refuses two in one transaction, which failed every
     * reading (2026-12-06).
     */
    void keepScreen(Instant now, Screen screen) {
        keep(screen);
        screensRead++;
        if (screen.name().equals("Boiler meter")) {
            addMeter(new Meter(now, screen));
            saveMeters();
        }
    }

    /**
     * Ends the tour: a stopped one says on every viewer's page that it stopped at {@code step}, and the run tries the
     * section it stopped in again a minute later (or the next one after {@link #SECTION_ATTEMPTS}). A stop before the
     * main menu counts against no section; {@link #MENU_ATTEMPTS} of them in a row end the run. The screens it did
     * read stay on the dashboard. Only a run that read every section counts as the last read (time, gauges,
     * {@code readings.jsonl}); a run that skipped sections changes none of these, so the values stay stale, but no page
     * starts another reading until the schedule or Read now.
     */
    void endTour(Instant now, String failure, Integer step) {
        if (tour == null) {
            return;
        }
        int failed = tour.section(step == null ? tour.step() : step);
        Instant since = runSince;
        boolean beforeMenu = failure != null && tour.beforeMenu(step == null ? tour.step() : step);
        tour = null;
        readingSince.set(null);
        lock.release(TOUR);
        tourEnded = now;
        retryAt = null;
        readNowAsked = false;
        if (failure == null) {
            runSection = MenuTour.sections();
            runFailures = 0;
        } else if (!beforeMenu) {
            runFailures = failed == runSection ? runFailures + 1 : 1;
            runSection = failed;
        }
        menuFailures = beforeMenu ? menuFailures + 1 : 0;
        boolean noMenu = menuFailures >= MENU_ATTEMPTS;
        boolean skip = runFailures >= SECTION_ATTEMPTS;
        if (skip) {
            runSkipped.add(MenuTour.sectionName(failed));
            runSection = MenuTour.reads(runSection + 1, runWhole);
            runFailures = 0;
        }
        boolean runOver = runSection == MenuTour.sections() || noMenu;
        if (runOver) {
            runSince = null;
            runSkippedSome = !runSkipped.isEmpty() || noMenu;
            menuFailures = 0;
        }
        if (failure == null && !runSkippedSome) {
            lastTour.set(LocalTime.now().truncatedTo(ChronoUnit.MINUTES).toString());
            readAt = now;
            log.info("Read the values");
            event("Read the values");
            if (runWhole) {
                wholeAt = since; // its start: control between two attempts of it makes the next run whole again
            }
            save();
            // a short run's reading has only what it read: the screens it left out are older, and the live values
            // have their numbers
            var reading = HeatingValues.from(runWhole ? screens() : screens().stream()
                    .filter(s -> s.readAt() != null && !s.readAt().isBefore(since)).toList());
            if (runWhole) {
                gauges(reading);
            } else {
                // the gauges keep what only a whole run reads (the pressure), but no older copy of a live value: that
                // would show as current once the live values stop
                var kept = new java.util.HashMap<>(latest);
                Live round = live.peek();
                if (round != null) {
                    kept.keySet().removeAll(round.values().keySet());
                }
                kept.putAll(reading);
                gauges(kept);
            }
            append(now, reading);
        } else if (failure == null) {
            event("Read the values except "
                    + String.join(", ", runSkipped.stream().map(n -> "\"" + n + "\"").toList()));
            save();
        } else {
            log.warn("Reading the values stopped: {}", failure);
            Station current = station;
            String title = current == null ? null : ScreenTexts.of(current.getDisplay()).lines().findFirst().orElse("");
            event(stopText(step, title, lastButton, failure));
            if (current != null) {
                var display = current.getDisplay();
                var buttons = ScreenTexts.buttons(display).keySet();
                if (sentTap != null) {
                    taps.info(sentTap.line(sentChanged, brief(ScreenTexts.of(display), buttons)));
                }
                taps.warn("Stopped: {}; buttons {}, texts: {}", failure, new TreeSet<>(buttons),
                        ScreenTexts.of(display).replace("\n", " | "));
            }
            if (skip) {
                event("Skipped \"" + MenuTour.sectionName(failed) + "\" after " + SECTION_ATTEMPTS
                        + " failed attempts; read again at the next scheduled reading or Read now");
            }
            if (noMenu) {
                event("Did not reach the main menu in " + MENU_ATTEMPTS
                        + " attempts; read again at the next scheduled reading or Read now");
            }
            if (!runOver && viewed(now) && lock.holder().peek() == null) {
                retryAt = now.plus(TOUR_RETRY);
                event("Reading again in 1 minute from \"" + MenuTour.sectionName(runSection) + "\"");
            }
            stopped.set(new Stop(now, step, lastTour.peek()));
            if (screensRead > 0) {
                save(); // a restart keeps the screens it did read
            }
        }
        sentTap = null;
    }

    private void save() {
        if (valuesFile == null) {
            return;
        }
        try {
            json.writeValue(valuesFile.toFile(), new Saved(readAt, screens(), wholeAt, controlAt));
        } catch (RuntimeException e) {
            log.warn("Could not save the values to {}", valuesFile, e);
        }
    }

    private List<Screen> screens() {
        return values.peek().stream().map(s -> s.peek()).toList();
    }

    /**
     * Shows a complete reading on the gauges, {@code systa.temperature{sensor=room}} for {@code temperature.room}, see
     * {@link HeatingValues#UNITS}, and {@code systa.fault{area=boiler}} (1 fault, 0 none) for {@code fault.boiler}. A
     * gauge is registered when its value first shows up and reads NaN while it is missing from the latest reading.
     * Fresh live values go first, see {@link #value}.
     */
    void gauges(Map<String, Double> reading) {
        latest = reading;
        register(reading.keySet());
    }

    /** A gauge for each key that has none yet: registering one again only makes Micrometer warn. */
    private void register(Set<String> keys) {
        for (String key : keys) {
            if (!registered.add(key)) {
                continue;
            }
            String group = key.substring(0, key.indexOf('.'));
            String unit = HeatingValues.UNITS.get(group);
            String tag = unit != null ? "sensor" : group.equals("fault") ? "area" : null;
            var gauge = Gauge.builder("systa." + (tag == null ? key : group), this,
                    s -> s.value(key));
            if (unit != null) {
                gauge.baseUnit(unit);
            }
            if (tag != null) {
                gauge.tag(tag, key.substring(group.length() + 1));
            }
            gauge.register(registry);
        }
    }

    /** A gauge's value: the live one while fresh, else the last complete reading's, NaN when neither has it. */
    double value(String key) {
        Live round = live.peek();
        Double fresh = round == null ? null : round.values().get(key);
        return fresh != null ? fresh : latest.getOrDefault(key, Double.NaN);
    }

    /** Appends a complete reading to {@code readings.jsonl}, one JSON line each; nothing without a values file. */
    void append(Instant read, Map<String, Double> reading) {
        if (readingsFile == null) {
            return;
        }
        try {
            Files.writeString(readingsFile, json.writeValueAsString(new Reading(read, reading)) + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not append the reading to {}", readingsFile, e);
        }
    }

    /** Appends a complete reading's boiler meter and drops the entries older than {@link #METER_KEPT} before it. */
    void addMeter(Meter latest) {
        meters.update(history -> recent(Stream.concat(history.stream(), Stream.of(latest)).toList(), latest.read()));
    }

    static List<Meter> recent(List<Meter> history, Instant now) {
        Instant oldest = now.minus(METER_KEPT);
        return history.stream().filter(m -> m.read().isAfter(oldest)).toList();
    }

    synchronized void saveMeters() { // the worker and LiveValues both save
        if (meterFile == null) {
            return;
        }
        try {
            json.writeValue(meterFile.toFile(), meters.peek());
        } catch (RuntimeException e) {
            log.warn("Could not save the boiler meter history to {}", meterFile, e);
        }
    }

    void loadMeters(Instant now) {
        if (meterFile == null || !Files.exists(meterFile)) {
            return;
        }
        try {
            meters.set(recent(json.readValue(meterFile.toFile(), new TypeReference<List<Meter>>() {
            }), now));
            log.info("Loaded {} boiler meter readings", meters.peek().size());
        } catch (RuntimeException e) {
            log.warn("Could not load the boiler meter history from {}", meterFile, e);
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
        endTour(Instant.now(), "disconnected", null);
        Station current = station;
        station = null;
        lastPng = new byte[0];
        screen.set("");
        texts.set("");
        upload.set(-1);
        uploadLogged = 0;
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
        if (controlled) {
            save(); // the control time of the last ticks
        }
    }
}
