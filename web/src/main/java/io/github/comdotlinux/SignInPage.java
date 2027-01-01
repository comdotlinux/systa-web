// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The public sign-in page at {@value #PATH}, where Cloudflare sends everyone without an Access session. One static
 * HTML file served by Spring MVC, outside Vaadin: no UI, no Vaadin session, no client bundle. Its links go to the
 * {@code /signin/*} Access apps, one per login method; Cloudflare answers those, never this app.
 * <p>
 * The same page in admin mode at {@value #ADMIN}, where "Log in as admin" goes: its links go to the admin apps on
 * {@code /elevate/*} (see {@link CloudflareAccessFilter#ELEVATE_PATHS}). Not public: only people already signed in
 * open it, and Cloudflare sends anyone with a session from {@value #PATH} to {@code /}, whatever the query.
 */
@Controller
class SignInPage {

    static final String PATH = "/anmelden";
    /** The same page under the address people type by habit. */
    static final String ALIAS = "/login";
    static final String ADMIN = "/admin";
    private static final Resource PAGE = new ClassPathResource("anmelden.html");
    private static final MediaType HTML = new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);

    /** The page with the admin apps' links; its {@code admin} class switches the texts (CSS, works without JS). */
    private final String adminPage;

    SignInPage() throws IOException {
        adminPage = PAGE.getContentAsString(StandardCharsets.UTF_8).replace("href=\"/signin/", "href=\"/elevate/")
                .replace("<html lang=\"de\">", "<html lang=\"de\" class=\"admin\">");
    }

    static boolean isPath(String path) {
        return PATH.equals(path) || ALIAS.equals(path);
    }

    /**
     * Cloudflare sends only browsers without a login here (a redirect rule sends everyone with a cookie from here to
     * {@code /}), after a logout or when the login ran out. Whatever the app still holds for that browser (the admin
     * login, its pages, what the page remembered) is a leftover and ends here. On the home LAN, opening this page ends
     * only that browser's own view session.
     */
    @GetMapping({PATH, ALIAS})
    ResponseEntity<Resource> page(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            try {
                session.invalidate();
            } catch (IllegalStateException ended) {
                // another request of the same browser ended it a moment ago (two tabs)
            }
        }
        return ResponseEntity.ok().contentType(HTML).cacheControl(CacheControl.noCache()).body(PAGE);
    }

    @GetMapping(ADMIN)
    ResponseEntity<String> adminPage() {
        return ResponseEntity.ok().contentType(HTML).cacheControl(CacheControl.noCache()).body(adminPage);
    }
}
