package io.github.comdotlinux;

import static io.github.comdotlinux.CloudflareTokens.ADMIN;
import static io.github.comdotlinux.CloudflareTokens.ADMIN_BY_PATH;
import static io.github.comdotlinux.CloudflareTokens.FORGER;
import static io.github.comdotlinux.CloudflareTokens.ISSUER;
import static io.github.comdotlinux.CloudflareTokens.KEY;
import static io.github.comdotlinux.CloudflareTokens.OTHER_APP;
import static io.github.comdotlinux.CloudflareTokens.VIEWER;
import static io.github.comdotlinux.CloudflareTokens.admin;
import static io.github.comdotlinux.CloudflareTokens.token;
import static io.github.comdotlinux.CloudflareTokens.viewer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import io.github.comdotlinux.CloudflareAccessFilter.Elevation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;

/** Who the filter lets in, and as whom. Tokens are signed with a test key; nothing here talks to Cloudflare. */
class CloudflareAccessFilterTest {

    static final String PI = "192.168.0.108";

    static final List<String> ADMINS = Stream.concat(Stream.of(ADMIN), ADMIN_BY_PATH.values().stream()).toList();

    final CloudflareAccessFilter filter = new CloudflareAccessFilter(
            CloudflareTokens.decoder(SecurityConfig.audiences(VIEWER, ADMINS)), ADMINS, "192.168.0.0/24", null);
    final MockHttpSession session = new MockHttpSession();
    MockHttpServletResponse response;
    MockFilterChain chain;

    /** A request as it reaches the app: cloudflared connects from the Pi's own address. */
    MockHttpServletRequest request(String path, String from, String jwt) {
        var request = new MockHttpServletRequest("GET", path);
        request.setLocalAddr(PI);
        request.setRemoteAddr(from);
        request.setSession(session);
        if (jwt != null) {
            request.addHeader(CloudflareAccessFilter.HEADER, jwt);
        }
        return request;
    }

    /** The caller the rest of the app sees, or null if the request was refused. */
    Authentication send(MockHttpServletRequest request) throws Exception {
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return chain.getRequest() == null ? null
                : CloudflareAccessFilter.CONTEXTS.loadDeferredContext(request).get().getAuthentication();
    }

    static List<String> roles(Authentication auth) {
        return AuthorityUtils.authorityListToSet(auth.getAuthorities()).stream().sorted().toList();
    }

    // Cloudflare

    @Test
    void a_valid_viewer_jwt_is_its_email_with_user_only() throws Exception {
        var auth = send(request("/", PI, viewer("bob@example.com")));

        assertThat(auth.getName()).isEqualTo("bob@example.com");
        assertThat(roles(auth)).containsExactly("ROLE_USER");
    }

    @Test
    void a_jwt_of_another_access_app_of_the_team_is_refused() throws Exception {
        var auth = send(request("/", PI, token(KEY, ISSUER, OTHER_APP, "bob@example.com", Instant.now().plusSeconds(600))));

        assertThat(auth).isNull();
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void a_jwt_from_another_issuer_is_refused() throws Exception {
        send(request("/", PI, token(KEY, "https://evil.cloudflareaccess.com", VIEWER, "bob@example.com",
                Instant.now().plusSeconds(600))));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void an_expired_jwt_is_refused() throws Exception {
        send(request("/", PI, token(KEY, ISSUER, VIEWER, "bob@example.com", Instant.now().minusSeconds(600))));

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void a_jwt_signed_with_another_key_is_refused() throws Exception {
        send(request("/", PI, token(FORGER, ISSUER, VIEWER, "bob@example.com", Instant.now().plusSeconds(600))));

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void with_empty_auds_no_jwt_passes() throws Exception {
        var closed = new CloudflareAccessFilter(CloudflareTokens.decoder("", ""), List.of(""), "192.168.0.0/24", null);
        var request = request("/", PI, viewer("bob@example.com"));
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();

        closed.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(chain.getRequest()).isNull();
    }

    // the login provider's name, for the greeting only

    @Test
    void a_jwt_caller_carries_the_login_providers_name_cleaned_and_cut() throws Exception {
        var auth = send(request("/", PI, viewer("anna@example.com", "Anna Beispiel")));

        assertThat(auth.getName()).isEqualTo("anna@example.com");
        assertThat(auth.getDetails()).isEqualTo(new CloudflareAccessFilter.Login("Anna Beispiel"));
        assertThat(send(request("/", PI, viewer("anna@example.com", " An\u0000na\n "))).getDetails())
                .isEqualTo(new CloudflareAccessFilter.Login("Anna"));
        assertThat(send(request("/", PI, viewer("anna@example.com", "\u202EAn\u009bna"))).getDetails())
                .isEqualTo(new CloudflareAccessFilter.Login("Anna"));
        assertThat(((CloudflareAccessFilter.Login) send(request("/", PI, viewer("anna@example.com", "x".repeat(500))))
                .getDetails()).providerName()).hasSize(Names.MAX);
    }

    @Test
    void a_jwt_caller_without_a_usable_provider_name_carries_none() throws Exception {
        for (String jwt : List.of(viewer("bob@example.com"), viewer("bob@example.com", "  "),
                viewer("bob@example.com", 42))) {
            assertThat(send(request("/", PI, jwt)).getDetails()).isEqualTo(new CloudflareAccessFilter.Login(null));
        }
    }

    @Test
    void the_lan_is_no_login() throws Exception {
        assertThat(send(request("/", "192.168.0.50", null)).getDetails()).isNull();
    }

    // home LAN and everyone else

    @Test
    void the_lan_without_a_header_is_lan_with_user_only() throws Exception {
        var auth = send(request("/", "192.168.0.50", null));

        assertThat(auth.getName()).isEqualTo("lan");
        assertThat(roles(auth)).containsExactly("ROLE_USER");
    }

    @Test
    void the_lan_with_any_jwt_header_gets_403_not_the_lan_rule() throws Exception {
        for (String jwt : List.of("forged", viewer("bob@example.com"),
                token(FORGER, ISSUER, VIEWER, "x@example.com", Instant.now().plusSeconds(600)))) {
            assertThat(send(request("/", "192.168.0.50", jwt))).isNull();
            assertThat(response.getStatus()).isEqualTo(403);
        }
    }

    @Test
    void a_jwt_counts_from_this_host_and_from_loopback_only() throws Exception {
        assertThat(send(request("/", PI, viewer("bob@example.com"))).getName()).isEqualTo("bob@example.com");
        assertThat(send(request("/", "127.0.0.1", viewer("bob@example.com"))).getName()).isEqualTo("bob@example.com");
        assertThat(send(request("/", "10.0.0.1", viewer("bob@example.com")))).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
    }

    @Test
    void an_invalid_jwt_from_this_host_gets_401() throws Exception {
        assertThat(send(request("/", PI, "forged"))).isNull();
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void the_pis_own_address_without_a_header_is_refused() throws Exception {
        assertThat(send(request("/", PI, null))).isNull();
        assertThat(response.getStatus()).isEqualTo(403);
    }

    @Test
    void other_networks_and_loopback_are_refused() throws Exception {
        for (String from : List.of("10.0.0.1", "192.168.10.20", "127.0.0.1", "::1")) {
            assertThat(send(request("/", from, null))).as(from).isNull();
            assertThat(response.getStatus()).as(from).isEqualTo(403);
        }
    }

    @Test
    void the_dev_profile_makes_loopback_a_dev_user_but_not_the_lan_or_others() throws Exception {
        var dev = new CloudflareAccessFilter(CloudflareTokens.decoder(VIEWER, ADMIN), List.of(ADMIN), "192.168.0.0/24",
                List.of("USER", "ADMIN"));
        var request = request("/", "127.0.0.1", null);
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
        dev.doFilter(request, response, chain);
        var auth = CloudflareAccessFilter.CONTEXTS.loadDeferredContext(request).get().getAuthentication();

        assertThat(auth.getName()).isEqualTo("dev");
        assertThat(roles(auth)).containsExactly("ROLE_ADMIN", "ROLE_USER");

        response = new MockHttpServletResponse();
        dev.doFilter(request("/", "10.0.0.1", null), response, new MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(403);
    }

    @Test
    void the_dev_profile_refuses_to_start_unless_bound_to_loopback() throws Exception {
        var dev = new SecurityConfig.Dev();

        assertThat(dev.devRoles(List.of("USER"), "127.0.0.1").roles()).containsExactly("USER");
        assertThatIllegalStateException()
                .isThrownBy(() -> dev.devRoles(List.of("USER"), "0.0.0.0"));
        assertThatIllegalStateException()
                .isThrownBy(() -> dev.devRoles(List.of("USER"), PI));
        assertThatIllegalStateException()
                .isThrownBy(() -> dev.devRoles(List.of("USER"), ""));
    }

    // elevation

    @Test
    void elevate_with_the_admin_jwt_sets_the_flag_in_the_same_session_and_the_next_viewer_request_is_admin()
            throws Exception {
        String before = session.getId();

        assertThat(send(request("/elevate", PI, admin("alice@example.com")))).isNull();

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/");
        // a late request from the page being left still carries this id (2026-12-13)
        assertThat(session.getId()).isEqualTo(before);
        var elevation = (Elevation) session.getAttribute(CloudflareAccessFilter.ELEVATION);
        assertThat(elevation.email()).isEqualTo("alice@example.com");
        assertThat(elevation.expires()).isBefore(Instant.now().plus(CloudflareAccessFilter.ELEVATION_MAX).plusSeconds(1));

        var auth = send(request("/", PI, viewer("alice@example.com")));
        assertThat(auth.getName()).isEqualTo("alice@example.com");
        assertThat(roles(auth)).containsExactly("ROLE_ADMIN", "ROLE_USER");
    }

    @Test
    void each_admin_sign_in_app_elevates_on_its_path() throws Exception {
        for (var app : ADMIN_BY_PATH.entrySet()) {
            session.removeAttribute(CloudflareAccessFilter.ELEVATION);

            assertThat(send(request(app.getKey(), PI, admin(app.getValue(), "alice@example.com")))).as(app.getKey())
                    .isNull();

            assertThat(response.getStatus()).as(app.getKey()).isEqualTo(302);
            assertThat(response.getRedirectedUrl()).as(app.getKey()).isEqualTo("/");
            assertThat(((Elevation) session.getAttribute(CloudflareAccessFilter.ELEVATION)).email()).as(app.getKey())
                    .isEqualTo("alice@example.com");
            assertThat(roles(send(request("/", PI, viewer("alice@example.com"))))).as(app.getKey())
                    .containsExactly("ROLE_ADMIN", "ROLE_USER");
        }
    }

    @Test
    void an_admin_sign_in_jwt_elevates_nowhere_but_the_elevate_paths() throws Exception {
        String jwt = admin(ADMIN_BY_PATH.get("/elevate/apple"), "alice@example.com");
        for (String path : List.of("/", "/elevate/", "/elevate/x", "/elevate/apple/", "/elevate/apple/x",
                "/elevate/applex", "/elevateapple", "/admin", "/signin/apple", "/anmelden")) {
            var auth = send(request(path, PI, jwt));

            assertThat(roles(auth)).as(path).containsExactly("ROLE_USER");
            assertThat(session.getAttribute(CloudflareAccessFilter.ELEVATION)).as(path).isNull();
        }
    }

    @Test
    void the_elevate_paths_refuse_a_viewer_jwt_and_an_admin_jwt_sent_directly_from_the_lan() throws Exception {
        for (String path : ADMIN_BY_PATH.keySet()) {
            assertThat(send(request(path, PI, viewer("bob@example.com")))).as(path).isNull();
            assertThat(response.getStatus()).as(path).isEqualTo(403);

            assertThat(send(request(path, "192.168.0.50", admin(ADMIN_BY_PATH.get(path), "alice@example.com"))))
                    .as(path).isNull();
            assertThat(response.getStatus()).as(path).isEqualTo(403);

            assertThat(send(request(path, "192.168.0.50", null))).as(path).isNull();
            assertThat(response.getStatus()).as(path).isEqualTo(403);
        }
        assertThat(session.getAttribute(CloudflareAccessFilter.ELEVATION)).isNull();
    }

    @Test
    void elevation_ends_with_the_admin_jwt_when_that_expires_first() throws Exception {
        Instant soon = Instant.now().plus(Duration.ofMinutes(10));
        send(request("/elevate", PI, token(KEY, ISSUER, ADMIN, "alice@example.com", soon)));

        var elevation = (Elevation) session.getAttribute(CloudflareAccessFilter.ELEVATION);
        assertThat(elevation.expires()).isEqualTo(soon.truncatedTo(ChronoUnit.SECONDS));
    }

    @Test
    void elevate_with_a_viewer_jwt_is_refused_without_a_flag() throws Exception {
        send(request("/elevate", PI, viewer("bob@example.com")));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(session.getAttribute(CloudflareAccessFilter.ELEVATION)).isNull();
    }

    @Test
    void elevate_with_a_valid_admin_jwt_sent_directly_from_the_lan_is_refused() throws Exception {
        send(request("/elevate", "192.168.0.50", admin("alice@example.com")));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(session.getAttribute(CloudflareAccessFilter.ELEVATION)).isNull();
    }

    @Test
    void elevate_from_the_lan_without_a_jwt_is_refused() throws Exception {
        send(request("/elevate", "192.168.0.50", null));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(session.getAttribute(CloudflareAccessFilter.ELEVATION)).isNull();
    }

    @Test
    void the_flag_does_not_count_for_another_email_and_is_dropped() throws Exception {
        send(request("/elevate", PI, admin("alice@example.com")));

        var auth = send(request("/", PI, viewer("mallory@example.com")));

        assertThat(roles(auth)).containsExactly("ROLE_USER");
        assertThat(session.getAttribute(CloudflareAccessFilter.ELEVATION)).isNull();
    }

    @Test
    void an_expired_flag_gives_no_admin() throws Exception {
        session.setAttribute(CloudflareAccessFilter.ELEVATION,
                new Elevation("alice@example.com", Instant.now().minusSeconds(1)));

        var auth = send(request("/", PI, viewer("alice@example.com")));

        assertThat(roles(auth)).containsExactly("ROLE_USER");
        assertThat(session.getAttribute(CloudflareAccessFilter.ELEVATION)).isNull();
    }

    @Test
    void the_lan_never_gets_admin_even_with_a_flag_in_its_session() throws Exception {
        session.setAttribute(CloudflareAccessFilter.ELEVATION,
                new Elevation("alice@example.com", Instant.now().plusSeconds(600)));

        assertThat(roles(send(request("/", "192.168.0.50", null)))).containsExactly("ROLE_USER");
    }

    @Test
    void the_public_icons_folder_holds_only_pwa_icons() throws IOException {
        // Cloudflare bypasses login for all of /icons/*: an app asset there would reach the app without a JWT and fail
        try (var files = Files.list(Path.of("src/main/resources/META-INF/resources/icons"))) {
            assertThat(files.map(f -> "/icons/" + f.getFileName()))
                    .isNotEmpty()
                    .allMatch(f -> CloudflareAccessFilter.PWA_FILES.matcher(f).matches());
        }
    }
}
