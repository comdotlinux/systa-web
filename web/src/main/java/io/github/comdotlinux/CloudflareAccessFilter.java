package io.github.comdotlinux;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.io.Serializable;
import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Decides on every request who the caller is, before Spring Security runs, and refuses everyone else (fail closed).
 * <ul>
 * <li>a valid Cloudflare Access JWT: its {@code email}, USER, plus ADMIN while the HTTP session holds an elevation for
 * the same email (a GET on one of {@link #ELEVATE_PATHS} sets it, only with an admin app's JWT)</li>
 * <li>no JWT, from the home LAN: {@code lan}, USER only; never admin</li>
 * <li>no JWT, the PWA manifest or an icon ({@link #PWA_FILES}), or the sign-in page ({@link SignInPage#PATH}, {@link SignInPage#ALIAS}): no
 * identity; Spring Security lets only these through</li>
 * <li>a JWT not sent by cloudflared on this host: 403; an invalid JWT: 401, never the LAN rule; anything else: 403</li>
 * </ul>
 * The identity lives in a request attribute only, never in the HTTP session: push websocket frames carry none, so the
 * edit lock refuses them. A JWT caller's authentication carries a {@link Login} as its details: what the page needs
 * to greet them; for display only, never for any decision.
 */
public class CloudflareAccessFilter extends OncePerRequestFilter {

    static final String HEADER = "Cf-Access-Jwt-Assertion";
    static final String ELEVATE = "/elevate";
    /** {@value #ELEVATE}: the admin app with Cloudflare's login picker; the others: one admin app per login method. */
    static final Set<String> ELEVATE_PATHS = Set.of(ELEVATE, ELEVATE + "/apple", ELEVATE + "/google", ELEVATE + "/email");
    public static final String ELEVATION = CloudflareAccessFilter.class.getName() + ".elevation";
    static final Duration ELEVATION_MAX = Duration.ofMinutes(15); // the Cloudflare admin app's session, too
    /** The PWA manifest and its icons: public, no identity. Strict, so no {@code ..} or other path can match. */
    static final Pattern PWA_FILES = Pattern.compile("/manifest\\.webmanifest|/icons/[A-Za-z0-9-]+\\.png");
    public static final String LAN_USER = "lan";
    static final String DEV_USER = "dev";
    /** Where the filter leaves the identity for Spring Security's chain; also set as that chain's repository. */
    static final RequestAttributeSecurityContextRepository CONTEXTS = new RequestAttributeSecurityContextRepository();

    private static final Logger log = LoggerFactory.getLogger(CloudflareAccessFilter.class);
    private static final List<GrantedAuthority> USER = AuthorityUtils.createAuthorityList("ROLE_USER");
    private static final List<GrantedAuthority> ADMIN = AuthorityUtils.createAuthorityList("ROLE_USER", "ROLE_ADMIN");

    /** An admin elevation for one email; the only thing kept in the HTTP session. */
    record Elevation(String email, Instant expires) implements Serializable {
    }

    private final JwtDecoder decoder;
    /** The admin apps' AUDs; their JWTs elevate on {@link #ELEVATE_PATHS} and count as viewers elsewhere. */
    private final Set<String> adminAuds;
    private final IpAddressMatcher lan;
    /** Roles for loopback callers without a JWT; {@code null} unless the dev profile is active. */
    private final List<GrantedAuthority> devRoles;

    /**
     * Someone logged in through Cloudflare, with the name their login provider sent (an IdP's OIDC claim {@code name},
     * which Cloudflare passes in {@code custom}; see {@link Names#cut}), or {@code null}.
     */
    public record Login(String providerName) {
    }

    CloudflareAccessFilter(JwtDecoder decoder, List<String> adminAuds, String lanCidr, List<String> devRoles) {
        this.decoder = decoder;
        this.adminAuds = adminAuds.stream().filter(a -> !a.isBlank()).collect(Collectors.toUnmodifiableSet());
        this.lan = new IpAddressMatcher(lanCidr);
        this.devRoles = devRoles == null ? null
                : AuthorityUtils.createAuthorityList(devRoles.stream().map(r -> "ROLE_" + r.trim()).toList());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = request.getHeader(HEADER);
        Jwt jwt = null;
        if (token != null) {
            // only cloudflared (on this host) forwards JWTs; one replayed straight from the LAN must not count
            if (!fromThisHost(request)) {
                log.info("Refused a Cloudflare Access JWT sent directly from {}", request.getRemoteAddr());
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            try {
                jwt = decoder.decode(token);
            } catch (JwtException e) {
                log.info("Refused an invalid Cloudflare Access JWT: {}", e.getClass().getSimpleName());
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
        }
        String email = jwt == null ? null : jwt.getClaimAsString("email");
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (ELEVATE_PATHS.contains(path)) {
            elevate(request, response, jwt, email);
            return;
        }

        if (jwt == null && (PWA_FILES.matcher(path).matches() || SignInPage.isPath(path))) {
            // browsers fetch these without cookies when installing the app; Cloudflare bypasses Access for them too.
            // Cloudflare sends people without a session to the sign-in page, so it can have no identity either
            chain.doFilter(request, response);
            return;
        }

        String principal;
        List<GrantedAuthority> roles;
        if (jwt != null && email != null && !email.isBlank()) {
            principal = email;
            roles = elevated(request, email) ? ADMIN : USER;
        } else if (jwt == null && devRoles != null && loopback(request.getRemoteAddr())) {
            principal = DEV_USER;
            roles = devRoles;
        } else if (jwt == null && fromLan(request)) {
            principal = LAN_USER;
            roles = USER;
        } else {
            log.info("Refused a request from {} without a usable identity", request.getRemoteAddr());
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        SecurityContext context = SecurityContextHolder.getContextHolderStrategy().createEmptyContext();
        var authentication = new PreAuthenticatedAuthenticationToken(principal, null, roles);
        if (jwt != null) {
            Object custom = jwt.getClaim("custom");
            authentication.setDetails(new Login(custom instanceof Map<?, ?> c ? Names.cut(c.get("name")) : null));
        }
        context.setAuthentication(authentication);
        CONTEXTS.saveContext(context, request, response);
        chain.doFilter(request, response);
    }

    /** Cloudflare lets only the admins' group through to these paths, each with its admin app's JWT. */
    private void elevate(HttpServletRequest request, HttpServletResponse response, Jwt jwt, String email)
            throws IOException {
        if (jwt == null || jwt.getAudience().stream().noneMatch(adminAuds::contains) || email == null
                || email.isBlank()) {
            log.info("Refused an elevation from {}{}", request.getRemoteAddr(),
                    email == null ? "" : " for " + email);
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        // tells why a login had to be repeated (2026-12-12): the browser came back without its session, or with one
        // that had expired, so the page it returns to knows nothing of the wish to take control
        String came = request.getRequestedSessionId() == null ? "no session"
                : request.isRequestedSessionIdValid() ? "its session" : "an expired or unknown session";
        // the id is kept: a late request from the page being left would otherwise get a fresh session whose cookie
        // replaces the admin one (seen 2026-12-13). Safe, as the elevation is bound to this email and every request
        // needs that person's valid Access JWT
        request.getSession(true);
        Instant max = Instant.now().plus(ELEVATION_MAX);
        Instant expires = jwt.getExpiresAt() == null || jwt.getExpiresAt().isAfter(max) ? max : jwt.getExpiresAt();
        request.getSession().setAttribute(ELEVATION, new Elevation(email, expires));
        log.info("Admin elevation for {} until {}, the browser came with {}, session {}", email, expires, came,
                shortId(request.getSession().getId()));
        response.sendRedirect(request.getContextPath() + "/");
    }

    /** A short hash of an HTTP session id for log lines, so they can be matched without writing the id itself. */
    public static String shortId(String sessionId) {
        return sessionId == null ? "none" : Integer.toHexString(sessionId.hashCode());
    }

    /** True while the session's elevation is for this email and not expired; drops any other elevation. */
    private static boolean elevated(HttpServletRequest request, String email) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(ELEVATION) instanceof Elevation elevation)) {
            return false;
        }
        if (elevation.email().equals(email) && Instant.now().isBefore(elevation.expires())) {
            return true;
        }
        session.removeAttribute(ELEVATION);
        return false;
    }

    /** The home LAN, but not this host itself (cloudflared runs here) and not loopback. */
    private boolean fromLan(HttpServletRequest request) {
        return lan.matches(request.getRemoteAddr()) && !fromThisHost(request);
    }

    /** cloudflared connects from the address the app listens on, or from loopback. */
    private static boolean fromThisHost(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        return remote.equals(request.getLocalAddr()) || loopback(remote);
    }

    static boolean loopback(String address) {
        try {
            return InetAddress.ofLiteral(address).isLoopbackAddress();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
