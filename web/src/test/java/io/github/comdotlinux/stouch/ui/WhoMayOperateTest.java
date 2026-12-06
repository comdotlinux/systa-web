package io.github.comdotlinux.stouch.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Locale;
import org.junit.jupiter.api.Test;

/** Only elevated admins operate; Cloudflare viewers are sent to the admin login, the home LAN only views. */
class WhoMayOperateTest extends BrowserlessStoryTest {

    @Test
    void an_admin_sees_take_control_and_read_now() {
        var alice = resident();

        assertThat(alice.page.showsToggle()).isTrue();
        assertThat(alice.page.showsReadNow()).isTrue();
        assertThat(alice.page.showsLanNote()).isFalse();
        assertThat(alice.page.toggleTooltip()).isNull();
    }

    @Test
    void a_cloudflare_viewer_is_sent_to_the_admin_login_by_take_control_and_has_no_read_now() {
        var bob = viewer();

        assertThat(bob.page.showsToggle()).isTrue();
        assertThat(bob.page.showsReadNow()).isFalse();
        assertThat(bob.page.showsLanNote()).isFalse();
        bob.page.requestedLocation(); // drop what the page ran on opening

        assertThat(bob.page.toggleTooltip()).startsWith("Only admins can change settings");

        bob.takesControl();

        assertThat(bob.page.elevateHint()).contains("Ask the admin to promote you");
        assertThat(bob.page.requestedLocation()).isNull(); // nothing happens until they choose
        bob.page.cancelElevate();
        assertThat(bob.page.elevateHint()).isEmpty();
        assertThat(bob.page.requestedLocation()).isNull();

        bob.takesControl();
        bob.page.continueToAdminLogin();

        assertThat(bob.page.requestedLocation()).isEqualTo("/elevate");
        assertThat(lock.holder().peek()).isNull();
    }

    @Test
    void a_refused_admin_login_lands_back_on_the_values_with_a_note() {
        var bob = viewer();
        assertThat(bob.page.adminDeniedNote()).isEmpty();

        bob.page.openAfterRefusedAdminLogin();

        assertThat(bob.page.adminDeniedNote()).contains("Ask the admin to promote you");
        assertThat(bob.page.showsValues()).isTrue();
        bob.page.switchLanguage(); // still open, now in German
        assertThat(bob.page.adminDeniedNote()).contains("Bitte den Admin, dich freizuschalten");
        bob.page.closeAdminDeniedNote();
        assertThat(bob.page.adminDeniedNote()).isEmpty();
    }

    @Test
    void a_lan_viewer_sees_neither_take_control_nor_read_now_but_the_note() {
        var carol = lanViewer();

        assertThat(carol.page.showsToggle()).isFalse();
        assertThat(carol.page.showsReadNow()).isFalse();
        assertThat(carol.page.showsLanNote()).isTrue();
        assertThat(carol.page.showsText("Operating the heating needs the login over the internet.")).isTrue();
    }

    @Test
    void the_lan_note_is_german_by_default() {
        var carol = person(Locale.GERMAN, "lan", "USER");

        assertThat(carol.page.showsText("Bedienen geht nur mit Anmeldung über das Internet.")).isTrue();
    }

    @Test
    void a_viewer_tap_never_reaches_the_controller_with_the_lock() {
        var bob = viewer();
        bob.takesControl();

        assertThat(bob.page.showsNativeScreen()).isFalse();
        assertThat(lock.holder().peek()).isNull();
        verify(session, never()).tap(anyString(), anyInt(), anyInt());
    }

    @Test
    void a_viewer_still_sees_the_values_while_an_admin_operates() {
        var alice = resident();
        var bob = viewer();
        alice.takesControl();
        bob.looksAgain();

        assertThat(alice.page.showsNativeScreen()).isTrue();
        assertThat(bob.page.showsNativeScreen()).isFalse();
        assertThat(bob.page.showsValues()).isTrue();
        assertThat(bob.page.canToggle()).isFalse();
    }
}
