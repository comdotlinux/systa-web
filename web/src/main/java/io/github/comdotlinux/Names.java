package io.github.comdotlinux;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The names people are greeted with, kept in the Workers KV namespace {@code wds3331-heating-system-names} (key = lower-case email,
 * value = the name) and reached only through the names Worker ({@code cloudflare/names-worker/}), with a Cloudflare
 * Access service token: a KV API token would be account-wide. Written by the owner ({@code manage-access.sh}) or by the
 * person on the page. Off unless {@code SYSTA_NAMES_URL}, {@code SYSTA_NAMES_CLIENT_ID} and
 * {@code SYSTA_NAMES_CLIENT_SECRET} are all set. Cloudflare failing never breaks the page: a warning, and no name.
 */
@Component
public class Names {

    /** A name is one short line. */
    public static final int MAX = 40;
    /** Names are read again after this, so the owner's changes show without a restart. */
    static final Duration CACHE = Duration.ofMinutes(10);
    /** After a failed read the next one waits this long, so an outage doesn't slow every page load. */
    static final Duration RETRY = Duration.ofMinutes(1);
    private static final Duration TIMEOUT = Duration.ofSeconds(3); // the page waits for it on load: the whole answer
    /** Control and format characters, Unicode-wide: C0/C1 controls, bidi overrides, zero-width characters. */
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Cf}]");
    private static final Logger log = LoggerFactory.getLogger(Names.class);

    /** What the Worker said about an email: its name (or none), or that it could not be asked. */
    public record Lookup(String name, boolean failed) {
    }

    private record Cached(Lookup lookup, Instant until) {
    }

    /** {@code <url>/names/}, or null while off. */
    private final String names;
    private final String clientId;
    private final String clientSecret;
    private final HttpClient http;
    private final Duration limit;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    Names(String url, String clientId, String clientSecret, HttpClient http) {
        this(url, clientId, clientSecret, http, TIMEOUT);
    }

    /** With another limit than {@link #TIMEOUT}, for tests. */
    Names(String url, String clientId, String clientSecret, HttpClient http, Duration limit) {
        boolean on = !url.isBlank() && !clientId.isBlank() && !clientSecret.isBlank();
        this.names = on ? url.strip().replaceAll("/+$", "") + "/names/" : null;
        this.clientId = clientId.strip();
        this.clientSecret = clientSecret.strip();
        this.http = http;
        this.limit = limit;
    }

    @Autowired
    public Names(@Value("${systa.names.url:}") String url, @Value("${systa.names.client-id:}") String clientId,
            @Value("${systa.names.client-secret:}") String clientSecret) {
        this(url, clientId, clientSecret, HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
    }

    /** True when names can be read and written. */
    public boolean enabled() {
        return names != null;
    }

    /** The name stored for this email; off: no name, not failed. */
    public Lookup of(String email) {
        if (!enabled()) {
            return new Lookup(null, false);
        }
        String key = email.toLowerCase(Locale.ROOT);
        Cached cached = cache.get(key);
        if (cached != null && Instant.now().isBefore(cached.until())) {
            return cached.lookup();
        }
        Lookup lookup;
        try {
            HttpResponse<String> response = send(http, request(key).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8), limit);
            lookup = switch (response.statusCode()) {
                case 200 -> new Lookup(cut(response.body()), false);
                case 404 -> new Lookup(null, false);
                default -> throw new IOException("HTTP " + response.statusCode());
            };
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Lookup(null, true);
        } catch (IOException | RuntimeException e) {
            log.warn("Name not read from the names Worker, going on without: {}", e.getClass().getSimpleName());
            lookup = new Lookup(null, true);
        }
        cache.put(key, new Cached(lookup, Instant.now().plus(lookup.failed() ? RETRY : CACHE)));
        return lookup;
    }

    /** Stores the name for this email (validated with {@link #valid}); false when off, invalid or KV failed. */
    public boolean save(String email, String name) {
        Optional<String> valid = valid(name);
        if (!enabled() || valid.isEmpty()) {
            return false;
        }
        String key = email.toLowerCase(Locale.ROOT);
        try {
            HttpResponse<Void> response = send(http, request(key).header("Content-Type", "text/plain; charset=utf-8")
                    .PUT(HttpRequest.BodyPublishers.ofString(valid.get(), StandardCharsets.UTF_8)).build(),
                    HttpResponse.BodyHandlers.discarding(), limit);
            if (response.statusCode() != 204) {
                throw new IOException("HTTP " + response.statusCode());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (IOException | RuntimeException e) {
            log.warn("Name not saved by the names Worker: {}", e.getClass().getSimpleName());
            return false;
        }
        cache.put(key, new Cached(new Lookup(valid.get(), false), Instant.now().plus(CACHE)));
        return true;
    }

    /** Typed by a person: trimmed, 1 to {@link #MAX} characters, no control or format characters; else empty. */
    public static Optional<String> valid(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String trimmed = name.strip();
        return trimmed.isEmpty() || CONTROL.matcher(trimmed).find()
                || trimmed.codePointCount(0, trimmed.length()) > MAX ? Optional.empty() : Optional.of(trimmed);
    }

    /** From a login provider or the Worker: control and format characters dropped, trimmed, cut; else null. */
    public static String cut(Object value) {
        if (!(value instanceof String s)) {
            return null;
        }
        String name = CONTROL.matcher(s).replaceAll("").strip();
        name = name.codePointCount(0, name.length()) > MAX
                ? name.substring(0, name.offsetByCodePoints(0, MAX)).strip() : name;
        return name.isEmpty() ? null : name;
    }

    /**
     * Sends a request whose whole answer must be there within the limit. The request's own timeout stops counting when
     * the headers are in: an answer that stalls after them would hang the page for good. Also for {@link People}.
     */
    static <T> HttpResponse<T> send(HttpClient http, HttpRequest request, HttpResponse.BodyHandler<T> body,
            Duration limit) throws IOException, InterruptedException {
        var call = http.sendAsync(request, body);
        try {
            return call.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new HttpTimeoutException("no whole answer in time");
        } catch (ExecutionException e) {
            throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause());
        } finally {
            call.cancel(true); // closes a connection still waiting; nothing once the answer is there
        }
    }

    private HttpRequest.Builder request(String key) {
        // the service token goes only into these headers, which Access checks; never logged
        return HttpRequest.newBuilder(URI.create(names + URLEncoder.encode(key, StandardCharsets.UTF_8)
                .replace("+", "%20"))).timeout(limit).header("CF-Access-Client-Id", clientId)
                .header("CF-Access-Client-Secret", clientSecret);
    }
}
