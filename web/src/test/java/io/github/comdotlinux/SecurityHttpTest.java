package io.github.comdotlinux;

import static io.github.comdotlinux.CloudflareTokens.admin;
import static io.github.comdotlinux.CloudflareTokens.viewer;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.comdotlinux.stouch.ControllerSession;
import io.github.comdotlinux.stouch.LiveValues;
import io.github.comdotlinux.stouch.Weather;
import jakarta.servlet.Filter;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * The request path as the servlet container runs it: our filter, then Spring Security's chain as configured with
 * Vaadin, then a stand-in for the Vaadin servlet that records the caller. The remote address is set per request.
 */
@SpringBootTest
class SecurityHttpTest {

    static final String PI = "192.168.0.108";

    @Autowired
    CloudflareAccessFilter cloudflareAccess;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    Filter springSecurity;
    @MockitoBean
    ControllerSession session; // never the real one: no test reaches the controller
    @MockitoBean
    Weather weather; // never the real one: no test fetches from Open-Meteo
    @MockitoBean
    LiveValues live; // never the real one: no test reaches the controller's service interface

    final MockHttpSession httpSession = new MockHttpSession();
    MockHttpServletResponse response;
    /** The caller the servlet saw; null if the request never reached it. */
    Authentication caller;

    MockHttpServletResponse get(String uri, String from, String jwt) throws Exception {
        int query = uri.indexOf('?'); // at most one parameter, like v-r=init
        var request = new MockHttpServletRequest("GET", query < 0 ? uri : uri.substring(0, query));
        if (query >= 0) {
            String[] parameter = uri.substring(query + 1).split("=", 2);
            request.setQueryString(uri.substring(query + 1));
            request.addParameter(parameter[0], parameter[1]);
        }
        request.setLocalAddr(PI);
        request.setRemoteAddr(from);
        request.setSession(httpSession);
        request.setCookies(new Cookie("JSESSIONID", httpSession.getId()));
        if (jwt != null) {
            request.addHeader(CloudflareAccessFilter.HEADER, jwt);
        }
        caller = null;
        var servlet = new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse resp) {
                caller = SecurityContextHolder.getContext().getAuthentication();
                resp.setStatus(200);
            }
        };
        response = new MockHttpServletResponse();
        new MockFilterChain(servlet, cloudflareAccess, springSecurity).doFilter(request, response);
        return response;
    }

    static List<String> roles(Authentication auth) {
        return AuthorityUtils.authorityListToSet(auth.getAuthorities()).stream().sorted().toList();
    }

    @Test
    void the_lan_gets_the_page_as_lan_with_user_only() throws Exception {
        assertThat(get("/", "192.168.0.50", null).getStatus()).isEqualTo(200);
        assertThat(caller.getName()).isEqualTo("lan");
        assertThat(roles(caller)).containsExactly("ROLE_USER");
    }

    @Test
    void cloudflare_viewers_get_the_page_as_their_email() throws Exception {
        assertThat(get("/?v-r=init", PI, viewer("bob@example.com")).getStatus()).isEqualTo(200);
        assertThat(caller.getName()).isEqualTo("bob@example.com");
        assertThat(roles(caller)).containsExactly("ROLE_USER");
    }

    @Test
    void other_networks_get_403_for_pages_framework_requests_and_static_files() throws Exception {
        for (String from : List.of("10.0.0.1", "192.168.10.20", PI, "127.0.0.1")) {
            for (String uri : List.of("/", "/?v-r=init", "/?v-r=uidl", "/VAADIN/build/index.js", "/styles.css",
                    "/sw.js", "/offline.html", "/elevate", "/elevate/apple", "/elevate/google", "/elevate/email",
                    "/admin", "/icons/../sw.js", "/icons/icon.png/../../sw.js",
                    "/manifest.webmanifest/x", "/icons/sub/icon.png", "/icons/icon.svg", "/xicons/icon.png",
                    "/anmelden/", "/anmelden/x", "/anmeldenx", "/anmelden.html", "/xanmelden", "/anmelden/../sw.js",
                    "/login/", "/login/x", "/loginx", "/login.html", "/xlogin")) {
                assertThat(get(uri, from, null).getStatus()).as(from + " " + uri).isEqualTo(403);
                assertThat(caller).as(from + " " + uri).isNull();
            }
        }
    }

    @Test
    void the_pwa_manifest_and_icons_are_public_without_an_identity() throws Exception {
        for (String from : List.of("10.0.0.1", "192.168.0.50", PI, "127.0.0.1")) {
            for (String uri : List.of("/manifest.webmanifest", "/icons/icon.png", "/icons/icon-192x192.png")) {
                assertThat(get(uri, from, null).getStatus()).as(from + " " + uri).isEqualTo(200);
                assertThat(caller == null || !caller.isAuthenticated() || "anonymousUser".equals(caller.getName()))
                        .as(from + " " + uri + " " + caller).isTrue();
            }
        }
    }

    @Test
    void the_sign_in_page_is_public_without_an_identity() throws Exception {
        for (String from : List.of("10.0.0.1", "192.168.0.50", PI, "127.0.0.1")) {
            for (String uri : List.of("/anmelden", "/login")) {
                assertThat(get(uri, from, null).getStatus()).as(from + " " + uri).isEqualTo(200);
                assertThat(caller == null || !caller.isAuthenticated() || "anonymousUser".equals(caller.getName()))
                        .as(from + " " + uri + " " + caller).isTrue();
            }
        }
    }

    @Test
    void an_invalid_jwt_from_cloudflared_gets_401_and_any_jwt_from_the_lan_403() throws Exception {
        assertThat(get("/", PI, "forged").getStatus()).isEqualTo(401);
        assertThat(get("/", "192.168.0.50", "forged").getStatus()).isEqualTo(403);
        assertThat(get("/", "192.168.0.50", viewer("bob@example.com")).getStatus()).isEqualTo(403);
        assertThat(get("/elevate", "192.168.0.50", admin("alice@example.com")).getStatus()).isEqualTo(403);
        assertThat(httpSession.getAttribute(CloudflareAccessFilter.ELEVATION)).isNull();
        assertThat(caller).isNull();
    }

    @Test
    void a_session_cookie_without_a_header_from_outside_the_lan_is_refused() throws Exception {
        get("/elevate", PI, admin("alice@example.com"));
        assertThat(response.getStatus()).isEqualTo(302);

        assertThat(get("/?v-r=uidl", "10.0.0.1", null).getStatus()).isEqualTo(403);
        assertThat(get("/?v-r=uidl", PI, null).getStatus()).isEqualTo(403);
        assertThat(caller).isNull();
    }

    @Test
    void elevate_then_the_viewer_jwt_is_admin_and_nothing_but_the_flag_is_in_the_session() throws Exception {
        assertThat(get("/elevate", PI, admin("alice@example.com")).getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/");

        assertThat(get("/?v-r=uidl", PI, viewer("alice@example.com")).getStatus()).isEqualTo(200);
        assertThat(roles(caller)).containsExactly("ROLE_ADMIN", "ROLE_USER");
        assertThat(httpSession.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY)).isNull();

        // the LAN in the same session (another URL, so in real life another cookie) stays view only
        assertThat(get("/", "192.168.0.50", null).getStatus()).isEqualTo(200);
        assertThat(roles(caller)).containsExactly("ROLE_USER");
    }

    @Test
    void each_admin_sign_in_app_from_the_properties_elevates_on_its_path_and_a_viewer_jwt_does_not() throws Exception {
        for (var app : CloudflareTokens.ADMIN_BY_PATH.entrySet()) {
            httpSession.removeAttribute(CloudflareAccessFilter.ELEVATION);
            assertThat(get(app.getKey(), PI, viewer("bob@example.com")).getStatus()).as(app.getKey()).isEqualTo(403);
            assertThat(httpSession.getAttribute(CloudflareAccessFilter.ELEVATION)).as(app.getKey()).isNull();

            assertThat(get(app.getKey(), PI, admin(app.getValue(), "alice@example.com")).getStatus()).as(app.getKey())
                    .isEqualTo(302);
            assertThat(response.getRedirectedUrl()).as(app.getKey()).isEqualTo("/");

            assertThat(get("/?v-r=uidl", PI, viewer("alice@example.com")).getStatus()).isEqualTo(200);
            assertThat(roles(caller)).as(app.getKey()).containsExactly("ROLE_ADMIN", "ROLE_USER");
        }
    }

    @Test
    void elevate_with_a_viewer_jwt_is_refused() throws Exception {
        assertThat(get("/elevate", PI, viewer("bob@example.com")).getStatus()).isEqualTo(403);
        assertThat(httpSession.getAttribute(CloudflareAccessFilter.ELEVATION)).isNull();
    }

    @Test
    void an_expired_flag_gives_no_admin() throws Exception {
        httpSession.setAttribute(CloudflareAccessFilter.ELEVATION,
                new CloudflareAccessFilter.Elevation("alice@example.com", Instant.now().minusSeconds(1)));

        get("/", PI, viewer("alice@example.com"));

        assertThat(roles(caller)).containsExactly("ROLE_USER");
    }
}
