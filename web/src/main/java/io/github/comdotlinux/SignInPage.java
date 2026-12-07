// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux;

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
 */
@Controller
class SignInPage {

    static final String PATH = "/anmelden";
    /** The same page under the address people type by habit. */
    static final String ALIAS = "/login";
    private static final Resource PAGE = new ClassPathResource("anmelden.html");

    static boolean isPath(String path) {
        return PATH.equals(path) || ALIAS.equals(path);
    }

    @GetMapping({PATH, ALIAS})
    ResponseEntity<Resource> page() {
        return ResponseEntity.ok().contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noCache()).body(PAGE);
    }
}
