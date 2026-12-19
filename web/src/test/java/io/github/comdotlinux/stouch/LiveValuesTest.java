// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import io.github.comdotlinux.stouch.ControllerSession.Live;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

/**
 * The live values against a fake controller on localhost, which answers the start frames with frames captured from
 * the real one. No test reaches the real controller.
 */
class LiveValuesTest {

    static final String PASSWORD = "Qx7õ";

    /** The controller's service interface: echoes the start, then sends a round of blocks unless silent. */
    static final class FakeController implements AutoCloseable {
        final DatagramSocket socket;
        final List<byte[]> received = new CopyOnWriteArrayList<>();
        volatile boolean silent;
        private final Thread thread;

        FakeController() throws Exception {
            socket = new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
            thread = Thread.ofVirtual().start(this::serve);
        }

        InetSocketAddress address() {
            return new InetSocketAddress(InetAddress.getLoopbackAddress(), socket.getLocalPort());
        }

        private void serve() {
            byte[] buffer = new byte[512];
            try {
                while (true) {
                    var packet = new DatagramPacket(buffer, buffer.length);
                    socket.receive(packet);
                    byte[] frame = java.util.Arrays.copyOf(packet.getData(), packet.getLength());
                    received.add(frame);
                    if (silent || frame[frame.length - 2] != 0x17) {
                        continue;
                    }
                    for (String hex : List.of(ServiceFramesTest.ECHO_17, ServiceFramesTest.BLOCK_0C01,
                            ServiceFramesTest.BLOCK_0C02, ServiceFramesTest.BLOCK_2401, ServiceFramesTest.BLOCK_1401,
                            ServiceFramesTest.BLOCK_0B01)) {
                        byte[] reply = ServiceFramesTest.bytes(hex);
                        socket.send(new DatagramPacket(reply, reply.length, packet.getSocketAddress()));
                    }
                }
            } catch (Exception closed) {
                // closed by the test
            }
        }

        @Override
        public void close() {
            socket.close();
            thread.interrupt();
        }
    }

    final BlockingQueue<Optional<Live>> published = new LinkedBlockingQueue<>();
    final SharedValueSignal<Instant> readingSince = new SharedValueSignal<>(Instant.class);
    final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    final Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    Level rootLevel;
    FakeController controller;
    LiveValues live;

    @BeforeEach
    void captureAllLogs() throws Exception {
        rootLevel = root.getLevel();
        root.setLevel(Level.ALL);
        logs.start();
        root.addAppender(logs);
        controller = new FakeController();
    }

    @AfterEach
    void stop() {
        if (live != null) {
            live.stop();
        }
        controller.close();
        root.detachAppender(logs);
        root.setLevel(rootLevel);
    }

    LiveValues start(Path framesFile) {
        return start(framesFile, () -> new LiveValues.Target(controller.address(), PASSWORD), Duration.ofSeconds(30));
    }

    LiveValues start(Path framesFile, java.util.function.Supplier<LiveValues.Target> discover, Duration rediscover) {
        live = new LiveValues(true, l -> published.add(Optional.ofNullable(l)), readingSince, discover, framesFile,
                Duration.ofMillis(200), Duration.ofMillis(300), Duration.ofSeconds(3), rediscover);
        live.start();
        return live;
    }

    Optional<Live> next() throws InterruptedException {
        Optional<Live> round = published.poll(10, TimeUnit.SECONDS);
        assertThat(round).as("published within 10 s").isNotNull();
        return round;
    }

    @Test
    void the_streamed_values_are_published_and_only_the_three_start_frames_are_sent() throws Exception {
        start(null);

        Live round = next().orElseThrow();

        assertThat(round.values()).contains(entry("temperature.outside", 1.1), entry("temperature.room", 17.6),
                entry("temperature.room_target", 15.0), entry("temperature.hot_water", 58.1),
                entry("temperature.buffer_top", 58.1), entry("temperature.buffer_middle", 45.6),
                entry("temperature.buffer_bottom", 44.4), entry("temperature.buffer_target", 50.5),
                entry("temperature.boiler_flow", 47.0), entry("temperature.boiler_return", 45.6),
                entry("boiler.operating.hours", 15987.0), entry("boiler.starts", 21480.0),
                entry("temperature.collector", 5.9), entry("energy.solar_total", 28519.0),
                entry("temperature.drinking_water", 41.1), entry("temperature.tank_target", 56.3),
                entry("flow.drinking_water_max", 15.9));
        var allowed = ServiceFrames.startFrames(PASSWORD).stream().map(HexFormat.of()::formatHex).toList();
        var sent = controller.received.stream().map(HexFormat.of()::formatHex).toList();
        assertThat(sent).isNotEmpty().allMatch(allowed::contains);
        assertThat(sent).containsAll(allowed);
    }

    @Test
    void when_the_controller_goes_silent_the_values_turn_stale_and_the_password_is_never_logged() throws Exception {
        start(null);
        Live round = next().orElseThrow();

        controller.silent = true;
        Optional<Live> after;
        do {
            after = next();
        } while (after.isPresent());

        assertThat(after).isEmpty();
        assertThat(logs.list).extracting(ILoggingEvent::getFormattedMessage)
                .anyMatch(m -> m.startsWith("Live values from the controller"))
                .anyMatch(m -> m.startsWith("No live values for"));
        for (ILoggingEvent event : logs.list) {
            String text = event.getFormattedMessage()
                    + (event.getThrowableProxy() == null ? "" : ThrowableProxyUtil.asString(event.getThrowableProxy()));
            assertThat(text).doesNotContain(PASSWORD);
        }
        assertThat(round.toString()).doesNotContain(PASSWORD);
        assertThat(new LiveValues.Target(controller.address(), PASSWORD).toString()).doesNotContain(PASSWORD);
    }

    @Test
    void when_the_controller_is_switched_off_and_discovery_finds_nothing_the_values_still_turn_stale()
            throws Exception {
        var found = new java.util.concurrent.atomic.AtomicBoolean();
        start(null, () -> found.getAndSet(true) ? null : new LiveValues.Target(controller.address(), PASSWORD),
                Duration.ofMillis(300));
        next().orElseThrow();

        controller.silent = true; // switched off: silent, and discovery finds nothing any more
        Optional<Live> after;
        do {
            after = next();
        } while (after.isPresent());

        assertThat(after).isEmpty();
    }

    static String hex(String block) {
        return HexFormat.of().formatHex(ServiceFramesTest.bytes(block));
    }

    static long count(List<String> lines, String block) {
        return lines.stream().filter(l -> l.contains(hex(block))).count();
    }

    @Test
    void outside_a_tour_each_block_is_logged_once_a_minute_and_while_one_runs_every_frame_and_old_lines_are_dropped(
            @TempDir Path dir) throws Exception {
        Path frames = dir.resolve("live-frames.jsonl");
        Files.writeString(frames, """
                {"at":"2020-01-01T00:00:00Z","hex":"00"}
                not json
                {"at":"%s","hex":"11"}
                """.formatted(Instant.now().minus(Duration.ofDays(1))));
        start(frames);
        next();
        next(); // several rounds, all within a minute

        var outside = Files.readAllLines(frames);
        assertThat(outside).noneMatch(l -> l.contains("2020-01-01")).noneMatch(l -> l.contains("not json"))
                .anyMatch(l -> l.contains("\"hex\":\"11\""));
        for (String block : List.of(ServiceFramesTest.BLOCK_0C01, ServiceFramesTest.BLOCK_0C02,
                ServiceFramesTest.BLOCK_2401, ServiceFramesTest.BLOCK_1401, ServiceFramesTest.BLOCK_0B01)) {
            assertThat(count(outside, block)).as(block).isOne();
        }

        readingSince.set(Instant.now());
        next();
        next();

        var lines = Files.readAllLines(frames);
        assertThat(count(lines, ServiceFramesTest.BLOCK_0C01)).isGreaterThan(1);
        assertThat(lines).anyMatch(l -> l.contains("\"hex\":\"11\""))
                .noneMatch(l -> l.contains(hex(ServiceFramesTest.ECHO_17)))
                .allMatch(l -> l.matches("\\{\"at\":\"\\d{4}-\\d\\d-\\d\\dT[^\"]+Z\",\"hex\":\"[0-9a-f]+\"}"));
        String all = Files.readString(frames);
        assertThat(all).doesNotContain(HexFormat.of().formatHex(PASSWORD.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)));
    }

    static DatagramPacket packet(String block) {
        byte[] reply = ServiceFramesTest.bytes(block);
        return new DatagramPacket(reply, reply.length);
    }

    @Test
    void the_frames_file_is_pruned_once_a_day_and_a_block_waits_a_minute_outside_a_tour(@TempDir Path dir)
            throws Exception {
        Path frames = dir.resolve("live-frames.jsonl");
        var log = new LiveValues(false, l -> { }, readingSince, () -> null, frames, Duration.ofMillis(200),
                Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofSeconds(30));
        Instant day = java.time.LocalDate.of(2026, 12, 19).atTime(10, 0).atZone(java.time.ZoneId.systemDefault())
                .toInstant();
        String old = "{\"at\":\"%s\",\"hex\":\"00\"}\n".formatted(day.minus(Duration.ofDays(8)));
        Files.writeString(frames, old);

        log.logFrame(day, packet(ServiceFramesTest.BLOCK_0C01));
        assertThat(Files.readString(frames)).doesNotContain("\"00\"");
        assertThat(count(Files.readAllLines(frames), ServiceFramesTest.BLOCK_0C01)).isOne();

        log.logFrame(day.plusSeconds(30), packet(ServiceFramesTest.BLOCK_0C01)); // within the minute: left out
        log.logFrame(day.plusSeconds(30), packet(ServiceFramesTest.BLOCK_0C02)); // another block
        assertThat(count(Files.readAllLines(frames), ServiceFramesTest.BLOCK_0C01)).isOne();
        assertThat(count(Files.readAllLines(frames), ServiceFramesTest.BLOCK_0C02)).isOne();

        Files.writeString(frames, old, java.nio.file.StandardOpenOption.APPEND);
        log.logFrame(day.plusSeconds(61), packet(ServiceFramesTest.BLOCK_0C01)); // a minute on: logged, same day
        assertThat(count(Files.readAllLines(frames), ServiceFramesTest.BLOCK_0C01)).isEqualTo(2);
        assertThat(Files.readString(frames)).contains("\"00\""); // no second prune that day

        readingSince.set(day);
        log.logFrame(day.plusSeconds(62), packet(ServiceFramesTest.BLOCK_0C01)); // a tour: every frame
        assertThat(count(Files.readAllLines(frames), ServiceFramesTest.BLOCK_0C01)).isEqualTo(3);
        readingSince.set(null);

        log.logFrame(day.plus(Duration.ofDays(1)), packet(ServiceFramesTest.BLOCK_0C02)); // the next day: pruned
        assertThat(Files.readString(frames)).doesNotContain("\"00\"");
        assertThat(count(Files.readAllLines(frames), ServiceFramesTest.BLOCK_0C02)).isEqualTo(2);
    }

    @Test
    void switched_off_it_sends_nothing() throws Exception {
        live = new LiveValues(false, l -> published.add(Optional.ofNullable(l)), readingSince,
                () -> new LiveValues.Target(controller.address(), PASSWORD), null, Duration.ofMillis(200),
                Duration.ofMillis(300), Duration.ofSeconds(1), Duration.ofSeconds(30));
        live.start();

        assertThat(published.poll(1, TimeUnit.SECONDS)).isNull();
        assertThat(controller.received).isEmpty();
    }
}
