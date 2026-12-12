// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux;

import com.sun.management.HotSpotDiagnosticMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the heap dumps the JVM writes when it runs out of memory ({@code -XX:+HeapDumpOnOutOfMemoryError}, see
 * Dockerfile.pi) from filling the disk. A dump is written right before the process exits, so the next start is the
 * moment to tidy up.
 */
final class HeapDumps {

    /** Each dump is as large as the heap was (up to 180 MB on the Pi), so this keeps about the last 16. */
    static final long KEEP_BYTES = 3L * 1024 * 1024 * 1024;

    private static final Logger log = LoggerFactory.getLogger(HeapDumps.class);

    private HeapDumps() {
    }

    /** Tidies the directory named by the JVM's own {@code -XX:HeapDumpPath}; without that flag it does nothing. */
    static void tidy() {
        String path = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class).getVMOption("HeapDumpPath")
                .getValue();
        if (path.isBlank()) {
            return;
        }
        try {
            List<Path> dumps = tidy(Path.of(path), KEEP_BYTES);
            if (!dumps.isEmpty()) {
                log.warn("{} heap dumps from earlier runs that ran out of memory are in {}, newest {}", dumps.size(),
                        path, dumps.getLast().getFileName());
            }
        } catch (IOException | RuntimeException e) {
            log.warn("Could not tidy the heap dumps in {}: {}", path, e.toString()); // never keeps the app from starting
        }
    }

    /**
     * Creates the directory (the JVM takes a path that does not exist for a file name), gives each new dump a name
     * with its time (every run in the container has the same process id, so the JVM would use the same name again)
     * and deletes the oldest dumps until the rest is at most {@code keepBytes}.
     *
     * @return the dumps that are left, oldest first
     */
    static List<Path> tidy(Path dir, long keepBytes) throws IOException {
        Files.createDirectories(dir);
        List<Path> dumps = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(f -> f.getFileName().toString().endsWith(".hprof")).toList()) {
                if (file.getFileName().toString().startsWith("java_pid")) {
                    Instant written = Files.getLastModifiedTime(file).toInstant();
                    file = Files.move(file, dir.resolve("heap-" + written.toString().replace(':', '-') + ".hprof"));
                }
                dumps.add(file);
            }
        }
        dumps.sort(Comparator.comparing(f -> f.getFileName().toString())); // the time in the name sorts by age
        long total = 0;
        for (Path dump : dumps) {
            total += Files.size(dump);
        }
        while (total > keepBytes && !dumps.isEmpty()) {
            Path oldest = dumps.removeFirst();
            total -= Files.size(oldest);
            Files.delete(oldest);
        }
        return dumps;
    }
}
