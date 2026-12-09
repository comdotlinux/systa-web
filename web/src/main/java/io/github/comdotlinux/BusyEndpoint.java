// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux;

import io.github.comdotlinux.stouch.ControllerSession;
import io.github.comdotlinux.stouch.EditLock;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * {@code GET} {@value #PATH} for the deploy timer on the Pi ({@code deploy/pi/systa-deploy.sh}): {@code busy} while a
 * restart would cut something off, else {@code idle}. Only for a local caller; everyone else gets 404, also for any
 * other method, and the path never reaches {@link CloudflareAccessFilter}, Spring Security or Vaadin.
 * <p>
 * cloudflared also connects from loopback, so loopback alone is not local: a request that carries anything Cloudflare
 * or a proxy adds ({@code Cf-*}, {@code X-Forwarded-*}, {@code Forwarded}), or that names any host but loopback, is
 * not local. Cloudflare's edge always adds {@code Cf-Connecting-Ip} and {@code Cf-Ray}, which a client cannot strip.
 */
@Component
@Order(-102) // before CloudflareAccessFilter (-101) and springSecurityFilterChain (-100)
class BusyEndpoint extends OncePerRequestFilter {

    static final String PATH = "/internal/busy";
    private static final Set<String> LOOPBACK_HOSTS = Set.of("127.0.0.1", "localhost", "[::1]", "::1");

    private final ControllerSession session;
    private final EditLock lock;

    BusyEndpoint(ControllerSession session, EditLock lock) {
        this.session = session;
        this.lock = lock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !PATH.equals(request.getRequestURI().substring(request.getContextPath().length()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!"GET".equals(request.getMethod()) || !local(request)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(busy() ? "busy" : "idle");
    }

    /** A reading runs or waits to start, a failed one waits for its repeat, or someone holds the edit lock. */
    boolean busy() {
        Long readsIn = session.readsIn().peek();
        return session.phase().peek() != ControllerSession.Phase.IDLE || lock.holder().peek() != null
                || readsIn != null && readsIn >= 0 || Boolean.TRUE.equals(session.retryPending().peek());
    }

    static boolean local(HttpServletRequest request) {
        if (!CloudflareAccessFilter.loopback(request.getRemoteAddr())
                || !LOOPBACK_HOSTS.contains(request.getServerName().toLowerCase(Locale.ROOT))) {
            return false;
        }
        for (String name : Collections.list(request.getHeaderNames())) {
            String header = name.toLowerCase(Locale.ROOT);
            if (header.startsWith("cf-") || header.startsWith("x-forwarded-") || header.equals("forwarded")) {
                return false;
            }
        }
        return true;
    }
}
