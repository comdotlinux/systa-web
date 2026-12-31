// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux;

import io.github.comdotlinux.CloudflareAccessFilter.Elevation;
import io.github.comdotlinux.stouch.EditLock;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Who may view and who is admin, kept in Cloudflare Access groups and reached only through the names Worker
 * ({@code cloudflare/names-worker/}, {@code /people}) with the same service token as {@link Names}: the Cloudflare API
 * token never leaves the Worker. Every method checks on its own that the current request's caller is admin and carries a
 * Cloudflare Access JWT; without that no request is sent and nothing is returned. It forwards that JWT, so the Worker
 * itself verifies who acts and looks them up in the admins group: someone demoted a minute ago is still admin here for
 * up to 15 minutes. So call it only on the thread of the request that caused it. Nothing is cached. Off unless the
 * three settings of {@link Names} are all set and the address is https (or this machine).
 */
@Component
public class People {

    public enum Role { ADMIN, VIEWER, PENDING }

    /**
     * OFF: not set up. NOT_ADMIN: the caller is no admin now, here or in the Worker's fresh look. SELF: the target is
     * the caller. INVALID: the target is no email address.
     */
    public enum Outcome { OK, OFF, NOT_ADMIN, SELF, INVALID, FIXED, GONE, UNAVAILABLE }

    /** {@code fixed}: nobody can change this admin in the app. {@code lastTry} and {@code via}: pending people only. */
    public record Person(String email, String name, Role role, boolean fixed, Instant lastLogin, Instant lastTry,
            List<String> via) {
    }

    /** The people, or an empty list with the reason why there are none. {@code pendingFailed}: only the members. */
    public record Listing(Outcome outcome, List<Person> people, boolean pendingFailed) {
    }

    private static final Duration LIST_TIMEOUT = Duration.ofSeconds(15);
    /**
     * Longer than the Worker works on a change's group writes (25 s and one last call of 5 s); only the last sign-out of
     * a very slow removal may go on without this app. Changes leave this app one at a time, but Cloudflare may still
     * apply a group write the Worker gave up on: so the page loads the list after every change.
     */
    private static final Duration CHANGE_TIMEOUT = Duration.ofSeconds(35);
    /** The Worker's rule for an email address. */
    private static final Pattern EMAIL = Pattern.compile("[a-z0-9._%+'-]+@[a-z0-9-]+(\\.[a-z0-9-]+)+");
    private static final int EMAIL_MAX = 254;
    private static final JsonMapper JSON = new JsonMapper();
    private static final Logger log = LoggerFactory.getLogger(People.class);

    /** {@code <url>/people}, or null while off. */
    private final String people;
    private final String clientId;
    private final String clientSecret;
    /** Package-private for tests, as is the constructor with the two limits. */
    final HttpClient http;
    private final Duration listTimeout;
    private final Duration changeTimeout;

    People(String url, String clientId, String clientSecret, HttpClient http) {
        this(url, clientId, clientSecret, http, LIST_TIMEOUT, CHANGE_TIMEOUT);
    }

    People(String url, String clientId, String clientSecret, HttpClient http, Duration listTimeout,
            Duration changeTimeout) {
        this.listTimeout = listTimeout;
        this.changeTimeout = changeTimeout;
        boolean on = !url.isBlank() && !clientId.isBlank() && !clientSecret.isBlank();
        if (on && !keepsSecrets(url.strip())) {
            on = false;
            log.warn("User management is off: systa.names.url must be https, or http to a loopback IP address"); // no URL
        }
        this.people = on ? url.strip().replaceAll("/+$", "") + "/people" : null;
        this.clientId = clientId.strip();
        this.clientSecret = clientSecret.strip();
        this.http = http;
    }

    @Autowired
    public People(@Value("${systa.names.url:}") String url, @Value("${systa.names.client-id:}") String clientId,
            @Value("${systa.names.client-secret:}") String clientSecret) {
        this(url, clientId, clientSecret, HttpClient.newBuilder().connectTimeout(LIST_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build()); // the JWT and the token go to this host only
    }

    /** The service token and the admin's JWT travel encrypted, or stay on this machine (a stand-in Worker). */
    private static boolean keepsSecrets(String url) {
        try {
            URI address = URI.create(url);
            String host = address.getHost();
            return host != null && ("https".equalsIgnoreCase(address.getScheme())
                    || "http".equalsIgnoreCase(address.getScheme())
                            && CloudflareAccessFilter.loopback(host.replace("[", "").replace("]", "")));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** True when the Worker's address and service token are set. */
    public boolean enabled() {
        return people != null;
    }

    /**
     * When the caller's admin login ends; empty when they are not admin, or no longer: the login can end while a request
     * is still being answered. The dev user is admin without a JWT or a login and gets as long as one lasts.
     */
    public Optional<Instant> adminUntil() {
        if (!EditLock.callerIsAdmin()) {
            return Optional.empty();
        }
        var request = request();
        var session = request == null ? null : request.getSession(false);
        if (session != null && session.getAttribute(CloudflareAccessFilter.ELEVATION) instanceof Elevation login) {
            return Optional.of(login.expires());
        }
        return jwt() == null ? Optional.of(Instant.now().plus(CloudflareAccessFilter.ELEVATION_MAX)) : Optional.empty();
    }

    /** Everyone with access and everyone waiting for it, in the Worker's order; anything but OK has an empty list. */
    public Listing list() {
        Outcome outcome = refused();
        if (outcome != null) {
            return new Listing(outcome, List.of(), false);
        }
        outcome = Outcome.UNAVAILABLE;
        try {
            HttpResponse<String> response = send("", HttpRequest.newBuilder().GET(), listTimeout);
            switch (response.statusCode()) {
                case 200 -> {
                    return parse(response.body());
                }
                case 401 -> outcome = Outcome.NOT_ADMIN;
                case 404, 503 -> outcome = Outcome.OFF; // 404: a Worker from before /people
                default -> { }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            log.warn("People not read from the names Worker: {}", why(e));
        }
        return new Listing(outcome, List.of(), false);
    }

    /** Lets this person in to view. Never touches admin rights: they may have become admin meanwhile. */
    public Outcome approve(String email) {
        return put(email, "viewer");
    }

    /** Makes this person an admin, or an admin a viewer again. */
    public Outcome set(String email, Role role) {
        return put(email, switch (role) {
            case ADMIN -> "admin";
            case VIEWER -> "unadmin";
            case PENDING -> throw new IllegalArgumentException("Nobody can be made pending");
        });
    }

    /** Takes a member's access away and ends their sessions, or rejects a pending person. */
    public Outcome remove(String email) {
        return change(email, "remove", HttpRequest.newBuilder().DELETE());
    }

    /** The current request's login name in lower case, an email address behind Cloudflare; empty without one. */
    public static String caller() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? "" : auth.getName().toLowerCase(Locale.ROOT);
    }

    /** An email address as the Worker takes it: trimmed and in lower case; empty when it isn't one. */
    public static Optional<String> valid(String email) {
        String target = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
        return target.length() <= EMAIL_MAX && EMAIL.matcher(target).matches() ? Optional.of(target) : Optional.empty();
    }

    private Outcome put(String email, String verb) {
        return change(email, verb, HttpRequest.newBuilder().header("Content-Type", "text/plain; charset=utf-8")
                .PUT(HttpRequest.BodyPublishers.ofString(verb)));
    }

    /** One change at a time leaves this app: the Worker reads a group and writes it back whole. */
    private synchronized Outcome change(String email, String verb, HttpRequest.Builder method) {
        String target = valid(email).orElse(null);
        Outcome refused = refused();
        Outcome outcome = refused != null ? refused
                : target == null ? Outcome.INVALID
                : target.equals(caller()) ? Outcome.SELF
                : sent(target, method);
        log.info("{} asked for {} of {}: {}", caller(), verb, target == null ? "no email address" : target, outcome);
        return outcome;
    }

    private Outcome sent(String target, HttpRequest.Builder method) {
        try {
            String key = URLEncoder.encode(target, StandardCharsets.UTF_8).replace("+", "%20");
            return switch (send("/" + key, method, changeTimeout).statusCode()) {
                case 200, 204 -> Outcome.OK;
                case 401 -> Outcome.NOT_ADMIN;
                case 404 -> Outcome.GONE;
                case 409 -> Outcome.FIXED;
                case 422 -> Outcome.SELF;
                default -> Outcome.UNAVAILABLE;
            };
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            log.warn("No answer from the names Worker to a change: {}", why(e));
        }
        return Outcome.UNAVAILABLE;
    }

    /**
     * Why the caller may ask for nothing at all; null when they may. The dev user and the LAN have no JWT. The roles are
     * those of the request's start, and a change can wait behind another one: so the login's end is looked up now.
     */
    private Outcome refused() {
        return !enabled() ? Outcome.OFF
                : jwt() == null || adminUntil().filter(Instant.now()::isBefore).isEmpty() ? Outcome.NOT_ADMIN
                : null;
    }

    /** The current request's own Access JWT, which CloudflareAccessFilter has verified; never logged, never stored. */
    static String jwt() {
        var request = request();
        return request == null ? null : request.getHeader(CloudflareAccessFilter.HEADER);
    }

    /** The request this thread is answering; null outside of one, such as in the page's own timer. */
    private static HttpServletRequest request() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest() : null;
    }

    /** The whole exchange ends within the limit: the request's own timeout stops counting when the headers are in. */
    private HttpResponse<String> send(String path, HttpRequest.Builder method, Duration limit)
            throws IOException, InterruptedException {
        // the service token goes only into these headers, which Access checks; never logged
        var call = http.sendAsync(method.uri(URI.create(people + path)).timeout(limit)
                .header("CF-Access-Client-Id", clientId).header("CF-Access-Client-Secret", clientSecret)
                .header("X-Systa-Actor-Jwt", jwt()).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        HttpResponse<String> response;
        try {
            response = call.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new IOException("no whole answer in time");
        } catch (ExecutionException e) {
            throw new IOException(e.getCause().getClass().getSimpleName()); // only the name: its text could hold a header
        } finally {
            call.cancel(true); // closes a connection still waiting; nothing once the answer is there
        }
        if (response.statusCode() != 200 && response.statusCode() != 204) {
            // which step failed, such as "revoke 403"; the Worker puts nothing personal in it
            log.warn("The names Worker answered {}: {}", response.statusCode(), plain(response.body()));
        }
        return response;
    }

    /** For the log: an IOException's text is written in this class, any other exception's could hold a header. */
    private static String why(Exception e) {
        return e instanceof IOException ? e.getMessage() : e.getClass().getSimpleName();
    }

    /** The Worker's short text for the log: letters, digits, space and hyphen, at most 40 of them. */
    private static String plain(String text) {
        String plain = String.valueOf(text).replaceAll("[^A-Za-z0-9 -]", "");
        return plain.substring(0, Math.min(plain.length(), 40));
    }

    /** An answer that isn't the Worker's list throws: nobody is shown rather than a part of the people. */
    private static Listing parse(String body) throws IOException {
        JsonNode answer = JSON.readTree(body);
        JsonNode people = answer.path("people");
        if (!people.isArray()) {
            throw new IOException("no list of people");
        }
        List<Person> result = new ArrayList<>();
        for (JsonNode p : people) {
            List<String> via = new ArrayList<>();
            p.path("via").forEach(method -> via.add(method.stringValue()));
            result.add(new Person(p.path("email").stringValue(), Names.cut(p.path("name").stringValue(null)),
                    Role.valueOf(p.path("role").stringValue().toUpperCase(Locale.ROOT)),
                    p.path("fixed").booleanValue(false), instant(p.path("lastLogin")), instant(p.path("lastTry")),
                    List.copyOf(via)));
        }
        String pending = answer.path("pending").stringValue("missing");
        boolean pendingFailed = !pending.equals("ok");
        if (pendingFailed) {
            log.warn("The names Worker could not read the pending people: {}", plain(pending));
        }
        return new Listing(Outcome.OK, List.copyOf(result), pendingFailed);
    }

    private static Instant instant(JsonNode time) {
        String text = time.stringValue(null);
        return text == null ? null : Instant.parse(text);
    }
}
