// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.github.comdotlinux.People.Listing;
import io.github.comdotlinux.People.Outcome;
import io.github.comdotlinux.People.Person;
import io.github.comdotlinux.People.Role;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.SocketException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** The client of the Worker's /people routes, against a mocked HTTP client: no test calls Cloudflare. */
class PeopleTest {

    static final String PEOPLE = "https://names.example/people";

    final HttpClient http = mock(HttpClient.class);
    final People people = new People("https://names.example/", "client-id.access", "client-secret", http);

    static final String JWT = "header.payload.signature-of-alice";

    /** The request this test's thread answers. */
    final MockHttpServletRequest request = new MockHttpServletRequest();

    static void callerIs(String email, String... roles) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(email, null, roles));
    }

    /** The admin login in the browser's session, as CloudflareAccessFilter keeps it. */
    static void loginEnds(MockHttpServletRequest request, Instant ends) {
        request.getSession().setAttribute(CloudflareAccessFilter.ELEVATION,
                new CloudflareAccessFilter.Elevation("Alice@Example.com", ends));
    }

    @BeforeEach
    void callerIsAdmin() {
        callerIs("Alice@Example.com", "ROLE_USER", "ROLE_ADMIN"); // as in the JWT, which keeps the letter case
        request.addHeader(CloudflareAccessFilter.HEADER, JWT);
        loginEnds(request, Instant.now().plusSeconds(600));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void noCaller() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @SuppressWarnings("unchecked")
    void answers(int status, String body) throws Exception {
        HttpResponse<Object> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        when(http.sendAsync(any(), any())).thenReturn(CompletableFuture.completedFuture(response));
    }

    /** The one request that was sent, with the service token's headers and the caller's own JWT. */
    HttpRequest sent() throws Exception {
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).sendAsync(request.capture(), any());
        assertThat(request.getValue().headers().firstValue("CF-Access-Client-Id")).hasValue("client-id.access");
        assertThat(request.getValue().headers().firstValue("CF-Access-Client-Secret")).hasValue("client-secret");
        assertThat(request.getValue().headers().allValues("X-Systa-Actor-Jwt")).containsExactly(JWT);
        return request.getValue();
    }

    @Test
    void lists_the_people_the_worker_knows_in_its_order() throws Exception {
        answers(200, """
                {"pending": "ok", "people": [
                  {"email": "anna@example.com", "name": "Anna\\u202e", "role": "admin", "fixed": true, "lastLogin": "2026-12-01T10:00:00Z"},
                  {"email": "bob@example.com", "name": null, "role": "viewer", "fixed": false, "lastLogin": null},
                  {"email": "dave@example.com", "name": null, "role": "pending", "fixed": false, "lastTry": "2026-12-08T09:00:00Z", "via": ["google", "email PIN"]}
                ]}""");

        assertThat(people.list()).isEqualTo(new Listing(Outcome.OK, List.of(
                new Person("anna@example.com", "Anna", Role.ADMIN, true, Instant.parse("2026-12-01T10:00:00Z"), null,
                        List.of()),
                new Person("bob@example.com", null, Role.VIEWER, false, null, null, List.of()),
                new Person("dave@example.com", null, Role.PENDING, false, null, Instant.parse("2026-12-08T09:00:00Z"),
                        List.of("google", "email PIN"))), false));
        assertThat(sent().timeout()).hasValue(Duration.ofSeconds(15));
        assertThat(sent().method()).isEqualTo("GET");
        assertThat(sent().uri()).isEqualTo(URI.create(PEOPLE));
    }

    @Test
    void sets_a_role_with_one_put_to_the_lower_case_email() throws Exception {
        answers(204, "");

        assertThat(people.set("Bob@Example.com", Role.ADMIN)).isEqualTo(Outcome.OK);

        assertThat(sent().method()).isEqualTo("PUT");
        assertThat(sent().uri()).isEqualTo(URI.create(PEOPLE + "/bob%40example.com"));
        assertThat(sent().headers().firstValue("Content-Type")).hasValue("text/plain; charset=utf-8");
        assertThat(body(sent())).isEqualTo("admin");
        assertThat(sent().timeout()).hasValue(Duration.ofSeconds(35));
    }

    @Test
    void approving_puts_viewer_which_never_touches_admin_rights() throws Exception {
        answers(204, "");

        assertThat(people.approve(" Dave@Example.com ")).isEqualTo(Outcome.OK);

        assertThat(sent().method()).isEqualTo("PUT");
        assertThat(sent().uri()).isEqualTo(URI.create(PEOPLE + "/dave%40example.com"));
        assertThat(body(sent())).isEqualTo("viewer");
    }

    @Test
    void making_an_admin_a_viewer_puts_unadmin() throws Exception {
        answers(204, "");

        assertThat(people.set("carl@example.com", Role.VIEWER)).isEqualTo(Outcome.OK);

        assertThat(body(sent())).isEqualTo("unadmin");
    }

    @Test
    void a_plus_a_percent_sign_and_an_apostrophe_arrive_encoded_so_nobody_else_is_addressed() throws Exception {
        for (var address : Map.of("a+b@example.com", "a%2Bb%40example.com", "a%62@example.com", "a%2562%40example.com",
                "o'neil@example.com", "o%27neil%40example.com").entrySet()) {
            clearInvocations(http);
            answers(204, "");
            assertThat(people.remove(address.getKey())).isEqualTo(Outcome.OK);
            assertThat(sent().uri().toString()).isEqualTo(PEOPLE + "/" + address.getValue());
        }
    }

    @Test
    void a_target_that_is_no_email_address_is_never_sent() throws Exception {
        for (String bad : new String[] {null, "", " ", "bob", "bob@example", "@example.com", "bob@.", "a b@example.com",
                "a/b@example.com", "a@b@example.com", "bob@exa\nmple.com", "bob@example.com.", "bob@example..com",
                "\"bob@example.com\"", "<bob@example.com>", "bob@example.com,", "b\u00f6b@example.com", "x".repeat(243) + "@example.com"}) {
            assertThat(people.approve(bad)).as(bad).isEqualTo(Outcome.INVALID);
            assertThat(people.set(bad, Role.ADMIN)).as(bad).isEqualTo(Outcome.INVALID);
            assertThat(people.remove(bad)).as(bad).isEqualTo(Outcome.INVALID);
        }
        verify(http, never()).sendAsync(any(), any());
        assertThat(People.valid("x".repeat(242) + "@example.com")).isPresent(); // 254 characters
        assertThat(People.valid(" Bob.O'Neil+heating_1%x-y@Mail-1.Example.com ")).hasValue("bob.o'neil+heating_1%x-y@mail-1.example.com");
    }

    @Test
    void without_an_access_jwt_on_the_current_request_nothing_is_sent_even_for_an_admin() throws Exception {
        for (Runnable noJwt : List.<Runnable>of( // the dev user and the LAN; then no request at all, as in a timer
                () -> RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest())),
                RequestContextHolder::resetRequestAttributes)) {
            noJwt.run();
            assertThat(people.list()).isEqualTo(new Listing(Outcome.NOT_ADMIN, List.of(), false));
            assertThat(people.approve("bob@example.com")).isEqualTo(Outcome.NOT_ADMIN);
            assertThat(people.set("bob@example.com", Role.ADMIN)).isEqualTo(Outcome.NOT_ADMIN);
            assertThat(people.remove("bob@example.com")).isEqualTo(Outcome.NOT_ADMIN);
        }
        verify(http, never()).sendAsync(any(), any());
    }

    @Test
    void lists_the_members_and_says_when_the_pending_people_could_not_be_read() throws Exception {
        for (String pending : new String[] {"\"pending\": \"logs 403\", ", "\"pending\": null, ", ""}) {
            answers(200, "{" + pending + "\"people\": [{\"email\": \"bob@example.com\", \"role\": \"viewer\"}]}");
            assertThat(people.list()).as(pending).isEqualTo(new Listing(Outcome.OK,
                    List.of(new Person("bob@example.com", null, Role.VIEWER, false, null, null, List.of())), true));
        }
    }

    @Test
    void the_admin_login_ends_with_the_elevation_in_the_http_session() {
        var ends = Instant.now().plusSeconds(180);
        loginEnds(request, ends);
        assertThat(people.adminUntil()).hasValue(ends);

        callerIs("alice@example.com", "ROLE_USER");
        assertThat(people.adminUntil()).isEmpty();
    }

    @Test
    void an_admin_login_that_ended_while_the_request_was_answered_gets_no_new_15_minutes() {
        request.getSession().removeAttribute(CloudflareAccessFilter.ELEVATION); // by another request, at its end

        assertThat(people.adminUntil()).isEmpty();
    }

    @Test
    void the_dev_user_who_has_no_jwt_has_15_minutes_from_now() {
        callerIs("dev", "ROLE_USER", "ROLE_ADMIN");
        var local = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(local));

        assertThat(people.adminUntil().orElseThrow()).isBetween(Instant.now().plusSeconds(14 * 60 + 50),
                Instant.now().plusSeconds(15 * 60));
        assertThat(local.getSession(false)).isNull(); // asking creates no session
    }

    @Test
    void after_the_end_of_the_admin_login_nothing_is_sent_although_the_request_began_as_admin() throws Exception {
        for (Runnable ended : List.<Runnable>of(() -> loginEnds(request, Instant.now().minusSeconds(1)),
                () -> request.getSession().removeAttribute(CloudflareAccessFilter.ELEVATION))) {
            ended.run();
            assertThat(people.list()).isEqualTo(new Listing(Outcome.NOT_ADMIN, List.of(), false));
            assertThat(people.approve("bob@example.com")).isEqualTo(Outcome.NOT_ADMIN);
            assertThat(people.set("bob@example.com", Role.ADMIN)).isEqualTo(Outcome.NOT_ADMIN);
            assertThat(people.remove("bob@example.com")).isEqualTo(Outcome.NOT_ADMIN);
        }
        verify(http, never()).sendAsync(any(), any());
    }

    @Test
    void each_caller_is_sent_with_their_own_jwt() throws Exception {
        answers(200, "{\"pending\": \"ok\", \"people\": []}");
        people.list();
        var carls = new MockHttpServletRequest();
        carls.addHeader(CloudflareAccessFilter.HEADER, "jwt-of-carl");
        loginEnds(carls, Instant.now().plusSeconds(600));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(carls));
        callerIs("carl@example.com", "ROLE_USER", "ROLE_ADMIN");
        people.list();

        var requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http, times(2)).sendAsync(requests.capture(), any());
        assertThat(requests.getAllValues()).extracting(r -> r.headers().allValues("X-Systa-Actor-Jwt"))
                .containsExactly(List.of(JWT), List.of("jwt-of-carl"));
    }

    /** A second admin's change, on its own thread as a second request would be. */
    private Thread secondChange(MockHttpServletRequest theirs, CompletableFuture<Outcome> outcome) {
        return Thread.ofPlatform().daemon().start(() -> {
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(theirs));
            callerIs("carl@example.com", "ROLE_USER", "ROLE_ADMIN");
            outcome.complete(people.remove("dave@example.com"));
        });
    }

    @Test
    @Timeout(20)
    @SuppressWarnings("unchecked")
    void a_second_change_waits_for_the_first_and_is_checked_again_before_it_leaves() throws Exception {
        HttpResponse<Object> done = mock(HttpResponse.class);
        when(done.statusCode()).thenReturn(204);
        for (boolean loginEndedMeanwhile : new boolean[] {false, true}) {
            clearInvocations(http);
            var firstAnswer = new CompletableFuture<HttpResponse<Object>>();
            var firstSent = new CountDownLatch(1);
            when(http.sendAsync(any(), any())).thenAnswer(call -> {
                firstSent.countDown();
                return firstAnswer;
            });
            var theirs = new MockHttpServletRequest();
            theirs.addHeader(CloudflareAccessFilter.HEADER, "jwt-of-carl");
            loginEnds(theirs, Instant.now().plusSeconds(600));
            var second = new CompletableFuture<Outcome>();
            var waiting = new CompletableFuture<Thread.State>();
            Thread.ofPlatform().daemon().start(() -> {
                try {
                    firstSent.await();
                    var thread = secondChange(theirs, second);
                    while (thread.getState() == Thread.State.NEW || thread.getState() == Thread.State.RUNNABLE) {
                        Thread.onSpinWait();
                    }
                    waiting.complete(thread.getState());
                    verify(http, times(1)).sendAsync(any(), any()); // the second one has not left
                    if (loginEndedMeanwhile) {
                        loginEnds(theirs, Instant.now().minusSeconds(1));
                    }
                    firstAnswer.complete(done);
                } catch (Throwable e) {
                    firstAnswer.completeExceptionally(e);
                    waiting.completeExceptionally(e);
                }
            });

            assertThat(people.remove("bob@example.com")).isEqualTo(Outcome.OK);

            assertThat(waiting.get()).isEqualTo(Thread.State.BLOCKED); // behind the first, not at the Worker
            assertThat(second.get()).isEqualTo(loginEndedMeanwhile ? Outcome.NOT_ADMIN : Outcome.OK);
            verify(http, times(loginEndedMeanwhile ? 1 : 2)).sendAsync(any(), any());
        }
    }

    /** Answers one request with its headers and a part of the body; true once the client has hung up. */
    static CompletableFuture<Boolean> stallsAfterTheHeaders(ServerSocket server) {
        var closed = new CompletableFuture<Boolean>();
        Thread.ofPlatform().daemon().start(() -> {
            try (var connection = server.accept()) {
                connection.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\n{\"peo"
                        .getBytes(StandardCharsets.US_ASCII));
                while (connection.getInputStream().read() >= 0) {
                    // the request, then nothing until the client hangs up
                }
                closed.complete(true);
            } catch (SocketException e) {
                closed.complete(true); // hung up with a reset
            } catch (IOException e) {
                closed.completeExceptionally(e);
            }
        });
        return closed;
    }

    /** The JDK's own request timeout ends when the headers are in; without a limit on the rest this never returned. */
    @Test
    @Timeout(20)
    void an_answer_that_stalls_after_its_headers_ends_at_the_limit_and_the_connection_is_closed() throws Exception {
        var client = HttpClient.newHttpClient();
        try (var server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            var stalled = new People("http://127.0.0.1:" + server.getLocalPort(), "id", "secret", client,
                    Duration.ofMillis(500), Duration.ofMillis(500));
            for (boolean list : new boolean[] {true, false}) {
                var closed = stallsAfterTheHeaders(server);

                assertThat(list ? stalled.list().outcome() : stalled.remove("bob@example.com"))
                        .isEqualTo(Outcome.UNAVAILABLE);
                assertThat(closed.get()).isTrue();
            }
        } finally {
            client.shutdownNow(); // close() would wait for a stalled answer for ever, instead of failing
        }
    }

    @Test
    void the_real_client_follows_no_redirect_which_could_carry_the_token_and_the_jwt_to_another_host() {
        assertThat(new People("https://names.example", "id", "secret").http.followRedirects())
                .isEqualTo(HttpClient.Redirect.NEVER);
    }

    @Test
    void on_only_over_https_or_to_a_stand_in_on_this_machine() throws Exception {
        for (String url : new String[] {"https://names.example", "HTTPS://names.example/", "http://127.0.0.1:8099",
                "http://[::1]:8099"}) {
            assertThat(new People(url, "id", "s", http).enabled()).as(url).isTrue();
        }
        var logger = (Logger) LoggerFactory.getLogger(People.class);
        var lines = new ListAppender<ILoggingEvent>();
        lines.start();
        logger.addAppender(lines);
        try {
            for (String url : new String[] {"http://names.example", "http://localhost:8099", "http://192.168.0.5",
                    "http://127.0.0.1.names.example", "names.example", "ftp://names.example", "https://", "ht tp://x",
                    "http://user:hidden-word@names.example"}) {
                lines.list.clear();
                var off = new People(url, "id", "client-secret", http);
                assertThat(off.enabled()).as(url).isFalse();
                assertThat(off.list().outcome()).as(url).isEqualTo(Outcome.OFF);
                assertThat(lines.list).as(url).extracting(ILoggingEvent::getFormattedMessage).containsExactly(
                        "User management is off: systa.names.url must be https, or http to a loopback IP address");
            }
            lines.list.clear();
            new People("", "", "", http);
            assertThat(lines.list).isEmpty(); // not set up at all: nothing to warn about
        } finally {
            logger.detachAppender(lines);
        }
        verify(http, never()).sendAsync(any(), any());
    }

    @Test
    void removes_with_one_delete() throws Exception {
        answers(204, "");

        assertThat(people.remove("bob@example.com")).isEqualTo(Outcome.OK);

        assertThat(sent().method()).isEqualTo("DELETE");
        assertThat(sent().uri()).isEqualTo(URI.create(PEOPLE + "/bob%40example.com"));
    }

    @Test
    void nobody_can_be_made_pending() throws Exception {
        assertThatThrownBy(() -> people.set("bob@example.com", Role.PENDING))
                .isInstanceOf(IllegalArgumentException.class);
        verify(http, never()).sendAsync(any(), any());
    }

    @Test
    void without_admin_at_the_moment_of_the_call_nothing_is_sent_and_nobody_is_returned() throws Exception {
        for (Runnable caller : List.<Runnable>of(() -> callerIs("alice@example.com", "ROLE_USER"),
                () -> callerIs("lan", "ROLE_USER"), SecurityContextHolder::clearContext)) {
            caller.run();
            assertThat(people.list()).isEqualTo(new Listing(Outcome.NOT_ADMIN, List.of(), false));
            assertThat(people.set("bob@example.com", Role.ADMIN)).isEqualTo(Outcome.NOT_ADMIN);
            assertThat(people.remove("bob@example.com")).isEqualTo(Outcome.NOT_ADMIN);
            assertThat(people.remove("alice@example.com")).isEqualTo(Outcome.NOT_ADMIN); // before SELF
            assertThat(people.approve("nobody")).isEqualTo(Outcome.NOT_ADMIN); // before INVALID
        }
        verify(http, never()).sendAsync(any(), any());
    }

    @Test
    void admins_cannot_change_themselves_in_any_letter_case() throws Exception {
        assertThat(people.set("alice@example.com", Role.VIEWER)).isEqualTo(Outcome.SELF);
        assertThat(people.approve("Alice@Example.com")).isEqualTo(Outcome.SELF);
        assertThat(people.remove("ALICE@example.com")).isEqualTo(Outcome.SELF);
        verify(http, never()).sendAsync(any(), any());
    }

    @Test
    void off_unless_url_client_id_and_secret_are_all_set() throws Exception {
        String url = "https://names.example";
        for (People off : new People[] {new People("", "id", "s", http), new People(url, " ", "s", http),
                new People(url, "id", "", http)}) {
            assertThat(off.enabled()).isFalse();
            assertThat(off.list()).isEqualTo(new Listing(Outcome.OFF, List.of(), false));
            assertThat(off.set("bob@example.com", Role.ADMIN)).isEqualTo(Outcome.OFF);
            assertThat(off.remove("bob@example.com")).isEqualTo(Outcome.OFF);
        }
        verify(http, never()).sendAsync(any(), any());
        assertThat(people.enabled()).isTrue();
    }

    @Test
    void a_change_reports_what_the_worker_answered() throws Exception {
        for (var expected : Map.of(200, Outcome.OK, 204, Outcome.OK, 404, Outcome.GONE, 409, Outcome.FIXED,
                401, Outcome.NOT_ADMIN, 422, Outcome.SELF, 400, Outcome.UNAVAILABLE, 403, Outcome.UNAVAILABLE,
                502, Outcome.UNAVAILABLE, 503, Outcome.UNAVAILABLE).entrySet()) {
            answers(expected.getKey(), "x");
            assertThat(people.set("bob@example.com", Role.ADMIN)).as("" + expected.getKey()).isEqualTo(expected.getValue());
            assertThat(people.remove("bob@example.com")).as("" + expected.getKey()).isEqualTo(expected.getValue());
        }
        when(http.sendAsync(any(), any())).thenReturn(CompletableFuture.failedFuture(new IOException("down")));
        assertThat(people.remove("bob@example.com")).isEqualTo(Outcome.UNAVAILABLE);
    }

    @Test
    void a_list_that_failed_or_makes_no_sense_shows_nobody() throws Exception {
        var unavailable = new Listing(Outcome.UNAVAILABLE, List.of(), false);
        for (String body : new String[] {"", "<html>", "{}", "{\"people\": {}}", "{\"people\": [{\"role\": \"admin\"}]}",
                "{\"people\": [{\"email\": \"a@example.com\", \"role\": \"owner\"}]}",
                "{\"people\": [{\"email\": \"a@example.com\", \"role\": \"viewer\", \"lastLogin\": \"yesterday\"}]}"}) {
            answers(200, body);
            assertThat(people.list()).as(body).isEqualTo(unavailable);
        }
        for (int status : new int[] {302, 400, 403, 409, 422, 502}) {
            answers(status, "{\"people\": []}");
            assertThat(people.list()).as("" + status).isEqualTo(unavailable);
        }
        for (int status : new int[] {404, 503}) { // a Worker from before /people, or one not set up
            answers(status, "x");
            assertThat(people.list()).as("" + status).isEqualTo(new Listing(Outcome.OFF, List.of(), false));
        }
        answers(401, "x"); // demoted, but still admin here for a few minutes
        assertThat(people.list()).isEqualTo(new Listing(Outcome.NOT_ADMIN, List.of(), false));
        when(http.sendAsync(any(), any())).thenReturn(CompletableFuture.failedFuture(new IOException("down")));
        assertThat(people.list()).isEqualTo(unavailable);
    }

    @Test
    void logs_who_changed_whom_once_and_never_the_service_token_or_a_jwt() throws Exception {
        var logger = (Logger) LoggerFactory.getLogger(People.class);
        var lines = new ListAppender<ILoggingEvent>();
        lines.start();
        logger.addAppender(lines);
        try {
            answers(204, "");
            people.set("bob@example.com", Role.ADMIN);
            assertThat(lines.list).extracting(ILoggingEvent::getFormattedMessage)
                    .containsExactly("alice@example.com asked for admin of bob@example.com: OK");

            answers(502, "revoke 403\n<b>" + "x".repeat(100));
            people.set("bob@example.com", Role.VIEWER);
            people.approve("bob\nfake line");
            assertThat(lines.list).extracting(ILoggingEvent::getFormattedMessage)
                    .contains("The names Worker answered 502: revoke 403b" + "x".repeat(29),
                            "alice@example.com asked for viewer of no email address: INVALID");

            answers(200, "{\"pending\": \"logs 403\", \"people\": []}");
            people.list();
            assertThat(lines.list).extracting(ILoggingEvent::getFormattedMessage)
                    .contains("The names Worker could not read the pending people: logs 403");

            answers(401, "not admin"); // told apart from "actor jwt"
            people.list();
            assertThat(lines.list).extracting(ILoggingEvent::getFormattedMessage)
                    .contains("The names Worker answered 401: not admin");

            when(http.sendAsync(any(), any())).thenReturn(CompletableFuture.failedFuture(new IOException("client-secret refused " + JWT)));
            people.remove("bob@example.com");
            people.list();
            assertThat(lines.list).extracting(ILoggingEvent::getFormattedMessage)
                    .contains("alice@example.com asked for remove of bob@example.com: UNAVAILABLE",
                            "People not read from the names Worker: IOException")
                    .noneMatch(line -> line.contains("client-secret") || line.contains("client-id")
                            || line.contains("signature-of-alice"));
            assertThat(lines.list).allMatch(line -> line.getThrowableProxy() == null);
        } finally {
            logger.detachAppender(lines);
        }
    }

    private static String body(HttpRequest request) {
        var text = new StringBuilder();
        request.bodyPublisher().orElseThrow().subscribe(new java.util.concurrent.Flow.Subscriber<>() {
            @Override
            public void onSubscribe(java.util.concurrent.Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
            }

            @Override
            public void onNext(java.nio.ByteBuffer part) {
                text.append(java.nio.charset.StandardCharsets.UTF_8.decode(part));
            }

            @Override
            public void onError(Throwable failure) {
                throw new AssertionError(failure);
            }

            @Override
            public void onComplete() {
            }
        });
        return text.toString();
    }
}
