package io.github.comdotlinux.stouch.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import io.github.comdotlinux.stouch.ui.ScreenView.Wish;
import java.time.Duration;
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
    void an_admin_reads_now_without_the_admin_login_hint() {
        var alice = resident();

        alice.readsNow();

        verify(session).readNow();
        assertThat(alice.page.elevateHint()).isEmpty();
    }

    @Test
    void a_cloudflare_viewer_is_sent_to_the_admin_login_by_take_control() {
        var bob = viewer();

        assertThat(bob.page.showsToggle()).isTrue();
        assertThat(bob.page.showsReadNow()).isTrue();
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

        assertThat(bob.page.requestedLocation()).isEqualTo("/admin");
        assertThat(lock.holder().peek()).isNull();
    }

    @Test
    void a_cloudflare_viewer_is_sent_to_the_admin_login_by_read_now() {
        var bob = viewer();
        bob.page.requestedLocation(); // drop what the page ran on opening
        assertThat(bob.page.canReadNow()).isTrue();

        bob.readsNow();

        assertThat(bob.page.elevateHint()).contains("only admins can read the values now");
        assertThat(bob.page.requestedLocation()).isNull();
        bob.page.continueToAdminLogin();

        assertThat(bob.page.requestedLocation()).isEqualTo("/admin");
        assertThat(bob.page.remembersTheWish(Wish.READ)).isTrue();
        verify(session, never()).readNow();
    }

    @Test
    void an_admin_back_from_the_admin_login_that_read_now_started_has_the_reading_started_once() {
        var alice = resident();

        alice.page.openAfterAdminLogin(Wish.READ, Duration.ofSeconds(40));

        verify(session).readNow();
        assertThat(alice.page.remembersTheWish(Wish.READ)).isFalse();
        assertThat(lock.holder().peek()).isNull(); // reading, not control
    }

    @Test
    void a_wish_for_a_reading_older_than_five_minutes_is_dropped() {
        var alice = resident();

        alice.page.openAfterAdminLogin(Wish.READ, Duration.ofMinutes(6));

        verify(session, never()).readNow();
        assertThat(alice.page.remembersTheWish(Wish.READ)).isFalse();
    }

    @Test
    void after_a_refused_admin_login_read_now_and_take_control_are_for_admins_only() {
        var bob = viewer();

        bob.page.openAfterRefusedAdminLogin();
        bob.page.closeAdminDeniedNote();

        assertThat(bob.page.showsReadNow()).isTrue();
        assertThat(bob.page.showsToggle()).isTrue();
        assertThat(bob.page.canReadNow()).isFalse();
        assertThat(bob.page.canToggle()).isFalse();
        assertThat(bob.page.readNowTooltip()).isEqualTo("Admins only");
        assertThat(bob.page.toggleTooltip()).isEqualTo("Admins only");

        bob.switchesLanguage(); // rebuilt: still disabled for the rest of the session

        assertThat(bob.page.canReadNow()).isFalse();
        assertThat(bob.page.canToggle()).isFalse();
        assertThat(bob.page.toggleTooltip()).isEqualTo("Nur für Admins");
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
    void an_admin_back_from_the_admin_login_that_take_control_started_has_control_without_a_second_click() {
        var alice = resident(); // as Cloudflare sends her back: elevated now

        alice.page.openAfterAdminLogin(Duration.ofSeconds(40));

        assertThat(alice.page.showsNativeScreen()).isTrue();
        assertThat(lock.holder().peek()).isNotNull();
        assertThat(alice.page.remembersTheWishForControl()).isFalse(); // a reload later doesn't take control again
    }

    @Test
    void a_wish_for_control_older_than_five_minutes_is_dropped() {
        var alice = resident();

        alice.page.openAfterAdminLogin(Duration.ofMinutes(6));

        assertThat(alice.page.showsNativeScreen()).isFalse();
        assertThat(lock.holder().peek()).isNull();
        assertThat(alice.page.remembersTheWishForControl()).isFalse();
    }

    @Test
    void a_viewer_whose_admin_login_was_refused_does_not_get_control_and_the_wish_is_gone() {
        var bob = viewer();
        bob.takesControl();
        bob.page.continueToAdminLogin();
        assertThat(bob.page.remembersTheWishForControl()).isTrue();

        bob.page.openAfterRefusedAdminLogin();

        assertThat(lock.holder().peek()).isNull();
        assertThat(bob.page.showsNativeScreen()).isFalse();
        assertThat(bob.page.remembersTheWishForControl()).isFalse();
    }

    @Test
    void a_lan_viewer_sees_take_control_and_read_now_disabled_with_the_note() {
        var carol = lanViewer();
        String why = "Operating the heating needs the login over the internet.";

        assertThat(carol.page.showsToggle()).isTrue();
        assertThat(carol.page.showsReadNow()).isTrue();
        assertThat(carol.page.canToggle()).isFalse();
        assertThat(carol.page.canReadNow()).isFalse();
        assertThat(carol.page.toggleTooltip()).isEqualTo(why);
        assertThat(carol.page.readNowTooltip()).isEqualTo(why);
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
        bob.looksAgainUntil(() -> !bob.page.canToggle());

        assertThat(alice.page.showsNativeScreen()).isTrue();
        assertThat(bob.page.showsNativeScreen()).isFalse();
        assertThat(bob.page.showsValues()).isTrue();
        assertThat(bob.page.canToggle()).isFalse();
    }
}
