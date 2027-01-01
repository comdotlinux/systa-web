// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.comdotlinux.stouch.ui;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.comdotlinux.CloudflareAccessFilter;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** People who logged in through Cloudflare can log out; the home LAN and the dev user have no login. */
class LogOutTest extends BrowserlessStoryTest {

    @Test
    void a_cloudflare_viewer_and_an_admin_have_a_log_out_icon_in_their_language() {
        var bob = named(Locale.GERMAN, "bob@example.com", null, "USER");
        var alice = named(Locale.ENGLISH, "alice@example.com", null, "USER", "ADMIN");

        assertThat(bob.page.logoutLabel()).isEqualTo("Abmelden");
        assertThat(alice.page.logoutLabel()).isEqualTo("Log out");
    }

    @Test
    void the_home_lan_and_the_dev_user_have_nothing_to_log_out_of() {
        // neither comes with a Cloudflare login, whatever roles the dev user has
        var carol = lanViewer();
        var dev = person(Locale.ENGLISH, "dev", "USER", "ADMIN");

        assertThat(carol.page.logoutLabel()).isNull();
        assertThat(dev.page.logoutLabel()).isNull();
    }

    @Test
    void logging_out_frees_the_control_ends_the_admin_login_and_sends_the_browser_to_cloudflare() {
        var alice = named(Locale.ENGLISH, "alice@example.com", null, "USER", "ADMIN");
        alice.takesControl();
        assertThat(lock.holder().peek()).isNotNull();
        var session = alice.page.httpSession();
        session.setAttribute(CloudflareAccessFilter.ELEVATION, "elevated");
        var sent = alice.page.capturesScripts();

        alice.page.clickLogOut();

        assertThat(lock.holder().peek()).isNull();
        assertThat(alice.page.showsAdminArea()).isFalse();
        assertThat(sent.getExecutions()).extracting(e -> e.getExpression())
                .filteredOn(script -> script.contains("location")).singleElement()
                .isEqualTo("location.assign('/cdn-cgi/access/logout?returnTo='"
                        + " + encodeURIComponent(location.origin + '/anmelden'))");
        // still valid, or this would throw: an ended session makes the page reload, which on an iPhone can cancel the
        // way to Cloudflare. It ends at the sign-in page.
        assertThat(session.getAttribute(CloudflareAccessFilter.ELEVATION)).isNull();
    }
}
