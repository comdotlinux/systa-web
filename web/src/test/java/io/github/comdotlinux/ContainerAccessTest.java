package io.github.comdotlinux;

import static org.assertj.core.api.Assertions.assertThat;

import com.vaadin.flow.spring.SpringServlet;
import io.github.comdotlinux.stouch.ControllerSession;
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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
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

    @Test
    void loopback_without_a_jwt_is_refused() throws Exception {
        assertThat(get(null)).isEqualTo(403);
    }

    @Test
    void loopback_with_a_valid_jwt_gets_through() throws Exception {
        assertThat(get(CloudflareTokens.viewer("bob@example.com"))).isEqualTo(200);
    }
}
