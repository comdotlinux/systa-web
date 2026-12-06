// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch;

import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Munich's weather and today's sun times for the Solar card, from Open-Meteo (free, no key; CC BY 4.0, so the card
 * links to it). Fetched every hour, independent of the controller reading.
 */
@Service
public class Weather {

    /** The weather now and today's sunrise and sunset in Munich's local time; {@code fetched} is when it arrived. */
    public record Now(int code, boolean day, double temperature, LocalTime sunrise, LocalTime sunset, Instant fetched) {
    }

    /** Munich city centre, public; never put any other coordinates here, the repo is public. */
    static final URI URL = URI.create("https://api.open-meteo.com/v1/forecast?latitude=48.14&longitude=11.58"
            + "&current=weather_code,is_day,temperature_2m&daily=sunrise,sunset&timezone=Europe/Berlin&forecast_days=1");
    /** Weather older than this is not shown at all. */
    static final Duration STALE = Duration.ofHours(3);
    // the Pi Zero's first TLS handshake in a cold JVM took longer than 5 s (connect timed out on start, 2026-12-06)
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final JsonMapper JSON = new JsonMapper();
    private static final Logger log = LoggerFactory.getLogger(Weather.class);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private final SharedValueSignal<Now> now = new SharedValueSignal<>(Now.class);

    /** The last fetched weather; null before the first fetch and once it is older than {@link #STALE}. */
    public Signal<Now> now() {
        return now.asReadonly();
    }

    // the first a minute after start, when the Pi is no longer busy starting the app
    @Scheduled(initialDelay = 1, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    void fetch() {
        try {
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(URL).timeout(TIMEOUT).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IOException("HTTP " + response.statusCode());
            }
            now.set(parse(response.body(), Instant.now()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // shutting down
        } catch (Exception e) {
            log.warn("Weather from Open-Meteo not fetched, keeping the last: {}", e.toString());
            if (stale(now.peek(), Instant.now())) {
                now.set(null);
            }
        }
    }

    /** Open-Meteo's answer to {@link #URL}; unknown fields are ignored, a missing one throws. */
    static Now parse(String body, Instant fetched) {
        JsonNode root = JSON.readTree(body);
        JsonNode current = root.required("current");
        JsonNode daily = root.required("daily");
        return new Now(current.required("weather_code").asInt(), current.required("is_day").asInt() == 1,
                current.required("temperature_2m").asDouble(), today(daily, "sunrise"), today(daily, "sunset"),
                fetched);
    }

    private static LocalTime today(JsonNode daily, String field) {
        return LocalDateTime.parse(daily.required(field).required(0).asString()).toLocalTime();
    }

    /** True once {@code last} is older than {@link #STALE} at {@code at}. */
    static boolean stale(Now last, Instant at) {
        return last != null && last.fetched().isBefore(at.minus(STALE));
    }
}
