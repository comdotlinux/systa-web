package io.github.comdotlinux;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.comdotlinux.Names.Lookup;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;

/** The names Worker's client, against a mocked HTTP client: no test calls Cloudflare. */
class NamesTest {

    static final String NAMES = "https://names.example/names/";

    final HttpClient http = mock(HttpClient.class);
    final Names names = new Names("https://names.example/", "client-id.access", "client-secret", http);

    @SuppressWarnings("unchecked")
    void answers(int status, String body) throws Exception {
        HttpResponse<Object> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        when(http.sendAsync(any(), any())).thenReturn(CompletableFuture.completedFuture(response));
    }

    HttpRequest sent() throws Exception {
        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).sendAsync(request.capture(), any());
        return request.getValue();
    }

    @Test
    void off_unless_url_client_id_and_secret_are_all_set() throws Exception {
        String url = "https://names.example";
        for (Names off : new Names[] {new Names("", "id", "s", http), new Names(url, " ", "s", http),
                new Names(url, "id", "", http)}) {
            assertThat(off.enabled()).isFalse();
            assertThat(off.of("anna@example.com")).isEqualTo(new Lookup(null, false));
            assertThat(off.save("anna@example.com", "Anna")).isFalse();
        }
        verify(http, never()).sendAsync(any(), any());
        assertThat(names.enabled()).isTrue();
    }

    @Test
    void reads_the_name_of_the_lower_case_email_with_the_service_token() throws Exception {
        answers(200, " Änne\u0007 ");

        assertThat(names.of("Anna@Example.com")).isEqualTo(new Lookup("Änne", false));
        HttpRequest request = sent();
        assertThat(request.method()).isEqualTo("GET");
        assertThat(request.uri()).isEqualTo(URI.create(NAMES + "anna%40example.com"));
        assertThat(request.headers().firstValue("CF-Access-Client-Id")).hasValue("client-id.access");
        assertThat(request.headers().firstValue("CF-Access-Client-Secret")).hasValue("client-secret");
        assertThat(request.headers().firstValue("Authorization")).isEmpty();
    }

    @Test
    void no_key_is_no_name_and_not_a_failure() throws Exception {
        answers(404, "No name.");

        assertThat(names.of("anna@example.com")).isEqualTo(new Lookup(null, false));
    }

    @Test
    void cloudflare_failing_is_a_failed_lookup_never_an_exception() throws Exception {
        answers(500, "oops");
        assertThat(names.of("anna@example.com")).isEqualTo(new Lookup(null, true));

        when(http.sendAsync(any(), any())).thenReturn(CompletableFuture.failedFuture(new IOException("down")));
        assertThat(names.of("bob@example.com")).isEqualTo(new Lookup(null, true));
    }

    @Test
    void answers_and_failures_are_cached() throws Exception {
        answers(200, "Anna");
        names.of("anna@example.com");
        names.of("ANNA@example.com");
        answers(500, "");
        names.of("bob@example.com");
        names.of("bob@example.com");

        verify(http, times(2)).sendAsync(any(), any());
    }

    @Test
    void saves_the_trimmed_name_as_the_lower_case_emails_value_and_reads_it_back_from_the_cache() throws Exception {
        answers(204, null);

        assertThat(names.save("Anna@Example.com", "  Anna B.  ")).isTrue();

        HttpRequest request = sent();
        assertThat(request.method()).isEqualTo("PUT");
        assertThat(request.uri()).isEqualTo(URI.create(NAMES + "anna%40example.com"));
        assertThat(request.headers().firstValue("Content-Type")).hasValue("text/plain; charset=utf-8");
        assertThat(request.headers().firstValue("CF-Access-Client-Secret")).hasValue("client-secret");
        assertThat(request.bodyPublisher().orElseThrow().contentLength())
                .isEqualTo("Anna B.".getBytes(StandardCharsets.UTF_8).length);
        assertThat(names.of("anna@example.com")).isEqualTo(new Lookup("Anna B.", false));
        verify(http, times(1)).sendAsync(any(), any());
    }

    @Test
    void saves_nothing_invalid_and_reports_a_failed_save() throws Exception {
        for (String bad : new String[] {null, "", "   ", "An\nna", "An\u0000na", "x".repeat(Names.MAX + 1)}) {
            assertThat(names.save("anna@example.com", bad)).as(String.valueOf(bad)).isFalse();
        }
        verify(http, never()).sendAsync(any(), any());

        answers(403, "");
        assertThat(names.save("anna@example.com", "Anna")).isFalse();
        answers(200, ""); // only 204 counts as stored
        assertThat(names.save("anna@example.com", "Anna")).isFalse();
        when(http.sendAsync(any(), any())).thenReturn(CompletableFuture.failedFuture(new IOException("down")));
        assertThat(names.save("anna@example.com", "Anna")).isFalse();
    }

    @Test
    @Timeout(20)
    void an_answer_that_stalls_after_its_headers_ends_at_the_limit_and_the_page_goes_on() throws Exception {
        var client = HttpClient.newHttpClient();
        try (var server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            var stalled = new Names("http://127.0.0.1:" + server.getLocalPort(), "id", "secret", client,
                    Duration.ofMillis(500));

            var read = PeopleTest.stallsAfterTheHeaders(server);
            assertThat(stalled.of("anna@example.com")).isEqualTo(new Lookup(null, true));
            assertThat(read.get()).isTrue(); // hung up

            var saved = PeopleTest.stallsAfterTheHeaders(server);
            assertThat(stalled.save("anna@example.com", "Anna")).isFalse();
            assertThat(saved.get()).isTrue();
        } finally {
            client.shutdownNow(); // close() would wait for a stalled answer for ever, instead of failing
        }
    }

    @Test
    void a_typed_name_is_valid_up_to_40_characters_emoji_counting_once() {
        assertThat(Names.valid(" Änne ")).hasValue("Änne");
        assertThat(Names.valid("x".repeat(Names.MAX))).isPresent();
        assertThat(Names.valid("😀".repeat(Names.MAX))).isPresent();
        assertThat(Names.valid("x".repeat(Names.MAX + 1))).isEmpty();
    }

    @Test
    void c1_controls_and_bidi_overrides_are_refused_when_typed_and_dropped_from_elsewhere() {
        assertThat(Names.valid("Anna\u009b")).isEmpty(); // C1 control (CSI)
        assertThat(Names.valid("\u202Eanna")).isEmpty(); // right-to-left override
        assertThat(Names.valid("An\u200Bna")).isEmpty(); // zero-width space
        assertThat(Names.cut("\u202EAnna\u009b B\u200Bee")).isEqualTo("Anna Bee");
    }
}
