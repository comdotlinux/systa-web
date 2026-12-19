// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch;

import com.vaadin.flow.signals.Signal;
import de.freaklamarsch.systarest.DeviceTouchSearch;
import io.github.comdotlinux.stouch.ControllerSession.Live;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the controller's values every minute from its service interface on UDP 7260 ({@link ServiceFrames}), next
 * to the S-Touch session and without disturbing it. Sends only the three start frames, every {@code restart}; the
 * controller then streams monitoring blocks for about a minute. Publishes the merged values at most once per
 * {@code publishEvery} to {@link ControllerSession#live(Live)}, and null once nothing came for {@code stale}, so the
 * dashboard falls back to the tour's values. Off with {@code stouch.live=false}.
 */
@Service
public class LiveValues {

    /** Live values older than this are stale: the dashboard shows the menu values again. */
    public static final Duration STALE = Duration.ofMinutes(3);

    /** Whether {@code live} is younger than {@link #STALE}: the page tells live values apart only then. */
    public static boolean fresh(ControllerSession.Live live) {
        return live != null && !live.at().isBefore(Instant.now().minus(STALE));
    }
    /** Where the controller's service interface listens. */
    static final int PORT = 7260;
    /** How long the first round after a (re)start gathers its blocks before it is published. */
    private static final Duration GATHER = Duration.ofSeconds(10);
    private static final Duration FRAMES_KEPT = Duration.ofDays(7);
    /** Outside a tour each block goes to the frames file at most this often. */
    private static final Duration FRAME_EVERY = Duration.ofMinutes(1);

    /** The controller's address and UDP password. Never log the password: this toString leaves it out. */
    record Target(InetSocketAddress address, String password) {
        @Override
        public String toString() {
            return "Target[" + address + "]";
        }
    }

    /** One line of {@code live-frames.jsonl}: a monitoring frame, for decoding offline. */
    record Frame(Instant at, String hex) {
    }

    private static final Logger log = LoggerFactory.getLogger(LiveValues.class);

    private final boolean enabled;
    private final Consumer<Live> publish;
    private final Signal<Instant> readingSince;
    private final Supplier<Target> discover;
    private final Path framesFile;
    private final Duration restart;
    private final Duration publishEvery;
    private final Duration stale;
    private final Duration rediscover;
    private final JsonMapper json = new JsonMapper();
    private volatile boolean stopping;
    private volatile DatagramSocket socket;
    private Thread loop;
    private LocalDate prunedOn; // the day whose first frame pruned the frames file; loop thread only
    private final Map<String, Instant> blockLogged = new HashMap<>(); // when each block was last logged; loop thread

    @Autowired
    public LiveValues(ControllerSession session, @Value("${stouch.live:true}") boolean enabled,
            @Value("${stouch.values-file:}") String valuesFile) {
        this(enabled, session::live, session.readingSince(), LiveValues::search,
                valuesFile.isBlank() ? null : Path.of(valuesFile).resolveSibling("live-frames.jsonl"),
                Duration.ofSeconds(50), Duration.ofSeconds(60), STALE, Duration.ofMinutes(2));
    }

    /** For tests: a fake controller on localhost and short durations. */
    LiveValues(boolean enabled, Consumer<Live> publish, Signal<Instant> readingSince, Supplier<Target> discover,
            Path framesFile, Duration restart, Duration publishEvery, Duration stale, Duration rediscover) {
        this.enabled = enabled;
        this.publish = publish;
        this.readingSince = readingSince;
        this.discover = discover;
        this.framesFile = framesFile;
        this.restart = restart;
        this.publishEvery = publishEvery;
        this.stale = stale;
        this.rediscover = rediscover;
    }

    /** The controller as discovery finds it (STOUCH_TARGET_IP or broadcast), null when none answers. */
    private static Target search() {
        var info = DeviceTouchSearch.search(); // holds the password: never log it or its toString
        if (info == null || info.ip == null || info.password == null || info.password.isEmpty()) {
            return null;
        }
        return new Target(new InetSocketAddress(info.ip, PORT), info.password);
    }

    @PostConstruct
    void start() {
        if (!enabled) {
            log.info("Live values are off (stouch.live=false)");
            return;
        }
        try {
            socket = new DatagramSocket();
            socket.setSoTimeout(1000);
        } catch (SocketException e) {
            log.warn("No live values: could not open a UDP socket: {}", e.getMessage());
            return;
        }
        loop = Thread.ofVirtual().name("live-values").start(this::run);
    }

    @PreDestroy
    void stop() {
        stopping = true;
        DatagramSocket open = socket;
        if (open != null) {
            open.close();
        }
        if (loop != null) {
            loop.interrupt();
        }
    }

    private void run() {
        Target target = null;
        Instant heard = Instant.EPOCH; // the last discovery or data
        Instant lastData = null; // null before the first data and once stale
        Instant started = Instant.EPOCH;
        Instant published = Instant.EPOCH;
        Instant gathering = null; // when the values not yet published began to arrive
        boolean searched = false;
        // every key's last value and when it came: a block missing from one round keeps its value until it is stale
        var round = new HashMap<String, Double>();
        var cameAt = new HashMap<String, Instant>();
        byte[] buffer = new byte[512];
        while (!stopping) {
            try {
                Instant now = Instant.now();
                // first, on every pass: no discovery, send or receive path may keep stale values on the dashboard
                if (lastData != null && now.isAfter(lastData.plus(stale))) {
                    log.warn("No live values for {}; the dashboard shows the values read from the menus", stale);
                    publish.accept(null);
                    lastData = null;
                    gathering = null;
                    round.clear();
                    cameAt.clear();
                }
                if (!searched || now.isAfter(heard.plus(rediscover))) {
                    searched = true;
                    heard = now;
                    target = discover.get();
                    started = Instant.EPOCH; // start at once
                    if (target == null) {
                        log.debug("No controller found for the live values, trying again in {}", rediscover);
                    }
                }
                if (target == null) {
                    Thread.sleep(1000);
                    continue;
                }
                if (!now.isBefore(started.plus(restart))) {
                    started = now;
                    for (byte[] frame : ServiceFrames.startFrames(target.password())) {
                        socket.send(new DatagramPacket(frame, frame.length, target.address()));
                    }
                }
                var packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);
                    now = Instant.now();
                    if (packet.getAddress().equals(target.address().getAddress())) {
                        Map<String, Double> values = ServiceFrames.parse(packet.getData(), packet.getLength());
                        if (ServiceFrames.monitoring(packet.getData(), packet.getLength())) {
                            logFrame(now, packet);
                        }
                        if (!values.isEmpty()) {
                            if (lastData == null) {
                                log.info("Live values from the controller's service interface (UDP {})", PORT);
                            }
                            round.putAll(values);
                            for (String key : values.keySet()) {
                                cameAt.put(key, now);
                            }
                            lastData = now;
                            heard = now;
                            if (gathering == null) {
                                gathering = now;
                            }
                        }
                    }
                } catch (SocketTimeoutException e) {
                    now = Instant.now();
                }
                Duration gather = publishEvery.compareTo(GATHER) < 0 ? publishEvery : GATHER;
                if (gathering != null && !now.isBefore(gathering.plus(gather))
                        && !now.isBefore(published.plus(publishEvery))) {
                    Instant oldest = now.minus(stale);
                    cameAt.entrySet().removeIf(e -> e.getValue().isBefore(oldest));
                    round.keySet().retainAll(cameAt.keySet());
                    publish.accept(new Live(now, Map.copyOf(round)));
                    published = now;
                    gathering = null;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (IOException | RuntimeException e) {
                if (stopping) {
                    return;
                }
                log.warn("Live values: {}", e.toString()); // never a frame: requests hold the password
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException interrupted) {
                    return;
                }
            }
        }
    }

    /** Whether a line of the frames file is newer than {@code oldest}; a line that can't be read is dropped. */
    private boolean newer(String line, Instant oldest) {
        try {
            return json.readValue(line, Frame.class).at().isAfter(oldest);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Appends a monitoring frame to {@code live-frames.jsonl}, to match it with the menus offline: every frame while a
     * tour runs, else at most one per block ({@code [dev] [blk]}) a minute. The controller's frames never hold the
     * password; requests are never logged. Lines older than a week are dropped at each day's first frame. Nothing
     * without a values file. Package-private for tests.
     */
    void logFrame(Instant now, DatagramPacket packet) {
        if (framesFile == null) {
            return;
        }
        String block = packet.getLength() < 8 ? "" : HexFormat.of().formatHex(packet.getData(), packet.getOffset() + 6,
                packet.getOffset() + 8);
        Instant last = blockLogged.get(block);
        if (readingSince.peek() == null && last != null && now.isBefore(last.plus(FRAME_EVERY))) {
            return;
        }
        try {
            LocalDate today = LocalDate.ofInstant(now, ZoneId.systemDefault());
            if (!today.equals(prunedOn)) {
                if (Files.exists(framesFile)) {
                    Instant oldest = now.minus(FRAMES_KEPT);
                    Files.write(framesFile,
                            Files.readAllLines(framesFile).stream().filter(line -> newer(line, oldest)).toList());
                }
                prunedOn = today; // only once the rewrite worked: else the next frame tries again
            }
            String hex = HexFormat.of().formatHex(packet.getData(), packet.getOffset(), packet.getLength());
            Files.writeString(framesFile, json.writeValueAsString(new Frame(now, hex)) + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            blockLogged.put(block, now);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not log the frame to {}: {}", framesFile, e.toString());
        }
    }
}
