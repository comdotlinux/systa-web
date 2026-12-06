// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

/** Open-Meteo's answer as recorded 2026-12-06, read from a file: no test calls Open-Meteo. */
class WeatherTest {

    static final Instant FETCHED = Instant.parse("2026-12-06T15:00:30Z");
    static final Weather.Now FOG = new Weather.Now(48, true, -2.9, LocalTime.of(7, 48), LocalTime.of(16, 20), FETCHED);

    @Test
    void reads_the_weather_code_daylight_temperature_and_sun_times_from_open_meteos_answer() throws IOException {
        String body;
        try (var in = WeatherTest.class.getResourceAsStream("open-meteo.json")) {
            body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertThat(Weather.parse(body, FETCHED)).isEqualTo(FOG);
    }

    @Test
    void after_a_failed_fetch_the_weather_is_dropped_once_older_than_3_hours() {
        assertThat(Weather.stale(FOG, FETCHED.plus(Duration.ofHours(2)))).isFalse();
        assertThat(Weather.stale(FOG, FETCHED.plus(Duration.ofHours(3)))).isFalse();
        assertThat(Weather.stale(FOG, FETCHED.plus(Duration.ofHours(3)).plusSeconds(1))).isTrue();
        assertThat(Weather.stale(null, FETCHED)).isFalse(); // nothing fetched yet
    }
}
