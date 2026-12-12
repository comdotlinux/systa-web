// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HeapDumpsTest {

    @TempDir
    Path state;

    @Test
    void the_directory_is_created_so_the_jvm_writes_its_dump_into_it() throws IOException {
        Path dir = state.resolve("heapdumps");

        assertThat(HeapDumps.tidy(dir, 100)).isEmpty();
        assertThat(dir).isDirectory();
    }

    @Test
    void a_new_dump_gets_its_time_as_name_and_the_oldest_dumps_go_once_they_pass_the_limit() throws IOException {
        Files.write(state.resolve("heap-2026-12-10T08-00-00Z.hprof"), new byte[40]);
        Files.write(state.resolve("heap-2026-12-11T08-00-00Z.hprof"), new byte[40]);
        Path fresh = Files.write(state.resolve("java_pid2.hprof"), new byte[40]);
        Files.setLastModifiedTime(fresh, FileTime.from(Instant.parse("2026-12-12T07:59:30Z")));
        Path other = Files.write(state.resolve("values.json"), new byte[500]);

        assertThat(HeapDumps.tidy(state, 100)).extracting(p -> p.getFileName().toString())
                .containsExactly("heap-2026-12-11T08-00-00Z.hprof", "heap-2026-12-12T07-59-30Z.hprof");
        assertThat(state.resolve("heap-2026-12-10T08-00-00Z.hprof")).doesNotExist();
        assertThat(fresh).doesNotExist();
        assertThat(other).exists();
    }

    @Test
    void dumps_within_the_limit_all_stay() throws IOException {
        Files.write(state.resolve("heap-2026-12-10T08-00-00Z.hprof"), new byte[40]);
        Files.write(state.resolve("heap-2026-12-11T08-00-00Z.hprof"), new byte[40]);

        assertThat(HeapDumps.tidy(state, 100)).hasSize(2);
    }
}
