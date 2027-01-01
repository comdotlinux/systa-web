package io.github.comdotlinux;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.signals.shared.SharedValueSignal;
import com.vaadin.flow.spring.SpringServlet;
import io.github.comdotlinux.stouch.ControllerSession;
import io.github.comdotlinux.stouch.LiveValues;
import io.github.comdotlinux.stouch.Weather;
import io.micrometer.registry.otlp.OtlpMeterRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import jakarta.servlet.ServletContext;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * The real servlet container with the real filter registration order, on loopback (server.address). Tokens come from
 * {@link CloudflareTokens}' test key; the controller session is a mock.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "vaadin.launch-browser=false")
class ContainerAccessTest {

    @LocalServerPort
    int port;
    @MockitoBean
    ControllerSession session; // never the real one: no test reaches the controller
    @MockitoBean
    Weather weather; // never the real one: no test fetches from Open-Meteo
    @MockitoBean
    LiveValues live; // never the real one: no test reaches the controller's service interface
    @Autowired
    ServletContext container;
    @Autowired
    ApplicationContext context;

    int get(String jwt) throws Exception {
        return get("/", jwt).statusCode();
    }

    HttpResponse<String> get(String path, String jwt) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (jwt != null) {
            request.header(CloudflareAccessFilter.HEADER, jwt);
        }
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    @Test
    void no_actuator_endpoint_is_served_to_a_logged_in_viewer_and_no_metrics_are_pushed() throws Exception {
        for (String path : List.of("/actuator", "/actuator/health", "/actuator/metrics")) {
            var response = get(path, CloudflareTokens.viewer("bob@example.com"));
            // the Vaadin page at most (its router shows "not found"), never the actuator's JSON
            assertThat(response.headers().firstValue("Content-Type").orElse("")).as(path).doesNotContain("json");
            assertThat(response.body()).as(path).doesNotContain("_links").doesNotContain("\"status\"");
        }
        assertThat(context.getBeansOfType(OtlpMeterRegistry.class)).isEmpty();
    }

    @Test
    void push_threads_are_capped_where_atmosphere_reads_them() {
        var vaadin = container.getServletRegistrations().values().stream()
                .filter(r -> SpringServlet.class.getName().equals(r.getClassName())).findFirst().orElseThrow();

        assertThat(vaadin.getInitParameter("org.atmosphere.cpr.broadcaster.maxProcessingThreads")).isEqualTo("10");
        assertThat(vaadin.getInitParameter("org.atmosphere.cpr.broadcaster.maxAsyncWriteThreads")).isEqualTo("10");
    }

    /** Answers a probe inside the Vaadin servlet's own request handling, where a click on the page runs. */
    @TestConfiguration
    static class Probe {
        @Bean
        VaadinServiceInitListener jwtProbe() {
            return event -> event.addRequestHandler((session, request, response) -> {
                if ("/roles-probe".equals(request.getPathInfo())) {
                    response.getWriter().write(AuthorityUtils.authorityListToSet(
                            SecurityContextHolder.getContext().getAuthentication().getAuthorities()).toString());
                    return true;
                }
                if (!"/jwt-probe".equals(request.getPathInfo())) {
                    return false;
                }
                response.getWriter().write(People.jwt());
                return true;
            });
        }
    }

    @Test
    void people_finds_the_callers_own_jwt_while_vaadin_handles_their_request() throws Exception {
        String jwt = CloudflareTokens.viewer("bob@example.com");

        assertThat(get("/jwt-probe", jwt).body().equals(jwt)).isTrue(); // not isEqualTo: a failure would print it
    }

    @Test
    void loopback_without_a_jwt_is_refused() throws Exception {
        assertThat(get(null)).isEqualTo(403);
    }

    @Test
    void the_sign_in_page_is_served_without_a_jwt_and_links_the_three_login_methods() throws Exception {
        for (String page : List.of("/anmelden", "/login")) {
            var response = get(page, null);

            assertThat(response.statusCode()).as(page).isEqualTo(200);
            assertThat(response.headers().firstValue("Content-Type").orElse("")).as(page)
                    .isEqualToIgnoringCase("text/html;charset=UTF-8");
            assertThat(response.headers().firstValue("Cache-Control").orElse("")).as(page).contains("no-cache");
            assertThat(response.body()).as(page).contains("<h1", "Unsere Heizung", "href=\"/signin/apple\"",
                    "href=\"/signin/google\"", "href=\"/signin/email\"")
                    .contains("Vaadin-Refresh") // an expired dashboard's UIDL request gets this page: the client reloads
                    .doesNotContain("VAADIN");
        }
        for (String path : List.of("/anmelden/", "/anmelden/x", "/anmeldenx", "/anmelden.html", "/login/", "/login/x",
                "/loginx", "/login.html")) {
            assertThat(get(path, null).statusCode()).as(path).isEqualTo(403);
        }
    }

    @Test
    void the_admin_sign_in_page_links_the_three_admin_apps_and_needs_a_jwt() throws Exception {
        var response = get("/admin", CloudflareTokens.viewer("bob@example.com"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).isEqualToIgnoringCase("text/html;charset=UTF-8");
        assertThat(response.body()).contains("<html lang=\"de\" class=\"admin\">", "Als Admin anmelden",
                "Admin-Anmeldung", "Steuerung übernehmen", "Werte jetzt lesen", "Benutzer verwalten",
                "data-method=\"apple\"", "data-method=\"google\"", "data-method=\"email\"", "systa.login", "Andere Anmeldeart", "Bitte den Admin, dich freizuschalten",
                "href=\"/elevate/apple\"", "href=\"/elevate/google\"", "href=\"/elevate/email\"")
                .doesNotContain("href=\"/signin/");
        assertThat(get("/admin", null).statusCode()).isEqualTo(403);
        assertThat(get("/anmelden", null).body()).doesNotContain("<html lang=\"de\" class=\"admin\">", "href=\"/elevate/");
    }

    @Test
    void the_busy_endpoint_answers_loopback_without_a_jwt_and_refuses_what_cloudflared_sends() throws Exception {
        when(session.phase()).thenReturn(
                new SharedValueSignal<>(ControllerSession.Phase.IDLE).asReadonly());
        when(session.retryPending()).thenReturn(
                new SharedValueSignal<>(false).asReadonly());
        when(session.readsIn()).thenReturn(
                new SharedValueSignal<>(-1L).asReadonly());

        var response = get(BusyEndpoint.PATH, null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("idle");
        // the tunnel's request: loopback too, but with the JWT Cloudflare adds
        var tunneled = get(BusyEndpoint.PATH, CloudflareTokens.viewer("bob@example.com"));
        assertThat(tunneled.statusCode()).isEqualTo(404);
        assertThat(tunneled.body()).doesNotContain("idle", "busy");
    }

    @Test
    void an_admin_sign_in_keeps_the_session_id_the_browser_came_with() throws Exception {
        var first = get("/elevate", CloudflareTokens.admin("alice@example.com"));
        assertThat(first.statusCode()).isEqualTo(302);
        String cookie = first.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];

        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/elevate"))
                .header(CloudflareAccessFilter.HEADER, CloudflareTokens.admin("alice@example.com"))
                .header("Cookie", cookie).build();
        HttpResponse<String> again;
        try (var client = HttpClient.newHttpClient()) {
            again = client.send(request, HttpResponse.BodyHandlers.ofString());
        }

        // a new id would let a late request from the page being left replace the admin cookie (2026-12-13)
        assertThat(again.statusCode()).isEqualTo(302);
        assertThat(again.headers().allValues("Set-Cookie")).allMatch(c -> c.startsWith(cookie + ";"));
    }

    /** GET with a session cookie, as the browser that holds it. */
    HttpResponse<String> get(String path, String jwt, String cookie) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).header("Cookie", cookie);
        if (jwt != null) {
            request.header(CloudflareAccessFilter.HEADER, jwt);
        }
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    /** The session cookie of a browser that just did the admin login. */
    String adminSession() throws Exception {
        return get("/elevate", CloudflareTokens.admin("alice@example.com")).headers().firstValue("Set-Cookie")
                .orElseThrow().split(";")[0];
    }

    /** What the app makes of a viewer's request that comes with this session cookie. */
    HttpResponse<String> probe(String cookie) throws Exception {
        return get("/roles-probe", CloudflareTokens.viewer("alice@example.com"), cookie);
    }

    String roles(String cookie) throws Exception {
        return probe(cookie).body();
    }

    /** True when the answer hands the browser another session than the one it came with. */
    static boolean newSession(HttpResponse<String> response, String cookie) {
        String name = cookie.substring(0, cookie.indexOf('=') + 1);
        return response.headers().allValues("Set-Cookie").stream()
                .anyMatch(c -> c.startsWith(name) && !c.startsWith(cookie + ";"));
    }

    @Test
    void the_sign_in_page_ends_the_session_the_browser_still_holds() throws Exception {
        for (String page : List.of("/anmelden", "/login")) {
            String cookie = adminSession();
            var before = probe(cookie);
            assertThat(before.body()).as(page).contains("ROLE_ADMIN");
            assertThat(newSession(before, cookie)).as(page).isFalse();

            assertThat(get(page, null, cookie).statusCode()).as(page).isEqualTo(200);

            var after = probe(cookie);
            assertThat(after.body()).as(page).contains("ROLE_USER").doesNotContain("ROLE_ADMIN");
            // the session itself is gone, not only its admin login: the old id gets a new session
            assertThat(newSession(after, cookie)).as(page).isTrue();
        }
    }

    @Test
    void the_admin_sign_in_page_keeps_the_session_and_its_admin_login() throws Exception {
        String cookie = adminSession();

        assertThat(get("/admin", CloudflareTokens.viewer("alice@example.com"), cookie).statusCode()).isEqualTo(200);

        assertThat(roles(cookie)).contains("ROLE_ADMIN");
    }

    @Test
    void the_sign_in_page_gives_a_browser_without_a_session_none() throws Exception {
        for (String page : List.of("/anmelden", "/login")) {
            assertThat(get(page, null).headers().allValues("Set-Cookie")).as(page).isEmpty();
        }
    }

    @Test
    void loopback_with_a_valid_jwt_gets_through() throws Exception {
        assertThat(get(CloudflareTokens.viewer("bob@example.com"))).isEqualTo(200);
    }
}
